package com.example.ui.theme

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

@Immutable
data class SignVocalColors(
    val cardBorder: Color,
    val success: Color,
    val successContainer: Color,
    val onSuccessContainer: Color,
    val warning: Color,
    val warningContainer: Color,
    val onWarningContainer: Color,
    val chartSage: Color,
    val accentTerracotta: Color,
    val accentTerracottaContainer: Color,
    val onAccentTerracottaContainer: Color
)

private val LightSignVocalColors = SignVocalColors(
    cardBorder = CardBorderLight,
    success = SuccessGreenLight,
    successContainer = SuccessContainerLight,
    onSuccessContainer = OnSuccessContainerLight,
    warning = WarningAmber,
    warningContainer = WarningContainerLight,
    onWarningContainer = OnWarningContainerLight,
    chartSage = SageChartLineLight,
    accentTerracotta = TerracottaAccent,
    accentTerracottaContainer = TerracottaContainerLight,
    onAccentTerracottaContainer = OnTerracottaContainerLight
)

private val DarkSignVocalColors = SignVocalColors(
    cardBorder = CardBorderDark,
    success = SuccessGreenDark,
    successContainer = SuccessContainerDark,
    onSuccessContainer = OnSuccessContainerDark,
    warning = WarningAmberDark,
    warningContainer = WarningContainerDark,
    onWarningContainer = OnWarningContainerDark,
    chartSage = SageChartLineDark,
    accentTerracotta = TerracottaDark,
    accentTerracottaContainer = TerracottaContainerDark,
    onAccentTerracottaContainer = OnTerracottaContainerDark
)

val LocalSignVocalColors = staticCompositionLocalOf { LightSignVocalColors }

private val LightColorScheme = lightColorScheme(
    primary = DeepGreenPrimary,
    onPrimary = CreamSurface,
    primaryContainer = SoftSageContainer,
    onPrimaryContainer = ForestTextPrimary,
    secondary = SuccessGreenLight,
    onSecondary = CreamSurface,
    secondaryContainer = CreamSurfaceVariant,
    onSecondaryContainer = ForestTextPrimary,
    tertiary = TerracottaAccent,
    onTertiary = CreamSurface,
    tertiaryContainer = TerracottaContainerLight,
    onTertiaryContainer = OnTerracottaContainerLight,
    background = BeigeBackground,
    onBackground = ForestTextPrimary,
    surface = CreamSurface,
    onSurface = ForestTextPrimary,
    surfaceVariant = CreamSurfaceVariant,
    onSurfaceVariant = ForestTextSecondary,
    surfaceContainerLowest = CreamSurface,
    surfaceContainerLow = CreamSurface,
    surfaceContainer = CreamSurfaceVariant,
    surfaceContainerHigh = CreamSurfaceVariant,
    outline = CardBorderLight,
    outlineVariant = CardBorderLight,
    error = ErrorCoralLight,
    onError = CreamSurface,
    errorContainer = ErrorContainerLight,
    onErrorContainer = OnErrorContainerLight
)

private val DarkColorScheme = darkColorScheme(
    primary = MintGreenPrimary,
    onPrimary = DarkGreenBackground,
    primaryContainer = DarkSageContainer,
    onPrimaryContainer = DarkTextPrimary,
    secondary = SuccessGreenDark,
    onSecondary = DarkGreenBackground,
    secondaryContainer = DarkGreenSurfaceVariant,
    onSecondaryContainer = DarkTextPrimary,
    tertiary = TerracottaDark,
    onTertiary = DarkGreenBackground,
    tertiaryContainer = TerracottaContainerDark,
    onTertiaryContainer = OnTerracottaContainerDark,
    background = DarkGreenBackground,
    onBackground = DarkTextPrimary,
    surface = DarkGreenSurface,
    onSurface = DarkTextPrimary,
    surfaceVariant = DarkGreenSurfaceVariant,
    onSurfaceVariant = DarkTextSecondary,
    surfaceContainerLowest = DarkGreenSurface,
    surfaceContainerLow = DarkGreenSurface,
    surfaceContainer = DarkGreenSurfaceVariant,
    surfaceContainerHigh = DarkGreenSurfaceVariant,
    outline = CardBorderDark,
    outlineVariant = CardBorderDark,
    error = ErrorCoralDark,
    onError = DarkGreenBackground,
    errorContainer = ErrorContainerDark,
    onErrorContainer = OnErrorContainerDark
)

val SignVocalShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(20.dp)
)

enum class AppThemeMode(val label: String) {
    LIGHT("Light"),
    SYSTEM("System"),
    DARK("Dark")
}

@Composable
fun SignVocalTheme(
    darkTheme: Boolean = false,
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme
    val semanticColors = if (darkTheme) DarkSignVocalColors else LightSignVocalColors

    CompositionLocalProvider(LocalSignVocalColors provides semanticColors) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = Typography,
            shapes = SignVocalShapes,
            content = content
        )
    }
}
