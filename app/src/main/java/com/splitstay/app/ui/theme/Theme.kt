package com.splitstay.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable

private val SplitStayLightColorScheme = lightColorScheme(
    // Use a dark neutral for readable actions; the five approved colours remain
    // the accent surfaces and supporting visual language.
    primary = BrandIndigoDark,
    onPrimary = CardWhite,
    primaryContainer = ArcticBlue,
    onPrimaryContainer = BrandIndigoDark,
    secondary = SkyBlue,
    onSecondary = BrandIndigoDark,
    secondaryContainer = MintGreen,
    onSecondaryContainer = SlateText,
    tertiary = Lavender,
    onTertiary = BrandIndigoDark,
    tertiaryContainer = Periwinkle,
    onTertiaryContainer = BrandIndigoDark,
    background = AppBackground,
    onBackground = SlateText,
    surface = CardWhite,
    onSurface = SlateText,
    surfaceVariant = ArcticBlue,
    onSurfaceVariant = SecondaryText,
    outline = androidx.compose.ui.graphics.Color(0xFFD7E1EF)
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
