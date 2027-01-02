package com.breckneck.deptbook.domain.bank

import java.io.ByteArrayOutputStream
import java.util.BitSet
import java.util.zip.ZipInputStream

private val sheetPath = Regex("""xl/worksheets/[a-zA-Z0-9_-]{1,128}\.xml""")
private val cellPosition = Regex("""([A-Z]{1,3})\d{1,7}""")

/** Inspect the complete archive but inflate only one chosen worksheet into memory.
 * No formulas, OOXML object graphs, temporary file extraction or network resolution. */
private fun scanWorkbook(
    bytes: ByteArray, work: StatementWork,
    accept: (String) -> Boolean, process: (String, String) -> Unit,
) {
    checkLimit(bytes.size <= MAX_STATEMENT_BYTES)
    require(bytes.size >= 22 && (bytes.size - 22 downTo maxOf(0, bytes.size - 65557)).any { offset ->
        bytes[offset] == 80.toByte() && bytes[offset + 1] == 75.toByte() &&
            bytes[offset + 2] == 5.toByte() && bytes[offset + 3] == 6.toByte() &&
            offset + 22 + (bytes[offset + 20].toInt() and 255) +
            256 * (bytes[offset + 21].toInt() and 255) == bytes.size
    })
    ZipInputStream(bytes.inputStream()).use { zip ->
        var actualSize = 0
        val buffer = ByteArray(16_384)
        val entries = mutableSetOf<String>()
        while (true) {
            val entry = zip.nextEntry ?: break
            val path = entry.name
            checkLimit(entries.size < 256 && path.length <= 240)
            require(entries.add(path) && !path.contains("..") && !path.startsWith("/") &&
                !path.endsWith(".bin", true) && !path.startsWith("xl/externalLinks/", true))
            val selected = accept(path)
            val output = if (selected) ByteArrayOutputStream() else null
            while (true) {
                val count = zip.read(buffer)
                if (count < 0) break
                work.check()
                actualSize += count
                checkLimit(actualSize <= 24 * 1024 * 1024 && (output?.size() ?: 0) + count <= MAX_STATEMENT_BYTES)
                output?.write(buffer, 0, count)
            }
            zip.closeEntry()
            if (output != null) process(path, decode(output.toByteArray(), Charsets.UTF_8))
        }
        require("[Content_Types].xml" in entries && "xl/workbook.xml" in entries && "xl/_rels/workbook.xml.rels" in entries)
    }
}

private fun sharedStrings(xml: String, work: StatementWork): List<String> {
    val strings = ArrayList<String>()
    var capture = false
    val text = StringBuilder()
    readStatementXml(xml, work,
        start = { name, _ ->
            if (name == "si") text.setLength(0)
            if (name == "t") capture = true
        },
        chars = { if (capture) { text.append(it); checkLimit(text.length <= MAX_CELL_LENGTH) } },
        end = { name ->
            if (name == "t") capture = false
            if (name == "si") { checkLimit(strings.size < 150_000); strings += text.toString() }
        })
    return strings
}

class StatementWorkbook internal constructor(
    private val bytes: ByteArray,
    val names: List<String>,
    private val paths: List<String>,
    private val strings: List<String>,
    private val date1904: Boolean,
) {
    fun sheet(index: Int, work: StatementWork = StatementWork()): StatementTable {
        val rows = mutableListOf<List<String>>()
        val numeric = BitSet()
        var cells = 0
        val path = paths[index]
        scanWorkbook(bytes, work, { it == path }) { _, xml ->
            var row: MutableList<String>? = null
            var capture = false
            var type = ""
            var formula = false
            var inCell = false
            val text = StringBuilder()
            readStatementXml(xml, work, start = { name, attrs ->
                when (name) {
                    "row" -> {
                        require(row == null)
                        checkLimit(rows.size < MAX_ROWS + 100)
                        row = ArrayList()
                    }
                    "c" -> {
                        require(!inCell)
                        inCell = true
                        type = attrs.getValue("t") ?: "n"
                        text.setLength(0)
                        formula = false
                        val fields = requireNotNull(row)
                        val column = attrs.getValue("r")?.let { ref ->
                            val letters = requireNotNull(cellPosition.matchEntire(ref)).groupValues[1]
                            letters.fold(0) { n, ch -> n * 26 + (ch - 'A') + 1 } - 1
                        } ?: fields.size
                        require(column >= fields.size)
                        cells += 1 + column - fields.size
                        checkLimit(column < MAX_COLUMNS && cells <= MAX_CELLS)
                        while (fields.size < column) fields += ""
                    }
                    "f" -> formula = true
                    "v", "t" -> capture = true
                }
            }, chars = { if (capture) { text.append(it); checkLimit(text.length <= MAX_CELL_LENGTH) } },
            end = { name ->
                when (name) {
                    "v", "t" -> capture = false
                    "c" -> {
                        val fields = requireNotNull(row)
                        fields += when {
                            formula || type == "e" -> INVALID_CELL
                            text.isEmpty() -> ""
                            type == "s" -> strings[text.toString().toInt()]
                            type == "n" -> {
                                numeric.set(rows.size * MAX_COLUMNS + fields.size)
                                text.toString()
                            }
                            type in setOf("inlineStr", "str", "d") -> text.toString()
                            else -> INVALID_CELL
                        }
                        inCell = false
                    }
                    "row" -> { rows += requireNotNull(row); row = null }
                }
            })
        }
        require(rows.isNotEmpty())
        return StatementTable(rows, bankKey("xlsx:$path"), names[index], date1904, numericCells = numeric)
    }
}

fun readWorkbook(bytes: ByteArray, work: StatementWork = StatementWork()): StatementWorkbook {
    val sheets = linkedMapOf<String, String>()
    val paths = mutableMapOf<String, String>()
    var strings = emptyList<String>()
    var date1904 = false
    val metadata = setOf("[Content_Types].xml", "xl/workbook.xml", "xl/_rels/workbook.xml.rels", "xl/sharedStrings.xml")
    scanWorkbook(bytes, work, { it in metadata }) { path, xml ->
        when (path) {
            "xl/sharedStrings.xml" -> strings = sharedStrings(xml, work)
            "[Content_Types].xml" -> require(!xml.contains("macroEnabled", true) && !xml.contains("vbaProject", true))
            "xl/workbook.xml" -> readStatementXml(xml, work, start = { tag, attrs ->
                if (tag == "workbookPr") date1904 = attrs.getValue("date1904") in setOf("1", "true")
                if (tag == "sheet") {
                    checkLimit(sheets.size < 64)
                    val id = (0 until attrs.length).single { attrs.getLocalName(it) == "id" }
                    val title = requireNotNull(attrs.getValue("name"))
                    require(title.length <= 128 && sheets.put(attrs.getValue(id), title) == null)
                }
            })
            else -> readStatementXml(xml, work, start = { tag, attrs ->
                if (tag == "Relationship") {
                    require(!"External".equals(attrs.getValue("TargetMode"), true))
                    val target = requireNotNull(attrs.getValue("Target"))
                    val relative = if (target.startsWith('/')) target.drop(1) else "xl/$target"
                    if (sheetPath.matches(relative))
                        require(paths.put(requireNotNull(attrs.getValue("Id")), relative) == null)
                }
            })
        }
    }
    require(sheets.isNotEmpty())
    val ordered = sheets.keys.map { requireNotNull(paths[it]) }
    require(ordered.distinct().size == ordered.size)
    return StatementWorkbook(bytes, sheets.values.toList(), ordered, strings, date1904)
}
