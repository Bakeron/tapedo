package io.github.bakeron.tapedo.ui.settings

import io.github.bakeron.tapedo.ui.components.SwapText
import io.github.bakeron.tapedo.ui.components.Swap
import io.github.bakeron.tapedo.ui.components.TickMark
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.animateColorAsState
import android.view.WindowManager
import androidx.activity.compose.LocalActivity
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import io.github.bakeron.tapedo.R
import io.github.bakeron.tapedo.core.settings.AiProvider
import io.github.bakeron.tapedo.core.settings.AppSettings
import io.github.bakeron.tapedo.ui.components.Fold
import io.github.bakeron.tapedo.ui.components.FoldValue
import io.github.bakeron.tapedo.ui.components.PaperButton
import io.github.bakeron.tapedo.ui.components.PaperButtonStyle
import io.github.bakeron.tapedo.ui.theme.TapedoTheme
import kotlinx.coroutines.delay

// One provider's fields in the AI settings: how to get a key, the key, the model, the connection check.

/** "How to get a key" - unfolded while there is no key (the next thing to do), with "Create a key". */
@Composable
internal fun KeySteps(p: AiProvider, steps: List<Int>, noKey: Boolean) {
    val uri = LocalUriHandler.current
    var open by rememberSaveable(p, noKey) { mutableStateOf(noKey) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Unfold(stringResource(R.string.ai_how_key), open) { open = !open }
        Fold(open) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                PaperButton(stringResource(R.string.ai_get_key), onClick = { uri.openUri(p.keyPage) }, opensOutside = true)
                steps.forEachIndexed { i, step -> Step(i + 1, stringResource(step)) }
            }
        }
    }
}

/** Numbered step with the number in a pencil-drawn circle. */
@Composable
private fun Step(number: Int, text: String) {
    val colors = TapedoTheme.colors
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Box(
            Modifier
                .sizeIn(minWidth = 24.dp, minHeight = 24.dp)
                .border(1.5.dp, MaterialTheme.colorScheme.onSurfaceVariant, CircleShape)
                .background(colors.card, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Text("$number", style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(horizontal = 4.dp))
        }
        Text(text, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f).padding(top = 3.dp))
    }
}

/** How many keys are readable on screen now (main thread only) - see [KeyField]. */
private var keysShown = 0

/** A key: typed once, saved straight to the phone's vault, shown only as "••••1234" unless "Show key". */
@Composable
internal fun KeyField(p: AiProvider, st: ProviderState, actions: AiActions) {
    val scheme = MaterialTheme.colorScheme
    val label = stringResource(R.string.ai_key)
    // While the key is readable on screen, no screenshot or screen recording may catch it.
    val window = LocalActivity.current?.window
    // Counted: with two keys shown, hiding one must not lift the block while the other is still readable.
    DisposableEffect(st.shown, window) {
        if (st.shown && window != null && keysShown++ == 0) window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        onDispose {
            if (st.shown && window != null && --keysShown == 0) window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
    }
    LaunchedEffect(st.keyNote) {
        if (st.keyNote != null) {
            delay(3_000)
            actions.keyNoteSeen(p)
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                label,
                style = MaterialTheme.typography.labelLarge,
                color = scheme.onSurfaceVariant,
                modifier = Modifier.weight(1f).heightIn(min = 48.dp).wrapContentHeight(),
            )
            // Only a saved key can be shown (author's decision 7.11.2026); the row keeps its height either way.
            AnimatedVisibility(
                visible = st.keySuffix != null,
                enter = if (TapedoTheme.reduceMotion) EnterTransition.None else fadeIn(tween(220)),
                exit = if (TapedoTheme.reduceMotion) ExitTransition.None else fadeOut(tween(160)),
            ) {
                SwapText(
                    stringResource(if (st.shown) R.string.ai_hide_key else R.string.ai_show_key),
                    style = MaterialTheme.typography.labelLarge.copy(textDecoration = TextDecoration.Underline),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .clickable(role = Role.Switch) { actions.showKey(p, !st.shown) }
                        .semantics { selected = st.shown }
                        .padding(start = 12.dp, top = 14.dp, bottom = 14.dp),
                )
            }
        }
        LineField(
            value = st.draft,
            onValueChange = { actions.editKey(p, it) },
            label = label,
            placeholder = st.keySuffix?.let { "••••$it" },
            secret = true,
            showText = st.shown,
        )
        SwapText(
            if (st.keySuffix != null) stringResource(R.string.ai_key_set, st.keySuffix) else stringResource(R.string.ai_key_not_set),
            style = MaterialTheme.typography.bodySmall,
            color = scheme.onSurfaceVariant,
            contentAlignment = Alignment.CenterStart,
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            PaperButton(
                stringResource(R.string.ai_key_save),
                onClick = { actions.saveKey(p) },
                style = PaperButtonStyle.FILLED,
                enabled = st.draft.length >= 8 && st.draft != st.revealed,
            )
            // Deleting a key takes two taps. The key fades in once a key is saved and out when it is gone.
            AnimatedVisibility(
                visible = st.keySuffix != null,
                enter = if (TapedoTheme.reduceMotion) EnterTransition.None else fadeIn(tween(200)) + expandHorizontally(tween(200)),
                exit = if (TapedoTheme.reduceMotion) ExitTransition.None else fadeOut(tween(200)) + shrinkHorizontally(tween(200)),
            ) {
                var confirm by rememberSaveable(p, st.keySuffix) { mutableStateOf(false) }
                PaperButton(
                    stringResource(if (confirm) R.string.ai_key_delete_confirm else R.string.ai_key_delete),
                    onClick = { if (confirm) actions.deleteKey(p) else confirm = true },
                    style = PaperButtonStyle.DANGER,
                )
            }
        }
        FoldValue(st.keyNote) { note ->
            Text(
                stringResource(if (note == KeyNote.SAVED) R.string.ai_key_saved_note else R.string.ai_key_deleted_note),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            )
        }
        Text(stringResource(R.string.ai_key_hint), style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
    }
}

/** "Model": saved when the field is left (not on every letter); empty = the provider's default model. */
@Composable
internal fun ModelField(p: AiProvider, settings: AppSettings, actions: AiActions) {
    val saved = settings.aiModels[p].orEmpty()
    var draft by rememberSaveable(p, saved) { mutableStateOf(saved) }
    var justSaved by remember { mutableStateOf(false) }
    val focus = LocalFocusManager.current
    val label = stringResource(R.string.ai_model)
    fun save() {
        if (draft.trim() != saved) {
            actions.setModel(p, draft)
            justSaved = true
        }
    }
    LaunchedEffect(justSaved) {
        if (justSaved) {
            delay(3_000)
            justSaved = false
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        LineField(
            value = draft,
            onValueChange = { draft = it.take(AppSettings.MAX_MODEL_NAME) },
            label = label,
            placeholder = p.defaultModel,
            secret = false,
            onDone = { focus.clearFocus() },
            onLeave = ::save,
        )
        Fold(justSaved) { SavedNote() }
        Text(
            stringResource(R.string.ai_model_hint, p.defaultModel),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** "Show free models": the provider's list (or the one saved in the app); a tape is a pick. */
@Composable
internal fun ModelPicker(p: AiProvider, current: String, st: ProviderState, actions: AiActions) {
    val loading = st.models == ModelsState.Loading
    Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }) {
        PaperButton(
            stringResource(if (loading) R.string.ai_free_models_fetching else R.string.ai_free_models_fetch),
            onClick = { actions.fetchModels(p) },
            enabled = !loading,
        )
        FoldValue((st.models as? ModelsState.Loaded)?.list) { list ->
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                val problem = list.problem
                if (problem != null) {
                    Warning(stringResource(R.string.ai_free_models_failed, problemText(problem.problem)))
                } else {
                    Text(
                        stringResource(if (list.fromProvider) R.string.ai_free_models_live else R.string.ai_free_models_saved),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (list.models.isNotEmpty()) {
                    Text(stringResource(R.string.ai_free_models), style = MaterialTheme.typography.bodySmall)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        for (m in list.models) ModelTape(m, m == current) { actions.setModel(p, m) }
                    }
                }
            }
        }
    }
}

/** A model name punched on label-maker tape; the picked one is inked and ticked. */
@Composable
private fun ModelTape(name: String, picked: Boolean, onPick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val colors = TapedoTheme.colors
    val shape = RoundedCornerShape(2.dp)
    val chosen = stringResource(R.string.ai_model_chosen)
    val still = TapedoTheme.reduceMotion
    val ink by animateColorAsState(if (picked) scheme.onPrimary else scheme.onSurface, if (still) snap() else tween(200), label = "model ink")
    val fill by animateColorAsState(if (picked) scheme.primary else colors.card, if (still) snap() else tween(200), label = "model fill")
    val edge by animateColorAsState(if (picked) scheme.primary else colors.controlEdge, if (still) snap() else tween(200), label = "model edge")
    // Picking fades the tape's face out and back in with the tick - as the text swap did before the tick was drawn.
    Swap(
        picked,
        contentAlignment = Alignment.CenterStart,
        modifier = Modifier
            .heightIn(min = 48.dp)
            .clickable(role = Role.RadioButton, onClick = onPick)
            .semantics {
                selected = picked
                if (picked) stateDescription = chosen
            }
            .padding(vertical = 6.dp)
            .background(fill, shape)
            .border(1.dp, edge, shape)
            .padding(horizontal = 10.dp, vertical = 8.dp),
    ) { shownPicked ->
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            if (shownPicked) TickMark(MaterialTheme.typography.labelLarge, color = ink)
            Text(name, style = MaterialTheme.typography.labelLarge, color = ink)
        }
    }
}

/** "✓ Saved" under a field that saves itself - read out once by a screen reader. */
@Composable
internal fun SavedNote() {
    Row(
        Modifier.semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        TickMark(MaterialTheme.typography.bodySmall)
        Text(stringResource(R.string.ai_model_saved), style = MaterialTheme.typography.bodySmall)
    }
}

/** "Check connection": one tiny question with the model from the settings. */
@Composable
internal fun ConnectionCheck(p: AiProvider, st: ProviderState, actions: AiActions) {
    val running = st.check == CheckState.Running
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        PaperButton(
            stringResource(if (running) R.string.ai_testing else R.string.ai_test),
            onClick = { actions.check(p) },
            enabled = !running && st.keySuffix != null,
        )
        Text(
            stringResource(R.string.ai_test_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        // The result unfolds when it comes and folds away on the next check.
        FoldValue(st.check.takeIf { it is CheckState.Ok || it is CheckState.Failed }, Modifier.semantics { liveRegion = LiveRegionMode.Polite }) { c ->
            when (c) {
                is CheckState.Ok -> Text(stringResource(R.string.ai_test_ok, c.model), style = MaterialTheme.typography.bodyMedium)
                is CheckState.Failed -> ProblemView(c.problem)
                else -> Unit
            }
        }
    }
}

/**
 * A field as a line on a paper form: a pencil line to write on - not Material's floating-label box.
 * The line gets thicker and inked while the field has focus.
 * @param secret password keyboard and dots: no suggestions, no learning - a key never reaches the keyboard's dictionary.
 */
@Composable
internal fun LineField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    placeholder: String?,
    secret: Boolean,
    onDone: () -> Unit = {},
    onLeave: () -> Unit = {},
    /** A sum of money: the number keyboard with a decimal point. */
    number: Boolean = false,
    /** A [secret] shown in plain letters ("Show key") - still the password keyboard, so it is never learned. */
    showText: Boolean = false,
) {
    val scheme = MaterialTheme.colorScheme
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val lineWidth by animateDpAsState(if (focused) 2.5.dp else 1.5.dp, if (TapedoTheme.reduceMotion) snap() else tween(200), label = "line width")
    val lineInk by animateColorAsState(if (focused) scheme.primary else scheme.outline, if (TapedoTheme.reduceMotion) snap() else tween(200), label = "line ink")
    var hadFocus by remember { mutableStateOf(false) }
    val style = MaterialTheme.typography.bodyLarge.copy(color = scheme.onSurface)
    BasicTextField(
        value = value,
        onValueChange = onValueChange,
        singleLine = true,
        visualTransformation = if (secret && !showText) PasswordVisualTransformation() else VisualTransformation.None,
        keyboardOptions = KeyboardOptions(
            keyboardType = when {
                secret -> KeyboardType.Password
                number -> KeyboardType.Decimal
                else -> KeyboardType.Uri
            },
            autoCorrectEnabled = false,
            imeAction = ImeAction.Done,
        ),
        keyboardActions = KeyboardActions(onDone = { onDone() }),
        textStyle = style,
        cursorBrush = SolidColor(scheme.primary),
        interactionSource = interaction,
        decorationBox = { inner ->
            Box {
                val hint by animateFloatAsState(
                    if (value.isEmpty() && placeholder != null) 1f else 0f,
                    if (TapedoTheme.reduceMotion) snap() else tween(150),
                    label = "placeholder",
                )
                if (placeholder != null && hint > 0f) {
                    Text(placeholder, style = style.copy(color = scheme.onSurfaceVariant), modifier = Modifier.graphicsLayer { alpha = hint })
                }
                inner()
            }
        },
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .onFocusChanged {
                if (hadFocus && !it.isFocused) onLeave()
                hadFocus = it.isFocused
            }
            .semantics { contentDescription = label }
            .drawBehind {
                val stroke = lineWidth.toPx()
                val y = size.height - stroke / 2
                drawLine(lineInk, Offset(0f, y), Offset(size.width, y), stroke)
            }
            .padding(top = 12.dp, bottom = 8.dp),
    )
}
