package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.HelpOutline
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.Casino
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.FiberManualRecord
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.Grain
import androidx.compose.material.icons.filled.Healing
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.StopCircle
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.audio.AudioEngineStats
import com.example.sequencer.MAX_BPM
import com.example.sequencer.MIN_BPM
import com.example.ui.theme.PulseForgeTheme

/**
 * Barre de transport persistante toujours visible en haut du studio.
 */
@Composable
fun TransportBar(
    projectName: String,
    bpm: Int,
    swingPercent: Int,
    songMode: Boolean,
    isRecording: Boolean,
    metronomeEnabled: Boolean,
    countInEnabled: Boolean,
    canUndo: Boolean,
    canRedo: Boolean,
    stats: AudioEngineStats,
    onTogglePlay: () -> Unit,
    onStop: () -> Unit,
    onToggleRec: () -> Unit,
    onBpmChange: (Int) -> Unit,
    onTapTempo: () -> Unit,
    onSwingChange: (Int) -> Unit,
    onToggleMetronome: () -> Unit,
    onToggleCountIn: () -> Unit,
    onToggleSongMode: () -> Unit,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    onClearClip: () -> Unit,
    onOpenGuide: () -> Unit,
    floatingPlayerVisible: Boolean = true,
    onOpenAiQuickSheet: () -> Unit = {},
    onToggleFloatingPlayer: () -> Unit = {},
    onVariation: () -> Unit = {},
    onHumanize: () -> Unit = {},
    onRandomStyle: () -> Unit = {},
    onDuplicatePattern: () -> Unit = {},
    onCaptureScene: () -> Unit = {},
    onUnmuteAll: () -> Unit = {},
    onPanic: () -> Unit = {},
    onOpenExport: () -> Unit = {},
    onOpenDiagnostic: () -> Unit = {},
    onStabilizeAudio: () -> Unit = {},
    onOpenWiki: () -> Unit = {},
    onOpenAbout: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val tokens = PulseForgeTheme.tokens
    var showBpmDialog by remember { mutableStateOf(false) }
    var showSwingDialog by remember { mutableStateOf(false) }
    var showStudioMenu by remember { mutableStateOf(false) }

    Surface(
        color = tokens.surface,
        tonalElevation = 4.dp,
        modifier = modifier
            .fillMaxWidth()
            .border(width = 1.dp, color = tokens.border),
    ) {
        Column(modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)) {
            // Ligne principale : marque / transport / vumètre / aide
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                // Play / Pause
                IconButton(
                    onClick = onTogglePlay,
                    modifier = Modifier
                        .testTag("transport_play_button")
                        .clip(RoundedCornerShape(10.dp))
                        .background(
                            if (stats.isPlaying) tokens.accentPrimary else tokens.surfaceElevated,
                        )
                        .border(
                            1.dp,
                            if (stats.isPlaying) tokens.accentPrimary else tokens.borderBright,
                            RoundedCornerShape(10.dp),
                        ),
                ) {
                    Icon(
                        imageVector = if (stats.isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                        contentDescription = stringResource(
                            if (stats.isPlaying) R.string.transport_pause else R.string.transport_play,
                        ),
                        tint = if (stats.isPlaying) tokens.background else tokens.accentPrimary,
                        modifier = Modifier.size(26.dp),
                    )
                }

                // Stop
                IconButton(
                    onClick = onStop,
                    modifier = Modifier
                        .testTag("transport_stop_button")
                        .clip(RoundedCornerShape(10.dp))
                        .background(tokens.surfaceElevated),
                ) {
                    Icon(
                        imageVector = Icons.Filled.Stop,
                        contentDescription = stringResource(R.string.transport_stop),
                        tint = tokens.textPrimary,
                        modifier = Modifier.size(22.dp),
                    )
                }

                // Rec
                IconButton(
                    onClick = onToggleRec,
                    modifier = Modifier
                        .testTag("transport_rec_button")
                        .clip(RoundedCornerShape(10.dp))
                        .background(
                            if (isRecording) tokens.accentDanger.copy(alpha = 0.25f) else tokens.surfaceElevated,
                        )
                        .border(
                            1.dp,
                            if (isRecording) tokens.accentDanger else tokens.border,
                            RoundedCornerShape(10.dp),
                        ),
                ) {
                    Icon(
                        imageVector = Icons.Filled.FiberManualRecord,
                        contentDescription = stringResource(R.string.transport_record),
                        tint = if (isRecording) tokens.accentDanger else tokens.textSecondary,
                        modifier = Modifier.size(20.dp),
                    )
                }

                Spacer(modifier = Modifier.width(2.dp))

                // Nom projet + indicateur décompte / pas
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (stats.isCountingIn) {
                            stringResource(R.string.transport_count_in_status, stats.countInBeatRemaining)
                        } else {
                            projectName
                        },
                        style = MaterialTheme.typography.titleSmall,
                        color = if (stats.isCountingIn) tokens.accentWarning else tokens.textPrimary,
                        maxLines = 1,
                    )
                    // Vumètre crête master + CLIP cliquable
                    val peakCd = stringResource(R.string.cd_peak_meter)
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier
                            .clickable(onClick = onClearClip)
                            .semantics { contentDescription = peakCd },
                    ) {
                        Canvas(
                            modifier = Modifier
                                .weight(1f)
                                .height(6.dp),
                        ) {
                            drawRoundRect(
                                color = tokens.surfaceHighest,
                                cornerRadius = CornerRadius(3.dp.toPx()),
                            )
                            val frac = stats.masterPeak.coerceIn(0f, 1f)
                            if (frac > 0.01f) {
                                drawRoundRect(
                                    brush = Brush.horizontalGradient(
                                        colors = listOf(
                                            tokens.accentSuccess,
                                            tokens.accentWarning,
                                            tokens.accentDanger,
                                        ),
                                    ),
                                    size = Size(size.width * frac, size.height),
                                    cornerRadius = CornerRadius(3.dp.toPx()),
                                )
                            }
                        }
                        if (stats.isClipping) {
                            Text(
                                text = stringResource(R.string.transport_clip),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = tokens.accentDanger,
                            )
                        }
                    }
                }

                // Undo / Redo
                IconButton(
                    onClick = onUndo,
                    enabled = canUndo,
                    modifier = Modifier.testTag("transport_undo_button"),
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.Undo,
                        contentDescription = stringResource(R.string.transport_undo),
                        tint = if (canUndo) tokens.textPrimary else tokens.textMuted,
                        modifier = Modifier.size(20.dp),
                    )
                }
                IconButton(
                    onClick = onRedo,
                    enabled = canRedo,
                    modifier = Modifier.testTag("transport_redo_button"),
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.Redo,
                        contentDescription = stringResource(R.string.transport_redo),
                        tint = if (canRedo) tokens.textPrimary else tokens.textMuted,
                        modifier = Modifier.size(20.dp),
                    )
                }

                // Raccourci Assistant IA rapide
                IconButton(
                    onClick = onOpenAiQuickSheet,
                    modifier = Modifier.testTag("transport_ai_button"),
                ) {
                    Icon(
                        imageVector = Icons.Filled.AutoAwesome,
                        contentDescription = "Assistant IA rapide",
                        tint = tokens.accentSecondary,
                        modifier = Modifier.size(20.dp),
                    )
                }

                // Menu rapide studio (Qualité de vie & Live)
                Box {
                    IconButton(
                        onClick = { showStudioMenu = true },
                        modifier = Modifier.testTag("transport_menu_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.MoreVert,
                            contentDescription = "Menu studio",
                            tint = tokens.textPrimary,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                    DropdownMenu(
                        expanded = showStudioMenu,
                        onDismissRequest = { showStudioMenu = false },
                        containerColor = tokens.surfaceElevated,
                    ) {
                        DropdownMenuItem(
                            text = { Text("Assistant IA rapide") },
                            leadingIcon = { Icon(Icons.Filled.AutoAwesome, contentDescription = null, tint = tokens.accentSecondary) },
                            onClick = { showStudioMenu = false; onOpenAiQuickSheet() },
                        )
                        DropdownMenuItem(
                            text = { Text("Variation musicale") },
                            leadingIcon = { Icon(Icons.Filled.Shuffle, contentDescription = null, tint = tokens.accentPrimary) },
                            onClick = { showStudioMenu = false; onVariation() },
                        )
                        DropdownMenuItem(
                            text = { Text("Humaniser le groove") },
                            leadingIcon = { Icon(Icons.Filled.Grain, contentDescription = null, tint = tokens.accentWarning) },
                            onClick = { showStudioMenu = false; onHumanize() },
                        )
                        DropdownMenuItem(
                            text = { Text("Style surprise") },
                            leadingIcon = { Icon(Icons.Filled.Casino, contentDescription = null, tint = tokens.accentSecondary) },
                            onClick = { showStudioMenu = false; onRandomStyle() },
                        )
                        HorizontalDivider(color = tokens.border)
                        DropdownMenuItem(
                            text = { Text("Dupliquer le pattern") },
                            leadingIcon = { Icon(Icons.Filled.ContentCopy, contentDescription = null, tint = tokens.textSecondary) },
                            onClick = { showStudioMenu = false; onDuplicatePattern() },
                        )
                        DropdownMenuItem(
                            text = { Text("Capturer scène Live") },
                            leadingIcon = { Icon(Icons.Filled.BookmarkAdd, contentDescription = null, tint = tokens.accentSuccess) },
                            onClick = { showStudioMenu = false; onCaptureScene() },
                        )
                        DropdownMenuItem(
                            text = { Text("Tout démuter") },
                            leadingIcon = { Icon(Icons.AutoMirrored.Filled.VolumeUp, contentDescription = null, tint = tokens.accentSuccess) },
                            onClick = { showStudioMenu = false; onUnmuteAll() },
                        )
                        DropdownMenuItem(
                            text = { Text("PANIC (couper audio)", color = tokens.accentDanger) },
                            leadingIcon = { Icon(Icons.Filled.StopCircle, contentDescription = null, tint = tokens.accentDanger) },
                            onClick = { showStudioMenu = false; onPanic() },
                        )
                        HorizontalDivider(color = tokens.border)
                        DropdownMenuItem(
                            text = { Text(if (floatingPlayerVisible) "Masquer lecteur flottant" else "Afficher lecteur flottant") },
                            leadingIcon = {
                                Icon(
                                    if (floatingPlayerVisible) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                                    contentDescription = null,
                                    tint = tokens.accentPrimary,
                                )
                            },
                            onClick = { showStudioMenu = false; onToggleFloatingPlayer() },
                        )
                        DropdownMenuItem(
                            text = { Text("Export & MIDI") },
                            leadingIcon = { Icon(Icons.Filled.FileDownload, contentDescription = null, tint = tokens.textSecondary) },
                            onClick = { showStudioMenu = false; onOpenExport() },
                        )
                        DropdownMenuItem(
                            text = { Text("Diagnostic audio") },
                            leadingIcon = { Icon(Icons.Filled.Speed, contentDescription = null, tint = tokens.textSecondary) },
                            onClick = { showStudioMenu = false; onOpenDiagnostic() },
                        )
                        DropdownMenuItem(
                            text = { Text("Stabiliser la santé audio") },
                            leadingIcon = { Icon(Icons.Filled.Healing, contentDescription = null, tint = tokens.accentWarning) },
                            onClick = { showStudioMenu = false; onStabilizeAudio() },
                        )
                        DropdownMenuItem(
                            text = { Text("Guide rapide") },
                            leadingIcon = { Icon(Icons.AutoMirrored.Filled.HelpOutline, contentDescription = null, tint = tokens.accentPrimary) },
                            onClick = { showStudioMenu = false; onOpenGuide() },
                        )
                        DropdownMenuItem(
                            text = { Text("Wiki interactif & Aide IA") },
                            leadingIcon = { Icon(Icons.Filled.AutoAwesome, contentDescription = null, tint = tokens.accentSecondary) },
                            onClick = { showStudioMenu = false; onOpenWiki() },
                        )
                        DropdownMenuItem(
                            text = { Text("À propos MFTH Studio & Logs") },
                            leadingIcon = { Icon(Icons.Filled.Speed, contentDescription = null, tint = tokens.textSecondary) },
                            onClick = { showStudioMenu = false; onOpenAbout() },
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(2.dp))

            // Ligne secondaire : chips transport défilables + moniteur CPU/BUF épinglé à droite
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier
                        .weight(1f)
                        .horizontalScroll(rememberScrollState()),
                ) {
                    // Contrôle BPM compact mais 48dp accessible
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(tokens.surfaceElevated)
                            .border(1.dp, tokens.border, RoundedCornerShape(8.dp)),
                    ) {
                        IconButton(
                            onClick = { onBpmChange((bpm - 1).coerceAtLeast(MIN_BPM)) },
                            modifier = Modifier.testTag("bpm_minus_button"),
                        ) {
                            Icon(
                                Icons.Filled.Remove,
                                contentDescription = "BPM -1",
                                tint = tokens.textSecondary,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .clickable { showBpmDialog = true }
                                .padding(horizontal = 4.dp)
                                .testTag("bpm_value_button"),
                        ) {
                            Text(
                                text = "$bpm ${stringResource(R.string.transport_bpm_unit)}",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = tokens.accentPrimary,
                            )
                        }
                        IconButton(
                            onClick = { onBpmChange((bpm + 1).coerceAtMost(MAX_BPM)) },
                            modifier = Modifier.testTag("bpm_plus_button"),
                        ) {
                            Icon(
                                Icons.Filled.Add,
                                contentDescription = "BPM +1",
                                tint = tokens.textSecondary,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }

                    TransportChip(
                        label = stringResource(R.string.transport_tap),
                        active = false,
                        accent = tokens.accentPrimary,
                        onClick = onTapTempo,
                        testTag = "tap_tempo_button",
                    )
                    TransportChip(
                        label = stringResource(R.string.transport_swing_label, swingPercent),
                        active = swingPercent > 50,
                        accent = tokens.accentWarning,
                        onClick = { showSwingDialog = true },
                        testTag = "swing_button",
                    )
                    TransportChip(
                        label = stringResource(R.string.transport_metronome),
                        active = metronomeEnabled,
                        accent = tokens.accentSuccess,
                        onClick = onToggleMetronome,
                        testTag = "metronome_button",
                        leadingDot = true,
                    )
                    TransportChip(
                        label = stringResource(R.string.transport_count_in),
                        active = countInEnabled,
                        accent = tokens.accentSecondary,
                        onClick = onToggleCountIn,
                        testTag = "count_in_button",
                    )
                    TransportChip(
                        label = stringResource(
                            if (songMode) R.string.transport_song_mode else R.string.transport_pattern_mode,
                        ),
                        active = songMode,
                        accent = tokens.accentPrimary,
                        onClick = onToggleSongMode,
                        testTag = "song_mode_button",
                    )
                }

                // Moniteur temps réel CPU & tampon audio toujours visible
                HeaderPerfMonitor(
                    stats = stats,
                    onOpenDiagnostic = onOpenDiagnostic,
                    onStabilizeAudio = onStabilizeAudio,
                )
            }
        }
    }

    if (showBpmDialog) {
        var tempBpm by remember { mutableFloatStateOf(bpm.toFloat()) }
        AlertDialog(
            onDismissRequest = { showBpmDialog = false },
            containerColor = tokens.surfaceElevated,
            title = { Text(stringResource(R.string.transport_bpm_dialog_title)) },
            text = {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = "${tempBpm.toInt()} BPM",
                        style = MaterialTheme.typography.displaySmall,
                        color = tokens.accentPrimary,
                    )
                    Slider(
                        value = tempBpm,
                        onValueChange = { tempBpm = it },
                        valueRange = MIN_BPM.toFloat()..MAX_BPM.toFloat(),
                        colors = SliderDefaults.colors(
                            thumbColor = tokens.accentPrimary,
                            activeTrackColor = tokens.accentPrimary,
                        ),
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onBpmChange(tempBpm.toInt())
                        showBpmDialog = false
                    },
                ) { Text(stringResource(R.string.action_apply)) }
            },
            dismissButton = {
                TextButton(onClick = { showBpmDialog = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        )
    }

    if (showSwingDialog) {
        var tempSwing by remember { mutableFloatStateOf(swingPercent.toFloat()) }
        AlertDialog(
            onDismissRequest = { showSwingDialog = false },
            containerColor = tokens.surfaceElevated,
            title = { Text(stringResource(R.string.transport_swing_dialog_title)) },
            text = {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = "${tempSwing.toInt()}%",
                        style = MaterialTheme.typography.displaySmall,
                        color = tokens.accentWarning,
                    )
                    Slider(
                        value = tempSwing,
                        onValueChange = { tempSwing = it },
                        valueRange = 50f..75f,
                        colors = SliderDefaults.colors(
                            thumbColor = tokens.accentWarning,
                            activeTrackColor = tokens.accentWarning,
                        ),
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onSwingChange(tempSwing.toInt())
                        showSwingDialog = false
                    },
                ) { Text(stringResource(R.string.action_apply)) }
            },
            dismissButton = {
                TextButton(onClick = { showSwingDialog = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        )
    }
}

@Composable
private fun TransportChip(
    label: String,
    active: Boolean,
    accent: androidx.compose.ui.graphics.Color,
    onClick: () -> Unit,
    testTag: String,
    leadingDot: Boolean = false,
) {
    val tokens = PulseForgeTheme.tokens
    Surface(
        color = if (active) accent.copy(alpha = 0.22f) else tokens.surfaceElevated,
        shape = RoundedCornerShape(8.dp),
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .border(
                width = 1.dp,
                color = if (active) accent else tokens.border,
                shape = RoundedCornerShape(8.dp),
            )
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .testTag(testTag),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
        ) {
            if (leadingDot) {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(if (active) accent else tokens.textMuted),
                )
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = if (active) accent else tokens.textSecondary,
                maxLines = 1,
            )
        }
    }
}
