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
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCut
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.library.SampleItem
import com.example.library.WaveformSlicerEngine
import com.example.ui.theme.PulseForgeTheme
import kotlin.math.abs
import kotlin.math.roundToInt

private enum class SlicerMode(val id: String, val label: String) {
    EQUAL("equal", "Égal"),
    TRANSIENT("transient", "Transitoires"),
    MANUAL("manual", "Manuel"),
}

/**
 * Éditeur visuel interactif pour découper une boucle ou un sample en tranches
 * assignées directement aux pads consécutifs (avec pré-écoute par tranche,
 * détection de transitoires et déplacement tactile des marqueurs).
 */
@Composable
fun WaveformSlicerSheet(
    item: SampleItem,
    waveformPreview: List<Float>,
    onDetectTransients: suspend (sensitivity: Float) -> List<Float>,
    onPreviewSlice: (startFrac: Float, endFrac: Float) -> Unit,
    onApplySlice: (
        markers: List<Float>,
        startPadIndex: Int,
        snapZeroCrossing: Boolean,
        fillSequencerSteps: Boolean,
    ) -> Unit,
    onDismiss: () -> Unit,
) {
    val tokens = PulseForgeTheme.tokens
    var mode by remember { mutableStateOf(SlicerMode.EQUAL) }
    var sliceCount by remember { mutableIntStateOf(4) }
    var sensitivity by remember { mutableFloatStateOf(0.55f) }
    var markers by remember { mutableStateOf(WaveformSlicerEngine.computeEqualMarkers(4)) }
    var selectedSlice by remember { mutableIntStateOf(0) }
    var startPad by remember { mutableIntStateOf(0) }
    var snapZero by remember { mutableStateOf(true) }
    var fillSteps by remember { mutableStateOf(false) }

    val sliceColors = remember(tokens) {
        listOf(
            tokens.accentPrimary,
            tokens.accentSecondary,
            tokens.accentSuccess,
            tokens.accentWarning,
            tokens.accentDanger,
        )
    }

    LaunchedEffect(mode, sliceCount, sensitivity) {
        when (mode) {
            SlicerMode.EQUAL -> {
                markers = WaveformSlicerEngine.computeEqualMarkers(sliceCount)
                selectedSlice = selectedSlice.coerceIn(0, markers.lastIndex)
            }
            SlicerMode.TRANSIENT -> {
                val detected = onDetectTransients(sensitivity)
                markers = WaveformSlicerEngine.sanitizeMarkers(detected)
                selectedSlice = selectedSlice.coerceIn(0, markers.lastIndex)
            }
            SlicerMode.MANUAL -> Unit
        }
    }

    val safeMarkers = remember(markers) { WaveformSlicerEngine.sanitizeMarkers(markers) }
    val safeSelected = selectedSlice.coerceIn(0, safeMarkers.lastIndex)
    val selStart = safeMarkers[safeSelected]
    val selEnd = safeMarkers.getOrElse(safeSelected + 1) { 1f }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = tokens.surfaceElevated,
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Filled.ContentCut, contentDescription = null, tint = tokens.accentSecondary)
                    Column {
                        Text("Slicer Waveform", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Text(
                            "${item.name} · ${safeMarkers.size} tranches",
                            style = MaterialTheme.typography.labelSmall,
                            color = tokens.textMuted,
                        )
                    }
                }
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Filled.Close, contentDescription = "Fermer", tint = tokens.textMuted)
                }
            }
        },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 500.dp)
                    .verticalScroll(rememberScrollState()),
            ) {
                // Modes de découpe
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                ) {
                    SlicerMode.entries.forEach { m ->
                        FilterChip(
                            selected = mode == m,
                            onClick = { mode = m },
                            leadingIcon = if (m == SlicerMode.TRANSIENT) {
                                { Icon(Icons.Filled.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp)) }
                            } else null,
                            label = { Text(m.label) },
                            modifier = Modifier.testTag("slicer_mode_${m.id}"),
                        )
                    }
                }

                // Waveform interactive avec régions colorées & marqueurs déplaçables
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(128.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(tokens.background)
                        .border(1.dp, tokens.border, RoundedCornerShape(12.dp))
                        .pointerInput(safeMarkers) {
                            detectTapGestures { offset ->
                                val frac = (offset.x / size.width.toFloat()).coerceIn(0f, 0.999f)
                                val idx = safeMarkers.indexOfLast { it <= frac }.coerceAtLeast(0)
                                selectedSlice = idx
                                val s = safeMarkers[idx]
                                val e = safeMarkers.getOrElse(idx + 1) { 1f }
                                onPreviewSlice(s, e)
                            }
                        }
                        .pointerInput(safeMarkers) {
                            var draggedIdx = -1
                            detectDragGestures(
                                onDragStart = { offset ->
                                    val frac = (offset.x / size.width.toFloat()).coerceIn(0f, 1f)
                                    var best = -1
                                    var bestDist = 0.05f
                                    for (i in 1 until safeMarkers.size) {
                                        val d = abs(safeMarkers[i] - frac)
                                        if (d < bestDist) {
                                            bestDist = d
                                            best = i
                                        }
                                    }
                                    if (best > 0) {
                                        draggedIdx = best
                                        mode = SlicerMode.MANUAL
                                    }
                                },
                                onDragEnd = { draggedIdx = -1 },
                                onDragCancel = { draggedIdx = -1 },
                                onDrag = { change, _ ->
                                    if (draggedIdx > 0 && draggedIdx < markers.size) {
                                        change.consume()
                                        val frac = (change.position.x / size.width.toFloat()).coerceIn(0.02f, 0.98f)
                                        val lo = markers[draggedIdx - 1] + 0.025f
                                        val hi = markers.getOrElse(draggedIdx + 1) { 1f } - 0.025f
                                        if (lo < hi) {
                                            val updated = markers.toMutableList()
                                            updated[draggedIdx] = frac.coerceIn(lo, hi)
                                            markers = updated
                                        }
                                    }
                                },
                            )
                        }
                        .testTag("slicer_waveform_canvas"),
                ) {
                    Canvas(modifier = Modifier.matchParentSize()) {
                        val w = size.width
                        val h = size.height
                        val mid = h * 0.5f

                        // Fonds des tranches
                        safeMarkers.forEachIndexed { idx, s ->
                            val e = safeMarkers.getOrElse(idx + 1) { 1f }
                            val c = sliceColors[idx % sliceColors.size]
                            val alpha = if (idx == safeSelected) 0.24f else 0.08f
                            drawRect(
                                color = c.copy(alpha = alpha),
                                topLeft = Offset(s * w, 0f),
                                size = Size(((e - s) * w).coerceAtLeast(1f), h),
                            )
                        }

                        // Ligne médiane
                        drawLine(
                            color = tokens.border.copy(alpha = 0.6f),
                            start = Offset(0f, mid),
                            end = Offset(w, mid),
                            strokeWidth = 1f,
                        )

                        // Barres waveform
                        val bars = if (waveformPreview.isNotEmpty()) waveformPreview else List(48) { 0.25f }
                        val stepW = w / bars.size.toFloat()
                        bars.forEachIndexed { i, amp ->
                            val frac = i.toFloat() / bars.size.toFloat()
                            val sliceIdx = safeMarkers.indexOfLast { it <= frac }.coerceAtLeast(0)
                            val c = sliceColors[sliceIdx % sliceColors.size]
                            val barH = (amp.coerceIn(0.05f, 1f) * h * 0.84f)
                            drawLine(
                                color = if (sliceIdx == safeSelected) c else c.copy(alpha = 0.62f),
                                start = Offset(i * stepW + stepW * 0.5f, mid - barH * 0.5f),
                                end = Offset(i * stepW + stepW * 0.5f, mid + barH * 0.5f),
                                strokeWidth = (stepW * 0.62f).coerceAtLeast(2f),
                            )
                        }

                        // Marqueurs de coupe
                        for (i in 1 until safeMarkers.size) {
                            val x = safeMarkers[i] * w
                            val isSelectedBorder = (i == safeSelected || i == safeSelected + 1)
                            drawLine(
                                color = if (isSelectedBorder) Color.White else tokens.accentSecondary,
                                start = Offset(x, 0f),
                                end = Offset(x, h),
                                strokeWidth = if (isSelectedBorder) 3f else 2f,
                            )
                            drawCircle(
                                color = if (isSelectedBorder) Color.White else tokens.accentSecondary,
                                radius = 7f,
                                center = Offset(x, 10f),
                            )
                        }
                    }
                }

                // Barre d'info tranche sélectionnée + pré-écoute + édition marqueur
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = "Slice #${safeSelected + 1} (${(selStart * 100).roundToInt()}%→${(selEnd * 100).roundToInt()}%)",
                        style = MaterialTheme.typography.labelMedium,
                        color = sliceColors[safeSelected % sliceColors.size],
                        fontWeight = FontWeight.SemiBold,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                        IconButton(
                            onClick = { onPreviewSlice(selStart, selEnd) },
                            modifier = Modifier.testTag("slicer_preview_slice_button"),
                        ) {
                            Icon(Icons.Filled.PlayArrow, contentDescription = "Écouter tranche", tint = tokens.accentPrimary)
                        }
                        IconButton(
                            onClick = {
                                mode = SlicerMode.MANUAL
                                markers = WaveformSlicerEngine.addMarkerInLongestSlice(markers)
                            },
                            enabled = safeMarkers.size < 16,
                            modifier = Modifier.testTag("slicer_add_marker_button"),
                        ) {
                            Icon(Icons.Filled.Add, contentDescription = "Ajouter marqueur", tint = tokens.accentSuccess)
                        }
                        IconButton(
                            onClick = {
                                if (safeMarkers.size > 2 && safeSelected > 0) {
                                    mode = SlicerMode.MANUAL
                                    val updated = safeMarkers.toMutableList()
                                    updated.removeAt(safeSelected)
                                    markers = updated
                                    selectedSlice = (safeSelected - 1).coerceAtLeast(0)
                                }
                            },
                            enabled = safeMarkers.size > 2 && safeSelected > 0,
                            modifier = Modifier.testTag("slicer_remove_marker_button"),
                        ) {
                            Icon(Icons.Filled.DeleteOutline, contentDescription = "Supprimer marqueur", tint = tokens.accentDanger)
                        }
                    }
                }

                // Contrôles spécifiques au mode
                if (mode == SlicerMode.EQUAL) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(4, 8, 12, 16).forEach { c ->
                            FilterChip(
                                selected = sliceCount == c,
                                onClick = { sliceCount = c },
                                label = { Text("$c") },
                                modifier = Modifier.testTag("slicer_count_$c"),
                            )
                        }
                    }
                } else if (mode == SlicerMode.TRANSIENT) {
                    Column {
                        Text(
                            "Sensibilité transitoires : ${(sensitivity * 100).roundToInt()}%",
                            style = MaterialTheme.typography.labelSmall,
                            color = tokens.textSecondary,
                        )
                        Slider(
                            value = sensitivity,
                            onValueChange = { sensitivity = it },
                            colors = SliderDefaults.colors(thumbColor = tokens.accentSecondary, activeTrackColor = tokens.accentSecondary),
                        )
                    }
                } else {
                    Text(
                        "Astuce : touchez une tranche pour l'écouter, glissez les lignes blanches pour ajuster les coupes.",
                        style = MaterialTheme.typography.labelSmall,
                        color = tokens.textMuted,
                    )
                }

                // Destination pads
                Text("Pads de destination", style = MaterialTheme.typography.labelLarge, color = tokens.accentPrimary)
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                ) {
                    listOf(0 to "A1–A16", 8 to "A9–B8", 16 to "B1–B16").forEach { (idx, label) ->
                        FilterChip(
                            selected = startPad == idx,
                            onClick = { startPad = idx },
                            label = { Text(label) },
                        )
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("Anti-clic (zero-crossing)", style = MaterialTheme.typography.bodySmall)
                    Switch(checked = snapZero, onCheckedChange = { snapZero = it })
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Séquencer les slices", style = MaterialTheme.typography.bodySmall)
                        Text("Place les hits en ligne dans le pattern actif", style = MaterialTheme.typography.labelSmall, color = tokens.textMuted)
                    }
                    Switch(checked = fillSteps, onCheckedChange = { fillSteps = it })
                }

                OutlinedButton(
                    onClick = { onPreviewSlice(0f, 1f) },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                ) {
                    Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Écouter le sample complet")
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onApplySlice(safeMarkers, startPad, snapZero, fillSteps) },
                colors = ButtonDefaults.buttonColors(containerColor = tokens.accentSecondary),
                modifier = Modifier.heightIn(min = 48.dp).testTag("slicer_apply_button"),
            ) {
                Icon(Icons.Filled.ContentCut, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Découper (${safeMarkers.size} pads)")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Annuler", color = tokens.textMuted)
            }
        },
    )
}
