package de.florianwip.ktdeck.files

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.border
import androidx.compose.foundation.draganddrop.dragAndDropTarget
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draganddrop.DragAndDropEvent
import androidx.compose.ui.draganddrop.DragAndDropTarget
import androidx.compose.ui.draganddrop.awtTransferable
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import de.florianwip.ktdeck.components.DeckTheme
import java.awt.Point
import java.awt.dnd.DnDConstants
import java.awt.dnd.DropTargetDragEvent
import java.awt.dnd.DropTargetDropEvent

/** Routes file drags inside one workspace to the visible directory or the folder under the pointer. */
internal class FileDragState {
    private val targets = linkedSetOf<FileDropZone>()
    private var transfer: TransferFiles? = null
    private var hovered by mutableStateOf<FileDropZone?>(null)
    private var dropPosition: Offset? = null

    fun register(zone: FileDropZone) {
        targets.add(zone)
    }

    fun unregister(zone: FileDropZone) {
        targets.remove(zone)
        if (hovered === zone) hovered = null
    }

    fun isHovered(zone: FileDropZone): Boolean = hovered === zone

    fun start(files: TransferFiles, position: Offset) {
        transfer = files
        move(position)
    }

    fun move(position: Offset) {
        dropPosition = position
        hovered = targetAt(position, transfer)
    }

    fun finish(): Boolean {
        val files = transfer
        val position = dropPosition
        cancel()
        return files != null && position != null && drop(files, position)
    }

    fun drop(files: TransferFiles, position: Offset): Boolean =
        targetAt(position, files)?.receive?.invoke(files) ?: false

    fun cancel() {
        transfer = null
        hovered = null
        dropPosition = null
    }

    private fun targetAt(position: Offset, files: TransferFiles?): FileDropZone? {
        val matching = targets.filter { it.bounds.contains(position) && it.accepts(files) }
        return matching.lastOrNull { it.folder } ?: matching.lastOrNull()
    }
}

internal class FileDropZone(
    val folder: Boolean,
    val accepts: (TransferFiles?) -> Boolean,
    val receive: (TransferFiles) -> Boolean
) {
    var bounds = Rect.Zero
}

internal fun Modifier.dragFiles(state: FileDragState, selection: () -> TransferFiles?): Modifier = composed {
    var coordinates by remember { mutableStateOf<LayoutCoordinates?>(null) }
    val selectedFiles by rememberUpdatedState(selection)
    this.onGloballyPositioned { coordinates = it }.pointerInput(state) {
        var started = false
        detectDragGestures(
            onDragStart = { point ->
                val files = selectedFiles()
                val origin = coordinates?.takeIf { it.isAttached }?.localToRoot(point)
                started = files != null && origin != null
                if (files != null && origin != null) state.start(files, origin)
            },
            onDrag = { change, _ ->
                if (started) {
                    change.consume()
                    coordinates?.takeIf { it.isAttached }?.localToRoot(change.position)?.let(state::move)
                }
            },
            onDragEnd = { if (started) state.finish() },
            onDragCancel = state::cancel
        )
    }
}

internal fun Modifier.fileDropZone(
    state: FileDragState,
    folder: Boolean = false,
    accepts: (TransferFiles?) -> Boolean,
    onDrop: (TransferFiles) -> Boolean
): Modifier = composed {
    val latestAccepts by rememberUpdatedState(accepts)
    val latestDrop by rememberUpdatedState(onDrop)
    val zone = remember(folder) { FileDropZone(folder, { latestAccepts(it) }, { latestDrop(it) }) }
    DisposableEffect(state, zone) {
        state.register(zone)
        onDispose { state.unregister(zone) }
    }
    val outline = if (state.isHovered(zone)) Modifier.border(1.dp, DeckTheme.colors.blue, RoundedCornerShape(4.dp))
    else Modifier
    this.onGloballyPositioned { zone.bounds = it.boundsInRoot() }.then(outline)
}

@OptIn(ExperimentalFoundationApi::class, ExperimentalComposeUiApi::class)
internal fun Modifier.desktopFileDrop(state: FileDragState, enabled: Boolean): Modifier = composed {
    val density = LocalDensity.current.density
    val currentDensity by rememberUpdatedState(density)
    val target = remember(state) {
        object : DragAndDropTarget {
            override fun onEntered(event: DragAndDropEvent) = onMoved(event)

            override fun onMoved(event: DragAndDropEvent) {
                event.location()?.let { state.move(Offset(it.x * currentDensity, it.y * currentDensity)) }
            }

            override fun onExited(event: DragAndDropEvent) = state.cancel()
            override fun onEnded(event: DragAndDropEvent) = state.cancel()

            override fun onDrop(event: DragAndDropEvent): Boolean {
                val drop = event.nativeEvent as? DropTargetDropEvent ?: return false
                if (drop.sourceActions and DnDConstants.ACTION_COPY == 0) return false
                drop.acceptDrop(DnDConstants.ACTION_COPY)
                val files = runCatching { DesktopFileList.read(event.awtTransferable) }.getOrNull() ?: return false
                val location = drop.location
                return state.drop(files, Offset(location.x * currentDensity, location.y * currentDensity))
            }
        }
    }
    this.dragAndDropTarget(
        shouldStartDragAndDrop = { event ->
            val nativeDrag = event.nativeEvent as? DropTargetDragEvent
            enabled && nativeDrag != null && nativeDrag.sourceActions and DnDConstants.ACTION_COPY != 0 &&
                runCatching { DesktopFileList.accepts(event.awtTransferable) }.getOrDefault(false)
        },
        target = target
    )
}

@OptIn(ExperimentalComposeUiApi::class)
private fun DragAndDropEvent.location(): Point? = when (val event = nativeEvent) {
    is DropTargetDragEvent -> event.location
    is DropTargetDropEvent -> event.location
    else -> null
}
