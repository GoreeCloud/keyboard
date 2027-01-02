package com.goreecloud.keyboard

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.goreecloud.keyboard.online.Answerer
import com.goreecloud.keyboard.online.Online
import com.goreecloud.keyboard.online.OnlineAccess
import com.goreecloud.keyboard.online.OnlineRules
import com.goreecloud.keyboard.settings.KeyboardSettings
import com.goreecloud.keyboard.surface.Glyph

/** Internet and AI, in the order of the approved drawing. Nothing is filled in beforehand and nothing is on at first. */
@Composable internal fun OnlinePage(context: Context, back: () -> Unit, open: (Page) -> Unit) {
    val colors = LocalKeyboardColors.current
    val c = KeyboardSettings.choices
    var editing by remember { mutableStateOf<Answerer?>(null) }
    var status by remember { mutableStateOf("") }
    fun set(change: (com.goreecloud.keyboard.settings.KeyboardChoices) -> com.goreecloud.keyboard.settings.KeyboardChoices) = KeyboardSettings.change(change)
    SettingsPage(Page.AI.title, back) {
        PageText("Keyboard goes online only when you use one of these.")
        SwitchRow(Glyph.GLOBE, "Internet", "Everything else in Keyboard works without it", c.internet) { on -> if (!on) Online.stop(); set { it.copy(internet = on) } }
        if (c.privately && c.internet) PageText("Private typing is on, so nothing goes online now.")
        PageHeading("With internet")
        SwitchRow(Glyph.AI, "AI writing help", "Friendlier, shorter, corrected, or a reply", c.internet && c.ai) { on -> set { it.copy(ai = on, internet = it.internet || on) } }
        SwitchRow(Glyph.BOARD, "Translate", "Into another language while you write", c.internet && c.translate) { on -> set { it.copy(translate = on, internet = it.internet || on) } }
        SwitchRow(Glyph.WORDS, "Look up words", "Meanings from Wiktionary, in Ask AI", c.internet && c.lookUp) { on -> set { it.copy(lookUp = on, internet = it.internet || on) } }
        SettingRow(Glyph.PACK, "Word packs", "Downloaded only when you ask") { open(Page.WORDS) }
        PageHeading("Who answers")
        val access = Online.access
        if (access == null) {
            PageText("What you saved here cannot be opened. Nothing was changed.")
            Box(Modifier.padding(18.dp, 6.dp)) { SoftButton("Delete it and start again") { status = runCatching { Online.erase(context); "Deleted" }.getOrDefault("It may not be deleted. Try again.") } }
        } else Answerer.entries.forEach { one ->
            val has = access.has(one)
            Row(Modifier.fillMaxWidth().heightIn(min = 62.dp).padding(horizontal = 18.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Glyph(if (one == Answerer.SERVER) Glyph.HOME else Glyph.AI, colors.onKey, size = 24.dp)
                Column(Modifier.weight(1f)) {
                    Text(one.label, color = colors.onKey, fontSize = 16.5.sp)
                    Text(if (one == Answerer.SERVER) if (has) "Your own server. Connected" else "A server that you run yourself" else "With your key. It can cost money", color = colors.soft, fontSize = 13.5.sp, lineHeight = 18.sp)
                }
                if (has && access.use == one) TextButton(onClick = { editing = if (editing == one) null else one }) { Text("In use") }
                else SoftButton(if (has) "Use" else if (one == Answerer.SERVER) "Connect" else "Add key") {
                    if (has) { Online.save(context) { it.copy(use = one) }; status = "" } else editing = if (editing == one) null else one
                }
            }
            if (editing == one) AccessForm(context, one, access) { text -> status = text; editing = null }
        }
        if (status.isNotEmpty()) PageText(status)
        Text("Only the text you choose is sent, and only after you tap. Passwords, private boxes, copied text and your own words are never sent by themselves. Your server or OpenRouter reads what you send; OpenRouter passes it to the company whose AI answers.",
            Modifier.padding(18.dp, 12.dp).clip(RoundedCornerShape(18.dp)).background(colors.raised).padding(16.dp, 14.dp), colors.onKey, fontSize = 15.sp, lineHeight = 21.5.sp)
    }
}

/** Address and keys. They are tested before they are saved, and never shown again. */
@Composable private fun AccessForm(context: Context, one: Answerer, access: OnlineAccess, done: (String) -> Unit) {
    var address by remember { mutableStateOf(if (one == Answerer.SERVER) access.server else "") }
    var secret by remember { mutableStateOf("") }
    var model by remember { mutableStateOf(if (access.use == one) access.model else "") }
    var busy by remember { mutableStateOf(false) }
    var problem by remember { mutableStateOf("") }
    val server = one == Answerer.SERVER
    DisposableEffect(Unit) { onDispose { secret = ""; if (busy) Online.stop() } }
    Column(Modifier.fillMaxWidth().padding(18.dp, 6.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (server) Entry(address, "Address, such as ai.example:8480", KeyboardType.Uri) { address = it.take(255) }
        Entry(secret, if (access.has(one)) "New ${if (server) "access token" else "key"} (the saved one stays hidden)" else if (server) "Access token" else "OpenRouter key", KeyboardType.Password) { secret = it.take(512) }
        Entry(model, if (server) "Model (empty for the server's first one)" else "Model (empty for openrouter/auto)", KeyboardType.Uri) { model = it.take(120) }
        if (problem.isNotEmpty()) PanelText(problem, strong = true)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SoftButton(if (busy) "Testing…" else "Test and save", enabled = !busy) {
                val place = if (server) OnlineRules.server(address) else ""
                val hidden = if (secret.isBlank() && access.has(one)) (if (server) access.token else access.key) else OnlineRules.secret(secret)
                val name = OnlineRules.model(model)
                problem = when {
                    place == null -> "Use an encrypted address that begins with https."
                    hidden == null -> "That does not look like ${if (server) "a token" else "a key"}."
                    name == null -> "That does not look like the name of a model."
                    else -> ""
                }
                if (place != null && hidden != null && name != null) {
                    val next = (if (server) access.copy(server = place, token = hidden) else access.copy(key = hidden)).copy(use = one, model = name)
                    // The person asks for this one connection by tapping. It turns internet on, because without it nothing can work.
                    KeyboardSettings.change { it.copy(internet = true) }
                    busy = true
                    Online.test(next) { answer, trouble ->
                        busy = false
                        if (answer == null) problem = trouble.orEmpty()
                        else done(if (Online.save(context) { next }) "$answer It is saved on this phone, encrypted." else "It works, but it could not be saved.")
                    }
                }
            }
            if (access.has(one)) TextButton(onClick = {
                val gone = if (server) access.copy(server = "", token = "", model = if (access.use == one) "" else access.model) else access.copy(key = "", model = if (access.use == one) "" else access.model)
                done(if (Online.save(context) { if (gone.has(gone.use)) gone else gone.copy(use = if (gone.has(Answerer.OPENROUTER)) Answerer.OPENROUTER else Answerer.SERVER) }) "Removed" else "It may not be removed. Try again.")
            }) { Text("Remove") }
        }
    }
}

@Composable private fun Entry(value: String, hint: String, type: KeyboardType, change: (String) -> Unit) {
    val colors = LocalKeyboardColors.current
    Box(Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(RoundedCornerShape(24.dp)).background(colors.raised).padding(horizontal = 18.dp, vertical = 12.dp), contentAlignment = Alignment.CenterStart) {
        if (value.isEmpty()) Text(hint, Modifier.clearAndSetSemantics { }, colors.soft, fontSize = 15.5.sp)
        BasicTextField(value, change, Modifier.fillMaxWidth().semantics { contentDescription = hint }, textStyle = TextStyle(colors.onKey, fontSize = 16.sp), singleLine = true,
            cursorBrush = SolidColor(colors.accent), keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, keyboardType = type),
            visualTransformation = if (type == KeyboardType.Password) PasswordVisualTransformation() else VisualTransformation.None)
    }
}
