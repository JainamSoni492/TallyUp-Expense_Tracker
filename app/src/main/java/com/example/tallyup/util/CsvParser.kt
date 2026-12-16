package com.example.tallyup.util

import java.io.Reader

/**
 * Small streaming CSV reader (RFC 4180 style): quoted fields, commas / delimiters / newlines inside
 * quotes, doubled quotes ("") as an escaped quote, CRLF or LF line ends, and a leading UTF-8 BOM.
 * The delimiter is detected from the header line (comma, semicolon, tab) unless given.
 *
 * Rows are returned with their 1-based line number in the file so errors can point at the source.
 */
object CsvParser {
    data class Row(val line: Int, val cells: List<String>)

    fun detectDelimiter(headerLine: String): Char {
        val candidates = charArrayOf(',', ';', '\t')
        var best = ','
        var bestCount = -1
        for (c in candidates) {
            var inQuotes = false
            var n = 0
            for (ch in headerLine) {
                if (ch == '"') inQuotes = !inQuotes else if (ch == c && !inQuotes) n++
            }
            if (n > bestCount) { best = c; bestCount = n }
        }
        return best
    }

    /** Reads the whole stream. Blank lines are skipped. Call from a background dispatcher. */
    fun parse(reader: Reader, delimiter: Char? = null): List<Row> {
        val text = reader.readText().removePrefix("\uFEFF")
        if (text.isEmpty()) return emptyList()
        val firstLine = text.lineSequence().firstOrNull().orEmpty()
        val delim = delimiter ?: detectDelimiter(firstLine)

        val rows = ArrayList<Row>()
        val cells = ArrayList<String>()
        val field = StringBuilder()
        var inQuotes = false
        var line = 1
        var rowStartLine = 1
        var i = 0
        var fieldWasQuoted = false

        fun endField() {
            cells.add(if (fieldWasQuoted) field.toString() else field.toString().trim())
            field.setLength(0)
            fieldWasQuoted = false
        }
        fun endRow() {
            endField()
            if (!(cells.size == 1 && cells[0].isEmpty())) rows.add(Row(rowStartLine, ArrayList(cells)))
            cells.clear()
        }

        while (i < text.length) {
            val ch = text[i]
            if (inQuotes) {
                when {
                    ch == '"' && i + 1 < text.length && text[i + 1] == '"' -> { field.append('"'); i++ }
                    ch == '"' -> inQuotes = false
                    else -> { if (ch == '\n') line++; field.append(ch) }
                }
            } else {
                when {
                    ch == '"' && field.isEmpty() -> { inQuotes = true; fieldWasQuoted = true }
                    ch == delim -> endField()
                    ch == '\r' -> { /* swallowed; the following \n ends the row */ if (i + 1 >= text.length || text[i + 1] != '\n') { endRow(); line++; rowStartLine = line } }
                    ch == '\n' -> { endRow(); line++; rowStartLine = line }
                    else -> field.append(ch)
                }
            }
            i++
        }
        if (field.isNotEmpty() || cells.isNotEmpty() || fieldWasQuoted) endRow()
        return rows
    }
}
