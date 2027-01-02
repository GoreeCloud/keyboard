package com.goreecloud.keyboard

import android.app.KeyguardManager
import android.app.SearchManager
import android.content.BroadcastReceiver
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Paint
import android.graphics.Rect
import android.inputmethodservice.InputMethodService
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.text.InputType
import android.view.KeyCharacterMap
import android.view.KeyEvent
import android.view.View
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import android.view.inputmethod.InputMethodManager
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.goreecloud.keyboard.clipboard.ClipColor
import com.goreecloud.keyboard.clipboard.ClipboardCollection
import com.goreecloud.keyboard.clipboard.ClipboardStore
import com.goreecloud.keyboard.clipboard.CopiedText
import com.goreecloud.keyboard.live.Casing
import com.goreecloud.keyboard.live.EditorPort
import com.goreecloud.keyboard.live.EmojiCatalog
import com.goreecloud.keyboard.live.RecentEmoji
import com.goreecloud.keyboard.live.TypingController
import com.goreecloud.keyboard.live.Habits
import com.goreecloud.keyboard.live.TypingData
import com.goreecloud.keyboard.live.typingRules
import com.goreecloud.keyboard.online.AiLanguage
import com.goreecloud.keyboard.online.AiScreen
import com.goreecloud.keyboard.online.AiWay
import com.goreecloud.keyboard.online.Answerer
import com.goreecloud.keyboard.online.Online
import com.goreecloud.keyboard.online.OnlineRules
import com.goreecloud.keyboard.settings.KeyboardSettings
import com.goreecloud.keyboard.settings.Tool
import com.goreecloud.keyboard.snippets.Snippets
import com.goreecloud.keyboard.surface.KeyBox
import com.goreecloud.keyboard.surface.KeyKind
import com.goreecloud.keyboard.swipe.SwipeLayout
import com.goreecloud.keyboard.swipe.SwipePoint
import com.goreecloud.keyboard.typing.SuggestionScope

class KeyboardService : InputMethodService(), LifecycleOwner, ViewModelStoreOwner, SavedStateRegistryOwner {
    private val lifecycleRegistry = LifecycleRegistry(this)
    private val store = ViewModelStore()
    private val saved = SavedStateRegistryController.create(this)
    override val lifecycle: Lifecycle get() = lifecycleRegistry
    override val viewModelStore: ViewModelStore get() = store
    override val savedStateRegistry: SavedStateRegistry get() = saved.savedStateRegistry

    private var sequence = 0L
    private val none = Session(0, EditorPolicy.from(0, 0), false)
    private var screen by mutableStateOf(KeyboardScreen(none))
    private val session get() = screen.session
    private var inputType = 0
    private var cursor = -1
    private var selected = false
    private var autoShift = false
    /** The text box of this session: only its app, its number and its kind. */
    private var editing: Triple<String?, Int, Int>? = null
    private var diagnosticAllowed = false
    /** The floating keyboard takes touches only here; the page behind it keeps all others. */
    private var floating: Rect? = null
    private var view: ComposeView? = null
    private val typing = TypingController { currentInputConnection?.let(::Port) }
    private val recentStore by lazy { getSharedPreferences("keyboard_recent_emoji_v1", MODE_PRIVATE) }
    private val rhythm = RhythmExperiment(this) {
        val s = session
        if (s.active && !s.policy.privateField) currentInputConnection?.let {
            SuggestionScope(it, s.generation)
        } else null
    }

    /** Only the editor that has focus, only for the current key press. Nothing it returns is stored or logged. */
    private inner class Port(private val connection: InputConnection) : EditorPort {
        override fun before(count: Int): String? = connection.getTextBeforeCursor(count, 0)?.toString()
        override fun after(count: Int): String? = connection.getTextAfterCursor(count, 0)?.toString()
        override fun hasSelection(): Boolean = selected
        override fun commit(text: String): Boolean = connection.commitText(text, 1).also { if (it) selected = false }
        override fun replaceBefore(count: Int, text: String): Boolean {
            if (selected) return false
            connection.beginBatchEdit()
            try {
                if (count > 0 && !connection.deleteSurroundingText(count, 0)) return false
                return text.isEmpty() || connection.commitText(text, 1)
            } finally { connection.endBatchEdit() }
        }
        override fun moveBy(characters: Int): Boolean {
            if (cursor < 0) return false
            val next = (cursor + characters).coerceAtLeast(0)
            return connection.setSelection(next, next).also { if (it) cursor = next }
        }
    }

    override fun onCreate() {
        super.onCreate()
        saved.performAttach()
        saved.performRestore(null)
        lifecycleRegistry.currentState = Lifecycle.State.RESUMED
        KeyboardSettings.open(this)
        TypingData.load(this)
        Snippets.load(this)
        Online.load(this)
        runCatching { clipboard.addPrimaryClipChangedListener(copied) }
        registerReceiver(awake, IntentFilter(Intent.ACTION_SCREEN_ON))
        removeOld()
    }

    private val clipboard by lazy { getSystemService(ClipboardManager::class.java) }
    private val later = Handler(Looper.getMainLooper())
    private val copied = ClipboardManager.OnPrimaryClipChangedListener { keepCopy() }
    private val due = Runnable { removeOld() }
    /** The waiting below stands still while the phone sleeps, so it is checked again when the screen turns on. */
    private val awake = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) = removeOld()
    }

    /** Android lets the active keyboard see what was copied. It stays encrypted on this phone and is never logged. */
    private fun keepCopy() {
        if (!KeyboardSettings.choices.history || KeyboardSettings.choices.privately) return
        runCatching {
            val text = CopiedText.of(clipboard.primaryClip) ?: return
            val store = ClipboardStore(this)
            store.load().capture(text, System.currentTimeMillis())?.let(store::save)
        }
        removeOld()
    }

    /** Takes out what is older than ten minutes and not pinned, then waits for the next one. */
    private fun removeOld() {
        later.removeCallbacks(due)
        runCatching {
            val store = ClipboardStore(this)
            val all = store.load()
            val now = System.currentTimeMillis()
            val rest = all.active(now)
            if (rest.items.size != all.items.size) store.save(rest)
            rest.nextExpiry()?.let { later.postDelayed(due, (it - now).coerceIn(1_000, ClipboardCollection.TTL_MS) + 250) }
        }
        showSaved()
    }

    /** The list on the screen follows what is stored. A menu closes when its item is gone. */
    private fun showSaved() {
        if (screen.panel != Panel.SAVED && screen.panel != Panel.CLIP) return
        val now = loadSaved()
        val ids = (now as? SavedState.Ready)?.items?.map { it.id }.orEmpty()
        screen = screen.copy(saved = now, panel = if (screen.panel == Panel.CLIP && screen.clip !in ids) Panel.SAVED else screen.panel,
            joining = screen.joining?.takeIf { it in ids })
    }

    /** Reads again before it writes, so that an unreadable file is never replaced. */
    private fun changeClips(change: (ClipboardCollection) -> ClipboardCollection?): Boolean {
        val done = runCatching {
            val store = ClipboardStore(this)
            change(store.load().active(System.currentTimeMillis()))?.let { store.save(it); true } ?: false
        }.getOrDefault(false)
        removeOld()
        return done
    }

    private val unnote = Runnable { screen = screen.copy(note = null) }
    private fun note(text: String) {
        later.removeCallbacks(unnote)
        screen = screen.copy(note = text, panel = Panel.NONE)
        later.postDelayed(unnote, 4_000)
    }

    override fun onComputeInsets(outInsets: Insets) {
        super.onComputeInsets(outInsets)
        val place = floating ?: return
        // The page keeps its full height, because the floating keyboard only stands over it.
        val height = window?.window?.decorView?.height ?: return
        outInsets.contentTopInsets = height
        outInsets.visibleTopInsets = height
        outInsets.touchableInsets = Insets.TOUCHABLE_INSETS_REGION
        outInsets.touchableRegion.set(place)
    }

    // Compose's window recomposer resolves the owner from the IME window's content
    // root (not necessarily the ComposeView). InputMethodService is not an Activity.
    private fun installWindowOwners() {
        val decor = checkNotNull(window?.window?.decorView) { "IME window unavailable" }
        decor.setViewTreeLifecycleOwner(this)
        decor.setViewTreeViewModelStoreOwner(this)
        decor.setViewTreeSavedStateRegistryOwner(this)
    }

    override fun onCreateInputView(): View {
        view?.disposeComposition()
        installWindowOwners()
        return ComposeView(this).also { root ->
            view = root
            root.setViewTreeLifecycleOwner(this)
            root.setViewTreeViewModelStoreOwner(this)
            root.setViewTreeSavedStateRegistryOwner(this)
            root.setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindow)
            root.setContent {
                KeyboardTheme(board = true) {
                    val shown = screen
                    if (rhythm.eligible) rhythm.Panel(shown.session.generation) { if (valid(shown.session.generation)) requestHideSelf(0) }
                    else KeyboardSurface(shown.copy(canSwipe = shown.helps && KeyboardSettings.choices.swipe && TypingData.ready), handler)
                    val dark = LocalKeyboardColors.current.dark
                    val board = LocalKeyboardColors.current.board
                    SideEffect {
                        window?.window?.let {
                            WindowInsetsControllerCompat(it, it.decorView).isAppearanceLightNavigationBars = !dark
                            // The strip below the keys belongs to the keyboard, so it has the same color.
                            it.isNavigationBarContrastEnforced = false
                            @Suppress("DEPRECATION")
                            it.navigationBarColor = if (KeyboardSettings.choices.floating) android.graphics.Color.TRANSPARENT else board.toArgb()
                        }
                        ModeDiagnostics.event(diagnosticAllowed && session == shown.session, ModeTrace.RENDER, shown.session.generation, shown.session.mode)
                    }
                }
            }
        }
    }
    override fun onEvaluateFullscreenMode() = false

    // From Android 13, the phone shows its own switch button below the keyboard.
    private fun begin(info: EditorInfo?, opened: Boolean, restarting: Boolean) {
        // Some apps start the same text box again after Undo or Paste. The editing panel must not close under the finger.
        val box = info?.let { Triple(it.packageName, it.fieldId, it.inputType) }
        val stays = restarting && box != null && box == editing && screen.panel == Panel.EDIT
        val selecting = stays && screen.selecting
        editing = box
        sequence++
        inputType = info?.inputType ?: 0
        cursor = info?.initialSelEnd ?: -1
        selected = info != null && info.initialSelStart >= 0 && info.initialSelEnd >= 0 &&
            info.initialSelStart != info.initialSelEnd
        autoShift = false
        val policy = EditorPolicy.from(inputType, info?.imeOptions ?: 0,
            info?.actionId ?: 0, !info?.actionLabel.isNullOrEmpty())
        val analyticsAllowed = info != null && policy.allowsUsageAnalytics(inputType)
        diagnosticAllowed = ModeDiagnostics.allowed(info) && !policy.privateField
        secure(false)
        val rules = typingRules(inputType, policy, KeyboardSettings.choices)
        screen = KeyboardScreen(Session(sequence, policy, info != null, analyticsAllowed),
            helps = rules.swipe, emoji = screen.emoji, recent = screen.recent,
            panel = if (stays && !policy.privateField && policy.layout == Layout.TEXT) Panel.EDIT else Panel.NONE, selecting = selecting,
            offerSwitch = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU && shouldOfferSwitchingToNextInputMethod(), opened = screen.opened + if (opened) 1 else 0)
        TypingData.load(this)
        typing.words = TypingData.words
        typing.start(rules)
        settle()
        rhythm.configure(info, sequence)
        ModeDiagnostics.event(diagnosticAllowed, ModeTrace.BEGIN, sequence, session.mode)
    }

    private fun end() {
        Online.stop()
        rhythm.stop()
        ModeDiagnostics.event(diagnosticAllowed, ModeTrace.END, sequence, session.mode)
        diagnosticAllowed = false
        sequence++
        editing = null
        selected = false
        cursor = -1
        inputType = 0
        typing.start(typingRules(0, none.policy, KeyboardSettings.choices))
        Habits.save(this)
        secure(false)
        screen = KeyboardScreen(none.copy(generation = sequence), emoji = screen.emoji, recent = screen.recent, opened = screen.opened)
    }

    override fun onStartInput(attribute: EditorInfo?, restarting: Boolean) {
        super.onStartInput(attribute, restarting)
        begin(attribute, opened = false, restarting)
    }
    override fun onStartInputView(info: EditorInfo?, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        begin(info, opened = !restarting, restarting)
    }
    override fun onFinishInputView(finishingInput: Boolean) {
        end()
        super.onFinishInputView(finishingInput)
    }
    override fun onFinishInput() {
        end()
        super.onFinishInput()
    }
    override fun onUpdateSelection(oldSelStart: Int, oldSelEnd: Int, newSelStart: Int, newSelEnd: Int,
        candidatesStart: Int, candidatesEnd: Int) {
        super.onUpdateSelection(oldSelStart, oldSelEnd, newSelStart, newSelEnd, candidatesStart, candidatesEnd)
        selected = newSelStart >= 0 && newSelEnd >= 0 && newSelStart != newSelEnd
        cursor = newSelEnd
        if (session.active && !rhythm.eligible) {
            typing.selectionChanged()
            settle()
        }
        rhythm.selection(oldSelStart, oldSelEnd, newSelStart, newSelEnd, candidatesStart, candidatesEnd)
    }

    private fun valid(generation: Long): Boolean = session.active && session.generation == generation
    private val editable get() = !rhythm.eligible && session.active && session.policy.layout != Layout.UNSUPPORTED

    /** Shows the suggestions and the capital that belong to the text at the cursor now. */
    private fun settle() {
        typing.snippets = Snippets.all.orEmpty().associate { it.short to it.text }
        typing.doubleSpace = KeyboardSettings.choices.doubleSpace
        if (typing.words !== TypingData.words) {
            typing.words = TypingData.words; typing.refresh()
        }
        val mode = session.mode
        var next = session
        if (session.policy.layout == Layout.TEXT && !mode.symbols && mode.letterCase != LetterCase.CAPS_LOCK && KeyboardSettings.choices.capitals) {
            // Only where the text box itself asks for capitals.
            val wants = inputType and CAPITALS != 0 && !session.policy.privateField &&
                (currentInputConnection?.getCursorCapsMode(inputType) ?: 0) != 0
            if (wants && mode.letterCase == LetterCase.LOWER) {
                next = session.copy(mode = mode.copy(letterCase = LetterCase.SHIFT)); autoShift = true
            } else if (!wants && autoShift && mode.letterCase == LetterCase.SHIFT) {
                next = session.copy(mode = mode.copy(letterCase = LetterCase.LOWER)); autoShift = false
            }
        }
        screen = screen.copy(session = next, strip = typing.strip, hasSelection = selected)
    }

    private fun recordUsage(feature: UsageFeature) {
        if (!session.active || !session.analyticsAllowed || currentInputConnection == null) return
        KeyboardAnalytics.ledger(this).record(feature, permitted = true)
    }

    private fun changeMode(action: SessionModeAction, explicit: Boolean = true) {
        if (rhythm.eligible) return
        val current = session
        val trace = when (action) {
            SessionModeAction.SHIFT -> ModeTrace.SHIFT_REQUEST
            SessionModeAction.CAPS_LOCK -> ModeTrace.CAPS_REQUEST
            SessionModeAction.SYMBOLS -> ModeTrace.SYMBOLS_REQUEST
            SessionModeAction.CHARACTER_COMMITTED -> null
        }
        trace?.let { ModeDiagnostics.event(diagnosticAllowed, it, current.generation, current.mode) }
        val change = current.changeMode(current.generation, action)
        if (change == null) {
            ModeDiagnostics.event(diagnosticAllowed, ModeTrace.REJECT, current.generation, current.mode)
            return
        }
        autoShift = false
        screen = screen.copy(session = change.session)
        if (trace != null) ModeDiagnostics.event(diagnosticAllowed, ModeTrace.APPLIED, current.generation, change.session.mode)
        change.usage?.takeIf { explicit }?.let {
            recordUsage(it)
            ModeDiagnostics.event(diagnosticAllowed && valid(current.generation), ModeTrace.USAGE_DONE, current.generation, change.session.mode)
        }
    }

    private val handler = object : KeyboardHandler {
        override fun key(key: KeyBox, touch: SwipePoint?) {
            if (!editable) return
            if (screen.note != null) screen = screen.copy(note = null)
            if (screen.panel == Panel.EMOJI_SEARCH && search(key)) return
            when (key.kind) {
                KeyKind.LETTER -> letter(session.mode.character(key.id[0]), touch)
                KeyKind.DIGIT, KeyKind.SYMBOL, KeyKind.PUNCTUATION -> character(key.id)
                KeyKind.SPACE -> {
                    typing.space(SystemClock.uptimeMillis())
                    if (session.mode.symbols) changeMode(SessionModeAction.SYMBOLS, explicit = false)
                    settle()
                }
                KeyKind.DELETE -> delete()
                KeyKind.SHIFT -> changeMode(SessionModeAction.SHIFT)
                KeyKind.MODE -> { changeMode(SessionModeAction.SYMBOLS); settle() }
                KeyKind.EMOJI -> panel(Panel.EMOJI)
                KeyKind.ACTION -> action()
            }
        }

        override fun capsLock() { if (editable) changeMode(SessionModeAction.CAPS_LOCK) }

        override fun character(text: String) = letter(text, null)

        private fun letter(text: String, touch: SwipePoint?) {
            if (!editable) return
            if (typing.character(text, touch) && session.mode.letterCase == LetterCase.SHIFT) changeMode(SessionModeAction.CHARACTER_COMMITTED)
            settle()
        }

        override fun swipe(path: List<SwipePoint>, layout: SwipeLayout): Boolean {
            if (!editable) return false
            val decoder = TypingData.decoder ?: return false
            decoder.layout = layout
            typing.decoder = decoder
            typing.words = TypingData.words
            val casing = when (session.mode.letterCase) {
                LetterCase.LOWER -> Casing.AS_LISTED; LetterCase.SHIFT -> Casing.CAPITAL; LetterCase.CAPS_LOCK -> Casing.UPPER
            }
            val done = typing.swipe(path, casing)
            if (done && session.mode.letterCase == LetterCase.SHIFT) changeMode(SessionModeAction.CHARACTER_COMMITTED)
            settle()
            return done
        }

        override fun moveCursor(steps: Int) { if (editable) { typing.moveCursor(steps); settle() } }
        override fun deleteWords(count: Int) { if (editable) { typing.deleteWords(count); settle() } }
        override fun endDeleteWords() = typing.endDeleteWords()
        override fun choose(index: Int, generation: Long, expected: com.goreecloud.keyboard.live.Strip) {
            if (editable && valid(generation) && screen.panel == Panel.NONE) { typing.choose(index, expected); settle() }
        }

        override fun keepGrammar(generation: Long, expected: com.goreecloud.keyboard.live.Strip) {
            if (valid(generation) && expected == screen.strip) screen = screen.copy(kept = expected.chips.firstOrNull()?.original)
        }

        override fun tool(tool: Tool) {
            if (!session.active || session.policy.privateField && tool != Tool.SETTINGS) return
            when (tool) {
                Tool.COPIED -> panel(Panel.SAVED)
                Tool.EDIT -> panel(Panel.EDIT)
                Tool.EMOJI -> panel(Panel.EMOJI)
                Tool.SNIPPETS -> panel(Panel.SNIPPETS)
                Tool.UNDO, Tool.REDO -> if (editable) currentInputConnection?.let {
                    val redo = if (tool == Tool.REDO) KeyEvent.META_SHIFT_ON or KeyEvent.META_SHIFT_LEFT_ON else 0
                    press(it, KeyEvent.KEYCODE_Z, KeyEvent.META_CTRL_ON or KeyEvent.META_CTRL_LEFT_ON or redo)
                    typing.edited(); settle()
                }
                Tool.MY_WORDS -> open(Page.MY_WORDS)
                Tool.SIZE -> open(Page.SIZE)
                Tool.THEMES -> open(Page.LOOK)
                Tool.ASK_AI, Tool.TRANSLATE -> write(tool == Tool.TRANSLATE)
                Tool.SETTINGS -> open(Page.HOME)
                Tool.SPEAK -> speak()
                Tool.SEARCH -> search()
                Tool.GRAMMAR, Tool.SWIPE, Tool.NUMBERS, Tool.ONE_HAND, Tool.FLOATING, Tool.PRIVATE -> {
                    KeyboardSettings.change { flip(tool, it) }
                    if (tool == Tool.GRAMMAR || tool == Tool.SWIPE) {
                        val rules = typingRules(inputType, session.policy, KeyboardSettings.choices)
                        screen = screen.copy(helps = rules.swipe); typing.start(rules); settle()
                    }
                    if (tool == Tool.FLOATING) panel(Panel.NONE)
                }
            }
        }

        /** Opens the panel with the marked words, or with what stands before the cursor. Nothing is sent yet. */
        private fun write(translate: Boolean) {
            if (!editable || session.policy.layout != Layout.TEXT) return
            val connection = currentInputConnection ?: return
            val marked = if (selected) connection.getSelectedText(0)?.toString().orEmpty() else ""
            val text = marked.ifEmpty { connection.getTextBeforeCursor(OnlineRules.MAX_TEXT, 0)?.toString().orEmpty() }
            secure(true)
            screen = screen.copy(panel = Panel.AI, note = null, ai = AiScreen(text.take(OnlineRules.MAX_TEXT), translate, marked.isNotEmpty()))
        }

        override fun ask(wish: String) {
            val ai = screen.ai ?: return
            val choices = KeyboardSettings.choices
            if (!editable || session.policy.privateField || ai.text.isBlank()) return
            val mine = session.generation
            fun show(change: (AiScreen) -> AiScreen) { if (valid(mine) && screen.panel == Panel.AI) screen.ai?.let { screen = screen.copy(ai = change(it)) } }
            val blank = ai.copy(chosen = wish, answer = "", busy = true, problem = null, by = null, explains = wish == MEANING)
            if (wish == MEANING) {
                val word = OnlineRules.word(ai.text) ?: return
                if (!OnlineRules.mayLookUp(choices)) return
                screen = screen.copy(ai = blank)
                Online.meaning(word) { answer, problem -> show { it.copy(answer = answer.orEmpty(), problem = problem, busy = false, by = "Wiktionary".takeIf { answer != null }) } }
                return
            }
            val access = Online.access?.takeIf { it.ready } ?: return
            if (!(if (ai.translate) OnlineRules.mayTranslate(choices) else OnlineRules.mayWrite(choices))) return
            val order = OnlineRules.order(if (ai.translate) null else AiWay.entries.find { it.label == wish } ?: return, if (ai.translate) AiLanguage.entries.find { it.label == wish } ?: return else null)
            screen = screen.copy(ai = blank)
            Online.ask(access, order, ai.text.trim(), { part -> show { it.copy(answer = part) } }) { answer, problem ->
                show { it.copy(answer = answer.orEmpty(), problem = problem, busy = false, by = (if (access.use == Answerer.SERVER) "your GoreeCloud AI server" else "OpenRouter").takeIf { answer != null }) }
            }
        }

        override fun stopAsking() { Online.stop(); screen = screen.copy(ai = screen.ai?.copy(busy = false, answer = "", chosen = null)) }

        override fun useAnswer() {
            val ai = screen.ai ?: return
            if (!editable || ai.busy || ai.answer.isEmpty() || ai.explains) return
            val connection = currentInputConnection ?: return
            // The text box must still hold what was asked about. Otherwise nothing is replaced.
            val done = if (ai.marked) selected && connection.getSelectedText(0)?.toString()?.take(OnlineRules.MAX_TEXT) == ai.text && connection.commitText(ai.answer, 1).also { typing.edited() }
                else typing.replace(ai.text, ai.answer)
            if (done) panel(Panel.NONE) else note("The text has changed, so nothing was replaced.")
        }

        /** Keyboard has no microphone. The phone's own voice typing takes over and comes back when it is done. */
        private fun speak() {
            val manager = getSystemService(InputMethodManager::class.java)
            val voice = manager.enabledInputMethodList.filter { it.packageName != packageName }.firstNotNullOfOrNull { method ->
                manager.getEnabledInputMethodSubtypeList(method, true).firstOrNull { it.mode == "voice" }?.let { method to it }
            }
            if (voice == null) note("No voice typing is turned on in this phone's keyboard settings.")
            else runCatching { switchInputMethod(voice.first.id, voice.second) }.onFailure { note("Voice typing did not open.") }
        }

        /** The browser searches, only now and only for the words that are marked. */
        private fun search() {
            val words = if (selected) currentInputConnection?.getSelectedText(0)?.toString()?.take(200).orEmpty().trim() else ""
            if (words.isEmpty()) note("Select the words to search for first.")
            else go(Intent(Intent.ACTION_WEB_SEARCH).putExtra(SearchManager.QUERY, words), "No app can search the web.")
        }

        private fun go(intent: Intent, problem: String) {
            try { startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (_: Exception) { note(problem) }
        }

        override fun open(page: Page) { startActivity(pageIntent(page)) }
        private fun pageIntent(page: Page) = Intent(this@KeyboardService, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK).putExtra("page", page.name.lowercase())

        override fun clip(clip: PanelClip) { screen = screen.copy(panel = Panel.CLIP, clip = clip.id, joining = null) }
        override fun recolor(clip: PanelClip, color: ClipColor) { changeClips { it.color(clip.id, color) } }
        override fun clearUnpinned() { changeClips { it.clearUnpinned() } }
        override fun join(target: PanelClip) {
            val from = screen.joining ?: return
            val done = changeClips { it.join(from, target.id) }
            screen = screen.copy(joining = null)
            if (!done) note("Together they are too long.")
        }
        override fun write(text: String) { if (editable) { typing.character(text); panel(Panel.NONE) } }

        override fun act(action: ClipAction, clip: PanelClip) {
            when (action) {
                ClipAction.PIN -> changeClips { it.pin(clip.id, !clip.pinned, System.currentTimeMillis()) }
                ClipAction.DELETE -> { changeClips { it.remove(clip.id) }; panel(Panel.SAVED) }
                ClipAction.JOIN -> screen = screen.copy(panel = Panel.SAVED, joining = clip.id, clip = null)
                ClipAction.EDIT -> startActivity(pageIntent(Page.SAVED).putExtra("item", clip.id))
                ClipAction.SNIPPET -> startActivity(pageIntent(Page.SNIPPETS).putExtra("item", clip.id))
                ClipAction.COPY -> { clipboard.setPrimaryClip(ClipData.newPlainText("Keyboard", clip.text)); note("Copied") }
                ClipAction.SHARE -> go(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, clip.text), null), "Nothing on this phone can take it.")
                ClipAction.OPEN -> {
                    val text = clip.text.trim()
                    val intent = when {
                        ClipColor.of(text) == ClipColor.BLUE -> Intent(Intent.ACTION_VIEW, Uri.parse(if ("://" in text) text else "https://$text")).addCategory(Intent.CATEGORY_BROWSABLE)
                        ClipColor.of(text) == ClipColor.GREEN && '@' in text -> Intent(Intent.ACTION_SENDTO, Uri.fromParts("mailto", text, null))
                        // The dialer only shows the number. Nothing is called by itself.
                        ClipColor.of(text) == ClipColor.GREEN -> Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", text, null))
                        else -> Intent(Intent.ACTION_WEB_SEARCH).putExtra(SearchManager.QUERY, text.take(200))
                    }
                    go(intent, "No app can open it.")
                }
            }
        }

        override fun area(place: Rect?) { if (floating != place) { floating = place; view?.requestLayout() } }

        override fun edit(generation: Long, tool: EditorTool) {
            if (!valid(generation) || !editable || session.policy.privateField || session.policy.layout != Layout.TEXT ||
                screen.panel != Panel.EDIT) return
            val connection = currentInputConnection ?: return
            when (tool) {
                EditorTool.LETTERS -> { panel(Panel.NONE); return }
                EditorTool.SELECT -> { screen = screen.copy(selecting = !screen.selecting); return }
                EditorTool.SPACE -> { typing.space(SystemClock.uptimeMillis()); stopSelecting(); settle(); return }
                EditorTool.DELETE -> { stopSelecting(); delete(); return }
                EditorTool.ACTION -> { stopSelecting(); this@KeyboardService.action(); return }
                EditorTool.SELECT_ALL -> { connection.performContextMenuAction(android.R.id.selectAll); screen = screen.copy(selecting = true) }
                EditorTool.CUT -> if (selected) { connection.performContextMenuAction(android.R.id.cut); stopSelecting() }
                EditorTool.COPY -> if (selected) connection.performContextMenuAction(android.R.id.copy)
                // Android's clipboard is read only here, by the text box itself, and only when the person asks.
                EditorTool.PASTE -> { connection.performContextMenuAction(android.R.id.paste); stopSelecting() }
                EditorTool.UNDO -> { press(connection, KeyEvent.KEYCODE_Z, KeyEvent.META_CTRL_ON or KeyEvent.META_CTRL_LEFT_ON); stopSelecting() }
                else -> arrow(connection, tool)
            }
            typing.edited()
            settle()
        }

        override fun panel(panel: Panel) {
            if (!session.active || session.policy.privateField && panel != Panel.NONE) return
            Online.stop()
            secure(panel == Panel.SAVED || panel == Panel.SNIPPETS)
            screen = screen.copy(panel = panel, query = "", saved = SavedState.Loading, clip = null, ai = null, joining = null, note = null, selecting = false)
            when (panel) {
                Panel.EMOJI, Panel.EMOJI_SEARCH -> {
                    if (screen.recent.isEmpty()) screen = screen.copy(recent = RecentEmoji.decode(recentStore.getString("recent", null)))
                    if (screen.emoji == null) screen = screen.copy(emoji = loadEmoji())
                }
                Panel.SAVED -> screen = screen.copy(saved = loadSaved())
                else -> settle()
            }
        }

        override fun emoji(text: String) {
            if (!editable) return
            typing.character(text)
            if (KeyboardSettings.choices.privately) { settle(); return }
            val recent = RecentEmoji.add(screen.recent, text)
            recentStore.edit().putString("recent", RecentEmoji.encode(recent)).apply()
            screen = screen.copy(recent = recent)
            settle()
        }

        override fun paste(clip: PanelClip) { if (editable) { typing.character(clip.text); settle() } }
        override fun switchKeyboard() { getSystemService(InputMethodManager::class.java).showInputMethodPicker() }
    }

    private fun stopSelecting() { screen = screen.copy(selecting = false) }

    /**
     * The text box moves its own cursor, so lines, emoji and right-to-left text behave as everywhere in that app.
     * An arrow is not sent when the cursor cannot move: the app could take it as "go to the next box".
     */
    private fun arrow(connection: InputConnection, tool: EditorTool) {
        val back = tool == EditorTool.LEFT || tool == EditorTool.UP || tool == EditorTool.WORD_LEFT || tool == EditorTool.LINE_START
        if (!selected && (if (back) connection.getTextBeforeCursor(1, 0) else connection.getTextAfterCursor(1, 0)).isNullOrEmpty()) return
        val code = when (tool) {
            EditorTool.LEFT, EditorTool.WORD_LEFT -> KeyEvent.KEYCODE_DPAD_LEFT
            EditorTool.RIGHT, EditorTool.WORD_RIGHT -> KeyEvent.KEYCODE_DPAD_RIGHT
            EditorTool.UP -> KeyEvent.KEYCODE_DPAD_UP
            EditorTool.DOWN -> KeyEvent.KEYCODE_DPAD_DOWN
            EditorTool.LINE_START -> KeyEvent.KEYCODE_MOVE_HOME
            else -> KeyEvent.KEYCODE_MOVE_END
        }
        val word = if (tool == EditorTool.WORD_LEFT || tool == EditorTool.WORD_RIGHT) KeyEvent.META_CTRL_ON or KeyEvent.META_CTRL_LEFT_ON else 0
        if (!screen.selecting) return press(connection, code, word)
        // Android's own text boxes look at the held key, others at the flag of the arrow.
        val shift = KeyEvent.META_SHIFT_ON or KeyEvent.META_SHIFT_LEFT_ON
        send(connection, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_SHIFT_LEFT, shift)
        press(connection, code, word or shift)
        send(connection, KeyEvent.ACTION_UP, KeyEvent.KEYCODE_SHIFT_LEFT, 0)
    }

    private fun press(connection: InputConnection, code: Int, meta: Int) {
        send(connection, KeyEvent.ACTION_DOWN, code, meta)
        send(connection, KeyEvent.ACTION_UP, code, meta)
    }

    private fun send(connection: InputConnection, action: Int, code: Int, meta: Int) {
        val now = SystemClock.uptimeMillis()
        connection.sendKeyEvent(KeyEvent(now, now, action, code, 0, meta, KeyCharacterMap.VIRTUAL_KEYBOARD, 0,
            KeyEvent.FLAG_SOFT_KEYBOARD or KeyEvent.FLAG_KEEP_TOUCH_MODE))
    }

    /** Keys go to the emoji search instead of the text box. False for keys that keep their usual meaning. */
    private fun search(key: KeyBox): Boolean {
        val query = when (key.kind) {
            KeyKind.LETTER -> screen.query + key.id
            KeyKind.SPACE -> screen.query + " "
            KeyKind.DELETE -> screen.query.dropLast(1)
            KeyKind.ACTION -> { handler.panel(Panel.NONE); return true }
            KeyKind.SHIFT, KeyKind.MODE, KeyKind.EMOJI -> return true
            else -> screen.query
        }
        screen = screen.copy(query = query.trimStart().take(24))
        return true
    }

    private fun loadEmoji(): EmojiCatalog? = runCatching {
        val paint = Paint()
        assets.open(EmojiCatalog.ASSET).use { EmojiCatalog.read(it, paint::hasGlyph) }
    }.getOrNull()

    private fun loadSaved(): SavedState = if (getSystemService(KeyguardManager::class.java).isKeyguardLocked) SavedState.Locked else try {
        val items = ClipboardStore(this).load().active(System.currentTimeMillis()).items
        SavedState.Ready(items.sortedByDescending { it.pinned }.map { PanelClip(it.id, it.text, it.color, it.pinned, it.expiresAt) })
    } catch (_: Exception) { SavedState.Unavailable }

    /** Saved items can be personal, so screenshots and screen recordings leave them out. */
    private fun secure(on: Boolean) {
        window?.window?.let {
            if (on) it.addFlags(WindowManager.LayoutParams.FLAG_SECURE) else it.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
    }

    private fun delete() {
        val connection = currentInputConnection ?: return
        if (selected) {
            if (connection.commitText("", 1)) selected = false
            typing.edited()
        } else if (!typing.undo() && !typing.deleteOne()) {
            if (!connection.deleteSurroundingTextInCodePoints(1, 0)) sendDownUpKeyEvents(KeyEvent.KEYCODE_DEL)
            typing.edited()
        }
        settle()
    }

    private fun action() {
        val connection = currentInputConnection ?: return
        val requested = session.policy.action
        if (requested != null) connection.performEditorAction(requested)
        else if (session.policy.layout == Layout.TEXT) connection.commitText("\n", 1)
        else sendDownUpKeyEvents(KeyEvent.KEYCODE_ENTER)
        typing.edited()
        settle()
    }

    override fun onDestroy() {
        later.removeCallbacks(due)
        later.removeCallbacks(unnote)
        runCatching { clipboard.removePrimaryClipChangedListener(copied) }
        runCatching { unregisterReceiver(awake) }
        end()
        view?.disposeComposition()
        view = null
        lifecycleRegistry.currentState = Lifecycle.State.DESTROYED
        store.clear()
        super.onDestroy()
    }

    private companion object {
        const val CAPITALS = InputType.TYPE_TEXT_FLAG_CAP_SENTENCES or InputType.TYPE_TEXT_FLAG_CAP_WORDS or
            InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS
    }
}
