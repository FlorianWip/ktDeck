package de.florianwip.ktdeck

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.WindowPlacement
import androidx.compose.ui.window.WindowPosition
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import de.florianwip.ktdeck.about.startupChangelog
import de.florianwip.ktdeck.components.DeckTheme
import de.florianwip.ktdeck.connections.ProfileStore
import de.florianwip.ktdeck.i18n.LocalStrings
import de.florianwip.ktdeck.i18n.TextId
import de.florianwip.ktdeck.i18n.message
import de.florianwip.ktdeck.window.MIN_WINDOW_HEIGHT
import de.florianwip.ktdeck.window.MIN_WINDOW_WIDTH
import de.florianwip.ktdeck.window.WindowStatePersistence
import de.florianwip.ktdeck.window.desktopWorkAreas
import de.florianwip.ktdeck.window.observe
import de.florianwip.ktdeck.workspaces.WorkspaceState
import java.awt.Dimension
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.jetbrains.skia.Image

internal val appLogo by lazy {
    val stream = checkNotNull(DeckState::class.java.getResourceAsStream("/de/florianwip/ktdeck/icons/app.png"))
    stream.use { BitmapPainter(Image.makeFromEncoded(it.readBytes()).toComposeImageBitmap()) }
}

fun main() = application {
    val scope = rememberCoroutineScope()
    val app = remember(scope) { openDeck(ProfileStore.open(), scope) }

    LaunchedEffect(app) {
        if (app.preferences.checkUpdatesOnStartup) app.updates.check(manual = false)
    }

    val windowPersistence = remember(app) {
        val saved = runCatching { app.store.windowState() }.getOrNull()
        val initial = saved?.copy(bounds = saved.bounds.fit(desktopWorkAreas()))
        WindowStatePersistence(initial, saved, app.store::saveWindowState)
    }
    val initialWindow = windowPersistence.initial
    val state = rememberWindowState(
        size = initialWindow?.bounds?.size ?: DpSize(1220.dp, 750.dp),
        position = initialWindow?.bounds?.position ?: WindowPosition.Aligned(Alignment.Center),
        placement = initialWindow?.placement ?: WindowPlacement.Floating
    )
    val saveWindowState: suspend () -> Unit = {
        windowPersistence.record(state.observe())
        withContext(Dispatchers.IO) { windowPersistence.flushSafely() }
    }
    val quit = {
        app.quit {
            scope.launch {
                saveWindowState()
                exitApplication()
            }
        }
    }

    LaunchedEffect(state, windowPersistence) {
        snapshotFlow { state.observe() }.collectLatest { observation ->
            windowPersistence.record(observation)
            delay(250)
            withContext(Dispatchers.IO) { windowPersistence.flushSafely() }
        }
    }

    DisposableEffect(state, windowPersistence) {
        val shutdown = windowPersistence.saveOnShutdown(state)
        onDispose(shutdown::close)
    }

    LaunchedEffect(app) {
        var saved = if (app.startup == null) app.snapshot().properties() else null
        snapshotFlow {
            if (app.startup == null && !app.importingConfiguration) app.snapshot().properties() to app.preferences.autosave else null
        }.filterNotNull().collectLatest { (snapshot, enabled) ->
            if (saved == null) saved = snapshot
            if (!enabled || snapshot == saved) return@collectLatest
            delay(300)
            if (!app.quitting && !app.importingConfiguration && app.saveWorkspace(report = false)) saved = snapshot
        }
    }

    Window(
        onCloseRequest = quit,
        title = if (java.lang.Boolean.getBoolean("ktdeck.dev")) "ktDeck Dev" else "ktDeck",
        state = state,
        icon = appLogo,
        onPreviewKeyEvent = { event -> workspaceShortcut(app, event) }
    ) {
        SideEffect { window.minimumSize = Dimension(MIN_WINDOW_WIDTH, MIN_WINDOW_HEIGHT) }
        val systemDark = isSystemInDarkTheme()
        val dark = when (app.preferences.theme) {
            ThemeOption.SYSTEM -> systemDark
            ThemeOption.DARK -> true
            ThemeOption.LIGHT -> false
        }
        CompositionLocalProvider(LocalStrings provides app.strings, LocalPreferences provides app.preferences) {
            DeckTheme(dark) {
                DeckWindow(app, installUpdate = { app.installUpdate(saveWindowState) { exitApplication() } })
            }
        }
    }
}

internal fun openDeck(
    store: ProfileStore,
    scope: CoroutineScope,
    previewReleaseNotes: Boolean = java.lang.Boolean.getBoolean("ktdeck.dev"),
): DeckState {
    val loadedPreferences = runCatching { store.preferences() }
    val preferences = loadedPreferences.getOrDefault(DeckPreferences())
    val state = runCatching { if (preferences.startup != StartupOption.EMPTY) store.lastWorkspace() else null }
    val saved = runCatching { if (preferences.startup == StartupOption.ASK) store.savedWorkspaces() else emptyList() }
    val session = if (preferences.startup == StartupOption.RESUME) state.getOrNull() else null
    val startup = if (preferences.startup == StartupOption.ASK) {
        StartupWorkspaces(state.getOrNull(), saved.getOrDefault(emptyList()))
    } else null
    val releaseNotes = runCatching { startupChangelog(store, previewReleaseNotes) }.onFailure { failure ->
        System.getLogger("ktDeck").log(System.Logger.Level.WARNING, "Could not load the startup changelog", failure)
    }.getOrNull()
    val desktop = DeckState(store, scope, session ?: WorkspaceState.initial(), preferences, startup, releaseNotes)
    val failure = loadedPreferences.exceptionOrNull() ?: state.exceptionOrNull() ?: saved.exceptionOrNull()
    if (failure != null) desktop.error = message(TextId.SETTINGS_LOAD_ERROR, failure.displayMessage())
    return desktop
}

private fun workspaceShortcut(app: DeckState, event: KeyEvent): Boolean {
    val shortcut = event.isMetaPressed || event.isCtrlPressed && event.isShiftPressed
    if (!shortcut || event.type != KeyEventType.KeyDown || app.startup != null || app.savedWorkspacePicker != null || app.importingConfiguration ||
        app.form != null || app.confirm != null || app.quitting || app.releaseNotes != null
    ) return false
    return when (event.key) {
        Key.T -> {
            app.addTab()
            true
        }
        Key.W -> {
            app.closeTab(app.selected)
            true
        }
        else -> false
    }
}
