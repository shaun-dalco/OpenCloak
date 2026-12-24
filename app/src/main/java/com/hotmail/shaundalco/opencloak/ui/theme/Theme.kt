package com.hotmail.shaundalco.opencloak.ui.theme

import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color

/** Colours drawn on the map, which stays dark in both themes. */
object MapColors {
    val Ground = Color(0xFF04070B)
    val Ink = Color(0xFFF3ECE1)
    val Bronze = Color(0xFFE2B476)
    val Connected = Color(0xFF7FD6C2)
}

// "tertiary" marks a live connection and is used for nothing else.
private val DarkColors = darkColorScheme(
    primary = Color(0xFFE2B476),
    onPrimary = Color(0xFF1D1407),
    secondaryContainer = Color(0xFF3A2D1A),
    onSecondaryContainer = Color(0xFFF3ECE1),
    tertiary = Color(0xFF7FD6C2),
    background = Color(0xFF0A0D12),
    onBackground = Color(0xFFF3ECE1),
    surface = Color(0xFF0A0D12),
    onSurface = Color(0xFFF3ECE1),
    onSurfaceVariant = Color(0xFFA5A9B0),
    surfaceContainer = Color(0xFF131820),
    surfaceContainerHigh = Color(0xFF1B212B),
    outline = Color(0xFF7C828C),
    outlineVariant = Color(0xFF2B323D),
    error = Color(0xFFFFB4A6),
)

private val LightColors = lightColorScheme(
    primary = Color(0xFF7A5114),
    onPrimary = Color.White,
    secondaryContainer = Color(0xFFF1DFC5),
    onSecondaryContainer = Color(0xFF2A1B05),
    tertiary = Color(0xFF0B6B5A),
    background = Color(0xFFF4F5F7),
    onBackground = Color(0xFF12161C),
    surface = Color(0xFFF4F5F7),
    onSurface = Color(0xFF12161C),
    onSurfaceVariant = Color(0xFF565D68),
    surfaceContainer = Color.White,
    surfaceContainerHigh = Color.White,
    outline = Color(0xFF737A85),
    outlineVariant = Color(0xFFD5D9DF),
    error = Color(0xFFA3301C),
)

@Composable
fun OpenCloakTheme(darkTheme: Boolean, content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (darkTheme) DarkColors else LightColors,
        typography = Typography,
    ) {
        CompositionLocalProvider(
            LocalContentColor provides MaterialTheme.colorScheme.onBackground,
            content = content,
        )
    }
}
