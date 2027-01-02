package com.goreecloud.keyboard.live

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.text.InputType
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.goreecloud.keyboard.EditorPolicy
import com.goreecloud.keyboard.Layout
import com.goreecloud.keyboard.settings.KeyboardChoices
import com.goreecloud.keyboard.online.WordPacks
import com.goreecloud.keyboard.settings.KeyboardSettings
import com.goreecloud.keyboard.swipe.SwipeDecoder
import com.goreecloud.keyboard.swipe.SwipeLayout
import com.goreecloud.keyboard.swipe.SwipeLexicon
import com.goreecloud.keyboard.swipe.SwipeWord
import com.goreecloud.keyboard.typing.InstalledPackStore
import com.goreecloud.keyboard.typing.PersonalDictionaryStore
import java.util.concurrent.Executors

/**
 * The word lists, read once in the background. Keys work before they are ready; only help is missing until then.
 * Results are handed over on the main thread.
 */
internal object TypingData {
    private val worker = Executors.newSingleThreadExecutor { Thread(it, "keyboard-words").apply { isDaemon = true; priority = Thread.MIN_PRIORITY } }
    private val main by lazy { Handler(Looper.getMainLooper()) }
    private var lexicon: SwipeLexicon? = null
    private var model: LanguageModel? = null
    private var known: KnownNames? = null
    private var asked = false
    private var version = 0
    /** What the lists in use were made from, so that nothing is built twice. */
    private var builtFrom: Any? = null
    private var personal: Set<String>? = null
    var words: WordHelper? = null
        private set
    var decoder: SwipeDecoder? = null
        private set
    var ready by mutableStateOf(false)
        private set

    /** Main thread only. Safe to call often. */
    fun load(context: Context) {
        val app = context.applicationContext
        if (!asked) {
            asked = true
            worker.execute {
                val list = runCatching { app.assets.open(SwipeLexicon.ASSET).use(SwipeLexicon::read) }.getOrNull() ?: return@execute
                // Typing help works without these two, only less well.
                val best = runCatching { app.assets.open(LanguageModel.ASSET).use(LanguageModel::read) }.getOrNull()
                val names = runCatching { app.assets.open(KnownNames.ASSET).use(KnownNames::read) }.getOrNull()
                // Only the fact, for a test on a device: a missing list must not go unnoticed again.
                if (best == null || names == null) android.util.Log.w("Keyboard", "A bundled language list is missing")
                main.post {
                    lexicon = list; model = best; known = names
                    build(app)
                    Habits.load(app) { build(app) }
                }
            }
        } else if (personal == null) build(app)
    }

    /** Called again after the person changes their saved words, or switches a list or learning on or off. */
    fun personalChanged(context: Context) { personal = null; build(context.applicationContext) }

    /** The bundled list, and what the person added: their own words, the topics they turned on and the packs they installed. */
    private fun build(app: Context) {
        val list = lexicon ?: return
        // The encrypted stores are opened on the main thread only, like everywhere else in the app.
        val own = runCatching { PersonalDictionaryStore(app).load() }.getOrDefault(emptySet())
        val choices = KeyboardSettings.choices
        val extra = choices.topics.flatMap { it.words }.toSet() +
            runCatching { InstalledPackStore(app).load() }.getOrDefault(emptyList()).flatMap { it.words }
        personal = own
        WordPacks.load(app)
        val packs = WordPacks.installed
        val habits = if (choices.learn) Habits.patterns else null
        val kinds = setOfNotNull(KnownNames.Kind.HYPHENATED.takeIf { choices.hyphenated }, KnownNames.Kind.NAMES.takeIf { choices.names }, KnownNames.Kind.GOREECLOUD.takeIf { choices.goreecloud })
        val from = listOf(own, extra, packs.toString(), kinds, System.identityHashCode(habits))
        if (from == builtFrom) return
        builtFrom = from
        val wanted = ++version
        val learned = habits?.ownWords().orEmpty().toSet()
        val model = model
        val names = known
        worker.execute {
            val more = if (packs.isEmpty()) emptyList() else WordPacks.words(app)
            val all = runCatching { withPersonal(withPacks(withPacks(list, names?.words(kinds).orEmpty()), more), own, extra + learned) }.getOrDefault(list)
            val finder = SwipeDecoder(all, SwipeLayout.qwerty())
            lateinit var helper: WordHelper
            val language = Language(model, PhraseBook(names?.phrases(kinds).orEmpty()), habits) { helper.rank(it) }
            helper = WordHelper(all, language = language, misspelled = names?.misspelled.orEmpty())
            main.post { if (wanted == version) { decoder = finder; words = helper; ready = true } }
        }
    }

    /** Adds what the packs know and the list does not. A word with an accent may stand beside the same letters without one. */
    internal fun withPacks(list: SwipeLexicon, more: List<SwipeWord>): SwipeLexicon {
        if (more.isEmpty()) return list
        val known = list.words.mapTo(HashSet(list.words.size * 2)) { it.word.lowercase() }
        return SwipeLexicon((list.words + more.filter { known.add(it.word.lowercase()) }).sortedByDescending { it.frequency })
    }

    internal fun withPersonal(list: SwipeLexicon, own: Set<String>, extra: Set<String>): SwipeLexicon {
        if (own.isEmpty() && extra.isEmpty()) return list
        val saved = own.groupBy { it.lowercase() }
        val known = HashSet<String>(list.words.size * 2)
        val kept = list.words.flatMap { word ->
            val lower = word.word.lowercase()
            known += lower
            val forms = saved[lower] ?: return@flatMap listOf(word)
            // "hope" stays an ordinary word when someone saves the name "Hope": the name comes second.
            if (word.word == lower) listOf(if (lower in forms) SwipeWord(lower, maxOf(OWN_FREQUENCY, word.frequency)) else word) +
                forms.filter { it != lower }.map { SwipeWord(it, (word.frequency - 1).coerceIn(1, OWN_FREQUENCY)) }
            // A name saved in small letters stands beside the name in the list: earlier versions dropped the capitals.
            else if (lower in forms) listOf(SwipeWord(word.word, maxOf(OWN_FREQUENCY, word.frequency))) +
                forms.filter { it != word.word }.map { SwipeWord(it, OWN_FREQUENCY - 1) }
            // Otherwise the person's way of writing it replaces the one in the list.
            else forms.map { SwipeWord(it, maxOf(OWN_FREQUENCY, word.frequency)) }
        }
        val added = own.filter { it.lowercase() !in known }.map { SwipeWord(it, OWN_FREQUENCY) } +
            extra.filter { it.lowercase() !in known && it.lowercase() !in saved }.map { SwipeWord(it, EXTRA_FREQUENCY) }
        return SwipeLexicon((kept + added).sortedByDescending { it.frequency })
    }

    private const val OWN_FREQUENCY = 170
    private const val EXTRA_FREQUENCY = 100
}

/** What typing help may do in this text box. Private boxes, numbers and unknown boxes get nothing. */
internal fun typingRules(inputType: Int, policy: EditorPolicy, choices: KeyboardChoices): TypingRules {
    if (policy.layout != Layout.TEXT || policy.privateField) return TypingRules()
    val address = inputType and InputType.TYPE_MASK_VARIATION in setOf(InputType.TYPE_TEXT_VARIATION_URI,
        InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS, InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS,
        InputType.TYPE_TEXT_VARIATION_FILTER)
    val declined = inputType and InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS != 0
    val helps = !address && !declined
    return TypingRules(swipe = choices.swipe, suggest = helps && choices.suggest, fix = helps && choices.fix,
        prose = !address, readsNearby = true, predict = helps && choices.predict, grammar = helps && choices.grammar,
        learn = helps && choices.learn && !choices.privately)
}
