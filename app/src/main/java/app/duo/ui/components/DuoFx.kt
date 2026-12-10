package app.duo.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.InfiniteRepeatableSpec
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.duo.ui.theme.DuoTheme

val ThirdColor = Color(0xFFB794F6)

@Composable
fun authorColor(a: Author): Color {
    val e = DuoTheme.extras
    return when (a) {
        Author.Claude -> e.claude
        Author.Gemini -> e.gemini
        Author.Judge -> ThirdColor
        Author.User -> MaterialTheme.colorScheme.onSurfaceVariant
    }
}

/** Vierzackiger Stern, das Duo-Zeichen. */
fun starPath(cx: Float, cy: Float, r: Float): Path {
    val k = r * 0.2f
    return Path().apply {
        moveTo(cx, cy - r)
        quadraticBezierTo(cx + k, cy - k, cx + r, cy)
        quadraticBezierTo(cx + k, cy + k, cx, cy + r)
        quadraticBezierTo(cx - k, cy + k, cx - r, cy)
        quadraticBezierTo(cx - k, cy - k, cx, cy - r)
        close()
    }
}

// ---------------------------------------------------------------- Hintergrund

/** Langsam wandernde Farbwolken in Gold, Cyan (und Violett bei drei KIs). */
@Composable
fun AuroraBackground(third: Boolean, modifier: Modifier = Modifier) {
    val extras = DuoTheme.extras
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val still = extras.lowPower || extras.reduceMotion
    val ph = if (still) 0.5f else {
        val t = rememberInfiniteTransition(label = "aurora")
        val p by t.animateFloat(0f, 1f, InfiniteRepeatableSpec(tween(24000, easing = LinearEasing), RepeatMode.Reverse), label = "p")
        p
    }
    Canvas(modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height
        val a = if (dark) 0.20f else 0.14f
        fun blob(color: Color, cx: Float, cy: Float, r: Float) =
            drawCircle(Brush.radialGradient(listOf(color.copy(alpha = a), Color.Transparent), center = Offset(cx, cy), radius = r), r, Offset(cx, cy))
        blob(extras.claude, w * (0.05f + 0.35f * ph), h * (0.04f + 0.10f * ph), w * 0.80f)
        blob(extras.gemini, w * (0.98f - 0.35f * ph), h * (0.38f + 0.18f * (1 - ph)), w * 0.85f)
        if (third) blob(ThirdColor, w * (0.25f + 0.35f * (1 - ph)), h * (0.98f - 0.12f * ph), w * 0.75f)
    }
}

// ---------------------------------------------------------------- Avatar

@Composable
private fun spinAngle(enabled: Boolean): Float {
    if (!enabled) return 0f
    val t = rememberInfiniteTransition(label = "spin")
    val a by t.animateFloat(0f, 360f, InfiniteRepeatableSpec(tween(1600, easing = LinearEasing)), label = "a")
    return a
}

@Composable
fun AuthorAvatar(author: Author, modifier: Modifier = Modifier, size: Dp = 34.dp, active: Boolean = false, agree: Boolean = false) {
    val color = authorColor(author)
    val extras = DuoTheme.extras
    val spin = spinAngle(active && !extras.lowPower && !extras.reduceMotion)
    val agreeColor = extras.agree
    Canvas(modifier.size(size)) {
        val r = this.size.minDimension / 2
        drawCircle(color.copy(alpha = 0.16f), r)
        val sw = (if (agree) 2.5f else 1.5f).dp.toPx()
        if (active) {
            rotate(spin) {
                drawCircle(Brush.sweepGradient(listOf(Color.Transparent, color)), r - sw / 2, style = Stroke(sw))
            }
        } else {
            drawCircle(if (agree) agreeColor else color.copy(alpha = 0.55f), r - sw / 2, style = Stroke(sw))
        }
        if (author == Author.User) drawCircle(color, r * 0.22f)
        else drawPath(starPath(center.x, center.y, r * 0.56f), color)
    }
}

/** Das Duo-Zeichen als Marke. */
@Composable
fun DuoMark(modifier: Modifier = Modifier, size: Dp = 40.dp) {
    val extras = DuoTheme.extras
    Canvas(modifier.size(size)) {
        val r = this.size.minDimension / 2
        drawCircle(extras.brandBrush, r)
        drawPath(starPath(center.x, center.y, r * 0.62f), Color(0xFF0B0B10))
    }
}

// ---------------------------------------------------------------- Startbild

/** Kreisende Farbpunkte um den Duo-Stern. */
@Composable
fun OrbitLogo(third: Boolean, modifier: Modifier = Modifier, size: Dp = 150.dp) {
    val extras = DuoTheme.extras
    val still = extras.lowPower || extras.reduceMotion
    val angle = if (still) 20f else {
        val t = rememberInfiniteTransition(label = "orbit")
        val a by t.animateFloat(0f, 360f, InfiniteRepeatableSpec(tween(14000, easing = LinearEasing)), label = "a")
        a
    }
    Canvas(modifier.size(size)) {
        val c = center
        val r = this.size.minDimension / 2
        drawCircle(Brush.radialGradient(listOf(extras.claude.copy(alpha = 0.22f), Color.Transparent), c, r), r, c)
        drawCircle(extras.textMuted.copy(alpha = 0.25f), r * 0.72f, c, style = Stroke(1.dp.toPx()))
        drawPath(starPath(c.x, c.y, r * 0.40f), extras.brandBrush)
        val dots = if (third) listOf(extras.claude, extras.gemini, ThirdColor) else listOf(extras.claude, extras.gemini)
        dots.forEachIndexed { i, col ->
            val a = Math.toRadians((angle + i * 360.0 / dots.size))
            val p = Offset(c.x + (r * 0.72f * Math.cos(a)).toFloat(), c.y + (r * 0.72f * Math.sin(a)).toFloat())
            drawCircle(col.copy(alpha = 0.35f), 9.dp.toPx(), p)
            drawCircle(col, 5.dp.toPx(), p)
        }
    }
}

// ---------------------------------------------------------------- Konfetti

private class Piece(val x: Float, val y0: Float, val speed: Float, val rot: Float, val color: Int, val drift: Float)

/** Kurzer Jubel, sobald [fire] hochgezählt wird. */
@Composable
fun Confetti(fire: Int, modifier: Modifier = Modifier) {
    val extras = DuoTheme.extras
    val prog = remember { Animatable(1f) }
    LaunchedEffect(fire) {
        if (fire > 0 && !extras.reduceMotion && !extras.lowPower) {
            prog.snapTo(0f)
            prog.animateTo(1f, tween(2600, easing = LinearEasing))
        }
    }
    val parts = remember {
        val r = kotlin.random.Random(7)
        List(60) { Piece(r.nextFloat(), r.nextFloat() * 0.25f, r.nextFloat() * 0.5f + 0.75f, r.nextFloat() * 360f, r.nextInt(4), r.nextFloat() * 2f - 1f) }
    }
    val colors = listOf(extras.claude, extras.gemini, extras.agree, ThirdColor)
    val t = prog.value
    if (t < 1f) Canvas(modifier.fillMaxSize()) {
        parts.forEach { p ->
            val x = (p.x + p.drift * 0.10f * t) * size.width
            val y = (-0.08f + p.y0 + t * p.speed * 1.15f) * size.height
            val a = (1f - t * t).coerceIn(0f, 1f)
            rotate(p.rot + t * 540f * p.drift, Offset(x, y)) {
                drawRect(colors[p.color].copy(alpha = a), Offset(x - 5.dp.toPx(), y - 3.dp.toPx()), Size(10.dp.toPx(), 6.dp.toPx()))
            }
        }
    }
}

// ---------------------------------------------------------------- Team-Status

@Composable
fun TeamStatus(
    active: Author?, claudeAgree: Boolean, geminiAgree: Boolean, thirdAgree: Boolean, thirdActive: Boolean,
    round: Int, maxRounds: Int, modifier: Modifier = Modifier,
) {
    val extras = DuoTheme.extras
    val frac by animateFloatAsState((round.toFloat() / maxRounds.coerceAtLeast(1)).coerceIn(0f, 1f), tween(400), label = "frac")
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        AuthorAvatar(Author.Claude, size = 30.dp, active = active == Author.Claude, agree = claudeAgree)
        AuthorAvatar(Author.Gemini, size = 30.dp, active = active == Author.Gemini, agree = geminiAgree)
        if (thirdActive) AuthorAvatar(Author.Judge, size = 30.dp, active = active == Author.Judge, agree = thirdAgree)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Text("Runde $round von $maxRounds", color = extras.textMuted, style = MaterialTheme.typography.labelLarge)
            Box(Modifier.fillMaxWidth().height(5.dp).clip(CircleShape).background(extras.textMuted.copy(alpha = 0.18f))) {
                Box(Modifier.fillMaxWidth(frac).fillMaxHeight().background(extras.brandBrush, CircleShape))
            }
        }
    }
}

// ---------------------------------------------------------------- Kleinteile

@Composable
fun GlassIconButton(label: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Box(
        modifier
            .size(42.dp)
            .duoPressable(onClick = onClick)
            .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.75f), CircleShape)
            .border(1.dp, DuoTheme.extras.textMuted.copy(alpha = 0.25f), CircleShape),
        contentAlignment = Alignment.Center,
    ) { Text(label, style = MaterialTheme.typography.titleMedium) }
}

@Composable
fun ActionChip(label: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Box(
        modifier
            .duoPressable(onClick = onClick)
            .background(MaterialTheme.colorScheme.background.copy(alpha = 0.6f), RoundedCornerShape(50))
            .border(1.dp, DuoTheme.extras.textMuted.copy(alpha = 0.3f), RoundedCornerShape(50))
            .padding(horizontal = 14.dp, vertical = 8.dp),
    ) { Text(label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurface) }
}

/** Einfaches Markdown: **fett**, `Code`, Aufzählungen und Überschriften. */
fun unLatex(t: String): String {
    if (!t.contains('$') && !t.contains('\\')) return t
    var r = t
    r = Regex("\\\\(?:mathbf|mathrm|text|textbf|boldsymbol)\\{([^{}]*)\\}").replace(r) { it.groupValues[1] }
    r = Regex("\\\\frac\\{([^{}]*)\\}\\{([^{}]*)\\}").replace(r) { it.groupValues[1] + "/" + it.groupValues[2] }
    val map = listOf("\\rightarrow" to "→", "\\Rightarrow" to "⇒", "\\leftarrow" to "←", "\\times" to "×", "\\cdot" to "·", "\\div" to "÷",
        "\\approx" to "≈", "\\neq" to "≠", "\\leq" to "≤", "\\geq" to "≥", "\\pm" to "±", "\\quad" to " ", "\\," to " ", "\\(" to "", "\\)" to "", "\\[" to "", "\\]" to "")
    for ((a, b) in map) r = r.replace(a, b)
    return r.replace("$", "")
}

fun richText(text0: String, accent: Color): AnnotatedString = buildAnnotatedString {
    val text = unLatex(text0)
    val re = Regex("\\*\\*(.+?)\\*\\*|`([^`]+)`")
    text.lines().forEachIndexed { li, raw ->
        if (li > 0) append("\n")
        var line = raw
        var headline = false
        when {
            line.startsWith("### ") -> { line = line.drop(4); headline = true }
            line.startsWith("## ") -> { line = line.drop(3); headline = true }
            line.startsWith("# ") -> { line = line.drop(2); headline = true }
            line.startsWith("- ") || line.startsWith("* ") -> line = "•  " + line.drop(2)
        }
        val base = if (headline) SpanStyle(fontWeight = FontWeight.Bold, color = accent) else SpanStyle()
        var last = 0
        withStyle(base) {
            for (m in re.findAll(line)) {
                append(line.substring(last, m.range.first))
                if (m.groups[1] != null) withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(m.groupValues[1]) }
                else withStyle(SpanStyle(fontFamily = FontFamily.Monospace, background = accent.copy(alpha = 0.16f))) { append(m.groupValues[2]) }
                last = m.range.last + 1
            }
            append(line.substring(last))
        }
    }
}
