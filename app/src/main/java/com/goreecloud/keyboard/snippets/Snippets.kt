package com.goreecloud.keyboard.snippets

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.goreecloud.keyboard.storage.EncryptedSnapshot
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.util.Locale

/** A few letters that become a whole text, such as "omw" and "I am on my way." */
internal data class Snippet(val short: String, val text: String) {
    override fun toString() = "Snippet(redacted)"
}

internal object SnippetRules {
    const val MAX_ITEMS = 100
    const val MAX_TEXT = 2_000
    private val SHORT = Regex("[a-z]{2,12}")

    fun short(value: String): String? = value.trim().lowercase(Locale.ROOT).takeIf(SHORT::matches)
    fun validText(text: String) = text.isNotBlank() && text.length <= MAX_TEXT && text.none { it == '\u0000' } &&
        text.toByteArray(Charsets.UTF_8).toString(Charsets.UTF_8) == text

    /** The same letters again replace the older text. Null when something does not fit. */
    fun add(all: List<Snippet>, short: String, text: String): List<Snippet>? {
        val key = short(short) ?: return null
        val clean = text.trim()
        if (!validText(clean)) return null
        val rest = all.filter { it.short != key }
        if (rest.size >= MAX_ITEMS) return null
        return (rest + Snippet(key, clean)).sortedBy { it.short }
    }

    fun encode(all: List<Snippet>): ByteArray {
        require(valid(all))
        val bytes = ByteArrayOutputStream()
        DataOutputStream(bytes).use { out ->
            out.writeInt(1); out.writeInt(all.size)
            all.forEach { out.writeUTF(it.short); out.writeUTF(it.text) }
        }
        return bytes.toByteArray()
    }

    fun decode(bytes: ByteArray): List<Snippet> = DataInputStream(ByteArrayInputStream(bytes)).use { input ->
        require(input.readInt() == 1)
        val count = input.readInt()
        require(count in 0..MAX_ITEMS)
        val all = List(count) { Snippet(input.readUTF(), input.readUTF()) }
        require(input.read() == -1 && valid(all))
        all
    }

    private fun valid(all: List<Snippet>) = all.size <= MAX_ITEMS && all.map { it.short }.toSet().size == all.size &&
        all.all { short(it.short) == it.short && validText(it.text) }
}

/** Encrypted on this phone, like the person's own words. Main thread only. */
internal object Snippets {
    /** What the keyboard uses now, or null when the saved ones cannot be opened. */
    var all by mutableStateOf<List<Snippet>?>(emptyList())
        private set
    private var asked = false

    private fun store(context: Context) = EncryptedSnapshot(context.applicationContext, EncryptedSnapshot.Scope.SNIPPETS)
    private fun read(context: Context): List<Snippet> {
        val clear = store(context).load() ?: return emptyList()
        return try { SnippetRules.decode(clear) } finally { clear.fill(0) }
    }

    fun load(context: Context) {
        if (asked) return
        asked = true
        all = runCatching { read(context) }.getOrNull()
    }

    /** Reads again before it writes, so that an unreadable file is never replaced. False when nothing was saved. */
    fun change(context: Context, transform: (List<Snippet>) -> List<Snippet>?): Boolean = try {
        val next = transform(read(context))
        if (next == null) false else { store(context).save(SnippetRules.encode(next)); all = next; true }
    } catch (_: Exception) { all = null; false }

    fun erase(context: Context) { store(context).erase(); all = emptyList() }
}
