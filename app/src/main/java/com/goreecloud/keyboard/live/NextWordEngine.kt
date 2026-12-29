package com.goreecloud.keyboard.live

import java.util.Locale

/**
 * Small original English phrase baseline, not a trained language model.
 * No learning, user vocabulary, history, file access or network. Unknown context abstains.
 * The preview is deliberately headless until toolbar and prediction behavior are approved.
 */
internal object NextWordEngine {
    const val CONTEXT_LIMIT = 48
    private const val LIMIT = 3
    private val token = Regex("[A-Za-z]+(?:'[A-Za-z]+)*")
    private val sentenceBoundary = Regex("[.!?](?=\\s)|\\n")
    private val unsafe = Regex("[^A-Za-z' .!?\\n]")
    // Original, manually selected everyday continuations. Order is a heuristic, not a measured frequency.
    private val phrases = mapOf(
        "good morning" to listOf("everyone", "today"),
        "good" to listOf("morning", "night", "luck"),
        "thank" to listOf("you"),
        "thank you" to listOf("for", "so", "again"),
        "thanks" to listOf("for", "again"),
        "how are" to listOf("you", "things"),
        "how" to listOf("are", "do", "much"),
        "see you" to listOf("soon", "tomorrow", "later"),
        "see" to listOf("you", "the", "if"),
        "let me" to listOf("know", "check", "see"),
        "let" to listOf("me", "us"),
        "i am" to listOf("going", "ready", "sorry"),
        "i will" to listOf("be", "check", "send"),
        "i can" to listOf("help", "check", "see"),
        "i have" to listOf("a", "to", "the"),
        "i" to listOf("am", "will", "can"),
        "are you" to listOf("ready", "coming", "okay"),
        "do you" to listOf("want", "have", "know"),
        "would you" to listOf("like", "please"),
        "could you" to listOf("please", "send", "check"),
        "please" to listOf("let", "send", "check"),
        "on my" to listOf("way", "phone", "computer"),
        "on the" to listOf("way", "phone", "table"),
        "at the" to listOf("moment", "store", "end"),
        "in the" to listOf("morning", "afternoon", "evening"),
        "have a" to listOf("good", "great", "nice"),
        "have" to listOf("a", "to", "the"),
        "looking forward" to listOf("to"),
        "need to" to listOf("go", "check", "finish"),
        "want to" to listOf("go", "see", "know"),
        "talk to" to listOf("you", "me"),
        "talk" to listOf("to", "about", "later"),
        "happy" to listOf("birthday", "to", "holidays"),
        "take" to listOf("care", "a", "the"),
        "this is" to listOf("the", "a", "great"),
        "it is" to listOf("a", "the", "not"),
        "we can" to listOf("go", "try", "start"),
        "we will" to listOf("be", "see", "have"),
        "we" to listOf("can", "will", "are"),
        "tomorrow" to listOf("morning", "afternoon", "evening")
    )

    fun predict(before: String): List<String> {
        if (before.isEmpty() || before.length > CONTEXT_LIMIT || before.last() != ' ') return emptyList()
        // Do not admit URL/address, code, digit or unsupported-script tails as English context.
        if (unsafe.containsMatchIn(before)) return emptyList()
        val sentence = before.split(sentenceBoundary).last().trim()
        if (sentence.isEmpty()) return emptyList()
        val words = sentence.split(Regex(" +"))
        if (words.any { !token.matches(it) }) return emptyList()
        val last = words.last().lowercase(Locale.ROOT)
        val prior = words.getOrNull(words.lastIndex - 1)?.lowercase(Locale.ROOT)
        val result = prior?.let { phrases["$it $last"] } ?: phrases[last]
        return result.orEmpty().take(LIMIT)
    }
}
