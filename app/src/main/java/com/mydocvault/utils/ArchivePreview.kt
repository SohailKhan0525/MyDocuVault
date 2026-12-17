package com.mydocvault.utils

import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import org.apache.commons.compress.archivers.ArchiveInputStream
import org.apache.commons.compress.archivers.ar.ArArchiveInputStream
import org.apache.commons.compress.archivers.cpio.CpioArchiveInputStream
import org.apache.commons.compress.archivers.sevenz.SevenZFile
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream
import org.apache.commons.compress.compressors.bzip2.BZip2CompressorInputStream
import org.tukaani.xz.LZMAInputStream
import org.tukaani.xz.XZInputStream
import java.io.File
import java.io.FilterInputStream
import java.io.IOException
import java.io.InputStream
import java.util.zip.GZIPInputStream
import java.util.zip.ZipFile
import kotlin.coroutines.CoroutineContext

private val zipExtensions = setOf(
    "zip", "zipx", "jar", "war", "ear", "aar", "apk", "apks", "aab", "xapk",
    "ipa", "kmz", "vsix", "whl", "nupkg", "xpi", "pkpass"
)
private val arExtensions = setOf("ar", "a", "deb", "udeb")
private val compressedExtensions = setOf("gz", "gzip", "bz2", "bzip2", "xz", "lzma")
private val tarAliases = setOf("tgz", "tbz", "tbz2", "txz", "tlz")
private val archiveExtensions = zipExtensions + arExtensions + compressedExtensions +
    tarAliases + setOf("7z", "cb7", "tar", "cpio")

internal fun supportsArchivePreview(extension: String) = extension.lowercase() in archiveExtensions

internal const val ARCHIVE_PREVIEW_BYTES = 16L * 1024 * 1024
private const val SCAN_BYTES = 64L * 1024 * 1024
private const val DECODER_MEMORY_KIB = 32 * 1024
private const val MAX_MEMBERS = 2_000

internal data class ArchiveMember(val path: String, val size: Long, val directory: Boolean, val index: Int) {
    val name get() = path.substringAfterLast('/')
}

internal data class ArchiveIndex(val entries: List<ArchiveMember>, val incomplete: Boolean) {
    fun children(folder: String, query: String): List<ArchiveMember> {
        val prefix = if (folder.isEmpty()) "" else "$folder/"
        val matches = entries.filter { it.path.startsWith(prefix) }
        if (query.isNotBlank()) return matches.filter { it.name.contains(query.trim(), ignoreCase = true) }
        // ZIP files often contain nested files without explicit directory entries.
        val directories = linkedMapOf<String, ArchiveMember>()
        val files = mutableListOf<ArchiveMember>()
        for (entry in matches) {
            val relative = entry.path.removePrefix(prefix)
            if (entry.directory || '/' in relative) {
                val path = prefix + relative.substringBefore('/')
                directories[path] = ArchiveMember(path, 0, true, -1)
            } else {
                files.add(entry)
            }
        }
        return directories.values.sortedBy { it.name.lowercase() } + files.sortedBy { it.name.lowercase() }
    }
}

internal class ArchiveLimitExceeded : IOException()

// Count both reads and skips: a streaming format may inflate an entire member just to reach the next one.
private class ScanStream(input: InputStream, private val context: CoroutineContext) : FilterInputStream(input) {
    private var remaining = SCAN_BYTES

    private fun allowance(requested: Long): Long {
        context.ensureActive()
        if (remaining == 0L && requested > 0) throw ArchiveLimitExceeded()
        return minOf(requested, remaining)
    }

    override fun read(): Int {
        allowance(1)
        return super.read().also { if (it >= 0) remaining-- }
    }

    override fun read(bytes: ByteArray, offset: Int, length: Int): Int =
        super.read(bytes, offset, allowance(length.toLong()).toInt()).also { if (it > 0) remaining -= it }

    override fun skip(count: Long): Long =
        super.skip(allowance(count)).also { remaining -= it }
}

internal suspend fun readArchiveIndex(file: File, name: String): ArchiveIndex {
    val entries = mutableListOf<ArchiveMember>()
    var incomplete = false
    try {
        visitArchive(file, name) { member, _ ->
            if (member.path.isBlank()) incomplete = true else entries.add(member)
            true
        }
    } catch (_: ArchiveLimitExceeded) {
        if (entries.isEmpty()) throw ArchiveLimitExceeded()
        incomplete = true
    }
    return ArchiveIndex(entries, incomplete)
}

// Only generated private files receive bytes. Archive paths are never used as filesystem destinations.
internal suspend fun previewArchiveMember(file: File, name: String, target: ArchiveMember, cache: File): File {
    require(!target.directory && target.path.isNotBlank())
    if (target.size > ARCHIVE_PREVIEW_BYTES) throw ArchiveLimitExceeded()
    val extension = target.name.substringAfterLast('.', "").takeIf {
        it.length in 1..12 && it.all(Char::isLetterOrDigit)
    } ?: "bin"
    val context = currentCoroutineContext()
    val output = File.createTempFile("archive-", ".$extension", cache)
    var complete = false
    try {
        visitArchive(file, name) { member, open ->
            if (member != target) return@visitArchive true
            open().use { input ->
                output.outputStream().use { sink ->
                    val bytes = ByteArray(32 * 1024)
                    var written = 0L
                    while (true) {
                        context.ensureActive()
                        val count = input.read(bytes)
                        if (count < 0) break
                        written += count
                        if (written > ARCHIVE_PREVIEW_BYTES) throw ArchiveLimitExceeded()
                        sink.write(bytes, 0, count)
                    }
                    if (target.size >= 0 && written != target.size) throw IOException("Incomplete entry")
                }
            }
            false
        }.also { found -> if (!found) throw IOException("Entry unavailable") }
        complete = true
        return output
    } finally {
        if (!complete) output.delete()
    }
}

// A visitor returns false once it has the selected entry. Only then do we open its data stream.
private suspend fun visitArchive(
    file: File,
    name: String,
    visit: (ArchiveMember, () -> InputStream) -> Boolean
): Boolean {
    val context = currentCoroutineContext()
    val ext = name.substringAfterLast('.', "").lowercase()
    require(supportsArchivePreview(ext))
    var index = 0
    fun member(raw: String?, size: Long, directory: Boolean): ArchiveMember {
        context.ensureActive()
        if (index >= MAX_MEMBERS) throw ArchiveLimitExceeded()
        val path = raw.orEmpty().takeIf { it.length <= 512 && it.none(Char::isISOControl) }
            ?.replace('\\', '/')?.split('/')?.filter { it.isNotBlank() && it != "." }
            ?.takeUnless { ".." in it }?.joinToString("/").orEmpty()
        return ArchiveMember(path, size, directory, index++)
    }
    when (ext) {
        in zipExtensions -> ZipFile(file).use { zip ->
            for (entry in zip.entries()) {
                if (!visit(member(entry.name, entry.size, entry.isDirectory)) { zip.getInputStream(entry) }) return true
            }
        }
        "7z", "cb7" -> SevenZFile.builder().setFile(file).setMaxMemoryLimitKb(DECODER_MEMORY_KIB).get().use { archive ->
            var priorBytes = 0L
            for (entry in archive.entries) {
                val item = member(entry.name, entry.size, entry.isDirectory)
                if (!visit(item) {
                        // Solid 7z can require decoding all previous entries to get to this one.
                        if (priorBytes > SCAN_BYTES) throw ArchiveLimitExceeded()
                        archive.getInputStream(entry)
                    }) return true
                priorBytes += entry.size.coerceIn(0L, SCAN_BYTES + 1)
            }
        }
        else -> file.inputStream().buffered().use { raw ->
            val decoded = when (ext) {
                "gz", "gzip", "tgz" -> GZIPInputStream(raw)
                "bz2", "bzip2", "tbz", "tbz2" -> BZip2CompressorInputStream(raw, true)
                "xz", "txz" -> XZInputStream(raw, DECODER_MEMORY_KIB)
                "lzma", "tlz" -> LZMAInputStream(raw, DECODER_MEMORY_KIB)
                else -> raw
            }
            ScanStream(decoded, context).use { input ->
                val innerName = name.substringBeforeLast('.')
                if (ext in compressedExtensions && !innerName.endsWith(".tar", ignoreCase = true)) {
                    return !visit(member(innerName, -1, false)) { input }
                }
                val archive: ArchiveInputStream<*> = when (ext) {
                    in arExtensions -> ArArchiveInputStream(input)
                    "cpio" -> CpioArchiveInputStream(input)
                    else -> TarArchiveInputStream(input)
                }
                archive.use {
                    while (true) {
                        val entry = archive.nextEntry ?: break
                        if (!visit(member(entry.name, entry.size, entry.isDirectory)) { archive }) return true
                    }
                }
            }
        }
    }
    return false
}
