package com.example.ui.screens

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentCut
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.FiberManualRecord
import androidx.compose.material.icons.filled.FileOpen
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.library.CreditItem
import com.example.library.SampleCategory
import com.example.library.SampleDownloader
import com.example.library.SampleItem
import com.example.library.SampleLicense
import com.example.sequencer.PadParams
import com.example.ui.components.WaveformSlicerSheet
import com.example.ui.theme.PulseForgeTheme
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LibraryScreen(
    samples: List<SampleItem>,
    credits: List<CreditItem>,
    pads: List<PadParams>,
    isMicRecording: Boolean,
    micPeak: Float,
    micDurationSec: Float,
    isBusy: Boolean,
    onImportUris: (List<Uri>) -> Unit,
    onStartMic: () -> Unit,
    onStopMic: (name: String, autoTrim: Boolean, normalize: Boolean) -> Unit,
    onDownloadHttps: (url: String, title: String, author: String, license: SampleLicense, category: SampleCategory) -> Unit,
    onPreviewSample: (SampleItem) -> Unit,
    onToggleFavorite: (String) -> Unit,
    onAssignToPad: (SampleItem, Int) -> Unit,
    onProcessAndSave: (SampleItem, startFrac: Float, endFrac: Float, autoTrim: Boolean, normalize: Boolean) -> Unit,
    onSliceToPads: (SampleItem, startPadIndex: Int, sliceCount: Int) -> Unit,
    onDeleteSample: (SampleItem) -> Unit,
    onShowMessage: (String) -> Unit,
    waveformPreviews: Map<String, List<Float>> = emptyMap(),
    onRequestWaveform: (SampleItem) -> Unit = {},
    onUpdateMetadata: (SampleItem, String, SampleCategory, List<String>) -> Unit = { _, _, _, _ -> },
    onPreviewTrimmed: (SampleItem, Float, Float, Boolean) -> Unit = { _, _, _, _ -> },
    selectedPadIndex: Int = 0,
    onAutoPopulatePads: () -> Unit = {},
    onDetectTransients: suspend (SampleItem, Float) -> List<Float> = { _, _ -> listOf(0f, 0.25f, 0.5f, 0.75f) },
    onPreviewSlice: (SampleItem, Float, Float, Boolean) -> Unit = { _, _, _, _ -> },
    onSliceWithMarkers: (SampleItem, List<Float>, Int, Boolean, Boolean) -> Unit = { _, _, _, _, _ -> },
    modifier: Modifier = Modifier,
) {
    val tokens = PulseForgeTheme.tokens
    val context = LocalContext.current

    var query by remember { mutableStateOf("") }
    var selectedCategory by remember { mutableStateOf(SampleCategory.ALL) }
    var favoritesOnly by remember { mutableStateOf(false) }

    var showDownloadDialog by remember { mutableStateOf(false) }
    var showCreditsDialog by remember { mutableStateOf(false) }
    var showMicDialog by remember { mutableStateOf(false) }
    var assignTargetSample by remember { mutableStateOf<SampleItem?>(null) }
    var editTargetSample by remember { mutableStateOf<SampleItem?>(null) }
    var sliceTargetSample by remember { mutableStateOf<SampleItem?>(null) }
    var deleteTargetSample by remember { mutableStateOf<SampleItem?>(null) }

    // Sélecteur de fichiers audio sans permission de stockage large (Play Policy)
    val importLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments(),
    ) { uris ->
        if (uris.isNotEmpty()) onImportUris(uris)
    }

    // Permission micro à l'exécution
    val micPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) {
            showMicDialog = true
            onStartMic()
        } else {
            onShowMessage("Micro refusé (optionnel) : import audio et 125 samples intégrés restent disponibles.")
        }
    }

    val categoryCounts = remember(samples) {
        val map = mutableMapOf<SampleCategory, Int>()
        map[SampleCategory.ALL] = samples.size
        samples.forEach { s -> map[s.category] = (map[s.category] ?: 0) + 1 }
        map
    }

    val filtered = remember(samples, query, selectedCategory, favoritesOnly) {
        val q = query.trim().lowercase(Locale.ROOT)
        samples.filter { item ->
            val catOk = selectedCategory == SampleCategory.ALL || item.category == selectedCategory
            val favOk = !favoritesOnly || item.isFavorite
            val textOk = q.isEmpty() ||
                item.name.lowercase(Locale.ROOT).contains(q) ||
                item.tags.lowercase(Locale.ROOT).contains(q) ||
                item.author.lowercase(Locale.ROOT).contains(q) ||
                item.category.label.lowercase(Locale.ROOT).contains(q)
            catOk && favOk && textOk
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        // Barre d'actions principale
        Row(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
        ) {
            Button(
                onClick = { importLauncher.launch(arrayOf("audio/*")) },
                enabled = !isBusy,
                colors = ButtonDefaults.buttonColors(containerColor = tokens.accentPrimary),
                modifier = Modifier.testTag("library_import_button"),
            ) {
                Icon(Icons.Filled.FileOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Importer")
            }

            OutlinedButton(
                onClick = {
                    val granted = ContextCompat.checkSelfPermission(
                        context,
                        Manifest.permission.RECORD_AUDIO,
                    ) == PackageManager.PERMISSION_GRANTED
                    if (granted) {
                        showMicDialog = true
                        onStartMic()
                    } else {
                        micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                    }
                },
                enabled = !isBusy,
                modifier = Modifier.testTag("library_mic_button"),
            ) {
                Icon(
                    Icons.Filled.Mic,
                    contentDescription = null,
                    tint = tokens.accentDanger,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(6.dp))
                Text("Micro")
            }

            OutlinedButton(
                onClick = { showDownloadDialog = true },
                enabled = !isBusy,
                modifier = Modifier.testTag("library_download_button"),
            ) {
                Icon(Icons.Filled.CloudDownload, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("URL HTTPS")
            }

            OutlinedButton(
                onClick = { showCreditsDialog = true },
                modifier = Modifier.testTag("library_credits_button"),
            ) {
                Icon(Icons.Filled.Description, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Crédits (${credits.size})")
            }

            if (samples.isNotEmpty()) {
                Button(
                    onClick = onAutoPopulatePads,
                    enabled = !isBusy,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = tokens.accentSecondary.copy(alpha = 0.22f),
                        contentColor = tokens.accentSecondary,
                    ),
                    modifier = Modifier.testTag("library_autokit_button"),
                ) {
                    Icon(Icons.Filled.LibraryMusic, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Auto-Kit 16 Pads")
                }
            }
        }

        if (isBusy) {
            LinearProgressIndicator(
                color = tokens.accentPrimary,
                trackColor = tokens.surfaceElevated,
                modifier = Modifier.fillMaxWidth().height(3.dp),
            )
        }

        // Recherche
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            placeholder = { Text("Rechercher un sample, tag, auteur…") },
            leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
            trailingIcon = {
                if (query.isNotEmpty()) {
                    IconButton(onClick = { query = "" }) {
                        Icon(Icons.Filled.Close, contentDescription = "Effacer recherche")
                    }
                }
            },
            singleLine = true,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("library_search_input"),
        )

        // Filtres favoris + catégories
        Row(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
        ) {
            FilterChip(
                selected = favoritesOnly,
                onClick = { favoritesOnly = !favoritesOnly },
                label = { Text("Favoris") },
                leadingIcon = {
                    Icon(
                        if (favoritesOnly) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                },
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = tokens.accentSecondary.copy(alpha = 0.22f),
                    selectedLabelColor = tokens.accentSecondary,
                ),
            )
            SampleCategory.entries.forEach { cat ->
                val count = categoryCounts[cat] ?: 0
                FilterChip(
                    selected = selectedCategory == cat,
                    onClick = { selectedCategory = cat },
                    label = { Text(if (count > 0 || cat == SampleCategory.ALL) "${cat.label} ($count)" else cat.label) },
                )
            }
        }

        // Liste des samples ou état vide explicite (aucun faux sample)
        if (filtered.isEmpty()) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.fillMaxSize().padding(16.dp),
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.widthIn(max = 420.dp),
                ) {
                    Icon(
                        Icons.Filled.LibraryMusic,
                        contentDescription = null,
                        tint = tokens.textMuted,
                        modifier = Modifier.size(48.dp),
                    )
                    Text(
                        text = if (samples.isEmpty()) "Bibliothèque personnelle vide" else "Aucun résultat pour ce filtre",
                        style = MaterialTheme.typography.titleMedium,
                        color = tokens.textPrimary,
                    )
                    Text(
                        text = if (samples.isEmpty()) {
                            "Importez vos fichiers WAV, FLAC, OGG, MP3 ou M4A, enregistrez au micro ou téléchargez une URL HTTPS libre de droits."
                        } else {
                            "Essayez un autre mot-clé ou réinitialisez le filtre catégorie."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = tokens.textMuted,
                    )
                }
            }
        } else {
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                items(filtered, key = { it.id }) { item ->
                    SampleCard(
                        item = item,
                        selectedPadIndex = selectedPadIndex,
                        waveformPreview = waveformPreviews[item.id],
                        onRequestWaveform = { onRequestWaveform(item) },
                        onPreview = { onPreviewSample(item) },
                        onFavorite = { onToggleFavorite(item.id) },
                        onAssign = { assignTargetSample = item },
                        onQuickAssignActivePad = { onAssignToPad(item, selectedPadIndex) },
                        onSlice = {
                            onRequestWaveform(item)
                            sliceTargetSample = item
                        },
                        onEdit = { editTargetSample = item },
                        onDelete = { deleteTargetSample = item },
                    )
                }
                item { Spacer(Modifier.height(16.dp)) }
            }
        }
    }

    // Dialogue Enregistrement Micro
    if (showMicDialog) {
        MicRecordDialog(
            isRecording = isMicRecording,
            peak = micPeak,
            durationSec = micDurationSec,
            onSave = { name, autoTrim, normalize ->
                onStopMic(name, autoTrim, normalize)
                showMicDialog = false
            },
            onCancel = {
                if (isMicRecording) onStopMic("", false, false)
                showMicDialog = false
            },
        )
    }

    // Dialogue Téléchargement HTTPS
    if (showDownloadDialog) {
        DownloadHttpsDialog(
            onDownload = { url, title, author, license, cat ->
                onDownloadHttps(url, title, author, license, cat)
                showDownloadDialog = false
            },
            onDismiss = { showDownloadDialog = false },
        )
    }

    // Dialogue Crédits & Licences
    if (showCreditsDialog) {
        CreditsDialog(
            credits = credits,
            onCopy = {
                val text = SampleDownloader.formatCreditsText(credits)
                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                cm.setPrimaryClip(ClipData.newPlainText("PulseForge Crédits", text))
                onShowMessage("Crédits copiés dans le presse-papiers.")
            },
            onDismiss = { showCreditsDialog = false },
        )
    }

    // Dialogue Assignation vers Pad A/B
    assignTargetSample?.let { target ->
        AssignPadDialog(
            sampleName = target.name,
            pads = pads,
            onSelectPad = { padIdx ->
                onAssignToPad(target, padIdx)
                assignTargetSample = null
            },
            onDismiss = { assignTargetSample = null },
        )
    }

    // Dialogue Édition & Découpe (Slice)
    editTargetSample?.let { target ->
        EditSampleDialog(
            item = target,
            onApplyEdit = { s, e, trimSil, norm ->
                onProcessAndSave(target, s, e, trimSil, norm)
                editTargetSample = null
            },
            onSlice = { startPad, count ->
                onSliceToPads(target, startPad, count)
                editTargetSample = null
            },
            onPreviewTrimmed = { s, e, norm ->
                onPreviewTrimmed(target, s, e, norm)
            },
            onUpdateMetadata = { newName, newCategory, newTags ->
                onUpdateMetadata(target, newName, newCategory, newTags)
                editTargetSample = null
            },
            onDismiss = { editTargetSample = null },
        )
    }

    // Slicer Waveform interactif (Égal, Transitoires, Manuel + pré-écoute par tranche)
    sliceTargetSample?.let { target ->
        WaveformSlicerSheet(
            item = target,
            waveformPreview = waveformPreviews[target.id].orEmpty(),
            onDetectTransients = { sens -> onDetectTransients(target, sens) },
            onPreviewSlice = { s, e -> onPreviewSlice(target, s, e, true) },
            onApplySlice = { markers, startPad, snapZero, fillSteps ->
                onSliceWithMarkers(target, markers, startPad, snapZero, fillSteps)
                sliceTargetSample = null
            },
            onDismiss = { sliceTargetSample = null },
        )
    }

    // Confirmation suppression
    deleteTargetSample?.let { target ->
        AlertDialog(
            onDismissRequest = { deleteTargetSample = null },
            containerColor = tokens.surfaceElevated,
            title = { Text("Supprimer « ${target.name} » ?") },
            text = { Text("Le fichier audio local et son crédit associé seront supprimés définitivement.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        onDeleteSample(target)
                        deleteTargetSample = null
                    },
                ) {
                    Text("Supprimer", color = tokens.accentDanger)
                }
            },
            dismissButton = {
                TextButton(onClick = { deleteTargetSample = null }) {
                    Text("Annuler")
                }
            },
        )
    }
}

@Composable
private fun SampleCard(
    item: SampleItem,
    selectedPadIndex: Int,
    waveformPreview: List<Float>?,
    onRequestWaveform: () -> Unit,
    onPreview: () -> Unit,
    onFavorite: () -> Unit,
    onAssign: () -> Unit,
    onQuickAssignActivePad: () -> Unit,
    onSlice: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    val tokens = PulseForgeTheme.tokens
    LaunchedEffect(item.id) {
        onRequestWaveform()
    }

    val durText = if (item.durationMs >= 1000L) {
        String.format(Locale.US, "%.2fs", item.durationMs / 1000.0)
    } else {
        "${item.durationMs}ms"
    }

    Surface(
        color = tokens.surfaceElevated,
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, tokens.border, RoundedCornerShape(12.dp))
            .testTag("sample_card_${item.id.take(8)}"),
    ) {
        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(onClick = onPreview),
            ) {
                IconButton(onClick = onPreview) {
                    Icon(
                        Icons.Filled.PlayArrow,
                        contentDescription = "Écouter ${item.name}",
                        tint = tokens.accentPrimary,
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = item.name,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = tokens.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "${item.category.label} · $durText · ${item.sampleRate / 1000f} kHz · ${String.format(Locale.US, "%.1f dB", item.peakDb)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = tokens.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "${item.source.label} · ${item.license.label}" +
                            if (item.author.isNotBlank()) " · ${item.author}" else "",
                        style = MaterialTheme.typography.labelSmall,
                        color = tokens.textMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                IconButton(onClick = onFavorite) {
                    Icon(
                        if (item.isFavorite) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                        contentDescription = "Favori",
                        tint = if (item.isFavorite) tokens.accentSecondary else tokens.textMuted,
                    )
                }
            }

            if (waveformPreview != null && waveformPreview.isNotEmpty()) {
                Canvas(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(28.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(tokens.surface),
                ) {
                    val w = size.width
                    val h = size.height
                    val barWidth = (w / waveformPreview.size).coerceAtLeast(2f)
                    waveformPreview.forEachIndexed { i, amp ->
                        val barHeight = (amp * h).coerceIn(2f, h)
                        val x = i * (w / waveformPreview.size)
                        val y = (h - barHeight) / 2f
                        drawRoundRect(
                            color = tokens.accentPrimary.copy(alpha = 0.75f),
                            topLeft = Offset(x, y),
                            size = Size(barWidth * 0.75f, barHeight),
                            cornerRadius = CornerRadius(2f, 2f),
                        )
                    }
                }
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Button(
                    onClick = onQuickAssignActivePad,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = tokens.accentPrimary.copy(alpha = 0.22f),
                        contentColor = tokens.accentPrimary,
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("sample_quick_pad_${item.id.take(8)}"),
                ) {
                    Text("→ P${selectedPadIndex + 1}", maxLines = 1)
                }
                OutlinedButton(
                    onClick = onAssign,
                    modifier = Modifier
                        .weight(1.1f)
                        .testTag("sample_add_rack_${item.id.take(8)}"),
                ) {
                    Text("Choisir Pad", maxLines = 1)
                }
                OutlinedButton(
                    onClick = onSlice,
                    modifier = Modifier.weight(0.95f).testTag("sample_slice_${item.id.take(8)}"),
                ) {
                    Icon(Icons.Filled.ContentCut, contentDescription = "Slicer", modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(3.dp))
                    Text("Slice", maxLines = 1)
                }
                OutlinedButton(
                    onClick = onEdit,
                    modifier = Modifier.weight(0.95f),
                ) {
                    Icon(Icons.Filled.Tune, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(3.dp))
                    Text("Éditer", maxLines = 1)
                }
                IconButton(onClick = onDelete) {
                    Icon(Icons.Filled.Delete, contentDescription = "Supprimer", tint = tokens.accentDanger)
                }
            }
        }
    }
}

@Composable
private fun MicRecordDialog(
    isRecording: Boolean,
    peak: Float,
    durationSec: Float,
    onSave: (name: String, autoTrim: Boolean, normalize: Boolean) -> Unit,
    onCancel: () -> Unit,
) {
    val tokens = PulseForgeTheme.tokens
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    var name by remember { mutableStateOf("Prise micro") }
    var autoTrim by remember { mutableStateOf(true) }
    var normalize by remember { mutableStateOf(true) }

    val hideAndCancel: () -> Unit = {
        focusManager.clearFocus(force = true)
        keyboardController?.hide()
        onCancel()
    }
    DisposableEffect(Unit) { onDispose { keyboardController?.hide() } }

    AlertDialog(
        onDismissRequest = hideAndCancel,
        containerColor = tokens.surfaceElevated,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(
                    Icons.Filled.FiberManualRecord,
                    contentDescription = null,
                    tint = if (isRecording) tokens.accentDanger else tokens.textMuted,
                )
                Text("Enregistrement micro")
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = String.format(Locale.US, "Durée : %.1f s / 30.0 s", durationSec),
                    style = MaterialTheme.typography.titleMedium,
                    color = tokens.accentPrimary,
                )
                LinearProgressIndicator(
                    progress = { peak.coerceIn(0f, 1f) },
                    color = if (peak > 0.9f) tokens.accentDanger else tokens.accentSuccess,
                    trackColor = tokens.surface,
                    modifier = Modifier.fillMaxWidth().height(10.dp).clip(RoundedCornerShape(5.dp)),
                )
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Nom du sample") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("Couper le silence auto", style = MaterialTheme.typography.bodySmall)
                    Switch(checked = autoTrim, onCheckedChange = { autoTrim = it })
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("Normaliser le niveau", style = MaterialTheme.typography.bodySmall)
                    Switch(checked = normalize, onCheckedChange = { normalize = it })
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    focusManager.clearFocus(force = true)
                    keyboardController?.hide()
                    onSave(name.ifBlank { "Prise micro" }, autoTrim, normalize)
                },
                colors = ButtonDefaults.buttonColors(containerColor = tokens.accentDanger),
            ) {
                Icon(Icons.Filled.Stop, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(4.dp))
                Text("Stop & Sauver")
            }
        },
        dismissButton = {
            TextButton(onClick = hideAndCancel) { Text("Annuler") }
        },
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DownloadHttpsDialog(
    onDownload: (url: String, title: String, author: String, license: SampleLicense, category: SampleCategory) -> Unit,
    onDismiss: () -> Unit,
) {
    val tokens = PulseForgeTheme.tokens
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    var url by remember { mutableStateOf("") }
    var title by remember { mutableStateOf("") }
    var author by remember { mutableStateOf("") }
    var license by remember { mutableStateOf(SampleLicense.CC0) }
    var category by remember { mutableStateOf(SampleCategory.OTHER) }

    val hideAndDismiss: () -> Unit = {
        focusManager.clearFocus(force = true)
        keyboardController?.hide()
        onDismiss()
    }
    DisposableEffect(Unit) { onDispose { keyboardController?.hide() } }

    AlertDialog(
        onDismissRequest = hideAndDismiss,
        containerColor = tokens.surfaceElevated,
        title = { Text("Télécharger un sample (HTTPS)") },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.verticalScroll(rememberScrollState()),
            ) {
                Text(
                    "URL directe WAV/FLAC/OGG/MP3/M4A libre de droits (HTTPS uniquement, max 25 Mo). Le crédit est enregistré automatiquement.",
                    style = MaterialTheme.typography.bodySmall,
                    color = tokens.textMuted,
                )
                OutlinedTextField(
                    value = url,
                    onValueChange = { url = it },
                    label = { Text("URL https://…") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("download_url_input"),
                )
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Nom du sample") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = author,
                    onValueChange = { author = it },
                    label = { Text("Auteur / Source (crédit)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Text("Licence :", style = MaterialTheme.typography.labelMedium, color = tokens.textSecondary)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(
                        SampleLicense.CC0,
                        SampleLicense.ROYALTY_FREE,
                        SampleLicense.CC_BY,
                        SampleLicense.CC_BY_NC,
                    ).forEach { lic ->
                        FilterChip(
                            selected = license == lic,
                            onClick = { license = lic },
                            label = { Text(lic.label, maxLines = 1) },
                        )
                    }
                }
                Text("Catégorie :", style = MaterialTheme.typography.labelMedium, color = tokens.textSecondary)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    SampleCategory.selectableCategories.forEach { cat ->
                        FilterChip(
                            selected = category == cat,
                            onClick = { category = cat },
                            label = { Text(cat.label, maxLines = 1) },
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    focusManager.clearFocus(force = true)
                    keyboardController?.hide()
                    onDownload(url.trim(), title.trim(), author.trim(), license, category)
                },
                enabled = url.trim().startsWith("https://", ignoreCase = true),
            ) {
                Text("Télécharger")
            }
        },
        dismissButton = {
            TextButton(onClick = hideAndDismiss) { Text("Annuler") }
        },
    )
}

@Composable
private fun CreditsDialog(
    credits: List<CreditItem>,
    onCopy: () -> Unit,
    onDismiss: () -> Unit,
) {
    val tokens = PulseForgeTheme.tokens
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = tokens.surfaceElevated,
        title = { Text("Crédits & Licences (${credits.size})") },
        text = {
            if (credits.isEmpty()) {
                Text(
                    "Aucun crédit externe enregistré pour l'instant. Les samples téléchargés ou attribués apparaîtront ici automatiquement.",
                    style = MaterialTheme.typography.bodySmall,
                    color = tokens.textMuted,
                )
            } else {
                Column(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                ) {
                    credits.forEach { c ->
                        Surface(
                            color = tokens.surface,
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier.fillMaxWidth().border(1.dp, tokens.border, RoundedCornerShape(8.dp)),
                        ) {
                            Column(modifier = Modifier.padding(8.dp)) {
                                Text(c.title, style = MaterialTheme.typography.labelLarge, color = tokens.textPrimary)
                                Text(
                                    "${c.author.ifBlank { "Auteur non précisé" }} · ${c.license.label}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (c.license.commercialSafe) tokens.accentSuccess else tokens.accentWarning,
                                )
                                if (c.sourceUrl.isNotBlank()) {
                                    Text(
                                        c.sourceUrl,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = tokens.textMuted,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            if (credits.isNotEmpty()) {
                Button(onClick = onCopy) {
                    Icon(Icons.Filled.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Copier")
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Fermer") }
        },
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AssignPadDialog(
    sampleName: String,
    pads: List<PadParams>,
    onSelectPad: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    val tokens = PulseForgeTheme.tokens
    var bank by remember { mutableIntStateOf(0) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = tokens.surfaceElevated,
        title = { Text("Assigner « $sampleName »") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = bank == 0, onClick = { bank = 0 }, label = { Text("Banque A (1–16)") })
                    FilterChip(selected = bank == 1, onClick = { bank = 1 }, label = { Text("Banque B (17–32)") })
                }
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    val start = bank * 16
                    for (i in start until (start + 16)) {
                        val p = pads.getOrNull(i)
                        Surface(
                            color = tokens.surface,
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .border(1.dp, tokens.accentPrimary.copy(alpha = 0.5f), RoundedCornerShape(8.dp))
                                .clip(RoundedCornerShape(8.dp))
                                .clickable { onSelectPad(i) }
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                        ) {
                            Text(
                                text = "${i + 1}: ${p?.shortName ?: "PAD"}",
                                style = MaterialTheme.typography.labelSmall,
                                color = tokens.textPrimary,
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Annuler") }
        },
    )
}

@Composable
private fun EditSampleDialog(
    item: SampleItem,
    onApplyEdit: (startFrac: Float, endFrac: Float, autoTrim: Boolean, normalize: Boolean) -> Unit,
    onSlice: (startPadIndex: Int, sliceCount: Int) -> Unit,
    onPreviewTrimmed: (startFrac: Float, endFrac: Float, normalize: Boolean) -> Unit = { _, _, _ -> },
    onUpdateMetadata: (newName: String, newCategory: SampleCategory, newTags: List<String>) -> Unit = { _, _, _ -> },
    onDismiss: () -> Unit,
) {
    val tokens = PulseForgeTheme.tokens
    var startFrac by remember { mutableFloatStateOf(0f) }
    var endFrac by remember { mutableFloatStateOf(1f) }
    var autoTrim by remember { mutableStateOf(false) }
    var normalize by remember { mutableStateOf(true) }
    var sliceCount by remember { mutableIntStateOf(4) }
    var startPad by remember { mutableIntStateOf(0) }

    var editName by remember { mutableStateOf(item.name) }
    var editCategory by remember { mutableStateOf(item.category) }
    var editTags by remember { mutableStateOf(item.tags) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = tokens.surfaceElevated,
        title = { Text("Éditer « ${item.name} »") },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.verticalScroll(rememberScrollState()),
            ) {
                Text(
                    "Début : ${(startFrac * 100).toInt()}%  ·  Fin : ${(endFrac * 100).toInt()}%",
                    style = MaterialTheme.typography.labelMedium,
                    color = tokens.accentPrimary,
                )
                Slider(
                    value = startFrac,
                    onValueChange = { startFrac = it.coerceAtMost(endFrac - 0.05f).coerceAtLeast(0f) },
                    colors = SliderDefaults.colors(thumbColor = tokens.accentPrimary, activeTrackColor = tokens.accentPrimary),
                )
                Slider(
                    value = endFrac,
                    onValueChange = { endFrac = it.coerceAtLeast(startFrac + 0.05f).coerceAtMost(1f) },
                    colors = SliderDefaults.colors(thumbColor = tokens.accentSecondary, activeTrackColor = tokens.accentSecondary),
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("Couper silence auto", style = MaterialTheme.typography.bodySmall)
                    Switch(checked = autoTrim, onCheckedChange = { autoTrim = it })
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("Normaliser (-0.4 dB)", style = MaterialTheme.typography.bodySmall)
                    Switch(checked = normalize, onCheckedChange = { normalize = it })
                }

                OutlinedButton(
                    onClick = { onPreviewTrimmed(startFrac, endFrac, normalize) },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Écouter la découpe")
                }

                Spacer(Modifier.height(4.dp))
                Text(
                    "Découper (Slice) vers des pads consécutifs",
                    style = MaterialTheme.typography.labelLarge,
                    color = tokens.accentSecondary,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(2, 4, 8).forEach { c ->
                        FilterChip(
                            selected = sliceCount == c,
                            onClick = { sliceCount = c },
                            label = { Text("$c slices") },
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(0 to "Pads 1+", 8 to "Pads 9+", 16 to "Banque B").forEach { (idx, label) ->
                        FilterChip(
                            selected = startPad == idx,
                            onClick = { startPad = idx },
                            label = { Text(label) },
                        )
                    }
                }
                OutlinedButton(
                    onClick = { onSlice(startPad, sliceCount) },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(Icons.Filled.ContentCut, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Découper en $sliceCount pads")
                }

                Spacer(Modifier.height(4.dp))
                Text("Métadonnées & Tags", style = MaterialTheme.typography.labelLarge, color = tokens.accentPrimary)
                OutlinedTextField(
                    value = editName,
                    onValueChange = { editName = it },
                    label = { Text("Nom du sample") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Text("Catégorie :", style = MaterialTheme.typography.labelSmall)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    SampleCategory.selectableCategories.forEach { cat ->
                        FilterChip(
                            selected = editCategory == cat,
                            onClick = { editCategory = cat },
                            label = { Text(cat.label, maxLines = 1) },
                        )
                    }
                }
                OutlinedTextField(
                    value = editTags,
                    onValueChange = { editTags = it },
                    label = { Text("Tags (séparés par des virgules)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedButton(
                    onClick = {
                        val tagsList = editTags.split(",").map { it.trim() }.filter { it.isNotBlank() }
                        onUpdateMetadata(editName, editCategory, tagsList)
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("Enregistrer les métadonnées")
                }
            }
        },
        confirmButton = {
            Button(onClick = { onApplyEdit(startFrac, endFrac, autoTrim, normalize) }) {
                Text("Enregistrer copie")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Fermer") }
        },
    )
}
