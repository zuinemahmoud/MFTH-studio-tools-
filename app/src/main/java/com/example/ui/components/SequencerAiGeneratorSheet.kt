package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.ai.SeqAiIntensity
import com.example.ai.SeqAiMode
import com.example.ai.SeqAiScope
import com.example.ai.SequencerAiGenerator
import com.example.sequencer.PadParams
import com.example.sequencer.PatternData
import com.example.ui.theme.PulseForgeTheme

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SequencerAiGeneratorSheet(
    pattern: PatternData,
    pads: List<PadParams>,
    selectedPadIndex: Int,
    isAiLocked: Boolean,
    isAiBusy: Boolean,
    onUnlockDrums: () -> Unit,
    onGenerateAi: (mode: SeqAiMode, scope: SeqAiScope, intensity: SeqAiIntensity) -> Unit,
    onGenerateInstant: (mode: SeqAiMode, scope: SeqAiScope, intensity: SeqAiIntensity) -> Unit,
    onDismiss: () -> Unit,
) {
    val tokens = PulseForgeTheme.tokens
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var mode by remember { mutableStateOf(SeqAiMode.FILL) }
    var scope by remember { mutableStateOf(SeqAiScope.ACTIVE_TRACKS) }
    var intensity by remember { mutableStateOf(SeqAiIntensity.BALANCED) }

    val targetPads = remember(pattern, pads, scope, selectedPadIndex) {
        SequencerAiGenerator.resolveTargetPads(pattern, pads, scope, selectedPadIndex)
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = tokens.surface,
        contentColor = tokens.textPrimary,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // En-tête
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Surface(
                    color = tokens.accentSecondary.copy(alpha = 0.2f),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.border(1.dp, tokens.accentSecondary.copy(alpha = 0.55f), RoundedCornerShape(10.dp)),
                ) {
                    Icon(
                        imageVector = Icons.Filled.AutoAwesome,
                        contentDescription = null,
                        tint = tokens.accentSecondary,
                        modifier = Modifier.padding(8.dp).size(20.dp),
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.seq_ai_sheet_title),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = tokens.textPrimary,
                    )
                    Text(
                        text = stringResource(R.string.seq_ai_sheet_subtitle),
                        style = MaterialTheme.typography.bodySmall,
                        color = tokens.textMuted,
                    )
                }
            }

            // Avertissement verrou Manuel
            if (isAiLocked) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(tokens.accentWarning.copy(alpha = 0.14f))
                        .border(1.dp, tokens.accentWarning.copy(alpha = 0.5f), RoundedCornerShape(10.dp))
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(
                            Icons.Filled.Lock,
                            contentDescription = null,
                            tint = tokens.accentWarning,
                            modifier = Modifier.size(16.dp),
                        )
                        Text(
                            text = stringResource(R.string.seq_ai_locked_notice),
                            style = MaterialTheme.typography.bodySmall,
                            color = tokens.accentWarning,
                        )
                    }
                    TextButton(
                        onClick = onUnlockDrums,
                        modifier = Modifier.testTag("seq_ai_unlock_button"),
                    ) {
                        Text(stringResource(R.string.seq_ai_unlock_action), color = tokens.accentWarning)
                    }
                }
            }

            // Type de variation / fill
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "Type de création",
                    style = MaterialTheme.typography.labelLarge,
                    color = tokens.textSecondary,
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                ) {
                    SeqAiMode.entries.forEach { m ->
                        val selected = mode == m
                        FilterChip(
                            selected = selected,
                            onClick = { mode = m },
                            label = {
                                Text(
                                    m.label,
                                    style = MaterialTheme.typography.labelMedium,
                                    maxLines = 1,
                                    softWrap = false,
                                )
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = tokens.accentSecondary.copy(alpha = 0.24f),
                                selectedLabelColor = tokens.accentSecondary,
                            ),
                            modifier = Modifier.testTag("seq_ai_mode_${m.id}"),
                        )
                    }
                }
                Text(
                    text = mode.subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = tokens.accentSecondary,
                )
            }

            // Portée & Intensité
            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "Portée",
                        style = MaterialTheme.typography.labelLarge,
                        color = tokens.textSecondary,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        SeqAiScope.entries.forEach { sc ->
                            FilterChip(
                                selected = scope == sc,
                                onClick = { scope = sc },
                                label = {
                                    Text(
                                        if (sc == SeqAiScope.ACTIVE_TRACKS) "Actives" else "Sélect.",
                                        style = MaterialTheme.typography.labelSmall,
                                        maxLines = 1,
                                        softWrap = false,
                                    )
                                },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = tokens.accentPrimary.copy(alpha = 0.24f),
                                    selectedLabelColor = tokens.accentPrimary,
                                ),
                                modifier = Modifier.testTag("seq_ai_scope_${sc.id}"),
                            )
                        }
                    }
                }
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "Intensité",
                        style = MaterialTheme.typography.labelLarge,
                        color = tokens.textSecondary,
                    )
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                    ) {
                        SeqAiIntensity.entries.forEach { itLevel ->
                            FilterChip(
                                selected = intensity == itLevel,
                                onClick = { intensity = itLevel },
                                label = {
                                    Text(
                                        itLevel.label,
                                        style = MaterialTheme.typography.labelSmall,
                                        maxLines = 1,
                                        softWrap = false,
                                    )
                                },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = tokens.accentWarning.copy(alpha = 0.24f),
                                    selectedLabelColor = tokens.accentWarning,
                                ),
                                modifier = Modifier.testTag("seq_ai_intensity_${itLevel.id}"),
                            )
                        }
                    }
                }
            }

            // Aperçu des pistes ciblées
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(tokens.surfaceElevated)
                    .border(1.dp, tokens.border, RoundedCornerShape(10.dp))
                    .padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = stringResource(R.string.seq_ai_targets_label, targetPads.size),
                    style = MaterialTheme.typography.labelMedium,
                    color = tokens.textSecondary,
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                ) {
                    targetPads.forEach { padIdx ->
                        val padName = pads.getOrNull(padIdx)?.shortName ?: "P${padIdx + 1}"
                        val padColor = tokens.padColors.getOrElse(padIdx) { tokens.accentPrimary }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(padColor.copy(alpha = 0.16f))
                                .border(1.dp, padColor.copy(alpha = 0.5f), RoundedCornerShape(999.dp))
                                .padding(horizontal = 8.dp, vertical = 4.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(padColor),
                            )
                            Text(
                                text = padName,
                                style = MaterialTheme.typography.labelSmall,
                                color = padColor,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                }
            }

            // Boutons d'action : IA en direct + Express local (0 latence)
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                OutlinedButton(
                    onClick = {
                        onGenerateInstant(mode, scope, intensity)
                        onDismiss()
                    },
                    enabled = !isAiLocked,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("seq_ai_instant_button"),
                ) {
                    Icon(
                        Icons.Filled.Bolt,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                        stringResource(R.string.seq_ai_instant_button),
                        maxLines = 1,
                        softWrap = false,
                    )
                }
                Button(
                    onClick = {
                        onGenerateAi(mode, scope, intensity)
                        onDismiss()
                    },
                    enabled = !isAiLocked && !isAiBusy,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = tokens.accentSecondary,
                        contentColor = tokens.background,
                    ),
                    modifier = Modifier
                        .weight(1.3f)
                        .height(48.dp)
                        .testTag("seq_ai_run_button"),
                ) {
                    Icon(
                        Icons.Filled.AutoAwesome,
                        contentDescription = null,
                        modifier = Modifier.size(17.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        stringResource(R.string.seq_ai_run_button),
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        softWrap = false,
                    )
                }
            }
        }
    }
}
