package com.breckneck.deptbook.domain.bank

import java.util.Locale

private val ofxDate = Regex("""(\d{4})(\d\d)(\d\d)(?:\d{6}(?:\.\d+)?)?(?:\[[^\]]{1,40}])?""")
private val fields = setOf("DTPOSTED", "DTUSER", "TRNAMT", "FITID", "CORRECTFITID", "CORRECTACTION",
    "NAME", "MEMO", "TRNTYPE", "TRNSTATUS", "CURRENCY", "ORIGCURRENCY", "REVERSALFITID")
private val statementTags = setOf("STMTRS", "CCSTMTRS")
private val transactionTags = setOf("STMTTRN", "STMTTRNP")
private val debitTypes = setOf("DEBIT", "FEE", "SRVCHG", "ATM", "POS", "CHECK", "PAYMENT", "DIRECTDEBIT")
private val creditTypes = setOf("CREDIT", "DEP", "DIRECTDEP", "DIV")

private fun ofxRow(values: Map<String, String>, scope: String, currency: String, pending: Boolean): List<String> {
    val date = values["DTUSER"] ?: values["DTPOSTED"].orEmpty()
    val match = ofxDate.matchEntire(date)
    val day = match?.let { "${it.groupValues[1]}-${it.groupValues[2]}-${it.groupValues[3]}" } ?: ""
    val amount = values["TRNAMT"].orEmpty()
    val type = values["TRNTYPE"]
    val status = when {
        pending -> "pending"
        "CORRECTACTION" in values || "CORRECTFITID" in values || "REVERSALFITID" in values ||
            "CURRENCY" in values || "ORIGCURRENCY" in values -> "review"
        type == "XFER" -> "transfer"
        type in debitTypes && !amount.startsWith('-') || type in creditTypes && amount.startsWith('-') -> "review"
        type !in debitTypes && type !in creditTypes && type != "INT" -> "review"
        else -> values["TRNSTATUS"] ?: "posted"
    }
    val id = values["FITID"]?.takeUnless { it.isBlank() || it == "0" }?.let { "$scope:$it" }.orEmpty()
    return listOf(day, amount, currency, values["NAME"] ?: values["MEMO"].orEmpty(), id, status)
}

/** A document may have several bank or card statements. FITID is not globally unique. */
fun readOfx(bytes: ByteArray, work: StatementWork = StatementWork()): List<StatementTable> {
    val prefix = String(bytes, 0, minOf(1024, bytes.size), Charsets.US_ASCII)
    val charset = when {
        prefix.contains("CHARSET:1252", true) -> charset("windows-1252")
        prefix.contains("CHARSET:1251", true) -> charset("windows-1251")
        else -> Charsets.UTF_8
    }
    val document = decode(bytes, charset).trim()
    val sgml = document.startsWith("OFXHEADER:", true) && prefix.contains("DATA:OFXSGML", true)
    val result = mutableListOf<StatementTable>()
    var statement: String? = null
    var transaction: String? = null
    var account = ""
    var bank = ""
    var currency = ""
    var scope = ""
    val values = mutableMapOf<String, String>()
    var rows = mutableListOf<List<String>>()
    var count = 0
    fun start(tag: String) {
        when (tag) {
            in statementTags -> {
                require(statement == null)
                statement = tag
                rows = mutableListOf(listOf("Date", "Amount", "Currency", "Merchant", "FITID", "Status"))
                account = ""
                bank = ""
                currency = ""
            }
            in transactionTags -> {
                require(statement != null && transaction == null && account.isNotBlank() && currency.length == 3)
                if (rows.size == 1) scope = bankKey("ofx\u0000$bank\u0000$account\u0000$currency")
                transaction = tag
                values.clear()
            }
        }
    }
    fun finish(tag: String, value: String) {
        val text = value.trim()
        when {
            tag in statementTags -> {
                require(tag == statement && transaction == null && rows.size > 1)
                checkLimit(result.size < 64)
                result += StatementTable(rows, scope, "••" + account.filter(Char::isDigit).takeLast(4) + " · " + currency, fixed = true)
                statement = null
            }
            tag in transactionTags -> {
                require(tag == transaction)
                checkLimit(++count <= MAX_ROWS && rows.size < MAX_ROWS + 1)
                rows += ofxRow(values, scope, currency, tag == "STMTTRNP")
                transaction = null
            }
            transaction != null && tag in fields -> require(values.put(tag, text) == null)
            statement != null && transaction == null -> when (tag) {
                "ACCTID" -> { require(account.isEmpty() && rows.size == 1); account = text }
                "BANKID" -> { require(bank.isEmpty() && rows.size == 1); bank = text }
                "CURDEF" -> { require(currency.isEmpty() && rows.size == 1); currency = text.uppercase(Locale.ROOT) }
            }
        }
    }
    if (sgml) {
        val root = document.indexOf("<OFX>", ignoreCase = true)
        require(root >= 0 && document.endsWith("</OFX>", true) && "<!" !in document)
        var index = root
        var tags = 0
        while (index < document.length) {
            if (++tags % 256 == 0) work.check()
            val end = document.indexOf('>', index)
            require(end - index in 2..64)
            val name = document.substring(index + 1, end).uppercase(Locale.ROOT)
            val next = document.indexOf('<', end + 1).let { if (it < 0) document.length else it }
            checkLimit(next - end <= MAX_CELL_LENGTH + 1)
            val text = document.substring(end + 1, next).trim()
            if (name.startsWith('/')) {
                val closing = name.drop(1)
                if (closing in statementTags || closing in transactionTags) finish(closing, "")
                require(text.isBlank())
            } else {
                start(name)
                if (name !in statementTags && name !in transactionTags) finish(name, text)
            }
            index = next
        }
    } else {
        val value = StringBuilder()
        readStatementXml(document, work,
            start = { name, _ -> start(name.uppercase(Locale.ROOT)); value.setLength(0) },
            chars = { value.append(it); checkLimit(value.length <= MAX_CELL_LENGTH) },
            end = { name -> finish(name.uppercase(Locale.ROOT), value.toString()); value.setLength(0) })
    }
    require(result.isNotEmpty() && transaction == null && statement == null && result.distinctBy { it.scope }.size == result.size)
    return result
}
