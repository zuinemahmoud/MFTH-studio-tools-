package com.example.ui.screens

import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Undo
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.ai.AiAction
import com.example.ai.AiActionCategory
import com.example.ai.AiApiProfile
import com.example.ai.AiAuthType
import com.example.ai.AiControlMode
import com.example.ai.AiFallbackNode
import com.example.ai.AiFallbackStrategy
import com.example.ai.AiHistoryItem
import com.example.ai.AiPlanResult
import com.example.ai.AiProviderConfig
import com.example.ai.AiProviderType
import com.example.ai.AiQuickAction
import com.example.ai.AiQuickActionsCatalog
import com.example.ai.CatalogModelFile
import com.example.ai.CloudConnectionTestResult
import com.example.ai.CloudEndpointPreset
import com.example.ai.DeviceAiCapability
import com.example.ai.DiscoveredCloudModel
import com.example.ai.HfRepoSummary
import com.example.ai.InstalledLocalModel
import com.example.ai.LanAiEngine
import com.example.ai.LanProbeResult
import com.example.ai.LocalBackendChoice
import com.example.ai.LocalRuntimeState
import com.example.ai.LocalServerProtocol
import com.example.ai.MasteringProfile
import com.example.ai.MicroScoreMode
import com.example.ai.ModelSizeTier
import com.example.ai.ModelTransferProgress
import com.example.ui.theme.PulseForgeTheme

private val quickScorePrompts = listOf(
    "Compose une mélodie Hijaz hypnotique",
    "Partition deep house avec accords synthé",
    "Beat Trap 140 bpm avec basse 808 et sidechain",
    "Techno 132 bpm avec acid et compresseur",
    "Groove marocain maqam bayati",
    "Ambiance lo-fi chill 88 bpm avec accords",
    "Basse plus agressive avec drive",
    "Coupe la réverb synthé",
)

@Composable
fun AiScreen(
    config: AiProviderConfig,
    maskedKey: String?,
    hfTokenMasked: String?,
    isBusy: Boolean,
    pendingPlan: AiPlanResult?,
    lastAppliedPlan: AiPlanResult? = null,
    history: List<AiHistoryItem>,
    canUndo: Boolean,
    deviceCapability: DeviceAiCapability?,
    runtimeState: LocalRuntimeState,
    geminiStreamingPreview: String = "",
    localBackendChoice: LocalBackendChoice,
    installedModels: List<InstalledLocalModel>,
    localModelsDiskMb: Long,
    catalogFiles: List<CatalogModelFile>,
    hfRepos: List<HfRepoSummary>,
    selectedRepoId: String?,
    isLoadingCatalog: Boolean,
    catalogError: String?,
    modelTransfer: ModelTransferProgress?,
    recommendedModelId: String,
    lastDownloadError: String?,
    hasRetryableDownload: Boolean,
    microScoreMode: MicroScoreMode,
    lanProbeResult: LanProbeResult?,
    isProbingLan: Boolean,
    onSendPrompt: (String) -> Unit,
    onCancelGeneration: () -> Unit,
    onSelectMicroScoreMode: (MicroScoreMode) -> Unit,
    onApplyPendingPlan: () -> Unit,
    onDismissPendingPlan: () -> Unit,
    onSaveConfig: (provider: AiProviderType, endpointUrl: String, modelId: String, autoFallback: Boolean) -> Unit,
    onSaveApiKey: (provider: AiProviderType, rawKey: String) -> Unit,
    onDeleteApiKey: (provider: AiProviderType) -> Unit,
    onSaveHfToken: (String) -> Unit,
    onDeleteHfToken: () -> Unit,
    onProbeLan: (LocalServerProtocol, String) -> Unit,
    onSaveLanConfig: (LocalServerProtocol, String, String, Boolean) -> Unit,
    onSelectBackend: (LocalBackendChoice) -> Unit,
    onLoadInstalledModel: (InstalledLocalModel) -> Unit,
    onUnloadLocalModel: () -> Unit,
    onBenchmarkModel: () -> Unit,
    onDeleteInstalledModel: (InstalledLocalModel) -> Unit,
    onDownloadCatalogModel: (CatalogModelFile) -> Unit,
    onRetryDownload: () -> Unit,
    onCancelTransfer: () -> Unit,
    onImportLocalModel: (Uri) -> Unit,
    onSearchHf: (String) -> Unit,
    onInspectRepo: (String) -> Unit,
    onAutoRefreshCatalog: () -> Unit,
    onUndo: () -> Unit,
    autoApplyQuickActions: Boolean = false,
    onToggleAutoApplyQuickActions: (Boolean) -> Unit = {},
    onTriggerQuickAction: (AiQuickAction) -> Unit = {},
    onOfflineRescue: () -> Unit = {},
    controlMode: AiControlMode = AiControlMode.ASSISTED,
    onSelectControlMode: (AiControlMode) -> Unit = {},
    onRequestPropositions: () -> Unit = {},
    librarySampleCount: Int = 0,
    discoveredCloudModels: List<DiscoveredCloudModel> = emptyList(),
    isDiscoveringCloudModels: Boolean = false,
    cloudDiscoveryInfo: String? = null,
    cloudDiscoveryError: String? = null,
    freeCloudModelsOnly: Boolean = true,
    onToggleFreeCloudModelsOnly: (Boolean) -> Unit = {},
    onDiscoverCloudModels: (AiProviderType, String, String) -> Unit = { _, _, _ -> },
    fallbackChain: List<AiFallbackNode> = emptyList(),
    isTestingCloudEndpoint: Boolean = false,
    lastCloudTestResult: CloudConnectionTestResult? = null,
    onTestCloudEndpoint: (AiProviderType, String, String, String, AiAuthType, String) -> Unit = { _, _, _, _, _, _ -> },
    onSaveAdvancedOptions: (AiAuthType, String, Float, Int, Boolean) -> Unit = { _, _, _, _, _ -> },
    onAddFallbackNode: (AiFallbackNode) -> Unit = {},
    onUpdateFallbackNode: (AiFallbackNode) -> Unit = {},
    onRemoveFallbackNode: (String) -> Unit = {},
    onMoveFallbackNode: (String, Boolean) -> Unit = { _, _ -> },
    onToggleFallbackNodeEnabled: (String) -> Unit = {},
    onSaveFallbackNodeApiKey: (String, String) -> Unit = { _, _ -> },
    onDeleteFallbackNodeApiKey: (String) -> Unit = {},
    onAddPresetToFallbackChain: (CloudEndpointPreset) -> Unit = {},
    cloudStreamingPreview: String = "",
    onClearHistory: () -> Unit = {},
    aiApiProfiles: List<AiApiProfile> = emptyList(),
    activeAiProfileId: String = "",
    localPortHits: List<LanAiEngine.LocalPortHit> = emptyList(),
    isScanningLocalPorts: Boolean = false,
    onSaveApiProfile: (String, AiProviderType, String, String, AiAuthType, String, Float, Int, Boolean) -> Unit = { _, _, _, _, _, _, _, _, _ -> },
    onApplyApiProfile: (AiApiProfile) -> Unit = {},
    onDeleteApiProfile: (String) -> Unit = {},
    onSaveSystemPromptOverride: (String) -> Unit = {},
    onToggleStreamingEnabled: (Boolean) -> Unit = {},
    onSelectFallbackStrategy: (AiFallbackStrategy) -> Unit = {},
    onScanLocalPorts: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val tokens = PulseForgeTheme.tokens
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current

    var activeTab by remember { mutableIntStateOf(0) } // 0 = Studio IA, 1 = Modèles, 2 = Cloud & LAN
    var promptText by remember { mutableStateOf("") }
    var searchQuery by remember { mutableStateOf("") }
    var selectedTier by remember { mutableStateOf(ModelSizeTier.ALL) }
    var selectedQuickCategory by remember { mutableStateOf(AiActionCategory.ALL) }

    // Compositeur structuré façon Suno
    var showSunoBuilder by remember { mutableStateOf(true) }
    var selectedStyle by remember { mutableStateOf("Trap") }
    var selectedMood by remember { mutableStateOf("Sombre") }
    var selectedMastering by remember { mutableStateOf(MasteringProfile.PUNCHY_CLUB) }
    var selectedDurationSec by remember { mutableIntStateOf(60) }
    var useLibrarySounds by remember { mutableStateOf(true) }

    LaunchedEffect(activeTab) {
        if (activeTab == 1) onAutoRefreshCatalog()
    }

    val sendPromptNow: (String) -> Unit = { raw ->
        val clean = raw.trim()
        if (clean.isNotEmpty() && !isBusy) {
            focusManager.clearFocus(force = true)
            keyboardController?.hide()
            onSendPrompt(clean)
            promptText = ""
        }
    }

    Column(modifier = modifier.fillMaxSize()) {
        // Navigation par sous-onglets claire et tactile
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 12.dp, vertical = 6.dp),
        ) {
            FilterChip(
                selected = activeTab == 0,
                onClick = { activeTab = 0 },
                label = { Text("Studio IA") },
                modifier = Modifier.testTag("ai_tab_studio"),
            )
            FilterChip(
                selected = activeTab == 1,
                onClick = { activeTab = 1 },
                label = { Text("Modèles (${installedModels.size})") },
                modifier = Modifier.testTag("ai_tab_models"),
            )
            FilterChip(
                selected = activeTab == 2,
                onClick = { activeTab = 2 },
                label = { Text("Cloud & LAN") },
                modifier = Modifier.testTag("ai_tab_cloud"),
            )
        }

        LazyColumn(
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 12.dp, vertical = 4.dp),
        ) {
            when (activeTab) {
                0 -> {
                    // Bandeau source IA active
                    item(key = "active_banner") {
                        Surface(
                            color = tokens.surfaceElevated,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .border(1.dp, tokens.accentPrimary.copy(alpha = 0.45f), RoundedCornerShape(14.dp)),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.padding(12.dp),
                            ) {
                                Icon(Icons.Filled.AutoAwesome, contentDescription = null, tint = tokens.accentPrimary)
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = config.provider.label,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = tokens.textPrimary,
                                    )
                                    val statusText = when (config.provider) {
                                        AiProviderType.FIREBASE_GEMINI -> "Gemini 4 Hydrogen + bascule 3.5 Flash-Lite · App Check (sans clé)"
                                        AiProviderType.OFFLINE_ONLY -> "Compositeur local instantané (zéro réseau)"
                                        AiProviderType.LOCAL_RUNTIME -> if (runtimeState.isReady) {
                                            "Modèle chargé (${runtimeState.activeBackend}) : ${runtimeState.loadedModelName}"
                                        } else "Aucun modèle chargé — ouvrez l'onglet Modèles"
                                        AiProviderType.LAN_SERVER -> if (config.lanConfig.baseUrl.isNotBlank() && config.lanConfig.modelId.isNotBlank()) {
                                            "${config.lanConfig.protocol.label} · ${config.lanConfig.modelId}"
                                        } else "Serveur LAN à configurer — fallback local actif"
                                        AiProviderType.GEMINI_COMPAT, AiProviderType.OPENAI_COMPAT ->
                                            if (maskedKey != null && config.endpointUrl.isNotBlank() && config.modelId.isNotBlank()) {
                                                "Clé $maskedKey · ${config.modelId}"
                                            } else "Cloud à configurer — fallback local actif"
                                    }
                                    Text(statusText, style = MaterialTheme.typography.labelSmall, color = tokens.textSecondary)
                                }
                                OutlinedButton(onClick = { activeTab = if (config.provider == AiProviderType.LOCAL_RUNTIME) 1 else 2 }) {
                                    Text("Changer")
                                }
                            }
                        }
                    }

                    // Sélecteur des 3 modes de pilotage (Manuel / Assisté / Automatique)
                    item(key = "control_mode_card") {
                        Surface(
                            color = tokens.surface,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .border(1.dp, tokens.borderBright, RoundedCornerShape(14.dp)),
                        ) {
                            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(
                                    "Mode de pilotage Studio",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = tokens.textPrimary,
                                )
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                                ) {
                                    AiControlMode.entries.forEach { mode ->
                                        FilterChip(
                                            selected = controlMode == mode,
                                            onClick = { onSelectControlMode(mode) },
                                            label = { Text(mode.label) },
                                            modifier = Modifier.testTag("ai_control_mode_${mode.id}"),
                                        )
                                    }
                                }
                                Text(
                                    text = controlMode.description,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = tokens.accentSecondary,
                                )
                            }
                        }
                    }

                    // Studio Compositeur façon Suno (Scores, Métriques, Bibliothèque, Mastering & Durée)
                    item(key = "suno_builder_card") {
                        val sunoStyles = listOf("Trap", "Deep House", "Techno", "Maroc Hijaz", "Lo-Fi Chill", "Afrobeat", "Synthwave", "DnB")
                        val sunoMoods = listOf("Sombre", "Épique", "Hypnotique", "Lumineux", "Club")
                        val sunoDurations = listOf(0 to "Boucle", 30 to "30s", 60 to "1 min", 120 to "2 min", 180 to "3 min")
                        Surface(
                            color = tokens.surfaceElevated,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .border(1.dp, tokens.accentSecondary.copy(alpha = 0.45f), RoundedCornerShape(14.dp))
                                .testTag("ai_suno_composer_card"),
                        ) {
                            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        Icon(Icons.Filled.Tune, contentDescription = null, tint = tokens.accentSecondary, modifier = Modifier.size(18.dp))
                                        Text("Compositeur par Scripts & Scores", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                    }
                                    FilterChip(
                                        selected = showSunoBuilder,
                                        onClick = { showSunoBuilder = !showSunoBuilder },
                                        label = { Text(if (showSunoBuilder) "Réduire" else "Ouvrir") },
                                    )
                                }
                                if (showSunoBuilder) {
                                    Text(
                                        "Définissez style, ambiance, durée, sons ($librarySampleCount en bibliothèque) et mastering — l'IA produit un script complet exécutable.",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = tokens.textMuted,
                                    )
                                    Text("Style", style = MaterialTheme.typography.labelMedium, color = tokens.textSecondary)
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                                        sunoStyles.forEach { st ->
                                            FilterChip(selected = selectedStyle == st, onClick = { selectedStyle = st }, label = { Text(st) })
                                        }
                                    }
                                    Text("Ambiance", style = MaterialTheme.typography.labelMedium, color = tokens.textSecondary)
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                                        sunoMoods.forEach { md ->
                                            FilterChip(selected = selectedMood == md, onClick = { selectedMood = md }, label = { Text(md) })
                                        }
                                    }
                                    Text("Mastering & Mixage", style = MaterialTheme.typography.labelMedium, color = tokens.textSecondary)
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                                        MasteringProfile.entries.forEach { mp ->
                                            FilterChip(selected = selectedMastering == mp, onClick = { selectedMastering = mp }, label = { Text(mp.label) })
                                        }
                                    }
                                    Text("Durée cible & Source des sons", style = MaterialTheme.typography.labelMedium, color = tokens.textSecondary)
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                                        sunoDurations.forEach { (sec, lbl) ->
                                            FilterChip(selected = selectedDurationSec == sec, onClick = { selectedDurationSec = sec }, label = { Text(lbl) })
                                        }
                                    }
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                                        FilterChip(
                                            selected = useLibrarySounds,
                                            onClick = { useLibrarySounds = true },
                                            label = { Text("Bibliothèque ($librarySampleCount) + Kits") },
                                        )
                                        FilterChip(
                                            selected = !useLibrarySounds,
                                            onClick = { useLibrarySounds = false },
                                            label = { Text("Sons génériques seuls") },
                                        )
                                    }
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                        Button(
                                            onClick = {
                                                val durText = if (selectedDurationSec > 0) " d'une durée de ${selectedDurationSec} secondes" else ""
                                                val libText = if (useLibrarySounds) "en utilisant ma bibliothèque de samples si adaptée et les kits générateurs" else "uniquement avec les sons génériques intégrés"
                                                val extraNote = promptText.trim().takeIf { it.isNotEmpty() }?.let { " Détails : $it." }.orEmpty()
                                                val composed = "Compose un morceau complet style $selectedStyle, ambiance $selectedMood$durText, " +
                                                    "avec profil mastering ${selectedMastering.id} (${selectedMastering.label}), $libText.$extraNote " +
                                                    "Fournis un script d'arrangement lisible et 3 propositions pour continuer."
                                                promptText = ""
                                                sendPromptNow(composed)
                                            },
                                            enabled = !isBusy,
                                            colors = ButtonDefaults.buttonColors(containerColor = tokens.accentSecondary),
                                            modifier = Modifier.weight(1f).testTag("ai_suno_compose_button"),
                                        ) {
                                            Icon(Icons.Filled.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                                            Spacer(Modifier.width(6.dp))
                                            Text("Composer le morceau")
                                        }
                                        OutlinedButton(
                                            onClick = onRequestPropositions,
                                            enabled = !isBusy,
                                            modifier = Modifier.testTag("ai_propositions_button"),
                                        ) {
                                            Icon(Icons.Filled.Lightbulb, contentDescription = "Idées & Propositions", tint = tokens.accentWarning)
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Invitation directe en 1 clic pour télécharger le micro-LLM recommandé s'il n'y a aucun modèle local
                    if (installedModels.isEmpty() && modelTransfer == null) {
                        val recItem = catalogFiles.firstOrNull { it.id == recommendedModelId } ?: catalogFiles.firstOrNull()
                        if (recItem != null) {
                            item(key = "quick_download_rec") {
                                Surface(
                                    color = tokens.surface,
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .border(1.dp, tokens.accentSecondary.copy(alpha = 0.6f), RoundedCornerShape(12.dp)),
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        modifier = Modifier.padding(10.dp),
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                "Installer le micro-LLM recommandé",
                                                style = MaterialTheme.typography.labelLarge,
                                                color = tokens.accentSecondary,
                                            )
                                            Text(
                                                "${recItem.displayName} (${recItem.sizeLabel}) · auto-chargé après téléchargement",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = tokens.textMuted,
                                            )
                                        }
                                        Button(
                                            onClick = {
                                                onDownloadCatalogModel(recItem)
                                                activeTab = 1
                                            },
                                            colors = ButtonDefaults.buttonColors(containerColor = tokens.accentSecondary),
                                            modifier = Modifier.testTag("ai_quick_download_button"),
                                        ) {
                                            Icon(Icons.Filled.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(Modifier.width(4.dp))
                                            Text("Obtenir")
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Sélecteur de mode compact (facilite le travail des petits modèles 0.6B-2B)
                    item(key = "micro_mode_selector") {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                        ) {
                            MicroScoreMode.entries.forEach { m ->
                                FilterChip(
                                    selected = microScoreMode == m,
                                    onClick = { onSelectMicroScoreMode(m) },
                                    label = { Text(m.label) },
                                )
                            }
                        }
                    }

                    // Zone de saisie prompt + streaming LiteRT-LM
                    item(key = "prompt_box") {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = promptText,
                                onValueChange = { promptText = it },
                                placeholder = { Text("Ex. « Compose une mélodie Hijaz hypnotique avec basse 808 »") },
                                minLines = 2,
                                maxLines = 4,
                                modifier = Modifier.fillMaxWidth().testTag("ai_prompt_input"),
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                Button(
                                    onClick = { sendPromptNow(promptText) },
                                    enabled = promptText.trim().isNotEmpty() && !isBusy,
                                    colors = ButtonDefaults.buttonColors(containerColor = tokens.accentPrimary),
                                    modifier = Modifier.weight(1f).testTag("ai_send_button"),
                                ) {
                                    Icon(Icons.Filled.Send, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Composer la partition")
                                }
                                if (isBusy || runtimeState.isGenerating) {
                                    OutlinedButton(onClick = onCancelGeneration) {
                                        Icon(Icons.Filled.Stop, contentDescription = "Arrêter", tint = tokens.accentDanger, modifier = Modifier.size(18.dp))
                                    }
                                }
                                OutlinedButton(
                                    onClick = onUndo,
                                    enabled = canUndo,
                                    modifier = Modifier.testTag("ai_undo_button"),
                                ) {
                                    Icon(Icons.Filled.Undo, contentDescription = "Annuler", modifier = Modifier.size(18.dp))
                                }
                            }
                            if (isBusy) {
                                LinearProgressIndicator(
                                    color = tokens.accentPrimary,
                                    trackColor = tokens.surfaceElevated,
                                    modifier = Modifier.fillMaxWidth().height(3.dp),
                                )
                            }
                            val livePreview = cloudStreamingPreview
                                .ifBlank { geminiStreamingPreview }
                                .ifBlank { runtimeState.streamingPreview }
                            if ((isBusy || runtimeState.isGenerating) && livePreview.isNotBlank()) {
                                Surface(
                                    color = tokens.surface,
                                    shape = RoundedCornerShape(8.dp),
                                    modifier = Modifier.fillMaxWidth().border(1.dp, tokens.accentSecondary.copy(alpha = 0.5f), RoundedCornerShape(8.dp)),
                                ) {
                                    Text(
                                        text = livePreview,
                                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                                        color = tokens.accentSecondary,
                                        maxLines = 5,
                                        modifier = Modifier.padding(8.dp),
                                    )
                                }
                            }
                        }
                    }

                    // Actions IA par défaut (catégorisées, 1 clic)
                    item(key = "quick_prompts") {
                        val filtered = remember(selectedQuickCategory) {
                            AiQuickActionsCatalog.filterByCategory(selectedQuickCategory)
                        }
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text(
                                    "Actions IA par défaut (1 clic)",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = tokens.textPrimary,
                                )
                                FilterChip(
                                    selected = autoApplyQuickActions,
                                    onClick = { onToggleAutoApplyQuickActions(!autoApplyQuickActions) },
                                    label = { Text(if (autoApplyQuickActions) "Auto-appliquer : ON" else "Auto-appliquer : OFF") },
                                    modifier = Modifier.testTag("ai_screen_auto_apply_chip"),
                                )
                            }
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier.horizontalScroll(rememberScrollState()),
                            ) {
                                AiActionCategory.entries.forEach { cat ->
                                    FilterChip(
                                        selected = selectedQuickCategory == cat,
                                        onClick = { selectedQuickCategory = cat },
                                        label = { Text(cat.label) },
                                    )
                                }
                            }
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier.horizontalScroll(rememberScrollState()),
                            ) {
                                filtered.forEach { act ->
                                    FilterChip(
                                        selected = false,
                                        onClick = { if (!isBusy) onTriggerQuickAction(act) },
                                        label = { Text("${act.label} · ${act.subtitle}", maxLines = 1) },
                                    )
                                }
                            }
                            Text("Idées rapides (partitions & mélodies)", style = MaterialTheme.typography.labelMedium, color = tokens.textMuted)
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier.horizontalScroll(rememberScrollState()),
                            ) {
                                quickScorePrompts.forEach { preset ->
                                    FilterChip(
                                        selected = false,
                                        onClick = { sendPromptNow(preset) },
                                        label = { Text(preset, maxLines = 1) },
                                    )
                                }
                            }
                        }
                    }

                    // Aperçu visuel de la partition, script et propositions avant d'appliquer
                    if (pendingPlan != null) {
                        item(key = "pending_plan") {
                            PendingPlanCard(
                                plan = pendingPlan,
                                onApply = onApplyPendingPlan,
                                onDismiss = onDismissPendingPlan,
                                onOfflineRescue = onOfflineRescue,
                                onRunSuggestion = { sugPrompt -> sendPromptNow(sugPrompt) },
                            )
                        }
                    } else if (lastAppliedPlan != null && (lastAppliedPlan.scriptText.isNotBlank() || lastAppliedPlan.suggestions.isNotEmpty())) {
                        item(key = "last_applied_script") {
                            AppliedScriptCard(
                                plan = lastAppliedPlan,
                                onRunSuggestion = { sugPrompt -> sendPromptNow(sugPrompt) },
                            )
                        }
                    }

                    // Historique
                    item(key = "history_hdr") {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                        ) {
                            Text(
                                "Historique (${history.size})",
                                style = MaterialTheme.typography.titleSmall,
                                color = tokens.textSecondary,
                            )
                            if (history.isNotEmpty()) {
                                TextButton(
                                    onClick = onClearHistory,
                                    modifier = Modifier.testTag("ai_clear_history_button"),
                                ) {
                                    Text("Effacer", color = tokens.accentDanger)
                                }
                            }
                        }
                    }
                    if (history.isEmpty()) {
                        item(key = "history_empty") {
                            Text(
                                "Téléchargez un petit modèle dans « Modèles », importez un .litertlm depuis votre téléphone, ou configurez un serveur LAN / Cloud BYOK dans « Cloud & LAN ».",
                                style = MaterialTheme.typography.bodySmall,
                                color = tokens.textMuted,
                            )
                        }
                    } else {
                        items(history, key = { it.id }) { entry ->
                            Surface(
                                color = tokens.surface,
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.fillMaxWidth().border(1.dp, tokens.border, RoundedCornerShape(10.dp)),
                            ) {
                                Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text(entry.prompt, style = MaterialTheme.typography.labelLarge, color = tokens.textPrimary)
                                    Text(entry.summary, style = MaterialTheme.typography.bodySmall, color = tokens.textSecondary)
                                    Text(
                                        text = "${entry.sourceLabel} · ${entry.actionCount} action(s) · " +
                                            (if (entry.applied) "Appliqué" else "Ignoré") +
                                            (if (entry.usedFallback) " · Fallback" else ""),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (entry.usedFallback) tokens.accentWarning else tokens.textMuted,
                                    )
                                }
                            }
                        }
                    }
                }

                1 -> aiModelsCatalogItems(
                    deviceCapability = deviceCapability,
                    runtimeState = runtimeState,
                    backendChoice = localBackendChoice,
                    installedModels = installedModels,
                    diskUsageMb = localModelsDiskMb,
                    catalogFiles = catalogFiles,
                    hfRepos = hfRepos,
                    selectedRepoId = selectedRepoId,
                    isLoadingCatalog = isLoadingCatalog,
                    catalogError = catalogError,
                    transfer = modelTransfer,
                    recommendedModelId = recommendedModelId,
                    lastDownloadError = lastDownloadError,
                    hasRetryableDownload = hasRetryableDownload,
                    searchQuery = searchQuery,
                    selectedTier = selectedTier,
                    onSearchQueryChange = { searchQuery = it },
                    onSelectTier = { selectedTier = it },
                    onSelectBackend = onSelectBackend,
                    onLoadModel = onLoadInstalledModel,
                    onUnloadModel = onUnloadLocalModel,
                    onBenchmarkModel = onBenchmarkModel,
                    onDeleteModel = onDeleteInstalledModel,
                    onDownloadModel = onDownloadCatalogModel,
                    onRetryDownload = onRetryDownload,
                    onCancelTransfer = onCancelTransfer,
                    onImportFromPhone = onImportLocalModel,
                    onSearchHf = onSearchHf,
                    onInspectRepo = onInspectRepo,
                )

                2 -> aiCloudLanItems(
                    config = config,
                    maskedKey = maskedKey,
                    hfTokenMasked = hfTokenMasked,
                    discoveredCloudModels = discoveredCloudModels,
                    isDiscoveringCloudModels = isDiscoveringCloudModels,
                    cloudDiscoveryInfo = cloudDiscoveryInfo,
                    cloudDiscoveryError = cloudDiscoveryError,
                    freeCloudModelsOnly = freeCloudModelsOnly,
                    lanProbeResult = lanProbeResult,
                    isProbingLan = isProbingLan,
                    onToggleFreeCloudModelsOnly = onToggleFreeCloudModelsOnly,
                    onDiscoverCloudModels = onDiscoverCloudModels,
                    onSaveConfig = onSaveConfig,
                    onSaveApiKey = onSaveApiKey,
                    onDeleteApiKey = onDeleteApiKey,
                    onSaveHfToken = onSaveHfToken,
                    onDeleteHfToken = onDeleteHfToken,
                    onProbeLan = onProbeLan,
                    onSaveLanConfig = onSaveLanConfig,
                    fallbackChain = fallbackChain,
                    isTestingCloudEndpoint = isTestingCloudEndpoint,
                    lastCloudTestResult = lastCloudTestResult,
                    onTestCloudEndpoint = onTestCloudEndpoint,
                    onSaveAdvancedOptions = onSaveAdvancedOptions,
                    onAddFallbackNode = onAddFallbackNode,
                    onUpdateFallbackNode = onUpdateFallbackNode,
                    onRemoveFallbackNode = onRemoveFallbackNode,
                    onMoveFallbackNode = onMoveFallbackNode,
                    onToggleFallbackNodeEnabled = onToggleFallbackNodeEnabled,
                    onSaveFallbackNodeApiKey = onSaveFallbackNodeApiKey,
                    onDeleteFallbackNodeApiKey = onDeleteFallbackNodeApiKey,
                    onAddPresetToFallbackChain = onAddPresetToFallbackChain,
                    aiApiProfiles = aiApiProfiles,
                    activeAiProfileId = activeAiProfileId,
                    localPortHits = localPortHits,
                    isScanningLocalPorts = isScanningLocalPorts,
                    onSaveApiProfile = onSaveApiProfile,
                    onApplyApiProfile = onApplyApiProfile,
                    onDeleteApiProfile = onDeleteApiProfile,
                    onSaveSystemPromptOverride = onSaveSystemPromptOverride,
                    onToggleStreamingEnabled = onToggleStreamingEnabled,
                    onSelectFallbackStrategy = onSelectFallbackStrategy,
                    onScanLocalPorts = onScanLocalPorts,
                )
            }

            item(key = "bottom_spacer") { Spacer(Modifier.height(18.dp)) }
        }
    }
}

@Composable
private fun AppliedScriptCard(
    plan: AiPlanResult,
    onRunSuggestion: (String) -> Unit,
) {
    val tokens = PulseForgeTheme.tokens
    Surface(
        color = tokens.surfaceElevated,
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, tokens.accentPrimary.copy(alpha = 0.55f), RoundedCornerShape(14.dp))
            .testTag("ai_last_applied_script_card"),
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = "Dernier script appliqué · ${plan.sourceLabel}",
                style = MaterialTheme.typography.labelMedium,
                color = tokens.accentPrimary,
            )
            Text(plan.summary, style = MaterialTheme.typography.bodySmall, color = tokens.textPrimary)
            if (plan.scriptText.isNotBlank()) {
                Surface(
                    color = tokens.surface,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth().border(1.dp, tokens.border, RoundedCornerShape(10.dp)),
                ) {
                    Text(
                        text = plan.scriptText,
                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                        color = tokens.textSecondary,
                        modifier = Modifier.padding(10.dp),
                    )
                }
            }
            if (plan.suggestions.isNotEmpty()) {
                Text("Suites suggérées (1 tap) :", style = MaterialTheme.typography.labelMedium, color = tokens.accentSecondary)
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                ) {
                    plan.suggestions.forEach { sug ->
                        FilterChip(
                            selected = false,
                            onClick = { onRunSuggestion(sug.prompt) },
                            label = { Text(sug.label, maxLines = 1) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PendingPlanCard(
    plan: AiPlanResult,
    onApply: () -> Unit,
    onDismiss: () -> Unit,
    onOfflineRescue: () -> Unit,
    onRunSuggestion: (String) -> Unit,
) {
    val tokens = PulseForgeTheme.tokens
    val drumSteps = remember(plan) {
        plan.actions.filterIsInstance<AiAction.SetDrumStep>().filter { it.active }.map { it.stepIndex % 16 }.toSet()
    }
    val bassSteps = remember(plan) {
        plan.actions.filterIsInstance<AiAction.SetBassStep>().filter { it.active }.map { it.stepIndex % 16 }.toSet()
    }
    val synthSteps = remember(plan) {
        plan.actions.filterIsInstance<AiAction.SetSynthStep>().filter { it.active }.map { it.stepIndex % 16 }.toSet()
    }

    val hasError = !plan.errorMessage.isNullOrBlank()
    val accent = when {
        hasError -> tokens.accentDanger
        plan.usedFallback -> tokens.accentWarning
        else -> tokens.accentSuccess
    }

    Surface(
        color = tokens.surfaceElevated,
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, accent, RoundedCornerShape(14.dp))
            .testTag("ai_pending_plan_card"),
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Icon(
                    if (hasError || plan.usedFallback) Icons.Filled.Warning else Icons.Filled.Check,
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.size(18.dp),
                )
                Text(
                    text = plan.sourceLabel + (plan.inferenceLatencyMs?.let { ms ->
                        if (ms >= 1000L) String.format(java.util.Locale.FRANCE, " · %.1f s", ms / 1000.0) else " · $ms ms"
                    } ?: ""),
                    style = MaterialTheme.typography.labelMedium,
                    color = accent,
                )
            }
            if (hasError) {
                Text(
                    text = plan.errorMessage.orEmpty(),
                    style = MaterialTheme.typography.bodySmall,
                    color = tokens.accentDanger,
                )
            } else if (!plan.fallbackReason.isNullOrBlank()) {
                Text(
                    text = "Fallback local activé : ${plan.fallbackReason}",
                    style = MaterialTheme.typography.labelSmall,
                    color = tokens.accentWarning,
                )
            }
            Text(plan.summary, style = MaterialTheme.typography.bodyMedium, color = tokens.textPrimary)

            if (!hasError && plan.scriptText.isNotBlank()) {
                Surface(
                    color = tokens.surface,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, tokens.borderBright, RoundedCornerShape(10.dp))
                        .testTag("ai_plan_script_box"),
                ) {
                    Text(
                        text = plan.scriptText,
                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                        color = tokens.textSecondary,
                        modifier = Modifier.padding(10.dp),
                    )
                }
            }

            // Mini-aperçu de partition 16 pas (Batterie / Basse / Synthé)
            if (drumSteps.isNotEmpty() || bassSteps.isNotEmpty() || synthSteps.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    MiniScoreRow("Batt.", drumSteps, tokens.accentPrimary)
                    MiniScoreRow("Basse", bassSteps, tokens.accentSecondary)
                    MiniScoreRow("Synth", synthSteps, tokens.accentSuccess)
                }
            }

            if (plan.actions.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    plan.actions.take(8).forEach { act ->
                        Text("• ${act.label}", style = MaterialTheme.typography.labelSmall, color = tokens.textSecondary)
                    }
                    if (plan.actions.size > 8) {
                        Text("… +${plan.actions.size - 8} autre(s) action(s)", style = MaterialTheme.typography.labelSmall, color = tokens.textMuted)
                    }
                    if (plan.rejectedCount > 0) {
                        Text(
                            "${plan.rejectedCount} action(s) invalide(s) ignorée(s) par sécurité.",
                            style = MaterialTheme.typography.labelSmall,
                            color = tokens.accentDanger,
                        )
                    }
                }
            }

            if (!hasError && plan.suggestions.isNotEmpty()) {
                Text("Propositions IA (1 tap) :", style = MaterialTheme.typography.labelMedium, color = tokens.accentSecondary)
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                ) {
                    plan.suggestions.forEach { sug ->
                        FilterChip(
                            selected = false,
                            onClick = { onRunSuggestion(sug.prompt) },
                            label = { Text(sug.label, maxLines = 1) },
                        )
                    }
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (hasError) {
                    Button(
                        onClick = onOfflineRescue,
                        colors = ButtonDefaults.buttonColors(containerColor = tokens.accentWarning),
                        modifier = Modifier.weight(1f).testTag("ai_offline_rescue_button"),
                    ) {
                        Icon(Icons.Filled.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Secours local", color = tokens.background, fontWeight = FontWeight.Bold)
                    }
                } else {
                    Button(
                        onClick = onApply,
                        enabled = plan.actions.isNotEmpty(),
                        colors = ButtonDefaults.buttonColors(containerColor = tokens.accentSuccess),
                        modifier = Modifier.weight(1f).testTag("ai_apply_plan_button"),
                    ) {
                        Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Appliquer")
                    }
                }
                OutlinedButton(
                    onClick = onDismiss,
                    modifier = Modifier.testTag("ai_dismiss_plan_button"),
                ) {
                    Icon(Icons.Filled.Close, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(if (hasError) "Fermer" else "Ignorer")
                }
            }
        }
    }
}

@Composable
private fun MiniScoreRow(
    label: String,
    activeSteps: Set<Int>,
    activeColor: androidx.compose.ui.graphics.Color,
) {
    val tokens = PulseForgeTheme.tokens
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = tokens.textMuted, modifier = Modifier.width(38.dp))
        for (i in 0 until 16) {
            val on = i in activeSteps
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(10.dp)
                    .background(
                        color = if (on) activeColor else tokens.surface,
                        shape = RoundedCornerShape(2.dp),
                    ),
            )
        }
    }
}
