package com.breckneck.debtbook.finance.main

import com.breckneck.deptbook.domain.model.FinanceCategoryWithFinances
import com.breckneck.deptbook.domain.util.LedgerDate
import java.util.Collections
import java.util.PriorityQueue
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

private const val RECENT_LIMIT = 5
private const val COMMENT_LIMIT = 50
private const val WORD_LIMIT = 3
private data class Candidate(val word: String, val leading: Boolean)
private val wordPattern = Regex("""(?<![\p{L}\p{M}\p{N}_])\p{L}[\p{L}\p{M}]{2,23}(?![\p{L}\p{M}\p{N}_])""")

// Keep character offsets intact for highlighting in the original comment.
internal fun String.foldYo() = replace('ё', 'е').replace('Ё', 'Е')

internal class FinanceSearchStart(
    val recent: List<FinanceRow>,
    val words: List<String>,
) {
    val days = recent.groupBy { it.day }
}

internal class FinanceSearchResults(val byCurrency: Map<String, Map<String, List<FinanceRow>>>) {
    val currencies = byCurrency.keys.toList()
    private val counts = byCurrency.mapValues { (_, days) -> days.values.sumOf { it.size } }
    private val total = counts.values.sum()

    fun count(currency: String?): Int = if (currency == null) total else counts.getValue(currency)
}

internal class FinanceEntries(val categories: List<FinanceCategoryWithFinances>) {
    suspend fun start(): FinanceSearchStart {
        // Entries come in category order. Keep a bounded sample instead of sorting the book.
        val oldestFirst = Collections.reverseOrder(newestFirst)
        val recent = PriorityQueue(RECENT_LIMIT, oldestFirst)
        val comments = PriorityQueue(COMMENT_LIMIT, oldestFirst)
        val context = currentCoroutineContext()
        for (group in categories) {
            for (entry in group.financeList) {
                context.ensureActive()
                val row = FinanceRow(entry, group.financeCategory, entry.calendarDay ?: LedgerDate.fromDate(entry.date))
                recent.keepNewest(row, RECENT_LIMIT)
                if (!entry.info.isNullOrBlank()) comments.keepNewest(row, COMMENT_LIMIT)
            }
        }
        // Prefer common words, then the start of a comment, then the most recent spelling.
        val words = comments.sortedWith(newestFirst)
            .mapNotNull { row ->
                val text = row.entry.info.orEmpty()
                val word = wordPattern.find(text) ?: return@mapNotNull null
                Candidate(word.value, text.take(word.range.first).none(Char::isLetter))
            }
            .groupBy { it.word.foldYo().replace('İ', 'i').replace('ı', 'i').lowercase() }
            .values.sortedWith(compareByDescending<List<Candidate>> { it.size }
                .thenByDescending { votes -> votes.any { it.leading } })
            .take(WORD_LIMIT).map { it.first().word }
        return FinanceSearchStart(recent.sortedWith(newestFirst), words)
    }

    suspend fun search(query: String): FinanceSearchResults {
        val term = query.trim().foldYo()
        if (term.isEmpty()) return FinanceSearchResults(emptyMap())
        val context = currentCoroutineContext()
        val matches = mutableListOf<FinanceRow>()
        for (group in categories) {
            for (entry in group.financeList) {
                context.ensureActive()
                // SQLite LIKE only folds ASCII by default. Comments can contain e.g. Cyrillic.
                if (entry.info?.foldYo()?.contains(term, ignoreCase = true) != true) continue
                val day = entry.calendarDay ?: LedgerDate.fromDate(entry.date)
                matches += FinanceRow(entry, group.financeCategory, day)
            }
        }
        // Sort only matches. Order currency groups by their newest match.
        matches.sortWith(newestFirst)
        context.ensureActive()
        return FinanceSearchResults(matches.groupBy { it.entry.currency }.mapValues { (_, rows) ->
            rows.groupBy { it.day }
        })
    }
}

private fun PriorityQueue<FinanceRow>.keepNewest(row: FinanceRow, limit: Int) {
    if (size == limit) {
        if (newestFirst.compare(row, peek()) >= 0) return
        poll()
    }
    add(row)
}
