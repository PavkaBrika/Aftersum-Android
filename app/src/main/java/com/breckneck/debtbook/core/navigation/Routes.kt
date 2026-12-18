package com.breckneck.debtbook.core.navigation

import com.breckneck.debtbook.settings.ads.PaywallPlacement
import com.breckneck.debtbook.settings.ads.PurchaseScreenReason
import com.breckneck.debtbook.core.planning.PlusPlace
import kotlinx.serialization.Serializable

internal enum class MainTab(val key: String, val route: Any, val persisted: Boolean = true) {
    OVERVIEW("overview", Overview),
    DEBTS("debts", Debts),
    FINANCES("finances", Finances),
    GOALS("goals", Goals),
    SETTINGS("settings", Settings, persisted = false),
}

@Serializable internal data object Overview
@Serializable internal data object Debts
@Serializable internal data class LoanChecks(val currency: String, val fromOverview: Boolean = false)
@Serializable internal data object Finances
@Serializable internal data object EntrySearch
@Serializable internal data class FinanceOrders(val currency: String, val orderId: Int = -1)
@Serializable internal data class FinanceLimits(val currency: String, val categoryId: Int = -1)
@Serializable internal data class PurchaseCheck(val currency: String, val categoryId: Int = -1)
@Serializable internal data class FinanceComparison(val currency: String, val weekly: Boolean = false)
@Serializable
internal data class FinanceAnalytics(
    val direction: String,
    val currency: String,
    val interval: String,
    val day: String,
    val endDay: String,
)

@Serializable internal data class FinanceCsvPreview(val uri: String)
@Serializable internal data object Goals
@Serializable internal data object SplitContribution
@Serializable internal data object Settings
@Serializable internal data class AftersumFeatures(val currency: String)
@Serializable internal data object SubscriptionTools
@Serializable internal data class Plus(val place: PlusPlace = PlusPlace.SETTINGS, val preview: Boolean = false)
@Serializable internal data object OnboardingWelcome
@Serializable internal data object OnboardingChoice
@Serializable internal data object OnboardingExample

@Serializable
internal data class DebtForm(
    val idHuman: Int = -1,
    val idDebt: Int = -1,
    val currency: String? = null,
    val date: String? = null,
    val name: String? = null,
    val info: String? = null,
    val sum: String? = null,
    val dueDayOnEdit: String? = null,
    val minuteOnEdit: Int = -1,
    val remindOnEdit: Boolean = false,
    val hasRepayments: Boolean = false,
    val canRemind: Boolean = true,
)

@Serializable
internal data class DebtPerson(
    val idHuman: Int = 0,
    val currency: String? = null,
    val name: String? = null,
    val newHuman: Boolean = false,
    val showSettledDebts: Boolean = false,
    val openDebtId: Int = -1,
)

@Serializable internal data class AllocateRepayment(val humanId: Int)
@Serializable internal data class EditDebtPerson(val idHuman: Int)

@Serializable
internal data class FinanceForm(
    val categoryState: String,
    val currency: String,
    val day: String,
    val categoryId: Int = -1,
    val financeId: Int = -1,
    val repeatFromId: Int = -1,
    val fromReminder: Boolean = false,
    val fromShortcut: Boolean = false,
)

@Serializable internal data class FinanceCategoryForm(val categoryState: String, val categoryId: Int = -1)

@Serializable
internal data class FinanceHistory(
    val categoryId: Int,
    val categoryName: String,
    val categoryState: String,
    val currency: String,
    val day: String,
    val interval: String,
    val endDay: String = day,
)

@Serializable internal data class GoalForm(val goalId: Int = -1)
@Serializable internal data class ReminderGoals(val book: String, val ids: String)
@Serializable internal data class GoalDetails(val goalId: Int)

@Serializable
internal data class Currencies(
    val selected: String,
    val available: List<String>? = null,
    val editingGoal: Boolean = false,
)

@Serializable internal data object DefaultCurrency
@Serializable internal data object Appearance
@Serializable internal data class RemoveAdsPaywall(val placement: PaywallPlacement)
@Serializable internal data class RemoveAds(
    val reason: PurchaseScreenReason = PurchaseScreenReason.Settings,
    val placement: PaywallPlacement? = null,
)
@Serializable internal data object AppSecurity
@Serializable internal data class PinManagement(val action: String)
@Serializable internal data object Backup

@Serializable internal data object Reminders
@Serializable internal data class ReminderEditor(val kind: String, val goalId: Int = 0)
