package com.breckneck.debtbook.finance.main

import android.content.Context
import android.content.SharedPreferences
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import com.breckneck.debtbook.finance.create.FinanceEntryResult
import com.breckneck.deptbook.domain.model.Finance
import com.breckneck.deptbook.domain.model.FinanceCategory
import com.breckneck.deptbook.domain.model.FinanceCategoryWithFinances
import com.breckneck.deptbook.domain.model.FinancePeriodEntries
import com.breckneck.deptbook.domain.usecase.FinanceCategory.GetAllCategoriesWithFinances
import com.breckneck.deptbook.domain.usecase.Settings.GetFinanceCurrency
import com.breckneck.deptbook.domain.util.FinanceCategoryState.EXPENSE
import com.breckneck.deptbook.domain.util.FinanceCategoryState.INCOME
import com.breckneck.deptbook.domain.util.FinanceInterval
import java.util.Date
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.job
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Before
import org.junit.Test
import org.mockito.kotlin.any
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever

@OptIn(ExperimentalCoroutinesApi::class)
class FinanceViewModelTest {
    private val day = "2026-12-16"
    private val currency = mock<GetFinanceCurrency>()
    private val entries = mock<GetAllCategoriesWithFinances>()
    private lateinit var vm: FinanceViewModel

    @Before fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        val editor = mock<SharedPreferences.Editor>()
        val prefs = mock<SharedPreferences> { on { edit() } doReturn editor }
        val context = mock<Context> { on { getSharedPreferences(any(), any()) } doReturn prefs }
        val saved = SavedStateHandle(mapOf("interval" to FinanceInterval.MONTH, "day" to day))
        whenever(currency.execute(any())).thenReturn("RUB")
        vm = FinanceViewModel(saved, context, currency, mock(), mock(), mock(), entries)
        refresh(day, "RUB", 300)
    }

    @After fun tearDown() = Dispatchers.resetMain()

    private fun refresh(date: String, code: String, vararg amounts: Int) {
        val category = FinanceCategory(1, "Taxi", EXPENSE, "#ffffff", 65)
        val rows = amounts.mapIndexed { i, amount ->
            Finance(i + 1, amount.toBigDecimal(), Date(), null, category.id, code, date)
        }.toMutableList()
        val group = FinanceCategoryWithFinances(category, financeList = rows)
        whenever(currency.execute(any())).thenReturn(code)
        whenever(entries.forPeriod(any())).thenReturn(FinancePeriodEntries(listOf(group), listOf(code)))
        vm.refresh()
        runBlocking { withTimeout(5000) { vm.viewModelScope.coroutineContext.job.children.toList().joinAll() } }
    }

    @Test fun savingInTheSameFeedKeepsRowsTotalsAndScrollKeyUntilRefresh() {
        val before = vm.summary.value
        assertEquals(300.toBigDecimal(), before.totalsFor(EXPENSE).total)
        vm.applyEntryResult(FinanceEntryResult(EXPENSE, day, "RUB"))
        assertSame(before, vm.summary.value)

        refresh(day, "RUB", 300, 17)
        val after = vm.summary.value
        assertEquals(before.resultVersion, after.resultVersion)
        assertEquals(null, after.direction)
        assertEquals(listOf(2, 1), after.selection.days.getValue(day).map { it.entry.id })
        assertEquals(317.toBigDecimal(), after.totalsFor(EXPENSE).total)
    }

    @Test fun labelsAndTotalsSwitchTogetherForAnotherPeriodAndCurrency() {
        val before = vm.summary.value
        val november = "2026-11-02"
        vm.applyEntryResult(FinanceEntryResult(EXPENSE, november, "EUR"))
        assertSame(before, vm.summary.value)
        refresh(november, "EUR", 19)
        val after = vm.summary.value
        assertEquals(november, after.period.day)
        assertEquals("EUR", after.currency)
        assertEquals(19.toBigDecimal(), after.totalsFor(EXPENSE).total)
    }

    @Test fun onlyChangingTheFilterReplacesThePagerAndIgnoresItsLastCallback() {
        val original = vm.summary.value.resultVersion
        vm.setDirection(EXPENSE, original)
        vm.applyEntryResult(FinanceEntryResult(EXPENSE, day, "RUB"))
        assertEquals(original, vm.summary.value.resultVersion)
        vm.applyEntryResult(FinanceEntryResult(INCOME, day, "RUB"))
        vm.setDirection(EXPENSE, original)
        assertEquals(INCOME, vm.summary.value.direction)
    }
}
