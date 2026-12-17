package com.mydocvault.utils

import kotlinx.coroutines.runBlocking
import org.apache.commons.compress.archivers.sevenz.SevenZArchiveEntry
import org.apache.commons.compress.archivers.sevenz.SevenZMethod
import org.apache.commons.compress.archivers.sevenz.SevenZOutputFile
import org.apache.commons.compress.archivers.tar.TarArchiveEntry
import org.apache.commons.compress.archivers.tar.TarArchiveOutputStream
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.util.zip.GZIPOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class ArchivePreviewTest {
    @get:Rule val temporary = TemporaryFolder()

    @Test fun zipFoldersSearchAndSelectedEntryUsePrivateGeneratedNames() = runBlocking {
        val archive = temporary.newFile("vault-copy")
        ZipOutputStream(archive.outputStream()).use { zip ->
            for (path in listOf("music/record.flac", "notes/May.md", "../unsafe.txt", "readme.md")) {
                zip.putNextEntry(ZipEntry(path))
                zip.write(path.toByteArray())
                zip.closeEntry()
            }
        }
        val index = readArchiveIndex(archive, "Trip.ZIP")
        assertTrue(index.incomplete)
        assertEquals(listOf("music", "notes", "readme.md"), index.children("", "").map { it.name })
        assertTrue(index.children("music", "May").isEmpty())
        val entry = index.children("", "MAY").single()
        val copy = previewArchiveMember(archive, "Trip.ZIP", entry, temporary.root)
        assertEquals("notes/May.md", copy.readText())
        assertEquals(temporary.root, copy.parentFile)
        assertNotEquals("May.md", copy.name)
        assertEquals("md", copy.extension)
    }

    @Test fun tarGzipAndAliasOpenTheSameEntry() = runBlocking {
        val archive = temporary.newFile()
        TarArchiveOutputStream(GZIPOutputStream(archive.outputStream())).use { tar ->
            tar.putArchiveEntry(TarArchiveEntry("./docs/week.csv").apply { size = 4L })
            tar.write("test".toByteArray())
            tar.closeArchiveEntry()
        }
        val entry = readArchiveIndex(archive, "My.tar.gz").entries.single()
        assertEquals("docs/week.csv", entry.path)
        assertEquals("test", previewArchiveMember(archive, "My.tgz", entry, temporary.root).readText())
    }

    @Test fun sevenZipUsesTheSelectedMember() = runBlocking {
        val archive = temporary.newFile()
        SevenZOutputFile(archive).use { out ->
            out.setContentCompression(SevenZMethod.COPY)
            for (entryName in listOf("one.txt", "two.txt")) {
                out.putArchiveEntry(SevenZArchiveEntry().apply { setName(entryName) })
                out.write(entryName.toByteArray())
                out.closeArchiveEntry()
            }
        }
        val selected = readArchiveIndex(archive, "Docs.7z").entries.last()
        assertEquals("two.txt", previewArchiveMember(archive, "Docs.7z", selected, temporary.root).readText())
    }

    @Test fun singleStreamStopsAtTheActualByteLimitAndDeletesPartialOutput() = runBlocking {
        val archive = temporary.newFile("example.md.gz")
        GZIPOutputStream(archive.outputStream()).use { out ->
            val buffer = ByteArray(64 * 1024)
            repeat((ARCHIVE_PREVIEW_BYTES / buffer.size).toInt() + 1) { out.write(buffer) }
        }
        val selected = readArchiveIndex(archive, archive.name).entries.single()
        assertEquals("example.md", selected.name)
        try {
            previewArchiveMember(archive, archive.name, selected, temporary.root)
            fail("The preview exceeded the byte limit")
        } catch (_: ArchiveLimitExceeded) {
            assertEquals(listOf(archive), temporary.root.listFiles().orEmpty().toList())
        }
    }
}
