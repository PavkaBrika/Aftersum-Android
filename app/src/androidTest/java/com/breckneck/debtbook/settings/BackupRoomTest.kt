package com.breckneck.debtbook.settings

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import com.breckneck.debtbook.settings.synchronization.BackupFiles
import com.breckneck.debtbook.settings.synchronization.BackupTransfer
import com.breckneck.deptbook.domain.backup.BackupCodec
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
    @Test fun restoreThenUploadUsesRestoredRoomDataAndRejectsMalformedBackup() = runBlocking {
        val repo = repository; val original = repo.getAllAppData()
        var previous = ""
        val transfer = BackupTransfer(repo::getAllAppData, repo::replaceAllAppData, { previous = it })
        val a = snapshot(900020)
        val restored = snapshot(900021)
        val b = restored.copy(financeCategoryList = restored.financeCategoryList.map { it.copy(archived = true) })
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
            for (content in listOf("{}", codec.encode(a).replace("\"formatVersion\":${BackupCodec.VERSION}", "\"formatVersion\":99"))) {
                try { transfer.restore { content }; fail("malformed backup accepted") } catch (_: IllegalArgumentException) { }
                assertEquals(b, repo.getAllAppData())
            }
            transfer.restore { previous }
            assertEquals(a, repo.getAllAppData())
        } finally { repo.replaceAllAppData(original) }
    }

    @Test fun portableAndPreviousCopiesPreservePlansAndTheirSourceRecords() = runBlocking {
        val repo = repository
        val original = repo.getAllAppData()
        val baseline = snapshot(690)
        val base = snapshot(700)
        val zero = BigDecimal.ZERO
        val goal = base.goalList.single()
        val archived = goal.copy(id = 701, savedSum = zero, openingAdjustment = zero, archivedDay = "2026-11-17")
        val book = base.copy(
            financeCategoryList = base.financeCategoryList.map { it.copy(state = FinanceCategoryState.EXPENSE) },
            debtList = base.debtList.map { it.copy(dueDay = "2026-11-16") },
            goalList = listOf(goal, archived),
            goalDepositList = base.goalDepositList.map { it.copy(isInitial = false, splitId = UUID.randomUUID().toString()) },
            expenseLimits = listOf(ExpenseLimit(700, "EUR", "20.01".toBigDecimal(), true)),
            loanChecks = listOf(LoanCheck(700, "2026-11-27")),
            goalSplitRule = GoalSplitRule(700, 701, 65),
            workOrders = listOf(WorkOrder(11, "One", "EUR"), WorkOrder(12, "Two", "EUR")),
            orderLinks = listOf(OrderLink(700, 12)),
        )
        val files = BackupFiles(context)
        val transfer = BackupTransfer(repo::getAllAppData, repo::replaceAllAppData, files::retainPrevious, files)
        val file = File(context.cacheDir, "plans-copy.json")
        try {
            repo.replaceAllAppData(book)
            transfer.upload { file.writeText(it) }
            repo.replaceAllAppData(baseline)
            transfer.restore { file.readText() }
            assertEquals(book, repo.getAllAppData())
            transfer.upload { assertEquals(book, codec.decode(it).data) }
            transfer.restore { files.readPrevious() }
            assertEquals(baseline, repo.getAllAppData())
            assertEquals(book, codec.decode(files.readPrevious()).data)
        } finally {
            repo.replaceAllAppData(original)
            file.delete()
        }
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
        val portableBook = snapshot(900023, source.absolutePath)
        val b = portableBook.copy(
            debtList = portableBook.debtList.map { it.copy(dueDay = "2026-11-16") },
            loanChecks = listOf(LoanCheck(900023, "2026-11-27")),
            workOrders = listOf(WorkOrder(21, "Delivery", "EUR")),
            orderLinks = listOf(OrderLink(900023, 21)),
        )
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
