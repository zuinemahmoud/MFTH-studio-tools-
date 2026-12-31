package com.example.ui.screens

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.changedToDown
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.ai.AiQuickAction
import com.example.ai.TrackAiLock
import com.example.sequencer.DrumKitType
import com.example.sequencer.PADS_PER_BANK
import com.example.sequencer.PadParams
import com.example.sequencer.QuantizeAmount
import com.example.ui.components.TrackAiControlStrip
import com.example.ui.theme.PulseForgeTheme
import kotlinx.coroutines.delay

@Composable
fun PadsScreen(
    pads: List<PadParams>,
    activeBank: Int,
    selectedPadIndex: Int,
    kitType: DrumKitType,
    isRecording: Boolean,
    quantizePercent: Int,
    hapticsEnabled: Boolean,
    padHitCounters: Map<Int, Long>,
    onSelectBank: (Int) -> Unit,
    onHitPad: (padIndex: Int, rawVelocity: Float) -> Unit,
    onSelectKit: (DrumKitType) -> Unit,
    onSelectQuantize: (Int) -> Unit,
    onToggleMute: (Int) -> Unit,
    onToggleSolo: (Int) -> Unit,
    onEditPad: (Int) -> Unit,
    isAiLocked: Boolean = false,
    quickAiActions: List<AiQuickAction> = emptyList(),
    onToggleAiLock: (TrackAiLock) -> Unit = {},
    onTriggerQuickAiAction: (AiQuickAction) -> Unit = {},
    onOpenAiQuickSheet: () -> Unit = {},
    onAutoPopulateFromLibrary: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val tokens = PulseForgeTheme.tokens
    val haptics = LocalHapticFeedback.current
    val bankOffset = activeBank * PADS_PER_BANK
    val selectedPad = pads.getOrNull(selectedPadIndex) ?: pads.firstOrNull()
    val selColor = tokens.padColors.getOrElse(selectedPadIndex) { tokens.accentPrimary }

    // Suivi multitouch réel : chaque pointeur est associé à son pad
    val activePointers = remember { mutableStateMapOf<Long, Int>() }
    val pointerDownTime = remember { mutableStateMapOf<Long, Long>() }
    val padFlash = remember { mutableStateMapOf<Int, Boolean>() }
    var gridSize by remember { mutableStateOf(IntSize.Zero) }

    LaunchedEffect(padHitCounters) {
        if (padHitCounters.isNotEmpty()) {
            delay(110)
            padFlash.clear()
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (quickAiActions.isNotEmpty()) {
            TrackAiControlStrip(
                lock = TrackAiLock.DRUMS,
                isLocked = isAiLocked,
                quickActions = quickAiActions,
                onToggleLock = onToggleAiLock,
                onTriggerQuickAction = onTriggerQuickAiAction,
                onOpenAiQuickSheet = onOpenAiQuickSheet,
            )
        }
        // Sélecteur de Kit + badge approximation si Maroc Synth
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
        ) {
            DrumKitType.entries.forEach { kit ->
                val selected = kit == kitType
                FilterChip(
                    selected = selected,
                    onClick = { onSelectKit(kit) },
                    label = {
                        Text(
                            text = stringResource(kit.labelRes),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                        )
                    },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = tokens.accentPrimary.copy(alpha = 0.22f),
                        selectedLabelColor = tokens.accentPrimary,
                        containerColor = tokens.surfaceElevated,
                        labelColor = tokens.textSecondary,
                    ),
                    modifier = Modifier.testTag("kit_chip_${kit.id}"),
                )
            }
            FilterChip(
                selected = false,
                onClick = onAutoPopulateFromLibrary,
                label = {
                    Text(
                        text = "Auto-Kit Biblio",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                    )
                },
                colors = FilterChipDefaults.filterChipColors(
                    containerColor = tokens.accentSecondary.copy(alpha = 0.18f),
                    labelColor = tokens.accentSecondary,
                ),
                modifier = Modifier.testTag("pads_autokit_library_chip"),
            )
        }

        if (kitType.isApproximation) {
            Surface(
                color = tokens.accentWarning.copy(alpha = 0.14f),
                shape = RoundedCornerShape(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, tokens.accentWarning.copy(alpha = 0.4f), RoundedCornerShape(8.dp)),
            ) {
                Text(
                    text = stringResource(R.string.kit_moroccan_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = tokens.accentWarning,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                )
            }
        }

        // Ligne Banques A/B + Quantification REC + Panneau pad sélectionné
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            BankToggle(
                label = stringResource(R.string.pads_bank_a),
                selected = activeBank == 0,
                onClick = { onSelectBank(0) },
                testTag = "bank_a_button",
            )
            BankToggle(
                label = stringResource(R.string.pads_bank_b),
                selected = activeBank == 1,
                onClick = { onSelectBank(1) },
                testTag = "bank_b_button",
            )
            Spacer(modifier = Modifier.weight(1f))
            if (isRecording) {
                Surface(
                    color = tokens.accentDanger.copy(alpha = 0.2f),
                    shape = RoundedCornerShape(6.dp),
                    modifier = Modifier.border(1.dp, tokens.accentDanger, RoundedCornerShape(6.dp)),
                ) {
                    Text(
                        text = stringResource(R.string.pads_rec_active),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = tokens.accentDanger,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    )
                }
            } else {
                // Cycle rapide quantification
                val nextQuant = QuantizeAmount.entries.let { list ->
                    val idx = list.indexOfFirst { it.percent == quantizePercent }.coerceAtLeast(0)
                    list[(idx + 1) % list.size]
                }
                val curQuant = QuantizeAmount.fromPercent(quantizePercent)
                Surface(
                    color = tokens.surfaceElevated,
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .border(1.dp, tokens.border, RoundedCornerShape(8.dp))
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { onSelectQuantize(nextQuant.percent) }
                        .testTag("quantize_cycle_button"),
                ) {
                    Text(
                        text = stringResource(R.string.pads_quantize_label, curQuant.label),
                        style = MaterialTheme.typography.labelSmall,
                        color = tokens.textSecondary,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                    )
                }
            }
        }

        // Grille 4×4 multitouch avec vélocité verticale et appui long = éditeur
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .onSizeChanged { gridSize = it }
                .pointerInput(bankOffset, hapticsEnabled) {
                    awaitPointerEventScope {
                        while (true) {
                            val event = awaitPointerEvent()
                            val w = gridSize.width.toFloat().coerceAtLeast(1f)
                            val h = gridSize.height.toFloat().coerceAtLeast(1f)
                            val cellW = w / 4f
                            val cellH = h / 4f

                            for (change in event.changes) {
                                if (change.changedToDown()) {
                                    val col = (change.position.x / cellW).toInt().coerceIn(0, 3)
                                    val row = (change.position.y / cellH).toInt().coerceIn(0, 3)
                                    // Ligne du bas = pads 0..3 (style MPC naturel)
                                    val visualIndex = (3 - row) * 4 + col
                                    val padIndex = bankOffset + visualIndex
                                    val localY = ((change.position.y - row * cellH) / cellH).coerceIn(0f, 1f)
                                    // Haut du pad = vélocité forte (1.0), bas = modérée (0.55) pour un jeu confortable
                                    val velocity = (1f - localY * 0.45f).coerceIn(0.55f, 1f)
                                    activePointers[change.id.value] = padIndex
                                    pointerDownTime[change.id.value] = System.currentTimeMillis()
                                    padFlash[padIndex] = true
                                    if (hapticsEnabled) {
                                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    }
                                    onHitPad(padIndex, velocity)
                                    change.consume()
                                } else if (change.changedToUpIgnoreConsumed()) {
                                    val pid = activePointers.remove(change.id.value)
                                    val downAt = pointerDownTime.remove(change.id.value) ?: 0L
                                    if (pid != null) {
                                        padFlash[pid] = false
                                        // Appui long (> 550 ms) sans bouger ouvre les réglages du pad
                                        if (System.currentTimeMillis() - downAt >= 550L) {
                                            onEditPad(pid)
                                        }
                                    }
                                } else if (event.type == PointerEventType.Move) {
                                    val downAt = pointerDownTime[change.id.value] ?: continue
                                    val pid = activePointers[change.id.value] ?: continue
                                    // Si l'utilisateur déplace loin le doigt, on annule l'appui long accidentel
                                    val col = (change.position.x / cellW).toInt().coerceIn(0, 3)
                                    val row = (change.position.y / cellH).toInt().coerceIn(0, 3)
                                    val curPad = bankOffset + (3 - row) * 4 + col
                                    if (curPad != pid && System.currentTimeMillis() - downAt > 20) {
                                        pointerDownTime.remove(change.id.value)
                                    }
                                }
                            }
                        }
                    }
                },
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                for (row in 0 until 4) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                    ) {
                        for (col in 0 until 4) {
                            val visualIndex = (3 - row) * 4 + col
                            val padIndex = bankOffset + visualIndex
                            val pad = pads.getOrNull(padIndex)
                            val color = tokens.padColors.getOrElse(padIndex) { tokens.accentPrimary }
                            val isPressed = activePointers.values.contains(padIndex) || padFlash[padIndex] == true
                            val isSelected = padIndex == selectedPadIndex

                            DrumPadCell(
                                padNumber = padIndex + 1,
                                shortName = pad?.shortName ?: "P${padIndex + 1}",
                                fullName = pad?.name ?: "Pad ${padIndex + 1}",
                                color = color,
                                isPressed = isPressed,
                                isSelected = isSelected,
                                isMuted = pad?.muted == true,
                                isSolo = pad?.solo == true,
                                chokeGroup = pad?.chokeGroup ?: 0,
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight()
                                    .testTag("drum_pad_$padIndex"),
                            )
                        }
                    }
                }
            }
        }

        // Barre du pad sélectionné (Mute, Solo, Éditer réglages)
        if (selectedPad != null) {
            Surface(
                color = tokens.surfaceElevated,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, selColor.copy(alpha = 0.5f), RoundedCornerShape(12.dp)),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.pads_selected_label, selectedPad.padIndex + 1, selectedPad.name),
                            style = MaterialTheme.typography.titleSmall,
                            color = selColor,
                            maxLines = 1,
                        )
                        Text(
                            text = stringResource(R.string.pads_velocity_hint),
                            style = MaterialTheme.typography.bodySmall,
                            color = tokens.textMuted,
                            maxLines = 1,
                        )
                    }
                    Surface(
                        color = if (selectedPad.muted) tokens.accentDanger.copy(alpha = 0.28f) else tokens.surfaceHighest,
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .border(
                                1.dp,
                                if (selectedPad.muted) tokens.accentDanger else tokens.border,
                                RoundedCornerShape(8.dp),
                            )
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { onToggleMute(selectedPad.padIndex) }
                            .testTag("selected_pad_mute_button"),
                    ) {
                        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                            Text(
                                stringResource(R.string.pads_mute),
                                style = MaterialTheme.typography.labelLarge,
                                color = if (selectedPad.muted) tokens.accentDanger else tokens.textSecondary,
                            )
                        }
                    }
                    Surface(
                        color = if (selectedPad.solo) tokens.accentWarning.copy(alpha = 0.28f) else tokens.surfaceHighest,
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .border(
                                1.dp,
                                if (selectedPad.solo) tokens.accentWarning else tokens.border,
                                RoundedCornerShape(8.dp),
                            )
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { onToggleSolo(selectedPad.padIndex) }
                            .testTag("selected_pad_solo_button"),
                    ) {
                        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                            Text(
                                stringResource(R.string.pads_solo),
                                style = MaterialTheme.typography.labelLarge,
                                color = if (selectedPad.solo) tokens.accentWarning else tokens.textSecondary,
                            )
                        }
                    }
                    IconButton(
                        onClick = { onEditPad(selectedPad.padIndex) },
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(selColor.copy(alpha = 0.18f))
                            .testTag("selected_pad_edit_button"),
                    ) {
                        Icon(
                            Icons.Filled.Tune,
                            contentDescription = stringResource(R.string.pads_edit_button),
                            tint = selColor,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun BankToggle(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    testTag: String,
) {
    val tokens = PulseForgeTheme.tokens
    Surface(
        color = if (selected) tokens.accentSecondary.copy(alpha = 0.22f) else tokens.surfaceElevated,
        shape = RoundedCornerShape(8.dp),
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .border(
                1.dp,
                if (selected) tokens.accentSecondary else tokens.border,
                RoundedCornerShape(8.dp),
            )
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .testTag(testTag),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = if (selected) tokens.accentSecondary else tokens.textSecondary,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
        )
    }
}

@Composable
private fun DrumPadCell(
    padNumber: Int,
    shortName: String,
    fullName: String,
    color: Color,
    isPressed: Boolean,
    isSelected: Boolean,
    isMuted: Boolean,
    isSolo: Boolean,
    chokeGroup: Int,
    modifier: Modifier = Modifier,
) {
    val tokens = PulseForgeTheme.tokens
    val borderColor by animateColorAsState(
        targetValue = when {
            isPressed -> color
            isSelected -> color.copy(alpha = 0.8f)
            else -> tokens.borderBright
        },
        animationSpec = spring(stiffness = 700f),
        label = "pad_border",
    )
    val bgTop by animateColorAsState(
        targetValue = when {
            isPressed -> color.copy(alpha = 0.55f)
            isMuted -> tokens.surface
            else -> tokens.surfaceHighest
        },
        animationSpec = spring(stiffness = 900f),
        label = "pad_bg",
    )
    val cdText = stringResource(R.string.cd_pad, padNumber, fullName)

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(tokens.padCornerRadius))
            .background(
                Brush.verticalGradient(
                    colors = listOf(bgTop, tokens.surfaceElevated),
                ),
            )
            .border(
                width = if (isPressed || isSelected) 2.dp else 1.dp,
                color = borderColor,
                shape = RoundedCornerShape(tokens.padCornerRadius),
            )
            .semantics { contentDescription = cdText },
    ) {
        // Indicateur lumineux haut (zone fort) -> discret bas (zone doux)
        Canvas(modifier = Modifier.fillMaxSize()) {
            drawLine(
                color = color.copy(alpha = if (isPressed) 1f else 0.72f),
                start = Offset(0f, 3.dp.toPx()),
                end = Offset(size.width, 3.dp.toPx()),
                strokeWidth = 4.dp.toPx(),
            )
        }

        Column(
            verticalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier
                .fillMaxSize()
                .padding(8.dp),
        ) {
            Row(
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = padNumber.toString().padStart(2, '0'),
                    style = MaterialTheme.typography.labelSmall,
                    color = if (isPressed) tokens.textPrimary else tokens.textMuted,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                    if (chokeGroup > 0) {
                        Text(
                            text = "C$chokeGroup",
                            style = MaterialTheme.typography.labelSmall,
                            color = tokens.accentWarning,
                        )
                    }
                    if (isMuted) {
                        Text("M", style = MaterialTheme.typography.labelSmall, color = tokens.accentDanger, fontWeight = FontWeight.Bold)
                    } else if (isSolo) {
                        Text("S", style = MaterialTheme.typography.labelSmall, color = tokens.accentWarning, fontWeight = FontWeight.Bold)
                    }
                }
            }
            Column {
                Text(
                    text = shortName,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = if (isMuted) tokens.textMuted else if (isPressed) tokens.textPrimary else color,
                    maxLines = 1,
                )
                Text(
                    text = fullName,
                    style = MaterialTheme.typography.bodySmall,
                    color = tokens.textSecondary,
                    maxLines = 1,
                )
            }
        }
    }
}
