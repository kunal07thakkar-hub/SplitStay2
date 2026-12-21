package com.splitstay.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val SplitStayLightColorScheme = lightColorScheme(
    // Deep navy anchors the interface; richer accents are balanced by pale
    // tinted containers so cards and content remain calm and readable.
    primary = DeepNavyBlue,
    onPrimary = CardWhite,
    primaryContainer = LightBlueSurface,
    onPrimaryContainer = DeepNavyBlue,
    secondary = RefinedSkyBlue,
    onSecondary = DeepNavyBlue,
    secondaryContainer = MintSurface,
    onSecondaryContainer = SlateText,
    tertiary = ElegantLavender,
    onTertiary = DeepNavyBlue,
    tertiaryContainer = LavenderSurface,
    onTertiaryContainer = DeepNavyBlue,
    background = AppBackground,
    onBackground = SlateText,
    surface = CardWhite,
    onSurface = SlateText,
    surfaceVariant = LightBlueSurface,
    onSurfaceVariant = SecondaryText,
    outline = Color(0xFFD2DCE8),
    outlineVariant = Color(0xFFE2E8F0)
)

@Composable
fun SplitStayTheme(
    darkTheme: Boolean = false,
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit
) {
    // Dark mode is intentionally deferred for the submission release.
    MaterialTheme(
        colorScheme = SplitStayLightColorScheme,
        typography = Typography,
        content = content
    )
}
