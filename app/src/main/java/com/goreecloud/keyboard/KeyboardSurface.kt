package com.goreecloud.keyboard

import android.content.res.Configuration
import android.graphics.Rect
import android.view.HapticFeedbackConstants
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.changedToDown
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.goreecloud.keyboard.clipboard.ClipColor
import com.goreecloud.keyboard.live.Chip
import com.goreecloud.keyboard.live.ChipKind
import com.goreecloud.keyboard.live.EmojiCatalog
import com.goreecloud.keyboard.live.Strip
import com.goreecloud.keyboard.online.AiScreen
import com.goreecloud.keyboard.settings.Hand
import com.goreecloud.keyboard.settings.KeyboardChoices
import com.goreecloud.keyboard.settings.KeyboardSettings
import com.goreecloud.keyboard.settings.Tool
import com.goreecloud.keyboard.snippets.Snippets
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

internal enum class Panel { NONE, EMOJI, EMOJI_SEARCH, SAVED, CLIP, SNIPPETS, EDIT, TOOLS, AI }

/** One saved item as the keyboard shows it. The text leaves memory when the panel closes. */
internal class PanelClip(val id: String, val text: String, val color: ClipColor, val pinned: Boolean, val expiresAt: Long)
internal sealed interface SavedState {
    data object Loading : SavedState
    /** The phone is locked. What was copied is not for someone who only picks it up. */
    data object Locked : SavedState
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
    /** The copied item whose menu is open. */
    val clip: String? = null,
    /** The copied item that is being added to another one. */
    val joining: String? = null,
    /** The words whose grammar suggestion the person turned down. */
    val kept: String? = null,
    val ai: AiScreen? = null,
    /** A short answer in the row above the keys, such as why a tool did nothing. */
    val note: String? = null,
    val hasSelection: Boolean = false,
    /** In the editing panel: the arrows select instead of only moving. */
    val selecting: Boolean = false,
    /** Rises each time the keyboard opens. */
    val opened: Int = 0,
)

internal interface KeyboardHandler {
    /** [touch] is where a letter was hit, in the units of the swipe layout. It is used for the word being typed and then dropped. */
    fun key(key: KeyBox, touch: SwipePoint? = null)
    fun capsLock()
    fun character(text: String)
    fun swipe(path: List<SwipePoint>, layout: SwipeLayout): Boolean
    fun moveCursor(steps: Int)
    fun deleteWords(count: Int)
    fun endDeleteWords()
    fun choose(index: Int, generation: Long, expected: Strip)
    fun panel(panel: Panel)
    fun tool(tool: Tool)
    fun keepGrammar(generation: Long, expected: Strip)
    fun clip(clip: PanelClip)
    fun act(action: ClipAction, clip: PanelClip)
    fun recolor(clip: PanelClip, color: ClipColor)
    fun join(target: PanelClip)
    fun clearUnpinned()
    fun write(text: String)
    /** Sends the text of the AI panel with this wish. Only ever called by a tap. */
    fun ask(wish: String)
    fun stopAsking()
    fun useAnswer()
    fun open(page: Page)
    /** Where the floating keyboard is in its window, or null when it does not float. */
    fun area(place: Rect?)
    fun edit(generation: Long, tool: EditorTool)
    fun emoji(text: String)
    fun paste(clip: PanelClip)
    fun switchKeyboard()
}

private val PlainKeys = SwipeLayout.qwerty().centers
internal val StripHeight = 50.dp
/** What lights up when a tool or word is pressed. The place that can be touched is higher, but must not seem to reach the keys. */
internal val MarkHeight = 38.dp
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
    val landscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    if (choices.floating && !landscape) Floating(handler, choices) { KeyboardBody(screen, handler, choices.copy(hand = Hand.OFF)) }
    else {
        LaunchedEffect(Unit) { handler.area(null) }
        val top = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
        Box(Modifier.fillMaxWidth().clip(top).background(colors.line).padding(top = 1.dp).clip(top).background(colors.board).windowInsetsPadding(touchInsets)
            .padding(start = 4.dp, end = 4.dp, bottom = 8.dp)) {
            KeyboardBody(screen, handler, choices)
        }
    }
}

/** A smaller keyboard that stands over the page. The bar below the keys moves it. */
@Composable private fun Floating(handler: KeyboardHandler, choices: KeyboardChoices, content: @Composable () -> Unit) {
    val colors = LocalKeyboardColors.current
    val density = LocalDensity.current
    val bars = WindowInsets.navigationBars.only(WindowInsetsSides.Bottom)
    BoxWithConstraints(Modifier.fillMaxWidth().height((LocalConfiguration.current.screenHeightDp * .84f).dp).windowInsetsPadding(bars)) {
        val width = minOf(maxWidth * .84f, 420.dp)
        var tall by remember { mutableIntStateOf(0) }
        var moved by remember(choices.floatX, choices.floatY) { mutableStateOf(Offset.Zero) }
        val freeX = with(density) { (maxWidth - width).toPx() }.coerceAtLeast(1f)
        val freeY = (with(density) { maxHeight.toPx() } - tall).coerceAtLeast(1f)
        val x = (freeX * choices.floatX / 1000f + moved.x).coerceIn(0f, freeX)
        val y = (freeY * choices.floatY / 1000f + moved.y).coerceIn(0f, freeY)
        val place by rememberUpdatedState(Offset(x, y))
        val free by rememberUpdatedState(Offset(freeX, freeY))
        Column(Modifier.offset { IntOffset(x.roundToInt(), y.roundToInt()) }.width(width).onSizeChanged { tall = it.height }
            .onGloballyPositioned { at -> val b = at.boundsInWindow(); handler.area(Rect(b.left.toInt(), b.top.toInt(), b.right.toInt(), b.bottom.toInt())) }
            .shadow(10.dp, RoundedCornerShape(24.dp)).clip(RoundedCornerShape(24.dp)).background(colors.board).padding(horizontal = 4.dp)) {
            content()
            Row(Modifier.fillMaxWidth().height(40.dp), verticalAlignment = Alignment.CenterVertically) {
                Spacer(Modifier.width(44.dp))
                Box(Modifier.weight(1f).fillMaxHeight().pointerInput(Unit) {
                    detectDragGestures(onDragEnd = {
                        val end = place; val room = free
                        KeyboardSettings.change { it.copy(floatX = (end.x / room.x * 1000).roundToInt().coerceIn(0, 1000), floatY = (end.y / room.y * 1000).roundToInt().coerceIn(0, 1000)) }
                    }, onDragCancel = { moved = Offset.Zero }) { change, by -> change.consume(); moved += by }
                }.clearAndSetSemantics {
                    contentDescription = "Move the keyboard"
                    customActions = listOf("Up" to -150, "Down" to 150).map { (name, by) -> CustomAccessibilityAction(name) {
                        KeyboardSettings.change { it.copy(floatY = (it.floatY + by).coerceIn(0, 1000)) }; true } }
                }, contentAlignment = Alignment.Center) { Box(Modifier.size(54.dp, 5.dp).clip(CircleShape).background(colors.soft)) }
                Box(Modifier.size(44.dp, 40.dp).clickable(role = Role.Button) { KeyboardSettings.change { it.copy(floating = false) } }
                    .clearAndSetSemantics { contentDescription = "Put the keyboard back"; role = Role.Button; onClick { KeyboardSettings.change { it.copy(floating = false) }; true } },
                    contentAlignment = Alignment.Center) { Glyph(Glyph.LINE_DOWN, colors.onKey, size = 20.dp) }
            }
        }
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
        val grid = remember(keyWidth, keyHeight, layout, symbols, choices.numberRow, choices.commaKey, session.policy, density.density) {
            with(density) {
                val gapX = 5.dp.toPx(); val gapY = 7.dp.toPx(); val width = keyWidth.toPx(); val height = keyHeight.toPx()
                when {
                    layout == Layout.TEXT && symbols -> KeyGrid.symbols(width, height, gapX, gapY)
                    layout == Layout.TEXT -> KeyGrid.letters(width, height, gapX, gapY, choices.numberRow, choices.commaKey)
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
                override fun letter(key: KeyBox, x: Float, y: Float) {
                    val live = currentGrid
                    val own = live.swipeLayout?.centers?.get(key.id[0])
                    val plain = PlainKeys[key.id[0]]
                    // The word list thinks in keys of one size. What counts is how far from the middle of the key the finger was.
                    current.key(key, if (own == null || plain == null) null else SwipePoint(plain.x + x / live.unit - own.x, plain.y + (y / live.unit - own.y)))
                }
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
            tracker.holdMs = choices.hold.millis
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

        var arranging by remember(screen.panel) { mutableStateOf(false) }
        Column(Modifier.fillMaxWidth()) {
            StripRow(screen, handler, choices, moving, arranging) { arranging = !arranging }
            if (!session.active || layout == Layout.UNSUPPORTED) {
                Text("This text box does not accept typing from a keyboard.", Modifier.padding(16.dp), colors.soft, fontSize = 15.sp)
            } else if (screen.panel == Panel.EMOJI) {
                KeyboardPanel(screen, handler, keysHeight, keyHeight)
            } else if (screen.panel == Panel.TOOLS) {
                ToolsPanel(handler, keysHeight, arranging)
            } else if (screen.panel == Panel.SAVED) {
                CopiedPanel(screen, handler, keysHeight)
            } else if (screen.panel == Panel.CLIP) {
                ClipMenu(screen, handler, keysHeight)
            } else if (screen.panel == Panel.SNIPPETS) {
                SnippetPanel(handler, Snippets.all, keysHeight)
            } else if (screen.panel == Panel.AI && screen.ai != null) {
                AiPanel(screen.ai, handler, keysHeight)
            } else if (screen.panel == Panel.EDIT) {
                EditPanel(screen, handler, keysHeight)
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
                                                keyFeedback(view, tracker.pressed?.kind)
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
    val quiet = box.kind == KeyKind.SHIFT || box.kind == KeyKind.DELETE || box.kind == KeyKind.MODE || box.kind == KeyKind.EMOJI
    val strong = box.kind == KeyKind.ACTION || box.kind == KeyKind.SHIFT && mode.uppercase
    val base = when { strong -> colors.accent; quiet -> colors.special; else -> colors.key }
    val fill by animateColorAsState(if (down && !strong) colors.tint else base, if (down) snap() else tween(220), label = "key")
    val ink = when { strong -> colors.onAccent; down -> colors.onTint; else -> colors.onKey }
    val label = when (box.kind) {
        KeyKind.LETTER -> mode.character(box.id[0])
        KeyKind.MODE -> if (mode.symbols) "ABC" else "?123"
        else -> box.id
    }
    val spoken = when (box.kind) {
        KeyKind.SHIFT -> mode.shiftLabel
        KeyKind.DELETE -> "Delete"
        KeyKind.MODE -> if (mode.symbols) "Letters" else "Numbers and symbols"
        KeyKind.SPACE -> "Space"
        KeyKind.EMOJI -> "Emoji"
        KeyKind.ACTION -> session.policy.actionLabel
        else -> label
    }
    val round = when { box.kind == KeyKind.ACTION -> 30.dp; hot -> 20.dp; else -> colors.shape.radius }
    Box(Modifier.fillMaxSize()
        .keyFace(colors, fill, round, filled = quiet || strong || down)
        .clearAndSetSemantics {
            contentDescription = spoken
            role = Role.Button
            onClick { act(false); true }
            if (box.kind == KeyKind.SHIFT) onLongClick("Caps lock") { act(true); true }
        }, contentAlignment = Alignment.Center) {
        val glyph = when (box.kind) {
            KeyKind.SHIFT -> when (mode.letterCase) { LetterCase.CAPS_LOCK -> Glyph.CAPS; LetterCase.SHIFT -> Glyph.SHIFT_ON; else -> Glyph.SHIFT }
            KeyKind.DELETE -> Glyph.DELETE
            KeyKind.EMOJI -> Glyph.EMOJI
            KeyKind.ACTION -> actionGlyph(session.policy.actionLabel)
            else -> null
        }
        if (glyph != null) Glyph(glyph, ink)
        else if (box.kind == KeyKind.SPACE) Ribbon(if (down) ink else colors.accent)
        else FixedText(label, (if (box.kind == KeyKind.MODE) 15.dp else 23.dp) * choices.letters.scale, ink)
        if (box.hint != null) Box(Modifier.align(Alignment.TopEnd).padding(top = 2.dp, end = 5.dp)) { FixedText(box.hint, 11.dp, colors.soft) }
    }
}

/** The mark of Keyboard on its space bar. */
@Composable internal fun Ribbon(color: Color) {
    val path = remember { androidx.compose.ui.graphics.vector.PathParser().parsePathString("M4 15C18 4 28 4 40 12S62 20 76 11S98 4 112 11").toPath() }
    Canvas(Modifier.fillMaxWidth(.72f).widthIn(max = 116.dp).height(24.dp)) {
        val factor = size.width / 116f
        translate(top = (size.height - 24f * factor) / 2) { scale(factor, factor, Offset.Zero) { drawPath(path, color, style = Stroke(2f, cap = StrokeCap.Round)) } }
    }
}

/** What a key gives back to the finger and the ear, as chosen in settings. */
internal fun keyFeedback(view: android.view.View, kind: KeyKind?) {
    val choices = KeyboardSettings.choices
    if (choices.buzz) view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
    if (choices.sound) view.context.getSystemService(android.media.AudioManager::class.java)?.playSoundEffect(when (kind) {
        KeyKind.DELETE -> android.media.AudioManager.FX_KEYPRESS_DELETE
        KeyKind.SPACE -> android.media.AudioManager.FX_KEYPRESS_SPACEBAR
        KeyKind.ACTION -> android.media.AudioManager.FX_KEYPRESS_RETURN
        else -> android.media.AudioManager.FX_KEYPRESS_STANDARD
    }, -1f)
}

internal fun actionGlyph(label: String): Glyph = when (label) {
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

@Composable private fun StripRow(screen: KeyboardScreen, handler: KeyboardHandler, choices: KeyboardChoices, moving: Boolean, arranging: Boolean, arrange: () -> Unit) {
    val colors = LocalKeyboardColors.current
    Row(Modifier.fillMaxWidth().height(StripHeight), verticalAlignment = Alignment.CenterVertically) {
        val policy = screen.session.policy
        val chips = screen.strip.chips
        val first = chips.firstOrNull()
        val grammar = first?.takeIf { it.kind == ChipKind.GRAMMAR && it.original != screen.kept }
        val words = chips.withIndex().any { (i, chip) -> chip != null && !(i == 0 && chip.kind == ChipKind.GRAMMAR) }
        val letters = { handler.panel(Panel.NONE) }
        when {
            policy.privateField -> {
                Row(Modifier.weight(1f).padding(horizontal = 10.dp).clearAndSetSemantics {
                    contentDescription = "Private box. Nothing is suggested or kept."
                }, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                    Glyph(Glyph.LOCK, colors.soft, size = 20.dp)
                    FixedText("Private box. Nothing is suggested or kept.", 14.dp, colors.soft)
                }
                if (screen.offerSwitch) RowButton(Glyph.GLOBE, "Switch keyboard", null, Modifier.width(56.dp), handler::switchKeyboard)
            }
            policy.layout != Layout.TEXT && screen.panel == Panel.NONE -> {
                Spacer(Modifier.weight(1f))
                if (screen.offerSwitch) RowButton(Glyph.GLOBE, "Switch keyboard", null, Modifier.width(56.dp), handler::switchKeyboard)
                RowButton(Glyph.SETTINGS, "Settings", null, Modifier.width(56.dp)) { handler.tool(Tool.SETTINGS) }
            }
            else -> when (screen.panel) {
                Panel.EMOJI_SEARCH -> EmojiSearchRow(screen, handler)
                Panel.EMOJI -> PanelTitle("Emoji", letters)
                Panel.EDIT -> PanelTitle("Edit", letters)
                Panel.TOOLS -> PanelTitle(if (arranging) "Tap the tools to pin" else "Tools", letters, action = if (arranging) "Done" else "Pin", act = arrange)
                Panel.SAVED -> if (screen.joining != null) PanelTitle("Add to which item?", { handler.panel(Panel.SAVED) }, "Back to what you copied")
                    else PanelTitle("Copied", letters, action = "Clear unpinned".takeIf { (screen.saved as? SavedState.Ready)?.items?.any { !it.pinned } == true }, act = handler::clearUnpinned)
                Panel.CLIP -> PanelTitle("This item", { handler.panel(Panel.SAVED) }, "Back to what you copied", "Done", letters)
                Panel.SNIPPETS -> PanelTitle("Snippets", letters, action = "Add") { handler.open(Page.SNIPPETS) }
                Panel.AI -> PanelTitle(if (screen.ai?.translate == true) "Translate" else "Write it better", letters, action = "Try again".takeIf { screen.ai?.chosen != null && !screen.ai.busy }) { screen.ai?.chosen?.let(handler::ask) }
                Panel.NONE -> {
                    RowButton(Glyph.GRID, "Show the tools", null, Modifier.width(46.dp)) { handler.panel(Panel.TOOLS) }
                    when {
                        screen.note != null -> Text(screen.note, Modifier.weight(1f).padding(horizontal = 8.dp), colors.onKey, fontSize = 15.sp, maxLines = 2, lineHeight = 19.sp, overflow = TextOverflow.Ellipsis)
                        grammar != null -> GrammarRow(grammar, screen, handler)
                        words -> Chips(screen.strip, screen.session.generation, handler, moving)
                        else -> {
                            choices.rowTools.forEach { RowTool(it, choices, Modifier.weight(1f)) { handler.tool(it) } }
                            if (screen.offerSwitch) RowButton(Glyph.GLOBE, "Switch keyboard", null, Modifier.weight(1f), handler::switchKeyboard)
                        }
                    }
                }
            }
        }
    }
}

/** What would change, from and to, and a way to say no. */
@Composable private fun RowScope.GrammarRow(chip: Chip, screen: KeyboardScreen, handler: KeyboardHandler) {
    val colors = LocalKeyboardColors.current
    val generation = screen.session.generation
    val strip = screen.strip
    // Only what changes is shown, so that it fits: "could of" and "could have", without the "been" after both.
    val old = chip.original.orEmpty().trim().split(' '); val new = chip.text.trim().split(' ')
    val same = old.asReversed().zip(new.asReversed()).takeWhile { it.first == it.second }.size.coerceAtMost(minOf(old.size, new.size) - 1)
    key(generation, strip) {
        Row(Modifier.weight(1f).height(40.dp).clip(CircleShape).background(colors.tint).clickable(role = Role.Button) { handler.choose(0, generation, strip) }
            .clearAndSetSemantics { contentDescription = spoken(chip); role = Role.Button; onClick { handler.choose(0, generation, strip); true } }
            .padding(horizontal = 14.dp), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally), verticalAlignment = Alignment.CenterVertically) {
            Text(old.dropLast(same).joinToString(" "), Modifier.weight(1f, fill = false), colors.onTint.copy(alpha = .85f), fontSize = 16.sp, textDecoration = TextDecoration.LineThrough, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Glyph(Glyph.GO, colors.onTint, size = 17.dp)
            Text(new.dropLast(same).joinToString(" "), Modifier.weight(1.2f, fill = false), colors.onTint, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Box(Modifier.height(44.dp).clip(RoundedCornerShape(22.dp)).clickable(role = Role.Button) { handler.keepGrammar(generation, strip) }.padding(horizontal = 14.dp), contentAlignment = Alignment.Center) {
            Text("Keep", color = colors.onKey, fontSize = 15.sp, fontWeight = FontWeight.Medium)
        }
    }
}

@Composable private fun RowScope.Chips(strip: Strip, generation: Long, handler: KeyboardHandler, moving: Boolean) {
    val colors = LocalKeyboardColors.current
    val pop = remember { Animatable(1f) }
    var seen by remember { mutableIntStateOf(strip.fresh) }
    LaunchedEffect(strip.fresh) {
        if (strip.fresh != seen && moving) { seen = strip.fresh; pop.snapTo(.6f); pop.animateTo(1f, tween(300, easing = CubicBezierEasing(.2f, 1.5f, .4f, 1f))) }
        seen = strip.fresh
    }
    // A grammar suggestion that was turned down is not a word to choose. The places of the others stay as they are.
    val shown = strip.chips.withIndex().filter { it.value?.kind != ChipKind.GRAMMAR }
    val middle = if (shown.any { it.value?.kind == ChipKind.MAIN }) shown.first { it.value?.kind == ChipKind.MAIN }.index else shown.getOrNull(if (shown.size > 1) 1 else 0)?.index
    shown.forEach { (index, chip) ->
        // Changing the shown suggestion invalidates the old touch target, including
        // a pointer that was already down when the editor or strip changed.
        key(generation, strip, index) {
            val touch = remember { MutableInteractionSource() }
            val main = index == middle
            val phrase = chip?.text?.trim()?.indexOf(' ') ?: -1
            Box(Modifier.weight(if (phrase > 0) 1.7f else if ((chip?.text?.length ?: 0) > 8) 1.5f else if (main) 1.2f else 1f).height(44.dp)
                .then(if (chip == null) Modifier else Modifier.clickable(touch, null, role = Role.Button) { handler.choose(index, generation, strip) }
                    .clearAndSetSemantics { contentDescription = spoken(chip); role = Role.Button; onClick { handler.choose(index, generation, strip); true } }),
                contentAlignment = Alignment.Center) {
                Box(Modifier.fillMaxWidth().padding(horizontal = 2.dp).height(MarkHeight).clip(CircleShape).background(if (main && chip != null) colors.tint else Color.Transparent)
                    .indication(touch, LocalIndication.current))
                if (chip != null) {
                    val ink = if (main) colors.onTint else colors.onKey
                    val text = chip.text.trimEnd()
                    Text(buildAnnotatedString {
                        if (chip.kind == ChipKind.KEEP_TYPED) append("“$text”")
                        else if (phrase > 0) {
                            // The first word is the next one; the rest of the phrase comes along.
                            append(text.take(phrase)); withStyle(SpanStyle(ink.copy(alpha = .85f), fontWeight = FontWeight.Normal)) { append(text.drop(phrase)) }
                        } else append(text)
                    }, Modifier.padding(horizontal = 9.dp).graphicsLayer { if (chip.kind == ChipKind.MAIN) { scaleX = pop.value; scaleY = pop.value; alpha = min(1f, pop.value * 1.4f - .4f) } },
                        ink, fontSize = 17.sp, fontWeight = if (main) FontWeight.SemiBold else FontWeight.Normal, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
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
    ChipKind.JOIN -> "With a hyphen: ${chip.text}"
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
