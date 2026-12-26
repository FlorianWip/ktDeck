package de.florianwip.ktdeck.about

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.VerticalScrollbar
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.rememberScrollbarAdapter
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.BasicAlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogProperties
import de.florianwip.ktdeck.appLogo
import de.florianwip.ktdeck.components.DeckButton
import de.florianwip.ktdeck.components.DeckButtonStyle
import de.florianwip.ktdeck.components.DeckField
import de.florianwip.ktdeck.components.DeckTextButton
import de.florianwip.ktdeck.components.DeckTheme
import de.florianwip.ktdeck.components.Glyph
import de.florianwip.ktdeck.i18n.LocalStrings
import de.florianwip.ktdeck.i18n.TextId

private const val PROJECT_URL = "https://github.com/FlorianWip/ktDeck"

private sealed interface AboutPage {
    data object Overview : AboutPage
    data object Libraries : AboutPage

    data class Document(
        val title: String,
        val entries: List<LicenseDocument>,
        val previous: AboutPage,
        val library: RuntimeLibrary? = null,
        val markdownDirectory: String? = null
    ) : AboutPage
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AboutDialog(dismiss: () -> Unit) {
    val strings = LocalStrings.current
    val colors = DeckTheme.colors
    val title = strings(TextId.ABOUT_APP)
    val version = ReleaseInformation.version ?: strings(TextId.ABOUT_UNAVAILABLE)
    val uriHandler = LocalUriHandler.current
    var page: AboutPage by remember { mutableStateOf(AboutPage.Overview) }
    var query by remember { mutableStateOf("") }
    var linkFailed by remember { mutableStateOf(false) }

    fun navigate(next: AboutPage) {
        page = next
        linkFailed = false
    }

    fun openLink(url: String) {
        linkFailed = runCatching { uriHandler.openUri(url) }.isFailure
    }

    BasicAlertDialog(
        onDismissRequest = dismiss,
        modifier = Modifier.widthIn(max = 680.dp).padding(10.dp),
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            Modifier.fillMaxWidth().semantics { paneTitle = title },
            shape = RoundedCornerShape(12.dp), color = colors.paper, border = BorderStroke(1.dp, colors.line)
        ) {
            BoxWithConstraints(Modifier.padding(16.dp)) {
                Column(
                    Modifier.fillMaxWidth().heightIn(max = minOf(maxHeight, 590.dp)),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Image(appLogo, null, Modifier.size(42.dp))
                        Column(Modifier.weight(1f)) {
                            Text(title, color = colors.ink, fontSize = 19.sp, fontWeight = FontWeight.SemiBold)
                            Text(strings(TextId.ABOUT_VERSION, version), color = colors.muted, fontSize = 13.sp)
                        }
                    }

                    val current = page
                    val content = Modifier.weight(1f, fill = false)
                    when (current) {
                        AboutPage.Overview -> AboutOverview(content, ::navigate, ::openLink)
                        AboutPage.Libraries -> LibraryList(query, { query = it }, content) { library ->
                            navigate(AboutPage.Document(library.module, ReleaseInformation.documents(library),
                                previous = AboutPage.Libraries, library = library))
                        }
                        is AboutPage.Document -> key(current.title) {
                            LicenseDetails(current, content, ::openLink)
                        }
                    }

                    if (linkFailed) Text(strings(TextId.ABOUT_LINK_ERROR), color = colors.muted, fontSize = 12.sp)
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        if (current != AboutPage.Overview) {
                            DeckTextButton(strings(TextId.ABOUT_BACK)) {
                                navigate(if (current is AboutPage.Document) current.previous else AboutPage.Overview)
                            }
                        }
                        DeckTextButton(strings(TextId.CLOSE), onClick = dismiss)
                    }
                }
            }
        }
    }
}

@Composable
private fun AboutOverview(modifier: Modifier, navigate: (AboutPage) -> Unit, openLink: (String) -> Unit) {
    val strings = LocalStrings.current
    val colors = DeckTheme.colors

    fun showDocument(id: TextId, path: String, directory: String? = null) {
        val title = strings(id)
        val entries = ReleaseInformation.document(path)?.let { listOf(LicenseDocument(title, it)) }.orEmpty()
        val markdownDirectory = directory?.let { "$PROJECT_URL/blob/HEAD/$it" }
        navigate(AboutPage.Document(title, entries, AboutPage.Overview, markdownDirectory = markdownDirectory))
    }

    Column(modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(strings(TextId.ABOUT_RUNTIME, System.getProperty("java.vendor"), System.getProperty("java.runtime.version")),
            color = colors.muted, fontSize = 13.sp)
        HorizontalDivider(color = colors.line)
        DeckButton(strings(TextId.ABOUT_LIBRARIES), Glyph.CODE, style = DeckButtonStyle.OUTLINE) {
            navigate(AboutPage.Libraries)
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            DeckButton(strings(TextId.ABOUT_APP_LICENSE), Glyph.DOCUMENT) {
                showDocument(TextId.ABOUT_APP_LICENSE, "LICENSE")
            }
            DeckButton(strings(TextId.ABOUT_NOTICES), Glyph.DOCUMENT) {
                showDocument(TextId.ABOUT_NOTICES, "THIRD_PARTY_NOTICES.md", "")
            }
            DeckButton(strings(TextId.ABOUT_JAVA_LICENSE), Glyph.DOCUMENT) {
                navigate(AboutPage.Document(strings(TextId.ABOUT_JAVA_LICENSE),
                    ReleaseInformation.javaDocuments(), AboutPage.Overview))
            }
            DeckButton(strings(TextId.ABOUT_PRIVACY), Glyph.LOCK) {
                val path = if (strings.locale.language == "de") "datenschutz.md" else "privacy.md"
                showDocument(TextId.ABOUT_PRIVACY, path, "docs/")
            }
            DeckButton(strings(TextId.ABOUT_PROJECT), Glyph.LINK) { openLink(PROJECT_URL) }
        }
    }
}

@Composable
private fun LibraryList(
    query: String, changeQuery: (String) -> Unit, modifier: Modifier, openLibrary: (RuntimeLibrary) -> Unit
) {
    val strings = LocalStrings.current
    val colors = DeckTheme.colors
    val libraries = ReleaseInformation.libraries
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(strings(TextId.ABOUT_LIBRARIES), color = colors.ink, fontWeight = FontWeight.SemiBold)
        if (libraries.isEmpty()) {
            Text(strings(TextId.ABOUT_UNAVAILABLE), color = colors.muted)
            return@Column
        }

        val filterLabel = strings(TextId.ABOUT_FILTER_LIBRARIES)
        DeckField(filterLabel, query, changeQuery, Modifier.fillMaxWidth().semantics { contentDescription = filterLabel },
            floatingLabel = false)
        val visible = remember(libraries, query) {
            val term = query.trim()
            libraries.filter { it.module.contains(term, ignoreCase = true) || it.license.contains(term, ignoreCase = true) }
        }
        if (visible.isEmpty()) {
            Text(strings(TextId.ABOUT_NO_LIBRARIES), color = colors.muted)
            return@Column
        }

        val scroll = rememberLazyListState()
        LaunchedEffect(query) { scroll.scrollToItem(0) }
        Box(Modifier.weight(1f, fill = false).fillMaxWidth()) {
            LazyColumn(Modifier.padding(end = 11.dp), state = scroll) {
                items(visible, key = { "${it.module}:${it.version}" }) { library ->
                    ListItem(
                        headlineContent = { Text(library.module, fontSize = 13.sp) },
                        supportingContent = {
                            Text("${library.version} · ${library.license.ifEmpty { strings(TextId.ABOUT_UNAVAILABLE) }}",
                                color = colors.muted, fontSize = 12.sp)
                        },
                        modifier = Modifier.clickable(role = Role.Button) { openLibrary(library) },
                        colors = ListItemDefaults.colors(containerColor = colors.paper, headlineColor = colors.ink)
                    )
                    HorizontalDivider(color = colors.line)
                }
            }
            VerticalScrollbar(rememberScrollbarAdapter(scroll), Modifier.matchParentSize().wrapContentWidth(Alignment.End))
        }
    }
}

@Composable
private fun LicenseDetails(page: AboutPage.Document, modifier: Modifier, openLink: (String) -> Unit) {
    val strings = LocalStrings.current
    val colors = DeckTheme.colors
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(page.title, color = colors.ink, fontWeight = FontWeight.SemiBold)
        val library = page.library
        if (library != null) {
            Text("${library.version} · ${library.license.ifEmpty { strings(TextId.ABOUT_UNAVAILABLE) }}",
                color = colors.muted, fontSize = 12.sp)
        }
        Box(Modifier.weight(1f, fill = false).fillMaxWidth()) {
            val scroll = rememberScrollState()
            Column(Modifier.fillMaxWidth().padding(end = 11.dp).verticalScroll(scroll),
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (page.entries.isEmpty()) Text(strings(TextId.ABOUT_UNAVAILABLE), color = colors.muted)
                page.entries.forEach { entry ->
                    if (page.entries.size > 1) Text(entry.name, color = colors.ink, fontWeight = FontWeight.SemiBold)
                    SelectionContainer {
                        if (page.markdownDirectory != null || entry.name.endsWith(".md", ignoreCase = true)) {
                            AboutMarkdown(entry.text, page.markdownDirectory, openLink)
                        } else {
                            Text(entry.text, color = colors.ink, fontSize = 12.sp)
                        }
                    }
                }
            }
            VerticalScrollbar(rememberScrollbarAdapter(scroll), Modifier.matchParentSize().wrapContentWidth(Alignment.End))
        }
        if (library != null && library.projectUrl.isNotEmpty()) {
            DeckTextButton(strings(TextId.ABOUT_PROJECT)) { openLink(library.projectUrl) }
        }
    }
}
