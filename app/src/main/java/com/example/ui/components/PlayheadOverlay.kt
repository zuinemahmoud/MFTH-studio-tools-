package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import kotlinx.coroutines.isActive

/**
 * Tête de lecture légère lue exclusivement en phase de dessin (Canvas) :
 * avance à 60 Hz uniquement pendant la lecture sans recomposer le reste de l'écran.
 */
@Composable
fun CanvasPlayheadOverlay(
    isPlaying: Boolean,
    exactStepProvider: () -> Double,
    startStep: Int,
    stepCount: Int,
    trackLength: Int,
    color: Color,
    modifier: Modifier = Modifier,
) {
    val frameTick = remember { mutableLongStateOf(0L) }
    LaunchedEffect(isPlaying) {
        if (!isPlaying) return@LaunchedEffect
        while (isActive) {
            withFrameNanos { ns ->
                frameTick.longValue = ns
            }
        }
    }

    Canvas(modifier = modifier) {
        if (!isPlaying || stepCount <= 0 || trackLength <= 0) return@Canvas
        // Lecture du tick uniquement en phase draw (pas de recomposition parente)
        val _tick = frameTick.longValue
        val exact = exactStepProvider()
        val wrapped = ((exact % trackLength) + trackLength) % trackLength
        val rel = wrapped - startStep
        if (rel < -0.05 || rel >= stepCount) return@Canvas

        val cellW = size.width / stepCount.toFloat()
        val x = (rel.toFloat() * cellW).coerceIn(0f, (size.width - 2f).coerceAtLeast(0f))
        val colX = (rel.toInt().coerceIn(0, stepCount - 1)) * cellW

        drawRoundRect(
            color = color.copy(alpha = 0.14f),
            topLeft = Offset(colX, 0f),
            size = Size(cellW, size.height),
            cornerRadius = CornerRadius(4f, 4f),
        )
        drawLine(
            color = color,
            start = Offset(x, 0f),
            end = Offset(x, size.height),
            strokeWidth = 3f,
        )
    }
}
