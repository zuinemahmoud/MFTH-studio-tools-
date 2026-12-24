package com.example.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Jetons de thème centralisés pour PulseForge.
 * Permet d'ajouter d'autres thèmes (Noir OLED, Zellige, Synthwave, Haut contraste...)
 * et l'éditeur de thème en Phase 8 sans toucher aux écrans.
 */
@Immutable
data class PulseForgeThemeTokens(
    val id: String,
    val displayName: String,
    val background: Color,
    val surface: Color,
    val surfaceElevated: Color,
    val surfaceHighest: Color,
    val border: Color,
    val borderBright: Color,
    val accentPrimary: Color,
    val accentSecondary: Color,
    val accentWarning: Color,
    val accentDanger: Color,
    val accentSuccess: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val textMuted: Color,
    val padColors: List<Color>,
    val padCornerRadius: Dp,
    val cardCornerRadius: Dp,
    val glowIntensity: Float,
)

val StudioNeonTokens = PulseForgeThemeTokens(
    id = "studio_neon",
    displayName = "Studio néon",
    background = NeonAbyss,
    surface = NeonSurface,
    surfaceElevated = NeonSurfaceElevated,
    surfaceHighest = NeonSurfaceHighest,
    border = NeonBorder,
    borderBright = NeonBorderBright,
    accentPrimary = NeonCyan,
    accentSecondary = NeonMagenta,
    accentWarning = NeonAmber,
    accentDanger = NeonClipRed,
    accentSuccess = NeonOk,
    textPrimary = NeonTextPrimary,
    textSecondary = NeonTextSecondary,
    textMuted = NeonTextMuted,
    padColors = PadColorsBankA + PadColorsBankB,
    padCornerRadius = 12.dp,
    cardCornerRadius = 14.dp,
    glowIntensity = 0.85f,
)

val LocalPulseForgeTokens = staticCompositionLocalOf { StudioNeonTokens }
