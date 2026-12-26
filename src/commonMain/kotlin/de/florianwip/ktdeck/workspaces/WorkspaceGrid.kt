package de.florianwip.ktdeck.workspaces

import de.florianwip.ktdeck.i18n.TextId
import de.florianwip.ktdeck.i18n.message
import de.florianwip.ktdeck.i18n.requireUi
internal enum class GridSide(val horizontal: Boolean) {
    LEFT(true), RIGHT(true), ABOVE(false), BELOW(false);

    fun opposite(): GridSide = when (this) {
        LEFT -> RIGHT
        RIGHT -> LEFT
        ABOVE -> BELOW
        BELOW -> ABOVE
    }
}

internal data class GridRect<T : Comparable<T>>(val x: T, val y: T, val right: T, val bottom: T) {
    init {
        requireUi(x < right && y < bottom) { message(TextId.INVALID_PANE_BOUNDS) }
    }

    fun edge(side: GridSide): T = when (side) {
        GridSide.LEFT -> x
        GridSide.RIGHT -> right
        GridSide.ABOVE -> y
        GridSide.BELOW -> bottom
    }

    fun withEdge(side: GridSide, value: T): GridRect<T> = when (side) {
        GridSide.LEFT -> copy(x = value)
        GridSide.RIGHT -> copy(right = value)
        GridSide.ABOVE -> copy(y = value)
        GridSide.BELOW -> copy(bottom = value)
    }

    fun split(vertical: Boolean, midpoint: (T, T) -> T): Pair<GridRect<T>, GridRect<T>> =
        if (vertical) {
            val middle = midpoint(x, right)
            copy(right = middle) to copy(x = middle)
        } else {
            val middle = midpoint(y, bottom)
            copy(bottom = middle) to copy(y = middle)
        }

    fun moveBoundary(vertical: Boolean, from: T, to: T): GridRect<T> {
        fun position(value: T): T = if (value.compareTo(from) == 0) to else value
        return if (vertical) {
            copy(x = position(x), right = position(right))
        } else {
            copy(y = position(y), bottom = position(bottom))
        }
    }
}

/** Layout rules use comparisons so callers can retain exact decimal boundaries. */
internal object WorkspaceGrid {
    const val MAX_PANES = 64

    fun <T : Comparable<T>, P> coveringNeighbors(
        base: GridRect<T>,
        panes: List<P>,
        side: GridSide,
        bounds: (P) -> GridRect<T>,
    ): List<P> {
        fun start(rect: GridRect<T>) = if (side.horizontal) rect.y else rect.x
        fun end(rect: GridRect<T>) = if (side.horizontal) rect.bottom else rect.right

        val touching = panes.filter { pane ->
            val rect = bounds(pane)
            rect.edge(side.opposite()).compareTo(base.edge(side)) == 0 &&
                start(rect) < end(base) && end(rect) > start(base)
        }.sortedBy { start(bounds(it)) }

        var position = start(base)
        for (pane in touching) {
            val rect = bounds(pane)
            if (start(rect).compareTo(position) != 0) return emptyList()
            position = end(rect)
        }
        return if (position.compareTo(end(base)) == 0) touching else emptyList()
    }

    fun <T : Comparable<T>, P> mergeableNeighbors(
        base: GridRect<T>,
        panes: List<P>,
        side: GridSide,
        bounds: (P) -> GridRect<T>,
    ): List<P> {
        val candidates = coveringNeighbors(base, panes, side, bounds)
        val first = candidates.firstOrNull() ?: return emptyList()
        val outside = bounds(first).edge(side)
        return if (candidates.all { bounds(it).edge(side).compareTo(outside) == 0 }) candidates else emptyList()
    }

    fun <T : Comparable<T>> validate(rectangles: List<GridRect<T>>, minimum: T, maximum: T) {
        requireUi(rectangles.size in 1..MAX_PANES) { message(TextId.INVALID_PANE_LIMIT) }
        requireUi(rectangles.all { it.x >= minimum && it.y >= minimum && it.right <= maximum && it.bottom <= maximum }) {
            message(TextId.INVALID_PANE_BOUNDS)
        }

        // Between consecutive x edges, coverage is constant. Each strip must cover the full y axis once.
        val edges = (rectangles.flatMap { listOf(it.x, it.right) } + listOf(minimum, maximum)).distinct().sorted()
        val byTop = rectangles.sortedBy { it.y }
        var gap = false
        for ((left, right) in edges.zipWithNext()) {
            if (left.compareTo(right) == 0) continue
            var covered = minimum
            for (rect in byTop) {
                if (rect.x > left || rect.right < right) continue
                requireUi(rect.y >= covered) { message(TextId.PANE_OVERLAP) }
                if (rect.y > covered) gap = true
                covered = rect.bottom
            }
            if (covered < maximum) gap = true
        }
        requireUi(!gap) { message(TextId.PANE_GAP) }
    }
}
