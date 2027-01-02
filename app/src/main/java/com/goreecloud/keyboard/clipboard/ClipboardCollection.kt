package com.goreecloud.keyboard.clipboard

import java.util.UUID
import java.util.Locale

internal enum class ClipColor {
    NONE, RED, AMBER, GREEN, BLUE, PURPLE;

    companion object {
        private val LINK = Regex("(?i)(?:https?://|www\\.)\\S+|[a-z0-9][a-z0-9-]*(?:\\.[a-z0-9-]+)*\\.(?:com|org|net|gov|edu|io|dev|app|us|me|tv|co)(?:/\\S*)?")
        private val MAIL = Regex("[^\\s@]{1,64}@[^\\s@]+\\.[^\\s@]+")
        private val PHONE = Regex("\\+?[0-9(][0-9 ().-]{6,18}[0-9]")
        private val NUMBER = Regex("[-+]?[$€£]?[0-9][0-9 .,:/%-]*")

        /**
         * The color that a copied text starts with, by what it is: blue for a link, green for a phone number or e-mail
         * address, amber for other numbers and purple for words. Red is never given by itself. The person can change it.
         */
        fun of(text: String): ClipColor {
            val short = text.trim()
            if (short.length > 2_000) return PURPLE
            val digits = short.count { it in '0'..'9' }
            return when {
                LINK.matches(short) -> BLUE
                MAIL.matches(short) || digits in 7..15 && ',' !in short && '/' !in short && PHONE.matches(short) -> GREEN
                NUMBER.matches(short) -> AMBER
                else -> PURPLE
            }
        }
    }
}
internal enum class ClipView { ALL, RECENT, PINNED }
internal enum class ClipSort(val label: String) {
    MANUAL("Manual"), NEWEST("Newest first"), OLDEST("Oldest first"),
    TITLE("Title A–Z"), TITLE_DESC("Title Z–A"), COLOR("Color"), SHORTEST("Shortest"), LONGEST("Longest")
}

internal class SavedClip(
    val id: String, val text: String, val color: ClipColor, val expiresAt: Long,
    val title: String = ClipboardCollection.autoTitle(text),
    val createdAt: Long = (expiresAt - ClipboardCollection.TTL_MS).coerceAtLeast(1),
    val pinned: Boolean = false,
) {
    fun with(title: String = this.title, color: ClipColor = this.color,
        expiresAt: Long = this.expiresAt, pinned: Boolean = this.pinned) =
        SavedClip(id, text, color, expiresAt, title, createdAt, pinned)
    override fun toString() = "SavedClip(redacted)"
}

/** Text that the person copied or saved, on this phone only. What is not pinned leaves after [TTL_MS]. */
internal class ClipboardCollection(items: List<SavedClip> = emptyList()) {
    val items: List<SavedClip> = java.util.Collections.unmodifiableList(items.toList())

    init {
        require(items.size <= MAX_ITEMS && items.map { it.id }.distinct().size == items.size)
        require(items.all { validText(it.text) && validId(it.id) && validTitle(it.title) &&
            it.createdAt > 0 && it.expiresAt >= it.createdAt })
    }

    fun active(now: Long) = ClipboardCollection(items.filter { it.pinned || it.expiresAt > now })
    /** When the next item has to go, or null when nothing is waiting. */
    fun nextExpiry(): Long? = items.filterNot { it.pinned }.minOfOrNull { it.expiresAt }

    /**
     * Takes in what was just copied. The same text again starts its ten minutes anew and keeps its color and title.
     * When there is no room, the oldest item that is not pinned makes way; a pinned one never does.
     */
    fun capture(text: String, now: Long, id: String = UUID.randomUUID().toString()): ClipboardCollection? {
        if (!validText(text) || !validId(id) || now <= 0 || now > Long.MAX_VALUE - TTL_MS) return null
        val current = active(now).items
        val same = current.firstOrNull { it.text == text }
        if (same?.pinned == true) return ClipboardCollection(current)
        if (same == null && current.any { it.id == id }) return null
        val fresh = if (same == null) SavedClip(id, text, ClipColor.of(text), now + TTL_MS, createdAt = now)
            else SavedClip(same.id, text, same.color, now + TTL_MS, same.title, now)
        val kept = ArrayList(current.filter { it !== same })
        kept.add(0, fresh)
        while (kept.size > MAX_ITEMS || kept.sumOf { it.text.length } > MAX_TOTAL) {
            val oldest = kept.filter { !it.pinned && it !== fresh }.minByOrNull { it.createdAt } ?: return null
            kept.remove(oldest)
        }
        return ClipboardCollection(kept)
    }

    fun add(text: String, now: Long, id: String = UUID.randomUUID().toString()): ClipboardCollection? {
        if (!validText(text) || !validId(id) || now <= 0 || now > Long.MAX_VALUE - TTL_MS) return null
        val current = active(now)
        if (current.items.any { it.text == text || it.id == id } || current.items.size >= MAX_ITEMS ||
            current.items.sumOf { it.text.length } + text.length > MAX_TOTAL) return null
        return ClipboardCollection(listOf(SavedClip(id, text, ClipColor.of(text), now + TTL_MS, createdAt = now)) + current.items)
    }

    fun visible(view: ClipView, sort: ClipSort, query: String = "", color: ClipColor? = null): List<SavedClip> {
        val selected = items.filter {
            (view == ClipView.ALL || it.pinned == (view == ClipView.PINNED)) &&
                (color == null || it.color == color) &&
                (query.isBlank() || it.title.contains(query, ignoreCase = true) || it.text.contains(query, ignoreCase = true))
        }
        return when (sort) {
            ClipSort.MANUAL -> selected
            ClipSort.NEWEST -> selected.sortedByDescending { it.createdAt }
            ClipSort.OLDEST -> selected.sortedBy { it.createdAt }
            ClipSort.TITLE -> selected.sortedBy { it.title.lowercase(Locale.ROOT) }
            ClipSort.TITLE_DESC -> selected.sortedByDescending { it.title.lowercase(Locale.ROOT) }
            ClipSort.COLOR -> selected.sortedBy { it.color.ordinal }
            ClipSort.SHORTEST -> selected.sortedBy { it.text.length }
            ClipSort.LONGEST -> selected.sortedByDescending { it.text.length }
        }
    }

    fun move(id: String, offset: Int, view: ClipView = ClipView.ALL,
        query: String = "", color: ClipColor? = null,
        expectedNeighborId: String? = null): ClipboardCollection {
        val ordered = visible(view, ClipSort.MANUAL, query, color)
        val from = ordered.indexOfFirst { it.id == id }
        if (from < 0 || offset !in listOf(-1, 1) || from + offset !in ordered.indices) return this
        val neighbor = ordered[from + offset]
        if (expectedNeighborId != null && neighbor.id != expectedNeighborId) return this
        val a = items.indexOf(ordered[from])
        val b = items.indexOf(neighbor)
        val next = items.toMutableList()
        val value = next[a]; next[a] = next[b]; next[b] = value
        return ClipboardCollection(next)
    }

    fun color(id: String, color: ClipColor) = ClipboardCollection(items.map {
        if (it.id == id) it.with(color = color) else it
    })
    fun rename(id: String, title: String): ClipboardCollection? {
        val normalized = title.trim()
        if (!validTitle(normalized)) return null
        return ClipboardCollection(items.map { if (it.id == id) it.with(title = normalized) else it })
    }
    fun pin(id: String, pinned: Boolean, now: Long): ClipboardCollection? {
        if (now <= 0 || now > Long.MAX_VALUE - TTL_MS) return null
        val current = active(now)
        return ClipboardCollection(current.items.map {
            if (it.id != id || it.pinned == pinned) it
            else if (pinned) it.with(pinned = true)
            else it.with(pinned = false, expiresAt = maxOf(it.createdAt, now).coerceAtMost(Long.MAX_VALUE - TTL_MS) + TTL_MS)
        })
    }
    /** The person's own correction of an item. Its color and title stay when they were chosen. */
    fun edit(id: String, text: String): ClipboardCollection? {
        if (!validText(text) || items.any { it.id != id && it.text == text }) return null
        val next = items.map {
            if (it.id != id) it
            else SavedClip(id, text, if (it.color == ClipColor.of(it.text)) ClipColor.of(text) else it.color, it.expiresAt,
                if (it.title == autoTitle(it.text)) autoTitle(text) else it.title, it.createdAt, it.pinned)
        }
        return if (next.sumOf { it.text.length } > MAX_TOTAL) null else ClipboardCollection(next)
    }
    /** Adds the text of [id] below the text of [target]. One item remains. */
    fun join(id: String, target: String): ClipboardCollection? {
        val from = items.firstOrNull { it.id == id } ?: return null
        val to = items.firstOrNull { it.id == target && it.id != id } ?: return null
        return remove(id).edit(target, to.text + "\n" + from.text)
    }
    fun clearUnpinned() = ClipboardCollection(items.filter { it.pinned })
    fun remove(id: String) = ClipboardCollection(items.filterNot { it.id == id })
    override fun toString() = "ClipboardCollection(count=${items.size})"

    companion object {
        const val MAX_ITEMS = 50
        const val MAX_CHARS = 20_000
        /** Keeps the encrypted file within its limit, even when every character needs three bytes. */
        const val MAX_TOTAL = 150_000
        const val MAX_TITLE = 80
        const val TTL_MS = 10L * 60 * 1000
        /** The first file format had no time of creation. Its items lived for a day. */
        const val FIRST_TTL_MS = 24L * 60 * 60 * 1000
        fun validId(id: String) = runCatching { UUID.fromString(id).toString() == id }.getOrDefault(false)
        private fun wellFormed(text: String) = text.toByteArray(Charsets.UTF_8).toString(Charsets.UTF_8) == text
        fun validText(text: String) = text.isNotBlank() && text.length <= MAX_CHARS &&
            text.none { it == '\u0000' } && wellFormed(text)
        fun validTitle(title: String) = title.isNotBlank() && title.length <= MAX_TITLE &&
            title.none { it.isISOControl() || Character.getType(it) == Character.FORMAT.toInt() } &&
            wellFormed(title)
        fun autoTitle(text: String): String {
            val clean = text.map { if (it.isWhitespace() || it.isISOControl() ||
                Character.getType(it) == Character.FORMAT.toInt()) ' ' else it }.joinToString("")
                .trim().replace(Regex("\\s+"), " ")
            if (clean.isBlank() || !wellFormed(clean)) return "Saved text"
            val words = clean.split(' ')
            val prefix = words.take(5).joinToString(" ")
            var end = minOf(prefix.length, 48)
            if (end > 0 && Character.isHighSurrogate(prefix[end - 1])) end--
            val result = prefix.take(end).trimEnd() + if (end < prefix.length || words.size > 5) "…" else ""
            return result.takeIf { validTitle(it) } ?: "Saved text"
        }
    }
}


/** Accessible card summary, derived from the exact rendered item. Never log it. */
internal fun clipboardCardSummary(index: Int, clip: SavedClip): String {
    require(index in 0 until ClipboardCollection.MAX_ITEMS)
    val label = clip.color.name.lowercase(Locale.ROOT).replaceFirstChar { it.uppercaseChar() }
    return buildString {
        append("Item ${index + 1} · $label\nTitle: ${clip.title}")
        if (clip.pinned) append("\nPinned")
        append('\n')
        append(clip.text)
    }
}
