package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.FiberManualRecord
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.audio.AudioEngineStats
import com.example.fx.MixerBus
import com.example.fx.MixerChannel
import com.example.ui.theme.PulseForgeTheme
import kotlin.math.roundToInt

/**
 * Lecteur flottant persistant et dépliable :
 * - Mode compact : VU-mètre 4 bus temps réel, Play/Pause, nom du pattern, BAR.STEP, BPM, TAP, Déplier.
 * - Mode déplié : Stop, Rec, Undo/Redo, progression 16 pas, nudge BPM (-5/-1/+1/+5),
 *   mutes bus rapides, fader Master, CPU/Voix actives et raccourci Assistant IA rapide.
 */
@Composable
fun FloatingMiniPlayer(
    visible: Boolean,
    expanded: Boolean,
    patternName: String,
    bpm: Int,
    masterGain: Float,
    isRecording: Boolean,
    canUndo: Boolean,
    canRedo: Boolean,
    mixerChannels: List<MixerChannel>,
    stats: AudioEngineStats,
    onToggleExpanded: () -> Unit,
    onTogglePlay: () -> Unit,
    onStop: () -> Unit,
    onToggleRec: () -> Unit,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    onTapTempo: () -> Unit,
    onNudgeBpm: (Int) -> Unit,
    onMasterGainChange: (Float) -> Unit,
    onToggleBusMute: (MixerBus) -> Unit,
    onOpenAiQuickSheet: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val tokens = PulseForgeTheme.tokens

    AnimatedVisibility(
        visible = visible,
        enter = slideInVertically(
            initialOffsetY = { it / 2 },
            animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        ) + fadeIn(),
        exit = slideOutVertically(targetOffsetY = { it / 2 }) + fadeOut(),
        modifier = modifier,
    ) {
        Surface(
            color = tokens.surfaceElevated.copy(alpha = 0.96f),
            shape = RoundedCornerShape(18.dp),
            tonalElevation = 10.dp,
            shadowElevation = 10.dp,
            modifier = Modifier
                .widthIn(max = 620.dp)
                .fillMaxWidth()
                .border(
                    width = 1.dp,
                    brush = Brush.horizontalGradient(
                        colors = listOf(
                            if (stats.isPlaying) tokens.accentPrimary.copy(alpha = 0.7f) else tokens.borderBright,
                            tokens.accentSecondary.copy(alpha = 0.45f),
                            tokens.borderBright,
                        ),
                    ),
                    shape = RoundedCornerShape(18.dp),
                )
                .animateContentSize(spring(dampingRatio = 0.85f, stiffness = Spring.StiffnessMedium))
                .testTag("floating_mini_player"),
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(5.dp),
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            ) {
                // Ligne compacte principale
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    // Play / Pause circulaire néon
                    IconButton(
                        onClick = onTogglePlay,
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(if (stats.isPlaying) tokens.accentPrimary else tokens.surfaceHighest)
                            .testTag("mini_player_play"),
                    ) {
                        Icon(
                            imageVector = if (stats.isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                            contentDescription = if (stats.isPlaying) "Pause" else "Lecture",
                            tint = if (stats.isPlaying) tokens.background else tokens.accentPrimary,
                            modifier = Modifier.size(22.dp),
                        )
                    }

                    // Mini VU-mètre 4 bus temps réel
                    MiniBusVuBars(
                        drumsPeak = stats.drumsPeak,
                        bassPeak = stats.bassPeak,
                        synthPeak = stats.synthPeak,
                        masterPeak = stats.masterPeak,
                        drumsColor = tokens.accentPrimary,
                        bassColor = tokens.accentWarning,
                        synthColor = tokens.accentSecondary,
                        masterColor = if (stats.isClipping) tokens.accentDanger else tokens.accentSuccess,
                        modifier = Modifier
                            .width(26.dp)
                            .height(26.dp),
                    )

                    Spacer(Modifier.width(2.dp))

                    // Titre du pattern + position temps réel
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(8.dp))
                            .clickable(onClick = onToggleExpanded)
                            .padding(horizontal = 4.dp, vertical = 2.dp),
                    ) {
                        Text(
                            text = patternName,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = tokens.textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        val bar = (stats.barCount + 1).coerceAtLeast(1)
                        val step = if (stats.currentStep >= 0) stats.currentStep + 1 else 1
                        val statusLabel = if (stats.isPlaying) {
                            "M$bar · P${step.toString().padStart(2, '0')} · $bpm BPM"
                        } else {
                            "En pause · $bpm BPM"
                        }
                        Text(
                            text = statusLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (stats.isPlaying) tokens.accentPrimary else tokens.textMuted,
                            maxLines = 1,
                        )
                    }

                    // Raccourci direct Assistant IA rapide
                    IconButton(
                        onClick = onOpenAiQuickSheet,
                        modifier = Modifier.testTag("mini_player_ai_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.AutoAwesome,
                            contentDescription = "Assistant IA rapide",
                            tint = tokens.accentSecondary,
                            modifier = Modifier.size(20.dp),
                        )
                    }

                    // TAP Tempo compact (zone tactile 48dp respectée)
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clip(RoundedCornerShape(8.dp))
                            .background(tokens.surfaceHighest)
                            .border(1.dp, tokens.border, RoundedCornerShape(8.dp))
                            .clickable(onClick = onTapTempo)
                            .padding(horizontal = 8.dp, vertical = 6.dp)
                            .testTag("mini_player_tap"),
                    ) {
                        Text(
                            text = "TAP",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = tokens.accentPrimary,
                        )
                    }

                    // Déplier / Replier
                    IconButton(
                        onClick = onToggleExpanded,
                        modifier = Modifier.testTag("mini_player_expand"),
                    ) {
                        Icon(
                            imageVector = if (expanded) Icons.Filled.ExpandMore else Icons.Filled.ExpandLess,
                            contentDescription = if (expanded) "Replier le lecteur" else "Déplier le lecteur",
                            tint = tokens.textSecondary,
                            modifier = Modifier.size(22.dp),
                        )
                    }
                }

                // Ruban de progression 16 pas en direct
                StepProgressStrip(
                    currentStep = stats.currentStep,
                    isPlaying = stats.isPlaying,
                    activeColor = tokens.accentPrimary,
                    downbeatColor = tokens.accentSecondary,
                    trackColor = tokens.surfaceHighest,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(5.dp),
                )

                // Panneau déplié : deck complet live
                if (expanded) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.padding(top = 2.dp, bottom = 4.dp),
                    ) {
                        // Transport avancé + Undo/Redo
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                                IconButton(
                                    onClick = onStop,
                                    modifier = Modifier.testTag("mini_player_stop"),
                                ) {
                                    Icon(Icons.Filled.Stop, contentDescription = "Stop", tint = tokens.textPrimary)
                                }
                                IconButton(
                                    onClick = onToggleRec,
                                    modifier = Modifier.testTag("mini_player_rec"),
                                ) {
                                    Icon(
                                        Icons.Filled.FiberManualRecord,
                                        contentDescription = "Enregistrer",
                                        tint = if (isRecording) tokens.accentDanger else tokens.textMuted,
                                    )
                                }
                                IconButton(
                                    onClick = onUndo,
                                    enabled = canUndo,
                                    modifier = Modifier.testTag("mini_player_undo"),
                                ) {
                                    Icon(
                                        Icons.AutoMirrored.Filled.Undo,
                                        contentDescription = "Annuler",
                                        tint = if (canUndo) tokens.textPrimary else tokens.textMuted,
                                    )
                                }
                                IconButton(
                                    onClick = onRedo,
                                    enabled = canRedo,
                                    modifier = Modifier.testTag("mini_player_redo"),
                                ) {
                                    Icon(
                                        Icons.AutoMirrored.Filled.Redo,
                                        contentDescription = "Rétablir",
                                        tint = if (canRedo) tokens.textPrimary else tokens.textMuted,
                                    )
                                }
                            }

                            // Nudge BPM rapide
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                listOf(-5, -1, 1, 5).forEach { delta ->
                                    val label = if (delta > 0) "+$delta" else "$delta"
                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier
                                            .minimumInteractiveComponentSize()
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(tokens.surfaceHighest)
                                            .border(1.dp, tokens.border, RoundedCornerShape(8.dp))
                                            .clickable { onNudgeBpm(delta) }
                                            .padding(horizontal = 8.dp, vertical = 6.dp)
                                            .testTag("mini_player_bpm_$label"),
                                    ) {
                                        Text(
                                            text = label,
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.SemiBold,
                                            color = tokens.textPrimary,
                                        )
                                    }
                                }
                            }
                        }

                        // Mutes rapides des 4 bus
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            MixerBus.entries.forEach { bus ->
                                val muted = mixerChannels.firstOrNull { it.bus == bus }?.muted ?: false
                                val accent = if (muted) tokens.accentDanger else tokens.accentSuccess
                                Surface(
                                    color = if (muted) tokens.accentDanger.copy(alpha = 0.16f) else tokens.surfaceHighest,
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .minimumInteractiveComponentSize()
                                        .border(1.dp, accent.copy(alpha = 0.5f), RoundedCornerShape(10.dp))
                                        .clip(RoundedCornerShape(10.dp))
                                        .clickable { onToggleBusMute(bus) }
                                        .testTag("mini_player_mute_${bus.id}"),
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.Center,
                                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 8.dp),
                                    ) {
                                        Icon(
                                            imageVector = if (muted) Icons.AutoMirrored.Filled.VolumeOff else Icons.AutoMirrored.Filled.VolumeUp,
                                            contentDescription = if (muted) "Réactiver ${bus.label}" else "Couper ${bus.label}",
                                            tint = accent,
                                            modifier = Modifier.size(14.dp),
                                        )
                                        Spacer(Modifier.width(3.dp))
                                        Text(
                                            text = bus.label.take(3),
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = if (muted) tokens.accentDanger else tokens.textPrimary,
                                            maxLines = 1,
                                        )
                                    }
                                }
                            }
                        }

                        // Fader Master + télémétrie compacte
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                text = "Master ${(masterGain * 100f).roundToInt()}%",
                                style = MaterialTheme.typography.labelSmall,
                                color = tokens.textSecondary,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Slider(
                                value = masterGain.coerceIn(0f, 1.2f),
                                onValueChange = onMasterGainChange,
                                valueRange = 0f..1.2f,
                                colors = SliderDefaults.colors(
                                    thumbColor = tokens.accentPrimary,
                                    activeTrackColor = tokens.accentPrimary,
                                    inactiveTrackColor = tokens.surfaceHighest,
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("mini_player_master_slider"),
                            )
                            Text(
                                text = "${stats.activeVoices}v · ${stats.cpuLoadPercent.roundToInt()}%",
                                style = MaterialTheme.typography.labelSmall,
                                color = tokens.textMuted,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MiniBusVuBars(
    drumsPeak: Float,
    bassPeak: Float,
    synthPeak: Float,
    masterPeak: Float,
    drumsColor: Color,
    bassColor: Color,
    synthColor: Color,
    masterColor: Color,
    modifier: Modifier = Modifier,
) {
    val bgTrack = PulseForgeTheme.tokens.surfaceHighest
    Canvas(modifier = modifier) {
        val peaks = listOf(drumsPeak, bassPeak, synthPeak, masterPeak)
        val colors = listOf(drumsColor, bassColor, synthColor, masterColor)
        val gap = 2.dp.toPx()
        val barWidth = ((size.width - gap * (peaks.size - 1)) / peaks.size).coerceAtLeast(2f)
        peaks.forEachIndexed { idx, raw ->
            val x = idx * (barWidth + gap)
            drawRoundRect(
                color = bgTrack,
                topLeft = Offset(x, 0f),
                size = Size(barWidth, size.height),
                cornerRadius = CornerRadius(2.dp.toPx()),
            )
            val clamped = raw.coerceIn(0.06f, 1f)
            val h = size.height * clamped
            drawRoundRect(
                color = colors[idx],
                topLeft = Offset(x, size.height - h),
                size = Size(barWidth, h),
                cornerRadius = CornerRadius(2.dp.toPx()),
            )
        }
    }
}

@Composable
private fun StepProgressStrip(
    currentStep: Int,
    isPlaying: Boolean,
    activeColor: Color,
    downbeatColor: Color,
    trackColor: Color,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier) {
        val steps = 16
        val gap = 2.dp.toPx()
        val w = ((size.width - gap * (steps - 1)) / steps).coerceAtLeast(2f)
        val cur = if (currentStep >= 0) currentStep % steps else -1
        for (i in 0 until steps) {
            val x = i * (w + gap)
            val isCurrent = isPlaying && i == cur
            val isBeat = i % 4 == 0
            val color = when {
                isCurrent -> activeColor
                isBeat -> downbeatColor.copy(alpha = 0.35f)
                else -> trackColor
            }
            drawRoundRect(
                color = color,
                topLeft = Offset(x, 0f),
                size = Size(w, size.height),
                cornerRadius = CornerRadius(2.dp.toPx()),
            )
        }
    }
}
