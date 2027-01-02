package com.goreecloud.keyboard.live

import java.util.Locale

/** Names and terms of more than one word, such as teams, artists, films and products. It finishes what was begun. Read-only. */
internal class PhraseBook(phrases: Collection<Pair<String, Int>>) {
    private class Phrase(val lower: String, val text: String, val weight: Int)
    private val all = phrases.filter { ' ' in it.first }.map { Phrase(it.first.lowercase(Locale.ROOT), it.first, it.second) }.sortedBy { it.lower }
    val size get() = all.size

    /** What is left of the phrase, how well known it is (1 to 255), and how many words of it stand there. 0 means that all of those are everyday words. */
    class Rest(val text: String, val weight: Int, val begun: Int)

    /**
     * The phrases that begin with the last words of [before]. One word alone is enough only when [rare] says that it is not an everyday word:
     * "Taylor" leads to "Swift", but "the" does not lead to "Beatles".
     */
    fun after(before: String, rare: (word: String, first: Boolean) -> Boolean): List<Rest> {
        if (all.isEmpty() || before.isEmpty() || before.last() != ' ') return emptyList()
        val words = before.substring(maxOf(before.lastIndexOf('\n'), before.lastIndexOfAny(charArrayOf('.', ',', '!', '?', ':', ';'))) + 1).trim().split(Regex(" +"))
        val found = ArrayList<Rest>()
        for (many in minOf(4, words.size) downTo 1) {
            val written = words.takeLast(many).joinToString(" ")
            if (written.isEmpty() || many == 1 && !rare(written, words.size == 1)) continue
            val begun = written.lowercase(Locale.ROOT)
            // "I want to" begins a song, but hardly ever means it. "Grand Theft" means the game.
            val named = many == 1 || (words.size - many until words.size).any { rare(words[it], it == 0) }
            var low = 0
            var high = all.size
            val start = "$begun "
            while (low < high) { val middle = (low + high) ushr 1; if (all[middle].lower < start) low = middle + 1 else high = middle }
            var index = low
            while (index < all.size && index < low + 400 && all[index].lower.startsWith(start)) { found += Rest(all[index].text.substring(start.length), all[index].weight, if (named) many else 0); index++ }
            if (found.isNotEmpty()) break
        }
        return found.sortedByDescending { it.weight }.take(12)
    }
}
