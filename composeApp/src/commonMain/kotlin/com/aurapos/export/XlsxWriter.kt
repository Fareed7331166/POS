package com.aurapos.export

const val XLSX_MIME = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"

sealed interface XCell {
    data class Text(val value: String) : XCell
    data class Num(val value: Double, val style: Int = 0) : XCell
}

fun txt(value: Any?): XCell = XCell.Text(value?.toString() ?: "")
fun num(value: Number): XCell = XCell.Num(value.toDouble())
/** Money in minor units (paisa) -> shown as 1,234.50 in Excel. */
fun money(minor: Long): XCell = XCell.Num(minor / 100.0, style = 2)

/**
 * Builds a real .xlsx workbook (Office Open XML) with a bold, frozen header row per sheet.
 * Uses inline strings, so no shared-strings table is needed.
 */
class XlsxWriter {
    private class Sheet(val name: String, val headers: List<String>, val rows: List<List<XCell>>, val widths: List<Int>)

    private val sheets = mutableListOf<Sheet>()

    fun sheet(name: String, headers: List<String>, rows: List<List<XCell>>, widths: List<Int> = emptyList()): XlsxWriter {
        val clean = name.filterNot { it in "[]:*?/\\" }.take(31).ifBlank { "Sheet${sheets.size + 1}" }
        sheets += Sheet(clean, headers, rows, widths)
        return this
    }

    fun build(): ByteArray {
        require(sheets.isNotEmpty()) { "Add at least one sheet" }
        val zip = ZipWriter()
        zip.add("[Content_Types].xml", contentTypes())
        zip.add("_rels/.rels", ROOT_RELS)
        zip.add("xl/workbook.xml", workbook())
        zip.add("xl/_rels/workbook.xml.rels", workbookRels())
        zip.add("xl/styles.xml", STYLES)
        sheets.forEachIndexed { i, s -> zip.add("xl/worksheets/sheet${i + 1}.xml", sheetXml(s)) }
        return zip.finish()
    }

    private fun contentTypes() = buildString {
        append(XML_HEAD)
        append("""<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">""")
        append("""<Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>""")
        append("""<Default Extension="xml" ContentType="application/xml"/>""")
        append("""<Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/>""")
        append("""<Override PartName="/xl/styles.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.styles+xml"/>""")
        sheets.indices.forEach {
            append("""<Override PartName="/xl/worksheets/sheet${it + 1}.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>""")
        }
        append("</Types>")
    }

    private fun workbook() = buildString {
        append(XML_HEAD)
        append("""<workbook xmlns="$MAIN_NS" xmlns:r="$REL_NS"><sheets>""")
        sheets.forEachIndexed { i, s -> append("""<sheet name="${esc(s.name)}" sheetId="${i + 1}" r:id="rId${i + 1}"/>""") }
        append("</sheets></workbook>")
    }

    private fun workbookRels() = buildString {
        append(XML_HEAD)
        append("""<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">""")
        sheets.indices.forEach {
            append("""<Relationship Id="rId${it + 1}" Type="$REL_NS/worksheet" Target="worksheets/sheet${it + 1}.xml"/>""")
        }
        append("""<Relationship Id="rId${sheets.size + 1}" Type="$REL_NS/styles" Target="styles.xml"/>""")
        append("</Relationships>")
    }

    private fun sheetXml(s: Sheet) = buildString {
        append(XML_HEAD)
        append("""<worksheet xmlns="$MAIN_NS" xmlns:r="$REL_NS">""")
        append("""<sheetViews><sheetView workbookViewId="0"><pane ySplit="1" topLeftCell="A2" activePane="bottomLeft" state="frozen"/></sheetView></sheetViews>""")
        val colCount = maxOf(s.headers.size, s.rows.maxOfOrNull { it.size } ?: 0)
        if (colCount > 0) {
            append("<cols>")
            for (c in 0 until colCount) {
                val w = s.widths.getOrNull(c) ?: autoWidth(s, c)
                append("""<col min="${c + 1}" max="${c + 1}" width="$w" customWidth="1"/>""")
            }
            append("</cols>")
        }
        append("<sheetData>")
        appendRow(1, s.headers.map { XCell.Text(it) }, header = true)
        s.rows.forEachIndexed { i, row -> appendRow(i + 2, row, header = false) }
        append("</sheetData></worksheet>")
    }

    private fun StringBuilder.appendRow(r: Int, cells: List<XCell>, header: Boolean) {
        append("""<row r="$r">""")
        cells.forEachIndexed { c, cell ->
            val ref = colName(c) + r
            when (cell) {
                is XCell.Text -> {
                    val style = if (header) """ s="1"""" else ""
                    append("""<c r="$ref" t="inlineStr"$style><is><t xml:space="preserve">${esc(cell.value)}</t></is></c>""")
                }
                is XCell.Num -> {
                    val v = cell.value
                    if (v.isNaN() || v.isInfinite()) append("""<c r="$ref"/>""")
                    else append("""<c r="$ref" s="${cell.style}"><v>$v</v></c>""")
                }
            }
        }
        append("</row>")
    }

    private fun autoWidth(s: Sheet, c: Int): Int {
        val longest = (listOf(s.headers.getOrNull(c)?.length ?: 0) + s.rows.take(200).map { row ->
            when (val cell = row.getOrNull(c)) {
                is XCell.Text -> cell.value.length
                is XCell.Num -> 12
                null -> 0
            }
        }).max()
        return (longest + 2).coerceIn(8, 60)
    }

    companion object {
        private const val XML_HEAD = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>"""
        private const val MAIN_NS = "http://schemas.openxmlformats.org/spreadsheetml/2006/main"
        private const val REL_NS = "http://schemas.openxmlformats.org/officeDocument/2006/relationships"

        private val ROOT_RELS = XML_HEAD +
            """<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">""" +
            """<Relationship Id="rId1" Type="$REL_NS/officeDocument" Target="xl/workbook.xml"/></Relationships>"""

        // Style 0 = default, 1 = bold header, 2 = #,##0.00 number
        private val STYLES = XML_HEAD + """<styleSheet xmlns="$MAIN_NS">""" +
            """<fonts count="2"><font><sz val="11"/><name val="Calibri"/></font><font><b/><sz val="11"/><name val="Calibri"/></font></fonts>""" +
            """<fills count="2"><fill><patternFill patternType="none"/></fill><fill><patternFill patternType="gray125"/></fill></fills>""" +
            """<borders count="1"><border><left/><right/><top/><bottom/><diagonal/></border></borders>""" +
            """<cellStyleXfs count="1"><xf numFmtId="0" fontId="0" fillId="0" borderId="0"/></cellStyleXfs>""" +
            """<cellXfs count="3">""" +
            """<xf numFmtId="0" fontId="0" fillId="0" borderId="0" xfId="0"/>""" +
            """<xf numFmtId="0" fontId="1" fillId="0" borderId="0" xfId="0" applyFont="1"/>""" +
            """<xf numFmtId="4" fontId="0" fillId="0" borderId="0" xfId="0" applyNumberFormat="1"/>""" +
            """</cellXfs><cellStyles count="1"><cellStyle name="Normal" xfId="0" builtinId="0"/></cellStyles></styleSheet>"""

        fun colName(index: Int): String {
            var n = index + 1
            val sb = StringBuilder()
            while (n > 0) {
                val r = (n - 1) % 26
                sb.append('A' + r)
                n = (n - 1) / 26
            }
            return sb.reverse().toString()
        }

        private fun esc(s: String): String = buildString(s.length) {
            for (ch in s) when {
                ch == '&' -> append("&amp;")
                ch == '<' -> append("&lt;")
                ch == '>' -> append("&gt;")
                ch == '"' -> append("&quot;")
                ch == '\t' || ch == '\n' || ch == '\r' -> append(ch)
                ch.code < 0x20 -> Unit // invalid in XML 1.0
                else -> append(ch)
            }
        }
    }
}
