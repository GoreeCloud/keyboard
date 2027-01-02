package com.goreecloud.keyboard.live

/** A bounded explicit suggestion, not an automatic grammar rewrite. */
internal data class GrammarEdit(val original: String, val replacement: String)

internal object GrammarRules {
    // Deliberately conservative: only sentence-initial, fixed two-word patterns.
    // Avoid mid-sentence quotations, names, code, dialect normalization and automatic edits.
    private val replacements = mapOf(
        "i is" to "I am", "i are" to "I am", "you is" to "you are",
        "we is" to "we are", "they is" to "they are",
        "he are" to "he is", "she are" to "she is", "it are" to "it is"
    )
    private val pattern = Regex("^(I|i|You|you|We|we|They|they|He|he|She|she|It|it) (is|are) +$")
    fun suggest(before: String): GrammarEdit? {
        // Full short context only. A truncated window is not proof of sentence start.
        if (before.length !in 1 until NextWordEngine.CONTEXT_LIMIT) return null
        val match = pattern.matchEntire(before) ?: return null
        val phrase = match.groupValues[1] + " " + match.groupValues[2]
        val replacement = replacements[phrase.lowercase(java.util.Locale.ROOT)] ?: return null
        val cased = if (phrase.first().isUpperCase()) replacement.replaceFirstChar { it.uppercaseChar() } else replacement
        return GrammarEdit(before, cased + before.takeLastWhile { it == ' ' })
    }
}
