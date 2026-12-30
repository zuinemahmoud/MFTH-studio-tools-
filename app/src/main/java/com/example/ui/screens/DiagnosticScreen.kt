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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.audio.AudioEngineStats
import com.example.audio.AudioStabilityTier
import com.example.audio.RecommendedAudioProfile
import com.example.data.StudioSettings
import com.example.sequencer.VelocityCurve
import com.example.ui.components.StudioKnob
import com.example.ui.theme.PulseForgeTheme
import kotlinx.coroutines.flow.StateFlow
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
    onToggleTestSine: (Boolean) -> Unit = {},
    statsFlow: StateFlow<AudioEngineStats>? = null,
    recommendedProfile: RecommendedAudioProfile? = null,
    isAnalyzingAudio: Boolean = false,
    onRunAutoDetect: () -> Unit = {},
    onAutoAudioAdaptChange: (Boolean) -> Unit = {},
    onSelectTheme: (String) -> Unit = {},
    onTextScaleChange: (Float) -> Unit = {},
    onLowPowerChange: (Boolean) -> Unit = {},
    onOpenWiki: () -> Unit = {},
    onOpenAbout: () -> Unit = {},
    onClearClip: () -> Unit = {},
    onAudioTierPrefChange: (String) -> Unit = {},
    onAudioFormatPrefChange: (String) -> Unit = {},
    onBuildDebugReport: () -> String = { "" },
    modifier: Modifier = Modifier,
) {
    val tokens = PulseForgeTheme.tokens
    val context = LocalContext.current
    val liveStats = if (statsFlow != null) {
        val collected by statsFlow.collectAsStateWithLifecycle()
        collected
    } else {
        stats
    }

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
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("diag_panic_button"),
            ) {
                Icon(Icons.Filled.PowerSettingsNew, contentDescription = null)
                Text(stringResource(R.string.diag_panic))
            }
        }

        // Carte Apparence, Thèmes & Confort visuel
        AppearanceSettingsCard(
            settings = settings,
            onSelectTheme = onSelectTheme,
            onTextScaleChange = onTextScaleChange,
            onLowPowerChange = onLowPowerChange,
            onOpenWiki = onOpenWiki,
            onOpenAbout = onOpenAbout,
        )

        // Carte Détection & adaptation automatique par téléphone
        AutoAudioSetupCard(
            liveStats = liveStats,
            settings = settings,
            recommendedProfile = recommendedProfile,
            isAnalyzing = isAnalyzingAudio,
            onRunAutoDetect = onRunAutoDetect,
            onAutoAudioAdaptChange = onAutoAudioAdaptChange,
        )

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
            AudioHealthBanner(
                liveStats = liveStats,
                onClearClip = onClearClip,
                onRunAutoDetect = onRunAutoDetect,
            )
            MetricRow(
                label = stringResource(R.string.diag_engine_type),
                value = if (liveStats.isStableMode) {
                    "${liveStats.activeFormatLabel} · ${stringResource(R.string.diag_mode_stable)}"
                } else {
                    "${liveStats.activeFormatLabel} · ${stringResource(R.string.diag_mode_low_latency)}"
                },
                valueColor = tokens.accentPrimary,
            )
            MetricRow(
                label = stringResource(R.string.diag_output_route),
                value = "${liveStats.outputRouteLabel} · ${liveStats.activeBurstMultiplier}× bloc natif",
                valueColor = tokens.accentSecondary,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                MetricTile(
                    label = stringResource(R.string.diag_latency_est),
                    value = "%.1f ms".format(liveStats.estimatedLatencyMs),
                    color = if (liveStats.estimatedLatencyMs < 35f) tokens.accentSuccess else tokens.accentWarning,
                    modifier = Modifier.weight(1f),
                )
                MetricTile(
                    label = stringResource(R.string.diag_sample_rate),
                    value = "${liveStats.sampleRate / 1000.0} kHz",
                    color = tokens.accentPrimary,
                    modifier = Modifier.weight(1f),
                )
                MetricTile(
                    label = stringResource(R.string.diag_buffer_size),
                    value = "${liveStats.bufferFrames} fr",
                    color = tokens.textPrimary,
                    modifier = Modifier.weight(1f),
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                MetricTile(
                    label = stringResource(R.string.diag_cpu_load),
                    value = "${liveStats.cpuLoadPercent.roundToInt()}%",
                    color = when {
                        liveStats.cpuLoadPercent > 75f -> tokens.accentDanger
                        liveStats.cpuLoadPercent > 50f -> tokens.accentWarning
                        else -> tokens.accentSuccess
                    },
                    modifier = Modifier.weight(1f),
                )
                MetricTile(
                    label = stringResource(R.string.diag_voices),
                    value = "${liveStats.activeVoices} / ${liveStats.maxVoices}",
                    color = tokens.accentSecondary,
                    modifier = Modifier.weight(1f),
                )
                MetricTile(
                    label = stringResource(R.string.diag_underruns),
                    value = "${liveStats.underrunCount}",
                    color = if (liveStats.underrunCount > 0) tokens.accentDanger else tokens.accentSuccess,
                    modifier = Modifier.weight(1f),
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                MetricTile(
                    label = stringResource(R.string.diag_memory),
                    value = "${liveStats.usedMemoryMb}/${liveStats.maxMemoryMb} Mo",
                    color = tokens.accentPrimary,
                    modifier = Modifier.weight(1f),
                )
                MetricTile(
                    label = stringResource(R.string.diag_fx_ram),
                    value = "${liveStats.fxBufferKb} Ko",
                    color = tokens.accentSuccess,
                    modifier = Modifier.weight(1f),
                )
                MetricTile(
                    label = stringResource(R.string.diag_auto_grow),
                    value = "+${liveStats.autoBufferGrowCount}",
                    color = if (liveStats.autoBufferGrowCount > 0) tokens.accentWarning else tokens.accentSuccess,
                    modifier = Modifier.weight(1f),
                )
            }
            MetricRow(
                label = stringResource(R.string.diag_tier_title),
                value = "${liveStats.performanceTierLabel} · ${stringResource(R.string.diag_native_burst)} ${liveStats.nativeBurstFrames} fr",
                valueColor = if (liveStats.isEcoMode) tokens.accentSuccess else tokens.textSecondary,
            )

            // Bouton Test sinus (preuve audio pure 440 Hz)
            Button(
                onClick = { onToggleTestSine(!liveStats.testSineEnabled) },
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (liveStats.testSineEnabled) tokens.accentWarning else tokens.accentSuccess,
                    contentColor = tokens.background,
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("diag_test_sine_button"),
            ) {
                Icon(Icons.Filled.GraphicEq, contentDescription = null)
                Text(
                    text = "  " + stringResource(
                        if (liveStats.testSineEnabled) R.string.diag_test_sine_stop else R.string.diag_test_sine_start,
                    ),
                    fontWeight = FontWeight.Bold,
                )
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = "${stringResource(R.string.diag_focus)} : " + stringResource(
                        if (liveStats.hasAudioFocus) R.string.diag_focus_ok else R.string.diag_focus_lost,
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = if (liveStats.hasAudioFocus) tokens.accentSuccess else tokens.accentWarning,
                )
                TextButton(
                    onClick = onResetUnderruns,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("diag_reset_underruns_button"),
                ) {
                    Icon(Icons.Filled.Refresh, contentDescription = null)
                    Text(stringResource(R.string.diag_reset_underruns))
                }
            }
            val copiedMsg = stringResource(R.string.diag_report_copied)
            androidx.compose.material3.OutlinedButton(
                onClick = {
                    val report = onBuildDebugReport()
                    if (report.isNotBlank()) {
                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                        cm?.setPrimaryClip(ClipData.newPlainText("PulseForge Audio Report", report))
                        Toast.makeText(context, copiedMsg, Toast.LENGTH_SHORT).show()
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("diag_copy_report_button"),
            ) {
                Icon(Icons.Filled.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.padding(start = 6.dp))
                Text(stringResource(R.string.diag_copy_report))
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
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(
                                    if (settings.lowLatencyMode) R.string.diag_mode_low_latency else R.string.diag_mode_stable,
                                ),
                                style = MaterialTheme.typography.bodyMedium,
                            )
                            Text(
                                text = if (settings.lowLatencyMode) "4× bloc natif" else "${settings.audioBurstMultiplier}× bloc natif (recommandé)",
                                style = MaterialTheme.typography.labelSmall,
                                color = tokens.textMuted,
                            )
                        }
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

            // Profil performance & RAM (optimisé dès 2 Go RAM)
            Text(stringResource(R.string.diag_tier_title), style = MaterialTheme.typography.bodyMedium, color = tokens.textSecondary)
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.horizontalScroll(rememberScrollState()),
            ) {
                listOf(
                    "auto" to R.string.diag_tier_auto,
                    "eco_2gb" to R.string.diag_tier_eco,
                    "balanced" to R.string.diag_tier_balanced,
                    "high" to R.string.diag_tier_high,
                ).forEach { (id, labelRes) ->
                    FilterChip(
                        selected = settings.audioTierPref == id,
                        onClick = { onAudioTierPrefChange(id) },
                        label = { Text(stringResource(labelRes), style = MaterialTheme.typography.labelSmall) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = tokens.accentSuccess.copy(alpha = 0.25f),
                            selectedLabelColor = tokens.accentSuccess,
                        ),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("diag_tier_$id"),
                    )
                }
            }

            // Format de sortie PCM (PCM 16 ditherisé recommandé sur téléphones 2 Go RAM)
            Text(stringResource(R.string.diag_format_title), style = MaterialTheme.typography.bodyMedium, color = tokens.textSecondary)
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.horizontalScroll(rememberScrollState()),
            ) {
                listOf(
                    "auto" to R.string.diag_format_auto,
                    "pcm16" to R.string.diag_format_pcm16,
                    "float32" to R.string.diag_format_float32,
                ).forEach { (id, labelRes) ->
                    FilterChip(
                        selected = settings.audioFormatPref == id,
                        onClick = { onAudioFormatPrefChange(id) },
                        label = { Text(stringResource(labelRes), style = MaterialTheme.typography.labelSmall) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = tokens.accentPrimary.copy(alpha = 0.25f),
                            selectedLabelColor = tokens.accentPrimary,
                        ),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("diag_format_$id"),
                    )
                }
            }

            // Taille tampon audio dynamique (128 à 1024 échantillons, pas de 64)
            val clampedBufferFrames = settings.bufferFrames.coerceIn(
                com.example.audio.AudioTrackEngine.MIN_USER_BUFFER_FRAMES,
                com.example.audio.AudioTrackEngine.MAX_USER_BUFFER_FRAMES,
            )
            val estBufferMs = clampedBufferFrames * 1000f / liveStats.sampleRate.coerceAtLeast(8000)
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        stringResource(R.string.diag_buffer_frames),
                        style = MaterialTheme.typography.bodyMedium,
                        color = tokens.textSecondary,
                    )
                    Text(
                        text = stringResource(R.string.diag_buffer_value_fmt, clampedBufferFrames, estBufferMs),
                        style = MaterialTheme.typography.labelMedium,
                        color = tokens.accentPrimary,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.testTag("diag_buffer_readout"),
                    )
                }
                if (liveStats.bufferFrames > 0 && liveStats.bufferFrames != clampedBufferFrames) {
                    Text(
                        text = stringResource(R.string.diag_buffer_hw_fmt, liveStats.bufferFrames),
                        style = MaterialTheme.typography.labelSmall,
                        color = tokens.textMuted,
                        modifier = Modifier.testTag("diag_buffer_hw_readout"),
                    )
                }
                Slider(
                    value = clampedBufferFrames.toFloat(),
                    onValueChange = { raw ->
                        val snapped = com.example.audio.AudioTrackEngine.snapBufferFrames(raw.roundToInt())
                        if (snapped != settings.bufferFrames) {
                            onBufferFramesChange(snapped)
                        }
                    },
                    valueRange = com.example.audio.AudioTrackEngine.MIN_USER_BUFFER_FRAMES.toFloat()..
                        com.example.audio.AudioTrackEngine.MAX_USER_BUFFER_FRAMES.toFloat(),
                    steps = 13,
                    colors = SliderDefaults.colors(
                        thumbColor = tokens.accentPrimary,
                        activeTrackColor = tokens.accentPrimary,
                        inactiveTrackColor = tokens.surfaceHighest,
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("diag_buffer_slider"),
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                ) {
                    listOf(128, 256, 512, 768, 1024).forEach { frames ->
                        FilterChip(
                            selected = clampedBufferFrames == frames,
                            onClick = { onBufferFramesChange(frames) },
                            label = {
                                Text(
                                    stringResource(R.string.diag_buffer_chip_fmt, frames),
                                    style = MaterialTheme.typography.labelSmall,
                                )
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = tokens.accentPrimary.copy(alpha = 0.25f),
                                selectedLabelColor = tokens.accentPrimary,
                            ),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("diag_buffer_$frames"),
                        )
                    }
                }
                Text(
                    text = stringResource(R.string.diag_buffer_hint),
                    style = MaterialTheme.typography.labelSmall,
                    color = tokens.textMuted,
                )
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
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = tokens.textMuted,
            maxLines = 1,
            softWrap = false,
        )
        Spacer(modifier = Modifier.height(3.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.titleSmall,
            color = color,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            softWrap = false,
        )
    }
}

@Composable
private fun AudioHealthBanner(
    liveStats: AudioEngineStats,
    onClearClip: () -> Unit,
    onRunAutoDetect: () -> Unit,
) {
    val tokens = PulseForgeTheme.tokens
    val (bannerColor, message, showClearClip, showOptimize) = when {
        liveStats.isClipping -> HealthBannerState(
            color = tokens.accentDanger,
            message = stringResource(R.string.diag_health_clip),
            showClearClip = true,
            showOptimize = false,
        )
        liveStats.underrunCount > 0 -> HealthBannerState(
            color = tokens.accentDanger,
            message = stringResource(R.string.diag_health_underruns, liveStats.underrunCount),
            showClearClip = false,
            showOptimize = true,
        )
        liveStats.cpuLoadPercent > 65f -> HealthBannerState(
            color = tokens.accentWarning,
            message = stringResource(R.string.diag_health_high_load, liveStats.cpuLoadPercent.roundToInt()),
            showClearClip = false,
            showOptimize = true,
        )
        liveStats.autoAdaptationCount > 0 -> HealthBannerState(
            color = tokens.accentWarning,
            message = stringResource(R.string.diag_health_adapted),
            showClearClip = false,
            showOptimize = false,
        )
        else -> HealthBannerState(
            color = tokens.accentSuccess,
            message = stringResource(R.string.diag_health_clean),
            showClearClip = false,
            showOptimize = false,
        )
    }

    Surface(
        color = bannerColor.copy(alpha = 0.14f),
        shape = RoundedCornerShape(10.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, bannerColor.copy(alpha = 0.45f), RoundedCornerShape(10.dp))
            .testTag("diag_health_banner"),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 6.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.weight(1f),
            ) {
                Icon(
                    imageVector = if (bannerColor == tokens.accentSuccess) {
                        Icons.Filled.CheckCircle
                    } else {
                        Icons.Filled.Warning
                    },
                    contentDescription = null,
                    tint = bannerColor,
                    modifier = Modifier.size(18.dp),
                )
                Text(
                    text = message,
                    style = MaterialTheme.typography.labelMedium,
                    color = bannerColor,
                    fontWeight = FontWeight.Bold,
                )
            }
            if (showClearClip) {
                TextButton(
                    onClick = onClearClip,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("diag_clear_clip_button"),
                ) {
                    Text(
                        text = stringResource(R.string.diag_clear_clip),
                        style = MaterialTheme.typography.labelSmall,
                        color = bannerColor,
                        fontWeight = FontWeight.Bold,
                    )
                }
            } else if (showOptimize) {
                TextButton(
                    onClick = onRunAutoDetect,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("diag_quick_optimize_button"),
                ) {
                    Text(
                        text = "Optimiser",
                        style = MaterialTheme.typography.labelSmall,
                        color = bannerColor,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
        }
    }
}

private data class HealthBannerState(
    val color: Color,
    val message: String,
    val showClearClip: Boolean,
    val showOptimize: Boolean,
)

@Composable
private fun AutoAudioSetupCard(
    liveStats: AudioEngineStats,
    settings: StudioSettings,
    recommendedProfile: RecommendedAudioProfile?,
    isAnalyzing: Boolean,
    onRunAutoDetect: () -> Unit,
    onAutoAudioAdaptChange: (Boolean) -> Unit,
) {
    val tokens = PulseForgeTheme.tokens
    val tierColor = when (recommendedProfile?.tier) {
        AudioStabilityTier.PRO_LOW_LATENCY -> tokens.accentSuccess
        AudioStabilityTier.BALANCED_STABLE -> tokens.accentPrimary
        AudioStabilityTier.SAFE_COMPAT -> tokens.accentWarning
        AudioStabilityTier.ULTRA_SAFE -> tokens.accentDanger
        null -> tokens.accentPrimary
    }
    val tierLabel = recommendedProfile?.tier?.label
        ?: settings.autoSetupProfileLabel.ifBlank { "Auto" }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(tokens.surfaceElevated)
            .border(1.dp, tierColor.copy(alpha = 0.45f), RoundedCornerShape(14.dp))
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.weight(1f),
            ) {
                Icon(
                    imageVector = Icons.Filled.Tune,
                    contentDescription = null,
                    tint = tierColor,
                    modifier = Modifier.size(20.dp),
                )
                Text(
                    text = stringResource(R.string.diag_auto_title),
                    style = MaterialTheme.typography.titleSmall,
                    color = tokens.textPrimary,
                    fontWeight = FontWeight.Bold,
                )
            }
            Surface(
                color = tierColor.copy(alpha = 0.18f),
                shape = RoundedCornerShape(999.dp),
            ) {
                Text(
                    text = tierLabel,
                    style = MaterialTheme.typography.labelSmall,
                    color = tierColor,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                )
            }
        }

        if (recommendedProfile != null) {
            val facts = recommendedProfile.facts
            val deviceTitle = "${facts.manufacturer} ${facts.model}".trim().ifBlank { "Appareil Android" }
            Text(
                text = "$deviceTitle · API ${facts.sdkInt} · ${facts.cpuCores} cœurs · ${facts.totalRamMb} Mo RAM",
                style = MaterialTheme.typography.bodySmall,
                color = tokens.textSecondary,
            )
            Text(
                text = recommendedProfile.summary,
                style = MaterialTheme.typography.labelMedium,
                color = tierColor,
                fontWeight = FontWeight.SemiBold,
            )
            recommendedProfile.benchmark?.let { bench ->
                val benchColor = when {
                    !bench.isClean || bench.cpuLoadPercent >= 55f -> tokens.accentDanger
                    bench.cpuLoadPercent >= 32f -> tokens.accentWarning
                    else -> tokens.accentSuccess
                }
                MetricRow(
                    label = stringResource(R.string.diag_benchmark_label),
                    value = if (bench.isClean) {
                        "${"%.1f".format(bench.cpuLoadPercent)}% temps réel (${bench.renderedFrames} fr)"
                    } else {
                        "Anomalie détectée"
                    },
                    valueColor = benchColor,
                )
            }
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                recommendedProfile.reasons.take(4).forEach { reason ->
                    Row(
                        verticalAlignment = Alignment.Top,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.CheckCircle,
                            contentDescription = null,
                            tint = tierColor.copy(alpha = 0.85f),
                            modifier = Modifier
                                .padding(top = 2.dp)
                                .size(13.dp),
                        )
                        Text(
                            text = reason,
                            style = MaterialTheme.typography.labelSmall,
                            color = tokens.textSecondary,
                        )
                    }
                }
            }
        }

        if (liveStats.autoAdaptationCount > 0 || liveStats.lastAdaptationReason.isNotBlank()) {
            Surface(
                color = tokens.surfaceHighest,
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = "${stringResource(R.string.diag_adapt_count)} : ${liveStats.autoAdaptationCount}",
                        style = MaterialTheme.typography.labelSmall,
                        color = tokens.accentWarning,
                        fontWeight = FontWeight.Bold,
                    )
                    if (liveStats.lastAdaptationReason.isNotBlank()) {
                        Text(
                            text = liveStats.lastAdaptationReason,
                            style = MaterialTheme.typography.labelSmall,
                            color = tokens.textSecondary,
                        )
                    }
                }
            }
        }

        Button(
            onClick = onRunAutoDetect,
            enabled = !isAnalyzing,
            colors = ButtonDefaults.buttonColors(
                containerColor = tokens.accentPrimary,
                contentColor = tokens.background,
            ),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .testTag("diag_auto_detect_button"),
        ) {
            if (isAnalyzing) {
                CircularProgressIndicator(
                    strokeWidth = 2.dp,
                    color = tokens.background,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.padding(start = 8.dp))
                Text(
                    text = stringResource(R.string.diag_auto_detect_running),
                    fontWeight = FontWeight.Bold,
                )
            } else {
                Icon(Icons.Filled.AutoFixHigh, contentDescription = null)
                Spacer(modifier = Modifier.padding(start = 8.dp))
                Text(
                    text = stringResource(R.string.diag_auto_detect_button),
                    fontWeight = FontWeight.Bold,
                )
            }
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                Text(
                    text = stringResource(R.string.diag_auto_adapt_title),
                    style = MaterialTheme.typography.bodyMedium,
                    color = tokens.textPrimary,
                )
                Text(
                    text = stringResource(R.string.diag_auto_adapt_sub),
                    style = MaterialTheme.typography.labelSmall,
                    color = tokens.textMuted,
                )
            }
            Switch(
                checked = settings.autoAudioAdapt,
                onCheckedChange = onAutoAudioAdaptChange,
                colors = SwitchDefaults.colors(checkedTrackColor = tokens.accentPrimary),
                modifier = Modifier.testTag("diag_auto_adapt_switch"),
            )
        }
    }
}

@Composable
private fun AppearanceSettingsCard(
    settings: StudioSettings,
    onSelectTheme: (String) -> Unit,
    onTextScaleChange: (Float) -> Unit,
    onLowPowerChange: (Boolean) -> Unit,
    onOpenWiki: () -> Unit,
    onOpenAbout: () -> Unit,
) {
    val tokens = PulseForgeTheme.tokens
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(tokens.surfaceElevated)
            .border(1.dp, tokens.borderBright, RoundedCornerShape(14.dp))
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            text = "Apparence, Thèmes & Confort",
            style = MaterialTheme.typography.titleSmall,
            color = tokens.accentSecondary,
            fontWeight = FontWeight.Bold,
        )
        Row(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
        ) {
            com.example.ui.theme.ThemeCatalog.allThemes.forEach { t ->
                FilterChip(
                    selected = settings.themeId == t.id,
                    onClick = { onSelectTheme(t.id) },
                    label = { Text(t.displayName) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = tokens.accentSecondary.copy(alpha = 0.2f),
                        selectedLabelColor = tokens.accentSecondary,
                    ),
                    modifier = Modifier.testTag("diag_theme_${t.id}"),
                )
            }
        }
        Column {
            Text(
                text = "Taille du texte : ${(settings.textScaleFactor * 100).roundToInt()}%",
                style = MaterialTheme.typography.labelMedium,
                color = tokens.textSecondary,
            )
            Slider(
                value = settings.textScaleFactor,
                onValueChange = onTextScaleChange,
                valueRange = 0.9f..1.25f,
                steps = 6,
                colors = SliderDefaults.colors(
                    thumbColor = tokens.accentSecondary,
                    activeTrackColor = tokens.accentSecondary,
                ),
            )
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                Text("Mode Éco batterie & mémoire", style = MaterialTheme.typography.bodyMedium, color = tokens.textPrimary)
                Text("Diminue les effets visuels pour préserver l'autonomie", style = MaterialTheme.typography.labelSmall, color = tokens.textMuted)
            }
            Switch(
                checked = settings.lowPowerMode,
                onCheckedChange = onLowPowerChange,
                colors = SwitchDefaults.colors(checkedTrackColor = tokens.accentSecondary),
                modifier = Modifier.testTag("diag_low_power_switch"),
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            androidx.compose.material3.OutlinedButton(
                onClick = onOpenWiki,
                modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("diag_open_wiki_button"),
            ) {
                Text("Wiki & Aide IA")
            }
            androidx.compose.material3.OutlinedButton(
                onClick = onOpenAbout,
                modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("diag_open_about_button"),
            ) {
                Text("À propos & Logs")
            }
        }
    }
}

