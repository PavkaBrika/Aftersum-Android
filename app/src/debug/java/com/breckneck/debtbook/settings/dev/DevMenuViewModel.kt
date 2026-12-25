package com.breckneck.debtbook.settings.dev

import android.app.Application
import android.content.Context
import android.util.Log
import androidx.core.content.edit
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.room.withTransaction
import com.breckneck.debtbook.R
import com.breckneck.debtbook.app.App
import com.breckneck.debtbook.core.InlineAdMode
import com.breckneck.debtbook.core.inlineAdMode
import com.breckneck.debtbook.core.onboarding.devOnboardingReplayPending
import com.breckneck.debtbook.core.onboarding.scheduleDevOnboardingReplay
import com.breckneck.debtbook.debt.DebtUpgradeGuidance
import com.breckneck.debtbook.finance.main.FINANCE_FEED_INTERVAL
import com.breckneck.debtbook.finance.main.LAST_FINANCE_ENTRY_DIRECTION
import com.breckneck.debtbook.settings.ads.RemoveAdsPurchase
import com.breckneck.deptbook.domain.model.AppDataLists
import com.breckneck.deptbook.domain.model.DebtDomain
import com.breckneck.deptbook.domain.model.HumanDomain
import com.breckneck.deptbook.domain.usecase.AppData.ReplaceAllAppData
import com.breckneck.deptbook.domain.usecase.Settings.GetDefaultCurrency
import com.breckneck.deptbook.domain.usecase.Settings.SetFinanceCurrency
import dagger.hilt.android.lifecycle.HiltViewModel
import database.AppDataBase
import java.io.IOException
import java.math.BigDecimal
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal enum class DemoDataStatus { REPLACING, REPLACED, FAILED }

internal enum class ClearRecordsStatus { CLEARING, CLEARED, FAILED }

internal enum class ReportDataStatus { ADDING, ADDED, ALREADY_ADDED, FAILED }

internal enum class TestPurchaseResetStatus { RESETTING, RESET, FAILED }

@HiltViewModel
internal class DevMenuViewModel @Inject constructor(
    application: Application,
    private val replaceAllAppData: ReplaceAllAppData,
    private val getDefaultCurrency: GetDefaultCurrency,
    private val setFinanceCurrency: SetFinanceCurrency,
    private val reportData: ReportTestData,
    private val guidance: DebtUpgradeGuidance,
    private val purchase: RemoveAdsPurchase,
) : ViewModel() {
    private val app = application as App
    val testAdsEnabled = app.testAdsEnabled
    val maxAdStage = app.debugMaxAdStage
    private val _inlineAdMode = MutableStateFlow(app.inlineAdMode)
    val inlineAdMode = _inlineAdMode.asStateFlow()
    val entryAnalytics = app.entryAnalytics
    val adRemovalBannerEnabled = app.debugAdRemovalBannerEnabled
    val interstitialPaywallEnabled = app.debugInterstitialPaywallEnabled
    private val _demoDataStatus = MutableStateFlow<DemoDataStatus?>(null)
    val demoDataStatus = _demoDataStatus.asStateFlow()
    private val _reportDataStatus = MutableStateFlow<ReportDataStatus?>(null)
    val reportDataStatus = _reportDataStatus.asStateFlow()
    private val _clearRecordsStatus = MutableStateFlow<ClearRecordsStatus?>(null)
    val clearRecordsStatus = _clearRecordsStatus.asStateFlow()
    private val _replayPending = MutableStateFlow(app.devOnboardingReplayPending)
    val replayPending = _replayPending.asStateFlow()
    private val changingData: Boolean
        get() = _demoDataStatus.value == DemoDataStatus.REPLACING ||
            _reportDataStatus.value == ReportDataStatus.ADDING || _clearRecordsStatus.value == ClearRecordsStatus.CLEARING
    val canResetTestPurchase = purchase.available
    private val _resetStatus = MutableStateFlow<TestPurchaseResetStatus?>(null)
    val resetStatus = _resetStatus.asStateFlow()

    fun setTestAdsEnabled(enabled: Boolean) = app.setTestAdsEnabled(enabled)

    fun setMaxAdStage(enabled: Boolean) = app.setDebugMaxAdStage(enabled)

    fun selectInlineAdMode(mode: InlineAdMode) {
        if (mode == _inlineAdMode.value) return
        app.inlineAdMode = mode
        _inlineAdMode.value = mode
        entryAnalytics.actionPressed(mode.action)
    }

    fun setAdRemovalBannerEnabled(enabled: Boolean) = app.setDebugAdRemovalBannerEnabled(enabled)

    fun setInterstitialPaywallEnabled(enabled: Boolean) = app.setDebugInterstitialPaywallEnabled(enabled)

    fun resetTestPurchase() {
        if (!canResetTestPurchase || _resetStatus.value == TestPurchaseResetStatus.RESETTING) return
        _resetStatus.value = TestPurchaseResetStatus.RESETTING
        viewModelScope.launch {
            try {
                purchase.resetTestPurchase()
                app.setTestAdsEnabled(true)
                _resetStatus.value = TestPurchaseResetStatus.RESET
            } catch (_: IOException) {
                _resetStatus.value = TestPurchaseResetStatus.FAILED
            }
        }
    }

    fun replaceWithDemoData() {
        if (changingData) return
        _demoDataStatus.value = DemoDataStatus.REPLACING
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) { replaceAllAppData.execute(demoData()) }
                _reportDataStatus.value = null
                _clearRecordsStatus.value = null
                _demoDataStatus.value = DemoDataStatus.REPLACED
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                Log.e("DevMenu", "Could not replace demo data", error)
                _demoDataStatus.value = DemoDataStatus.FAILED
            }
        }
    }

    fun addReportData() {
        if (changingData) return
        _reportDataStatus.value = ReportDataStatus.ADDING
        viewModelScope.launch {
            try {
                val added = withContext(Dispatchers.IO) { reportData.add() }
                if (added) _clearRecordsStatus.value = null
                _reportDataStatus.value = if (added) ReportDataStatus.ADDED else ReportDataStatus.ALREADY_ADDED
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Log.e("DevMenu", "Could not add report test data", error)
                _reportDataStatus.value = ReportDataStatus.FAILED
            }
        }
    }

    fun replayOnboardingOnNextLaunch() {
        app.scheduleDevOnboardingReplay()
        _replayPending.value = true
    }

    fun clearRecords() {
        if (changingData) return
        _clearRecordsStatus.value = ClearRecordsStatus.CLEARING
        viewModelScope.launch {
            try {
                val database = AppDataBase(app)
                database.withTransaction {
                    with(database.appDao()) {
                        deleteAllFinances()
                        deleteAllDebts()
                        deleteAllHumans() // Also deletes each person's journal entries.
                        deleteAllGoalDeposits()
                        deleteAllGoals()
                    }
                }
                app.onboarding.resetSectionHints()
                app.getSharedPreferences("shared_prefs_settings", Context.MODE_PRIVATE).edit {
                    remove(FINANCE_FEED_INTERVAL)
                    remove(LAST_FINANCE_ENTRY_DIRECTION)
                }
                setFinanceCurrency.execute(getDefaultCurrency.execute())
                _demoDataStatus.value = null
                _reportDataStatus.value = null
                _clearRecordsStatus.value = ClearRecordsStatus.CLEARED
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Log.e("DevMenu", "Could not clear records", error)
                _clearRecordsStatus.value = ClearRecordsStatus.FAILED
            }
        }
    }

    fun replayUpgradeGuidance() = guidance.replayOnNextVisit()

    private fun demoData(): AppDataLists {
        val currency = getDefaultCurrency.execute()
        val otherCurrency = if (currency == "EUR") "USD" else "EUR"
        val debts = listOf(
            // The older app stored these movements without loan or repayment metadata.
            DebtDomain(1, 18000.toBigDecimal(), 1, app.getString(R.string.dev_demo_sale), "2024-04-05"),
            DebtDomain(2, (-3200).toBigDecimal(), 1, app.getString(R.string.dev_demo_supplies), "2024-04-07"),
            DebtDomain(3, 5400.toBigDecimal(), 1, app.getString(R.string.dev_demo_order), "2024-04-12"),
            DebtDomain(4, 3000.toBigDecimal(), 1, null, "2025-01-10", recordedAsLoan = true),
            DebtDomain(5, (-1000).toBigDecimal(), 1, null, "2025-01-18",
                repaymentOfId = 4, operationId = "demo-partial-repayment"),
            DebtDomain(6, (-150).toBigDecimal(), 2, app.getString(R.string.dev_demo_supplies), "2024-05-03"),
        )
        val people = listOf(
            HumanDomain(1, app.getString(R.string.dev_demo_store), debts.filter { it.idHuman == 1 }.sumOf { it.sum },
                currency, openingAdjustment = BigDecimal.ZERO),
            HumanDomain(2, app.getString(R.string.dev_demo_supplier), debts.last().sum,
                otherCurrency, openingAdjustment = BigDecimal.ZERO),
        )
        return AppDataLists(
            humanList = people,
            debtList = debts,
            financeList = emptyList(),
            financeCategoryList = emptyList(),
            goalList = emptyList(),
            goalDepositList = emptyList(),
        )
    }
}
