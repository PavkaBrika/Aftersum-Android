package com.breckneck.deptbook.domain.bank

import com.breckneck.deptbook.domain.util.LedgerDate
import com.breckneck.deptbook.domain.util.MoneyPolicy
import java.math.BigDecimal
import java.security.MessageDigest
import java.util.UUID

fun bankDigest(bytes: ByteArray): String = MessageDigest.getInstance("SHA-256").digest(bytes)
    .joinToString("") { (it.toInt() and 255).toString(16).padStart(2, '0') }

fun bankKey(vararg parts: String) = bankDigest(parts.joinToString("") { "${it.length}:$it" }.toByteArray())

private val sensitive = Regex("""(?:\d[\s()+.\-]*){5,}|\S+@\S+|https?://\S+|[\p{Cc}\p{Cf}]""")

fun BankRow.observation(batch: BankBatch): BankEntry {
    require(day.length == 10 && LedgerDate.canonical(day) == day)
    require(amount.signum() > 0 && MoneyPolicy.parse(amount.toPlainString(), currency) != null)
    require(kind in setOf("posted","transfer","own","hold","refund","reversal","review"))
    require((originalAmount == null) == (originalCurrency == null))
    originalAmount?.let { require(it.signum() > 0 && MoneyPolicy.parse(it.toPlainString(), originalCurrency) != null) }
    return BankEntry(
        UUID.randomUUID().toString(), batch.id, requireNotNull(batch.accountId), day,
        BigDecimal(MoneyPolicy.stored(amount)), currency, income,
        merchant.take(512).replace(sensitive, " ").trim().take(120),
        externalId?.takeIf(String::isNotBlank)?.let { bankKey(batch.accountId, it) }, kind,
        transferRef?.takeIf(String::isNotBlank)?.let { bankKey("transfer", it) },
        originalAmount, originalCurrency,
    )
}

data class ManualPayment(val id: Int, val day: String, val currency: String, val income: Boolean, val amount: BigDecimal)

enum class BankReason { NEW, REPEAT, SIMILAR, CONFLICT, OWN, POSSIBLE_TRANSFER, STATUS }

data class BankMatch(
    val reason: BankReason,
    val same: List<BankEntry> = emptyList(),
    val manual: List<Int> = emptyList(),
    val opposite: List<BankEntry> = emptyList(),
    val target: String? = null,
)

private data class Key(val currency: String, val income: Boolean, val value: String, val day: Long)
private fun dayNumber(day: String) = LedgerDate.pickerMillis(day) / 86400000
private fun BankEntry.key() = Key(currency, income, MoneyPolicy.stored(amount), dayNumber(day))

/** One index per book snapshot. Equal amounts are buckets, never unique keys. */
class BankIndex(entries: List<BankEntry>, manual: List<ManualPayment>) {
    private val primary = entries.filter { it.parentId == null }
    private val byId = primary.associateBy { it.id }
    private val byExternal = entries.filter { it.externalId != null }.groupBy { it.accountId to it.externalId }
    private val byTransfer = primary.filter { it.transferRef != null }.groupBy { it.transferRef }
    private val byValue = primary.groupBy { it.key() }
    private val free = manual.groupBy { Key(it.currency, it.income, MoneyPolicy.stored(it.amount), dayNumber(it.day)) }

    fun preview(rows: List<BankEntry>): List<BankMatch> {
        val ids = rows.mapNotNull { it.externalId }.groupingBy { it }.eachCount()
        val refs = rows.mapNotNull { it.transferRef }.groupingBy { it }.eachCount()
        val cache = mutableMapOf<Pair<Key,String>, BankMatch>()
        return rows.map { row ->
            if (row.externalId == null && row.transferRef == null && row.kind == "posted" && row.id !in byId)
                cache.getOrPut(row.key() to row.accountId) { match(row) }
            else match(row, (ids[row.externalId] ?: 0) > 1, (refs[row.transferRef] ?: 0) > 1)
        }
    }

    fun match(row: BankEntry, repeatedId: Boolean = false, repeatedRef: Boolean = false, limit: Int = 40): BankMatch {
        val strong = byExternal[row.accountId to row.externalId].orEmpty().filter { it.id != row.id }
        val roots = strong.mapNotNull { byId[it.parentId ?: it.id] }.distinctBy { it.id }
        if (strong.isNotEmpty() || repeatedId) {
            val exact = roots.singleOrNull()?.takeIf {
                !repeatedId && strong.any { old ->
                    old.amount.compareTo(row.amount) == 0 && old.income == row.income &&
                        old.day == row.day && old.currency == row.currency && old.kind == row.kind &&
                        old.merchant == row.merchant && old.transferRef == row.transferRef &&
                        old.originalCurrency == row.originalCurrency && old.originalAmount == row.originalAmount
                }
            }
            return BankMatch(if (exact == null) BankReason.CONFLICT else BankReason.REPEAT, roots, target = exact?.id)
        }
        val key = row.key()
        val nearby = (0..3).flatMap { if (it == 0) listOf(0) else listOf(-it, it) }.map { key.copy(day = key.day + it) }
        val same = nearby.asSequence().flatMap { byValue[it].orEmpty() }
            .filter { it.id != row.id && it.accountId == row.accountId }.take(limit).toList()
        val unassigned = nearby.asSequence().flatMap { free[it].orEmpty() }.map { it.id }.take(limit).toList()
        val references = byTransfer[row.transferRef].orEmpty().filter { it.id != row.id }
        val other = nearby.asSequence().flatMap { byValue[it.copy(income = !it.income)].orEmpty() }
            .filter { it.canPair(row) }.take(limit).toList()
        val peer = references.singleOrNull()?.takeIf {
            !repeatedRef && it.canPair(row) && it.currency == row.currency && it.amount.compareTo(row.amount) == 0 &&
                it.kind in setOf("transfer", "own") && row.kind in setOf("transfer", "own") &&
                it.state in setOf("review", "transfer")
        }
        val reason = when {
            same.isNotEmpty() || unassigned.isNotEmpty() -> BankReason.SIMILAR
            peer != null || row.kind == "own" -> BankReason.OWN
            row.kind == "transfer" || other.isNotEmpty() -> BankReason.POSSIBLE_TRANSFER
            row.kind != "posted" -> BankReason.STATUS
            else -> BankReason.NEW
        }
        return BankMatch(reason, same, unassigned, other, peer?.id.takeIf { reason == BankReason.OWN })
    }
}

fun BankEntry.canPair(other: BankEntry) = accountId != other.accountId && income != other.income &&
    (currency != other.currency || amount.compareTo(other.amount) == 0) &&
    pairId == null && other.pairId == null && parentId == null && other.parentId == null &&
    state != "skip" && other.state != "skip" && kind !in setOf("hold", "reversal", "refund") &&
    other.kind !in setOf("hold", "reversal", "refund") &&
    !(state == "budget" && financeId == null) && !(other.state == "budget" && other.financeId == null)
