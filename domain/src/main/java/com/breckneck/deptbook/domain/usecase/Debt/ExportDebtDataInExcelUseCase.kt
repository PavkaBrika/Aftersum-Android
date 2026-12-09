package com.breckneck.deptbook.domain.usecase.Debt

import com.breckneck.deptbook.domain.model.DebtDomain
import com.breckneck.deptbook.domain.util.LedgerDate
import com.breckneck.deptbook.domain.util.MoneyPolicy
import org.apache.poi.hssf.model.InternalWorkbook
import org.apache.poi.hssf.record.ExtendedFormatRecord
import org.apache.poi.hssf.usermodel.HSSFWorkbook
import org.apache.poi.ss.util.WorkbookUtil
import java.io.OutputStream
import java.math.BigDecimal
import java.text.DateFormat
import java.util.TimeZone

data class DebtWorkbookRow(val date: String?, val amount: BigDecimal, val description: String?)

class ExportDebtDataInExcelUseCase {
    fun execute(
        debtList: List<DebtDomain>, sheetName: String, currency: String, titles: List<String>,
        dateFormat: DateFormat, output: OutputStream,
    ) = write(debtList.map { DebtWorkbookRow(it.date, it.sum, it.info) }, sheetName, currency, titles, dateFormat, output)

    fun write(
        rows: List<DebtWorkbookRow>, sheetName: String, currency: String, titles: List<String>,
        dateFormat: DateFormat, output: OutputStream, summary: String? = null,
    ) {
        val calendarDayFormat = (dateFormat.clone() as DateFormat).apply { timeZone = TimeZone.getTimeZone("UTC") }
        val amounts = rows.map { movement ->
            val amount = movement.amount.stripTrailingZeros()
            amount to amount.excelNumber()
        }
        val patterns = amounts.mapNotNull { (amount, numeric) ->
            numeric?.let { amount.numberPattern(currency) }
        }.distinct()
        newWorkbook(patterns.size).use { workbook ->
            val sheet = workbook.createSheet(WorkbookUtil.createSafeSheetName(sheetName))
            val header = sheet.createRow(0)
            titles.forEachIndexed { index, title ->
                header.createCell(index).setCellValue(title)
                sheet.setColumnWidth(index, 30 * 256)
            }
            val dataFormat = workbook.createDataFormat()
            val amountStyles = patterns.mapIndexed { index, pattern ->
                pattern to workbook.getCellStyleAt(STANDARD_STYLE_COUNT + index).apply {
                    this.dataFormat = dataFormat.getFormat("+$pattern;-$pattern;0")
                }
            }.toMap()
            var amountWidth = 30
            rows.forEachIndexed { index, movement ->
                val row = sheet.createRow(index + 1)
                movement.date?.let { row.createCell(0).setCellValue(LedgerDate.display(it, calendarDayFormat)) }
                val (amount, numeric) = amounts[index]
                val amountCell = row.createCell(1)
                if (numeric != null) {
                    amountCell.setCellValue(numeric)
                    amountCell.cellStyle = amountStyles.getValue(amount.numberPattern(currency))
                } else {
                    val sign = if (amount.signum() > 0) "+" else ""
                    val exact = sign + amount.toPlainString()
                    amountCell.setCellValue(exact)
                    amountWidth = maxOf(amountWidth, (exact.length + 2).coerceAtMost(255))
                }
                row.createCell(2).setCellValue(movement.description.orEmpty())
            }
            summary?.let { sheet.createRow(rows.size + 2).createCell(0).setCellValue(it) }
            sheet.setColumnWidth(1, amountWidth * 256)
            workbook.write(output)
        }
    }

    private fun newWorkbook(amountStyleCount: Int): HSSFWorkbook {
        // POI 4.0's createCellStyle initializes java.awt.Color, which Android lacks.
        // Copy the standard cell format and let POI register the additional BIFF styles.
        val base = InternalWorkbook.createWorkbook()
        val records = base.records.toMutableList()
        val defaultCellFormat = base.getExFormatAt(DEFAULT_CELL_STYLE)
        val extraFormats = List(amountStyleCount) {
            ExtendedFormatRecord().apply {
                cloneStyleFrom(defaultCellFormat)
                setIndentNotParentFormat(true)
            }
        }
        records.addAll(records.indexOfLast { it is ExtendedFormatRecord } + 1, extraFormats)
        return HSSFWorkbook.create(InternalWorkbook.createWorkbook(records))
    }

    private fun BigDecimal.excelNumber(): Double? {
        if (precision() > 15 || abs() > EXCEL_MAX_NUMBER) return null
        val numeric = toDouble()
        if (signum() != 0 && kotlin.math.abs(numeric) < java.lang.Double.MIN_NORMAL) return null
        return numeric.takeIf { BigDecimal.valueOf(it).compareTo(this) == 0 }
    }

    private fun BigDecimal.numberPattern(currency: String): String {
        if (scale() > 18 || precision() - scale() > 18) return "0.##############E+00"
        if (scale() <= 0) return "#,##0"
        return "#,##0." + "0".repeat(maxOf(scale(), MoneyPolicy.scale(currency)))
    }

    private companion object {
        const val DEFAULT_CELL_STYLE = 15
        const val STANDARD_STYLE_COUNT = 21
        val EXCEL_MAX_NUMBER = BigDecimal("9.99999999999999E+307")
    }
}
