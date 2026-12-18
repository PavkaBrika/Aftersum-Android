package com.breckneck.debtbook.finance.tools

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.SavedStateHandle
import androidx.navigation.toRoute
import com.breckneck.debtbook.R
import com.breckneck.debtbook.common.regionalDate
import com.breckneck.debtbook.core.navigation.PurchaseCheck
import com.breckneck.debtbook.core.planning.*
import com.breckneck.debtbook.core.subscription.SubscriptionAccess
import com.breckneck.debtbook.core.ui.components.*
import com.breckneck.debtbook.core.ui.theme.bubbleColors
import com.breckneck.debtbook.finance.FinanceDatePicker
import com.breckneck.debtbook.finance.financeMoney
import com.breckneck.deptbook.domain.model.DatedLoan
import com.breckneck.deptbook.domain.model.DebtBook
import com.breckneck.deptbook.domain.model.FinanceBook
import com.breckneck.deptbook.domain.model.LimitProgress
import com.breckneck.deptbook.domain.model.UntilIncome
import com.breckneck.deptbook.domain.model.dueBeforeIncome
import com.breckneck.deptbook.domain.repository.DataTransaction
import com.breckneck.deptbook.domain.repository.ExpenseLimitRepository
import com.breckneck.deptbook.domain.usecase.Debt.GetAllDebts
import com.breckneck.deptbook.domain.usecase.FinanceCategory.GetAllCategoriesWithFinances
import com.breckneck.deptbook.domain.usecase.Human.GetAllHumansUseCase
import com.breckneck.deptbook.domain.util.LedgerDate
import dagger.hilt.android.lifecycle.HiltViewModel
import java.math.BigDecimal
import javax.inject.Inject

internal data class PurchaseInputs(
    val today: String,
    val loans: List<DatedLoan> = emptyList(),
    val limits: List<LimitProgress> = emptyList(),
)

@HiltViewModel
internal class PurchaseCheckViewModel @Inject constructor(
    access: SubscriptionAccess,
    private val saved: SavedStateHandle,
    private val transaction: DataTransaction,
    private val people: GetAllHumansUseCase,
    private val debts: GetAllDebts,
    private val limits: ExpenseLimitRepository,
    private val categories: GetAllCategoriesWithFinances,
) : LedgerViewModel<PurchaseInputs>(access) {
    val route = saved.toRoute<PurchaseCheck>()
    val currency = saved.getStateFlow("currencyCode", route.currency)
    fun selectCurrency(code: String) { saved["currencyCode"] = code }

    override fun read(subscribed: Boolean): PurchaseInputs {
        val today = LedgerDate.today()
        if (!subscribed) return PurchaseInputs(today)
        val (persons, rows, plans) = transaction.run {
            val savedLimits = limits.limits()
            val groups = if (savedLimits.isEmpty()) emptyList() else categories.execute()
            Triple(people.execute(), debts.execute(), savedLimits to groups)
        }
        val (savedLimits, groups) = plans
        return PurchaseInputs(
            today, DebtBook(persons, rows).dated.filter { it.payable },
            FinanceBook(groups).progress(savedLimits, subscribed, today),
        )
    }
}

@Composable
internal fun PurchaseCheckScreen(
    vm: PurchaseCheckViewModel,
    insets: PaddingValues,
    onBack: () -> Unit,
    chooseCurrency: (String) -> Unit,
) {
    val currency by vm.currency.collectAsState()
    val state by vm.state.collectAsState()
    val data = state.data
    val title = stringResource(R.string.purchase_check)
    if (data == null || !state.subscribed) {
        LedgerScreen(title, insets, onBack, state, vm::refresh) {
            item { SubscriptionNote(R.string.purchase_locked) }
        }
        return
    }
    // These are local inputs only. Switching currency or leaving this destination starts a fresh check.
    key(currency) {
        val focus = LocalFocusManager.current
        val balance = rememberTextFieldState()
        val reserve = rememberTextFieldState()
        val price = rememberTextFieldState()
        var payday by rememberSaveable { mutableStateOf<String?>(null) }
        var picking by rememberSaveable { mutableStateOf(false) }
        val limits = remember(data, currency) { data.limits.filter { it.limit.currency == currency } }
        var categoryId by rememberSaveable {
            mutableStateOf(vm.route.categoryId.takeIf { it > 0 && vm.route.currency == currency })
        }
        val chosen = limits.find { it.category.id == categoryId }
        val day = payday
        val funds = balance.amount(currency)
        val held = reserve.amount(currency)
        val cost = if (price.text.isBlank()) BigDecimal.ZERO else price.amount(currency)
        val result = remember(data, day, funds, held, cost) {
            if (day != null && day > data.today && funds != null && held != null && cost != null) {
                UntilIncome(data.loans, currency, data.today, day, funds, held, cost)
            } else null
        }
        LedgerScreen(title, insets, onBack, state, vm::refresh) {
            item {
                PlanCurrency(stringResource(R.string.purchase_fresh), currency) { chooseCurrency(currency) }
                BubbleGroup {
                    PlanAmount(stringResource(R.string.purchase_balance), balance, currency, Modifier.testTag("availableBalance"))
                    PlanDate(stringResource(R.string.purchase_payday), day) {
                        focus.clearFocus()
                        picking = true
                    }
                    if (day != null && day <= data.today) {
                        PlanHint(stringResource(R.string.plan_future_date), Modifier.padding(horizontal = 12.dp), error = true)
                    }
                    PlanAmount(stringResource(R.string.purchase_reserve), reserve, currency, Modifier.testTag("reserveAmount"))
                }
                PlanHint(stringResource(R.string.purchase_note), Modifier.padding(vertical = 12.dp))
            }
            if (day != null && day > data.today) {
                val due = result?.deductions ?: data.loans.dueBeforeIncome(currency, day)
                item {
                    BubbleSectionTitle(stringResource(R.string.purchase_deductions), Modifier.padding(bottom = 8.dp))
                    if (due.isEmpty()) PlanHint(stringResource(R.string.purchase_no_debts))
                }
                items(due.size, key = { due[it].id }) { index ->
                    val debt = due[index]
                    BubbleGroupedRow(index, due.size) {
                        val title = listOfNotNull(
                            debt.person.name, debt.loan.original.info?.takeIf(String::isNotBlank), regionalDate(debt.dueDay),
                        ).joinToString(" · ")
                        BubbleValueRow(title, (-debt.loan.remaining).financeMoney(currency))
                    }
                }
            }
            item(key = "price") {
                BubbleGroup(Modifier.padding(vertical = 12.dp)) {
                    PurchaseLimitChoice(limits, chosen) { categoryId = it }
                    PlanAmount(stringResource(R.string.purchase_price), price, currency, Modifier.testTag("testPrice"))
                }
            }
            item(key = "result") {
                if (result != null) PurchaseResult(result, currency, cost != null && cost.signum() > 0)
                if (chosen != null && cost != null && cost.signum() > 0) PurchaseLimitResult(chosen, cost)
                PlanHint(stringResource(R.string.purchase_no_save), Modifier.padding(top = 12.dp))
            }
        }
        if (picking) PlanTracking(PlanScreen.CALENDAR, PlusPlace.PURCHASE) {
            val events = LocalPlanEvents.current
            FinanceDatePicker(
                day ?: LedgerDate.dayFromPickerMillis(LedgerDate.pickerMillis(data.today) + 86_400_000L),
                allowed = LedgerDate.dayFromPickerMillis(LedgerDate.pickerMillis(data.today) + 86_400_000L).."2100-12-31",
                onSelect = { events?.press(PlanAction.CONFIRM_DATE); payday = it; picking = false },
                onDismiss = { picking = false },
            )
        }
    }
}

@Composable
internal fun PurchaseResult(result: UntilIncome, currency: String, hasPrice: Boolean) {
    val shortage = result.afterPurchase.signum() < 0
    BubbleBalanceCard(
        title = stringResource(when {
            shortage -> R.string.purchase_shortfall
            hasPrice -> R.string.purchase_left
            else -> R.string.purchase_before_income
        }),
        balanceValue = result.afterPurchase.abs(),
        balance = result.afterPurchase.abs().financeMoney(currency),
        size = BubbleBalanceCardSize.Regular,
        palette = if (shortage) {
            val colors = bubbleColors()
            BubbleBalancePalette(colors.dangerContainer, colors.danger, colors.danger, colors.border)
        } else bubbleBalancePalette(),
    ) {
        if (hasPrice) BubbleValueRow(stringResource(R.string.purchase_available), result.available.financeMoney(currency))
        result.daily?.let { daily ->
            BubbleValueRow(stringResource(R.string.purchase_daily), daily.financeMoney(currency))
        }
    }
}
