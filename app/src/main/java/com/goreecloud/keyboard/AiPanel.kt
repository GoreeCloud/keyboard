package com.goreecloud.keyboard

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.goreecloud.keyboard.online.AiLanguage
import com.goreecloud.keyboard.online.AiScreen
import com.goreecloud.keyboard.online.AiWay
import com.goreecloud.keyboard.online.Online
import com.goreecloud.keyboard.online.OnlineRules
import com.goreecloud.keyboard.settings.KeyboardSettings

internal const val MEANING = "Meaning"

/** Rewriting and translating. Opening this panel sends nothing; a tap on one of the choices does. */
@Composable internal fun AiPanel(ai: AiScreen, handler: KeyboardHandler, height: Dp) {
    val colors = LocalKeyboardColors.current
    val choices = KeyboardSettings.choices
    val access = Online.access
    val asks = access?.ready == true && if (ai.translate) OnlineRules.mayTranslate(choices) else OnlineRules.mayWrite(choices)
    val word = OnlineRules.word(ai.text).takeIf { !ai.translate && OnlineRules.mayLookUp(choices) }
    Box(Modifier.fillMaxWidth().height(height).padding(bottom = 4.dp)) {
        when {
            choices.privately -> PanelMessage("Private typing is on", "Nothing goes online until you turn it off.", "Turn it off") { handler.tool(com.goreecloud.keyboard.settings.Tool.PRIVATE) }
            !asks && word == null -> PanelMessage(if (!choices.internet) "Internet is off" else if (access?.ready != true) "No AI is connected yet" else "This is turned off",
                "Keyboard goes online only if you turn it on, and sends only the text that you choose.", "Open settings") { handler.open(Page.AI) }
            ai.text.isBlank() -> PanelMessage("Nothing to work with yet", "Write something first, or mark the words that you mean.")
            else -> Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (word != null) Way(MEANING, ai.chosen == MEANING) { handler.ask(MEANING) }
                    if (asks) (if (ai.translate) AiLanguage.entries.map { it.label } else AiWay.entries.map { it.label }).forEach { label -> Way(label, ai.chosen == label) { handler.ask(label) } }
                }
                Box(Modifier.weight(1f).fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(if (colors.key == colors.board) colors.special else colors.key)
                    .verticalScroll(rememberScrollState()).padding(16.dp, 13.dp).semantics { liveRegion = LiveRegionMode.Polite }) {
                    when {
                        ai.problem != null -> Text(ai.problem, color = colors.onKey, fontSize = 16.sp, lineHeight = 22.sp)
                        ai.answer.isNotEmpty() -> Text(ai.answer, color = colors.onKey, fontSize = 17.sp, lineHeight = 24.sp)
                        ai.busy -> Text("Waiting for the answer…", color = colors.soft, fontSize = 16.sp)
                        else -> Column {
                            Text(if (ai.marked) "The words that you marked:" else "What you wrote:", color = colors.soft, fontSize = 13.5.sp)
                            Text(ai.text, color = colors.onKey, fontSize = 16.sp, lineHeight = 22.sp)
                        }
                    }
                }
                Row(Modifier.fillMaxWidth().heightIn(min = 46.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(when {
                        ai.by != null -> "Answered by ${ai.by}."
                        ai.busy -> "Only this text was sent."
                        else -> "Nothing is sent until you choose."
                    }, Modifier.weight(1f).padding(start = 6.dp), colors.soft, fontSize = 12.5.sp, lineHeight = 17.sp)
                    if (ai.busy) Strong("Stop", false) { handler.stopAsking() }
                    else if (ai.answer.isNotEmpty() && !ai.explains) Strong("Use this", true) { handler.useAnswer() }
                }
            }
        }
    }
}

@Composable private fun Way(label: String, on: Boolean, act: () -> Unit) {
    val colors = LocalKeyboardColors.current
    Box(Modifier.height(42.dp).clip(RoundedCornerShape(21.dp)).background(if (on) colors.tint else if (colors.key == colors.board) colors.special else colors.key)
        .clickable(role = Role.Button, onClick = act).semantics { selected = on }.padding(horizontal = 15.dp), contentAlignment = Alignment.Center) {
        Text(label, color = if (on) colors.onTint else colors.onKey, fontSize = 15.sp, fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal, maxLines = 1)
    }
}

@Composable private fun Strong(label: String, main: Boolean, act: () -> Unit) {
    val colors = LocalKeyboardColors.current
    Box(Modifier.height(46.dp).clip(RoundedCornerShape(23.dp)).background(if (main) colors.accent else colors.special).clickable(role = Role.Button, onClick = act)
        .padding(horizontal = 20.dp), contentAlignment = Alignment.Center) { Text(label, color = if (main) colors.onAccent else colors.onKey, fontSize = 16.sp, fontWeight = FontWeight.SemiBold) }
}
