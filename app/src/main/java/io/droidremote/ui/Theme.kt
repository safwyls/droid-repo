package io.droidremote.ui

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.droidremote.R
import kotlin.random.Random

/**
 * Black Spire Outpost palette: dusk-lit stone, sun-bleached canvas, painted ochre,
 * weathered copper and the oxide red kept for the one control that has to be found instantly.
 */
object Batuu {
    val Stone = Color(0xFF2E2925)       // app background, spire basalt at dusk
    val StoneDeep = Color(0xFF241F1B)   // wells, insets, joystick bowl
    val Panel = Color(0xFF3D3730)       // stamped metal plates
    val PanelHi = Color(0xFF4A433A)     // raised plates, bezels
    val Edge = Color(0xFF5C544B)        // scuffed plate edges
    val Canvas = Color(0xFFE6D8BA)      // primary text, sun-bleached canvas
    val Dust = Color(0xFFA8987C)        // secondary text
    val Ochre = Color(0xFFC99A45)       // controls you press
    val OchreDeep = Color(0xFF8E6A2C)
    val Verdigris = Color(0xFF7FA898)   // live state: connected, lit, selected
    val VerdigrisDeep = Color(0xFF3F5F55)
    val Oxide = Color(0xFF9C3A28)       // stop
    val OxideHi = Color(0xFFB8482F)
    val Soot = Color(0xFF221D19)        // text on ochre
}

val Stencil = FontFamily(
    Font(R.font.stencil_semibold, FontWeight.SemiBold),
    Font(R.font.stencil_extrabold, FontWeight.ExtraBold),
)

val Narrow = FontFamily(
    Font(R.font.narrow_regular, FontWeight.Normal),
    Font(R.font.narrow_medium, FontWeight.Medium),
    Font(R.font.narrow_semibold, FontWeight.SemiBold),
)

// Scale: 13 / 15 / 17 / 22 / 28 / 36
private val DroidType = Typography(
    displaySmall = TextStyle(fontFamily = Stencil, fontWeight = FontWeight.ExtraBold, fontSize = 36.sp, lineHeight = 38.sp, letterSpacing = 0.5.sp),
    headlineSmall = TextStyle(fontFamily = Stencil, fontWeight = FontWeight.ExtraBold, fontSize = 28.sp, lineHeight = 30.sp, letterSpacing = 0.5.sp),
    titleLarge = TextStyle(fontFamily = Stencil, fontWeight = FontWeight.SemiBold, fontSize = 22.sp, lineHeight = 26.sp, letterSpacing = 0.4.sp),
    titleMedium = TextStyle(fontFamily = Stencil, fontWeight = FontWeight.SemiBold, fontSize = 19.sp, lineHeight = 22.sp, letterSpacing = 0.4.sp),
    titleSmall = TextStyle(fontFamily = Narrow, fontWeight = FontWeight.SemiBold, fontSize = 17.sp, lineHeight = 22.sp),
    bodyLarge = TextStyle(fontFamily = Narrow, fontWeight = FontWeight.Normal, fontSize = 17.sp, lineHeight = 24.sp),
    bodyMedium = TextStyle(fontFamily = Narrow, fontWeight = FontWeight.Normal, fontSize = 15.sp, lineHeight = 21.sp),
    bodySmall = TextStyle(fontFamily = Narrow, fontWeight = FontWeight.Normal, fontSize = 14.sp, lineHeight = 20.sp),
    labelLarge = TextStyle(fontFamily = Narrow, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, lineHeight = 20.sp),
    labelMedium = TextStyle(fontFamily = Narrow, fontWeight = FontWeight.Medium, fontSize = 15.sp, lineHeight = 18.sp),
    labelSmall = TextStyle(fontFamily = Narrow, fontWeight = FontWeight.Medium, fontSize = 13.sp, lineHeight = 16.sp),
)

private val DroidScheme = darkColorScheme(
    primary = Batuu.Ochre, onPrimary = Batuu.Soot,
    primaryContainer = Batuu.OchreDeep, onPrimaryContainer = Batuu.Canvas,
    secondary = Batuu.Verdigris, onSecondary = Batuu.Soot,
    secondaryContainer = Batuu.VerdigrisDeep, onSecondaryContainer = Batuu.Canvas,
    tertiary = Batuu.Verdigris,
    error = Batuu.OxideHi, onError = Batuu.Canvas,
    background = Batuu.Stone, onBackground = Batuu.Canvas,
    surface = Batuu.Stone, onSurface = Batuu.Canvas,
    surfaceVariant = Batuu.Panel, onSurfaceVariant = Batuu.Dust,
    surfaceContainer = Batuu.Panel, surfaceContainerHigh = Batuu.PanelHi,
    surfaceContainerHighest = Batuu.PanelHi, surfaceContainerLow = Batuu.Panel,
    outline = Batuu.Edge, outlineVariant = Batuu.Edge,
)

private val DroidShapes = Shapes(
    extraSmall = RoundedCornerShape(3.dp),
    small = RoundedCornerShape(5.dp),
    medium = RoundedCornerShape(6.dp),
    large = RoundedCornerShape(8.dp),
    extraLarge = RoundedCornerShape(10.dp),
)

@Composable
fun DroidRemoteTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = DroidScheme, typography = DroidType, shapes = DroidShapes, content = content)
}

/**
 * Sand grit and old scratches, drawn once per size. Deterministic so the wear doesn't shimmer.
 */
fun Modifier.grit(seed: Int = 7, density: Float = 1f): Modifier = drawWithCache {
    val rnd = Random(seed)
    val area = size.width * size.height
    val specks = (area / 900f * density).toInt().coerceAtMost(4000)
    val pts = List(specks) {
        Triple(
            Offset(rnd.nextFloat() * size.width, rnd.nextFloat() * size.height),
            if (rnd.nextFloat() < 0.55f) Color.Black.copy(alpha = 0.10f + rnd.nextFloat() * 0.10f)
            else Batuu.Canvas.copy(alpha = 0.03f + rnd.nextFloat() * 0.05f),
            0.6f + rnd.nextFloat() * 1.4f,
        )
    }
    val scratches = List((area / 60000f * density).toInt().coerceIn(2, 40)) {
        val start = Offset(rnd.nextFloat() * size.width, rnd.nextFloat() * size.height)
        val len = 20f + rnd.nextFloat() * 120f
        val ang = (-0.5f + rnd.nextFloat() * 0.4f)
        Pair(start, start + Offset(len * kotlin.math.cos(ang), len * kotlin.math.sin(ang)))
    }
    onDrawBehind {
        pts.forEach { (p, c, r) -> drawCircle(c, r, p) }
        scratches.forEach { (a, b) ->
            drawLine(Batuu.Canvas.copy(alpha = 0.045f), a, b, 1f, StrokeCap.Round)
        }
    }
}
