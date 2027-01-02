package com.goreecloud.keyboard.swipe

import java.io.BufferedReader
import java.io.InputStream
import java.io.InputStreamReader
import java.text.Normalizer
import java.util.Locale

/** A word as it is written, the letters a finger passes for it, and how common it is (1 to 255). */
internal data class SwipeWord(val word: String, val frequency: Int) {
    /** Most words are their own keys. Sharing the text halves what the list takes in memory. */
    val keys: String = if (word.all { it in 'a'..'z' }) word else plainLetters(word).filter { it in 'a'..'z' }
}

/** Small letters without accents: "Mañana" becomes "manana". The apostrophe stays. */
internal fun plainLetters(word: String): String {
    val small = word.lowercase(Locale.ROOT)
    if (small.all { it.code < 128 }) return small
    return Normalizer.normalize(small.replace("œ", "oe").replace("æ", "ae").replace("ß", "ss").replace("ø", "o"), Normalizer.Form.NFD).filter { it.code < 128 }
}

/** Bounded, read-only word list. A malformed list is refused as a whole. */
internal class SwipeLexicon(val words: List<SwipeWord>) {
    val maxFrequency: Int = words.maxOfOrNull { it.frequency } ?: 1

    init {
        require(words.size in 1..MAX_WORDS) { "Word count out of bounds" }
        require(words.all { VALID.matches(it.word) && it.word.length <= MAX_WORD && it.frequency in 1..255 }) {
            "Invalid word list"
        }
    }

    companion object {
        const val MAX_WORDS = 200_000
        const val MAX_WORD = 32
        const val MAX_BYTES = 4 * 1024 * 1024
        const val ASSET = "lexicon/en_US.tsv"
        private val VALID = Regex("\\p{L}+(?:['-]\\p{L}+)*'?")

        /** Lines are `word<TAB>frequency`; lines starting with `#` describe the source. */
        fun read(input: InputStream): SwipeLexicon {
            val words = ArrayList<SwipeWord>(120_000)
            var size = 0
            BufferedReader(InputStreamReader(input, Charsets.UTF_8)).use { reader ->
                while (true) {
                    val line = reader.readLine() ?: break
                    size += line.length + 1
                    require(size <= MAX_BYTES && words.size <= MAX_WORDS) { "Word list too large" }
                    if (line.isEmpty() || line.startsWith("#")) continue
                    val tab = line.indexOf('\t')
                    require(tab > 0) { "Invalid word list line" }
                    words += SwipeWord(line.substring(0, tab), line.substring(tab + 1).toInt())
                }
            }
            return SwipeLexicon(words)
        }
    }
}
