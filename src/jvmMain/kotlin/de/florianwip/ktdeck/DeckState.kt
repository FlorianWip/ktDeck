package de.florianwip.ktdeck

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import de.florianwip.ktdeck.about.StartupChangelog
import de.florianwip.ktdeck.connections.Profile
import de.florianwip.ktdeck.connections.ProfileStore
import de.florianwip.ktdeck.connections.ConfigurationImport
import de.florianwip.ktdeck.files.SftpTransferLimits
import de.florianwip.ktdeck.i18n.DeckStrings
import de.florianwip.ktdeck.i18n.TextId
import de.florianwip.ktdeck.i18n.UiMessage
import de.florianwip.ktdeck.i18n.message
import de.florianwip.ktdeck.updates.UpdateState
import de.florianwip.ktdeck.workspaces.DeckPane
import de.florianwip.ktdeck.workspaces.DeckWorkspace
import de.florianwip.ktdeck.workspaces.WorkspaceState
import java.nio.file.Path
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

internal enum class DeckPage {
    WORKSPACE, PROFILES, SETTINGS
}

internal data class ConnectionFormState(
    val profile: Profile?,
    val mode: WorkspaceState.Mode?,
    val heading: TextId? = null,
    val onSubmit: (Profile, CharArray, Boolean) -> Unit
)

internal data class StartupWorkspaces(val previous: WorkspaceState?, val saved: List<WorkspaceState.Tab>)

internal data class DeckConfirmation(val title: TextId, val message: UiMessage, val accept: () -> Unit)

internal class HostConfirmation(val endpoint: String, val fingerprint: String) {
    val accepted = CompletableDeferred<Boolean>()
}

internal class DeckState(
    val store: ProfileStore,
    val scope: CoroutineScope,
    initial: WorkspaceState,
    initialPreferences: DeckPreferences,
    startup: StartupWorkspaces? = null,
    releaseNotes: StartupChangelog? = null,
) {
    val workspaces = mutableStateListOf<DeckWorkspace>()
    val sftpTransferLimits = SftpTransferLimits(initialPreferences.sftpTransfers)
    val updates = UpdateState(scope)
    var selected by mutableStateOf(initial.selected)
        private set
    var page by mutableStateOf(DeckPage.WORKSPACE)
    var preferences by mutableStateOf(initialPreferences)
        private set
    var profiles by mutableStateOf<List<Profile>>(emptyList())
        private set
    var error by mutableStateOf<UiMessage?>(null)
    var saveStatus by mutableStateOf<UiMessage?>(null)
        private set
    var workspaceSaveStatus by mutableStateOf<UiMessage?>(null)
        private set
    var savingWorkspace by mutableStateOf(false)
        private set
    var configurationStatus by mutableStateOf<UiMessage?>(null)
        private set
    var configurationBusy by mutableStateOf(false)
        private set
    var importingConfiguration by mutableStateOf(false)
        private set
    var startup by mutableStateOf(startup)
        private set
    var releaseNotes by mutableStateOf(releaseNotes)
        private set
    var savedWorkspacePicker by mutableStateOf<List<WorkspaceState.Tab>?>(null)
    var form by mutableStateOf<ConnectionFormState?>(null)
    var confirm by mutableStateOf<DeckConfirmation?>(null)
    var hostConfirmation by mutableStateOf<HostConfirmation?>(null)
        private set
    var quitting by mutableStateOf(false)
        private set

    private val hostLock = Mutex()
    private val saveLock = Mutex()
    private val preferencesLock = Mutex()
    private var profileRefresh = 0
    private var acknowledgingRelease = false

    init {
        workspaces.addAll(initial.tabs.map { DeckWorkspace(it, this) })
        reloadProfiles()
    }

    val workspace: DeckWorkspace get() = workspaces[selected]
    val strings: DeckStrings get() = DeckStrings.forLanguage(preferences.language)

    fun dismissReleaseNotes() {
        val notes = releaseNotes ?: return
        if (notes.preview) {
            releaseNotes = null
            return
        }
        if (acknowledgingRelease) return
        acknowledgingRelease = true
        scope.launch {
            try {
                withContext(Dispatchers.IO) { store.markReleaseSeen(notes.version) }
            } catch (failure: Exception) {
                if (failure is CancellationException) throw failure
                System.getLogger("ktDeck").log(System.Logger.Level.WARNING, "Could not save the viewed release", failure)
            } finally {
                releaseNotes = null
                acknowledgingRelease = false
            }
        }
    }

    fun openStartupWorkspace(session: WorkspaceState) {
        if (startup == null) return
        replaceWorkspace(session)
        startup = null
    }

    private fun replaceWorkspace(session: WorkspaceState) {
        workspaces.forEach(DeckWorkspace::close)
        workspaces.clear()
        workspaces.addAll(session.tabs.map { DeckWorkspace(it, this) })
        selected = session.selected
    }

    fun selectTab(index: Int) {
        if (index !in workspaces.indices) return
        selected = index
        page = DeckPage.WORKSPACE
    }

    fun addTab(): DeckWorkspace {
        var index = 1
        val numbers = workspaces.mapNotNullTo(hashSetOf()) { it.tab.defaultNameNumber }
        val names = workspaces.mapTo(hashSetOf()) { it.tab.displayName(strings) }
        while (index in numbers || strings(TextId.WORKSPACE_NUMBER, index) in names) index++
        val created = DeckWorkspace(WorkspaceState.Tab.empty(index), this)
        workspaces.add(created)
        selectTab(workspaces.lastIndex)
        return created
    }

    fun showSavedWorkspaces() {
        if (importingConfiguration) return
        scope.launch {
            try {
                savedWorkspacePicker = withContext(Dispatchers.IO) { store.savedWorkspaces() }
            } catch (failure: Exception) {
                if (failure is CancellationException) throw failure
                error = message(TextId.SAVED_WORKSPACES_LOAD_ERROR, failure.displayMessage())
            }
        }
    }

    fun openSavedWorkspace(saved: WorkspaceState.Tab) {
        savedWorkspacePicker = null
        val tab = if (workspaces.any { it.tab.id == saved.id }) saved.withNewId() else saved
        workspaces.add(DeckWorkspace(tab, this))
        selectTab(workspaces.lastIndex)
    }

    fun closeTab(index: Int) {
        val tab = workspaces.getOrNull(index) ?: return
        confirmClose(tab.runtimes.values, TextId.CLOSE_TAB) {
            tab.close()
            workspaces.removeAt(index)
            if (workspaces.isEmpty()) {
                addTab()
            } else {
                selectTab(if (index < selected) selected - 1 else selected.coerceAtMost(workspaces.lastIndex))
            }
        }
    }

    fun quit(exit: () -> Unit) = quitAfter(exit) { true }

    fun installUpdate(beforeOpen: suspend () -> Unit, exit: () -> Unit) {
        if (startup != null || quitting || configurationBusy) return
        updates.prepareInstaller { installer ->
            if (form != null || confirm != null || hostConfirmation != null || savedWorkspacePicker != null) return@prepareInstaller
            quitAfter(exit) {
                beforeOpen()
                updates.openInstaller(installer)
            }
        }
    }

    private fun quitAfter(exit: () -> Unit, prepare: suspend () -> Boolean) {
        if (quitting || configurationBusy) return
        if (startup != null) {
            exit()
            return
        }
        confirmClose(workspaces.flatMap { it.runtimes.values }, TextId.QUIT_APP) {
            quitting = true
            scope.launch {
                preferencesLock.withLock { }
                val saved = if (preferences.autosave) saveWorkspace(report = true) else saveLock.withLock { true }
                if (saved && prepare()) {
                    workspaces.forEach(DeckWorkspace::close)
                    exit()
                } else {
                    quitting = false
                }
            }
        }
    }

    fun confirmClose(panes: Collection<DeckPane>, title: TextId, action: () -> Unit) {
        if (panes.any { it.busy }) {
            error = message(TextId.PANE_BUSY)
            return
        }
        if (panes.any { it.hasLiveContent }) {
            confirm = DeckConfirmation(title, message(TextId.CLOSE_CONTENT), action)
        } else {
            action()
        }
    }

    fun updatePreferences(next: DeckPreferences) {
        if (preferences == next || importingConfiguration) return
        applyPreferences(next)
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            try {
                preferencesLock.withLock {
                    val current = preferences
                    withContext(Dispatchers.IO) { store.savePreferences(current) }
                }
            } catch (failure: Exception) {
                if (failure is CancellationException) throw failure
                error = message(TextId.SETTINGS_SAVE_ERROR, failure.displayMessage())
            }
        }
    }

    private fun applyPreferences(next: DeckPreferences, reloadSftp: Boolean = true) {
        val previous = preferences
        preferences = next
        if (previous.sftpTransfers != next.sftpTransfers) sftpTransferLimits.update(next.sftpTransfers)
        if (reloadSftp && previous.showHidden != next.showHidden) {
            for (workspace in workspaces) {
                for (pane in workspace.runtimes.values) pane.sftp?.showHiddenFiles(next.showHidden)
            }
        }
    }

    fun snapshot() = WorkspaceState(selected, workspaces.map(DeckWorkspace::snapshot))

    suspend fun saveWorkspace(report: Boolean): Boolean = saveLock.withLock {
        val session = snapshot()
        try {
            withContext(Dispatchers.IO) { store.saveWorkspace(session) }
            if (report) saveStatus = message(TextId.SESSION_SAVED)
            true
        } catch (failure: Exception) {
            if (failure is CancellationException) throw failure
            saveStatus = message(TextId.SESSION_SAVE_FAILED)
            if (report) error = message(TextId.SESSION_SAVE_ERROR, failure.displayMessage())
            false
        }
    }

    suspend fun saveNamedWorkspace(workspace: DeckWorkspace, name: String): Boolean {
        if (startup != null || savingWorkspace || importingConfiguration || workspace !in workspaces || name.isBlank()) return false
        val tab = workspace.snapshot().named(name.trim())
        savingWorkspace = true
        workspaceSaveStatus = null
        return try {
            saveLock.withLock { withContext(Dispatchers.IO) { store.saveWorkspaceTab(tab) } }
            workspaceSaveStatus = message(TextId.WORKSPACE_SAVED, tab.nameMessage())
            true
        } catch (failure: Exception) {
            if (failure is CancellationException) throw failure
            error = message(TextId.WORKSPACE_SAVE_ERROR, failure.displayMessage())
            false
        } finally {
            savingWorkspace = false
        }
    }

    suspend fun exportConfiguration(destination: Path) {
        if (configurationBusy) return
        configurationBusy = true
        configurationStatus = null
        try {
            preferencesLock.withLock {
                saveLock.withLock {
                    val session = snapshot()
                    val current = preferences
                    withContext(Dispatchers.IO) { store.exportConfiguration(destination, current, session) }
                }
            }
            configurationStatus = message(TextId.CONFIGURATION_EXPORTED)
        } catch (failure: Exception) {
            if (failure is CancellationException) throw failure
            error = message(TextId.CONFIGURATION_EXPORT_ERROR, failure.displayMessage())
        } finally {
            configurationBusy = false
        }
    }

    suspend fun prepareConfigurationImport(source: Path) {
        if (configurationBusy) return
        configurationBusy = true
        configurationStatus = null
        try {
            val configuration = withContext(Dispatchers.IO) { store.readConfiguration(source) }
            confirm = DeckConfirmation(TextId.IMPORT_CONFIGURATION, message(TextId.CONFIRM_CONFIGURATION_IMPORT)) {
                scope.launch(start = CoroutineStart.UNDISPATCHED) { importConfiguration(configuration) }
            }
        } catch (failure: Exception) {
            if (failure is CancellationException) throw failure
            error = message(TextId.CONFIGURATION_IMPORT_ERROR, failure.displayMessage())
        } finally {
            configurationBusy = false
        }
    }

    private suspend fun importConfiguration(configuration: ConfigurationImport) {
        if (configurationBusy) return
        if (configuration.session != null && workspaces.any { workspace -> workspace.runtimes.values.any { it.busy } }) {
            error = message(TextId.PANE_BUSY)
            return
        }
        configurationBusy = true
        importingConfiguration = true
        try {
            preferencesLock.withLock {
                saveLock.withLock {
                    withContext(Dispatchers.IO) { store.importConfiguration(configuration) }
                    configuration.preferences?.let { applyPreferences(it, reloadSftp = configuration.session == null) }
                    configuration.session?.let(::replaceWorkspace)
                }
            }
            reloadProfiles()
            configurationStatus = message(TextId.CONFIGURATION_IMPORTED)
        } catch (failure: Exception) {
            if (failure is CancellationException) throw failure
            error = message(TextId.CONFIGURATION_IMPORT_ERROR, failure.displayMessage())
        } finally {
            importingConfiguration = false
            configurationBusy = false
        }
    }

    fun reloadProfiles() {
        val refresh = ++profileRefresh
        scope.launch {
            try {
                val saved = withContext(Dispatchers.IO) { store.profiles() }
                if (refresh == profileRefresh) profiles = saved
            } catch (failure: Exception) {
                if (failure is CancellationException) throw failure
                if (refresh == profileRefresh) {
                    error = message(TextId.TARGETS_LOAD_ERROR, failure.displayMessage())
                }
            }
        }
    }

    fun editProfile(profile: Profile?) = openProfileEditor(profile, null)

    fun duplicateProfile(profile: Profile) {
        val copy = profile.copy(id = UUID.randomUUID(), name = strings(TextId.PROFILE_COPY_NAME, profile.name))
        openProfileEditor(copy, TextId.DUPLICATE_TARGET)
    }

    private fun openProfileEditor(profile: Profile?, heading: TextId?) {
        form = ConnectionFormState(profile, null, heading) { submitted, secret, _ ->
            secret.fill('\u0000')
            scope.launch { saveProfile(submitted) }
        }
    }

    suspend fun saveProfile(profile: Profile) {
        try {
            withContext(Dispatchers.IO) { store.save(profile) }
            reloadProfiles()
        } catch (failure: Exception) {
            if (failure is CancellationException) throw failure
            error = message(TextId.TARGET_SAVE_ERROR, failure.displayMessage())
        }
    }

    fun removeProfile(profile: Profile) {
        confirm = DeckConfirmation(TextId.REMOVE_TARGET, message(TextId.REMOVE_NAMED_TARGET, profile.name)) {
            scope.launch {
                try {
                    withContext(Dispatchers.IO) { store.remove(profile) }
                    reloadProfiles()
                } catch (failure: Exception) {
                    if (failure is CancellationException) throw failure
                    error = message(TextId.REMOVE_TARGET_ERROR, failure.displayMessage())
                }
            }
        }
    }

    fun openProfile(mode: WorkspaceState.Mode, profile: Profile) {
        page = DeckPage.WORKSPACE
        val workspace = workspace
        val focused = workspace.tab.panes.find { it.id == workspace.active }
        val destination = when {
            focused?.mode == WorkspaceState.Mode.EMPTY -> focused
            focused?.mode == mode && workspace.runtimes[focused.id]?.canConnect == true -> focused
            else -> workspace.tab.panes.find { it.mode == WorkspaceState.Mode.EMPTY }
        }
        if (destination == null) {
            val created = addTab()
            created.connect(created.tab.panes.first().id, mode, profile)
        } else {
            workspace.connect(destination.id, mode, profile)
        }
    }

    suspend fun verifyHost(endpoint: String, fingerprint: String): Boolean = withContext(Dispatchers.Main) {
        hostLock.withLock {
            val request = HostConfirmation(endpoint, fingerprint)
            hostConfirmation = request
            try {
                request.accepted.await()
            } finally {
                hostConfirmation = null
            }
        }
    }
}
