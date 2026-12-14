package ua.kpi.windpower.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import ua.kpi.windpower.data.resources.AccentPalette

/**
 * Будує темну кольорову схему Material 3 з динамічною акцентною палітрою (ПЗ №26).
 */
private fun buildDarkColorScheme(accent: AccentPalette): ColorScheme {
    val (primary, primaryContainer, onPrimaryContainer) = when (accent) {
        AccentPalette.EMERALD_ECO -> Triple(EmeraldLight, DarkContainer, EmeraldLight)
        AccentPalette.CYAN_SCADA -> Triple(CyanLight, DarkCyanContainer, CyanLight)
        AccentPalette.AMBER_SOLAR -> Triple(AmberWarning, DarkAmberContainer, AmberWarning)
        AccentPalette.COBALT_GRID -> Triple(CobaltLight, DarkCobaltContainer, CobaltLight)
    }
    return darkColorScheme(
        primary = primary,
        onPrimary = InkOnAccent,
        primaryContainer = primaryContainer,
        onPrimaryContainer = onPrimaryContainer,
        secondary = CyanAccent,
        onSecondary = Color(0xFF00252C),
        secondaryContainer = DarkCyanContainer,
        onSecondaryContainer = CyanLight,
        tertiary = AmberWarning,
        onTertiary = Color(0xFF261800),
        tertiaryContainer = DarkAmberContainer,
        onTertiaryContainer = AmberWarning,
        background = DarkBackground,
        onBackground = DarkTextPrimary,
        surface = DarkSurface,
        onSurface = DarkTextPrimary,
        surfaceVariant = DarkSurfaceVariant,
        onSurfaceVariant = DarkTextSecondary,
        surfaceContainerLowest = Color(0xFF0A0E12),
        surfaceContainerLow = DarkBackground,
        surfaceContainer = DarkSurface,
        surfaceContainerHigh = DarkSurfaceVariant,
        surfaceContainerHighest = DarkSurfaceHigh,
        outline = DarkOutline,
        outlineVariant = DarkOutlineVariant,
        error = StormAlert,
        onError = Color.White,
        errorContainer = Color(0xFF3D0F0F),
        onErrorContainer = Color(0xFFFCA5A5),
        inverseSurface = LightSurface,
        inverseOnSurface = LightTextPrimary,
        inversePrimary = EmeraldDark
    )
}

/**
 * Будує світлу кольорову схему Material 3 з динамічною акцентною палітрою (ПЗ №26).
 */
private fun buildLightColorScheme(accent: AccentPalette): ColorScheme {
    val (primary, primaryContainer, onPrimaryContainer) = when (accent) {
        AccentPalette.EMERALD_ECO -> Triple(EmeraldDark, LightContainer, EmeraldDark)
        AccentPalette.CYAN_SCADA -> Triple(CyanDark, LightCyanContainer, CyanDark)
        AccentPalette.AMBER_SOLAR -> Triple(AmberDark, LightAmberContainer, AmberDark)
        AccentPalette.COBALT_GRID -> Triple(CobaltDark, LightCobaltContainer, CobaltDark)
    }
    return lightColorScheme(
        primary = primary,
        onPrimary = Color.White,
        primaryContainer = primaryContainer,
        onPrimaryContainer = onPrimaryContainer,
        secondary = CyanDark,
        onSecondary = Color.White,
        secondaryContainer = LightCyanContainer,
        onSecondaryContainer = Color(0xFF00363F),
        tertiary = AmberDark,
        onTertiary = Color.White,
        tertiaryContainer = LightAmberContainer,
        onTertiaryContainer = Color(0xFF3F2E04),
        background = LightBackground,
        onBackground = LightTextPrimary,
        surface = LightSurface,
        onSurface = LightTextPrimary,
        surfaceVariant = LightSurfaceVariant,
        onSurfaceVariant = LightTextSecondary,
        surfaceContainerLowest = Color.White,
        surfaceContainerLow = LightBackground,
        surfaceContainer = LightSurface,
        surfaceContainerHigh = LightSurfaceVariant,
        surfaceContainerHighest = Color(0xFFE2E8F0),
        outline = Color(0xFF64748B),
        outlineVariant = Color(0xFFCBD5E1),
        error = StormAlert,
        onError = Color.White
    )
}

/**
 * Єдина система скруглень (8dp сітка): чіпи 10dp, картки 16dp, hero-блоки 20dp.
 */
val AppShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(24.dp)
)

/**
 * Головна адаптивна тема інтерфейсу AeroGrid 6.0 (ПЗ №26).
 *
 * Підтримує перемикання темного/світлого режиму та чотири акцентні палітри
 * у реальному часі зі збереженням вибору користувача.
 */
@Composable
fun WindPowerPlantTheme(
    darkTheme: Boolean = true,
    accentPalette: AccentPalette = AccentPalette.EMERALD_ECO,
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) {
        buildDarkColorScheme(accentPalette)
    } else {
        buildLightColorScheme(accentPalette)
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = Typography,
        shapes = AppShapes,
        content = content
    )
}
