package de.florianwip.ktdeck.workspaces

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import de.florianwip.ktdeck.ConnectionFormState
import de.florianwip.ktdeck.DeckState
import de.florianwip.ktdeck.connections.Profile
import de.florianwip.ktdeck.editors.EditorFile
import de.florianwip.ktdeck.editors.EditorTabDrag
import de.florianwip.ktdeck.editors.EditorTabDragState
import de.florianwip.ktdeck.files.FileDragState
import de.florianwip.ktdeck.i18n.TextId
import java.math.BigDecimal
import java.util.UUID

internal class DeckWorkspace(initial: WorkspaceState.Tab, val app: DeckState) {

    var tab by mutableStateOf(initial)
        private set
    var active by mutableStateOf(initial.panes.first().id)
    val runtimes = mutableStateMapOf<UUID, DeckPane>()
    val tabDrag = EditorTabDragState()
    val fileDrag = FileDragState()

    init {
        for (pane in initial.panes) {
            if (pane.mode != WorkspaceState.Mode.EMPTY) runtimes[pane.id] = DeckPane(pane, app)
        }
    }

    fun rename(name: String) {
        if (name.isNotBlank()) tab = tab.named(name.trim())
    }

    fun changeMode(id: UUID, mode: WorkspaceState.Mode) {
        val pane = tab.panes.firstOrNull { it.id == id } ?: return
        if (pane.mode == mode) return
        val runtime = runtimes[id]
        app.confirmClose(listOfNotNull(runtime), TextId.SWITCH_PANE) { replaceMode(pane, mode) }
    }

    fun connect(id: UUID, mode: WorkspaceState.Mode, profile: Profile? = null) {
        val pane = tab.panes.firstOrNull { it.id == id } ?: return
        val runtime = if (pane.mode == mode) runtimes[id] else replaceMode(pane, mode)
        if (runtime?.canConnect != true) return
        active = id
        runtime.sftp?.showServer = true
        val preferred = profile ?: app.profiles.find { it.id == runtime.profileId }
        app.form = ConnectionFormState(preferred, mode, onSubmit = runtime::connect)
    }

    fun split(id: UUID, vertical: Boolean) {
        if (tab.panes.size < WorkspaceState.MAX_PANES) tab = tab.split(id, vertical)
    }

    fun merge(id: UUID, direction: WorkspaceState.Direction) {
        val neighbors = tab.neighbors(id, direction)
        if (neighbors.isEmpty()) return
        app.confirmClose(neighbors.mapNotNull { runtimes[it.id] }, TextId.MERGE_PANES) {
            for (neighbor in neighbors) runtimes.remove(neighbor.id)?.close()
            tab = tab.merge(id, direction)
            active = id
        }
    }

    fun closePane(id: UUID) {
        app.confirmClose(listOfNotNull(runtimes[id]), TextId.CLOSE_PANE) {
            runtimes.remove(id)?.close()
            tab = tab.closePane(id)
            if (tab.panes.none { it.id == active }) active = tab.panes.first().id
        }
    }

    fun resize(vertical: Boolean, from: BigDecimal, to: BigDecimal) {
        tab = tab.moveBoundary(vertical, from, to)
    }

    fun openEditor(source: UUID, file: EditorFile) {
        val editors = tab.panes.mapNotNull { runtimes[it.id]?.editor }
        val existing = editors.firstOrNull { it.contains(file) }
            ?: editors.firstOrNull { it.documents.isEmpty() }
            ?: editors.firstOrNull()
        if (existing != null) {
            existing.open(file)
            return
        }

        var empty = tab.panes.firstOrNull { it.mode == WorkspaceState.Mode.EMPTY }
        if (empty == null && tab.panes.size < WorkspaceState.MAX_PANES) {
            val sourcePane = tab.panes.first { it.id == source }
            val vertical = sourcePane.bounds.right.subtract(sourcePane.bounds.x).toDouble() >= 0.45
            tab = tab.split(source, vertical)
            empty = tab.panes.firstOrNull { it.mode == WorkspaceState.Mode.EMPTY }
        }
        if (empty == null) {
            val next = app.addTab()
            next.openEditor(next.tab.panes.first().id, file)
        } else {
            replaceMode(empty, WorkspaceState.Mode.EDITOR)?.editor?.open(file)
        }
    }

    fun dropEditor(id: UUID, drag: EditorTabDrag) {
        if (!drag.canMove) return
        val pane = tab.panes.firstOrNull { it.id == id && it.mode == WorkspaceState.Mode.EMPTY } ?: return
        val editor = replaceMode(pane, WorkspaceState.Mode.EDITOR)?.editor ?: return
        drag.moveTo(editor)
    }

    fun snapshot(): WorkspaceState.Tab {
        return tab.withPanes(tab.panes.map { runtimes[it.id]?.snapshot(it) ?: it })
    }

    fun close() {
        runtimes.values.forEach(DeckPane::close)
        runtimes.clear()
    }

    private fun replaceMode(pane: WorkspaceState.Pane, mode: WorkspaceState.Mode): DeckPane? {
        runtimes.remove(pane.id)?.close()
        val updated = pane.contents(mode, null, null, null, null)
        val runtime = if (mode == WorkspaceState.Mode.EMPTY) null else DeckPane(updated, app)
        if (runtime != null) runtimes[pane.id] = runtime
        tab = tab.withPanes(tab.panes.map { if (it.id == pane.id) updated else it })
        active = pane.id
        return runtime
    }
}
