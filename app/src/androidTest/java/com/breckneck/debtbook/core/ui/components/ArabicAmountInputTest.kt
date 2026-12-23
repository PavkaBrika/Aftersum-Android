package com.breckneck.debtbook.core.ui.components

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
        compose.runOnIdle { assertEquals("12", lastEdit) }
    }

    @Test fun groupedRefundCanBeEditedAfterPaste() {
        val label = ApplicationProvider.getApplicationContext<Context>()
            .getString(R.string.remove_ads_support_amount)
        compose.setContent {
            DebtBookTheme { PurchaseSupportSheet(PurchaseSupportTopic.Refund, null) {} }
        }
        val field = compose.onNode(hasSetTextAction() and hasText(label))
        field.performTextReplacement("١٬٢٣٤")
        field.assertTextContains("1234")
        field.performClick().performTextInputSelection(TextRange(4))
        field.performKeyInput { pressKey(Key.Backspace) }
        field.assertTextContains("123")
        field.performTextInput("٫٥٠")
        field.assertTextContains("123.50")
    }
}
