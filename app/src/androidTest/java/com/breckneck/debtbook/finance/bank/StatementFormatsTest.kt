package com.breckneck.debtbook.finance.bank

import com.breckneck.deptbook.domain.bank.*
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.*
import org.junit.Test

/** Synthetic format checks for differences between desktop SAX/ZIP and Android. */
class StatementFormatsTest {
    private fun StatementTable.expense() {
        val result = read(suggestedHeader, mapping(suggestedHeader), "USD")
        assertTrue(result.errors.isEmpty())
        val row = result.rows.single()
        assertFalse(row.income)
        assertEquals("2026-12-31", row.day)
        assertEquals("340.25", row.amount.toPlainString())
    }

    @Test fun delimited() {
        val csv = "Пример\nДата;Дебет;Кредит;Валюта\n31.12.2026;340,25;;USD\n"
        readDelimited(csv.toByteArray()).expense()
        readDelimited(csv.toByteArray(Charsets.UTF_16)).expense()
        readDelimited(csv.toByteArray(charset("windows-1251")), windows1251 = true).expense()
        readDelimited("Date\tAmount\n2026-12-31\t(340.25)".toByteArray()).expense()
        assertThrows(StatementException::class.java) { readDelimited((csv + "\"").toByteArray()) }
    }

    @Test fun ofxAndQfx() {
        val body = """<OFX><STMTRS><CURDEF>USD</CURDEF><BANKACCTFROM><ACCTID>001</ACCTID></BANKACCTFROM>
            <BANKTRANLIST><STMTTRN><TRNTYPE>DEBIT</TRNTYPE><DTPOSTED>20261231235959[-6:CST]</DTPOSTED>
            <TRNAMT>-340.25</TRNAMT><FITID>123</FITID></STMTTRN></BANKTRANLIST></STMTRS></OFX>"""
        readOfx(body.toByteArray()).single().expense()
        val sgml = "OFXHEADER:100\nDATA:OFXSGML\n\n" +
            body.replace(Regex("</(CURDEF|ACCTID|TRNTYPE|DTPOSTED|TRNAMT|FITID)>"), "")
        readOfx(sgml.toByteArray()).single().expense()
        assertThrows(Exception::class.java) { readOfx(body.dropLast(1).toByteArray()) }
        assertThrows(Exception::class.java) { readOfx(("<!DOCTYPE OFX>" + body).toByteArray()) }
    }

    @Test fun xlsx() {
        val output = ByteArrayOutputStream()
        ZipOutputStream(output).use { zip ->
            fun part(name: String, xml: String) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(xml.toByteArray())
                zip.closeEntry()
            }
            part("[Content_Types].xml", "<Types/>")
            part("xl/workbook.xml", """<workbook xmlns:r="urn:test"><sheets><sheet name="A" r:id="one"/></sheets></workbook>""")
            part("xl/_rels/workbook.xml.rels", """<Relationships><Relationship Id="one" Target="worksheets/a.xml"/></Relationships>""")
            part("xl/worksheets/a.xml", """<worksheet><sheetData>
                <row><c r="A1" t="inlineStr"><is><t>Date</t></is></c><c r="B1" t="inlineStr"><is><t>Amount</t></is></c></row>
                <row><c r="A2" t="d"><v>2026-12-31</v></c><c r="B2"><v>-340.25</v></c></row>
                </sheetData></worksheet>""")
        }
        readWorkbook(output.toByteArray()).sheet(0).expense()
        assertThrows(Exception::class.java) { readWorkbook(output.toByteArray().copyOf(output.size() - 10)) }
    }
}
