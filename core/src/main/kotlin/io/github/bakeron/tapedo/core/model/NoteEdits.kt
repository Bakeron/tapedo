package io.github.bakeron.tapedo.core.model

// Edits of a note shared by the home screen and the card view - plain Kotlin, tested without a phone.

/** How a ticked list item is written in the text of a card that has no items - "√" is in the app's fonts, "✓" is not. */
private const val TICKED = "√ "

/** Cards saved before 29.11.2026 wrote ticked items with "✓" - they still turn back into ticked items. */
private val TICKED_ANY = listOf(TICKED, "✓ ")

/**
 * Switching the type keeps what was said. To a list: the text becomes list items, one per line or comma.
 * From a list to a kind without items: every item becomes a line of the text (a ticked one starts with "√"),
 * so nothing hides from view while search and "Share" still find it (author 15.11.2026).
 */
fun Note.changeType(type: NoteType): Note {
    if (type == this.type) return this
    if (!type.hasItems && items.isNotEmpty()) {
        val lines = items.map { if (it.checked) "$TICKED${it.text}" else it.text }
        return copy(type = type, body = (listOf(body.trimEnd()).filter { it.isNotEmpty() } + lines).joinToString("\n"), items = emptyList())
    }
    if (type.hasItems && items.isEmpty() && body.isNotBlank()) {
        val parts = body.split('\n', ',', ';').map { it.trim() }.filter { it.isNotEmpty() }
        if (parts.size > 1) {
            val group = if (type == NoteType.SHOPPING) ShoppingGroup.OTHER else null
            return copy(
                type = type,
                items = parts.map { part ->
                    val tick = TICKED_ANY.firstOrNull { part.startsWith(it) }
                    ChecklistItem(if (tick != null) part.removePrefix(tick).trim() else part, checked = tick != null, group = group)
                },
                body = "",
            )
        }
    }
    return copy(type = type)
}

/**
 * Pauses make no new items (Settings, 0 s): what one recording gave is one item - the rules or the AI may
 * still have cut it at "and" or a comma. Its shop section stays when all parts agree.
 */
fun List<ChecklistItem>.asOneItem(fallbackGroup: ShoppingGroup?): List<ChecklistItem> {
    if (size < 2) return this
    val group = map { it.group }.distinct().singleOrNull() ?: fallbackGroup
    return listOf(ChecklistItem(joinToString(", ") { it.text.trim() }, group = group))
}

/** Before saving an edited card: no empty list items, a title even when the user cleared it. */
fun Note.tidy(): Note {
    val cleanItems = items.map { it.copy(text = it.text.trim()) }.filter { it.text.isNotEmpty() }
    val cleanTitle = title.trim().ifEmpty { firstWords(body.ifBlank { cleanItems.firstOrNull()?.text.orEmpty() }) }
    return copy(title = cleanTitle, body = body.trim(), items = cleanItems, place = place?.trim()?.ifEmpty { null })
}

/** Up to ~6 words of the text, for a card that has no title. */
fun firstWords(text: String): String {
    val words = text.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
    return words.take(6).joinToString(" ") + if (words.size > 6) "…" else ""
}
