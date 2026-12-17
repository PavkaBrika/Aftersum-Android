package com.breckneck.debtbook.core.viewmodel

import androidx.arch.core.executor.testing.InstantTaskExecutorRule
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.Observer
import androidx.lifecycle.SavedStateHandle
import com.breckneck.deptbook.domain.model.DebtDomain
import com.breckneck.deptbook.domain.model.HumanDomain
import com.breckneck.deptbook.domain.util.Filter
import java.util.concurrent.CountDownLatch
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import com.breckneck.debtbook.debt.main.DebtListBalance
import com.breckneck.debtbook.debt.DebtUpgradeGuidance
import com.breckneck.debtbook.debt.DebtUpgradeProgress
import com.breckneck.debtbook.debt.DebtUpgradeTopics
import com.breckneck.debtbook.debt.main.DebtViewModel
import com.breckneck.deptbook.domain.repository.DataTransaction
import com.breckneck.deptbook.domain.usecase.Debt.GetAllDebts
import com.breckneck.deptbook.domain.usecase.Human.GetAllHumansUseCase
import com.breckneck.deptbook.domain.usecase.Settings.GetDefaultCurrency
import com.breckneck.deptbook.domain.usecase.Settings.GetHumanOrder
import com.breckneck.deptbook.domain.usecase.Settings.SetHumanOrder
import com.breckneck.deptbook.domain.util.HumanOrderAttribute
import com.breckneck.deptbook.domain.util.ScreenState
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.job
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.mockito.Mockito
import org.mockito.kotlin.whenever

@OptIn(ExperimentalCoroutinesApi::class)
class DebtViewModelTest {
    private val models = mutableListOf<DebtViewModel>()

    @get:Rule
    val instantTaskRule = InstantTaskExecutorRule()

    private val getAllDebts = Mockito.mock(GetAllDebts::class.java)
    private val getAllHumansUseCase = Mockito.mock(GetAllHumansUseCase::class.java)
    private val getDefaultCurrency = Mockito.mock(GetDefaultCurrency::class.java)
    private val setHumanOrder = Mockito.mock(SetHumanOrder::class.java)
    private val getHumanOrder = Mockito.mock(GetHumanOrder::class.java)
    private val upgradeGuidance = Mockito.mock(DebtUpgradeGuidance::class.java)

    private lateinit var viewModel: DebtViewModel

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        whenever(getHumanOrder.execute()).thenReturn(Pair(HumanOrderAttribute.Sum, true))
        whenever(getDefaultCurrency.execute()).thenReturn("RUB")
        whenever(getAllHumansUseCase.execute()).thenReturn(emptyList())
        whenever(getAllHumansUseCase.journalTotals()).thenReturn(emptyMap())
        whenever(getAllDebts.execute()).thenReturn(emptyList())
        whenever(upgradeGuidance.progress).thenReturn(MutableStateFlow(null))
        viewModel = createViewModel()
    }

    private fun createViewModel(transaction: DataTransaction = object : DataTransaction {
        override fun <T> run(block: () -> T): T = block()
    }) = DebtViewModel(
        saved = SavedStateHandle(),
        getAllDebts = getAllDebts,
        transaction = transaction,
        getAllHumansUseCase = getAllHumansUseCase,
        getDefaultCurrency = getDefaultCurrency,
        getHumanOrder = getHumanOrder,
        setHumanOrder = setHumanOrder,
        upgradeGuidance = upgradeGuidance,
    ).also { models += it }

    @After
    fun tearDown() {
        runBlocking {
            models.forEach { it.viewModelScope.coroutineContext.job.cancelAndJoin() }
        }
        Mockito.reset(
            getAllHumansUseCase,
            getDefaultCurrency,
            setHumanOrder,
            getHumanOrder,
        )
        Dispatchers.resetMain()
    }

    @Test
    fun `people filters use the balance and open loans of each person with the same name`() {
        val legacy = HumanDomain(1, "Anna", 1000.toBigDecimal(), "RUB", openingAdjustment = 0.toBigDecimal())
        val opposite = legacy.copy(id = 2, sumDebt = 0.toBigDecimal())
        val adjustmentOnly = legacy.copy(id = 3, openingAdjustment = legacy.sumDebt)
        val mixed = legacy.copy(id = 4, sumDebt = (-190).toBigDecimal(), openingAdjustment = 10.toBigDecimal())
        val entry = DebtDomain(1, legacy.sumDebt, legacy.id, null, "2025-11-01")
        val lent = entry.copy(id = 2, idHuman = opposite.id, recordedAsLoan = true)
        val borrowed = lent.copy(id = 3, sum = -lent.sum)
        whenever(getAllHumansUseCase.execute()).thenReturn(listOf(legacy, opposite, adjustmentOnly, mixed))
        whenever(getAllDebts.execute()).thenReturn(listOf(entry, lent, borrowed,
            entry.copy(id = 4, idHuman = mixed.id, sum = (-200).toBigDecimal())))
        val loaded = CountDownLatch(1)
        val observer = Observer<List<HumanDomain>> { if (it.size == 4) loaded.countDown() }
        viewModel.resultedHumanList.observeForever(observer)
        try {
            viewModel.selectCurrency("RUB")
            viewModel.setListStateLoading()
            assertTrue(loaded.await(5, TimeUnit.SECONDS))
            viewModel.onSetHumanSort(Filter.POSITIVE, HumanOrderAttribute.Sum to true)
            assertEquals(setOf(legacy, adjustmentOnly, opposite), viewModel.resultedHumanList.value!!.toSet())
            viewModel.onSetHumanSort(Filter.NEGATIVE, HumanOrderAttribute.Sum to true)
            assertEquals(setOf(mixed, opposite), viewModel.resultedHumanList.value!!.toSet())
            viewModel.onSetHumanSort(Filter.ALL, HumanOrderAttribute.Sum to true)
            assertEquals(setOf(legacy, opposite, adjustmentOnly, mixed), viewModel.resultedHumanList.value!!.toSet())
        } finally {
            viewModel.resultedHumanList.removeObserver(observer)
        }
    }

    @Test
    fun `switching currency and order reuses the current balances including journal entries`() {
        val first = HumanDomain(4, "Anna", 100.toBigDecimal(), "EUR")
        val second = HumanDomain(2, "Paul", 50.toBigDecimal(), "EUR")
        val third = HumanDomain(3, "Ben", 40.toBigDecimal(), "RUB")
        whenever(getAllHumansUseCase.execute()).thenReturn(listOf(first, second, third))
        whenever(getAllHumansUseCase.journalTotals()).thenReturn(mapOf(first.id to (-125).toBigDecimal()))
        whenever(getAllDebts.execute()).thenReturn(listOf(
            DebtDomain(1, first.sumDebt, first.id, null, "2026-01-01", recordedAsLoan = true),
        ))
        val loaded = CountDownLatch(1)
        val observer = Observer<ScreenState> { if (it == ScreenState.SUCCESS) loaded.countDown() }
        viewModel.screenState.observeForever(observer)
        try {
            viewModel.setListStateLoading()
            assertTrue(loaded.await(5, TimeUnit.SECONDS))
            assertEquals(third.sumDebt, viewModel.balance.value?.total)
            viewModel.selectCurrency("EUR")
            assertEquals(DebtListBalance("EUR", 50.toBigDecimal(), (-25).toBigDecimal()), viewModel.balance.value)
            assertEquals(listOf(first, second), viewModel.resultedHumanList.value)
            viewModel.onSetHumanSort(Filter.POSITIVE, HumanOrderAttribute.Sum to true)
            assertEquals(listOf(second), viewModel.resultedHumanList.value)
            viewModel.onSetHumanSort(Filter.ALL, HumanOrderAttribute.Date to false)
            assertEquals(listOf(second, first), viewModel.resultedHumanList.value)
            viewModel.selectCurrency("RUB")
            assertEquals(third.sumDebt, viewModel.balance.value?.total)
            Mockito.verify(getAllDebts).execute()
        } finally {
            viewModel.screenState.removeObserver(observer)
        }
    }

    @Test
    fun `balance is published after the first read and retained until a refresh completes`() {
        val reads = LinkedBlockingQueue<CountDownLatch>()
        val vm = createViewModel(object : DataTransaction {
            override fun <T> run(block: () -> T): T {
                val proceed = CountDownLatch(1)
                reads.add(proceed)
                check(proceed.await(5, TimeUnit.SECONDS))
                return block()
            }
        })
        val published = LinkedBlockingQueue<DebtListBalance>()
        val observer = Observer<DebtListBalance> { published.add(it) }
        val loaded = CountDownLatch(1)
        val stateObserver = Observer<ScreenState> { if (it == ScreenState.SUCCESS) loaded.countDown() }
        vm.balance.observeForever(observer)
        vm.screenState.observeForever(stateObserver)
        try {
            vm.setListStateLoading()
            val firstRead = requireNotNull(reads.poll(5, TimeUnit.SECONDS))
            val lender = HumanDomain(1, "Anna", 400.toBigDecimal(), "RUB")
            val borrower = HumanDomain(2, "Paul", (-100).toBigDecimal(), "RUB")
            whenever(getAllHumansUseCase.execute()).thenReturn(listOf(lender, borrower))
            vm.onStartSearch()
            assertNull(vm.balance.value)
            assertEquals(ScreenState.LOADING, vm.screenState.value)
            vm.onStopSearch()
            firstRead.countDown()
            val first = requireNotNull(published.poll(5, TimeUnit.SECONDS))
            assertEquals("RUB", first.currency)
            assertEquals(400.toBigDecimal(), first.receivable)
            assertEquals((-100).toBigDecimal(), first.payable)
            assertEquals(300.toBigDecimal(), first.total)
            assertTrue(loaded.await(5, TimeUnit.SECONDS))

            vm.setListStateLoading()
            val refresh = requireNotNull(reads.poll(5, TimeUnit.SECONDS))
            assertEquals(first, vm.balance.value)
            assertEquals(ScreenState.SUCCESS, vm.screenState.value)
            assertNull(published.poll())
            whenever(getAllHumansUseCase.journalTotals()).thenReturn(
                mapOf(lender.id to (-550).toBigDecimal(), borrower.id to 125.toBigDecimal())
            )
            refresh.countDown()
            val updated = requireNotNull(published.poll(5, TimeUnit.SECONDS))
            assertEquals(25.toBigDecimal(), updated.receivable)
            assertEquals((-150).toBigDecimal(), updated.payable)
            assertEquals((-125).toBigDecimal(), updated.total)
        } finally {
            vm.balance.removeObserver(observer)
            vm.screenState.removeObserver(stateObserver)
        }
    }

    @Test
    fun `upgrade topics use recorded currencies and complete only after explicit valid selection`() {
        val person = HumanDomain(1, "Maria", "-75.40".toBigDecimal(), "EUR")
        val entry = DebtDomain(1, person.sumDebt, person.id, "Tickets", "2026-11-25")
        val topics = DebtUpgradeTopics(otherCurrencies = true, earlyEntries = true)
        whenever(getDefaultCurrency.execute()).thenReturn("USD")
        whenever(getAllHumansUseCase.execute()).thenReturn(listOf(person))
        whenever(getAllDebts.execute()).thenReturn(listOf(entry))
        whenever(upgradeGuidance.progress).thenReturn(MutableStateFlow(DebtUpgradeProgress(topics)))
        val model = createViewModel()
        val loaded = CountDownLatch(1)
        val observer = Observer<DebtUpgradeTopics?> { if (it != null) loaded.countDown() }
        model.availableUpgradeTopics.observeForever(observer)
        try {
            model.setListStateLoading()
            assertTrue(loaded.await(5, TimeUnit.SECONDS))
            assertTrue(model.resultedHumanList.value!!.isEmpty())
            assertEquals(listOf("USD", "EUR"), model.overviewCurrencies.value)
            model.onSetHumanSort(Filter.POSITIVE, HumanOrderAttribute.Sum to true)
            model.onStartSearch()
            model.setSearchQuery("No match")
            model.recordFirstDebtListVisit()
            Mockito.verify(upgradeGuidance).recordFirstVisit(topics)

            model.selectCurrencyFromPicker("USD")
            model.selectCurrency("EUR")
            assertEquals(DebtUpgradeTopics(earlyEntries = true), model.availableUpgradeTopics.value)
            model.selectCurrencyFromPicker("USD")
            Mockito.verify(upgradeGuidance, Mockito.never()).completeCurrencyHint()
            model.selectCurrencyFromPicker("EUR")
            Mockito.verify(upgradeGuidance).completeCurrencyHint()
        } finally {
            model.availableUpgradeTopics.removeObserver(observer)
        }
    }

    @Test
    fun `a picker restored before debts finish loading still acknowledges a valid choice`() {
        val proceed = CountDownLatch(1)
        val person = HumanDomain(1, "Maria", "-75.40".toBigDecimal(), "EUR")
        val topics = DebtUpgradeTopics(otherCurrencies = true)
        whenever(getDefaultCurrency.execute()).thenReturn("USD")
        whenever(getAllHumansUseCase.execute()).thenReturn(listOf(person))
        whenever(getAllDebts.execute()).thenReturn(
            listOf(DebtDomain(1, person.sumDebt, person.id, "Tickets", "2026-11-25", recordedAsLoan = true))
        )
        whenever(upgradeGuidance.progress).thenReturn(MutableStateFlow(DebtUpgradeProgress(topics)))
        val model = createViewModel(object : DataTransaction {
            override fun <T> run(block: () -> T): T {
                check(proceed.await(5, TimeUnit.SECONDS))
                return block()
            }
        })
        val loaded = CountDownLatch(1)
        val observer = Observer<DebtUpgradeTopics?> { if (it != null) loaded.countDown() }
        model.availableUpgradeTopics.observeForever(observer)
        try {
            model.setListStateLoading()
            model.selectCurrencyFromPicker("EUR")
            Mockito.verify(upgradeGuidance, Mockito.never()).completeCurrencyHint()
            proceed.countDown()
            assertTrue(loaded.await(5, TimeUnit.SECONDS))
            Mockito.verify(upgradeGuidance).completeCurrencyHint()
            assertEquals("EUR", model.balance.value?.currency)
        } finally {
            proceed.countDown()
            model.availableUpgradeTopics.removeObserver(observer)
        }
    }

    @Test
    fun `getHumanOrder should update humanOrder LiveData from use case`() {
        val expectedOrder = Pair(HumanOrderAttribute.Sum, true)
        Mockito.`when`(getHumanOrder.execute()).thenReturn(expectedOrder)

        viewModel.getHumanOrder()

        assertEquals(expectedOrder, viewModel.humanOrder.value)
    }

    @Test
    fun `getHumanOrder should update humanOrder with Date attribute`() {
        val expectedOrder = Pair(HumanOrderAttribute.Date, false)
        Mockito.`when`(getHumanOrder.execute()).thenReturn(expectedOrder)

        viewModel.getHumanOrder()

        assertEquals(expectedOrder, viewModel.humanOrder.value)
    }

    @Test
    fun `saveHumanOrder should delegate to setHumanOrder use case`() {
        val order = Pair(HumanOrderAttribute.Sum, false)
        viewModel.saveHumanOrder(order = order)
        Mockito.verify(setHumanOrder).execute(order = order)
    }

    @Test
    fun `setIsSearching should update isSearching LiveData`() {
        viewModel.setIsSearching(true)
        assertEquals(true, viewModel.isSearching.value)

        viewModel.setIsSearching(false)
        assertEquals(false, viewModel.isSearching.value)
    }

    @Test
    fun `onHumanSortDialogOpen should set isSortDialogOpened to true`() {
        viewModel.onHumanSortDialogOpen()
        assertEquals(true, viewModel.isSortDialogOpened.value)
    }

    @Test
    fun `onHumanSortDialogClose should set isSortDialogOpened to false`() {
        viewModel.onHumanSortDialogOpen()
        viewModel.onHumanSortDialogClose()
        assertEquals(false, viewModel.isSortDialogOpened.value)
    }
}
