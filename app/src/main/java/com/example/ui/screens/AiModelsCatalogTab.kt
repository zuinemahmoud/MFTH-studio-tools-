package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.ai.CatalogModelFile
import com.example.ai.DeviceAiCapability
import com.example.ai.HfRepoSummary
import com.example.ai.InstalledLocalModel
import com.example.ai.LocalBackendChoice
import com.example.ai.LocalRuntimeState
import com.example.ai.ModelSizeTier
import com.example.ai.ModelTransferProgress
import com.example.ui.theme.PulseForgeTheme

@OptIn(ExperimentalLayoutApi::class)
fun LazyListScope.aiModelsCatalogItems(
    deviceCapability: DeviceAiCapability?,
    runtimeState: LocalRuntimeState,
    backendChoice: LocalBackendChoice,
    installedModels: List<InstalledLocalModel>,
    diskUsageMb: Long,
    catalogFiles: List<CatalogModelFile>,
    hfRepos: List<HfRepoSummary>,
    selectedRepoId: String?,
    isLoadingCatalog: Boolean,
    catalogError: String?,
    transfer: ModelTransferProgress?,
    recommendedModelId: String,
    lastDownloadError: String?,
    hasRetryableDownload: Boolean,
    searchQuery: String,
    selectedTier: ModelSizeTier,
    onSearchQueryChange: (String) -> Unit,
    onSelectTier: (ModelSizeTier) -> Unit,
    onSelectBackend: (LocalBackendChoice) -> Unit,
    onLoadModel: (InstalledLocalModel) -> Unit,
    onUnloadModel: () -> Unit,
    onBenchmarkModel: () -> Unit,
    onDeleteModel: (InstalledLocalModel) -> Unit,
    onDownloadModel: (CatalogModelFile) -> Unit,
    onRetryDownload: () -> Unit,
    onCancelTransfer: () -> Unit,
    onImportFromPhone: (Uri) -> Unit,
    onSearchHf: (String) -> Unit,
    onInspectRepo: (String) -> Unit,
) {
    // 1. Carte diagnostic matériel + backend CPU/GPU + statut moteur LiteRT-LM
    item(key = "local_hw_card") {
        val tokens = PulseForgeTheme.tokens
        val importLauncher = rememberLauncherForActivityResult(
            contract = ActivityResultContracts.OpenDocument(),
        ) { uri ->
            if (uri != null) onImportFromPhone(uri)
        }

        Surface(
            color = tokens.surfaceElevated,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, tokens.accentSecondary.copy(alpha = 0.4f), RoundedCornerShape(14.dp)),
        ) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Filled.Memory, contentDescription = null, tint = tokens.accentSecondary)
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (runtimeState.isReady) {
                                "LiteRT-LM actif (${runtimeState.activeBackend}) · ${runtimeState.loadedModelName}"
                            } else if (runtimeState.isLoading) {
                                "Chargement du modèle en mémoire…"
                            } else {
                                "Moteur embarqué LiteRT-LM prêt"
                            },
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = if (runtimeState.isReady) tokens.accentSuccess else tokens.textPrimary,
                        )
                        if (deviceCapability != null) {
                            Text(
                                text = "RAM ${deviceCapability.availableRamMb}/${deviceCapability.totalRamMb} Mo · ${deviceCapability.cpuCores} cœurs · Libre ${deviceCapability.freeStorageMb} Mo",
                                style = MaterialTheme.typography.labelSmall,
                                color = tokens.textSecondary,
                            )
                        }
                    }
                }
                if (runtimeState.lastError != null) {
                    Text(runtimeState.lastError, style = MaterialTheme.typography.labelSmall, color = tokens.accentDanger)
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    LocalBackendChoice.entries.forEach { b ->
                        FilterChip(
                            selected = backendChoice == b,
                            onClick = { onSelectBackend(b) },
                            label = { Text(b.label) },
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = { importLauncher.launch(arrayOf("*/*")) },
                        enabled = transfer == null,
                        modifier = Modifier.weight(1f).testTag("ai_import_model_button"),
                    ) {
                        Icon(Icons.Filled.FolderOpen, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Importer du téléphone", maxLines = 1)
                    }
                    if (runtimeState.isReady) {
                        OutlinedButton(onClick = onBenchmarkModel) {
                            Text("Tester")
                        }
                        OutlinedButton(onClick = onUnloadModel) {
                            Text("Décharger")
                        }
                    }
                }
            }
        }
    }

    // 1b. Bannière de reprise / réessai si le dernier téléchargement a été interrompu
    if (!lastDownloadError.isNullOrBlank() && transfer == null) {
        item(key = "download_retry_banner") {
            val tokens = PulseForgeTheme.tokens
            Surface(
                color = tokens.surface,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, tokens.accentWarning, RoundedCornerShape(12.dp)),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.padding(10.dp),
                ) {
                    Text(
                        text = lastDownloadError,
                        style = MaterialTheme.typography.labelSmall,
                        color = tokens.accentWarning,
                        modifier = Modifier.weight(1f),
                    )
                    if (hasRetryableDownload) {
                        Button(
                            onClick = onRetryDownload,
                            colors = ButtonDefaults.buttonColors(containerColor = tokens.accentWarning),
                        ) {
                            Text("Reprendre")
                        }
                    }
                }
            }
        }
    }

    // 2. Barre de transfert en cours (téléchargement ou import SAF)
    if (transfer != null) {
        item(key = "transfer_progress") {
            val tokens = PulseForgeTheme.tokens
            Surface(
                color = tokens.surface,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, tokens.accentPrimary, RoundedCornerShape(12.dp)),
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = (if (transfer.isImport) "Import : " else "Téléchargement : ") + transfer.modelName,
                                style = MaterialTheme.typography.labelLarge,
                                color = tokens.textPrimary,
                            )
                            val doneMb = transfer.downloadedBytes / (1024L * 1024L)
                            val totText = if (transfer.totalBytes > 0L) " / ${transfer.totalBytes / (1024L * 1024L)} Mo (${transfer.percent}%)" else " Mo"
                            val speedTxt = String.format(java.util.Locale.FRANCE, " · %.1f Mo/s", transfer.speedMbPerSec)
                            Text(
                                text = "$doneMb$totText$speedTxt",
                                style = MaterialTheme.typography.labelSmall,
                                color = tokens.textSecondary,
                            )
                        }
                        IconButton(onClick = onCancelTransfer) {
                            Icon(Icons.Filled.Close, contentDescription = "Annuler le transfert", tint = tokens.accentDanger)
                        }
                    }
                    if (transfer.totalBytes > 0L) {
                        LinearProgressIndicator(
                            progress = { transfer.fraction },
                            color = tokens.accentPrimary,
                            trackColor = tokens.surfaceElevated,
                            modifier = Modifier.fillMaxWidth().height(5.dp),
                        )
                    } else {
                        LinearProgressIndicator(
                            color = tokens.accentPrimary,
                            trackColor = tokens.surfaceElevated,
                            modifier = Modifier.fillMaxWidth().height(5.dp),
                        )
                    }
                }
            }
        }
    }

    // 3. Modèles installés sur l'appareil
    item(key = "installed_header") {
        val tokens = PulseForgeTheme.tokens
        Text(
            text = "Mes modèles installés (${installedModels.size} · $diskUsageMb Mo)",
            style = MaterialTheme.typography.titleSmall,
            color = tokens.textSecondary,
            modifier = Modifier.padding(top = 4.dp),
        )
    }

    if (installedModels.isEmpty()) {
        item(key = "installed_empty") {
            val tokens = PulseForgeTheme.tokens
            Text(
                text = "Aucun modèle téléchargé. Téléchargez un petit modèle ci-dessous (ex. Qwen 3 0.6B — 328 Mo) ou importez un fichier .litertlm depuis votre téléphone.",
                style = MaterialTheme.typography.bodySmall,
                color = tokens.textMuted,
            )
        }
    } else {
        items(installedModels, key = { "inst_${it.id}" }) { model ->
            val tokens = PulseForgeTheme.tokens
            val isLoaded = runtimeState.loadedModelId == model.id && runtimeState.isReady
            Surface(
                color = tokens.surface,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(
                        1.dp,
                        if (isLoaded) tokens.accentSuccess else tokens.border,
                        RoundedCornerShape(12.dp),
                    ),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.padding(10.dp),
                ) {
                    Icon(
                        if (isLoaded) Icons.Filled.CheckCircle else Icons.Filled.Memory,
                        contentDescription = null,
                        tint = if (isLoaded) tokens.accentSuccess else tokens.textMuted,
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(model.name, style = MaterialTheme.typography.labelLarge, color = tokens.textPrimary)
                        val fmtNote = if (model.isNativeLiteRtLm) "LiteRT-LM" else ".${model.format} (non natif)"
                        Text(
                            "${model.sizeLabel} · $fmtNote · ${model.source} · SHA ${model.sha256Short}",
                            style = MaterialTheme.typography.labelSmall,
                            color = tokens.textSecondary,
                        )
                    }
                    if (!isLoaded && model.isNativeLiteRtLm) {
                        Button(
                            onClick = { onLoadModel(model) },
                            enabled = !runtimeState.isLoading,
                            colors = ButtonDefaults.buttonColors(containerColor = tokens.accentPrimary),
                        ) {
                            Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(2.dp))
                            Text("Charger")
                        }
                    }
                    IconButton(onClick = { onDeleteModel(model) }) {
                        Icon(Icons.Filled.Delete, contentDescription = "Supprimer le modèle", tint = tokens.accentDanger)
                    }
                }
            }
        }
    }

    // 4. Catalogue Hugging Face (recherche en direct + liste vérifiée)
    item(key = "catalog_header") {
        val tokens = PulseForgeTheme.tokens
        val focusManager = LocalFocusManager.current
        val keyboard = LocalSoftwareKeyboardController.current
        Column(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(top = 8.dp)) {
            Text(
                text = "Catalogue Hugging Face (litert-community)",
                style = MaterialTheme.typography.titleSmall,
                color = tokens.textPrimary,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = onSearchQueryChange,
                    placeholder = { Text("Rechercher : qwen, gemma, smol, llama…") },
                    singleLine = true,
                    leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                    modifier = Modifier.weight(1f).testTag("hf_search_input"),
                )
                IconButton(
                    onClick = {
                        focusManager.clearFocus(force = true)
                        keyboard?.hide()
                        onSearchHf(searchQuery)
                    },
                    enabled = !isLoadingCatalog,
                    modifier = Modifier.testTag("hf_refresh_button"),
                ) {
                    Icon(Icons.Filled.Refresh, contentDescription = "Explorer Hugging Face", tint = tokens.accentPrimary)
                }
            }
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.horizontalScroll(rememberScrollState()),
            ) {
                ModelSizeTier.entries.forEach { tier ->
                    FilterChip(
                        selected = selectedTier == tier,
                        onClick = { onSelectTier(tier) },
                        label = { Text(tier.label) },
                    )
                }
            }
            if (isLoadingCatalog) {
                LinearProgressIndicator(color = tokens.accentSecondary, modifier = Modifier.fillMaxWidth().height(3.dp))
            }
            if (!catalogError.isNullOrBlank()) {
                Text(catalogError, style = MaterialTheme.typography.labelSmall, color = tokens.accentWarning)
            }
        }
    }

    // Dépôts Hugging Face à explorer en un clic (liste extensive en direct)
    item(key = "hf_repos_strip") {
        val tokens = PulseForgeTheme.tokens
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                text = "Explorer les dépôts (${hfRepos.size}) — touchez un dépôt pour lister ses fichiers exacts :",
                style = MaterialTheme.typography.labelSmall,
                color = tokens.textMuted,
            )
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.horizontalScroll(rememberScrollState()),
            ) {
                hfRepos.forEach { repo ->
                    FilterChip(
                        selected = selectedRepoId == repo.repoId,
                        onClick = { onInspectRepo(repo.repoId) },
                        leadingIcon = if (repo.gated) {
                            { Icon(Icons.Filled.Lock, contentDescription = "Jeton HF requis", modifier = Modifier.size(14.dp)) }
                        } else null,
                        label = { Text(repo.displayName, maxLines = 1) },
                    )
                }
            }
        }
    }

    val filteredCatalog = catalogFiles.filter { item ->
        val tierOk = selectedTier == ModelSizeTier.ALL || item.tier == selectedTier
        val q = searchQuery.trim().lowercase()
        val queryOk = q.isEmpty() ||
            item.displayName.lowercase().contains(q) ||
            item.family.lowercase().contains(q) ||
            item.repoId.lowercase().contains(q)
        tierOk && queryOk
    }

    items(filteredCatalog, key = { "cat_${it.id}" }) { item ->
        val tokens = PulseForgeTheme.tokens
        val isInstalled = installedModels.any { it.id == item.id || it.fileName == item.fileName }
        val isRecommended = item.id == recommendedModelId
        val isDownloadingThis = transfer?.modelId == item.id
        Surface(
            color = tokens.surface,
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .border(
                    width = if (isRecommended && !isInstalled) 1.5.dp else 1.dp,
                    color = when {
                        isInstalled -> tokens.accentSuccess.copy(alpha = 0.7f)
                        isRecommended -> tokens.accentPrimary
                        else -> tokens.border
                    },
                    shape = RoundedCornerShape(12.dp),
                ),
        ) {
            Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (isRecommended && !isInstalled) {
                    Text(
                        text = "★ Recommandé pour votre appareil",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = tokens.accentPrimary,
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Column(modifier = Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(item.displayName, style = MaterialTheme.typography.labelLarge, color = tokens.textPrimary)
                            if (item.gated) {
                                Icon(Icons.Filled.Lock, contentDescription = "Licence / jeton HF", tint = tokens.accentWarning, modifier = Modifier.size(14.dp))
                            }
                        }
                        Text(
                            text = "${item.family} · ${item.parameterLabel} · ${item.sizeLabel} · RAM recom. ${item.recommendedRamMb / 1024} Go · ${item.backendsLabel}",
                            style = MaterialTheme.typography.labelSmall,
                            color = tokens.accentSecondary,
                        )
                    }
                    Button(
                        onClick = { onDownloadModel(item) },
                        enabled = !isInstalled && transfer == null && !isDownloadingThis,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (isInstalled) tokens.accentSuccess else tokens.accentPrimary,
                        ),
                    ) {
                        Icon(
                            if (isInstalled) Icons.Filled.CheckCircle else Icons.Filled.Download,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(if (isInstalled) "Installé" else "Télécharger")
                    }
                }
                Text(item.note, style = MaterialTheme.typography.bodySmall, color = tokens.textMuted)
                Text(item.fileName, style = MaterialTheme.typography.labelSmall, color = tokens.textSecondary)
            }
        }
    }
}
