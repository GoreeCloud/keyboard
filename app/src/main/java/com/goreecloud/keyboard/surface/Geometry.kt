package com.goreecloud.keyboard.surface

import com.goreecloud.keyboard.swipe.SwipeLayout
import com.goreecloud.keyboard.swipe.SwipePoint

internal enum class KeyKind { LETTER, SYMBOL, DIGIT, SHIFT, DELETE, MODE, SPACE, PUNCTUATION, EMOJI, ACTION }

/** One key in pixels inside the key area. [id] is what the key means; [alternates] appear when it is held. */
internal data class KeyBox(
    val id: String, val kind: KeyKind, val x: Float, val y: Float, val width: Float, val height: Float,
    val hint: String? = null, val alternates: List<String> = emptyList(),
) {
    val centerX get() = x + width / 2
    val centerY get() = y + height / 2
}

/** Pure key positions: the same numbers draw the keys, find the touched key and describe the swipe layout. */
internal class KeyGrid(val keys: List<KeyBox>, val width: Float, val height: Float, val unit: Float) {
    /** The nearest key, so that the gaps between keys are never dead. */
    fun at(x: Float, y: Float): KeyBox? = keys.minByOrNull { key ->
        val dx = maxOf(key.x - x, 0f, x - key.x - key.width)
        val dy = maxOf(key.y - y, 0f, y - key.y - key.height)
        dx * dx + dy * dy
    }

    val swipeLayout: SwipeLayout? = keys.filter { it.kind == KeyKind.LETTER }.takeIf { it.size == 26 }?.let { letters ->
        SwipeLayout(letters.associate { it.id[0] to SwipePoint(it.centerX / unit, it.centerY / unit) })
    }

    companion object {
        const val SHIFT = "shift"
        const val DELETE = "delete"
        const val MODE = "mode"
        const val SPACE = "space"
        const val ACTION = "action"
        const val EMOJI = "emoji"
        private val LETTERS = listOf("qwertyuiop", "asdfghjkl", "zxcvbnm")
        private val SYMBOLS = listOf("1234567890", "@#$%&*-+()", "\"':;!?/")
        private const val COLUMNS = 10

        /** Held keys. Every choice is a real character; the first one is picked when the finger does not move. */
        private val HELD = mapOf(
            "e" to "éèêëē", "a" to "áàâäãåæ", "i" to "íìîï", "o" to "óòôöõøœ", "u" to "úùûü", "n" to "ñ", "c" to "ç",
            "s" to "ßš", "y" to "ýÿ", "z" to "ž",
            "-" to "_–—", "(" to "[{<", ")" to "]}>", "/" to "\\|", "+" to "=×÷", "$" to "€£¥¢", "'" to "‘’`", "\"" to "“”",
            "%" to "‰", "?" to "¿", "!" to "¡", "&" to "§", "#" to "~^", "*" to "•°", "." to "…", "," to ";:",
        )

        private fun held(id: String, digit: String?): List<String> =
            HELD[id].orEmpty().map { it.toString() } + listOfNotNull(digit)

        fun letters(width: Float, keyHeight: Float, gapX: Float, gapY: Float, numberRow: Boolean, comma: Boolean = false): KeyGrid {
            val unit = (width + gapX) / COLUMNS
            val step = keyHeight + gapY
            val keys = ArrayList<KeyBox>()
            var y = 0f
            fun key(id: String, kind: KeyKind, column: Float, columns: Float, hint: String? = null, held: List<String> = emptyList()) {
                keys += KeyBox(id, kind, column * unit, y, columns * unit - gapX, keyHeight, hint, held)
            }
            if (numberRow) {
                "1234567890".forEachIndexed { i, c -> key(c.toString(), KeyKind.DIGIT, i.toFloat(), 1f) }
                y += step
            }
            LETTERS[0].forEachIndexed { i, c ->
                val digit = ((i + 1) % 10).toString().takeUnless { numberRow }
                key(c.toString(), KeyKind.LETTER, i.toFloat(), 1f, digit, held(c.toString(), digit))
            }
            y += step
            LETTERS[1].forEachIndexed { i, c -> key(c.toString(), KeyKind.LETTER, i + .5f, 1f, held = held(c.toString(), null)) }
            y += step
            key(SHIFT, KeyKind.SHIFT, 0f, 1.5f)
            LETTERS[2].forEachIndexed { i, c -> key(c.toString(), KeyKind.LETTER, i + 1.5f, 1f, held = held(c.toString(), null)) }
            key(DELETE, KeyKind.DELETE, 8.5f, 1.5f)
            y += step
            bottom(::key, comma)
            return KeyGrid(keys, width, y + keyHeight, unit)
        }

        fun symbols(width: Float, keyHeight: Float, gapX: Float, gapY: Float): KeyGrid {
            val unit = (width + gapX) / COLUMNS
            val step = keyHeight + gapY
            val keys = ArrayList<KeyBox>()
            var y = 0f
            fun key(id: String, kind: KeyKind, column: Float, columns: Float, hint: String? = null, held: List<String> = emptyList()) {
                keys += KeyBox(id, kind, column * unit, y, columns * unit - gapX, keyHeight, hint, held)
            }
            SYMBOLS.forEachIndexed { row, symbols ->
                symbols.forEachIndexed { i, c ->
                    key(c.toString(), if (row == 0) KeyKind.DIGIT else KeyKind.SYMBOL, i + if (row == 2) 1.5f else 0f, 1f,
                        held = held(c.toString(), null))
                }
                if (row == 2) key(DELETE, KeyKind.DELETE, 8.5f, 1.5f)
                y += step
            }
            bottom(::key, comma = true)
            return KeyGrid(keys, width, y + keyHeight, unit)
        }

        private fun bottom(key: (String, KeyKind, Float, Float, String?, List<String>) -> Unit, comma: Boolean) {
            key(MODE, KeyKind.MODE, 0f, 1.5f, null, emptyList())
            if (comma) key(",", KeyKind.PUNCTUATION, 1.5f, 1f, null, held(",", null))
            else key(EMOJI, KeyKind.EMOJI, 1.5f, 1.2f, null, emptyList())
            val from = if (comma) 2.5f else 2.7f
            key(SPACE, KeyKind.SPACE, from, 7.5f - from, null, emptyList())
            // Without a key of its own, the comma is the first choice of the full stop when that is held.
            key(".", KeyKind.PUNCTUATION, 7.5f, 1f, if (comma) null else ",", if (comma) held(".", null) else listOf(",") + held(".", null) + held(",", null))
            key(ACTION, KeyKind.ACTION, 8.5f, 1.5f, null, emptyList())
        }

        /** Number, phone and date fields: large keys and only the characters that the field takes. */
        fun pad(width: Float, keyHeight: Float, gapX: Float, gapY: Float, extras: List<String>): KeyGrid {
            val unit = (width + gapX) / 4
            val keys = ArrayList<KeyBox>()
            listOf("123", "456", "789").forEachIndexed { row, digits ->
                digits.forEachIndexed { i, c ->
                    keys += KeyBox(c.toString(), KeyKind.DIGIT, i * unit, row * (keyHeight + gapY), unit - gapX, keyHeight)
                }
            }
            keys += KeyBox(DELETE, KeyKind.DELETE, 3 * unit, 0f, unit - gapX, keyHeight)
            keys += KeyBox(ACTION, KeyKind.ACTION, 3 * unit, 3 * (keyHeight + gapY), unit - gapX, keyHeight)
            // Up to three extra characters: beside 0, then in the free places of the last column.
            val places = listOf(0f to 3, 2f to 3, 3f to 1, 3f to 2)
            keys += KeyBox("0", KeyKind.DIGIT, unit, 3 * (keyHeight + gapY), unit - gapX, keyHeight)
            extras.take(places.size).forEachIndexed { i, text ->
                val (column, row) = places[i]
                keys += KeyBox(text, KeyKind.SYMBOL, column * unit, row * (keyHeight + gapY), unit - gapX, keyHeight)
            }
            return KeyGrid(keys, width, 4 * keyHeight + 3 * gapY, unit)
        }
    }
}
