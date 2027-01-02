package repository

import androidx.room.withTransaction
import com.breckneck.deptbook.domain.bank.*
import com.breckneck.deptbook.domain.util.LedgerDate
import com.breckneck.deptbook.domain.util.MoneyPolicy
import database.AppDataBase
import database.BankWriteGuard
import kotlinx.coroutines.sync.withLock
import entity.FinanceCategoryData
import entity.FinanceData
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import util.FinanceCategoryStateData
import java.util.UUID
import java.util.Date
import java.math.BigDecimal
import kotlinx.coroutines.ensureActive
import kotlin.coroutines.coroutineContext

private fun id() = UUID.randomUUID().toString()

private fun FinanceData.signature() = bankKey(
    id.toString(), MoneyPolicy.stored(sum), date.time.toString(), info.orEmpty(),
    financeCategoryId.toString(), currency, calendarDay.orEmpty()
)

data class BankBook(
    val epoch: String,
    val accounts: List<BankAccount>,
    val batches: List<BankBatch>,
    val entries: List<BankEntry>,
    val finances: List<FinanceData>,
    val categories: List<FinanceCategoryData>,
) {
    val byId = entries.associateBy { it.id }
    val byBatch = entries.groupBy { it.batchId }
    val payments = finances.associateBy { it.id }
    val sources = batches.associateBy { it.id }
    val evidence = entries.filter { it.parentId != null }.groupBy { it.parentId }
    val accountNames = accounts.associate { it.id to it.alias }
    val pending = entries.filter { it.state == "review" }
    val index by lazy {
        val used = entries.mapNotNullTo(hashSetOf()) { it.financeId }
        val types = categories.associate { it.id to it.state }
        BankIndex(entries, finances.filter { it.id !in used }.mapNotNull {
            val day = it.calendarDay ?: LedgerDate.fromDate(it.date)
            if (LedgerDate.canonical(day) != day) return@mapNotNull null
            ManualPayment(it.id, day, it.currency, types[it.financeCategoryId] == FinanceCategoryStateData.INCOME, it.sum)
        })
    }

    fun undo(batch: BankBatch): UndoPlan {
        val rows = byBatch[batch.id].orEmpty()
        val preserved = rows.filter { it.id in evidence || it.pairId != null }
        val removable = rows - preserved.toSet()
        val paymentsToRemove = removable.mapNotNull { row ->
            payments[row.financeId]?.takeIf { row.createdFinance && row.snapshot == it.signature() }?.id
        }
        return UndoPlan(removable, paymentsToRemove, rows.count { it.financeId != null } - paymentsToRemove.size, preserved.size)
    }
}

data class UndoPlan(val rows: List<BankEntry>, val payments: List<Int>, val kept: Int, val blocked: Int)
data class StatementReview(
    val book: BankBook, val batch: BankBatch, val rows: List<BankEntry>,
    val matches: List<BankMatch>, val existing: BankBatch?,
)

sealed interface BankChoice {
    data object Defer : BankChoice
    data object Skip : BankChoice
    data class Record(
        val category: Int, val amount: BigDecimal? = null, val day: String? = null, val income: Boolean? = null,
    ) : BankChoice
    data class Attach(val financeId: Int) : BankChoice
    data class Link(val entryId: String) : BankChoice
    data class Transfer(val peer: String? = null) : BankChoice
}

class ChangedBook : Exception()

/** All writers, including the notification worker, use the same Room transaction queue as restore. */
class BankStore(private val db: AppDataBase) {
    private suspend fun <T> write(block: suspend () -> T) =
        BankWriteGuard.mutex.withLock { db.withTransaction(block) }

    private val dao = db.bankDao()
    private suspend fun snapshot() = BankBook(
        dao.epoch(), dao.accounts(), dao.batches(), dao.entries(), dao.finances(), dao.categories()
    )

    suspend fun read() = withContext(Dispatchers.IO) { db.withTransaction { snapshot() } }
    fun observe() = dao.observeChanges().map { read() }.flowOn(Dispatchers.IO)

    private suspend fun checkCurrent(book: BankBook) {
        if (snapshot() != book) throw ChangedBook()
    }

    suspend fun saveAccount(book: BankBook, account: BankAccount) = write {
        checkCurrent(book)
        require(account.alias.isNotBlank() && account.alias.length <= 60 && !Regex("\\d{5}").containsMatchIn(account.alias))
        require(account.mask.isEmpty() || account.mask.matches(Regex("[0-9]{4}(,[0-9]{4}){0,7}")))
        require(account.currency.matches(Regex("[A-Z]{3}")))
        val old = book.accounts.find { it.id == account.id }
        if (old == null) dao.insertAccount(account) else {
            require(old.bank == account.bank && old.currency == account.currency)
            dao.updateAccount(account)
        }
        dao.ensureCapacity()
    }

    suspend fun preview(account: BankAccount, rows: List<BankRow>, fingerprint: String, scope: String): StatementReview =
        withContext(Dispatchers.Default) {
            val book = read()
            require(account in book.accounts && !account.hidden && rows.size in 1..50000)
            val digest = bankKey("file", account.id, fingerprint, scope)
            val batch = BankBatch(id(), account.id, digest, "file", System.currentTimeMillis())
            val existing = book.batches.find { it.digest == digest }
            if (existing != null) {
                return@withContext StatementReview(book, batch, book.byBatch[existing.id].orEmpty(), emptyList(), existing)
            }
            val observations = rows.map {
                coroutineContext.ensureActive()
                require(it.currency == account.currency)
                it.observation(batch)
            }
            StatementReview(book, batch, observations, book.index.preview(observations), null)
        }

    private fun payment(
        row: BankEntry, category: FinanceCategoryData, choice: BankChoice.Record, dates: MutableMap<String,Date>,
    ): FinanceData {
        require(row.kind !in setOf("hold", "reversal") && !category.archived)
        require((category.state == FinanceCategoryStateData.INCOME) == (choice.income ?: row.income))
        val amount = choice.amount ?: row.amount
        require(amount.signum() > 0 && MoneyPolicy.parse(MoneyPolicy.stored(amount), row.currency) != null)
        val day = choice.day ?: row.day
        val date = dates.getOrPut(day) { requireNotNull(LedgerDate.localDate(day)) }
        return FinanceData(0, amount, date, row.merchant.ifBlank { null }, category.id, row.currency, day)
    }

    private fun BankEntry.recorded(payment: FinanceData, key: Long, choice: BankChoice.Record): BankEntry {
        require(key in 1..Int.MAX_VALUE.toLong())
        return copy(state = "budget", financeId = key.toInt(), createdFinance = true,
            income = choice.income ?: income, snapshot = payment.copy(id = key.toInt()).signature())
    }

    private suspend fun record(
        row: BankEntry, category: FinanceCategoryData, choice: BankChoice.Record = BankChoice.Record(category.id),
    ): BankEntry {
        val payment = payment(row, category, choice, mutableMapOf())
        return row.recorded(payment, dao.insertFinance(payment), choice)
    }

    private suspend fun resolve(
        book: BankBook, row: BankEntry, choice: BankChoice, match: BankMatch,
    ): BankEntry {
        require(row.state == "review" && row.financeId == null)
        return when (choice) {
            BankChoice.Defer -> row
            BankChoice.Skip -> row.copy(state = "skip")
            is BankChoice.Record -> {
                require(row.id !in book.evidence || choice.income == null || choice.income == row.income)
                record(row, book.categories.single { it.id == choice.category }, choice)
            }
            is BankChoice.Attach -> {
                require(choice.financeId in match.manual || match.manual.size == 40 &&
                    choice.financeId in book.index.match(row, limit = Int.MAX_VALUE).manual)
                row.copy(state = "budget", financeId = choice.financeId)
            }
            is BankChoice.Link -> {
                val target = book.byId.getValue(choice.entryId)
                require(target in match.same || match.same.size == 40 &&
                    target in book.index.match(row, limit = Int.MAX_VALUE).same)
                require(target.parentId == null && target.id != row.id && target.batchId != row.batchId &&
                    target.accountId == row.accountId && target.income == row.income && row.id !in book.evidence)
                require(book.evidence[target.id].orEmpty().none { it.batchId == row.batchId })
                row.copy(state = "linked", parentId = choice.entryId)
            }
            is BankChoice.Transfer -> pair(book, row, choice.peer)
        }
    }

    private suspend fun pair(book: BankBook, row: BankEntry, peer: String?): BankEntry {
        require(row.pairId == null && row.parentId == null && row.kind !in setOf("hold","reversal","refund"))
        if (peer != null) {
            val other = book.byId.getValue(peer)
            require(row.canPair(other))
            dao.updateEntry(other.copy(state = "transfer", pairId = row.id))
        }
        return row.copy(state = "transfer", pairId = peer)
    }

    suspend fun commit(review: StatementReview, choices: Map<Int, BankChoice>): Boolean = write {
        val batch = review.batch
        if (dao.hasDigest(batch.digest)) return@write false
        checkCurrent(review.book)
        dao.insertBatch(batch)
        val occupied = hashSetOf<String>()
        val categories = review.book.categories.associateBy { it.id }
        val dates = mutableMapOf<String, Date>()
        // Use bounded Room batches; generated IDs stay in the same order as their inputs.
        for (start in review.rows.indices step 512) {
            coroutineContext.ensureActive()
            val range = start until minOf(review.rows.size, start + 512)
            val payments = ArrayList<FinanceData>()
            val indexes = ArrayList<Int>()
            val entries = range.map { i ->
                val row = review.rows[i]
                val match = review.matches[i]
                val decision = when (match.reason) {
                    BankReason.REPEAT -> BankChoice.Link(requireNotNull(match.target))
                    BankReason.OWN -> choices[i] ?: BankChoice.Transfer(match.target)
                    else -> choices[i] ?: BankChoice.Defer
                }
                if (decision is BankChoice.Record) {
                    payments += payment(row, categories.getValue(decision.category), decision, dates)
                    indexes += i
                    row
                } else {
                    val entry = resolve(review.book, row, decision, match)
                    entry.parentId?.let { require(occupied.add(it)) }
                    entry.pairId?.let { require(occupied.add(it)) }
                    entry
                }
            }.toMutableList()
            if (payments.isNotEmpty()) {
                val ids = dao.insertFinances(payments)
                require(ids.size == payments.size)
                indexes.forEachIndexed { offset, index ->
                    entries[index - start] = review.rows[index].recorded(payments[offset], ids[offset],
                        choices.getValue(index) as BankChoice.Record)
                }
            }
            dao.insertEntries(entries)
        }
        dao.ensureCapacity()
        true
    }

    suspend fun receive(
        accountId: String, delivery: String, row: BankRow, autoCategory: Int?, epoch: String,
        expectedAccount: BankAccount? = null, stillAllowed: () -> Boolean,
    ) {
        val digest = bankKey("push", accountId, delivery)
        val batch = BankBatch(id(), accountId, digest, "push", System.currentTimeMillis())
        val entry = row.observation(batch)
        write {
            if (dao.epoch() != epoch || !stillAllowed() || dao.hasDigest(digest)) return@write
            val account = dao.account(accountId) ?: return@write
            if (account.hidden || account.currency != row.currency ||
                (expectedAccount != null && account != expectedAccount)) return@write
            val result = if (entry.externalId == null) {
                reviewOrRecordAlert(entry, autoCategory)
            } else {
                // A stable reference may identify evidence outside the date window.
                val book = snapshot()
                val match = book.index.match(entry)
                val category = book.categories.find { it.id == autoCategory && !it.archived &&
                    (it.state == FinanceCategoryStateData.INCOME) == row.income }
                val choice = when {
                    match.reason == BankReason.REPEAT -> BankChoice.Link(requireNotNull(match.target))
                    row.kind == "posted" && match.reason == BankReason.NEW && category != null -> BankChoice.Record(category.id)
                    else -> BankChoice.Defer
                }
                resolve(book, entry, choice, match)
            }
            dao.insertBatch(batch)
            dao.insertEntry(result)
            dao.ensureCapacity()
            check(stillAllowed())
        }
    }

    private suspend fun reviewOrRecordAlert(entry: BankEntry, categoryId: Int?): BankEntry {
        if (categoryId == null || entry.kind != "posted" || entry.transferRef != null) return entry
        val category = dao.activeCategory(categoryId) ?: return entry
        if ((category.state == FinanceCategoryStateData.INCOME) != entry.income) return entry

        val amount = MoneyPolicy.stored(entry.amount)
        val day = LedgerDate.pickerMillis(entry.day)
        fun offset(days: Int) = LedgerDate.dayFromPickerMillis(day + days * 86_400_000L)
        val first = offset(-3)
        val last = offset(3)
        if (dao.nearbyBankEntry(entry.currency, amount, first, last)) return entry

        // Legacy rows carry an instant, not a calendar day. Resolve each
        // boundary separately in the device zone so DST changes are respected.
        val zone = java.util.TimeZone.getDefault()
        fun midnight(date: String): Long? {
            if (date.length != 10) return null
            val local = java.util.GregorianCalendar(zone, java.util.Locale.ROOT).apply {
                clear()
                isLenient = false
                set(date.take(4).toInt(), date.substring(5, 7).toInt() - 1, date.takeLast(2).toInt())
            }
            return runCatching { local.timeInMillis }.getOrNull()
        }
        val start = midnight(first) ?: return entry
        val end = midnight(offset(4)) ?: return entry
        // An offset rollback can make midnight occur twice. Fail closed
        // rather than dropping the first hour of a legacy transaction day.
        if (LedgerDate.fromDate(java.util.Date(start - 1)) == first) return entry
        if (dao.nearbyFinance(entry.currency, amount, first, last, start, end)) return entry
        return record(entry, category)
    }

    suspend fun decide(book: BankBook, row: BankEntry, choice: BankChoice) = write {
        checkCurrent(book)
        require(book.byId[row.id] == row)
        dao.updateEntry(resolve(book, row, choice, book.index.match(row)))
        dao.ensureCapacity()
    }

    suspend fun transfer(book: BankBook, row: BankEntry, peer: String?) = write {
        checkCurrent(book)
        require(book.byId[row.id] == row && row.state in setOf("budget","review","transfer"))
        dao.updateEntry(pair(book, row, peer))
        dao.ensureCapacity()
    }

    suspend fun reopen(book: BankBook, row: BankEntry) = write {
        checkCurrent(book)
        require(book.byId[row.id] == row)
        require(row.state in setOf("transfer","linked","skip") || row.state == "budget" && row.financeId == null)
        for (entry in listOfNotNull(row, book.byId[row.pairId])) {
            dao.updateEntry(entry.copy(state = if (entry.financeId != null) "budget" else "review",
                parentId = null, pairId = null, createdFinance = entry.financeId != null && entry.createdFinance,
                snapshot = entry.snapshot.takeIf { entry.financeId != null }))
        }
    }

    suspend fun undo(book: BankBook, batch: BankBatch) = write {
        checkCurrent(book)
        require(batch.source == "file" && batch in book.batches)
        val plan = book.undo(batch)
        require(plan.blocked == 0)
        plan.rows.forEach { dao.deleteEntry(it.id) }
        plan.payments.forEach { dao.deleteFinance(it) }
        dao.deleteBatch(batch.id)
    }
}
