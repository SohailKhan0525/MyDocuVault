package com.mydocvault.ui.components

import java.io.File
import java.time.DateTimeException
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

internal sealed interface StructuredPreview {
    val partial: Boolean

    data class Table(val rows: List<List<String>>, override val partial: Boolean) : StructuredPreview
    data class Directory(
        val records: List<Record>,
        val contacts: Boolean,
        override val partial: Boolean
    ) : StructuredPreview
}

internal data class Record(val title: String, val fields: List<Pair<String, String>>)

private const val MAX_CHARS = 2 * 1024 * 1024
private const val MAX_VALUE = 4096
private const val MAX_COLUMNS = 32
private const val MAX_ROWS = 2000
private const val MAX_RECORDS = 500

internal suspend fun readStructuredPreview(file: File, extension: String): StructuredPreview {
    val input = file.inputStream().buffered()
    val source = input.use {
        input.mark(2)
        val prefix = input.read() * 256 + input.read()
        input.reset()
        val charset = when (prefix) {
            0xfeff, 0xfffe -> Charsets.UTF_16
            else -> Charsets.UTF_8
        }
        val reader = input.reader(charset)
        val text = StringBuilder()
        val buffer = CharArray(8192)
        while (text.length <= MAX_CHARS) {
            currentCoroutineContext().ensureActive()
            val count = reader.read(buffer)
            if (count < 0) break
            text.append(buffer, 0, count)
        }
        text.toString().removePrefix("\uFEFF")
    }
    val partial = source.length > MAX_CHARS
    val text = source.take(MAX_CHARS)
    require(text.isNotBlank() && '\u0000' !in text)
    return when (extension.lowercase()) {
        "csv", "tsv" -> parseTable(text, extension.equals("tsv", true), partial)
        "vcf", "vcard" -> parseDirectory(text, contacts = true, partial)
        else -> parseDirectory(text, contacts = false, partial)
    }
}

private fun detectSeparator(text: String): Char {
    var quoted = false
    var commas = 0
    var semicolons = 0
    for (char in text.take(8192)) {
        when {
            char == '"' -> quoted = !quoted
            quoted -> continue
            char == '\n' || char == '\r' -> break
            char == ',' -> commas++
            char == ';' -> semicolons++
        }
    }
    return if (semicolons > commas) ';' else ','
}

// A line break within a quoted cell is part of the cell. Keep formulas as inert strings.
private suspend fun parseTable(text: String, tsv: Boolean, truncated: Boolean): StructuredPreview.Table {
    val hint = text.take(6).takeIf {
        !tsv && it.startsWith("sep=", ignoreCase = true) && it.length == 6 && it[5] in "\r\n"
    }
    val separator = if (tsv) '\t' else hint?.get(4) ?: detectSeparator(text)
    val rows = mutableListOf<List<String>>()
    var row = mutableListOf<String>()
    val cell = StringBuilder()
    var partial = truncated
    var quoted = false
    var pos = if (hint == null) 0 else if (text.startsWith("\r\n", 5)) 7 else 6
    var rowStart = pos
    fun addCell() {
        if (row.size < MAX_COLUMNS) row.add(cell.toString()) else partial = true
        cell.clear()
    }
    while (pos < text.length) {
        if (pos % 2048 == 0) currentCoroutineContext().ensureActive()
        if (rows.size == MAX_ROWS) {
            partial = true
            break
        }
        val char = text[pos++]
        when {
            char == '"' && quoted && text.getOrNull(pos) == '"' -> {
                if (cell.length < MAX_VALUE) cell.append('"') else partial = true
                pos++
            }
            char == '"' && (quoted || cell.isEmpty()) -> quoted = !quoted
            !quoted && char == separator -> addCell()
            !quoted && char in "\r\n" -> {
                addCell()
                rows.add(row)
                row = mutableListOf()
                if (char == '\r' && text.getOrNull(pos) == '\n') pos++
                rowStart = pos
            }
            cell.length < MAX_VALUE -> cell.append(char)
            else -> partial = true
        }
    }
    if (pos > rowStart && !truncated) {
        require(!quoted)
        addCell()
        rows.add(row)
    }
    require(rows.isNotEmpty())
    return StructuredPreview.Table(rows, partial)
}

private fun unescape(value: String, structured: Boolean = false): String = buildString {
    var escaped = false
    for (c in value) {
        when {
            escaped -> {
                append(if (c == 'n' || c == 'N') '\n' else c)
                escaped = false
            }
            c == '\\' -> escaped = true
            structured && c == ';' -> if (isNotEmpty() && !endsWith(", ")) append(", ")
            else -> append(c)
        }
    }
}.removeSuffix(", ").trim()

private fun calendarDate(value: String, params: String, exclusive: Boolean): String {
    return try {
        if ('T' !in value) {
            val date = LocalDate.parse(value, DateTimeFormatter.BASIC_ISO_DATE)
            val shown = if (exclusive) date.minusDays(1) else date
            shown.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM))
        } else {
            val local = LocalDateTime.parse(value.removeSuffix("Z"), DateTimeFormatter.ofPattern("uuuuMMdd'T'HHmmss"))
            val zone = if (value.endsWith("Z")) "UTC" else params.split(';')
                .firstOrNull { it.startsWith("TZID=", ignoreCase = true) }?.substringAfter('=')?.trim('"')
            val time = local.format(DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT))
            listOfNotNull(time, zone).joinToString(" · ")
        }
    } catch (_: DateTimeException) {
        value
    }
}

private class RecordBuilder(val kind: String) {
    var title = ""
    var fallback = ""
    val fields = mutableListOf<Pair<String, String>>()

    fun add(property: String, params: String, raw: String) {
        val value = unescape(raw, structured = property in setOf("N", "ADR", "ORG"))
        if (value.isBlank()) return
        when (property) {
            "FN", "SUMMARY" -> title = value
            "N" -> fallback = value
            "TEL" -> fields.add("Phone" to value.removePrefix("tel:"))
            "EMAIL" -> fields.add("Email" to value.removePrefix("mailto:"))
            "ORG" -> fields.add("Organization" to value)
            "TITLE" -> fields.add("Role" to value)
            "ADR" -> fields.add("Address" to value)
            "BDAY" -> fields.add("Birthday" to value)
            "URL" -> fields.add("Website" to value)
            "NOTE", "DESCRIPTION" -> fields.add("Notes" to value)
            "LOCATION" -> fields.add("Location" to value)
            "ORGANIZER" -> fields.add("Organizer" to value.removePrefix("mailto:"))
            "STATUS" -> fields.add("Status" to value)
            "DTSTART" -> fields.add("Starts" to calendarDate(value, params, false))
            "DTEND" -> fields.add("Ends" to calendarDate(value, params, true))
            "DUE" -> fields.add("Due" to calendarDate(value, params, false))
            "RRULE" -> fields.add("Recurrence" to value)
        }
    }

    fun build(): Record? {
        if (title.isBlank() && fallback.isBlank() && fields.isEmpty()) return null
        val name = title.ifBlank { fallback }.ifBlank {
            when (kind) {
                "VCARD" -> "Unnamed contact"
                "VTODO" -> "Untitled task"
                else -> "Untitled event"
            }
        }
        return Record(name, fields)
    }
}

private suspend fun parseDirectory(
    text: String, contacts: Boolean, truncated: Boolean
): StructuredPreview.Directory {
    val records = mutableListOf<Record>()
    val targets = if (contacts) setOf("VCARD") else setOf("VEVENT", "VTODO")
    var current: RecordBuilder? = null
    var nested = 0
    var partial = truncated
    val line = StringBuilder()
    fun consume() {
        val colon = line.indexOf(":")
        if (colon <= 0) return
        val params = line.substring(0, colon)
        val key = params.substringBefore(';').substringAfterLast('.').uppercase()
        val raw = line.substring(colon + 1)
        val record = current
        when {
            key == "BEGIN" && record == null && raw.uppercase() in targets -> {
                current = RecordBuilder(raw.uppercase())
                nested = 0
            }
            record == null -> return
            key == "BEGIN" -> nested++
            key == "END" && nested > 0 -> nested--
            key == "END" && raw.equals(record.kind, true) -> {
                record.build()?.let { records.add(it) }
                current = null
            }
            nested > 0 -> return
            record.fields.size >= 32 -> partial = true
            else -> record.add(key, params, raw)
        }
    }
    // Unfold continuations before decoding escaped separators. Never follow URLs or attachments.
    for (piece in text.lineSequence()) {
        currentCoroutineContext().ensureActive()
        val folded = piece.startsWith(' ') || piece.startsWith('\t')
        if (!folded) {
            consume()
            line.clear()
            if (records.size == MAX_RECORDS) {
                partial = true
                break
            }
        }
        val offset = if (folded) 1 else 0
        val end = minOf(piece.length, offset + MAX_VALUE - line.length)
        if (end < piece.length) partial = true
        line.append(piece, offset, end)
    }
    if (!truncated) consume()
    require(records.isNotEmpty())
    return StructuredPreview.Directory(records, contacts, partial || current != null)
}
