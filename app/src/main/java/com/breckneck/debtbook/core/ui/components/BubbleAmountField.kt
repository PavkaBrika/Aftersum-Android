package com.breckneck.debtbook.core.ui.components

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

// Only strip spaces between complete thousands groups. "12 34" must never become 1234.
private val groupedAmount = Regex("[+-]?[0-9]{1,3}(?:[ \u00A0\u202F][0-9]{3}){1,5}(?:[.,][0-9]+)?")
private val indianAmount = Regex("[+-]?[0-9]{1,2}(?:[ \u00A0\u202F][0-9]{2}){1,7}[ \u00A0\u202F][0-9]{3}(?:[.,][0-9]+)?")
private val indianCommaAmount = Regex("[+-]?[0-9]{1,2}(?:,[0-9]{2}){1,7},[0-9]{3}(?:[.][0-9]+)?")

internal fun ungroupAmount(input: CharSequence, locale: java.util.Locale): String {
    val text = DecimalInput.normalize(input.toString())
    if (groupedAmount.matches(text)) return text.filterNot(Char::isWhitespace)
    if (locale.language == "hi" && (locale.country.isEmpty() || locale.country == "IN")) {
        if (indianAmount.matches(text)) return text.filterNot(Char::isWhitespace)
        // A Hindi locale can also select Arabic digits and the Arabic grouping separator.
        if ('٬' in text && ',' !in text && indianCommaAmount.matches(text.replace('٬', ','))) {
            return text.replace("٬", "")
        }
        if (indianCommaAmount.matches(text)) return text.filterNot { it == ',' }
    }
    return text
}

internal val amountInput = InputTransformation.byValue { _, proposed ->
    ungroupAmount(proposed, java.util.Locale.getDefault())
}

@Composable
internal fun BubbleAmountField(
    state: TextFieldState,
    currency: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    acceptEdits: Boolean = true,
    errorMessage: String? = null,
    containerColor: Color = bubbleColors().mint,
    contentColor: Color = bubbleColors().onMint,
    allowSign: Boolean = true,
    label: String = stringResource(R.string.sum),
    imeAction: ImeAction = ImeAction.Done,
    verticalPadding: Dp = 14.dp,
    currencyContent: @Composable () -> Unit = {
        Text(currency, fontSize = 16.sp, color = contentColor, fontWeight = FontWeight.Bold)
    },
) {
    val amountStyle = MaterialTheme.typography.displaySmall.copy(textDirection = TextDirection.Ltr, color = contentColor, fontWeight = FontWeight.SemiBold)
    val shape = RoundedCornerShape(25.dp)
    BasicTextField(
        state = state,
        modifier = modifier.fillMaxWidth()
            .shadow(BubbleElevation.Card, shape, clip = false)
            .background(containerColor, shape)
            .semantics { if (errorMessage != null) error(errorMessage) },
        // Keep the input connection alive until the modal leaves the window, also when a save is pending.
        inputTransformation = amountInput.then(validatedInput({
            acceptEdits && (allowSign || it.firstOrNull() !in listOf('+', '-')) &&
                DecimalInput.isEditable(it, currency, previous = state.text)
        }, onValueChange)),
        lineLimits = TextFieldLineLimits.SingleLine,
        textStyle = amountStyle,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = imeAction),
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
            }
        },
    )
}
