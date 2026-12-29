package com.breckneck.debtbook.finance.limits

import com.breckneck.debtbook.common.MoneyRegion
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.breckneck.debtbook.R
import com.breckneck.debtbook.app.EntryAction
import com.breckneck.debtbook.app.EntryScreen
import com.breckneck.debtbook.core.ui.components.*
import com.breckneck.debtbook.core.ui.theme.bubbleColors
import com.breckneck.debtbook.finance.localizedName
import com.breckneck.debtbook.finance.rememberFinanceTracking
import com.breckneck.deptbook.domain.model.ExpenseLimit
import com.breckneck.deptbook.domain.model.FinanceCategory
import com.breckneck.deptbook.domain.util.DecimalInput

@Composable
internal fun LimitEditor(
    category: FinanceCategory,
    currency: String,
    existing: ExpenseLimit?,
    state: LimitState,
    active: Boolean,
    vm: MonthlyLimitsViewModel,
    onDismiss: () -> Unit,
) {
    val initial = rememberSaveable { state.revision }
    val saved = state.revision > initial
    val tracking = rememberFinanceTracking(vm.analytics, EntryScreen.LIMIT_EDITOR, active && !saved)
    val amount = rememberTextFieldState(existing?.let { DecimalInput.format(it.amount, currency = currency, locale = MoneyRegion.locale) }.orEmpty())
    val number = DecimalInput.parse(amount.text.toString(), currency, previous = existing?.amount, locale = MoneyRegion.locale)?.takeIf { it.signum() > 0 }
    val invalid = amount.text.isNotEmpty() && number == null
    val focus = remember { FocusRequester() }
    BubbleBottomSheet(
        onDismiss = {
            if (!saved) tracking.pressed(EntryAction.CLOSE_LIMIT)
            onDismiss()
        },
        scrollState = null,
        hideRequested = saved,
        dismissEnabled = !state.saving,
    ) { enabled, close ->
        BubbleSheetLayout(
            header = {
                BubbleSheetHeader(category.localizedName(), close, tracking.visible(), enabled, floating = LocalFullHeightSheet.current)
            },
            footer = {
                val canSave = number != null && enabled
                BubbleButton(
                    {
                        if (number != null && !vm.state.value.saving) {
                            tracking.pressed(EntryAction.SAVE_LIMIT)
                            vm.save(ExpenseLimit(category.id, currency, number))
                        }
                    },
                    Modifier.fillMaxWidth().then(tracking.visible(EntryAction.SAVE_LIMIT, canSave)), enabled = canSave,
                ) {
                    if (state.saving) CircularProgressIndicator(Modifier.size(20.dp))
                    else Text(stringResource(if (existing == null) R.string.limit_new else R.string.save))
                }
            },
        ) { padding ->
            LazyColumn(
                Modifier.fillMaxWidth(), contentPadding = padding,
                userScrollEnabled = LocalFullHeightSheet.current,
            ) {
                item {
                    val keyboard = LocalSoftwareKeyboardController.current
                    LaunchedEffect(focus) {
                        if (enabled) {
                            focus.requestFocus()
                            keyboard?.show()
                        }
                    }
                    val error = if (invalid) stringResource(R.string.repayment_invalid) else null
                    BubbleAmountField(
                        amount, currency, {}, Modifier.focusRequester(focus), label = stringResource(R.string.limit_plan),
                        acceptEdits = enabled, errorMessage = error, previous = existing?.amount,
                    )
                    AnimatedVisibility(invalid || state.changeFailed, enter = inlineEnter(), exit = inlineExit) {
                        Text(error ?: stringResource(R.string.save_failed_retry), color = bubbleColors().danger)
                    }
                    Text(stringResource(R.string.limit_renewal), Modifier.padding(top = 12.dp), color = bubbleColors().muted)
                }
            }
        }
    }
}
