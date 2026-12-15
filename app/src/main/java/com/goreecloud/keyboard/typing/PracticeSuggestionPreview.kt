package com.goreecloud.keyboard.typing

/** A deliberate, read-only request in Keyboard's own practice screen.
 * Never connected to another application's editor or to the IME.
 */
internal class PracticeSuggestionPreview(
    private val engine: SuggestionEngine = SuggestionEngine(),
) {
    enum class Status { NOT_REQUESTED, INVALID_SAMPLE, NO_MATCHES, READY }

    class Result internal constructor(
        val status: Status,
        suggestions: List<Suggestion> = emptyList(),
    ) {
        val suggestions: List<Suggestion> = java.util.Collections.unmodifiableList(suggestions.toList())
        override fun toString() = "PracticeSuggestionPreview.Result(status=$status, count=${suggestions.size})"
    }

    fun request(sample: String, explicitlyRequested: Boolean = false): Result {
        if (!explicitlyRequested) return Result(Status.NOT_REQUESTED)
        if (sample.length !in 1..SuggestionEngine.MAX_TOKEN ||
            !sample.all { it in 'a'..'z' || it in 'A'..'Z' }) {
            return Result(Status.INVALID_SAMPLE)
        }
        val suggestions = engine.suggest(sample, allowed = true)
        return Result(if (suggestions.isEmpty()) Status.NO_MATCHES else Status.READY, suggestions)
    }
}
