package com.mydocvault.utils

import java.io.File
import java.io.IOException

// Use signatures only when the provider gave us no useful extension, or for ambiguous .ts files.
internal fun detectFileExtension(file: File): String? = try {
    val bytes = ByteArray(512)
    val size = file.inputStream().buffered().use { it.read(bytes) }
    fun starts(vararg values: Int) = size >= values.size && values.indices.all {
        bytes[it].toInt() and 255 == values[it]
    }
    val header = String(bytes, 0, size.coerceAtLeast(0), Charsets.ISO_8859_1)
    when {
        header.startsWith("%PDF-") -> "pdf"
        starts(0x89, 0x50, 0x4e, 0x47, 13, 10, 26, 10) -> "png"
        starts(255, 216, 255) -> "jpg"
        header.startsWith("GIF87a") || header.startsWith("GIF89a") -> "gif"
        header.startsWith("RIFF") && header.startsWith("WEBP", 8) -> "webp"
        header.startsWith("RIFF") && header.startsWith("WAVE", 8) -> "wav"
        header.startsWith("SQLite format 3\u0000") -> "sqlite"
        header.startsWith("OggS") -> "ogg"
        header.startsWith("fLaC") -> "flac"
        header.startsWith("ID3") -> "mp3"
        header.startsWith("ftypavif", 4) -> "avif"
        header.startsWith("ftyphei", 4) -> "heic"
        header.startsWith("ftyp", 4) -> "mp4"
        starts(0x47) && size > 376 && bytes[188] == 0x47.toByte() && bytes[376] == 0x47.toByte() -> "m2ts"
        starts(0x1f, 0x8b) -> "gz"
        starts(0x37, 0x7A, 0xbc, 0xaf, 0x27, 0x1c) -> "7z"
        starts(80, 75, 3, 4) && header.contains("application/epub+zip") -> "epub"
        starts(80, 75, 3, 4) -> "zip"
        header.trimStart().startsWith("BEGIN:VCALENDAR", true) -> "ics"
        header.trimStart().startsWith("BEGIN:VCARD", true) -> "vcf"
        else -> null
    }
} catch (_: IOException) {
    null
} catch (_: SecurityException) {
    null
}
