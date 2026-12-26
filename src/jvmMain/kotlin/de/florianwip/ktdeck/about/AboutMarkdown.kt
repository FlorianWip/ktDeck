package de.florianwip.ktdeck.about

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.LinkInteractionListener
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.florianwip.ktdeck.components.DeckTheme
import java.net.URI

private val heading = Regex("""^(#{1,6})\s+(.+)$""")
private val inline = Regex("""\[([^\]]+)]\(([^\s)]+)\)|\*\*(.+?)\*\*|`([^`]+)`|(https?://[^\s)<>]+)""")

@Composable
internal fun AboutMarkdown(body: String, directory: String?, openLink: (String) -> Unit) {
    val colors = DeckTheme.colors
    val blocks = remember(body, directory) { markdownBlocks(body, skipTitle = directory != null) }
    val linkStyle = TextLinkStyles(style = SpanStyle(color = colors.blue, textDecoration = TextDecoration.Underline))
    val codeStyle = SpanStyle(fontFamily = FontFamily.Monospace, background = colors.field)
    Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
        blocks.forEach { block ->
            val text = markdownInline(block.text, directory, linkStyle, codeStyle, openLink)
            Text(
                text, color = colors.ink, fontSize = if (block.isHeading) 14.sp else 13.sp,
                lineHeight = 19.sp, fontWeight = if (block.isHeading) FontWeight.SemiBold else FontWeight.Normal
            )
        }
    }
}

private data class MarkdownBlock(val text: String, val isHeading: Boolean = false)

private fun markdownBlocks(body: String, skipTitle: Boolean): List<MarkdownBlock> = buildList {
    val paragraph = mutableListOf<String>()
    fun flush() {
        if (paragraph.isEmpty()) return
        add(MarkdownBlock(paragraph.joinToString(" ")))
        paragraph.clear()
    }

    body.lineSequence().forEachIndexed { index, line ->
        val trimmed = line.trim()
        val title = heading.matchEntire(trimmed)
        when {
            trimmed.isEmpty() -> flush()
            title != null -> {
                flush()
                if (!skipTitle || index != 0 || title.groupValues[1] != "#") {
                    add(MarkdownBlock(title.groupValues[2], isHeading = true))
                }
            }
            trimmed.startsWith("- ") -> {
                flush()
                add(MarkdownBlock("• " + trimmed.removePrefix("- ")))
            }
            else -> paragraph.add(trimmed)
        }
    }
    flush()
}

private fun markdownInline(
    text: String, directory: String?, links: TextLinkStyles, code: SpanStyle, openLink: (String) -> Unit
): AnnotatedString = buildAnnotatedString {
    fun appendLink(label: String, path: String) {
        val url = runCatching { URI(path).let { uri -> directory?.let { URI(it).resolve(uri) } ?: uri } }
            .getOrNull()?.takeIf { it.scheme in listOf("https", "http") }
        if (url == null) {
            append(label)
        } else {
            withLink(LinkAnnotation.Url(url.toString(), links, LinkInteractionListener { openLink(url.toString()) })) {
                append(label)
            }
        }
    }

    var from = 0
    inline.findAll(text).forEach { match ->
        val (label, path, bold, monospace, bareUrl) = match.destructured
        append(text.substring(from, match.range.first))
        when {
            path.isNotEmpty() -> appendLink(label, path)
            bold.isNotEmpty() -> withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) { append(bold) }
            monospace.isNotEmpty() -> withStyle(code) { append(monospace) }
            bareUrl.isNotEmpty() -> {
                val url = bareUrl.trimEnd('.', ',', ';')
                appendLink(url, url)
                append(bareUrl.removePrefix(url))
            }
        }
        from = match.range.last + 1
    }
    append(text.substring(from))
}
