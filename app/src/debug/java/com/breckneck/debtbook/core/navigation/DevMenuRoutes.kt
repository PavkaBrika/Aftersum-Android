package com.breckneck.debtbook.core.navigation

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.Composable
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import com.breckneck.debtbook.core.MainActivity
import com.breckneck.debtbook.core.planning.PlanScreen
import com.breckneck.debtbook.core.planning.PlanTracking
import com.breckneck.debtbook.settings.ads.PaywallPlacement
import com.breckneck.debtbook.settings.dev.ClearRecordsStatus
import com.breckneck.debtbook.settings.dev.DevMenuRow
import com.breckneck.debtbook.settings.dev.DevMenuScreen
import com.breckneck.debtbook.settings.dev.DevMenuViewModel
import com.breckneck.debtbook.reminders.ReminderPreviewScreen
import kotlinx.serialization.Serializable

@Serializable
private data object DevMenu

@Serializable
private data object ReminderPreview

internal fun Destination.devMenuRow(): @Composable () -> Unit = {
    DevMenuRow { open(DevMenu) }
}

internal fun NavGraphBuilder.devMenuDestination(
    nav: NavHostController,
    insets: @Composable () -> PaddingValues,
    activity: MainActivity,
) {
    destination<ReminderPreview>(nav) {
        ReminderPreviewScreen(activity, insets(), ::back)
    }
    destination<DevMenu>(nav) {
        val vm = hiltViewModel<DevMenuViewModel>(entry)
        WhileResumed {
            vm.clearRecordsStatus.collect { status ->
                if (status == ClearRecordsStatus.CLEARED) nav.clearBackStack<Finances>()
            }
        }
        PlanTracking(PlanScreen.DEV_MENU) {
            DevMenuScreen(
                vm, insets(), ::back,
                readAdPromotionStatus = activity::adPromotionStatus,
                onPreviewReminders = { open(ReminderPreview) },
                onShowPaywall = { open(RemoveAdsPaywall(PaywallPlacement.Settings)) },
                onShowPlus = { open(Plus(preview = true)) },
                onShowPurchaseScreen = { open(RemoveAds(placement = PaywallPlacement.Settings)) },
                onReplay = {
                    if (isCurrent) {
                        vm.replayUpgradeGuidance()
                        nav.popBackStack()
                        nav.selectTab(MainTab.DEBTS)
                    }
                },
            )
        }
    }
}
