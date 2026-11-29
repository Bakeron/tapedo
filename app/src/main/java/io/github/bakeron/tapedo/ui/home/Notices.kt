package io.github.bakeron.tapedo.ui.home

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.bakeron.tapedo.R
import io.github.bakeron.tapedo.core.report.Problem
import io.github.bakeron.tapedo.core.speech.SpeechError
import io.github.bakeron.tapedo.ui.components.PaperButton
import io.github.bakeron.tapedo.ui.theme.TapedoTheme

// Notes pinned above the stack: errors, refusals, "no offline speech".

/**
 * In place of the record key when "Online: never" is set and Android cannot recognise speech on this phone: the
 * system could send the voice to Google by itself, so Tapedo does not record - and says why and what to do.
 */
@Composable
internal fun NoOfflineSpeech(onOpenSettings: () -> Unit, modifier: Modifier = Modifier) {
    Column(
        modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            stringResource(R.string.record_blocked_title),
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
            color = TapedoTheme.colors.record,
            modifier = Modifier.semantics { heading() },
        )
        Text(stringResource(R.string.record_blocked_why), style = MaterialTheme.typography.bodySmall)
        Text(stringResource(R.string.record_blocked_how), style = MaterialTheme.typography.bodySmall)
        PaperButton(stringResource(R.string.record_blocked_settings), onClick = onOpenSettings, modifier = Modifier.fillMaxWidth())
    }
}

/** A note pinned above the stack: red edge, message, actions. */
@Composable
private fun PinnedNote(content: @Composable ColumnScope.() -> Unit) {
    val colors = TapedoTheme.colors
    val shape = RoundedCornerShape(3.dp)
    Column(
        Modifier
            .fillMaxWidth()
            .background(colors.card, shape)
            .border(1.5.dp, colors.record, shape)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        content = content,
    )
}

@Composable
internal fun ErrorNote(
    error: SpeechError,
    askOnline: Boolean,
    onOnlineOnce: () -> Unit,
    onOnlineAlways: () -> Unit,
    onDismiss: () -> Unit,
    code: Int? = null,
    onReport: ((Problem) -> Unit)? = null,
) {
    val context = LocalContext.current
    val offlineAsk = error == SpeechError.OFFLINE_UNAVAILABLE && askOnline
    PinnedNote {
        Text(
            if (offlineAsk) stringResource(R.string.speech_error_offline_ask) else speechErrorText(error),
            style = MaterialTheme.typography.bodyMedium,
            // Read out at once - the focus is still on the record key.
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Assertive },
        )
        // The offline way first: the language pack keeps the voice on the phone (author 11.11.2026).
        if (error == SpeechError.OFFLINE_UNAVAILABLE) {
            PaperButton(
                stringResource(R.string.speech_get_offline_pack),
                onClick = {
                    val voice = Intent(Settings.ACTION_VOICE_INPUT_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    val general = Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    try {
                        context.startActivity(voice)
                    } catch (_: android.content.ActivityNotFoundException) {
                        context.startActivity(general)
                    }
                },
                modifier = Modifier.fillMaxWidth(),
            )
        }
        // Online recognition only after a clear yes - for this recording or from now on.
        if (offlineAsk) {
            PaperButton(stringResource(R.string.speech_online_once), onClick = onOnlineOnce, modifier = Modifier.fillMaxWidth())
            PaperButton(stringResource(R.string.speech_online_always), onClick = onOnlineAlways, modifier = Modifier.fillMaxWidth())
        }
        if (error == SpeechError.NO_PERMISSION) {
            PaperButton(
                stringResource(R.string.mic_open_settings),
                onClick = {
                    context.startActivity(
                        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                    )
                },
                modifier = Modifier.fillMaxWidth(),
            )
        }
        // Errors the user cannot fix: the author should hear about them at once.
        if (onReport != null && error in REPORTABLE_ERRORS) {
            ReportButton { onReport(Problem.RecordingFailed(error.name, code)) }
        }
        PaperButton(stringResource(R.string.home_dismiss), onClick = onDismiss)
    }
}

private val REPORTABLE_ERRORS = setOf(SpeechError.OTHER, SpeechError.NOT_AVAILABLE, SpeechError.BUSY)

@Composable
private fun ReportButton(onClick: () -> Unit) {
    PaperButton(stringResource(R.string.report_send), onClick = onClick, modifier = Modifier.fillMaxWidth())
    Text(stringResource(R.string.report_privacy), style = MaterialTheme.typography.bodySmall)
}

/** The recording still works (the old way) - told calmly, once, with the report button. */
@Composable
internal fun OwnAudioRefusedNote(code: Int, onReport: ((Problem) -> Unit)?, onDismiss: () -> Unit) {
    PinnedNote {
        Text(
            stringResource(R.string.own_audio_refused) +
                if (onReport != null) " " + stringResource(R.string.own_audio_refused_report) else "",
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        )
        if (onReport != null) ReportButton { onReport(Problem.OwnAudioRefused(code)) }
        PaperButton(stringResource(R.string.home_dismiss), onClick = onDismiss)
    }
}

@Composable
internal fun LockedNotesNote(onDismiss: () -> Unit) {
    PinnedNote {
        Text(stringResource(R.string.locked_notes_title), style = MaterialTheme.typography.titleMedium)
        Text(
            stringResource(R.string.locked_notes_body),
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        )
        PaperButton(stringResource(R.string.locked_notes_ok), onClick = onDismiss)
    }
}

@Composable
internal fun ActionFailedNote(onDismiss: () -> Unit) {
    PinnedNote {
        Text(
            stringResource(R.string.stack_action_failed),
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Assertive },
        )
        PaperButton(stringResource(R.string.home_dismiss), onClick = onDismiss)
    }
}

@Composable
internal fun speechErrorText(error: SpeechError): String = stringResource(
    when (error) {
        SpeechError.NO_PERMISSION -> R.string.speech_error_permission
        SpeechError.NOT_AVAILABLE -> R.string.speech_error_not_available
        SpeechError.NO_SPEECH -> R.string.speech_error_no_speech
        SpeechError.NETWORK -> R.string.speech_error_network
        SpeechError.BUSY -> R.string.speech_error_busy
        SpeechError.OFFLINE_UNAVAILABLE -> R.string.speech_error_offline_never
        SpeechError.OTHER -> R.string.speech_error_other
    },
)
