package com.breckneck.debtbook.settings.dev

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.breckneck.debtbook.R
import com.breckneck.debtbook.core.AdPromotionStatus
import com.breckneck.debtbook.core.navigation.RouteBackHandler
import com.breckneck.debtbook.core.ui.components.BubbleButton
import com.breckneck.debtbook.core.ui.components.BubbleGroup
import com.breckneck.debtbook.core.ui.components.BubbleScaffold
import com.breckneck.debtbook.core.ui.components.BubbleSectionTitle
import com.breckneck.debtbook.core.ui.components.BubbleTopBar
import com.breckneck.debtbook.core.ui.theme.bubbleColors
import com.breckneck.debtbook.settings.SettingsRow
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive

@Composable
internal fun DevMenuRow(onClick: () -> Unit) {
    HorizontalDivider(color = bubbleColors().border)
    SettingsRow(stringResource(R.string.dev_menu), onClick = onClick)
}

@Composable
internal fun DevMenuScreen(
    vm: DevMenuViewModel,
    hostInsets: PaddingValues,
    onBack: () -> Unit,
    readAdPromotionStatus: () -> AdPromotionStatus,
    onShowPaywall: () -> Unit,
    onReplay: () -> Unit,
) {
    val adsEnabled by vm.testAdsEnabled.collectAsStateWithLifecycle()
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
    val edgeStatus by vm.edgeDataStatus.collectAsStateWithLifecycle()
    val resetStatus by vm.resetStatus.collectAsStateWithLifecycle()
    val changingData = status == DemoDataStatus.REPLACING || edgeStatus == EdgeDataStatus.ADDING
    var confirmReplace by rememberSaveable { mutableStateOf(false) }
    var confirmReset by rememberSaveable { mutableStateOf(false) }
    val colors = bubbleColors()
    val demoDetail = when (status) {
        null -> R.string.dev_demo_data_detail
        DemoDataStatus.REPLACING -> R.string.dev_demo_data_replacing
        DemoDataStatus.REPLACED -> R.string.dev_demo_data_replaced
        DemoDataStatus.FAILED -> R.string.dev_demo_data_failed
    }
    val edgeDetail = when (edgeStatus) {
        null -> R.string.dev_edge_data_detail
        EdgeDataStatus.ADDING -> R.string.dev_edge_data_adding
        EdgeDataStatus.ADDED -> R.string.dev_edge_data_added
        EdgeDataStatus.ALREADY_ADDED -> R.string.dev_edge_data_already_added
        EdgeDataStatus.FAILED -> R.string.dev_demo_data_failed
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
            }
            BubbleSectionTitle(stringResource(R.string.dev_other_section))
            BubbleGroup {
                SettingsRow(stringResource(R.string.dev_demo_data), detail = stringResource(demoDetail),
                    enabled = !changingData) { confirmReplace = true }
                HorizontalDivider(color = colors.border)
                SettingsRow(stringResource(R.string.dev_replay_upgrade),
                    detail = stringResource(R.string.dev_replay_upgrade_detail), enabled = !changingData, onClick = onReplay)
                HorizontalDivider(color = colors.border)
                SettingsRow(
                    stringResource(R.string.dev_edge_data), detail = stringResource(edgeDetail),
                    enabled = !changingData, onClick = vm::addEdgeToEdgeData,
                )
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

    if (confirmReplace) {
        AlertDialog(
            onDismissRequest = { confirmReplace = false },
            title = { Text(stringResource(R.string.dev_demo_data)) },
            text = { Text(stringResource(R.string.dev_replace_message)) },
            confirmButton = {
                TextButton(onClick = {
                    confirmReplace = false
                    vm.replaceWithDemoData()
                }) { Text(stringResource(R.string.dev_replace_confirm), color = colors.danger) }
            },
            dismissButton = {
                TextButton(onClick = { confirmReplace = false }) { Text(stringResource(R.string.cancel)) }
            },
        )
    }
}
