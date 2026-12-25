package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.border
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Route
import androidx.compose.material.icons.filled.Security
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.example.ai.AiAuthType
import com.example.ai.AiFallbackNode
import com.example.ai.AiProviderType
import com.example.ai.CloudConnectionTestResult
import com.example.ai.CloudEndpointPreset
import com.example.ai.CloudModelDiscovery
import com.example.ui.theme.PulseForgeTheme
import java.util.UUID

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AiFallbackChainCard(
    fallbackChain: List<AiFallbackNode>,
    onAddNode: (AiFallbackNode) -> Unit,
    onUpdateNode: (AiFallbackNode) -> Unit,
    onRemoveNode: (String) -> Unit,
    onMoveNode: (String, Boolean) -> Unit,
    onToggleNodeEnabled: (String) -> Unit,
    onSaveNodeApiKey: (String, String) -> Unit,
    onDeleteNodeApiKey: (String) -> Unit,
    onAddPreset: (CloudEndpointPreset) -> Unit,
    onTestNode: (AiFallbackNode, String) -> Unit,
    isTesting: Boolean = false,
    testResult: CloudConnectionTestResult? = null,
    modifier: Modifier = Modifier,
) {
    val tokens = PulseForgeTheme.tokens
    var showAddDialog by remember { mutableStateOf(false) }
    var expandedNodeId by remember { mutableStateOf<String?>(null) }

    Surface(
        color = tokens.surface,
        shape = RoundedCornerShape(14.dp),
        modifier = modifier
            .fillMaxWidth()
            .border(1.dp, tokens.border, RoundedCornerShape(14.dp)),
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            // En-tête
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(Icons.Filled.Route, contentDescription = null, tint = tokens.accentPrimary)
                    Column {
                        Text(
                            "Chaîne de secours multi-fournisseurs",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                        )
                        val enabledCount = fallbackChain.count { it.enabled }
                        Text(
                            "$enabledCount active(s) sur ${fallbackChain.size} étape(s)",
                            style = MaterialTheme.typography.labelSmall,
                            color = tokens.textMuted,
                        )
                    }
                }
                OutlinedButton(
                    onClick = { showAddDialog = true },
                    modifier = Modifier.testTag("add_fallback_step_button"),
                ) {
                    Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Ajouter")
                }
            }

            Text(
                "En cas d'erreur de quota (429), d'indisponibilité ou d'échec réseau, l'application bascule automatiquement et immédiatement sur l'étape suivante dans l'ordre défini ci-dessous.",
                style = MaterialTheme.typography.bodySmall,
                color = tokens.textMuted,
            )

            if (fallbackChain.isEmpty()) {
                Surface(
                    color = tokens.surfaceElevated,
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            "Aucun relais configuré",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Medium,
                        )
                        Text(
                            "Ajoutez des fournisseurs gratuits (Groq, OpenRouter :free, Cerebras, GitHub Models) ou vos propres endpoints.",
                            style = MaterialTheme.typography.bodySmall,
                            color = tokens.textMuted,
                        )
                        Button(
                            onClick = { showAddDialog = true },
                            modifier = Modifier.padding(top = 4.dp),
                        ) {
                            Text("Ajouter un relais de secours")
                        }
                    }
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    fallbackChain.forEachIndexed { index, node ->
                        FallbackNodeItem(
                            node = node,
                            index = index,
                            totalCount = fallbackChain.size,
                            isExpanded = expandedNodeId == node.id,
                            onToggleExpand = {
                                expandedNodeId = if (expandedNodeId == node.id) null else node.id
                            },
                            onToggleEnabled = { onToggleNodeEnabled(node.id) },
                            onMoveUp = { onMoveNode(node.id, true) },
                            onMoveDown = { onMoveNode(node.id, false) },
                            onDelete = { onRemoveNode(node.id) },
                            onUpdate = onUpdateNode,
                            onSaveApiKey = { rawKey -> onSaveNodeApiKey(node.id, rawKey) },
                            onDeleteApiKey = { onDeleteNodeApiKey(node.id) },
                            onTest = { draftKey -> onTestNode(node, draftKey) },
                            isTesting = isTesting,
                            testResult = testResult,
                        )
                    }
                }
            }
        }
    }

    if (showAddDialog) {
        AddFallbackNodeDialog(
            onDismiss = { showAddDialog = false },
            onAddPreset = { preset ->
                onAddPreset(preset)
                showAddDialog = false
            },
            onAddCustom = { customNode ->
                onAddNode(customNode)
                showAddDialog = false
            },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FallbackNodeItem(
    node: AiFallbackNode,
    index: Int,
    totalCount: Int,
    isExpanded: Boolean,
    onToggleExpand: () -> Unit,
    onToggleEnabled: () -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onDelete: () -> Unit,
    onUpdate: (AiFallbackNode) -> Unit,
    onSaveApiKey: (String) -> Unit,
    onDeleteApiKey: () -> Unit,
    onTest: (String) -> Unit,
    isTesting: Boolean,
    testResult: CloudConnectionTestResult?,
) {
    val tokens = PulseForgeTheme.tokens
    var draftKey by remember { mutableStateOf("") }
    var draftLabel by remember(node.label) { mutableStateOf(node.label) }
    var draftEndpoint by remember(node.endpointUrl) { mutableStateOf(node.endpointUrl) }
    var draftModelId by remember(node.modelId) { mutableStateOf(node.modelId) }
    var draftAuthType by remember(node.authType) { mutableStateOf(node.authType) }
    var draftHeaders by remember(node.customHeadersJson) { mutableStateOf(node.customHeadersJson) }

    Card(
        colors = CardDefaults.cardColors(
            containerColor = if (node.enabled) tokens.surfaceElevated else tokens.surfaceElevated.copy(alpha = 0.5f),
        ),
        shape = RoundedCornerShape(10.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(
                1.dp,
                if (node.enabled) tokens.accentPrimary.copy(alpha = 0.35f) else tokens.border,
                RoundedCornerShape(10.dp),
            ),
    ) {
        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            // Barre compacte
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
                    Switch(
                        checked = node.enabled,
                        onCheckedChange = { onToggleEnabled() },
                        modifier = Modifier.testTag("node_enabled_switch_${node.id}"),
                    )
                    Column {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                "${index + 1}. ${node.label}",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Surface(
                                color = tokens.accentPrimary.copy(alpha = 0.15f),
                                shape = RoundedCornerShape(4.dp),
                            ) {
                                Text(
                                    node.provider.label,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = tokens.accentPrimary,
                                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp),
                                )
                            }
                        }
                        if (node.modelId.isNotBlank()) {
                            Text(
                                node.modelId,
                                style = MaterialTheme.typography.labelSmall,
                                color = tokens.textMuted,
                                maxLines = 1,
                            )
                        }
                    }
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = onMoveUp,
                        enabled = index > 0,
                    ) {
                        Icon(Icons.Filled.ArrowUpward, contentDescription = "Monter", modifier = Modifier.size(18.dp))
                    }
                    IconButton(
                        onClick = onMoveDown,
                        enabled = index < totalCount - 1,
                    ) {
                        Icon(Icons.Filled.ArrowDownward, contentDescription = "Descendre", modifier = Modifier.size(18.dp))
                    }
                    IconButton(onClick = onToggleExpand) {
                        Icon(
                            if (isExpanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                            contentDescription = if (isExpanded) "Réduire" else "Détails",
                        )
                    }
                    IconButton(onClick = onDelete) {
                        Icon(Icons.Filled.Delete, contentDescription = "Supprimer", tint = tokens.accentDanger)
                    }
                }
            }

            // Détails dépliables
            AnimatedVisibility(visible = isExpanded) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedTextField(
                        value = draftLabel,
                        onValueChange = {
                            draftLabel = it
                            onUpdate(node.copy(label = it))
                        },
                        label = { Text("Nom de l'étape") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )

                    OutlinedTextField(
                        value = draftEndpoint,
                        onValueChange = {
                            draftEndpoint = it
                            onUpdate(node.copy(endpointUrl = it))
                        },
                        label = { Text("URL de l'endpoint (ex. https://api.openai.com/v1/chat/completions)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )

                    OutlinedTextField(
                        value = draftModelId,
                        onValueChange = {
                            draftModelId = it
                            onUpdate(node.copy(modelId = it))
                        },
                        label = { Text("Identifiant du modèle") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )

                    // Sélecteur Type d'en-tête d'authentification
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("Format d'authentification :", style = MaterialTheme.typography.labelSmall)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            AiAuthType.entries.forEach { aType ->
                                FilterChip(
                                    selected = draftAuthType == aType,
                                    onClick = {
                                        draftAuthType = aType
                                        onUpdate(node.copy(authType = aType))
                                    },
                                    label = { Text(aType.label) },
                                )
                            }
                        }
                    }

                    // En-têtes personnalisés additionnels
                    OutlinedTextField(
                        value = draftHeaders,
                        onValueChange = {
                            draftHeaders = it
                            onUpdate(node.copy(customHeadersJson = it))
                        },
                        label = { Text("En-têtes HTTP additionnels (JSON ou Clé: Valeur)") },
                        placeholder = { Text("{\"HTTP-Referer\": \"https://pulseforge.studio\"}") },
                        modifier = Modifier.fillMaxWidth(),
                    )

                    // Clé API sécurisée par Keystore
                    Surface(
                        color = tokens.surface,
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(modifier = Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Icon(Icons.Filled.Security, contentDescription = null, tint = tokens.accentSuccess, modifier = Modifier.size(16.dp))
                                Text(
                                    if (node.apiKeyAlias != null) "Clé chiffrée dans Android Keystore" else "Aucune clé enregistrée pour ce nœud",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (node.apiKeyAlias != null) tokens.accentSuccess else tokens.textMuted,
                                )
                            }
                            OutlinedTextField(
                                value = draftKey,
                                onValueChange = { draftKey = it },
                                label = { Text("Nouvelle clé API pour cette étape") },
                                visualTransformation = PasswordVisualTransformation(),
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(
                                    onClick = {
                                        if (draftKey.isNotBlank()) {
                                            onSaveApiKey(draftKey)
                                            draftKey = ""
                                        }
                                    },
                                    enabled = draftKey.isNotBlank(),
                                    modifier = Modifier.weight(1f),
                                ) {
                                    Icon(Icons.Filled.Key, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Enregistrer clé")
                                }
                                if (node.apiKeyAlias != null) {
                                    OutlinedButton(
                                        onClick = onDeleteApiKey,
                                        colors = ButtonDefaults.outlinedButtonColors(contentColor = tokens.accentDanger),
                                    ) {
                                        Text("Effacer")
                                    }
                                }
                            }
                        }
                    }

                    // Bouton de test du nœud
                    OutlinedButton(
                        onClick = { onTest(draftKey) },
                        enabled = !isTesting && (node.endpointUrl.isNotBlank() || node.provider == AiProviderType.GEMINI_COMPAT),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(if (isTesting) "Test HTTPS en cours…" else "Tester la connexion de cette étape")
                    }

                    if (testResult != null) {
                        Text(
                            text = if (testResult.ok) {
                                "Connexion OK (${testResult.statusCode}) · Latence : ${testResult.latencyMs} ms"
                            } else {
                                "Erreur (${testResult.statusCode}) : ${testResult.message}"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = if (testResult.ok) tokens.accentSuccess else tokens.accentDanger,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AddFallbackNodeDialog(
    onDismiss: () -> Unit,
    onAddPreset: (CloudEndpointPreset) -> Unit,
    onAddCustom: (AiFallbackNode) -> Unit,
) {
    val tokens = PulseForgeTheme.tokens
    var selectedFilter by remember { mutableStateOf("free") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Ajouter un relais de secours", style = MaterialTheme.typography.titleMedium) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    "Choisissez un fournisseur gratuit recommandé ou configurez un point d'accès sur mesure :",
                    style = MaterialTheme.typography.bodySmall,
                    color = tokens.textMuted,
                )

                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(
                        selected = selectedFilter == "free",
                        onClick = { selectedFilter = "free" },
                        label = { Text("Sans carte requise") },
                    )
                    FilterChip(
                        selected = selectedFilter == "all",
                        onClick = { selectedFilter = "all" },
                        label = { Text("Tous les presets") },
                    )
                    FilterChip(
                        selected = selectedFilter == "local",
                        onClick = { selectedFilter = "local" },
                        label = { Text("Local / Autre") },
                    )
                }

                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(300.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    when (selectedFilter) {
                        "free" -> {
                            val freePresets = CloudModelDiscovery.presets.filter { it.noCardRequired || it.freeFriendly }
                            items(freePresets, key = { it.id }) { preset ->
                                PresetItemRow(preset = preset, onSelect = { onAddPreset(preset) })
                            }
                        }
                        "all" -> {
                            items(CloudModelDiscovery.presets, key = { it.id }) { preset ->
                                PresetItemRow(preset = preset, onSelect = { onAddPreset(preset) })
                            }
                        }
                        "local" -> {
                            item {
                                Surface(
                                    color = tokens.surfaceElevated,
                                    shape = RoundedCornerShape(8.dp),
                                    modifier = Modifier.fillMaxWidth(),
                                    onClick = {
                                        onAddCustom(
                                            AiFallbackNode(
                                                id = UUID.randomUUID().toString(),
                                                label = "Secours Musical Hors-Ligne",
                                                provider = AiProviderType.OFFLINE_ONLY,
                                                endpointUrl = "",
                                                modelId = "offline-musical-rules",
                                                enabled = true,
                                            ),
                                        )
                                    },
                                ) {
                                    Column(modifier = Modifier.padding(10.dp)) {
                                        Text("Secours musical hors-ligne instantané", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                                        Text("Règles compositionnelles locales sans réseau, zéro échec garanti.", style = MaterialTheme.typography.bodySmall, color = tokens.textMuted)
                                    }
                                }
                            }
                            item {
                                Surface(
                                    color = tokens.surfaceElevated,
                                    shape = RoundedCornerShape(8.dp),
                                    modifier = Modifier.fillMaxWidth(),
                                    onClick = {
                                        onAddCustom(
                                            AiFallbackNode(
                                                id = UUID.randomUUID().toString(),
                                                label = "Serveur LAN (Ollama/LM Studio)",
                                                provider = AiProviderType.LAN_SERVER,
                                                endpointUrl = "http://192.168.1.10:11434",
                                                modelId = "qwen2.5:0.5b",
                                                enabled = true,
                                            ),
                                        )
                                    },
                                ) {
                                    Column(modifier = Modifier.padding(10.dp)) {
                                        Text("Serveur LAN local (Ollama / LM Studio)", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                                        Text("Hébergé sur PC/Mac sur votre réseau Wi-Fi local.", style = MaterialTheme.typography.bodySmall, color = tokens.textMuted)
                                    }
                                }
                            }
                            item {
                                Surface(
                                    color = tokens.surfaceElevated,
                                    shape = RoundedCornerShape(8.dp),
                                    modifier = Modifier.fillMaxWidth(),
                                    onClick = {
                                        onAddCustom(
                                            AiFallbackNode(
                                                id = UUID.randomUUID().toString(),
                                                label = "Modèle LiteRT-LM sur l'appareil",
                                                provider = AiProviderType.LOCAL_RUNTIME,
                                                endpointUrl = "",
                                                modelId = "litert-on-device",
                                                enabled = true,
                                            ),
                                        )
                                    },
                                ) {
                                    Column(modifier = Modifier.padding(10.dp)) {
                                        Text("Modèle LiteRT-LM on-device", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                                        Text("Exécution NPU/GPU locale sur le téléphone.", style = MaterialTheme.typography.bodySmall, color = tokens.textMuted)
                                    }
                                }
                            }
                            item {
                                Surface(
                                    color = tokens.surfaceElevated,
                                    shape = RoundedCornerShape(8.dp),
                                    modifier = Modifier.fillMaxWidth(),
                                    onClick = {
                                        onAddCustom(
                                            AiFallbackNode(
                                                id = UUID.randomUUID().toString(),
                                                label = "Endpoint OpenAI Custom",
                                                provider = AiProviderType.OPENAI_COMPAT,
                                                endpointUrl = "https://api.openai.com/v1/chat/completions",
                                                modelId = "gpt-4o-mini",
                                                enabled = true,
                                            ),
                                        )
                                    },
                                ) {
                                    Column(modifier = Modifier.padding(10.dp)) {
                                        Text("Endpoint personnalisé OpenAI-compatible", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                                        Text("VLLM, FastChat, Azure, Cloudflare Workers AI ou tout serveur tiers.", style = MaterialTheme.typography.bodySmall, color = tokens.textMuted)
                                    }
                                }
                            }
                        }
                    }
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

@Composable
private fun PresetItemRow(
    preset: CloudEndpointPreset,
    onSelect: () -> Unit,
) {
    val tokens = PulseForgeTheme.tokens
    Surface(
        color = tokens.surfaceElevated,
        shape = RoundedCornerShape(8.dp),
        modifier = Modifier.fillMaxWidth(),
        onClick = onSelect,
    ) {
        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(preset.label, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                if (preset.noCardRequired) {
                    Surface(
                        color = tokens.accentSuccess.copy(alpha = 0.15f),
                        shape = RoundedCornerShape(4.dp),
                    ) {
                        Text(
                            "0 € / Sans carte",
                            style = MaterialTheme.typography.labelSmall,
                            color = tokens.accentSuccess,
                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp),
                        )
                    }
                }
            }
            Text(preset.hint, style = MaterialTheme.typography.bodySmall, color = tokens.textMuted)
            Text(preset.defaultModel, style = MaterialTheme.typography.labelSmall, color = tokens.accentPrimary)
        }
    }
}
