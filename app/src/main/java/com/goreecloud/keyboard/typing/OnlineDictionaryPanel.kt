package com.goreecloud.keyboard.typing

import android.app.Activity
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import com.goreecloud.keyboard.MainButton
import com.goreecloud.keyboard.PanelText
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.semantics

/** The browser handles all connectivity. Only an explicit confirmed term leaves the activity. */
internal class OnlineDictionaryPanel(
    private val activity: Activity,
    private val foreground: () -> Boolean,
) {
    private val lookup = OnlineDictionaryLookup(foreground)
    private var enabled by mutableStateOf(false)
    private var provider by mutableStateOf(OnlineDictionary.WIKTIONARY)
    private var draft by mutableStateOf(lookup.editTerm(""))
    private var offer by mutableStateOf<OnlineDictionaryLookup.Offer?>(null)
    private var status by mutableStateOf("")

    fun close() {
        lookup.close()
        enabled = false
        draft = lookup.editTerm("")
        offer = null
        status = ""
        provider = OnlineDictionary.WIKTIONARY
    }

    private fun invalidate() {
        lookup.invalidate()
        offer = null
        status = ""
    }

    private fun launch(confirmed: OnlineDictionaryLookup.Offer) {
        if (offer !== confirmed) return
        val url = lookup.consume(confirmed, provider, draft.term, explicit = true)
        close()
        if (url == null) return
        try {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url.toASCIIString()))
                .addCategory(Intent.CATEGORY_BROWSABLE)
            // Never attach editor context, clipboard content, referrer, account or device ID.
            activity.startActivity(Intent.createChooser(intent, "Open online dictionary"))
        } catch (_: Exception) {
            status = "No available browser or reference app. Nothing was retried."
        }
    }

    @Composable fun Panel() {
        PanelText("Look up one word in your browser. This is off until you turn it on, and closes when you leave.")
        Row(Modifier.fillMaxWidth(), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            Text("Enable online lookup for this visit", Modifier.weight(1f).clearAndSetSemantics { })
            Switch(checked = enabled,
                modifier = Modifier.semantics { contentDescription = "Enable online lookup for this visit" },
                onCheckedChange = {
                if (it) { lookup.setEnabled(true); enabled = lookup.enabled }
                else close()
            })
        }
        if (enabled) {
            PanelText("Choose a reference")
            OnlineDictionary.entries.forEach { option ->
                Row(Modifier.fillMaxWidth(), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                    RadioButton(selected = provider == option, onClick = {
                        provider = option; invalidate()
                    })
                    Text(option.label, Modifier.weight(1f))
                }
            }
            OutlinedTextField(draft.term, {
                draft = lookup.editTerm(it)
                offer = null
                status = ""
            }, Modifier.fillMaxWidth().semantics { contentDescription = "Dictionary lookup term" }, singleLine = true,
                isError = draft.rejectedForLength,
                label = { Text("Enter a lookup term") },
                supportingText = {
                    if (draft.rejectedForLength)
                        Text("Term too long. Nothing retained. Enter a shorter term (maximum 64 UTF-16 units).")
                })
            PanelText("Only the confirmed term is sent to the selected site by your browser. The site and browser may retain it. Never enter passwords, codes or private information.")
            OutlinedButton(enabled = !draft.rejectedForLength && OnlineDictionaryLookup.validTerm(draft.term) != null,
                modifier = Modifier.semantics { contentDescription = "Review online dictionary term" },
                onClick = { offer = lookup.request(provider, draft.term, explicit = true) }) {
                Text("Review online lookup")
            }
            offer?.let { pending ->
                PanelText("Look up: ${pending.term}")
                PanelText("Destination: ${pending.provider.host}")
                MainButton("Open confirmed lookup") { launch(pending) }
                TextButton(onClick = { invalidate() }) { Text("Cancel online lookup") }
            }
        }
        if (status.isNotEmpty()) PanelText(status, strong = true)
    }
}
