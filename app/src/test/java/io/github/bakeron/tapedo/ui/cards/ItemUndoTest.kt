package io.github.bakeron.tapedo.ui.cards

import io.github.bakeron.tapedo.core.model.ChecklistItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ItemUndoTest {

    private val milk = ChecklistItem("mleko")

    @Test
    fun `a removed line with text is offered for undo`() {
        assertEquals(RemovedItem(2, milk, 7L), afterRemoval(null, 2, milk, 7L))
    }

    @Test
    fun `a removed empty line offers nothing new`() {
        assertNull(afterRemoval(null, 0, ChecklistItem("  "), 3L))
    }

    @Test
    fun `an empty line removed above the offered one moves its place up`() {
        val offered = RemovedItem(3, milk, 1L)
        assertEquals(offered.copy(index = 2), afterRemoval(offered, 1, ChecklistItem(""), 2L))
        assertEquals(offered, afterRemoval(offered, 4, ChecklistItem(""), 2L))
    }

    @Test
    fun `a line put back in the middle gets a new key at its place`() {
        val rows = ItemRows()
        rows.follow(3)
        val before = listOf(rows.keyAt(0), rows.keyAt(1), rows.keyAt(2))
        rows.drop(before[1])
        rows.follow(2)
        assertEquals(listOf(before[0], before[2]), listOf(rows.keyAt(0), rows.keyAt(1)))

        rows.expectInsert(1)
        rows.follow(3)
        val back = rows.keyAt(1)
        assertEquals(before[0], rows.keyAt(0))
        assertEquals(before[2], rows.keyAt(2))
        assertFalse(back in before)
        assertTrue(rows.isNew(back))
    }

    @Test
    fun `undo asks the editor once per tap`() {
        val undo = ItemUndo()
        undo.removed = RemovedItem(0, milk, 1L)
        undo.undo()
        undo.undo()
        assertEquals(2, undo.undoAsked)
        undo.dismiss()
        assertNull(undo.removed)
    }
}
