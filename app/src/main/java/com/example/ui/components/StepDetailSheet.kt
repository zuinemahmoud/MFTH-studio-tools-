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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.sequencer.StepData
import com.example.ui.theme.PulseForgeTheme
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StepDetailSheet(
    padName: String,
    step: StepData,
    accentColor: Color,
    onUpdate: (StepData) -> Unit,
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
                .padding(horizontal = 18.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = stringResource(R.string.step_detail_title, padName, step.index + 1),
                    style = MaterialTheme.typography.titleMedium,
                    color = accentColor,
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(stringResource(R.string.step_active), style = MaterialTheme.typography.bodyMedium)
                    Switch(
                        checked = step.active,
                        onCheckedChange = { onUpdate(step.copy(active = it)) },
                        colors = SwitchDefaults.colors(checkedTrackColor = accentColor),
                    )
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(tokens.surfaceElevated)
                    .border(1.dp, tokens.border, RoundedCornerShape(12.dp))
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                LabeledSlider(
                    label = stringResource(R.string.step_velocity),
                    valueText = "${(step.velocity * 100).roundToInt()}%",
                    value = step.velocity,
                    valueRange = 0.05f..1f,
                    accent = accentColor,
                    onValueChange = { onUpdate(step.copy(active = true, velocity = it)) },
                )
                LabeledSlider(
                    label = stringResource(R.string.step_probability),
                    valueText = "${(step.probability * 100).roundToInt()}%",
                    value = step.probability,
                    valueRange = 0f..1f,
                    accent = tokens.accentSuccess,
                    onValueChange = { onUpdate(step.copy(active = true, probability = it)) },
                )
                LabeledSlider(
                    label = stringResource(R.string.step_micro_offset),
                    valueText = "${if (step.microOffset >= 0f) "+" else ""}${(step.microOffset * 100).roundToInt()}%",
                    value = step.microOffset,
                    valueRange = -0.45f..0.45f,
                    accent = tokens.accentWarning,
                    onValueChange = { onUpdate(step.copy(active = true, microOffset = it)) },
                )
                LabeledSlider(
                    label = stringResource(R.string.step_pitch_cents),
                    valueText = "${if (step.pitchCents >= 0f) "+" else ""}${step.pitchCents.roundToInt()} ct",
                    value = step.pitchCents,
                    valueRange = -2400f..2400f,
                    accent = tokens.accentSecondary,
                    onValueChange = { onUpdate(step.copy(active = true, pitchCents = (it / 25f).roundToInt() * 25f)) },
                )

                Text(
                    text = stringResource(R.string.step_ratchet),
                    style = MaterialTheme.typography.bodyMedium,
                    color = tokens.textSecondary,
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    (1..8).forEach { r ->
                        FilterChip(
                            selected = step.ratchet == r,
                            onClick = { onUpdate(step.copy(active = true, ratchet = r)) },
                            label = {
                                Text(
                                    if (r == 1) "1x" else "${r}x",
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
            }

            Spacer(modifier = Modifier.height(2.dp))
            Button(
                onClick = onDismiss,
                colors = ButtonDefaults.buttonColors(
                    containerColor = accentColor,
                    contentColor = tokens.background,
                ),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(stringResource(R.string.action_ok))
            }
        }
    }
}

@Composable
private fun LabeledSlider(
    label: String,
    valueText: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    accent: Color,
    onValueChange: (Float) -> Unit,
) {
    val tokens = PulseForgeTheme.tokens
    Column {
        Row(
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(label, style = MaterialTheme.typography.bodyMedium, color = tokens.textSecondary)
            Text(valueText, style = MaterialTheme.typography.labelMedium, color = accent)
        }
        Slider(
            value = value.coerceIn(valueRange.start, valueRange.endInclusive),
            onValueChange = onValueChange,
            valueRange = valueRange,
            colors = SliderDefaults.colors(
                thumbColor = accent,
                activeTrackColor = accent,
                inactiveTrackColor = tokens.borderBright,
            ),
        )
    }
}
