package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp

object PulseForgeTheme {
    val tokens: PulseForgeThemeTokens
        @Composable get() = LocalPulseForgeTokens.current
}

@Composable
fun PulseForgeAppTheme(
    tokens: PulseForgeThemeTokens = StudioNeonTokens,
    textScaleFactor: Float = 1f,
    lowPowerMode: Boolean = false,
    content: @Composable () -> Unit,
) {
    val effectiveTokens = remember(tokens, lowPowerMode) {
        if (lowPowerMode) {
            tokens.copy(glowIntensity = (tokens.glowIntensity * 0.2f).coerceAtMost(0.25f))
        } else {
            tokens
        }
    }

    val colorScheme = if (effectiveTokens.isLight) {
        lightColorScheme(
            primary = effectiveTokens.accentPrimary,
            onPrimary = effectiveTokens.surface,
            primaryContainer = effectiveTokens.surfaceHighest,
            onPrimaryContainer = effectiveTokens.accentPrimary,
            secondary = effectiveTokens.accentSecondary,
            onSecondary = effectiveTokens.surface,
            secondaryContainer = effectiveTokens.surfaceElevated,
            onSecondaryContainer = effectiveTokens.accentSecondary,
            tertiary = effectiveTokens.accentWarning,
            onTertiary = effectiveTokens.surface,
            background = effectiveTokens.background,
            onBackground = effectiveTokens.textPrimary,
            surface = effectiveTokens.surface,
            onSurface = effectiveTokens.textPrimary,
            surfaceVariant = effectiveTokens.surfaceElevated,
            onSurfaceVariant = effectiveTokens.textSecondary,
            outline = effectiveTokens.border,
            outlineVariant = effectiveTokens.borderBright,
            error = effectiveTokens.accentDanger,
            onError = effectiveTokens.surface,
        )
    } else {
        darkColorScheme(
            primary = effectiveTokens.accentPrimary,
            onPrimary = effectiveTokens.background,
            primaryContainer = effectiveTokens.surfaceHighest,
            onPrimaryContainer = effectiveTokens.accentPrimary,
            secondary = effectiveTokens.accentSecondary,
            onSecondary = effectiveTokens.textPrimary,
            secondaryContainer = effectiveTokens.surfaceElevated,
            onSecondaryContainer = effectiveTokens.accentSecondary,
            tertiary = effectiveTokens.accentWarning,
            onTertiary = effectiveTokens.background,
            background = effectiveTokens.background,
            onBackground = effectiveTokens.textPrimary,
            surface = effectiveTokens.surface,
            onSurface = effectiveTokens.textPrimary,
            surfaceVariant = effectiveTokens.surfaceElevated,
            onSurfaceVariant = effectiveTokens.textSecondary,
            outline = effectiveTokens.border,
            outlineVariant = effectiveTokens.borderBright,
            error = effectiveTokens.accentDanger,
            onError = effectiveTokens.textPrimary,
        )
    }

    val clampedScale = textScaleFactor.coerceIn(0.85f, 1.3f)
    val scaledTypography = remember(clampedScale) {
        if (kotlin.math.abs(clampedScale - 1f) < 0.01f) {
            PulseForgeTypography
        } else {
            scaleTypography(PulseForgeTypography, clampedScale)
        }
    }

    val shapes = Shapes(
        small = RoundedCornerShape(8.dp),
        medium = RoundedCornerShape(effectiveTokens.padCornerRadius),
        large = RoundedCornerShape(effectiveTokens.cardCornerRadius),
        extraLarge = RoundedCornerShape(20.dp),
    )

    CompositionLocalProvider(LocalPulseForgeTokens provides effectiveTokens) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = scaledTypography,
            shapes = shapes,
            content = content,
        )
    }
}

private fun scaleTypography(base: Typography, factor: Float): Typography {
    fun TextStyle.scaled() = copy(
        fontSize = fontSize * factor,
        lineHeight = lineHeight * factor,
    )
    return base.copy(
        displaySmall = base.displaySmall.scaled(),
        titleLarge = base.titleLarge.scaled(),
        titleMedium = base.titleMedium.scaled(),
        titleSmall = base.titleSmall.scaled(),
        bodyLarge = base.bodyLarge.scaled(),
        bodyMedium = base.bodyMedium.scaled(),
        bodySmall = base.bodySmall.scaled(),
        labelLarge = base.labelLarge.scaled(),
        labelMedium = base.labelMedium.scaled(),
        labelSmall = base.labelSmall.scaled(),
    )
}
