package app.duo.ui.theme

import android.provider.Settings
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Markenfarben laut Designkonzept, Abschnitt 2. */
object DuoColors {
    val Background = Color(0xFF0B0B10)
    val Surface = Color(0xFF15151D)
    val Claude = Color(0xFFFFB547)
    val Gemini = Color(0xFF3DDCFF)
    val Agree = Color(0xFF7CFF6B)
    val Danger = Color(0xFFFF4D5E)
    val Text = Color(0xFFF2F2F7)
    val TextMuted = Color(0xFF9A9AA8)

    // Helles Theme (optional)
    val LightBackground = Color(0xFFF6F6FA)
    val LightSurface = Color(0xFFFFFFFF)
    val LightText = Color(0xFF14141C)
    val LightTextMuted = Color(0xFF5A5A68)
}

/** Schriftfamilien. TODO: Space Grotesk, Inter und JetBrains Mono als res/font (ttf-Dateien) einbinden
 *  und hier per Font(R.font.xyz) eintragen. Bis dahin greift die Systemschrift. */
object DuoFonts {
    val Heading: FontFamily = FontFamily.Default // Space Grotesk
    val Body: FontFamily = FontFamily.Default    // Inter
    val Mono: FontFamily = FontFamily.Monospace  // JetBrains Mono
}

/** Zusatzwerte, die Material 3 nicht kennt. Abruf über DuoTheme.extras. */
@Immutable
data class DuoExtras(
    val claude: Color = DuoColors.Claude,
    val gemini: Color = DuoColors.Gemini,
    val agree: Color = DuoColors.Agree,
    val danger: Color = DuoColors.Danger,
    val textMuted: Color = DuoColors.TextMuted,
    /** Markenverlauf Orange -> Blau-Violett (Logo, Ladebalken, Titelzeile). */
    val brandBrush: Brush = Brush.linearGradient(
        colors = listOf(DuoColors.Claude, DuoColors.Gemini),
        start = Offset.Zero,
        end = Offset.Infinite,
    ),
    /** true = keine Partikel, kein Glühen, keine Endlos-Animationen. */
    val lowPower: Boolean = false,
    /** true = Android-Einstellung "Animationen entfernen" ist aktiv. */
    val reduceMotion: Boolean = false,
)

private val LocalDuoExtras = compositionLocalOf { DuoExtras() }

object DuoTheme {
    val extras: DuoExtras
        @Composable @ReadOnlyComposable get() = LocalDuoExtras.current
}

private val DuoShapes = Shapes(
    extraSmall = RoundedCornerShape(12.dp),
    small = RoundedCornerShape(20.dp),
    medium = RoundedCornerShape(24.dp),
    large = RoundedCornerShape(28.dp),
    extraLarge = RoundedCornerShape(32.dp),
)

private val DuoTypography = Typography(
    headlineLarge = TextStyle(fontFamily = DuoFonts.Heading, fontWeight = FontWeight.Bold, fontSize = 32.sp, lineHeight = 38.sp),
    headlineMedium = TextStyle(fontFamily = DuoFonts.Heading, fontWeight = FontWeight.SemiBold, fontSize = 24.sp, lineHeight = 30.sp),
    titleMedium = TextStyle(fontFamily = DuoFonts.Heading, fontWeight = FontWeight.SemiBold, fontSize = 18.sp),
    bodyLarge = TextStyle(fontFamily = DuoFonts.Body, fontSize = 16.sp, lineHeight = 24.sp),
    bodyMedium = TextStyle(fontFamily = DuoFonts.Body, fontSize = 14.sp, lineHeight = 20.sp),
    labelLarge = TextStyle(fontFamily = DuoFonts.Body, fontWeight = FontWeight.SemiBold, fontSize = 14.sp),
    labelSmall = TextStyle(fontFamily = DuoFonts.Mono, fontSize = 11.sp),
)

private val DarkScheme = darkColorScheme(
    background = DuoColors.Background,
    surface = DuoColors.Surface,
    surfaceVariant = DuoColors.Surface,
    primary = DuoColors.Claude,
    secondary = DuoColors.Gemini,
    tertiary = DuoColors.Agree,
    error = DuoColors.Danger,
    onBackground = DuoColors.Text,
    onSurface = DuoColors.Text,
    onSurfaceVariant = DuoColors.TextMuted,
    onPrimary = Color.Black,
    onSecondary = Color.Black,
)

private val LightScheme = lightColorScheme(
    background = DuoColors.LightBackground,
    surface = DuoColors.LightSurface,
    primary = DuoColors.Claude,
    secondary = DuoColors.Gemini,
    tertiary = DuoColors.Agree,
    error = DuoColors.Danger,
    onBackground = DuoColors.LightText,
    onSurface = DuoColors.LightText,
    onSurfaceVariant = DuoColors.LightTextMuted,
)

@Composable
fun DuoTheme(
    darkTheme: Boolean = true,
    lowPower: Boolean = false,
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val reduceMotion = remember {
        Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
    }
    val extras = DuoExtras(
        textMuted = if (darkTheme) DuoColors.TextMuted else DuoColors.LightTextMuted,
        lowPower = lowPower,
        reduceMotion = reduceMotion,
    )
    CompositionLocalProvider(LocalDuoExtras provides extras) {
        MaterialTheme(
            colorScheme = if (darkTheme) DarkScheme else LightScheme,
            typography = DuoTypography,
            shapes = DuoShapes,
            content = content,
        )
    }
}
