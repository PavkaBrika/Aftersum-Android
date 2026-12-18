package com.breckneck.debtbook.core.planning

import androidx.lifecycle.viewModelScope
import com.breckneck.debtbook.core.subscription.SubscriptionAccess
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.Assert.*
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class LedgerViewModelTest {
    private class Access : SubscriptionAccess {
        override val isActive = MutableStateFlow(true)
    }

    private class Book(val access: Access, io: CoroutineDispatcher) : LedgerViewModel<String>(PlanningAccess(access.isActive), io) {
        var value = "initial"
        var failRead = false
        var beforeRead: () -> Unit = {}
        override fun read(unrestricted: Boolean): String {
            beforeRead()
            check(!failRead)
            return if (unrestricted) value else "free"
        }
        fun save(block: suspend () -> Unit) = change(block = block)
    }

    private fun withBook(test: TestScope.(Book) -> Unit) = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        val book = Book(Access(), dispatcher)
        try {
            backgroundScope.launch { book.observe() }
            runCurrent()
            assertEquals("initial", book.state.value.data)
            test(book)
        } finally {
            book.viewModelScope.cancel()
            Dispatchers.resetMain()
        }
    }

    @Test fun actionsStayDisabledUntilTheNewBalanceIsVisible() = withBook { book ->
        var secondWrite = false
        var checked = false
        book.beforeRead = {
            checked = book.state.value.saving && book.state.value.revision == 0
            book.save { secondWrite = true }
        }
        book.save { book.value = "updated" }
        runCurrent()
        assertTrue(checked)
        assertFalse(secondWrite)
        assertEquals(LedgerState("updated", unrestricted = true, revision = 1), book.state.value)
    }

    @Test fun losingAccessDuringAWriteHidesPaidDataAndReloadsTheFreeBook() = withBook { book ->
        val gate = CompletableDeferred<Unit>()
        book.save { gate.await() }
        runCurrent()
        book.access.isActive.value = false
        runCurrent()
        assertNull(book.state.value.data)
        assertTrue(book.state.value.saving)
        gate.complete(Unit)
        runCurrent()
        assertEquals(LedgerState("free", revision = 1), book.state.value)
    }

    @Test fun aReadErrorAfterACommittedWriteOnlyRetriesTheRead() = withBook { book ->
        var writes = 0
        book.save { writes++; book.value = "posted"; book.failRead = true }
        runCurrent()
        assertEquals(LedgerState<String>(unrestricted = true, failed = true, revision = 1), book.state.value)
        book.save { writes++ }
        book.failRead = false
        book.refresh()
        runCurrent()
        assertEquals(1, writes)
        assertEquals(LedgerState("posted", unrestricted = true, revision = 1), book.state.value)
    }

    @Test fun rejectedWriteKeepsRevisionAndRefreshesTheSourceRows() = withBook { book ->
        book.save { book.value = "external change"; error("stale preview") }
        runCurrent()
        assertEquals(LedgerState("external change", unrestricted = true, changeFailed = true), book.state.value)
    }
}
