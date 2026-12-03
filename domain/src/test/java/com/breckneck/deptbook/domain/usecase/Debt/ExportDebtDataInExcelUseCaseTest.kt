package com.breckneck.deptbook.domain.usecase.Debt

import com.breckneck.deptbook.domain.model.DebtDomain
import org.apache.poi.hssf.usermodel.HSSFWorkbook
import org.apache.poi.ss.usermodel.CellType
import org.apache.poi.ss.usermodel.DataFormatter
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import java.io.ByteArrayOutputStream
import java.math.BigDecimal
import java.util.Locale

class ExportDebtDataInExcelUseCaseTest {
    @Test fun `exports calculable amounts and preserves excess precision as text`() {
        val amounts = listOf(
            "57.21", "-12.34", "0", "0.00125", "1234567890123.45", "999999999999999999.99",
            "-1000000000000000000.01",
        )
        val debts = amounts.mapIndexed { index, amount ->
            DebtDomain(index + 1, amount.toBigDecimal(), 1, "Note $index", "2026-11-29")
        }
        val output = ByteArrayOutputStream()
        ExportDebtDataInExcelUseCase().execute(debts, "History", "USD", listOf("Date", "Amount (USD)", "Note"), output)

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
            assertEquals("2026-11-29", sheet.getRow(1).getCell(0).stringCellValue)
            assertEquals("Note 0", sheet.getRow(1).getCell(2).stringCellValue)
        }
    }
}
