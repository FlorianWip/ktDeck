package de.florianwip.ktdeck.workspaces

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import de.florianwip.ktdeck.DeckState
import de.florianwip.ktdeck.connections.Profile
import de.florianwip.ktdeck.displayMessage
import de.florianwip.ktdeck.docker.DockerPaneState
import de.florianwip.ktdeck.editors.EditorPaneState
import de.florianwip.ktdeck.files.SftpPaneState
import de.florianwip.ktdeck.i18n.TextId
import de.florianwip.ktdeck.i18n.UiMessage
import de.florianwip.ktdeck.i18n.message
import de.florianwip.ktdeck.terminals.TerminalSession
import java.nio.file.Path
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.runInterruptible

internal class DeckPane(private val pane: WorkspaceState.Pane, private val app: DeckState) : AutoCloseable {

    val editor = if (pane.mode == WorkspaceState.Mode.EDITOR) EditorPaneState() else null
    val sftp = if (pane.mode == WorkspaceState.Mode.SFTP) {
        SftpPaneState(pane, app.store, app.scope, app.preferences.showHidden, app.sftpTransferLimits)
    } else null
    val docker = if (pane.mode == WorkspaceState.Mode.DOCKER) {
        DockerPaneState(pane.profile, app.store, app.scope)
    } else null
    var terminal by mutableStateOf<TerminalSession?>(null)
        private set
    var terminalRunning by mutableStateOf(false)
        private set
    var opening by mutableStateOf(false)
        private set
    var error by mutableStateOf<UiMessage?>(null)
        private set
    var title by mutableStateOf<String?>(null)
        private set
    private var target by mutableStateOf(pane.profile)
    private var closed = false

    val profileId get() = sftp?.profileId ?: docker?.profileId ?: target
    val busy get() = opening || sftp?.opening == true || sftp?.busy == true ||
        docker?.opening == true || docker?.busy == true || editor?.isBusy == true
    val hasLiveContent get() = terminalRunning || sftp?.connection != null ||
        docker?.connectedProfile != null || editor?.hasUnsavedChanges == true
    val canConnect get() = !busy && !terminalRunning && sftp?.connection == null && docker?.connectedProfile == null

    init {
        editor?.restore(pane.editorFiles.map(Path::toString), pane.file?.toString())
        if (pane.mode == WorkspaceState.Mode.TERMINAL) startLocal()
    }

    fun startLocal() {
        openTerminal { TerminalSession.openLocal() }
    }

    fun connect(profile: Profile, secret: CharArray, save: Boolean) {
        val sftp = sftp
        if (sftp != null) {
            sftp.connect(profile, secret, save, app::verifyHost, app::reloadProfiles)
            return
        }
        val docker = docker
        if (docker != null) {
            docker.connect(profile, secret, save, app::verifyHost, app::reloadProfiles)
            return
        }
        if (!canConnect || closed) {
            secret.fill('\u0000')
            return
        }
        target = profile.id
        title = profile.name
        openTerminal(
            secret = secret,
            authenticate = {
                TerminalSession.openRemote(profile, secret, app.store) { endpoint, fingerprint ->
                    runBlocking { app.verifyHost(endpoint, fingerprint) }
                }
            },
            onConnected = { if (save) app.saveProfile(profile) }
        )
    }

    fun disconnect() {
        val active = terminal ?: return
        terminalRunning = false
        if (pane.mode == WorkspaceState.Mode.SSH) terminal = null
        active.close()
    }

    fun snapshot(current: WorkspaceState.Pane): WorkspaceState.Pane {
        if (editor != null) {
            val files = editor.localFiles.map { Path.of(it) }
            val selected = editor.selectedLocalFile?.let { Path.of(it) }
            return current.editorTabs(files, selected)
        }
        return current.contents(current.mode, profileId, sftp?.local?.path, sftp?.remote?.path, null)
    }

    override fun close() {
        if (closed) return
        closed = true
        disconnect()
        terminal = null
        sftp?.close()
        docker?.close()
        editor?.close()
    }

    private fun openTerminal(
        secret: CharArray? = null,
        onConnected: suspend () -> Unit = {},
        authenticate: () -> TerminalSession
    ) {
        if (!canConnect || closed) return
        opening = true
        error = null
        app.scope.launch {
            var pending: TerminalSession? = null
            try {
                runInterruptible(Dispatchers.IO) { pending = authenticate() }
                val session = requireNotNull(pending)
                if (closed) return@launch
                terminal = session
                terminalRunning = true
                pending = null
                session.onClose {
                    app.scope.launch {
                        if (terminal === session) {
                            terminalRunning = false
                            if (pane.mode == WorkspaceState.Mode.SSH) terminal = null
                            error = message(TextId.SESSION_CLOSED)
                        }
                    }
                }
                onConnected()
            } catch (failure: Exception) {
                if (failure is CancellationException) throw failure
                error = failure.displayMessage()
            } finally {
                secret?.fill('\u0000')
                pending?.close()
                opening = false
            }
        }
    }
}
