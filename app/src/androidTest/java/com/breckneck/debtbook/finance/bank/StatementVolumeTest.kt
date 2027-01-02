package com.breckneck.debtbook.finance.bank

import android.os.Bundle
import android.os.SystemClock
import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import com.breckneck.deptbook.domain.backup.BackupCodec
import com.breckneck.deptbook.domain.bank.*
import com.breckneck.deptbook.domain.model.AppDataLists
import com.breckneck.deptbook.domain.model.Finance
import com.breckneck.deptbook.domain.model.FinanceCategory
import com.breckneck.deptbook.domain.util.FinanceCategoryState
import database.AppDataBase
import entity.FinanceCategoryData
import java.math.BigDecimal
import java.util.UUID
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import repository.BankChoice
import repository.BankStore
import util.FinanceCategoryStateData

/** R08, opt in with -e bankVolume true. Use -e bankBackup true to exercise the codec too.
 * The only file is a uniquely named Room database on a dedicated test device. */
class StatementVolumeTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val runtime = Runtime.getRuntime()
    private val peak = AtomicLong(0)
    private fun sample() {
        val heap = runtime.totalMemory() - runtime.freeMemory()
        peak.set(maxOf(heap, peak.get()))
    }

    private fun report(text: String) {
        instrumentation.sendStatus(2, Bundle().apply { putString("stream", "\nR08 $text\n") })
    }

    private suspend fun <T> measure(stage: String, block: suspend () -> T): T {
        val start = SystemClock.elapsedRealtime()
        return block().also {
            report("$stage ms=${SystemClock.elapsedRealtime() - start} maxSampledHeap=${peak.get()}")
        }
    }

    private fun rows(bytes: ByteArray): List<BankRow> {
        val file = readDelimited(bytes)
        val result = file.read(0, file.mapping(0), "USD")
        assertTrue(result.errors.isEmpty())
        assertEquals(50_000, result.rows.size)
        return result.rows
    }

    private suspend fun importAndRepeat(store: BankStore) {
        val account = BankAccount(UUID.randomUUID().toString(), "test", "Card", "USD")
        store.saveAccount(store.read(), account)
        val data = ("Date,Amount,Description\n" + "2026-01-01,-10.25,Cafe\n".repeat(50_000)).toByteArray()
        val fingerprint = bankDigest(data)
        val rows = measure("parse") { rows(data) }
        val initial = measure("preview") { store.preview(account, rows, fingerprint, "") }
        assertTrue(initial.matches.all { it.reason == BankReason.NEW })
        val choice = BankChoice.Record(1)
        val choices = rows.indices.associateWith { choice }
        assertTrue(measure("commit") { store.commit(initial, choices) })
        assertFalse(measure("repeatCommand") { store.commit(initial, choices) })
        val repeat = measure("repeatPreview") { store.preview(account, rows, fingerprint, "") }
        assertNotNull(repeat.existing)
        assertFalse(store.commit(repeat, emptyMap()))
        assertEquals(50_000, repeat.book.finances.size)
        assertEquals(50_000, repeat.book.entries.size)
        assertEquals(1, repeat.book.batches.size)
        assertEquals(0, BigDecimal("512500").compareTo(repeat.book.finances.sumOf { it.sum }))
        val overlap = measure("overlap") { store.preview(account, rows, bankKey("overlap"), "") }
        assertNull(overlap.existing)
        assertTrue(overlap.matches.all { it.reason == BankReason.SIMILAR })
    }

    private fun encode(db: AppDataBase): String {
        val dao = db.appDao()
        return BackupCodec().encode(AppDataLists(
            emptyList(), emptyList(),
            dao.backupFinances().map { Finance(it.id, it.sum, it.date, it.info, it.financeCategoryId, it.currency, it.calendarDay) },
            listOf(FinanceCategory(1, "Cafe", FinanceCategoryState.EXPENSE, "#654321", 123)),
            emptyList(), emptyList(),
            bankAccounts = dao.backupAccounts().map { it.account },
            bankBatches = dao.backupBatches().map { it.batch },
            bankEntries = dao.backupEntries().map { it.entry },
        ))
    }

    @Test fun repeatedFiftyThousandRows() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("bankVolume") == "true")
        val context = instrumentation.targetContext
        val name = "statement-volume-" + UUID.randomUUID()
        val db = Room.databaseBuilder(context, AppDataBase::class.java, name).build()
        try {
            runBlocking(Dispatchers.IO) {
                report("heapLimit=${runtime.maxMemory()}")
                val monitor = launch(Dispatchers.Default) {
                    while (isActive) { sample(); delay(100) }
                }
                try {
                    db.appDao().insertFinanceCategory(FinanceCategoryData(1, "Cafe", FinanceCategoryStateData.EXPENSE, "#654321", 123))
                    importAndRepeat(BankStore(db))
                    if (InstrumentationRegistry.getArguments().getString("bankBackup") == "true") {
                        val encoded = measure("encodeAndValidate") { encode(db) }
                        report("backupChars=${encoded.length}")
                        val restored = measure("decode") { BackupCodec().decode(encoded) }
                        assertEquals(50_000, restored.data.financeList.size)
                        assertEquals(50_000, restored.data.bankEntries.size)
                    }
                } finally { monitor.cancelAndJoin() }
            }
        } finally {
            db.close()
            context.deleteDatabase(name)
        }
    }
}
