package com.fittrack.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.fittrack.domain.model.ThemeMode

// Dark, low-clutter look: near-black navy surfaces, one bright green accent for actions, violet and amber as
// supporting accents. Chart colours are separate (see [ChartColors]) and validated for both modes.
private val Dark = darkColorScheme(
    primary = Color(0xFF2EE58C),
    onPrimary = Color(0xFF03210F),
    primaryContainer = Color(0xFF103D28),
    onPrimaryContainer = Color(0xFFA9F6CF),
    secondary = Color(0xFFA394FF),
    onSecondary = Color(0xFF1E1257),
    secondaryContainer = Color(0xFF2A2461),
    onSecondaryContainer = Color(0xFFE3DDFF),
    tertiary = Color(0xFFF5B547),
    onTertiary = Color(0xFF3A2600),
    tertiaryContainer = Color(0xFF47330E),
    onTertiaryContainer = Color(0xFFFFE0A8),
    background = Color(0xFF0B0F14),
    onBackground = Color(0xFFEEF2F6),
    surface = Color(0xFF0B0F14),
    onSurface = Color(0xFFEEF2F6),
    surfaceVariant = Color(0xFF1E252E),
    onSurfaceVariant = Color(0xFF9AA6B2),
    surfaceContainerLowest = Color(0xFF080B0F),
    surfaceContainerLow = Color(0xFF151A21),
    surfaceContainer = Color(0xFF1A2029),
    surfaceContainerHigh = Color(0xFF212833),
    surfaceContainerHighest = Color(0xFF2A323D),
    outline = Color(0xFF5B6673),
    outlineVariant = Color(0xFF262E38),
    error = Color(0xFFFF7A70),
    onError = Color(0xFF3B0000),
    errorContainer = Color(0xFF4A1512),
    onErrorContainer = Color(0xFFFFDAD6),
    inverseSurface = Color(0xFFEEF2F6),
    inverseOnSurface = Color(0xFF151A21),
    inversePrimary = Color(0xFF0B8754),
)

private val Light = lightColorScheme(
    primary = Color(0xFF0B8754),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFC9F5DF),
    onPrimaryContainer = Color(0xFF00210F),
    secondary = Color(0xFF5B48D6),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFE6E0FF),
    onSecondaryContainer = Color(0xFF170A64),
    tertiary = Color(0xFF8A5A00),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFFFE2B0),
    onTertiaryContainer = Color(0xFF2B1B00),
    background = Color(0xFFF3F5F7),
    onBackground = Color(0xFF12171C),
    surface = Color(0xFFF3F5F7),
    onSurface = Color(0xFF12171C),
    surfaceVariant = Color(0xFFE1E6EA),
    onSurfaceVariant = Color(0xFF515C66),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFFFFFFF),
    surfaceContainer = Color(0xFFECEFF2),
    surfaceContainerHigh = Color(0xFFE5E9ED),
    surfaceContainerHighest = Color(0xFFDDE2E7),
    outline = Color(0xFF79838C),
    outlineVariant = Color(0xFFD5DBE0),
    error = Color(0xFFB3261E),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFF9DEDC),
    onErrorContainer = Color(0xFF410E0B),
)

/**
 * Colours for chart marks. Categorical slots in a fixed order (green, violet, amber, blue), checked with the
 * dataviz palette validator for lightness band, chroma, colour-blind separation and contrast on the card surface
 * in each mode. Text never uses these; it stays in the text colours.
 */
@Immutable
data class ChartColors(val green: Color, val violet: Color, val amber: Color, val blue: Color) {
    val slots: List<Color> get() = listOf(green, violet, amber, blue)
}

private val DarkChart = ChartColors(Color(0xFF19B873), Color(0xFF8A76FF), Color(0xFFD68A10), Color(0xFF3896F5))
private val LightChart = ChartColors(Color(0xFF0E9960), Color(0xFF6A4CE2), Color(0xFFB86E00), Color(0xFF1F6FD6))

val LocalIsDark = staticCompositionLocalOf { false }
val LocalChartColors = staticCompositionLocalOf { DarkChart }

private val AppTypography = Typography().let { t ->
    t.copy(
        displayMedium = t.displayMedium.copy(fontWeight = FontWeight.Bold, letterSpacing = (-1).sp),
        displaySmall = t.displaySmall.copy(fontWeight = FontWeight.Bold, letterSpacing = (-0.5).sp),
        headlineLarge = t.headlineLarge.copy(fontWeight = FontWeight.Bold),
        headlineMedium = t.headlineMedium.copy(fontWeight = FontWeight.Bold),
        headlineSmall = t.headlineSmall.copy(fontWeight = FontWeight.Bold),
        titleLarge = t.titleLarge.copy(fontWeight = FontWeight.Bold),
        titleMedium = t.titleMedium.copy(fontWeight = FontWeight.SemiBold),
        titleSmall = t.titleSmall.copy(fontWeight = FontWeight.SemiBold),
        labelLarge = t.labelLarge.copy(fontWeight = FontWeight.SemiBold),
    )
}

private val AppShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(32.dp),
)

@Composable
fun FitTrackTheme(mode: ThemeMode = ThemeMode.DARK, dynamicColor: Boolean = false, content: @Composable () -> Unit) {
    val dark = when (mode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
    }
    val context = LocalContext.current
    val scheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ->
            if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        dark -> Dark
        else -> Light
    }
    CompositionLocalProvider(LocalIsDark provides dark, LocalChartColors provides if (dark) DarkChart else LightChart) {
        MaterialTheme(colorScheme = scheme, typography = AppTypography, shapes = AppShapes, content = content)
    }
}
