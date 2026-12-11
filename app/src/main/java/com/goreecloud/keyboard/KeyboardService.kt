package com.goreecloud.keyboard

import android.content.Intent
import com.goreecloud.keyboard.typing.SuggestionScope
import android.inputmethodservice.InputMethodService
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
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

class KeyboardService : InputMethodService(), LifecycleOwner, ViewModelStoreOwner, SavedStateRegistryOwner {
    private val lifecycleRegistry = LifecycleRegistry(this)
    private val store = ViewModelStore()
    private val saved = SavedStateRegistryController.create(this)
    override val lifecycle: Lifecycle get() = lifecycleRegistry
    override val viewModelStore: ViewModelStore get() = store
    override val savedStateRegistry: SavedStateRegistry get() = saved.savedStateRegistry

    private var sequence = 0L
    private val session = mutableStateOf(Session(0, EditorPolicy.from(0, 0), false))
    private var selected = false
    private var diagnosticAllowed = false
    private var view: ComposeView? = null
    private val rhythm = RhythmExperiment(this) {
        val s = session.value
        if (s.active && !s.policy.privateField) currentInputConnection?.let {
            SuggestionScope(it, s.generation)
        } else null
    }

    override fun onCreate() {
        super.onCreate()
        saved.performAttach()
        saved.performRestore(null)
        lifecycleRegistry.currentState = Lifecycle.State.RESUMED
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
                KeyboardTheme {
                    val s = session.value
                    if (rhythm.eligible) {
                        rhythm.Panel(s.generation) { if (valid(s.generation)) requestHideSelf(0) }
                    } else KeyboardSurface(s, onText = { value -> insert(s.generation, value) },
                        onDelete = { delete(s.generation) }, onAction = { action(s.generation) },
                        onSettings = { if (valid(s.generation)) openSettings() },
                        onSwitch = { if (valid(s.generation)) getSystemService(InputMethodManager::class.java).showInputMethodPicker() },
                        onHide = { if (valid(s.generation)) requestHideSelf(0) },
                        onCharacter = { c, expected -> insertCharacter(s.generation, expected, c) },
                        onMode = { expected, action -> changeMode(s.generation, expected, action) })
                    SideEffect {
                        ModeDiagnostics.event(diagnosticAllowed && session.value == s,
                            ModeTrace.RENDER, s.generation, s.mode)
                    }
                }
            }
        }
    }
    override fun onEvaluateFullscreenMode() = false

    private fun begin(info: EditorInfo?) {
        sequence++
        selected = info != null && info.initialSelStart >= 0 && info.initialSelEnd >= 0 &&
            info.initialSelStart != info.initialSelEnd
        val type = info?.inputType ?: 0
        val policy = EditorPolicy.from(type, info?.imeOptions ?: 0,
            info?.actionId ?: 0, !info?.actionLabel.isNullOrEmpty())
        val analyticsAllowed = info != null && policy.allowsUsageAnalytics(type)
        diagnosticAllowed = ModeDiagnostics.allowed(info) && !policy.privateField
        session.value = Session(sequence, policy, info != null, analyticsAllowed)
        rhythm.configure(info, sequence)
        ModeDiagnostics.event(diagnosticAllowed, ModeTrace.BEGIN, sequence, session.value.mode)
    }
    private fun end() {
        rhythm.stop()
        ModeDiagnostics.event(diagnosticAllowed, ModeTrace.END, sequence, session.value.mode)
        diagnosticAllowed = false
        sequence++
        selected = false
        session.value = Session(sequence, EditorPolicy.from(0, 0), false)
    }
    override fun onStartInput(attribute: EditorInfo?, restarting: Boolean) {
        super.onStartInput(attribute, restarting)
        begin(attribute)
    }
    override fun onStartInputView(info: EditorInfo?, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        begin(info)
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
        rhythm.selection(oldSelStart, oldSelEnd, newSelStart, newSelEnd, candidatesStart, candidatesEnd)
    }
    private fun valid(generation: Long): Boolean = session.value.active && session.value.generation == generation
    private fun editable(generation: Long): Boolean = !rhythm.eligible && valid(generation) && session.value.policy.layout != Layout.UNSUPPORTED
    private fun recordUsage(generation: Long, feature: UsageFeature) {
        if (!valid(generation) || !session.value.analyticsAllowed || currentInputConnection == null) return
        KeyboardAnalytics.ledger(this).record(feature, permitted = true)
    }
    private fun changeMode(generation: Long, expected: KeyboardMode, action: SessionModeAction) {
        if (rhythm.eligible) return
        val current = session.value
        val trace = when (action) {
            SessionModeAction.SHIFT -> ModeTrace.SHIFT_REQUEST
            SessionModeAction.CAPS_LOCK -> ModeTrace.CAPS_REQUEST
            SessionModeAction.SYMBOLS -> ModeTrace.SYMBOLS_REQUEST
            SessionModeAction.CHARACTER_COMMITTED -> return
        }
        ModeDiagnostics.event(diagnosticAllowed, trace, current.generation, current.mode)
        if (current.mode != expected) {
            ModeDiagnostics.event(diagnosticAllowed, ModeTrace.REJECT, current.generation, current.mode)
            return
        }
        val change = current.changeMode(generation, action)
        if (change == null) {
            ModeDiagnostics.event(diagnosticAllowed, ModeTrace.REJECT, current.generation, current.mode)
            return
        }
        session.value = change.session
        ModeDiagnostics.event(diagnosticAllowed, ModeTrace.APPLIED, current.generation, change.session.mode)
        change.usage?.let {
            recordUsage(generation, it)
            ModeDiagnostics.event(diagnosticAllowed && valid(generation),
                ModeTrace.USAGE_DONE, generation, change.session.mode)
        }
    }
    private fun insertCharacter(generation: Long, expected: KeyboardMode, c: Char) {
        if (rhythm.eligible) return
        val current = session.value
        val text = current.characterFor(generation, expected, c) ?: return
        if (currentInputConnection?.commitText(text, 1) == true) {
            selected = false
            // Never mutate a replacement session if the IPC triggered a lifecycle transition.
            val latest = session.value
            if (latest == current) {
                latest.changeMode(generation, SessionModeAction.CHARACTER_COMMITTED)?.let {
                    session.value = it.session
                }
            }
        }
    }
    private fun insert(generation: Long, text: String) {
        if (!editable(generation)) return
        if (currentInputConnection?.commitText(text, 1) == true) selected = false
    }
    private fun delete(generation: Long) {
        if (!editable(generation)) return
        val connection = currentInputConnection ?: return
        if (selected) {
            if (connection.commitText("", 1)) selected = false
        } else if (!connection.deleteSurroundingTextInCodePoints(1, 0)) {
            sendDownUpKeyEvents(KeyEvent.KEYCODE_DEL)
        }
    }
    private fun action(generation: Long) {
        if (!editable(generation)) return
        val connection = currentInputConnection ?: return
        val requested = session.value.policy.action
        if (requested != null) connection.performEditorAction(requested)
        else if (session.value.policy.layout == Layout.TEXT) connection.commitText("\n", 1)
        else sendDownUpKeyEvents(KeyEvent.KEYCODE_ENTER)
    }
    private fun openSettings() {
        startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
    override fun onDestroy() {
        end()
        view?.disposeComposition()
        view = null
        lifecycleRegistry.currentState = Lifecycle.State.DESTROYED
        store.clear()
        super.onDestroy()
    }
}
