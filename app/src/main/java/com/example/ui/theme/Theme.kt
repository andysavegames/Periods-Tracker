package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val PeriodLightColorScheme = lightColorScheme(
    primary = NavyHero,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFD6E4F0),
    onPrimaryContainer = NavyHero,
    secondary = TealRelaxed,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFD2F1ED),
    onSecondaryContainer = TealRelaxed,
    tertiary = BusYellow,
    onTertiary = BusYellowDarkInk,
    tertiaryContainer = Color(0xFFFEF3C7),
    onTertiaryContainer = BusYellowDarkInk,
    background = LightBackground,
    onBackground = LightOnBackground,
    surface = LightCard,
    onSurface = LightOnBackground,
    surfaceVariant = LightSurfaceVariant,
    onSurfaceVariant = LightOnSurfaceVariant,
    outline = LightOutline,
    error = AlertRed,
    onError = Color.White
)

private val PeriodDarkColorScheme = darkColorScheme(
    primary = BusYellow,
    onPrimary = BusYellowDarkInk,
    primaryContainer = Color(0xFF1C3550),
    onPrimaryContainer = Color.White,
    secondary = MintCountdown,
    onSecondary = TealRelaxed,
    secondaryContainer = Color(0xFF134844),
    onSecondaryContainer = MintCountdown,
    tertiary = BusYellow,
    onTertiary = BusYellowDarkInk,
    tertiaryContainer = Color(0xFF3A2D0B),
    onTertiaryContainer = BusYellow,
    background = DarkBackground,
    onBackground = DarkOnBackground,
    surface = DarkCard,
    onSurface = DarkOnBackground,
    surfaceVariant = DarkSurfaceVariant,
    onSurfaceVariant = DarkOnSurfaceVariant,
    outline = DarkOutline,
    error = AlertRedDark,
    onError = Color(0xFF2B0A0A)
)

val PeriodTimerShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(18.dp),
    extraLarge = RoundedCornerShape(24.dp)
)

/**
 * Period Timer Material 3 theme. Dynamic colour is intentionally disabled to preserve the
 * signature school-bell palette across all Android devices.
 */
@Composable
fun PeriodTimerTheme(
    themeMode: String = "auto",
    content: @Composable () -> Unit
) {
    val darkTheme = when (themeMode) {
        "dark" -> true
        "light" -> false
        else -> isSystemInDarkTheme()
    }
    val colorScheme = if (darkTheme) PeriodDarkColorScheme else PeriodLightColorScheme

    MaterialTheme(
        colorScheme = colorScheme,
        typography = PeriodTimerTypography,
        shapes = PeriodTimerShapes,
        content = content
    )
}
