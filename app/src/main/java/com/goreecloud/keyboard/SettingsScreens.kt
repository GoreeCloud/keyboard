package com.goreecloud.keyboard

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
import androidx.compose.runtime.LaunchedEffect
import com.goreecloud.keyboard.online.WordPacks
import com.goreecloud.keyboard.online.WordPack
import com.goreecloud.keyboard.online.OnlineRules
import com.goreecloud.keyboard.live.Habits
import com.goreecloud.keyboard.live.TypingData
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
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
import com.goreecloud.keyboard.surface.Glyph
import com.goreecloud.keyboard.surface.drawTrail
import com.goreecloud.keyboard.swipe.SwipePoint
import kotlin.math.roundToInt
import com.goreecloud.keyboard.settings.Style
import com.goreecloud.keyboard.settings.KeyShape
import com.goreecloud.keyboard.settings.HoldTime
import com.goreecloud.keyboard.settings.Tool
import androidx.compose.ui.semantics.heading
import androidx.compose.runtime.CompositionLocalProvider

/** Every settings page and the page that Back returns to. [personal] pages show saved text and stay out of screenshots. */
internal enum class Page(val title: String, val parent: Page?, val personal: Boolean = false, val words: String = "", val detail: String? = null) {
    HOME("Keyboard", null),
    TYPING("Suggestions and next words", HOME, words = "predict phrases sentence try learn habits forget"),
    SPELLING("Spelling and grammar", HOME, words = "fix autocorrect correction slips capital full stop"),
    SWIPE("Swipe typing", HOME, words = "slide trail cursor delete gesture"),
    LOOK("Themes and colors", HOME, words = "white mist tinted night black dark light style keys outline lagoon ember iris moss sky rose honey plum mint coral navy graphite"),
    SIZE("Size, layout and one hand", HOME, words = "height letters number row comma floating large"),
    TOUCH("Sound and vibration", HOME, words = "buzz click haptic hold press"),
    TOOLBAR("Toolbar", HOME, words = "tools order arrange hide buttons", detail = "Choose the tools and their order"),
    SAVED("Copied text", HOME, personal = true, words = "clipboard copy paste pin saved items history"),
    SNIPPETS("Snippets", HOME, personal = true, words = "shortcut text expand", detail = "Short letters that become a whole text"),
    MY_WORDS("My words", HOME, personal = true, words = "dictionary add personal names"),
    WORDS("Word packs and languages", HOME, words = "dictionary english download topics subjects"),
    TOPICS("Small topics", WORDS, words = "dictionary homelab technology science family"),
    PACKS("Pack from a file", WORDS, words = "dictionary install import networking"),
    LOOKUP("Look up in the browser", WORDS, personal = true, words = "dictionary wiktionary meaning"),
    AI("Internet and AI", HOME, personal = true, words = "openrouter goreecloud ai assistant online translate", detail = "Off until you turn it on"),
    PRIVACY("Privacy", HOME, words = "permissions counts analytics data"),
    LABS("GoreeCloud Labs", HOME, words = "experiments try"),
    SUPPORT("Support", HOME, words = "help bug problem security version license about"),
}

private val groups = listOf(
    "Typing" to listOf(Page.TYPING, Page.SPELLING, Page.SWIPE),
    "Look and feel" to listOf(Page.LOOK, Page.SIZE, Page.TOUCH),
    "Tools" to listOf(Page.TOOLBAR, Page.SAVED, Page.SNIPPETS),
    "Words" to listOf(Page.MY_WORDS, Page.WORDS),
    "Online and private" to listOf(Page.AI, Page.PRIVACY),
    "More" to listOf(Page.LABS, Page.SUPPORT),
)

internal fun glyph(page: Page): Glyph = when (page) {
    Page.TYPING -> Glyph.BOARD; Page.SPELLING -> Glyph.GRAMMAR; Page.SWIPE -> Glyph.SWIPE; Page.LOOK -> Glyph.LOOK; Page.SIZE -> Glyph.SIZE; Page.TOUCH -> Glyph.SOUND
    Page.TOOLBAR -> Glyph.TOOLBAR; Page.SAVED -> Glyph.SAVED; Page.SNIPPETS -> Glyph.SNIPPET; Page.MY_WORDS -> Glyph.WORDS; Page.WORDS, Page.PACKS -> Glyph.PACK
    Page.AI -> Glyph.GLOBE; Page.PRIVACY -> Glyph.SHIELD; Page.LABS -> Glyph.LABS; Page.SUPPORT -> Glyph.HELP; Page.LOOKUP -> Glyph.SEARCH; else -> Glyph.WORDS
}

@Composable internal fun HomePage(ready: Boolean, leave: () -> Unit, open: (Page) -> Unit, setup: () -> Unit) {
    val colors = LocalKeyboardColors.current
    var query by remember { mutableStateOf<String?>(null) }
    SettingsPage("Keyboard", leave, { Box(Modifier.size(48.dp).clip(CircleShape).clickable(role = Role.Button) { query = if (query == null) "" else null }
        .semantics { contentDescription = "Search settings" }, contentAlignment = Alignment.Center) { Glyph(Glyph.SEARCH, colors.onKey) } }) {
        query?.let { text ->
            Box(Modifier.padding(horizontal = 18.dp).padding(bottom = 8.dp).fillMaxWidth().heightIn(min = 48.dp).clip(RoundedCornerShape(24.dp)).background(colors.raised).padding(horizontal = 18.dp), contentAlignment = Alignment.CenterStart) {
                if (text.isEmpty()) Text("Find a setting", Modifier.clearAndSetSemantics { }, colors.soft, fontSize = 16.sp)
                BasicTextField(text, { query = it.take(40) }, Modifier.fillMaxWidth().semantics { contentDescription = "Find a setting" },
                    textStyle = TextStyle(colors.onKey, fontSize = 16.sp), singleLine = true, cursorBrush = SolidColor(colors.accent))
            }
        }
        if (!ready) MainButton("Set up Keyboard", Modifier.padding(horizontal = 18.dp).fillMaxWidth(), onClick = setup)
        val text = query?.trim()?.lowercase().orEmpty()
        if (text.isEmpty()) groups.forEach { (name, pages) ->
            PageHeading(name)
            pages.forEach { page -> HomeRow(page, open) }
        } else {
            val found = Page.entries.filter { page -> page != Page.HOME && text.split(' ').all { it in "${page.title} ${page.words}".lowercase() } }
            found.forEach { page -> HomeRow(page, open) }
            if (found.isEmpty()) PageText("No setting has that name.")
        }
    }
}

@Composable private fun HomeRow(page: Page, open: (Page) -> Unit) {
    val colors = LocalKeyboardColors.current
    Row(Modifier.fillMaxWidth().clickable(role = Role.Button) { open(page) }.heightIn(min = 52.dp).padding(horizontal = 18.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        Glyph(glyph(page), colors.onKey, size = 24.dp)
        Column(Modifier.weight(1f)) {
            Text(page.title, color = colors.onKey, fontSize = 16.5.sp, lineHeight = 21.sp)
            if (page.detail != null) Text(page.detail, color = colors.soft, fontSize = 13.5.sp, lineHeight = 18.sp)
        }
    }
}

private fun set(change: (KeyboardChoices) -> KeyboardChoices) = KeyboardSettings.change(change)

@Composable internal fun TypingPage(back: () -> Unit, sample: String, changeSample: (String) -> Unit) {
    val colors = LocalKeyboardColors.current
    val c = KeyboardSettings.choices
    val context = LocalContext.current
    var asking by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { Habits.load(context) { TypingData.personalChanged(context) } }
    SettingsPage(Page.TYPING.title, back) {
        SwitchRow(Glyph.BOARD, "Suggest words", "While you type or swipe", c.suggest) { on -> set { it.copy(suggest = on) } }
        SwitchRow(Glyph.NEXT_LINE, "Predict next words", "Words and short phrases, counted from English sentences", c.predict) { on -> set { it.copy(predict = on) } }
        SwitchRow(Glyph.WORDS, "Learn how I write", "Which words you often use, and what follows them", c.learn) { on -> set { it.copy(learn = on) }; TypingData.personalChanged(context) }
        PageText("Learning keeps words and counts, never whole sentences. They are encrypted on this phone, and nothing is sent. It is always off in password boxes, in private boxes and during private typing.")
        if (Habits.count > 0) Column(Modifier.padding(18.dp, 6.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (asking) PanelText("Delete ${Habits.count} learned words? This cannot be undone.")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (asking) QuietButton("Keep", "Keep what was learned") { asking = false }
                SoftButton(if (asking) "Delete" else "Delete what was learned") {
                    if (!asking) asking = true
                    else { asking = false; Habits.erase(context) { failed = !it }; TypingData.personalChanged(context) }
                }
            }
        }
        if (failed) PageText("It could not be deleted completely. Try again.")
        PageHeading("Try it")
        // The frame belongs to the text field, so that the whole box moves above the keyboard.
        BasicTextField(sample, { changeSample(it.take(500)) }, Modifier.padding(horizontal = 18.dp, vertical = 6.dp).fillMaxWidth().semantics { contentDescription = "Type a sample" },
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

@Composable internal fun SpellingPage(back: () -> Unit) {
    val c = KeyboardSettings.choices
    SettingsPage(Page.SPELLING.title, back) {
        SwitchRow(Glyph.EDIT, "Fix slips by itself", "Delete brings back what you typed", c.fix) { on -> set { it.copy(fix = on) } }
        SwitchRow(Glyph.GRAMMAR, "Suggest grammar fixes", "You choose whether to use one", c.grammar) { on -> set { it.copy(grammar = on) } }
        SwitchRow(Glyph.SHIFT, "Capital at the start", "Where the text box asks for it", c.capitals) { on -> set { it.copy(capitals = on) } }
        SwitchRow(Glyph.BOARD, "Two spaces make a full stop", null, c.doubleSpace) { on -> set { it.copy(doubleSpace = on) } }
    }
}

@Composable internal fun SwipePage(back: () -> Unit) {
    val c = KeyboardSettings.choices
    SettingsPage(Page.SWIPE.title, back) {
        MiniKeyboard(Modifier.padding(horizontal = 18.dp).padding(bottom = 10.dp), setOf('t', 'h', 'e', 'n'), swiped = if (c.trail) "then" else "")
        SwitchRow(Glyph.SWIPE, "Swipe to type", "Slide across the letters of a word", c.swipe) { on -> set { it.copy(swipe = on) } }
        SwitchRow(Glyph.LOOK, "Show the trail", null, c.trail) { on -> set { it.copy(trail = on) } }
        SwitchRow(Glyph.CURSOR, "Slide to move and delete", "On the space bar and on delete", c.slideSpace) { on -> set { it.copy(slideSpace = on) } }
        PageText("Swiping is always off in password boxes.")
    }
}

@Composable internal fun LookPage(back: () -> Unit) {
    val colors = LocalKeyboardColors.current
    val c = KeyboardSettings.choices
    SettingsPage(Page.LOOK.title, back) {
        MiniKeyboard(Modifier.padding(horizontal = 18.dp).padding(bottom = 10.dp), emptySet())
        ChoiceRow("Style", Style.entries.map { it to it.label }, c.style) { style -> set { it.copy(style = style) } }
        ChoiceRow("Keys", KeyShape.entries.map { it to it.label }, c.shape) { shape -> set { it.copy(shape = shape) } }
        Text("Color", Modifier.padding(start = 18.dp, top = 10.dp, bottom = 6.dp).semantics { heading() }, colors.onKey, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
        Accent.entries.chunked(6).forEach { line ->
            Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
                line.forEach { accent ->
                    val on = accent == c.accent
                    val tone = pageColors(accent, colors.dark).accent
                    Column(Modifier.weight(1f).clip(RoundedCornerShape(16.dp)).selectable(on, role = Role.RadioButton) { set { it.copy(accent = accent) } }
                        .padding(vertical = 5.dp).clearAndSetSemantics { contentDescription = accent.label }, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Box(Modifier.size(46.dp), contentAlignment = Alignment.Center) {
                            if (on) Box(Modifier.size(45.dp).border(2.5.dp, tone, CircleShape))
                            Box(Modifier.size(34.dp).clip(CircleShape).background(tone))
                        }
                        FixedText(accent.label, 12.5.dp, colors.onKey, if (on) FontWeight.SemiBold else FontWeight.Normal)
                    }
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        SwitchRow(null, "Night while the phone is dark", "Your style comes back in the morning", c.nightWithPhone) { on -> set { it.copy(nightWithPhone = on) } }
    }
}

@Composable internal fun SizePage(back: () -> Unit) {
    val colors = LocalKeyboardColors.current
    val c = KeyboardSettings.choices
    SettingsPage(Page.SIZE.title, back) {
        MiniKeyboard(Modifier.padding(horizontal = 18.dp).padding(bottom = 10.dp), emptySet(), heightPercent = c.height, scale = c.letters.scale)
        Column(Modifier.padding(horizontal = 18.dp, vertical = 6.dp)) {
            Text("Height", color = colors.onKey, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
            Slider(c.height.toFloat(), { value -> set { it.copy(height = (value / 5).roundToInt() * 5) } },
                Modifier.semantics { contentDescription = "Keyboard height" }, valueRange = 80f..130f, steps = 9,
                colors = SliderDefaults.colors(thumbColor = colors.accent, activeTrackColor = colors.accent, inactiveTrackColor = colors.special,
                    activeTickColor = colors.accent, inactiveTickColor = colors.special))
        }
        ChoiceRow("Letter size", LetterSize.entries.map { it to it.label }, c.letters) { size -> set { it.copy(letters = size) } }
        ChoiceRow("One hand", Hand.entries.map { it to it.label }, c.hand) { hand -> set { it.copy(hand = hand) } }
        SwitchRow(Glyph.NUMBERS, "Number row", null, c.numberRow) { on -> set { it.copy(numberRow = on) } }
        SwitchRow(Glyph.BOARD, "Comma beside the space bar", "In place of the emoji key. Otherwise hold the full stop.", c.commaKey) { on -> set { it.copy(commaKey = on) } }
        SwitchRow(Glyph.FLOAT, "Floating keyboard", "Smaller, and you can move it", c.floating) { on -> set { it.copy(floating = on) } }
    }
}

@Composable internal fun TouchPage(back: () -> Unit) {
    val c = KeyboardSettings.choices
    SettingsPage(Page.TOUCH.title, back) {
        SwitchRow(Glyph.SOUND, "Sound", "As loud as the phone's touch sounds", c.sound) { on -> set { it.copy(sound = on) } }
        SwitchRow(Glyph.BOARD, "Vibration", null, c.buzz) { on -> set { it.copy(buzz = on) } }
        ChoiceRow("Hold a key for its other characters", HoldTime.entries.map { it to it.label }, c.hold) { hold -> set { it.copy(hold = hold) } }
    }
}

@Composable internal fun ToolbarPage(back: () -> Unit) {
    val colors = LocalKeyboardColors.current
    val c = KeyboardSettings.choices
    SettingsPage(Page.TOOLBAR.title, back) {
        PageText("Pin up to ${KeyboardChoices.MOST_PINS} tools above the keys. The others open with one tap. You can also pin them in the keyboard itself, under Tools.")
        c.tools.forEachIndexed { index, tool ->
            val shown = tool !in c.hiddenTools
            Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(start = 18.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Glyph(glyph(tool), if (shown) colors.onKey else colors.soft.copy(alpha = .6f))
                Text(tool.label, Modifier.weight(1f).padding(start = 16.dp), if (shown) colors.onKey else colors.soft, fontSize = 16.5.sp)
                val pinned = tool in c.pinnedTools
                GlyphButton(if (pinned) Glyph.UNPIN else Glyph.PIN, if (pinned) "Unpin ${tool.label}" else "Pin ${tool.label}", pinned || c.pinnedTools.size < KeyboardChoices.MOST_PINS,
                    tint = if (pinned) colors.accent else colors.soft) { set { it.pin(tool) } }
                GlyphButton(Glyph.UP, "Move ${tool.label} up", index > 0) { set { it.copy(tools = arrange(it.tools, tool, it.tools[index - 1])) } }
                GlyphButton(Glyph.DOWN, "Move ${tool.label} down", index < c.tools.lastIndex) { set { it.copy(tools = arrange(it.tools, tool, it.tools[index + 1])) } }
                if (tool == Tool.SETTINGS) Spacer(Modifier.width(62.dp))
                else Toggle(shown, "Show ${tool.label}") { on -> set { it.copy(hiddenTools = if (on) it.hiddenTools - tool else it.hiddenTools + tool) } }
            }
        }
        if (c.tools != Tool.entries || c.hiddenTools.isNotEmpty() || c.pinnedTools != KeyboardChoices.FIRST_PINS) Box(Modifier.padding(18.dp, 10.dp)) { SoftButton("Back to the first order") { set { it.copy(tools = Tool.entries, hiddenTools = emptySet(), pinnedTools = KeyboardChoices.FIRST_PINS) } } }
    }
}

@Composable internal fun WordsPage(context: android.content.Context, back: () -> Unit, open: (Page) -> Unit) = SettingsPage(Page.WORDS.title, back) {
    LaunchedEffect(Unit) { WordPacks.load(context) }
    val changed = { TypingData.personalChanged(context) }
    val online = OnlineRules.open(KeyboardSettings.choices)
    @Composable fun pack(one: WordPack) {
        val here = one in WordPacks.installed
        val busy = WordPacks.busy == one
        val problem = WordPacks.problem?.takeIf { it.first == one }?.second
        Row(Modifier.fillMaxWidth().heightIn(min = 62.dp).padding(horizontal = 18.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            val colors = LocalKeyboardColors.current
            Glyph(Glyph.WORDS, colors.onKey, size = 24.dp)
            Column(Modifier.weight(1f)) {
                Text(one.label, color = colors.onKey, fontSize = 16.5.sp)
                Text(problem ?: if (busy) "Downloading…" else one.detail, color = colors.soft, fontSize = 13.5.sp, lineHeight = 18.sp)
            }
            when {
                busy -> QuietButton("Cancel", "Cancel ${one.label}") { WordPacks.cancel() }
                here -> QuietButton("Remove", "Remove ${one.label}") { WordPacks.remove(context, one, changed) }
                else -> SoftButton("Download", Modifier.semantics { contentDescription = "Download ${one.label}" }, enabled = online && WordPacks.busy == null) { WordPacks.download(context, one, changed) }
            }
        }
    }
    if (!online) Column(Modifier.padding(18.dp, 6.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        PanelText(if (KeyboardSettings.choices.internet) "Private typing is on. Turn it off to download." else "Internet is off. Turn it on to download a pack. The packs come from Keyboard's own page on GitHub, and nothing about you is sent.")
        SoftButton(if (KeyboardSettings.choices.internet) "Turn off private typing" else "Turn on internet") { set { it.copy(internet = true, privately = false) } }
    }
    PageHeading("On this phone")
    SettingRow(Glyph.WORDS, "English (US)", "More than 100,000 words")
    val c = KeyboardSettings.choices
    SwitchRow(Glyph.WORDS, "Hyphenated words", "up-to-date, first-party, open-source", c.hyphenated) { on -> set { it.copy(hyphenated = on) }; changed() }
    SwitchRow(Glyph.WORDS, "Well-known names", "Teams, artists, games, movies, TV shows and more", c.names) { on -> set { it.copy(names = on) }; changed() }
    SwitchRow(Glyph.WORDS, "GoreeCloud Dictionary", "The apps and terms of GoreeCloud", c.goreecloud) { on -> set { it.copy(goreecloud = on) }; changed() }
    WordPack.entries.filter { it in WordPacks.installed }.forEach { pack(it) }
    WordPack.entries.filter { it !in WordPacks.installed }.groupBy { it.language }.toSortedMap(compareByDescending { it }).forEach { (language, packs) ->
        PageHeading(if (language) "Languages" else "Subjects")
        packs.forEach { pack(it) }
    }
    PageHeading("More")
    Page.entries.filter { it.parent == Page.WORDS }.forEach { page -> SettingRow(glyph(page), page.title, null) { open(page) } }
}

@Composable internal fun LabsPage(back: () -> Unit) = SettingsPage(Page.LABS.title, back) {
    PageText("Features that are not finished appear here first. Each one is off until you turn it on.")
    PageText("There is nothing to try right now.")
}

@Composable internal fun SupportPage(version: String, back: () -> Unit, openLink: (String) -> Unit) {
    SettingsPage(Page.SUPPORT.title, back) {
        PageText("These open in your browser. Keyboard itself sends nothing. Never include passwords or private text.")
        SettingRow(Glyph.HELP, "Report a problem", "A public page on GitHub. Needs a GitHub account.") { openLink(Links.PROBLEM) }
        SettingRow(Glyph.SHIELD, "Report a security problem", "Private, to GoreeCloud Support. Needs a GitHub account.") { openLink(Links.SECURITY) }
        SettingRow(Glyph.BOARD, "Source code and help", "Open source on GitHub") { openLink(Links.SOURCE) }
        PageHeading("If something is not right")
        PageText("No word appears after a swipe: start on the first letter, keep your finger down, and lift on the last one.")
        PageText("The keyboard does not open: choose Keyboard again in setup, from the first settings page.")
        PageHeading("About")
        PageText("Keyboard $version, by GoreeCloud. Open source under the MIT License.")
        PageText("The English word list comes from the Android Open Source Project, under the Apache License 2.0. Predictions were counted from the sentences of Tatoeba, tatoeba.org, under CC BY 2.0 FR. Well-known names come from Wikidata. Emoji names come from Unicode, under the Unicode License v3. Keyboard uses AndroidX and Kotlin, under the Apache License 2.0.")
    }
}

internal object Links {
    const val SOURCE = "https://github.com/GoreeCloud/keyboard"
    const val PROBLEM = "https://github.com/GoreeCloud/keyboard/issues/new"
    const val SECURITY = "https://github.com/GoreeCloud/support/security/advisories/new"
}

/** A small picture of the keyboard as it is dressed now. It is not a control. */
@Composable internal fun MiniKeyboard(modifier: Modifier, marked: Set<Char>, heightPercent: Int = 100, scale: Float = 1f, swiped: String = "") {
    val choices = KeyboardSettings.choices
    val page = LocalKeyboardColors.current
    val colors = boardColors(choices.accent, choices.style, choices.shape)
    val rows = listOf("qwertyuiop" to 0f, "asdfghjkl" to .5f, "zxcvbnm" to 1.5f)
    val keyHeight = 34.dp * (heightPercent / 100f)
    val radius = if (choices.shape == KeyShape.ROUND) 17.dp else 9.dp
    Column(modifier.fillMaxWidth().border(1.dp, if (colors.board == page.page) page.line else colors.line, RoundedCornerShape(24.dp)).clip(RoundedCornerShape(24.dp)).background(colors.board).padding(horizontal = 8.dp, vertical = 13.dp)
        .drawWithContent {
            drawContent()
            if (swiped.isEmpty()) return@drawWithContent
            val unit = size.width / 10f
            val corners = swiped.map { c ->
                val row = rows.indexOfFirst { c in it.first }
                SwipePoint((rows[row].second + rows[row].first.indexOf(c) + .5f) * unit, row * (keyHeight + 6.dp).toPx() + keyHeight.toPx() / 2)
            }
            val line = corners.zipWithNext().flatMap { (a, b) -> (0..14).map { SwipePoint(a.x + (b.x - a.x) * it / 14, a.y + (b.y - a.y) * it / 14) } }
            drawTrail(line, 0f, 0f, colors.accent, 1f, 7.dp.toPx())
        }
        .clearAndSetSemantics { contentDescription = "Picture of the keyboard" }, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        rows.forEach { (row, indent) ->
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                if (indent > 0) Spacer(Modifier.weight(indent))
                row.forEach { c ->
                    val on = c in marked
                    Box(Modifier.weight(1f).height(keyHeight).keyFace(colors, if (on) colors.tint else colors.key, if (on) 14.dp else radius, filled = on),
                        contentAlignment = Alignment.Center) { FixedText(c.toString(), 15.dp * scale, if (on) colors.onTint else colors.onKey) }
                }
                if (indent > 0) Spacer(Modifier.weight(indent))
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Box(Modifier.weight(1.7f).height(keyHeight).keyFace(colors, colors.special, radius, true), contentAlignment = Alignment.Center) { FixedText("?123", 12.dp, colors.onKey) }
            Box(Modifier.weight(6.4f).height(keyHeight).keyFace(colors, colors.key, radius, false), contentAlignment = Alignment.Center) { Ribbon(colors.accent) }
            Box(Modifier.weight(1.9f).height(keyHeight).keyFace(colors, colors.accent, 20.dp, true), contentAlignment = Alignment.Center) { Glyph(Glyph.NEXT_LINE, colors.onAccent, size = 18.dp) }
        }
    }
}
