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
import androidx.compose.ui.unit.sp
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
        DuoButtonStyle.Surface -> Modifier.background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.07f), shape).border(1.dp, extras.textMuted.copy(alpha = 0.35f), shape)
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
    active: Boolean = false,
    agree: Boolean = false,
) {
    val extras = DuoTheme.extras
    val color = authorColor(author)
    val shape = when (author) {
        Author.Claude -> RoundedCornerShape(22.dp, 22.dp, 22.dp, 6.dp)
        Author.Gemini -> RoundedCornerShape(22.dp, 22.dp, 6.dp, 22.dp)
        else -> RoundedCornerShape(22.dp)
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

    val borderBrush = if (objection) Brush.linearGradient(listOf(extras.danger, extras.danger))
    else Brush.linearGradient(listOf(color.copy(alpha = if (active) 0.95f else 0.65f), color.copy(alpha = 0.08f)))

    val bubble: @Composable (Modifier) -> Unit = { m ->
        Column(m) {
            Text(name, style = MaterialTheme.typography.labelLarge, color = color, modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp))
            Box(
                Modifier
                    .then(if (active && !extras.lowPower) Modifier.shadow(16.dp, shape, ambientColor = color, spotColor = color) else Modifier)
                    .background(MaterialTheme.colorScheme.background, shape)
                    .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.55f), shape)
                    .background(if (objection) extras.danger.copy(alpha = 0.16f) else color.copy(alpha = 0.10f), shape)
                    .border(1.dp, borderBrush, shape)
                    .padding(horizontal = 16.dp, vertical = 12.dp),
            ) {
                if (thinking) ThinkingIndicator(color)
                else Text(
                    richText(text, color), style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onBackground, lineHeight = 24.sp,
                )
            }
        }
    }

    Box(
        modifier
            .fillMaxWidth()
            .graphicsLayer { translationY = (1f - appear) * 60f; translationX = shake.value; alpha = appear.coerceIn(0f, 1f) },
    ) {
        when (author) {
            Author.User -> bubble(Modifier.fillMaxWidth(0.8f).align(Alignment.Center))
            Author.Gemini -> Row(Modifier.align(Alignment.CenterEnd), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Bottom) {
                bubble(Modifier.fillMaxWidth(0.82f))
                AuthorAvatar(author, Modifier.padding(bottom = 4.dp), 30.dp, active, agree)
            }
            else -> Row(Modifier.align(Alignment.CenterStart), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Bottom) {
                AuthorAvatar(author, Modifier.padding(bottom = 4.dp), 30.dp, active, agree)
                bubble(Modifier.fillMaxWidth(0.82f))
            }
        }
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
