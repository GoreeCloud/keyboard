package com.goreecloud.keyboard

import android.content.Intent
import android.inputmethodservice.InputMethodService
import android.text.InputType
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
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

internal data class Session(val generation: Long, val policy: EditorPolicy, val active: Boolean, val analyticsAllowed: Boolean = false)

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
    private var view: ComposeView? = null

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
                    KeyboardSurface(s, onText = { value -> insert(s.generation, value) },
                        onDelete = { delete(s.generation) }, onAction = { action(s.generation) },
                        onSettings = { if (valid(s.generation)) openSettings() },
                        onSwitch = { if (valid(s.generation)) getSystemService(InputMethodManager::class.java).showInputMethodPicker() },
                        onHide = { if (valid(s.generation)) requestHideSelf(0) },
                        onUsage = { feature -> recordUsage(s.generation, feature) })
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
        val analyticsAllowed = info != null && policy.layout == Layout.TEXT && !policy.privateField &&
            (type and InputType.TYPE_MASK_VARIATION) == InputType.TYPE_TEXT_VARIATION_NORMAL
        session.value = Session(sequence, policy, info != null, analyticsAllowed)
    }
    private fun end() {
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
    }
    private fun valid(generation: Long): Boolean = session.value.active && session.value.generation == generation
    private fun editable(generation: Long): Boolean = valid(generation) && session.value.policy.layout != Layout.UNSUPPORTED
    private fun recordUsage(generation: Long, feature: UsageFeature) {
        if (!valid(generation) || !session.value.analyticsAllowed || currentInputConnection == null) return
        KeyboardAnalytics.ledger(this).record(feature, permitted = true)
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
