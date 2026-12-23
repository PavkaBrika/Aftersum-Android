package com.breckneck.debtbook.debt.details

import com.breckneck.debtbook.common.MoneyRegion
import com.breckneck.debtbook.core.ui.components.ambiguousAmountMessage
import android.os.SystemClock
import android.view.ViewConfiguration
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheetProperties
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.livedata.observeAsState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.breckneck.debtbook.R
import com.breckneck.debtbook.common.regionalDate
import com.breckneck.debtbook.core.ui.components.BubbleButton
import com.breckneck.debtbook.core.ui.components.BubbleSheetHeader
import com.breckneck.debtbook.core.ui.components.LocalFullHeightSheet
import com.breckneck.debtbook.core.ui.components.BubbleValueRow
import com.breckneck.debtbook.core.ui.components.DebtBookBottomSheet
import com.breckneck.debtbook.core.ui.theme.bubbleColors
import com.breckneck.debtbook.core.ui.theme.spacing
import com.breckneck.debtbook.finance.financeMoney
import com.breckneck.deptbook.domain.model.DebtDomain
import com.breckneck.deptbook.domain.util.DecimalInput
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.math.BigDecimal

@Composable
internal fun RepaymentSheet(vm: DebtDetailsViewModel, debt: DebtDomain, original: DebtDomain) {
    val screen by vm.screenState.observeAsState()
    val amount by vm.repaymentAmount.observeAsState("")
    val remaining by vm.repaymentRemaining.observeAsState(BigDecimal.ZERO)
    val error by vm.repaymentError.observeAsState()
    val busy by vm.isDeleting.observeAsState(false)
    val saved by vm.repaymentSaved.observeAsState(false)
    val currency = vm.humanCurrency.orEmpty()
    RepaymentEntrySheet(
        currency = currency,
        amount = amount,
        remaining = remaining,
        originalDebtLabel = LocalContext.current.originalDebtLabel(original, currency),
        paymentDay = debt.date.takeIf { debt.repaymentOfId != null },
        previousPayment = debt.sum.abs().takeIf { debt.repaymentOfId != null },
        error = error,
        busy = busy,
        saved = saved,
        canSubmit = screen == DebtDetailsState.SUCCESS || screen == DebtDetailsState.EMPTY,
        onAmountChange = vm::changeRepaymentAmount,
        onSave = vm::saveRepayment,
        onDismiss = vm::closeRepayment,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun RepaymentEntrySheet(
    currency: String,
    amount: String,
    remaining: BigDecimal,
    originalDebtLabel: String,
    error: RepaymentError?,
    saved: Boolean,
    onAmountChange: (String) -> Unit,
    onSave: () -> Unit,
    onDismiss: () -> Unit,
    busy: Boolean = false,
    canSubmit: Boolean = true,
    paymentDay: String? = null,
    previousPayment: BigDecimal? = null,
) {
    val editing = paymentDay != null
    val title = stringResource(if (editing) R.string.repayment_edit_amount else R.string.debt_repay)
    val submit = if (editing) stringResource(R.string.save) else title
    val interactive = !busy && !saved
    val ready = interactive && canSubmit
    val scope = rememberCoroutineScope()
    val closeStartedAt = remember(saved) { SystemClock.uptimeMillis() }
    val rest = remaining.financeMoney(currency)
    val spacing = MaterialTheme.spacing
    val colors = bubbleColors()
    val errorText = when (error) {
        RepaymentError.INVALID_AMOUNT -> stringResource(R.string.repayment_invalid)
        RepaymentError.EXCEEDS_REMAINING -> stringResource(
            if (editing) R.string.repayment_edit_over else R.string.repayment_over, rest,
        )
        RepaymentError.SAVE_FAILED -> stringResource(R.string.repayment_save_failed)
        null -> null
    }
    val inputError = ambiguousAmountMessage(amount, currency, remaining, previousPayment) ?: errorText?.takeUnless { error == RepaymentError.SAVE_FAILED }

    DebtBookBottomSheet(
        onDismiss = {
            if (saved) {
                scope.launch {
                    // Keep the modal window over the history if the exit finishes between taps.
                    val elapsed = SystemClock.uptimeMillis() - closeStartedAt
                    delay(ViewConfiguration.getDoubleTapTimeout() - elapsed)
                    onDismiss()
                }
            } else if (interactive) {
                onDismiss()
            }
        },
        hideRequested = saved,
        gesturesEnabled = interactive, containerColor = colors.background, contentColor = colors.ink,
        properties = ModalBottomSheetProperties(
            shouldDismissOnBackPress = interactive,
            shouldDismissOnClickOutside = interactive
        )
    ) {
        // Dismiss the IME from its owning dialog before the activity regains focus.
        // On Android 6 the activity can otherwise retain the keyboard inset after resume.
        val keyboard = LocalSoftwareKeyboardController.current
        LaunchedEffect(saved) {
            if (saved) keyboard?.hide()
        }
        val keyboardVisible = WindowInsets.ime.getBottom(LocalDensity.current) > 0
        val verticalPadding = if (keyboardVisible) spacing.space12 else spacing.space24
        val sectionSpacing = if (keyboardVisible) spacing.space8 else spacing.space12
        val fieldSpacing = if (keyboardVisible) spacing.space4 else spacing.space8
        // Anchor the form at its last row while the keyboard shrinks the viewport.
        val scrollState = key(keyboardVisible) { rememberScrollState() }
        val showPartialHint = !editing && !keyboardVisible
        Column(
            Modifier.fillMaxWidth().padding(horizontal = spacing.space24, vertical = verticalPadding)
                .semantics { testTagsAsResourceId = true },
            verticalArrangement = Arrangement.spacedBy(sectionSpacing)
        ) {
            BubbleSheetHeader(title, onDismiss, enabled = interactive)
            Column(
                Modifier.weight(1f, fill = false).verticalScroll(
                    scrollState, enabled = LocalFullHeightSheet.current, reverseScrolling = keyboardVisible,
                ),
                verticalArrangement = Arrangement.spacedBy(fieldSpacing)
            ) {
                Text(originalDebtLabel, style = MaterialTheme.typography.bodySmall, color = colors.muted)
                paymentDay?.let { Text(regionalDate(it), style = MaterialTheme.typography.bodySmall, color = colors.muted) }
                BubbleValueRow(
                    stringResource(if (editing) R.string.repayment_edit_limit else R.string.debt_record_remaining),
                    remaining.financeMoney(currency),
                )
                OutlinedTextField(
                    value = amount,
                    textStyle = MaterialTheme.typography.bodyLarge.copy(textDirection = TextDirection.Ltr),
                    onValueChange = { if (interactive) onAmountChange(it) },
                    modifier = Modifier.fillMaxWidth().testTag("repaymentAmountInput")
                        .semantics { if (inputError != null) error(inputError) },
                    label = { Text(stringResource(R.string.repayment_amount)) },
                    placeholder = { Text("0") },
                    leadingIcon = { Icon(Icons.Outlined.Edit, null) },
                    trailingIcon = { Text(currency, Modifier.padding(horizontal = 12.dp)) },
                    supportingText = if (showPartialHint || inputError != null) {
                        {
                            Column {
                                if (showPartialHint) {
                                    Text(stringResource(R.string.repayment_partial_hint), color = colors.muted)
                                }
                                if (inputError != null) Text(inputError, color = MaterialTheme.colorScheme.error)
                            }
                        }
                    } else null,
                    shape = RoundedCornerShape(16.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = colors.paper, unfocusedContainerColor = colors.paper,
                        focusedBorderColor = colors.action, unfocusedBorderColor = colors.muted,
                    ),
                    singleLine = true,
                    isError = inputError != null,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { if (ready) onSave() })
                )
                if (!editing && remaining.signum() > 0) {
                    TextButton(
                        onClick = { onAmountChange(DecimalInput.format(remaining, currency = currency, locale = MoneyRegion.locale)) },
                        enabled = ready,
                        modifier = Modifier.testTag("repaymentFullButton"),
                    ) { Text(stringResource(R.string.repayment_full)) }
                }
                val entered = DecimalInput.resolve(amount, currency, remaining, MoneyRegion.locale, previousPayment).amount
                if (entered != null && repaymentValidationError(entered, remaining) == null) {
                    Text(stringResource(R.string.debt_after_repayment, (remaining - entered).financeMoney(currency)), color = colors.muted)
                }
            }
            if (error == RepaymentError.SAVE_FAILED && errorText != null) {
                Text(errorText, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            }
            BubbleButton(onClick = onSave, enabled = ready,
                modifier = Modifier.fillMaxWidth().testTag("repaymentSaveButton")) {
                Text(submit)
            }
        }
    }
}

internal fun repaymentValidationError(amount: BigDecimal?, remaining: BigDecimal): RepaymentError? = when {
    amount == null || amount.signum() <= 0 -> RepaymentError.INVALID_AMOUNT
    amount > remaining -> RepaymentError.EXCEEDS_REMAINING
    else -> null
}
