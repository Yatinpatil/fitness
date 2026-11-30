package com.fittrack.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import com.fittrack.domain.model.ThemeMode

// Calm, high-contrast palette (spec §5.2): deep charcoal/navy, muted teal primary, violet accent, amber warning.
private val Dark = darkColorScheme(
    primary = Color(0xFF5CD6C8),
    onPrimary = Color(0xFF00201D),
    primaryContainer = Color(0xFF0D4F48),
    onPrimaryContainer = Color(0xFFB8F2EA),
    secondary = Color(0xFFB9ACFF),
    onSecondary = Color(0xFF241766),
    secondaryContainer = Color(0xFF3B307A),
    onSecondaryContainer = Color(0xFFE5DEFF),
    tertiary = Color(0xFFF2C063),
    onTertiary = Color(0xFF3F2E00),
    tertiaryContainer = Color(0xFF5B4300),
    onTertiaryContainer = Color(0xFFFFDFA0),
    background = Color(0xFF0F1419),
    onBackground = Color(0xFFE3E8EC),
    surface = Color(0xFF0F1419),
    onSurface = Color(0xFFE3E8EC),
    surfaceVariant = Color(0xFF222B33),
    onSurfaceVariant = Color(0xFFBFC8CF),
    surfaceContainerLowest = Color(0xFF0A0F13),
    surfaceContainerLow = Color(0xFF151B21),
    surfaceContainer = Color(0xFF192027),
    surfaceContainerHigh = Color(0xFF20282F),
    surfaceContainerHighest = Color(0xFF29323A),
    outline = Color(0xFF89939B),
    outlineVariant = Color(0xFF353F47),
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005),
    errorContainer = Color(0xFF93000A),
    onErrorContainer = Color(0xFFFFDAD6),
)

private val Light = lightColorScheme(
    primary = Color(0xFF00796B),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFB6EFE6),
    onPrimaryContainer = Color(0xFF00201D),
    secondary = Color(0xFF5B4FC4),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFE4DFFF),
    onSecondaryContainer = Color(0xFF170A64),
    tertiary = Color(0xFF7A5900),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFFFDEA0),
    onTertiaryContainer = Color(0xFF261900),
    background = Color(0xFFF6F7F6),
    onBackground = Color(0xFF171D1C),
    surface = Color(0xFFF6F7F6),
    onSurface = Color(0xFF171D1C),
    surfaceVariant = Color(0xFFDCE4E2),
    onSurfaceVariant = Color(0xFF3F4947),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFFFFFFF),
    surfaceContainer = Color(0xFFEEF2F1),
    surfaceContainerHigh = Color(0xFFE6EBEA),
    surfaceContainerHighest = Color(0xFFDFE5E3),
    outline = Color(0xFF6F7977),
    outlineVariant = Color(0xFFCAD3D0),
    error = Color(0xFFB3261E),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFF9DEDC),
    onErrorContainer = Color(0xFF410E0B),
)

val LocalIsDark = staticCompositionLocalOf { false }

private val AppTypography = Typography().let { t ->
    t.copy(
        headlineSmall = t.headlineSmall.copy(fontWeight = FontWeight.SemiBold),
        titleLarge = t.titleLarge.copy(fontWeight = FontWeight.SemiBold),
        titleMedium = t.titleMedium.copy(fontWeight = FontWeight.SemiBold),
        labelLarge = t.labelLarge.copy(fontWeight = FontWeight.SemiBold),
    )
}

@Composable
fun FitTrackTheme(mode: ThemeMode = ThemeMode.SYSTEM, dynamicColor: Boolean = false, content: @Composable () -> Unit) {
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
    CompositionLocalProvider(LocalIsDark provides dark) {
        MaterialTheme(colorScheme = scheme, typography = AppTypography, content = content)
    }
}
