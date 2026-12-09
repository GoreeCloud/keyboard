package com.goreecloud.keyboard.clipboard

import java.util.UUID

internal enum class ClipColor { NONE, RED, AMBER, GREEN, BLUE, PURPLE }
internal class SavedClip(val id: String, val text: String, val color: ClipColor, val expiresAt: Long) {
    override fun toString() = "SavedClip(redacted)"
}

/** Local, explicitly saved text only; ordering and labels are user-controlled. */
internal class ClipboardCollection(items: List<SavedClip> = emptyList()) {
    val items: List<SavedClip> = java.util.Collections.unmodifiableList(items.toList())

    init {
        require(items.size <= MAX_ITEMS && items.map { it.id }.distinct().size == items.size)
        require(items.all { validText(it.text) && validId(it.id) && it.expiresAt > 0 })
    }

    fun active(now: Long) = ClipboardCollection(items.filter { it.expiresAt > now })
    fun add(text: String, now: Long, id: String = UUID.randomUUID().toString()): ClipboardCollection? {
        if (!validText(text) || !validId(id) || now <= 0 || now > Long.MAX_VALUE - TTL_MS) return null
        val current = active(now)
        if (current.items.any { it.text == text || it.id == id } || current.items.size >= MAX_ITEMS) return null
        return ClipboardCollection(listOf(SavedClip(id, text, ClipColor.NONE, now + TTL_MS)) + current.items)
    }

    fun move(id: String, offset: Int): ClipboardCollection {
        val from = items.indexOfFirst { it.id == id }
        if (from < 0 || offset !in listOf(-1, 1) || from + offset !in items.indices) return this
        val next = items.toMutableList()
        next.add(from + offset, next.removeAt(from))
        return ClipboardCollection(next)
    }

    fun color(id: String, color: ClipColor) = ClipboardCollection(items.map {
        if (it.id == id) SavedClip(it.id, it.text, color, it.expiresAt) else it
    })
    fun remove(id: String) = ClipboardCollection(items.filterNot { it.id == id })
    override fun toString() = "ClipboardCollection(count=${items.size})"

    companion object {
        const val MAX_ITEMS = 30
        const val MAX_CHARS = 4096
        const val TTL_MS = 24L * 60 * 60 * 1000
        fun validId(id: String) = runCatching { UUID.fromString(id).toString() == id }.getOrDefault(false)
        fun validText(text: String) = text.isNotBlank() && text.length <= MAX_CHARS &&
            text.none { it == '\u0000' } &&
            // Reject malformed UTF-16; never silently replace a saved character.
            text.toByteArray(Charsets.UTF_8).toString(Charsets.UTF_8) == text
    }
}
