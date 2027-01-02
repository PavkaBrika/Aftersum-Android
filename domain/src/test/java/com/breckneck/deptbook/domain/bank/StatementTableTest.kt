package com.breckneck.deptbook.domain.bank

import java.io.ByteArrayOutputStream
import java.math.BigDecimal
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

class StatementTableTest {
    private val csv = """Account export
        |Дата;Дебет;Кредит;Описание;Валюта
        |03.04.2026;340,00;;"Coffee ""bar""
        |by the sea";RUB
        |03.04.2026;340;;Coffee;RUB
        |04.04.2026;;80000;Зарплата;RUB
        |Итого;680;80000;;
    """.trimMargin()

    private fun StatementTable.analyze(code: String = "RUB", order: DateOrder = DateOrder.REQUIRE_EXPLICIT) =
        read(suggestedHeader, mapping(suggestedHeader), code, order)

    @Test fun duplicateRowsAndEncodings() {
        for (charset in listOf(Charsets.UTF_8, Charsets.UTF_16, charset("windows-1251"))) {
            val table = readDelimited(csv.toByteArray(charset), charset.name() == "windows-1251")
            val result = table.analyze()
            assertEquals(emptyMap<Int, StatementProblem>(), result.errors)
            assertEquals(2, result.skipped)
            assertEquals(listOf(false, false, true), result.rows.map { it.income })
            assertEquals("Coffee \"bar\" by the sea", result.rows.first().merchant)
            assertEquals("2026-04-03", result.rows.first().day)
            assertEquals("80000", result.rows.last().amount.toPlainString())
        }
        val expected = readDelimited(csv.toByteArray()).analyze()
        for (separator in listOf("\r\n", "\r"))
            assertEquals(expected, readDelimited(csv.replace("\n", separator).toByteArray()).analyze())
        assertThrows<StatementException> { readDelimited((csv + "\"").toByteArray()) }
        assertThrows<StatementException> { readDelimited(csv.toByteArray(charset("windows-1251"))) }
    }

    @Test fun datesAmountsAndOwnReference() {
        val input = "Date\tAmount\tCurrency\tOwn transfer ID\n03/04/2026\t-20000\tRUB\tref-test-A"
        val table = readDelimited(input.toByteArray())
        assertEquals(StatementProblem.DATE, table.analyze().errors[2])
        val result = table.analyze(order = DateOrder.MONTH_FIRST).rows.single()
        assertEquals("2026-03-04", result.day)
        assertEquals("ref-test-A", result.transferRef)
        assertEquals("own", result.kind)
        assertEquals(StatementProblem.CURRENCY, table.analyze("USD").errors[2])
        val other = readDelimited(input.replace("Date\tAmount", "Amount\tDate").toByteArray())
        assertNotEquals(table.profileKey("A", "RUB", 0), other.profileKey("A", "RUB", 0))
        assertNotEquals(table.profileKey("A", "RUB", 0), table.profileKey("B", "RUB", 0))
    }

    @Test fun noPartialRowsOrSyntheticBalance() {
        val input = "Date,Amount,Description\nOpening balance,100,\n2026-02-02,-10,Total\nClosing balance,89,"
        val table = readDelimited(input.toByteArray())
        assertEquals(StatementProblem.BALANCE, table.analyze().errors[4])
        assertEquals(1, table.analyze().rows.size)
        assertTrue(readDelimited(input.replace("89", "90").toByteArray()).analyze().errors.isEmpty())
        assertThrows<StatementException> { readDelimited(ByteArray(MAX_STATEMENT_BYTES + 1)) }
        assertThrows<StatementException> { readDelimited("date,amount\n2026-01-01,\"-10".toByteArray()) }
    }

    @Test fun typingAndRepeatedValuesAreScopedToTheirFields() {
        val file = "Date;Amount;Currency;Original amount;Original currency;Status;Transaction ID\n" +
            "2026-06-01;-10.25;USD;10.25;EUR;posted;ONE\n" +
            "2026-06-01;-10.25;USD;10.25;JPY;posted;TWO\n" +
            "2026-06-01;-10.25;USD;10.25;EUR;ОТМЕНЕНА;THREE\n" +
            "2026-06-01;-10.25;USD;10.25;EUR;posted;" + "x".repeat(257)
        val result = readDelimited(file.toByteArray()).analyze("USD")
        assertEquals(listOf("posted", "reversal"), result.rows.map { it.kind })
        assertEquals(StatementProblem.AMOUNT, result.errors[3])
        assertEquals(StatementProblem.FORMAT, result.errors[5])
    }

    @Test fun maximumSizeAndCancellation() {
        val data = ("date,amount\n" + "2026-02-02,-10.00\n".repeat(50_000)).toByteArray()
        val start = System.nanoTime()
        assertEquals(50_000, readDelimited(data).analyze().rows.size)
        println("CSV parse and validate 50,000 rows in ${(System.nanoTime()-start)/1_000_000} ms")
        assertThrows<InterruptedException> { readDelimited(data, work = StatementWork { throw InterruptedException() }) }
    }

    @Test fun textPdfChecksEveryRunningBalance() {
        val heading = "Date Description Amount Currency Balance"
        val first = listOf("Opening balance 100", heading, "2026-01-01 Coffee -10 USD 90", "Corner")
        val last = listOf(heading, "2026-01-02 Pay +100 USD 190", "Closing balance 190")
        val result = readPdfTable(listOf(first, last)).analyze("USD")
        assertEquals(2, result.rows.size)
        assertEquals("Coffee Corner", result.rows.first().merchant)
        assertThrows<StatementException> { readPdfTable(listOf(first)) }
        assertThrows<StatementException> { readPdfTable(listOf(first, last.drop(1))) }
        assertThrows<StatementException> { readPdfTable(listOf(first, last + "another row")) }
        assertThrows<StatementException> { readPdfTable(listOf(first, last.dropLast(1) + "Closing balance 191")) }
    }

    @Test fun ofxAndQfx() {
        fun account(id: String) = """<STMTRS><CURDEF>USD</CURDEF><BANKACCTFROM><ACCTID>$id</ACCTID></BANKACCTFROM>
            <BANKTRANLIST><STMTTRN><DTPOSTED>20261031235900[-5:EST]</DTPOSTED><TRNTYPE>DEBIT</TRNTYPE>
            <TRNAMT>-12.50</TRNAMT><FITID>1</FITID><NAME>Shop</NAME></STMTTRN>
            <STMTTRN><DTPOSTED>20261101</DTPOSTED><TRNAMT>20</TRNAMT><CORRECTFITID>1</CORRECTFITID></STMTTRN>
            </BANKTRANLIST></STMTRS>"""
        val xml = "<OFX>" + account("12345678") + account("2") + "</OFX>"
        val sgml = "OFXHEADER:100\nDATA:OFXSGML\n\n" + xml.replace(
            Regex("</(CURDEF|ACCTID|DTPOSTED|TRNTYPE|TRNAMT|FITID|NAME|CORRECTFITID)>"), "")
        for (input in listOf(xml, sgml)) {
            val tables = readOfx(input.toByteArray())
            val first = tables.first().analyze("USD").rows
            assertEquals(2, tables.size)
            assertEquals("2026-10-31", first.first().day)
            assertEquals("12.5", first.first().amount.toPlainString())
            assertEquals("review", first.last().kind)
            assertNull(first.last().externalId)
            assertNotEquals(first.first().externalId, tables.last().analyze("USD").rows.first().externalId)
            assertFalse(tables.first().scope.contains("12345678"))
            assertThrows<Exception> { readOfx(input.dropLast(2).toByteArray()) }
        }
        assertThrows<Exception> { readOfx(("<!DOCTYPE OFX>" + xml).toByteArray()) }
    }

    private fun workbook(date1904: Boolean, extra: String = ""): ByteArray {
        val output = ByteArrayOutputStream()
        ZipOutputStream(output).use { zip ->
            fun entry(name: String, text: String) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(text.toByteArray())
                zip.closeEntry()
            }
            entry("[Content_Types].xml", "<Types/>")
            entry("xl/workbook.xml", """<workbook xmlns:r="urn:test"><workbookPr date1904="$date1904"/>
                <sheets><sheet name="A" r:id="r1"/><sheet name="B" r:id="r2"/></sheets></workbook>""")
            entry("xl/_rels/workbook.xml.rels", """<Relationships>
                <Relationship Id="r1" Target="worksheets/sheet1.xml"/>
                <Relationship Id="r2" Target="/xl/worksheets/sheet2.xml"/></Relationships>""")
            entry("xl/sharedStrings.xml", "<sst><si><t>Date</t></si></sst>")
            for (i in 1..2) entry("xl/worksheets/sheet$i.xml", """<worksheet><sheetData>
            <row><c r="A1" t="s"><v>0</v></c><c r="C1" t="inlineStr"><is><t>Amount</t></is></c></row>
            <row><c r="A2"><v>1.5</v></c><c r="C2"><v>-12345678901234.56</v></c></row>
            <row><c r="A3"><v>2</v></c><c r="C3"><f>1+2</f><v>3</v></c></row>
            </sheetData></worksheet>""")
            if (extra.isNotEmpty()) entry("xl/vbaProject.bin", extra)
        }
        return output.toByteArray()
    }

    @Test fun exactExcelDatesSheetsAndFormulas() {
        for (old in listOf(true, false)) {
            val file = workbook(!old)
            val document = readWorkbook(file)
            assertEquals(listOf("A","B"), document.names)
            val result = document.sheet(1).analyze()
            assertEquals(if (old) "1900-01-01" else "1904-01-02", result.rows.single().day)
            assertEquals(BigDecimal("12345678901234.56"), result.rows.single().amount)
            assertEquals(StatementProblem.FORMULA, result.errors[3])
            assertThrows<Exception> { readWorkbook(file.copyOf(file.size - 10)) }
        }
        assertThrows<Exception> { readWorkbook(workbook(false, "binary")) }
    }
}
