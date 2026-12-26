package de.florianwip.ktdeck.editors

import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.unit.dp
import de.florianwip.ktdeck.components.DeckTheme

internal class EditorTabDrag(private val owner: EditorPaneState, private val tab: EditorTab) {
    val canMove: Boolean get() = !tab.busy && tab in owner.documents

    fun moveTo(target: EditorPaneState): Boolean = owner.moveTo(tab, target)
}

internal class EditorTabDragState {
    private val targets = linkedMapOf<EditorTabDropRegistration, (EditorTabDrag) -> Unit>()
    private var moving: EditorTabDrag? = null
    private var hovered by mutableStateOf<EditorTabDropRegistration?>(null)

    fun register(registration: EditorTabDropRegistration, drop: (EditorTabDrag) -> Unit) {
        targets[registration] = drop
    }

    fun unregister(registration: EditorTabDropRegistration) {
        targets.remove(registration)
        if (hovered === registration) hovered = null
    }

    fun isHovered(registration: EditorTabDropRegistration): Boolean = hovered === registration

    fun start(drag: EditorTabDrag, position: Offset) {
        if (!drag.canMove) return
        moving = drag
        update(position)
    }

    fun update(position: Offset) {
        if (moving == null) return
        hovered = targets.keys.lastOrNull { it.bounds.contains(position) }
    }

    fun finish() {
        val drag = moving
        val drop = hovered?.let(targets::get)
        cancel()
        if (drag?.canMove == true) drop?.invoke(drag)
    }

    fun cancel() {
        moving = null
        hovered = null
    }
}

internal class EditorTabDropRegistration(var bounds: Rect = Rect.Zero)

private class EditorTabDragCoordinates(var coordinates: LayoutCoordinates? = null)

internal fun Modifier.editorTabDrag(
    state: EditorTabDragState?,
    source: EditorPaneState,
    tab: EditorTab,
): Modifier {
    if (state == null) return this
    return composed {
        val placement = remember { EditorTabDragCoordinates() }
        this
            .onGloballyPositioned { placement.coordinates = it }
            .pointerInput(state, source, tab) {
                detectDragGestures(
                    onDragStart = { point ->
                        placement.coordinates?.takeIf { it.isAttached }?.localToRoot(point)?.let { rootPoint ->
                            state.start(EditorTabDrag(source, tab), rootPoint)
                        }
                    },
                    onDrag = { change, _ ->
                        change.consume()
                        placement.coordinates?.takeIf { it.isAttached }?.localToRoot(change.position)?.let(state::update)
                    },
                    onDragEnd = state::finish,
                    onDragCancel = state::cancel,
                )
            }
    }
}

internal fun Modifier.editorTabDropTarget(
    state: EditorTabDragState?,
    onDrop: (EditorTabDrag) -> Unit,
): Modifier {
    if (state == null) return this
    return composed {
        val registration = remember { EditorTabDropRegistration() }
        val drop by rememberUpdatedState(onDrop)
        DisposableEffect(state, registration) {
            state.register(registration) { drag -> drop(drag) }
            onDispose { state.unregister(registration) }
        }
        val outline = if (state.isHovered(registration)) {
            Modifier.border(1.dp, DeckTheme.colors.blue, RoundedCornerShape(8.dp))
        } else {
            Modifier
        }
        this.onGloballyPositioned { registration.bounds = it.boundsInRoot() }.then(outline)
    }
}
