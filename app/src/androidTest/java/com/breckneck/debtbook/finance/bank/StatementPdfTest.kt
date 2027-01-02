package com.breckneck.debtbook.finance.bank

import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import android.os.Build
import androidx.test.platform.app.InstrumentationRegistry
import com.breckneck.deptbook.domain.bank.StatementException
import com.breckneck.deptbook.domain.bank.StatementProblem
import com.breckneck.deptbook.domain.bank.StatementWork
import com.breckneck.deptbook.domain.bank.read
import java.io.ByteArrayOutputStream
import org.junit.Assert.*
import org.junit.Test

class StatementPdfTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private fun pdf(vararg pages: List<String>): ByteArray {
        val doc = PdfDocument()
        try {
            val paint = Paint().apply { textSize = 14f }
            pages.forEachIndexed { index, lines ->
                val page = doc.startPage(PdfDocument.PageInfo.Builder(600, 800, index + 1).create())
                lines.forEachIndexed { row, text -> page.canvas.drawText(text, 10f, 40f + row * 25, paint) }
                doc.finishPage(page)
            }
            return ByteArrayOutputStream().also { doc.writeTo(it) }.toByteArray()
        } finally { doc.close() }
    }

    @Test fun textAcrossPagesOrExplicitFallback() {
        val header = "Date Description Amount Currency Balance"
        val bytes = pdf(
            listOf("Opening balance 100", header, "2026-01-01 Cafe -10 USD 90", "Bakery"),
            listOf(header, "2026-01-02 Pay +100 USD 190", "Closing balance 190")
        )
        if (Build.VERSION.SDK_INT < 35) {
            try {
                readBankPdf(context, bytes, StatementWork())
                fail("Unsupported platform returned a preview")
            } catch (failure: StatementException) {
                assertEquals(StatementProblem.PDF, failure.problem)
            }
            return
        }
        val table = readBankPdf(context, bytes, StatementWork())
        val result = table.read(0, table.mapping(0), "USD")
        assertTrue(result.errors.isEmpty())
        assertEquals(listOf("Cafe Bakery", "Pay"), result.rows.map { it.merchant })
        assertEquals(listOf(false, true), result.rows.map { it.income })
        assertEquals(listOf("10", "100"), result.rows.map { it.amount.toPlainString() })
    }

    @Test fun damagedScannedAndUnsupportedFailClosed() {
        val before = context.noBackupFilesDir.list()?.filter { it.startsWith("statement-") }
        for (bytes in listOf(pdf(emptyList()), pdf(listOf("Total 99 USD")), "%PDF-1.4".toByteArray())) {
            try {
                readBankPdf(context, bytes, StatementWork())
                fail("Incomplete document produced a preview")
            } catch (_: Exception) {
                // No record may reach the ledger after extraction failure.
            }
        }
        assertEquals(before, context.noBackupFilesDir.list()?.filter { it.startsWith("statement-") })
    }
}
