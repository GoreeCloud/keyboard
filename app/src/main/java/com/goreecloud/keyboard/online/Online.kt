package com.goreecloud.keyboard.online

import android.content.Context
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.goreecloud.keyboard.settings.KeyboardSettings
import com.goreecloud.keyboard.storage.EncryptedSnapshot
import java.util.concurrent.Executors

/** What the keyboard shows while it writes something better. */
internal data class AiScreen(
    val text: String,
    val translate: Boolean,
    /** The text was marked. Otherwise it is what stands before the cursor. */
    val marked: Boolean,
    val chosen: String? = null,
    val answer: String = "",
    val busy: Boolean = false,
    val problem: String? = null,
    val by: String? = null,
    /** An explanation to read, not a text to put in. */
    val explains: Boolean = false,
)

/** Keys and questions. One question at a time; a new one or closing the panel stops the old one. Main thread only. */
internal object Online {
    private val worker = Executors.newSingleThreadExecutor { Thread(it, "keyboard-online").apply { isDaemon = true } }
    private val main by lazy { Handler(Looper.getMainLooper()) }
    private var client: OnlineClient? = null
    private var number = 0

    /** Null when the saved access cannot be opened. */
    var access by mutableStateOf<OnlineAccess?>(OnlineAccess())
        private set
    private var asked = false
    private fun store(context: Context) = EncryptedSnapshot(context.applicationContext, EncryptedSnapshot.Scope.ONLINE)
    private fun read(context: Context): OnlineAccess {
        val clear = store(context).load() ?: return OnlineAccess()
        return try { OnlineRules.decode(clear) } finally { clear.fill(0) }
    }
    fun load(context: Context) { if (!asked) { asked = true; access = runCatching { read(context) }.getOrNull() } }
    fun save(context: Context, change: (OnlineAccess) -> OnlineAccess): Boolean = try {
        val next = change(read(context))
        if (next == OnlineAccess()) store(context).erase() else store(context).save(OnlineRules.encode(next))
        access = next
        true
    } catch (_: Exception) { access = null; false }
    fun erase(context: Context) { stop(); store(context).erase(); access = OnlineAccess() }

    fun stop() { number++; client?.stop(); client = null }

    /** Runs [work] off the main thread and brings its answer back, unless something newer was asked or online was closed meanwhile. */
    private fun run(part: ((String) -> Unit)?, done: (String?, String?) -> Unit, work: (OnlineClient, (String) -> Unit) -> String) {
        stop()
        val mine = number
        val now = OnlineClient().also { client = it }
        fun current() = mine == number && OnlineRules.open(KeyboardSettings.choices)
        worker.execute {
            val result = runCatching { work(now) { text -> if (part != null) main.post { if (current()) part(OnlineRules.clean(text)) } } }
            main.post {
                if (mine != number) return@post
                client = null
                if (!OnlineRules.open(KeyboardSettings.choices)) done(null, "Internet was turned off.")
                else done(result.getOrNull(), result.exceptionOrNull()?.let { (it as? OnlineProblem)?.message ?: "It did not work." })
            }
        }
    }

    fun test(access: OnlineAccess, done: (String?, String?) -> Unit) = run(null, done) { client, _ -> client.test(access) }
    fun ask(access: OnlineAccess, order: String, text: String, part: (String) -> Unit, done: (String?, String?) -> Unit) =
        run(part, done) { client, say -> client.ask(access, order, text, say) }
    fun meaning(word: String, done: (String?, String?) -> Unit) = run(null, done) { client, _ -> client.meaning(word) }
}
