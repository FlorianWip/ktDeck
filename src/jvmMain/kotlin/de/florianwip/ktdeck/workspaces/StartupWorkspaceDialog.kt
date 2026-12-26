package de.florianwip.ktdeck.workspaces

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ListItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import de.florianwip.ktdeck.StartupWorkspaces
import de.florianwip.ktdeck.components.DeckButton
import de.florianwip.ktdeck.components.DeckButtonStyle
import de.florianwip.ktdeck.components.DeckIcon
import de.florianwip.ktdeck.components.DeckTextButton
import de.florianwip.ktdeck.components.DeckTheme
import de.florianwip.ktdeck.components.Glyph
import de.florianwip.ktdeck.i18n.LocalStrings
import de.florianwip.ktdeck.i18n.TextId

@Composable
internal fun StartupWorkspaceDialog(startup: StartupWorkspaces, open: (WorkspaceState) -> Unit) {
    var showSaved by remember { mutableStateOf(false) }
    val strings = LocalStrings.current
    AlertDialog(
        onDismissRequest = { showSaved = false },
        modifier = Modifier.width(460.dp),
        properties = DialogProperties(
            dismissOnBackPress = showSaved,
            dismissOnClickOutside = false,
            usePlatformDefaultWidth = false
        ),
        title = { Text(if (showSaved) strings(TextId.SAVED_WORKSPACES) else strings(TextId.OPEN_APP)) },
        text = {
            if (showSaved) {
                SavedWorkspaceList(startup.saved) { open(WorkspaceState(0, listOf(it))) }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    val previous = startup.previous
                    if (previous != null) {
                        DeckButton(strings(TextId.RESUME), Glyph.REFRESH, style = DeckButtonStyle.PRIMARY,
                            modifier = Modifier.fillMaxWidth()) { open(previous) }
                    }
                    if (startup.saved.isNotEmpty()) {
                        DeckButton(strings(TextId.OPEN_SAVED_WORKSPACE), Glyph.FOLDER, style = DeckButtonStyle.OUTLINE,
                            modifier = Modifier.fillMaxWidth()) { showSaved = true }
                    }
                    DeckButton(strings(TextId.OPEN_EMPTY_WORKSPACE), Glyph.PLUS,
                        style = if (previous == null && startup.saved.isEmpty()) DeckButtonStyle.PRIMARY else DeckButtonStyle.OUTLINE,
                        modifier = Modifier.fillMaxWidth()) { open(WorkspaceState.initial()) }
                }
            }
        },
        confirmButton = {
            if (showSaved) DeckTextButton(strings(TextId.BACK)) { showSaved = false }
        }
    )
}


@Composable
internal fun SavedWorkspaceDialog(
    saved: List<WorkspaceState.Tab>,
    dismiss: () -> Unit,
    open: (WorkspaceState.Tab) -> Unit
) {
    val strings = LocalStrings.current
    AlertDialog(
        onDismissRequest = dismiss,
        title = { Text(strings(TextId.SAVED_WORKSPACES)) },
        text = {
            if (saved.isEmpty()) Text(strings(TextId.NO_SAVED_WORKSPACES))
            else SavedWorkspaceList(saved, open)
        },
        confirmButton = { DeckTextButton(strings(TextId.CLOSE), onClick = dismiss) }
    )
}

@Composable
private fun SavedWorkspaceList(saved: List<WorkspaceState.Tab>, open: (WorkspaceState.Tab) -> Unit) {
    val strings = LocalStrings.current
    val colors = DeckTheme.colors
    LazyColumn(Modifier.fillMaxWidth().heightIn(max = 300.dp)) {
        items(saved, key = { it.id }) { tab ->
            ListItem(
                headlineContent = { Text(tab.displayName(strings), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                supportingContent = {
                    Text(if (tab.panes.size == 1) strings(TextId.ONE_PANE) else strings(TextId.PANE_COUNT, tab.panes.size))
                },
                leadingContent = { DeckIcon(Glyph.GRID, color = colors.blue) },
                modifier = Modifier.clickable(role = Role.Button) { open(tab) }
            )
        }
    }
}
