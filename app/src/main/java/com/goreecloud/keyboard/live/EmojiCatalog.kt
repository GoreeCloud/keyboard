package com.goreecloud.keyboard.live

import java.io.InputStream

internal data class Emoji(val text: String, val terms: String)
internal data class EmojiGroup(val name: String, val emoji: List<Emoji>)

/** The bundled Unicode list. [supported] leaves out emoji that this phone's font cannot draw. */
internal class EmojiCatalog(val groups: List<EmojiGroup>) {
    init { require(groups.isNotEmpty() && groups.sumOf { it.emoji.size } in 1..MAX_EMOJI) { "Invalid emoji list" } }

    fun search(query: String, limit: Int = 48): List<String> {
        val words = query.lowercase().split(' ').filter { it.isNotEmpty() }
        if (words.isEmpty()) return emptyList()
        // Whole words first ("cat" before "category"), otherwise in Unicode's order.
        return groups.flatMap { it.emoji }.mapNotNull { emoji ->
            val terms = emoji.terms.split(' ')
            if (words.all { word -> terms.any { it.startsWith(word) } })
                emoji.text to words.count { it !in terms } else null
        }.sortedBy { it.second }.take(limit).map { it.first }
    }

    companion object {
        const val ASSET = "emoji/en.tsv"
        private const val MAX_EMOJI = 4000
        private const val MAX_LINES = 5000

        fun read(input: InputStream, supported: (String) -> Boolean): EmojiCatalog {
            val groups = ArrayList<EmojiGroup>()
            var name = ""
            var current = ArrayList<Emoji>()
            fun close() { if (current.isNotEmpty()) groups += EmojiGroup(name, current); current = ArrayList() }
            var count = 0
            input.bufferedReader(Charsets.UTF_8).useLines { lines ->
                for (line in lines) {
                    require(++count <= MAX_LINES) { "Emoji list too long" }
                    when {
                        line.isEmpty() || line.startsWith("#") -> Unit
                        line.startsWith("@") -> { close(); name = line.drop(1) }
                        else -> {
                            val tab = line.indexOf('\t')
                            require(tab in 1..40) { "Invalid emoji line" }
                            val text = line.substring(0, tab)
                            if (supported(text)) current += Emoji(text, line.substring(tab + 1))
                        }
                    }
                }
            }
            close()
            return EmojiCatalog(groups)
        }
    }
}

/** The last emoji used, newest first. */
internal object RecentEmoji {
    const val MAX = 16
    val STARTERS = listOf("❤️", "😂", "👍", "🎉", "🍕", "🥰", "🙏", "😊")
    fun add(recent: List<String>, emoji: String): List<String> = (listOf(emoji) + recent.filter { it != emoji }).take(MAX)
    fun encode(recent: List<String>): String = recent.joinToString("\n")
    fun decode(saved: String?): List<String> = saved.orEmpty().split('\n')
        .filter { it.isNotBlank() && it.length <= 40 }.distinct().take(MAX).ifEmpty { STARTERS }
}
