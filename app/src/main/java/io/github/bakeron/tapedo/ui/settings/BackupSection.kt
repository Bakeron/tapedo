package io.github.bakeron.tapedo.ui.settings

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.bakeron.tapedo.R
import io.github.bakeron.tapedo.core.backup.NoteBackup
import io.github.bakeron.tapedo.ui.components.Fold
import io.github.bakeron.tapedo.ui.components.FoldValue
import io.github.bakeron.tapedo.ui.components.PaperButton
import io.github.bakeron.tapedo.ui.components.PaperButtonStyle
import io.github.bakeron.tapedo.ui.theme.TapedoTheme
import java.time.LocalDate

/**
 * "Backup of the cards": all cards in one file encrypted with the user's own password, saved wherever the
 * system file picker allows (the phone, Google Drive) - and back. Restoring only adds cards, never replaces.
 */
@Composable
fun BackupSection(vm: BackupViewModel) {
    val step by vm.step.collectAsStateWithLifecycle()
    val password by vm.password.collectAsStateWithLifecycle()
    val repeat by vm.repeat.collectAsStateWithLifecycle()
    val scheme = MaterialTheme.colorScheme
    val resources = LocalResources.current
    val busy = step == BackupStep.Working

    val saveTo = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) {
        vm.saveTo(it?.toString())
    }
    // Any file: a ".tapedo" file has no type of its own, and a picker filtering by type would hide it.
    val openFile = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) {
        vm.fileToRestore(it?.toString())
    }

    Column(Modifier.padding(vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.backup_title), style = MaterialTheme.typography.titleMedium)
        Text(stringResource(R.string.backup_about), style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
        PaperButton(stringResource(R.string.backup_save), onClick = vm::startSave, enabled = !busy, modifier = Modifier.fillMaxWidth())
        PaperButton(stringResource(R.string.backup_restore), onClick = { openFile.launch(arrayOf("*/*")) }, enabled = !busy, modifier = Modifier.fillMaxWidth())

        // A new password, typed twice - a typo here would lock the backup for good.
        Fold(step == BackupStep.NewPassword) {
            Column(Modifier.padding(top = 4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                PasswordField(stringResource(R.string.backup_password), password, vm::setPassword, stringResource(R.string.backup_password_hint, BackupViewModel.MIN_PASSWORD))
                PasswordField(stringResource(R.string.backup_repeat), repeat, vm::setRepeat, null)
                val problem = when {
                    repeat.isEmpty() -> null
                    password.length < BackupViewModel.MIN_PASSWORD -> stringResource(R.string.backup_too_short, BackupViewModel.MIN_PASSWORD)
                    repeat != password -> stringResource(R.string.backup_mismatch)
                    else -> null
                }
                FoldValue(problem) { Outcome(it, warn = true) }
                PaperButton(
                    stringResource(R.string.backup_pick_place),
                    onClick = {
                        saveTo.launch(resources.getString(R.string.backup_file_name, LocalDate.now().toString(), NoteBackup.EXTENSION))
                    },
                    style = PaperButtonStyle.FILLED,
                    enabled = vm.newPasswordOk(),
                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                )
                PaperButton(stringResource(R.string.record_cancel), onClick = vm::cancel, modifier = Modifier.fillMaxWidth())
            }
        }

        // The password of a picked file.
        val chosen = step as? BackupStep.FilePassword
        Fold(chosen != null) {
            Column(Modifier.padding(top = 4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                PasswordField(stringResource(R.string.backup_file_password), password, vm::setPassword, null, onDone = vm::restore)
                FoldValue(if (chosen?.wrong == true) stringResource(R.string.backup_wrong_password) else null) { Outcome(it, warn = true) }
                PaperButton(
                    stringResource(R.string.backup_do_restore),
                    onClick = vm::restore,
                    style = PaperButtonStyle.FILLED,
                    enabled = password.isNotEmpty(),
                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                )
                PaperButton(stringResource(R.string.record_cancel), onClick = vm::cancel, modifier = Modifier.fillMaxWidth())
            }
        }

        val outcome: Pair<String, Boolean>? = when (val s = step) {
            BackupStep.Working -> stringResource(R.string.backup_working) to false
            is BackupStep.Saved -> pluralStringResource(R.plurals.backup_saved, s.cards, s.cards) to false
            is BackupStep.Restored -> {
                val added = pluralStringResource(R.plurals.backup_restored, s.added, s.added)
                val skipped = if (s.alreadyThere > 0) " " + pluralStringResource(R.plurals.backup_already_there, s.alreadyThere, s.alreadyThere) else ""
                (added + skipped) to false
            }
            is BackupStep.Failed -> stringResource(
                when (s.why) {
                    BackupFailure.FILE -> R.string.backup_failed_file
                    BackupFailure.DATABASE -> R.string.backup_failed_database
                    BackupFailure.NOT_A_BACKUP -> R.string.backup_not_a_backup
                    BackupFailure.NEWER_VERSION -> R.string.backup_newer
                },
            ) to true
            else -> null
        }
        FoldValue(outcome) { (text, warn) -> Outcome(text, warn) }
    }
}

@Composable
private fun PasswordField(label: String, value: String, onChange: (String) -> Unit, placeholder: String?, onDone: () -> Unit = {}) {
    Column {
        Text(label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        LineField(value = value, onValueChange = onChange, label = label, placeholder = placeholder, secret = true, onDone = onDone)
    }
}

/** A result or a warning under the buttons, read out by TalkBack when it appears. */
@Composable
private fun Outcome(text: String, warn: Boolean) {
    Text(
        text,
        style = MaterialTheme.typography.bodyMedium,
        color = if (warn) TapedoTheme.colors.record else MaterialTheme.colorScheme.onSurface,
        modifier = Modifier.padding(top = 4.dp).semantics { liveRegion = LiveRegionMode.Polite },
    )
}
