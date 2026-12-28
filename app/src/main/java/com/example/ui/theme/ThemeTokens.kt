package com.example.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Jetons de thème centralisés pour PulseForge (MFTH Studio).
 * Supporte thèmes sombres, Noir OLED, Zellige Or, Haut contraste et Studio Clair.
 */
@Immutable
data class PulseForgeThemeTokens(
    val id: String,
    val displayName: String,
    val isLight: Boolean = false,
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
    displayName = "Studio Néon",
    isLight = false,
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

val MidnightOledTokens = PulseForgeThemeTokens(
    id = "midnight_oled",
    displayName = "Noir OLED",
    isLight = false,
    background = OledBlack,
    surface = OledSurface,
    surfaceElevated = OledElevated,
    surfaceHighest = OledHighest,
    border = OledBorder,
    borderBright = OledBorderBright,
    accentPrimary = OledCyan,
    accentSecondary = OledMint,
    accentWarning = OledAmber,
    accentDanger = NeonClipRed,
    accentSuccess = NeonOk,
    textPrimary = OledTextPrimary,
    textSecondary = OledTextSecondary,
    textMuted = OledTextMuted,
    padColors = PadColorsBankA + PadColorsBankB,
    padCornerRadius = 12.dp,
    cardCornerRadius = 14.dp,
    glowIntensity = 0.45f,
)

val DaylightStudioTokens = PulseForgeThemeTokens(
    id = "daylight_studio",
    displayName = "Studio Clair",
    isLight = true,
    background = LightBg,
    surface = LightSurface,
    surfaceElevated = LightElevated,
    surfaceHighest = LightHighest,
    border = LightBorder,
    borderBright = LightBorderBright,
    accentPrimary = LightPrimary,
    accentSecondary = LightSecondary,
    accentWarning = LightWarning,
    accentDanger = LightDanger,
    accentSuccess = LightSuccess,
    textPrimary = LightTextPrimary,
    textSecondary = LightTextSecondary,
    textMuted = LightTextMuted,
    padColors = PadColorsBankA + PadColorsBankB,
    padCornerRadius = 12.dp,
    cardCornerRadius = 14.dp,
    glowIntensity = 0.25f,
)

val ZelligeGoldTokens = PulseForgeThemeTokens(
    id = "zellige_gold",
    displayName = "Zellige Or",
    isLight = false,
    background = ZelligeBg,
    surface = ZelligeSurface,
    surfaceElevated = ZelligeElevated,
    surfaceHighest = ZelligeHighest,
    border = ZelligeBorder,
    borderBright = ZelligeBorderBright,
    accentPrimary = ZelligeGold,
    accentSecondary = ZelligeEmerald,
    accentWarning = ZelligeTerracotta,
    accentDanger = ZelligeDanger,
    accentSuccess = ZelligeSuccess,
    textPrimary = ZelligeTextPrimary,
    textSecondary = ZelligeTextSecondary,
    textMuted = ZelligeTextMuted,
    padColors = PadColorsBankA + PadColorsBankB,
    padCornerRadius = 12.dp,
    cardCornerRadius = 14.dp,
    glowIntensity = 0.72f,
)

val HighContrastTokens = PulseForgeThemeTokens(
    id = "high_contrast",
    displayName = "Haut Contraste",
    isLight = false,
    background = HighContrastBg,
    surface = HighContrastSurface,
    surfaceElevated = HighContrastElevated,
    surfaceHighest = HighContrastHighest,
    border = HighContrastBorder,
    borderBright = HighContrastBorderBright,
    accentPrimary = HighContrastYellow,
    accentSecondary = HighContrastCyan,
    accentWarning = HighContrastOrange,
    accentDanger = HighContrastDanger,
    accentSuccess = HighContrastSuccess,
    textPrimary = HighContrastTextPrimary,
    textSecondary = HighContrastTextSecondary,
    textMuted = HighContrastTextMuted,
    padColors = PadColorsBankA + PadColorsBankB,
    padCornerRadius = 10.dp,
    cardCornerRadius = 12.dp,
    glowIntensity = 0.2f,
)

object ThemeCatalog {
    val allThemes: List<PulseForgeThemeTokens> = listOf(
        StudioNeonTokens,
        MidnightOledTokens,
        DaylightStudioTokens,
        ZelligeGoldTokens,
        HighContrastTokens,
    )

    fun byId(id: String?): PulseForgeThemeTokens =
        allThemes.firstOrNull { it.id.equals(id?.trim(), ignoreCase = true) } ?: StudioNeonTokens
}

val LocalPulseForgeTokens = staticCompositionLocalOf { StudioNeonTokens }
