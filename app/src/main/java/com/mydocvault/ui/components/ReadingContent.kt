package com.mydocvault.ui.components

import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.net.URI
import java.nio.ByteBuffer
import java.util.zip.ZipFile
import org.commonmark.parser.Parser as MarkdownParser
import org.commonmark.renderer.html.HtmlRenderer
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONException
import org.jsoup.Jsoup
import org.jsoup.nodes.Element
import org.jsoup.parser.Parser
import org.jsoup.safety.Safelist

internal const val BOOK_HOST = "book.invalid"
private const val CHAPTER_BYTES = 4 * 1024 * 1024
private const val SOURCE_BYTES = 2 * 1024 * 1024
private const val IMAGE_BYTES = 12 * 1024 * 1024

/** Limit actual reads as well as declared sizes, including for compressed data. */
internal fun InputStream.readLimited(limit: Int): ByteArray {
    val buffer = ByteArray(16 * 1024)
    val output = ByteArrayOutputStream()
    while (true) {
        val n = read(buffer)
        if (n == -1) break
        require(n <= limit - output.size())
        output.write(buffer, 0, n)
    }
    return output.toByteArray()
}

private fun ZipFile.contents(path: String, limit: Int): ByteArray {
    val entry = getEntry(path) ?: error("Missing book resource")
    require(!entry.isDirectory && entry.size in 0L..limit.toLong())
    return getInputStream(entry).use { it.readLimited(limit) }
}

internal data class BookChapter(val path: String, val label: String)

/** EPUB references use forward slashes, percent escapes and package-relative paths. */
internal fun bookMember(parent: String, href: String): String {
    val path = URI(null, null, "/$parent", null).resolve(href.replace(" ", "%20")).normalize()
    require(path.scheme == null && path.authority == null && path.path.startsWith("/"))
    val decoded = path.path.removePrefix("/")
    require(decoded.isNotBlank() && '\\' !in decoded && ".." !in decoded.split('/'))
    return decoded
}

internal fun chapters(file: File): List<BookChapter> = ZipFile(file).use { zip ->
    fun xml(path: String) = Jsoup.parse(zip.contents(path, CHAPTER_BYTES).inputStream(), null, "", Parser.xmlParser())
    val opf = xml("META-INF/container.xml").selectFirst("rootfile")?.attr("full-path") ?: error("Missing package")
    val manifest = xml(opf)
    val items = manifest.select("manifest > item").associateBy { it.attr("id") }
    val navigation = items.values.firstOrNull { it.attr("properties").split(' ').contains("nav") }
    val toc = manifest.selectFirst("spine")?.attr("toc")?.let { items[it] }
    val labels = mutableMapOf<String, String>()
    // A missing or malformed optional table of contents must not prevent reading the spine.
    val index = navigation ?: toc
    if (index != null) runCatching {
        val path = bookMember(opf, index.attr("href"))
        val document = xml(path)
        for (link in document.select("nav a[href], navPoint > content[src]")) {
            val ncx = link.hasAttr("src")
            val label = if (ncx) link.parent()?.selectFirst("navLabel")?.text() else link.text()
            if (label.isNullOrBlank()) continue
            val target = bookMember(path, link.attr(if (ncx) "src" else "href"))
            labels.putIfAbsent(target, label.take(160))
        }
    }
    manifest.select("spine > itemref").mapNotNull { reference ->
        val item = items[reference.attr("idref")] ?: return@mapNotNull null
        if (item.attr("media-type") !in setOf("application/xhtml+xml", "text/html")) return@mapNotNull null
        val path = bookMember(opf, item.attr("href"))
        BookChapter(path, labels[path].orEmpty())
    }.also { require(it.isNotEmpty()) }
}

internal fun bookImage(file: File, path: String): ByteArray =
    ZipFile(file).use { it.contents(path, IMAGE_BYTES) }

internal fun chapterHtml(file: File, page: String): String {
    val source = ZipFile(file).use { it.contents(page, CHAPTER_BYTES) }
    val body = Jsoup.parse(source.inputStream(), null, "").body()
    body.select("img[src]").forEach { img ->
        val target = runCatching { bookMember(page, img.attr("src")) }.getOrNull()
        if (target == null) img.remove()
        else img.attr("src", URI("https", BOOK_HOST, "/$target", null).toASCIIString())
    }
    return articleHtml(body, book = true)
}

internal fun articleHtml(body: Element, book: Boolean = false): String {
    val policy = Safelist.relaxed().removeAttributes("a", "href")
        .addTags("em", "strong", "section", "article", "aside", "figure", "figcaption", "hr", "mark", "details", "summary")
    if (book) policy.removeProtocols("img", "src", "http")
    else policy.removeTags("img")
    // Preserve whitespace inside verses, emphasis, preformatted code and notebook outputs.
    body.ownerDocument()?.outputSettings()?.prettyPrint(false)
    val clean = Jsoup.clean(body.html(), "", policy, org.jsoup.nodes.Document.OutputSettings().prettyPrint(false))
    val images = if (book) "https://$BOOK_HOST" else "'none'"
    return """<!doctype html><html><head><meta name="viewport" content="width=device-width,initial-scale=1">
        <meta http-equiv="Content-Security-Policy" content="default-src 'none'; img-src $images; style-src 'unsafe-inline'">
        <style>
          :root{color-scheme:light dark}body{max-width:39em;margin:auto;padding:1.1em 1.2em 3em;
          font:1.1em/1.65 serif;overflow-wrap:anywhere}
          h1,h2,h3,h4{line-height:1.25;text-wrap:balance}img{max-width:100%;height:auto}
          table{display:block;overflow:auto;border-collapse:collapse}th,td{border:1px solid #8793a277;padding:.4em .6em}
          pre{overflow:auto;padding:.8em;background:#8793a219;border-radius:.5em}
          pre,code{font-size:.94em}blockquote{margin:1em 0;padding-inline-start:1em;border-inline-start:3px solid #8793a288}
        </style></head><body dir="auto">$clean</body></html>"""
}

private fun markdown(source: String): String {
    val parsed = MarkdownParser.builder().build().parse(source)
    return HtmlRenderer.builder().escapeHtml(true).build().render(parsed)
}

private fun notebookText(value: Any?): String = when (value) {
    is String -> value
    is JSONArray -> buildString {
        for (i in 0 until value.length()) append(value.optString(i, ""))
    }
    else -> ""
}

// Read only saved cells and plain output. Never execute cells or render active MIME bundles.
private fun notebookArticle(source: String): String? {
    val cells = try {
        JSONObject(source).optJSONArray("cells") ?: return null
    } catch (_: JSONException) {
        return null
    }
    if (cells.length() !in 1..2_000) return null
    val body = org.jsoup.nodes.Document.createShell("").body()
    for (position in 0 until cells.length()) {
        val cell = cells.optJSONObject(position) ?: continue
        val input = notebookText(cell.opt("source"))
        if (cell.optString("cell_type") == "markdown") {
            body.appendElement("section").html(markdown(input))
        } else {
            body.appendElement("pre").appendElement("code").text(input)
        }
        val outputs = cell.optJSONArray("outputs") ?: continue
        for (i in 0 until outputs.length()) {
            val output = outputs.optJSONObject(i) ?: continue
            val data = output.opt("text") ?: output.optJSONObject("data")?.opt("text/plain") ?: output.opt("evalue")
            val text = notebookText(data)
            if (text.isNotBlank()) body.appendElement("blockquote").appendElement("pre").text(text)
        }
    }
    return if (body.hasText()) articleHtml(body) else null
}

internal data class ReadingContent(val source: String, val article: String? = null)

internal fun readDocument(file: File, extension: String): ReadingContent {
    val limit = if (extension == "fb2") CHAPTER_BYTES else SOURCE_BYTES
    require(file.length() <= limit)
    val bytes = file.inputStream().use { it.readLimited(limit) }
    val charset = when (bytes.take(2)) {
        listOf(0xff.toByte(), 0xfe.toByte()), listOf(0xfe.toByte(), 0xff.toByte()) -> Charsets.UTF_16
        else -> Charsets.UTF_8
    }
    val source = charset.newDecoder().decode(ByteBuffer.wrap(bytes)).toString().removePrefix("\uFEFF")
    require(source.none { it == '\u0000' })
    if (source.isBlank()) return ReadingContent("")
    val article = when (extension) {
        "md", "markdown", "mdown", "mkd" -> articleHtml(Jsoup.parseBodyFragment(markdown(source)).body())
        "ipynb" -> notebookArticle(source)
        "html", "htm", "xhtml" -> articleHtml(Jsoup.parse(source).body())
        "fb2" -> {
            val book = Jsoup.parse(source, "", Parser.xmlParser())
            val body = org.jsoup.nodes.Document.createShell("").body()
            book.select("FictionBook > body").forEach { section ->
                section.select("title, subtitle").forEach { it.tagName("h2") }
                section.select("emphasis").forEach { it.tagName("em") }
                section.select("v").forEach { it.tagName("p") }
                section.select("cite").forEach { it.tagName("blockquote") }
                body.appendChild(section.tagName("section"))
            }
            require(body.hasText())
            articleHtml(body)
        }
        else -> null
    }
    return ReadingContent(source, article)
}
