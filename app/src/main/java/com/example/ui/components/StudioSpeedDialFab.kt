package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.Grain
import androidx.compose.material.icons.filled.Healing
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.example.ai.SmartActionType
import com.example.ai.SmartRecommendation
import com.example.ui.theme.PulseForgeTheme
import kotlin.math.roundToInt

private data class SpeedDialEntry(
    val id: String,
    val label: String,
    val icon: ImageVector,
    val accent: Color,
    val onClick: () -> Unit,
)

/**
 * Bouton flottant intelligent, déplaçable (drag & drop) et contextuel :
 * - Pilule de suggestion intelligente en 1 tap selon l'écran actif ou les alertes audio
 * - Badge dynamique d'état (Alerte audio `!`, IA en cours, REC)
 * - Menu Speed Dial complet pour actions IA & qualité de vie studio
 */
@Composable
fun StudioSpeedDialOverlay(
    open: Boolean,
    onToggleOpen: () -> Unit,
    onClose: () -> Unit,
    onOpenAiQuickSheet: () -> Unit,
    onVariation: () -> Unit,
    onHumanize: () -> Unit,
    onCaptureScene: () -> Unit,
    onDuplicatePattern: () -> Unit,
    onUnmuteAll: () -> Unit,
    onOpenExport: () -> Unit,
    modifier: Modifier = Modifier,
    smartRecommendation: SmartRecommendation? = null,
    isAiBusy: Boolean = false,
    isRecording: Boolean = false,
    onExecuteSmartAction: (SmartRecommendation) -> Unit = {},
    onAutoMix: () -> Unit = {},
    onStabilizeAudio: () -> Unit = {},
) {
    val tokens = PulseForgeTheme.tokens
    val density = LocalDensity.current
    val rotation by animateFloatAsState(
        targetValue = if (open) 45f else 0f,
        animationSpec = spring(dampingRatio = 0.7f),
        label = "fab_rotation",
    )

    var dragOffsetX by remember { mutableFloatStateOf(0f) }
    var dragOffsetY by remember { mutableFloatStateOf(0f) }
    var dismissedSuggestionId by remember { mutableStateOf<String?>(null) }

    val activeRec = smartRecommendation
    val showSuggestionPill = !open && activeRec != null && dismissedSuggestionId != activeRec.id
    val hasAlert = activeRec?.isAlert == true

    val actions = buildList {
        if (activeRec != null) {
            add(
                SpeedDialEntry(
                    id = "smart",
                    label = "Malin : ${activeRec.label}",
                    icon = if (hasAlert) Icons.Filled.Healing else Icons.Filled.AutoAwesome,
                    accent = if (hasAlert) tokens.accentDanger else tokens.accentPrimary,
                    onClick = { onExecuteSmartAction(activeRec) },
                ),
            )
        }
        add(SpeedDialEntry("ai", "Assistant IA rapide", Icons.Filled.AutoAwesome, tokens.accentSecondary, onOpenAiQuickSheet))
        add(SpeedDialEntry("automix", "Auto-Mix 4 bus", Icons.Filled.Tune, tokens.accentPrimary, onAutoMix))
        add(SpeedDialEntry("variation", "Variation musicale", Icons.Filled.Shuffle, tokens.accentPrimary, onVariation))
        add(SpeedDialEntry("humanize", "Humaniser le groove", Icons.Filled.Grain, tokens.accentWarning, onHumanize))
        add(SpeedDialEntry("scene", "Capturer scène Live", Icons.Filled.BookmarkAdd, tokens.accentSuccess, onCaptureScene))
        add(SpeedDialEntry("dup", "Dupliquer pattern", Icons.Filled.ContentCopy, tokens.padColors.getOrElse(9) { tokens.accentPrimary }, onDuplicatePattern))
        add(SpeedDialEntry("unmute", "Tout démuter", Icons.Filled.VolumeUp, tokens.accentSuccess, onUnmuteAll))
        if (hasAlert) {
            add(SpeedDialEntry("stabilize", "Stabiliser la santé audio", Icons.Filled.Healing, tokens.accentDanger, onStabilizeAudio))
        }
        add(SpeedDialEntry("export", "Export & MIDI", Icons.Filled.FileDownload, tokens.textPrimary, onOpenExport))
    }

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val maxLeftPx = with(density) { (maxWidth - 88.dp).coerceAtLeast(0.dp).toPx() }
        val maxUpPx = with(density) { (maxHeight - 140.dp).coerceAtLeast(0.dp).toPx() }

        // Voile discret permettant de refermer d'un tap extérieur
        AnimatedVisibility(
            visible = open,
            enter = fadeIn(),
            exit = fadeOut(),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(tokens.background.copy(alpha = 0.58f))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onClose,
                    ),
            )
        }

        Column(
            horizontalAlignment = Alignment.End,
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .offset {
                    IntOffset(
                        x = dragOffsetX.coerceIn(-maxLeftPx, 0f).roundToInt(),
                        y = dragOffsetY.coerceIn(-maxUpPx, 0f).roundToInt(),
                    )
                }
                .padding(end = 14.dp, bottom = 14.dp),
        ) {
            AnimatedVisibility(
                visible = open,
                enter = slideInVertically(initialOffsetY = { it / 4 }) + fadeIn() + scaleIn(initialScale = 0.9f),
                exit = slideOutVertically(targetOffsetY = { it / 4 }) + fadeOut() + scaleOut(targetScale = 0.9f),
            ) {
                Column(
                    horizontalAlignment = Alignment.End,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    actions.forEach { entry ->
                        SpeedDialRow(
                            label = entry.label,
                            icon = entry.icon,
                            accent = entry.accent,
                            testTag = "fab_action_${entry.id}",
                            onClick = {
                                onClose()
                                entry.onClick()
                            },
                        )
                    }
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                // Pilule de suggestion contextuelle 1-tap
                AnimatedVisibility(
                    visible = showSuggestionPill,
                    enter = fadeIn() + scaleIn(initialScale = 0.92f),
                    exit = fadeOut() + scaleOut(targetScale = 0.92f),
                ) {
                    activeRec?.let { rec ->
                        val pillBorder = when {
                            rec.isAlert -> tokens.accentDanger
                            rec.actionType == SmartActionType.OPEN_AI_SHEET ||
                                rec.actionType == SmartActionType.QUICK_AI_ACTION -> tokens.accentSecondary
                            else -> tokens.accentPrimary
                        }
                        Surface(
                            color = tokens.surfaceElevated.copy(alpha = 0.96f),
                            shape = RoundedCornerShape(24.dp),
                            tonalElevation = 8.dp,
                            modifier = Modifier
                                .border(1.2.dp, pillBorder.copy(alpha = 0.85f), RoundedCornerShape(24.dp))
                                .widthIn(max = 228.dp),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(start = 12.dp, end = 4.dp),
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    modifier = Modifier
                                        .weight(1f, fill = false)
                                        .minimumInteractiveComponentSize()
                                        .clip(RoundedCornerShape(18.dp))
                                        .clickable { onExecuteSmartAction(rec) }
                                        .padding(vertical = 8.dp, horizontal = 2.dp)
                                        .testTag("smart_suggestion_pill"),
                                ) {
                                    Icon(
                                        imageVector = if (rec.isAlert) Icons.Filled.Warning else Icons.Filled.AutoAwesome,
                                        contentDescription = null,
                                        tint = pillBorder,
                                        modifier = Modifier.size(16.dp),
                                    )
                                    Column {
                                        Text(
                                            text = rec.label,
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.Bold,
                                            color = tokens.textPrimary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Text(
                                            text = rec.subtitle,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = tokens.textMuted,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .clip(CircleShape)
                                        .clickable { dismissedSuggestionId = rec.id }
                                        .testTag("smart_suggestion_dismiss"),
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Close,
                                        contentDescription = "Masquer la suggestion",
                                        tint = tokens.textMuted,
                                        modifier = Modifier.size(16.dp),
                                    )
                                }
                            }
                        }
                    }
                }

                // Bouton flottant intelligent principal (glisser pour déplacer)
                Box(contentAlignment = Alignment.TopEnd) {
                    val containerColor = when {
                        open -> tokens.accentSecondary
                        hasAlert -> tokens.accentDanger
                        isAiBusy -> tokens.accentSecondary
                        else -> tokens.accentPrimary
                    }
                    val contentColor = when {
                        open || hasAlert || isAiBusy -> tokens.textPrimary
                        else -> tokens.background
                    }
                    FloatingActionButton(
                        onClick = onToggleOpen,
                        shape = CircleShape,
                        containerColor = containerColor,
                        contentColor = contentColor,
                        elevation = FloatingActionButtonDefaults.elevation(defaultElevation = 8.dp),
                        modifier = Modifier
                            .pointerInput(open, maxLeftPx, maxUpPx) {
                                if (!open) {
                                    detectDragGestures { change, dragAmount ->
                                        change.consume()
                                        dragOffsetX = (dragOffsetX + dragAmount.x).coerceIn(-maxLeftPx, 0f)
                                        dragOffsetY = (dragOffsetY + dragAmount.y).coerceIn(-maxUpPx, 0f)
                                    }
                                }
                            }
                            .border(
                                1.5.dp,
                                when {
                                    hasAlert -> tokens.accentWarning
                                    isRecording -> tokens.accentDanger
                                    open -> tokens.accentSecondary
                                    else -> tokens.accentPrimary.copy(alpha = 0.85f)
                                },
                                CircleShape,
                            )
                            .testTag("studio_speed_dial_fab"),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            if (isAiBusy && !open) {
                                CircularProgressIndicator(
                                    strokeWidth = 2.dp,
                                    color = tokens.textPrimary,
                                    modifier = Modifier.size(34.dp),
                                )
                            }
                            Icon(
                                imageVector = when {
                                    open -> Icons.Filled.Add
                                    hasAlert -> Icons.Filled.Warning
                                    else -> Icons.Filled.AutoAwesome
                                },
                                contentDescription = if (open) "Fermer le bouton flottant intelligent" else "Ouvrir le bouton flottant intelligent",
                                modifier = Modifier
                                    .size(25.dp)
                                    .rotate(rotation),
                            )
                        }
                    }

                    // Badge d'état discret (Alerte `!`, REC, ou IA)
                    val badge = activeRec?.badgeText ?: if (isRecording) "REC" else null
                    if (!open && badge != null) {
                        Surface(
                            color = when {
                                hasAlert || isRecording -> tokens.accentDanger
                                else -> tokens.accentSecondary
                            },
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier
                                .border(1.dp, tokens.background, RoundedCornerShape(8.dp))
                                .padding(0.dp),
                        ) {
                            Text(
                                text = badge,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.ExtraBold,
                                color = Color.White,
                                modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SpeedDialRow(
    label: String,
    icon: ImageVector,
    accent: Color,
    testTag: String,
    onClick: () -> Unit,
) {
    val tokens = PulseForgeTheme.tokens
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(24.dp))
            .clickable(onClick = onClick)
            .testTag(testTag),
    ) {
        Surface(
            color = tokens.surfaceElevated,
            shape = RoundedCornerShape(10.dp),
            tonalElevation = 6.dp,
            modifier = Modifier.border(1.dp, tokens.borderBright, RoundedCornerShape(10.dp)),
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = tokens.textPrimary,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            )
        }
        Spacer(Modifier.width(8.dp))
        Surface(
            color = tokens.surfaceElevated,
            shape = CircleShape,
            tonalElevation = 8.dp,
            modifier = Modifier
                .size(48.dp)
                .border(1.5.dp, accent.copy(alpha = 0.8f), CircleShape),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = icon,
                    contentDescription = label,
                    tint = accent,
                    modifier = Modifier.size(22.dp),
                )
            }
        }
    }
}
