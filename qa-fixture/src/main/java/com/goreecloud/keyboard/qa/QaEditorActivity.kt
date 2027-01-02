package com.goreecloud.keyboard.qa

import android.app.Activity
import android.os.Bundle
import android.text.InputType
import android.text.TextWatcher
import android.text.Editable
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView

/** Standalone synthetic editor, not a shipped keyboard feature. */
class QaEditorActivity : Activity() {
    val fields = linkedMapOf<String, EditText>()
    lateinit var status: TextView
        private set

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setTurnScreenOn(true)
        window.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        val density = resources.displayMetrics.density
        fun dp(n: Int) = (density * n).toInt()
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(12), dp(12), dp(8))
            isFocusableInTouchMode = true
            setOnApplyWindowInsetsListener { view, insets ->
                @Suppress("DEPRECATION")
                view.setPadding(dp(12), insets.systemWindowInsetTop + dp(8), dp(12), dp(8))
                insets
            }
        }
        status = TextView(this).apply {
            text = "QA status: ready"
            setTextSize(16f)
        }
        root.addView(status)
        fun field(name: String, type: Int, options: Int): EditText =
            EditText(this).apply {
                hint = name
                contentDescription = name
                setSingleLine(true)
                inputType = type
                imeOptions = options
                isSaveEnabled = false
                importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO
                root.addView(this, LinearLayout.LayoutParams(-1, dp(52)))
                fields[name] = this
            }
        val plain = field("QA plain editor", InputType.TYPE_CLASS_TEXT, EditorInfo.IME_ACTION_NEXT)
        plain.setOnEditorActionListener { _, action, _ ->
            if (action == EditorInfo.IME_ACTION_NEXT) {
                status.text = "QA status: Next delivered"
                true
            } else false
        }
        val password = field("QA password editor",
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD, EditorInfo.IME_ACTION_DONE)
        password.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                status.text = "QA password length: ${s?.length ?: 0}"
            }
            override fun afterTextChanged(s: Editable?) = Unit
        })
        field("QA numeric editor", InputType.TYPE_CLASS_NUMBER, EditorInfo.IME_ACTION_DONE)
        field("QA no-learning editor", InputType.TYPE_CLASS_TEXT,
            EditorInfo.IME_ACTION_DONE or EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING)
        field("QA rhythm editor", InputType.TYPE_CLASS_TEXT, EditorInfo.IME_ACTION_DONE).apply {
            privateImeOptions = "com.goreecloud.keyboard.qa.RHYTHM_TEST_V1"
            setText(" ")
            setSelection(0)
        }
        setContentView(root)
        root.requestFocus()
    }
}
