package io.github.bakeron.tapedo.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NoteTest {

    private fun list(vararg items: ChecklistItem) = Note(title = "Zakupy", type = NoteType.SHOPPING, items = items.toList(), createdAtMillis = 0L)

    @Test
    fun `more exact keeps the items already ticked, matched by their words`() {
        val old = list(ChecklistItem("Mleko", checked = true), ChecklistItem("chleb"), ChecklistItem(" Jajka ", checked = true))
        val ai = list(ChecklistItem("mleko"), ChecklistItem("Chleb"), ChecklistItem("jajka"), ChecklistItem("Masło"))
        assertEquals(listOf(true, false, true, false), ai.keepTicksFrom(old).items.map { it.checked })
    }

    @Test
    fun `a task done stays done after more exact`() {
        val old = Note(title = "Zadzwonić", type = NoteType.TASK, done = true, createdAtMillis = 0L)
        val ai = old.copy(title = "Zadzwonić do mamy", done = false)
        assertTrue(ai.keepTicksFrom(old).done)
    }
}
