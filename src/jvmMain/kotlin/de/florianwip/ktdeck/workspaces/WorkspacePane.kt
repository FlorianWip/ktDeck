package de.florianwip.ktdeck.workspaces

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.florianwip.ktdeck.components.ConnectionCard
import de.florianwip.ktdeck.components.ConnectionKind
import de.florianwip.ktdeck.components.ConnectionPrompt
import de.florianwip.ktdeck.components.DeckAction
import de.florianwip.ktdeck.components.DeckButton
import de.florianwip.ktdeck.components.DeckButtonStyle
import de.florianwip.ktdeck.components.DeckIcon
import de.florianwip.ktdeck.components.DeckTheme
import de.florianwip.ktdeck.components.Glyph
import de.florianwip.ktdeck.docker.DockerPane
import de.florianwip.ktdeck.editors.EditorPane
import de.florianwip.ktdeck.editors.editorTabDropTarget
import de.florianwip.ktdeck.files.SftpPane
import de.florianwip.ktdeck.files.SftpSideBySideWidth
import de.florianwip.ktdeck.i18n.LocalStrings
import de.florianwip.ktdeck.i18n.TextId
import de.florianwip.ktdeck.terminals.TerminalPane

@Composable
internal fun WorkspacePane(workspace: DeckWorkspace, pane: WorkspaceState.Pane) {
    val shape = RoundedCornerShape(8.dp)
    val strings = LocalStrings.current
    val colors = DeckTheme.colors
    val current = workspace.runtimes[pane.id]
    val sftp = current?.sftp
    val docker = current?.docker
    val ssh = pane.mode == WorkspaceState.Mode.SSH
    val serverPane = sftp != null || docker != null || ssh
    val connected = sftp?.connection != null || docker?.connectedProfile != null || ssh && current?.terminalRunning == true
    val canDisconnect = connected && (docker != null || !current.busy)
    val opening = sftp?.opening == true || docker?.opening == true || ssh && current?.opening == true
    val activePane = workspace.active == pane.id
    val active = activePane && workspace.tab.panes.size > 1
    val outline = if (active) colors.blue.copy(alpha = 0.6f) else colors.line
    val header = if (active) colors.tint else colors.field
    var menu by remember { mutableStateOf(false) }
    val connect = { workspace.connect(pane.id, pane.mode) }
    val disconnect: () -> Unit = { sftp?.disconnect() ?: docker?.disconnect() ?: current?.disconnect() }

    Column(
        Modifier.fillMaxSize().clip(shape).background(if (serverPane) colors.canvas else colors.paper)
            .border(1.dp, outline, shape)
            .onFocusChanged { if (it.hasFocus) workspace.active = pane.id }
            .focusGroup()
            .pointerInput(pane.id) {
            awaitPointerEventScope {
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    if (event.changes.any { it.pressed && !it.previousPressed }) workspace.active = pane.id
                }
            }
        }
    ) {
        BoxWithConstraints(Modifier.fillMaxWidth().height(if (serverPane) 24.dp else 32.dp).background(header)) {
            val showSftpActions = sftp != null && maxWidth >= 290.dp
            val switchSftpSide = sftp != null && maxWidth < SftpSideBySideWidth
            val showTitle = maxWidth >= if (switchSftpSide) 205.dp else 152.dp
            val showConnectionAction = serverPane && (!switchSftpSide || maxWidth >= 165.dp)
            val showSplitActions = if (showSftpActions) maxWidth >= 355.dp else maxWidth >= 240.dp
            val showStatus = serverPane && maxWidth >= 350.dp
            Row(
                Modifier.fillMaxSize().padding(horizontal = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(3.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                DeckIcon(pane.mode.glyph, strings(pane.mode.label), color = colors.blue)
                if (showTitle) {
                    Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(7.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Text(strings(pane.mode.label), color = if (active) colors.onTint else colors.ink,
                            fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                        if (showStatus) {
                            val status = when {
                                opening -> strings(TextId.CONNECTING)
                                connected -> docker?.connectedProfile?.name ?: current.title ?: strings(TextId.CONNECTED)
                                else -> strings(TextId.DISCONNECTED)
                            }
                            Text(status, color = if (connected) colors.green else colors.muted,
                                fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                } else {
                    Spacer(Modifier.weight(1f))
                }
                if (sftp != null && switchSftpSide) {
                    DeckAction(
                        if (sftp.showServer) Glyph.DEVICES else Glyph.SERVER,
                        if (sftp.showServer) strings(TextId.LOCAL_FILES) else strings(TextId.SERVER_FILES),
                        color = colors.blue
                    ) { sftp.showServer = !sftp.showServer }
                }
                if (showConnectionAction) {
                    if (connected) {
                        DeckAction(Glyph.UNLINK, strings(TextId.DISCONNECT), enabled = canDisconnect, onClick = disconnect)
                    } else {
                        DeckAction(Glyph.LINK, strings(TextId.CONNECT), enabled = current?.canConnect == true, onClick = connect)
                    }
                }
                if (sftp != null && showSftpActions) {
                    DeckAction(Glyph.TRANSFERS, strings(TextId.TRANSFERS)) { sftp.showTransfers = true }
                }
                val canSplit = workspace.tab.panes.size < WorkspaceState.MAX_PANES
                if (showSplitActions && canSplit) {
                    DeckAction(Glyph.SPLIT_RIGHT, strings(TextId.SPLIT_RIGHT)) { workspace.split(pane.id, true) }
                    DeckAction(Glyph.SPLIT_BELOW, strings(TextId.SPLIT_DOWN)) { workspace.split(pane.id, false) }
                }
                Box {
                    DeckAction(Glyph.MORE, strings(TextId.PANE_OPTIONS)) { menu = true }
                    DropdownMenu(menu, { menu = false }) {
                        if (serverPane) {
                            DropdownMenuItem(
                                text = { Text(if (connected) strings(TextId.DISCONNECT) else strings(TextId.CONNECT)) },
                                enabled = canDisconnect || current?.canConnect == true,
                                onClick = {
                                    menu = false
                                    if (connected) disconnect() else connect()
                                }
                            )
                            if (sftp != null) {
                                DropdownMenuItem(text = { Text(strings(TextId.TRANSFERS)) }, onClick = {
                                    menu = false
                                    sftp.showTransfers = true
                                })
                            }
                            HorizontalDivider()
                        }
                        for (mode in WorkspaceState.Mode.entries) {
                            if (mode == pane.mode) continue
                            DropdownMenuItem(
                                text = { Text(if (mode == WorkspaceState.Mode.EMPTY) strings(TextId.CLEAR_PANE) else strings(mode.label)) },
                                onClick = {
                                    menu = false
                                    workspace.changeMode(pane.id, mode)
                                }
                            )
                        }
                        if (canSplit) {
                            DropdownMenuItem(text = { Text(strings(TextId.SPLIT_RIGHT)) }, onClick = {
                                menu = false
                                workspace.split(pane.id, true)
                            })
                            DropdownMenuItem(text = { Text(strings(TextId.SPLIT_DOWN)) }, onClick = {
                                menu = false
                                workspace.split(pane.id, false)
                            })
                        }
                        for (direction in WorkspaceState.Direction.entries) {
                            if (workspace.tab.neighbors(pane.id, direction).isEmpty()) continue
                            DropdownMenuItem(text = { Text(strings(TextId.MERGE_DIRECTION, strings(direction.label))) }, onClick = {
                                menu = false
                                workspace.merge(pane.id, direction)
                            })
                        }
                    }
                }
                DeckAction(Glyph.CLOSE, strings(TextId.CLOSE_PANE)) { workspace.closePane(pane.id) }
            }
        }

        Box(Modifier.weight(1f).fillMaxWidth()) {
            when (pane.mode) {
                WorkspaceState.Mode.EMPTY -> EmptyPane(workspace, pane)
                WorkspaceState.Mode.SFTP -> {
                    SftpPane(requireNotNull(sftp), workspace.fileDrag, connect) { workspace.openEditor(pane.id, it) }
                }
                WorkspaceState.Mode.DOCKER -> DockerPane(requireNotNull(docker), connect)
                WorkspaceState.Mode.EDITOR -> EditorPane(requireNotNull(current?.editor), Modifier.fillMaxSize(), workspace.tabDrag)
                WorkspaceState.Mode.SSH -> SshContent(requireNotNull(current), activePane, connect)
                WorkspaceState.Mode.TERMINAL -> LocalTerminalContent(requireNotNull(current), activePane)
            }
        }
    }
}

@Composable
private fun EmptyPane(workspace: DeckWorkspace, pane: WorkspaceState.Pane) {
    val strings = LocalStrings.current
    val modes = listOf(WorkspaceState.Mode.SFTP, WorkspaceState.Mode.SSH, WorkspaceState.Mode.DOCKER,
        WorkspaceState.Mode.TERMINAL, WorkspaceState.Mode.EDITOR)
    BoxWithConstraints(
        Modifier.fillMaxSize().editorTabDropTarget(workspace.tabDrag) { workspace.dropEditor(pane.id, it) },
        contentAlignment = Alignment.Center
    ) {
        if (maxWidth < 410.dp || maxHeight < 120.dp) {
            var menu by remember { mutableStateOf(false) }
            Box {
                DeckButton(strings(TextId.CHOOSE_VIEW), Glyph.GRID, style = DeckButtonStyle.OUTLINE) { menu = true }
                DropdownMenu(menu, { menu = false }) {
                    for (mode in modes) {
                        DropdownMenuItem(text = { Text(strings(mode.label)) }, onClick = {
                            menu = false
                            workspace.changeMode(pane.id, mode)
                        })
                    }
                }
            }
        } else {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(strings(TextId.CHOOSE_VIEW), fontWeight = FontWeight.SemiBold, fontSize = 18.sp)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                    verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    for (mode in modes) {
                        DeckButton(strings(mode.label), mode.glyph, style = DeckButtonStyle.OUTLINE) { workspace.changeMode(pane.id, mode) }
                    }
                }
            }
        }
    }
}

@Composable
private fun SshContent(runtime: DeckPane, active: Boolean, connect: () -> Unit) {
    val strings = LocalStrings.current
    val colors = DeckTheme.colors
    val session = runtime.terminal
    ConnectionCard(Modifier.fillMaxSize().padding(start = 3.dp, top = 3.dp, end = 3.dp, bottom = 2.dp)) {
        if (session != null) {
            TerminalPane(session, contentPadding = PaddingValues(3.dp), focusOnOpen = active && runtime.terminalRunning)
        } else {
            Column(Modifier.fillMaxSize()) {
                val error = runtime.error?.let(strings::invoke)
                if (error != null) {
                    Text(error, Modifier.padding(6.dp), color = colors.red, fontSize = 12.sp,
                        maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
                Box(Modifier.weight(1f).fillMaxWidth()) {
                    ConnectionPrompt(ConnectionKind.SSH, runtime.opening, connect)
                }
            }
        }
    }
}

@Composable
private fun LocalTerminalContent(runtime: DeckPane, active: Boolean) {
    val strings = LocalStrings.current
    val colors = DeckTheme.colors
    val session = runtime.terminal
    Column(Modifier.fillMaxSize().padding(4.dp)) {
        if (session != null) {
            Row(
                Modifier.fillMaxWidth().height(30.dp).padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val status = when {
                    runtime.opening -> strings(TextId.STARTING)
                    runtime.terminalRunning -> strings(WorkspaceState.Mode.TERMINAL.label)
                    else -> runtime.error?.let(strings::invoke) ?: strings(TextId.SESSION_ENDED)
                }
                Text(status, Modifier.weight(1f), color = if (runtime.terminalRunning) colors.green else colors.muted, fontSize = 12.sp)
                if (runtime.terminalRunning) {
                    DeckAction(Glyph.UNLINK, strings(TextId.DISCONNECT_SESSION)) { runtime.disconnect() }
                } else {
                    DeckAction(Glyph.REFRESH, strings(TextId.START_TERMINAL), enabled = !runtime.opening, onClick = runtime::startLocal)
                }
            }
            TerminalPane(session, Modifier.fillMaxSize().clip(RoundedCornerShape(7.dp)),
                focusOnOpen = active && runtime.terminalRunning)
        } else {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    DeckIcon(Glyph.TERMINAL, color = colors.blue)
                    Text(runtime.error?.let(strings::invoke) ?: strings(WorkspaceState.Mode.TERMINAL.label),
                        color = if (runtime.error == null) colors.ink else colors.red)
                    DeckButton(if (runtime.opening) strings(TextId.STARTING) else strings(TextId.START_TERMINAL), Glyph.TERMINAL,
                        style = DeckButtonStyle.PRIMARY, enabled = !runtime.opening, onClick = runtime::startLocal)
                }
            }
        }
    }
}

private val WorkspaceState.Mode.glyph: Glyph
    get() = when (this) {
        WorkspaceState.Mode.EMPTY -> Glyph.GRID
        WorkspaceState.Mode.SFTP -> Glyph.LINK
        WorkspaceState.Mode.DOCKER -> Glyph.ARCHIVE
        WorkspaceState.Mode.SSH, WorkspaceState.Mode.TERMINAL -> Glyph.TERMINAL
        WorkspaceState.Mode.EDITOR -> Glyph.EDIT
    }

private val WorkspaceState.Direction.label: TextId
    get() = when (this) {
        WorkspaceState.Direction.LEFT -> TextId.LEFT
        WorkspaceState.Direction.RIGHT -> TextId.RIGHT
        WorkspaceState.Direction.ABOVE -> TextId.ABOVE
        WorkspaceState.Direction.BELOW -> TextId.BELOW
    }
