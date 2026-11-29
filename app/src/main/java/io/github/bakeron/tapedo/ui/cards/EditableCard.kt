package io.github.bakeron.tapedo.ui.cards

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.offset
import androidx.compose.ui.layout.layout
import io.github.bakeron.tapedo.R
import io.github.bakeron.tapedo.core.model.Note
import io.github.bakeron.tapedo.core.model.NoteType
import io.github.bakeron.tapedo.core.model.Priority
import io.github.bakeron.tapedo.core.model.changeType
import io.github.bakeron.tapedo.core.model.tidy
import io.github.bakeron.tapedo.ui.components.Fold
import io.github.bakeron.tapedo.ui.components.FoldValue
import io.github.bakeron.tapedo.ui.components.LabelTape
import io.github.bakeron.tapedo.ui.components.fadeSwap
import io.github.bakeron.tapedo.ui.components.PairOrStack
import io.github.bakeron.tapedo.ui.components.PaperButton
import io.github.bakeron.tapedo.ui.components.PaperButtonStyle
import io.github.bakeron.tapedo.ui.components.SlideSelector
import io.github.bakeron.tapedo.ui.home.TypeTapeBar
import io.github.bakeron.tapedo.ui.theme.TapedoTheme

/**
 * The card in the card view, written on directly (author 13.11.2026: reading in one place and writing in
 * another was chaos): its kind on top ("Zadanie 3"), the title, text or items to tick, add and remove,
 * place, date, time and "done", on the paper of its kind with the priority tape (no "AI" mark - author 26.11.2026).
 * Every change goes to [onChange] at once. A list shows [voiceKey] ("Add by voice") next to "Add item".
 */
@Composable
fun EditableCard(
    note: Note,
    number: Int?,
    onChange: (Note) -> Unit,
    modifier: Modifier = Modifier,
    voiceKey: (@Composable () -> Unit)? = null,
    itemUndo: ItemUndo? = null,
) {
    // Another type is another paper: the old sheet fades out, then the new one fades in (author 21.11.2026).
    val still = TapedoTheme.reduceMotion
    AnimatedContent(
        targetState = note.type,
        modifier = modifier,
        transitionSpec = { fadeSwap(still).let { if (still) it using null else it } },
        contentAlignment = Alignment.TopCenter,
        label = "card paper",
    ) { shownType ->
        CardSheet(if (shownType == note.type) note else note.copy(type = shownType), number, onChange, voiceKey, itemUndo)
    }
}

@Composable
private fun CardSheet(
    note: Note,
    number: Int?,
    onChange: (Note) -> Unit,
    voiceKey: (@Composable () -> Unit)?,
    itemUndo: ItemUndo?,
) {
    val scheme = MaterialTheme.colorScheme
    val context = LocalContext.current
    val locale = appLocale()
    val today = rememberToday()
    val type = note.type
    // A crooked priority tape sticks out about 14 dp above the card, and the scrolling screen cut its top off
    // (author 14.11.2026) - the card keeps that room inside its own bounds. Straight tapes fit already.
    val tapeRoom = if (type != NoteType.IDEA && TapedoTheme.tilt(1f) != 0f) 14.dp else 0.dp
    // Centred: the receipt and the idea slip are narrower than the screen.
    Box(Modifier.fillMaxWidth().padding(top = tapeRoom), contentAlignment = Alignment.TopCenter) {
        Box(Modifier.fillMaxWidth(paperWidth(type))) {
            // The gap above each part sits inside it, so a part that folds away takes its gap along -
            // a shared spacedBy gap would jump in or out at the end of the fold.
            CardPaper(
                note,
                Modifier.padding(top = 6.dp, end = 6.dp),
                verticalArrangement = Arrangement.Top,
            ) {
                // The kind in small capitals, numbered like on the stack; date and time have their own lines below.
                // A list has no such header: its number is the title field's hint instead (author 26.11.2026).
                val kind = if (number != null && type != NoteType.EVENT) numberedName(type, number) else stringResource(typeNameRes(type))
                val listTitle = type == NoteType.CHECKLIST
                if (!listTitle) {
                    Text(
                        kind.uppercase(locale),
                        style = MaterialTheme.typography.labelSmall,
                        color = scheme.onSurfaceVariant,
                        modifier = Modifier.padding(end = 52.dp, bottom = GAP).semantics { heading() },
                    )
                }
                // Title and place wrap onto more lines instead of scrolling sideways (author 21.11.2026);
                // still one line of meaning, so Enter makes a space.
                if (listTitle) {
                    ListTitleField(note, if (number != null) kind else stringResource(R.string.default_checklist_title), onChange)
                } else {
                    PaperField(
                        label = stringResource(R.string.editor_field_title),
                        value = note.title,
                        onValueChange = { onChange(note.copy(title = it.replace('\n', ' '))) },
                        textStyle = MaterialTheme.typography.titleLarge,
                    )
                }
                // A list is its items - an empty "text" field above them only takes room.
                // Text a list already has (e.g. from the AI) stays visible and editable.
                Fold(!note.type.hasItems || note.body.isNotBlank()) {
                    PaperField(
                        label = stringResource(R.string.editor_field_body),
                        value = note.body,
                        onValueChange = { onChange(note.copy(body = it)) },
                        textStyle = MaterialTheme.typography.bodyLarge,
                        minLines = if (note.type.hasItems) 1 else 3,
                        // A note is written on lined paper.
                        ruled = note.type == NoteType.NOTE,
                        modifier = Modifier.padding(top = GAP),
                    )
                }
                Fold(note.type.hasItems) {
                    Box(Modifier.padding(top = GAP)) { ItemsEditor(note, voiceKey, itemUndo) { onChange(note.copy(items = it)) } }
                }
                Fold(note.type == NoteType.EVENT) {
                    PaperField(
                        label = stringResource(R.string.editor_field_place),
                        value = note.place.orEmpty(),
                        onValueChange = { onChange(note.copy(place = it.replace('\n', ' '))) },
                        textStyle = MaterialTheme.typography.bodyLarge,
                        modifier = Modifier.padding(top = GAP),
                    )
                }
                FoldValue(note.dueEpochDay, Modifier.padding(top = GAP)) { day ->
                    Removable(
                        label = stringResource(R.string.editor_due, dueText(context, day, today, locale)),
                        removeLabel = stringResource(R.string.editor_remove_due),
                        onRemove = { onChange(note.copy(dueEpochDay = null)) },
                    )
                }
                FoldValue(note.timeMinutes, Modifier.padding(top = GAP)) { minutes ->
                    Removable(
                        label = stringResource(R.string.editor_time, clockTime(minutes)),
                        removeLabel = stringResource(R.string.editor_remove_time),
                        onRemove = { onChange(note.copy(timeMinutes = null)) },
                    )
                }
                Fold(note.type == NoteType.TASK, Modifier.padding(top = GAP)) {
                    DoneToggle(note.done) { onChange(note.copy(done = it)) }
                }
            }
            // Ideas have no priority, so no tape.
            if (type != NoteType.IDEA) {
                val priorityDesc = stringResource(R.string.card_priority_desc, priorityName(note.priority))
                PriorityTape(
                    note.priority,
                    Modifier
                        .align(Alignment.TopEnd)
                        .offset(x = 4.dp, y = 4.dp)
                        .semantics { contentDescription = priorityDesc },
                )
            }
        }
    }
}

/**
 * Under the card: a wide "Show settings" key (author 15.11.2026: the card itself comes first), and behind it
 * its type, its priority (not for an idea), then "Share" and "Delete card" as the last keys.
 */
@Composable
fun CardOptions(
    note: Note,
    onChange: (Note) -> Unit,
    onDelete: () -> Unit,
    /** Kept by the caller: the options fold away while adding by voice and come back as they were (author 26.11.2026). */
    open: Boolean,
    onOpenChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    onOpened: () -> Unit = {},
) {
    val context = LocalContext.current
    val locale = appLocale()
    val today = rememberToday()
    val keyboard = LocalSoftwareKeyboardController.current
    val focus = LocalFocusManager.current
    Column(modifier) {
        PaperButton(
            stringResource(if (open) R.string.editor_options_hide else R.string.editor_options_show),
            onClick = {
                // With the keyboard up the unfolding happened behind it and the key seemed to do nothing
                // (author 21.11.2026) - the keyboard slides away first.
                keyboard?.hide()
                focus.clearFocus()
                onOpenChange(!open)
                if (!open) onOpened()
            },
            modifier = Modifier.fillMaxWidth(),
        )
        // The type row reaches out to the screen's edges, but unfolding clips to the fold's own bounds: the fold
        // reaches out as far, or the row's ends popped in only after the motion (author 21.11.2026).
        Fold(open, Modifier.reachOut(TAPE_BLEED)) {
        Column(Modifier.padding(horizontal = TAPE_BLEED).padding(top = 18.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            LabelTape(stringResource(R.string.editor_field_type))
            TypeTapeBar(
                selected = note.type,
                onSelect = { type -> if (type != null) onChange(note.changeType(type)) },
                includeAuto = false,
                bleed = TAPE_BLEED,
                // The first tape starts under the "Type" label, not further in (author 21.11.2026).
                inset = 0.dp,
            )
        }
        // Ideas have no priority: the selector folds away when the type turns into one.
        Fold(note.type != NoteType.IDEA) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                LabelTape(stringResource(R.string.editor_field_priority))
                SlideSelector(
                    options = Priority.entries,
                    selected = note.priority,
                    label = { priorityName(it) },
                    onSelect = { onChange(note.copy(priority = it)) },
                )
            }
        }
        PairOrStack(Modifier.fillMaxWidth()) {
            PaperButton(
                stringResource(R.string.card_share),
                onClick = { shareNote(context, note.tidy(), today, locale) },
            )
            PaperButton(
                stringResource(R.string.editor_delete),
                onClick = onDelete,
                style = PaperButtonStyle.DANGER,
            )
        }
        }
        }
    }
}

/** The card screen's side margins (12 dp) and the options' own (4 dp) - how far the type row reaches out. */
private val TAPE_BLEED = 16.dp

/** Lays the content out [by] wider on both sides than the room it is given, overhanging it evenly. */
private fun Modifier.reachOut(by: Dp): Modifier = layout { measurable, constraints ->
    val out = by.roundToPx()
    val placeable = measurable.measure(constraints.offset(horizontal = 2 * out))
    layout(placeable.width - 2 * out, placeable.height) { placeable.place(-out, 0) }
}

/**
 * A list's own name, with its number as the hint ("Lista 2") while it has none (author 26.11.2026). The card
 * keeps the plain kind name then, so the stack numbers it; a typed name shows everywhere instead.
 */
@Composable
private fun ListTitleField(note: Note, numbered: String, onChange: (Note) -> Unit) {
    val names = kindNames(note.type)
    val plain = stringResource(R.string.default_checklist_title)
    fun stored(text: String) = text.replace('\n', ' ').ifBlank { plain }
    fun shown() = if (hasOwnListName(note, names)) note.title else ""
    var text by remember(note.id) { mutableStateOf(shown()) }
    // Titles this field wrote itself. The card comes back a frame late while typing, so an older one of these is
    // not news - taking it as a title from outside ate the last letters of fast typing.
    val mine = remember(note.id) { mutableSetOf(note.title) }
    // A title set from outside (the AI's version taken) comes into the field.
    LaunchedEffect(note.title) {
        if (note.title !in mine) {
            text = shown()
            mine.clear()
            mine += note.title
        }
    }
    PaperField(
        label = stringResource(R.string.editor_field_title),
        value = text,
        onValueChange = {
            text = it.replace('\n', ' ')
            val title = stored(it)
            mine += title
            onChange(note.copy(title = title))
        },
        textStyle = MaterialTheme.typography.titleLarge,
        placeholder = numbered,
    )
}

/** A label and a line to write on - no boxed Material field. The line thickens while typing. */
@Composable
private fun PaperField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    textStyle: TextStyle,
    singleLine: Boolean = false,
    minLines: Int = 1,
    ruled: Boolean = false,
    modifier: Modifier = Modifier,
    /** Shown faded while the field is empty; it fades out with the first letter. */
    placeholder: String? = null,
) {
    val scheme = MaterialTheme.colorScheme
    val rule = TapedoTheme.colors.rule
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    var layout by remember { mutableStateOf<TextLayoutResult?>(null) }
    Column(modifier) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = scheme.onSurfaceVariant)
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            textStyle = textStyle.copy(color = scheme.onSurface),
            singleLine = singleLine,
            minLines = minLines,
            cursorBrush = SolidColor(scheme.primary),
            interactionSource = interaction,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
            onTextLayout = { layout = it },
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 4.dp)
                .semantics { contentDescription = label },
            decorationBox = { inner ->
                Column {
                    // Ruled: a faint rule between the lines, spaced by the text's own lines (any text size);
                    // the line below the field is the last rule.
                    Box(
                        if (ruled) {
                            Modifier.drawBehind {
                                val text = layout ?: return@drawBehind
                                // Each rule under its own line: the first line is taller than the next ones,
                                // so one step from it drifted into the words from the third line on.
                                val n = text.lineCount
                                val step = when {
                                    n >= 2 -> text.getLineBottom(1) - text.getLineTop(1)
                                    textStyle.lineHeight.isSp -> textStyle.lineHeight.toPx()
                                    else -> text.getLineBottom(0) - text.getLineTop(0)
                                }
                                val lines = maxOf(n, minLines)
                                for (i in 1 until lines) {
                                    val y = if (i < n) text.getLineBottom(i - 1) else text.getLineBottom(n - 1) + step * (i - n)
                                    drawLine(rule, Offset(0f, y), Offset(size.width, y), strokeWidth = 1.dp.toPx())
                                }
                            }
                        } else {
                            Modifier
                        },
                    ) {
                        if (placeholder != null) {
                            val hint by animateFloatAsState(
                                targetValue = if (value.isEmpty()) 1f else 0f,
                                animationSpec = if (TapedoTheme.reduceMotion) snap() else tween(200),
                                label = "field hint",
                            )
                            if (hint > 0f) {
                                Text(
                                    placeholder,
                                    style = textStyle,
                                    color = scheme.onSurfaceVariant,
                                    modifier = Modifier.graphicsLayer { alpha = hint }.clearAndSetSemantics { },
                                )
                            }
                        }
                        inner()
                    }
                    Spacer(Modifier.height(6.dp))
                    val still = TapedoTheme.reduceMotion
                    val lineHeight by animateDpAsState(if (focused) 2.dp else 1.dp, if (still) snap() else tween(200), label = "field line")
                    val lineColor by animateColorAsState(if (focused) scheme.primary else scheme.outline, if (still) snap() else tween(200), label = "field ink")
                    Spacer(
                        Modifier
                            .fillMaxWidth()
                            .height(lineHeight)
                            .background(lineColor),
                    )
                }
            },
        )
    }
}

/** Room between the parts of the card. */
private val GAP = 16.dp

@Composable
private fun Removable(label: String, removeLabel: String, onRemove: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        PaperButton(removeLabel, onClick = onRemove)
    }
}

@Composable
private fun DoneToggle(done: Boolean, onChange: (Boolean) -> Unit) {
    val ink = MaterialTheme.colorScheme.onSurface
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .toggleable(value = done, role = Role.Checkbox, onValueChange = onChange),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        PencilBox(done, ink)
        Text(stringResource(R.string.editor_task_done), style = MaterialTheme.typography.bodyLarge)
    }
}
