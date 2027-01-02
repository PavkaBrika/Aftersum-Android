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
    data class Record(val category: Int) : BankChoice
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
            val observations = rows.map {
                require(it.currency == account.currency)
                it.observation(batch)
            }
            StatementReview(book, batch, observations, book.index.preview(observations), book.batches.find { it.digest == digest })
        }

    private suspend fun resolve(
        book: BankBook, row: BankEntry, choice: BankChoice, match: BankMatch,
    ): BankEntry {
        require(row.state == "review" && row.financeId == null)
        return when (choice) {
            BankChoice.Defer -> row
            BankChoice.Skip -> row.copy(state = "skip")
            is BankChoice.Record -> {
                require(row.kind !in setOf("hold", "reversal"))
                val category = book.categories.single { it.id == choice.category && !it.archived }
                require((category.state == FinanceCategoryStateData.INCOME) == row.income)
                val payment = FinanceData(0, row.amount, requireNotNull(LedgerDate.localDate(row.day)),
                    row.merchant.ifBlank { null }, category.id, row.currency, row.day)
                val key = dao.insertFinance(payment)
                require(key in 1..Int.MAX_VALUE.toLong())
                row.copy(state = "budget", financeId = key.toInt(), createdFinance = true,
                    snapshot = payment.copy(id = key.toInt()).signature())
            }
            is BankChoice.Attach -> {
                require(choice.financeId in match.manual)
                row.copy(state = "budget", financeId = choice.financeId)
            }
            is BankChoice.Link -> {
                val target = book.byId.getValue(choice.entryId)
                require(target in match.same && target.parentId == null && target.id != row.id &&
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
        val result = review.rows.mapIndexed { i, row ->
            val match = review.matches[i]
            val decision = when (match.reason) {
                BankReason.REPEAT -> BankChoice.Link(requireNotNull(match.target))
                BankReason.OWN -> choices[i] ?: BankChoice.Transfer(match.target)
                else -> choices[i] ?: BankChoice.Defer
            }
            val entry = resolve(review.book, row, decision, match)
            entry.parentId?.let { require(occupied.add(it)) }
            entry.pairId?.let { require(occupied.add(it)) }
            entry
        }
        dao.insertEntries(result)
        dao.ensureCapacity()
        true
    }

    suspend fun receive(accountId: String, delivery: String, row: BankRow, autoCategory: Int?, epoch: String, stillAllowed: () -> Boolean) {
        val digest = bankKey("push", accountId, delivery)
        val batch = BankBatch(id(), accountId, digest, "push", System.currentTimeMillis())
        val entry = row.observation(batch)
        write {
            if (dao.epoch() != epoch || !stillAllowed() || dao.hasDigest(digest)) return@write
            val book = snapshot()
            if (book.accounts.none { it.id == accountId && !it.hidden && it.currency == row.currency }) return@write
            val match = book.index.match(entry)
            val category = book.categories.find { it.id == autoCategory && !it.archived &&
                (it.state == FinanceCategoryStateData.INCOME) == row.income }
            val choice = when {
                match.reason == BankReason.REPEAT -> BankChoice.Link(requireNotNull(match.target))
                row.kind == "posted" && match.reason == BankReason.NEW && category != null -> BankChoice.Record(category.id)
                else -> BankChoice.Defer
            }
            dao.insertBatch(batch)
            dao.insertEntry(resolve(book, entry, choice, match))
            dao.ensureCapacity()
            check(stillAllowed())
        }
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
