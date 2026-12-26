package de.florianwip.ktdeck.window

import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.window.WindowPlacement
import androidx.compose.ui.window.WindowState

internal class WindowStatePersistence(
    val initial: DesktopWindowState?,
    stored: DesktopWindowState? = initial,
    private val write: (DesktopWindowState) -> Unit
) {
    @Volatile
    private var latest = initial
    private var lastWritten = stored
    private var expandedBounds: WindowBounds? = null
    private val writeLock = Any()

    @Synchronized
    fun record(observation: WindowObservation) {
        if (observation.minimized) return
        val old = latest
        val bounds = observation.bounds
        if (observation.placement == WindowPlacement.Floating) {
            if (bounds == null) return
            // Some window managers report the new placement before restoring the floating size.
            // Keep the normal bounds during that intermediate event.
            if (expandedBounds?.sameSize(bounds) == true && old != null && old.bounds != bounds) return
            expandedBounds = null
            latest = DesktopWindowState(bounds, WindowPlacement.Floating)
        } else {
            if (bounds != null) expandedBounds = bounds
            latest = old?.copy(placement = observation.placement) ?: return
        }
    }

    fun flush() {
        synchronized(writeLock) {
            val current = latest ?: return
            if (current == lastWritten) return
            write(current)
            lastWritten = current
        }
    }

    fun flushSafely() {
        runCatching { flush() }.onFailure { failure ->
            System.getLogger("ktDeck").log(System.Logger.Level.WARNING, "Could not save the window state", failure)
        }
    }

    /** The development watcher stops the JVM without closing the Compose window first. */
    fun saveOnShutdown(state: WindowState): AutoCloseable {
        val runtime = Runtime.getRuntime()
        val hook = Thread({
            val snapshot = Snapshot.takeSnapshot()
            try {
                record(snapshot.enter { state.observe() })
            } finally {
                snapshot.dispose()
            }
            flushSafely()
        }, "ktDeck window state")
        runtime.addShutdownHook(hook)
        return AutoCloseable { runCatching { runtime.removeShutdownHook(hook) } }
    }
}
