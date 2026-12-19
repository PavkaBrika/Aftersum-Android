package com.breckneck.debtbook.settings.features

import androidx.annotation.StringRes
import com.breckneck.debtbook.R
import com.breckneck.debtbook.core.planning.PlanAction

/** Published Android terms on 18 December 2026. Update features_checked when rechecking the links. */
internal enum class ComparedApp(
    val title: String,
    val url: String,
    @param:StringRes val note: Int,
    val choose: PlanAction,
    val source: PlanAction,
) {
    COINKEEPER("CoinKeeper", "https://coinkeeper.me/", R.string.features_note_coin,
        PlanAction.COMPARE_COINKEEPER, PlanAction.SOURCE_COINKEEPER),
    MONEY_PLANNER("Money Planner", "https://www.moneyplanner.app/premium", R.string.features_note_money,
        PlanAction.COMPARE_MONEY_PLANNER, PlanAction.SOURCE_MONEY_PLANNER),
    SPENDEE("Spendee", "https://www.spendee.com/pricing/", R.string.features_note_spendee,
        PlanAction.COMPARE_SPENDEE, PlanAction.SOURCE_SPENDEE),
    BAKI_FAST("Baki Fast", "https://bakifast.com/ru/pricing/", R.string.features_note_baki,
        PlanAction.COMPARE_BAKI_FAST, PlanAction.SOURCE_BAKI_FAST),
    AFFORDLY("Affordly", "https://play.google.com/store/apps/details?id=app.affordly.android", R.string.features_note_affordly,
        PlanAction.COMPARE_AFFORDLY, PlanAction.SOURCE_AFFORDLY),
    WALLY("Wally", "https://www.watch-my-wallet.com/ru/", R.string.features_note_wally,
        PlanAction.COMPARE_WALLY, PlanAction.SOURCE_WALLY),
}

internal enum class ComparedFeature(
    @param:StringRes val label: Int,
    @param:StringRes val inAftersum: Int = R.string.features_free,
) {
    DEBT(R.string.features_debt),
    CATEGORIES(R.string.features_categories),
    CATEGORY_LIMITS(R.string.features_limits_category),
    MULTIPLE_LIMITS(R.string.features_limits_many),
    PIN(R.string.features_pin),
    IMPORT(R.string.features_bank, R.string.features_missing),
    EXPORT(R.string.features_export, R.string.features_missing),
    MONTHS(R.string.features_months),
    MANUAL(R.string.features_manual),
    NOTIFICATIONS(R.string.features_notifications, R.string.features_missing),
    SYNC(R.string.features_sync, R.string.features_missing),
    SHARED(R.string.features_shared, R.string.features_missing),
    BANK(R.string.features_connect, R.string.features_missing),
    QUEUE(R.string.features_queue),
    ALERTS(R.string.features_alerts),
    BACKUP(R.string.features_backup),
    GOALS(R.string.features_goals),
    PURCHASE(R.string.features_payday),
    RECEIPTS(R.string.features_receipts, R.string.features_missing),
    PERIODS(R.string.features_periods),
    AD_FREE(R.string.plus_feature_ads, R.string.features_once),
}

internal data class ComparisonRow(
    val app: ComparedApp,
    val feature: ComparedFeature,
    val paidPlan: String? = null,
    val highlighted: Boolean = false,
)

// Each claim lives in one row. Only explicit claims are displayed, never inferred from gaps.
private val comparisons = buildList {
    fun ComparedApp.row(feature: ComparedFeature, plan: String? = null, highlight: Boolean = false) {
        add(ComparisonRow(this, feature, plan, highlight))
    }
    with(ComparedApp.COINKEEPER) {
        row(ComparedFeature.DEBT, "Platinum", highlight = true)
        row(ComparedFeature.CATEGORIES, "Platinum", highlight = true)
        row(ComparedFeature.CATEGORY_LIMITS)
        row(ComparedFeature.PIN)
        row(ComparedFeature.IMPORT, "Platinum")
        row(ComparedFeature.EXPORT, "Platinum")
    }
    with(ComparedApp.SPENDEE) {
        row(ComparedFeature.MULTIPLE_LIMITS, "Plus", highlight = true)
        row(ComparedFeature.MANUAL)
        row(ComparedFeature.SYNC)
        row(ComparedFeature.SHARED, "Plus")
        row(ComparedFeature.BANK, "Premium")
    }
    with(ComparedApp.MONEY_PLANNER) {
        row(ComparedFeature.MONTHS, "Premium", highlight = true)
        row(ComparedFeature.PIN, "Premium")
        row(ComparedFeature.CATEGORY_LIMITS)
        row(ComparedFeature.MANUAL)
        row(ComparedFeature.NOTIFICATIONS, "Premium")
        row(ComparedFeature.EXPORT, "Premium")
    }
    with(ComparedApp.BAKI_FAST) {
        row(ComparedFeature.QUEUE, "Pro", highlight = true)
        row(ComparedFeature.ALERTS, "Pro")
        row(ComparedFeature.DEBT)
        row(ComparedFeature.BACKUP)
        row(ComparedFeature.SYNC, "Pro")
    }
    with(ComparedApp.AFFORDLY) {
        row(ComparedFeature.GOALS, "Pro", highlight = true)
        row(ComparedFeature.PURCHASE)
        row(ComparedFeature.CATEGORY_LIMITS)
        row(ComparedFeature.RECEIPTS, "Pro")
        row(ComparedFeature.AD_FREE, "Pro")
    }
    with(ComparedApp.WALLY) {
        row(ComparedFeature.DEBT)
        row(ComparedFeature.CATEGORY_LIMITS)
        row(ComparedFeature.PERIODS)
        row(ComparedFeature.NOTIFICATIONS)
        row(ComparedFeature.SYNC)
        row(ComparedFeature.AD_FREE)
    }
}

internal fun comparisonRows(app: ComparedApp?): List<ComparisonRow> =
    comparisons.filter { if (app == null) it.highlighted else it.app == app }
