package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AudioFile
import androidx.compose.material.icons.filled.Cable
import androidx.compose.material.icons.filled.DataObject
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.FileUpload
import androidx.compose.material.icons.filled.FolderZip
import androidx.compose.material.icons.filled.Piano
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.material3.Switch
import com.example.export.ArrangerExportStem
import com.example.export.ExportScope
import com.example.export.ExportStem
import com.example.export.WavBitDepth
import com.example.midi.MidiControllerState
import com.example.midi.MidiTargetInstrument
import com.example.ui.theme.PulseForgeTheme

/**
 * Écran Phase 7 : Exports Audio WAV (Master/Stems 16/32-bit), Export/Import MIDI (.mid),
 * Sauvegarde JSON de projet (sans aucune clé API) et Contrôleur MIDI temps réel.
 */
@Composable
fun ExportMidiScreen(
    projectName: String,
    isExporting: Boolean,
    exportProgress: Float,
    lastExportSummary: String?,
    midiState: MidiControllerState,
    onExportWav: (Uri, WavBitDepth, ExportStem, ExportScope, Int) -> Unit,
    onExportMidi: (Uri) -> Unit,
    onImportMidi: (Uri) -> Unit,
    onExportJson: (Uri) -> Unit,
    onImportJson: (Uri) -> Unit,
    onRefreshMidi: () -> Unit,
    onConnectMidi: (Int) -> Unit,
    onDisconnectMidi: () -> Unit,
    onSelectMidiTarget: (MidiTargetInstrument) -> Unit,
    onExportPortableProfile: (Uri) -> Unit = {},
    onImportPortableProfile: (Uri) -> Unit = {},
    onExportStemsZip: (Uri, WavBitDepth, ExportScope, Int) -> Unit = { _, _, _, _ -> },
    onExportArrangerAudio: (Uri, String, ArrangerExportStem, WavBitDepth, Boolean) -> Unit = { _, _, _, _, _ -> },
    onExportArrangerStemsZip: (Uri, WavBitDepth, Boolean) -> Unit = { _, _, _ -> },
    onExportArrangerMidi: (Uri) -> Unit = {},
    onOpenMasterMixer: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val tokens = PulseForgeTheme.tokens
    var bitDepth by remember { mutableStateOf(WavBitDepth.PCM_16) }
    var stem by remember { mutableStateOf(ExportStem.MASTER) }
    var scope by remember { mutableStateOf(ExportScope.ACTIVE_PATTERN) }
    var repeats by remember { mutableIntStateOf(2) }

    val safeFileBase = remember(projectName) {
        projectName.lowercase().replace(Regex("[^a-z0-9]+"), "_").trim('_').ifBlank { "pulseforge" }
    }

    val createWavLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("audio/wav"),
    ) { uri ->
        if (uri != null) onExportWav(uri, bitDepth, stem, scope, repeats)
    }
    val createStemsZipLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/zip"),
    ) { uri ->
        if (uri != null) onExportStemsZip(uri, bitDepth, scope, repeats)
    }
    val createMidiLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("audio/midi"),
    ) { uri ->
        if (uri != null) onExportMidi(uri)
    }
    val openMidiLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) onImportMidi(uri)
    }
    val createJsonLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json"),
    ) { uri ->
        if (uri != null) onExportJson(uri)
    }
    val openJsonLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) onImportJson(uri)
    }
    val createProfileLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json"),
    ) { uri ->
        if (uri != null) onExportPortableProfile(uri)
    }
    val openProfileLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) onImportPortableProfile(uri)
    }

    var arrFormat by remember { mutableStateOf("wav") }
    var arrStem by remember { mutableStateOf(ArrangerExportStem.MASTER) }
    var arrExactDur by remember { mutableStateOf(true) }
    val arrWavLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("audio/wav")) { uri ->
        if (uri != null) onExportArrangerAudio(uri, "wav", arrStem, bitDepth, arrExactDur)
    }
    val arrFlacLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("audio/flac")) { uri ->
        if (uri != null) onExportArrangerAudio(uri, "flac", arrStem, bitDepth, arrExactDur)
    }
    val arrAacLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("audio/mp4")) { uri ->
        if (uri != null) onExportArrangerAudio(uri, "aac", arrStem, bitDepth, arrExactDur)
    }
    val arrStemsZipLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        if (uri != null) onExportArrangerStemsZip(uri, bitDepth, arrExactDur)
    }
    val arrMidiLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("audio/midi")) { uri ->
        if (uri != null) onExportArrangerMidi(uri)
    }

    Column(
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = modifier
            .fillMaxSize()
            .background(tokens.background)
            .verticalScroll(rememberScrollState())
            .padding(12.dp)
            .testTag("export_midi_screen"),
    ) {
        // Progression ou dernier export
        if (isExporting || !lastExportSummary.isNullOrBlank()) {
            Surface(
                color = tokens.surfaceElevated,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(
                        1.dp,
                        if (isExporting) tokens.accentPrimary else tokens.accentSuccess.copy(alpha = 0.6f),
                        RoundedCornerShape(12.dp),
                    ),
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (isExporting) {
                        Text(
                            "Rendu audio hors-ligne en cours… ${(exportProgress * 100).toInt()}%",
                            style = MaterialTheme.typography.labelLarge,
                            color = tokens.accentPrimary,
                        )
                        LinearProgressIndicator(
                            progress = { exportProgress.coerceIn(0f, 1f) },
                            color = tokens.accentPrimary,
                            trackColor = tokens.surfaceHighest,
                            modifier = Modifier.fillMaxWidth().height(4.dp),
                        )
                    } else {
                        Text(
                            lastExportSummary.orEmpty(),
                            style = MaterialTheme.typography.bodySmall,
                            color = tokens.accentSuccess,
                        )
                    }
                }
            }
        }

        // 0. Export Arrangeur Complet (LOT 5 : WAV exact / FLAC / AAC / 6 pistes / MIDI complet)
        Surface(
            color = tokens.surfaceElevated,
            shape = RoundedCornerShape(tokens.cardCornerRadius),
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, tokens.accentSuccess.copy(alpha = 0.65f), RoundedCornerShape(tokens.cardCornerRadius))
                .testTag("export_arranger_card"),
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Filled.AudioFile, contentDescription = null, tint = tokens.accentSuccess)
                    Column {
                        Text("Export Arrangeur Complet", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Text(
                            "Même moteur & automations que la lecture · WAV, FLAC sans perte, AAC (.m4a) et pistes séparées",
                            style = MaterialTheme.typography.bodySmall,
                            color = tokens.textMuted,
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                    listOf("wav" to "WAV", "flac" to "FLAC", "aac" to "AAC (.m4a)").forEach { (id, lbl) ->
                        FilterChip(
                            selected = arrFormat == id,
                            onClick = { arrFormat = id },
                            label = { Text(lbl) },
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                    ArrangerExportStem.entries.forEach { s ->
                        FilterChip(
                            selected = arrStem == s,
                            onClick = { arrStem = s },
                            label = { Text(s.label) },
                        )
                    }
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("Durée exacte de l'arrangement (sans queue)", style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                    Switch(checked = arrExactDur, onCheckedChange = { arrExactDur = it })
                }
                Button(
                    onClick = {
                        val suffix = arrStem.id
                        when (arrFormat) {
                            "flac" -> arrFlacLauncher.launch("${safeFileBase}_$suffix.flac")
                            "aac" -> arrAacLauncher.launch("${safeFileBase}_$suffix.m4a")
                            else -> arrWavLauncher.launch("${safeFileBase}_$suffix.wav")
                        }
                    },
                    enabled = !isExporting,
                    colors = ButtonDefaults.buttonColors(containerColor = tokens.accentSuccess, contentColor = tokens.background),
                    modifier = Modifier.fillMaxWidth().height(48.dp).testTag("export_arranger_audio_button"),
                ) {
                    Icon(Icons.Filled.FileDownload, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Exporter morceau (${arrFormat.uppercase()} · ${arrStem.label})")
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(
                        onClick = { arrStemsZipLauncher.launch("${safeFileBase}_pistes.zip") },
                        enabled = !isExporting,
                        modifier = Modifier.weight(1f).height(48.dp),
                    ) {
                        Text("ZIP 6 pistes", maxLines = 1, color = tokens.accentSuccess)
                    }
                    OutlinedButton(
                        onClick = { arrMidiLauncher.launch("${safeFileBase}_arrangement.mid") },
                        enabled = !isExporting,
                        modifier = Modifier.weight(1f).height(48.dp),
                    ) {
                        Text("MIDI complet", maxLines = 1, color = tokens.accentSecondary)
                    }
                }
                OutlinedButton(
                    onClick = onOpenMasterMixer,
                    modifier = Modifier.fillMaxWidth().height(48.dp).testTag("export_to_master_fx_button"),
                ) {
                    Icon(Icons.Filled.Tune, contentDescription = null, tint = tokens.accentPrimary, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Ouvrir Mixeur & Chaîne Master FX", color = tokens.accentPrimary)
                }
            }
        }

        // 1. Export Audio WAV (Master + Stems)
        Surface(
            color = tokens.surfaceElevated,
            shape = RoundedCornerShape(tokens.cardCornerRadius),
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, tokens.borderBright, RoundedCornerShape(tokens.cardCornerRadius)),
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Filled.AudioFile, contentDescription = null, tint = tokens.accentPrimary)
                    Column {
                        Text("Export Audio WAV", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Text("Rendu stéréo réel via les synthés et effets PulseForge", style = MaterialTheme.typography.bodySmall, color = tokens.textMuted)
                    }
                }

                Text("Source (Master ou Stem)", style = MaterialTheme.typography.labelMedium, color = tokens.textSecondary)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                    ExportStem.entries.forEach { s ->
                        FilterChip(
                            selected = stem == s,
                            onClick = { stem = s },
                            label = { Text(s.label) },
                        )
                    }
                }

                Text("Portée & boucles", style = MaterialTheme.typography.labelMedium, color = tokens.textSecondary)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                    ExportScope.entries.forEach { sc ->
                        FilterChip(
                            selected = scope == sc,
                            onClick = { scope = sc },
                            label = { Text(sc.label) },
                        )
                    }
                    if (scope == ExportScope.ACTIVE_PATTERN) {
                        listOf(1, 2, 4).forEach { r ->
                            FilterChip(
                                selected = repeats == r,
                                onClick = { repeats = r },
                                label = { Text("x$r") },
                            )
                        }
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    WavBitDepth.entries.forEach { bd ->
                        FilterChip(
                            selected = bitDepth == bd,
                            onClick = { bitDepth = bd },
                            label = { Text(bd.label) },
                        )
                    }
                }

                Button(
                    onClick = {
                        val suffix = if (stem == ExportStem.MASTER) "master" else stem.id
                        createWavLauncher.launch("${safeFileBase}_${suffix}.wav")
                    },
                    enabled = !isExporting,
                    colors = ButtonDefaults.buttonColors(containerColor = tokens.accentPrimary),
                    modifier = Modifier.fillMaxWidth().height(48.dp).testTag("export_wav_button"),
                ) {
                    Icon(Icons.Filled.FileDownload, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Exporter en WAV")
                }

                OutlinedButton(
                    onClick = {
                        createStemsZipLauncher.launch("${safeFileBase}_stems.zip")
                    },
                    enabled = !isExporting,
                    modifier = Modifier.fillMaxWidth().height(48.dp).testTag("export_stems_zip_button"),
                ) {
                    Icon(Icons.Filled.FolderZip, contentDescription = null, tint = tokens.accentSuccess, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Exporter tous les stems (ZIP : 4 WAV)", color = tokens.accentSuccess)
                }
            }
        }

        // 2. Export / Import MIDI (.mid)
        Surface(
            color = tokens.surfaceElevated,
            shape = RoundedCornerShape(tokens.cardCornerRadius),
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, tokens.border, RoundedCornerShape(tokens.cardCornerRadius)),
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Filled.Piano, contentDescription = null, tint = tokens.accentSecondary)
                    Column {
                        Text("Fichiers MIDI (.mid)", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Text("SMF Format 1 multi-pistes (Batterie c.10, Basse c.1, Synthé c.2)", style = MaterialTheme.typography.bodySmall, color = tokens.textMuted)
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    Button(
                        onClick = { createMidiLauncher.launch("${safeFileBase}.mid") },
                        enabled = !isExporting,
                        colors = ButtonDefaults.buttonColors(containerColor = tokens.accentSecondary),
                        modifier = Modifier.weight(1f).height(48.dp).testTag("export_midi_button"),
                    ) {
                        Icon(Icons.Filled.FileDownload, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Exporter .mid", maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    OutlinedButton(
                        onClick = { openMidiLauncher.launch(arrayOf("audio/midi", "audio/x-midi", "*/*")) },
                        enabled = !isExporting,
                        modifier = Modifier.weight(1f).height(48.dp).testTag("import_midi_button"),
                    ) {
                        Icon(Icons.Filled.FileUpload, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Importer .mid", maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }

        // 3. Export / Import Projet JSON (sans aucune clé API)
        Surface(
            color = tokens.surfaceElevated,
            shape = RoundedCornerShape(tokens.cardCornerRadius),
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, tokens.border, RoundedCornerShape(tokens.cardCornerRadius)),
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Filled.DataObject, contentDescription = null, tint = tokens.accentWarning)
                    Column {
                        Text("Projet PulseForge (.json)", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Text("Sauvegarde complète patterns, FX, synthés et scènes Live (zéro clé API)", style = MaterialTheme.typography.bodySmall, color = tokens.textMuted)
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    Button(
                        onClick = { createJsonLauncher.launch("${safeFileBase}.pulseforge.json") },
                        enabled = !isExporting,
                        colors = ButtonDefaults.buttonColors(containerColor = tokens.accentWarning, contentColor = tokens.background),
                        modifier = Modifier.weight(1f).height(48.dp).testTag("export_json_button"),
                    ) {
                        Icon(Icons.Filled.FileDownload, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Exporter JSON", maxLines = 1)
                    }
                    OutlinedButton(
                        onClick = { openJsonLauncher.launch(arrayOf("application/json", "text/plain", "*/*")) },
                        enabled = !isExporting,
                        modifier = Modifier.weight(1f).height(48.dp).testTag("import_json_button"),
                    ) {
                        Icon(Icons.Filled.FileUpload, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Importer JSON", maxLines = 1)
                    }
                }
            }
        }

        // 3b. Profil portable MFTH Studio (thème, audio, profils IA sans clé API)
        Surface(
            color = tokens.surfaceElevated,
            shape = RoundedCornerShape(tokens.cardCornerRadius),
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, tokens.accentPrimary.copy(alpha = 0.45f), RoundedCornerShape(tokens.cardCornerRadius)),
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Filled.DataObject, contentDescription = null, tint = tokens.accentPrimary)
                    Column {
                        Text("Profil Portable MFTH Studio", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Text(
                            "Sauvegarde thème, taille texte, réglages audio, prompt système & profils IA (.pulseforge-profile.json · zéro clé secrète)",
                            style = MaterialTheme.typography.bodySmall,
                            color = tokens.textMuted,
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    Button(
                        onClick = { createProfileLauncher.launch("mfth_studio.pulseforge-profile.json") },
                        enabled = !isExporting,
                        colors = ButtonDefaults.buttonColors(containerColor = tokens.accentPrimary, contentColor = tokens.background),
                        modifier = Modifier.weight(1f).height(48.dp).testTag("export_profile_button"),
                    ) {
                        Icon(Icons.Filled.FileDownload, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Exporter profil", maxLines = 1)
                    }
                    OutlinedButton(
                        onClick = { openProfileLauncher.launch(arrayOf("application/json", "text/plain", "*/*")) },
                        enabled = !isExporting,
                        modifier = Modifier.weight(1f).height(48.dp).testTag("import_profile_button"),
                    ) {
                        Icon(Icons.Filled.FileUpload, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Importer profil", maxLines = 1)
                    }
                }
            }
        }

        // 4. Contrôleur MIDI matériel / virtuel temps réel
        Surface(
            color = tokens.surfaceElevated,
            shape = RoundedCornerShape(tokens.cardCornerRadius),
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, tokens.border, RoundedCornerShape(tokens.cardCornerRadius)),
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.weight(1f)) {
                        Icon(Icons.Filled.Cable, contentDescription = null, tint = tokens.accentSuccess)
                        Column {
                            Text("Contrôleur MIDI temps réel", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                            Text(midiState.statusMessage, style = MaterialTheme.typography.bodySmall, color = tokens.textSecondary)
                        }
                    }
                    IconButton(onClick = onRefreshMidi, enabled = midiState.midiSupported) {
                        Icon(Icons.Filled.Refresh, contentDescription = "Actualiser les périphériques MIDI", tint = tokens.accentPrimary)
                    }
                }

                Text("Instrument cible", style = MaterialTheme.typography.labelMedium, color = tokens.textSecondary)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    MidiTargetInstrument.entries.forEach { t ->
                        FilterChip(
                            selected = midiState.target == t,
                            onClick = { onSelectMidiTarget(t) },
                            label = { Text(t.label) },
                        )
                    }
                }

                if (midiState.devices.isEmpty()) {
                    Text(
                        "Branchez un clavier ou contrôleur pad USB-MIDI (ou lancez un port MIDI virtuel) puis appuyez sur Actualiser.",
                        style = MaterialTheme.typography.bodySmall,
                        color = tokens.textMuted,
                    )
                } else {
                    midiState.devices.forEach { dev ->
                        val isConnected = midiState.connectedDeviceId == dev.id
                        Surface(
                            color = tokens.surface,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .border(1.dp, if (isConnected) tokens.accentSuccess else tokens.border, RoundedCornerShape(10.dp)),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                                modifier = Modifier.padding(10.dp),
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(dev.name, style = MaterialTheme.typography.labelLarge, color = tokens.textPrimary)
                                    if (dev.manufacturer.isNotBlank()) {
                                        Text(dev.manufacturer, style = MaterialTheme.typography.labelSmall, color = tokens.textMuted)
                                    }
                                }
                                if (isConnected) {
                                    OutlinedButton(onClick = onDisconnectMidi, modifier = Modifier.height(48.dp)) {
                                        Text("Couper", color = tokens.accentDanger)
                                    }
                                } else {
                                    Button(onClick = { onConnectMidi(dev.id) }, modifier = Modifier.height(48.dp)) {
                                        Text("Connecter")
                                    }
                                }
                            }
                        }
                    }
                }

                Surface(
                    color = tokens.surface,
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.fillMaxWidth().border(1.dp, tokens.border, RoundedCornerShape(8.dp)),
                ) {
                    Text(
                        text = "${midiState.lastEventLabel} (${midiState.eventsReceived})",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (midiState.eventsReceived > 0) tokens.accentSuccess else tokens.textMuted,
                        modifier = Modifier.padding(10.dp),
                    )
                }
            }
        }

        Spacer(Modifier.height(14.dp))
    }
}
