package com.goreecloud.keyboard.clipboard

import android.content.ClipData
import android.content.ClipDescription

/**
 * The text of something that was just copied, or null when the keyboard must not keep it.
 * Secret text (marked by the app that copied it), pictures, files and links to an app's own data are never kept.
 */
internal object CopiedText {
    const val SENSITIVE = "android.content.extra.IS_SENSITIVE"

    fun of(clip: ClipData?): String? {
        val about = clip?.description ?: return null
        val text = about.hasMimeType(ClipDescription.MIMETYPE_TEXT_PLAIN) || about.hasMimeType(ClipDescription.MIMETYPE_TEXT_HTML)
        if (!text || about.extras?.getBoolean(SENSITIVE, false) == true) return null
        val parts = (0 until minOf(clip.itemCount, MOST_PARTS)).map(clip::getItemAt)
        if (parts.isEmpty() || parts.any { it.uri != null || it.intent != null }) return null
        return keep(parts.map { it.text })
    }

    /** Joined like the lines of a list. Styles are dropped. */
    fun keep(parts: List<CharSequence?>): String? = parts.filterNotNull().filter { it.length <= ClipboardCollection.MAX_CHARS }
        .joinToString("\n") { it.toString() }.takeIf(ClipboardCollection::validText)

    private const val MOST_PARTS = 20
}
