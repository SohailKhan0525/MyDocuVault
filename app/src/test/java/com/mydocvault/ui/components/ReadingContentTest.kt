package com.mydocvault.ui.components

import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ReadingContentTest {
    @get:Rule val temporary = TemporaryFolder()

    private fun document(name: String, body: String): ReadingContent {
        val file = temporary.newFile(name)
        file.writeText(body)
        return readDocument(file, file.extension)
    }

    @Test fun articleIsInertAndSourceIsPreserved() {
        val source = """<h1 onclick="go()">Title</h1><script>go()</script>
            <img src="https://remote.example/track"><a href="file:///local">Read</a>"""
        val result = document("test.html", source)
        assertEquals(source, result.source)
        val html = requireNotNull(result.article)
        assertTrue(html.contains("<h1>Title</h1>"))
        assertFalse(html.contains("go()"))
        assertFalse(html.contains("remote.example"))
        assertFalse(html.contains("file:///local"))
    }

    @Test fun markdownAndFictionBookRetainFormatting() {
        val markdown = document("readme.md", "# Title\n\n**Strong**")
        assertTrue(markdown.article.orEmpty().contains("<strong>Strong</strong>"))
        val fiction = document("novel.fb2", """<FictionBook><body><section><title>Part 1</title>
            <p><emphasis>Word</emphasis></p></section></body><binary>hidden</binary></FictionBook>""")
        val html = requireNotNull(fiction.article)
        assertEquals(html, "Word", org.jsoup.Jsoup.parse(html).selectFirst("em")?.text())
        assertFalse(html.contains("hidden"))
    }

    @Test fun invalidAndExcessiveInputIsRejected() {
        assertThrows(IllegalArgumentException::class.java) { document("bad.log", "example\u0000example") }
        assertThrows(IllegalArgumentException::class.java) { ByteArray(101).inputStream().readLimited(100) }
        assertThrows(IllegalArgumentException::class.java) { bookMember("book.xhtml", "%2E%2E/data") }
        assertThrows(IllegalArgumentException::class.java) { bookMember("book.xhtml", "https://other.test/data") }
        assertEquals("Pictures/file name.png", bookMember("text/book.xhtml", "../Pictures/file%20name.png"))
    }

    @Test fun chapterListUsesSpineOrderAndNavigationLabels() {
        val file = temporary.newFile("test.epub")
        ZipOutputStream(file.outputStream()).use { zip ->
            fun entry(name: String, data: String) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(data.toByteArray())
                zip.closeEntry()
            }
            entry("META-INF/container.xml", """<container><rootfiles><rootfile full-path="book/package.opf"/></rootfiles></container>""")
            entry("book/package.opf", """<package><manifest>
               <item id="body" href="text.xhtml" media-type="application/xhtml+xml"/>
               <item id="nav" href="nav.xhtml" properties="nav" media-type="application/xhtml+xml"/>
               </manifest><spine><itemref idref="body"/></spine></package>""")
            entry("book/nav.xhtml", """<html><body><nav><a href="text.xhtml#first">First</a></nav></body></html>""")
            entry("book/text.xhtml", """<p>One</p><img src="../img/page.png"><img src="https://other.test/img.png">""")
        }
        val chapter = chapters(file).single()
        assertEquals(BookChapter("book/text.xhtml", "First"), chapter)
        val html = chapterHtml(file, chapter.path)
        assertTrue(html.contains("https://book.invalid/img/page.png"))
        assertFalse(html.contains("other.test"))
    }
}
