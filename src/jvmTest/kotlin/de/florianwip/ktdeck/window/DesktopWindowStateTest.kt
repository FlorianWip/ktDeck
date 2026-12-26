package de.florianwip.ktdeck.window

import androidx.compose.ui.window.WindowPlacement
import de.florianwip.ktdeck.connections.ProfileStore
import java.awt.Rectangle
import java.util.Properties
import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class DesktopWindowStateTest {
    @Test
    fun restoresTheWindowIndependentlyOfWorkspaceAutosave() {
        val folder = createTempDirectory("ktdeck-window-")
        try {
            val store = ProfileStore(folder)
            assertNull(store.windowState())
            store.savePreferences(store.preferences().copy(autosave = false))

            for (placement in WindowPlacement.entries) {
                val state = DesktopWindowState(WindowBounds(-1340, 110, 1024, 730), placement)
                store.saveWindowState(state)
                assertEquals(state, ProfileStore(folder).windowState())
            }
            assertNull(store.lastWorkspace())
        } finally {
            folder.toFile().deleteRecursively()
        }
    }

    @Test
    fun keepsFloatingBoundsWhileFullscreenOrMinimized() {
        val original = WindowBounds(135, 80, 1100, 690)
        val adjusted = WindowBounds(96, 130, 980, 740)
        val fullscreen = WindowBounds(0, 0, 1920, 1080)
        val saved = mutableListOf<DesktopWindowState>()
        val persistence = WindowStatePersistence(null) { saved.add(it) }

        persistence.record(WindowObservation(original, WindowPlacement.Floating, minimized = false))
        persistence.record(WindowObservation(fullscreen, WindowPlacement.Fullscreen, minimized = false))
        persistence.record(WindowObservation(fullscreen, WindowPlacement.Floating, minimized = true))
        persistence.flush()
        assertEquals(DesktopWindowState(original, WindowPlacement.Fullscreen), saved.single())

        persistence.record(WindowObservation(fullscreen, WindowPlacement.Floating, minimized = false))
        persistence.flush()
        assertEquals(1, saved.size)

        persistence.record(WindowObservation(adjusted, WindowPlacement.Floating, minimized = false))
        persistence.flush()
        assertEquals(DesktopWindowState(adjusted, WindowPlacement.Floating), saved.last())
    }

    @Test
    fun retainsVisibleGeometryAndRecoversAfterDisconnectingAMonitor() {
        val primary = Rectangle(0, 24, 1440, 820)
        val secondary = Rectangle(-1600, 0, 1600, 1000)
        val original = WindowBounds(-1510, 90, 1100, 700)
        val spanning = WindowBounds(-800, 100, 1400, 690)
        assertEquals(original, original.fit(listOf(primary, secondary)))
        assertEquals(spanning, spanning.fit(listOf(primary, secondary)))
        assertEquals(WindowBounds(170, 84, 1100, 700), original.fit(listOf(primary)))
        assertEquals(WindowBounds(0, 24, 1440, 820), WindowBounds(100, 100, 1920, 1080).fit(listOf(primary)))
    }

    @Test
    fun ignoresInvalidGeometryAndTreatsUnknownPlacementAsFloating() {
        val values = Properties().apply {
            setProperty("x", "32")
            setProperty("y", "40")
            setProperty("width", "900")
            setProperty("height", "650")
            setProperty("placement", "Unknown")
        }
        assertEquals(DesktopWindowState(WindowBounds(32, 40, 900, 650), WindowPlacement.Floating),
            DesktopWindowState.parse(values))
        values.setProperty("width", "-1")
        assertNull(DesktopWindowState.parse(values))
    }
}
