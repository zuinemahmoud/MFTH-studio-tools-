package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.ai.AiActionCategory
import com.example.ai.AiControlMode
import com.example.ai.AiPlanResult
import com.example.ai.AiProviderConfig
import com.example.ai.AiQuickAction
import com.example.ai.AiQuickActionsCatalog
import com.example.ui.theme.PulseForgeTheme

/**
 * Feuille modale flottante « Assistant IA rapide » accessible depuis n'importe quel écran :
 * - Sélecteur des 3 modes (Manuel / Assisté / Automatique)
 * - Prompt libre & « Idées IA » basées sur le contexte + bibliothèque
 * - Actions IA par défaut filtrables par catégorie (1 clic)
 * - Aperçu du script musical, propositions de suite cliquables et validation / annulation
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AiQuickSheet(
    config: AiProviderConfig,
    controlMode: AiControlMode,
    isBusy: Boolean,
    autoApply: Boolean,
    canUndo: Boolean,
    streamingPreview: String,
    pendingPlan: AiPlanResult?,
    lastAppliedPlan: AiPlanResult? = null,
    onSelectControlMode: (AiControlMode) -> Unit,
    onToggleAutoApply: (Boolean) -> Unit,
    onSendPrompt: (String) -> Unit,
    onRequestPropositions: () -> Unit,
    onTriggerQuickAction: (AiQuickAction) -> Unit,
    onCancelGeneration: () -> Unit,
    onApplyPendingPlan: () -> Unit,
    onDismissPendingPlan: () -> Unit,
    onUndo: () -> Unit,
    onOpenFullAiStudio: () -> Unit,
    onDismiss: () -> Unit,
    onOfflineRescue: () -> Unit = {},
    activeDestinationLabel: String? = null,
    initialCategory: AiActionCategory = AiActionCategory.ALL,
) {
    val tokens = PulseForgeTheme.tokens
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var promptText by remember { mutableStateOf("") }
    var selectedCategory by remember(initialCategory) { mutableStateOf(initialCategory) }
    val filteredActions = remember(selectedCategory) {
        AiQuickActionsCatalog.filterByCategory(selectedCategory)
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = tokens.surface,
        contentColor = tokens.textPrimary,
        modifier = Modifier.testTag("ai_quick_sheet"),
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp),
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
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(
                        imageVector = Icons.Filled.AutoAwesome,
                        contentDescription = null,
                        tint = tokens.accentSecondary,
                    )
                    Column {
                        Text(
                            text = "Assistant IA rapide",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = tokens.textPrimary,
                        )
                        Text(
                            text = buildString {
                                append(config.provider.label)
                                append(" · ")
                                append(controlMode.label)
                                if (!activeDestinationLabel.isNullOrBlank()) {
                                    append(" · ")
                                    append(activeDestinationLabel)
                                }
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = tokens.accentPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                TextButton(
                    onClick = {
                        onDismiss()
                        onOpenFullAiStudio()
                    },
                    modifier = Modifier.testTag("ai_quick_open_full"),
                ) {
                    Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Studio IA")
                }
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Filled.Close, contentDescription = "Fermer", tint = tokens.textMuted)
                }
            }

            // Sélecteur Manuel / Assisté / Automatique
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
            ) {
                AiControlMode.entries.forEach { mode ->
                    FilterChip(
                        selected = controlMode == mode,
                        onClick = { onSelectControlMode(mode) },
                        label = { Text(mode.label) },
                        modifier = Modifier.testTag("ai_quick_mode_${mode.id}"),
                    )
                }
            }

            // Saisie libre + Envoyer / Idées / Arrêter / Annuler
            OutlinedTextField(
                value = promptText,
                onValueChange = { promptText = it },
                placeholder = { Text("Ex. « Morceau Trap sombre 1 min avec mastering club »") },
                minLines = 1,
                maxLines = 3,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("ai_quick_prompt_input"),
            )

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Button(
                    onClick = {
                        val clean = promptText.trim()
                        if (clean.isNotEmpty()) {
                            onSendPrompt(clean)
                            promptText = ""
                        }
                    },
                    enabled = promptText.trim().isNotEmpty() && !isBusy,
                    colors = ButtonDefaults.buttonColors(containerColor = tokens.accentPrimary),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("ai_quick_send"),
                ) {
                    Icon(Icons.AutoMirrored.Filled.Send, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Générer")
                }
                OutlinedButton(
                    onClick = onRequestPropositions,
                    enabled = !isBusy,
                    modifier = Modifier.height(48.dp).testTag("ai_quick_ideas_button"),
                ) {
                    Icon(Icons.Filled.Lightbulb, contentDescription = "Propositions IA", tint = tokens.accentWarning)
                }
                if (isBusy) {
                    OutlinedButton(
                        onClick = onCancelGeneration,
                        modifier = Modifier.height(48.dp),
                    ) {
                        Icon(Icons.Filled.Stop, contentDescription = "Arrêter", tint = tokens.accentDanger)
                    }
                }
                OutlinedButton(
                    onClick = onUndo,
                    enabled = canUndo,
                    modifier = Modifier.height(48.dp),
                ) {
                    Icon(Icons.AutoMirrored.Filled.Undo, contentDescription = "Annuler la dernière modification")
                }
            }

            // Option Appliquer automatiquement
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(tokens.surfaceElevated)
                    .padding(horizontal = 12.dp, vertical = 6.dp),
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Appliquer automatiquement",
                        style = MaterialTheme.typography.labelLarge,
                        color = tokens.textPrimary,
                    )
                    Text(
                        text = "Actif en mode Automatique (Annuler toujours disponible)",
                        style = MaterialTheme.typography.labelSmall,
                        color = tokens.textMuted,
                    )
                }
                Switch(
                    checked = autoApply,
                    onCheckedChange = onToggleAutoApply,
                    modifier = Modifier.testTag("ai_quick_auto_apply_switch"),
                )
            }

            // Barre de progression + preview streaming en direct
            if (isBusy) {
                LinearProgressIndicator(
                    color = tokens.accentSecondary,
                    trackColor = tokens.surfaceElevated,
                    modifier = Modifier.fillMaxWidth().height(3.dp),
                )
                if (streamingPreview.isNotBlank()) {
                    Surface(
                        color = tokens.surfaceElevated,
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, tokens.accentSecondary.copy(alpha = 0.5f), RoundedCornerShape(8.dp)),
                    ) {
                        Text(
                            text = streamingPreview,
                            style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                            color = tokens.accentSecondary,
                            maxLines = 4,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(8.dp),
                        )
                    }
                }
            }

            // Plan IA en attente ou erreur transparente + script + propositions
            if (pendingPlan != null) {
                val hasError = pendingPlan.errorMessage != null
                val borderColor = if (hasError) tokens.accentDanger else tokens.accentSuccess
                Surface(
                    color = if (hasError) tokens.accentDanger.copy(alpha = 0.12f) else tokens.surfaceElevated,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, borderColor.copy(alpha = 0.7f), RoundedCornerShape(12.dp)),
                ) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.padding(12.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Icon(
                                imageVector = if (hasError) Icons.Filled.Warning else Icons.Filled.Check,
                                contentDescription = null,
                                tint = borderColor,
                                modifier = Modifier.size(18.dp),
                            )
                            Text(
                                text = pendingPlan.errorMessage ?: pendingPlan.summary,
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.SemiBold,
                                color = tokens.textPrimary,
                            )
                        }
                        if (!hasError && pendingPlan.scriptText.isNotBlank()) {
                            Surface(
                                color = tokens.surface,
                                shape = RoundedCornerShape(8.dp),
                                modifier = Modifier.fillMaxWidth().border(1.dp, tokens.border, RoundedCornerShape(8.dp)),
                            ) {
                                Text(
                                    text = pendingPlan.scriptText,
                                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                                    color = tokens.textSecondary,
                                    modifier = Modifier.padding(8.dp),
                                )
                            }
                        }
                        if (!hasError && pendingPlan.actions.isNotEmpty()) {
                            Text(
                                text = "${pendingPlan.actions.size} action(s) · ${pendingPlan.sourceLabel}",
                                style = MaterialTheme.typography.labelSmall,
                                color = tokens.textMuted,
                            )
                        }
                        if (!hasError && pendingPlan.suggestions.isNotEmpty()) {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                            ) {
                                pendingPlan.suggestions.forEach { sug ->
                                    FilterChip(
                                        selected = false,
                                        onClick = { onSendPrompt(sug.prompt) },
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
                                    modifier = Modifier.weight(1f).testTag("ai_quick_offline_rescue"),
                                ) {
                                    Text("Secours local", color = tokens.background, fontWeight = FontWeight.Bold)
                                }
                            } else if (pendingPlan.actions.isNotEmpty()) {
                                Button(
                                    onClick = onApplyPendingPlan,
                                    colors = ButtonDefaults.buttonColors(containerColor = tokens.accentSuccess),
                                    modifier = Modifier.weight(1f).testTag("ai_quick_apply_plan"),
                                ) {
                                    Text("Appliquer", color = tokens.background, fontWeight = FontWeight.Bold)
                                }
                            }
                            OutlinedButton(
                                onClick = onDismissPendingPlan,
                                modifier = Modifier.weight(1f),
                            ) {
                                Text("Fermer")
                            }
                        }
                    }
                }
            } else if (lastAppliedPlan != null && (lastAppliedPlan.scriptText.isNotBlank() || lastAppliedPlan.suggestions.isNotEmpty())) {
                Surface(
                    color = tokens.surfaceElevated,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, tokens.accentPrimary.copy(alpha = 0.5f), RoundedCornerShape(12.dp)),
                ) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.padding(10.dp),
                    ) {
                        Text(
                            text = "Dernier script appliqué · ${lastAppliedPlan.sourceLabel}",
                            style = MaterialTheme.typography.labelMedium,
                            color = tokens.accentPrimary,
                        )
                        if (lastAppliedPlan.scriptText.isNotBlank()) {
                            Text(
                                text = lastAppliedPlan.scriptText,
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                                color = tokens.textSecondary,
                            )
                        }
                        if (lastAppliedPlan.suggestions.isNotEmpty()) {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                            ) {
                                lastAppliedPlan.suggestions.forEach { sug ->
                                    FilterChip(
                                        selected = false,
                                        onClick = { onSendPrompt(sug.prompt) },
                                        label = { Text(sug.label, maxLines = 1) },
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Filtres par catégorie
            Text(
                text = "Actions IA par défaut (1 clic)",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = tokens.textSecondary,
            )
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
            ) {
                AiActionCategory.entries.forEach { cat ->
                    FilterChip(
                        selected = selectedCategory == cat,
                        onClick = { selectedCategory = cat },
                        label = { Text(cat.label) },
                        modifier = Modifier.testTag("ai_quick_cat_${cat.id}"),
                    )
                }
            }

            // Grille adaptative d'actions IA
            BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                val cols = if (maxWidth >= 520.dp) 3 else 2
                val rows = filteredActions.chunked(cols)
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    rows.forEach { rowItems ->
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            rowItems.forEach { action ->
                                QuickAiActionTile(
                                    action = action,
                                    enabled = !isBusy,
                                    onClick = { onTriggerQuickAction(action) },
                                    modifier = Modifier.weight(1f),
                                )
                            }
                            repeat(cols - rowItems.size) {
                                Spacer(modifier = Modifier.weight(1f))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun QuickAiActionTile(
    action: AiQuickAction,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val tokens = PulseForgeTheme.tokens
    Surface(
        color = tokens.surfaceElevated,
        shape = RoundedCornerShape(12.dp),
        modifier = modifier
            .heightIn(min = 66.dp)
            .border(1.dp, tokens.borderBright, RoundedCornerShape(12.dp))
            .clip(RoundedCornerShape(12.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .testTag("ai_quick_action_${action.id}"),
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(2.dp),
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
        ) {
            Text(
                text = action.label,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                color = if (enabled) tokens.accentPrimary else tokens.textMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = action.subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = tokens.textSecondary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
