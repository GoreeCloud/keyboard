package com.goreecloud.keyboard

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** First use: what it is, the two steps Android needs, and one swiped word. It can be left at any time. */
@Composable internal fun SetupWizard(enabled: Boolean, selected: Boolean, allow: () -> Unit, choose: () -> Unit, welcome: (Boolean) -> Unit, finish: () -> Unit) {
    var step by remember { mutableIntStateOf(0) }
    LaunchedEffect(selected) { if (selected && step == 1) step = 2 }
    LaunchedEffect(step) { welcome(step == 0) }
    BackHandler(step > 0) { step-- }
    when (step) {
        0 -> Welcome(next = { step = if (selected) 2 else 1 }, later = finish)
        1 -> TurnOn(enabled, selected, allow, choose, next = { step = 2 }, later = finish)
        else -> FirstWord(finish)
    }
}

@Composable private fun Welcome(next: () -> Unit, later: () -> Unit) {
    val colors = LocalKeyboardColors.current
    BoxWithConstraints(Modifier.fillMaxSize().background(colors.page)) {
        val art = maxHeight * .46f
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
            SetupArt(Modifier.fillMaxWidth().height(art))
            Column(Modifier.padding(horizontal = 26.dp).padding(top = 26.dp)) {
                Image(painterResource(R.drawable.ic_keyboard), null, Modifier.size(56.dp))
                Text("Your words.\nYour rhythm.", Modifier.padding(top = 16.dp).semantics { heading() }, colors.onKey, fontSize = 36.sp,
                    fontWeight = FontWeight.SemiBold, letterSpacing = (-.8).sp, lineHeight = 40.sp)
                Text("A keyboard that works without the internet. What you write stays on this phone, unless you choose otherwise.", Modifier.padding(top = 10.dp), colors.soft, fontSize = 17.sp, lineHeight = 24.sp)
            }
            Spacer(Modifier.height(20.dp))
        }
        Column(Modifier.align(Alignment.BottomCenter).background(colors.page).navigationBarsPadding().padding(20.dp, 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            MainButton("Set up Keyboard", Modifier.fillMaxWidth(), onClick = next)
            Later(later)
        }
    }
}

@Composable private fun Later(later: () -> Unit) {
    Box(Modifier.heightIn(min = 48.dp).clip(RoundedCornerShape(24.dp)).clickable(role = Role.Button, onClick = later).padding(horizontal = 22.dp), contentAlignment = Alignment.Center) {
        Text("Not now", color = LocalKeyboardColors.current.soft, fontSize = 15.sp, fontWeight = FontWeight.Medium)
    }
}

/** The product's own picture: a swipe crossing large keys. It draws itself once. */
@Composable private fun SetupArt(modifier: Modifier) {
    val colors = LocalKeyboardColors.current
    val text = rememberTextMeasurer()
    val moving = motionAllowed()
    val drawn = remember { Animatable(if (moving) 0f else 1f) }
    LaunchedEffect(Unit) { drawn.animateTo(1f, tween(1100, 200, FastOutSlowInEasing)) }
    Canvas(modifier.background(colors.accent).clearAndSetSemantics { }) {
        val unit = size.width / 4.1f
        listOf("qwert", "asdfg", "zxcvb", "     ").forEachIndexed { y, row ->
            row.forEachIndexed { x, c ->
                val at = Offset(x * unit - unit * .43f + y * unit * .31f, y * unit * 1.06f + unit * .2f)
                drawRoundRect(colors.onAccent, at, Size(unit * .86f, unit * .88f), CornerRadius(unit * .21f), alpha = .13f)
                val letter = text.measure(c.toString(), TextStyle(colors.onAccent.copy(alpha = .62f), (unit * .36f).toSp()))
                drawText(letter, topLeft = Offset(at.x + (unit * .86f - letter.size.width) / 2, at.y + (unit * .88f - letter.size.height) / 2))
            }
        }
        val w = size.width; val h = size.height
        val whole = Path().apply {
            moveTo(w * .11f, h * .83f)
            cubicTo(w * .24f, h * .57f, w * .2f, h * .23f, w * .43f, h * .21f)
            cubicTo(w * .66f, h * .19f, w * .63f, h * .71f, w * .83f, h * .61f)
            cubicTo(w * 1.03f, h * .51f, w * .93f, h * .24f, w * .905f, h * .16f)
        }
        val measure = PathMeasure().apply { setPath(whole, false) }
        val part = Path().also { measure.getSegment(0f, measure.length * drawn.value, it, true) }
        drawPath(part, colors.onAccent, .2f, Stroke(unit * .38f, cap = StrokeCap.Round, join = StrokeJoin.Round))
        drawPath(part, colors.onAccent, 1f, Stroke(unit * .16f, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

@Composable private fun Steps(current: Int) {
    val colors = LocalKeyboardColors.current
    Row(Modifier.padding(top = 24.dp, bottom = 22.dp).clearAndSetSemantics { contentDescription = "Step ${current + 1} of 2" }, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        repeat(2) { Box(Modifier.size(if (it == current) 34.dp else 18.dp, 5.dp).clip(CircleShape).background(if (it == current) colors.accent else colors.special)) }
    }
}

@Composable private fun Title(text: String) = Text(text, Modifier.semantics { heading() }, LocalKeyboardColors.current.onKey, fontSize = 32.sp,
    fontWeight = FontWeight.SemiBold, letterSpacing = (-.7).sp, lineHeight = 36.sp)

@Composable private fun TurnOn(enabled: Boolean, selected: Boolean, allow: () -> Unit, choose: () -> Unit, next: () -> Unit, later: () -> Unit) {
    val colors = LocalKeyboardColors.current
    Column(Modifier.fillMaxSize().background(colors.page).safeDrawingPadding().padding(horizontal = 24.dp)) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            Steps(0)
            Title("Turn it on")
            Text("Android needs you to do these two steps.", Modifier.padding(top = 8.dp, bottom = 14.dp), colors.soft, fontSize = 17.sp)
            Step(1, enabled, "Allow Keyboard", "Android shows its standard warning for every keyboard. This one stays offline until you turn internet on.")
            Box(Modifier.fillMaxWidth().height(1.dp).background(colors.special))
            Step(2, selected, "Choose Keyboard", "Pick it in the list that opens. You can switch back at any time.")
        }
        MainButton(when { !enabled -> "Allow Keyboard"; !selected -> "Choose Keyboard"; else -> "Next" }, Modifier.fillMaxWidth(),
            onClick = when { !enabled -> allow; !selected -> choose; else -> next })
        Box(Modifier.fillMaxWidth().padding(bottom = 8.dp), contentAlignment = Alignment.Center) { Later(later) }
    }
}

@Composable private fun Step(number: Int, done: Boolean, title: String, text: String) {
    val colors = LocalKeyboardColors.current
    Row(Modifier.fillMaxWidth().padding(vertical = 18.dp).semantics(mergeDescendants = true) { }, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        Box(Modifier.size(34.dp).clip(CircleShape).background(if (done) colors.accent else colors.special), contentAlignment = Alignment.Center) {
            Text(if (done) "✓" else number.toString(), Modifier.semantics { contentDescription = if (done) "Done" else "Step $number" },
                if (done) colors.onAccent else colors.onKey, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
        }
        Column {
            Text(title, color = colors.onKey, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
            Text(text, Modifier.padding(top = 2.dp), colors.soft, fontSize = 15.5.sp, lineHeight = 21.sp)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable private fun FirstWord(finish: () -> Unit) {
    val colors = LocalKeyboardColors.current
    var text by remember { mutableStateOf("") }
    val focus = remember { FocusRequester() }
    val typing = WindowInsets.isImeVisible
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    Column(Modifier.fillMaxSize().background(colors.page).safeDrawingPadding().padding(horizontal = 24.dp)) {
        Steps(1)
        Title("Swipe your first word")
        Text("Start on T, slide through H and E, and lift on N.", Modifier.padding(top = 8.dp), colors.soft, fontSize = 17.sp, lineHeight = 23.sp)
        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
            val style = TextStyle(colors.accent, fontSize = 58.sp, FontWeight.SemiBold, letterSpacing = (-1.5).sp, textAlign = TextAlign.Center)
            if (text.isEmpty()) Text("then", Modifier.clearAndSetSemantics { }, style = style.copy(color = colors.special))
            BasicTextField(text, { text = it.take(12) }, Modifier.fillMaxWidth().focusRequester(focus).semantics { contentDescription = "Your first word" },
                textStyle = style, singleLine = true, cursorBrush = SolidColor(colors.accent),
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None))
        }
        if (!typing) MiniKeyboard(Modifier.padding(bottom = 14.dp).clickable { runCatching { focus.requestFocus() } }, setOf('t', 'h', 'e', 'n'), swiped = "then")
        MainButton(if (text.isBlank()) "Skip" else "Done", Modifier.fillMaxWidth().padding(bottom = 12.dp), onClick = finish)
    }
}
