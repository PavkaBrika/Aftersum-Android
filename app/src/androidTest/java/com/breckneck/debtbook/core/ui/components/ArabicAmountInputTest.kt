package com.breckneck.debtbook.core.ui.components

import com.breckneck.deptbook.domain.util.DecimalInput
import java.util.Locale
import java.text.DecimalFormatSymbols
import com.breckneck.debtbook.common.MoneyRegion
import androidx.compose.ui.test.onNodeWithText
import org.junit.Assert.assertNull
import android.content.Context
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextInputSelection
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.text.TextRange
import androidx.test.core.app.ApplicationProvider
import com.breckneck.debtbook.R
import com.breckneck.debtbook.core.ui.theme.DebtBookTheme
import com.breckneck.debtbook.settings.ads.PurchaseSupportSheet
import com.breckneck.debtbook.settings.ads.PurchaseSupportTopic
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalTestApi::class)
class ArabicAmountInputTest {
    @get:Rule val compose = createComposeRule()

    @Test fun backspaceRemovesExcessDecimalsFromALocalizedDraft() {
        val amount = TextFieldState("12٫34")
        val currency = mutableStateOf("USD")
        var lastEdit = ""
        compose.setContent {
            DebtBookTheme { BubbleAmountField(amount, currency.value, { lastEdit = it }) }
        }
        compose.runOnIdle { currency.value = "JPY" }
        val field = compose.onNode(hasSetTextAction())
        field.performClick().performTextInputSelection(TextRange(5))
        for (expected in listOf("12.3", "12.", "12")) {
            field.performKeyInput { pressKey(Key.Backspace) }
            compose.runOnIdle {
                assertEquals(expected, amount.text.toString())
                assertEquals(expected, lastEdit)
            }
        }
        field.performTextReplacement("١٢٫٣")
        compose.runOnIdle { assertEquals("12.3", lastEdit) }
    }

    @Test fun groupedPasteAndMalformedReplacementsNeverSavePreviousText() {
        val amount = TextFieldState("55")
        var latest = ""
        compose.setContent { DebtBookTheme { BubbleAmountField(amount, "USD", { latest = it }) } }
        val field = compose.onNode(hasSetTextAction())
        field.performClick().performTextInputSelection(TextRange(0, 2))
        field.performTextInput("1,216.52")
        compose.runOnIdle { assertEquals("1216.52".toBigDecimal(), DecimalInput.parse(latest, locale = Locale.US)) }
        field.performTextReplacement("1,25")
        field.performTextInput("0")
        compose.runOnIdle {
            assertEquals("1,250", latest)
            assertEquals("1250", DecimalInput.parse(latest, locale = Locale.US)?.toPlainString())
            assertNull(DecimalInput.parse(latest, "KWD", locale = Locale.US))
        }
        for (bad in listOf("12 34", "1,23,4", "1,216.52x")) {
            field.performTextReplacement(bad)
            compose.runOnIdle {
                assertEquals(bad, latest)
                assertNull(DecimalInput.parse(latest, locale = Locale.US))
            }
        }
    }

    @Test fun legacyFractionThatLooksLikeAGroupRequiresClarification() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val locale = MoneyRegion.locale
        val symbols = DecimalFormatSymbols(locale)
        val previous = "1.234".toBigDecimal()
        val draft = TextFieldState("1" + symbols.groupingSeparator + "234")
        val message = context.getString(R.string.amount_ambiguous, symbols.decimalSeparator.toString())
        compose.setContent { DebtBookTheme { BubbleAmountField(draft, "USD", {}, previous = previous) } }
        val hint = compose.onNodeWithText(message, useUnmergedTree = true)
        if (symbols.groupingSeparator in ".,") hint.assertExists() else hint.assertDoesNotExist()
        compose.onNode(hasSetTextAction()).performTextReplacement(DecimalInput.format(previous, locale))
        hint.assertDoesNotExist()
        compose.runOnIdle {
            assertEquals(previous, DecimalInput.parse(draft.text.toString(), "USD", previous, locale))
        }
    }

    @Test fun groupedRefundCanBeEditedAfterPaste() {
        val label = ApplicationProvider.getApplicationContext<Context>()
            .getString(R.string.remove_ads_support_amount)
        compose.setContent {
            DebtBookTheme { PurchaseSupportSheet(PurchaseSupportTopic.Refund, null) {} }
        }
        val field = compose.onNode(hasSetTextAction() and hasText(label))
        field.performTextReplacement("١٬٢٣٤")
        field.assertTextContains("1٬234")
        field.performClick().performTextInputSelection(TextRange(5))
        field.performKeyInput { pressKey(Key.Backspace) }
        field.assertTextContains("1٬23")
        field.performTextInput("٥٫٥٠")
        field.assertTextContains("1٬235.50")
    }
}
