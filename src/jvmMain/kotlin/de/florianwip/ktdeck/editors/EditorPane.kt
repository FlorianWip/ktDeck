package de.florianwip.ktdeck.editors

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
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
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.florianwip.ktdeck.LocalPreferences
import de.florianwip.ktdeck.components.DeckAction
import de.florianwip.ktdeck.components.DeckTextButton
import de.florianwip.ktdeck.components.DeckTheme
import de.florianwip.ktdeck.components.Glyph
import de.florianwip.ktdeck.i18n.LocalStrings
import de.florianwip.ktdeck.i18n.TextId
import java.awt.EventQueue
import java.awt.FileDialog
import java.awt.Frame

@Composable
internal fun EditorPane(
    state: EditorPaneState,
    modifier: Modifier = Modifier,
    tabDrag: EditorTabDragState? = null,
) {
    val strings = LocalStrings.current
    val colors = DeckTheme.colors
    val selected = state.selected
    var pendingClose by remember(state) { mutableStateOf<EditorTab?>(null) }

    Column(
        modifier
            .fillMaxSize()
            .onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown || !(event.isCtrlPressed || event.isMetaPressed)) {
                    return@onPreviewKeyEvent false
                }
                when (event.key) {
                    Key.O -> selectFiles(state, strings(TextId.OPEN_FILES))
                    Key.S -> state.save()
                    else -> return@onPreviewKeyEvent false
                }
                true
            }
            .editorTabDropTarget(tabDrag) { it.moveTo(state) },
    ) {
        Row(
            Modifier.fillMaxWidth().height(32.dp).padding(horizontal = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(3.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (state.documents.isNotEmpty()) {
                val tabList = rememberLazyListState()
                LaunchedEffect(selected) {
                    if (selected == null) return@LaunchedEffect
                    val index = state.documents.indexOf(selected)
                    if (index >= 0 && tabList.layoutInfo.visibleItemsInfo.none { it.index == index }) {
                        tabList.scrollToItem(index)
                    }
                }
                LazyRow(
                    modifier = Modifier.weight(1f),
                    state = tabList,
                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    items(state.documents, key = { it.id }) { tab ->
                        val active = tab === selected
                        val shape = RoundedCornerShape(topStart = 5.dp, topEnd = 5.dp)
                        Row(
                            Modifier.background(if (active) colors.tint else colors.canvas, shape)
                                .editorTabDrag(tabDrag, state, tab),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                if (tab.dirty) "● ${tab.file.name}" else tab.file.name,
                                modifier = Modifier.widthIn(max = 210.dp)
                                    .selectable(selected = active, role = Role.Tab) { state.select(tab) }
                                    .padding(start = 8.dp, end = 5.dp, top = 5.dp, bottom = 5.dp),
                                color = if (active) colors.onTint else colors.muted,
                                fontSize = 12.sp,
                                fontWeight = if (active) FontWeight.Medium else FontWeight.Normal,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            DeckAction(
                                Glyph.CLOSE, strings(TextId.CLOSE_FILE), enabled = !tab.busy,
                                color = if (active) colors.onTint else colors.muted
                            ) {
                                if (tab.dirty) pendingClose = tab else state.close(tab)
                            }
                        }
                    }
                }
            } else {
                Spacer(Modifier.weight(1f))
            }
            DeckAction(Glyph.FOLDER, strings(TextId.OPEN_FILE)) { selectFiles(state, strings(TextId.OPEN_FILES)) }
            DeckAction(Glyph.SAVE, strings(TextId.SAVE_FILE), enabled = selected?.dirty == true && !selected.busy) {
                state.save()
            }
        }

        val shape = RoundedCornerShape(8.dp)
        Column(
            Modifier.fillMaxWidth().weight(1f)
                .padding(start = 8.dp, end = 8.dp, bottom = 8.dp)
                .background(colors.paper, shape)
                .border(1.dp, colors.line, shape),
        ) {
            if (selected == null) {
                Box(Modifier.fillMaxWidth().weight(1f).padding(12.dp), contentAlignment = Alignment.Center) {
                    Text(strings(TextId.EDITOR_EMPTY), color = colors.muted, fontSize = 13.sp)
                }
            } else if (selected.baseline == null) {
                Box(Modifier.fillMaxWidth().weight(1f).padding(12.dp), contentAlignment = Alignment.Center) {
                    Text(
                        selected.error?.let(strings::invoke) ?: strings(TextId.FILE_LOADING),
                        color = if (selected.error != null) colors.red else colors.muted,
                        fontSize = 13.sp,
                    )
                }
            } else {
                key(selected) {
                    EditorText(selected, Modifier.weight(1f))
                }
            }
            val status = when {
                selected?.error != null -> strings(requireNotNull(selected.error))
                selected?.busy == true && selected.baseline != null -> strings(TextId.SAVING)
                state.error != null -> state.error?.let(strings::invoke)
                else -> selected?.file?.location
            }
            if (status != null && (selected?.baseline != null || selected?.error == null)) {
                Text(
                    status,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 5.dp),
                    color = if (selected?.error != null || state.error != null) colors.red else colors.muted,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    fontSize = 11.sp,
                )
            }
        }
    }

    pendingClose?.let { tab ->
        AlertDialog(
            onDismissRequest = { pendingClose = null },
            title = { Text(strings(TextId.UNSAVED_CHANGES)) },
            text = { Text(strings(TextId.DISCARD_FILE_CHANGES, tab.file.name)) },
            confirmButton = {
                DeckTextButton(strings(TextId.DISCARD), color = colors.red) {
                    state.close(tab)
                    pendingClose = null
                }
            },
            dismissButton = {
                DeckTextButton(strings(TextId.CANCEL), color = colors.muted) { pendingClose = null }
            },
        )
    }
}

@Composable
private fun EditorText(tab: EditorTab, modifier: Modifier) {
    val strings = LocalStrings.current
    val colors = DeckTheme.colors
    val settings = LocalPreferences.current
    val transform = remember(tab.file.name, colors.ink, colors.paper) {
        EditorSyntax(tab.file.name, colors.paper)
    }
    BasicTextField(
        value = tab.value,
        onValueChange = tab::edit,
        modifier = modifier
            .fillMaxWidth()
            .onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                val shortcut = event.isCtrlPressed || event.isMetaPressed
                when {
                    shortcut && event.key == Key.Z && event.isShiftPressed -> tab.redo()
                    shortcut && event.key == Key.Z -> tab.undo()
                    event.isCtrlPressed && event.key == Key.Y -> tab.redo()
                    !shortcut && (event.key == Key.Enter || event.key == Key.NumPadEnter) -> tab.insertNewline()
                    else -> return@onPreviewKeyEvent false
                }
                true
            }
            .verticalScroll(tab.scroll)
            .padding(10.dp)
            .semantics { contentDescription = strings(TextId.FILE_CONTENT) },
        readOnly = tab.busy,
        textStyle = TextStyle(color = colors.ink, fontSize = settings.editorFontSize.sp, lineHeight = (settings.editorFontSize + 5).sp,
            fontFamily = FontFamily.Monospace),
        cursorBrush = SolidColor(colors.ink),
        visualTransformation = transform,
    )
}

private fun selectFiles(state: EditorPaneState, title: String) {
    EventQueue.invokeLater {
        val dialog = FileDialog(null as Frame?, title, FileDialog.LOAD)
        try {
            dialog.isMultipleMode = true
            dialog.directory = state.selected?.file?.path?.parent?.toString() ?: System.getProperty("user.home")
            dialog.isVisible = true
            for (file in dialog.files) state.open(EditorFile.local(file.toPath()))
        } finally {
            dialog.dispose()
        }
    }
}
