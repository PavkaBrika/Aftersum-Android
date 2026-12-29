package com.breckneck.debtbook.debt

import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.*
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.*
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.*
import androidx.lifecycle.MutableLiveData
import com.breckneck.debtbook.R
import com.breckneck.debtbook.core.navigation.FirstRunNavigationMotion
import com.breckneck.debtbook.core.onboarding.OnboardingPage
import com.breckneck.debtbook.core.onboarding.OnboardingScreen
import com.breckneck.debtbook.core.ui.theme.DebtBookTheme
import com.breckneck.debtbook.debt.details.*
import com.breckneck.debtbook.finance.create.*
import com.breckneck.debtbook.finance.main.*
import com.breckneck.debtbook.goal.main.*
import com.breckneck.debtbook.goal.main.mapper.toUi
import com.breckneck.debtbook.goal.main.screen.GoalsScreen
import com.breckneck.debtbook.reminders.HabitReminderCopy
import com.breckneck.debtbook.settings.ads.*
import com.breckneck.debtbook.settings.main.AppTheme
import com.breckneck.debtbook.settings.main.SettingsScreen
import com.breckneck.debtbook.settings.synchronization.OnboardingBackupActions
import com.breckneck.deptbook.domain.model.*
import com.breckneck.deptbook.domain.util.*
import com.breckneck.deptbook.domain.util.FinanceCategoryState.*
import java.io.File
import java.util.*
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.*
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever
import org.orbitmvi.orbit.viewmodel.container

@org.junit.runner.RunWith(org.robolectric.RobolectricTestRunner::class)
@org.robolectric.annotation.Config(
    sdk = [33],
    application = android.app.Application::class,
    qualifiers = "w432dp-h960dp-400dpi",
)
@org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
class SeriesTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    val folder = File(System.getProperty("waveOutput"))

    @Test fun flows() = render(false)

    @Test
    @org.robolectric.annotation.Config(qualifiers = "w320dp-h720dp-xhdpi")
    fun narrowScreens() = render(true)

    @Test fun smoke() = render(false, smoke = true)

    private fun render(narrow: Boolean, smoke: Boolean = false) {
        val base =
            androidx.test.core.app.ApplicationProvider.getApplicationContext<
                android.content.Context
            >()
        lateinit var root: android.view.View
        var keyName by mutableStateOf("")
        var scene by mutableStateOf<@Composable () -> Unit>({})
        compose.setContent {
            root = LocalView.current
            key(keyName) {
                val config =
                    Configuration(base.resources.configuration).apply {
                        setLocale(Locale.getDefault())
                    }
                if (narrow) config.fontScale = 1.3f
                val ctx = base.createConfigurationContext(config)
                val density = LocalDensity.current
                CompositionLocalProvider(
                    LocalContext provides ctx,
                    LocalConfiguration provides config,
                    LocalDensity provides Density(density.density, config.fontScale),
                ) {
                    DebtBookTheme(false) {
                        Box(Modifier.fillMaxSize().testTag("panel")) { scene() }
                    }
                }
            }
        }
        val original = Locale.getDefault()
        try {
            renderMarkets(base, root, narrow, smoke) { key, content ->
                keyName = key
                scene = content
            }
        } finally {
            Locale.setDefault(original)
        }
    }

    private fun renderMarkets(
        base: android.content.Context,
        root: android.view.View,
        narrow: Boolean,
        smoke: Boolean,
        show: (String, @Composable () -> Unit) -> Unit,
    ) {
        val padding = PaddingValues(top = 16.dp, bottom = 12.dp)
        val markets = File(System.getProperty("markets")).readLines()
        val legacy =
            listOf("en-US|USD", "ru-RU|RUB", "fr-FR|EUR", "de-DE|EUR", "ja-JP|JPY").map {
                val tag = it.substringBefore('|')
                "$tag|$it|10|Anna|🚲|☕"
            }
        for (line in if (smoke) markets + legacy else markets) {
            val fields = line.split("|")
            val (market, tag, code, u, name) = fields
            if (narrow && market !in setOf("pl-PL", "tr-TR", "hi-IN", "vi", "kk")) continue
            val factor = u.toBigDecimal()
            val dest =
                File(
                        folder,
                        if (smoke) "smoke/$market"
                        else if (narrow) "narrow/$market" else "$market/raw",
                    )
                    .apply { mkdirs() }
            fun capture(screen: String, body: @Composable () -> Unit) {
                compose.runOnIdle { show(market + screen, body) }
                compose.waitForIdle()
                compose.mainClock.advanceTimeBy(1600)
                compose.waitForIdle()
                val bitmap =
                    compose.runOnIdle {
                        Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888)
                            .apply {
                                val canvas = Canvas(this)
                                canvas.drawColor(android.graphics.Color.WHITE)
                                root.draw(canvas)
                            }
                    }
                File(dest, "$screen.png").outputStream().use {
                    bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
                }
                bitmap.recycle()
            }
            Locale.setDefault(Locale.forLanguageTag(tag))
            val ctx =
                base.createConfigurationContext(
                    Configuration(base.resources.configuration).apply {
                        setLocale(Locale.getDefault())
                    }
                )
            if (smoke) {
                for (page in listOf(OnboardingPage.WELCOME, OnboardingPage.CHOICE)) {
                    capture(page.name) {
                        OnboardingScreen(
                            compose.activity.window,
                            padding,
                            page,
                            false,
                            {},
                            true,
                            null,
                            remember { FirstRunNavigationMotion() },
                            OnboardingBackupActions(false, false, false, {}, {}, {}),
                            {},
                            {},
                            {},
                            {},
                        )
                    }
                }
                capture("settings") {
                    SettingsScreen(
                        padding,
                        code,
                        AppTheme.LIGHT,
                        false,
                        false,
                        {},
                        {},
                        {},
                        {},
                        {},
                        {},
                        {},
                        null,
                        adRemovalPrice = 39900,
                        onExternal = {},
                    )
                }
                compose
                    .onAllNodesWithText(ctx.getString(R.string.settings))
                    .onFirst()
                    .assertExists()
                val purchase = mock<RemoveAdsViewModel>()
                whenever(purchase.available).thenReturn(true)
                whenever(purchase.analytics).thenReturn(PurchaseAnalytics({ _, _ -> }))
                val state = MutableStateFlow(RemoveAdsUiState())
                whenever(purchase.state).thenReturn(state)
                for (status in listOf(PurchaseState.Available, PurchaseState.Pending)) {
                    state.value = RemoveAdsUiState(RemoveAdsStatus(status, 39900), canPay = true)
                    capture(status.name) { RemoveAdsScreen(purchase, padding, false, {}, {}) }
                    val label =
                        if (status == PurchaseState.Available) R.string.remove_ads_buy
                        else R.string.remove_ads_continue
                    compose.onNodeWithText(ctx.getString(label, "399")).assertExists()
                }
                val reminders =
                    HabitReminderCopy.entries.flatMap { kind ->
                        listOf(false, true)
                            .map { alternate ->
                                val copy = kind.text(alternate)
                                ctx.getString(copy.title) + " — " + ctx.getString(copy.body)
                            }
                            .distinct()
                    }
                Assert.assertTrue(reminders.all { it.isNotBlank() })
                File(dest, "reminders.txt").writeText(reminders.joinToString("\n"))
                if (market !in legacy.map { it.substringBefore('|') }) continue
            }
            val titles =
                listOf(
                        R.string.food,
                        R.string.preset_dining,
                        R.string.preset_transport,
                        R.string.salary,
                        R.string.presents,
                        R.string.investments,
                        R.string.other,
                    )
                    .map { ctx.getString(it) }
            val icons = listOf(0x1F96C, 0x2615, 0x1F68C, 0x1F4BC, 0x1F381, 0x1F4C8, 0x1F4B0)
            val colors =
                listOf("#84CF9D", "#FFB07C", "#94B8EF", "#94B8EF", "#F4A0BD", "#84CF9D", "#FFD86D")
            val groups =
                listOf(60, 28, 12, 180, 40, 20, 10).mapIndexed { i, units ->
                    val day = "2025-11-0" + (i + 1)
                    val cat =
                        FinanceCategory(
                            i + 1,
                            titles[i],
                            if (i < 3) EXPENSE else INCOME,
                            colors[i],
                            icons[i],
                        )
                    val entry =
                        Finance(
                            i + 1,
                            units.toBigDecimal() * factor,
                            LedgerDate.localDate(day)!!,
                            null,
                            cat.id,
                            code,
                            day,
                        )
                    FinanceCategoryWithFinances(cat, financeList = mutableListOf(entry))
                }
            for ((kind, screen) in listOf(EXPENSE to "01-month", INCOME to "05-year")) {
                val period =
                    FinancePeriod(
                        if (kind == INCOME) FinanceInterval.YEAR else FinanceInterval.MONTH,
                        "2025-11-15",
                    )
                val summary =
                    FinanceSummary(
                        code,
                        kind,
                        period,
                        summarizeFinances(groups, code, period),
                        availableCurrencies = listOf(code),
                    )
                capture(screen) { FinanceAnalyticsScreen(summary, padding, {}, {}, {}, {}, {}) }
            }
            val goalVm = mock<GoalsViewModel>()
            val goal =
                Goal(
                    1,
                    fields[5],
                    200.toBigDecimal() * factor,
                    80.toBigDecimal() * factor,
                    code,
                    null,
                    LedgerDate.localDate("2025-11-01")!!,
                    null,
                )
            val list =
                listOf(
                    goal.toUi(),
                    goal
                        .copy(
                            id = 2,
                            name = "🚲",
                            sum = 100.toBigDecimal() * factor,
                            savedSum = 70.toBigDecimal() * factor,
                        )
                        .toUi(),
                    goal
                        .copy(
                            id = 3,
                            name = "💻",
                            sum = 300.toBigDecimal() * factor,
                            savedSum = 60.toBigDecimal() * factor,
                        )
                        .toUi(),
                )
            val container =
                goalVm.container<GoalsState, GoalsSideEffect>(
                    initialState = GoalsState(list, ListState.RECEIVED)
                )
            whenever(goalVm.container).thenReturn(container)
            capture("03-goal") { GoalsScreen(goalVm, padding, { false }, {}, {}) }
            val loan =
                DebtDomain(
                    1,
                    100.toBigDecimal() * factor,
                    1,
                    null,
                    "2025-11-03",
                    recordedAsLoan = true,
                )
            val paid =
                DebtDomain(
                    2,
                    (-30).toBigDecimal() * factor,
                    1,
                    null,
                    "2025-11-04",
                    repaymentOfId = 1,
                )
            val debts = listOf(loan, paid)
            val amount = 70.toBigDecimal() * factor
            val person = HumanDomain(1, name, amount, code)
            val vm = mock<DebtDetailsViewModel>()
            whenever(vm.humanName).thenReturn(MutableLiveData(name))
            whenever(vm.humanPhoto).thenReturn(MutableLiveData(null))
            whenever(vm.humanCurrency).thenReturn(code)
            whenever(vm.overallSum).thenReturn(MutableLiveData(amount))
            whenever(vm.journal)
                .thenReturn(MutableLiveData(CardJournal(person, debts, emptyList())))
            whenever(vm.cardMode).thenReturn(MutableLiveData(CardMode.DEBTS))
            whenever(vm.screenState).thenReturn(MutableLiveData(DebtDetailsState.SUCCESS))
            whenever(vm.isDeleting).thenReturn(MutableLiveData(false))
            whenever(vm.visibleDebtRows).thenReturn(MutableLiveData(listOf(paid, loan)))
            whenever(vm.repaymentToReveal).thenReturn(MutableLiveData(null))
            whenever(vm.visibleJournalRows).thenReturn(MutableLiveData(emptyList()))
            whenever(vm.loans).thenReturn(MutableLiveData(PersonDebtHistory.from(debts)))
            whenever(vm.section).thenReturn(MutableLiveData(DebtSection.OPEN))
            whenever(vm.upgradeProgress).thenReturn(MutableStateFlow(null))
            whenever(vm.openingAdjustment).thenReturn(MutableLiveData(0.toBigDecimal()))
            whenever(vm.refreshFailed).thenReturn(MutableLiveData(false))
            whenever(vm.debtOrder).thenReturn(MutableLiveData(DebtOrderAttribute.Date to true))
            whenever(vm.debtFilter).thenReturn(MutableLiveData(Filter.ALL))
            whenever(vm.humanId).thenReturn(1)
            capture("04-debt") {
                DebtDetailsScreen(
                    vm,
                    padding,
                    {},
                    { _, _, _ -> },
                    {},
                    {},
                    {},
                    {},
                    {},
                    remember { SnackbarHostState() },
                )
            }
            val form = mock<CreateFinanceViewModel>()
            val purchase = 2.toBigDecimal() * factor
            whenever(form.direction).thenReturn(MutableLiveData(EXPENSE))
            whenever(form.draftCurrency).thenReturn(MutableLiveData(code))
            whenever(form.currency).thenReturn(code)
            whenever(form.categoryId).thenReturn(MutableLiveData(2))
            whenever(form.categories)
                .thenReturn(
                    MutableLiveData(listOf(FinanceCategoryOption(groups[1].financeCategory, true)))
                )
            whenever(form.saveState)
                .thenReturn(MutableLiveData(CreateFinanceViewModel.SaveState.IDLE))
            whenever(form.categoryChanging).thenReturn(MutableLiveData(false))
            whenever(form.loadFailed).thenReturn(MutableLiveData(false))
            whenever(form.draftNumber).thenReturn(MutableLiveData(0))
            whenever(form.amount).thenReturn(purchase.toPlainString())
            whenever(form.comment).thenReturn(fields[6])
            whenever(form.parsedAmount()).thenReturn(purchase)
            whenever(form.canChangeCurrency).thenReturn(true)
            whenever(form.canSubmit).thenReturn(true)
            whenever(form.day).thenReturn(MutableLiveData("2025-11-04"))
            capture("02-expense") {
                CreateFinanceScreen(
                    form,
                    padding,
                    {},
                    false,
                    null,
                    true,
                    {},
                    {},
                    {},
                    {},
                    {},
                    false,
                    {},
                )
            }
        }
    }
}
