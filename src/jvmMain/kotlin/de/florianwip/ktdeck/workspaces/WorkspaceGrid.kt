package de.florianwip.ktdeck.workspaces

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.HorizontalScrollbar
import androidx.compose.foundation.VerticalScrollbar
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.rememberScrollbarAdapter
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import java.awt.Cursor
import java.math.BigDecimal
import java.math.MathContext
import kotlin.math.roundToInt

private val minimumColumn = 138.dp
private val minimumRow = 105.dp
private val paneGap = 6.dp
private val scrollbarSize = 12.dp

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun WorkspaceGrid(
    tab: WorkspaceState.Tab,
    onResize: (vertical: Boolean, from: BigDecimal, to: BigDecimal) -> Unit,
    content: @Composable (WorkspaceState.Pane) -> Unit,
) {
    val xEdges = remember(tab) { tab.panes.flatMap { listOf(it.bounds.x, it.bounds.right) }.distinct().sorted() }
    val yEdges = remember(tab) { tab.panes.flatMap { listOf(it.bounds.y, it.bounds.bottom) }.distinct().sorted() }
    val horizontalScroll = rememberScrollState()
    val verticalScroll = rememberScrollState()
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val minimumWidth = minimumColumn * xEdges.lastIndex
        val minimumHeight = minimumRow * yEdges.lastIndex
        val showHorizontal = minimumWidth > maxWidth ||
            minimumHeight > maxHeight && minimumWidth > maxWidth - scrollbarSize
        val showVertical = minimumHeight > maxHeight ||
            minimumWidth > maxWidth && minimumHeight > maxHeight - scrollbarSize
        val viewportWidth = if (showVertical) maxOf(0.dp, maxWidth - scrollbarSize) else maxWidth
        val viewportHeight = if (showHorizontal) maxOf(0.dp, maxHeight - scrollbarSize) else maxHeight
        val width = maxOf(viewportWidth, minimumWidth)
        val height = maxOf(viewportHeight, minimumHeight)
        val density = LocalDensity.current
        val (widthPx, heightPx, gapPx) = with(density) {
            Triple(width.roundToPx(), height.roundToPx(), paneGap.roundToPx().coerceAtLeast(2))
        }
        val columnMinimum = with(density) { minimumColumn.roundToPx() }
        val rowMinimum = with(density) { minimumRow.roundToPx() }
        val columns = remember(xEdges, widthPx, columnMinimum) { GridAxis(xEdges, widthPx, columnMinimum) }
        val rows = remember(yEdges, heightPx, rowMinimum) { GridAxis(yEdges, heightPx, rowMinimum) }
        val dividers = remember(tab, columns, rows) {
            gridDividers(tab, vertical = true, axis = columns, along = rows) +
                gridDividers(tab, vertical = false, axis = rows, along = columns)
        }

        Layout(
            modifier = Modifier.size(viewportWidth, viewportHeight)
                .horizontalScroll(horizontalScroll)
                .verticalScroll(verticalScroll)
                .requiredSize(width, height),
            content = {
                for (pane in tab.panes) {
                    key(pane.id) {
                        Box(Modifier.fillMaxSize()) { content(pane) }
                    }
                }
                for (divider in dividers) {
                    // Track indices keep the pointer target alive when the normalized coordinate changes.
                    key(tab.id, divider) {
                        ResizeHandle(divider, if (divider.vertical) columns else rows, onResize)
                    }
                }
            },
        ) { children, _ ->
            val positions = tab.panes.map { pane ->
                val left = columns.position(pane.bounds.x)
                val top = rows.position(pane.bounds.y)
                val right = columns.position(pane.bounds.right)
                val bottom = rows.position(pane.bounds.bottom)
                PixelRect(left + gapPx / 2, top + gapPx / 2, right - left - gapPx, bottom - top - gapPx)
            } + dividers.map { divider ->
                divider.area(columns, rows, gapPx)
            }
            val placeables = children.mapIndexed { index, child ->
                val rect = positions[index]
                child.measure(Constraints.fixed(rect.width.coerceAtLeast(0), rect.height.coerceAtLeast(0)))
            }
            layout(widthPx, heightPx) {
                for ((index, placeable) in placeables.withIndex()) {
                    val rect = positions[index]
                    placeable.place(rect.x, rect.y)
                }
            }
        }
        if (showHorizontal) {
            HorizontalScrollbar(
                adapter = rememberScrollbarAdapter(horizontalScroll),
                modifier = Modifier.align(Alignment.BottomStart).width(viewportWidth).height(scrollbarSize),
            )
        }
        if (showVertical) {
            VerticalScrollbar(
                adapter = rememberScrollbarAdapter(verticalScroll),
                modifier = Modifier.align(Alignment.TopEnd).width(scrollbarSize).height(viewportHeight),
            )
        }
    }
}

private data class PixelRect(val x: Int, val y: Int, val width: Int, val height: Int)

private class GridAxis(val edges: List<BigDecimal>, pixels: Int, minimum: Int) {
    val minimumTrack = minOf(minimum, pixels / edges.lastIndex)
    val positions = IntArray(edges.size)

    init {
        var previous = 0
        for (index in 1 until edges.lastIndex) {
            val ideal = (edges[index].toDouble() * pixels).roundToInt()
            val remaining = edges.lastIndex - index
            val position = ideal.coerceIn(previous + minimumTrack, pixels - remaining * minimumTrack)
            positions[index] = position
            previous = position
        }
        positions[edges.lastIndex] = pixels
    }

    fun position(edge: BigDecimal): Int = positions[edges.binarySearch(edge)]
}

private data class GridDivider(val vertical: Boolean, val edge: Int, val start: Int, val end: Int) {
    fun area(columns: GridAxis, rows: GridAxis, gap: Int): PixelRect {
        return if (vertical) {
            PixelRect(columns.positions[edge] - gap / 2, rows.positions[start], gap, rows.positions[end] - rows.positions[start])
        } else {
            PixelRect(columns.positions[start], rows.positions[edge] - gap / 2, columns.positions[end] - columns.positions[start], gap)
        }
    }
}

private fun gridDividers(
    tab: WorkspaceState.Tab,
    vertical: Boolean,
    axis: GridAxis,
    along: GridAxis,
): List<GridDivider> {
    return buildList {
        for (index in 1 until axis.edges.lastIndex) {
            val coordinate = axis.edges[index]
            val spans = tab.panes.mapNotNull { pane ->
                val rect = pane.bounds
                if (vertical && (rect.x == coordinate || rect.right == coordinate)) {
                    along.edges.binarySearch(rect.y) to along.edges.binarySearch(rect.bottom)
                } else if (!vertical && (rect.y == coordinate || rect.bottom == coordinate)) {
                    along.edges.binarySearch(rect.x) to along.edges.binarySearch(rect.right)
                } else {
                    null
                }
            }.sortedBy { it.first }

            var start = -1
            var end = -1
            for ((nextStart, nextEnd) in spans) {
                if (nextStart > end) {
                    if (start >= 0) add(GridDivider(vertical, index, start, end))
                    start = nextStart
                }
                end = maxOf(end, nextEnd)
            }
            if (start >= 0) add(GridDivider(vertical, index, start, end))
        }
    }
}

@OptIn(ExperimentalComposeUiApi::class, ExperimentalFoundationApi::class)
@Composable
private fun ResizeHandle(
    divider: GridDivider,
    axis: GridAxis,
    onResize: (vertical: Boolean, from: BigDecimal, to: BigDecimal) -> Unit,
) {
    val cursor = remember(divider.vertical) {
        val type = if (divider.vertical) Cursor.E_RESIZE_CURSOR else Cursor.S_RESIZE_CURSOR
        PointerIcon(Cursor.getPredefinedCursor(type))
    }
    var drag by remember { mutableStateOf<BoundaryDrag?>(null) }
    val dragState = rememberDraggableState { amount ->
        val current = drag ?: BoundaryDrag(axis, divider.edge).also { drag = it }
        val from = current.coordinate
        val to = current.move(amount)
        if (to != from) onResize(divider.vertical, from, to)
    }
    Box(
        Modifier.fillMaxSize().pointerHoverIcon(cursor).draggable(
            state = dragState,
            orientation = if (divider.vertical) Orientation.Horizontal else Orientation.Vertical,
            onDragStopped = { drag = null },
        ),
    )
}

private class BoundaryDrag(axis: GridAxis, edge: Int) {
    private val before = axis.edges[edge - 1]
    private val after = axis.edges[edge + 1]
    private val start = axis.positions[edge - 1]
    private val end = axis.positions[edge + 1]
    private val margin = minOf(axis.minimumTrack, (end - start) / 3).coerceAtLeast(1)
    private var position = axis.positions[edge].toFloat()

    var coordinate: BigDecimal = axis.edges[edge]
        private set

    fun move(amount: Float): BigDecimal {
        if (end - start <= 2 * margin) return coordinate
        val next = (position + amount).coerceIn((start + margin).toFloat(), (end - margin).toFloat())
        if (next == position) return coordinate
        position = next
        val fraction = BigDecimal.valueOf((position - start).toDouble())
            .divide(BigDecimal.valueOf((end - start).toLong()), MathContext.DECIMAL128)
        coordinate = before.add(after.subtract(before).multiply(fraction)).stripTrailingZeros()
        return coordinate
    }
}
