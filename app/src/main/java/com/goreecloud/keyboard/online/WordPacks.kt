package com.goreecloud.keyboard.online

import android.content.Context
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.goreecloud.keyboard.settings.KeyboardSettings
import com.goreecloud.keyboard.swipe.SwipeLexicon
import com.goreecloud.keyboard.swipe.SwipeWord
import java.io.File
import java.io.InputStream
import java.security.MessageDigest
import java.util.concurrent.Executors
import java.util.zip.GZIPInputStream

/** A word list that the person can download. Size and checksum are fixed here, so a changed or damaged file is never used. */
internal enum class WordPack(val label: String, val detail: String, val language: Boolean, val file: String, val bytes: Int, val sha256: String) {
    SPANISH("Spanish", "Words, swipe and corrections", true, "es.tsv.gz", 133618, "eb96e00ad190344c32a1fa754511fe6c3a9f236193a369b6672386256f77875b"),
    FRENCH("French", "Words, swipe and corrections", true, "fr.tsv.gz", 136023, "b334bb11fe32798292b504c7c3433a8ca6124245646b90db380efa8274887ed0"),
    NAMES("First names", "From many countries", false, "names.tsv.gz", 4104, "ecfc2a435cfa6b712e3896e345df11f51cd6973e20b9c69def1263e8dbee6a9e"),
    HEALTH("Health", "Body, medicine and care", false, "health.tsv.gz", 10981, "78e02c536a44a0a18558da69debabffd403c9f5ba76a2fa71f0ef39befdb8cfd"),
    COOKING("Cooking", "Dishes, ingredients and drinks", false, "cooking.tsv.gz", 5919, "479a16080b8270ba51af22fe59fe7226f08168bd8803a613d628a0d7bd322586"),
    SPORTS("Sports", "Teams, kinds of sport and leagues", false, "sports.tsv.gz", 4249, "600cd628f5fc6d02f97741582a1a0d0959f327e8132941c256a70238e548b558"),
    PLACES("Places", "Cities, states and countries", false, "places.tsv.gz", 20294, "404a2fae86709ea5bf0c1a7bd2df1be720a06f8a237f1767d9f83ae23a953d38"),
    TECHNOLOGY("Technology", "Programs, companies and formats", false, "technology.tsv.gz", 4886, "5d7f08204cbf1f0b0cc4dac36bda5f4981887c57b6ae077c62396d8022ea51b2");
}

internal object WordPackRules {
    /** The packs of this version, by the exact commit that holds them. */
    const val FROM = "https://raw.githubusercontent.com/GoreeCloud/keyboard/a33899bf35945a08f889d221140a3d7fb524e802/word-packs/"
    const val MAX_WORDS = 30_000

    fun genuine(pack: WordPack, bytes: ByteArray) = bytes.size == pack.bytes &&
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) } == pack.sha256

    /** Unpacks at most what a pack may hold. */
    fun read(input: InputStream): List<SwipeWord> = SwipeLexicon.read(GZIPInputStream(input)).words.also { require(it.size <= MAX_WORDS) }
}

/** The packs on this phone. They hold nothing personal. Main thread only, except where it says otherwise. */
internal object WordPacks {
    private val worker = Executors.newSingleThreadExecutor { Thread(it, "keyboard-packs").apply { isDaemon = true } }
    private val main by lazy { Handler(Looper.getMainLooper()) }
    private var asked = false
    var installed by mutableStateOf<Set<WordPack>>(emptySet())
        private set
    var busy by mutableStateOf<WordPack?>(null)
        private set
    var problem by mutableStateOf<Pair<WordPack, String>?>(null)
        private set
    private var client: OnlineClient? = null

    private fun folder(context: Context) = File(context.applicationContext.noBackupFilesDir, "word-packs")
    private fun file(context: Context, pack: WordPack) = File(folder(context), pack.file)

    fun load(context: Context) { if (!asked) { asked = true; installed = WordPack.entries.filter { file(context, it).length() == it.bytes.toLong() }.toSet() } }

    /** Any thread. A file that is not exactly the pack of this version is left out. */
    fun words(context: Context): List<SwipeWord> = WordPack.entries.flatMap { pack ->
        runCatching { file(context, pack).takeIf { it.length() == pack.bytes.toLong() }?.readBytes()?.takeIf { WordPackRules.genuine(pack, it) }?.let { WordPackRules.read(it.inputStream()) } }.getOrNull().orEmpty()
    }

    fun download(context: Context, pack: WordPack, done: () -> Unit) {
        if (busy != null || !OnlineRules.open(KeyboardSettings.choices)) return
        val app = context.applicationContext
        val now = OnlineClient().also { client = it }
        busy = pack
        problem = null
        worker.execute {
            val result = runCatching {
                val bytes = now.download(WordPackRules.FROM + pack.file, pack.bytes)
                if (!WordPackRules.genuine(pack, bytes)) throw OnlineProblem("The file is not the right one, so it was not used.")
                WordPackRules.read(bytes.inputStream())
                val target = file(app, pack)
                check(target.parentFile!!.isDirectory || target.parentFile!!.mkdirs())
                val part = File(target.path + ".part")
                part.writeBytes(bytes)
                check(part.renameTo(target))
            }
            main.post {
                if (client === now) { client = null; busy = null }
                if (result.isSuccess) { installed = installed + pack; done() }
                else problem = pack to ((result.exceptionOrNull() as? OnlineProblem)?.message ?: "It could not be saved.")
            }
        }
    }

    fun cancel() { client?.stop() }
    fun remove(context: Context, pack: WordPack, done: () -> Unit) {
        file(context, pack).delete()
        if (!file(context, pack).exists()) { installed = installed - pack; done() } else problem = pack to "It could not be removed. Try again."
    }
}
