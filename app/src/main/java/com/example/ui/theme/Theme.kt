package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.unit.dp

object PulseForgeTheme {
    val tokens: PulseForgeThemeTokens
        @Composable get() = LocalPulseForgeTokens.current
}

@Composable
fun PulseForgeAppTheme(
    tokens: PulseForgeThemeTokens = StudioNeonTokens,
    content: @Composable () -> Unit,
) {
    val colorScheme = darkColorScheme(
        primary = tokens.accentPrimary,
        onPrimary = tokens.background,
        primaryContainer = tokens.surfaceHighest,
        onPrimaryContainer = tokens.accentPrimary,
        secondary = tokens.accentSecondary,
        onSecondary = tokens.textPrimary,
        secondaryContainer = tokens.surfaceElevated,
        onSecondaryContainer = tokens.accentSecondary,
        tertiary = tokens.accentWarning,
        onTertiary = tokens.background,
        background = tokens.background,
        onBackground = tokens.textPrimary,
        surface = tokens.surface,
        onSurface = tokens.textPrimary,
        surfaceVariant = tokens.surfaceElevated,
        onSurfaceVariant = tokens.textSecondary,
        outline = tokens.border,
        outlineVariant = tokens.borderBright,
        error = tokens.accentDanger,
        onError = tokens.textPrimary,
    )

    val shapes = Shapes(
        small = RoundedCornerShape(8.dp),
        medium = RoundedCornerShape(tokens.padCornerRadius),
        large = RoundedCornerShape(tokens.cardCornerRadius),
        extraLarge = RoundedCornerShape(20.dp),
    )

    CompositionLocalProvider(LocalPulseForgeTokens provides tokens) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = PulseForgeTypography,
            shapes = shapes,
            content = content,
        )
    }
}
