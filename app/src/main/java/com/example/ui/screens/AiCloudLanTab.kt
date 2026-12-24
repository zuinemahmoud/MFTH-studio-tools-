package com.example.ui.screens

import androidx.compose.foundation.border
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Lan
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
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
import com.example.ai.AiProviderConfig
import com.example.ai.AiProviderType
import com.example.ai.LanProbeResult
import com.example.ai.LocalServerProtocol
import com.example.ui.theme.PulseForgeTheme

private data class CloudEndpointPreset(val label: String, val provider: AiProviderType, val endpoint: String)

private val cloudEndpointPresets = listOf(
    CloudEndpointPreset("OpenAI", AiProviderType.OPENAI_COMPAT, "https://api.openai.com/v1/chat/completions"),
    CloudEndpointPreset("OpenRouter", AiProviderType.OPENAI_COMPAT, "https://openrouter.ai/api/v1/chat/completions"),
    CloudEndpointPreset("Groq", AiProviderType.OPENAI_COMPAT, "https://api.groq.com/openai/v1/chat/completions"),
    CloudEndpointPreset("Mistral", AiProviderType.OPENAI_COMPAT, "https://api.mistral.ai/v1/chat/completions"),
)

@OptIn(ExperimentalLayoutApi::class)
fun LazyListScope.aiCloudLanItems(
    config: AiProviderConfig,
    maskedKey: String?,
    hfTokenMasked: String?,
    lanProbeResult: LanProbeResult?,
    isProbingLan: Boolean,
    onSaveConfig: (AiProviderType, String, String, Boolean) -> Unit,
    onSaveApiKey: (AiProviderType, String) -> Unit,
    onDeleteApiKey: (AiProviderType) -> Unit,
    onSaveHfToken: (String) -> Unit,
    onDeleteHfToken: () -> Unit,
    onProbeLan: (LocalServerProtocol, String) -> Unit,
    onSaveLanConfig: (LocalServerProtocol, String, String, Boolean) -> Unit,
) {
    // 1. Sélecteur unifié de la source IA (Local + LAN + Cloud + Hors ligne)
    item(key = "cloud_provider_card") {
        val tokens = PulseForgeTheme.tokens
        val focusManager = LocalFocusManager.current
        val keyboard = LocalSoftwareKeyboardController.current

        var provider by remember(config.provider) { mutableStateOf(config.provider) }
        var endpoint by remember(config.endpointUrl) { mutableStateOf(config.endpointUrl) }
        var modelId by remember(config.modelId) { mutableStateOf(config.modelId) }
        var autoFallback by remember(config.autoFallback) { mutableStateOf(config.autoFallback) }
        var apiKeyDraft by remember { mutableStateOf("") }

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
                    Text("Source IA active & Cloud BYOK", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                }
                Text(
                    "Choisissez librement entre le LLM embarqué LiteRT-LM, un serveur LAN, un fournisseur cloud (clé chiffrée AES-256-GCM dans Android Keystore) ou le moteur hors ligne instantané.",
                    style = MaterialTheme.typography.bodySmall,
                    color = tokens.textMuted,
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    AiProviderType.entries.forEach { p ->
                        FilterChip(
                            selected = provider == p,
                            onClick = { provider = p },
                            label = { Text(p.label, maxLines = 1) },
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
                                "Aucune clé API requise · Protégé par App Check · Streaming structuré avec bascule auto gemini-4-hydrogen → gemini-3.5-flash-lite.",
                                style = MaterialTheme.typography.bodySmall,
                                color = tokens.textSecondary,
                            )
                        }
                    }
                }

                if (provider == AiProviderType.GEMINI_COMPAT || provider == AiProviderType.OPENAI_COMPAT) {
                    Text(provider.headerHint, style = MaterialTheme.typography.labelSmall, color = tokens.accentSecondary)
                    if (provider == AiProviderType.OPENAI_COMPAT) {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            cloudEndpointPresets.forEach { preset ->
                                FilterChip(
                                    selected = endpoint == preset.endpoint,
                                    onClick = { endpoint = preset.endpoint },
                                    label = { Text(preset.label) },
                                )
                            }
                        }
                    }
                    OutlinedTextField(
                        value = endpoint,
                        onValueChange = { endpoint = it },
                        label = { Text("Endpoint HTTPS complet") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("ai_endpoint_input"),
                    )
                    OutlinedTextField(
                        value = modelId,
                        onValueChange = { modelId = it },
                        label = { Text("ID exact du modèle") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("ai_model_input"),
                    )
                    OutlinedTextField(
                        value = apiKeyDraft,
                        onValueChange = { apiKeyDraft = it },
                        label = { Text(if (maskedKey != null) "Remplacer clé ($maskedKey)" else "Clé API (chiffrée Keystore)") },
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
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("Fallback musical local automatique", style = MaterialTheme.typography.bodySmall)
                    Switch(checked = autoFallback, onCheckedChange = { autoFallback = it })
                }

                Button(
                    onClick = {
                        focusManager.clearFocus(force = true)
                        keyboard?.hide()
                        onSaveConfig(provider, endpoint, modelId, autoFallback)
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
            }
        }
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
                OutlinedButton(
                    onClick = {
                        focusManager.clearFocus(force = true)
                        keyboard?.hide()
                        onProbeLan(protocol, baseUrl)
                    },
                    enabled = baseUrl.isNotBlank() && !isProbingLan,
                    modifier = Modifier.fillMaxWidth().testTag("lan_probe_button"),
                ) {
                    Text(if (isProbingLan) "Test en cours…" else "Tester & lister les modèles")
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
