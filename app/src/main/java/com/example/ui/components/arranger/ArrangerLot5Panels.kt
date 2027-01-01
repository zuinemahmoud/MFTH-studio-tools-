package com.example.ui.components.arranger

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Equalizer
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.FolderZip
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Piano
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.arranger.ArrangementState
import com.example.arranger.ArrangerSection
import com.example.arranger.ArrangerTrack
import com.example.arranger.ArrangerVersionSnapshot
import com.example.arranger.ArrangerVersions
import com.example.export.ArrangerExportStem
import com.example.export.WavBitDepth
import com.example.ui.theme.PulseForgeTheme
import kotlin.math.roundToInt

/**
 * Barre compacte de comparaison des versions du morceau (Version A, Version B…).
 * Permet de comparer deux arrangements/mixes en un clic avec historique Undo complet.
 */
@Composable
fun ArrangerVersionsBar(
    arrangement: ArrangementState,
    showMixerPanel: Boolean,
    onCreateVersion: (customLabel: String?, cloneCurrent: Boolean) -> Unit,
    onSwitchVersion: (versionId: String) -> Unit,
    onRenameVersion: (versionId: String, newLabel: String) -> Unit,
    onDeleteVersion: (versionId: String) -> Unit,
    onToggleMixerPanel: () -> Unit,
    onOpenExportDialog: () -> Unit,
    onOpenMasterMixer: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val tokens = PulseForgeTheme.tokens
    val normalizedArr = remember(arrangement) { ArrangerVersions.ensureInitialized(arrangement) }
    val versions = normalizedArr.versionSnapshots
    val activeId = normalizedArr.activeVersionId
    var editingVersion by remember { mutableStateOf<ArrangerVersionSnapshot?>(null) }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 8.dp, vertical = 2.dp),
    ) {
        Text(
            text = stringResource(R.string.arranger_versions_label),
            style = MaterialTheme.typography.labelSmall,
            color = tokens.textMuted,
            fontWeight = FontWeight.SemiBold,
        )

        versions.forEach { ver ->
            val selected = ver.id == activeId
            Surface(
                color = if (selected) tokens.accentPrimary.copy(alpha = 0.22f) else tokens.surfaceElevated,
                shape = RoundedCornerShape(8.dp),
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .clip(RoundedCornerShape(8.dp))
                    .border(
                        width = if (selected) 1.5.dp else 1.dp,
                        color = if (selected) tokens.accentPrimary else tokens.border,
                        shape = RoundedCornerShape(8.dp),
                    )
                    .clickable {
                        if (selected) editingVersion = ver else onSwitchVersion(ver.id)
                    }
                    .testTag("arranger_version_chip_${ver.id}"),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                ) {
                    Text(
                        text = ver.label,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                        color = if (selected) tokens.accentPrimary else tokens.textPrimary,
                        maxLines = 1,
                    )
                    if (selected) {
                        Icon(
                            imageVector = Icons.Filled.Edit,
                            contentDescription = stringResource(R.string.arranger_version_rename),
                            tint = tokens.accentPrimary,
                            modifier = Modifier.size(12.dp),
                        )
                    }
                }
            }
        }

        FilterChip(
            selected = false,
            onClick = { onCreateVersion(null, true) },
            label = { Text(stringResource(R.string.arranger_version_add), fontSize = 11.sp) },
            leadingIcon = { Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(14.dp)) },
            modifier = Modifier
                .minimumInteractiveComponentSize()
                .testTag("arranger_version_add_button"),
        )

        FilterChip(
            selected = showMixerPanel,
            onClick = onToggleMixerPanel,
            label = { Text(stringResource(R.string.arranger_mixer_chip), fontSize = 11.sp, fontWeight = FontWeight.SemiBold) },
            leadingIcon = { Icon(Icons.Filled.Equalizer, contentDescription = null, modifier = Modifier.size(14.dp)) },
            colors = FilterChipDefaults.filterChipColors(
                selectedContainerColor = tokens.accentSecondary.copy(alpha = 0.22f),
                selectedLabelColor = tokens.accentSecondary,
            ),
            modifier = Modifier
                .minimumInteractiveComponentSize()
                .testTag("arranger_btn_mixer_panel"),
        )

        FilterChip(
            selected = false,
            onClick = onOpenExportDialog,
            label = { Text(stringResource(R.string.arranger_export_chip), fontSize = 11.sp, fontWeight = FontWeight.SemiBold) },
            leadingIcon = { Icon(Icons.Filled.FileDownload, contentDescription = null, modifier = Modifier.size(14.dp)) },
            colors = FilterChipDefaults.filterChipColors(
                containerColor = tokens.accentSuccess.copy(alpha = 0.14f),
                labelColor = tokens.accentSuccess,
                iconColor = tokens.accentSuccess,
            ),
            modifier = Modifier
                .minimumInteractiveComponentSize()
                .testTag("arranger_btn_export"),
        )

        FilterChip(
            selected = false,
            onClick = onOpenMasterMixer,
            label = { Text(stringResource(R.string.arranger_master_fx_btn), fontSize = 11.sp) },
            leadingIcon = { Icon(Icons.Filled.Tune, contentDescription = null, modifier = Modifier.size(14.dp)) },
            modifier = Modifier
                .minimumInteractiveComponentSize()
                .testTag("arranger_btn_master_fx"),
        )
    }

    editingVersion?.let { ver ->
        var draft by remember(ver.id) { mutableStateOf(ver.label) }
        AlertDialog(
            onDismissRequest = { editingVersion = null },
            title = { Text(stringResource(R.string.arranger_version_rename)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = draft,
                        onValueChange = { draft = it },
                        singleLine = true,
                        label = { Text("Nom de version") },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    if (versions.size > 1) {
                        OutlinedButton(
                            onClick = {
                                onDeleteVersion(ver.id)
                                editingVersion = null
                            },
                            modifier = Modifier.fillMaxWidth().height(48.dp),
                        ) {
                            Icon(Icons.Filled.Delete, contentDescription = null, tint = tokens.accentDanger, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Supprimer cette version", color = tokens.accentDanger)
                        }
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    onRenameVersion(ver.id, draft)
                    editingVersion = null
                }) {
                    Text("Enregistrer")
                }
            },
            dismissButton = {
                TextButton(onClick = { editingVersion = null }) {
                    Text("Fermer")
                }
            },
        )
    }
}

/**
 * Panneau Mixeur de l'Arrangeur (LOT 5) :
 * - Par piste : Volume, Panoramique, Mute (M), Solo (S), Filtre Coupe-Haut et Envois Effets (Aux A/B).
 * - Par section : Couper n'importe quelle piste uniquement dans la section active/sélectionnée.
 * - Lien direct vers le Mixeur & Chaîne Master FX.
 */
@Composable
fun ArrangerMixerAndSectionMutePanel(
    arrangement: ArrangementState,
    currentSongBar: Int,
    onUpdateTrackMix: (trackId: String, label: String, (ArrangerTrack) -> ArrangerTrack) -> Unit,
    onToggleTrackSolo: (trackId: String) -> Unit,
    onToggleSectionTrackMute: (sectionId: String, trackId: String) -> Unit,
    onResetMixer: () -> Unit,
    onOpenMasterMixer: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val tokens = PulseForgeTheme.tokens
    val sortedSections = remember(arrangement.sections) { arrangement.sections.sortedBy { it.startBar } }
    val currentSec = remember(sortedSections, currentSongBar) {
        sortedSections.firstOrNull { currentSongBar >= it.startBar && currentSongBar < it.endBar }
            ?: sortedSections.firstOrNull()
    }
    var selectedSectionId by remember(currentSec?.id) { mutableStateOf(currentSec?.id) }
    val activeSection: ArrangerSection? = sortedSections.firstOrNull { it.id == selectedSectionId } ?: currentSec

    Surface(
        color = tokens.surfaceElevated,
        shape = RoundedCornerShape(14.dp),
        modifier = modifier
            .fillMaxWidth()
            .border(1.dp, tokens.borderBright, RoundedCornerShape(14.dp))
            .testTag("arranger_mixer_panel"),
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.padding(12.dp),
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
                    Icon(Icons.Filled.Equalizer, contentDescription = null, tint = tokens.accentSecondary)
                    Text(
                        text = stringResource(R.string.arranger_mixer_title),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                IconButton(onClick = onResetMixer) {
                    Icon(
                        Icons.Filled.RestartAlt,
                        contentDescription = stringResource(R.string.arranger_mixer_reset),
                        tint = tokens.textSecondary,
                    )
                }
                IconButton(onClick = onClose) {
                    Icon(Icons.Filled.Close, contentDescription = "Fermer", tint = tokens.textMuted)
                }
            }

            // Tranches par piste en défilement horizontal
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
            ) {
                arrangement.tracks.forEach { track ->
                    val trkColor = when (track.type) {
                        com.example.arranger.ArrangerTrackType.DRUMS -> tokens.accentPrimary
                        com.example.arranger.ArrangerTrackType.BASS -> tokens.accentWarning
                        com.example.arranger.ArrangerTrackType.SYNTH -> tokens.accentSecondary
                        com.example.arranger.ArrangerTrackType.VOCAL_AUDIO -> tokens.accentSuccess
                        com.example.arranger.ArrangerTrackType.FX -> tokens.accentDanger
                    }
                    Surface(
                        color = tokens.surface,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .width(166.dp)
                            .border(1.dp, trkColor.copy(alpha = 0.55f), RoundedCornerShape(12.dp))
                            .testTag("arranger_mix_strip_${track.id}"),
                    ) {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                            modifier = Modifier.padding(10.dp),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text(
                                    text = track.name,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = trkColor,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Surface(
                                        color = if (track.muted) tokens.accentDanger.copy(alpha = 0.25f) else tokens.surfaceElevated,
                                        shape = RoundedCornerShape(6.dp),
                                        modifier = Modifier
                                            .minimumInteractiveComponentSize()
                                            .clip(RoundedCornerShape(6.dp))
                                            .clickable {
                                                onUpdateTrackMix(track.id, "Mute ${track.name}") {
                                                    it.copy(muted = !it.muted)
                                                }
                                            }
                                            .testTag("arranger_mix_mute_${track.id}"),
                                    ) {
                                        Text(
                                            text = "M",
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = if (track.muted) tokens.accentDanger else tokens.textSecondary,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                        )
                                    }
                                    Surface(
                                        color = if (track.solo) tokens.accentWarning.copy(alpha = 0.28f) else tokens.surfaceElevated,
                                        shape = RoundedCornerShape(6.dp),
                                        modifier = Modifier
                                            .minimumInteractiveComponentSize()
                                            .clip(RoundedCornerShape(6.dp))
                                            .clickable { onToggleTrackSolo(track.id) }
                                            .testTag("arranger_mix_solo_${track.id}"),
                                    ) {
                                        Text(
                                            text = "S",
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = if (track.solo) tokens.accentWarning else tokens.textSecondary,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                        )
                                    }
                                }
                            }

                            Text(
                                text = "Vol ${(track.volume * 100f).roundToInt()}%",
                                style = MaterialTheme.typography.labelSmall,
                                color = tokens.textSecondary,
                            )
                            Slider(
                                value = track.volume.coerceIn(0f, 1.5f),
                                onValueChange = { v ->
                                    onUpdateTrackMix(track.id, "Vol ${track.name}") { it.copy(volume = v) }
                                },
                                valueRange = 0f..1.5f,
                                colors = SliderDefaults.colors(thumbColor = trkColor, activeTrackColor = trkColor),
                                modifier = Modifier.height(28.dp),
                            )

                            val panPct = (track.pan * 100f).roundToInt()
                            val panText = when {
                                panPct < -2 -> "G ${-panPct}"
                                panPct > 2 -> "D $panPct"
                                else -> "Centre"
                            }
                            Text(text = "Pan $panText", style = MaterialTheme.typography.labelSmall, color = tokens.textSecondary)
                            Slider(
                                value = track.pan.coerceIn(-1f, 1f),
                                onValueChange = { p ->
                                    onUpdateTrackMix(track.id, "Pan ${track.name}") { it.copy(pan = p) }
                                },
                                valueRange = -1f..1f,
                                colors = SliderDefaults.colors(thumbColor = tokens.textPrimary, activeTrackColor = trkColor),
                                modifier = Modifier.height(28.dp),
                            )

                            Text(
                                text = "Filtre ${(track.filterCutoff * 100f).roundToInt()}%",
                                style = MaterialTheme.typography.labelSmall,
                                color = tokens.textSecondary,
                            )
                            Slider(
                                value = track.filterCutoff.coerceIn(0.05f, 1f),
                                onValueChange = { fc ->
                                    onUpdateTrackMix(track.id, "Filtre ${track.name}") { it.copy(filterCutoff = fc) }
                                },
                                valueRange = 0.05f..1f,
                                colors = SliderDefaults.colors(thumbColor = tokens.accentPrimary, activeTrackColor = tokens.accentPrimary),
                                modifier = Modifier.height(28.dp),
                            )

                            Text(
                                text = "FX A ${(track.sendA * 100f).roundToInt()}% · B ${(track.sendB * 100f).roundToInt()}%",
                                style = MaterialTheme.typography.labelSmall,
                                color = tokens.textMuted,
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.fillMaxWidth()) {
                                Slider(
                                    value = track.sendA.coerceIn(0f, 1f),
                                    onValueChange = { sa ->
                                        onUpdateTrackMix(track.id, "Écho ${track.name}") { it.copy(sendA = sa) }
                                    },
                                    valueRange = 0f..1f,
                                    modifier = Modifier.weight(1f).height(26.dp),
                                )
                                Slider(
                                    value = track.sendB.coerceIn(0f, 1f),
                                    onValueChange = { sb ->
                                        onUpdateTrackMix(track.id, "Réverb ${track.name}") { it.copy(sendB = sb) }
                                    },
                                    valueRange = 0f..1f,
                                    modifier = Modifier.weight(1f).height(26.dp),
                                )
                            }
                        }
                    }
                }
            }

            // Mutes de pistes par section
            if (activeSection != null) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                    ) {
                        sortedSections.forEach { sec ->
                            FilterChip(
                                selected = sec.id == activeSection.id,
                                onClick = { selectedSectionId = sec.id },
                                label = { Text("${sec.name} (${sec.startBar + 1}-${sec.endBar})", fontSize = 11.sp) },
                                modifier = Modifier.minimumInteractiveComponentSize(),
                            )
                        }
                    }
                    Text(
                        text = stringResource(R.string.arranger_section_mutes_label, activeSection.name),
                        style = MaterialTheme.typography.labelMedium,
                        color = tokens.textSecondary,
                    )
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                    ) {
                        arrangement.tracks.forEach { trk ->
                            val isMutedInSec = trk.id in activeSection.mutedTrackIds
                            FilterChip(
                                selected = isMutedInSec,
                                onClick = { onToggleSectionTrackMute(activeSection.id, trk.id) },
                                label = {
                                    Text(
                                        text = if (isMutedInSec) "${trk.name} (Coupée)" else trk.name,
                                        fontSize = 11.sp,
                                    )
                                },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = tokens.accentDanger.copy(alpha = 0.24f),
                                    selectedLabelColor = tokens.accentDanger,
                                ),
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("arranger_sec_mute_${activeSection.id}_${trk.id}"),
                            )
                        }
                    }
                }
            }

            OutlinedButton(
                onClick = onOpenMasterMixer,
                modifier = Modifier.fillMaxWidth().height(48.dp).testTag("arranger_mixer_to_master_btn"),
            ) {
                Icon(Icons.Filled.Tune, contentDescription = null, tint = tokens.accentPrimary, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(stringResource(R.string.arranger_master_fx_btn), color = tokens.accentPrimary)
            }
        }
    }
}

/**
 * Dialogue d'export unifié de l'Arrangeur (LOT 5) :
 * - WAV 16/32-bit, FLAC sans perte, AAC (.m4a)
 * - Mix Master ou Piste séparée (Batterie, Basse, Synthé, Audio/Voix, FX)
 * - Archive ZIP complète de toutes les pistes séparées
 * - Export MIDI complet de l'arrangement avec marqueurs de sections
 * - Envoi direct vers le Mixeur & Chaîne Master FX
 */
@Composable
fun ArrangerExportDialog(
    projectName: String,
    isExporting: Boolean,
    exportProgress: Float,
    lastExportSummary: String?,
    onExportAudio: (uri: Uri, formatId: String, stem: ArrangerExportStem, bitDepth: WavBitDepth, exactDuration: Boolean) -> Unit,
    onExportStemsZip: (uri: Uri, bitDepth: WavBitDepth, exactDuration: Boolean) -> Unit,
    onExportMidi: (uri: Uri) -> Unit,
    onOpenMasterMixer: () -> Unit,
    onDismiss: () -> Unit,
) {
    val tokens = PulseForgeTheme.tokens
    var selectedFormat by remember { mutableStateOf("wav") }
    var selectedBitDepth by remember { mutableStateOf(WavBitDepth.PCM_16) }
    var selectedStem by remember { mutableStateOf(ArrangerExportStem.MASTER) }
    var exactDuration by remember { mutableStateOf(true) }

    val safeBase = remember(projectName) {
        projectName.lowercase().replace(Regex("[^a-z0-9]+"), "_").trim('_').ifBlank { "pulseforge" }
    }

    val wavLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("audio/wav")) { uri ->
        if (uri != null) onExportAudio(uri, "wav", selectedStem, selectedBitDepth, exactDuration)
    }
    val flacLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("audio/flac")) { uri ->
        if (uri != null) onExportAudio(uri, "flac", selectedStem, selectedBitDepth, exactDuration)
    }
    val aacLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("audio/mp4")) { uri ->
        if (uri != null) onExportAudio(uri, "aac", selectedStem, selectedBitDepth, exactDuration)
    }
    val stemsZipLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        if (uri != null) onExportStemsZip(uri, selectedBitDepth, exactDuration)
    }
    val midiLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("audio/midi")) { uri ->
        if (uri != null) onExportMidi(uri)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Column {
                Text(stringResource(R.string.arranger_export_title), fontWeight = FontWeight.Bold)
                Text(
                    stringResource(R.string.arranger_export_subtitle),
                    style = MaterialTheme.typography.bodySmall,
                    color = tokens.textMuted,
                )
            }
        },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.verticalScroll(rememberScrollState()),
            ) {
                if (isExporting) {
                    Text(
                        "Export en cours… ${(exportProgress * 100f).roundToInt()}%",
                        style = MaterialTheme.typography.labelMedium,
                        color = tokens.accentPrimary,
                    )
                    LinearProgressIndicator(
                        progress = { exportProgress.coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth().height(4.dp),
                    )
                } else if (!lastExportSummary.isNullOrBlank()) {
                    Text(
                        lastExportSummary,
                        style = MaterialTheme.typography.bodySmall,
                        color = tokens.accentSuccess,
                    )
                }

                Text("Format audio", style = MaterialTheme.typography.labelMedium, color = tokens.textSecondary)
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                ) {
                    listOf("wav" to "WAV", "flac" to "FLAC (sans perte)", "aac" to "AAC (.m4a)").forEach { (id, lbl) ->
                        FilterChip(
                            selected = selectedFormat == id,
                            onClick = { selectedFormat = id },
                            label = { Text(lbl, fontSize = 11.sp) },
                            modifier = Modifier.minimumInteractiveComponentSize().testTag("arranger_fmt_$id"),
                        )
                    }
                }

                if (selectedFormat == "wav") {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        WavBitDepth.entries.forEach { bd ->
                            FilterChip(
                                selected = selectedBitDepth == bd,
                                onClick = { selectedBitDepth = bd },
                                label = { Text(bd.label, fontSize = 11.sp) },
                                modifier = Modifier.minimumInteractiveComponentSize(),
                            )
                        }
                    }
                }

                Text("Source / Piste à exporter", style = MaterialTheme.typography.labelMedium, color = tokens.textSecondary)
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                ) {
                    ArrangerExportStem.entries.forEach { s ->
                        FilterChip(
                            selected = selectedStem == s,
                            onClick = { selectedStem = s },
                            label = { Text(s.label, fontSize = 11.sp) },
                            modifier = Modifier.minimumInteractiveComponentSize().testTag("arranger_stem_${s.id}"),
                        )
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        stringResource(R.string.arranger_export_exact_dur),
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.weight(1f),
                    )
                    Switch(
                        checked = exactDuration,
                        onCheckedChange = { exactDuration = it },
                    )
                }

                Button(
                    onClick = {
                        val suffix = selectedStem.id
                        when (selectedFormat) {
                            "flac" -> flacLauncher.launch("${safeBase}_${suffix}.flac")
                            "aac" -> aacLauncher.launch("${safeBase}_${suffix}.m4a")
                            else -> wavLauncher.launch("${safeBase}_${suffix}.wav")
                        }
                    },
                    enabled = !isExporting,
                    colors = ButtonDefaults.buttonColors(containerColor = tokens.accentPrimary),
                    modifier = Modifier.fillMaxWidth().height(48.dp).testTag("arranger_export_audio_btn"),
                ) {
                    Icon(Icons.Filled.GraphicEq, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Exporter (${selectedFormat.uppercase()} · ${selectedStem.label})")
                }

                OutlinedButton(
                    onClick = { stemsZipLauncher.launch("${safeBase}_pistes.zip") },
                    enabled = !isExporting,
                    modifier = Modifier.fillMaxWidth().height(48.dp).testTag("arranger_export_stems_btn"),
                ) {
                    Icon(Icons.Filled.FolderZip, contentDescription = null, tint = tokens.accentSuccess, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.arranger_export_stems_all), color = tokens.accentSuccess)
                }

                OutlinedButton(
                    onClick = { midiLauncher.launch("${safeBase}_arrangement.mid") },
                    enabled = !isExporting,
                    modifier = Modifier.fillMaxWidth().height(48.dp).testTag("arranger_export_midi_btn"),
                ) {
                    Icon(Icons.Filled.Piano, contentDescription = null, tint = tokens.accentSecondary, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.arranger_export_midi_full), color = tokens.accentSecondary)
                }

                TextButton(
                    onClick = {
                        onDismiss()
                        onOpenMasterMixer()
                    },
                    modifier = Modifier.fillMaxWidth().height(48.dp).testTag("arranger_export_to_master"),
                ) {
                    Icon(Icons.Filled.Tune, contentDescription = null, tint = tokens.accentWarning, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.arranger_master_fx_btn), color = tokens.accentWarning)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Fermer")
            }
        },
    )
}
