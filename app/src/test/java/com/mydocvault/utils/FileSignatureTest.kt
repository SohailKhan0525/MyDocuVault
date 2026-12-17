package com.mydocvault.utils

import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class FileSignatureTest {
    @get:Rule val directory = TemporaryFolder()

    @Test fun readsHeadersAndLeavesUnknownBytesAlone() {
        val file = directory.newFile("download")
        file.writeText("%PDF-1.7\n")
        assertEquals("pdf", detectFileExtension(file))
        file.writeText("BEGIN:VCALENDAR\r\n")
        assertEquals("ics", detectFileExtension(file))
        file.writeText("SQLite format 3\u0000")
        assertEquals("sqlite", detectFileExtension(file))
        file.writeBytes(byteArrayOf(1, 2, 3))
        assertNull(detectFileExtension(file))
    }

    @Test fun classifiesMixedCaseNamesAndCompoundExtensions() {
        assertEquals(FileType.ARCHIVE, FileType.fromFileName("bundle.TAR.XZ"))
        assertEquals(FileType.SPREADSHEET, FileType.fromFileName("docs/Report.CsV"))
        assertEquals(FileType.CONTACT, FileType.fromFileName("Person.VCF"))
        assertEquals(FileType.CALENDAR, FileType.fromFileName("Invitation.ICS"))
        assertEquals(FileType.EBOOK, FileType.fromFileName("Chapter.CBZ"))
        assertEquals(FileType.CODE, FileType.fromFileName("Makefile"))
        assertEquals(FileType.OTHER, FileType.fromFileName("unknown.unknown"))
    }
}
