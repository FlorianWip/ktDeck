package de.florianwip.ktdeck

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogProperties
import de.florianwip.ktdeck.about.ChangelogDialog
import de.florianwip.ktdeck.components.DeckAction
import de.florianwip.ktdeck.components.DeckButton
import de.florianwip.ktdeck.components.DeckButtonStyle
import de.florianwip.ktdeck.components.DeckField
import de.florianwip.ktdeck.components.DeckIcon
import de.florianwip.ktdeck.components.DeckTextButton
import de.florianwip.ktdeck.components.DeckTheme
import de.florianwip.ktdeck.components.DeckTooltip
import de.florianwip.ktdeck.components.Glyph
import de.florianwip.ktdeck.connections.ConnectionForm
import de.florianwip.ktdeck.connections.ProfilesPage
import de.florianwip.ktdeck.i18n.LocalStrings
import de.florianwip.ktdeck.i18n.TextId
import de.florianwip.ktdeck.workspaces.DeckWorkspace
import de.florianwip.ktdeck.workspaces.SavedWorkspaceDialog
import de.florianwip.ktdeck.workspaces.StartupWorkspaceDialog
import de.florianwip.ktdeck.workspaces.WorkspaceGrid
import de.florianwip.ktdeck.workspaces.WorkspacePane
import java.util.UUID
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
internal fun DeckWindow(app: DeckState, installUpdate: () -> Unit) {
    var rename by remember { mutableStateOf<DeckWorkspace?>(null) }
    var pendingWorkspaceSave by remember { mutableStateOf<DeckWorkspace?>(null) }
    var savedFromHeader by remember { mutableStateOf<UUID?>(null) }
    val strings = LocalStrings.current
    val colors = DeckTheme.colors
    val releaseNotes = app.releaseNotes
    LaunchedEffect(savedFromHeader) {
        if (savedFromHeader != null) {
            delay(1800)
            savedFromHeader = null
        }
    }
    Column(Modifier.fillMaxSize().background(colors.canvas)) {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val compact = maxWidth < 760.dp
            Row(
                Modifier.fillMaxWidth().height(47.dp).background(colors.paper).padding(horizontal = 11.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                Image(appLogo, contentDescription = null, modifier = Modifier.size(34.dp).clip(RoundedCornerShape(8.dp)))
                Text(
                    "ktDeck", Modifier.weight(1f), color = colors.ink, fontWeight = FontWeight.Bold,
                    fontSize = 19.sp, maxLines = 1, overflow = TextOverflow.Ellipsis
                )
                DeckButton(
                    strings(TextId.WORKSPACE), Glyph.GRID,
                    style = if (app.page == DeckPage.WORKSPACE) DeckButtonStyle.SELECTED else DeckButtonStyle.QUIET
                ) {
                    app.page = DeckPage.WORKSPACE
                }
                DeckButton(
                    strings(TextId.TARGETS), Glyph.SERVER,
                    style = if (app.page == DeckPage.PROFILES) DeckButtonStyle.SELECTED else DeckButtonStyle.QUIET
                ) {
                    app.page = DeckPage.PROFILES
                }
                DeckButton(
                    strings(TextId.SETTINGS), Glyph.SETTINGS,
                    style = if (app.page == DeckPage.SETTINGS) DeckButtonStyle.SELECTED else DeckButtonStyle.QUIET
                ) {
                    app.page = DeckPage.SETTINGS
                }
                if (app.page == DeckPage.WORKSPACE) {
                    Box(Modifier.width(1.dp).height(22.dp).background(colors.line))
                    DeckAction(Glyph.EDIT, strings(TextId.RENAME_ACTIVE_TAB)) { rename = app.workspace }
                    val workspace = app.workspace.tab
                    val saved = savedFromHeader == workspace.id
                    DeckAction(if (saved) Glyph.CHECK else Glyph.SAVE, strings(TextId.SAVE_WORKSPACE),
                        enabled = !app.savingWorkspace) {
                        pendingWorkspaceSave = app.workspace
                    }
                    DeckAction(Glyph.FOLDER, strings(TextId.OPEN_SAVED_WORKSPACE), onClick = app::showSavedWorkspaces)
                    DeckTooltip(strings(TextId.NEW_TAB)) {
                        DeckButton(strings(TextId.NEW_TAB), Glyph.PLUS, style = DeckButtonStyle.PRIMARY, iconOnly = compact) {
                            app.addTab()
                        }
                    }
                }
            }
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(colors.line))
        val update = app.updates.available
        if (update != null && app.updates.showBanner && releaseNotes == null && app.startup == null && app.page != DeckPage.SETTINGS) {
            Row(
                Modifier.fillMaxWidth().background(colors.tint).padding(horizontal = 11.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                DeckIcon(Glyph.DOWNLOAD, color = colors.onTint)
                Text(strings(TextId.UPDATE_AVAILABLE, update.version), Modifier.weight(1f), color = colors.onTint,
                    fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                DeckButton(strings(TextId.UPDATE_SHOW_DETAILS), Glyph.INFO, style = DeckButtonStyle.OUTLINE) {
                    app.page = DeckPage.SETTINGS
                }
                DeckAction(Glyph.CLOSE, strings(TextId.UPDATE_DISMISS_NOTIFICATION), color = colors.onTint,
                    onClick = app.updates::dismissBanner)
            }
        }
        when (app.page) {
            DeckPage.WORKSPACE -> {
                if (app.workspaces.size > 1) WorkspaceTabs(app)
                val workspace = app.workspace
                key(workspace.tab.id) {
                    WorkspaceGrid(workspace.tab, workspace::resize) { pane ->
                        WorkspacePane(workspace, pane)
                    }
                }
            }
            DeckPage.PROFILES -> ProfilesPage(
                app.profiles, { app.editProfile(null) }, app::editProfile, app::duplicateProfile, app::removeProfile, app::openProfile
            )
            DeckPage.SETTINGS -> SettingsPage(app, saveWorkspace = { pendingWorkspaceSave = app.workspace }, installUpdate = installUpdate)
        }
    }

    val renamedTab = rename
    if (renamedTab != null) {
        var name by remember(renamedTab) { mutableStateOf(renamedTab.tab.displayName(strings)) }
        AlertDialog(
            onDismissRequest = { rename = null },
            title = { Text(strings(TextId.RENAME_TAB)) },
            text = { DeckField(strings(TextId.TAB_NAME), name, { name = it }, Modifier.fillMaxWidth()) },
            confirmButton = {
                DeckTextButton(strings(TextId.SAVE), enabled = name.isNotBlank()) {
                    renamedTab.rename(name)
                    rename = null
                }
            },
            dismissButton = { DeckTextButton(strings(TextId.CANCEL), color = colors.muted) { rename = null } }
        )
    }

    pendingWorkspaceSave?.let { workspace ->
        var name by remember(workspace) { mutableStateOf(workspace.tab.displayName(strings)) }
        val focus = remember(workspace) { FocusRequester() }
        val save = {
            if (name.isNotBlank()) {
                val enteredName = name
                pendingWorkspaceSave = null
                app.scope.launch {
                    if (app.saveNamedWorkspace(workspace, enteredName)) savedFromHeader = workspace.tab.id
                }
            }
        }
        AlertDialog(
            onDismissRequest = { pendingWorkspaceSave = null },
            title = { Text(strings(TextId.SAVE_WORKSPACE)) },
            text = {
                DeckField(strings(TextId.WORKSPACE_NAME), name, { name = it },
                    Modifier.fillMaxWidth().focusRequester(focus).onPreviewKeyEvent { event ->
                        if (event.type != KeyEventType.KeyDown || (event.key != Key.Enter && event.key != Key.NumPadEnter)) {
                            return@onPreviewKeyEvent false
                        }
                        save()
                        true
                    })
                LaunchedEffect(focus) { focus.requestFocus() }
            },
            confirmButton = { DeckTextButton(strings(TextId.SAVE), enabled = name.isNotBlank(), onClick = save) },
            dismissButton = { DeckTextButton(strings(TextId.CANCEL)) { pendingWorkspaceSave = null } }
        )
    }

    app.savedWorkspacePicker?.let { saved ->
        SavedWorkspaceDialog(saved, { app.savedWorkspacePicker = null }, app::openSavedWorkspace)
    }

    val form = app.form
    if (form != null) {
        key(form) {
            ConnectionForm(form.profile, form.mode, app.profiles, form.heading, onDismiss = { app.form = null }) { profile, secret, save ->
                app.form = null
                form.onSubmit(profile, secret, save)
            }
        }
    }

    val host = app.hostConfirmation
    if (host != null) {
        AlertDialog(
            onDismissRequest = { host.accepted.complete(false) },
            title = { Text(strings(TextId.VERIFY_HOST)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
                    Text(strings(TextId.VERIFY_HOST_MESSAGE, host.endpoint))
                    Text(host.fingerprint, fontFamily = FontFamily.Monospace, color = colors.blue)
                }
            },
            confirmButton = {
                DeckTextButton(strings(TextId.CONFIRM_KEY)) { host.accepted.complete(true) }
            },
            dismissButton = { DeckTextButton(strings(TextId.CANCEL), color = colors.muted) { host.accepted.complete(false) } }
        )
    }

    val confirmation = app.confirm
    if (confirmation != null) {
        AlertDialog(
            onDismissRequest = { app.confirm = null },
            title = { Text(strings(confirmation.title)) },
            text = { Text(strings(confirmation.message)) },
            confirmButton = {
                DeckTextButton(strings(TextId.CONFIRM)) {
                    app.confirm = null
                    confirmation.accept()
                }
            },
            dismissButton = { DeckTextButton(strings(TextId.CANCEL), color = colors.muted) { app.confirm = null } }
        )
    }

    if (app.importingConfiguration || app.quitting) {
        val title = if (app.quitting) TextId.QUIT_APP else TextId.IMPORTING_CONFIGURATION
        AlertDialog(
            onDismissRequest = {},
            title = { Text(strings(title)) },
            text = { LinearProgressIndicator(Modifier.fillMaxWidth()) },
            confirmButton = {},
            properties = DialogProperties(dismissOnBackPress = false, dismissOnClickOutside = false)
        )
    } else if (releaseNotes != null) {
        ChangelogDialog(releaseNotes.version, releaseNotes.markdown, app::dismissReleaseNotes)
    } else {
        val error = app.error?.let(strings::invoke)
        val startup = app.startup
        if (startup != null) {
            StartupWorkspaceDialog(startup, app::openStartupWorkspace)
        } else if (error != null) {
            AlertDialog(
                onDismissRequest = { app.error = null },
                title = { Text("ktDeck") },
                text = { Text(error) },
                confirmButton = { DeckTextButton(strings(TextId.CLOSE)) { app.error = null } }
            )
        }
    }
}

@Composable
private fun WorkspaceTabs(app: DeckState) {
    val strings = LocalStrings.current
    val colors = DeckTheme.colors
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(start = 5.dp, end = 5.dp, top = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        app.workspaces.forEachIndexed { index, workspace ->
            key(workspace.tab.id) {
                val shape = RoundedCornerShape(8.dp)
                val active = index == app.selected
                Row(
                    Modifier.clip(shape).background(if (active) colors.tint else colors.paper)
                        .border(1.dp, if (active) colors.blue.copy(alpha = 0.4f) else colors.line, shape),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    DeckButton(
                        workspace.tab.displayName(strings), Glyph.GRID,
                        style = if (active) DeckButtonStyle.SELECTED else DeckButtonStyle.QUIET,
                        modifier = Modifier.widthIn(max = 225.dp)
                    ) { app.selectTab(index) }
                    DeckAction(
                        Glyph.CLOSE, strings(TextId.CLOSE_NAMED_TAB, workspace.tab.displayName(strings)),
                        color = if (active) colors.onTint else colors.muted
                    ) { app.closeTab(index) }
                }
            }
        }
    }
}
