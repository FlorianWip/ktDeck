package de.florianwip.ktdeck.editors

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import java.util.regex.Pattern

internal class EditorSyntax(name: String, background: Color) : VisualTransformation {
    private val format = when (name.substringAfterLast('.', "").lowercase()) {
        "htm", "html", "xhtml", "xml", "svg" -> Format.MARKUP
        "json" -> Format.JSON
        "jsonc" -> Format.JSONC
        "yaml", "yml" -> Format.YAML
        "ini", "toml", "properties", "conf", "cfg", "env" -> Format.CONFIG
        else -> null
    }
    private val palette = Role.entries.map { role ->
        SpanStyle(color = if (background.luminance() < 0.4f) role.dark else role.light)
    }

    override fun filter(text: AnnotatedString): TransformedText {
        val activeFormat = format ?: return TransformedText(text, OffsetMapping.Identity)
        val output = AnnotatedString.Builder(text)
        var context = Context.TEXT
        var offset = 0

        for (line in text.text.splitToSequence('\n')) {
            val add: (Int, Int, Role) -> Unit = if (line.length <= MAX_HIGHLIGHTED_LINE_LENGTH) {
                { start, end, role ->
                    if (start < end) output.addStyle(palette[role.ordinal], offset + start, offset + end)
                }
            } else {
                { _, _, _ -> }
            }
            if (line.length <= MAX_HIGHLIGHTED_LINE_LENGTH ||
                activeFormat == Format.MARKUP || activeFormat == Format.JSONC
            ) {
                context = if (activeFormat == Format.MARKUP) markup(line, context, add)
                else config(activeFormat, line, context, add)
            }
            offset += line.length + 1
        }
        return TransformedText(output.toAnnotatedString(), OffsetMapping.Identity)
    }

    private fun config(
        format: Format,
        line: String,
        context: Context,
        add: (Int, Int, Role) -> Unit,
    ): Context {
        val pattern = when (format) {
            Format.JSON -> json
            Format.JSONC -> jsonc
            Format.YAML -> yaml
            Format.CONFIG -> config
            Format.MARKUP -> error("Markup uses its own scanner.")
        }
        var start = 0
        if (context == Context.JSON_COMMENT) {
            val close = line.indexOf("*/")
            start = if (close < 0) line.length else close + 2
            add(0, start, Role.COMMENT)
            if (close < 0) return Context.JSON_COMMENT
        }
        val matches = pattern.matcher(line).region(start, line.length)
        while (matches.find()) {
            val first = matches.start()
            val last = matches.end()
            when {
                matches.start("text") >= 0 -> {
                    var after = last
                    while (after < line.length && line[after].isWhitespace()) after++
                    val key = format != Format.CONFIG && line.getOrNull(after) == ':'
                    add(first, last, if (key) Role.NAME else Role.STRING)
                }
                format != Format.JSON && matches.start("comment") >= 0 -> {
                    add(first, last, Role.COMMENT)
                    if (format == Format.JSONC && line.startsWith("/*", first) &&
                        (last - first < 4 || !line.startsWith("*/", last - 2))
                    ) return Context.JSON_COMMENT
                }
                (format == Format.YAML || format == Format.CONFIG) && matches.start("key") >= 0 ->
                    add(matches.start("key"), matches.end("key"), Role.NAME)
                else -> add(first, last, Role.LITERAL)
            }
        }
        return Context.TEXT
    }

    private fun markup(line: String, context: Context, add: (Int, Int, Role) -> Unit): Context {
        var state = context
        var at = 0
        while (at < line.length) {
            var start = at
            when (state) {
                Context.MARKUP_COMMENT, Context.CDATA, Context.TAG_SINGLE_QUOTE, Context.TAG_DOUBLE_QUOTE -> {
                    val closing = when (state) {
                        Context.MARKUP_COMMENT -> "-->"
                        Context.CDATA -> "]]>"
                        Context.TAG_SINGLE_QUOTE -> "'"
                        else -> "\""
                    }
                    val end = line.indexOf(closing, at)
                    at = if (end < 0) line.length else end + closing.length
                    add(start, at, if (state == Context.MARKUP_COMMENT) Role.COMMENT else Role.STRING)
                    if (end >= 0) {
                        state = if (state == Context.MARKUP_COMMENT || state == Context.CDATA) Context.TEXT
                        else Context.TAG
                    }
                }
                Context.TAG -> {
                    val character = line[at++]
                    when {
                        character == '>' || character in "/?" && line.getOrNull(at) == '>' -> {
                            if (character != '>') at++
                            add(start, at, Role.NAME)
                            state = Context.TEXT
                        }
                        character == '"' || character == '\'' -> {
                            state = if (character == '"') Context.TAG_DOUBLE_QUOTE else Context.TAG_SINGLE_QUOTE
                            add(start, at, Role.STRING)
                        }
                        character.isLetter() || character == '_' -> {
                            at = endOfName(line, at)
                            add(start, at, Role.NAME)
                        }
                        character == '<' -> {
                            at = start
                            state = Context.TEXT
                        }
                    }
                }
                Context.TEXT, Context.JSON_COMMENT -> {
                    at = line.indexOf('<', at)
                    if (at < 0) return Context.TEXT
                    start = at++
                    when {
                        line.startsWith("<!--", start) -> {
                            state = Context.MARKUP_COMMENT
                            at = start + 4
                            add(start, at, Role.COMMENT)
                        }
                        line.startsWith("<![CDATA[", start) -> {
                            state = Context.CDATA
                            at = start + 9
                            add(start, at, Role.STRING)
                        }
                        else -> {
                            if (at < line.length && line[at] in "/!?") at++
                            if (at < line.length && (line[at].isLetter() || line[at] == '_')) {
                                at = endOfName(line, at + 1)
                                state = Context.TAG
                                add(start, at, Role.NAME)
                            }
                        }
                    }
                }
            }
        }
        return state
    }

    private fun endOfName(line: String, start: Int): Int {
        var end = start
        while (end < line.length && (line[end].isLetterOrDigit() || line[end] in "_-:.")) end++
        return end
    }

    private enum class Format { MARKUP, JSON, JSONC, YAML, CONFIG }

    private enum class Context { TEXT, TAG, TAG_DOUBLE_QUOTE, TAG_SINGLE_QUOTE, MARKUP_COMMENT, CDATA, JSON_COMMENT }

    private enum class Role(val light: Color, val dark: Color) {
        NAME(Color(0xFF335D97), Color(0xFF9ABCF1)),
        STRING(Color(0xFF3D6A53), Color(0xFF9BC7AA)),
        LITERAL(Color(0xFF765186), Color(0xFFC9AEDB)),
        COMMENT(Color(0xFF626E81), Color(0xFF9FAEC5)),
    }

    private companion object {
        const val MAX_HIGHLIGHTED_LINE_LENGTH = 16_384
        const val DOUBLE_QUOTED = "\"(?:\\\\.|[^\"\\\\])*+(?:\"|$)"
        const val SINGLE_QUOTED = "'(?:''|[^'])*+(?:'|$)"
        const val NUMBER = "-?(?:0|[1-9]\\d*)(?:\\.\\d+)?(?:[eE][+-]?\\d+)?"
        const val JSON = "(?<text>" + DOUBLE_QUOTED + ")|(?<![\\w.-])(?<value>" + NUMBER + "|true|false|null)(?![\\w.-])"
        val json = Pattern.compile(JSON)
        val jsonc = Pattern.compile(JSON + "|(?<comment>//.*|/\\*(?:[^*]|\\*(?!/))*+(?:\\*/|$))")
        val yaml = Pattern.compile(
            "(?<comment>(?<!\\S)#.*)|(?<text>" + DOUBLE_QUOTED + "|" + SINGLE_QUOTED + ")" +
                "|(?:^\\s*(?:-\\s+)?|(?<=[{,])\\s*)(?<key>[\\p{L}_][\\p{L}\\p{N}_. /-]*+)(?=:[\\s,}\\]]|:$)" +
                "|(?<![\\w.-])(?<value>" + NUMBER + "|true|false|null|yes|no|on|off|~)(?![\\w.-])",
            Pattern.CASE_INSENSITIVE,
        )
        val config = Pattern.compile(
            "(?<comment>(?<=^|\\s)[#;!].*)|(?<text>" + DOUBLE_QUOTED + "|" + SINGLE_QUOTED + ")" +
                "|(?<key>^\\s*\\[{1,2}[^\\]]+\\]{1,2}|^\\s*[\\w.-]+(?=\\s*[:=]))" +
                "|(?<![\\w.-])(?<value>" + NUMBER + "|true|false)(?![\\w.-])",
            Pattern.CASE_INSENSITIVE,
        )
    }
}
