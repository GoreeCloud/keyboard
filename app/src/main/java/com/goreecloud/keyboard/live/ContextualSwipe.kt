package com.goreecloud.keyboard.live

import com.goreecloud.keyboard.swipe.SwipeCandidate
import java.util.Locale

/** Orders the words that fit a finger's path by how well they fit the sentence, too. It never invents a word. */
internal object ContextualSwipe {
    /** Chosen by measuring simulated swipes inside sentences that were kept apart. See docs/SWIPE_TYPING.md. */
    const val WEIGHT = 1.6

    fun rank(candidates: List<SwipeCandidate>, before: String?, nextWords: NextWordList?, weight: Double = WEIGHT): List<SwipeCandidate> {
        if (before.isNullOrEmpty() || candidates.size < 2) return candidates
        val fits = NextWordEngine.fits(nextWords, if (before.endsWith(' ')) before else "$before ".takeLast(NextWordEngine.CONTEXT_LIMIT))
        if (fits.isEmpty()) return candidates
        return candidates.sortedByDescending { it.score + weight * (fits[it.word.lowercase(Locale.ROOT)] ?: 0.0) }
    }
}
