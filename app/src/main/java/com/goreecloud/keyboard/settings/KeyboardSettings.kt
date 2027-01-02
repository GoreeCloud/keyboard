package com.goreecloud.keyboard.settings

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.goreecloud.keyboard.typing.DomainDictionary

internal enum class Accent(val label: String) {
    LAGOON("Lagoon"), EMBER("Ember"), IRIS("Iris"), MOSS("Moss"), SKY("Sky"), ROSE("Rose"),
    HONEY("Honey"), PLUM("Plum"), MINT("Mint"), CORAL("Coral"), NAVY("Navy"), GRAPHITE("Graphite")
}
internal enum class Style(val label: String, val dark: Boolean = false) {
    WHITE("White"), MIST("Mist"), TINTED("Tinted"), COLOR("Full color"), NIGHT("Night", true), BLACK("Black", true)
}
internal enum class KeyShape(val label: String) { SOFT("Soft"), ROUND("Round"), OUTLINE("Outline"), PLAIN("Plain") }
internal enum class Hand(val label: String) { OFF("Off"), LEFT("Left"), RIGHT("Right") }
internal enum class LetterSize(val label: String, val scale: Float) { NORMAL("Normal", 1f), LARGE("Large", 1.22f) }
/** How long a key is held before its other characters appear. */
internal enum class HoldTime(val label: String, val millis: Long) { SHORT("Short", 250), NORMAL("Normal", 360), LONG("Long", 600) }

/** Everything that the keyboard can do besides letters, in the order of the approved drawing. The first ones stand above the keys. */
internal enum class Tool(val label: String) {
    COPIED("Copied"), EDIT("Edit"), EMOJI("Emoji"), UNDO("Undo"), REDO("Redo"),
    ASK_AI("Ask AI"), TRANSLATE("Translate"), SPEAK("Speak"), SNIPPETS("Snippets"), MY_WORDS("My words"),
    GRAMMAR("Grammar"), SWIPE("Swipe"), NUMBERS("Numbers"), ONE_HAND("One hand"), FLOATING("Floating"),
    SIZE("Size"), THEMES("Themes"), PRIVATE("Private"), SEARCH("Search"), SETTINGS("Settings"),
}

/** Choices about how the keyboard looks and behaves. Nothing that was typed is ever stored here. */
internal data class KeyboardChoices(
    val swipe: Boolean = true,
    val trail: Boolean = true,
    val suggest: Boolean = true,
    val fix: Boolean = true,
    val capitals: Boolean = true,
    val numberRow: Boolean = false,
    val slideSpace: Boolean = true,
    val buzz: Boolean = false,
    val accent: Accent = Accent.LAGOON,
    /** White, until the person chooses otherwise. */
    val style: Style = Style.WHITE,
    val shape: KeyShape = KeyShape.SOFT,
    /** The night style takes over while the phone is dark. */
    val nightWithPhone: Boolean = false,
    val hand: Hand = Hand.OFF,
    val letters: LetterSize = LetterSize.NORMAL,
    /** Key height in percent of the standard height. */
    val height: Int = 100,
    val setupDone: Boolean = false,
    /** Subjects whose words are added to suggestions and swiping. */
    val topics: Set<DomainDictionary> = emptySet(),
    val predict: Boolean = true,
    /** Counts which words the person uses, encrypted on this phone. */
    val learn: Boolean = true,
    /** The lists that come with the keyboard. */
    val hyphenated: Boolean = true,
    val names: Boolean = true,
    val goreecloud: Boolean = true,
    val grammar: Boolean = true,
    /** What is copied on the phone waits in the keyboard for ten minutes. */
    val history: Boolean = true,
    val sound: Boolean = false,
    val hold: HoldTime = HoldTime.NORMAL,
    /** Two spaces write a full stop. */
    val doubleSpace: Boolean = true,
    /** A comma beside the space bar in place of the emoji key. */
    val commaKey: Boolean = false,
    val floating: Boolean = false,
    /** Where the floating keyboard stands, in thousandths of the free space. */
    val floatX: Int = 500,
    val floatY: Int = 700,
    /** Keeps nothing and asks nothing online until it is turned off. */
    val privately: Boolean = false,
    /** Nothing goes online while this is off. The others say what may, once it is on. */
    val internet: Boolean = false,
    val ai: Boolean = true,
    val translate: Boolean = true,
    val lookUp: Boolean = false,
    val tools: List<Tool> = Tool.entries,
    val hiddenTools: Set<Tool> = emptySet(),
    /** These stand above the keys. All others are one tap away. */
    val pinnedTools: Set<Tool> = FIRST_PINS,
) {
    init { require(height in HEIGHT && floatX in PLACE && floatY in PLACE && tools.size == Tool.entries.size && tools.toSet().size == tools.size && pinnedTools.size <= MOST_PINS) }
    val shownTools: List<Tool> get() = tools.filter { it !in hiddenTools }
    val rowTools: List<Tool> get() = shownTools.filter { it in pinnedTools }
    /** Pins or unpins [tool]. A full row stays as it is, and a hidden tool is shown again when it is pinned. */
    fun pin(tool: Tool) = if (tool in pinnedTools) copy(pinnedTools = pinnedTools - tool)
        else if (pinnedTools.size >= MOST_PINS) this else copy(pinnedTools = pinnedTools + tool, hiddenTools = hiddenTools - tool)
    companion object {
        val HEIGHT = 80..130
        val PLACE = 0..1000
        const val MOST_PINS = 6
        val FIRST_PINS = setOf(Tool.COPIED, Tool.EDIT, Tool.EMOJI, Tool.UNDO, Tool.REDO)
    }
}

/** One copy for the app and the keyboard, which share a process. Kept on this phone and left out of backups. */
internal object KeyboardSettings {
    private const val FILE = "keyboard_settings_v1"
    private var prefs: SharedPreferences? = null
    var choices by mutableStateOf(KeyboardChoices())
        private set

    @Synchronized fun open(context: Context) {
        if (prefs != null) return
        val store = context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)
        prefs = store
        choices = read(store.all)
    }

    @Synchronized fun change(transform: (KeyboardChoices) -> KeyboardChoices) {
        val next = transform(choices)
        if (next == choices) return
        choices = next
        prefs?.edit()?.apply {
            clear()
            write(next).forEach { (key, value) ->
                when (value) {
                    is Boolean -> putBoolean(key, value)
                    is Int -> putInt(key, value)
                    is String -> putString(key, value)
                }
            }
        }?.apply()
    }

    internal fun write(value: KeyboardChoices): Map<String, Any> = mapOf(
        "swipe" to value.swipe, "trail" to value.trail, "suggest" to value.suggest, "fix" to value.fix,
        "capitals" to value.capitals, "numberRow" to value.numberRow, "slideSpace" to value.slideSpace, "buzz" to value.buzz,
        "accent" to value.accent.name, "style" to value.style.name, "shape" to value.shape.name, "nightWithPhone" to value.nightWithPhone,
        "hand" to value.hand.name, "letters" to value.letters.name, "height" to value.height, "setupDone" to value.setupDone,
        // Not "predict": test builds before January 1, 2027 stored that as off without the person choosing it.
        "nextWords" to value.predict, "learn" to value.learn, "hyphenated" to value.hyphenated, "names" to value.names, "goreecloud" to value.goreecloud, "grammar" to value.grammar, "history" to value.history,
        "sound" to value.sound, "hold" to value.hold.name, "doubleSpace" to value.doubleSpace, "commaKey" to value.commaKey,
        "floating" to value.floating, "floatX" to value.floatX, "floatY" to value.floatY, "privately" to value.privately,
        "internet" to value.internet, "ai" to value.ai, "translate" to value.translate, "lookUp" to value.lookUp,
        "tools" to names(value.tools), "hiddenTools" to names(value.hiddenTools.sorted()), "pinnedTools" to names(value.pinnedTools.sorted()), "topics" to names(value.topics.sorted()),
    )

    private fun names(values: List<Enum<*>>) = values.joinToString(",") { it.name }
    private inline fun <reified T : Enum<T>> list(value: Any?): List<T> =
        (value as? String).orEmpty().split(',').mapNotNull { name -> enumValues<T>().find { it.name == name } }.distinct()
    private inline fun <reified T : Enum<T>> one(value: Any?, default: T): T = enumValues<T>().find { it.name == value } ?: default

    /** An unknown or damaged value falls back to its default, so the keyboard always opens. */
    internal fun read(values: Map<String, *>): KeyboardChoices {
        val base = KeyboardChoices()
        fun flag(key: String, default: Boolean) = values[key] as? Boolean ?: default
        fun number(key: String, range: IntRange, default: Int) = (values[key] as? Int)?.takeIf { it in range } ?: default
        // Until January 2, 2027 there was light, dark and "follow the phone". The last one counts only when someone chose it ("shade").
        val dark = values["shade"] == "DARK" || values["shade"] == null && values["look"] == "DARK"
        // A tool that a later version adds goes to the end instead of being lost.
        val order = list<Tool>(values["tools"])
        return KeyboardChoices(
            swipe = flag("swipe", base.swipe), trail = flag("trail", base.trail), suggest = flag("suggest", base.suggest), fix = flag("fix", base.fix),
            capitals = flag("capitals", base.capitals), numberRow = flag("numberRow", base.numberRow), slideSpace = flag("slideSpace", base.slideSpace),
            buzz = flag("buzz", base.buzz), accent = one(values["accent"], base.accent),
            style = one(values["style"], if (dark) Style.NIGHT else base.style), shape = one(values["shape"], base.shape),
            nightWithPhone = flag("nightWithPhone", values["shade"] == "PHONE"),
            hand = one(values["hand"], base.hand), letters = one(values["letters"], base.letters),
            height = number("height", KeyboardChoices.HEIGHT, base.height), setupDone = flag("setupDone", base.setupDone),
            topics = list<DomainDictionary>(values["topics"]).toSet(),
            predict = flag("nextWords", base.predict), learn = flag("learn", base.learn), hyphenated = flag("hyphenated", base.hyphenated),
            names = flag("names", base.names), goreecloud = flag("goreecloud", base.goreecloud), grammar = flag("grammar", base.grammar), history = flag("history", base.history),
            sound = flag("sound", base.sound), hold = one(values["hold"], base.hold), doubleSpace = flag("doubleSpace", base.doubleSpace),
            commaKey = flag("commaKey", base.commaKey),
            floating = flag("floating", base.floating), floatX = number("floatX", KeyboardChoices.PLACE, base.floatX),
            floatY = number("floatY", KeyboardChoices.PLACE, base.floatY), privately = flag("privately", base.privately),
            internet = flag("internet", base.internet), ai = flag("ai", base.ai), translate = flag("translate", base.translate), lookUp = flag("lookUp", base.lookUp),
            tools = order + Tool.entries.filter { it !in order }, hiddenTools = list<Tool>(values["hiddenTools"]).toSet() - Tool.SETTINGS,
            pinnedTools = if (values["pinnedTools"] is String) list<Tool>(values["pinnedTools"]).take(KeyboardChoices.MOST_PINS).toSet() else base.pinnedTools,
        )
    }
}
