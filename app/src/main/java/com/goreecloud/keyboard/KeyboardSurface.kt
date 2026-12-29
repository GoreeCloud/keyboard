package com.goreecloud.keyboard

import android.content.res.Configuration
import android.view.HapticFeedbackConstants
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.changedToDown
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.goreecloud.keyboard.live.Chip
import com.goreecloud.keyboard.live.ChipKind
import com.goreecloud.keyboard.live.EmojiCatalog
import com.goreecloud.keyboard.live.Strip
import com.goreecloud.keyboard.settings.Hand
import com.goreecloud.keyboard.settings.KeyboardChoices
import com.goreecloud.keyboard.settings.KeyboardSettings
import com.goreecloud.keyboard.surface.*
import com.goreecloud.keyboard.swipe.SwipeLayout
import com.goreecloud.keyboard.swipe.SwipePoint
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.roundToInt
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

internal enum class Panel { NONE, EMOJI, EMOJI_SEARCH, SAVED }
internal enum class EditorTool { LEFT, RIGHT, SELECT_ALL, COPY, CUT, PASTE, UNDO }

/** One saved item as the keyboard shows it. The text leaves memory when the panel closes. */
internal class PanelClip(val title: String, val text: String, val color: Color, val pinned: Boolean)
internal sealed interface SavedState {
    data object Loading : SavedState
    data object Unavailable : SavedState
    class Ready(val items: List<PanelClip>) : SavedState
}

/** Everything the keyboard shows. The service owns it; the surface only draws it and reports touches. */
internal data class KeyboardScreen(
    val session: Session,
    val strip: Strip = Strip(),
    val canSwipe: Boolean = false,
    val helps: Boolean = false,
    val panel: Panel = Panel.NONE,
    val query: String = "",
    val emoji: EmojiCatalog? = null,
    val recent: List<String> = emptyList(),
    val saved: SavedState = SavedState.Loading,
    val offerSwitch: Boolean = false,
    val toolsOpen: Boolean = false,
    /** Rises each time the keyboard opens. */
    val opened: Int = 0,
)

internal interface KeyboardHandler {
    fun key(key: KeyBox)
    fun capsLock()
    fun character(text: String)
    fun swipe(path: List<SwipePoint>, layout: SwipeLayout): Boolean
    fun moveCursor(steps: Int)
    fun deleteWords(count: Int)
    fun endDeleteWords()
    fun choose(index: Int, generation: Long, expected: Strip)
    fun toggleTools(generation: Long)
    fun dictionary(generation: Long)
    fun editAction(generation: Long, action: EditorTool)
    fun panel(panel: Panel)
    fun emoji(text: String)
    fun paste(clip: PanelClip)
    fun settings()
    fun switchKeyboard()
}

internal val StripHeight = 46.dp
private val Bounce = CubicBezierEasing(.2f, 1.3f, .4f, 1f)

/** People can turn animations off for the whole phone. Then the keyboard stays still. */
@Composable internal fun motionAllowed(): Boolean {
    val resolver = LocalContext.current.contentResolver
    return remember { android.provider.Settings.Global.getFloat(resolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f) > 0f }
}

@Composable internal fun KeyboardSurface(screen: KeyboardScreen, handler: KeyboardHandler) {
    val choices = KeyboardSettings.choices
    val colors = LocalKeyboardColors.current
    val touchInsets = WindowInsets.navigationBars.union(WindowInsets.mandatorySystemGestures)
        .only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom)
    Box(Modifier.fillMaxWidth().background(colors.board).windowInsetsPadding(touchInsets)
        .padding(start = 4.dp, end = 4.dp, bottom = 8.dp)) {
        KeyboardBody(screen, handler, choices)
    }
}

@Composable private fun KeyboardBody(screen: KeyboardScreen, handler: KeyboardHandler, choices: KeyboardChoices) {
    val colors = LocalKeyboardColors.current
    val density = LocalDensity.current
    val view = LocalView.current
    val moving = motionAllowed()
    val session = screen.session
    val layout = session.policy.layout
    val landscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    val keyHeight = (if (landscape) 36.dp else 47.dp) * (choices.height / 100f)
    val hand = if (layout == Layout.TEXT && !landscape) choices.hand else Hand.OFF
    val aside = 60.dp

    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val left = if (hand == Hand.RIGHT) aside else 0.dp
        val keyWidth = maxWidth - if (hand == Hand.OFF) 0.dp else aside
        val symbols = session.mode.symbols
        val grid = remember(keyWidth, keyHeight, layout, symbols, choices.numberRow, session.policy, density.density) {
            with(density) {
                val gapX = 5.dp.toPx(); val gapY = 7.dp.toPx(); val width = keyWidth.toPx(); val height = keyHeight.toPx()
                when {
                    layout == Layout.TEXT && symbols -> KeyGrid.symbols(width, height, gapX, gapY)
                    layout == Layout.TEXT -> KeyGrid.letters(width, height, gapX, gapY, choices.numberRow)
                    else -> KeyGrid.pad(width, height, gapX, gapY, padExtras(session.policy))
                }
            }
        }
        val current by rememberUpdatedState(handler)
        val currentGrid by rememberUpdatedState(grid)
        var touched by remember { mutableIntStateOf(0) }
        var ended by remember { mutableStateOf<List<SwipePoint>>(emptyList()) }
        val gather = remember { Animatable(1f) }
        val scope = rememberCoroutineScope()
        val tracker = remember {
            TouchTracker(object : TouchActions {
                override fun tap(key: KeyBox) = current.key(key)
                override fun capsLock() = current.capsLock()
                override fun alternate(text: String) = current.character(text)
                override fun swipe(path: List<SwipePoint>) {
                    val live = currentGrid
                    val keys = live.swipeLayout ?: return
                    if (current.swipe(path.map { SwipePoint(it.x / live.unit, it.y / live.unit) }, keys)) {
                        ended = path.takeLast(TRAIL_POINTS)
                        scope.launch { gather.snapTo(0f); gather.animateTo(1f, tween(if (moving) 300 else 160, easing = LinearEasing)); ended = emptyList() }
                    }
                }
                override fun moveCursor(steps: Int) = current.moveCursor(steps)
                override fun deleteWords(count: Int) = current.deleteWords(count)
                override fun endDeleteWords() = current.endDeleteWords()
            })
        }
        SideEffect {
            tracker.grid = grid
            tracker.doubleTapShiftAllowed = session.active && layout == Layout.TEXT && !symbols && screen.panel == Panel.NONE
            tracker.swipeAllowed = screen.canSwipe && screen.panel != Panel.EMOJI_SEARCH
            tracker.gesturesAllowed = !session.policy.privateField && layout == Layout.TEXT && screen.panel != Panel.EMOJI_SEARCH && choices.slideSpace
            with(density) {
                tracker.slop = 12.dp.toPx(); tracker.cursorStep = 9.dp.toPx(); tracker.wordStep = 30.dp.toPx(); tracker.choiceWidth = 42.dp.toPx()
            }
        }
        // A finger that was down when the text box changed belongs to the old one.
        LaunchedEffect(session.generation, screen.panel, symbols) { tracker.cancel(); touched++ }
        val keysHeight = with(density) { grid.height.toDp() }
        val stripPx = with(density) { StripHeight.toPx() }
        val leftPx = with(density) { left.toPx() }

        Column(Modifier.fillMaxWidth()) {
            StripRow(screen, handler, choices, moving)
            if (!session.active || layout == Layout.UNSUPPORTED) {
                Text("This text box does not accept typing from a keyboard.", Modifier.padding(16.dp), colors.soft, fontSize = 15.sp)
            } else if (screen.panel == Panel.EMOJI || screen.panel == Panel.SAVED) {
                KeyboardPanel(screen, handler, keysHeight, keyHeight)
            } else {
                Box(Modifier.padding(start = left).size(keyWidth, keysHeight).pointerInput(tracker) {
                    coroutineScope {
                        var hold: Job? = null
                        var finger: PointerId? = null
                        fun wait() {
                            hold?.cancel()
                            val first = tracker.holdDelay ?: return
                            hold = launch {
                                var next: Long? = first
                                while (next != null) { delay(next); tracker.longPress(); touched++; next = tracker.holdDelay }
                            }
                        }
                        try {
                            awaitPointerEventScope {
                                while (true) {
                                    val event = awaitPointerEvent()
                                    event.changes.forEach { change ->
                                        when {
                                            change.changedToDown() -> {
                                                finger = change.id
                                                tracker.down(change.position.x, change.position.y)
                                                if (KeyboardSettings.choices.buzz) view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                                                wait()
                                            }
                                            change.id != finger -> Unit
                                            change.changedToUpIgnoreConsumed() -> {
                                                finger = null
                                                hold?.cancel()
                                                if (change.isConsumed) tracker.cancel() else tracker.up(change.uptimeMillis)
                                            }
                                            change.positionChanged() -> {
                                                change.historical.forEach { tracker.move(it.position.x, it.position.y) }
                                                tracker.move(change.position.x, change.position.y)
                                                if (tracker.holdDelay == null) hold?.cancel()
                                            }
                                        }
                                        change.consume()
                                    }
                                    touched++
                                }
                            }
                        } finally { hold?.cancel(); tracker.cancel() }
                    }
                }) {
                    Keys(grid, session, choices, screen.opened, moving, handler,
                        pressed = { touched; tracker.pressed?.id }, swiping = { touched; tracker.swiping })
                }
            }
        }
        if (hand != Hand.OFF && screen.panel == Panel.NONE) {
            Box(Modifier.align(if (hand == Hand.RIGHT) Alignment.TopStart else Alignment.TopEnd)
                .padding(top = StripHeight + (keysHeight - 88.dp) / 2, start = 2.dp, end = 2.dp).size(52.dp, 88.dp)
                .clip(RoundedCornerShape(26.dp)).background(colors.special)
                .clickable(role = Role.Button, onClickLabel = "Move the keys") {
                    KeyboardSettings.change { it.copy(hand = if (it.hand == Hand.LEFT) Hand.RIGHT else Hand.LEFT) }
                }.clearAndSetSemantics {
                    contentDescription = "Move keys to the other side"; role = Role.Button
                    onClick { KeyboardSettings.change { it.copy(hand = if (it.hand == Hand.LEFT) Hand.RIGHT else Hand.LEFT) }; true }
                }, contentAlignment = Alignment.Center) {
                Glyph(Glyph.OPEN, colors.onKey, Modifier.graphicsLayer { scaleX = if (hand == Hand.RIGHT) -1f else 1f })
            }
        }
        // The trail lies over the keys and the suggestions, and never takes a touch.
        if (choices.trail) Canvas(Modifier.matchParentSize()) {
            touched
            val line = 9.dp.toPx()
            if (tracker.swiping && moving) {
                drawTrail(tracker.trail.takeLast(TRAIL_POINTS), leftPx, stripPx, colors.accent, 1f, line)
            } else if (ended.size > 1 && gather.value < 1f) {
                val t = gather.value
                val eased = t * t * (3 - 2 * t)
                if (!moving) drawTrail(ended, leftPx, stripPx, colors.accent, 1 - t, line)
                else {
                    val goalX = size.width / 2 - leftPx
                    val goalY = StripHeight.toPx() / 2 - stripPx
                    drawTrail(ended.mapIndexed { i, p ->
                        val part = min(1f, eased * (1.15f + .5f * i / ended.size))
                        SwipePoint(p.x + (goalX - p.x) * part, p.y + (goalY - p.y) * part)
                    }, leftPx, stripPx, colors.accent, 1 - t * t * .85f, line * (1 - .5f * t))
                }
            }
        }
        HeldLayer({ touched; tracker.held }, leftPx, stripPx)
    }
}

private fun padExtras(policy: EditorPolicy): List<String> = when (policy.layout) {
    Layout.PHONE -> listOf("+", "*", "#")
    Layout.DATE -> listOf("/", ":", "-")
    else -> buildList { if (policy.decimal) add("."); if (policy.signed) add("-") }
}

@Composable private fun Keys(grid: KeyGrid, session: Session, choices: KeyboardChoices, opened: Int, moving: Boolean,
    handler: KeyboardHandler, pressed: () -> String?, swiping: () -> Boolean) {
    val density = LocalDensity.current
    val rise = remember { Animatable(1f) }
    LaunchedEffect(opened) {
        if (opened > 0 && moving) { rise.snapTo(0f); rise.animateTo(1f, tween(RISE_TOTAL, easing = LinearEasing)) } else rise.snapTo(1f)
    }
    val actions by rememberUpdatedState(handler)
    grid.keys.forEach { box ->
        key(box.id) {
            val down by remember { derivedStateOf { pressed() == box.id } }
            val hot by remember { derivedStateOf { swiping() } }
            val order = remember(box) {
                val row = box.centerY / grid.height
                (abs(box.centerX / grid.width - .5f) * 18 + (1 - row) * 5).coerceIn(0f, 14f)
            }
            Box(Modifier.offset { IntOffset(box.x.roundToInt(), box.y.roundToInt()) }
                .size(with(density) { box.width.toDp() }, with(density) { box.height.toDp() })
                .graphicsLayer {
                    val t = ((rise.value * RISE_TOTAL - order * 16) / RISE_KEY).coerceIn(0f, 1f)
                    val eased = if (t >= 1f) 1f else Bounce.transform(t)
                    val press = if (down && !hot) .93f else 1f
                    scaleX = (.7f + .3f * eased) * press; scaleY = scaleX
                    translationY = 22.dp.toPx() * (1 - eased)
                    alpha = min(1f, t * 2.5f)
                }) {
                KeyFace(box, session, choices, down, down && hot) { action ->
                    if (action) actions.capsLock() else actions.key(box)
                }
            }
        }
    }
}

@Composable private fun KeyFace(box: KeyBox, session: Session, choices: KeyboardChoices, down: Boolean, hot: Boolean,
    act: (long: Boolean) -> Unit) {
    val colors = LocalKeyboardColors.current
    val mode = session.mode
    val quiet = box.kind == KeyKind.SHIFT || box.kind == KeyKind.DELETE || box.kind == KeyKind.MODE
    val strong = box.kind == KeyKind.ACTION || box.kind == KeyKind.SHIFT && mode.uppercase
    val base = when { strong -> colors.accent; quiet -> colors.special; else -> colors.key }
    val fill by animateColorAsState(if (down && !strong) colors.tint else base, if (down) snap() else tween(220), label = "key")
    val ink = when { strong -> colors.onAccent; down -> colors.onTint; else -> colors.onKey }
    val label = when (box.kind) {
        KeyKind.LETTER -> mode.character(box.id[0])
        KeyKind.MODE -> if (mode.symbols) "ABC" else "?123"
        KeyKind.SPACE -> "English"
        else -> box.id
    }
    val spoken = when (box.kind) {
        KeyKind.SHIFT -> mode.shiftLabel
        KeyKind.DELETE -> "Delete"
        KeyKind.MODE -> if (mode.symbols) "Letters" else "Numbers and symbols"
        KeyKind.SPACE -> "Space"
        KeyKind.ACTION -> session.policy.actionLabel
        else -> label
    }
    val round = when { box.kind == KeyKind.ACTION -> 23.dp; hot -> 18.dp; else -> 11.dp }
    Box(Modifier.fillMaxSize()
        .drawBehind {
            val corner = CornerRadius(min(round.toPx(), size.height / 2))
            if (!quiet && !strong) drawRoundRect(colors.keyEdge, Offset(0f, 1.dp.toPx()), size, corner)
            drawRoundRect(fill, Offset.Zero, Size(size.width, size.height), corner)
        }
        .clearAndSetSemantics {
            contentDescription = spoken
            role = Role.Button
            onClick { act(false); true }
            if (box.kind == KeyKind.SHIFT) onLongClick("Caps lock") { act(true); true }
        }, contentAlignment = Alignment.Center) {
        val glyph = when (box.kind) {
            KeyKind.SHIFT -> when (mode.letterCase) { LetterCase.CAPS_LOCK -> Glyph.CAPS; LetterCase.SHIFT -> Glyph.SHIFT_ON; else -> Glyph.SHIFT }
            KeyKind.DELETE -> Glyph.DELETE
            KeyKind.ACTION -> actionGlyph(session.policy.actionLabel)
            else -> null
        }
        if (glyph != null) Glyph(glyph, ink)
        else FixedText(label, when (box.kind) { KeyKind.MODE -> 15.dp; KeyKind.SPACE -> 13.dp; else -> 22.dp } * choices.letters.scale,
            if (box.kind == KeyKind.SPACE && !down) colors.soft else ink)
        if (box.hint != null) Box(Modifier.align(Alignment.TopEnd).padding(top = 2.dp, end = 5.dp)) { FixedText(box.hint, 11.dp, colors.soft) }
    }
}

private fun actionGlyph(label: String): Glyph = when (label) {
    "Search" -> Glyph.SEARCH
    "Send" -> Glyph.SEND
    "Done" -> Glyph.DONE
    "Previous" -> Glyph.BACK
    "Enter" -> Glyph.NEXT_LINE
    else -> Glyph.GO
}

/** Key letters follow the key size, not the phone's text size: a larger letter has its own setting. */
@Composable internal fun FixedText(text: String, size: Dp, color: Color, weight: FontWeight = FontWeight.Normal, modifier: Modifier = Modifier) {
    val sp = with(LocalDensity.current) { size.toSp() }
    Text(text, modifier, color, fontSize = sp, fontWeight = weight, maxLines = 1, softWrap = false, overflow = TextOverflow.Clip, lineHeight = sp * 1.2f)
}

@Composable private fun StripRow(screen: KeyboardScreen, handler: KeyboardHandler, choices: KeyboardChoices, moving: Boolean) {
    val colors = LocalKeyboardColors.current
    Row(Modifier.fillMaxWidth().height(StripHeight), verticalAlignment = Alignment.CenterVertically) {
        val policy = screen.session.policy
        when {
            policy.privateField -> {
                Row(Modifier.weight(1f).padding(horizontal = 10.dp).clearAndSetSemantics {
                    contentDescription = "Private box. Nothing is suggested or kept."
                }, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                    Glyph(Glyph.LOCK, colors.soft, size = 20.dp)
                    FixedText("Private box. Nothing is suggested or kept.", 14.dp, colors.soft)
                }
                if (screen.offerSwitch) Tool(Glyph.GLOBE, "Switch keyboard", false, Modifier.width(56.dp), handler::switchKeyboard)
            }
            screen.panel == Panel.EMOJI_SEARCH -> EmojiSearchRow(screen, handler)
            screen.panel == Panel.NONE && !screen.toolsOpen && screen.strip.chips.any { it != null } -> {
                Tool(Glyph.BOARD, "Show toolbar", false, Modifier.width(44.dp)) { handler.toggleTools(screen.session.generation) }
                Chips(screen.strip, screen.session.generation, handler, moving)
            }
            screen.panel == Panel.NONE && screen.toolsOpen && policy.layout == Layout.TEXT -> {
                Tool(Glyph.BACK, "Back to suggestions", false, Modifier.width(44.dp)) { handler.toggleTools(screen.session.generation) }
                Row(Modifier.weight(1f).horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically) {
                    val generation = screen.session.generation
                    val width = Modifier.width(50.dp)
                    Tool(Glyph.EMOJI, "Emoji", false, width) { handler.panel(Panel.EMOJI) }
                    Tool(Glyph.SAVED, "Saved items", false, width) { handler.panel(Panel.SAVED) }
                    Tool(Glyph.SEARCH, "Dictionary", false, width) { handler.dictionary(generation) }
                    Tool(Glyph.BACK, "Cursor left", false, width) { handler.editAction(generation, EditorTool.LEFT) }
                    Tool(Glyph.GO, "Cursor right", false, width) { handler.editAction(generation, EditorTool.RIGHT) }
                    TextTool("All", "Select all", width) { handler.editAction(generation, EditorTool.SELECT_ALL) }
                    Tool(Glyph.COPY, "Copy selection", false, width) { handler.editAction(generation, EditorTool.COPY) }
                    TextTool("Cut", "Cut selection", width) { handler.editAction(generation, EditorTool.CUT) }
                    TextTool("Paste", "Paste from Android clipboard", width) { handler.editAction(generation, EditorTool.PASTE) }
                    TextTool("Undo", "Undo last typing correction", width) { handler.editAction(generation, EditorTool.UNDO) }
                    Tool(Glyph.HAND, "One-handed", choices.hand != Hand.OFF, width) {
                        KeyboardSettings.change { it.copy(hand = if (it.hand == Hand.OFF) Hand.RIGHT else Hand.OFF) }
                    }
                    Tool(null, "Number row", choices.numberRow, width) { KeyboardSettings.change { it.copy(numberRow = !it.numberRow) } }
                    Tool(Glyph.SETTINGS, "Settings", false, width, handler::settings)
                    if (screen.offerSwitch) Tool(Glyph.GLOBE, "Switch keyboard", false, width, handler::switchKeyboard)
                }
            }
            policy.layout != Layout.TEXT -> {
                Spacer(Modifier.weight(1f))
                if (screen.offerSwitch) Tool(Glyph.GLOBE, "Switch keyboard", false, Modifier.width(56.dp), handler::switchKeyboard)
                Tool(Glyph.SETTINGS, "Settings", false, Modifier.width(56.dp), handler::settings)
            }
            else -> {
                val each = Modifier.weight(1f)
                Tool(Glyph.EMOJI, "Emoji", screen.panel == Panel.EMOJI, each) { handler.panel(if (screen.panel == Panel.EMOJI) Panel.NONE else Panel.EMOJI) }
                Tool(Glyph.SAVED, "Saved items", screen.panel == Panel.SAVED, each) { handler.panel(if (screen.panel == Panel.SAVED) Panel.NONE else Panel.SAVED) }
                Tool(Glyph.HAND, "One-handed", choices.hand != Hand.OFF, each) {
                    KeyboardSettings.change { it.copy(hand = if (it.hand == Hand.OFF) Hand.RIGHT else Hand.OFF) }
                }
                Tool(null, "Number row", choices.numberRow, each) { KeyboardSettings.change { it.copy(numberRow = !it.numberRow) } }
                Tool(Glyph.SETTINGS, "Settings", false, each, handler::settings)
                if (screen.panel == Panel.NONE) Tool(Glyph.OPEN, "More tools", false, each) { handler.toggleTools(screen.session.generation) }
                if (screen.offerSwitch) Tool(Glyph.GLOBE, "Switch keyboard", false, each, handler::switchKeyboard)
            }
        }
    }
}

@Composable private fun Tool(glyph: Glyph?, label: String, on: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val colors = LocalKeyboardColors.current
    Box(modifier.height(44.dp).padding(horizontal = 1.dp).clip(RoundedCornerShape(14.dp)).background(if (on) colors.tint else Color.Transparent)
        .clickable(role = Role.Button, onClick = onClick)
        .clearAndSetSemantics { contentDescription = label; role = Role.Button; selected = on; onClick { onClick(); true } },
        contentAlignment = Alignment.Center) {
        val ink = if (on) colors.onTint else colors.onKey
        if (glyph != null) Glyph(glyph, ink) else FixedText("123", 14.dp, ink, FontWeight.Bold)
    }
}

@Composable private fun TextTool(text: String, label: String, modifier: Modifier, action: () -> Unit) {
    val colors = LocalKeyboardColors.current
    Box(modifier.height(44.dp).clickable(role = Role.Button, onClick = action)
        .clearAndSetSemantics { contentDescription = label; role = Role.Button; onClick { action(); true } },
        contentAlignment = Alignment.Center) { FixedText(text, 13.dp, colors.onKey) }
}

@Composable private fun RowScope.Chips(strip: Strip, generation: Long, handler: KeyboardHandler, moving: Boolean) {
    val colors = LocalKeyboardColors.current
    val pop = remember { Animatable(1f) }
    var seen by remember { mutableIntStateOf(strip.fresh) }
    LaunchedEffect(strip.fresh) {
        if (strip.fresh != seen && moving) { seen = strip.fresh; pop.snapTo(.6f); pop.animateTo(1f, tween(300, easing = CubicBezierEasing(.2f, 1.5f, .4f, 1f))) }
        seen = strip.fresh
    }
    strip.chips.forEachIndexed { index, chip ->
        if (index > 0) Box(Modifier.width(1.dp).height(20.dp).background(colors.soft.copy(alpha = .35f)))
        // Changing the shown suggestion invalidates the old touch target, including
        // a pointer that was already down when the editor or strip changed.
        key(generation, strip, index) {
            Box(Modifier.weight(1f).height(44.dp).clip(RoundedCornerShape(14.dp))
                .then(if (chip == null) Modifier else Modifier.clickable(role = Role.Button) { handler.choose(index, generation, strip) }
                    .clearAndSetSemantics { contentDescription = spoken(chip); role = Role.Button; onClick { handler.choose(index, generation, strip); true } })
                .padding(horizontal = 6.dp), contentAlignment = Alignment.Center) {
                if (chip != null) Text(if (chip.kind == ChipKind.KEEP_TYPED) "“${chip.text}”" else chip.text.trimEnd(),
                    Modifier.graphicsLayer { if (chip.kind == ChipKind.MAIN) { scaleX = pop.value; scaleY = pop.value; alpha = min(1f, pop.value * 1.4f - .4f) } },
                    if (chip.kind == ChipKind.MAIN) colors.accent else colors.onKey, fontSize = 17.sp,
                    fontWeight = if (chip.kind == ChipKind.MAIN) FontWeight.SemiBold else FontWeight.Normal,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

private fun spoken(chip: Chip): String = when (chip.kind) {
    ChipKind.MAIN -> "Suggestion, chosen: ${chip.text}"
    ChipKind.WORD -> "Suggestion: ${chip.text}"
    ChipKind.KEEP_TYPED -> "Keep what you typed: ${chip.text}"
    ChipKind.NEXT -> "Next word: ${chip.text}"
    ChipKind.GRAMMAR -> "Grammar suggestion: ${chip.text.trimEnd()}"
}

@Composable private fun HeldLayer(held: () -> HeldChoices?, left: Float, top: Float) {
    held()?.let { HeldPopup(it, left, top) }
}

@Composable private fun HeldPopup(held: HeldChoices, left: Float, top: Float) {
    val colors = LocalKeyboardColors.current
    val density = LocalDensity.current
    val height = 54.dp
    val y = with(density) { (top + held.key.y - height.toPx() - 5.dp.toPx()).coerceAtLeast(0f) }
    Row(Modifier.offset { IntOffset((left + held.left).roundToInt(), y.roundToInt()) }.height(height)
        .shadow(8.dp, RoundedCornerShape(16.dp)).background(colors.key).padding(vertical = 4.dp)
        .clearAndSetSemantics { contentDescription = "Choices for ${held.key.id}"; stateDescription = held.choices[held.index] }) {
        held.choices.forEachIndexed { index, choice ->
            val on = index == held.index
            Box(Modifier.width(with(density) { held.cell.toDp() }).fillMaxHeight().padding(horizontal = 2.dp).clip(RoundedCornerShape(12.dp))
                .background(if (on) colors.accent else Color.Transparent), contentAlignment = Alignment.Center) {
                FixedText(choice, 21.dp, if (on) colors.onAccent else colors.onKey)
            }
        }
    }
}

private const val TRAIL_POINTS = 60
private const val RISE_KEY = 420f
private const val RISE_TOTAL = 650
