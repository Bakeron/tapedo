package io.github.bakeron.tapedo.ui.cards

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import io.github.bakeron.tapedo.R
import io.github.bakeron.tapedo.core.model.ChecklistItem
import io.github.bakeron.tapedo.core.model.Note
import io.github.bakeron.tapedo.core.model.NoteType
import io.github.bakeron.tapedo.core.model.ShoppingGroup
import io.github.bakeron.tapedo.ui.components.PairOrStack
import io.github.bakeron.tapedo.ui.components.PaperButton
import io.github.bakeron.tapedo.ui.theme.TapedoTheme
import kotlinx.coroutines.delay

// The list items of an open card: typing, ticking, adding and removing lines, shop sections.

/**
 * The list items as ruled lines: tick box, text and x sit on one line, with the rule under the whole row -
 * not under the text field alone, which centred the rule on the tick box and left the text floating above it.
 * A shopping list keeps its shop sections ("NABIAŁ"), printed like on a till receipt.
 */
@Composable
internal fun ItemsEditor(
    note: Note,
    voiceKey: (@Composable () -> Unit)?,
    undo: ItemUndo?,
    onChange: (List<ChecklistItem>) -> Unit,
) {
    val items = note.items
    val shopping = note.type == NoteType.SHOPPING
    val scheme = MaterialTheme.colorScheme
    val locale = appLocale()
    val still = TapedoTheme.reduceMotion
    val latestItems by rememberUpdatedState(items)
    val latestOnChange by rememberUpdatedState(onChange)
    // "Add item" puts the cursor on the new line, so typing can start at once.
    var focusIndex by remember { mutableStateOf<Int?>(null) }
    val newItem = remember { FocusRequester() }
    LaunchedEffect(focusIndex, items.size) {
        if (focusIndex != null && focusIndex in items.indices) {
            newItem.requestFocus()
            focusIndex = null
        }
    }
    // Items have no ids, so the editor keeps its own key per line: a line that comes or goes folds in or out
    // instead of the lines below it jumping (author 21.11.2026). The change itself reaches the card a frame
    // later, through the view model - the keys follow it then.
    val rows = remember { ItemRows() }
    rows.follow(items.size)
    var leaving by remember { mutableStateOf<Long?>(null) }
    LaunchedEffect(leaving) {
        val key = leaving ?: return@LaunchedEffect
        if (!still) delay(ITEM_FOLD_MS.toLong())
        val at = rows.indexOf(key)
        if (at >= 0 && at in latestItems.indices) {
            val item = latestItems[at]
            rows.drop(key)
            latestOnChange(latestItems.filterIndexed { j, _ -> j != at })
            // An empty line loses nothing - no "Undo" for it, but a line offered before it moves up with the rest.
            if (undo != null) undo.removed = afterRemoval(undo.removed, at, item, key)
        }
        leaving = null
    }
    // "Undo" under the card view: the line comes back at its old place and folds in there (author 29.11.2026).
    val undoAsked = undo?.undoAsked ?: 0
    LaunchedEffect(undoAsked) {
        val back = undo?.removed ?: return@LaunchedEffect
        if (undoAsked == 0) return@LaunchedEffect
        undo.removed = null
        val at = back.index.coerceIn(0, latestItems.size)
        rows.expectInsert(at)
        latestOnChange(latestItems.toMutableList().apply { add(at, back.item) })
    }
    Column {
        for ((group, inGroup) in groupedItems(note)) {
            if (group != null) {
                // A shop section folds away with its last item and folds in with its first.
                key("group", group) {
                    ItemFold(
                        visible = inGroup.any { !rows.gone(rows.keyAt(it.index), leaving) },
                        isNew = rows.isNewGroup(),
                    ) {
                        Column {
                            Spacer(Modifier.height(14.dp))
                            Text(
                                groupName(group).uppercase(locale),
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.Bold,
                                color = scheme.onSurfaceVariant,
                                modifier = Modifier.padding(top = 2.dp).semantics { heading() },
                            )
                        }
                    }
                }
            }
            for ((i, item) in inGroup) key(rows.keyAt(i)) {
                val rowKey = rows.keyAt(i)
                val itemLabel = stringResource(R.string.editor_item_label, i + 1)
                val rule = scheme.outlineVariant
                ItemFold(visible = !rows.gone(rowKey, leaving), isNew = rows.isNew(rowKey)) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = 44.dp)
                        .drawBehind {
                            val y = size.height - 0.5.dp.toPx()
                            drawLine(rule, Offset(0f, y), Offset(size.width, y), strokeWidth = 1.dp.toPx())
                        },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val state = stringResource(if (item.checked) R.string.card_item_checked else R.string.card_item_unchecked)
                    Box(
                        Modifier
                            .size(44.dp)
                            .toggleable(
                                value = item.checked,
                                role = Role.Checkbox,
                                onValueChange = { checked -> onChange(items.mapIndexed { j, it -> if (j == i) it.copy(checked = checked) else it }) },
                            )
                            .semantics {
                                contentDescription = itemLabel
                                stateDescription = state
                            },
                        contentAlignment = Alignment.Center,
                    ) { PencilBox(item.checked, scheme.onSurface) }
                    // A ticked item is struck through with the pencil line, drawn on and wiped off (author 21.11.2026).
                    var itemLayout by remember { mutableStateOf<TextLayoutResult?>(null) }
                    // A long item wraps onto more lines instead of scrolling sideways out of view (author
                    // 21.11.2026); a line break would split one item into a strange two-line one, so it is a space.
                    BasicTextField(
                        value = item.text,
                        onTextLayout = { itemLayout = it },
                        onValueChange = { text ->
                            val oneItem = text.replace('\n', ' ')
                            onChange(items.mapIndexed { j, it -> if (j == i) it.copy(text = oneItem) else it })
                        },
                        textStyle = MaterialTheme.typography.bodyLarge.copy(color = scheme.onSurface),
                        cursorBrush = SolidColor(scheme.primary),
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                        modifier = Modifier
                            .weight(1f)
                            .padding(vertical = 10.dp)
                            .then(if (i == items.lastIndex) Modifier.focusRequester(newItem) else Modifier)
                            .handStrike(item.checked, { itemLayout }, scheme.onSurface)
                            .semantics { contentDescription = itemLabel },
                    )
                    val removeLabel = stringResource(R.string.editor_remove_item, i + 1)
                    IconButton(
                        onClick = { if (leaving == null) leaving = rowKey },
                        modifier = Modifier.size(44.dp).semantics { contentDescription = removeLabel },
                    ) {
                        Text(
                            "×",
                            style = MaterialTheme.typography.titleLarge,
                            color = scheme.onSurfaceVariant,
                            modifier = Modifier.clearAndSetSemantics { },
                        )
                    }
                }
                }
            }
        }
        // Room above the keys, so they do not sit on the last item's ruled line (author 21.11.2026).
        PairOrStack(Modifier.fillMaxWidth().padding(top = 20.dp), stackGap = 8.dp) {
            PaperButton(
                stringResource(R.string.editor_add_item),
                onClick = {
                    onChange(items + ChecklistItem("", group = if (shopping) ShoppingGroup.OTHER else null))
                    focusIndex = items.size
                },
            )
            voiceKey?.invoke()
        }
    }
}

private const val ITEM_FOLD_MS = 200

/**
 * The editor's own key for each list line, kept in step with the card's items. A line added after the editor
 * opened is "new" (it folds in); a removed line keeps its key until the shorter list arrives, so the line
 * below does not take its place for a frame. Plain fields: read and changed only during composition.
 */
internal class ItemRows {
    private val keys = mutableListOf<Long>()
    private val fresh = mutableSetOf<Long>()
    private var next = 0L
    private var frames = 0
    private var dropping: Long? = null
    private var inserting: Int? = null

    fun follow(size: Int) {
        frames++
        dropping?.let { key ->
            if (size == keys.size - 1) {
                keys.remove(key)
                dropping = null
            }
        }
        // A line put back in the middle gets a new key there - not at the end, which would fold in the last line
        // and swap the text of every line below.
        inserting?.let { at ->
            if (size == keys.size + 1) {
                val key = next++
                keys.add(at.coerceAtMost(keys.size), key)
                fresh += key
                inserting = null
            }
        }
        while (keys.size < size) {
            val key = next++
            keys += key
            if (frames > 1) fresh += key
        }
        while (keys.size > size) keys.removeAt(keys.lastIndex)
    }

    fun keyAt(index: Int): Long = keys[index]
    fun indexOf(key: Long): Int = keys.indexOf(key)
    fun isNew(key: Long): Boolean = key in fresh
    fun isNewGroup(): Boolean = frames > 1

    /** The line is gone from the card; its key goes when the card's shorter list comes back. */
    fun drop(key: Long) {
        dropping = key
    }

    /** A line is about to come back at [index]; its key goes there when the card's longer list comes. */
    fun expectInsert(index: Int) {
        inserting = index
    }

    fun gone(key: Long, leaving: Long?): Boolean = key == leaving || key == dropping
}

/** A list line removed in the card view, with its place and its editor key (a new key = a new strip). */
data class RemovedItem(val index: Int, val item: ChecklistItem, val key: Long)

/**
 * "Undo" for the list line removed last (author 29.11.2026, after a line was lost to a slip of the finger). The
 * card view shows the strip; the editor fills [removed] and puts the line back on [undo], so it can fold the line
 * in at its own place.
 */
@Stable
class ItemUndo {
    var removed by mutableStateOf<RemovedItem?>(null)
    var undoAsked by mutableIntStateOf(0)
        private set

    fun undo() {
        undoAsked++
    }

    fun dismiss() {
        removed = null
    }
}

/** What "Undo" offers after the line at [at] went: that line, or - for an empty one - the line offered before. */
internal fun afterRemoval(offered: RemovedItem?, at: Int, item: ChecklistItem, key: Long): RemovedItem? = when {
    item.text.isNotBlank() -> RemovedItem(at, item, key)
    offered != null && at < offered.index -> offered.copy(index = offered.index - 1)
    else -> offered
}

/** A list line or shop section that unfolds when it comes and folds away when it goes. */
@Composable
private fun ItemFold(visible: Boolean, isNew: Boolean, content: @Composable () -> Unit) {
    val still = TapedoTheme.reduceMotion
    // Target set at once, so a new line is laid out in its first frame (the cursor can go to it right away).
    val state = remember { MutableTransitionState(!isNew || still).apply { targetState = visible } }
    SideEffect { state.targetState = visible }
    AnimatedVisibility(
        visibleState = state,
        enter = if (still) EnterTransition.None
        else expandVertically(tween(ITEM_FOLD_MS), expandFrom = Alignment.Top) + fadeIn(tween(ITEM_FOLD_MS)),
        exit = if (still) ExitTransition.None
        else shrinkVertically(tween(ITEM_FOLD_MS), shrinkTowards = Alignment.Top) + fadeOut(tween(ITEM_FOLD_MS)),
    ) { content() }
}
