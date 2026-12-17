package com.mydocvault.utils

enum class FileType(val raw: String) {
    IMAGE("image"), PDF("pdf"), DOCX("docx"), VIDEO("video"), AUDIO("audio"),
    TEXT("text"), ARCHIVE("archive"), CODE("code"), SPREADSHEET("spreadsheet"),
    PRESENTATION("presentation"), OFFICE("office"), EBOOK("ebook"), FONT("font"),
    DATABASE("database"), CONTACT("contact"), CALENDAR("calendar"), OTHER("other");

    companion object {
        fun fromRaw(raw: String): FileType =
            entries.firstOrNull { it.raw == raw.lowercase() } ?: OTHER

        fun fromFileName(name: String): FileType {
            val lower = name.substringAfterLast('/', name).lowercase()
            val extension = lower.substringAfterLast('.', "")
            if (supportsArchivePreview(extension)) return ARCHIVE
            if (lower in setOf("makefile", "dockerfile", "gemfile", "procfile", "gradle.properties", "gitignore", "editorconfig", "license", "readme")) return CODE
            return when (extension) {
                "jpg", "jpeg", "png", "webp", "gif", "bmp", "tif", "tiff",
                "heic", "heif", "avif", "ico", "jfif", "jpe", "apng", "svg", "wbmp", "dng" -> IMAGE
                "pdf" -> PDF
                "docx", "docm", "dotx", "dotm" -> DOCX
                "doc", "dot", "odt", "ott", "odg", "fodt", "rtf", "fodg", "otg", "odm", "sxw", "stw", "sxd", "std", "wps", "wpd", "pages", "vsd", "vsdx", "pub" -> OFFICE
                "mp4", "mkv", "avi", "mov", "webm", "3gp", "m4v", "mpeg", "mpg", "3gpp", "3g2", "m2ts", "mts", "m2t", "m2v", "flv", "ogv", "vob" -> VIDEO
                "mp3", "wav", "ogg", "flac", "m4a", "aac", "opus", "mid", "midi", "oga", "amr", "awb", "aif", "aiff", "mka", "weba", "ac3", "eac3", "ac4", "m4b", "adts", "mp2" -> AUDIO
                "txt", "md", "markdown", "log", "xml", "yaml", "yml", "toml", "ini",
                "conf", "properties", "mdown", "mkd", "rst", "tex", "cfg", "nfo", "asc", "srt", "vtt",
                "ass", "ssa", "lrc", "sub", "diff", "patch", "env", "bib", "adoc" -> TEXT
                "vcf", "vcard" -> CONTACT
                "ics", "ical", "icalendar", "vcs" -> CALENDAR
                "rar", "cbr", "zst", "dmg", "iso" -> ARCHIVE
                "kt", "kts", "java", "gradle", "py", "c", "h", "cpp", "hpp", "cs", "go",
                "rs", "rb", "swift", "ts", "tsx", "js", "jsx", "php", "sh", "sql", "html",
                "htm", "css", "scss", "json", "ipynb", "dart", "lua", "pl", "r", "scala",
                "clj", "ex", "exs", "erl", "hrl", "vue", "svelte", "graphql", "proto",
                "xhtml", "jsonl", "ndjson", "json5", "geojson", "gpx", "kml", "xsl", "xsd", "rss", "atom",
                "jsxinc", "mjs", "cjs", "less", "sass", "zsh", "bash", "fish", "ps1", "bat", "cmd",
                "cc", "hh", "cxx", "hxx", "m", "mm", "fs", "vb", "pas", "asm", "s", "groovy", "hs",
                "elm", "tf", "sol", "zig", "jl", "lock", "csproj", "sln", "cmake", "plsql" -> CODE
                "xls", "xlsx", "xlsm", "xlsb", "xlt", "xltx", "xltm", "ots", "fods", "csv", "tsv", "ods", "numbers", "sxc", "stc", "dif", "slk", "dbf" -> SPREADSHEET
                "ppt", "pptx", "pptm", "pps", "ppsx", "pot", "potx", "potm", "ppsm", "otp", "fodp", "odp", "key", "sxi", "sti" -> PRESENTATION
                "epub", "cbz", "mobi", "azw", "azw3", "fb2", "djvu" -> EBOOK
                "ttf", "otf", "ttc", "woff", "woff2" -> FONT
                "db", "sqlite", "sqlite3", "db3", "sl3", "s3db", "gpkg", "mdb", "accdb" -> DATABASE
                else -> OTHER
            }
        }
    }
}
