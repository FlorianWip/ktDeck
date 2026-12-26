package de.florianwip.ktdeck.connections

import de.florianwip.ktdeck.workspaces.WorkspaceState
import java.util.UUID
import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ProfileStoreWorkspaceTest {
    @Test
    fun restoresDockerPaneWithItsConnectionProfile() {
        val folder = createTempDirectory("ktdeck-docker-workspace-").toFile()
        try {
            val store = ProfileStore(folder.toPath())
            val profile = UUID.randomUUID()
            val tab = WorkspaceState.Tab.empty("Docker")
            val pane = tab.panes.single().contents(WorkspaceState.Mode.DOCKER, profile, null, null, null)
            store.saveWorkspace(WorkspaceState(0, listOf(tab.withPanes(listOf(pane)))))

            val restored = requireNotNull(ProfileStore(folder.toPath()).lastWorkspace()).tabs.single().panes.single()
            assertEquals(WorkspaceState.Mode.DOCKER, restored.mode)
            assertEquals(profile, restored.profile)
            assertEquals(pane.id, restored.id)
        } finally {
            folder.deleteRecursively()
        }
    }

    @Test
    fun savedTabsAndLastSessionAreIndependent() {
        val folder = createTempDirectory("ktdeck-workspaces-").toFile()
        try {
            val store = ProfileStore(folder.toPath())
            val earlier = WorkspaceState.Tab.empty("Übersicht")
            val split = earlier.split(earlier.panes.single().id, true)
            val another = WorkspaceState.Tab.empty("Notizen")
            assertNull(store.lastWorkspace())
            assertEquals(emptyList(), store.savedWorkspaces())
            store.saveWorkspaceTab(split)
            assertNull(store.lastWorkspace())
            store.saveWorkspace(WorkspaceState(1, listOf(earlier, another)))
            store.saveWorkspaceTab(another)
            store.saveWorkspaceTab(split.named("Umbenannt"))

            val reopened = ProfileStore(folder.toPath())
            val saved = reopened.savedWorkspaces()
            assertEquals(listOf("Notizen", "Umbenannt"), saved.map { it.name })
            val named = saved.single { it.id == earlier.id }
            assertEquals(split.panes.map { it.bounds }, named.panes.map { it.bounds })
            val lastSession = requireNotNull(reopened.lastWorkspace())
            assertEquals(1, lastSession.selected)
            assertEquals(listOf("Übersicht", "Notizen"), lastSession.tabs.map { it.name })
            assertEquals(1, lastSession.tabs.first().panes.size)
        } finally {
            folder.deleteRecursively()
        }
    }
}
