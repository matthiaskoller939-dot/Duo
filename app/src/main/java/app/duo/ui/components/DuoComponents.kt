package app.duo.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.InfiniteRepeatableSpec
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.StartOffset
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.duo.ui.theme.DuoColors
import app.duo.ui.theme.DuoTheme

// ---------------------------------------------------------------- Interaktion

/** Leichtes Einsinken (Scale 0.96) plus Haptik, laut Konzept für alle Buttons. */
fun Modifier.duoPressable(enabled: Boolean = true, onClick: () -> Unit): Modifier = composed {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.96f else 1f,
        animationSpec = spring(Spring.DampingRatioMediumBouncy, Spring.StiffnessMedium),
        label = "press",
    )
    val haptic = LocalHapticFeedback.current
    this
        .graphicsLayer { scaleX = scale; scaleY = scale }
        .clickable(interactionSource = source, indication = null, enabled = enabled, role = Role.Button) {
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            onClick()
        }
}

// ---------------------------------------------------------------- Button

enum class DuoButtonStyle { Brand, Surface, Danger }

@Composable
fun DuoButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    style: DuoButtonStyle = DuoButtonStyle.Brand,
) {
    val extras = DuoTheme.extras
    val shape = MaterialTheme.shapes.medium
    val bg = when (style) {
        DuoButtonStyle.Brand -> Modifier.background(extras.brandBrush, shape)
        DuoButtonStyle.Surface -> Modifier.background(MaterialTheme.colorScheme.surface, shape)
        DuoButtonStyle.Danger -> Modifier.background(extras.danger, shape)
    }
    Box(
        modifier = modifier
            .duoPressable(onClick = onClick)
            .then(bg)
            .padding(horizontal = 24.dp, vertical = 14.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge,
            color = if (style == DuoButtonStyle.Surface) MaterialTheme.colorScheme.onSurface else Color.Black,
        )
    }
}

// ---------------------------------------------------------------- Karte

@Composable
fun DuoCard(
    modifier: Modifier = Modifier,
    glow: Color? = null,
    content: @Composable () -> Unit,
) {
    val shape = MaterialTheme.shapes.large
    val extras = DuoTheme.extras
    val glowMod = if (glow != null && !extras.lowPower)
        Modifier.shadow(16.dp, shape, ambientColor = glow, spotColor = glow) else Modifier
    Box(
        modifier = modifier
            .then(glowMod)
            .background(MaterialTheme.colorScheme.surface, shape)
            .padding(20.dp),
    ) { content() }
}

// ---------------------------------------------------------------- Status-Ring

/** Fortschrittsring mit Orange-Blau-Verlauf; Inhalt (z. B. Prozent oder Avatar) in der Mitte. */
@Composable
fun StatusRing(
    progress: Float,
    modifier: Modifier = Modifier,
    size: Dp = 56.dp,
    strokeWidth: Dp = 6.dp,
    content: @Composable () -> Unit = {},
) {
    val animated by animateFloatAsState(
        targetValue = progress.coerceIn(0f, 1f),
        animationSpec = if (DuoTheme.extras.reduceMotion) tween(0) else spring(Spring.DampingRatioLowBouncy, Spring.StiffnessLow),
        label = "ring",
    )
    val track = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.10f)
    val colors = listOf(DuoColors.Claude, DuoColors.Gemini, DuoColors.Agree)
    Box(modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(size)) {
            val stroke = Stroke(width = strokeWidth.toPx(), cap = StrokeCap.Round)
            val inset = strokeWidth.toPx() / 2
            val arcSize = Size(this.size.width - inset * 2, this.size.height - inset * 2)
            drawArc(track, 0f, 360f, false, Offset(inset, inset), arcSize, style = stroke)
            rotate(-90f) {
                drawArc(
                    brush = Brush.sweepGradient(colors),
                    startAngle = 0f,
                    sweepAngle = 360f * animated,
                    useCenter = false,
                    topLeft = Offset(inset, inset),
                    size = arcSize,
                    style = stroke,
                )
            }
        }
        content()
    }
}

// ---------------------------------------------------------------- "Denkt nach"

@Composable
fun ThinkingIndicator(color: Color, modifier: Modifier = Modifier) {
    val extras = DuoTheme.extras
    val still = extras.lowPower || extras.reduceMotion
    val t = rememberInfiniteTransition(label = "think")
    val pulse by t.animateFloat(
        0.6f, 1.25f,
        InfiniteRepeatableSpec(tween(900), RepeatMode.Reverse),
        label = "pulse",
    )
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Box(
            Modifier
                .size(10.dp)
                .scale(if (still) 1f else pulse)
                .shadow(if (still) 0.dp else 10.dp, CircleShape, ambientColor = color, spotColor = color)
                .background(color, CircleShape),
        )
        repeat(3) { i ->
            val a by t.animateFloat(
                0.25f, 1f,
                InfiniteRepeatableSpec(tween(500), RepeatMode.Reverse, StartOffset(i * 160)),
                label = "dot$i",
            )
            Box(Modifier.size(6.dp).alpha(if (still) 0.7f else a).background(color, CircleShape))
        }
    }
}

// ---------------------------------------------------------------- Chat-Blase

/** Anzeigename der dritten KI (wird aus den Einstellungen gesetzt). */
var thirdName: String = "Mistral"

enum class Author { Claude, Gemini, User, Judge }

@Composable
fun ChatBubble(
    author: Author,
    text: String,
    modifier: Modifier = Modifier,
    thinking: Boolean = false,
    objection: Boolean = false,
) {
    val extras = DuoTheme.extras
    val color = when (author) {
        Author.Claude -> extras.claude
        Author.Gemini -> extras.gemini
        Author.User -> MaterialTheme.colorScheme.onSurfaceVariant
        Author.Judge -> androidx.compose.ui.graphics.Color(0xFFB794F6)
    }
    val shape = when (author) {
        Author.Claude -> RoundedCornerShape(24.dp, 24.dp, 24.dp, 6.dp)
        Author.Gemini -> RoundedCornerShape(24.dp, 24.dp, 6.dp, 24.dp)
        Author.User -> RoundedCornerShape(24.dp)
        Author.Judge -> RoundedCornerShape(24.dp)
    }
    val align = when (author) {
        Author.Claude -> Alignment.Start
        Author.Gemini -> Alignment.End
        Author.User -> Alignment.CenterHorizontally
        Author.Judge -> Alignment.CenterHorizontally
    }
    val name = when (author) { Author.Claude -> "Claude"; Author.Gemini -> "Gemini"; Author.User -> "Du"; Author.Judge -> thirdName }

    // Einfedern beim Erscheinen (Spring mit leichtem Nachfedern)
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { shown = true }
    val appear by animateFloatAsState(
        if (shown) 1f else 0f,
        if (extras.reduceMotion) tween(0) else spring(Spring.DampingRatioMediumBouncy, Spring.StiffnessMediumLow),
        label = "appear",
    )

    // Widerspruch: kurzes Wackeln
    val shake = remember { Animatable(0f) }
    LaunchedEffect(objection) {
        if (objection && !extras.reduceMotion) {
            repeat(3) { shake.animateTo(12f, tween(50)); shake.animateTo(-12f, tween(50)) }
            shake.animateTo(0f, tween(50))
        }
    }

    Column(
        modifier
            .fillMaxWidth()
            .graphicsLayer { translationY = (1f - appear) * 60f; translationX = shake.value; alpha = appear.coerceIn(0f, 1f) },
        horizontalAlignment = align,
    ) {
        Text(name, style = MaterialTheme.typography.labelLarge, color = color, modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp))
        Box(
            Modifier
                .fillMaxWidth(0.84f)
                .then(
                    if (author != Author.User && !extras.lowPower)
                        Modifier.shadow(14.dp, shape, ambientColor = color, spotColor = color) else Modifier
                )
                .then(if (objection) Modifier.border(1.5.dp, extras.danger, shape) else Modifier)
                .background(MaterialTheme.colorScheme.background, shape)
                .background(
                    if (objection) extras.danger.copy(alpha = 0.18f) else color.copy(alpha = 0.16f),
                    shape,
                )
                .padding(16.dp),
        ) {
            if (thinking) ThinkingIndicator(color)
            else Text(text, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onBackground)
        }
        Spacer(Modifier.size(2.dp))
    }
}

// ---------------------------------------------------------------- Vorschau

@Preview(showBackground = true, backgroundColor = 0xFF0B0B10, widthDp = 380, heightDp = 760)
@Composable
private fun DuoFoundationPreview() {
    DuoTheme {
        Column(
            Modifier.background(MaterialTheme.colorScheme.background).padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text("Duo", style = MaterialTheme.typography.headlineLarge, color = MaterialTheme.colorScheme.onBackground)
            ChatBubble(Author.Claude, "Ich schlage eine Drei-Screen-App mit Room-Datenbank vor.")
            ChatBubble(Author.Gemini, "", thinking = true)
            ChatBubble(Author.Gemini, "Room ist für den Anfang zu viel. Ich würde DataStore nehmen.", objection = true)
            DuoCard(glow = DuoColors.Agree) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    StatusRing(progress = 0.68f) { Text("68%", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onBackground) }
                    Text("Beide sind sich einig!", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onBackground)
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                DuoButton("Freigeben", onClick = {})
                DuoButton("Später", onClick = {}, style = DuoButtonStyle.Surface)
            }
        }
    }
}
