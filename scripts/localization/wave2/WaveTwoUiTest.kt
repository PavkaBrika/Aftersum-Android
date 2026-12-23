package com.breckneck.debtbook.debt

import android.content.Context
import android.content.res.Configuration
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.ui.geometry.Rect
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.*
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.*
import androidx.test.core.app.ApplicationProvider
import com.breckneck.debtbook.R
import com.breckneck.debtbook.app.EntryAnalytics
import com.breckneck.debtbook.app.EntryScreen
import com.breckneck.debtbook.core.navigation.FirstRunNavigationMotion
import com.breckneck.debtbook.core.onboarding.OnboardingPage
import com.breckneck.debtbook.core.onboarding.OnboardingScreen
import com.breckneck.debtbook.finance.FinanceTracking
import com.breckneck.debtbook.finance.main.FinanceDialMenu
import com.breckneck.debtbook.finance.main.FinanceDialState
import com.breckneck.debtbook.settings.synchronization.OnboardingBackupActions
import com.breckneck.debtbook.core.ui.components.BubbleAmountField
import com.breckneck.debtbook.core.ui.theme.DebtBookTheme
import com.breckneck.debtbook.debt.details.LoanCard
import com.breckneck.debtbook.finance.util.GetFinanceCategoryNameInLocalLanguage
import com.breckneck.deptbook.domain.model.DebtDomain
import com.breckneck.deptbook.domain.model.FinanceCategory
import com.breckneck.deptbook.domain.util.DecimalInput
import com.breckneck.deptbook.domain.util.FinanceCategoryState
import java.util.Locale
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = android.app.Application::class, qualifiers = "w320dp-h800dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class WaveTwoUiTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private val base = ApplicationProvider.getApplicationContext<Context>()
    private val languages = "ar-EG zh-TW ja-JP ko-KR nl-NL sv-SE nb-NO no-NO da-DK fi-FI cs-CZ en-US".split(" ")
    private var tag by mutableStateOf("ar-EG")

    private fun localized(tag: String) = base.createConfigurationContext(
        Configuration(base.resources.configuration).apply {
            setLocale(Locale.forLanguageTag(tag))
            fontScale = 1.3f
        }
    )

    private fun show(content: @Composable () -> Unit) = compose.setContent {
        val ctx = remember(tag) { localized(tag) }
        val config = ctx.resources.configuration
        val rtl = config.layoutDirection == View.LAYOUT_DIRECTION_RTL
        CompositionLocalProvider(
            LocalContext provides ctx,
            LocalConfiguration provides config,
            LocalLayoutDirection provides if (rtl) LayoutDirection.Rtl else LayoutDirection.Ltr,
            LocalDensity provides Density(2f, 1.3f),
        ) {
            DebtBookTheme(false) { Box(Modifier.width(320.dp)) { content() } }
        }
    }

    @Test fun firstRunAndDebtChoice() {
        show {
            key(tag) {
                var page by remember { mutableStateOf(OnboardingPage.WELCOME) }
                OnboardingScreen(
                    compose.activity.window, PaddingValues(0.dp), page, false, {}, true, null,
                    remember { FirstRunNavigationMotion() },
                    OnboardingBackupActions(false, false, false, {}, {}, {}),
                    {}, { page = it }, {}, {},
                )
            }
        }
        for (language in languages) {
            compose.runOnIdle { tag = language }
            val ctx = localized(language)
            compose.onNodeWithText(ctx.getString(R.string.first_entry_start)).assertIsDisplayed().performClick()
            compose.onNodeWithText(ctx.getString(R.string.first_entry_add_debt)).assertIsDisplayed()
        }
    }

    @Test fun quickExpenseMenuFollowsItsAnchor() {
        val analytics = EntryAnalytics(false) { _, _ -> }
        val tracking = FinanceTracking(analytics, EntryScreen.FINANCES, false, mutableListOf())
        val category = FinanceCategory(77, "Anna", FinanceCategoryState.EXPENSE, "#FFFFFF", 0)
        val dial = FinanceDialState(analytics)
        show { FinanceDialMenu(dial, listOf(category), tracking, false) {} }
        for (rtl in listOf(true, false)) {
            compose.runOnIdle {
                tag = if (rtl) "ar-EG" else "ja-JP"
                dial.anchor = if (rtl) Rect(32f, 800f, 144f, 912f) else Rect(496f, 800f, 608f, 912f)
                dial.open()
            }
            compose.onNodeWithText("Anna").assertIsDisplayed()
            compose.runOnIdle {
                val bounds = requireNotNull(dial.targets[category.id])
                assertEquals(32f, if (rtl) bounds.left else 640f - bounds.right, 1f)
            }
            compose.onNodeWithText("Anna").performClick()
            compose.runOnIdle { assertFalse(dial.expanded) }
        }
    }

    @Test fun partialRepaymentAndCategoryNamesAfterLanguageChanges() {
        var sign by mutableIntStateOf(1)
        var taps = 0
        show {
            LoanCard(
                DebtDomain(1, (sign * 100).toBigDecimal(), 1, "Anna · علي", "2025-01-01", recordedAsLoan = true),
                70.toBigDecimal(), "USD", "2025-01-02", true,
                repay = { taps++ }, actions = {}, due = {},
            )
        }
        val category = FinanceCategory(77, "Shopping", FinanceCategoryState.EXPENSE, "#FFFFFF", 0)
        val names = GetFinanceCategoryNameInLocalLanguage()
        for (language in languages) {
            val ctx = localized(language)
            assertEquals("Shopping", names.execute(category, ctx))
            assertEquals(ctx.getString(R.string.preset_shopping), names.execute(category.copy(preset = true), ctx))
            for (direction in listOf(1, -1)) {
                compose.runOnIdle { tag = language; sign = direction }
                val label = if (direction > 0) R.string.debt_remaining_to_receive else R.string.debt_remaining_to_repay
                compose.onNodeWithText(ctx.getString(label)).assertIsDisplayed()
                val button = compose.onNodeWithTag("repay-1").assertIsDisplayed().assertHasClickAction()
                assertEquals(if (language == "ar-EG") LayoutDirection.Rtl else LayoutDirection.Ltr,
                    button.fetchSemanticsNode().layoutInfo.layoutDirection)
                val before = taps
                button.performClick()
                compose.runOnIdle { assertEquals(before + 1, taps) }
            }
        }
    }

    @Test fun amountEntryAndReopening() {
        var state by mutableStateOf(TextFieldState())
        var edited = ""
        show { BubbleAmountField(state, "USD", { edited = it }) }
        val input = compose.onNode(hasSetTextAction())
        for (text in listOf("١٢٣٤٫٥٠", "١٬٢٣٤٫٥٠", "1234.50")) {
            input.performTextClearance()
            input.performTextInput(text)
            compose.runOnIdle {
                assertEquals("1234.50", edited)
                val value = requireNotNull(DecimalInput.parse(edited))
                state = TextFieldState(DecimalInput.format(value, Locale.forLanguageTag(tag), "USD"))
            }
            input.performTextReplacement("١٢٣٤٫٥١")
            input.performTextReplacement("١٬٢٣")
            compose.runOnIdle { assertEquals("1234.51", state.text.toString()) }
        }
        compose.runOnIdle { tag = "zh-TW" }
        input.performTextReplacement("123456789012345678.91")
        compose.runOnIdle { assertEquals("123456789012345678.91", edited) }
    }
}
