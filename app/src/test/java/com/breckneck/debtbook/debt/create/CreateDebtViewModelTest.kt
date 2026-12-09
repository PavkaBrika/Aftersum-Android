package com.breckneck.debtbook.debt.create

import java.math.BigDecimal

import androidx.arch.core.executor.testing.InstantTaskExecutorRule
import androidx.lifecycle.SavedStateHandle
import com.breckneck.debtbook.core.navigation.DebtForm
import androidx.lifecycle.LiveData
import androidx.lifecycle.Observer
import androidx.lifecycle.viewModelScope
import com.breckneck.debtbook.app.DebtUsageAnalytics
import com.breckneck.debtbook.app.EntryAnalytics
import com.breckneck.debtbook.app.EntrySource
import com.breckneck.debtbook.settings.rating.AppRatingPrompt
import com.breckneck.deptbook.domain.model.CardMode
import com.breckneck.deptbook.domain.model.DebtDomain
import com.breckneck.deptbook.domain.model.HumanDomain
import com.breckneck.deptbook.domain.model.JournalEntry
import com.breckneck.deptbook.domain.repository.DataTransaction
import com.breckneck.deptbook.domain.repository.HumanRepository
import com.breckneck.deptbook.domain.usecase.Debt.*
import com.breckneck.deptbook.domain.usecase.Human.*
import com.breckneck.deptbook.domain.usecase.Settings.GetDefaultCurrency
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.job
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.*
import org.junit.Assert.*
import org.mockito.kotlin.*
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

@OptIn(ExperimentalCoroutinesApi::class)
class CreateDebtViewModelTest {
    @get:Rule val instant = InstantTaskExecutorRule()
    private val defaults: GetDefaultCurrency = mock()
    private val date: GetCurrentDateUseCase = mock()
    private val setHuman: SetHumanUseCase = mock()
    private val latest: GetLastHumanIdUseCase = mock()
    private val setDebt: SetDebtUseCase = mock()
    private val editDebt: EditDebtUseCase = mock()
    private val getDebts: GetAllDebtsByIdUseCase = mock()
    private val addSum: AddSumUseCase = mock()
    private val people: HumanRepository = mock()
    private val ratingPrompt: AppRatingPrompt = mock()
    private val analytics: DebtUsageAnalytics = mock()
    private val events = mutableListOf<Pair<String, Map<String, String>>>()
    private val entryAnalytics = EntryAnalytics(enabled = true) { name, parameters -> events.add(name to parameters) }
    private val existing = HumanDomain(7, "Person", BigDecimal.ZERO, "EUR")
    private val createdDebtId = 42
    private val transaction = object : DataTransaction { override fun <T> run(block: () -> T): T = block() }
    private val models = mutableListOf<CreateDebtViewModel>()
    @Before fun setup() {
        Dispatchers.setMain(Dispatchers.Unconfined)
        whenever(defaults.execute()).thenReturn("EUR")
        whenever(date.execute()).thenReturn("14 Nov 2026")
        whenever(latest.exectute()).thenReturn(7)
        whenever(setDebt.execute(any(), any(), anyOrNull(), any(), anyOrNull(), anyOrNull())).thenReturn(createdDebtId)
        whenever(people.getHuman(7)).thenReturn(existing)
        whenever(people.getAllHumans()).thenReturn(emptyList())
    }
    @After fun teardown() {
        runBlocking {
            models.forEach { it.viewModelScope.coroutineContext.job.cancelAndJoin() }
        }
        Dispatchers.resetMain()
    }
    private fun vm(
        route: DebtForm = DebtForm(),
        saveTransaction: DataTransaction = transaction,
        savedState: SavedStateHandle = SavedStateHandle(),
        source: EntrySource = EntrySource.MAIN,
    ) =
        CreateDebtViewModel(defaults, date, setHuman, latest, setDebt, editDebt, getDebts, addSum,
            saveTransaction, savedState, people, analytics, ratingPrompt, mock(), entryAnalytics, route, source)
            .also { models += it }

    @Test fun `duplicate save is ignored and navigation waits for persistence`() {
        val started = CountDownLatch(1)
        val release = CountDownLatch(1)
        doAnswer {
            started.countDown()
            assertTrue(release.await(5, TimeUnit.SECONDS))
            createdDebtId
        }
            .whenever(setDebt).execute(any(), any(), anyOrNull(), any(), anyOrNull(), anyOrNull())
        val state = SavedStateHandle()
        val model = vm(savedState = state, source = EntrySource.ONBOARDING)
        model.saveDebt(7, -1, "Person", "12.34".toBigDecimal().stripTrailingZeros(), "14 Nov 2026", "")
        assertTrue(started.await(5, TimeUnit.SECONDS))
        model.saveDebt(7, -1, "Person", "12.34".toBigDecimal().stripTrailingZeros(), "14 Nov 2026", "")
        assertNull(model.savedOwner.value)
        assertTrue(events.isEmpty())
        release.countDown()
        model.savedOwner.await { it?.createdDebtId == createdDebtId }
        val restored = vm(savedState = state, source = EntrySource.ONBOARDING)
        assertEquals(model.savedOwner.value, restored.savedOwner.value)
        restored.saveDebt(7, -1, "Person", BigDecimal("12.34"), "14 Nov 2026", "")
        verify(setDebt, times(1)).execute("12.34".toBigDecimal().stripTrailingZeros(), 7, null, "14 Nov 2026", null, null)
        verify(addSum, times(1)).execute(7, "12.34".toBigDecimal().stripTrailingZeros())
        verify(analytics).debtCreated()
        assertEquals(listOf("entry_saved" to mapOf("type" to "debt", "source" to "onboarding")), events)
    }

    @Test fun `failed write permits retry without reporting success`() {
        doThrow(IllegalStateException("write failed")).doReturn(createdDebtId)
            .whenever(setDebt).execute(any(), any(), anyOrNull(), any(), anyOrNull(), anyOrNull())
        val model = vm()
        model.saveDebt(7, -1, "Person", "12.34".toBigDecimal().stripTrailingZeros(), "14 Nov 2026", "")
        model.isSaving.await { it == false }
        assertTrue(model.saveError.value!!)
        assertNull(model.savedOwner.value)
        verifyNoInteractions(addSum)
        verifyNoInteractions(analytics)
        assertTrue(events.isEmpty())
        model.saveDebt(7, -1, "Person", "12.34".toBigDecimal().stripTrailingZeros(), "14 Nov 2026", "")
        model.savedOwner.await { it?.id == 7 }
        verify(addSum, times(1)).execute(7, "12.34".toBigDecimal().stripTrailingZeros())
        assertEquals(listOf("entry_saved" to mapOf("type" to "debt", "source" to "main")), events)
    }

    @Test fun `editing uses persisted sum and respects direction`() {
        whenever(getDebts.execute(7)).thenReturn(listOf(DebtDomain(9, "12.34".toBigDecimal().stripTrailingZeros(), 7, null, "old date")))
        val model = vm()
        model.saveDebt(7, 9, "Person", -"20.55".toBigDecimal().stripTrailingZeros(), "14 Nov 2026", "")
        model.savedOwner.await { it?.id == 7 }
        verify(editDebt).execute(9, -"20.55".toBigDecimal().stripTrailingZeros(), 7, null, "14 Nov 2026")
        verify(addSum).execute(7, -"20.55".toBigDecimal().stripTrailingZeros() - "12.34".toBigDecimal().stripTrailingZeros())
        verifyNoInteractions(setDebt, setHuman)
        verifyNoInteractions(analytics)
        assertTrue(events.isEmpty())
    }

    @Test fun `analytics waits for the debt transaction to commit`() {
        val failedCommit = object : DataTransaction {
            override fun <T> run(block: () -> T): T {
                block()
                throw IllegalStateException("commit failed")
            }
        }
        val model = vm(saveTransaction = failedCommit)
        model.saveDebt(7, -1, "Person", BigDecimal.TEN, "2026-11-14", "")
        model.saveError.await { it == true }
        verifyNoInteractions(analytics)
        assertTrue(events.isEmpty())
    }

    @Test fun `editing counts only a newly scheduled or changed reminder`() {
        val previous = DebtDomain(9, BigDecimal.TEN, 7, null, "2026-11-14", dueDay = "2026-12-01", reminderMinute = 600)
        whenever(getDebts.execute(7)).thenReturn(listOf(previous))
        for ((day, minute) in listOf("2026-12-01" to 600, "2026-12-02" to null, "2026-12-01" to 660)) {
            // The form initially has no reminder in its navigation arguments. Compare with the stored row.
            val model = vm()
            model.setDueDraft(day, minute)
            model.saveDebt(7, 9, "Person", BigDecimal.TEN, previous.date, "")
            model.savedOwner.await { it?.id == 7 }
        }
        verify(analytics).existingDebtActionSaved()
        verifyNoMoreInteractions(analytics)
        assertTrue(events.isEmpty())
    }

    @Test fun `a unique exact match in the draft currency is reused`() {
        whenever(people.getAllHumans()).thenReturn(listOf(existing, existing.copy(id = 8, currency = "USD")))
        val model = vm()
        model.saveDebt(-1, -1, "  PERSON ", BigDecimal.TEN, "14 Nov 2026", "")
        model.savedOwner.await { it == SavedDebtOwner(7, "Person", "EUR", createdDebtId = createdDebtId) }
        verifyNoInteractions(setHuman)
        verify(setDebt).execute(BigDecimal.TEN, 7, null, "14 Nov 2026", null, null)
    }

    @Test fun `matching names in the same currency require an explicit choice`() {
        whenever(people.getAllHumans()).thenReturn(listOf(existing, existing.copy(id = 8)))
        val model = vm()
        model.saveDebt(-1, -1, "Person", BigDecimal.TEN, "14 Nov 2026", "")
        model.needsPersonChoice.await { it == true }
        verifyNoInteractions(setHuman, setDebt, addSum)
        assertNull(model.savedOwner.value)
    }

    @Test fun `a first journal entry creates a journal and records the signed movement`() {
        val model = vm()
        val amount = (-500).toBigDecimal()

        model.saveDebt(-1, -1, "Shop", amount, "2026-11-14", "Supplies", journalEntry = true)
        model.savedOwner.await { it == SavedDebtOwner(7, "Shop", "EUR", journalEntry = true) }

        val entry = argumentCaptor<JournalEntry>()
        inOrder(setHuman, people) {
            verify(setHuman).execute("Shop", BigDecimal.ZERO, "EUR", null, CardMode.JOURNAL)
            verify(people).saveJournalEntry(entry.capture())
        }
        assertEquals(7, entry.firstValue.humanId)
        assertEquals(amount, entry.firstValue.amount)
        assertEquals("2026-11-14", entry.firstValue.day)
        assertEquals("Supplies", entry.firstValue.comment)
        verifyNoInteractions(setDebt, addSum, analytics)
        assertTrue(events.isEmpty())
    }

    @Test fun `retrying a journal write after draft restoration reuses its request id`() {
        whenever(people.getHuman(7)).thenReturn(existing.copy(cardMode = CardMode.JOURNAL))
        whenever(people.saveJournalEntry(any())).thenThrow(IllegalStateException("write failed")).thenReturn(true)
        val state = SavedStateHandle()
        val date = "2026-11-14"
        val model = vm(savedState = state)
        model.saveDebt(7, -1, "Person", BigDecimal.TEN, date, "", journalEntry = true)
        model.saveError.await { it == true }
        assertNull(model.savedOwner.value)

        val restored = vm(savedState = state)
        restored.saveDebt(7, -1, "Person", BigDecimal.TEN, date, "", journalEntry = true)
        restored.savedOwner.await { it?.journalEntry == true }

        val entries = argumentCaptor<JournalEntry>()
        verify(people, times(2)).saveJournalEntry(entries.capture())
        assertEquals(entries.firstValue, entries.secondValue)
        verifyNoInteractions(setHuman, setDebt, addSum, analytics)
    }

    @Test fun `photo stays in the draft until the new person and debt are saved`() {
        val model = vm()
        model.setPhoto { "/9j/2Q==" }
        model.draftPhoto.await { it != null }
        verifyNoInteractions(setHuman)
        model.saveDebt(-1, -1, "New person", BigDecimal.TEN, "14 Nov 2026", "")
        model.savedOwner.await { it?.name == "New person" }
        verify(setHuman).execute("New person", BigDecimal.ZERO, "EUR", "/9j/2Q==")
    }

    @Test fun `contact photo follows the selected name across draft restoration`() {
        val state = SavedStateHandle()
        val model = vm(savedState = state)
        model.selectContact("New person")
        model.setContactPhoto("New person") { "contact photo" }

        val restored = vm(savedState = state)
        restored.saveDebt(-1, -1, "  New Person  ", BigDecimal.TEN, "2026-11-14", "")
        restored.savedOwner.await { it?.name == "New Person" }
        verify(setHuman).execute("New Person", BigDecimal.ZERO, "EUR", "contact photo")
    }

    @Test fun `an imported photo is discarded when saving under a different name`() {
        val model = vm()
        model.selectContact("New person")
        model.setContactPhoto("New person") { "contact photo" }

        model.saveDebt(-1, -1, "Other person", BigDecimal.TEN, "2026-11-14", "")
        model.savedOwner.await { it?.name == "Other person" }
        verify(setHuman).execute("Other person", BigDecimal.ZERO, "EUR", null)
    }

    @Test fun `a late photo from a previously selected contact is ignored`() {
        val model = vm()
        model.selectContact("New person")
        model.setContactPhoto("New person") { "contact photo" }
        model.selectContact("Other person")
        model.setContactPhoto("New person") { error("Previous contact must no longer be read") }

        assertNull(model.draftPhoto.value)
        assertEquals(false, model.photoError.value)
    }

    @Test fun `a reused card keeps its own photo when adding a debt from contacts`() {
        whenever(people.getAllHumans()).thenReturn(listOf(existing.copy(photo = "existing photo")))
        val model = vm()
        model.selectContact("Person")
        model.setContactPhoto("Person") { "contact photo" }

        model.saveDebt(-1, -1, "Person", BigDecimal.TEN, "2026-11-14", "")
        model.savedOwner.await { it?.id == 7 }
        verify(people, never()).updateHuman(any())
        verifyNoInteractions(setHuman)
    }

    private fun <T> LiveData<T>.await(predicate: (T?) -> Boolean) {
        val latch = CountDownLatch(1)
        val observer = Observer<T> { if (predicate(it)) latch.countDown() }
        observeForever(observer)
        try { assertTrue("Unexpected state: $value", latch.await(5, TimeUnit.SECONDS)) }
        finally { removeObserver(observer) }
    }
}
