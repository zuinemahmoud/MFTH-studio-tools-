package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.audio.AudioEngineStats
import com.example.fx.FxSlot
import com.example.fx.FxType
import com.example.fx.MixerBus
import com.example.ui.theme.PulseForgeTheme
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.pow

/**
 * Calcul pur et borné de la réponse visuelle d'un EQ 3 bandes (en dB normalisés -1..+1).
 */
object EqCurveMath {
    fun sampleResponseDb(
        freqNorm: Float,
        lowKnob: Float,
        midKnob: Float,
        highKnob: Float,
    ): Float {
        val x = freqNorm.coerceIn(0f, 1f)
        val lowGain = (lowKnob.coerceIn(0f, 1f) - 0.5f) * 18f   // -9..+9 dB
        val midGain = (midKnob.coerceIn(0f, 1f) - 0.5f) * 16f   // -8..+8 dB
        val highGain = (highKnob.coerceIn(0f, 1f) - 0.5f) * 18f // -9..+9 dB

        val lowWeight = (1f / (1f + (x / 0.24f).pow(2.4f)))
        val midDist = (x - 0.48f) / 0.22f
        val midWeight = exp(-midDist * midDist)
        val highWeight = 1f / (1f + ((1f - x) / 0.28f).pow(2.2f))

        val total = lowGain * lowWeight + midGain * midWeight + highGain * highWeight
        return if (total.isFinite()) total.coerceIn(-12f, 12f) else 0f
    }

    fun dbLabel(knob: Float): String {
        val db = ((knob.coerceIn(0f, 1f) - 0.5f) * 18f)
        val rounded = kotlin.math.round(db * 10f) / 10f
        return if (rounded >= 0f) "+${rounded} dB" else "$rounded dB"
    }
}

/**
 * Analyseur visuel compact EQ3 + énergie des 4 bus (Phase 8).
 * Économique : ne collecte aucun flux par lui-même ; reçoit l'instantané [stats] uniquement
 * quand l'onglet Mix/FX est visible, et respecte le mode Éco batterie (lowPowerMode).
 */
@Composable
fun SpectrumEqVisualizer(
    stats: AudioEngineStats,
    fxRack: Map<MixerBus, List<FxSlot>>,
    modifier: Modifier = Modifier,
) {
    val tokens = PulseForgeTheme.tokens
    val masterEq = fxRack[MixerBus.MASTER]?.firstOrNull { it.type == FxType.EQ3 && !it.bypass }
    val lowKnob = masterEq?.p1 ?: 0.5f
    val midKnob = masterEq?.mix ?: 0.5f
    val highKnob = masterEq?.p2 ?: 0.5f

    Column(
        verticalArrangement = Arrangement.spacedBy(6.dp),
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(tokens.surfaceElevated)
            .border(1.dp, tokens.borderBright, RoundedCornerShape(14.dp))
            .padding(12.dp)
            .testTag("mixer_eq_visualizer"),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(
                text = if (masterEq != null) "Égaliseur Master & Spectre 4 Bus" else "Spectre 4 Bus (EQ3 Master bypass)",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = tokens.textPrimary,
            )
            Text(
                text = if (stats.isClipping) "CLIP !" else "CPU ${stats.cpuLoadPercent.toInt()}%",
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                color = if (stats.isClipping) tokens.accentDanger else tokens.accentSuccess,
            )
        }

        // Courbe EQ + barres de crête des 4 bus en Canvas (0 allocation excessive)
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(86.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(tokens.background),
        ) {
            val w = size.width
            val h = size.height
            val midY = h * 0.5f

            // Grille horizontale légère (0 dB, +6 dB, -6 dB)
            drawLine(tokens.border.copy(alpha = 0.7f), Offset(0f, midY), Offset(w, midY), strokeWidth = 1f)
            drawLine(tokens.border.copy(alpha = 0.35f), Offset(0f, h * 0.25f), Offset(w, h * 0.25f), strokeWidth = 1f)
            drawLine(tokens.border.copy(alpha = 0.35f), Offset(0f, h * 0.75f), Offset(w, h * 0.75f), strokeWidth = 1f)

            // 16 barres de spectre dérivées des crêtes temps réel (Basse / Batterie / Synthé / Master)
            val peaks = floatArrayOf(
                stats.bassPeak,
                stats.bassPeak * 0.92f + stats.drumsPeak * 0.25f,
                stats.drumsPeak,
                stats.drumsPeak * 0.85f + stats.synthPeak * 0.22f,
                stats.synthPeak,
                stats.synthPeak * 0.88f + stats.masterPeak * 0.2f,
                stats.masterPeak,
                stats.masterPeak * 0.75f,
            )
            val barCount = peaks.size * 2
            val gap = 4.dp.toPx()
            val barW = ((w - gap * (barCount + 1)) / barCount).coerceAtLeast(2f)
            for (i in 0 until barCount) {
                val pIdx = (i / 2).coerceIn(0, peaks.lastIndex)
                val shapeMod = if (i % 2 == 0) 1f else 0.78f
                val level = (peaks[pIdx] * shapeMod).coerceIn(0f, 1f)
                val barH = (level * (h - 8f)).coerceAtLeast(2f)
                val x = gap + i * (barW + gap)
                drawRoundRect(
                    brush = Brush.verticalGradient(
                        colors = listOf(tokens.accentSecondary, tokens.accentPrimary.copy(alpha = 0.45f)),
                        startY = h - barH,
                        endY = h,
                    ),
                    topLeft = Offset(x, h - barH),
                    size = Size(barW, barH),
                    cornerRadius = CornerRadius(3.dp.toPx(), 3.dp.toPx()),
                )
            }

            // Courbe de réponse EQ3
            val curvePath = Path()
            val steps = 40
            for (i in 0..steps) {
                val xNorm = i.toFloat() / steps.toFloat()
                val db = EqCurveMath.sampleResponseDb(xNorm, lowKnob, midKnob, highKnob)
                val px = xNorm * w
                val py = (midY - (db / 12f) * (h * 0.40f)).coerceIn(4f, h - 4f)
                if (i == 0) curvePath.moveTo(px, py) else curvePath.lineTo(px, py)
            }
            drawPath(
                path = curvePath,
                color = if (masterEq != null) tokens.accentSuccess else tokens.textMuted,
                style = Stroke(width = 2.6.dp.toPx()),
            )
        }

        Row(
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text("Grave ${EqCurveMath.dbLabel(lowKnob)}", style = MaterialTheme.typography.labelSmall, color = tokens.accentWarning)
            Text("Médium ${EqCurveMath.dbLabel(midKnob)}", style = MaterialTheme.typography.labelSmall, color = tokens.accentPrimary)
            Text("Aigu ${EqCurveMath.dbLabel(highKnob)}", style = MaterialTheme.typography.labelSmall, color = tokens.accentSecondary)
        }
    }
}
