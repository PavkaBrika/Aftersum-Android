package com.breckneck.debtbook.app

import android.util.Log
import com.breckneck.debtbook.BuildConfig
import io.appmetrica.analytics.AppMetrica
import javax.inject.Inject
import javax.inject.Singleton

internal enum class GoalMovementKind(val eventValue: String) {
    DEPOSIT("deposit"),
    WITHDRAWAL("withdrawal"),
}

@Singleton
class SavedOperationAnalytics internal constructor(
    private val enabled: Boolean,
    private val reportEvent: (String, Map<String, String>?) -> Unit,
) {
    @Inject
    constructor() : this(
        enabled = BuildConfig.APPMETRICA_API_KEY.isNotEmpty(),
        reportEvent = { name, parameters ->
            if (parameters == null) AppMetrica.reportEvent(name)
            else AppMetrica.reportEvent(name, parameters)
        },
    )

    internal fun goalMovementSaved(kind: GoalMovementKind) =
        report("goal_movement_saved", mapOf("kind" to kind.eventValue))

    internal fun debtRepaymentSaved() = report("debt_repayment_saved")

    private fun report(name: String, parameters: Map<String, String>? = null) {
        if (!enabled) return
        try {
            reportEvent(name, parameters)
        } catch (_: Exception) {
            Log.w("SavedOperationAnalytics", "Unable to report $name")
        }
    }
}
