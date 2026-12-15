package com.goreecloud.keyboard.clipboard

import java.util.UUID
import java.util.Locale

internal enum class ClipColor { NONE, RED, AMBER, GREEN, BLUE, PURPLE }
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

/** Local, explicitly saved text only; ordering and labels are user-controlled. */
internal class ClipboardCollection(items: List<SavedClip> = emptyList()) {
    val items: List<SavedClip> = java.util.Collections.unmodifiableList(items.toList())

    init {
        require(items.size <= MAX_ITEMS && items.map { it.id }.distinct().size == items.size)
        require(items.all { validText(it.text) && validId(it.id) && validTitle(it.title) &&
            it.createdAt > 0 && it.expiresAt >= it.createdAt })
    }

    fun active(now: Long) = ClipboardCollection(items.filter { it.pinned || it.expiresAt > now })
    fun add(text: String, now: Long, id: String = UUID.randomUUID().toString()): ClipboardCollection? {
        if (!validText(text) || !validId(id) || now <= 0 || now > Long.MAX_VALUE - TTL_MS) return null
        val current = active(now)
        if (current.items.any { it.text == text || it.id == id } || current.items.size >= MAX_ITEMS) return null
        return ClipboardCollection(listOf(SavedClip(id, text, ClipColor.NONE, now + TTL_MS, createdAt = now)) + current.items)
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
    fun remove(id: String) = ClipboardCollection(items.filterNot { it.id == id })
    override fun toString() = "ClipboardCollection(count=${items.size})"

    companion object {
        const val MAX_ITEMS = 30
        const val MAX_CHARS = 4096
        const val MAX_TITLE = 80
        const val TTL_MS = 24L * 60 * 60 * 1000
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
