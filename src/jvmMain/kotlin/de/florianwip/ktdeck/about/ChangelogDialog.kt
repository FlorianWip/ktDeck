package de.florianwip.ktdeck.about

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.VerticalScrollbar
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.rememberScrollbarAdapter
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.BasicAlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogProperties
import de.florianwip.ktdeck.components.DeckTextButton
import de.florianwip.ktdeck.components.DeckTheme
import de.florianwip.ktdeck.i18n.LocalStrings
import de.florianwip.ktdeck.i18n.TextId

private const val CHANGELOG_URL = "https://github.com/FlorianWip/ktDeck/blob/HEAD/CHANGELOG.md"

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ChangelogDialog(version: String?, markdown: String, dismiss: () -> Unit) {
    val strings = LocalStrings.current
    val colors = DeckTheme.colors
    val uriHandler = LocalUriHandler.current
    val title = if (version == null) strings(TextId.CHANGELOG) else strings(TextId.CHANGELOG_VERSION, version)
    var linkFailed by remember { mutableStateOf(false) }
    val scroll = rememberScrollState()

    BasicAlertDialog(
        onDismissRequest = dismiss,
        modifier = Modifier.widthIn(max = 680.dp).padding(10.dp),
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(Modifier.fillMaxWidth().semantics { paneTitle = title }, shape = RoundedCornerShape(12.dp),
            color = colors.paper, border = BorderStroke(1.dp, colors.line)) {
            Column(Modifier.fillMaxWidth().heightIn(max = 590.dp).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(title, color = colors.ink, fontWeight = FontWeight.SemiBold, fontSize = 19.sp)
                HorizontalDivider(color = colors.line)
                Box(Modifier.weight(1f, fill = false).fillMaxWidth()) {
                    val scrollable = scroll.canScrollBackward || scroll.canScrollForward
                    SelectionContainer {
                        Column(Modifier.fillMaxWidth().padding(end = if (scrollable) 11.dp else 0.dp).verticalScroll(scroll)) {
                            AboutMarkdown(markdown, CHANGELOG_URL) { url ->
                                linkFailed = runCatching { uriHandler.openUri(url) }.isFailure
                            }
                        }
                    }
                    if (scrollable) {
                        VerticalScrollbar(rememberScrollbarAdapter(scroll), Modifier.matchParentSize().wrapContentWidth(Alignment.End))
                    }
                }
                if (linkFailed) Text(strings(TextId.ABOUT_LINK_ERROR), color = colors.red, fontSize = 12.sp)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    DeckTextButton(strings(TextId.CLOSE), onClick = dismiss)
                }
            }
        }
    }
}
