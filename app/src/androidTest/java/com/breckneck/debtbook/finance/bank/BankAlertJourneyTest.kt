package com.breckneck.debtbook.finance.bank

import android.content.Context
import android.os.Build
import android.os.ParcelFileDescriptor
import android.provider.Settings
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import com.breckneck.deptbook.domain.bank.BankAccount
import com.breckneck.deptbook.domain.bank.PushRule
import com.breckneck.deptbook.domain.bank.bankKey
import database.AppDataBase
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import util.FinanceCategoryStateData

/** Empty dedicated emulator only, see docs/plans/aftersum-bank-import/push.md. */
class BankAlertJourneyTest {
    @Test fun selectedSenderLearningAndRevocation() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("bankPushJourney") == "fixture")
        val context = ApplicationProvider.getApplicationContext<Context>()
        val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
        fun shell(command: String) = ParcelFileDescriptor.AutoCloseInputStream(automation.executeShellCommand(command))
            .bufferedReader().use { it.readText() }
        val component = "com.breckneck.debtbook/com.breckneck.debtbook.finance.bank.BankAlertService"
        val original = Settings.Secure.getString(context.contentResolver, "enabled_notification_listeners")
        fun access(enabled: Boolean) {
            if (Build.VERSION.SDK_INT >= 28) {
                shell("cmd notification ${if (enabled) "allow_listener" else "disallow_listener"} $component")
            } else if (!enabled && original.isNullOrEmpty()) {
                shell("settings delete secure enabled_notification_listeners")
            } else {
                val list = listOfNotNull(original?.takeIf { it.isNotEmpty() }, component.takeIf { enabled })
                shell("settings put secure enabled_notification_listeners ${list.joinToString(":")}")
            }
        }
        // Android 15 marked the full synthetic message as sensitive. Exercise an
        // independent draft-only purchase, leaving Android's redaction intact.
        val draft = Build.VERSION.SDK_INT >= 35
        val app = checkNotNull(context.bankApp("com.breckneck.bankfixture"))
        check(app.verified && !context.hasBankAccess())
        val dao = AppDataBase(context).bankDao()
        val store = BankLedger(context)
        runBlocking {
            val before = store.read()
            check(before.accounts.isEmpty() && before.finances.isEmpty() && before.entries.isEmpty())
            val epoch = before.epoch
            val account = BankAccount("fixture", "test", "Personal", "RUB", "8600")
            store.saveAccount(before, account)
            val category = dao.categories().first { !it.archived && it.state == FinanceCategoryStateData.EXPENSE }.id
            check(PushSources.load(context, epoch).sources.isEmpty())
            suspend fun send(amount: Int, id: Int) {
                val reply = shell("am broadcast -f 0x20 -n 'com.breckneck.bankfixture/.Example\$Publish' " +
                    "--ei amount $amount --ei id $id --ez draft $draft")
                check("result=-1" in reply) { "Test notification was not posted" }
                delay(900)
            }
            suspend fun awaitCount(count: Int) {
                withTimeout(10_000) {
                    while (dao.entries().size < count || PushSources.examples.value[app.pkg] == null) delay(60)
                }
                assertEquals(count, dao.entries().size)
            }
            try {
                access(true)
                withTimeout(10_000) { while (!context.hasBankAccess()) delay(100) }
                send(100, 101)
                assertTrue(dao.entries().isEmpty())
                val source = PushSource(app.pkg, app.signer, account.id, System.currentTimeMillis())
                PushSources.update(context, epoch) { it.copy(sources = listOf(source)) }
                send(0, 102)
                assertTrue(dao.entries().isEmpty())
                var rule: PushRule? = null
                for (index in 1..2) {
                    send(300 + index, 110 + index)
                    awaitCount(index)
                    val example = checkNotNull(PushSources.examples.value[app.pkg])
                    val sample = example.sample
                    assertEquals(!draft, sample.final)
                    assertEquals(if (draft) null else "8600", sample.card)
                    assertEquals((300 + index).toString(), sample.suggested?.amount?.toPlainString())
                    if (draft) continue
                    val amount = checkNotNull(sample.suggested)
                    val next = (rule ?: PushRule(sample.structure, amount.anchor, false, category))
                        .confirm(example.notificationKey, bankKey(amount.amount.toPlainString()), System.currentTimeMillis())
                    assertEquals(index == 2, next.ready)
                    rule = next
                    PushSources.update(context, epoch) {
                        it.copy(sources = listOf(it.sources.single().copy(rules = listOf(next.copy(automatic = next.ready)))))
                    }
                }
                assertTrue(dao.finances().isEmpty())
                send(303, 113)
                awaitCount(3)
                if (draft) assertTrue(dao.finances().isEmpty())
                else assertEquals("303", dao.finances().single().sum.toPlainString())
                send(304, 113)
                awaitCount(4)
                assertEquals(if (draft) 0 else 1, dao.finances().size)
                assertEquals(if (draft) 4 else 3, dao.entries().count { it.state == "review" })
                val config = context.noBackupFilesDir.resolve("bank-alerts-v1.json").readText()
                assertFalse(config.contains("Кафе") || config.contains("92 640"))
                PushSources.update(context, epoch) { it.copy(sources = listOf(it.sources.single().copy(enabled = false))) }
                send(306, 116)
                assertEquals(4, dao.entries().size)
                PushSources.update(context, epoch) {
                    it.copy(sources = listOf(it.sources.single().copy(enabled = true, since = System.currentTimeMillis())))
                }
                access(false)
                withTimeout(10_000) { while (context.hasBankAccess()) delay(100) }
                send(305, 115)
                assertEquals(4, dao.entries().size)
            } finally {
                access(false)
                PushSources.update(context, epoch) { PushState(epoch, emptyList()) }
            }
        }
    }
}
