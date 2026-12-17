package com.breckneck.debtbook.auth

import android.Manifest.permission.READ_CONTACTS
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager.PERMISSION_GRANTED
import android.accessibilityservice.AccessibilityServiceInfo
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Rect
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.util.Base64
import android.view.WindowManager.LayoutParams.FLAG_SECURE
import android.view.accessibility.AccessibilityNodeInfo
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.longClick
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry
import androidx.test.runner.lifecycle.Stage
import com.breckneck.debtbook.BuildConfig
import com.breckneck.debtbook.finance.main.ExpenseShortcut
import com.breckneck.debtbook.R
import com.breckneck.debtbook.testing.markIntroComplete
import com.breckneck.debtbook.auth.util.CryptoManager
import com.breckneck.debtbook.core.MainActivity
import com.breckneck.debtbook.core.ui.awaitRoute
import com.breckneck.debtbook.debt.openDebts
import com.breckneck.debtbook.debt.awaitTag
import com.breckneck.deptbook.domain.util.CRYPTO_FILE_NAME
import database.AppDataBase
import entity.GoalData
import entity.GoalDepositData
import org.junit.After
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.math.BigDecimal
import java.util.Date

/** Run only on a disposable test installation; fixtures preserve the previous auth preferences. */
class AuthAccessTest {
    @get:Rule val compose = createEmptyComposeRule()
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val prefs get() = context.getSharedPreferences("shared_prefs_settings", Context.MODE_PRIVATE)
    private val pinFile get() = File(context.filesDir, CRYPTO_FILE_NAME)
    private var originalFile: ByteArray? = null
    private var originalPrefs: Map<String, *> = emptyMap<String, Any>()

    @Before fun setUp() {
        markIntroComplete(context)
        originalPrefs = prefs.all.toMap()
        originalFile = pinFile.takeIf(File::exists)?.readBytes()
        AuthSession.lock()
        prefs.edit().putBoolean("pin_code_is_enabled", true)
            .putBoolean("fingerprint_auth_is_enabled", false).putLong("pin_lock_delay_millis", 0L).commit()
        pinFile.outputStream().use { CryptoManager().encrypt("1234".encodeToByteArray(), it) }
    }

    @After fun tearDown() {
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            Stage.values().flatMap {
                ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(it)
            }.distinct().forEach { it.finish() }
        }
        InstrumentationRegistry.getInstrumentation().waitForIdleSync()
        val editor = prefs.edit()
        listOf("pin_code_is_enabled", "fingerprint_auth_is_enabled").forEach { key ->
            if (key in originalPrefs) editor.putBoolean(key, originalPrefs[key] as Boolean)
            else editor.remove(key)
        }
        (originalPrefs["pin_code"] as? String)?.let { editor.putString("pin_code", it) }
            ?: editor.remove("pin_code")
        (originalPrefs["pin_lock_delay_millis"] as? Long)?.let { editor.putLong("pin_lock_delay_millis", it) }
            ?: editor.remove("pin_lock_delay_millis")
        editor.commit()
        originalFile?.let(pinFile::writeBytes) ?: pinFile.delete()
        AuthSession.lock()
    }

    @Test fun mainIsNotExported() {
        val info = context.packageManager.getActivityInfo(ComponentName(context, MainActivity::class.java), 0)
        assertFalse(info.exported)
    }

    @Test fun expenseShortcutWaitsForThePinAndIgnoresExternalFormFields() {
        assumeTrue(Build.VERSION.SDK_INT >= 26)
        val intent = ExpenseShortcut.intent(context).putExtra("amount", "135.55")
            .putExtra("comment", "External").putExtra("PINCodeState", "DISABLE")
        ActivityScenario.launch<AuthorizationActivity>(intent).use {
            compose.onNodeWithText(context.getString(R.string.enter_pin)).assertExists()
            assertFalse(AuthSession.isUnlocked)
            "1234".forEach { digit -> compose.onNodeWithText(digit.toString()).performClick() }
            compose.awaitRoute("FinanceForm")
            assertTrue(prefs.getBoolean("pin_code_is_enabled", false))
            compose.onNodeWithText(context.getString(R.string.finance_new_expense)).assertExists()
            compose.onNodeWithText("135.55").assertDoesNotExist()
            compose.onNodeWithText("External").assertDoesNotExist()
        }
    }

    @Test fun plusReturnRequiresPinAndNeverGrantsAccessFromIntentExtras() {
        assumeTrue(BuildConfig.DEBUG && BuildConfig.PAYMENTS_URL == "http://10.0.2.2:18765")
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse("aftersum://plus-return"))
            .setPackage(context.packageName)
            .putExtra("PINCodeState", "DISABLE")
            .putExtra("paid", true)
        assertEquals(AuthorizationActivity::class.java.name, intent.resolveActivity(context.packageManager)?.className)
        ActivityScenario.launch<AuthorizationActivity>(intent).use {
            compose.onNodeWithText(context.getString(R.string.enter_pin)).assertExists()
            assertFalse(AuthSession.isUnlocked)
            "1234".forEach { digit -> compose.onNodeWithText(digit.toString()).performClick() }
            compose.awaitRoute("Plus")
            assertTrue(AuthSession.isUnlocked)
            assertTrue(prefs.getBoolean("pin_code_is_enabled", false))
            InstrumentationRegistry.getInstrumentation().runOnMainSync {
                val main = ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(Stage.RESUMED)
                    .filterIsInstance<MainActivity>().single()
                assertFalse(main.plusAccount.isActive.value)
            }
        }
    }

    @Test fun longPressDoesNotDisablePinAndValidPinStillUnlocks() {
        ActivityScenario.launch(AuthorizationActivity::class.java).use { scenario ->
            scenario.onActivity { assertTrue(it.window.attributes.flags and FLAG_SECURE != 0) }
            compose.onNodeWithContentDescription(context.getString(R.string.app_icon))
                .performTouchInput { longClick() }
            compose.onNodeWithText(context.getString(R.string.enter_pin)).assertExists()
            assertTrue(prefs.getBoolean("pin_code_is_enabled", false))
            assertFalse(AuthSession.isUnlocked)
            "1234".forEach { digit -> compose.onNodeWithText(digit.toString()).performClick() }
            compose.waitUntil(5_000) { AuthSession.isUnlocked }
            compose.onNodeWithText(context.getString(R.string.settings)).assertIsDisplayed()
            InstrumentationRegistry.getInstrumentation().runOnMainSync {
                val main = ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(Stage.RESUMED)
                    .filterIsInstance<MainActivity>().single()
                assertEquals(0, main.window.attributes.flags and FLAG_SECURE)
            }
        }
    }

    @Test fun unlockKeepsTheKeypadAtTheBottomAndExitAboveThePrompt() {
        ActivityScenario.launch(AuthorizationActivity::class.java).use {
            val root = compose.onRoot().fetchSemanticsNode().boundsInRoot
            val prompt = compose.onNodeWithText(context.getString(R.string.enter_pin))
                .assertIsDisplayed().fetchSemanticsNode().boundsInRoot
            val exit = compose.onNodeWithText(context.getString(R.string.exit))
                .assertIsDisplayed().fetchSemanticsNode().boundsInRoot
            val zero = compose.onNodeWithText("0").assertIsDisplayed().fetchSemanticsNode().boundsInRoot
            assertTrue("PIN prompt should be in the top half", prompt.center.y < root.height / 2)
            assertTrue("Exit should be above the PIN prompt", exit.bottom < prompt.top)
            assertTrue("The last keypad row should be near the bottom", zero.bottom > root.height * .86f)
        }
    }

    @Test fun untrustedEnableRequestCannotReplaceExistingPin() {
        val intent = Intent(context, AuthorizationActivity::class.java).putExtra("PINCodeState", "ENABLE")
        ActivityScenario.launch<AuthorizationActivity>(intent).use {
            "9999".forEach { digit -> compose.onNodeWithText(digit.toString()).performClick() }
            compose.onNodeWithText(context.getString(R.string.pin_code_is_incorrect)).assertExists()
            assertFalse(AuthSession.isUnlocked)
            assertTrue(prefs.getBoolean("pin_code_is_enabled", false))
            assertEquals("1234", pinFile.inputStream().use { CryptoManager().decrypt(it).decodeToString() })
        }
    }

    @Test fun missingPinFileFailsClosed() {
        pinFile.delete()
        prefs.edit().remove("pin_code").commit()
        ActivityScenario.launch(AuthorizationActivity::class.java).use {
            compose.onNodeWithText(context.getString(R.string.pin_unavailable)).assertExists()
            assertTrue(prefs.getBoolean("pin_code_is_enabled", false))
            assertFalse(AuthSession.isUnlocked)
        }
    }

    @Test fun corruptedPinFileFailsClosed() {
        pinFile.writeBytes(byteArrayOf(127, 1, 2))
        ActivityScenario.launch(AuthorizationActivity::class.java).use {
            compose.onNodeWithText(context.getString(R.string.pin_unavailable)).assertExists()
            assertTrue(prefs.getBoolean("pin_code_is_enabled", false))
            assertFalse(AuthSession.isUnlocked)
        }
    }

    @Test fun mainWithoutSessionShowsAuthentication() {
        ActivityScenario.launch(MainActivity::class.java).use {
            compose.onNodeWithText(context.getString(R.string.enter_pin)).assertExists()
            assertFalse(AuthSession.isUnlocked)
        }
    }

    @Test fun returningFromBackgroundRequiresAuthentication() {
        AuthSession.unlock()
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.moveToState(Lifecycle.State.CREATED)
            assertFalse(AuthSession.isUnlocked)
            scenario.moveToState(Lifecycle.State.RESUMED)
            compose.onNodeWithText(context.getString(R.string.enter_pin)).assertExists()
        }
    }

    @Test fun choosingSystemContactReturnsToUnlockedDraft() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val fixture = InstrumentationRegistry.getArguments().getString("debtContactFixture")
        assumeTrue("Seed a contact on a disposable emulator", !fixture.isNullOrBlank())
        val contact = requireNotNull(fixture)
        val pickerTap = InstrumentationRegistry.getArguments().getString("debtContactTap")
        instrumentation.runOnMainSync { AuthSession.unlock() }
        ActivityScenario.launch(MainActivity::class.java).use {
            compose.openDebts()
            compose.awaitTag("addHumanButton").performClick()
            compose.awaitTag("debtSumEditText").performTextReplacement("42")
            val needsPermission = needsContactPermission()
            openContactPicker()
            selectContactByName(contact, pickerTap)
            compose.awaitTag("humanNameEditText").assertTextContains(contact)
            compose.awaitTag("debtSumEditText").assertTextContains("42")
            compose.onNodeWithText(context.getString(R.string.enter_pin)).assertDoesNotExist()
            assertTrue(AuthSession.isUnlocked)
            if (needsPermission) assertTrue(needsContactPermission())
        }
    }

    @Test fun cancelingSystemContactReturnsToUnlockedDraft() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        instrumentation.runOnMainSync { AuthSession.unlock() }
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            compose.openDebts()
            compose.awaitTag("addHumanButton").performClick()
            compose.awaitTag("debtSumEditText").performTextReplacement("42")
            compose.awaitTag("humanNameEditText").performTextReplacement("Draft name")

            openContactPicker()
            compose.waitUntil(12_000) { scenario.state != Lifecycle.State.RESUMED }
            instrumentation.uiAutomation.waitForIdle(350, 5_000)
            android.os.ParcelFileDescriptor.AutoCloseInputStream(
                instrumentation.uiAutomation.executeShellCommand("input keyevent KEYCODE_BACK"),
            ).use { it.readBytes() }

            compose.waitUntil(12_000) { scenario.state == Lifecycle.State.RESUMED }
            compose.awaitTag("humanNameEditText").assertIsDisplayed().assertTextContains("Draft name")
            compose.awaitTag("debtSumEditText").assertTextContains("42")
            compose.onNodeWithText(context.getString(R.string.enter_pin)).assertDoesNotExist()
            assertTrue(AuthSession.isUnlocked)
        }
    }

    private fun openContactPicker() {
        compose.awaitTag("pickDebtContact").performScrollTo().performClick()
        if (needsContactPermission()) {
            compose.onNodeWithText(context.getString(R.string.debt_contact_photo_access_message)).assertIsDisplayed()
            compose.onNodeWithText(context.getString(R.string.debt_contact_name_only)).performClick()
        }
    }

    @Test fun choosingOrCancelingSystemPhotoReturnsToUnlockedGoalDraft() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        assumeTrue("Seed a photo on a disposable emulator", InstrumentationRegistry.getArguments().getString("debtPhotoFixture") == "true")
        val name = "Goal photo"
        val nameField = compose.onNode(hasSetTextAction() and hasText(context.getString(R.string.name)))
        val choose = compose.onNodeWithText(context.getString(R.string.goal_photo_choose))
        val replace = context.getString(R.string.goal_photo_replace)
        instrumentation.runOnMainSync { AuthSession.unlock() }
        ActivityScenario.launch(MainActivity::class.java).use {
            compose.awaitTag("bottomTab-goals").performClick()
            compose.awaitRoute("Goals")
            compose.awaitTag("addGoalButton").performClick()
            compose.awaitRoute("GoalForm")
            nameField.performTextReplacement(name)
            choose.performScrollTo().performClick()

            cancelGoalPhotoPicker()

            choose.assertIsDisplayed()
            nameField.assertTextContains(name)
            assertGoalFormUnlocked()

            choose.performClick()
            selectFixturePhoto()

            compose.waitUntil(12_000) {
                compose.onAllNodesWithText(replace).fetchSemanticsNodes(false).isNotEmpty()
            }
            compose.onNodeWithText(replace).assertIsDisplayed()
            val preview = compose.onNodeWithContentDescription(context.getString(R.string.goal_s_photo))
            preview.assertIsDisplayed()
            nameField.assertTextContains(name)
            assertGoalFormUnlocked()

            compose.onNodeWithContentDescription(context.getString(R.string.goal_photo_remove)).performScrollTo().performClick()
            choose.assertIsDisplayed()
            preview.assertDoesNotExist()
            nameField.assertTextContains(name)
            assertGoalFormUnlocked()
        }
    }

    @Test fun replacingSystemPhotoOnExistingGoalKeepsItUnlockedAndSavesPhoto() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        assumeTrue("Seed a photo on a disposable emulator", InstrumentationRegistry.getArguments().getString("debtPhotoFixture") == "true")
        val dao = AppDataBase(context).appDao()
        val name = "Goal photo ${System.nanoTime().toString(36).takeLast(6)}"
        val originalPhoto = File.createTempFile("original-goal-photo-", ".png", context.filesDir)
        val bitmap = Bitmap.createBitmap(16, 16, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.RED) }
        originalPhoto.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        bitmap.recycle()
        val originalBytes = originalPhoto.readBytes()
        dao.createGoal(GoalData(
            id = 0,
            name = name,
            sum = BigDecimal("500"),
            savedSum = BigDecimal("100"),
            currency = "USD",
            photoPath = originalPhoto.absolutePath,
            creationDate = Date(),
            goalDate = null,
        ))
        val id = dao.getAllGoals().single { it.name == name }.id
        dao.addGoalDeposit(GoalDepositData(0, BigDecimal("60"), Date(), id))
        val history = dao.getGoalDepositsByGoalId(id)
        val replace = compose.onNodeWithText(context.getString(R.string.goal_photo_replace))
        try {
            instrumentation.runOnMainSync { AuthSession.unlock() }
            ActivityScenario.launch(MainActivity::class.java).use {
                compose.awaitTag("bottomTab-goals").performClick()
                compose.awaitRoute("Goals")
                compose.waitUntil(12_000) {
                    compose.onAllNodesWithText(name).fetchSemanticsNodes(false).isNotEmpty()
                }
                compose.onNodeWithText(name).performClick()
                compose.awaitRoute("GoalDetails")
                compose.onNodeWithContentDescription(context.getString(R.string.goal_actions)).performClick()
                compose.onNodeWithText(context.getString(R.string.goal_edit)).performClick()
                compose.awaitRoute("GoalForm")

                replace.performScrollTo().performClick()
                cancelGoalPhotoPicker()
                replace.assertIsDisplayed()
                assertEquals(originalPhoto.absolutePath, dao.getGoal(id)?.photoPath)
                assertGoalFormUnlocked()

                replace.performClick()
                selectFixturePhoto()
                compose.awaitRoute("GoalForm")
                assertGoalFormUnlocked()
                compose.onNodeWithText(context.getString(R.string.goal_save)).performClick()
                compose.awaitRoute("GoalDetails")
                compose.onNodeWithText(name).assertIsDisplayed()
            }
            val updated = checkNotNull(dao.getGoal(id))
            assertEquals(0, BigDecimal("160").compareTo(updated.savedSum))
            assertEquals(history, dao.getGoalDepositsByGoalId(id))
            val savedPhoto = File(requireNotNull(updated.photoPath))
            assertNotEquals(originalPhoto.absolutePath, savedPhoto.absolutePath)
            assertFalse(originalBytes.contentEquals(savedPhoto.readBytes()))
            assertNotNull(BitmapFactory.decodeFile(savedPhoto.absolutePath))
        } finally {
            dao.getGoal(id)?.let { goal ->
                goal.photoPath?.let { File(it).delete() }
                dao.deleteGoal(goal)
            }
            originalPhoto.delete()
        }
    }

    private fun cancelGoalPhotoPicker() {
        val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
        compose.waitUntil(12_000) {
            automation.rootInActiveWindow?.packageName?.endsWith("documentsui") == true
        }
        automation.waitForIdle(350, 5_000)
        android.os.ParcelFileDescriptor.AutoCloseInputStream(
            automation.executeShellCommand("input keyevent KEYCODE_BACK"),
        ).use { it.readBytes() }
        compose.awaitRoute("GoalForm")
    }

    private fun assertGoalFormUnlocked() {
        compose.onNodeWithText(context.getString(R.string.enter_pin)).assertDoesNotExist()
        assertTrue(AuthSession.isUnlocked)
    }

    @Test fun backupDocumentPickerReturnsToUnlockedBackupAfterSelectionOrCancellation() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val automation = instrumentation.uiAutomation
        val save = compose.onNodeWithText(context.getString(R.string.backup_export_file))
        val restore = compose.onNodeWithText(context.getString(R.string.backup_import_file))
        val pin = compose.onNodeWithText(context.getString(R.string.enter_pin))
        val filename = "Aftersum-pin-${SystemClock.elapsedRealtime()}.json"

        fun shell(command: String) = ParcelFileDescriptor.AutoCloseInputStream(
            automation.executeShellCommand(command),
        ).bufferedReader().use { it.readText() }

        fun awaitPicker(): String {
            var picker: String? = null
            compose.waitUntil(12_000) {
                picker = automation.rootInActiveWindow?.packageName?.toString()?.takeIf { it.endsWith("documentsui") }
                picker != null
            }
            automation.waitForIdle(350, 5_000)
            return requireNotNull(picker)
        }

        fun assertUnlockedBackup() {
            compose.awaitRoute("Backup")
            pin.assertDoesNotExist()
            assertTrue(AuthSession.isUnlocked)
        }

        fun openDownloads(picker: String) {
            tapSystemNode("Show roots", picker)
            automation.waitForIdle(500, 5_000)
            tapSystemNode("Downloads", picker)
            automation.waitForIdle(500, 5_000)
        }

        try {
            ActivityScenario.launch(AuthorizationActivity::class.java).use {
                "1234".forEach { digit -> compose.onNodeWithText(digit.toString()).performClick() }
                compose.onNodeWithText(context.getString(R.string.settings)).performClick()
                compose.onNodeWithText(context.getString(R.string.synchronization)).performScrollTo().performClick()
                compose.awaitRoute("Backup")

                for (action in listOf(save, restore)) {
                    action.performScrollTo().performClick()
                    val picker = awaitPicker()
                    shell("input keyevent KEYCODE_BACK")
                    automation.waitForIdle(500, 5_000)
                    // The save dialog can consume the first Back to close its keyboard.
                    if (automation.rootInActiveWindow?.packageName?.toString() == picker) {
                        shell("input keyevent KEYCODE_BACK")
                    }
                    assertUnlockedBackup()
                }
                save.performClick()
                val savePicker = awaitPicker()
                openDownloads(savePicker)
                val fileNameField = awaitSystemNode(savePicker) { it.isEditable }
                val fileNameArgs = Bundle().apply {
                    putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, filename)
                }
                assertTrue(fileNameField.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, fileNameArgs))
                SystemClock.sleep(8_100)
                val saveButton = awaitSystemNode(savePicker) {
                    it.isClickable && it.text?.toString().equals("Save", ignoreCase = true)
                }
                assertTrue(saveButton.performAction(AccessibilityNodeInfo.ACTION_CLICK))
                assertUnlockedBackup()
                val savedMessage = context.getString(R.string.backup_file_saved)
                compose.waitUntil(5_000) { compose.onAllNodesWithText(savedMessage).fetchSemanticsNodes(false).isNotEmpty() }
                compose.onNodeWithText(savedMessage).assertIsDisplayed()
                if (InstrumentationRegistry.getArguments().getString("captureBackupPicker") == "true") {
                    val screenshot = automation.takeScreenshot()
                    File(context.getExternalFilesDir(null), "backup-picker-saved.png").outputStream().use {
                        screenshot.compress(Bitmap.CompressFormat.PNG, 100, it)
                    }
                    screenshot.recycle()
                }
                assertTrue(shell("cat /sdcard/Download/$filename").isNotBlank())

                restore.performClick()
                val restorePicker = awaitPicker()
                tapSystemNode(filename, restorePicker)
                val preview = context.getString(R.string.backup_confirm_restore_title)
                compose.waitUntil(5_000) { compose.onAllNodesWithText(preview).fetchSemanticsNodes(false).isNotEmpty() }
                compose.onNodeWithText(preview).assertIsDisplayed()
                pin.assertDoesNotExist()
                assertTrue(AuthSession.isUnlocked)
            }
        } finally {
            shell("rm -f /sdcard/Download/$filename")
        }
    }

    @Test fun choosingSystemPhotoReturnsToUnlockedDraftAndPerson() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        assumeTrue("Seed a photo on a disposable emulator", InstrumentationRegistry.getArguments().getString("debtPhotoFixture") == "true")
        val dao = AppDataBase(context).appDao()
        val name = "Photo-PIN-${System.nanoTime().toString(36)}"
        fun person() = dao.getAllHuman().firstOrNull { it.name == name }
        val choose = context.getString(R.string.debt_choose_photo)
        val replace = context.getString(R.string.debt_replace_photo)
        val remove = context.getString(R.string.debt_remove_photo)
        val manage = context.getString(R.string.debt_manage)

        try {
            instrumentation.runOnMainSync { AuthSession.unlock() }
            ActivityScenario.launch(MainActivity::class.java).use {
                compose.openDebts()
                compose.awaitTag("addHumanButton").performClick()
                compose.awaitTag("debtSumEditText").performTextReplacement("42")
                compose.awaitTag("humanNameEditText").performTextReplacement(name)
                compose.awaitTag("pickDebtPhoto").performScrollTo().performClick()
                selectFixturePhoto()
                compose.waitUntil(12_000) { compose.onAllNodesWithText(replace).fetchSemanticsNodes(false).isNotEmpty() }
                compose.awaitTag("humanNameEditText").assertTextContains(name)
                compose.awaitTag("debtSumEditText").assertTextContains("42")
                compose.onNodeWithText(context.getString(R.string.enter_pin)).assertDoesNotExist()
                assertTrue(AuthSession.isUnlocked)

                compose.awaitTag("setFinanceButton").performClick()
                compose.awaitTag("personHistory")
                assertNotNull(person()?.photo)
                compose.onNodeWithContentDescription(manage).performClick()
                compose.onNodeWithText(context.getString(R.string.edit)).performClick()
                compose.onNodeWithText(remove).performClick()
                assertNotNull(person()?.photo)
                compose.awaitTag("saveDebtPerson").performClick()
                compose.waitUntil(5_000) { person()?.photo == null }
                compose.awaitTag("personHistory")
                compose.onNodeWithContentDescription(manage).performClick()
                compose.onNodeWithText(context.getString(R.string.edit)).performClick()
                compose.onNodeWithText(choose).performClick()
                selectFixturePhoto()
                compose.waitUntil(12_000) { compose.onAllNodesWithText(replace).fetchSemanticsNodes(false).isNotEmpty() }
                assertNull(person()?.photo)
                compose.onNodeWithText(context.getString(R.string.enter_pin)).assertDoesNotExist()
                compose.awaitTag("saveDebtPerson").performClick()
                compose.waitUntil(12_000) { person()?.photo != null }
                compose.awaitTag("personHistory").assertIsDisplayed()
                compose.onNodeWithText(context.getString(R.string.enter_pin)).assertDoesNotExist()
                assertTrue(AuthSession.isUnlocked)
            }
        } finally {
            person()?.let {
                dao.deleteDebtsByHumanId(it.id)
                dao.deleteHumanById(it.id)
            }
        }
    }

    @Test fun importContactPhotoAndEditTheSavedCard() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val args = InstrumentationRegistry.getArguments()
        val contact = args.getString("debtContactPhotoFixture")
        val plain = args.getString("debtContactFixture")
        assumeTrue("Seed contacts and a gallery photo on a disposable emulator", !contact.isNullOrBlank() && !plain.isNullOrBlank())
        val name = requireNotNull(contact)
        val deny = args.getString("denyContactPhotoAccess") == "true"
        assumeTrue("Start with contact permission unset to test refusal", !deny || needsContactPermission())
        val dao = AppDataBase(context).appDao()
        fun person() = dao.getAllHuman().firstOrNull { it.name == name }
        val choose = context.getString(R.string.debt_choose_photo)
        val replace = context.getString(R.string.debt_replace_photo)
        fun photoLabel(label: String) {
            compose.waitUntil(12_000) { compose.onAllNodesWithText(label).fetchSemanticsNodes(false).isNotEmpty() }
        }

        try {
            instrumentation.runOnMainSync { AuthSession.unlock() }
            ActivityScenario.launch(MainActivity::class.java).use {
                compose.openDebts()
                compose.awaitTag("addHumanButton").performClick()
                compose.awaitTag("debtSumEditText").performTextReplacement("42")
                fun pick(displayName: String) {
                    val needsPermission = needsContactPermission()
                    compose.awaitTag("pickDebtContact").performScrollTo().performClick()
                    if (needsPermission) {
                        compose.onNodeWithText(context.getString(R.string.debt_contact_photo_access_message)).assertIsDisplayed()
                        compose.onNodeWithText(context.getString(R.string.continue_b)).performClick()
                        tapSystemNode(if (deny) "Deny" else "Allow")
                    }
                    val coordinates = args.getString(if (displayName == name) "debtContactPhotoTap" else "debtContactTap")
                    selectContactByName(displayName, coordinates)
                }
                pick(name)
                compose.awaitTag("humanNameEditText").assertTextContains(name)
                compose.awaitTag("debtSumEditText").assertTextContains("42")
                compose.onNodeWithText(context.getString(R.string.enter_pin)).assertDoesNotExist()
                assertTrue(AuthSession.isUnlocked)
                if (deny) {
                    photoLabel(choose)
                    compose.awaitTag("setFinanceButton").performClick()
                    compose.awaitTag("personHistory")
                    assertNotNull(person())
                    assertNull(person()?.photo)
                    return
                }

                photoLabel(replace)
                pick(requireNotNull(plain))
                compose.awaitTag("humanNameEditText").assertTextContains(plain)
                photoLabel(choose)
                pick(name)
                photoLabel(replace)
                assertNull(person())
                compose.awaitTag("setFinanceButton").performClick()
                compose.awaitTag("personHistory")
                val imported = requireNotNull(person()?.photo)
                val bitmap = requireNotNull(Base64.decode(imported, Base64.NO_WRAP).let {
                    BitmapFactory.decodeByteArray(it, 0, it.size)
                })
                val color = bitmap.getPixel(bitmap.width / 2, bitmap.height / 2)
                bitmap.recycle()
                assertTrue(Color.red(color) > 230 && Color.green(color) < 25 && Color.blue(color) < 25)

                compose.onNodeWithContentDescription(context.getString(R.string.debt_manage)).performClick()
                compose.onNodeWithText(context.getString(R.string.edit)).performClick()
                compose.onNodeWithText(replace).performClick()
                selectFixturePhoto()
                compose.waitUntil(12_000) {
                    compose.onAllNodes(hasTestTag("saveDebtPerson") and isEnabled()).fetchSemanticsNodes(false).isNotEmpty()
                }
                assertEquals(imported, person()?.photo)
                compose.awaitTag("saveDebtPerson").performClick()
                compose.awaitTag("personHistory")
                val replaced = requireNotNull(person()?.photo)
                assertNotEquals(imported, replaced)

                compose.onNodeWithContentDescription(context.getString(R.string.debt_manage)).performClick()
                compose.onNodeWithText(context.getString(R.string.edit)).performClick()
                compose.onNodeWithText(context.getString(R.string.debt_remove_photo)).performClick()
                compose.awaitTag("saveDebtPerson").performClick()
                compose.awaitTag("personHistory")
                assertNull(person()?.photo)
            }
        } finally {
            person()?.let {
                dao.deleteDebtsByHumanId(it.id)
                dao.deleteHumanById(it.id)
            }
        }
    }

    private fun needsContactPermission(): Boolean = Build.VERSION.SDK_INT < 37 &&
        context.checkSelfPermission(READ_CONTACTS) != PERMISSION_GRANTED

    private fun selectContactByName(name: String, coordinates: String?) {
        val systemPicker = "com.android.contactspicker"
        val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
        fun shell(command: String): String = android.os.ParcelFileDescriptor.AutoCloseInputStream(
            automation.executeShellCommand(command),
        ).bufferedReader().use { it.readText() }
        fun tap(value: String) {
            val (x, y) = value.split(',').map(String::toInt).also { require(it.size == 2) }
            shell("input tap $x $y")
        }

        val selected = if (coordinates == null) tapSystemNode(name) else {
            val packages = listOf(systemPicker, "com.google.android.contacts", "com.android.contacts")
            var focused: String? = null
            compose.waitUntil(12_000) {
                val focus = shell("dumpsys window").lineSequence().firstOrNull { "mCurrentFocus=" in it }.orEmpty()
                focused = packages.firstOrNull { "$it/" in focus }
                focused != null
            }
            // With coordinate fixtures, wait for the system picker to draw before tapping.
            SystemClock.sleep(1200)
            val screenshot = automation.takeScreenshot()
            File(context.getExternalFilesDir(null), "debt-pin-contact-picker.png").outputStream().use {
                screenshot.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)
            }
            screenshot.recycle()
            tap(coordinates)
            requireNotNull(focused)
        }
        if (selected == systemPicker) {
            val done = InstrumentationRegistry.getArguments().getString("debtContactDoneTap")
            if (done == null) tapSystemNode("Done", selected) else {
                SystemClock.sleep(500)
                tap(done)
            }
        }
    }

    private fun tapSystemNode(label: String, packageName: String? = null): String {
        val node = awaitSystemNode(packageName) {
            it.text?.toString().equals(label, ignoreCase = true) || it.contentDescription?.toString().equals(label, ignoreCase = true)
        }
        val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
        val bounds = Rect().also(node::getBoundsInScreen)
        ParcelFileDescriptor.AutoCloseInputStream(
            automation.executeShellCommand("input tap ${bounds.centerX()} ${bounds.centerY()}"),
        ).use { it.readBytes() }
        return node.packageName.toString()
    }

    private fun awaitSystemNode(
        packageName: String?,
        matches: (AccessibilityNodeInfo) -> Boolean,
    ): AccessibilityNodeInfo {
        val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
        automation.serviceInfo = automation.serviceInfo.apply {
            flags = flags or AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS
        }
        fun nodes(root: AccessibilityNodeInfo): Sequence<AccessibilityNodeInfo> = sequence {
            yield(root)
            for (index in 0 until root.childCount) root.getChild(index)?.let { yieldAll(nodes(it)) }
        }
        var match: AccessibilityNodeInfo? = null
        compose.waitUntil(25_000) {
            val roots = listOfNotNull(automation.rootInActiveWindow) + automation.windows.mapNotNull { it.root }
            match = roots.asSequence()
                .filter { it.packageName != context.packageName && (packageName == null || it.packageName == packageName) }
                .flatMap(::nodes)
                .firstOrNull(matches)
            match != null
        }
        return requireNotNull(match)
    }

    private fun selectFixturePhoto() {
        val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
        automation.serviceInfo = automation.serviceInfo.apply {
            flags = flags or AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS or AccessibilityServiceInfo.FLAG_REPORT_VIEW_IDS
        }
        fun nodes(root: AccessibilityNodeInfo): Sequence<AccessibilityNodeInfo> = sequence {
            yield(root)
            for (index in 0 until root.childCount) root.getChild(index)?.let { yieldAll(nodes(it)) }
        }
        fun pickerNodes() = (listOfNotNull(automation.rootInActiveWindow) + automation.windows.mapNotNull { it.root })
            .asSequence().filter { it.packageName != context.packageName }.flatMap(::nodes)
        fun findThumbnail() = pickerNodes().firstOrNull {
            it.viewIdResourceName?.endsWith("documentsui:id/icon_thumb") == true ||
                it.contentDescription?.startsWith("Photo taken on") == true
        }
        fun tap(node: AccessibilityNodeInfo) {
            val bounds = Rect().also(node::getBoundsInScreen)
            android.os.ParcelFileDescriptor.AutoCloseInputStream(
                automation.executeShellCommand("input tap ${bounds.centerX()} ${bounds.centerY()}"),
            ).use { it.readBytes() }
        }
        compose.waitUntil(12_000) { findThumbnail() != null }
        automation.waitForIdle(350, 5_000)
        val thumbnail = requireNotNull(findThumbnail())
        if (thumbnail.packageName == "com.google.android.photopicker") {
            fun done() = pickerNodes().firstOrNull { it.text?.toString() == "Done" }
            var lastTap = 0L
            compose.waitUntil(8_000) {
                if (done() != null) return@waitUntil true
                val now = SystemClock.elapsedRealtime()
                // The picker can expose its thumbnail while its window is still opening.
                if (now - lastTap >= 750) findThumbnail()?.let { tap(it); lastTap = now }
                false
            }
            tap(requireNotNull(done()))
        } else {
            tap(thumbnail)
        }
    }
}
