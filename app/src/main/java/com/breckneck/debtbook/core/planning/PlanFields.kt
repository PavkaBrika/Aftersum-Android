package com.breckneck.debtbook.core.planning

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.outlined.DateRange
import androidx.compose.material.icons.outlined.Payments
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.breckneck.debtbook.R
import com.breckneck.debtbook.common.regionalDate
import com.breckneck.debtbook.core.ui.components.*
import com.breckneck.debtbook.core.ui.theme.bubbleColors
import com.breckneck.deptbook.domain.util.DecimalInput

@Composable
internal fun PlanCurrency(text: String, currency: String, onClick: () -> Unit) {
    PlanCurrencyRow(currency, onClick) { PlanHint(text) }
}

@Composable
internal fun PlanCurrencyRow(currency: String, onClick: () -> Unit, label: @Composable () -> Unit) {
    val colors = bubbleColors()
    Row(
        Modifier.fillMaxWidth().padding(bottom = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
    ) {
        Box(Modifier.weight(1f)) { label() }
        BubbleBalanceCurrencyButton(
            currency, planClick(PlanAction.CURRENCY, onClick), BubbleBalancePalette(colors.headerBubble, colors.ink, colors.muted, colors.border),
            modifier = Modifier.planExposure(PlanAction.CURRENCY),
        )
    }
}

@Composable
internal fun PlanAmount(label: String, state: TextFieldState, currency: String, modifier: Modifier = Modifier) {
    BubbleTextFieldRow(
        Icons.Outlined.Payments, label, state, "0", enabled = true,
        errorMessage = if (state.text.isNotEmpty() && state.amount(currency) == null) {
            stringResource(R.string.plan_amount_error)
        } else null,
        accepts = { it.firstOrNull() !in listOf('+', '-') && DecimalInput.isEditable(it, currency) },
        onChange = {},
        modifier = modifier,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        trailing = { Text(currency) },
    )
}

internal fun TextFieldState.amount(currency: String) =
    DecimalInput.parse(text.toString(), currency)?.takeIf { it.signum() >= 0 }

@Composable
internal fun PlanDate(label: String, day: String?, onClick: () -> Unit) {
    BubbleFieldRow(
        Icons.Outlined.DateRange, label, Modifier.planExposure(PlanAction.CHOOSE_DATE).clickable(role = Role.Button, onClick = planClick(PlanAction.CHOOSE_DATE, onClick)),
        trailing = { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null) },
    ) { Text(day?.let { regionalDate(it) } ?: stringResource(R.string.plan_pick_date)) }
}
