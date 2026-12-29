package com.goreecloud.keyboard.live

import com.goreecloud.keyboard.swipe.SwipeCandidate
import java.util.Locale

/** Re-rank only existing geometrically admitted candidates, never invent a swiped word. */
internal object ContextualSwipe {
    private const val MAX_BONUS = 0.35
    fun rank(candidates: List<SwipeCandidate>, before: String?): List<SwipeCandidate> {
        if (before.isNullOrEmpty() || candidates.size < 2) return candidates
        val context = if (before.endsWith(' ')) before else "$before "
        val predicted = NextWordEngine.predict(context)
        if (predicted.isEmpty()) return candidates
        return candidates.sortedByDescending {
            val position = predicted.indexOf(it.word.lowercase(Locale.ROOT))
            it.score + if (position >= 0) MAX_BONUS / (position + 1) else 0.0
        }
    }
}
