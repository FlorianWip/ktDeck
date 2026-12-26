package de.florianwip.ktdeck.files

import de.florianwip.ktdeck.components.Glyph

internal fun FilesView.Entry.glyph(): Glyph = when (kind) {
    FilesView.Kind.FOLDER -> Glyph.FOLDER
    FilesView.Kind.LINK -> Glyph.LINK
    FilesView.Kind.FILE -> fileTypeGlyph(name)
    FilesView.Kind.OTHER -> Glyph.FILE
}

private fun fileTypeGlyph(name: String): Glyph {
    val lower = name.lowercase()
    if (lower.startsWith(".env.")) return Glyph.SETTINGS
    return when (lower) {
        "dockerfile", "containerfile", "makefile", "jenkinsfile" -> Glyph.CODE
        ".gitignore", ".gitattributes", ".editorconfig", ".npmrc", ".bashrc", ".zshrc", ".env" -> Glyph.SETTINGS
        "readme", "license", "changelog" -> Glyph.NOTES
        else -> when (lower.substringAfterLast('.', "")) {
            "pdf" -> Glyph.PDF
            "doc", "docx", "odt", "rtf", "pages", "epub" -> Glyph.DOCUMENT
            "txt", "md", "markdown", "rst", "log", "adoc" -> Glyph.NOTES
            "png", "jpg", "jpeg", "gif", "webp", "svg", "avif", "bmp", "heic", "heif", "ico", "tif", "tiff" -> Glyph.IMAGE
            "mp3", "wav", "flac", "m4a", "aac", "ogg", "opus", "aiff", "mid", "midi" -> Glyph.AUDIO
            "mp4", "mov", "mkv", "avi", "webm", "m4v", "wmv", "mpeg", "mpg" -> Glyph.VIDEO
            "zip", "7z", "rar", "tar", "gz", "tgz", "bz2", "tbz2", "xz", "zst", "jar", "war" -> Glyph.ARCHIVE
            "xlsx", "xls", "ods", "numbers", "csv", "tsv" -> Glyph.TABLE
            "ppt", "pptx", "odp", "keynote", "key" -> Glyph.SLIDES
            "sql", "sqlite", "sqlite3", "db", "duckdb" -> Glyph.DATABASE
            "otf", "ttf", "woff", "woff2" -> Glyph.FONT
            "pem", "crt", "cer", "p12", "pfx", "pub" -> Glyph.LOCK
            "sh", "bash", "zsh", "fish", "bat", "cmd", "ps1", "exe", "msi", "appimage" -> Glyph.TERMINAL
            "json", "jsonc", "yaml", "yml", "toml", "ini", "cfg", "conf", "properties", "env", "plist" -> Glyph.SETTINGS
            "kt", "kts", "java", "py", "js", "ts", "jsx", "tsx", "vue", "svelte", "html", "htm", "xml",
            "xhtml", "css", "scss", "c", "h", "cpp", "hpp", "cs", "go", "rs", "rb", "php", "swift", "lua", "dart",
            "gradle", "groovy" -> Glyph.CODE
            else -> Glyph.FILE
        }
    }
}
