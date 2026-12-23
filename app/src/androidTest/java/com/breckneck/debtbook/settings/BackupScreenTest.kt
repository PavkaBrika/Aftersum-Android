package com.breckneck.debtbook.settings

import com.breckneck.debtbook.core.ui.awaitRoute
import com.breckneck.debtbook.core.ui.scrollIntoViewIfNeeded
import com.breckneck.debtbook.core.ui.routeIsVisible
import android.app.Activity
import android.app.Instrumentation
import android.content.Intent
import android.content.IntentFilter
import android.os.PatternMatcher
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.text.style.TextDecoration
import androidx.core.text.HtmlCompat
import org.junit.Rule
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.espresso.Espresso.pressBack
import androidx.test.platform.app.InstrumentationRegistry
import com.breckneck.debtbook.R
import com.breckneck.debtbook.app.App
import com.breckneck.debtbook.core.MainActivity
import com.breckneck.debtbook.debt.openDebts
import com.breckneck.debtbook.reminders.HabitReminders
import com.breckneck.debtbook.settings.main.AppTheme
import com.breckneck.debtbook.settings.synchronization.SynchronizationViewModel
import com.breckneck.debtbook.testing.finishLauncherActivities
import com.breckneck.debtbook.testing.launchFromFirstRunLauncher
import com.breckneck.debtbook.testing.onboardingAction
import com.breckneck.debtbook.testing.openFirstRunRestore
import com.breckneck.debtbook.testing.recreateLauncherActivity
import com.breckneck.deptbook.domain.backup.BackupCodec
import com.breckneck.deptbook.domain.backup.FirstEntryHistory
import com.breckneck.deptbook.domain.model.*
import com.breckneck.deptbook.domain.reminders.ReminderCadence
import com.breckneck.deptbook.domain.reminders.ReminderKind
import com.breckneck.deptbook.domain.reminders.ReminderTarget
import com.breckneck.deptbook.domain.util.FinanceCategoryState
import com.google.android.gms.common.ConnectionResult
import com.google.android.gms.common.GoogleApiAvailability
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.After
import org.junit.Before
import org.junit.Test
import repository.AppDataRepositoryImpl
import java.io.File
import java.math.BigDecimal
import java.util.Date

class BackupScreenTest {
    @get:Rule val compose = createEmptyComposeRule()
    private fun action(id: Int): SemanticsNodeInteraction {
        val matcher = hasText(context.getString(id)) and hasClickAction()
        compose.waitUntil(10_000) { compose.onAllNodes(matcher).fetchSemanticsNodes(atLeastOneRootRequired = false).isNotEmpty() }
        return compose.onNode(matcher)
    }
    private fun openBackup() {
        // A coordinate tap at the bottom of the viewport can hit the floating tab bar.
        action(R.string.synchronization).performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
    }

    private fun closeSheet() = compose.onNodeWithContentDescription(context.getString(R.string.cancel))
        .scrollIntoViewIfNeeded().performClick()
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val prefs get() = context.getSharedPreferences("shared_prefs_settings", Context.MODE_PRIVATE)
    private lateinit var originalPrefs: Map<String, *>

    @Before fun suppressUnrelatedPrompts() {
        originalPrefs = prefs.all
        prefs.edit().putBoolean("ads_disabled", true).putBoolean("pin_code_is_enabled", false)
            .putInt("debts_quantity_for_app_rate_dialog_show", Int.MAX_VALUE).commit()
    }

    @After fun restorePreferences() {
        val edit = prefs.edit()
        for (key in listOf("ads_disabled", "pin_code_is_enabled", "debts_quantity_for_app_rate_dialog_show", "is_authorized")) {
            when (val original = originalPrefs[key]) {
                is Int -> edit.putInt(key, original)
                is Boolean -> edit.putBoolean(key, original)
                null -> edit.remove(key)
            }
        }
        edit.commit()
    }
    private fun await(details: () -> String = { "" }, condition: () -> Boolean) {
        val end = System.currentTimeMillis() + 10000
        while (!condition()) { if (System.currentTimeMillis() > end) fail("Backup UI timed out: ${details()}"); Thread.sleep(50) }
    }
    private fun snapshot(id: Int, sum: String) = AppDataLists(
        listOf(HumanDomain(id, "Backup screen", sum.toBigDecimal(), "EUR", BigDecimal.ZERO)),
        listOf(DebtDomain(id, sum.toBigDecimal(), id, null, "2026-11-15")),
        emptyList(), emptyList(), emptyList(), emptyList(),
    )
    private fun capture(name: String) {
        InstrumentationRegistry.getInstrumentation().waitForIdleSync()
        Thread.sleep(250)
        val bitmap = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
        File(context.getExternalFilesDir(null), name).outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        bitmap.recycle()
    }

    @Test fun signedOutNoticeLinksToThePrivacyPolicy() {
        assumeTrue(GoogleApiAvailability.getInstance().isGooglePlayServicesAvailable(context) == ConnectionResult.SUCCESS)
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val url = Uri.parse(context.getString(R.string.privacy_policy_url))
        val filter = IntentFilter(Intent.ACTION_VIEW).apply {
            addDataScheme(requireNotNull(url.scheme))
            addDataAuthority(requireNotNull(url.host), null)
            addDataPath(requireNotNull(url.path), PatternMatcher.PATTERN_LITERAL)
        }
        val privacyIntent = instrumentation.addMonitor(filter, null, true)
        prefs.edit().putBoolean("is_authorized", false).commit()
        try {
            ActivityScenario.launch(MainActivity::class.java).use {
                action(R.string.settings).performClick()
                val summary = context.getString(R.string.backup_formats)
                assertTrue(summary.startsWith("Drive / "))
                action(R.string.synchronization).performScrollTo().assertTextContains(summary).performClick()
                val signIn = action(R.string.sign_in_with_google)
                val text = HtmlCompat.fromHtml(
                    context.getString(R.string.backup_drive_privacy_notice),
                    HtmlCompat.FROM_HTML_MODE_COMPACT,
                ).toString()
                val notice = compose.onNodeWithText(text).performScrollTo().assertHasClickAction().assertIsEnabled()
                val label = notice.fetchSemanticsNode().config[SemanticsProperties.Text].single()
                val link = label.spanStyles.single { it.item.textDecoration == TextDecoration.Underline }
                assertTrue(link.start > 0 && link.end < label.length)
                val fileHeading = compose.onNodeWithText(context.getString(R.string.backup_local_title)).fetchSemanticsNode()
                val noticeTop = notice.fetchSemanticsNode().positionInRoot.y
                assertTrue(noticeTop > signIn.fetchSemanticsNode().positionInRoot.y && noticeTop < fileHeading.positionInRoot.y)
                capture("settings-backup-privacy.png")
                notice.performTouchInput { click(Offset(8f, center.y / 2f)) }
                compose.waitForIdle()
                assertEquals(1, privacyIntent.hits)
            }
        } finally {
            instrumentation.removeMonitor(privacyIntent)
        }
    }

    @Test fun signInShowsProgressAndCancellationEnablesRetry() {
        assumeTrue(GoogleApiAvailability.getInstance().isGooglePlayServicesAvailable(context) == ConnectionResult.SUCCESS)
        prefs.edit().putBoolean("is_authorized", false).commit()
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val cancelledSignIn = instrumentation.addMonitor(
            "com.google.android.gms.auth.api.signin.internal.SignInHubActivity",
            Instrumentation.ActivityResult(Activity.RESULT_CANCELED, null),
            true,
        )
        try {
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                action(R.string.settings).performClick()
                openBackup()
                val signIn = action(R.string.sign_in_with_google)
                lateinit var vm: SynchronizationViewModel
                scenario.onActivity { activity ->
                    vm = activity.backupFixtureModel()
                    assertTrue(vm.startDriveSignIn())
                    assertFalse(vm.startDriveSignIn())
                }

                val progress = SemanticsMatcher.keyIsDefined(SemanticsProperties.ProgressBarRangeInfo)
                val signInRow = hasClickAction() and hasAnyDescendant(hasText(context.getString(R.string.sign_in_with_google)))
                signIn.assertIsNotEnabled()
                compose.onNode(progress and hasAnyAncestor(signInRow), useUnmergedTree = true).assertIsDisplayed()
                scenario.onActivity { vm.finishDriveSignIn() }

                signIn.assertIsEnabled().performClick()
                compose.waitUntil(5_000) { cancelledSignIn.hits == 1 && vm.driveSignInPending.value == false }
                signIn.assertIsEnabled()
                compose.onAllNodes(progress, useUnmergedTree = true).assertCountEquals(0)
                assertFalse(vm.isAuthorized.value == true)
            }
        } finally {
            instrumentation.removeMonitor(cancelledSignIn)
        }
    }

    @Test fun edgeSwipeRevealsSettingsAndPopsOnlyOnCommit() {
        requirePredictiveGestures(context)
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            action(R.string.settings).performClick()
            openBackup()
            action(R.string.backup_export_file).assertIsEnabled()
            compose.awaitRoute("Backup")
            for (cancel in listOf(true, false)) {
                instrumentation.edgeSwipe(cancel) {
                    capture("bubble-settings-back-preview.png")
                    assertTrue("Settings visible during swipe", compose.routeIsVisible("Settings"))
                    assertTrue("Backup follows the pointer",
                        compose.onNodeWithTag("Backup").fetchSemanticsNode().boundsInRoot.left > 0f)
                }
                compose.awaitRoute(if (cancel) "Backup" else "Settings")
                if (cancel) {
                    action(R.string.backup_export_file).assertIsDisplayed()
                    instrumentation.waitForIdleSync()
                    Thread.sleep(350)
                }
                else action(R.string.pin_code_lock).assertExists()
            }
        }
    }

    @Test fun filePreviewShowsSeparateTransactionDebtAndGoalCounts() {
        prefs.edit().putBoolean("is_authorized", false).commit()
        val empty = AppDataLists(
            emptyList(), emptyList(), emptyList(),
            listOf(FinanceCategory(1, "Food", FinanceCategoryState.EXPENSE, "#123456", 123)),
            emptyList(), emptyList(),
        )
        val date = Date(1794700800000L)
        val firstLoan = DebtDomain(1, BigDecimal("300"), 1, null, "2026-11-15", recordedAsLoan = true)
        val secondLoan = firstLoan.copy(id = 2, sum = BigDecimal("700"))
        val repayment = DebtDomain(
            3, BigDecimal("-100"), 1, null, "2026-11-16",
            repaymentOfId = firstLoan.id, operationId = "preview-payment-1",
        )
        val cancelledRepayment = repayment.copy(
            id = 4, sum = BigDecimal("-200"), operationId = "preview-payment-2", cancelled = true,
        )
        val mixed = empty.copy(
            humanList = listOf(HumanDomain(1, "Anna", BigDecimal("900"), "RUB", BigDecimal.ZERO)),
            debtList = listOf(firstLoan, secondLoan, repayment, cancelledRepayment),
            financeList = listOf(Finance(1, BigDecimal("12"), date, null, 1)),
            expenseLimits = listOf(ExpenseLimit(1, "USD", BigDecimal("15"))),
            goalList = List(3) { index ->
                Goal(index + 1, "Goal ${index + 1}", BigDecimal("100"), BigDecimal.ZERO, "USD", null, date, null)
            },
        )
        val withAnotherRepayment = mixed.copy(
            humanList = listOf(mixed.humanList.single().copy(sumDebt = BigDecimal("850"))),
            debtList = mixed.debtList + repayment.copy(
                id = 5, sum = BigDecimal("-50"), operationId = "preview-payment-3",
            ),
        )
        val emptyDetails = context.getString(R.string.backup_preview, "", 0, 0, 0, 0, 0).substringAfter('\n')
        val mixedDetails = context.getString(R.string.backup_preview, "", 1, 2, 3, 0, 1).substringAfter('\n')
        val codec = BackupCodec()
        val file = File(context.cacheDir, "preview-count.json")
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val filter = IntentFilter(Intent.ACTION_OPEN_DOCUMENT).apply { addDataType("*/*") }
        val result = Intent().setData(Uri.fromFile(file))
        val picker = instrumentation.addMonitor(filter, Instrumentation.ActivityResult(Activity.RESULT_OK, result), true)
        try {
            ActivityScenario.launch(MainActivity::class.java).use {
                action(R.string.settings).performClick()
                openBackup()
                val cases = listOf(empty to emptyDetails, mixed to mixedDetails, withAnotherRepayment to mixedDetails)
                for ((data, details) in cases) {
                    file.writeText(codec.encode(data))
                    action(R.string.backup_import_file).performClick()
                    action(R.string.backup_confirm_restore).scrollIntoViewIfNeeded()
                    compose.onNodeWithText(details, substring = true).scrollIntoViewIfNeeded()
                    closeSheet()
                    action(R.string.backup_import_file).assertIsEnabled()
                }
                assertEquals(cases.size, picker.hits)
            }
        } finally {
            instrumentation.removeMonitor(picker)
            file.delete()
        }
    }

    @Test fun localRestoreDistinguishesInvalidAndUnreadableFilesAndAllowsAnotherCopy() {
        prefs.edit().putBoolean("is_authorized", false).commit()
        val repo = AppDataRepositoryImpl(context)
        val original = repo.getAllAppData()
        val current = snapshot(900027, "24")
        val incoming = snapshot(900028, "12")
        val file = File.createTempFile("local-restore-", ".json", context.cacheDir)
        try {
            repo.replaceAllAppData(current)
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                action(R.string.settings).performClick()
                openBackup()
                val restore = action(R.string.backup_import_file)
                file.writeText("""{"export":""")
                val invalid = Uri.fromFile(file)
                val missing = Uri.fromFile(File(file.parentFile, "${file.name}.missing"))
                for ((uri, message) in listOf(invalid to R.string.backup_file_invalid, missing to R.string.backup_file_read_failed)) {
                    restore.assertIsEnabled()
                    scenario.onActivity { it.backupFixtureModel().restoreFile(uri) }
                    val dialogMessage = hasText(context.getString(message)) and hasAnyAncestor(isDialog())
                    compose.waitUntil(5_000) { compose.onAllNodes(dialogMessage).fetchSemanticsNodes().isNotEmpty() }
                    compose.onNode(dialogMessage).assertIsDisplayed()
                    compose.onNodeWithText(context.getString(R.string.backup_confirm_restore_title)).assertDoesNotExist()
                    if (uri == invalid) action(R.string.notice_got_it).performClick() else pressBack()
                    compose.onNode(isDialog()).assertDoesNotExist()
                    assertEquals(current, repo.getAllAppData())
                }
                file.writeText(BackupCodec().encode(incoming))
                restore.assertIsEnabled()
                scenario.onActivity { it.backupFixtureModel().restoreFile(invalid) }
                action(R.string.backup_confirm_restore).scrollIntoViewIfNeeded()
                compose.onNodeWithText(context.getString(R.string.backup_file_read_failed)).assertDoesNotExist()
                closeSheet()
                assertEquals(current, repo.getAllAppData())
            }
        } finally {
            file.delete()
            repo.replaceAllAppData(original)
        }
    }

    @Test fun launcherSystemFilePickerCancellationReturnsToRestoreSources() {
        val repository = AppDataRepositoryImpl(context)
        val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
        withEmptyBookForFirstRunBackup(context, repository) { empty ->
            compose.openFirstRunRestore(context)
            if (GoogleApiAvailability.getInstance().isGooglePlayServicesAvailable(context) != ConnectionResult.SUCCESS) {
                compose.onNodeWithText(context.getString(R.string.first_entry_drive)).assertDoesNotExist()
            }
            compose.onboardingAction(context, R.string.first_entry_file).performScrollTo().performClick()
            compose.waitUntil(15_000) {
                automation.rootInActiveWindow?.packageName?.contains("documentsui") == true
            }
            automation.executeShellCommand("input keyevent KEYCODE_BACK").close()
            compose.awaitRoute("OnboardingWelcome")
            compose.onboardingAction(context, R.string.first_entry_file).assertIsDisplayed()
            assertEquals(empty, repository.getAllAppData())
        }
    }

    @Test fun launcherFilePreviewCancellationAndCorruptionPreserveTheBook() {
        val repository = AppDataRepositoryImpl(context)
        withEmptyBookForFirstRunBackup(context, repository) { empty ->
            compose.openFirstRunRestore(context)
            selectOnboardingFile("invalid test backup", R.string.backup_transfer_failed)
            compose.onNodeWithText(context.getString(R.string.backup_transfer_failed))
                .performScrollTo().assertIsDisplayed()
            assertEquals(empty, repository.getAllAppData())
            selectOnboardingFile(BackupCodec().encode(snapshot(900027, "19")), R.string.backup_confirm_restore)
            action(R.string.backup_confirm_restore).scrollIntoViewIfNeeded()
            assertEquals(empty, repository.getAllAppData())
            closeSheet()
            compose.onboardingAction(context, R.string.first_entry_file).assertIsDisplayed()
            assertEquals(empty, repository.getAllAppData())

            finishLauncherActivities()
            context.launchFromFirstRunLauncher()
            compose.awaitRoute("OnboardingWelcome")
            compose.onboardingAction(context, R.string.first_entry_start).assertIsDisplayed()
        }
    }

    @Test fun launcherAcceptsAValidEmptyFileAndRemembersCompletion() {
        val repository = AppDataRepositoryImpl(context)
        withEmptyBookForFirstRunBackup(context, repository) { empty ->
            compose.openFirstRunRestore(context)
            selectOnboardingFile(BackupCodec().encode(empty), R.string.backup_confirm_restore)
            action(R.string.backup_confirm_restore).scrollIntoViewIfNeeded()
            compose.recreateLauncherActivity()
            action(R.string.backup_confirm_restore).performScrollTo().performClick()
            compose.awaitRoute("Finances")
            compose.onNodeWithTag("OnboardingWelcome").assertDoesNotExist()
            assertEquals(empty, repository.getAllAppData())
            assertEquals(FirstEntryHistory(), (context.applicationContext as App).onboarding.history())

            finishLauncherActivities()
            context.launchFromFirstRunLauncher()
            compose.awaitRoute("Finances")
            compose.onNodeWithTag("OnboardingWelcome").assertDoesNotExist()
        }
    }

    @Test fun launcherFileConfirmationRestoresRecordsAndRefreshesTheVisibleBook() {
        val repository = AppDataRepositoryImpl(context)
        val restored = snapshot(900028, "19")
        withEmptyBookForFirstRunBackup(context, repository) { empty ->
            compose.openFirstRunRestore(context)
            selectOnboardingFile(BackupCodec().encode(restored), R.string.backup_confirm_restore)
            assertEquals(empty, repository.getAllAppData())
            action(R.string.backup_confirm_restore).performScrollTo().performClick()
            compose.awaitRoute("Finances")
            assertEquals(restored, repository.getAllAppData())
            compose.openDebts()
            compose.waitUntil(10_000) {
                compose.onNodeWithText(restored.humanList.single().name).isDisplayed()
            }
        }
    }

    private fun selectOnboardingFile(contents: String, message: Int) {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val file = File.createTempFile("first-run-backup-", ".json", context.cacheDir)
        file.writeText(contents)
        val filter = IntentFilter(Intent.ACTION_OPEN_DOCUMENT).apply { addDataType("*/*") }
        val result = Intent().setData(Uri.fromFile(file))
        val picker = instrumentation.addMonitor(filter, Instrumentation.ActivityResult(Activity.RESULT_OK, result), true)
        try {
            compose.onboardingAction(context, R.string.first_entry_file).performScrollTo().performClick()
            compose.waitUntil(10_000) {
                // Keep the file available until the production importer has read the contents.
                compose.onAllNodesWithText(context.getString(message))
                    .fetchSemanticsNodes(atLeastOneRootRequired = false).isNotEmpty()
            }
            assertEquals(1, picker.hits)
        } finally {
            instrumentation.removeMonitor(picker)
            file.delete()
        }
    }

    @Test fun offlinePreviewCancelRecreateConfirmAndUndo() {
        val repo = AppDataRepositoryImpl(context); val original = repo.getAllAppData()
        val oldTheme = prefs.getString("app_theme", null)
        val dark = InstrumentationRegistry.getArguments().getString("r1bTheme") == "dark"
        prefs.edit().putString("app_theme", if (dark) AppTheme.DARK.name else AppTheme.LIGHT.name).commit()
        val oldAuthorization = prefs.getBoolean("is_authorized", false)
        prefs.edit().putBoolean("is_authorized", false).commit()
        val goal = Goal(1, "NorthLight", BigDecimal("500"), BigDecimal("150"), "EUR", null, Date(), null)
        val a = snapshot(900025, "0.1").copy(goalList = listOf(goal))
        val reminders = HabitReminders.get(context)
        val target = ReminderTarget(ReminderKind.GOAL, goal.id)
        fun hasSchedule() = reminders.ui.value.state.rules.any { it.target == target }
        val incoming = snapshot(900026, "999999999999999999.99")
        val b = incoming.copy(
            humanList = incoming.humanList.map { it.copy(cardMode = CardMode.JOURNAL) },
            journalEntryList = listOf(JournalEntry(1, 900026, "-18.25".toBigDecimal(), "2026-11-20",
                "File journal expense", "ba2977fa-9414-4f49-b996-1d980fc43ae1")),
        )
        val file = File(context.cacheDir, "r1b-ui-import.json").apply { writeText(BackupCodec().encode(b)) }
        try {
            repo.replaceAllAppData(a)
            reminders.saveRule(target, ReminderCadence.WEEKLY, dayMask = 1, minute = 6 * 60 + 20)
            await { hasSchedule() }
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                action(R.string.settings).performClick()
                openBackup()
                action(R.string.backup_import_file).assertIsEnabled()
                action(R.string.backup_export_file).assertIsEnabled()
                InstrumentationRegistry.getInstrumentation().waitForIdleSync()
                lateinit var vm: SynchronizationViewModel
                scenario.onActivity { activity ->
                    vm = activity.backupFixtureModel()
                    vm.restoreFile(Uri.fromFile(file))
                }
                await { vm.restorePreview.value != null && vm.isRestoring.value == false }
                assertEquals(a, repo.getAllAppData())
                action(R.string.backup_confirm_restore).performScrollTo().assertIsDisplayed()
                compose.onNodeWithText(context.getString(R.string.reminder_goal_list)).assertIsDisplayed()
                compose.onNodeWithText(context.getString(R.string.backup_goal_reminders_warning)).assertIsDisplayed()
                capture("fix-backup-preview.png")
                closeSheet()
                compose.waitUntil(5000) { vm.restorePreview.value == null }
                assertEquals(a, repo.getAllAppData())
                assertTrue(hasSchedule())
                scenario.onActivity { vm.restoreFile(Uri.fromFile(file)) }
                await { vm.restorePreview.value != null && vm.isRestoring.value == false }
                action(R.string.backup_confirm_restore).scrollIntoViewIfNeeded()
                scenario.recreate()
                InstrumentationRegistry.getInstrumentation().waitForIdleSync()
                scenario.onActivity { activity ->
                    vm = activity.backupFixtureModel()
                }
                action(R.string.backup_confirm_restore).performScrollTo().performClick()
                await(details = { "preview=${vm.restorePreview.value}, busy=${vm.isRestoring.value}, error=${vm.operationError.value}, IDs=${repo.getAllAppData().humanList.map { it.id }}" }) {
                    vm.operationError.value?.let { throw AssertionError("Restore failed", it) }
                    vm.isRestoring.value == false && repo.getAllAppData().humanList.firstOrNull()?.id == 900026
                }
                assertEquals(b, repo.getAllAppData())
                assertFalse(hasSchedule())
                compose.onNodeWithText(context.getString(R.string.backup_records_restored)).assertIsDisplayed()
                action(R.string.backup_restore_previous_local).performScrollTo().performClick()
                await { vm.restorePreview.value != null && vm.isRestoring.value == false }
                action(R.string.backup_confirm_restore).performScrollTo().performClick()
                await { vm.isRestoring.value == false && repo.getAllAppData().humanList.firstOrNull()?.id == 900025 }
                assertEquals(a, repo.getAllAppData())
                assertFalse(hasSchedule())
                val bitmap = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
                File(context.getExternalFilesDir(null), "r1b-backup-screen.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
                bitmap.recycle()
            }
        } finally {
            repo.replaceAllAppData(original); file.delete()
            prefs.edit().putString("app_theme", oldTheme).putBoolean("is_authorized", oldAuthorization).commit()
        }
    }
}
