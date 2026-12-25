package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.audio.AudioEngineStats
import com.example.data.StudioSettings
import com.example.sequencer.VelocityCurve
import com.example.ui.components.StudioKnob
import com.example.ui.theme.PulseForgeTheme
import kotlin.math.roundToInt

@Composable
fun DiagnosticScreen(
    stats: AudioEngineStats,
    settings: StudioSettings,
    masterGain: Float,
    historyEntries: List<String>,
    onMasterGainChange: (Float) -> Unit,
    onBufferFramesChange: (Int) -> Unit,
    onLowLatencyChange: (Boolean) -> Unit,
    onHapticsChange: (Boolean) -> Unit,
    onVelocityCurveChange: (VelocityCurve) -> Unit,
    onCalibrationMsChange: (Int) -> Unit,
    onResetUnderruns: () -> Unit,
    onPanic: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val tokens = PulseForgeTheme.tokens

    Column(
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        // En-tête + bouton Panic
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(
                text = stringResource(R.string.diag_title),
                style = MaterialTheme.typography.titleMedium,
                color = tokens.accentPrimary,
            )
            Button(
                onClick = onPanic,
                colors = ButtonDefaults.buttonColors(
                    containerColor = tokens.accentDanger,
                    contentColor = tokens.textPrimary,
                ),
                modifier = Modifier.testTag("diag_panic_button"),
            ) {
                Icon(Icons.Filled.PowerSettingsNew, contentDescription = null)
                Text(stringResource(R.string.diag_panic))
            }
        }

        // Cartes métriques temps réel
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(tokens.surfaceElevated)
                .border(1.dp, tokens.border, RoundedCornerShape(14.dp))
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            MetricRow(
                label = stringResource(R.string.diag_engine_type),
                value = stringResource(R.string.diag_engine_value),
                valueColor = tokens.accentPrimary,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                MetricTile(
                    label = stringResource(R.string.diag_latency_est),
                    value = "%.1f ms".format(stats.estimatedLatencyMs),
                    color = if (stats.estimatedLatencyMs < 25f) tokens.accentSuccess else tokens.accentWarning,
                    modifier = Modifier.weight(1f),
                )
                MetricTile(
                    label = stringResource(R.string.diag_sample_rate),
                    value = "${stats.sampleRate / 1000.0} kHz",
                    color = tokens.accentPrimary,
                    modifier = Modifier.weight(1f),
                )
                MetricTile(
                    label = stringResource(R.string.diag_buffer_size),
                    value = "${stats.bufferFrames} fr",
                    color = tokens.textPrimary,
                    modifier = Modifier.weight(1f),
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                MetricTile(
                    label = stringResource(R.string.diag_cpu_load),
                    value = "${stats.cpuLoadPercent.roundToInt()}%",
                    color = when {
                        stats.cpuLoadPercent > 75f -> tokens.accentDanger
                        stats.cpuLoadPercent > 45f -> tokens.accentWarning
                        else -> tokens.accentSuccess
                    },
                    modifier = Modifier.weight(1f),
                )
                MetricTile(
                    label = stringResource(R.string.diag_voices),
                    value = "${stats.activeVoices} / 32",
                    color = tokens.accentSecondary,
                    modifier = Modifier.weight(1f),
                )
                MetricTile(
                    label = stringResource(R.string.diag_underruns),
                    value = "${stats.underrunCount}",
                    color = if (stats.underrunCount > 0) tokens.accentDanger else tokens.accentSuccess,
                    modifier = Modifier.weight(1f),
                )
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = "${stringResource(R.string.diag_focus)} : " + stringResource(
                        if (stats.hasAudioFocus) R.string.diag_focus_ok else R.string.diag_focus_lost,
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = if (stats.hasAudioFocus) tokens.accentSuccess else tokens.accentWarning,
                )
                TextButton(onClick = onResetUnderruns) {
                    Icon(Icons.Filled.Refresh, contentDescription = null)
                    Text(stringResource(R.string.diag_reset_underruns))
                }
            }
        }

        // Réglages Phase 1
        Text(
            text = stringResource(R.string.diag_settings_title),
            style = MaterialTheme.typography.titleMedium,
            color = tokens.accentSecondary,
        )

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(tokens.surfaceElevated)
                .border(1.dp, tokens.border, RoundedCornerShape(14.dp))
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth(),
            ) {
                StudioKnob(
                    label = stringResource(R.string.transport_master_gain),
                    value = masterGain,
                    min = 0f,
                    max = 1.2f,
                    defaultValue = 0.88f,
                    valueText = "${(masterGain * 100).roundToInt()}%",
                    accentColor = tokens.accentPrimary,
                    onValueChange = onMasterGainChange,
                    testTag = "knob_master_gain",
                )
                Column(modifier = Modifier.weight(1f).padding(start = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(stringResource(R.string.diag_low_latency), style = MaterialTheme.typography.bodyMedium)
                        Switch(
                            checked = settings.lowLatencyMode,
                            onCheckedChange = onLowLatencyChange,
                            colors = SwitchDefaults.colors(checkedTrackColor = tokens.accentPrimary),
                        )
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(stringResource(R.string.diag_haptics), style = MaterialTheme.typography.bodyMedium)
                        Switch(
                            checked = settings.hapticsEnabled,
                            onCheckedChange = onHapticsChange,
                            colors = SwitchDefaults.colors(checkedTrackColor = tokens.accentSecondary),
                        )
                    }
                }
            }

            // Taille tampon
            Text(stringResource(R.string.diag_buffer_frames), style = MaterialTheme.typography.bodyMedium, color = tokens.textSecondary)
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.horizontalScroll(rememberScrollState()),
            ) {
                listOf(128, 256, 512, 1024, 2048).forEach { frames ->
                    FilterChip(
                        selected = settings.bufferFrames == frames,
                        onClick = { onBufferFramesChange(frames) },
                        label = { Text("$frames fr", style = MaterialTheme.typography.labelSmall) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = tokens.accentPrimary.copy(alpha = 0.25f),
                            selectedLabelColor = tokens.accentPrimary,
                        ),
                    )
                }
            }

            // Courbe de vélocité
            Text(stringResource(R.string.diag_velocity_curve), style = MaterialTheme.typography.bodyMedium, color = tokens.textSecondary)
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.horizontalScroll(rememberScrollState()),
            ) {
                VelocityCurve.entries.forEach { curve ->
                    FilterChip(
                        selected = settings.velocityCurve == curve,
                        onClick = { onVelocityCurveChange(curve) },
                        label = { Text(stringResource(curve.labelRes), style = MaterialTheme.typography.labelSmall) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = tokens.accentSecondary.copy(alpha = 0.25f),
                            selectedLabelColor = tokens.accentSecondary,
                        ),
                    )
                }
            }

            // Calibrage latence d'enregistrement
            Column {
                Row(
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(stringResource(R.string.diag_calibration), style = MaterialTheme.typography.bodyMedium, color = tokens.textSecondary)
                    Text("${settings.calibrationMs} ms", style = MaterialTheme.typography.labelMedium, color = tokens.accentWarning)
                }
                Slider(
                    value = settings.calibrationMs.toFloat(),
                    onValueChange = { onCalibrationMsChange(it.roundToInt()) },
                    valueRange = -100f..200f,
                    colors = SliderDefaults.colors(thumbColor = tokens.accentWarning, activeTrackColor = tokens.accentWarning),
                )
            }
        }

        // Historique Annuler / Rétablir
        Text(
            text = stringResource(R.string.diag_history_title),
            style = MaterialTheme.typography.titleMedium,
            color = tokens.accentSuccess,
        )
        Surface(
            color = tokens.surfaceElevated,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, tokens.border, RoundedCornerShape(14.dp)),
        ) {
            if (historyEntries.isEmpty()) {
                Text(
                    text = stringResource(R.string.diag_history_empty),
                    style = MaterialTheme.typography.bodySmall,
                    color = tokens.textMuted,
                    modifier = Modifier.padding(14.dp),
                )
            } else {
                Column(
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.padding(12.dp),
                ) {
                    historyEntries.take(12).forEachIndexed { idx, label ->
                        Text(
                            text = "${idx + 1}. $label",
                            style = MaterialTheme.typography.bodySmall,
                            color = if (idx == 0) tokens.textPrimary else tokens.textSecondary,
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(14.dp))
    }
}

@Composable
private fun MetricRow(label: String, value: String, valueColor: Color) {
    val tokens = PulseForgeTheme.tokens
    Row(
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = tokens.textSecondary)
        Text(value, style = MaterialTheme.typography.labelMedium, color = valueColor, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun MetricTile(
    label: String,
    value: String,
    color: Color,
    modifier: Modifier = Modifier,
) {
    val tokens = PulseForgeTheme.tokens
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(tokens.surfaceHighest)
            .border(1.dp, tokens.border, RoundedCornerShape(10.dp))
            .padding(horizontal = 8.dp, vertical = 10.dp),
    ) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = tokens.textMuted, maxLines = 1)
        Spacer(modifier = Modifier.height(3.dp))
        Text(value, style = MaterialTheme.typography.titleSmall, color = color, fontWeight = FontWeight.Bold, maxLines = 1)
    }
}
