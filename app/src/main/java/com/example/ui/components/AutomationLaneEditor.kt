package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Timeline
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.core.params.ParameterRegistry
import com.example.fx.AutomationPoint
import com.example.fx.MacroSlot
import com.example.ui.theme.PulseForgeTheme
import kotlin.math.PI
import kotlin.math.sin
import kotlin.random.Random

private data class LaneParam(val paramId: String, val label: String)

/**
 * Éditeur visuel de courbes d'automation pas-à-pas (16 / 32 / 64 pas).
 * Permet de dessiner au doigt une courbe par paramètre, appliquer des formes rapides
 * (rampe, descente, vague, impulsion, aléatoire) et visualiser la tête de lecture en direct.
 */
@Composable
fun AutomationLaneEditor(
    macros: List<MacroSlot>,
    automationPoints: List<AutomationPoint>,
    patternLength: Int,
    currentStep: Int,
    isPlaying: Boolean,
    isRecording: Boolean,
    onSetPoint: (stepIndex: Int, paramId: String, normValue: Float) -> Unit,
    onApplyCurve: (paramId: String, values: List<Float>) -> Unit,
    onClearParam: (paramId: String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val tokens = PulseForgeTheme.tokens
    val steps = patternLength.coerceIn(16, 64)

    val params = remember(macros) {
        val list = mutableListOf<LaneParam>()
        macros.forEach { m ->
            if (m.targetParamId.isNotBlank() && list.none { it.paramId == m.targetParamId }) {
                list.add(LaneParam(m.targetParamId, m.label))
            }
        }
        listOf(
            LaneParam(ParameterRegistry.BASS_CUTOFF, "Filtre Basse"),
            LaneParam(ParameterRegistry.BASS_DRIVE, "Drive Basse"),
            LaneParam(ParameterRegistry.SYNTH_CUTOFF, "Cutoff Synth"),
            LaneParam(ParameterRegistry.SYNTH_RES, "Réso Synth"),
            LaneParam(ParameterRegistry.SYNTH_DETUNE, "Unisson"),
            LaneParam(ParameterRegistry.BASS_VOLUME, "Vol Basse"),
            LaneParam(ParameterRegistry.SYNTH_VOLUME, "Vol Synth"),
        ).forEach { fallback ->
            if (list.none { it.paramId == fallback.paramId }) list.add(fallback)
        }
        list
    }

    var selectedParamId by remember(params) { mutableStateOf(params.first().paramId) }
    val selectedParam = params.firstOrNull { it.paramId == selectedParamId } ?: params.first()

    val laneValues = remember(automationPoints, selectedParam.paramId, steps) {
        val map = automationPoints
            .filter { it.paramId == selectedParam.paramId && it.stepIndex in 0 until steps }
            .associateBy { it.stepIndex }
        List(steps) { idx -> map[idx]?.value }
    }
    val activeCount = laneValues.count { it != null }

    Column(
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(tokens.surfaceElevated)
            .border(1.dp, tokens.border, RoundedCornerShape(14.dp))
            .padding(12.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Icon(
                    Icons.Filled.Timeline,
                    contentDescription = null,
                    tint = if (isRecording) tokens.accentDanger else tokens.accentSecondary,
                )
                Column {
                    Text("Courbes d'automation ($steps pas)", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    Text(
                        "${selectedParam.label} · $activeCount point(s)",
                        style = MaterialTheme.typography.labelSmall,
                        color = tokens.textMuted,
                    )
                }
            }
            TextButton(
                onClick = { onClearParam(selectedParam.paramId) },
                enabled = activeCount > 0,
                modifier = Modifier.testTag("automation_clear_lane_button"),
            ) {
                Icon(Icons.Filled.DeleteOutline, contentDescription = null, tint = tokens.accentDanger)
                Text("Piste", color = if (activeCount > 0) tokens.accentDanger else tokens.textMuted)
            }
        }

        // Sélection du paramètre
        Row(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.horizontalScroll(rememberScrollState()),
        ) {
            params.forEach { p ->
                val hasPts = automationPoints.any { it.paramId == p.paramId }
                FilterChip(
                    selected = p.paramId == selectedParam.paramId,
                    onClick = { selectedParamId = p.paramId },
                    label = { Text(if (hasPts) "${p.label} •" else p.label) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = tokens.accentSecondary.copy(alpha = 0.22f),
                        selectedLabelColor = tokens.accentSecondary,
                    ),
                    modifier = Modifier.testTag("automation_param_${p.paramId}"),
                )
            }
        }

        // Grille interactive drag-to-draw
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(136.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(tokens.background)
                .border(1.dp, tokens.border, RoundedCornerShape(10.dp))
                .pointerInput(selectedParam.paramId, steps) {
                    detectTapGestures { offset ->
                        val step = ((offset.x / size.width.toFloat()) * steps).toInt().coerceIn(0, steps - 1)
                        val norm = (1f - (offset.y / size.height.toFloat())).coerceIn(0f, 1f)
                        onSetPoint(step, selectedParam.paramId, norm)
                    }
                }
                .pointerInput(selectedParam.paramId, steps) {
                    detectDragGestures { change, _ ->
                        change.consume()
                        val step = ((change.position.x / size.width.toFloat()) * steps).toInt().coerceIn(0, steps - 1)
                        val norm = (1f - (change.position.y / size.height.toFloat())).coerceIn(0f, 1f)
                        onSetPoint(step, selectedParam.paramId, norm)
                    }
                }
                .testTag("automation_lane_canvas"),
        ) {
            Canvas(modifier = Modifier.matchParentSize()) {
                val w = size.width
                val h = size.height
                val colW = w / steps.toFloat()

                // Repères horizontaux (25%, 50%, 75%)
                listOf(0.25f, 0.5f, 0.75f).forEach { frac ->
                    val y = h * frac
                    drawLine(
                        color = tokens.border.copy(alpha = 0.35f),
                        start = Offset(0f, y),
                        end = Offset(w, y),
                        strokeWidth = 1f,
                    )
                }

                // Tête de lecture temps réel
                if (isPlaying && currentStep in 0 until steps) {
                    drawRect(
                        color = tokens.accentPrimary.copy(alpha = 0.18f),
                        topLeft = Offset(currentStep * colW, 0f),
                        size = Size(colW.coerceAtLeast(3f), h),
                    )
                }

                // Colonnes + courbe
                val path = Path()
                var started = false
                laneValues.forEachIndexed { idx, value ->
                    val x = idx * colW
                    if (idx % 4 == 0) {
                        drawLine(
                            color = tokens.border.copy(alpha = 0.45f),
                            start = Offset(x, 0f),
                            end = Offset(x, h),
                            strokeWidth = 1f,
                        )
                    }
                    if (value != null) {
                        val barH = (value.coerceIn(0f, 1f) * h).coerceAtLeast(3f)
                        val barColor = if (isRecording) tokens.accentDanger else tokens.accentSecondary
                        drawRect(
                            color = barColor.copy(alpha = 0.38f),
                            topLeft = Offset(x + 1f, h - barH),
                            size = Size((colW - 2f).coerceAtLeast(2f), barH),
                        )
                        val cx = x + colW * 0.5f
                        val cy = h - barH
                        if (!started) {
                            path.moveTo(cx, cy)
                            started = true
                        } else {
                            path.lineTo(cx, cy)
                        }
                        drawCircle(
                            color = barColor,
                            radius = (colW * 0.24f).coerceIn(2.5f, 5.5f),
                            center = Offset(cx, cy),
                        )
                    }
                }
                if (started) {
                    drawPath(
                        path = path,
                        color = if (isRecording) tokens.accentDanger else tokens.accentPrimary,
                        style = Stroke(width = 2.5f, cap = StrokeCap.Round),
                    )
                }
            }
        }

        // Générateurs de formes en 1 clic
        Row(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.horizontalScroll(rememberScrollState()),
        ) {
            FilterChip(
                selected = false,
                onClick = {
                    onApplyCurve(selectedParam.paramId, List(steps) { i -> (i.toFloat() / (steps - 1).coerceAtLeast(1)).coerceIn(0f, 1f) })
                },
                label = { Text("Rampe ↗") },
                modifier = Modifier.testTag("automation_shape_ramp_up"),
            )
            FilterChip(
                selected = false,
                onClick = {
                    onApplyCurve(selectedParam.paramId, List(steps) { i -> (1f - i.toFloat() / (steps - 1).coerceAtLeast(1)).coerceIn(0f, 1f) })
                },
                label = { Text("Descente ↘") },
                modifier = Modifier.testTag("automation_shape_ramp_down"),
            )
            FilterChip(
                selected = false,
                onClick = {
                    onApplyCurve(
                        selectedParam.paramId,
                        List(steps) { i -> (0.5f + 0.42f * sin(2.0 * PI * i / steps.toDouble()).toFloat()).coerceIn(0f, 1f) },
                    )
                },
                label = { Text("Vague ∿") },
                modifier = Modifier.testTag("automation_shape_sine"),
            )
            FilterChip(
                selected = false,
                onClick = {
                    onApplyCurve(selectedParam.paramId, List(steps) { i -> if (i % 4 == 0) 0.92f else 0.22f })
                },
                label = { Text("Pulse") },
                modifier = Modifier.testTag("automation_shape_pulse"),
            )
            FilterChip(
                selected = false,
                onClick = {
                    val rng = Random(System.currentTimeMillis())
                    onApplyCurve(selectedParam.paramId, List(steps) { (0.15f + rng.nextFloat() * 0.78f).coerceIn(0f, 1f) })
                },
                label = { Text("Aléatoire") },
                modifier = Modifier.testTag("automation_shape_random"),
            )
        }
    }
}
