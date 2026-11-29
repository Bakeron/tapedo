package io.github.bakeron.tapedo.core.backup

import io.github.bakeron.tapedo.core.data.NoteRepository
import io.github.bakeron.tapedo.core.model.ChecklistItem
import io.github.bakeron.tapedo.core.model.Note
import io.github.bakeron.tapedo.core.model.NoteType
import io.github.bakeron.tapedo.core.model.Priority
import io.github.bakeron.tapedo.core.model.ShoppingGroup
import org.junit.Test
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking

class NoteBackupTest {
    // Few rounds: the real 600 000 would make every test take a second.
    private val rounds = 1_000

    private val shopping = Note(
        id = 7,
        title = "Zakupy",
        type = NoteType.SHOPPING,
        priority = Priority.HIGH,
        items = listOf(ChecklistItem("mleko", checked = true, group = ShoppingGroup.DAIRY), ChecklistItem("chleb")),
        createdAtMillis = 1_000,
    )
    private val event = Note(
        id = 9,
        title = "Dentysta",
        body = "Wtorek o 10",
        type = NoteType.EVENT,
        dueEpochDay = 20_500,
        timeMinutes = 600,
        place = "u dentysty",
        byAi = true,
        createdAtMillis = 2_000,
    )

    @Test
    fun `every field of every card comes back`() {
        val file = NoteBackup.write(listOf(shopping, event), "hasło żółć".toCharArray(), 5_000, rounds)
        val back = NoteBackup.read(file, "hasło żółć".toCharArray())
        assertEquals(listOf(shopping.copy(id = 0), event.copy(id = 0)), back)
    }

    @Test
    fun `a day or an hour out of range in the file is dropped, not drawn`() {
        val odd = event.copy(dueEpochDay = Long.MAX_VALUE, timeMinutes = 5_000)
        val file = NoteBackup.write(listOf(odd), "dobre-haslo".toCharArray(), 5_000, rounds)
        val back = NoteBackup.read(file, "dobre-haslo".toCharArray()).single()
        assertEquals(null, back.dueEpochDay)
        assertEquals(null, back.timeMinutes)
    }

    @Test
    fun `a wrong password does not open the file`() {
        val file = NoteBackup.write(listOf(shopping), "dobre-haslo".toCharArray(), 5_000, rounds)
        val e = assertThrows(BackupException::class.java) { NoteBackup.read(file, "zle-haslo".toCharArray()) }
        assertEquals(BackupProblem.WRONG_PASSWORD, e.problem)
    }

    @Test
    fun `a damaged file reads as a wrong password, never as other cards`() {
        val file = NoteBackup.write(listOf(shopping), "dobre-haslo".toCharArray(), 5_000, rounds)
        file[file.size - 20] = (file[file.size - 20] + 1).toByte()
        assertEquals(BackupProblem.WRONG_PASSWORD, assertThrows(BackupException::class.java) { NoteBackup.read(file, "dobre-haslo".toCharArray()) }.problem)
    }

    @Test
    fun `a changed round count in the header fails like a wrong password`() {
        val file = NoteBackup.write(listOf(shopping), "dobre-haslo".toCharArray(), 5_000, rounds)
        file[12] = (file[12] + 1).toByte() // last byte of the round count
        assertEquals(BackupProblem.WRONG_PASSWORD, assertThrows(BackupException::class.java) { NoteBackup.read(file, "dobre-haslo".toCharArray()) }.problem)
    }

    @Test
    fun `another file is not a backup`() {
        val e = assertThrows(BackupException::class.java) { NoteBackup.read("zdjęcie.jpg".toByteArray(), "x".toCharArray()) }
        assertEquals(BackupProblem.NOT_A_BACKUP, e.problem)
    }

    @Test
    fun `a file from a newer Tapedo says so`() {
        val file = NoteBackup.write(listOf(shopping), "dobre-haslo".toCharArray(), 5_000, rounds)
        file[8] = 2
        assertEquals(BackupProblem.NEWER_VERSION, assertThrows(BackupException::class.java) { NoteBackup.read(file, "dobre-haslo".toCharArray()) }.problem)
    }

    @Test
    fun `restoring adds the cards and twice adds nothing more`() = runBlocking {
        val source = FakeNotes(listOf(shopping, event))
        val (file, count) = NotesBackup(source, rounds).export("dobre-haslo".toCharArray())
        assertEquals(2, count)

        val phone = FakeNotes(emptyList())
        val backup = NotesBackup(phone, rounds)
        assertEquals(Restored(added = 2, alreadyThere = 0), backup.restore(file, "dobre-haslo".toCharArray()))
        assertEquals(Restored(added = 0, alreadyThere = 2), backup.restore(file, "dobre-haslo".toCharArray()))
        assertEquals(setOf(shopping.copy(id = 0), event.copy(id = 0)), phone.all.value.map { it.copy(id = 0) }.toSet())
    }

    @Test
    fun `a card changed since the backup is added beside it, never over it`() = runBlocking {
        val (file, _) = NotesBackup(FakeNotes(listOf(shopping)), rounds).export("dobre-haslo".toCharArray())
        val ticked = shopping.copy(items = shopping.items.map { it.copy(checked = true) })
        val phone = FakeNotes(listOf(ticked))
        assertEquals(Restored(added = 1, alreadyThere = 0), NotesBackup(phone, rounds).restore(file, "dobre-haslo".toCharArray()))
        assertEquals(2, phone.all.value.size)
        assertEquals(true, phone.all.value.any { it == ticked })
    }

    private class FakeNotes(start: List<Note>) : NoteRepository {
        val all = MutableStateFlow(start)
        private var nextId = 100L

        override fun observeAll(): Flow<List<Note>> = all

        override suspend fun get(id: Long) = all.value.firstOrNull { it.id == id }

        override suspend fun save(note: Note): Long {
            val id = if (note.id == 0L) nextId++ else note.id
            all.value = all.value.filterNot { it.id == id } + note.copy(id = id)
            return id
        }

        override suspend fun delete(id: Long) {
            all.value = all.value.filterNot { it.id == id }
        }
    }
}
