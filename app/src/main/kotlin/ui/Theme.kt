package app.stepduel.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val Light = lightColorScheme(
    primary = Color(0xFF1B3FAB), onPrimary = Color.White,
    primaryContainer = Color(0xFFDCE4FF), onPrimaryContainer = Color(0xFF0A1F5C),
    secondary = Color(0xFF33416F), secondaryContainer = Color(0xFFE3E9FA), onSecondaryContainer = Color(0xFF1C2B5E),
    tertiary = Color(0xFF8F6300), background = Color(0xFFF5F7FC), onBackground = Color(0xFF141A2B),
    surface = Color(0xFFF5F7FC), onSurface = Color(0xFF141A2B), onSurfaceVariant = Color(0xFF515A70),
    surfaceVariant = Color(0xFFE1E6F2), surfaceContainer = Color.White, outlineVariant = Color(0xFFCBD2E3),
)
private val Dark = darkColorScheme(
    primary = Color(0xFFA9BDFF), onPrimary = Color(0xFF0A1F5C),
    primaryContainer = Color(0xFF26397A), onPrimaryContainer = Color(0xFFDCE4FF),
    secondary = Color(0xFFC3CEF5), secondaryContainer = Color(0xFF2B3858), onSecondaryContainer = Color(0xFFDCE4FF),
    tertiary = Color(0xFFFFC93C), background = Color(0xFF0E1424), onBackground = Color(0xFFE6EAF5),
    surface = Color(0xFF0E1424), onSurface = Color(0xFFE6EAF5), onSurfaceVariant = Color(0xFFA8B1C8),
    surfaceVariant = Color(0xFF2A3247), surfaceContainer = Color(0xFF182036), outlineVariant = Color(0xFF38425B),
)

/** Me, my rival, and winning keep the same colour on every screen. */
@Immutable
data class DuelColors(val me: Color, val rival: Color, val win: Color)

private val LocalDuelColors = staticCompositionLocalOf { DuelColors(Color.Blue, Color.Red, Color.Yellow) }
val duelColors: DuelColors @Composable get() = LocalDuelColors.current

private val shapes = Shapes(
    small = RoundedCornerShape(12.dp), medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(26.dp), extraLarge = RoundedCornerShape(34.dp),
)

@Composable
fun StepDuelTheme(dark: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    val duel = if (dark) DuelColors(Color(0xFFA9BDFF), Color(0xFFFF9A8D), Color(0xFFFFC93C))
    else DuelColors(Color(0xFF1B3FAB), Color(0xFFCB4030), Color(0xFF8F6300))
    CompositionLocalProvider(LocalDuelColors provides duel) {
        MaterialTheme(colorScheme = if (dark) Dark else Light, shapes = shapes, content = content)
    }
}
