package de.florianwip.ktdeck.files

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.isCtrlPressed as pointerCtrlPressed
import androidx.compose.ui.input.pointer.isMetaPressed as pointerMetaPressed
import androidx.compose.ui.input.pointer.isShiftPressed as pointerShiftPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.florianwip.ktdeck.components.ConnectionCard
import de.florianwip.ktdeck.components.ConnectionKind
import de.florianwip.ktdeck.components.ConnectionPrompt
import de.florianwip.ktdeck.components.DeckAction
import de.florianwip.ktdeck.components.DeckField
import de.florianwip.ktdeck.components.DeckIcon
import de.florianwip.ktdeck.components.DeckTextButton
import de.florianwip.ktdeck.components.DeckTheme
import de.florianwip.ktdeck.components.DeckTooltip
import de.florianwip.ktdeck.components.Glyph
import de.florianwip.ktdeck.displayMessage
import de.florianwip.ktdeck.editors.EditorFile
import de.florianwip.ktdeck.i18n.DeckStrings
import de.florianwip.ktdeck.i18n.LocalStrings
import de.florianwip.ktdeck.i18n.TextId
import de.florianwip.ktdeck.i18n.UiMessage
import de.florianwip.ktdeck.i18n.message
import java.nio.file.FileSystems
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

internal val SftpSideBySideWidth = 730.dp

@Composable
internal fun SftpPane(
    state: SftpPaneState,
    drag: FileDragState,
    connect: () -> Unit,
    openEditor: (EditorFile) -> Unit
) {
    val strings = LocalStrings.current
    val colors = DeckTheme.colors
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val compact = maxWidth < SftpSideBySideWidth
        Column(Modifier.fillMaxSize().padding(start = 3.dp, top = 3.dp, end = 3.dp, bottom = 2.dp)) {
            val error = state.error?.let(strings::invoke)
            if (compact && !state.showServer && error != null) {
                Text(error, Modifier.padding(bottom = 4.dp), color = colors.red, fontSize = 12.sp, maxLines = 2,
                    overflow = TextOverflow.Ellipsis)
            }
            Row(Modifier.fillMaxWidth().weight(1f), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                if (!compact || !state.showServer) {
                    ConnectionCard(Modifier.weight(1f).fillMaxHeight()) {
                        FileBrowser(state, state.local, drag, connect, openEditor)
                    }
                }
                if (!compact || state.showServer) {
                    ConnectionCard(Modifier.weight(1f).fillMaxHeight()) {
                        FileBrowser(state, state.remote, drag, connect, openEditor)
                    }
                }
            }
        }
    }

    if (state.showTransfers) TransferHistory(state) { state.showTransfers = false }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FileBrowser(
    state: SftpPaneState,
    browser: FileBrowserState,
    drag: FileDragState,
    connect: () -> Unit,
    openEditor: (EditorFile) -> Unit
) {
    var address by remember(browser.path) { mutableStateOf(browser.path) }
    var menu by remember { mutableStateOf(false) }
    var newFolder by remember { mutableStateOf(false) }
    var selectFolder by remember { mutableStateOf(false) }
    var anchor by remember(browser.path) { mutableStateOf<String?>(null) }
    var selectionKeys by remember { mutableStateOf(SelectionKeys()) }
    val listFocus = remember { FocusRequester() }
    val pathFocus = remember { FocusRequester() }
    val strings = LocalStrings.current
    val colors = DeckTheme.colors
    val current = browser.view
    val other = if (browser.server) state.local else state.remote
    val available = !browser.server || state.connection != null

    fun select(entry: FilesView.Entry, keys: SelectionKeys = SelectionKeys()) {
        val entries = browser.view?.entries.orEmpty()
        val end = entries.indexOfFirst { it.name == entry.name }
        if (end < 0) return
        val start = entries.indexOfFirst { it.name == anchor }
        browser.selected = when {
            keys.range && start >= 0 -> {
                val range = entries.subList(minOf(start, end), maxOf(start, end) + 1)
                range.mapTo(mutableSetOf()) { it.name }
            }
            keys.toggle && entry.name in browser.selected -> browser.selected - entry.name
            keys.toggle -> browser.selected + entry.name
            else -> setOf(entry.name)
        }
        if (!keys.range) anchor = entry.name
    }

    fun copySelection() {
        val selection = browser.selection(state.connection) ?: return
        try {
            FileClipboard.copy(selection)
        } catch (failure: Exception) {
            browser.error = failure.displayMessage()
        }
    }

    fun paste() {
        try {
            val files = FileClipboard.paste()
            if (files == null) {
                browser.error = message(TextId.CLIPBOARD_EMPTY)
            } else {
                state.copy(files, browser)
            }
        } catch (failure: Exception) {
            browser.error = failure.displayMessage()
        }
    }

    Column(Modifier.fillMaxSize().background(colors.paper)) {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val narrow = maxWidth < 245.dp
            val showProfile = browser.server && maxWidth >= 380.dp
            Row(
                Modifier.fillMaxWidth().height(36.dp).background(colors.field).padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                val profile = state.connectedProfile
                val origin = if (browser.server) profile?.endpoint() ?: strings(TextId.SERVER_FILES) else strings(TextId.LOCAL_FILES)
                DeckTooltip(origin) {
                    DeckIcon(if (browser.server) Glyph.SERVER else Glyph.DEVICES, origin, color = colors.blue)
                }
                if (showProfile && profile != null) {
                    Text(profile.name, Modifier.widthIn(max = 104.dp).padding(horizontal = 3.dp), color = colors.muted,
                        fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                if (!narrow) {
                    DeckAction(Glyph.UP, strings(TextId.PARENT_FOLDER), current?.parent != null) {
                        current?.parent?.let { state.browse(browser, it) }
                    }
                }
                BasicTextField(
                    if (available) address else "",
                    { address = it },
                    Modifier.weight(1f).focusRequester(pathFocus)
                        .semantics { contentDescription = if (browser.server) strings(TextId.SERVER_PATH) else strings(TextId.LOCAL_PATH) }
                        .background(if (available) colors.paper else colors.field, RoundedCornerShape(5.dp))
                        .border(1.dp, colors.line, RoundedCornerShape(5.dp)).padding(4.dp).onPreviewKeyEvent {
                        if ((it.key == Key.Enter || it.key == Key.NumPadEnter) && it.type == KeyEventType.KeyDown) {
                            if (address.isNotBlank()) state.browse(browser, address)
                            true
                        } else {
                            false
                        }
                    },
                    textStyle = TextStyle(color = colors.ink, fontSize = 12.sp),
                    cursorBrush = SolidColor(colors.blue),
                    enabled = available,
                    singleLine = true
                )
                val selection = browser.selection(state.connection)
                val canTransfer = selection != null && state.canCopy(selection, other)
                if (!narrow) {
                    DeckAction(Glyph.REFRESH, strings(TextId.REFRESH), enabled = available && !browser.loading) { state.browse(browser) }
                    DeckAction(Glyph.FOLDER_ADD, strings(TextId.NEW_FOLDER), enabled = state.canModify(browser)) { newFolder = true }
                    DeckAction(
                        if (browser.server) Glyph.DOWNLOAD else Glyph.UPLOAD,
                        if (browser.server) strings(TextId.DOWNLOAD) else strings(TextId.UPLOAD),
                        enabled = canTransfer
                    ) {
                        browser.selection(state.connection)?.let { state.copy(it, other) }
                    }
                }
                Box {
                    DeckAction(Glyph.MORE, strings(TextId.FILE_ACTIONS), enabled = available) { menu = true }
                    DropdownMenu(menu && available, { menu = false }) {
                        if (narrow) {
                            DropdownMenuItem(
                                text = { Text(strings(TextId.PARENT_FOLDER)) },
                                enabled = current?.parent != null,
                                onClick = {
                                    menu = false
                                    current?.parent?.let { state.browse(browser, it) }
                                }
                            )
                            DropdownMenuItem(
                                text = { Text(if (browser.server) strings(TextId.DOWNLOAD) else strings(TextId.UPLOAD)) },
                                enabled = canTransfer,
                                onClick = {
                                    menu = false
                                    browser.selection(state.connection)?.let { state.copy(it, other) }
                                }
                            )
                        }
                        DropdownMenuItem(
                            text = { Text(strings(TextId.REFRESH)) },
                            trailingIcon = { ShortcutHint("R") },
                            onClick = {
                                menu = false
                                state.browse(browser)
                            }
                        )
                        DropdownMenuItem(
                            text = { Text(strings(TextId.NEW_FOLDER)) },
                            trailingIcon = { ShortcutHint("N", shift = true) },
                            enabled = state.canModify(browser),
                            onClick = {
                                menu = false
                                newFolder = true
                            }
                        )
                        DropdownMenuItem(
                            text = { Text(strings(TextId.UNDO_FOLDER)) },
                            trailingIcon = { ShortcutHint("Z") },
                            enabled = state.canModify(browser) && browser.undoFolder != null,
                            onClick = {
                                menu = false
                                state.undoNewFolder(browser)
                            }
                        )
                        if (!browser.server) {
                            DropdownMenuItem(text = { Text(strings(TextId.CHOOSE_LOCAL_FOLDER)) }, onClick = {
                                menu = false
                                selectFolder = true
                            })
                        }
                        DropdownMenuItem(
                            text = { Text(if (state.showHidden) strings(TextId.HIDE_HIDDEN) else strings(TextId.HIDDEN_FILES)) },
                            onClick = {
                                menu = false
                                state.toggleHidden()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text(strings(TextId.COPY)) },
                            trailingIcon = { ShortcutHint("C") },
                            enabled = browser.selection(state.connection) != null,
                            onClick = {
                                menu = false
                                copySelection()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text(strings(TextId.PASTE)) },
                            trailingIcon = { ShortcutHint("V") },
                            enabled = state.canModify(browser),
                            onClick = {
                                menu = false
                                paste()
                            }
                        )
                        val selectedFile = current?.entries?.singleOrNull {
                            it.name in browser.selected && it.kind == FilesView.Kind.FILE
                        }
                        DropdownMenuItem(
                            text = { Text(strings(TextId.OPEN_IN_EDITOR)) },
                            enabled = selectedFile != null,
                            onClick = {
                                menu = false
                                if (selectedFile != null) state.open(browser, selectedFile, openEditor)
                            }
                        )
                    }
                }
            }
        }
        HorizontalDivider(color = colors.line)
        val connectionError = if (browser.server) state.error?.let(strings::invoke) else null
        if (connectionError != null) {
            Text(connectionError, Modifier.padding(6.dp), color = colors.red, fontSize = 12.sp,
                maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        if (!available) {
            Box(Modifier.weight(1f).fillMaxWidth()) {
                ConnectionPrompt(ConnectionKind.SFTP, state.opening, connect)
            }
        } else {
            if (browser.error != null) {
                Text(browser.error?.let(strings::invoke).orEmpty(), Modifier.padding(6.dp), color = colors.red, fontSize = 12.sp)
            }

            BoxWithConstraints(
                Modifier.weight(1f).fillMaxWidth()
                    .focusRequester(listFocus)
                    .onPreviewKeyEvent { event ->
                        if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                        val shortcut = event.isMetaPressed || event.isCtrlPressed
                        if (shortcut && !event.isAltPressed) {
                            when {
                                event.key == Key.N && event.isShiftPressed && state.canModify(browser) -> newFolder = true
                                event.isShiftPressed -> return@onPreviewKeyEvent false
                                event.key == Key.C -> copySelection()
                                event.key == Key.V -> paste()
                                event.key == Key.Z -> state.undoNewFolder(browser)
                                event.key == Key.R -> state.browse(browser)
                                event.key == Key.L -> pathFocus.requestFocus()
                                event.key == Key.A -> {
                                    browser.selected = current?.entries.orEmpty().mapTo(mutableSetOf()) { it.name }
                                }
                                else -> return@onPreviewKeyEvent false
                            }
                            return@onPreviewKeyEvent true
                        }

                        when {
                            event.key == Key.Enter || event.key == Key.NumPadEnter -> {
                                val entry = current?.entries?.firstOrNull { it.name in browser.selected }
                                    ?: return@onPreviewKeyEvent false
                                state.open(browser, entry, openEditor)
                            }
                            event.key == Key.F5 -> state.browse(browser)
                            event.key == Key.Backspace || event.isAltPressed && event.key == Key.DirectionUp -> {
                                val parent = current?.parent ?: return@onPreviewKeyEvent false
                                state.browse(browser, parent)
                            }
                            event.key == Key.Escape -> browser.selected = emptySet()
                            else -> return@onPreviewKeyEvent false
                        }
                        true
                    }
                    .focusable()
                    .pointerInput(listFocus) {
                        awaitEachGesture {
                            awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                            listFocus.requestFocus()
                        }
                    }
                    .fileDropZone(drag, accepts = { state.canCopy(it, browser) }) { state.copy(it, browser) }
                    .desktopFileDrop(drag, enabled = state.canModify(browser))
            ) {
                val rich = maxWidth >= 350.dp
                val showSize = maxWidth >= 230.dp
                if (current?.entries?.isEmpty() == true) {
                    Text(strings(TextId.EMPTY_FOLDER), Modifier.align(Alignment.Center), color = colors.muted, fontSize = 13.sp)
                }
                LazyColumn(Modifier.fillMaxSize()) {
                    if (current != null) {
                        stickyHeader {
                            Row(
                                Modifier.fillMaxWidth().height(24.dp).background(colors.field).padding(horizontal = 6.dp),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(strings(TextId.NAME), Modifier.weight(1f), color = colors.muted, fontSize = 11.sp)
                                if (showSize) Text(strings(TextId.SIZE), Modifier.width(64.dp), color = colors.muted, fontSize = 11.sp, textAlign = TextAlign.End)
                                if (rich) Text(strings(TextId.MODIFIED), Modifier.width(99.dp), color = colors.muted, fontSize = 11.sp)
                            }
                        }
                    }
                    items(current?.entries.orEmpty(), key = { it.name }) { entry ->
                        val dropDirectory = if (entry.kind != FilesView.Kind.FOLDER || current == null) null
                        else if (browser.server) FilesView.remoteChild(current.path, entry.name)
                        else FilesView.localChild(current.path, entry.name).toString()
                        val drop = if (dropDirectory == null) Modifier else Modifier.fileDropZone(
                            drag, folder = true, accepts = { state.canCopy(it, browser) }
                        ) { state.copy(it, browser, dropDirectory) }
                        val draggable = entry.kind == FilesView.Kind.FILE || !browser.server && entry.kind == FilesView.Kind.FOLDER
                        val dragSource = if (!draggable) Modifier else Modifier.dragFiles(drag) {
                            browser.selection(state.connection, entry)
                        }
                        FileRow(
                            entry,
                            entry.name in browser.selected,
                            showSize,
                            rich,
                            drop.then(dragSource)
                                .pointerInput(Unit) {
                                    awaitPointerEventScope {
                                        while (true) {
                                            val keys = awaitPointerEvent(PointerEventPass.Initial).keyboardModifiers
                                            selectionKeys = SelectionKeys(keys.pointerCtrlPressed || keys.pointerMetaPressed, keys.pointerShiftPressed)
                                        }
                                    }
                                }.pointerInput(browser.path, entry) {
                                    detectTapGestures(
                                        onPress = {
                                            val keys = selectionKeys
                                            if (tryAwaitRelease()) select(entry, keys)
                                        },
                                        onDoubleTap = { state.open(browser, entry, openEditor) }
                                    )
                                }.semantics {
                                    selected = entry.name in browser.selected
                                    onClick {
                                        select(entry)
                                        true
                                    }
                                }
                        )
                    }
                }
            }
        }
        HorizontalDivider(color = colors.line)
        val status = when {
            browser.loading || browser.server && state.opening && available -> strings(TextId.LOADING)
            current?.entries?.size == 1 -> strings(TextId.ONE_ENTRY)
            current != null -> strings(TextId.ENTRY_COUNT, current.entries.size)
            browser.server -> strings(TextId.SFTP)
            else -> strings(TextId.LOCAL_FILES)
        }
        Box(Modifier.fillMaxWidth().height(22.dp).padding(horizontal = 6.dp), contentAlignment = Alignment.CenterStart) {
            Text(status, color = colors.muted, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }

    }

    if (selectFolder) {
        LocalFolderDialog(browser.path, state.showHidden, { selectFolder = false }) { selected ->
            selectFolder = false
            state.browse(browser, selected)
        }
    }

    if (newFolder) {
        var name by remember { mutableStateOf("") }
        val nameFocus = remember { FocusRequester() }
        val submit = {
            if (name.isNotBlank()) {
                newFolder = false
                state.newFolder(browser, name)
            }
        }
        AlertDialog(
            onDismissRequest = { newFolder = false },
            title = { Text(strings(TextId.NEW_FOLDER)) },
            text = {
                DeckField(strings(TextId.FOLDER_NAME), name, { name = it }, Modifier.fillMaxWidth().focusRequester(nameFocus)
                    .onPreviewKeyEvent {
                        if ((it.key != Key.Enter && it.key != Key.NumPadEnter) || it.type != KeyEventType.KeyDown) {
                            return@onPreviewKeyEvent false
                        }
                        submit()
                        true
                    })
                LaunchedEffect(nameFocus) { nameFocus.requestFocus() }
            },
            confirmButton = {
                DeckTextButton(strings(TextId.CREATE), enabled = name.isNotBlank(), onClick = submit)
            },
            dismissButton = { DeckTextButton(strings(TextId.CANCEL), color = colors.muted) { newFolder = false } }
        )
    }
}

@Composable
private fun LocalFolderDialog(initial: String, showHidden: Boolean, dismiss: () -> Unit, select: (String) -> Unit) {
    var path by remember { mutableStateOf(initial) }
    var folder by remember { mutableStateOf<FilesView?>(null) }
    var error by remember { mutableStateOf<UiMessage?>(null) }
    val roots = remember { FileSystems.getDefault().rootDirectories.map { it.toString() } }
    val strings = LocalStrings.current
    val colors = DeckTheme.colors

    LaunchedEffect(path) {
        folder = null
        error = null
        try {
            folder = withContext(Dispatchers.IO) { FilesView.local(path, showHidden) }
        } catch (failure: Exception) {
            if (failure is CancellationException) throw failure
            error = failure.displayMessage()
        }
    }

    AlertDialog(
        onDismissRequest = dismiss,
        title = { Text(strings(TextId.CHOOSE_LOCAL_FOLDER)) },
        text = {
            Column {
                Text(folder?.path ?: path, color = colors.muted, fontSize = 12.sp)
                if (error != null) Text(error?.let(strings::invoke).orEmpty(), color = colors.red, fontSize = 12.sp)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    DeckAction(Glyph.UP, strings(TextId.PARENT_FOLDER), folder?.parent != null) {
                        folder?.parent?.let { path = it }
                    }
                    for (root in roots) {
                        DeckTextButton(root) { path = root }
                    }
                }
                LazyColumn(Modifier.fillMaxWidth().height(220.dp)) {
                    val listing = folder
                    if (listing != null) {
                        items(listing.entries.filter { it.kind == FilesView.Kind.FOLDER }, key = { it.name }) { entry ->
                            Row(
                                Modifier.fillMaxWidth().clickable {
                                    path = FilesView.localChild(listing.path, entry.name).toString()
                                }.padding(vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                DeckIcon(Glyph.FOLDER, color = colors.blue)
                                Text(entry.name, fontSize = 13.sp)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            DeckTextButton(strings(TextId.SELECT), enabled = folder != null) { folder?.path?.let(select) }
        },
        dismissButton = { DeckTextButton(strings(TextId.CANCEL), color = colors.muted, onClick = dismiss) }
    )
}

private val macShortcuts = System.getProperty("os.name").startsWith("Mac", ignoreCase = true)

@Composable
private fun ShortcutHint(letter: String, shift: Boolean = false) {
    val strings = LocalStrings.current
    val combination = if (macShortcuts) (if (shift) "⌘⇧" else "⌘") + letter
    else (if (shift) strings(TextId.CTRL_SHIFT_SHORTCUT) else strings(TextId.CTRL_SHORTCUT)) + letter
    Text(combination, color = DeckTheme.colors.muted, fontSize = 11.sp)
}

private data class SelectionKeys(val toggle: Boolean = false, val range: Boolean = false)

@Composable
private fun FileRow(entry: FilesView.Entry, selected: Boolean, showSize: Boolean, rich: Boolean, modifier: Modifier) {
    val strings = LocalStrings.current
    val dateFormatter = remember(strings.locale) {
        DateTimeFormatter.ofLocalizedDateTime(FormatStyle.SHORT).withLocale(strings.locale).withZone(ZoneId.systemDefault())
    }
    val colors = DeckTheme.colors
    Row(
        modifier.fillMaxWidth().height(28.dp).background(if (selected) colors.tint else colors.paper)
            .drawBehind {
                if (selected) drawRect(colors.blue, size = Size(2.dp.toPx(), size.height))
            }.padding(horizontal = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        val glyph = entry.glyph()
        val foreground = if (selected) colors.onTint else colors.ink
        val metadata = if (selected) colors.onTint else colors.muted
        val icon = if (selected) colors.onTint else if (entry.kind == FilesView.Kind.FOLDER) colors.blue else colors.muted
        DeckIcon(glyph, color = icon)
        Text(entry.name, Modifier.weight(1f), color = foreground, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (showSize && entry.kind == FilesView.Kind.FILE) {
            Text(
                formatFileSize(entry.size, strings),
                Modifier.width(64.dp),
                color = metadata,
                fontSize = 11.sp,
                maxLines = 1,
                textAlign = TextAlign.End
            )
        } else if (showSize) {
            Spacer(Modifier.width(64.dp))
        }
        if (rich) {
            Text(
                entry.modified?.let(dateFormatter::format).orEmpty(),
                Modifier.width(99.dp),
                color = metadata,
                fontSize = 11.sp,
                maxLines = 1
            )
        }
    }
}

private fun formatFileSize(bytes: Long, strings: DeckStrings): String {
    if (bytes < 1024) return "$bytes B"
    val units = listOf("KiB", "MiB", "GiB", "TiB")
    var size = bytes.toDouble() / 1024
    var unit = 0
    while (size >= 1024 && unit < units.lastIndex) {
        size /= 1024
        unit++
    }
    return String.format(strings.locale, "%.1f %s", size, units[unit])
}

@Composable
private fun TransferHistory(state: SftpPaneState, dismiss: () -> Unit) {
    val strings = LocalStrings.current
    val colors = DeckTheme.colors
    AlertDialog(
        onDismissRequest = dismiss,
        title = { Text(strings(TextId.TRANSFERS)) },
        text = {
            LazyColumn(Modifier.height(275.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (state.preparingTransfers) item { Text(strings(TextId.TRANSFER_PREPARING)) }
                else if (state.transfers.isEmpty()) item { Text(strings(TextId.NO_TRANSFERS)) }
                state.transferWarning?.let { warning -> item { Text(strings(warning), color = colors.muted) } }
                items(state.transfers) { transfer ->
                    val bytes by produceState(transfer.bytes, transfer, transfer.status) {
                        do {
                            value = transfer.bytes
                            if (transfer.status.id != TextId.TRANSFER_RUNNING) break
                            delay(100)
                        } while (true)
                    }
                    Column {
                        Text(transfer.name, fontWeight = FontWeight.SemiBold)
                        Text(
                            "${strings(transfer.direction)} · ${strings(transfer.status)} · ${formatFileSize(bytes, strings)} / ${formatFileSize(transfer.size, strings)}",
                            color = DeckTheme.colors.muted,
                            fontSize = 12.sp
                        )
                        if (transfer.size > 0) {
                            LinearProgressIndicator(
                                progress = { (bytes.toFloat() / transfer.size).coerceIn(0f, 1f) },
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                }
            }
        },
        confirmButton = { DeckTextButton(strings(TextId.CLOSE), onClick = dismiss) },
        dismissButton = {
            if (state.canCancelTransfer) {
                DeckTextButton(strings(TextId.CANCEL_TRANSFERS), color = colors.red, onClick = state::cancelTransfer)
            }
        }
    )
}
