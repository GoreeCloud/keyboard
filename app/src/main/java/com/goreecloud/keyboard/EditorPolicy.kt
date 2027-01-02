package com.goreecloud.keyboard

import android.text.InputType
import android.view.inputmethod.EditorInfo

/** Pure metadata policy: no surrounding text, clipboard, persistence, or network access. */
internal enum class Layout { TEXT, NUMBER, PHONE, DATE, UNSUPPORTED }
internal data class EditorPolicy(
    val layout: Layout,
    val privateField: Boolean,
    val action: Int?,
    val actionLabel: String,
    val decimal: Boolean = false,
    val signed: Boolean = false,
    val explicitPaste: Boolean = false,
) {
    // Only ordinary text is eligible; exclude unknown, private and specialized editors.
    fun allowsUsageAnalytics(inputType: Int): Boolean = layout == Layout.TEXT && !privateField &&
        (inputType and InputType.TYPE_MASK_VARIATION) == InputType.TYPE_TEXT_VARIATION_NORMAL

    companion object {
        fun from(type: Int, options: Int, customActionId: Int = 0, hasCustomLabel: Boolean = false, privateImeOptions: String? = null): EditorPolicy {
            val cls = type and InputType.TYPE_MASK_CLASS
            val variation = type and InputType.TYPE_MASK_VARIATION
            val layout = when (cls) {
                InputType.TYPE_CLASS_TEXT -> Layout.TEXT
                InputType.TYPE_CLASS_NUMBER -> Layout.NUMBER
                InputType.TYPE_CLASS_PHONE -> Layout.PHONE
                InputType.TYPE_CLASS_DATETIME -> Layout.DATE
                else -> Layout.UNSUPPORTED
            }
            val password = (cls == InputType.TYPE_CLASS_TEXT && variation in setOf(
                InputType.TYPE_TEXT_VARIATION_PASSWORD,
                InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD,
                InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD
            )) || (cls == InputType.TYPE_CLASS_NUMBER && variation == InputType.TYPE_NUMBER_VARIATION_PASSWORD)
            val privateField = password || layout == Layout.UNSUPPORTED ||
                (options and EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING != 0)
            val noAction = options and EditorInfo.IME_FLAG_NO_ENTER_ACTION != 0
            val standard = options and EditorInfo.IME_MASK_ACTION
            val action = when {
                noAction -> null
                hasCustomLabel && customActionId != 0 -> customActionId
                standard in setOf(EditorInfo.IME_ACTION_GO, EditorInfo.IME_ACTION_SEARCH, EditorInfo.IME_ACTION_SEND,
                    EditorInfo.IME_ACTION_NEXT, EditorInfo.IME_ACTION_DONE, EditorInfo.IME_ACTION_PREVIOUS) -> standard
                else -> null
            }
            val label = if (hasCustomLabel && action == customActionId) "Action" else when (action) {
                EditorInfo.IME_ACTION_GO -> "Go"
                EditorInfo.IME_ACTION_SEARCH -> "Search"
                EditorInfo.IME_ACTION_SEND -> "Send"
                EditorInfo.IME_ACTION_NEXT -> "Next"
                EditorInfo.IME_ACTION_DONE -> "Done"
                EditorInfo.IME_ACTION_PREVIOUS -> "Previous"
                else -> "Enter"
            }
            return EditorPolicy(layout, privateField, action, label,
                cls == InputType.TYPE_CLASS_NUMBER && type and InputType.TYPE_NUMBER_FLAG_DECIMAL != 0,
                cls == InputType.TYPE_CLASS_NUMBER && type and InputType.TYPE_NUMBER_FLAG_SIGNED != 0,
                privateField && layout == Layout.TEXT &&
                    options and EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING != 0 &&
                    privateImeOptions == "com.goreecloud.keyboard.EXPLICIT_PASTE_V1")
        }
    }
}
