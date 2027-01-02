package com.breckneck.debtbook.finance.bank

import android.content.Context
import android.graphics.pdf.PdfRenderer
import android.os.Build
import android.os.ParcelFileDescriptor
import androidx.annotation.RequiresApi
import com.breckneck.deptbook.domain.bank.MAX_STATEMENT_BYTES
import com.breckneck.deptbook.domain.bank.StatementException
import com.breckneck.deptbook.domain.bank.StatementProblem
import com.breckneck.deptbook.domain.bank.StatementTable
import com.breckneck.deptbook.domain.bank.StatementWork
import com.breckneck.deptbook.domain.bank.readPdfTable
import java.io.File
import java.io.FileOutputStream

internal fun readBankPdf(context: Context, bytes: ByteArray, work: StatementWork): StatementTable {
    if (Build.VERSION.SDK_INT < 35) throw StatementException(StatementProblem.PDF)
    if (bytes.size > MAX_STATEMENT_BYTES) throw StatementException(StatementProblem.SIZE)
    // Unlink before the first byte. Even process death cannot leave statement data behind.
    val file = File.createTempFile("statement-", ".pdf", context.noBackupFilesDir)
    try {
        FileOutputStream(file).use { stream ->
            ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { fd ->
                check(file.delete())
                stream.write(bytes)
                work.check()
                try {
                    return extractPdf(fd, work)
                } catch (_: SecurityException) {
                    throw StatementException(StatementProblem.LOCKED)
                }
            }
        }
    } finally {
        if (file.exists()) file.delete()
    }
}

@RequiresApi(35)
private fun extractPdf(fd: ParcelFileDescriptor, work: StatementWork): StatementTable {
    val pages = ArrayList<List<String>>()
    var count = 0
    PdfRenderer(fd).use { pdf ->
        if (pdf.pageCount !in 1..60) throw StatementException(StatementProblem.SIZE)
        repeat(pdf.pageCount) { pageNumber ->
            work.check()
            pdf.openPage(pageNumber).use { page ->
                val blocks = page.textContents
                if (blocks.isEmpty()) throw StatementException(StatementProblem.SCAN)
                if (blocks.size > 5000) throw StatementException(StatementProblem.SIZE)
                val lines = mutableListOf<String>()
                val fragments = mutableListOf<Pair<Float, String>>()
                var top = Float.NaN
                fun flush() {
                    if (fragments.isNotEmpty()) lines += fragments.sortedBy { it.first }.joinToString(" ") { it.second }
                    fragments.clear()
                }
                for (block in blocks.sortedBy { it.bounds.firstOrNull()?.top ?: 0f }) {
                    val bounds = block.bounds.firstOrNull()
                    val text = block.text.trim()
                    count += text.length
                    if (count > 1_000_000) throw StatementException(StatementProblem.SIZE)
                    if (bounds == null || '\n' in text || '\r' in text) {
                        flush()
                        lines += text.lines()
                    } else {
                        if (fragments.isEmpty() || kotlin.math.abs(bounds.top - top) > 2f) {
                            flush()
                            top = bounds.top
                        }
                        fragments += bounds.left to text
                    }
                }
                flush()
                if (lines.all(String::isBlank)) throw StatementException(StatementProblem.SCAN)
                pages += lines
            }
        }
    }
    return readPdfTable(pages, work)
}
