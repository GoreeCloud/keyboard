package com.goreecloud.keyboard.live

import android.content.Context
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import com.goreecloud.keyboard.storage.EncryptedSnapshot
import java.util.concurrent.Executors

/**
 * Keeps [Patterns] on this phone: encrypted with a key of its own, not in any backup, never logged and never sent.
 * All reading and writing of the file happens on one background thread. An unreadable file is never replaced: learning stops instead.
 */
internal object Habits {
    private val worker = Executors.newSingleThreadExecutor { Thread(it, "keyboard-habits").apply { isDaemon = true; priority = Thread.MIN_PRIORITY } }
    private val main by lazy { Handler(Looper.getMainLooper()) }
    private var asked = false
    /** What the person often writes, or null while it is not read yet or cannot be read. */
    var patterns: Patterns? = null
        private set
    /** For the settings page. */
    var count by mutableIntStateOf(0)
        private set
    /** Rises with each erase, so that a save that was on its way does not bring anything back. */
    @Volatile private var age = 0

    private fun store(context: Context) = EncryptedSnapshot(context, EncryptedSnapshot.Scope.PATTERNS)

    /** Main thread, like everything here that is not inside [worker]. */
    fun load(context: Context, ready: () -> Unit) {
        if (asked) return
        asked = true
        val app = context.applicationContext
        val now = age
        worker.execute {
            val read = runCatching { store(app).load()?.let { clear -> try { Patterns.decode(clear) } finally { clear.fill(0) } } ?: Patterns() }.getOrNull()
            main.post { if (now == age) { patterns = read; count = read?.size ?: 0; ready() } }
        }
    }

    fun save(context: Context) {
        val all = patterns?.takeIf { it.changed } ?: return
        val app = context.applicationContext
        val clear = all.encode()
        count = all.size
        val now = age
        worker.execute { if (now == age) runCatching { store(app).save(clear) } else clear.fill(0) }
    }

    /** Forgets everything. [done] says whether the file is really gone. */
    fun erase(context: Context, done: (Boolean) -> Unit) {
        age++
        val app = context.applicationContext
        patterns = Patterns()
        count = 0
        worker.execute { val gone = runCatching { store(app).erase() }.isSuccess; main.post { done(gone) } }
    }
}
