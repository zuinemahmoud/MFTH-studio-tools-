package com.example.ui.theme

import androidx.compose.ui.graphics.Color

// Studio Néon — palette sombre à fort contraste (défaut)
val NeonAbyss = Color(0xFF090B12)
val NeonSurface = Color(0xFF101420)
val NeonSurfaceElevated = Color(0xFF171D2E)
val NeonSurfaceHighest = Color(0xFF20283E)
val NeonBorder = Color(0xFF28334E)
val NeonBorderBright = Color(0xFF3A4A6E)

val NeonCyan = Color(0xFF00E5FF)
val NeonMagenta = Color(0xFFFF2E93)
val NeonAmber = Color(0xFFFFB300)
val NeonLime = Color(0xFF39FF14)
val NeonViolet = Color(0xFFA855F7)
val NeonCoral = Color(0xFFFF5E5B)
val NeonTeal = Color(0xFF14F1C6)
val NeonBlue = Color(0xFF3B82F6)

val NeonTextPrimary = Color(0xFFF3F6FF)
val NeonTextSecondary = Color(0xFF9BA7C4)
val NeonTextMuted = Color(0xFF63708F)

val NeonClipRed = Color(0xFFFF1744)
val NeonWarning = Color(0xFFFFC107)
val NeonOk = Color(0xFF00E676)

// Noir OLED — économie de batterie AMOLED et contraste net
val OledBlack = Color(0xFF000000)
val OledSurface = Color(0xFF0A0C12)
val OledElevated = Color(0xFF121621)
val OledHighest = Color(0xFF1B2130)
val OledBorder = Color(0xFF242B3D)
val OledBorderBright = Color(0xFF384563)
val OledCyan = Color(0xFF38BDF8)
val OledMint = Color(0xFF2DD4BF)
val OledAmber = Color(0xFFFBBF24)
val OledTextPrimary = Color(0xFFF8FAFC)
val OledTextSecondary = Color(0xFF94A3B8)
val OledTextMuted = Color(0xFF64748B)

// Studio Clair — lisible en plein jour (mode clair complet)
val LightBg = Color(0xFFF4F6FA)
val LightSurface = Color(0xFFFFFFFF)
val LightElevated = Color(0xFFE9EEF7)
val LightHighest = Color(0xFFDCE4F2)
val LightBorder = Color(0xFFC7D2E5)
val LightBorderBright = Color(0xFF9AA9C4)
val LightPrimary = Color(0xFF026AA7)
val LightSecondary = Color(0xFFBE185D)
val LightWarning = Color(0xFFB45309)
val LightDanger = Color(0xFFDC2626)
val LightSuccess = Color(0xFF15803D)
val LightTextPrimary = Color(0xFF0F172A)
val LightTextSecondary = Color(0xFF334155)
val LightTextMuted = Color(0xFF64748B)

// Zellige Or & Émeraude — signature MFTH Studio chaleureuse
val ZelligeBg = Color(0xFF0B1110)
val ZelligeSurface = Color(0xFF121B19)
val ZelligeElevated = Color(0xFF1A2724)
val ZelligeHighest = Color(0xFF233531)
val ZelligeBorder = Color(0xFF2D453F)
val ZelligeBorderBright = Color(0xFF42665D)
val ZelligeGold = Color(0xFFF5B700)
val ZelligeEmerald = Color(0xFF10B981)
val ZelligeTerracotta = Color(0xFFF97316)
val ZelligeDanger = Color(0xFFFB7185)
val ZelligeSuccess = Color(0xFF34D399)
val ZelligeTextPrimary = Color(0xFFF5F3EC)
val ZelligeTextSecondary = Color(0xFFB5C7C0)
val ZelligeTextMuted = Color(0xFF779189)

// Haut Contraste — accessibilité maximale en scène / extérieur
val HighContrastBg = Color(0xFF000000)
val HighContrastSurface = Color(0xFF0F0F0F)
val HighContrastElevated = Color(0xFF1A1A1A)
val HighContrastHighest = Color(0xFF262626)
val HighContrastBorder = Color(0xFF8C8C8C)
val HighContrastBorderBright = Color(0xFFFFFFFF)
val HighContrastYellow = Color(0xFFFFEA00)
val HighContrastCyan = Color(0xFF00FFFF)
val HighContrastOrange = Color(0xFFFF9100)
val HighContrastDanger = Color(0xFFFF3D57)
val HighContrastSuccess = Color(0xFF00FF88)
val HighContrastTextPrimary = Color(0xFFFFFFFF)
val HighContrastTextSecondary = Color(0xFFE5E7EB)
val HighContrastTextMuted = Color(0xFFBDBDBD)

// Couleurs distinctes par groupe d'instruments (doublées par formes/libellés pour accessibilité)
val PadColorsBankA = listOf(
    Color(0xFFFF2E93), // 0 Kick — Magenta
    Color(0xFF00E5FF), // 1 Snare — Cyan
    Color(0xFFFFB300), // 2 Clap — Ambre
    Color(0xFFFF6D00), // 3 Rim — Orange
    Color(0xFF39FF14), // 4 CH — Vert acide
    Color(0xFF00E676), // 5 OH — Émeraude
    Color(0xFFA855F7), // 6 Tom Lo — Violet
    Color(0xFF7C4DFF), // 7 Tom Hi — Indigo
    Color(0xFFFF5E5B), // 8 Sub/808 — Corail
    Color(0xFF14F1C6), // 9 Perc 1 — Turquoise
    Color(0xFF3B82F6), // 10 Perc 2 — Bleu
    Color(0xFF00B8D4), // 11 Cowbell — Cyan foncé
    Color(0xFFE040FB), // 12 Shaker — Fuchsia
    Color(0xFFFFEA00), // 13 Crash — Jaune
    Color(0xFFFF80AB), // 14 Vox/FX 1 — Rose
    Color(0xFF64FFDA), // 15 Zap/FX 2 — Menthe
)

val PadColorsBankB = listOf(
    Color(0xFFEC4899),
    Color(0xFF06B6D4),
    Color(0xFFF59E0B),
    Color(0xFFEA580C),
    Color(0xFF84CC16),
    Color(0xFF10B981),
    Color(0xFF9333EA),
    Color(0xFF6366F1),
    Color(0xFFEF4444),
    Color(0xFF14B8A6),
    Color(0xFF2563EB),
    Color(0xFF0891B2),
    Color(0xFFD946EF),
    Color(0xFFEAB308),
    Color(0xFFF472B6),
    Color(0xFF2DD4BF),
)
