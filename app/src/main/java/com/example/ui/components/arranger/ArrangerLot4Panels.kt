package com.example.ui.components.arranger

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Gesture
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Insights
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.filled.TrendingUp
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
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
import com.example.arranger.AiArrangementProposal
import com.example.arranger.ArrangerAutomationTarget
import com.example.arranger.ArrangerStructureTemplates
import com.example.arranger.ArrangerTrack
import com.example.arranger.ArrangerTrackType
import com.example.arranger.ArrangerTransitionSuggestion
import com.example.arranger.ArrangerTransitionType
import com.example.arranger.LoopToSongProposal
import com.example.arranger.SongStructureTemplate
import com.example.arranger.SongStructureTemplateId
import com.example.ui.theme.PulseForgeTheme

/**
 * Barre d'outils « Construire vite » (LOT 4) :
 * - Modèles de structure (Pop, Deep House, UK Garage, Lounge, vide)
 * - « Boucle → Morceau » avec aperçu avant validation
 * - Transitions suggérées (fills, montées, crash, fondus)
 * - Mode automation dessinée au doigt
 * - Assistant IA d'arrangement en langage naturel
 */
@Composable
fun ArrangerBuildFastToolbar(
    transitionsCount: Int,
    automationMode: Boolean,
    onOpenTemplates: () -> Unit,
    onRequestLoopToSong: () -> Unit,
    onOpenTransitions: () -> Unit,
    onToggleAutomationMode: () -> Unit,
    onOpenAiPlanner: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val tokens = PulseForgeTheme.tokens
    val scrollState = rememberScrollState()

    Row(
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(scrollState)
            .padding(horizontal = 8.dp, vertical = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // 1. Modèles de structure
        FilterChip(
            selected = false,
            onClick = onOpenTemplates,
            label = {
                Text(
                    text = stringResource(R.string.arranger_templates_chip),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            },
            leadingIcon = {
                Icon(
                    imageVector = Icons.Default.LibraryMusic,
                    contentDescription = null,
                    modifier = Modifier.size(15.dp),
                )
            },
            colors = FilterChipDefaults.filterChipColors(
                containerColor = tokens.surfaceElevated,
                labelColor = tokens.textPrimary,
                iconColor = tokens.accentPrimary,
            ),
            border = FilterChipDefaults.filterChipBorder(
                borderColor = tokens.border,
                enabled = true,
                selected = false,
            ),
            modifier = Modifier
                .height(32.dp)
                .testTag("arranger_btn_templates"),
        )

        // 2. Boucle -> Morceau
        FilterChip(
            selected = false,
            onClick = onRequestLoopToSong,
            label = {
                Text(
                    text = stringResource(R.string.arranger_loop_to_song_chip),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            },
            leadingIcon = {
                Icon(
                    imageVector = Icons.Default.AutoAwesome,
                    contentDescription = null,
                    modifier = Modifier.size(15.dp),
                )
            },
            colors = FilterChipDefaults.filterChipColors(
                containerColor = tokens.surfaceElevated,
                labelColor = tokens.textPrimary,
                iconColor = tokens.accentSuccess,
            ),
            border = FilterChipDefaults.filterChipBorder(
                borderColor = tokens.accentSuccess.copy(alpha = 0.5f),
                enabled = true,
                selected = false,
            ),
            modifier = Modifier
                .height(32.dp)
                .testTag("arranger_btn_loop_to_song"),
        )

        // 3. Transitions suggérées
        FilterChip(
            selected = false,
            onClick = onOpenTransitions,
            label = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = "Transitions",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    if (transitionsCount > 0) {
                        Spacer(Modifier.width(4.dp))
                        Box(
                            modifier = Modifier
                                .background(tokens.accentWarning, CircleShape)
                                .padding(horizontal = 5.dp, vertical = 1.dp),
                        ) {
                            Text(
                                text = "$transitionsCount",
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color.Black,
                            )
                        }
                    }
                }
            },
            leadingIcon = {
                Icon(
                    imageVector = Icons.Default.TrendingUp,
                    contentDescription = null,
                    modifier = Modifier.size(15.dp),
                )
            },
            colors = FilterChipDefaults.filterChipColors(
                containerColor = tokens.surfaceElevated,
                labelColor = tokens.textPrimary,
                iconColor = tokens.accentWarning,
            ),
            border = FilterChipDefaults.filterChipBorder(
                borderColor = tokens.border,
                enabled = true,
                selected = false,
            ),
            modifier = Modifier
                .height(32.dp)
                .testTag("arranger_btn_transitions"),
        )

        // 4. Automation dessinée
        FilterChip(
            selected = automationMode,
            onClick = onToggleAutomationMode,
            label = {
                Text(
                    text = stringResource(R.string.arranger_automation_chip),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            },
            leadingIcon = {
                Icon(
                    imageVector = Icons.Default.Gesture,
                    contentDescription = null,
                    modifier = Modifier.size(15.dp),
                )
            },
            colors = FilterChipDefaults.filterChipColors(
                containerColor = if (automationMode) tokens.accentSecondary.copy(alpha = 0.22f) else tokens.surfaceElevated,
                selectedContainerColor = tokens.accentSecondary.copy(alpha = 0.35f),
                labelColor = if (automationMode) tokens.accentSecondary else tokens.textPrimary,
                selectedLabelColor = tokens.accentSecondary,
                iconColor = tokens.accentSecondary,
                selectedLeadingIconColor = tokens.accentSecondary,
            ),
            border = FilterChipDefaults.filterChipBorder(
                borderColor = if (automationMode) tokens.accentSecondary else tokens.border,
                selectedBorderColor = tokens.accentSecondary,
                enabled = true,
                selected = automationMode,
            ),
            modifier = Modifier
                .height(32.dp)
                .testTag("arranger_btn_automation"),
        )

        // 5. IA Arrangeur
        FilterChip(
            selected = false,
            onClick = onOpenAiPlanner,
            label = {
                Text(
                    text = stringResource(R.string.arranger_ai_chip),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            },
            leadingIcon = {
                Icon(
                    imageVector = Icons.Default.Insights,
                    contentDescription = null,
                    modifier = Modifier.size(15.dp),
                )
            },
            colors = FilterChipDefaults.filterChipColors(
                containerColor = tokens.surfaceElevated,
                labelColor = tokens.textPrimary,
                iconColor = tokens.accentPrimary,
            ),
            border = FilterChipDefaults.filterChipBorder(
                borderColor = tokens.accentPrimary.copy(alpha = 0.45f),
                enabled = true,
                selected = false,
            ),
            modifier = Modifier
                .height(32.dp)
                .testTag("arranger_btn_ai_planner"),
        )
    }
}

/**
 * Barre de contrôle de l'automation lorsqu'elle est active au-dessus de la timeline.
 */
@Composable
fun ArrangerAutomationControlsBar(
    activeTarget: ArrangerAutomationTarget,
    activeTrackId: String?,
    tracks: List<ArrangerTrack>,
    onSelectTarget: (ArrangerAutomationTarget) -> Unit,
    onSelectTrack: (String?) -> Unit,
    onClearCurrentCurve: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val tokens = PulseForgeTheme.tokens
    val scrollState = rememberScrollState()

    Surface(
        color = tokens.surfaceElevated.copy(alpha = 0.95f),
        shape = RoundedCornerShape(8.dp),
        border = androidx.compose.foundation.BorderStroke(1.dp, tokens.accentSecondary.copy(alpha = 0.35f)),
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 2.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(scrollState)
                .padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = "Cible :",
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                color = tokens.textMuted,
            )

            ArrangerAutomationTarget.entries.forEach { target ->
                val isSelected = target == activeTarget
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(
                            if (isSelected) tokens.accentSecondary.copy(alpha = 0.25f) else Color.Transparent,
                        )
                        .border(
                            1.dp,
                            if (isSelected) tokens.accentSecondary else tokens.border,
                            RoundedCornerShape(6.dp),
                        )
                        .clickable { onSelectTarget(target) }
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                ) {
                    Text(
                        text = target.label,
                        fontSize = 10.sp,
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                        color = if (isSelected) tokens.accentSecondary else tokens.textPrimary,
                    )
                }
            }

            Spacer(Modifier.width(8.dp))

            Text(
                text = "Piste :",
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                color = tokens.textMuted,
            )

            val trackOptions = listOf("Toutes" to null) + tracks.map { it.name to it.id }
            trackOptions.forEach { (label, tid) ->
                val isSelected = tid == activeTrackId
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(
                            if (isSelected) tokens.accentPrimary.copy(alpha = 0.25f) else Color.Transparent,
                        )
                        .border(
                            1.dp,
                            if (isSelected) tokens.accentPrimary else tokens.border,
                            RoundedCornerShape(6.dp),
                        )
                        .clickable { onSelectTrack(tid) }
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                ) {
                    Text(
                        text = label,
                        fontSize = 10.sp,
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                        color = if (isSelected) tokens.accentPrimary else tokens.textPrimary,
                    )
                }
            }

            Spacer(Modifier.width(8.dp))

            IconButton(
                onClick = onClearCurrentCurve,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .size(28.dp),
            ) {
                Icon(
                    imageVector = Icons.Default.DeleteOutline,
                    contentDescription = "Effacer la courbe",
                    tint = tokens.accentDanger,
                    modifier = Modifier.size(16.dp),
                )
            }
        }
    }
}

/**
 * Dialogue de choix de modèle de structure (Pop, Deep House, UK Garage, Lounge, vide).
 */
@Composable
fun ArrangerTemplatePickerDialog(
    templates: List<SongStructureTemplate>,
    onSelectTemplate: (SongStructureTemplateId, updateBpm: Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    val tokens = PulseForgeTheme.tokens
    var updateBpmChecked by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = stringResource(R.string.arranger_templates_title),
                fontWeight = FontWeight.Bold,
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = stringResource(R.string.arranger_templates_subtitle),
                    fontSize = 12.sp,
                    color = tokens.textMuted,
                )

                templates.forEach { tmpl ->
                    Card(
                        colors = CardDefaults.cardColors(containerColor = tokens.surfaceElevated),
                        shape = RoundedCornerShape(10.dp),
                        border = androidx.compose.foundation.BorderStroke(1.dp, tokens.border),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                onSelectTemplate(tmpl.id, updateBpmChecked)
                                onDismiss()
                            },
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = tmpl.id.label,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 14.sp,
                                    color = tokens.textPrimary,
                                )
                                Text(
                                    text = "${tmpl.totalBars} mes. · ${tmpl.id.defaultBpm} BPM",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = tokens.accentPrimary,
                                )
                            }
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = tmpl.id.description,
                                fontSize = 11.sp,
                                color = tokens.textMuted,
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel))
            }
        },
    )
}

/**
 * Dialogue d'aperçu avant validation pour « Boucle → Morceau ».
 */
@Composable
fun ArrangerLoopToSongPreviewDialog(
    proposal: LoopToSongProposal,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    val tokens = PulseForgeTheme.tokens

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Default.AutoAwesome,
                    contentDescription = null,
                    tint = tokens.accentSuccess,
                    modifier = Modifier.size(20.dp),
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = proposal.title,
                    fontWeight = FontWeight.Bold,
                )
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = proposal.summary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = tokens.textPrimary,
                )

                Text(
                    text = "L'Arrangeur va générer l'ensemble des sections avec entrée/sortie calculée des pistes Batterie, Basse et Synthé. Vos patterns existants restent 100% intacts et cette opération est entièrement annulable.",
                    fontSize = 12.sp,
                    color = tokens.textMuted,
                )

                // Aperçu des sections
                Card(
                    colors = CardDefaults.cardColors(containerColor = tokens.surfaceElevated),
                    shape = RoundedCornerShape(8.dp),
                ) {
                    Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        proposal.plannedArrangement.sections.forEach { sec ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    text = sec.name,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = arrangerSectionColor(sec.type, tokens),
                                )
                                Text(
                                    text = "${sec.lengthBars} mes. (mes. ${sec.startBar + 1}–${sec.endBar})",
                                    fontSize = 11.sp,
                                    color = tokens.textMuted,
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onConfirm,
                colors = ButtonDefaults.buttonColors(containerColor = tokens.accentSuccess),
            ) {
                Text(
                    text = stringResource(R.string.arranger_loop_to_song_apply),
                    color = Color.Black,
                    fontWeight = FontWeight.Bold,
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel))
            }
        },
    )
}

/**
 * Panneau des transitions suggérées (fills, risers, crash, fondus).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ArrangerTransitionsSheet(
    suggestions: List<ArrangerTransitionSuggestion>,
    onApplySuggestion: (String) -> Unit,
    onApplyAll: () -> Unit,
    onDismiss: () -> Unit,
) {
    val tokens = PulseForgeTheme.tokens
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = tokens.surface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column {
                    Text(
                        text = stringResource(R.string.arranger_transitions_title),
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        color = tokens.textPrimary,
                    )
                    Text(
                        text = stringResource(R.string.arranger_transitions_subtitle),
                        fontSize = 11.sp,
                        color = tokens.textMuted,
                    )
                }
                if (suggestions.any { !it.isApplied }) {
                    Button(
                        onClick = onApplyAll,
                        colors = ButtonDefaults.buttonColors(containerColor = tokens.accentWarning),
                    ) {
                        Text(
                            text = stringResource(R.string.arranger_transitions_apply_all),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.Black,
                        )
                    }
                }
            }

            if (suggestions.isEmpty()) {
                Text(
                    text = "Aucune transition détectée. Ajoutez des sections pour générer des suggestions.",
                    fontSize = 12.sp,
                    color = tokens.textMuted,
                    modifier = Modifier.padding(vertical = 16.dp),
                )
            } else {
                suggestions.forEach { sugg ->
                    Card(
                        colors = CardDefaults.cardColors(containerColor = tokens.surfaceElevated),
                        shape = RoundedCornerShape(10.dp),
                        border = androidx.compose.foundation.BorderStroke(
                            1.dp,
                            if (sugg.isApplied) tokens.accentSuccess.copy(alpha = 0.4f) else tokens.border,
                        ),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        text = sugg.title,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 13.sp,
                                        color = tokens.textPrimary,
                                    )
                                    if (sugg.isApplied) {
                                        Spacer(Modifier.width(6.dp))
                                        Text(
                                            text = "(Déjà actif)",
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = tokens.accentSuccess,
                                        )
                                    }
                                }
                                Spacer(Modifier.height(3.dp))
                                Text(
                                    text = sugg.description,
                                    fontSize = 11.sp,
                                    color = tokens.textMuted,
                                )
                            }
                            Spacer(Modifier.width(8.dp))
                            if (!sugg.isApplied) {
                                OutlinedButton(
                                    onClick = { onApplySuggestion(sugg.id) },
                                    modifier = Modifier.height(34.dp),
                                ) {
                                    Text("Ajouter", fontSize = 11.sp)
                                }
                            } else {
                                Icon(
                                    imageVector = Icons.Default.Check,
                                    contentDescription = "Actif",
                                    tint = tokens.accentSuccess,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

/**
 * Dialogue de l'Assistant IA d'arrangement (avec aperçu avant validation et annulation possible).
 */
@Composable
fun ArrangerAiCommandDialog(
    queryText: String,
    onQueryChanged: (String) -> Unit,
    proposal: AiArrangementProposal?,
    onPlanCommand: (String) -> Unit,
    onConfirmProposal: () -> Unit,
    onDismiss: () -> Unit,
) {
    val tokens = PulseForgeTheme.tokens

    val quickChips = listOf(
        "Ajoute un break de 8 mesures avant le dernier refrain",
        "Enlève la basse dans le couplet 2",
        "Double la montée",
        "Structure Pop complète",
        "Structure Deep House",
        "Ajoute un fill de batterie avant le refrain",
    )

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Default.Insights,
                    contentDescription = null,
                    tint = tokens.accentPrimary,
                    modifier = Modifier.size(22.dp),
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = stringResource(R.string.arranger_ai_title),
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp,
                )
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedTextField(
                    value = queryText,
                    onValueChange = onQueryChanged,
                    placeholder = {
                        Text(
                            text = stringResource(R.string.arranger_ai_hint),
                            fontSize = 12.sp,
                            color = tokens.textMuted,
                        )
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("arranger_ai_input"),
                    shape = RoundedCornerShape(10.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = tokens.accentPrimary,
                        unfocusedBorderColor = tokens.border,
                    ),
                    singleLine = false,
                    maxLines = 3,
                )

                // Suggestions rapides
                Text(
                    text = "Suggestions rapides :",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = tokens.textMuted,
                )

                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    quickChips.forEach { chipText ->
                        Surface(
                            color = tokens.surfaceElevated,
                            shape = RoundedCornerShape(6.dp),
                            border = androidx.compose.foundation.BorderStroke(1.dp, tokens.border),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    onQueryChanged(chipText)
                                    onPlanCommand(chipText)
                                },
                        ) {
                            Text(
                                text = chipText,
                                fontSize = 11.sp,
                                color = tokens.textPrimary,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                            )
                        }
                    }
                }

                // Aperçu des modifications proposées
                if (proposal != null) {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = tokens.accentPrimary.copy(alpha = 0.12f)),
                        shape = RoundedCornerShape(10.dp),
                        border = androidx.compose.foundation.BorderStroke(1.dp, tokens.accentPrimary.copy(alpha = 0.45f)),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Default.Check,
                                    contentDescription = null,
                                    tint = tokens.accentPrimary,
                                    modifier = Modifier.size(16.dp),
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = proposal.summary,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = tokens.accentPrimary,
                                )
                            }

                            proposal.details.forEach { detail ->
                                Text(
                                    text = "• $detail",
                                    fontSize = 11.sp,
                                    color = tokens.textPrimary,
                                )
                            }

                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = "Avant : ${proposal.originalArrangement.sections.size} sections (${proposal.originalArrangement.totalBars()} mes.) → Après : ${proposal.plannedArrangement.sections.size} sections (${proposal.plannedArrangement.totalBars()} mes.)",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = tokens.textMuted,
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            if (proposal != null) {
                Button(
                    onClick = onConfirmProposal,
                    colors = ButtonDefaults.buttonColors(containerColor = tokens.accentPrimary),
                ) {
                    Text(
                        text = stringResource(R.string.arranger_ai_preview_apply),
                        fontWeight = FontWeight.Bold,
                        color = Color.Black,
                    )
                }
            } else {
                Button(
                    onClick = { onPlanCommand(queryText) },
                    enabled = queryText.isNotBlank(),
                ) {
                    Text(stringResource(R.string.arranger_ai_plan_button))
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel))
            }
        },
    )
}
