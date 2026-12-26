package de.florianwip.ktdeck.editors

import androidx.compose.foundation.ScrollState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import de.florianwip.ktdeck.LocalizedIOException
import de.florianwip.ktdeck.displayMessage
import de.florianwip.ktdeck.i18n.TextId
import de.florianwip.ktdeck.i18n.UiMessage
import de.florianwip.ktdeck.i18n.message
import java.awt.EventQueue
import java.nio.file.InvalidPathException
import java.nio.file.Path
import java.util.UUID
import java.util.concurrent.RejectedExecutionException

internal class EditorPaneState : AutoCloseable {
    private val openTabs = mutableStateListOf<EditorTab>()
    private var closed = false
    val documents: List<EditorTab> get() = openTabs

    var selected by mutableStateOf<EditorTab?>(null)
        private set
    var error by mutableStateOf<UiMessage?>(null)
        private set

    val localFiles: List<String> get() = openTabs.mapNotNull { it.file.path?.toString() }
    val selectedLocalFile: String? get() =
        selected?.file?.path?.toString() ?: openTabs.firstNotNullOfOrNull { it.file.path?.toString() }
    val hasUnsavedChanges: Boolean get() = openTabs.any { it.dirty }
    val isBusy: Boolean get() = openTabs.any { it.busy }

    fun contains(file: EditorFile): Boolean = openTabs.any { it.file == file }

    fun open(file: EditorFile) {
        if (closed) return
        val existing = openTabs.firstOrNull { it.file == file }
        if (existing != null) {
            select(existing)
            return
        }
        val tab = EditorTab(file)
        openTabs.add(tab)
        select(tab)
        execute(tab, file::read) { outcome ->
            outcome.onSuccess { document ->
                tab.baseline = document
                tab.value = TextFieldValue(document.text())
                tab.indentUnit = EditorIndentation.indentUnit(document.text())
            }.onFailure { failure ->
                tab.error = message(TextId.FILE_OPEN_FAILED, failure.displayMessage())
            }
        }
    }

    fun restore(files: List<String>, active: String?) {
        for (file in files) {
            try {
                open(EditorFile.local(Path.of(file)))
            } catch (failure: InvalidPathException) {
                error = message(TextId.FILE_PATH_OPEN_FAILED, failure.displayMessage())
            }
        }
        selected = openTabs.firstOrNull { it.file.path?.toString() == active } ?: openTabs.firstOrNull()
    }

    fun select(tab: EditorTab) {
        if (tab in openTabs) selected = tab
    }

    fun close(tab: EditorTab): Boolean {
        if (tab.busy) return false
        val index = openTabs.indexOf(tab)
        if (index < 0) return false
        openTabs.removeAt(index)
        if (selected === tab) selected = openTabs.getOrNull(index) ?: openTabs.lastOrNull()
        return true
    }

    fun moveTo(tab: EditorTab, target: EditorPaneState): Boolean {
        if (target === this || target.closed || tab.busy || tab !in openTabs) return false
        val existing = target.openTabs.firstOrNull { it.file == tab.file }
        if (existing != null) {
            target.select(existing)
            return false
        }
        close(tab)
        target.openTabs.add(tab)
        target.select(tab)
        return true
    }

    override fun close() {
        closed = true
        selected = null
        openTabs.clear()
    }

    fun save(tab: EditorTab? = selected) {
        if (tab == null) return
        val baseline = tab.baseline ?: return
        if (!tab.dirty || tab.busy || tab !in openTabs) return
        val text = tab.value.text
        tab.error = null
        execute(tab, { tab.file.save(baseline, text) }) { outcome ->
            outcome.onSuccess { saved ->
                tab.baseline = saved
                if (tab.value.text != saved.text()) {
                    tab.value = TextFieldValue(
                        saved.text(),
                        selection = TextRange(tab.value.selection.end.coerceAtMost(saved.text().length)),
                    )
                }
                tab.file.onSaved()
            }.onFailure { failure ->
                tab.error = message(TextId.FILE_SAVE_FAILED, failure.displayMessage())
            }
        }
    }

    private fun <T> execute(tab: EditorTab, work: () -> T, finished: (Result<T>) -> Unit) {
        tab.busy = true
        try {
            tab.file.worker.execute {
                val outcome = try {
                    Result.success(work())
                } catch (failure: Exception) {
                    Result.failure(failure)
                }
                EventQueue.invokeLater {
                    tab.busy = false
                    if (!closed && tab in openTabs) finished(outcome)
                }
            }
        } catch (failure: RejectedExecutionException) {
            tab.busy = false
            finished(Result.failure(LocalizedIOException(message(TextId.SFTP_DISCONNECTED), failure)))
        }
    }

}

internal class EditorTab(val file: EditorFile) {
    val id: UUID = UUID.randomUUID()
    val scroll = ScrollState(0)
    var baseline by mutableStateOf<TextDocument?>(null)
    var value by mutableStateOf(TextFieldValue())
    var busy by mutableStateOf(false)
    var error by mutableStateOf<UiMessage?>(null)
    var indentUnit = "  "

    private val undo = EditorHistory()
    private val redo = EditorHistory()

    val dirty: Boolean get() = baseline?.text()?.let { it != value.text } == true

    fun edit(edited: TextFieldValue) {
        if (busy) return
        if (edited.text != value.text) {
            undo.push(value.copy(composition = null))
            redo.clear()
        }
        value = edited
    }

    fun undo() {
        if (busy) return
        val previous = undo.pop() ?: return
        redo.push(value.copy(composition = null))
        value = previous
    }

    fun redo() {
        if (busy) return
        val next = redo.pop() ?: return
        undo.push(value.copy(composition = null))
        value = next
    }

    fun insertNewline() {
        if (busy || baseline == null) return
        val start = value.selection.min
        val end = value.selection.max
        val text = value.text
        val lineStart = if (start == 0) 0 else text.lastIndexOf('\n', start - 1) + 1
        val lineEnd = text.indexOf('\n', end).takeIf { it >= 0 } ?: text.length
        val newline = EditorIndentation.newline(
            file.name,
            indentUnit,
            text.substring(lineStart, start),
            text.substring(end, lineEnd),
        )
        edit(TextFieldValue(
            text.replaceRange(start, end + newline.skip, newline.text),
            selection = TextRange(start + newline.caret),
        ))
    }
}

private class EditorHistory {
    private val values = ArrayDeque<TextFieldValue>()
    private var characters = 0

    fun push(value: TextFieldValue) {
        values.addLast(value)
        characters += value.text.length
        while (values.size > 100 || values.size > 1 && characters > 4 * 1024 * 1024) {
            characters -= values.removeFirst().text.length
        }
    }

    fun pop(): TextFieldValue? {
        val value = values.removeLastOrNull() ?: return null
        characters -= value.text.length
        return value
    }

    fun clear() {
        values.clear()
        characters = 0
    }
}
