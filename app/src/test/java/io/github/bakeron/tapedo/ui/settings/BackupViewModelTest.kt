package io.github.bakeron.tapedo.ui.settings

import io.github.bakeron.tapedo.core.backup.NotesBackup
import io.github.bakeron.tapedo.core.data.NoteRepository
import io.github.bakeron.tapedo.core.model.Note
import io.github.bakeron.tapedo.data.BackupFiles
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class BackupViewModelTest {
    @Before
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @After
    fun tearDown() = Dispatchers.resetMain()

    private val card = Note(title = "Mleko", createdAtMillis = 1_000)

    private suspend fun BackupViewModel.settled() = step.first { it != BackupStep.Working }

    @Test
    fun `saving needs the same password twice, at least 8 characters`() {
        val vm = BackupViewModel(NotesBackup(FakeNotes(listOf(card)), rounds = 1_000), FakeFiles())
        vm.startSave()
        vm.setPassword("krótkie")
        vm.setRepeat("krótkie")
        assertFalse(vm.newPasswordOk())
        vm.setPassword("długie hasło")
        vm.setRepeat("długie hasł")
        assertFalse(vm.newPasswordOk())
        vm.setRepeat("długie hasło")
        assertTrue(vm.newPasswordOk())
    }

    @Test
    fun `a saved file restores on an empty phone, and the password is forgotten after each step`() = runTest {
        val files = FakeFiles()
        val save = BackupViewModel(NotesBackup(FakeNotes(listOf(card)), rounds = 1_000), files)
        save.startSave()
        save.setPassword("długie hasło")
        save.setRepeat("długie hasło")
        save.saveTo("content://drive/kopia")
        assertEquals(BackupStep.Saved(1), save.settled())
        assertEquals("", save.password.value)

        val phone = FakeNotes(emptyList())
        val restore = BackupViewModel(NotesBackup(phone, rounds = 1_000), files)
        restore.fileToRestore("content://drive/kopia")
        restore.setPassword("złe hasło")
        restore.restore()
        // A typo: the file stays chosen and the typed password stays for fixing.
        assertEquals(BackupStep.FilePassword("content://drive/kopia", wrong = true), restore.settled())
        assertEquals("złe hasło", restore.password.value)

        restore.setPassword("długie hasło")
        assertEquals(BackupStep.FilePassword("content://drive/kopia"), restore.step.value)
        restore.restore()
        assertEquals(BackupStep.Restored(added = 1, alreadyThere = 0), restore.settled())
        assertEquals(listOf("Mleko"), phone.all.value.map { it.title })
        assertEquals("", restore.password.value)
    }

    @Test
    fun `a file that cannot be written says so`() = runTest {
        val vm = BackupViewModel(NotesBackup(FakeNotes(listOf(card)), rounds = 1_000), FakeFiles(failing = true))
        vm.startSave()
        vm.setPassword("długie hasło")
        vm.setRepeat("długie hasło")
        vm.saveTo("content://full")
        assertEquals(BackupStep.Failed(BackupFailure.FILE), vm.settled())
    }

    @Test
    fun `a failed save takes away the empty file the picker made`() = runTest {
        val files = FakeFiles(failing = true)
        val vm = BackupViewModel(NotesBackup(FakeNotes(listOf(card)), rounds = 1_000), files)
        vm.startSave()
        vm.setPassword("długie hasło")
        vm.setRepeat("długie hasło")
        vm.saveTo("content://full")
        vm.settled()
        assertFalse(files.stored.containsKey("content://full"))
    }

    @Test
    fun `backing out of the file picker keeps the typed password`() {
        val vm = BackupViewModel(NotesBackup(FakeNotes(listOf(card)), rounds = 1_000), FakeFiles())
        vm.startSave()
        vm.setPassword("długie hasło")
        vm.setRepeat("długie hasło")
        vm.saveTo(null)
        assertEquals(BackupStep.NewPassword, vm.step.value)
        assertEquals("długie hasło", vm.password.value)
    }

    private class FakeFiles(private val failing: Boolean = false) : BackupFiles {
        val stored = mutableMapOf<String, ByteArray>()

        override suspend fun read(uri: String) = stored[uri] ?: throw IOException("no file")

        override suspend fun write(uri: String, bytes: ByteArray) {
            stored[uri] = ByteArray(0) // the picker makes the file before anything is written
            if (failing) throw IOException("no room")
            stored[uri] = bytes
        }

        override suspend fun delete(uri: String) {
            stored.remove(uri)
        }
    }

    private class FakeNotes(start: List<Note>) : NoteRepository {
        val all = MutableStateFlow(start)
        private var nextId = 1L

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
