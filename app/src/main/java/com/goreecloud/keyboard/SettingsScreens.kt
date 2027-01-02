package com.goreecloud.keyboard

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.goreecloud.keyboard.settings.Accent
import com.goreecloud.keyboard.settings.Hand
import com.goreecloud.keyboard.settings.KeyboardChoices
import com.goreecloud.keyboard.settings.KeyboardSettings
import com.goreecloud.keyboard.settings.LetterSize
import com.goreecloud.keyboard.settings.Look
import com.goreecloud.keyboard.surface.Glyph
import com.goreecloud.keyboard.surface.drawTrail
import com.goreecloud.keyboard.swipe.SwipePoint
import kotlin.math.roundToInt

/** Every settings page and the page that Back returns to. [personal] pages show saved text and stay out of screenshots. */
internal enum class Page(val title: String, val parent: Page?, val personal: Boolean = false, val words: String = "") {
    HOME("Keyboard", null),
    TYPING("Swiping and typing", HOME, words = "swipe trail suggest fix autocorrect capital number row space cursor buzz vibration try"),
    LOOK("Look and size", HOME, words = "color theme dark light height one-handed letter size ember lagoon iris moss"),
    SAVED("Emoji and saved items", HOME, personal = true, words = "clipboard copy paste pin emoji"),
    WORDS("Words and languages", HOME, words = "dictionary english personal topics packs lookup"),
    MY_WORDS("Your words", WORDS, personal = true, words = "dictionary add personal"),
    TOPICS("Topics", WORDS, words = "dictionary homelab technology science family"),
    PACKS("Word packs", WORDS, words = "dictionary install download networking"),
    LOOKUP("Look up online", WORDS, personal = true, words = "dictionary wiktionary browser"),
    PRIVACY("Privacy", HOME, words = "internet counts analytics data"),
    AI("AI", HOME, words = "openrouter goreecloud ai assistant"),
    LABS("GoreeCloud Labs", HOME, words = "experiments try"),
    SUPPORT("Support", HOME, words = "help bug problem security version license about"),
}

private fun glyph(page: Page): Glyph = when (page) {
    Page.TYPING -> Glyph.SWIPE; Page.LOOK -> Glyph.LOOK; Page.SAVED -> Glyph.EMOJI; Page.PRIVACY -> Glyph.SHIELD
    Page.AI -> Glyph.AI; Page.LABS -> Glyph.LABS; Page.SUPPORT -> Glyph.HELP; Page.LOOKUP -> Glyph.SEARCH; else -> Glyph.BOARD
}

private fun detail(page: Page, choices: KeyboardChoices): String = when (page) {
    Page.TYPING -> "Swipe, corrections, held keys"
    Page.LOOK -> choices.accent.label + ", " + when (choices.look) { Look.PHONE -> "follows the phone"; Look.LIGHT -> "light"; Look.DARK -> "dark" }
    Page.SAVED -> "Text you keep to paste later"
    Page.WORDS -> "English, your words"
    Page.PRIVACY -> "No internet access"
    Page.AI -> "Off"
    Page.LABS -> "Nothing to try right now"
    Page.SUPPORT -> "Help, report a problem"
    Page.MY_WORDS -> "Names and words it should know"
    Page.TOPICS -> "Extra words by subject"
    Page.PACKS -> "Larger lists you install yourself"
    Page.LOOKUP -> "Opens one word in your browser"
    Page.HOME -> ""
}

@Composable internal fun HomePage(ready: Boolean, open: (Page) -> Unit, setup: () -> Unit) {
    val colors = LocalKeyboardColors.current
    val choices = KeyboardSettings.choices
    var query by remember { mutableStateOf("") }
    SettingsPage("Keyboard", null) {
        Row(Modifier.padding(horizontal = 20.dp).padding(bottom = 14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Image(painterResource(R.drawable.ic_keyboard), null, Modifier.size(46.dp))
            Column {
                Text("Your words. Your rhythm.", color = colors.onKey, fontSize = 16.sp, fontWeight = FontWeight.Medium)
                Text(if (ready) "Ready to use" else "Not set up yet", color = if (ready) colors.soft else colors.accent, fontSize = 14.sp)
            }
        }
        if (!ready) MainButton("Set up Keyboard", Modifier.padding(horizontal = 20.dp).fillMaxWidth().padding(bottom = 12.dp), onClick = setup)
        Row(Modifier.padding(horizontal = 18.dp).fillMaxWidth().heightIn(min = 48.dp).clip(RoundedCornerShape(24.dp)).background(colors.raised).padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Glyph(Glyph.SEARCH, colors.soft, size = 20.dp)
            Box(Modifier.weight(1f)) {
                if (query.isEmpty()) Text("Search settings", Modifier.clearAndSetSemantics { }, colors.soft, fontSize = 16.sp)
                BasicTextField(query, { query = it.take(40) }, Modifier.fillMaxWidth().semantics { contentDescription = "Search settings" },
                    textStyle = TextStyle(colors.onKey, fontSize = 16.sp), singleLine = true, cursorBrush = SolidColor(colors.accent))
            }
        }
        Spacer(Modifier.height(6.dp))
        val pages = if (query.isBlank()) Page.entries.filter { it.parent == Page.HOME }
            else Page.entries.filter { page -> page != Page.HOME && query.trim().lowercase().split(' ').all { it in "${page.title} ${page.words}".lowercase() } }
        pages.forEach { page -> SettingRow(glyph(page), page.title, detail(page, choices)) { open(page) } }
        if (pages.isEmpty()) PageText("No setting has that name.")
    }
}

@Composable internal fun WordsPage(back: () -> Unit, open: (Page) -> Unit) = SettingsPage(Page.WORDS.title, back) {
    SettingRow(Glyph.BOARD, "English (US)", "More than 100,000 words on this phone")
    Page.entries.filter { it.parent == Page.WORDS }.forEach { page -> SettingRow(glyph(page), page.title, detail(page, KeyboardSettings.choices)) { open(page) } }
    PageText("More languages are planned.")
}

@Composable internal fun TypingPage(back: () -> Unit, sample: String, changeSample: (String) -> Unit) {
    val colors = LocalKeyboardColors.current
    val c = KeyboardSettings.choices
    fun set(change: (KeyboardChoices) -> KeyboardChoices) = KeyboardSettings.change(change)
    SettingsPage(Page.TYPING.title, back) {
        SwitchRow(Glyph.SWIPE, "Swipe to type", "Slide across the letters", c.swipe) { on -> set { it.copy(swipe = on) } }
        SwitchRow(Glyph.SWIPE, "Show the trail", null, c.trail) { on -> set { it.copy(trail = on) } }
        SwitchRow(Glyph.BOARD, "Suggest words", null, c.suggest) { on -> set { it.copy(suggest = on) } }
        SwitchRow(Glyph.BOARD, "Predict next words", "From English word counts on this phone", c.predict) { on -> set { it.copy(predict = on) } }
        SwitchRow(Glyph.EDIT, "Suggest grammar fixes", "Apply only when you choose a fix", c.grammar) { on -> set { it.copy(grammar = on) } }
        SwitchRow(Glyph.BOARD, "Fix slips by itself", "Delete undoes a fix", c.fix) { on -> set { it.copy(fix = on) } }
        SwitchRow(Glyph.SHIFT, "Capital at the start", "Where the text box asks for it", c.capitals) { on -> set { it.copy(capitals = on) } }
        SwitchRow(Glyph.BOARD, "Number row", null, c.numberRow) { on -> set { it.copy(numberRow = on) } }
        SwitchRow(Glyph.BOARD, "Slide to move and delete", "On the space bar and on delete", c.slideSpace) { on -> set { it.copy(slideSpace = on) } }
        SwitchRow(Glyph.BOARD, "Buzz when pressed", null, c.buzz) { on -> set { it.copy(buzz = on) } }
        PageText("Swiping, suggestions and fixes are always off in password boxes.")
        PageHeading("Try it")
        // The frame belongs to the text field, so that the whole box moves above the keyboard.
        BasicTextField(sample, { changeSample(it.take(500)) }, Modifier.padding(horizontal = 20.dp, vertical = 6.dp).fillMaxWidth().semantics { contentDescription = "Type a sample" },
            textStyle = TextStyle(colors.onKey, fontSize = 17.sp, lineHeight = 24.sp), cursorBrush = SolidColor(colors.accent),
            keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(capitalization = androidx.compose.ui.text.input.KeyboardCapitalization.Sentences)) { field ->
            Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(colors.raised).padding(18.dp, 14.dp).heightIn(min = 26.dp)) {
                if (sample.isEmpty()) Text("Swipe or type here", Modifier.clearAndSetSemantics { }, colors.soft, fontSize = 17.sp)
                field()
            }
        }
        PageText("This text is cleared when you leave.")
    }
}

@Composable internal fun LookPage(back: () -> Unit) {
    val colors = LocalKeyboardColors.current
    val c = KeyboardSettings.choices
    SettingsPage(Page.LOOK.title, back) {
        MiniKeyboard(Modifier.padding(horizontal = 16.dp).padding(bottom = 10.dp), setOf('t', 'h', 'e', 'n'), heightPercent = c.height, scale = c.letters.scale)
        Text("Color", Modifier.padding(horizontal = 20.dp, vertical = 6.dp), colors.onKey, fontSize = 16.5.sp, fontWeight = FontWeight.Medium)
        Row(Modifier.padding(horizontal = 14.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Accent.entries.forEach { accent ->
                val tone = keyboardColors(accent, colors.dark).accent
                Box(Modifier.size(56.dp).selectable(accent == c.accent, role = Role.RadioButton) { KeyboardSettings.change { it.copy(accent = accent) } }
                    .semantics { contentDescription = accent.label }, contentAlignment = Alignment.Center) {
                    if (accent == c.accent) Box(Modifier.size(54.dp).border(3.dp, tone, CircleShape))
                    Box(Modifier.size(42.dp).clip(CircleShape).background(tone))
                }
            }
        }
        ChoiceRow("Light or dark", Look.entries.map { it to it.label }, c.look) { look -> KeyboardSettings.change { it.copy(look = look) } }
        Column(Modifier.padding(horizontal = 20.dp, vertical = 9.dp)) {
            Text("Height", color = colors.onKey, fontSize = 16.5.sp, fontWeight = FontWeight.Medium)
            Slider(c.height.toFloat(), { value -> KeyboardSettings.change { it.copy(height = (value / 5).roundToInt() * 5) } },
                Modifier.semantics { contentDescription = "Keyboard height" }, valueRange = 80f..130f, steps = 9,
                colors = SliderDefaults.colors(thumbColor = colors.accent, activeTrackColor = colors.accent, inactiveTrackColor = colors.special,
                    activeTickColor = colors.accent, inactiveTickColor = colors.special))
        }
        ChoiceRow("One-handed", Hand.entries.map { it to it.label }, c.hand) { hand -> KeyboardSettings.change { it.copy(hand = hand) } }
        ChoiceRow("Letter size", LetterSize.entries.map { it to it.label }, c.letters) { size -> KeyboardSettings.change { it.copy(letters = size) } }
    }
}

@Composable internal fun AiPage(back: () -> Unit) = SettingsPage(Page.AI.title, back) {
    PageText("Keyboard has no internet access, so AI is off here and nothing you write goes to an AI.")
    PageText("AI for Keyboard will be a separate add-on that you install only if you want it. It will use your own GoreeCloud AI server or your own OpenRouter key. It is not available yet.")
}

@Composable internal fun LabsPage(back: () -> Unit) = SettingsPage(Page.LABS.title, back) {
    PageText("Features that are not finished appear here first. Each one is off until you turn it on.")
    PageText("There is nothing to try right now.")
}

@Composable internal fun SupportPage(version: String, back: () -> Unit, openLink: (String) -> Unit) {
    SettingsPage(Page.SUPPORT.title, back) {
        PageText("These open in your browser. Keyboard itself stays offline and sends nothing. Never include passwords or private text.")
        SettingRow(Glyph.HELP, "Report a problem", "A public page on GitHub. Needs a GitHub account.") { openLink(Links.PROBLEM) }
        SettingRow(Glyph.SHIELD, "Report a security problem", "Private, to GoreeCloud Support. Needs a GitHub account.") { openLink(Links.SECURITY) }
        SettingRow(Glyph.BOARD, "Source code and help", "Open source on GitHub") { openLink(Links.SOURCE) }
        PageHeading("If something is not right")
        PageText("No word appears after a swipe: start on the first letter, keep your finger down, and lift on the last one.")
        PageText("The keyboard does not open: choose Keyboard again in setup, from the first settings page.")
        PageHeading("About")
        PageText("Keyboard $version, by GoreeCloud. Open source under the MIT License.")
        PageText("The English word list comes from the Android Open Source Project, under the Apache License 2.0. Emoji names come from Unicode, under the Unicode License v3. Keyboard uses AndroidX and Kotlin, under the Apache License 2.0.")
    }
}

internal object Links {
    const val SOURCE = "https://github.com/GoreeCloud/keyboard"
    const val PROBLEM = "https://github.com/GoreeCloud/keyboard/issues/new"
    const val SECURITY = "https://github.com/GoreeCloud/support/security/advisories/new"
}

/** A small picture of the keyboard for settings and setup. It is not a control. */
@Composable internal fun MiniKeyboard(modifier: Modifier, marked: Set<Char>, heightPercent: Int = 100, scale: Float = 1f, swiped: String = "") {
    val colors = LocalKeyboardColors.current
    val rows = listOf("qwertyuiop" to 0f, "asdfghjkl" to .5f, "zxcvbnm" to 1.5f)
    val keyHeight = 32.dp * (heightPercent / 100f)
    Column(modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(colors.board).padding(horizontal = 7.dp, vertical = 12.dp)
        .drawWithContent {
            drawContent()
            val unit = size.width / 10f
            val corners = swiped.map { c ->
                val row = rows.indexOfFirst { c in it.first }
                SwipePoint((rows[row].second + rows[row].first.indexOf(c) + .5f) * unit, row * (keyHeight + 5.dp).toPx() + keyHeight.toPx() / 2)
            }
            val line = corners.zipWithNext().flatMap { (a, b) -> (0..14).map { SwipePoint(a.x + (b.x - a.x) * it / 14, a.y + (b.y - a.y) * it / 14) } }
            drawTrail(line, 0f, 0f, colors.accent, 1f, 7.dp.toPx())
        }
        .clearAndSetSemantics { contentDescription = "Picture of the keyboard" }, verticalArrangement = Arrangement.spacedBy(5.dp)) {
        rows.forEach { (row, indent) ->
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                if (indent > 0) Spacer(Modifier.weight(indent))
                row.forEach { c ->
                    val on = c in marked
                    Box(Modifier.weight(1f).height(keyHeight).clip(RoundedCornerShape(if (on) 13.dp else 8.dp)).background(if (on) colors.tint else colors.key),
                        contentAlignment = Alignment.Center) { FixedText(c.toString(), 14.dp * scale, if (on) colors.onTint else colors.onKey) }
                }
                if (indent > 0) Spacer(Modifier.weight(indent))
            }
        }
    }
}
