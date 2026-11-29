package io.github.bakeron.tapedo.core.speech

/**
 * "End on silence", counted by Tapedo instead of the recognizer: the recognizer ends a phrase after
 * about a second of quiet, far too soon for someone thinking of the next item. The recording ends only
 * after [silenceMillis] without new words (counted from the start while nothing was said yet).
 */
class SilenceCountdown(private val silenceMillis: Long) {
    private var lastWords = emptyList<String>()
    private var lastWordsAt = 0L

    /**
     * The text on screen at [nowMillis] (since the recording started); other words mean speech. The final
     * form of a phrase (capitals, commas) arrives seconds after the last word and must not restart the countdown.
     */
    fun heard(text: String, nowMillis: Long) {
        val words = text.lowercase().split(NOT_A_WORD).filter { it.isNotEmpty() }
        if (words != lastWords) {
            lastWords = words
            lastWordsAt = nowMillis
        }
    }

    private companion object {
        val NOT_A_WORD = Regex("[^\\p{L}\\p{N}]+")
    }

    fun isOver(nowMillis: Long): Boolean = nowMillis - lastWordsAt >= silenceMillis
}
