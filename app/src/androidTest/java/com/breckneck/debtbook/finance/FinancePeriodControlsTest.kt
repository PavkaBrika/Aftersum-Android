package com.breckneck.debtbook.finance

import android.text.format.DateFormat
import androidx.compose.foundation.layout.width
import androidx.compose.material3.DatePickerDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import com.breckneck.debtbook.R
import com.breckneck.debtbook.common.regionalDateLocale
import com.breckneck.debtbook.core.ui.components.BubbleBalanceCard
import com.breckneck.debtbook.core.ui.components.bubbleBalancePalette
import com.breckneck.debtbook.core.ui.theme.DebtBookTheme
import com.breckneck.debtbook.finance.main.FinancePeriod
import com.breckneck.debtbook.finance.main.FinancePeriodControls
import com.breckneck.debtbook.finance.main.label
import com.breckneck.deptbook.domain.util.FinanceInterval
import com.breckneck.deptbook.domain.util.LedgerDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class FinancePeriodControlsTest {
    @get:Rule val compose = createComposeRule()

    @OptIn(ExperimentalMaterial3Api::class)
    @Test fun manualDateInputReturnsTheRegionalDate() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val initialDay = "2026-02-10"
        var selection: String? = null
        compose.setContent {
            DebtBookTheme {
                FinanceDatePicker(initialDay, onSelect = { selection = it }, onDismiss = {})
            }
        }

        val switchToInput = context.getString(androidx.compose.material3.R.string.m3c_date_picker_switch_to_input_mode)
        if (compose.onAllNodes(hasSetTextAction()).fetchSemanticsNodes().isEmpty()) {
            val monthLabel = DatePickerDefaults.dateFormatter().formatMonthYear(
                LedgerDate.pickerMillis(initialDay),
                context.regionalDateLocale(),
            )
            compose.onNodeWithText(requireNotNull(monthLabel)).assertIsDisplayed()
            compose.onNodeWithContentDescription(switchToInput).performClick()
        }
        val digits = DateFormat.getDateFormatOrder(context).joinToString("") {
            when (it) {
                'd' -> "21"
                'M' -> "03"
                else -> "2026"
            }
        }
        compose.onNode(hasSetTextAction()).assertIsDisplayed().performTextReplacement(digits)
        compose.onNodeWithText(context.getString(android.R.string.ok)).performClick()
        assertEquals("2026-03-21", selection)
    }

    @Test fun cardPassesThroughIntermediateHeightsInBothDirections() {
        val awayFromCurrentPeriod = mutableStateOf(false)
        compose.setContent {
            DebtBookTheme {
                val palette = bubbleBalancePalette()
                BubbleBalanceCard(
                    title = "Income",
                    currency = "USD",
                    balance = "100",
                    onCurrencyClick = {},
                    modifier = Modifier.width(288.dp).testTag("finance-period-card"),
                    palette = palette,
                ) {
                    FinancePeriodControls(
                        period = FinancePeriod(FinanceInterval.DAY, "2026-11-23"),
                        palette = palette,
                        onPrevious = {},
                        onNext = {},
                        onSelectPeriod = {},
                        onCurrentPeriod = if (awayFromCurrentPeriod.value) ({}) else null,
                    )
                }
            }
        }

        fun height() = compose.onNodeWithTag("finance-period-card").fetchSemanticsNode().boundsInRoot.height

        fun heightsAfter(show: Boolean): List<Float> {
            compose.runOnIdle { awayFromCurrentPeriod.value = show }
            return List(20) {
                compose.mainClock.advanceTimeByFrame()
                height()
            }
        }

        val collapsed = height()
        compose.mainClock.autoAdvance = false
        try {
            val entering = heightsAfter(true)
            val expanded = height()
            assertTrue(expanded > collapsed)
            assertTrue(entering.distinct().count { it > collapsed && it < expanded } >= 3)

            val exiting = heightsAfter(false)
            assertTrue(exiting.distinct().count { it > collapsed && it < expanded } >= 3)
            assertEquals(collapsed, height(), 1f)
        } finally {
            compose.mainClock.autoAdvance = true
        }
    }

    @Test fun dateSlidesInTheDirectionOfThePressedArrow() {
        val day = FinancePeriod(FinanceInterval.DAY, "2026-11-23")
        val period = mutableStateOf(day)
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        compose.setContent {
            DebtBookTheme {
                FinancePeriodControls(
                    period = period.value,
                    palette = bubbleBalancePalette(),
                    onPrevious = { period.value = period.value.shifted(-1) },
                    onNext = { period.value = period.value.shifted(1) },
                    onSelectPeriod = {},
                    onCurrentPeriod = null,
                )
            }
        }
        fun labelX(date: FinancePeriod) = compose.onNode(
            hasText(date.label(context.regionalDateLocale())) and SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult),
            useUnmergedTree = true,
        ).fetchSemanticsNode().positionInRoot.x

        val previous = day.shifted(-1)
        val initialX = labelX(day)
        compose.mainClock.autoAdvance = false
        try {
            compose.onNodeWithContentDescription(context.getString(R.string.finance_previous)).performClick()
            compose.mainClock.advanceTimeBy(80)
            val enteringFromLeft = labelX(previous)
            assertTrue(labelX(day) > initialX)
            compose.mainClock.advanceTimeBy(250)
            val previousX = labelX(previous)
            assertTrue(enteringFromLeft < previousX)

            compose.onNodeWithContentDescription(context.getString(R.string.finance_next)).performClick()
            compose.mainClock.advanceTimeBy(80)
            val enteringFromRight = labelX(day)
            assertTrue(labelX(previous) < previousX)
            compose.mainClock.advanceTimeBy(250)
            assertTrue(enteringFromRight > labelX(day))
        } finally {
            compose.mainClock.autoAdvance = true
        }
    }
}
