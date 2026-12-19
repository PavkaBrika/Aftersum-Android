package com.breckneck.debtbook.settings.main

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.breckneck.debtbook.R
import com.breckneck.debtbook.core.navigation.PlusDemoNotice
import com.breckneck.debtbook.core.planning.*
import com.breckneck.debtbook.core.subscription.SubscriptionAccess
import com.breckneck.debtbook.core.ui.components.*
import com.breckneck.debtbook.settings.SettingsRow
import com.breckneck.deptbook.domain.usecase.Settings.GetDefaultCurrency
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject

@HiltViewModel
internal class SubscriptionToolsViewModel @Inject constructor(
    access: SubscriptionAccess,
    defaultCurrency: GetDefaultCurrency,
    private val saved: SavedStateHandle,
) : ViewModel() {
    val active = access.isActive
    val currency = saved.getStateFlow("toolsCurrency", defaultCurrency.execute())

    fun selectCurrency(code: String) { saved["toolsCurrency"] = code }
}

internal enum class SubscriptionTool(
    @param:StringRes val title: Int,
    @param:StringRes val detail: Int,
    val icon: ImageVector,
    val hasFreeAccess: Boolean = false,
    @param:StringRes val unlockedDetail: Int = detail,
) {
    LIMITS(
        R.string.limits_title, R.string.subscription_limits, Icons.Outlined.AccountBalanceWallet,
        hasFreeAccess = true, unlockedDetail = R.string.subscription_limits_active,
    ),
    COMPARISON(
        R.string.finance_comparison_title, R.string.subscription_changes, Icons.Outlined.PieChartOutline,
        hasFreeAccess = true, unlockedDetail = R.string.subscription_changes_active,
    ),
    ORDERS(
        R.string.orders_title, R.string.subscription_orders, Icons.Outlined.WorkOutline,
        hasFreeAccess = true, unlockedDetail = R.string.subscription_orders_active,
    ),
    PURCHASE(R.string.purchase_check, R.string.subscription_until_income, Icons.Outlined.Calculate),
    SPLIT(R.string.split_title, R.string.subscription_split, Icons.Outlined.Savings),
    CHECKS(R.string.loan_checks, R.string.subscription_checks, Icons.Outlined.EventAvailable),
}

@Composable
internal fun SubscriptionToolsScreen(
    vm: SubscriptionToolsViewModel,
    insets: PaddingValues,
    onBack: () -> Unit,
    chooseCurrency: (String) -> Unit,
    open: (SubscriptionTool, String) -> Unit,
) {
    val active by vm.active.collectAsStateWithLifecycle()
    val currency by vm.currency.collectAsStateWithLifecycle()
    val showPlus = LocalOpenPlus.current
    BubbleScaffold(
        hostInsets = insets,
        topBar = { BubbleTopBar(stringResource(R.string.subscription_tools), planClick(PlanAction.BACK, onBack), insets) },
    ) { padding ->
        LazyColumn(Modifier.fillMaxSize(), contentPadding = padding) {
            item {
                if (active) {
                    BubbleSectionTitle(stringResource(R.string.subscription_available))
                } else {
                    PlanHint(stringResource(R.string.subscription_unavailable))
                }
                BubbleButton(
                    planClick(PlanAction.OPEN_PLUS) { showPlus(PlusPlace.SETTINGS) },
                    Modifier.padding(vertical = 12.dp).fillMaxWidth().planExposure(PlanAction.OPEN_PLUS),
                ) {
                    Text(stringResource(if (active) R.string.plus_manage else R.string.plus_plans))
                }
                PlusDemoNotice()
                PlanCurrency(stringResource(R.string.subscription_currency), currency) { chooseCurrency(currency) }
            }
            for (free in listOf(true, false)) {
                val section = SubscriptionTool.entries.filter { it.hasFreeAccess == free }
                if (!active) item {
                    val heading = if (free) R.string.subscription_try else R.string.subscription_only
                    BubbleSectionTitle(stringResource(heading), Modifier.padding(bottom = 10.dp))
                }
                itemsIndexed(section, key = { _, tool -> tool.name }) { index, tool ->
                    val available = active || tool.hasFreeAccess
                    val action = when (tool) {
                        SubscriptionTool.PURCHASE -> PlanAction.OPEN_PURCHASE
                        SubscriptionTool.ORDERS -> PlanAction.OPEN_ORDERS
                        SubscriptionTool.LIMITS -> PlanAction.OPEN_LIMITS
                        SubscriptionTool.CHECKS -> PlanAction.OPEN_CHECKS
                        SubscriptionTool.COMPARISON -> PlanAction.OPEN_COMPARISON
                        SubscriptionTool.SPLIT -> PlanAction.OPEN_SPLIT
                    }
                    BubbleGroupedRow(index, section.size, Modifier.planExposure(action)) {
                        SettingsRow(
                            title = stringResource(tool.title),
                            detail = stringResource(if (active) tool.unlockedDetail else tool.detail),
                            leadingContent = { SettingsIcon(if (available) tool.icon else Icons.Outlined.Lock) },
                            onClick = planClick(action) {
                                if (available) open(tool, currency) else showPlus(PlusPlace.valueOf(tool.name))
                            },
                        )
                    }
                }
                item { Spacer(Modifier.height(14.dp)) }
            }
            item { PlanHint(stringResource(R.string.subscription_ads)) }
        }
    }
}
