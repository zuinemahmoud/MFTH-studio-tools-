package com.example.ui.screens

import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Lan
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Radar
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
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.example.ai.AiApiProfile
import com.example.ai.AiAuthType
import com.example.ai.AiFallbackNode
import com.example.ai.AiFallbackStrategy
import com.example.ai.AiProviderConfig
import com.example.ai.AiProviderType
import com.example.ai.CloudConnectionTestResult
import com.example.ai.CloudEndpointPreset
import com.example.ai.CloudModelDiscovery
import com.example.ai.DiscoveredCloudModel
import com.example.ai.LanAiEngine
import com.example.ai.LanProbeResult
import com.example.ai.LocalServerProtocol
import com.example.ai.SystemPromptTemplate
import com.example.ui.theme.PulseForgeTheme

@OptIn(ExperimentalLayoutApi::class)
fun LazyListScope.aiCloudLanItems(
    config: AiProviderConfig,
    maskedKey: String?,
    hfTokenMasked: String?,
    discoveredCloudModels: List<DiscoveredCloudModel>,
    isDiscoveringCloudModels: Boolean,
    cloudDiscoveryInfo: String?,
    cloudDiscoveryError: String?,
    freeCloudModelsOnly: Boolean,
    lanProbeResult: LanProbeResult?,
    isProbingLan: Boolean,
    onToggleFreeCloudModelsOnly: (Boolean) -> Unit,
    onDiscoverCloudModels: (AiProviderType, String, String) -> Unit,
    onSaveConfig: (AiProviderType, String, String, Boolean) -> Unit,
    onSaveApiKey: (AiProviderType, String) -> Unit,
    onDeleteApiKey: (AiProviderType) -> Unit,
    onSaveHfToken: (String) -> Unit,
    onDeleteHfToken: () -> Unit,
    onProbeLan: (LocalServerProtocol, String) -> Unit,
    onSaveLanConfig: (LocalServerProtocol, String, String, Boolean) -> Unit,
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
) {
    // 1. Sélecteur unifié de la source IA + API Custom avec découverte & filtre gratuit
    item(key = "cloud_provider_card") {
        val tokens = PulseForgeTheme.tokens
        val focusManager = LocalFocusManager.current
        val keyboard = LocalSoftwareKeyboardController.current

        var provider by remember(config.provider) { mutableStateOf(config.provider) }
        var endpoint by remember(config.endpointUrl) { mutableStateOf(config.endpointUrl) }
        var modelId by remember(config.modelId) { mutableStateOf(config.modelId) }
        var autoFallback by remember(config.autoFallback) { mutableStateOf(config.autoFallback) }
        var apiKeyDraft by remember { mutableStateOf("") }
        var modelFilterQuery by remember { mutableStateOf("") }
        var profileNameDraft by remember { mutableStateOf("") }
        var systemPromptDraft by remember(config.systemPromptOverride) { mutableStateOf(config.systemPromptOverride) }

        var showAdvanced by remember { mutableStateOf(false) }
        var authType by remember(config.authType) { mutableStateOf(config.authType) }
        var customHeaders by remember(config.customHeadersJson) { mutableStateOf(config.customHeadersJson) }
        var temperature by remember(config.temperature) { mutableStateOf(config.temperature) }
        var maxTokens by remember(config.maxTokens) { mutableStateOf(config.maxTokens) }
        var useJsonFormat by remember(config.useJsonResponseFormat) { mutableStateOf(config.useJsonResponseFormat) }

        Surface(
            color = tokens.surfaceElevated,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, tokens.accentPrimary.copy(alpha = 0.45f), RoundedCornerShape(14.dp)),
        ) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Filled.Cloud, contentDescription = null, tint = tokens.accentPrimary)
                    Text("API Personnalisée, Modèles Gratuits & Fallback", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                }
                Text(
                    "Connectez n'importe quelle API personnalisée (OpenRouter :free, Groq, Cerebras, Gemini, Mistral, proxy HTTPS) ou restez 100% gratuit hors ligne / sur l'appareil.",
                    style = MaterialTheme.typography.bodySmall,
                    color = tokens.textMuted,
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    AiProviderType.entries.forEach { p ->
                        FilterChip(
                            selected = provider == p,
                            onClick = { provider = p },
                            label = { Text(p.label, maxLines = 1) },
                            modifier = Modifier.testTag("ai_provider_${p.id}"),
                        )
                    }
                }

                if (provider == AiProviderType.FIREBASE_GEMINI) {
                    Surface(
                        color = tokens.surface,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, tokens.accentSuccess.copy(alpha = 0.45f), RoundedCornerShape(10.dp)),
                    ) {
                        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                "Gemini intégré via Firebase AI Logic",
                                style = MaterialTheme.typography.labelLarge,
                                color = tokens.accentSuccess,
                            )
                            Text(
                                "Aucune clé API requise · Protégé par App Check · Streaming structuré avec bascule auto.",
                                style = MaterialTheme.typography.bodySmall,
                                color = tokens.textSecondary,
                            )
                        }
                    }
                }

                if (provider == AiProviderType.GEMINI_COMPAT || provider == AiProviderType.OPENAI_COMPAT) {
                    Text(
                        "Préréglages accessibles à 0 € (tapez pour préremplir endpoint + modèle) :",
                        style = MaterialTheme.typography.labelSmall,
                        color = tokens.accentSecondary,
                    )
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                    ) {
                        CloudModelDiscovery.presets
                            .filter { preset ->
                                provider == AiProviderType.OPENAI_COMPAT || preset.provider == provider
                            }
                            .forEach { preset ->
                                FilterChip(
                                    selected = endpoint.trim().startsWith(preset.endpoint.substringBefore("/chat/completions").substringBefore("/models")),
                                    onClick = {
                                        provider = preset.provider
                                        endpoint = preset.endpoint
                                        if (modelId.isBlank() || CloudModelDiscovery.presets.any { it.defaultModel == modelId }) {
                                            modelId = preset.defaultModel
                                        }
                                    },
                                    label = { Text(preset.label, maxLines = 1) },
                                    modifier = Modifier.testTag("ai_preset_${preset.id}"),
                                )
                            }
                    }

                    OutlinedTextField(
                        value = endpoint,
                        onValueChange = { endpoint = it },
                        label = { Text("Endpoint HTTPS personnalisé (ex. https://openrouter.ai/api/v1)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("ai_endpoint_input"),
                    )

                    // Découverte automatique /models + filtre Gratuit
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        OutlinedButton(
                            onClick = {
                                focusManager.clearFocus(force = true)
                                keyboard?.hide()
                                onDiscoverCloudModels(provider, endpoint, apiKeyDraft)
                            },
                            enabled = endpoint.isNotBlank() && !isDiscoveringCloudModels,
                            modifier = Modifier.weight(1f).testTag("ai_discover_models_button"),
                        ) {
                            Icon(Icons.Filled.Search, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(if (isDiscoveringCloudModels) "Découverte…" else "Découvrir les modèles")
                        }
                    }

                    if (isDiscoveringCloudModels) {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    }

                    cloudDiscoveryError?.let { err ->
                        Text(err, style = MaterialTheme.typography.labelSmall, color = tokens.accentDanger)
                    }
                    cloudDiscoveryInfo?.let { info ->
                        Text(info, style = MaterialTheme.typography.labelSmall, color = tokens.accentSuccess)
                    }

                    if (discoveredCloudModels.isNotEmpty()) {
                        Surface(
                            color = tokens.surface,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .border(1.dp, tokens.borderBright, RoundedCornerShape(10.dp)),
                        ) {
                            Column(
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier.padding(10.dp),
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Text(
                                        text = "Modèles gratuits uniquement (0 $)",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = tokens.accentSuccess,
                                    )
                                    Switch(
                                        checked = freeCloudModelsOnly,
                                        onCheckedChange = onToggleFreeCloudModelsOnly,
                                        modifier = Modifier.testTag("ai_free_models_filter_switch"),
                                    )
                                }
                                OutlinedTextField(
                                    value = modelFilterQuery,
                                    onValueChange = { modelFilterQuery = it },
                                    label = { Text("Filtrer par nom (gemma, llama, qwen…)") },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth(),
                                )
                                val q = modelFilterQuery.trim().lowercase()
                                val visibleModels = discoveredCloudModels
                                    .filter { !freeCloudModelsOnly || it.isFree }
                                    .filter { q.isEmpty() || it.id.lowercase().contains(q) || it.displayName.lowercase().contains(q) }
                                    .take(24)

                                if (visibleModels.isEmpty()) {
                                    Text(
                                        "Aucun modèle gratuit trouvé avec ce filtre — décochez « gratuits uniquement » ou changez de filtre.",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = tokens.textMuted,
                                    )
                                } else {
                                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        visibleModels.forEach { m ->
                                            val tag = if (m.isFree) "GRATUIT · " else ""
                                            FilterChip(
                                                selected = modelId == m.id,
                                                onClick = { modelId = m.id },
                                                label = { Text("$tag${m.id}", maxLines = 1) },
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    OutlinedTextField(
                        value = modelId,
                        onValueChange = { modelId = it },
                        label = { Text("ID exact du modèle (ex. google/gemma-3-27b-it:free)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("ai_model_input"),
                    )
                    OutlinedTextField(
                        value = apiKeyDraft,
                        onValueChange = { apiKeyDraft = it },
                        label = { Text(if (maskedKey != null) "Remplacer clé ($maskedKey)" else "Clé API (chiffrée Keystore · optionnelle pour découverte)") },
                        leadingIcon = { Icon(Icons.Filled.Key, contentDescription = null) },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("ai_key_input"),
                    )
                    if (maskedKey != null) {
                        OutlinedButton(
                            onClick = { onDeleteApiKey(provider) },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Icon(Icons.Filled.Delete, contentDescription = null, tint = tokens.accentDanger, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Supprimer la clé ($maskedKey)", color = tokens.accentDanger)
                        }
                    }

                    // Options avancées OpenAI & Custom
                    OutlinedButton(
                        onClick = { showAdvanced = !showAdvanced },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(if (showAdvanced) "Masquer options avancées (Auth, Headers, T°)" else "Options avancées OpenAI (Auth, Headers, T°)")
                    }

                    if (showAdvanced) {
                        Surface(
                            color = tokens.surface,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth().border(1.dp, tokens.border, RoundedCornerShape(10.dp)),
                        ) {
                            Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("En-tête d'authentification :", style = MaterialTheme.typography.labelSmall)
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    AiAuthType.entries.forEach { at ->
                                        FilterChip(
                                            selected = authType == at,
                                            onClick = { authType = at },
                                            label = { Text(at.label) },
                                        )
                                    }
                                }

                                OutlinedTextField(
                                    value = customHeaders,
                                    onValueChange = { customHeaders = it },
                                    label = { Text("En-têtes HTTP (JSON ou Clé: Valeur)") },
                                    placeholder = { Text("{\"HTTP-Referer\": \"https://pulseforge.studio\"}") },
                                    modifier = Modifier.fillMaxWidth(),
                                )

                                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        modifier = Modifier.fillMaxWidth(),
                                    ) {
                                        Text("Température créative", style = MaterialTheme.typography.labelSmall)
                                        Text(String.format(java.util.Locale.US, "%.2f", temperature), style = MaterialTheme.typography.labelSmall, color = tokens.accentPrimary)
                                    }
                                    Slider(
                                        value = temperature,
                                        onValueChange = { temperature = it },
                                        valueRange = 0.0f..1.5f,
                                    )
                                }

                                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        modifier = Modifier.fillMaxWidth(),
                                    ) {
                                        Text("Tokens maximum", style = MaterialTheme.typography.labelSmall)
                                        Text("$maxTokens", style = MaterialTheme.typography.labelSmall, color = tokens.accentPrimary)
                                    }
                                    Slider(
                                        value = maxTokens.toFloat(),
                                        onValueChange = { maxTokens = it.toInt() },
                                        valueRange = 256f..4096f,
                                        steps = 15,
                                    )
                                }

                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text("Mode JSON strict (response_format)", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold)
                                        Text("Compatible OpenAI/Groq/OpenRouter. Rebascule automatiquement si non supporté.", style = MaterialTheme.typography.labelSmall, color = tokens.textMuted)
                                    }
                                    Switch(checked = useJsonFormat, onCheckedChange = { useJsonFormat = it })
                                }
                            }
                        }
                    }

                    // Bouton Test de connexion HTTPS direct
                    OutlinedButton(
                        onClick = {
                            focusManager.clearFocus(force = true)
                            keyboard?.hide()
                            onTestCloudEndpoint(provider, endpoint, modelId, apiKeyDraft, authType, customHeaders)
                        },
                        enabled = !isTestingCloudEndpoint && endpoint.isNotBlank(),
                        modifier = Modifier.fillMaxWidth().testTag("ai_test_cloud_connection_button"),
                    ) {
                        Text(if (isTestingCloudEndpoint) "Test en cours…" else "Tester la connexion HTTPS")
                    }

                    if (lastCloudTestResult != null) {
                        Text(
                            text = if (lastCloudTestResult.ok) {
                                "Connexion établie (${lastCloudTestResult.statusCode}) · Latence : ${lastCloudTestResult.latencyMs} ms"
                            } else {
                                "Erreur (${lastCloudTestResult.statusCode}) : ${lastCloudTestResult.message}"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = if (lastCloudTestResult.ok) tokens.accentSuccess else tokens.accentDanger,
                        )
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Chaîne de Fallback automatique", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
                        Text(
                            "Si l'API échoue (quota, hors-ligne), bascule vers le LLM local ou le compositeur gratuit hors ligne.",
                            style = MaterialTheme.typography.labelSmall,
                            color = tokens.textMuted,
                        )
                    }
                    Switch(checked = autoFallback, onCheckedChange = { autoFallback = it })
                }

                // Stratégie de priorité Fallback (Chaîne ordonnée / Local d'abord / Cloud d'abord)
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Priorité de bascule :", style = MaterialTheme.typography.labelSmall, color = tokens.textSecondary)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        AiFallbackStrategy.entries.forEach { st ->
                            FilterChip(
                                selected = config.fallbackStrategy == st,
                                onClick = { onSelectFallbackStrategy(st) },
                                label = { Text(st.label) },
                                modifier = Modifier.testTag("ai_strategy_${st.id}"),
                            )
                        }
                    }
                    Text(
                        text = config.fallbackStrategy.hint,
                        style = MaterialTheme.typography.labelSmall,
                        color = tokens.textMuted,
                    )
                }

                // Streaming SSE temps réel
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Streaming SSE temps réel (Cloud)", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
                        Text(
                            "Affiche la partition au fil de la génération sur OpenAI/OpenRouter/Groq (repli auto si refusé).",
                            style = MaterialTheme.typography.labelSmall,
                            color = tokens.textMuted,
                        )
                    }
                    Switch(
                        checked = config.streamingEnabled,
                        onCheckedChange = onToggleStreamingEnabled,
                        modifier = Modifier.testTag("ai_streaming_switch"),
                    )
                }

                Button(
                    onClick = {
                        focusManager.clearFocus(force = true)
                        keyboard?.hide()
                        onSaveConfig(provider, endpoint, modelId, autoFallback)
                        onSaveAdvancedOptions(authType, customHeaders, temperature, maxTokens, useJsonFormat)
                        if (provider in setOf(AiProviderType.GEMINI_COMPAT, AiProviderType.OPENAI_COMPAT) && apiKeyDraft.isNotBlank()) {
                            onSaveApiKey(provider, apiKeyDraft)
                            apiKeyDraft = ""
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = tokens.accentPrimary),
                    modifier = Modifier.fillMaxWidth().testTag("ai_save_cloud_button"),
                ) {
                    Text("Enregistrer & activer")
                }

                // Multi-profils API nommés (sans clés en clair)
                Surface(
                    color = tokens.surface,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, tokens.border, RoundedCornerShape(10.dp)),
                ) {
                    Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Icon(Icons.Filled.BookmarkAdd, contentDescription = null, tint = tokens.accentSecondary, modifier = Modifier.size(16.dp))
                            Text("Profils API enregistrés (${aiApiProfiles.size})", style = MaterialTheme.typography.labelLarge)
                        }
                        if (aiApiProfiles.isNotEmpty()) {
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                aiApiProfiles.forEach { prof ->
                                    val selected = prof.id == activeAiProfileId
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        FilterChip(
                                            selected = selected,
                                            onClick = { onApplyApiProfile(prof) },
                                            label = { Text(prof.name, maxLines = 1) },
                                            modifier = Modifier.testTag("ai_profile_chip_${prof.id}"),
                                        )
                                        IconButton(onClick = { onDeleteApiProfile(prof.id) }) {
                                            Icon(
                                                Icons.Filled.Delete,
                                                contentDescription = "Supprimer le profil ${prof.name}",
                                                tint = tokens.accentDanger,
                                                modifier = Modifier.size(16.dp),
                                            )
                                        }
                                    }
                                }
                            }
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            OutlinedTextField(
                                value = profileNameDraft,
                                onValueChange = { profileNameDraft = it },
                                label = { Text("Nom du profil (ex. Groq Free)") },
                                singleLine = true,
                                modifier = Modifier.weight(1f).testTag("ai_profile_name_input"),
                            )
                            OutlinedButton(
                                onClick = {
                                    focusManager.clearFocus(force = true)
                                    keyboard?.hide()
                                    onSaveApiProfile(
                                        profileNameDraft,
                                        provider,
                                        endpoint,
                                        modelId,
                                        authType,
                                        customHeaders,
                                        temperature,
                                        maxTokens,
                                        useJsonFormat,
                                    )
                                    profileNameDraft = ""
                                },
                                modifier = Modifier.testTag("ai_profile_save_button"),
                            ) {
                                Text("Mémoriser")
                            }
                        }
                    }
                }
            }
        }
    }

    // Directives système IA personnalisables + modèles d'instructions
    item(key = "ai_system_prompt_card") {
        val tokens = PulseForgeTheme.tokens
        val focusManager = LocalFocusManager.current
        val keyboard = LocalSoftwareKeyboardController.current
        var promptDraft by remember(config.systemPromptOverride) { mutableStateOf(config.systemPromptOverride) }

        Surface(
            color = tokens.surface,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, tokens.border, RoundedCornerShape(14.dp)),
        ) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Directives artistiques IA (Prompt système)", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                Text(
                    "Personnalisez le style global suivi par l'IA (Compositeur, Ingé Mix, Live DJ ou texte libre).",
                    style = MaterialTheme.typography.bodySmall,
                    color = tokens.textMuted,
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    SystemPromptTemplate.entries.forEach { tpl ->
                        FilterChip(
                            selected = promptDraft.trim() == tpl.instruction.trim(),
                            onClick = {
                                promptDraft = tpl.instruction
                                onSaveSystemPromptOverride(tpl.instruction)
                            },
                            label = { Text(tpl.label) },
                            modifier = Modifier.testTag("ai_sys_tpl_${tpl.id}"),
                        )
                    }
                }
                OutlinedTextField(
                    value = promptDraft,
                    onValueChange = { promptDraft = it },
                    label = { Text("Instructions complémentaires (max 800 car.)") },
                    minLines = 2,
                    maxLines = 4,
                    modifier = Modifier.fillMaxWidth().testTag("ai_sys_prompt_input"),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(
                        onClick = {
                            focusManager.clearFocus(force = true)
                            keyboard?.hide()
                            onSaveSystemPromptOverride(promptDraft)
                        },
                        modifier = Modifier.weight(1f).testTag("ai_sys_prompt_save"),
                    ) {
                        Text("Appliquer directives")
                    }
                    if (promptDraft.isNotBlank()) {
                        TextButton(
                            onClick = {
                                promptDraft = ""
                                onSaveSystemPromptOverride("")
                            },
                        ) {
                            Text("Réinitialiser", color = tokens.accentDanger)
                        }
                    }
                }
            }
        }
    }

    // Chaîne de relais personnalisée & dynamique
    item(key = "ai_fallback_chain_card") {
        AiFallbackChainCard(
            fallbackChain = fallbackChain,
            onAddNode = onAddFallbackNode,
            onUpdateNode = onUpdateFallbackNode,
            onRemoveNode = onRemoveFallbackNode,
            onMoveNode = onMoveFallbackNode,
            onToggleNodeEnabled = onToggleFallbackNodeEnabled,
            onSaveNodeApiKey = onSaveFallbackNodeApiKey,
            onDeleteNodeApiKey = onDeleteFallbackNodeApiKey,
            onAddPreset = onAddPresetToFallbackChain,
            onTestNode = { node, key ->
                onTestCloudEndpoint(
                    node.provider,
                    node.endpointUrl,
                    node.modelId,
                    key,
                    node.authType,
                    node.customHeadersJson,
                )
            },
            isTesting = isTestingCloudEndpoint,
            testResult = lastCloudTestResult,
        )
    }

    // 2. Coffre-fort Jeton Hugging Face (optionnel pour dépôts restreints ex. Gemma 3 / Llama 3.2)
    item(key = "hf_token_card") {
        val tokens = PulseForgeTheme.tokens
        val focusManager = LocalFocusManager.current
        val keyboard = LocalSoftwareKeyboardController.current
        var tokenDraft by remember { mutableStateOf("") }

        Surface(
            color = tokens.surface,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, tokens.border, RoundedCornerShape(14.dp)),
        ) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Filled.Lock, contentDescription = null, tint = tokens.accentSecondary)
                    Text("Jeton Hugging Face (optionnel)", style = MaterialTheme.typography.titleSmall)
                }
                Text(
                    "Uniquement requis pour télécharger les modèles restreints (icône cadenas, ex. Gemma 3 1B ou Llama 3.2). Chiffré dans Android Keystore.",
                    style = MaterialTheme.typography.bodySmall,
                    color = tokens.textMuted,
                )
                OutlinedTextField(
                    value = tokenDraft,
                    onValueChange = { tokenDraft = it },
                    label = { Text(if (hfTokenMasked != null) "Remplacer jeton ($hfTokenMasked)" else "hf_…") },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = {
                            focusManager.clearFocus(force = true)
                            keyboard?.hide()
                            if (tokenDraft.isNotBlank()) {
                                onSaveHfToken(tokenDraft)
                                tokenDraft = ""
                            }
                        },
                        enabled = tokenDraft.isNotBlank(),
                        modifier = Modifier.weight(1f),
                    ) {
                        Text("Enregistrer jeton")
                    }
                    if (hfTokenMasked != null) {
                        OutlinedButton(onClick = onDeleteHfToken) {
                            Text("Effacer", color = tokens.accentDanger)
                        }
                    }
                }
            }
        }
    }

    // 3. Serveur LLM LAN (Ollama, LM Studio, llama.cpp pour GGUF)
    item(key = "lan_inline_card") {
        val tokens = PulseForgeTheme.tokens
        val focusManager = LocalFocusManager.current
        val keyboard = LocalSoftwareKeyboardController.current

        var protocol by remember(config.lanConfig.protocol) { mutableStateOf(config.lanConfig.protocol) }
        var baseUrl by remember(config.lanConfig.baseUrl) { mutableStateOf(config.lanConfig.baseUrl) }
        var modelId by remember(config.lanConfig.modelId) { mutableStateOf(config.lanConfig.modelId) }
        var activateNow by remember { mutableStateOf(true) }

        Surface(
            color = tokens.surface,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, tokens.border, RoundedCornerShape(14.dp)),
        ) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Filled.Lan, contentDescription = null, tint = tokens.accentSecondary)
                    Text("Serveur LLM local (LAN / GGUF)", style = MaterialTheme.typography.titleSmall)
                }
                Text(
                    "Utilisez Ollama, LM Studio ou llama.cpp (pour vos modèles .gguf) sur votre réseau local. HTTPS recommandé sous Android 9+.",
                    style = MaterialTheme.typography.bodySmall,
                    color = tokens.textMuted,
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    LocalServerProtocol.entries.forEach { p ->
                        FilterChip(
                            selected = protocol == p,
                            onClick = { protocol = p },
                            label = { Text(p.label) },
                        )
                    }
                }
                OutlinedTextField(
                    value = baseUrl,
                    onValueChange = { baseUrl = it },
                    label = { Text("URL de base (ex. https://pc-studio.local:11434)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("lan_url_input"),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(
                        onClick = {
                            focusManager.clearFocus(force = true)
                            keyboard?.hide()
                            onProbeLan(protocol, baseUrl)
                        },
                        enabled = baseUrl.isNotBlank() && !isProbingLan,
                        modifier = Modifier.weight(1f).testTag("lan_probe_button"),
                    ) {
                        Text(if (isProbingLan) "Test…" else "Tester & lister")
                    }
                    OutlinedButton(
                        onClick = {
                            focusManager.clearFocus(force = true)
                            keyboard?.hide()
                            onScanLocalPorts()
                        },
                        enabled = !isScanningLocalPorts,
                        modifier = Modifier.testTag("lan_scan_ports_button"),
                    ) {
                        Icon(Icons.Filled.Radar, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(if (isScanningLocalPorts) "Scan…" else "Scanner 127.0.0.1")
                    }
                }
                if (isScanningLocalPorts) {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }
                if (localPortHits.isNotEmpty()) {
                    Text("Serveurs détectés sur l'appareil :", style = MaterialTheme.typography.labelSmall, color = tokens.accentSuccess)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        localPortHits.forEach { hit ->
                            FilterChip(
                                selected = baseUrl.trim().trimEnd('/') == hit.baseUrl,
                                onClick = {
                                    protocol = hit.protocol
                                    baseUrl = hit.baseUrl
                                    if (hit.models.isNotEmpty()) modelId = hit.models.first()
                                },
                                label = { Text(":${hit.port} ${hit.protocol.label} (${hit.models.size} mod.)") },
                            )
                        }
                    }
                }
                if (lanProbeResult != null) {
                    if (lanProbeResult.reachable) {
                        Text(
                            "En ligne (${lanProbeResult.latencyMs} ms) — ${lanProbeResult.discoveredModels.size} modèle(s)",
                            style = MaterialTheme.typography.labelSmall,
                            color = tokens.accentSuccess,
                        )
                        if (lanProbeResult.discoveredModels.isNotEmpty()) {
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                lanProbeResult.discoveredModels.forEach { m ->
                                    FilterChip(
                                        selected = modelId == m,
                                        onClick = { modelId = m },
                                        label = { Text(m, maxLines = 1) },
                                    )
                                }
                            }
                        }
                    } else {
                        Text(
                            lanProbeResult.errorMessage ?: "Serveur inaccessible.",
                            style = MaterialTheme.typography.labelSmall,
                            color = tokens.accentDanger,
                        )
                    }
                }
                OutlinedTextField(
                    value = modelId,
                    onValueChange = { modelId = it },
                    label = { Text("Modèle LAN sélectionné") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("lan_model_input"),
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("Activer comme source IA", style = MaterialTheme.typography.bodySmall)
                    Switch(checked = activateNow, onCheckedChange = { activateNow = it })
                }
                Button(
                    onClick = {
                        focusManager.clearFocus(force = true)
                        keyboard?.hide()
                        onSaveLanConfig(protocol, baseUrl, modelId, activateNow)
                    },
                    enabled = baseUrl.isNotBlank(),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("Enregistrer serveur LAN")
                }
            }
        }
    }
}
