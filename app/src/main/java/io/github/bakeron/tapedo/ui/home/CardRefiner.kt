package io.github.bakeron.tapedo.ui.home

import io.github.bakeron.tapedo.core.ai.LowFunds
import io.github.bakeron.tapedo.core.ai.Refined
import io.github.bakeron.tapedo.core.ai.asDictation
import io.github.bakeron.tapedo.core.model.Note
import io.github.bakeron.tapedo.core.model.NoteType
import io.github.bakeron.tapedo.core.model.tidy
import io.github.bakeron.tapedo.core.settings.AiMode
import io.github.bakeron.tapedo.core.settings.AppSettings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * "More exact" under a card of the stack that the AI did not write (author 21.11.2026: once free AI is on, older
 * cards are worth asking too). [mode] picks the AI as after a recording; [state] is the question and its answer.
 */
data class CardRefine(
    val mode: AiMode,
    val state: RecordingState.Refine? = null,
    /** Claude answered and less than 10% of the top-up is left. */
    val lowFunds: LowFunds? = null,
    /**
     * The box "May change the type and split" (author 26.11.2026): off - one card of the same type comes back;
     * on - the AI may make it another type or several cards. Off each time a card is opened.
     */
    val otherKinds: Boolean = false,
)

/**
 * "More exact" for the card open in the card view: whether there is an AI to ask, the question and its answer.
 * Taking the answer stays in [HomeViewModel] - it writes cards and may open the review window.
 */
internal class CardRefiner(
    private val scope: CoroutineScope,
    private val settings: () -> AppSettings,
    /** Id of the card in the card view now - an answer for a card closed meanwhile is dropped. */
    private val openId: () -> Long?,
    private val ask: suspend (text: String, s: AppSettings, type: NoteType?, cardType: NoteType?) -> Refined,
    private val mode: suspend (AppSettings) -> AiMode?,
) {
    /** Null = no button (no AI to ask). */
    private val _state = MutableStateFlow<CardRefine?>(null)
    val state: StateFlow<CardRefine?> = _state.asStateFlow()
    private var job: Job? = null

    /** The card [id] was opened: the button shows once it is known which AI would answer. */
    fun open(id: Long, lowFunds: LowFunds?) {
        close()
        // Also on cards the AI wrote (author 26.11.2026): one answer taken never blocks asking again.
        job = scope.launch {
            val mode = mode(settings()) ?: return@launch
            if (openId() == id) _state.value = CardRefine(mode, lowFunds = lowFunds)
        }
    }

    /**
     * The card's words (title, text, items, date, hour, place) to the AI. Nothing changes until the user takes
     * the answer - the AI may make it worse (author 21.11.2026).
     */
    fun refine(card: Note) {
        val asking = _state.value ?: return
        if (job?.isActive == true || asking.state is RecordingState.Refine.Offer) return
        _state.value = asking.copy(state = RecordingState.Refine.Working)
        val s = settings()
        job = scope.launch {
            // With the box ticked no fixed type: the AI may see a list in a note, or two things in one card - but it
            // hears what the card is now, so a neat event does not come back as a note. Unticked: one card, same type.
            val type = card.type
            val refined = ask(card.tidy().asDictation(), s, type.takeUnless { asking.otherKinds }, type)
            if (openId() != card.id) return@launch
            _state.update { it?.copy(state = refined.asRefine(s), lowFunds = refined.lowFunds ?: it.lowFunds) }
        }
    }

    /** The box next to "More exact": may the AI change the card's type and split it. */
    fun setOtherKinds(on: Boolean) {
        _state.update { it?.copy(otherKinds = on) }
    }

    /** The offer goes (kept the card, or took the answer); a running question is dropped. The button stays. */
    fun dropOffer() {
        job?.cancel()
        _state.update { it?.copy(state = null) }
    }

    /** The card view closed - no button. */
    fun close() {
        job?.cancel()
        _state.value = null
    }
}
