package com.breckneck.debtbook.core.ui.components

import com.breckneck.debtbook.common.MoneyRegion
import androidx.compose.animation.AnimatedVisibility
import java.math.BigDecimal
import java.text.DecimalFormatSymbols
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.KeyboardActionHandler
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.byValue
import androidx.compose.foundation.text.input.then
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.breckneck.debtbook.R
import com.breckneck.debtbook.core.ui.theme.BubbleElevation
import com.breckneck.debtbook.core.ui.theme.bubbleColors
import com.breckneck.deptbook.domain.util.DecimalInput

// Preserve incomplete groups and invalid pastes so Save always validates the visible text.
internal val amountInput = InputTransformation.byValue { _, proposed ->
    DecimalInput.normalize(proposed.toString())
}

@Composable
internal fun ambiguousAmountMessage(
    text: String, currency: String, previous: BigDecimal? = null, alternate: BigDecimal? = null,
): String? {
    val locale = MoneyRegion.locale
    if (!DecimalInput.resolve(text, currency, previous, locale, alternate).ambiguous) return null
    return stringResource(R.string.amount_ambiguous, DecimalFormatSymbols(locale).decimalSeparator.toString())
}

@Composable
internal fun BubbleAmountField(
    state: TextFieldState,
    currency: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    acceptEdits: Boolean = true,
    previous: BigDecimal? = null,
    errorMessage: String? = null,
    containerColor: Color = bubbleColors().mint,
    contentColor: Color = bubbleColors().onMint,
    label: String = stringResource(R.string.sum),
    imeAction: ImeAction = ImeAction.Done,
    verticalPadding: Dp = 14.dp,
    alternate: BigDecimal? = null,
    onKeyboardAction: KeyboardActionHandler? = null,
    textStyle: TextStyle = MaterialTheme.typography.displaySmall,
    currencyContent: @Composable () -> Unit = {
        Text(currency, fontSize = 16.sp, color = contentColor, fontWeight = FontWeight.Bold)
    },
) {
    val amountStyle = textStyle.copy(textDirection = TextDirection.Ltr, color = contentColor, fontWeight = FontWeight.SemiBold)
    val shape = RoundedCornerShape(25.dp)
    val ambiguity = ambiguousAmountMessage(state.text.toString(), currency, previous, alternate)
    val error = ambiguity ?: errorMessage
    BasicTextField(
        state = state,
        modifier = modifier.fillMaxWidth()
            .shadow(BubbleElevation.Card, shape, clip = false)
            .background(containerColor, shape)
            .semantics { if (error != null) error(error) },
        // Keep the input connection alive until the modal leaves the window, also when a save is pending.
        inputTransformation = amountInput.then(validatedInput({ acceptEdits }, onValueChange)),
        lineLimits = TextFieldLineLimits.SingleLine,
        textStyle = amountStyle,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = imeAction),
        onKeyboardAction = onKeyboardAction,
        cursorBrush = SolidColor(contentColor),
        decorator = { editor ->
            Column(Modifier.padding(horizontal = 18.dp, vertical = verticalPadding)) {
                Text(label, color = contentColor, style = MaterialTheme.typography.labelLarge)
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 50.dp), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Box(Modifier.weight(1f)) {
                        if (state.text.isEmpty()) Text("0", style = amountStyle, color = contentColor.copy(alpha = .65f))
                        editor()
                    }
                    currencyContent()
                }
                AnimatedVisibility(ambiguity != null, enter = inlineEnter(), exit = inlineExit) {
                    Text(ambiguity.orEmpty(), style = MaterialTheme.typography.bodySmall, color = contentColor)
                }
            }
        },
    )
}
