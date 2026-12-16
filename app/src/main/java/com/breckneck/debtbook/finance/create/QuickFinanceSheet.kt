package com.breckneck.debtbook.finance.create

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.runtime.livedata.observeAsState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.breckneck.debtbook.R
import com.breckneck.debtbook.core.ui.components.*
import com.breckneck.debtbook.core.ui.theme.bubbleColors
import com.breckneck.debtbook.finance.CategoryBadge
import com.breckneck.debtbook.finance.financeActionColors
import com.breckneck.debtbook.finance.localizedName
import com.breckneck.deptbook.domain.util.FinanceCategoryState
import com.breckneck.deptbook.domain.util.LedgerDate

@Composable
internal fun QuickFinanceSheet(vm: CreateFinanceViewModel, onDismiss: (details: Boolean) -> Unit) {
    val status by vm.saveState.observeAsState()
    val options by vm.categories.observeAsState(emptyList())
    val category = options.find { it.category.id == vm.categoryId.value && !it.category.archived }?.category
    val failed by vm.loadFailed.observeAsState(false)
    val day = requireNotNull(vm.day.value)
    val direction = requireNotNull(vm.direction.value)
    val expense = direction == FinanceCategoryState.EXPENSE
    val saving = status == CreateFinanceViewModel.SaveState.SAVING
    val saved = status == CreateFinanceViewModel.SaveState.SAVED
    var details by rememberSaveable { mutableStateOf(false) }
    val amount = rememberTextFieldState(vm.amount)
    val colors = bubbleColors()
    LaunchedEffect(vm) {
        if (options.isEmpty() && !saved) vm.reload()
    }
    BubbleBottomSheet(
        onDismiss = { onDismiss(details) },
        dismissEnabled = !saving,
        hideRequested = saved || details,
    ) { enabled, close ->
        val focus = remember { FocusRequester() }
        val keyboard = LocalSoftwareKeyboardController.current
        LaunchedEffect(Unit) {
            if (enabled) {
                focus.requestFocus()
                keyboard?.show()
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (category != null) CategoryBadge(category)
            BubbleSheetHeader(category?.localizedName().orEmpty(), close, Modifier.weight(1f), enabled)
        }
        BubbleAmountField(
            amount, vm.currency, vm::changeAmount, Modifier.focusRequester(focus),
            acceptEdits = enabled, allowSign = false,
            containerColor = if (expense) colors.dangerContainer else colors.mint,
            contentColor = if (expense) colors.danger else colors.onMint,
            errorMessage = if (amount.text.isNotEmpty() && vm.parsedAmount() == null)
                stringResource(R.string.repayment_invalid) else null,
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(if (day == LedgerDate.today()) stringResource(R.string.finance_today) else LedgerDate.display(day),
                Modifier.weight(1f), color = colors.muted)
            TextButton(onClick = { details = true }, enabled = enabled) {
                Text(stringResource(R.string.finance_quick_details), color = colors.action)
            }
        }
        if (status == CreateFinanceViewModel.SaveState.ERROR || failed) {
            Text(stringResource(R.string.save_failed_retry), color = colors.danger)
        }
        BubbleButton(
            onClick = vm::save, modifier = Modifier.fillMaxWidth(),
            enabled = enabled && category != null && amount.text.isNotEmpty() && vm.parsedAmount() != null,
            colors = financeActionColors(direction),
        ) { Text(stringResource(R.string.finance_save_entry)) }
    }
}
