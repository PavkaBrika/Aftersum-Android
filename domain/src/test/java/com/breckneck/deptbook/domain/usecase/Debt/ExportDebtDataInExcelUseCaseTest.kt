package com.breckneck.deptbook.domain.usecase.Debt

import com.breckneck.deptbook.domain.model.DebtDomain
import org.apache.poi.hssf.usermodel.HSSFWorkbook
import org.apache.poi.ss.usermodel.CellType
import org.apache.poi.ss.usermodel.DataFormatter
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import java.io.ByteArrayOutputStream
import java.math.BigDecimal
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

class ExportDebtDataInExcelUseCaseTest {
    @Test fun localizedWorkbookPreservesNumbersDatesAndNotesForExcelFormulas() {
        val note = "İpek · Әлия · Ґанок · ख़र्च · Cà phê · علي · 台北 · 민지 · Dvořák · Åsa"
        val day = "2026-02-28"
        for (tag in "es-MX es-ES pt-BR pt-PT tr-TR kk-KZ uk-UA pl-PL it-IT id-ID hi-IN vi-VN ja-JP ko-KR nl-NL sv-SE nb-NO no-NO da-DK fi-FI cs-CZ ar-EG zh-TW".split(" ")) {
            val date = java.text.DateFormat.getDateInstance(java.text.DateFormat.MEDIUM, Locale.forLanguageTag(tag))
            val out = ByteArrayOutputStream()
            val rows = listOf("100", "-30", "999999999999999999.99").map {
                DebtWorkbookRow(day, it.toBigDecimal(), note)
            }
            ExportDebtDataInExcelUseCase().write(rows, "Anna", "RUB", listOf("1", "RUB", "3"), date, out)
            HSSFWorkbook(out.toByteArray().inputStream()).use { book ->
                val sheet = book.getSheetAt(0)
                val total = sheet.createRow(4).createCell(1)
                total.cellFormula = "SUM(B2:B3)"
                assertEquals(70.0, book.creationHelper.createFormulaEvaluator().evaluate(total).numberValue, tag)
                assertEquals("+999999999999999999.99", sheet.getRow(3).getCell(1).stringCellValue, tag)
                assertEquals(note, sheet.getRow(1).getCell(2).stringCellValue, tag)
                date.timeZone = TimeZone.getTimeZone("UTC")
                assertEquals(date.format(java.util.Date.from(java.time.Instant.parse("2026-02-28T00:00:00Z"))), sheet.getRow(1).getCell(0).stringCellValue, tag)
            }
        }
    }

    @Test fun `exports calculable amounts and preserves excess precision as text`() {
        val amounts = listOf(
            "57.21", "-12.34", "0", "0.00125", "1234567890123.45", "999999999999999999.99",
            "-1000000000000000000.01",
        )
        val dates = listOf("2026-12-01", "2026.12.01", "1 дек. 2026", "01.12.2026", "12/01/2026", "2026.02.30", "raw date")
        val debts = amounts.mapIndexed { index, amount ->
            DebtDomain(index + 1, amount.toBigDecimal(), 1, "Note $index", dates[index])
        }
        val output = ByteArrayOutputStream()
        val titles = listOf("Date", "Amount (USD)", "Note")
        val russianDates = SimpleDateFormat("dd.MM.yyyy", Locale.forLanguageTag("ru-RU"))
        ExportDebtDataInExcelUseCase().execute(debts, "History", "USD", titles, russianDates, output)

        HSSFWorkbook(output.toByteArray().inputStream()).use { workbook ->
            val sheet = workbook.getSheetAt(0)
            val formatter = DataFormatter(Locale.US)
            val expectedDisplay = listOf("+57.21", "-12.34", "0", "+0.00125", "+1,234,567,890,123.45")
            expectedDisplay.forEachIndexed { index, display ->
                val cell = sheet.getRow(index + 1).getCell(1)
                assertEquals(CellType.NUMERIC, cell.cellType)
                assertEquals(amounts[index].toDouble(), cell.numericCellValue)
                assertEquals(display, formatter.formatCellValue(cell))
            }
            for (index in 5..6) {
                val cell = sheet.getRow(index + 1).getCell(1)
                assertEquals(CellType.STRING, cell.cellType)
                assertEquals(if (index == 5) "+${amounts[index]}" else amounts[index], cell.stringCellValue)
            }
            val total = BigDecimal.valueOf(sheet.getRow(1).getCell(1).numericCellValue) +
                BigDecimal.valueOf(sheet.getRow(2).getCell(1).numericCellValue)
            assertEquals(BigDecimal("44.87"), total)
            assertEquals("Amount (USD)", sheet.getRow(0).getCell(1).stringCellValue)
            val expectedDates = List(4) { "01.12.2026" } + dates.drop(4)
            assertEquals(expectedDates, dates.indices.map { sheet.getRow(it + 1).getCell(0).stringCellValue })
            assertEquals("Note 0", sheet.getRow(1).getCell(2).stringCellValue)
        }

        output.reset()
        val americanDates = SimpleDateFormat("MM/dd/yyyy", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("America/Los_Angeles")
        }
        ExportDebtDataInExcelUseCase().execute(debts, "History", "USD", titles, americanDates, output)
        HSSFWorkbook(output.toByteArray().inputStream()).use { workbook ->
            val sheet = workbook.getSheetAt(0)
            val expectedDates = List(3) { "12/01/2026" } + dates.drop(3)
            assertEquals(expectedDates, dates.indices.map { sheet.getRow(it + 1).getCell(0).stringCellValue })
            assertEquals("America/Los_Angeles", americanDates.timeZone.id)
        }
    }
}
