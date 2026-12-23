package com.breckneck.debtbook.core.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.test.filters.SdkSuppress
import com.breckneck.debtbook.core.ui.theme.DebtBookTheme
import com.breckneck.debtbook.core.ui.theme.bubbleDisplayFont
import com.breckneck.debtbook.finance.financeMoney
import com.breckneck.debtbook.finance.main.FinanceRow
import com.breckneck.debtbook.finance.main.financeDays
import com.breckneck.deptbook.domain.model.Finance
import com.breckneck.deptbook.domain.model.FinanceCategory
import com.breckneck.deptbook.domain.util.FinanceCategoryState
import com.breckneck.deptbook.domain.util.MoneyDisplay
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.util.Date

class BubbleComponentsTest {
    @get:Rule val compose = createComposeRule()

    @Test
    @SdkSuppress(minSdkVersion = 26)
    fun buttonShrinksInsideItsBoundsAndResetsOnCancelAndRelease() {
        var clicks = 0
        compose.setContent {
            DebtBookTheme(darkTheme = false) {
                Box(Modifier.background(Color.White).testTag("bounds")) {
                    BubbleButton({ clicks++ }, Modifier.width(240.dp)) { Text("Save") }
                }
            }
        }
        val button = compose.onNodeWithText("Save")
        fun leftEdge(): Int {
            val pixels = compose.onNodeWithTag("bounds").captureToImage().toPixelMap()
            return (0 until pixels.width).first { pixels[it, pixels.height / 2].red < .5f }
        }
        val initial = leftEdge()
        compose.mainClock.autoAdvance = false
        button.performTouchInput { down(center) }
        compose.mainClock.advanceTimeBy(200)
        assertTrue(leftEdge() > initial)
        button.performTouchInput { cancel() }
        compose.mainClock.advanceTimeBy(250)
        assertEquals(initial, leftEdge())
        assertEquals(0, clicks)
        button.performTouchInput { down(center) }
        compose.mainClock.advanceTimeBy(200)
        button.performTouchInput { up() }
        compose.mainClock.advanceTimeBy(250)
        assertEquals(initial, leftEdge())
        assertEquals(1, clicks)

        // A tap can start and end before Compose renders another frame.
        button.performTouchInput { down(center); advanceEventTime(10); up() }
        assertEquals(2, clicks)
        compose.mainClock.advanceTimeBy(128)
        assertTrue(leftEdge() > initial)
        compose.mainClock.advanceTimeBy(250)
        assertEquals(initial, leftEdge())
    }

    @Test
    fun scrollingFromAButtonDoesNotClickIt() {
        var clicks = 0
        compose.setContent {
            DebtBookTheme {
                LazyColumn(Modifier.height(120.dp)) {
                    item { BubbleButton({ clicks++ }) { Text("Save") } }
                    item { Spacer(Modifier.height(400.dp)) }
                }
            }
        }
        compose.onNodeWithText("Save").performTouchInput { swipeUp() }
        compose.runOnIdle { assertEquals(0, clicks) }
    }

    @Test
    fun rootNestedSectionAndSheetTitlesShareTheDisplayFont() {
        compose.setContent {
            DebtBookTheme {
                Column {
                    BubbleRootTitle("Finances")
                    BubbleTopBar("Entry", {}, PaddingValues(0.dp))
                    BubbleSectionTitle("History")
                    BubbleSheetHeader("Category", {})
                    BubbleSheetHeader("Preview", {}, floating = true)
                    Text("Comment")
                }
            }
        }
        fun styleOf(text: String) = mutableListOf<TextLayoutResult>().also { layouts ->
            compose.onNodeWithText(text, useUnmergedTree = true).assertIsDisplayed()
                .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
        }.single().layoutInput.style

        for (title in listOf("Finances", "Entry", "History", "Category", "Preview")) {
            val style = styleOf(title)
            assertEquals(title, bubbleDisplayFont, style.fontFamily)
            assertEquals(title, FontWeight.SemiBold, style.fontWeight)
        }
        assertTrue(styleOf("Comment").fontFamily != bubbleDisplayFont)
    }

    @Test
    @SdkSuppress(minSdkVersion = 26)
    fun singleFadeSpansTabsBannerAndSystemNavigation() {
        val tabs = 64.dp
        val navigation = mutableStateOf(24.dp)
        val banner = mutableStateOf(68.dp)
        compose.setContent {
            DebtBookTheme(darkTheme = false) {
                BubbleScaffold(
                    hostInsets = PaddingValues(bottom = navigation.value + banner.value),
                    modifier = Modifier.testTag("scaffold"),
                    tabs = { Spacer(Modifier.height(tabs)) },
                ) {
                    // The green channel difference across the two halves gives the
                    // fraction of underlying list content still visible at each row.
                    Row(Modifier.fillMaxSize()) {
                        Box(Modifier.weight(1f).fillMaxSize().background(Color.White))
                        Box(Modifier.weight(1f).fillMaxSize().background(Color.Magenta))
                    }
                }
            }
        }

        for (nav in listOf(24.dp, 48.dp)) {
            for (ad in listOf(68.dp, 34.dp, 0.dp)) {
                compose.runOnIdle {
                    navigation.value = nav
                    banner.value = ad
                }
                val image = compose.onNodeWithTag("scaffold").captureToImage().toPixelMap()
                val height = with(compose.density) { (tabs + ad + nav).roundToPx() }
                for (offset in -1 until height) {
                    val y = image.height - height + offset
                    val contrast = image[image.width / 4, y].green - image[image.width * 3 / 4, y].green
                    val expected = 1f - .9f * offset.coerceAtLeast(0) / height
                    assertEquals("nav=$nav banner=$ad row=$offset", expected, contrast, .035f)
                }
            }
        }
    }

    @Test fun compactBalanceCardKeepsItsFooterAndCurrencyAction() {
        val currency = mutableStateOf("RUB")
        compose.setContent {
            DebtBookTheme {
                BubbleBalanceCard(
                    title = "Balance",
                    currency = currency.value,
                    balance = MoneyDisplay.Label("100"),
                    onCurrencyClick = { currency.value = "EUR" },
                    modifier = Modifier.width(240.dp),
                ) { compact -> Text(if (compact) "Compact breakdown" else "Wide breakdown") }
            }
        }

        compose.onNodeWithText("Compact breakdown").assertIsDisplayed()
        compose.onNodeWithText("100").assertIsDisplayed()
        compose.onNodeWithText("RUB").assertHasClickAction().performClick()
        compose.onNodeWithText("EUR").assertIsDisplayed()
    }

    @Test fun amountFieldUsesTheSelectedCurrencyForFractionalInput() {
        val currency = mutableStateOf("JPY")
        var lastEdit = ""
        compose.setContent {
            DebtBookTheme {
                BubbleAmountField(
                    state = rememberTextFieldState(),
                    currency = currency.value,
                    onValueChange = { lastEdit = it },
                ) {
                    TextButton(onClick = { currency.value = "USD" }) { Text(currency.value) }
                }
            }
        }

        compose.onNode(hasSetTextAction()).performTextReplacement("12.50")
        compose.runOnIdle { assertEquals("", lastEdit) }
        compose.onNodeWithText("JPY").performClick()
        compose.onNodeWithText("USD").assertIsDisplayed()
        compose.onNode(hasSetTextAction()).performTextReplacement("12.50")
        compose.runOnIdle { assertEquals("12.50", lastEdit) }
    }

    @Test fun financeHistoryRowRetainsItsAmountNoteAndClickTarget() {
        val first = Finance(1, "120".toBigDecimal(), Date(), "Lunch", 1)
        val second = first.copy(id = 2, sum = "36".toBigDecimal(), info = "Coffee")
        val category = FinanceCategory(1, "Food", FinanceCategoryState.EXPENSE, "#c5e1a5", 0x1F37D)
        val today = "2026-12-14"
        val rows = listOf(first, second).map { FinanceRow(it, category, today) }
        var selected: Finance? = null
        compose.setContent {
            DebtBookTheme {
                LazyColumn {
                    financeDays(mapOf(today to rows), today) { selected = it.entry }
                }
            }
        }

        compose.onNodeWithText((-second.sum).financeMoney("USD")).assertIsDisplayed()
        compose.onNodeWithText("Coffee").assertHasClickAction().performClick()
        compose.runOnIdle { assertEquals(second, selected) }
    }
}
