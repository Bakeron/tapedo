package io.github.bakeron.tapedo.ui.home

import io.github.bakeron.tapedo.ui.components.SwapText
import android.os.Build
import android.view.HapticFeedbackConstants
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.clickable
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.onClick
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.bakeron.tapedo.R
import io.github.bakeron.tapedo.core.model.NoteType
import io.github.bakeron.tapedo.ui.cards.TypeMark
import io.github.bakeron.tapedo.ui.components.Fold
import io.github.bakeron.tapedo.ui.components.fadeSwap
import io.github.bakeron.tapedo.ui.theme.TapedoTheme

// The recorder's own parts on the home screen: record key, countdown, live panel, nameplate, counter.

/**
 * The record key in the middle, what used to stand above and under it on its sides (author 21.11.2026: the
 * block took room the card box needs) - on the left where the recording goes, on the right the key's name
 * (or "Cancel", or the tape counter) and the pause rule. Both sides are equally wide, so the key stays centred.
 */
@Composable
internal fun RecordControls(
    recording: RecordingState,
    /** Null: "by itself" - no kind chosen. */
    kind: NoteType?,
    pauseSeconds: Int,
    onRecordKey: () -> Unit,
) {
    val isRecording = recording is RecordingState.Active
    val stillNow = TapedoTheme.reduceMotion
    // During "3, 2, 1" nothing is recorded yet: the key says plainly that it cancels (author 11.11.2026 - a dimmed
    // key looked switched off, and "Record" pressed by mistake had no visible way out).
    val waiting = (recording as? RecordingState.Active)?.countdown?.let { it > 0 } == true
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // Where the recording goes, said before it starts (author 10.11.2026: a recording made on "Done" landed
        // on another divider without a word) - with the divider's own sign.
        Box(Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) {
            // Faded out, not removed, while recording - the key must not move.
            val shown by animateFloatAsState(
                targetValue = if (isRecording) 0f else 1f,
                animationSpec = if (stillNow) snap() else tween(SWAP_MS),
                label = "goes to",
            )
            run {
                val name = stringResource(kind?.let { tabNameRes(StackTab.of(it)) } ?: R.string.home_record_auto)
                val into = stringResource(R.string.home_record_into, name)
                Column(
                    Modifier
                        .graphicsLayer { alpha = shown }
                        .then(
                            if (isRecording) Modifier.clearAndSetSemantics { }
                            else Modifier.semantics(mergeDescendants = true) { contentDescription = into },
                        ),
                    horizontalAlignment = Alignment.End,
                ) {
                    Text(
                        stringResource(R.string.home_record_into_label),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.End,
                    )
                    AnimatedContent(
                        targetState = kind,
                        transitionSpec = { fadeSwap(stillNow) },
                        contentAlignment = Alignment.CenterEnd,
                        label = "goes to divider",
                    ) { shownKind ->
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            if (shownKind != null) TypeMark(shownKind, MaterialTheme.colorScheme.onSurface, size = 16.dp)
                            Text(
                                stringResource(shownKind?.let { tabNameRes(StackTab.of(it)) } ?: R.string.home_record_auto),
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                    }
                }
            }
        }
        RecordButton(
            recording = isRecording,
            label = stringResource(
                when {
                    waiting -> R.string.record_cancel
                    isRecording -> R.string.record_stop
                    else -> R.string.record_start
                },
            ),
            stateText = if (waiting) null else (recording as? RecordingState.Active)?.let {
                stringResource(R.string.record_state, spokenDuration(it.elapsedSeconds), spokenDuration(it.limitSeconds))
            },
            onClick = onRecordKey,
            modifier = Modifier.tourSpot(TourSpot.RECORD),
        )
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            val counter = (recording as? RecordingState.Active)?.let {
                stringResource(R.string.record_counter, clock(it.elapsedSeconds), clock(it.limitSeconds))
            }
            // The key's name, "Cancel" during the countdown, the tape counter while recording - each fades into
            // the next. The key already says all of it to screen readers.
            val under = when {
                waiting -> UnderKey.CANCEL
                counter != null -> UnderKey.COUNTER
                else -> UnderKey.NAME
            }
            val lastCounter = remember { arrayOf("") }
            if (counter != null) lastCounter[0] = counter
            AnimatedContent(
                targetState = under,
                transitionSpec = { fadeSwap(stillNow) },
                contentAlignment = Alignment.CenterStart,
                label = "beside the key",
            ) { shown ->
                when (shown) {
                    UnderKey.COUNTER -> CounterDisplay(counter ?: lastCounter[0], Modifier.clearAndSetSemantics { })
                    UnderKey.CANCEL -> Text(
                        text = stringResource(R.string.record_cancel),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = TapedoTheme.colors.record,
                        modifier = Modifier.clearAndSetSemantics { },
                    )
                    UnderKey.NAME -> Text(
                        text = stringResource(R.string.record_start),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.clearAndSetSemantics { },
                    )
                }
            }
            // A short tip only where it helps (author 21.11.2026): the pause rule only splits lists, so it shows on
            // shopping and lists. Events and tasks say what the rules listen for; notes and ideas need nothing.
            val hint = when (kind) {
                NoteType.SHOPPING, NoteType.CHECKLIST ->
                    if (pauseSeconds > 0) stringResource(R.string.home_pause_rule, pauseSeconds) else stringResource(R.string.home_pause_off)
                NoteType.EVENT -> stringResource(R.string.home_hint_event)
                NoteType.TASK -> stringResource(R.string.home_hint_task)
                NoteType.NOTE, NoteType.IDEA, null -> ""
            }
            AnimatedContent(
                targetState = hint,
                transitionSpec = { fadeSwap(stillNow).let { if (stillNow) it using null else it } },
                contentAlignment = Alignment.CenterStart,
                label = "tip beside the key",
            ) { shownHint ->
                if (shownHint.isNotEmpty()) {
                    Text(
                        shownHint,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

private enum class UnderKey { NAME, CANCEL, COUNTER }

/** While recording: the seismograph and the words as they are recognised. */
@Composable
internal fun ListeningPanel(state: RecordingState.Active, trace: () -> Trace, modifier: Modifier) {
    SpeakNowCue(state)
    Column(modifier, verticalArrangement = Arrangement.Center) {
        Seismograph(trace, SEISMOGRAPH_SAMPLES, penUp = !state.ready)
        Spacer(Modifier.height(16.dp))
        // The microphone is not open yet, or the phone restarts its recognizer - words said now would be lost.
        Fold(!state.listening) {
            SwapText(
                stringResource(if (state.micOpened) R.string.record_wait else R.string.record_starting),
                style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Bold),
                color = TapedoTheme.colors.record,
                contentAlignment = Alignment.CenterStart,
                modifier = Modifier.padding(bottom = 8.dp).semantics { liveRegion = LiveRegionMode.Polite },
            )
        }
        // "Listening…" fades out before the first words fade in.
        val still = TapedoTheme.reduceMotion
        AnimatedContent(
            targetState = state.text.isEmpty(),
            modifier = Modifier.weight(1f, fill = false),
            transitionSpec = { fadeSwap(still) },
            label = "words",
        ) { waiting ->
            if (waiting) {
                // Only when really listening: a typed "Listening…" (announced once); the REC lamp blinks by the counter.
                Fold(state.ready) { Text(
                    stringResource(R.string.record_listening),
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                ) }
            } else {
                // The growing text is not re-read on every word.
                Text(
                    state.text,
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                )
            }
        }
    }
}

/**
 * "3, 2, 1": one big typewriter digit on a round paper dial, so the user knows exactly when to start.
 * The digit is already huge - the system font size is ignored so it never runs off the dial.
 * A tap on the dial cancels - the hint under it says so, for a "Record" pressed by mistake.
 */
@Composable
internal fun CountdownDial(countdown: Int, onCancel: () -> Unit, modifier: Modifier = Modifier) {
    val colors = TapedoTheme.colors
    val spoken = stringResource(R.string.record_countdown, countdown)
    val cancel = stringResource(R.string.record_cancel)
    val digit = with(LocalDensity.current) { 120.dp.toSp() }
    Column(
        modifier
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClickLabel = cancel, role = Role.Button, onClick = onCancel)
            .padding(12.dp)
            .clearAndSetSemantics {
                contentDescription = spoken
                liveRegion = LiveRegionMode.Polite
                onClick(label = cancel) { onCancel(); true }
            },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier
                .size(200.dp)
                .background(colors.card, CircleShape)
                .border(3.dp, colors.record, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            // Each digit fades out before the next fades in.
            val still = TapedoTheme.reduceMotion
            AnimatedContent(
                targetState = countdown,
                transitionSpec = { fadeSwap(still) },
                label = "countdown digit",
            ) { shown ->
                Text(
                    shown.toString(),
                    style = MaterialTheme.typography.displayLarge.copy(fontSize = digit, lineHeight = digit),
                    fontWeight = FontWeight.Bold,
                    color = colors.record,
                )
            }
        }
        Spacer(Modifier.height(14.dp))
        Text(
            stringResource(R.string.record_countdown_cancel_hint),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** After the countdown, with the microphone open: speak now. */
internal val RecordingState.Active.ready: Boolean get() = countdown == 0 && listening

/**
 * One short buzz each time the microphone really listens: after the countdown, and again when it comes
 * back after the phone restarted its recognizer (words said in that gap are lost) - "speak now",
 * without looking at the screen.
 */
@Composable
internal fun SpeakNowCue(state: RecordingState.Active) {
    val view = LocalView.current
    val go = state.ready
    LaunchedEffect(go) {
        if (go) {
            view.performHapticFeedback(
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) HapticFeedbackConstants.CONFIRM
                else HapticFeedbackConstants.VIRTUAL_KEY,
            )
        }
    }
}

/** 75 -> "1:15" - like a tape counter. */
private fun clock(seconds: Int): String = "%d:%02d".format(seconds / 60, seconds % 60)

/** 75 -> "1 minuta 15 sekund" - how a screen reader should say the counter. */
@Composable
private fun spokenDuration(seconds: Int): String {
    val min = seconds / 60
    val sec = seconds % 60
    return when {
        min == 0 -> pluralStringResource(R.plurals.duration_seconds, sec, sec)
        sec == 0 -> pluralStringResource(R.plurals.duration_minutes, min, min)
        else -> pluralStringResource(R.plurals.duration_minutes, min, min) + " " +
            pluralStringResource(R.plurals.duration_seconds, sec, sec)
    }
}

/**
 * The recorder's nameplate: the name engraved on a narrow metal strip held by two screws -
 * part of the device, not an app bar title.
 */
@Composable
internal fun Nameplate(name: String) {
    val colors = TapedoTheme.colors
    val scheme = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(2.dp)
    Row(
        Modifier
            .background(colors.track, shape)
            .border(1.dp, colors.controlEdge, shape)
            .padding(horizontal = 8.dp, vertical = 5.dp)
            .clearAndSetSemantics {
                heading()
                contentDescription = name
            },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Screw()
        Text(
            name.uppercase(),
            style = MaterialTheme.typography.titleLarge.copy(
                letterSpacing = 4.sp,
                // Engraved: a light edge under each letter.
                shadow = Shadow(colors.knobLight.copy(alpha = 0.8f), Offset(0f, 1.5f), 0f),
            ),
            fontWeight = FontWeight.Bold,
            color = scheme.onSurface,
        )
        Screw()
    }
}

@Composable
private fun Screw() {
    val colors = TapedoTheme.colors
    Canvas(Modifier.size(9.dp)) {
        drawCircle(colors.knob)
        drawCircle(colors.controlEdge, style = Stroke(1.dp.toPx()))
        // The slot, a little turned.
        val r = size.minDimension / 2 * 0.7f
        drawLine(
            colors.controlEdge,
            Offset(center.x - r * 0.8f, center.y - r * 0.6f),
            Offset(center.x + r * 0.8f, center.y + r * 0.6f),
            strokeWidth = 1.2.dp.toPx(),
        )
    }
}

/** The tape counter in a small recessed display window (amber digits in Panel, graphite in Paper), under the REC lamp. */
@Composable
private fun CounterDisplay(text: String, modifier: Modifier = Modifier) {
    val colors = TapedoTheme.colors
    val shape = RoundedCornerShape(3.dp)
    // The lamp above the digits: the window has to fit beside the key on a narrow phone.
    Column(
        modifier
            .background(colors.display, shape)
            .border(1.dp, colors.controlEdge, shape)
            .padding(horizontal = 10.dp, vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        RecLamp()
        Text(
            text,
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = FontWeight.Bold,
            color = colors.displayInk,
        )
    }
}

/** Red REC lamp: blinks once a second while recording; steady with "reduce motion". */
@Composable
private fun RecLamp() {
    val colors = TapedoTheme.colors
    val alpha = if (TapedoTheme.reduceMotion) {
        1f
    } else {
        val blink = rememberInfiniteTransition(label = "rec")
        val a by blink.animateFloat(
            initialValue = 1f,
            targetValue = 0.25f,
            animationSpec = infiniteRepeatable(tween(durationMillis = 500), RepeatMode.Reverse),
            label = "recAlpha",
        )
        a
    }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Canvas(Modifier.size(9.dp)) { drawCircle(colors.record.copy(alpha = alpha)) }
        Text(
            stringResource(R.string.record_lamp),
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Bold,
            color = colors.record,
        )
    }
}
