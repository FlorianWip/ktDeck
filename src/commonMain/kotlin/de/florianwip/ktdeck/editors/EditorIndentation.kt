package de.florianwip.ktdeck.editors

internal object EditorIndentation {
    data class Newline(val text: String, val caret: Int, val skip: Int)

    private val tagStart = Regex("<(/?)([a-zA-Z][\\w:-]*)(?=[\\t-\\r />])")
    private val yamlMapping = Regex("^[^:]+:(?:[\\t-\\r ]|$)")
    private val yamlBlock = Regex("(?:^|:[\\t-\\r ]*)[|>][+-]?[1-9]?[+-]?$")
    private val voidTags = setOf(
        "area", "base", "br", "col", "embed", "hr", "img",
        "input", "link", "meta", "param", "source", "track", "wbr",
    )

    fun indentUnit(text: String): String {
        var width = 8
        var found = false
        for (line in text.lineSequence().take(250)) {
            val depth = horizontalSpace(line)
            if (depth > 0 && !line.isBlank()) {
                if (line[0] == '\t') return "\t"
                if (depth <= 8) {
                    width = minOf(width, depth)
                    found = true
                }
            }
        }
        return " ".repeat(if (found) width else 2)
    }

    fun newline(name: String, unit: String, before: String, after: String): Newline {
        val depth = horizontalSpace(before)
        val trailingSpace = horizontalSpace(after)
        var base = before.substring(0, depth)
        var code = before.substring(depth)
        val tail = after.substring(trailingSpace)
        var levels = 0
        var close: String? = null

        when (name.substringAfterLast('.', "").lowercase()) {
            "yaml", "yml" -> {
                code = yamlCode(code)
                if (code.startsWith("- ")) {
                    code = code.drop(2).trimStart()
                    if (yamlMapping.containsMatchIn(code)) base += "  "
                }
                if (code == "-" || code.endsWith(':') || code.endsWith('[') || code.endsWith('{') ||
                    yamlBlock.containsMatchIn(code)
                ) {
                    levels = 1
                }
            }
            "html", "htm", "xml" -> {
                val html = !name.endsWith(".xml", ignoreCase = true)
                val nesting = openTags(code, html)
                levels = nesting.size
                if (levels > 0) {
                    val closing = readTag(tail, 0)
                    if (closing != null && closing.closing && tagName(closing, html) == nesting.last()) {
                        close = base + unit.repeat(levels - 1)
                    }
                }
            }
            "json", "jsonc" -> {
                when (code.trimEnd().lastOrNull()) {
                    '{' -> {
                        levels = 1
                        if (tail.startsWith('}')) close = base
                    }
                    '[' -> {
                        levels = 1
                        if (tail.startsWith(']')) close = base
                    }
                    else -> Unit
                }
            }
        }

        val inserted = "\n" + base + unit.repeat(levels)
        return if (close == null) {
            Newline(inserted, inserted.length, 0)
        } else {
            Newline("$inserted\n$close", inserted.length, trailingSpace)
        }
    }

    private fun yamlCode(line: String): String {
        var quote: Char? = null
        var index = 0
        while (index < line.length) {
            val char = line[index++]
            when {
                quote == null && char == '#' && (index == 1 || line[index - 2].isWhitespace()) ->
                    return line.substring(0, index - 1).trimEnd()
                quote == '"' && char == '\\' -> index++
                char == quote -> quote = null
                quote == null && (char == '\'' || char == '"') -> quote = char
            }
        }
        return line.trimEnd()
    }

    private fun openTags(code: String, html: Boolean): List<String> {
        val nesting = ArrayDeque<String>()
        var start = code.indexOf('<')
        while (start >= 0) {
            if (code.startsWith("<!--", start)) {
                val end = code.indexOf("-->", start + 4)
                if (end < 0) break
                start = code.indexOf('<', end + 3)
                continue
            }
            val tag = readTag(code, start)
            if (tag == null) {
                start = code.indexOf('<', start + 1)
                continue
            }
            val name = tagName(tag, html)
            if (tag.closing) {
                if (nesting.lastOrNull() == name) nesting.removeLast()
            } else if (!tag.selfClosing && (!html || name !in voidTags)) {
                nesting.addLast(name)
            }
            start = code.indexOf('<', tag.end + 1)
        }
        return nesting
    }

    private data class Tag(val name: String, val end: Int, val closing: Boolean, val selfClosing: Boolean)

    private fun tagName(tag: Tag, html: Boolean) = if (html) tag.name.lowercase() else tag.name

    private fun readTag(line: String, start: Int): Tag? {
        val prefix = tagStart.matchAt(line, start) ?: return null
        var index = prefix.range.last + 1
        while (index < line.length) {
            when (val char = line[index]) {
                '>' -> return Tag(prefix.groupValues[2], index, prefix.groupValues[1] == "/", line[index - 1] == '/')
                '<' -> return null
                '\'', '"' -> {
                    index = line.indexOf(char, index + 1)
                    if (index < 0) return null
                }
            }
            index++
        }
        return null
    }

    private fun horizontalSpace(text: String): Int {
        var end = 0
        while (end < text.length && (text[end] == ' ' || text[end] == '\t')) end++
        return end
    }
}
