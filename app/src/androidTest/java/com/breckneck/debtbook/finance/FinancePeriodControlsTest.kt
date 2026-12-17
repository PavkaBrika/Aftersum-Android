package com.breckneck.debtbook.finance

import android.text.format.DateFormat
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.width
import androidx.compose.material3.DatePickerDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.unit.dp
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import com.breckneck.debtbook.R
import com.breckneck.debtbook.common.regionalDateLocale
import androidx.compose.foundation.layout.Column
import androidx.compose.ui.test.click
import androidx.compose.ui.test.performTouchInput
import com.breckneck.debtbook.finance.main.FinanceOverview
import java.math.BigDecimal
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

    @Test
    @SdkSuppress(minSdkVersion = 26)
    fun neutralPeriodOutlineContrastsWithOperationRows() {
        fun paper(night: Boolean) = if (night) Color(0xFF1C2329) else Color.White
        val dark = mutableStateOf(false)
        val period = FinancePeriod(FinanceInterval.MONTH, LedgerDate.today())
        compose.setContent {
            DebtBookTheme(darkTheme = dark.value) {
                Column(Modifier.width(288.dp).background(paper(dark.value)).testTag("period")) {
                    FinancePeriodControls(period, {}, {}, {})
                }
            }
        }
        for (night in listOf(false, true)) {
            compose.runOnIdle { dark.value = night }
            val pixels = compose.onNodeWithTag("period").captureToImage().toPixelMap()
            val fill = paper(night)
            for (x in listOf(pixels.width / 12, pixels.width / 2, pixels.width * 11 / 12)) {
                assertEquals(fill, pixels[x, pixels.height / 6])
                val edge = pixels[x, 0].luminance()
                val row = fill.luminance()
                val contrast = (maxOf(edge, row) + .05f) / (minOf(edge, row) + .05f)
                assertTrue("Period border contrast at x=$x is $contrast", contrast >= 3f)
            }
        }
    }

    @Test fun arrowsStayPutAcrossYearsAndBalanceChanges() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val initial = FinancePeriod(FinanceInterval.MONTH, LedgerDate.today())
        val period = mutableStateOf(initial)
        compose.setContent {
            DebtBookTheme {
                Column(Modifier.width(288.dp).testTag("period")) {
                    FinanceOverview("RUB", BigDecimal.ZERO,
                        if (period.value == initial) BigDecimal("9999999999.99") else BigDecimal.ZERO, {}, true)
                    FinancePeriodControls(period.value, { period.value = period.value.shifted(it) },
                        { error("Opened the picker") }, { period.value = it })
                }
            }
        }
        fun button(id: Int) = compose.onNodeWithContentDescription(context.getString(id))
        val arrows = listOf(R.string.finance_next, R.string.finance_previous)
        val positions = arrows.map { button(it).fetchSemanticsNode().boundsInRoot.center }
        val area = compose.onNodeWithTag("period")
        val origin = area.fetchSemanticsNode().boundsInRoot.topLeft
        arrows.forEachIndexed { index, _ ->
            repeat(14) {
                area.performTouchInput { click(positions[index] - origin) }
                compose.waitForIdle()
                assertEquals(positions, arrows.map { button(it).fetchSemanticsNode().boundsInRoot.center })
            }
            assertEquals(initial.shifted(if (index == 0) 14 else -14), period.value)
            button(R.string.finance_current_period).assertIsDisplayed().performClick()
            assertEquals(initial, period.value)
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
                    onStep = { period.value = period.value.shifted(it) },
                    onSelectPeriod = {},
                    onReset = { period.value = it },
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
