package com.breckneck.debtbook.settings.dev

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.breckneck.debtbook.R
import com.breckneck.debtbook.app.EntryAction
import com.breckneck.debtbook.core.AdPromotionStatus
import com.breckneck.debtbook.core.InlineAdMode
import com.breckneck.debtbook.core.navigation.RouteBackHandler
import com.breckneck.debtbook.core.ui.components.BubbleButton
import com.breckneck.debtbook.core.ui.components.BubbleDirectionTabs
import com.breckneck.debtbook.core.ui.components.BubbleGroup
import com.breckneck.debtbook.core.ui.components.BubbleScaffold
import com.breckneck.debtbook.core.ui.components.BubbleSectionTitle
import com.breckneck.debtbook.core.ui.components.BubbleTopBar
import com.breckneck.debtbook.core.ui.components.MaxFirstTextAutoSize
import com.breckneck.debtbook.core.ui.theme.bubbleColors
import com.breckneck.debtbook.settings.SettingsRow
import com.breckneck.debtbook.settings.main.settingsActionExposure
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive

@Composable
internal fun DevMenuRow(onClick: () -> Unit) {
    SettingsRow(stringResource(R.string.dev_menu), onClick = onClick)
}

private enum class DataChange { REPLACE, CLEAR }

@Composable
internal fun DevMenuScreen(
    vm: DevMenuViewModel,
    hostInsets: PaddingValues,
    onBack: () -> Unit,
    readAdPromotionStatus: () -> AdPromotionStatus,
    onPreviewReminders: () -> Unit,
    onShowPaywall: () -> Unit,
    onShowPurchaseScreen: () -> Unit,
    onReplay: () -> Unit,
) {
    val adsEnabled by vm.testAdsEnabled.collectAsStateWithLifecycle()
    val maxStage by vm.maxAdStage.collectAsStateWithLifecycle()
    val bannerEnabled by vm.adRemovalBannerEnabled.collectAsStateWithLifecycle()
    val interstitialPaywallEnabled by vm.interstitialPaywallEnabled.collectAsStateWithLifecycle()
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var adStatus by remember { mutableStateOf(readAdPromotionStatus()) }
    LaunchedEffect(lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (isActive) {
                adStatus = readAdPromotionStatus()
                delay(1_000)
            }
        }
    }
    val status by vm.demoDataStatus.collectAsStateWithLifecycle()
    val reportStatus by vm.reportDataStatus.collectAsStateWithLifecycle()
    val resetStatus by vm.resetStatus.collectAsStateWithLifecycle()
    val clearStatus by vm.clearRecordsStatus.collectAsStateWithLifecycle()
    val replayPending by vm.replayPending.collectAsStateWithLifecycle()
    val changingData = status == DemoDataStatus.REPLACING || reportStatus == ReportDataStatus.ADDING ||
        clearStatus == ClearRecordsStatus.CLEARING
    var confirmDataChange by rememberSaveable { mutableStateOf<DataChange?>(null) }
    var confirmReset by rememberSaveable { mutableStateOf(false) }
    val colors = bubbleColors()
    val demoDetail = when (status) {
        null -> R.string.dev_demo_data_detail
        DemoDataStatus.REPLACING -> R.string.dev_demo_data_replacing
        DemoDataStatus.REPLACED -> R.string.dev_demo_data_replaced
        DemoDataStatus.FAILED -> R.string.dev_demo_data_failed
    }
    val reportDetail = when (reportStatus) {
        null -> R.string.dev_report_data_detail
        ReportDataStatus.ADDING -> R.string.dev_report_data_adding
        ReportDataStatus.ADDED -> R.string.dev_report_data_added
        ReportDataStatus.ALREADY_ADDED -> R.string.dev_report_data_already_added
        ReportDataStatus.FAILED -> R.string.dev_demo_data_failed
    }
    val clearDetail = when (clearStatus) {
        null -> null
        ClearRecordsStatus.CLEARING -> R.string.dev_clear_records_clearing
        ClearRecordsStatus.CLEARED -> R.string.dev_clear_records_done
        ClearRecordsStatus.FAILED -> R.string.dev_clear_records_failed
    }
    val purchaseDetail = when (resetStatus) {
        null -> if (vm.canResetTestPurchase) R.string.dev_test_purchase_detail else R.string.dev_purchase_unavailable
        TestPurchaseResetStatus.RESETTING -> R.string.dev_test_purchase_resetting
        TestPurchaseResetStatus.RESET -> R.string.dev_test_purchase_reset
        TestPurchaseResetStatus.FAILED -> R.string.dev_test_purchase_failed
    }

    RouteBackHandler(enabled = changingData) {}
    BubbleScaffold(
        hostInsets = hostInsets,
        topBar = { BubbleTopBar(stringResource(R.string.dev_menu), onBack, hostInsets, backEnabled = !changingData) },
    ) { padding ->
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(padding),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            BubbleGroup {
                SettingsRow(stringResource(R.string.dev_preview), enabled = !changingData, onClick = onPreviewReminders)
            }
            BubbleSectionTitle(stringResource(R.string.dev_ads_section))
            BubbleGroup {
                SettingsRow(
                    stringResource(R.string.dev_test_ads),
                    detail = stringResource(R.string.dev_test_ads_purchase_hint),
                    checked = adsEnabled,
                ) {
                    vm.setTestAdsEnabled(!adsEnabled)
                }
                HorizontalDivider(color = colors.border)
                Box(Modifier.settingsActionExposure(vm.entryAnalytics, EntryAction.TOGGLE_MAX_AD_STAGE)) {
                    SettingsRow(
                        stringResource(R.string.dev_max_ad_stage),
                        detail = stringResource(R.string.dev_max_ad_stage_hint),
                        checked = maxStage,
                    ) {
                        vm.entryAnalytics.actionPressed(EntryAction.TOGGLE_MAX_AD_STAGE)
                        vm.setMaxAdStage(!maxStage)
                    }
                }
                HorizontalDivider(color = colors.border)
                SettingsRow(
                    stringResource(R.string.dev_inline_format),
                    supportingContent = { InlineAdSelector(vm) },
                )
                HorizontalDivider(color = colors.border)
                SettingsRow(stringResource(R.string.dev_show_paywall), onClick = onShowPaywall)
                HorizontalDivider(color = colors.border)
                SettingsRow(
                    stringResource(R.string.dev_ad_removal_banner),
                    checked = bannerEnabled,
                ) { vm.setAdRemovalBannerEnabled(!bannerEnabled) }
                HorizontalDivider(color = colors.border)
                SettingsRow(
                    stringResource(R.string.dev_interstitial_paywall),
                    detail = stringResource(R.string.dev_interstitial_paywall_detail),
                    checked = interstitialPaywallEnabled,
                ) { vm.setInterstitialPaywallEnabled(!interstitialPaywallEnabled) }
                AdPromotionStatusRows(adStatus, bannerEnabled, interstitialPaywallEnabled)
            }
            BubbleSectionTitle(stringResource(R.string.dev_purchases_section))
            BubbleGroup {
                SettingsRow(
                    stringResource(R.string.dev_test_purchase),
                    detail = stringResource(purchaseDetail),
                    enabled = vm.canResetTestPurchase && resetStatus != TestPurchaseResetStatus.RESETTING,
                ) { confirmReset = true }
                HorizontalDivider(color = colors.border)
                SettingsRow(
                    stringResource(R.string.dev_show_purchase_screen),
                    enabled = vm.canResetTestPurchase && resetStatus != TestPurchaseResetStatus.RESETTING,
                    onClick = onShowPurchaseScreen,
                )
            }
            BubbleSectionTitle(stringResource(R.string.dev_other_section))
            BubbleGroup {
                SettingsRow(stringResource(R.string.dev_demo_data), detail = stringResource(demoDetail),
                    enabled = !changingData) { confirmDataChange = DataChange.REPLACE }
                HorizontalDivider(color = colors.border)
                SettingsRow(stringResource(R.string.dev_replay_upgrade),
                    detail = stringResource(R.string.dev_replay_upgrade_detail), enabled = !changingData, onClick = onReplay)
                HorizontalDivider(color = colors.border)
                SettingsRow(
                    stringResource(R.string.dev_report_data), detail = stringResource(reportDetail),
                    enabled = !changingData, onClick = vm::addReportData,
                )
                HorizontalDivider(color = colors.border)
                SettingsRow(
                    stringResource(R.string.dev_replay_onboarding),
                    detail = if (replayPending) stringResource(R.string.dev_replay_onboarding_scheduled) else null,
                    enabled = !replayPending && !changingData,
                    onClick = vm::replayOnboardingOnNextLaunch,
                )
                HorizontalDivider(color = colors.border)
                SettingsRow(
                    stringResource(R.string.dev_clear_records),
                    detail = clearDetail?.let { stringResource(it) },
                    enabled = !changingData,
                ) { confirmDataChange = DataChange.CLEAR }
            }
        }
    }

    if (confirmReset) {
        AlertDialog(
            onDismissRequest = { confirmReset = false },
            title = { Text(stringResource(R.string.dev_test_purchase)) },
            text = { Text(stringResource(R.string.dev_test_purchase_message)) },
            confirmButton = {
                BubbleButton(onClick = {
                    confirmReset = false
                    vm.resetTestPurchase()
                }) { Text(stringResource(R.string.dev_test_purchase_confirm)) }
            },
            dismissButton = {
                TextButton(onClick = { confirmReset = false }) { Text(stringResource(R.string.cancel)) }
            },
        )
    }

    confirmDataChange?.let { change ->
        val clearing = change == DataChange.CLEAR
        val title = if (clearing) R.string.dev_clear_records else R.string.dev_demo_data
        val message = if (clearing) R.string.dev_clear_records_message else R.string.dev_replace_message
        val confirm = if (clearing) R.string.delete else R.string.dev_replace_confirm
        AlertDialog(
            onDismissRequest = { confirmDataChange = null },
            title = { Text(stringResource(title)) },
            text = { Text(stringResource(message)) },
            confirmButton = {
                TextButton(onClick = {
                    confirmDataChange = null
                    if (clearing) vm.clearRecords() else vm.replaceWithDemoData()
                }) { Text(stringResource(confirm), color = colors.danger) }
            },
            dismissButton = {
                TextButton(onClick = { confirmDataChange = null }) { Text(stringResource(R.string.cancel)) }
            },
        )
    }
}

@Composable
private fun InlineAdSelector(vm: DevMenuViewModel) {
    val selected by vm.inlineAdMode.collectAsStateWithLifecycle()
    val colors = bubbleColors()
    BubbleDirectionTabs(
        directions = InlineAdMode.entries,
        selected = selected,
        indicatorColor = colors.ink,
        enabled = true,
        onSelect = vm::selectInlineAdMode,
    ) { mode, active ->
        Text(
            stringResource(mode.label),
            modifier = Modifier.settingsActionExposure(vm.entryAnalytics, mode.action)
                .padding(horizontal = 3.dp, vertical = 6.dp),
            maxLines = 1,
            autoSize = MaxFirstTextAutoSize(9.sp, 14.sp),
            color = if (active) colors.paper else colors.muted,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
            textAlign = TextAlign.Center,
        )
    }
}
