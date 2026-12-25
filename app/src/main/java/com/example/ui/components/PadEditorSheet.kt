package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.sequencer.PadParams
import com.example.ui.theme.PulseForgeTheme
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PadEditorSheet(
    pad: PadParams,
    trackLength: Int,
    accentColor: Color,
    onParamChange: (key: String, value: Float) -> Unit,
    onTrackLengthChange: (Int) -> Unit,
    onPreview: () -> Unit,
    onClearCustomSample: (() -> Unit)? = null,
    onDismiss: () -> Unit,
) {
    val tokens = PulseForgeTheme.tokens
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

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
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.pad_editor_title, pad.padIndex + 1, pad.name),
                        style = MaterialTheme.typography.titleMedium,
                        color = accentColor,
                    )
                    Text(
                        text = stringResource(R.string.pad_knob_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = tokens.textMuted,
                    )
                    if (pad.customSampleId != null) {
                        Spacer(Modifier.height(4.dp))
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Text(
                                "Sample personnalisé",
                                style = MaterialTheme.typography.labelSmall,
                                color = tokens.accentPrimary,
                            )
                            if (onClearCustomSample != null) {
                                Button(
                                    onClick = onClearCustomSample,
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = tokens.surfaceElevated,
                                        contentColor = tokens.textPrimary,
                                    ),
                                    modifier = Modifier.height(28.dp),
                                ) {
                                    Text("Son d'usine", style = MaterialTheme.typography.labelSmall)
                                }
                            }
                        }
                    }
                }
                Button(
                    onClick = onPreview,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = accentColor,
                        contentColor = tokens.background,
                    ),
                    modifier = Modifier.testTag("pad_editor_preview_button"),
                ) {
                    Icon(Icons.Filled.PlayArrow, contentDescription = null)
                    Text(stringResource(R.string.action_edit).let { stringResource(R.string.pad_preview_button) })
                }
            }

            // Section Niveau & Hauteur (avec cents!)
            KnobRowCard(title = "Niveau & Hauteur") {
                StudioKnob(
                    label = stringResource(R.string.pad_param_volume),
                    value = pad.volume,
                    min = 0f,
                    max = 1.5f,
                    defaultValue = 0.85f,
                    valueText = "${(pad.volume * 100).roundToInt()}%",
                    accentColor = accentColor,
                    onValueChange = { onParamChange("volume", it) },
                    testTag = "knob_pad_volume",
                )
                StudioKnob(
                    label = stringResource(R.string.pad_param_pan),
                    value = pad.pan,
                    min = -1f,
                    max = 1f,
                    defaultValue = 0f,
                    valueText = when {
                        pad.pan < -0.05f -> "G${(-pad.pan * 100).roundToInt()}"
                        pad.pan > 0.05f -> "D${(pad.pan * 100).roundToInt()}"
                        else -> "C"
                    },
                    accentColor = accentColor,
                    onValueChange = { onParamChange("pan", it) },
                    testTag = "knob_pad_pan",
                )
                StudioKnob(
                    label = stringResource(R.string.pad_param_pitch_semi),
                    value = pad.pitchSemitones,
                    min = -24f,
                    max = 24f,
                    defaultValue = 0f,
                    valueText = "${if (pad.pitchSemitones > 0) "+" else ""}${pad.pitchSemitones.roundToInt()} st",
                    accentColor = accentColor,
                    onValueChange = { onParamChange("pitch_semi", it.roundToInt().toFloat()) },
                    testTag = "knob_pad_pitch_semi",
                )
                StudioKnob(
                    label = stringResource(R.string.pad_param_pitch_cents),
                    value = pad.pitchCents,
                    min = -100f,
                    max = 100f,
                    defaultValue = 0f,
                    valueText = "${if (pad.pitchCents > 0) "+" else ""}${pad.pitchCents.roundToInt()} ct",
                    accentColor = tokens.accentWarning,
                    onValueChange = { onParamChange("pitch_cents", it.roundToInt().toFloat()) },
                    testTag = "knob_pad_pitch_cents",
                )
            }

            // Section Enveloppe & Découpe
            KnobRowCard(title = "Enveloppe & Découpe") {
                StudioKnob(
                    label = stringResource(R.string.pad_param_trim_start),
                    value = pad.trimStart,
                    min = 0f,
                    max = 0.9f,
                    defaultValue = 0f,
                    valueText = "${(pad.trimStart * 100).roundToInt()}%",
                    accentColor = accentColor,
                    onValueChange = { onParamChange("trim_start", it) },
                    testTag = "knob_pad_trim_start",
                )
                StudioKnob(
                    label = stringResource(R.string.pad_param_trim_end),
                    value = pad.trimEnd,
                    min = 0.1f,
                    max = 1f,
                    defaultValue = 1f,
                    valueText = "${(pad.trimEnd * 100).roundToInt()}%",
                    accentColor = accentColor,
                    onValueChange = { onParamChange("trim_end", it) },
                    testTag = "knob_pad_trim_end",
                )
                StudioKnob(
                    label = stringResource(R.string.pad_param_attack),
                    value = pad.attackMs,
                    min = 0f,
                    max = 250f,
                    defaultValue = 1f,
                    valueText = "${pad.attackMs.roundToInt()} ms",
                    accentColor = tokens.accentPrimary,
                    onValueChange = { onParamChange("attack_ms", it) },
                    testTag = "knob_pad_attack",
                )
                StudioKnob(
                    label = stringResource(R.string.pad_param_hold),
                    value = pad.holdMs,
                    min = 0f,
                    max = 500f,
                    defaultValue = 20f,
                    valueText = "${pad.holdMs.roundToInt()} ms",
                    accentColor = tokens.accentPrimary,
                    onValueChange = { onParamChange("hold_ms", it) },
                    testTag = "knob_pad_hold",
                )
                StudioKnob(
                    label = stringResource(R.string.pad_param_decay),
                    value = pad.decayMs,
                    min = 20f,
                    max = 2500f,
                    defaultValue = 450f,
                    valueText = "${pad.decayMs.roundToInt()} ms",
                    accentColor = tokens.accentPrimary,
                    onValueChange = { onParamChange("decay_ms", it) },
                    testTag = "knob_pad_decay",
                )
            }

            // Section Filtre, Drive & Envois FX
            KnobRowCard(title = "Filtre, Drive & Envois Aux") {
                StudioKnob(
                    label = stringResource(R.string.pad_param_filter_cutoff),
                    value = pad.filterCutoffHz,
                    min = 80f,
                    max = 18000f,
                    defaultValue = 18000f,
                    valueText = if (pad.filterCutoffHz >= 1000f) {
                        "%.1fk".format(pad.filterCutoffHz / 1000f)
                    } else {
                        "${pad.filterCutoffHz.roundToInt()}Hz"
                    },
                    accentColor = tokens.accentSecondary,
                    onValueChange = { onParamChange("filter_cutoff", it) },
                    testTag = "knob_pad_cutoff",
                )
                StudioKnob(
                    label = stringResource(R.string.pad_param_filter_res),
                    value = pad.filterResonance,
                    min = 0f,
                    max = 0.9f,
                    defaultValue = 0.1f,
                    valueText = "${(pad.filterResonance * 100).roundToInt()}%",
                    accentColor = tokens.accentSecondary,
                    onValueChange = { onParamChange("filter_res", it) },
                    testTag = "knob_pad_res",
                )
                StudioKnob(
                    label = stringResource(R.string.pad_param_drive),
                    value = pad.drive,
                    min = 0f,
                    max = 1f,
                    defaultValue = 0f,
                    valueText = "${(pad.drive * 100).roundToInt()}%",
                    accentColor = tokens.accentWarning,
                    onValueChange = { onParamChange("drive", it) },
                    testTag = "knob_pad_drive",
                )
                StudioKnob(
                    label = stringResource(R.string.pad_param_send_a),
                    value = pad.sendA,
                    min = 0f,
                    max = 1f,
                    defaultValue = 0f,
                    valueText = "${(pad.sendA * 100).roundToInt()}%",
                    accentColor = tokens.accentPrimary,
                    onValueChange = { onParamChange("send_a", it) },
                    testTag = "knob_pad_send_a",
                )
                StudioKnob(
                    label = stringResource(R.string.pad_param_send_b),
                    value = pad.sendB,
                    min = 0f,
                    max = 1f,
                    defaultValue = 0f,
                    valueText = "${(pad.sendB * 100).roundToInt()}%",
                    accentColor = tokens.accentSuccess,
                    onValueChange = { onParamChange("send_b", it) },
                    testTag = "knob_pad_send_b",
                )
            }

            // Options Lecture / Choke / Polyrythmie
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(tokens.surfaceElevated)
                    .border(1.dp, tokens.border, RoundedCornerShape(12.dp))
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(stringResource(R.string.pad_param_reverse), style = MaterialTheme.typography.bodyMedium)
                        Switch(
                            checked = pad.reverse,
                            onCheckedChange = { onParamChange("reverse", if (it) 1f else 0f) },
                            colors = SwitchDefaults.colors(checkedTrackColor = accentColor),
                            modifier = Modifier.testTag("switch_pad_reverse"),
                        )
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            stringResource(if (pad.loop) R.string.pad_param_loop else R.string.pad_param_oneshot),
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        Switch(
                            checked = pad.loop,
                            onCheckedChange = { onParamChange("loop", if (it) 1f else 0f) },
                            colors = SwitchDefaults.colors(checkedTrackColor = accentColor),
                            modifier = Modifier.testTag("switch_pad_loop"),
                        )
                    }
                }

                // Groupe Choke (0..4)
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = stringResource(R.string.pad_param_choke),
                        style = MaterialTheme.typography.bodyMedium,
                        color = tokens.textSecondary,
                    )
                    (0..4).forEach { group ->
                        FilterChip(
                            selected = pad.chokeGroup == group,
                            onClick = { onParamChange("choke_group", group.toFloat()) },
                            label = {
                                Text(
                                    if (group == 0) "Off" else "$group",
                                    style = MaterialTheme.typography.labelSmall,
                                )
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = accentColor.copy(alpha = 0.25f),
                                selectedLabelColor = accentColor,
                            ),
                        )
                    }
                }

                // Longueur de piste (polyrythmie)
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = stringResource(R.string.pad_param_track_len),
                        style = MaterialTheme.typography.bodyMedium,
                        color = tokens.textSecondary,
                    )
                    listOf(4, 8, 12, 16, 24, 32).forEach { len ->
                        FilterChip(
                            selected = trackLength == len,
                            onClick = { onTrackLengthChange(len) },
                            label = { Text("$len", style = MaterialTheme.typography.labelSmall) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = tokens.accentPrimary.copy(alpha = 0.25f),
                                selectedLabelColor = tokens.accentPrimary,
                            ),
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.height(6.dp))
        }
    }
}

@Composable
private fun KnobRowCard(
    title: String,
    content: @Composable () -> Unit,
) {
    val tokens = PulseForgeTheme.tokens
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(tokens.surfaceElevated)
            .border(1.dp, tokens.border, RoundedCornerShape(12.dp))
            .padding(12.dp),
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            color = tokens.textSecondary,
        )
        Spacer(modifier = Modifier.height(10.dp))
        Row(
            horizontalArrangement = Arrangement.SpaceEvenly,
            modifier = Modifier.fillMaxWidth(),
        ) {
            content()
        }
    }
}
