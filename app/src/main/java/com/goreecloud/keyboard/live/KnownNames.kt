package com.goreecloud.keyboard.live

import com.goreecloud.keyboard.swipe.SwipeWord
import java.io.InputStream
import java.util.zip.GZIPInputStream

/**
 * Lists that are on from the start: hyphenated words, well-known names (teams, leagues, artists, films, shows, games and more)
 * and the GoreeCloud Dictionary. Each can be switched off. Built by scripts/build_known_names.py.
 */
internal class KnownNames(val entries: List<Entry>) {
    enum class Kind(val mark: Char) { HYPHENATED('h'), NAMES('n'), GOREECLOUD('g'), MISSPELLED('m') }
    class Entry(val kind: Kind, val weight: Int, val text: String)

    /** Single words go to the word list. */
    fun words(kinds: Set<Kind>): List<SwipeWord> = entries.filter { it.kind in kinds && ' ' !in it.text }.map { SwipeWord(it.text, it.weight) }
    /** Spellings that always mean one other word. They belong to fixing slips and have no switch of their own. */
    val misspelled: Map<String, String> get() = entries.filter { it.kind == Kind.MISSPELLED }.associate { it.text.substringBefore(' ') to it.text.substringAfter(' ') }
    /** What has several words is finished once it was begun. */
    fun phrases(kinds: Set<Kind>): List<Pair<String, Int>> = entries.filter { it.kind in kinds && ' ' in it.text }.map { it.text to it.weight }

    companion object {
        const val ASSET = "lexicon/known_names.tsv.gz"
        private const val MAX = 60_000
        private val TEXT = Regex("[\\p{L}\\p{N}][\\p{L}\\p{N} '&.!:-]{1,63}")

        /** Lines are `kind<TAB>weight<TAB>text`; lines starting with `#` describe the sources. A malformed list is refused as a whole. */
        fun read(input: InputStream): KnownNames {
            val entries = ArrayList<Entry>(20_000)
            GZIPInputStream(input).bufferedReader(Charsets.UTF_8).useLines { lines ->
                lines.forEach { line ->
                    if (line.startsWith("#")) return@forEach
                    val (mark, weight, text) = line.split('\t')
                    val kind = Kind.entries.single { mark == it.mark.toString() }
                    require(entries.size < MAX && weight.toInt() in 1..255 && TEXT.matches(text)) { "Invalid name" }
                    entries += Entry(kind, weight.toInt(), text)
                }
            }
            require(entries.isNotEmpty())
            return KnownNames(entries)
        }
    }
}
