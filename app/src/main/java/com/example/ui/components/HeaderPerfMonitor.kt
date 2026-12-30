package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Healing
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.audio.AudioEngineStats
import com.example.ui.theme.PulseForgeTheme
import kotlin.math.roundToInt

private const val SPARKLINE_CAPACITY = 28

/**
 * Moniteur temps réel ultra-léger CPU & tampon audio intégré à l'en-tête.
 * Un appui ouvre le détail (sparkline DSP, remplissage tampon, RAM JVM, actions rapides).
 */
@Composable
fun HeaderPerfMonitor(
    stats: AudioEngineStats,
    onOpenDiagnostic: () -> Unit,
    onStabilizeAudio: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val tokens = PulseForgeTheme.tokens
    var expanded by remember { mutableStateOf(false) }

    // Tampons circulaires réutilisés sans allocation par image (idéal 4 Go RAM)
    val cpuHistory = remember { FloatArray(SPARKLINE_CAPACITY) }
    val bufHistory = remember { FloatArray(SPARKLINE_CAPACITY) }
    var historyHead by remember { mutableIntStateOf(0) }
    var historyCount by remember { mutableIntStateOf(0) }

    LaunchedEffect(stats.cpuLoadPercent, stats.bufferLoadPercent, stats.isRunning) {
        if (stats.isRunning || historyCount == 0) {
            cpuHistory[historyHead] = (stats.cpuLoadPercent / 100f).coerceIn(0f, 1f)
            bufHistory[historyHead] = (stats.bufferLoadPercent / 100f).coerceIn(0f, 1f)
            historyHead = (historyHead + 1) % SPARKLINE_CAPACITY
            if (historyCount < SPARKLINE_CAPACITY) historyCount++
        }
    }

    val cpuPct = stats.cpuLoadPercent.roundToInt().coerceIn(0, 100)
    val cpuPeakPct = maxOf(stats.cpuPeakPercent, stats.cpuLoadPercent).roundToInt().coerceIn(0, 100)
    val bufPct = stats.bufferLoadPercent.roundToInt().coerceIn(0, 100)
    val ramPct = if (stats.maxMemoryMb > 0) {
        ((stats.usedMemoryMb.toFloat() / stats.maxMemoryMb.toFloat()) * 100f).roundToInt().coerceIn(0, 100)
    } else {
        0
    }

    val cpuColor = when {
        cpuPct >= 75 -> tokens.accentDanger
        cpuPct >= 50 -> tokens.accentWarning
        else -> tokens.accentSuccess
    }
    val bufColor = when {
        stats.underrunCount > 0 -> tokens.accentDanger
        stats.isPlaying && bufPct < 25 -> tokens.accentDanger
        stats.isPlaying && bufPct < 45 -> tokens.accentWarning
        else -> tokens.accentPrimary
    }
    val ramColor = when {
        ramPct >= 85 -> tokens.accentDanger
        ramPct >= 65 -> tokens.accentWarning
        else -> tokens.accentSecondary
    }
    val isSoundActive = stats.isPlaying || stats.activeVoices > 0 || stats.testSineEnabled
    val alertActive = stats.underrunCount > 0 || (isSoundActive && cpuPct >= 75) || stats.isClipping
    val borderColor = if (alertActive) tokens.accentDanger.copy(alpha = 0.85f) else tokens.border

    val cdText = stringResource(
        R.string.header_perf_cd,
        cpuPct,
        bufPct,
        stats.bufferFrames,
        stats.underrunCount,
    )

    val tabularMicroStyle = remember {
        TextStyle(
            fontSize = 9.sp,
            lineHeight = 10.sp,
            fontWeight = FontWeight.Bold,
            fontFeatureSettings = "tnum",
        )
    }

    Box(modifier = modifier) {
        Surface(
            color = tokens.surfaceElevated,
            shape = RoundedCornerShape(8.dp),
            modifier = Modifier
                .minimumInteractiveComponentSize()
                .width(114.dp)
                .border(1.dp, borderColor, RoundedCornerShape(8.dp))
                .clip(RoundedCornerShape(8.dp))
                .clickable { expanded = true }
                .semantics { contentDescription = cdText }
                .testTag("header_perf_monitor"),
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(3.dp),
                modifier = Modifier.padding(horizontal = 7.dp, vertical = 5.dp),
            ) {
                // Ligne CPU DSP + barre avec repère de crête
                MiniMeterRow(
                    label = stringResource(R.string.header_perf_cpu_short),
                    valueText = "$cpuPct%",
                    fraction = (stats.cpuLoadPercent / 100f).coerceIn(0f, 1f),
                    peakFraction = (maxOf(stats.cpuPeakPercent, stats.cpuLoadPercent) / 100f).coerceIn(0f, 1f),
                    color = cpuColor,
                    trackColor = tokens.surfaceHighest,
                    labelColor = tokens.textMuted,
                    textStyle = tabularMicroStyle,
                    valueTag = "header_perf_cpu_value",
                )
                // Ligne BUF (remplissage tampon audio) + alerte coupure
                MiniMeterRow(
                    label = stringResource(R.string.header_perf_buf_short),
                    valueText = "$bufPct%",
                    fraction = (stats.bufferLoadPercent / 100f).coerceIn(0f, 1f),
                    peakFraction = -1f,
                    color = bufColor,
                    trackColor = tokens.surfaceHighest,
                    labelColor = if (stats.underrunCount > 0) tokens.accentDanger else tokens.textMuted,
                    textStyle = tabularMicroStyle,
                    showAlertDot = stats.underrunCount > 0,
                    valueTag = "header_perf_buf_value",
                )
            }
        }

        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            containerColor = tokens.surfaceElevated,
            modifier = Modifier
                .width(268.dp)
                .border(1.dp, tokens.borderBright, RoundedCornerShape(12.dp))
                .testTag("header_perf_popup"),
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            ) {
                // En-tête + palier matériel actif
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = stringResource(R.string.header_perf_title),
                        style = MaterialTheme.typography.titleSmall,
                        color = tokens.textPrimary,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Surface(
                        color = (if (stats.isEcoMode) tokens.accentSuccess else tokens.accentPrimary).copy(alpha = 0.16f),
                        shape = RoundedCornerShape(6.dp),
                    ) {
                        Text(
                            text = stats.performanceTierLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (stats.isEcoMode) tokens.accentSuccess else tokens.accentPrimary,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                        )
                    }
                }

                // Sparkline CPU & BUF temps réel
                PerfSparkline(
                    cpuHistory = cpuHistory,
                    bufHistory = bufHistory,
                    head = historyHead,
                    count = historyCount,
                    cpuColor = cpuColor,
                    bufColor = bufColor,
                    gridColor = tokens.border,
                    bgColor = tokens.surface,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .clip(RoundedCornerShape(8.dp)),
                )

                // Détail CPU + voix actives
                MetricDetailBlock(
                    title = stringResource(R.string.header_perf_cpu_detail, cpuPeakPct),
                    rightPrimary = "$cpuPct%",
                    rightSecondary = stringResource(R.string.header_perf_voices_fmt, stats.activeVoices, stats.maxVoices),
                    fraction = (stats.cpuLoadPercent / 100f).coerceIn(0f, 1f),
                    accent = cpuColor,
                    trackColor = tokens.surfaceHighest,
                )

                // Détail tampon audio + latence + coupures
                val bufTitle = if (stats.bufferCapacityFrames > 0) {
                    stringResource(R.string.header_perf_buf_detail, stats.bufferFrames, stats.bufferCapacityFrames)
                } else {
                    stringResource(R.string.header_perf_buf_no_cap, stats.bufferFrames)
                }
                MetricDetailBlock(
                    title = bufTitle,
                    rightPrimary = "$bufPct%",
                    rightSecondary = stringResource(R.string.header_perf_latency_fmt, stats.estimatedLatencyMs),
                    fraction = (stats.bufferLoadPercent / 100f).coerceIn(0f, 1f),
                    accent = bufColor,
                    trackColor = tokens.surfaceHighest,
                )

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = stringResource(R.string.header_perf_underruns_fmt, stats.underrunCount),
                        style = MaterialTheme.typography.labelSmall,
                        color = if (stats.underrunCount > 0) tokens.accentDanger else tokens.accentSuccess,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = stats.activeFormatLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = tokens.textMuted,
                    )
                }

                // Détail Mémoire JVM
                MetricDetailBlock(
                    title = stringResource(R.string.header_perf_ram_detail, stats.usedMemoryMb, stats.maxMemoryMb),
                    rightPrimary = "$ramPct%",
                    rightSecondary = if (stats.fxBufferKb > 0) "FX ${stats.fxBufferKb} Ko" else "",
                    fraction = (ramPct / 100f).coerceIn(0f, 1f),
                    accent = ramColor,
                    trackColor = tokens.surfaceHighest,
                )

                HorizontalDivider(color = tokens.border)

                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    TextButton(
                        onClick = {
                            expanded = false
                            onOpenDiagnostic()
                        },
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("header_perf_diag_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Speed,
                            contentDescription = null,
                            tint = tokens.accentPrimary,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = stringResource(R.string.header_perf_open_diag),
                            style = MaterialTheme.typography.labelSmall,
                            color = tokens.accentPrimary,
                            maxLines = 1,
                        )
                    }
                    TextButton(
                        onClick = {
                            expanded = false
                            onStabilizeAudio()
                        },
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("header_perf_stabilize_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Healing,
                            contentDescription = null,
                            tint = tokens.accentWarning,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = stringResource(R.string.header_perf_stabilize),
                            style = MaterialTheme.typography.labelSmall,
                            color = tokens.accentWarning,
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MiniMeterRow(
    label: String,
    valueText: String,
    fraction: Float,
    peakFraction: Float,
    color: Color,
    trackColor: Color,
    labelColor: Color,
    textStyle: TextStyle,
    valueTag: String,
    showAlertDot: Boolean = false,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        if (showAlertDot) {
            Box(
                modifier = Modifier
                    .size(5.dp)
                    .clip(CircleShape)
                    .background(color),
            )
        }
        Text(
            text = label,
            style = textStyle,
            color = labelColor,
            maxLines = 1,
            modifier = Modifier.width(if (showAlertDot) 18.dp else 23.dp),
        )
        Canvas(
            modifier = Modifier
                .weight(1f)
                .height(5.dp),
        ) {
            val r = CornerRadius(2.5.dp.toPx())
            drawRoundRect(color = trackColor, cornerRadius = r)
            if (fraction > 0.01f) {
                drawRoundRect(
                    color = color,
                    size = Size(size.width * fraction, size.height),
                    cornerRadius = r,
                )
            }
            if (peakFraction in 0.02f..1f) {
                val px = (size.width * peakFraction).coerceIn(1f, size.width - 1f)
                drawLine(
                    color = color.copy(alpha = 0.9f),
                    start = Offset(px, 0f),
                    end = Offset(px, size.height),
                    strokeWidth = 1.5.dp.toPx(),
                )
            }
        }
        Text(
            text = valueText,
            style = textStyle,
            color = color,
            textAlign = TextAlign.End,
            maxLines = 1,
            modifier = Modifier
                .width(26.dp)
                .testTag(valueTag),
        )
    }
}

@Composable
private fun MetricDetailBlock(
    title: String,
    rightPrimary: String,
    rightSecondary: String,
    fraction: Float,
    accent: Color,
    trackColor: Color,
) {
    val tokens = PulseForgeTheme.tokens
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelSmall,
                color = tokens.textSecondary,
                maxLines = 1,
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if (rightSecondary.isNotEmpty()) {
                    Text(
                        text = rightSecondary,
                        style = MaterialTheme.typography.labelSmall,
                        color = tokens.textMuted,
                        maxLines = 1,
                    )
                }
                Text(
                    text = rightPrimary,
                    style = MaterialTheme.typography.labelSmall,
                    color = accent,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                )
            }
        }
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(6.dp),
        ) {
            val r = CornerRadius(3.dp.toPx())
            drawRoundRect(color = trackColor, cornerRadius = r)
            if (fraction > 0.01f) {
                drawRoundRect(
                    color = accent,
                    size = Size(size.width * fraction, size.height),
                    cornerRadius = r,
                )
            }
        }
    }
}

@Composable
private fun PerfSparkline(
    cpuHistory: FloatArray,
    bufHistory: FloatArray,
    head: Int,
    count: Int,
    cpuColor: Color,
    bufColor: Color,
    gridColor: Color,
    bgColor: Color,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier.background(bgColor)) {
        val w = size.width
        val h = size.height
        val padV = 4.dp.toPx()
        val usableH = (h - padV * 2f).coerceAtLeast(1f)

        // Lignes repères 50 % et 75 %
        val y50 = padV + usableH * 0.5f
        val y75 = padV + usableH * 0.25f
        drawLine(gridColor.copy(alpha = 0.45f), Offset(0f, y50), Offset(w, y50), strokeWidth = 1f)
        drawLine(gridColor.copy(alpha = 0.45f), Offset(0f, y75), Offset(w, y75), strokeWidth = 1f)

        if (count < 2) return@Canvas
        val startIdx = (head - count + SPARKLINE_CAPACITY) % SPARKLINE_CAPACITY
        val stepX = w / (SPARKLINE_CAPACITY - 1).coerceAtLeast(1)

        val bufPath = Path()
        val cpuPath = Path()
        for (i in 0 until count) {
            val idx = (startIdx + i) % SPARKLINE_CAPACITY
            val x = (SPARKLINE_CAPACITY - count + i) * stepX
            val by = padV + usableH * (1f - bufHistory[idx])
            val cy = padV + usableH * (1f - cpuHistory[idx])
            if (i == 0) {
                bufPath.moveTo(x, by)
                cpuPath.moveTo(x, cy)
            } else {
                bufPath.lineTo(x, by)
                cpuPath.lineTo(x, cy)
            }
        }
        drawPath(
            path = bufPath,
            color = bufColor.copy(alpha = 0.7f),
            style = Stroke(width = 1.5.dp.toPx(), cap = StrokeCap.Round),
        )
        drawPath(
            path = cpuPath,
            color = cpuColor,
            style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round),
        )
    }
}
