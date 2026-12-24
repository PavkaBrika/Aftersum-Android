package com.breckneck.debtbook.settings.ads

import com.breckneck.debtbook.common.MoneyRegion
import android.content.Context
import android.content.Intent
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.OutputTransformation
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextFieldColors
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.input.KeyboardType
import androidx.core.net.toUri
import androidx.core.os.ConfigurationCompat
import com.breckneck.debtbook.BuildConfig
import com.breckneck.debtbook.R
import com.breckneck.debtbook.core.ui.components.BubbleBottomSheet
import com.breckneck.debtbook.core.ui.components.BubbleButton
import com.breckneck.debtbook.core.ui.components.BubbleSheetHeader
import com.breckneck.debtbook.core.ui.theme.bubbleColors
import com.breckneck.debtbook.settings.openSettingsIntent
import com.breckneck.deptbook.domain.util.DecimalInput
import com.breckneck.deptbook.domain.util.LedgerDate
import java.math.BigDecimal
import java.text.NumberFormat
import java.util.Currency
import java.util.Locale

internal enum class PurchaseSupportTopic(
    @StringRes val title: Int,
    @StringRes val dateLabel: Int,
    @StringRes val instructions: Int,
    @StringRes val subject: Int,
    @StringRes val emailIntro: Int,
) {
    Refund(
        R.string.remove_ads_request_refund,
        R.string.remove_ads_support_purchase_date,
        R.string.remove_ads_refund_instructions,
        R.string.remove_ads_refund_email_subject,
        R.string.remove_ads_refund_email_body,
    ),
    Payment(
        R.string.remove_ads_payment_problem,
        R.string.remove_ads_support_charge_date,
        R.string.remove_ads_payment_problem_instructions,
        R.string.remove_ads_payment_problem_email_subject,
        R.string.remove_ads_payment_problem_email_body,
    ),
}

@Composable
internal fun PurchaseSupportSheet(
    topic: PurchaseSupportTopic,
    order: RemoveAdsOrder?,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val focus = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val locale = ConfigurationCompat.getLocales(LocalConfiguration.current)[0] ?: Locale.getDefault()
    val colors = bubbleColors()
    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedBorderColor = colors.action,
        focusedLabelColor = colors.action,
        cursorColor = colors.action,
        errorBorderColor = colors.danger,
        errorLabelColor = colors.danger,
        errorSupportingTextColor = colors.danger,
    )
    val refund = topic == PurchaseSupportTopic.Refund
    var editedOrder by rememberSaveable { mutableStateOf<String?>(null) }
    var editedAmount by rememberSaveable { mutableStateOf<String?>(null) }
    var submitted by rememberSaveable { mutableStateOf(false) }
    val dateInput = rememberTextFieldState()
    val timeInput = rememberTextFieldState()
    val orderNumber = editedOrder ?: order?.number.orEmpty()
    val amountText = editedAmount ?: order?.amountKopecks?.let {
        DecimalInput.format(BigDecimal.valueOf(it.toLong(), 2), MoneyRegion.locale, "RUB")
    }.orEmpty()
    val amount = DecimalInput.parse(amountText, "RUB", locale = MoneyRegion.locale)?.takeIf { it.signum() > 0 }
    val date = supportDate(dateInput.text)
    val time = supportTime(timeInput.text)
    val invalidDate = date == null && (refund || dateInput.text.isNotEmpty())
    val invalidTime = !refund && time == null && timeInput.text.isNotEmpty()
    val invalidAmount = refund && amount == null

    BubbleBottomSheet(onDismiss = onDismiss) { enabled, close ->
        BubbleSheetHeader(stringResource(topic.title), close, enabled = enabled)
        OutlinedTextField(
            value = orderNumber,
            textStyle = MaterialTheme.typography.bodyLarge.copy(textDirection = TextDirection.Ltr),
            onValueChange = { if (it.length <= 16 && it.all(Char::isDigit)) editedOrder = it },
            modifier = Modifier.fillMaxWidth(),
            label = { Text(stringResource(R.string.remove_ads_support_order)) },
            supportingText = if (orderNumber.isEmpty()) {
                { Text(stringResource(R.string.remove_ads_support_order_optional)) }
            } else null,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Next),
            colors = fieldColors,
            enabled = enabled,
            singleLine = true,
        )
        if (refund) {
            OutlinedTextField(
                value = amountText,
                textStyle = MaterialTheme.typography.bodyLarge.copy(textDirection = TextDirection.Ltr),
                onValueChange = {
                    val normalized = DecimalInput.normalize(it)
                    editedAmount = normalized
                },
                modifier = Modifier.fillMaxWidth(),
                label = { Text(stringResource(R.string.remove_ads_support_amount)) },
                suffix = { Text("₽") },
                supportingText = if (submitted && invalidAmount) {
                    { Text(stringResource(R.string.remove_ads_support_amount_error)) }
                } else null,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Next),
                colors = fieldColors,
                enabled = enabled,
                isError = submitted && invalidAmount,
                singleLine = true,
            )
        }
        PurchaseSupportDateTimeField(
            dateInput, topic.dateLabel, R.string.remove_ads_support_date_hint, "##.##.####",
            R.string.remove_ads_support_date_error.takeIf { submitted && invalidDate },
            if (refund) ImeAction.Done else ImeAction.Next, fieldColors, enabled,
        )
        if (!refund) {
            PurchaseSupportDateTimeField(
                timeInput, R.string.remove_ads_support_charge_time, R.string.remove_ads_support_time_hint, "##:##",
                R.string.remove_ads_support_time_error.takeIf { submitted && invalidTime },
                ImeAction.Done, fieldColors, enabled,
            )
        }
        Text(
            stringResource(topic.instructions, PURCHASE_SUPPORT_EMAIL),
            color = colors.muted,
            style = MaterialTheme.typography.bodyMedium,
        )
        if (refund) {
            Column {
                Text(
                    stringResource(R.string.remove_ads_refund_terms_summary),
                    color = colors.muted,
                    style = MaterialTheme.typography.bodyMedium,
                )
                PurchaseSupportLink(R.string.remove_ads_refund_terms, enabled = enabled) {
                    context.openSettingsIntent(Intent(Intent.ACTION_VIEW, "$PURCHASE_OFFER_URL#refunds".toUri()))
                }
            }
        }
        BubbleButton(
            onClick = {
                submitted = true
                if (!invalidDate && !invalidTime && !invalidAmount) {
                    focus.clearFocus()
                    keyboard?.hide()
                    context.openSupportDraft(topic, orderNumber, date, time, amount.takeIf { refund }, locale)
                }
            },
            modifier = Modifier.fillMaxWidth(),
            enabled = enabled,
        ) { Text(stringResource(R.string.remove_ads_open_email)) }
    }
}

@Composable
private fun PurchaseSupportDateTimeField(
    state: TextFieldState,
    @StringRes label: Int,
    @StringRes hint: Int,
    mask: String,
    @StringRes error: Int?,
    imeAction: ImeAction,
    colors: TextFieldColors,
    enabled: Boolean,
) {
    val input = remember(mask) {
        InputTransformation {
            val typed = asCharSequence().toString()
            val digits = typed.filter(Char::isDigit)
            if (digits.length > mask.count { it == '#' } || typed.any { !it.isDigit() && it !in ".:/-" }) {
                revertAllChanges()
            } else if (typed != digits) {
                replace(0, length, digits)
            }
        }
    }
    val output = remember(mask) {
        OutputTransformation {
            mask.forEachIndexed { index, symbol ->
                if (symbol != '#' && index < length) replace(index, index, symbol.toString())
            }
        }
    }
    OutlinedTextField(
        state = state,
        modifier = Modifier.fillMaxWidth(),
        label = { Text(stringResource(label)) },
        supportingText = { Text(stringResource(error ?: hint)) },
        isError = error != null,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = imeAction),
        lineLimits = TextFieldLineLimits.SingleLine,
        inputTransformation = input,
        outputTransformation = output,
        colors = colors,
        enabled = enabled,
    )
}

private fun supportDate(input: CharSequence): String? {
    if (input.length != 8) return null
    val digits = input.asciiDigits()
    val day = digits.substring(0, 2)
    val month = digits.substring(2, 4)
    val year = digits.substring(4)
    return LedgerDate.canonical("$year-$month-$day")?.let { "$day.$month.$year" }
}

private fun supportTime(input: CharSequence): String? {
    if (input.length != 4) return null
    val digits = input.asciiDigits()
    val hour = digits.substring(0, 2)
    val minute = digits.substring(2)
    return "$hour:$minute".takeIf { hour.toInt() in 0..23 && minute.toInt() in 0..59 }
}

private fun CharSequence.asciiDigits() = map { '0' + it.digitToInt() }.joinToString("")

private fun Context.openSupportDraft(
    topic: PurchaseSupportTopic,
    order: String,
    date: String?,
    time: String?,
    amount: BigDecimal?,
    locale: Locale,
) {
    val details = buildList {
        if (order.isNotBlank()) add("${getString(R.string.remove_ads_support_order)} — $order")
        if (amount != null) {
            val formatted = NumberFormat.getCurrencyInstance(locale).apply {
                currency = Currency.getInstance("RUB")
                minimumFractionDigits = 2
                maximumFractionDigits = 2
            }.format(amount)
            add("${getString(R.string.remove_ads_support_amount)} — $formatted")
        }
        if (date != null) add("${getString(topic.dateLabel)} — $date")
        if (time != null) add("${getString(R.string.remove_ads_support_charge_time)} — $time")
        add(getString(R.string.remove_ads_support_version, BuildConfig.VERSION_NAME))
    }
    openPurchaseSupportEmail(getString(topic.subject), getString(topic.emailIntro) + "\n\n" + details.joinToString("\n"))
}
