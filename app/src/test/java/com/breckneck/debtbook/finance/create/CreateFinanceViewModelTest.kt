package com.breckneck.debtbook.finance.create

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import com.breckneck.debtbook.app.EntryAnalytics
import com.breckneck.debtbook.app.EntrySource
import com.breckneck.debtbook.core.InterstitialActionCounter
import com.breckneck.debtbook.core.navigation.FinanceForm
import com.breckneck.debtbook.settings.rating.AppRatingPrompt
import com.breckneck.deptbook.domain.model.FinanceCategory
import com.breckneck.deptbook.domain.model.FinanceCategoryOption
import com.breckneck.deptbook.domain.util.FinanceCategoryState

import androidx.arch.core.executor.testing.InstantTaskExecutorRule
import androidx.lifecycle.Observer
import com.breckneck.deptbook.domain.model.Finance
import com.breckneck.deptbook.domain.usecase.Finance.SetFinance
import com.breckneck.deptbook.domain.usecase.FinanceCategory.ManageFinanceCategories
import com.breckneck.deptbook.domain.usecase.Finance.UpdateFinance
import com.breckneck.deptbook.domain.usecase.Finance.GetFinanceByCategoryId
import com.breckneck.deptbook.domain.util.LedgerDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.job
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.mockito.kotlin.any
import org.mockito.kotlin.doAnswer
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.doNothing
import org.mockito.kotlin.doThrow
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.times
import org.mockito.kotlin.verify
import org.mockito.kotlin.verifyNoInteractions
import org.mockito.kotlin.whenever
import java.util.Date
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

@OptIn(ExperimentalCoroutinesApi::class)
class CreateFinanceViewModelTest {
    @get:Rule val instantTaskExecutorRule = InstantTaskExecutorRule()
    private val setFinance = mock<SetFinance>()
    private val categories = mock<ManageFinanceCategories>()
    private val updateFinance = mock<UpdateFinance>()
    private val duplicates = mock<FinanceCategoryDuplicates> {
        on { describe(any()) } doAnswer { it.getArgument(0) }
        on { label(any()) } doAnswer { it.getArgument<FinanceCategory>(0).name }
    }
    private val ratingPrompt = mock<AppRatingPrompt>()
    private val interstitialActions = mock<InterstitialActionCounter>()
    private val events = mutableListOf<Pair<String, Map<String, String>>>()
    private val entryAnalytics = EntryAnalytics(enabled = true) { name, parameters -> events.add(name to parameters) }
    private val finance = Finance(id = 8, currency = "EUR", sum = "12.34".toBigDecimal().stripTrailingZeros(), info = "", financeCategoryId = 1, date = Date())
    private val newEntry = FinanceForm("EXPENSE", "EUR", LedgerDate.today(), categoryId = 1)
    private lateinit var saved: SavedStateHandle
    private lateinit var vm: CreateFinanceViewModel

    @Before fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        prepareExpense(EntrySource.ONBOARDING)
    }

    private fun prepareExpense(source: EntrySource, fromShortcut: Boolean = false) {
        saved = SavedStateHandle()
        vm = CreateFinanceViewModel(
            saved, setFinance, mock(), updateFinance, categories, ratingPrompt, interstitialActions,
            entryAnalytics, duplicates, mock(), newEntry.copy(fromShortcut = fromShortcut), source,
        )
        vm.categories.value = listOf(FinanceCategoryOption(
            FinanceCategory(1, "Books", FinanceCategoryState.EXPENSE, "#ffffff", 65),
            hasTransactions = false,
        ))
        vm.changeAmount("12,34")
    }

    @After fun tearDown() { Dispatchers.resetMain() }

    private fun awaitState(state: CreateFinanceViewModel.SaveState, action: () -> Unit) {
        val reached = CountDownLatch(1)
        val observer = Observer<CreateFinanceViewModel.SaveState> { if (it == state) reached.countDown() }
        vm.saveState.observeForever(observer)
        try {
            action()
            assertTrue("Expected save state $state", reached.await(5, TimeUnit.SECONDS))
        } finally {
            vm.saveState.removeObserver(observer)
        }
    }

    @Test fun `creation waits for database completion and ignores repeated save taps`() {
        val started = CountDownLatch(1)
        val release = CountDownLatch(1)
        doAnswer {
            started.countDown()
            check(release.await(5, TimeUnit.SECONDS))
            null
        }.whenever(setFinance).execute(any())
        try {
            vm.save()
            assertTrue(started.await(5, TimeUnit.SECONDS))
            assertEquals(CreateFinanceViewModel.SaveState.SAVING, vm.saveState.value)
            vm.save()
            verify(ratingPrompt, never()).recordSave()
            verify(interstitialActions, never()).recordAction()
            assertTrue(events.isEmpty())
            awaitState(CreateFinanceViewModel.SaveState.SAVED) { release.countDown() }
            vm.save()
            assertEquals(null, vm.entryResult?.otherCategory)
            verify(setFinance, times(1)).execute(org.mockito.kotlin.check { assertEquals("12.34".toBigDecimal(), it.sum) })
            verify(ratingPrompt).recordSave()
            verify(interstitialActions).recordAction()
            assertEquals(listOf("entry_saved" to mapOf("type" to "expense", "source" to "onboarding")), events)
        } finally {
            release.countDown()
        }
    }

    @Test fun `quick entry counts retries once per accepted attempt and only one successful save`() {
        prepareExpense(EntrySource.MAIN)
        val options = requireNotNull(vm.categories.value)
        whenever(categories.list(any())).thenReturn(options)
        vm.startQuickEntry(options.single().category, "EUR")
        vm.changeAmount("12")
        vm.changeComment("private")
        val action = mapOf("screen" to "finance_quick_entry", "action" to "save")
        val press = "action_pressed" to action
        doThrow(IllegalStateException("database unavailable")).doNothing().whenever(setFinance).execute(any())
        awaitState(CreateFinanceViewModel.SaveState.ERROR) { vm.save() }
        assertEquals(listOf(press), events)
        awaitCategoryReload()
        awaitState(CreateFinanceViewModel.SaveState.SAVED) { vm.save() }
        vm.save()
        assertEquals(listOf(
            press, press,
            "entry_saved" to (mapOf("type" to "expense", "source" to "main") + action),
        ), events)
    }

    private fun awaitCategoryReload() = runBlocking {
        withTimeout(5_000) { vm.viewModelScope.coroutineContext.job.children.toList().joinAll() }
    }

    @Test fun `save another preserves the draft on failure and resets only after success`() {
        prepareExpense(EntrySource.MAIN)
        vm.day.value = "2024-02-29"
        vm.changeComment("Lunch")
        val choices = vm.categories.value
        doThrow(IllegalStateException("database unavailable")).doNothing().whenever(setFinance).execute(any())
        awaitState(CreateFinanceViewModel.SaveState.ERROR) { vm.save(addAnother = true) }
        assertEquals("12,34", vm.amount)
        assertEquals("Lunch", vm.comment)
        assertEquals(1, vm.categoryId.value)
        assertFalse(vm.takeSaveCompletion())

        assertTrue(events.isEmpty())
        awaitCategoryReload()
        vm.categories.value = choices
        awaitState(CreateFinanceViewModel.SaveState.SAVED) { vm.save(addAnother = true) }
        assertTrue(vm.takeSaveCompletion())
        assertEquals(listOf("entry_saved" to mapOf(
            "type" to "expense", "source" to "main",
            "screen" to "finance_form", "action" to "save_and_add_another",
        )), events)
        assertEquals("12.34".toBigDecimal(), vm.savedForNextDraft)
        vm.startNextDraft()
        awaitCategoryReload()
        assertEquals(CreateFinanceViewModel.SaveState.IDLE, vm.saveState.value)
        assertEquals("", vm.amount)
        assertEquals("", vm.comment)
        assertEquals(0, vm.categoryId.value)
        assertEquals("2024-02-29", vm.day.value)
        assertEquals("EUR", vm.currency)
        assertEquals(FinanceCategoryState.EXPENSE, vm.direction.value)
        assertFalse(vm.takeSaveCompletion())
    }

    @Test fun `only the first save belongs to the expense shortcut`() {
        prepareExpense(EntrySource.MAIN, fromShortcut = true)
        whenever(categories.list(any())).thenReturn(requireNotNull(vm.categories.value))
        awaitState(CreateFinanceViewModel.SaveState.SAVED) { vm.save(addAnother = true) }
        assertTrue(vm.takeSaveCompletion())
        vm.startNextDraft()
        awaitCategoryReload()
        vm.categoryId.value = 1
        vm.changeAmount("19")
        awaitState(CreateFinanceViewModel.SaveState.SAVED) { vm.save() }
        val common = mapOf("type" to "expense", "source" to "main")
        assertEquals(listOf(
            "entry_saved" to common + mapOf(
                "origin" to "expense_shortcut", "screen" to "finance_form", "action" to "save_and_add_another",
            ),
            "entry_saved" to common,
        ), events)
    }

    @Test fun `each successful expense reports the source of its own form`() {
        awaitState(CreateFinanceViewModel.SaveState.SAVED) { vm.save() }
        prepareExpense(EntrySource.MAIN)
        awaitState(CreateFinanceViewModel.SaveState.SAVED) { vm.save() }
        verify(setFinance, times(2)).execute(any())
        assertEquals(listOf(
            "entry_saved" to mapOf("type" to "expense", "source" to "onboarding"),
            "entry_saved" to mapOf("type" to "expense", "source" to "main"),
        ), events)
    }

    @Test fun `restored draft saves the selected ID amount day comment and currency`() {
        vm.changeAmount("255,75")
        vm.changeComment("Bookshop")
        vm.day.value = "2024-02-29"
        vm.categoryId.value = 17
        val snapshot = SavedStateHandle(saved.keys().associateWith { saved.get<Any>(it) })
        vm = CreateFinanceViewModel(
            snapshot, setFinance, mock(), updateFinance, mock(), ratingPrompt, interstitialActions,
            entryAnalytics, duplicates, mock(), newEntry, EntrySource.ONBOARDING,
        )
        vm.categories.value = listOf(FinanceCategoryOption(
            FinanceCategory(17, "Books", FinanceCategoryState.EXPENSE, "#FFFFFF", 65),
            hasTransactions = false,
        ))
        awaitState(CreateFinanceViewModel.SaveState.SAVED) { vm.save() }
        verify(setFinance).execute(org.mockito.kotlin.check {
            assertEquals("255.75".toBigDecimal(), it.sum)
            assertEquals("2024-02-29", it.calendarDay)
            assertEquals("Bookshop", it.info)
            assertEquals("EUR", it.currency)
            assertEquals(17, it.financeCategoryId)
        })
    }

    @Test fun `another category is confirmed only after a successful retry`() {
        prepareExpense(EntrySource.MAIN)
        val other = FinanceCategory(17, "Other", FinanceCategoryState.EXPENSE, "#ffffff", 65)
        whenever(duplicates.label(other)).thenReturn("Прочее")
        val options = listOf(FinanceCategoryOption(other, hasTransactions = false))
        whenever(categories.list(any())).thenReturn(options)
        vm.categories.value = options
        vm.categoryId.value = other.id
        doThrow(IllegalStateException("database unavailable")).doNothing().whenever(setFinance).execute(any())

        awaitState(CreateFinanceViewModel.SaveState.ERROR) { vm.save() }
        awaitCategoryReload()
        assertFalse(vm.takeSaveCompletion())
        assertEquals(null, vm.entryResult)
        assertTrue(events.isEmpty())

        vm.changeAmount("2.25")
        awaitState(CreateFinanceViewModel.SaveState.SAVED) { vm.save() }
        assertEquals(OtherCategorySave("Прочее", "2.25".toBigDecimal()), vm.entryResult?.otherCategory)
        assertTrue(vm.takeSaveCompletion())
        assertFalse(vm.takeSaveCompletion())
        assertEquals(listOf("entry_saved" to mapOf("type" to "expense", "source" to "main")), events)
    }

    @Test fun `saved result restores the actual direction and date without creating a second transaction`() {
        val income = FinanceCategory(8, "Salary", FinanceCategoryState.INCOME, "#ffffff", 65)
        vm.direction.value = FinanceCategoryState.INCOME
        vm.categories.value = listOf(FinanceCategoryOption(income, hasTransactions = false))
        vm.categoryId.value = income.id
        vm.day.value = "2024-02-29"
        awaitState(CreateFinanceViewModel.SaveState.SAVED) { vm.save() }
        val snapshot = SavedStateHandle(saved.keys().associateWith { saved.get<Any>(it) })
        vm = CreateFinanceViewModel(
            snapshot, setFinance, mock(), updateFinance, mock(), ratingPrompt, interstitialActions,
            entryAnalytics, duplicates, mock(), newEntry, EntrySource.ONBOARDING,
        )
        assertEquals(
            FinanceEntryResult(FinanceCategoryState.INCOME, "2024-02-29", "EUR",
                OtherCategorySave("Salary", "12.34".toBigDecimal())),
            vm.entryResult,
        )
        assertTrue(vm.takeSaveCompletion())
        assertFalse(vm.takeSaveCompletion())
        vm.save()
        verify(setFinance, times(1)).execute(any())
        assertEquals(listOf("entry_saved" to mapOf("type" to "income", "source" to "onboarding")), events)
    }

    @Test fun `restoring a repeat keeps draft changes without reading the source again`() {
        val source = finance.copy(info = "Coffee")
        val history = mock<GetFinanceByCategoryId> {
            onBlocking { execute(source.financeCategoryId) } doReturn listOf(source)
        }
        val draft = SavedStateHandle()
        fun open() = CreateFinanceViewModel(
            draft, setFinance, history, updateFinance, mock(), ratingPrompt, interstitialActions,
            entryAnalytics, duplicates, mock(), newEntry.copy(repeatFromId = source.id), EntrySource.MAIN,
        )
        val first = open()
        val loaded = CountDownLatch(1)
        val observer = Observer<CreateFinanceViewModel.OriginalState> {
            if (it == CreateFinanceViewModel.OriginalState.READY) loaded.countDown()
        }
        first.originalState.observeForever(observer)
        try {
            assertTrue(loaded.await(5, TimeUnit.SECONDS))
        } finally {
            first.originalState.removeObserver(observer)
        }
        assertEquals(source.sum, first.parsedAmount())
        assertEquals(source.info, first.comment)
        first.changeAmount("")
        first.changeComment("Tea")
        first.changeCurrency("USD")
        val restored = open()
        assertEquals(CreateFinanceViewModel.OriginalState.READY, restored.originalState.value)
        assertEquals("", restored.amount)
        assertEquals("Tea", restored.comment)
        assertEquals("USD", restored.currency)
        verifyNoInteractions(setFinance, updateFinance)
    }

    @Test fun `failed edit remains retryable and reports success only after retry succeeds`() {
        val loaded = CountDownLatch(1)
        val getFinances = mock<GetFinanceByCategoryId> {
            onBlocking { execute(finance.financeCategoryId) } doReturn listOf(finance)
        }
        val edit = newEntry.copy(day = LedgerDate.fromDate(finance.date), financeId = finance.id)
        vm = CreateFinanceViewModel(
            saved, setFinance, getFinances, updateFinance, mock(), ratingPrompt, interstitialActions,
            entryAnalytics, duplicates, mock(), edit, EntrySource.MAIN,
        )
        val observer = Observer<CreateFinanceViewModel.OriginalState> {
            if (it == CreateFinanceViewModel.OriginalState.READY) loaded.countDown()
        }
        vm.originalState.observeForever(observer)
        try {
            assertTrue(loaded.await(5, TimeUnit.SECONDS))
        } finally {
            vm.originalState.removeObserver(observer)
        }
        vm.changeAmount("15")
        doThrow(IllegalStateException("database unavailable")).whenever(updateFinance).execute(any())
        awaitState(CreateFinanceViewModel.SaveState.ERROR) { vm.save() }
        verify(ratingPrompt, never()).recordSave()
        verify(interstitialActions, never()).recordAction()
        doNothing().whenever(updateFinance).execute(any())
        awaitState(CreateFinanceViewModel.SaveState.SAVED) { vm.save() }
        verify(updateFinance, times(2)).execute(finance.copy(sum = "15".toBigDecimal()))
        verify(ratingPrompt).recordSave()
        verify(interstitialActions).recordAction()
        assertTrue(events.isEmpty())
    }

    @Test fun `missing edit never creates a new entry`() {
        val getFinances = mock<GetFinanceByCategoryId> {
            onBlocking { execute(newEntry.categoryId) } doReturn emptyList()
        }
        val edit = newEntry.copy(financeId = finance.id)
        vm = CreateFinanceViewModel(
            saved, setFinance, getFinances, updateFinance, mock(), ratingPrompt, interstitialActions,
            entryAnalytics, duplicates, mock(), edit, EntrySource.MAIN,
        )
        val missing = CountDownLatch(1)
        val observer = Observer<CreateFinanceViewModel.OriginalState> {
            if (it == CreateFinanceViewModel.OriginalState.MISSING) missing.countDown()
        }
        vm.originalState.observeForever(observer)
        try {
            assertTrue(missing.await(5, TimeUnit.SECONDS))
            vm.save()
            verifyNoInteractions(setFinance, updateFinance)
        } finally {
            vm.originalState.removeObserver(observer)
        }
    }
}
