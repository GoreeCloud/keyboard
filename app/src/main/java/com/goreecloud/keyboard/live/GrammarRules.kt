package com.goreecloud.keyboard.live

import java.util.Locale

/** A suggestion for the last few words, never an automatic rewrite. [original] is the exact text before the cursor that it replaces. */
internal data class GrammarEdit(val original: String, val replacement: String)

/**
 * Common slips between two or three words that a word list cannot see: each word is right, but not together.
 * Only patterns that are almost always wrong are here. Everything works on the text before the cursor, after a space.
 */
internal object GrammarRules {
    private class Rule(val pattern: Regex, val fix: (MatchResult) -> String?)

    /** The start of a sentence, or a word that often begins a new part of one. Keeps "let it go" and "did he have" as they are. */
    private const val START = "(?:^|[.!?,;:\\n]\\s*|\\b(?:and|but|because|so|if|when|that|then|where|while)\\s+)"
    private val perfect = mapOf("went" to "gone", "did" to "done", "saw" to "seen", "came" to "come", "ate" to "eaten", "took" to "taken",
        "gave" to "given", "wrote" to "written", "broke" to "broken", "drove" to "driven", "knew" to "known", "forgot" to "forgotten",
        "began" to "begun", "drank" to "drunk", "spoke" to "spoken", "fell" to "fallen", "chose" to "chosen")
    private val base = mapOf("went" to "go", "did" to "do", "saw" to "see", "came" to "come", "ate" to "eat", "took" to "take", "gave" to "give",
        "got" to "get", "had" to "have", "made" to "make", "knew" to "know", "told" to "tell", "said" to "say", "found" to "find", "left" to "leave",
        "thought" to "think", "bought" to "buy", "brought" to "bring", "heard" to "hear", "wanted" to "want", "liked" to "like", "needed" to "need",
        "worked" to "work", "called" to "call", "slept" to "sleep", "wrote" to "write", "sent" to "send", "felt" to "feel", "kept" to "keep", "knows" to "know")
    private val third = mapOf("have" to "has", "don't" to "doesn't", "do" to "does", "want" to "wants", "need" to "needs",
        "like" to "likes", "know" to "knows", "go" to "goes", "are" to "is", "say" to "says", "think" to "thinks")
    private val plural = mapOf("has" to "have", "was" to "were", "is" to "are", "doesn't" to "don't", "does" to "do", "goes" to "go", "wants" to "want", "needs" to "need")
    /** Words that begin with a vowel letter but not with a vowel sound, and the other way round. */
    private val consonantSound = Regex("(?:uni(?!n|m)|use|usu|ut[eio]|eu|ewe|one\\b|once\\b|ubi|ur[aei]n|uk).*")
    private val vowelSound = Regex("(?:hour|honest|honor|honour|heir).*")
    private const val REPEATED = "the|a|an|to|of|and|in|is|for|my|we|it|at|on|with|are|was|be|this|your|i"

    private val rules = listOf(
        rule("$START(he|she|it) (${third.keys.joinToString("|")})") { (who, verb) -> "$who ${third.getValue(verb.low())}" },
        rule("$START(we|you|they) (${plural.keys.joinToString("|")})") { (who, verb) -> "$who ${plural.getValue(verb.low())}" },
        // Not after "and": "you and I are" is right.
        rule("(?:^|[.!?,;:\\n]\\s*|\\b(?:but|because|so|if|when|that)\\s+)(i) (is|are|has|does|doesn't|goes|wants|needs)") { (_, verb) ->
            "I " + when (verb.low()) { "is", "are" -> "am"; else -> plural.getValue(verb.low()) } },
        // "could of been", but not "could of course".
        rule("\\b(could|should|would|must|might) of (been|done|had|gone|said|seen|got|gotten|made|told|known|taken|come|left|sent|given|called|asked|used|just|never|at least)") {
            (modal, next) -> "$modal have $next" },
        rule("\\b(have|has|had|i've|we've|they've|you've|haven't|hasn't) (${perfect.keys.joinToString("|")})") { (help, verb) -> "$help ${perfect.getValue(verb.low())}" },
        rule("\\b(didn't|did not|doesn't|don't|couldn't|can't|won't) (${base.keys.joinToString("|")})") { (help, verb) ->
            // "don't left" is never meant; "can't left" neither. "don't had" is too rare to guess.
            if (verb.low() == "had" && help.low() == "don't") null else "$help ${base.getValue(verb.low())}" },
        rule("\\b(your) (welcome|kidding|gonna|not|very|coming|doing)") { (your, next) -> your.take(3) + "'re $next" },
        rule("\\b(their) (is|are|was|were|isn't|aren't|wasn't|weren't)") { (their, verb) -> (if (their[0] == 'T') "There" else "there") + " $verb" },
        rule("$START(its) (a|an|the|not|been|so|very|going|too|my|your|ok|okay|just|really|time)") { (its, next) -> its.take(2) + "'s $next" },
        rule("\\b(more|less|better|worse|bigger|smaller|faster|slower|older|younger|rather|other|longer|shorter|higher|lower|cheaper|easier|harder) then (me|you|him|her|us|them|that|this|ever|before|i|a|the|what|usual)") {
            (more, next) -> "$more than $next" },
        rule("\\b(to) (much|many)") { (_, next) -> "too $next" },
        rule("\\b(is|are|was|it's|that's|i'm|you're|way) to (late|early|expensive|hard|hot|cold|small|big|far|tired|busy|slow|loud|easy|long|short)") { (verb, next) -> "$verb too $next" },
        rule("\\b(alot)") { "a lot" },
        rule("\\b(a) ([aeiou][a-z']{2,}|hour|honest|honor|heir)") { (a, next) ->
            if (consonantSound.matches(next.low()) || next == next.uppercase(Locale.ROOT)) null else (if (a == "A") "An" else "an") + " $next" },
        rule("\\b(an) ([b-df-hj-np-tv-z][a-z']+|one|once|user|unique|university|union|uniform|used|useful|european)") { (an, next) ->
            if (vowelSound.matches(next.low()) || next == next.uppercase(Locale.ROOT)) null else (if (an[0] == 'A') "A" else "a") + " $next" },
        rule("\\b($REPEATED) \\1") { (word) -> word },
    )

    private fun rule(pattern: String, fix: (List<String>) -> String?) =
        // Group 1 and later are what gets replaced. Words before it only have to be there.
        Rule(Regex("(?i)$pattern +$")) { match -> fix(match.groupValues.drop(1)) }

    private fun String.low() = lowercase(Locale.ROOT)

    fun suggest(before: String): GrammarEdit? {
        // A window that begins in the middle of a sentence is no proof of a start, and it can cut a word.
        if (before.isEmpty() || before.length > NextWordEngine.CONTEXT_LIMIT || before.last() != ' ') return null
        val text = before.replace('’', '\'')
        val spaces = text.takeLastWhile { it == ' ' }
        for (rule in rules) {
            val match = rule.pattern.find(text) ?: continue
            val first = match.groups[1] ?: continue
            if (before.length == NextWordEngine.CONTEXT_LIMIT && first.range.first == 0) continue
            // Not inside an address or a code: what comes right before must be a space, a mark or nothing.
            if (first.range.first > 0 && text[first.range.first - 1].let { it.isLetterOrDigit() || it in "@/_-'" }) continue
            val fixed = rule.fix(match) ?: continue
            val original = before.substring(first.range.first)
            if (original.any { it.isLetter() && it.isUpperCase() } && original.trim().length > 2 && original.none { it.isLowerCase() }) continue
            val cased = if (original[0].isUpperCase()) fixed.replaceFirstChar { it.uppercaseChar() } else fixed
            if (cased + spaces != original) return GrammarEdit(original, cased + spaces)
        }
        return null
    }
}
