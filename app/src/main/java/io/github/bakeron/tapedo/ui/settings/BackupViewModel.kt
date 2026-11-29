package io.github.bakeron.tapedo.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.bakeron.tapedo.core.backup.BackupException
import io.github.bakeron.tapedo.core.backup.BackupProblem
import io.github.bakeron.tapedo.core.backup.NotesBackup
import io.github.bakeron.tapedo.data.BackupFiles
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Where "Backup of the cards" in Settings is. */
sealed interface BackupStep {
    data object Idle : BackupStep

    /** "Save a backup": the password is being typed (twice). */
    data object NewPassword : BackupStep

    /** "Restore": a file is picked, its password is being typed. [wrong]: the last try did not open it. */
    data class FilePassword(val uri: String, val wrong: Boolean = false) : BackupStep

    /** Hashing the password and writing or reading - about a second or two. */
    data object Working : BackupStep

    data class Saved(val cards: Int) : BackupStep

    data class Restored(val added: Int, val alreadyThere: Int) : BackupStep

    data class Failed(val why: BackupFailure) : BackupStep
}

enum class BackupFailure {
    /** The file could not be written or read (no room, the drive went offline, the file is too big). */
    FILE,

    /** The cards could not be read from Tapedo's own database, or not all restored ones could be written. */
    DATABASE,
    NOT_A_BACKUP,
    NEWER_VERSION,
}

/**
 * The password lives here, in memory only - never in the screen's saved state, which the system may write to
 * disk. It is cleared as soon as the file is written or read.
 */
class BackupViewModel(private val backup: NotesBackup, private val files: BackupFiles) : ViewModel() {

    private val _step = MutableStateFlow<BackupStep>(BackupStep.Idle)
    val step: StateFlow<BackupStep> = _step.asStateFlow()

    private val _password = MutableStateFlow("")
    val password: StateFlow<String> = _password.asStateFlow()

    private val _repeat = MutableStateFlow("")
    val repeat: StateFlow<String> = _repeat.asStateFlow()

    private var work: Job? = null

    fun startSave() = begin(BackupStep.NewPassword)

    /** The file picker gave a file to restore from (null: the user backed out). */
    fun fileToRestore(uri: String?) {
        if (uri != null) begin(BackupStep.FilePassword(uri))
    }

    fun setPassword(text: String) {
        _password.value = text.take(MAX_PASSWORD)
        // Typing again after a wrong password: the message goes away.
        _step.update { if (it is BackupStep.FilePassword && it.wrong) it.copy(wrong = false) else it }
    }

    fun setRepeat(text: String) {
        _repeat.value = text.take(MAX_PASSWORD)
    }

    /** Both fields typed the same and long enough - the file picker may open. */
    fun newPasswordOk(): Boolean = _password.value.length >= MIN_PASSWORD && _password.value == _repeat.value

    fun cancel() {
        if (_step.value == BackupStep.Working) return
        clear()
        _step.value = BackupStep.Idle
    }

    /** The file picker gave where to save (null: the user backed out - the password stays typed). */
    fun saveTo(uri: String?) {
        if (uri == null || _step.value != BackupStep.NewPassword || !newPasswordOk()) return
        val password = _password.value.toCharArray()
        perform(password) {
            val (bytes, cards) = try {
                backup.export(password)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // The picker has already made an empty file there - it would look like a backup later.
                files.delete(uri)
                return@perform BackupStep.Failed(BackupFailure.DATABASE)
            }
            try {
                files.write(uri, bytes)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                files.delete(uri)
                return@perform BackupStep.Failed(BackupFailure.FILE)
            }
            BackupStep.Saved(cards)
        }
    }

    fun restore() {
        val chosen = _step.value as? BackupStep.FilePassword ?: return
        if (_password.value.isEmpty()) return
        val password = _password.value.toCharArray()
        perform(password) {
            val bytes = try {
                files.read(chosen.uri)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                return@perform BackupStep.Failed(BackupFailure.FILE)
            }
            try {
                val r = backup.restore(bytes, password)
                BackupStep.Restored(r.added, r.alreadyThere)
            } catch (e: BackupException) {
                when (e.problem) {
                    BackupProblem.NOT_A_BACKUP -> BackupStep.Failed(BackupFailure.NOT_A_BACKUP)
                    BackupProblem.NEWER_VERSION -> BackupStep.Failed(BackupFailure.NEWER_VERSION)
                    // The typed password stays, so a typo can be fixed without picking the file again.
                    BackupProblem.WRONG_PASSWORD -> chosen.copy(wrong = true)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Some cards may be in already; restoring again adds only the missing ones.
                BackupStep.Failed(BackupFailure.DATABASE)
            }
        }
    }

    private fun begin(step: BackupStep) {
        if (_step.value == BackupStep.Working) return
        clear()
        _step.value = step
    }

    /** @param password this call's copy of the password - wiped when the work ends, whatever the result. */
    private fun perform(password: CharArray, block: suspend () -> BackupStep) {
        if (work?.isActive == true) {
            password.fill('\u0000')
            return
        }
        _step.value = BackupStep.Working
        work = viewModelScope.launch {
            // Leaving Settings during the second or two must not leave an empty file or half a restore behind.
            val result = try {
                withContext(NonCancellable) { block() }
            } finally {
                password.fill('\u0000')
            }
            if (result !is BackupStep.FilePassword) clear()
            _step.value = result
        }
    }

    private fun clear() {
        _password.value = ""
        _repeat.value = ""
    }

    companion object {
        const val MIN_PASSWORD = 8
        const val MAX_PASSWORD = 200
    }
}
