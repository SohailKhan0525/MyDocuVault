package com.mydocvault.ui.components

import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class StructuredPreviewTest {
    private fun read(source: String, extension: String, charset: java.nio.charset.Charset = Charsets.UTF_8): StructuredPreview {
        val file = File.createTempFile("vault-preview", ".$extension")
        return try {
            file.writeText(source, charset)
            runBlocking { readStructuredPreview(file, extension) }
        } finally {
            file.delete()
        }
    }

    @Test fun quotedRecordsPreserveNewlinesEscapedQuotesAndEmptyCells() {
        val table = read("\uFEFFa,b,c\r\n\"one,two\",\"x\"\"y\nz\",\r\n", "csv") as StructuredPreview.Table
        assertEquals(listOf(listOf("a", "b", "c"), listOf("one,two", "x\"y\nz", "")), table.rows)
        assertFalse(table.partial)
    }

    @Test fun spreadsheetExportsAndUtf16TabsAreRecognized() {
        val tabs = read("α\tβ\nγ\tδ", "tsv", Charsets.UTF_16) as StructuredPreview.Table
        assertEquals(listOf("γ", "δ"), tabs.rows.last())
        val export = read("sep=;\r\n1,75;=1+1", "csv") as StructuredPreview.Table
        assertEquals(listOf("1,75", "=1+1"), export.rows.single())
    }

    @Test fun rowAndCellLimitsAreVisible() {
        val table = read("x".repeat(5000) + "\n1\n".repeat(2200), "csv") as StructuredPreview.Table
        assertTrue(table.partial)
        assertEquals(2000, table.rows.size)
        assertEquals(4096, table.rows.first().single().length)
    }

    @Test fun contactGroupsAndMultipleNumbersSurviveUnfolding() {
        val records = read(
            "BEGIN:VCARD\r\nFN:Jo\\, A\r\n nn\r\nitem1.TEL;TYPE=home:tel:123\r\nTEL:456\r\nEND:VCARD",
            "vcf"
        ) as StructuredPreview.Directory
        assertEquals("Jo, Ann", records.records.single().title)
        assertEquals(listOf("Phone" to "123", "Phone" to "456"), records.records.single().fields)
    }

    @Test fun calendarIgnoresNestedAlarmsAndShowsTheLastIncludedDay() {
        val calendar = read(
            """BEGIN:VCALENDAR
               BEGIN:VEVENT
               SUMMARY:Meetup
               DTSTART;VALUE=DATE:20260501
               DTEND;VALUE=DATE:20260502
               BEGIN:VALARM
               DESCRIPTION:Alarm description
               END:VALARM
               END:VEVENT
               END:VCALENDAR""".replace("\n               ", "\n"),
            "ics"
        ) as StructuredPreview.Directory
        val fields = calendar.records.single().fields
        assertEquals(2, fields.size)
        assertEquals(fields.first().second, fields.last().second)
    }
}
