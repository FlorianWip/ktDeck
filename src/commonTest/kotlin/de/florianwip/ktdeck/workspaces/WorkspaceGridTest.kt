package de.florianwip.ktdeck.workspaces

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class WorkspaceGridTest {
    @Test
    fun mergesOnlyWhenTheWholeSharedEdgeAndOutsideEdgesLineUp() {
        val source = GridRect(0, 0, 1, 2)
        val top = GridRect(1, 0, 2, 1)
        val bottom = GridRect(1, 1, 2, 2)
        val uneven = GridRect(1, 1, 3, 2)

        assertEquals(listOf(top, bottom), WorkspaceGrid.mergeableNeighbors(source, listOf(bottom, top), GridSide.RIGHT) { it })
        assertTrue(WorkspaceGrid.mergeableNeighbors(source, listOf(bottom), GridSide.RIGHT) { it }.isEmpty())
        assertTrue(WorkspaceGrid.mergeableNeighbors(source, listOf(top, uneven), GridSide.RIGHT) { it }.isEmpty())
        assertEquals(listOf(top, uneven), WorkspaceGrid.coveringNeighbors(source, listOf(uneven, top), GridSide.RIGHT) { it })
    }

    @Test
    fun splitAndMovePreserveCoverage() {
        val original = GridRect(0, 0, 10, 10)
        val (left, right) = original.split(vertical = true) { start, end -> (start + end) / 2 }

        val moved = listOf(left, right).map { it.moveBoundary(vertical = true, from = 5, to = 7) }

        assertEquals(listOf(GridRect(0, 0, 7, 10), GridRect(7, 0, 10, 10)), moved)
        WorkspaceGrid.validate(moved, 0, 10)
    }

    @Test
    fun rejectsBothHolesAndOverlapsInPersistedLayouts() {
        val left = GridRect(0, 0, 6, 10)
        val short = GridRect(6, 0, 10, 8)
        val overlap = GridRect(5, 0, 10, 10)

        assertFailsWith<IllegalArgumentException> { WorkspaceGrid.validate(listOf(left, short), 0, 10) }
        assertFailsWith<IllegalArgumentException> { WorkspaceGrid.validate(listOf(left, overlap), 0, 10) }
    }
}
