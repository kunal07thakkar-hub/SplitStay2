package com.splitstay.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable

private val SplitStayLightColorScheme = lightColorScheme(
    primary = BrandIndigo,
    onPrimary = androidx.compose.ui.graphics.Color.White,
    primaryContainer = MistBlue,
    onPrimaryContainer = BrandIndigoDark,
    secondary = MutedGreen,
    onSecondary = androidx.compose.ui.graphics.Color.White,
    secondaryContainer = MintGreen,
    onSecondaryContainer = SlateText,
    tertiary = SoftAmber,
    onTertiary = SlateText,
    background = AppBackground,
    onBackground = SlateText,
    surface = CardWhite,
    onSurface = SlateText,
    surfaceVariant = MistBlue,
    onSurfaceVariant = SecondaryText,
    outline = androidx.compose.ui.graphics.Color(0xFFD9DCE5)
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
