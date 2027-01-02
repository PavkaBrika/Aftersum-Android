package com.breckneck.debtbook.finance.bank

import android.app.Application
import android.net.Uri
import androidx.compose.runtime.*
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.breckneck.debtbook.R
import com.breckneck.debtbook.finance.csv.CsvImportedPeriod
import com.breckneck.deptbook.domain.bank.*
import com.breckneck.deptbook.domain.util.FinanceCategoryState
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import repository.*
import java.io.ByteArrayOutputStream
import java.util.UUID

internal enum class Page { HOME, BANK, ACCOUNT, SELECT, MAP, PREVIEW, ITEM, HISTORY, PENDING, JOURNAL, UNDO, PUSH, SAVED }

internal class BankViewModel(application: Application) : AndroidViewModel(application) {
    private val store = BankLedger(application)
    var error by mutableIntStateOf(0)
    val book = store.observe().catch { error = R.string.error }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)
    var page by mutableStateOf(Page.HOME)
        private set
    var busy by mutableStateOf(false)
        private set
    private var task: Job? = null
    var account by mutableStateOf<BankAccount?>(null)
    var editing by mutableStateOf(false)
    var bytes: ByteArray? = null
    private var digest = ""
    private var waitingForAccount = false
    var review by mutableStateOf<StatementReview?>(null)
    var decisions = mutableStateMapOf<Int, BankChoice>()
    var selected by mutableStateOf<BankEntry?>(null)
    var match by mutableStateOf<BankMatch?>(null)
    var batch by mutableStateOf<BankBatch?>(null)
    var inspected: BankBook? = null
    var rowIndex = -1
    private var parent = Page.HOME
    var period: CsvImportedPeriod? = null
    var saved by mutableIntStateOf(0)
    var duplicate by mutableStateOf(false)
    var filter by mutableStateOf<String?>(null)
    var state by mutableStateOf<String?>(null)

    fun open(next: Page) {
        error = 0
        page = next
        if (next == Page.HOME) {
            waitingForAccount = false
            bytes = null
            review = null
            decisions.clear()
            inspected = null
            selected = null
            match = null
            filter = null
            state = null
        }
    }

    fun back() {
        if (busy) {
            task?.cancel()
            return
        }
        open(when (page) {
            Page.ITEM -> parent
            Page.UNDO -> Page.JOURNAL
            Page.PREVIEW -> Page.MAP
            Page.MAP -> Page.SELECT
            Page.ACCOUNT -> if (editing) Page.HOME else Page.BANK
            Page.BANK -> if (waitingForAccount) Page.SELECT else Page.HOME
            else -> Page.HOME
        })
    }

    private fun work(block: suspend () -> Unit) {
        if (busy) return
        busy = true
        error = 0
        task = viewModelScope.launch {
            try {
                block()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: ChangedBook) {
                if (review != null) open(Page.MAP) else open(Page.HOME)
                error = R.string.bank_changed
            } catch (_: Exception) {
                error = R.string.bank_failure
            } finally {
                busy = false
            }
        }
    }

    fun addAccount(candidate: BankCandidate) {
        account = BankAccount(UUID.randomUUID().toString(), candidate.id, candidate.name, candidate.currency)
        editing = false
        open(Page.ACCOUNT)
    }

    fun chooseCurrency(currency: String) { account = account?.copy(currency = currency) }

    fun save(book: BankBook, value: BankAccount) = work {
        store.saveAccount(book, value)
        account = value
        open(if (waitingForAccount) Page.MAP else Page.HOME)
    }

    fun load(uri: Uri) = work {
        require(uri.scheme == "content")
        val resolver = getApplication<Application>().contentResolver
        val data = withContext(Dispatchers.IO) {
            requireNotNull(resolver.openInputStream(uri)).use { input ->
                val buffer = ByteArray(16384)
                val output = ByteArrayOutputStream()
                while (true) {
                    ensureActive()
                    val n = input.read(buffer)
                    if (n < 0) break
                    require(n > 0 && output.size() + n <= 8388608)
                    output.write(buffer, 0, n)
                }
                require(output.size() > 0)
                output.toByteArray().also { digest = bankDigest(it) }
            }
        }
        bytes = data
        waitingForAccount = true
        open(Page.SELECT)
    }

    fun preview(rows: List<BankRow>, scope: String) = work {
        val result = store.preview(requireNotNull(account), rows, digest, scope)
        decisions.clear()
        review = result
        open(Page.PREVIEW)
    }

    fun inspect(book: BankBook, row: BankEntry, i: Int = -1) = work {
        val result = withContext(Dispatchers.Default) {
            if (i < 0) book.index.match(row) else requireNotNull(review).matches[i]
        }
        inspected = book
        selected = row
        match = result
        rowIndex = i
        parent = page
        open(Page.ITEM)
    }

    fun expandMatches(book: BankBook, row: BankEntry) = work {
        val full = withContext(Dispatchers.Default) { book.index.match(row, limit = Int.MAX_VALUE) }
        match = requireNotNull(match).copy(same = full.same, manual = full.manual)
    }

    fun assign(indices: List<Int>, category: Int) = work {
        val choice = BankChoice.Record(category)
        val changes = withContext(Dispatchers.Default) { indices.filter { val prior = decisions[it]; prior == null || prior is BankChoice.Record && prior.amount == null }.associateWith { choice } }
        decisions.putAll(changes)
    }

    fun decide(book: BankBook, row: BankEntry, choice: BankChoice) = work {
        if (rowIndex >= 0) decisions[rowIndex] = choice
        else if (choice is BankChoice.Transfer) store.transfer(book, row, choice.peer)
        else store.decide(book, row, choice)
        open(parent)
    }

    fun reopen(book: BankBook, row: BankEntry) = work {
        store.reopen(book, row)
        open(parent)
    }

    fun commit(data: StatementReview, reported: () -> Unit) = work {
        val choices = withContext(Dispatchers.Default) { decisions.toMap() }
        val inserted = store.commit(data, choices)
        if (inserted) reported()
        val rows = data.rows
        duplicate = !inserted
        saved = if (inserted) choices.values.count { it is BankChoice.Record } else 0
        decisions.clear()
        period = CsvImportedPeriod(rows.first().currency, rows.minOf { it.day }, rows.maxOf { it.day },
            if (rows.any { !it.income }) FinanceCategoryState.EXPENSE else FinanceCategoryState.INCOME)
        bytes = null
        waitingForAccount = false
        review = null
        open(Page.SAVED)
    }

    fun undo(book: BankBook, batch: BankBatch) = work {
        store.undo(book, batch)
        open(Page.JOURNAL)
    }
}
