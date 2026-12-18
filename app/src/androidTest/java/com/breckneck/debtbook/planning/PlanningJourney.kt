package com.breckneck.debtbook.planning

import android.content.Context
import android.graphics.Bitmap
import android.view.KeyEvent
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import com.breckneck.debtbook.BuildConfig
import com.breckneck.debtbook.R
import com.breckneck.debtbook.app.App
import com.breckneck.debtbook.core.onboarding.FirstEntrySection
import com.breckneck.debtbook.core.subscription.DebugSubscriptionAccess
import com.breckneck.debtbook.core.ui.awaitRoute
import com.breckneck.debtbook.core.ui.hideKeyboardBeforeBack
import com.breckneck.debtbook.finance.financeMoney
import com.breckneck.debtbook.finance.main.FINANCE_FEED_INTERVAL
import com.breckneck.debtbook.finance.main.LAST_FINANCE_ENTRY_DIRECTION
import com.breckneck.debtbook.testing.finishLauncherActivities
import com.breckneck.debtbook.testing.launchFromFirstRunLauncher
import com.breckneck.debtbook.testing.markIntroComplete
import com.breckneck.debtbook.testing.onResumedLauncherActivity
import com.breckneck.debtbook.testing.screenBitmap
import com.breckneck.deptbook.domain.model.*
import com.breckneck.deptbook.domain.util.FinanceCategoryState
import com.breckneck.deptbook.domain.util.LedgerDate
import org.junit.After
import org.junit.Before
import org.junit.Rule
import repository.AppDataRepositoryImpl
import java.io.File
import java.util.Date

/** Use only on a dedicated test device. The same fixtures drive the normal tabs and the overview. */
abstract class PlanningJourney {
    @get:Rule val compose = createEmptyComposeRule()
    protected val context = ApplicationProvider.getApplicationContext<Context>()
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    protected val repo = AppDataRepositoryImpl(context)
    private val before = repo.getAllAppData()
    private val prefs = context.getSharedPreferences("shared_prefs_settings", Context.MODE_PRIVATE)
    private val saved = prefs.all
    private val subscribed = DebugSubscriptionAccess(context).isActive.value
    protected open val weeklyFeed = false
    protected val today = LedgerDate.today()
    protected fun day(delta: Int) = LedgerDate.dayFromPickerMillis(LedgerDate.pickerMillis(today) + delta * 86_400_000L)
    protected fun rub(value: Int) = value.toBigDecimal().financeMoney("RUB")

    protected fun fixture(): AppDataLists {
        val now = requireNotNull(LedgerDate.localDate(today))
        fun purchase(id: Int, sum: Int, note: String, category: Int) =
            Finance(id, sum.toBigDecimal(), now, note, category, "RUB", today)
        val cafe = FinanceCategory(1, "Кафе", FinanceCategoryState.EXPENSE, "#C5E1A5", 0x2615)
        val mike = HumanDomain(1, "Михаил Орлов", (-4200).toBigDecimal(), "RUB", 0.toBigDecimal())
        val ann = HumanDomain(2, "Анна Соколова", 12400.toBigDecimal(), "RUB", 0.toBigDecimal())
        val goal = Goal(1, "Наушники", 18000.toBigDecimal(), 12000.toBigDecimal(), "RUB", null, now,
            LedgerDate.localDate(day(6)), goalDay = day(6))
        return AppDataLists(
            humanList = listOf(mike, ann),
            debtList = listOf(
                DebtDomain(1, mike.sumDebt, 1, "Билеты", day(-12), dueDay = day(-2), recordedAsLoan = true),
                DebtDomain(2, ann.sumDebt, 2, "Доставка", day(-7), dueDay = today, recordedAsLoan = true),
            ),
            financeCategoryList = listOf(
                cafe, cafe.copy(id = 2, name = "Продукты"), cafe.copy(id = 3, name = "Сервис", archived = true),
                cafe.copy(id = 4, name = "Оплата", state = FinanceCategoryState.INCOME),
            ),
            financeList = listOf(
                purchase(1, 960, "Кофемашина в кафе", 1), purchase(2, 3650, "Покупки в супермаркете", 2),
                Finance(3, 12.toBigDecimal(), Date(0), "Фильтр кофемашины", 3, "EUR", "2025-04-18"),
                purchase(4, 25000, "Аванс за монтаж", 4),
            ),
            goalList = listOf(
                goal, goal.copy(id = 2, name = "Путешествие", sum = 90000.toBigDecimal(),
                    goalDay = day(30), goalDate = LedgerDate.localDate(day(30))),
            ),
            goalDepositList = emptyList(),
        )
    }

    protected open fun initialData() = fixture()

    @Before fun start() {
        repo.replaceAllAppData(initialData())
        markIntroComplete(context)
        FirstEntrySection.entries.forEach { (context.applicationContext as App).onboarding.recordCreated(it) }
        val dark = InstrumentationRegistry.getArguments().getString("theme") == "dark"
        prefs.edit().putBoolean("ads_disabled", true).putBoolean("pin_code_is_enabled", false)
            .putString("app_theme", if (dark) "DARK" else "LIGHT")
            .putString("finance_currency", "RUB").putString("default_currency", "RUB")
            .putString(FINANCE_FEED_INTERVAL, if (weeklyFeed) "WEEK" else "MONTH")
            .remove(LAST_FINANCE_ENTRY_DIRECTION)
            .putInt("debts_quantity_for_app_rate_dialog_show", Int.MAX_VALUE).commit()
        context.launchFromFirstRunLauncher()
    }

    @After fun finish() {
        try {
            if (BuildConfig.PLUS_ENABLED && DebugSubscriptionAccess(context).isActive.value != subscribed) {
                finishLauncherActivities()
                context.launchFromFirstRunLauncher()
                settings(legacyPlus = subscribed)
            }
        } finally {
            finishLauncherActivities()
            repo.replaceAllAppData(before)
            val edit = prefs.edit()
            for (key in listOf(
                "ads_disabled", "pin_code_is_enabled", "app_theme", "finance_currency", "default_currency",
                "debts_quantity_for_app_rate_dialog_show", LAST_FINANCE_ENTRY_DIRECTION, FINANCE_FEED_INTERVAL,
            )) {
                when (val old = saved[key]) {
                    is String -> edit.putString(key, old)
                    is Boolean -> edit.putBoolean(key, old)
                    is Int -> edit.putInt(key, old)
                    null -> edit.remove(key)
                }
            }
            edit.commit()
        }
    }

    protected fun settings(legacyPlus: Boolean = false) {
        tab("settings")
        if (!BuildConfig.PLUS_ENABLED) return
        val paid = legacyPlus
        act(R.string.dev_menu)
        compose.awaitRoute("DevMenu")
        val toggle = node(hasText(str(R.string.dev_subscription)) and hasClickAction()).performScrollTo()
        if (DebugSubscriptionAccess(context).isActive.value != paid) toggle.performClick()
        if (paid) toggle.assertIsOn() else toggle.assertIsOff()
        act(R.string.back)
        compose.awaitRoute("Settings")
    }

    protected fun tab(name: String) {
        node(hasTestTag("bottomTab-$name")).performClick()
        compose.awaitRoute(name.replaceFirstChar { it.uppercaseChar() })
    }

    protected fun node(matcher: SemanticsMatcher): SemanticsNodeInteraction {
        try {
            compose.waitUntil(10000) {
                compose.onAllNodes(matcher).fetchSemanticsNodes(atLeastOneRootRequired = false).isNotEmpty()
            }
        } catch (e: ComposeTimeoutException) {
            capture("missing")
            throw AssertionError("Missing ${matcher.description}", e)
        }
        return compose.onNode(matcher)
    }

    protected fun str(id: Int, vararg values: Any) =
        if (values.isEmpty()) context.getString(id) else context.getString(id, *values)
    protected fun act(id: Int) = act(str(id))
    protected fun act(text: String) {
        node((hasText(text) or hasContentDescription(text)) and hasClickAction() and isEnabled())
            .performSemanticsAction(SemanticsActions.OnClick)
        compose.waitForIdle()
    }
    protected fun text(id: Int) = node(hasText(str(id)))

    protected fun checkOffer(title: Int, source: String, route: String) {
        act(R.string.plus_plans)
        compose.awaitRoute("Plus")
        text(title).assertIsDisplayed()
        capture("plus-$source")
        back()
        compose.awaitRoute(route)
    }
    protected fun input(id: Int, value: String) {
        val input = node(hasSetTextAction() and hasText(str(id)))
        if (!input.isDisplayed()) input.performScrollTo()
        input.performTextReplacement(value)
    }
    protected fun scrollTo(matcher: SemanticsMatcher) {
        node(hasScrollToIndexAction()).performScrollToNode(matcher)
    }
    protected fun hideKeyboard() {
        lateinit var window: android.view.Window
        onResumedLauncherActivity { window = it.window }
        compose.hideKeyboardBeforeBack(window)
    }
    protected fun back() {
        instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
        compose.waitForIdle()
    }
    protected fun capture(label: String) {
        compose.waitForIdle()
        instrumentation.uiAutomation.waitForIdle(250, 3000)
        val bitmap = instrumentation.uiAutomation.screenBitmap()
        File(context.getExternalFilesDir(null), "plans-$label.png").outputStream().use {
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
        bitmap.recycle()
    }
}
