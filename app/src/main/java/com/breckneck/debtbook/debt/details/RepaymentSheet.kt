package com.breckneck.debtbook.debt.details

import android.os.SystemClock
import android.view.ViewConfiguration
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.livedata.observeAsState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.breckneck.debtbook.R
import com.breckneck.debtbook.common.MoneyRegion
import com.breckneck.debtbook.common.regionalDate
import com.breckneck.debtbook.core.ui.components.BubbleAmountField
import com.breckneck.debtbook.core.ui.components.BubbleBottomSheet
import com.breckneck.debtbook.core.ui.components.BubbleButton
import com.breckneck.debtbook.core.ui.components.BubbleOutlinedButton
import com.breckneck.debtbook.core.ui.components.BubbleSheetHeader
import com.breckneck.debtbook.core.ui.components.LocalFullHeightSheet
import com.breckneck.debtbook.core.ui.components.sheetActionColors
import com.breckneck.debtbook.core.ui.components.sheetVerticalInsets
import com.breckneck.debtbook.core.ui.theme.bubbleAmount
import com.breckneck.debtbook.core.ui.theme.bubbleColors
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
    val scope = rememberCoroutineScope()
    val closeStartedAt = remember(saved) { SystemClock.uptimeMillis() }
    val rest = remaining.financeMoney(currency)
    val colors = bubbleColors()
    val errorText = when (error) {
        RepaymentError.INVALID_AMOUNT -> stringResource(R.string.repayment_invalid)
        RepaymentError.EXCEEDS_REMAINING -> stringResource(
            if (editing) R.string.repayment_edit_over else R.string.repayment_over, rest,
        )
        RepaymentError.SAVE_FAILED -> stringResource(R.string.repayment_save_failed)
        null -> null
    }
    val input = rememberTextFieldState(amount)
    val visibleAmount = input.text.toString()
    // Undo and redo bypass the field's input transformation. Keep the saved draft in sync too.
    LaunchedEffect(visibleAmount) {
        if (visibleAmount != amount && interactive) onAmountChange(visibleAmount)
    }
    val resolved = DecimalInput.resolve(visibleAmount, currency, remaining, MoneyRegion.locale, previousPayment)
    val entered = resolved.amount?.takeIf { repaymentValidationError(it, remaining) == null }

    BubbleBottomSheet(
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
        dismissEnabled = interactive,
        scrollState = null,
        modifier = Modifier.semantics { testTagsAsResourceId = true },
    ) { enabled, close ->
        val ready = enabled && canSubmit
        val save = {
            if (ready) {
                val text = input.text.toString()
                if (text != amount) onAmountChange(text)
                onSave()
            }
        }
        // Hide the dialog's keyboard before the activity regains focus on Android 6.
        val keyboard = LocalSoftwareKeyboardController.current
        LaunchedEffect(saved) {
            if (saved) keyboard?.hide()
        }
        val density = LocalDensity.current
        val compact = LocalWindowInfo.current.containerSize.height < with(density) { 480.dp.roundToPx() }
        val edgePadding = if (compact) 8.dp else 16.dp
        val anchorAtBottom = WindowInsets.ime.getBottom(density) > 0 || error != null
        val scroll = key(anchorAtBottom) { rememberScrollState() }
        Column(
            Modifier.fillMaxWidth().sheetVerticalInsets().padding(horizontal = 16.dp),
        ) {
            // In short windows let the heading scroll away before the amount and forecast.
            Column(
                Modifier.weight(1f, fill = false)
                    .verticalScroll(scroll, enabled = LocalFullHeightSheet.current, reverseScrolling = anchorAtBottom)
                    .padding(top = edgePadding),
                verticalArrangement = Arrangement.spacedBy(if (compact) 8.dp else 14.dp),
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    BubbleSheetHeader(title, close, enabled = enabled)
                    Text(originalDebtLabel, style = MaterialTheme.typography.bodyMedium, color = colors.muted)
                    paymentDay?.let {
                        Text(regionalDate(it), style = MaterialTheme.typography.bodyMedium, color = colors.muted)
                    }
                }
                FlowRow(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    itemVerticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.padding(end = 8.dp)) {
                        Text(
                            stringResource(if (editing) R.string.repayment_edit_limit else R.string.debt_record_remaining),
                            style = MaterialTheme.typography.bodyMedium, color = colors.muted,
                        )
                        Text(rest, style = MaterialTheme.typography.headlineSmall.bubbleAmount())
                    }
                    if (!editing && remaining.signum() > 0) {
                        BubbleOutlinedButton(
                            onClick = {
                                val text = DecimalInput.format(remaining, currency = currency, locale = MoneyRegion.locale)
                                input.setTextAndPlaceCursorAtEnd(text)
                                onAmountChange(text)
                            },
                            enabled = ready,
                            modifier = Modifier.testTag("repaymentFullButton"),
                        ) {
                            Text(stringResource(R.string.repayment_full), color = colors.action, textAlign = TextAlign.Center)
                        }
                    }
                }
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    BubbleAmountField(
                        state = input,
                        currency = currency,
                        onValueChange = onAmountChange,
                        modifier = Modifier.testTag("repaymentAmountInput"),
                        label = stringResource(R.string.repayment_amount),
                        acceptEdits = enabled,
                        previous = remaining,
                        alternate = previousPayment,
                        errorMessage = errorText?.takeUnless { error == RepaymentError.SAVE_FAILED },
                        onKeyboardAction = { save() },
                        verticalPadding = if (compact) 4.dp else 10.dp,
                        textStyle = MaterialTheme.typography.headlineSmall,
                    )
                    RepaymentMessage(
                        error = errorText,
                        forecast = entered?.let { (remaining - it).financeMoney(currency) },
                        showHint = !editing,
                        ambiguous = resolved.ambiguous,
                    )
                }
            }
            BubbleButton(
                onClick = save,
                enabled = ready,
                colors = sheetActionColors(colors.action, colors.onAction),
                modifier = Modifier.fillMaxWidth()
                    .padding(top = if (compact) 6.dp else 12.dp, bottom = edgePadding)
                    .testTag("repaymentSaveButton"),
            ) { Text(submit, textAlign = TextAlign.Center) }
        }
    }
}

private enum class MessageKind { Hint, Forecast, Error, None }

@Composable
private fun RepaymentMessage(error: String?, forecast: String?, showHint: Boolean, ambiguous: Boolean) {
    val colors = bubbleColors()
    val kind = when {
        ambiguous -> MessageKind.None // BubbleAmountField already explains this input.
        error != null -> MessageKind.Error
        forecast != null -> MessageKind.Forecast
        showHint -> MessageKind.Hint
        else -> MessageKind.None
    }
    val text = when (kind) {
        MessageKind.Error -> error.orEmpty()
        MessageKind.Forecast -> stringResource(R.string.debt_after_repayment, forecast.orEmpty())
        MessageKind.Hint -> stringResource(R.string.repayment_partial_hint)
        MessageKind.None -> ""
    }
    val message = buildAnnotatedString {
        append(text)
        if (kind == MessageKind.Forecast && forecast != null) {
            val start = text.indexOf(forecast)
            if (start >= 0) addStyle(SpanStyle(fontWeight = FontWeight.Bold), start, start + forecast.length)
        }
    }
    AnimatedContent(
        targetState = kind to message,
        contentKey = { it.first },
        label = "Repayment feedback",
    ) { (state, label) ->
        if (state != MessageKind.None) {
            Text(
                label,
                modifier = Modifier.fillMaxWidth().animateContentSize()
                    .semantics { if (state == MessageKind.Error) liveRegion = LiveRegionMode.Polite },
                textAlign = TextAlign.Center,
                style = MaterialTheme.typography.bodyMedium,
                color = when (state) {
                    MessageKind.Error -> colors.danger
                    MessageKind.Forecast -> colors.ink
                    else -> colors.muted
                },
            )
        }
    }
}

internal fun repaymentValidationError(amount: BigDecimal?, remaining: BigDecimal): RepaymentError? = when {
    amount == null || amount.signum() <= 0 -> RepaymentError.INVALID_AMOUNT
    amount > remaining -> RepaymentError.EXCEEDS_REMAINING
    else -> null
}
