package com.breckneck.debtbook.settings

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import com.breckneck.debtbook.settings.synchronization.BackupFiles
import com.breckneck.debtbook.settings.synchronization.BackupTransfer
import com.breckneck.deptbook.domain.backup.BackupCodec
import com.breckneck.deptbook.domain.bank.BankAccount
import com.breckneck.deptbook.domain.bank.BankBatch
import com.breckneck.deptbook.domain.bank.BankEntry
import database.AppDataBase
import com.breckneck.deptbook.domain.model.*
import com.breckneck.deptbook.domain.util.FinanceCategoryState
import com.google.gson.JsonParser
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import repository.AppDataRepositoryImpl
import java.io.File
import java.math.BigDecimal
import java.util.Date
import java.util.UUID

class BackupRoomTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val codec = BackupCodec()
    private val repository get() = AppDataRepositoryImpl(context)
    private fun snapshot(id: Int, photo: String? = null) = AppDataLists(
        listOf(HumanDomain(id, "Backup person", "123456789012345678.91".toBigDecimal(), "EUR", BigDecimal.ZERO)),
        listOf(DebtDomain(id, "123456789012345678.91".toBigDecimal(), id, "Debt", "2026-11-15", "15 Nov 2026", recordedAsLoan = true)),
        listOf(Finance(id, "0.01".toBigDecimal(), Date(1794700800123L), "Finance", id, "EUR", "2026-11-15")),
        listOf(FinanceCategory(id, "Category", FinanceCategoryState.INCOME, "#123456", 123)),
        listOf(Goal(id, "Portable photo", "100.01".toBigDecimal(), "20.21".toBigDecimal(), "JPY", photo, Date(1794700800123L), Date(1794787200123L), "20.01".toBigDecimal(), "2026-11-16")),
        listOf(GoalDeposit(id, "0.2".toBigDecimal(), Date(1794700800123L), id, isInitial = true)),
    )
    @Test fun bankEvidenceAndExcludedBudgetRowsSurviveRestoreAndUndo() = runBlocking {
        val repo = repository
        val original = repo.getAllAppData()
        var previous = ""
        val transfer = BackupTransfer(repo::getAllAppData, repo::replaceAllAppData, { previous = it })
        val old = snapshot(900031)
        val modern = old.copy(
            bankAccounts = listOf(BankAccount("a", "bank", "Main", "EUR"), BankAccount("b", "bank", "Card", "EUR")),
            bankBatches = listOf(BankBatch("x", "a", "a".repeat(64), "push", 1), BankBatch("y", "b", "b".repeat(64), "file", 2)),
            bankEntries = listOf(
                BankEntry("A", "x", "a", "2026-11-15", "0.01".toBigDecimal(), "EUR", true,
                    financeId = 900031, state = "transfer", pairId = "B"),
                BankEntry("B", "y", "b", "2026-11-14", "0.01".toBigDecimal(), "EUR", false,
                    state = "transfer", pairId = "A"),
            ),
        )
        val db = AppDataBase(context)
        val bank = db.bankDao()
        try {
            repo.replaceAllAppData(modern)
            val token = bank.epoch()
            assertTrue(db.appDao().getAllFinances().isEmpty())
            var content = ""
            transfer.upload { content = it }
            assertFalse(content.contains(token))
            assertEquals(modern, transfer.preview(content).data)
            val invalid = content.replace("\"pairId\":\"B\"", "\"pairId\":\"X\"")
            try { transfer.restore { invalid }; fail("Broken transfer accepted") } catch (_: IllegalArgumentException) { }
            assertEquals("", previous)
            assertEquals(token, bank.epoch())
            transfer.restore { codec.encode(old) }
            val replaced = bank.epoch()
            assertNotEquals(token, replaced)
            assertEquals(old, repo.getAllAppData())
            assertEquals(900031, db.appDao().getAllFinances().single().id)
            transfer.restore { previous }
            assertNotEquals(replaced, bank.epoch())
            assertEquals(modern, repo.getAllAppData())
            assertTrue(db.appDao().getAllFinances().isEmpty())
            assertTrue(bank.hasDigest("b".repeat(64)))
        } finally { repo.replaceAllAppData(original) }
    }

    @Test fun restoreThenUploadUsesRestoredRoomDataAndRejectsMalformedBackup() = runBlocking {
        val repo = repository; val original = repo.getAllAppData()
        var previous = ""
        val transfer = BackupTransfer(repo::getAllAppData, repo::replaceAllAppData, { previous = it })
        val a = snapshot(900020)
        val restored = snapshot(900021)
        val b = restored.copy(
            financeCategoryList = restored.financeCategoryList.map { it.copy(archived = true, state = FinanceCategoryState.EXPENSE) },
            expenseLimits = listOf(ExpenseLimit(900021, "EUR", "32.75".toBigDecimal())),
        )
        try {
            repo.replaceAllAppData(a)
            transfer.upload { assertEquals(a, codec.decode(it).data) }
            val decoratedCurrencies = b.copy(
                humanList = b.humanList.map { it.copy(currency = "🇪🇺 EUR") },
                financeList = b.financeList.map { it.copy(currency = "🇪🇺 EUR") },
                goalList = b.goalList.map { it.copy(currency = "🇯🇵 JPY") },
            )
            transfer.restore { codec.encode(decoratedCurrencies) }
            assertEquals(a, codec.decode(previous).data)
            transfer.upload { assertEquals(b, codec.decode(it).data) }
            for (content in listOf("{}", codec.encode(a).replace("\"formatVersion\":${BackupCodec.BASE_VERSION}", "\"formatVersion\":99"))) {
                try { transfer.restore { content }; fail("malformed backup accepted") } catch (_: IllegalArgumentException) { }
                assertEquals(b, repo.getAllAppData())
            }
            val missingCategory = b.copy(financeCategoryList = emptyList())
            assertThrows(IllegalArgumentException::class.java) { repo.replaceAllAppData(missingCategory) }
            assertEquals(b, repo.getAllAppData())
            transfer.restore { previous }
            assertEquals(a, repo.getAllAppData())
            assertEquals(b, codec.decode(previous).data)
        } finally { repo.replaceAllAppData(original) }
    }

    @Test fun journalRoundTripWithAdjustmentAndCancelledPaymentPreservesThePreviousCopy() = runBlocking {
        val repo = repository
        val original = repo.getAllAppData()
        val baseline = snapshot(900020)
        val base = snapshot(900021)
        val owner = base.humanList.single().copy(sumDebt = "23.625".toBigDecimal(),
            openingAdjustment = "1.125".toBigDecimal(), cardMode = CardMode.JOURNAL)
        val principal = base.debtList.single().copy(sum = "20.5".toBigDecimal())
        val early = principal.copy(id = principal.id + 1, sum = "2".toBigDecimal(), date = "unknown", recordedAsLoan = false)
        val cancelled = principal.copy(id = principal.id + 2, sum = "-5".toBigDecimal(), date = "2026-11-20",
            legacyDate = null, repaymentOfId = principal.id, operationId = UUID.randomUUID().toString(),
            cancelled = true, recordedAsLoan = false)
        val entry = JournalEntry(principal.id, owner.id, "-999999999999999999.01".toBigDecimal(), "2026-11-20",
            "Expense", UUID.randomUUID().toString())
        val journal = base.copy(humanList = listOf(owner), debtList = listOf(principal, early, cancelled),
            journalEntryList = listOf(entry))
        val content = codec.encode(journal)
        var previous = ""
        val transfer = BackupTransfer(repo::getAllAppData, repo::replaceAllAppData, { previous = it })
        try {
            repo.replaceAllAppData(baseline)
            transfer.restore { content }
            assertEquals(journal, repo.getAllAppData())
            assertEquals(baseline, codec.decode(previous).data)
            val bad = content.replace(""""humanId":${owner.id}""", """"humanId":99""")
            try { transfer.restore { bad }; fail("An invalid journal owner was accepted") } catch (_: IllegalArgumentException) { }
            assertEquals(journal, repo.getAllAppData())
            assertEquals(baseline, codec.decode(previous).data)
            transfer.restore { previous }
            assertEquals(baseline, repo.getAllAppData())
            assertEquals(journal, codec.decode(previous).data)

            val old = JsonParser.parseString(codec.encode(baseline)).asJsonObject
            old.addProperty("formatVersion", 6)
            old.getAsJsonObject("data").apply {
                remove("journalEntryList")
                getAsJsonArray("humanList")[0].asJsonObject.remove("cardMode")
            }
            transfer.restore { content }
            transfer.restore { old.toString() }
            assertEquals(baseline, repo.getAllAppData())
            assertEquals(journal, codec.decode(previous).data)
        } finally {
            repo.replaceAllAppData(original)
        }
    }

    @Test fun photosTravelAsBytesAndSafetyCopySurvivesCoordinatorRecreation() = runBlocking {
        val repo = repository; val original = repo.getAllAppData()
        val files = BackupFiles(context)
        val source = File(context.cacheDir, "r1b-source-photo.png")
        val bitmap = Bitmap.createBitmap(2, 2, Bitmap.Config.ARGB_8888)
        source.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }; bitmap.recycle()
        val expectedPhoto = source.readBytes()
        val a = snapshot(900022)
        val b = snapshot(900023, source.absolutePath)
        val transfer = BackupTransfer(repo::getAllAppData, repo::replaceAllAppData, files::retainPrevious, files)
        var restoredPath: String? = null
        try {
            repo.replaceAllAppData(b)
            var portable = ""
            transfer.upload { portable = it }
            assertFalse(portable.contains(source.absolutePath))
            assertEquals(1, codec.decode(portable).photos.size)
            // Retain a portable artifact for reinstall / second-device verification.
            File(context.getExternalFilesDir(null), "r1b-portable-backup.json").writeText(portable)
            repo.replaceAllAppData(a)
            source.delete()
            transfer.restore { portable }
            val restored = repo.getAllAppData()
            restoredPath = restored.goalList.single().photoPath!!
            assertArrayEquals(expectedPhoto, File(restoredPath).readBytes())
            assertEquals(b.copy(goalList = b.goalList.map { it.copy(photoPath = restoredPath) }), restored)
            val recreatedFiles = BackupFiles(context)
            assertTrue(recreatedFiles.hasPrevious())
            val recreated = BackupTransfer(repo::getAllAppData, repo::replaceAllAppData, recreatedFiles::retainPrevious, recreatedFiles)
            recreated.restore { recreatedFiles.readPrevious() }
            assertEquals(a, repo.getAllAppData())
        } finally {
            repo.replaceAllAppData(original)
            source.delete(); restoredPath?.let { files.discard(it) }
        }
    }

    @Test fun portableFixtureCanBeReadAfterReinstallOrOnAnotherDevice() = runBlocking {
        val fixtureUri = InstrumentationRegistry.getArguments().getString("r1bFixtureUri")
        org.junit.Assume.assumeNotNull(fixtureUri)
        val content = context.contentResolver.openInputStream(Uri.parse(fixtureUri))!!.bufferedReader().use { it.readText() }
        val repo = repository; val original = repo.getAllAppData(); val files = BackupFiles(context)
        var photo: String? = null
        try {
            val transfer = BackupTransfer(repo::getAllAppData, repo::replaceAllAppData, files::retainPrevious, files)
            transfer.restore { content }
            val restored = repo.getAllAppData()
            assertEquals(900023, restored.humanList.single().id)
            assertEquals("123456789012345678.91".toBigDecimal(), restored.debtList.single().sum)
            assertEquals("2026-11-15", restored.debtList.single().date)
            assertEquals(1794700800123L, restored.financeList.single().date.time)
            assertEquals("EUR", restored.financeList.single().currency)
            assertEquals("2026-11-15", restored.financeList.single().calendarDay)
            assertEquals("2026-11-16", restored.goalList.single().goalDay)
            photo = restored.goalList.single().photoPath!!
            assertTrue(File(photo).isFile)
            assertEquals(codec.decode(content).photos.values.single(), files.read(photo))
            transfer.upload { assertEquals(codec.decode(content).data, codec.decode(it).data) }
        } finally { repo.replaceAllAppData(original); photo?.let(files::discard) }
    }
}
