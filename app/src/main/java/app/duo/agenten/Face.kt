package app.duo.agenten

import android.graphics.BitmapFactory
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import kotlin.math.sin

enum class FaceState { Idle, Thinking, Speaking, Listening }

/**
 * Zeigt das Gesicht eines Agenten. Beim Sprechen bewegt sich der Mund im Takt der Stimme [level],
 * dazu leichtes Atmen, Kopfwippen und ein farbiger Ring je nach Zustand.
 */
@Composable
fun FaceView(agent: Agent, file: java.io.File?, level: Float, state: FaceState, modifier: Modifier = Modifier) {
    val bitmap = remember(file?.path) {
        file?.let { runCatching { BitmapFactory.decodeFile(it.path)?.asImageBitmap() }.getOrNull() }
    }
    val levelNow by rememberUpdatedState(level)
    var smooth by remember { mutableFloatStateOf(0f) }
    var time by remember { mutableFloatStateOf(0f) }

    LaunchedEffect(Unit) {
        var lastNs = 0L
        while (true) {
            androidx.compose.runtime.withFrameNanos { ns ->
                if (lastNs != 0L) {
                    val k = 0.45f
                    smooth += (levelNow - smooth) * k
                }
                lastNs = ns
                time = ns / 1_000_000_000f
            }
        }
    }

    val accent = Color(agent.color)
    Canvas(modifier = modifier.aspectRatio(1f)) {
        val w = size.width
        val h = size.height
        val breathe = 1f + 0.006f * sin(time * 1.6f)
        val bob = smooth * 1.4f * sin(time * 9f)
        val center = Offset(w / 2f, h / 2f)

        // Ring-Glühen je nach Zustand
        val ringAlpha = when (state) {
            FaceState.Speaking -> 0.55f + 0.4f * smooth
            FaceState.Thinking -> 0.35f + 0.3f * (0.5f + 0.5f * sin(time * 4f))
            FaceState.Listening -> 0.45f + 0.25f * (0.5f + 0.5f * sin(time * 3f))
            FaceState.Idle -> 0.18f
        }
        val ringColor = if (state == FaceState.Listening) Color(0xFF4FD8FF) else accent
        drawCircle(ringColor.copy(alpha = ringAlpha * 0.25f), radius = w * 0.50f, center = center)
        drawCircle(ringColor.copy(alpha = ringAlpha), radius = w * 0.485f, center = center, style = Stroke(width = w * 0.008f))

        scale(breathe, breathe, center) {
            rotate(bob, center) {
                val inset = w * 0.04f
                val side = w - 2 * inset
                if (bitmap != null) {
                    // Gesicht rund zuschneiden
                    val clip = androidx.compose.ui.graphics.Path().apply {
                        addOval(androidx.compose.ui.geometry.Rect(center, side / 2f))
                    }
                    clipPath(clip) {
                        val bw = bitmap.width
                        val bh = bitmap.height
                        val s = minOf(bw, bh)
                        drawImage(
                            bitmap,
                            srcOffset = IntOffset((bw - s) / 2, (bh - s) / 2),
                            srcSize = IntSize(s, s),
                            dstOffset = IntOffset(inset.toInt(), inset.toInt()),
                            dstSize = IntSize(side.toInt(), side.toInt()),
                        )
                        drawMouth(agent, smooth, inset, side)
                    }
                } else {
                    // Platzhalter ohne Foto: einfaches Gesicht
                    drawCircle(Color(0xFF1A2233), radius = side / 2f, center = center)
                    val eyeY = inset + side * 0.40f
                    val blink = if ((time % 4f) > 3.85f) 0.15f else 1f
                    for (dx in listOf(-0.16f, 0.16f)) {
                        drawOval(
                            accent,
                            topLeft = Offset(w / 2f + side * dx - side * 0.045f, eyeY - side * 0.04f * blink),
                            size = Size(side * 0.09f, side * 0.08f * blink),
                        )
                    }
                    drawMouth(agent.copy(mouthX = 0.5f, mouthY = 0.66f, mouthW = 0.22f), smooth, inset, side, fill = accent)
                }
            }
        }
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawMouth(
    a: Agent, level: Float, inset: Float, side: Float, fill: Color = Color(0xFF2A0C10),
) {
    val cx = inset + side * a.mouthX
    val cy = inset + side * a.mouthY
    val mw = side * a.mouthW
    val open = (level * mw * 0.55f)
    if (open < 1.5f) return
    // dunkle Mundöffnung
    drawOval(fill.copy(alpha = 0.92f), topLeft = Offset(cx - mw * 0.46f, cy - open * 0.35f), size = Size(mw * 0.92f, open))
    // Zähne oben
    if (open > mw * 0.12f) {
        drawOval(
            Color(0xFFF2EEE8).copy(alpha = 0.85f),
            topLeft = Offset(cx - mw * 0.36f, cy - open * 0.33f),
            size = Size(mw * 0.72f, open * 0.28f),
        )
    }
}
