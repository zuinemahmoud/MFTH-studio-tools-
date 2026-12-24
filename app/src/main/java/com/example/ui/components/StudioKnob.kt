package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.ui.theme.PulseForgeTheme
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/**
 * Potentiomètre rotatif studio précis :
 * - Glisser verticalement pour régler
 * - Éloigner horizontalement le doigt pour un réglage ultra-fin
 * - Double appui pour réinitialiser
 * - Appui simple pour saisie numérique exacte
 */
@Composable
fun StudioKnob(
    label: String,
    value: Float,
    min: Float,
    max: Float,
    defaultValue: Float,
    valueText: String,
    accentColor: Color,
    onValueChange: (Float) -> Unit,
    onValueChangeFinished: () -> Unit = {},
    modifier: Modifier = Modifier,
    size: Dp = 56.dp,
    testTag: String = "studio_knob",
) {
    val tokens = PulseForgeTheme.tokens
    var showDialog by remember { mutableStateOf(false) }
    var dialogText by remember { mutableStateOf("") }
    var dragOriginX by remember { mutableFloatStateOf(0f) }
    var localValue by remember(value) { mutableFloatStateOf(value) }
    val normalized = ((value - min) / (max - min).coerceAtLeast(0.0001f)).coerceIn(0f, 1f)
    val cdText = stringResource(R.string.cd_knob_value, label, valueText)

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
            .testTag(testTag)
            .semantics { contentDescription = cdText },
    ) {
        Canvas(
            modifier = Modifier
                .size(size)
                .pointerInput(min, max, defaultValue) {
                    detectTapGestures(
                        onDoubleTap = {
                            onValueChange(defaultValue)
                            onValueChangeFinished()
                        },
                        onTap = {
                            dialogText = if (abs(max - min) >= 20f) {
                                "%.0f".format(value)
                            } else {
                                "%.2f".format(value)
                            }
                            showDialog = true
                        },
                    )
                }
                .pointerInput(min, max) {
                    detectVerticalDragGestures(
                        onDragStart = { offset ->
                            dragOriginX = offset.x
                            localValue = value
                        },
                        onDragEnd = { onValueChangeFinished() },
                        onVerticalDrag = { change, dragAmount ->
                            change.consume()
                            // Éloigner le doigt horizontalement augmente la précision (réglage fin)
                            val horizDist = abs(change.position.x - dragOriginX)
                            val precision = when {
                                horizDist > 160f -> 0.12f
                                horizDist > 80f -> 0.35f
                                else -> 1f
                            }
                            val range = max - min
                            val delta = (-dragAmount / 200f) * range * precision
                            localValue = (localValue + delta).coerceIn(min, max)
                            onValueChange(localValue)
                        },
                    )
                },
        ) {
            val strokeW = this.size.minDimension * 0.11f
            val inset = strokeW * 1.15f
            val arcSize = Size(this.size.width - inset * 2f, this.size.height - inset * 2f)
            val topLeft = Offset(inset, inset)
            val center = Offset(this.size.width / 2f, this.size.height / 2f)
            val startAngle = 135f
            val sweepTotal = 270f

            // Corps interne sombre
            drawCircle(
                color = tokens.surfaceHighest,
                radius = arcSize.width * 0.42f,
                center = center,
            )
            // Piste d'arrière-plan
            drawArc(
                color = tokens.borderBright,
                startAngle = startAngle,
                sweepAngle = sweepTotal,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(width = strokeW, cap = StrokeCap.Round),
            )
            // Arc actif néon
            drawArc(
                color = accentColor,
                startAngle = startAngle,
                sweepAngle = sweepTotal * normalized,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(width = strokeW, cap = StrokeCap.Round),
            )
            // Indicateur aiguille
            val angleRad = (startAngle + sweepTotal * normalized) * (PI / 180.0)
            val rInner = arcSize.width * 0.10f
            val rOuter = arcSize.width * 0.34f
            drawLine(
                color = tokens.textPrimary,
                start = Offset(
                    center.x + (cos(angleRad) * rInner).toFloat(),
                    center.y + (sin(angleRad) * rInner).toFloat(),
                ),
                end = Offset(
                    center.x + (cos(angleRad) * rOuter).toFloat(),
                    center.y + (sin(angleRad) * rOuter).toFloat(),
                ),
                strokeWidth = strokeW * 0.65f,
                cap = StrokeCap.Round,
            )
        }
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = tokens.textSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = valueText,
            style = MaterialTheme.typography.labelSmall,
            color = accentColor,
            maxLines = 1,
        )
    }

    if (showDialog) {
        val focusManager = LocalFocusManager.current
        val keyboardController = LocalSoftwareKeyboardController.current
        val closeDialog: () -> Unit = {
            focusManager.clearFocus(force = true)
            keyboardController?.hide()
            showDialog = false
        }
        DisposableEffect(Unit) {
            onDispose {
                keyboardController?.hide()
            }
        }
        AlertDialog(
            onDismissRequest = closeDialog,
            containerColor = tokens.surfaceElevated,
            title = { Text(label, style = MaterialTheme.typography.titleMedium) },
            text = {
                Column {
                    OutlinedTextField(
                        value = dialogText,
                        onValueChange = { dialogText = it },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "$min .. $max",
                        style = MaterialTheme.typography.labelSmall,
                        color = tokens.textMuted,
                    )
                }
            },
            confirmButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(
                        onClick = {
                            onValueChange(defaultValue)
                            onValueChangeFinished()
                            closeDialog()
                        },
                    ) { Text(stringResource(R.string.action_reset)) }
                    TextButton(
                        onClick = {
                            val parsed = dialogText.replace(',', '.').toFloatOrNull()
                            if (parsed != null) {
                                onValueChange(parsed.coerceIn(min, max))
                                onValueChangeFinished()
                            }
                            closeDialog()
                        },
                    ) { Text(stringResource(R.string.action_apply)) }
                }
            },
            dismissButton = {
                TextButton(onClick = closeDialog) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        )
    }
}
