package com.example.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.ai.AiQuickAction
import com.example.ai.SeqAiIntensity
import com.example.ai.SeqAiMode
import com.example.ai.SeqAiScope
import com.example.ai.TrackAiLock
import com.example.sequencer.MAX_STEPS
import com.example.sequencer.MIN_STEPS
import com.example.sequencer.PADS_PER_BANK
import com.example.sequencer.PadParams
import com.example.sequencer.PatternData
import com.example.sequencer.StepData
import com.example.sequencer.TimeSignature
import com.example.ui.components.SequencerAiGeneratorSheet
import com.example.ui.components.TrackAiControlStrip
import com.example.ui.theme.PulseForgeTheme
import kotlinx.coroutines.isActive
import kotlin.math.roundToInt

/**
 * Séquenceur polyrythmique dessiné entièrement en Canvas (1 Canvas par ligne de piste
 * au lieu de 16 composables par piste) avec tête de lecture lue en phase de dessin
 * pour garantir 0 recomposition globale pendant la lecture.
 */
@Composable
fun SequencerScreen(
    pattern: PatternData,
    pads: List<PadParams>,
    activeBank: Int,
    selectedPadIndex: Int,
    currentStep: Int,
    hasCopiedTrack: Boolean,
    onSelectBank: (Int) -> Unit,
    onSelectPad: (Int) -> Unit,
    onToggleStep: (padIndex: Int, stepIndex: Int) -> Unit,
    onSetStepActive: (padIndex: Int, stepIndex: Int, active: Boolean) -> Unit,
    onOpenStepDetail: (padIndex: Int, stepIndex: Int) -> Unit,
    onSetPatternLength: (Int) -> Unit,
    onSetTrackLength: (padIndex: Int, length: Int) -> Unit,
    onSetTimeSignature: (TimeSignature) -> Unit,
    onCopyTrack: (Int) -> Unit,
    onPasteTrack: (Int) -> Unit,
    onDuplicateTrack: (Int) -> Unit,
    onShiftTrack: (padIndex: Int, delta: Int) -> Unit,
    onReverseTrack: (Int) -> Unit,
    onClearTrack: (Int) -> Unit,
    onClearPattern: () -> Unit,
    onEditPad: (Int) -> Unit,
    modifier: Modifier = Modifier,
    isPlaying: Boolean = currentStep >= 0,
    exactStepProvider: (() -> Double)? = null,
    isAiLocked: Boolean = false,
    isAiBusy: Boolean = false,
    quickAiActions: List<AiQuickAction> = emptyList(),
    onToggleAiLock: (TrackAiLock) -> Unit = {},
    onTriggerQuickAiAction: (AiQuickAction) -> Unit = {},
    onOpenAiQuickSheet: () -> Unit = {},
    onGenerateAiVariation: (SeqAiMode, SeqAiScope, SeqAiIntensity) -> Unit = { _, _, _ -> },
    onGenerateInstantVariation: (SeqAiMode, SeqAiScope, SeqAiIntensity) -> Unit = { _, _, _ -> },
    onCancelAiGeneration: () -> Unit = {},
    onSyncAllModulesLength: (Int) -> Unit = {},
) {
    val tokens = PulseForgeTheme.tokens
    var pageIndex by remember { mutableIntStateOf(0) }
    var detailMode by remember { mutableStateOf(false) }
    var showSigDialog by remember { mutableStateOf(false) }
    var showPatLenDialog by remember { mutableStateOf(false) }
    var showAiGeneratorSheet by remember { mutableStateOf(false) }
    var editingTrackLenPad by remember { mutableStateOf<Int?>(null) }

    val pageSize = 16
    val totalPages = ((pattern.safeLength - 1) / pageSize) + 1
    val safePage = pageIndex.coerceIn(0, totalPages - 1)
    val startStep = safePage * pageSize
    val endStep = (startStep + pageSize).coerceAtMost(MAX_STEPS)
    val stepCount = (endStep - startStep).coerceAtLeast(1)
    val bankOffset = activeBank * PADS_PER_BANK
    val visiblePads = remember(bankOffset) { (bankOffset until bankOffset + PADS_PER_BANK).toList() }

    // Horloge draw-only partagée pour la tête de lecture Canvas
    val playheadFrameTick = remember { mutableLongStateOf(0L) }
    LaunchedEffect(isPlaying, exactStepProvider) {
        if (!isPlaying || exactStepProvider == null) return@LaunchedEffect
        while (isActive) {
            withFrameNanos { ns ->
                playheadFrameTick.longValue = ns
            }
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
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
        // Barre supérieure : Signature, Longueur, Page, Mode Peindre/Détail + bouton Générateur IA fixe
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier
                    .weight(1f)
                    .horizontalScroll(rememberScrollState()),
            ) {
                SeqChip(
                    label = pattern.timeSignature.displayLabel(),
                    active = true,
                    accent = tokens.accentPrimary,
                    onClick = { showSigDialog = true },
                    testTag = "seq_signature_chip",
                )
                SeqChip(
                    label = stringResource(R.string.seq_steps_count, pattern.safeLength),
                    active = false,
                    accent = tokens.accentPrimary,
                    onClick = { showPatLenDialog = true },
                    testTag = "seq_length_chip",
                )
                listOf(16, 32, 64).forEach { lenPreset ->
                    SeqChip(
                        label = "${lenPreset}p",
                        active = pattern.safeLength == lenPreset,
                        accent = tokens.accentSuccess,
                        onClick = { onSetPatternLength(lenPreset) },
                        testTag = "seq_len_${lenPreset}_chip",
                    )
                }
                SeqChip(
                    label = "Sync Tout (${pattern.safeLength}p)",
                    active = false,
                    accent = tokens.accentPrimary,
                    onClick = { onSyncAllModulesLength(pattern.safeLength) },
                    testTag = "seq_sync_all_length_chip",
                )
                SeqChip(
                    label = stringResource(if (detailMode) R.string.seq_edit_step_mode else R.string.seq_paint_mode),
                    active = detailMode,
                    accent = tokens.accentSecondary,
                    onClick = { detailMode = !detailMode },
                    testTag = "seq_mode_chip",
                )
                SeqChip(
                    label = if (activeBank == 0) stringResource(R.string.pads_bank_a) else stringResource(R.string.pads_bank_b),
                    active = activeBank == 1,
                    accent = tokens.accentWarning,
                    onClick = { onSelectBank(if (activeBank == 0) 1 else 0) },
                    testTag = "seq_bank_chip",
                )
                if (totalPages > 1) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = { pageIndex = (safePage - 1).coerceAtLeast(0) },
                            enabled = safePage > 0,
                        ) {
                            Icon(Icons.Filled.ChevronLeft, contentDescription = "Page précédente")
                        }
                        Text(
                            text = stringResource(R.string.seq_page_label, safePage + 1, totalPages),
                            style = MaterialTheme.typography.labelMedium,
                            color = tokens.textPrimary,
                        )
                        IconButton(
                            onClick = { pageIndex = (safePage + 1).coerceAtMost(totalPages - 1) },
                            enabled = safePage < totalPages - 1,
                        ) {
                            Icon(Icons.Filled.ChevronRight, contentDescription = "Page suivante")
                        }
                    }
                }
            }

            // Bouton générateur IA de variations et fills (toujours visible sans défilement)
            val aiButtonColor = if (isAiBusy) tokens.accentDanger else tokens.accentSecondary
            val aiCd = stringResource(R.string.seq_ai_generate_cd)
            Surface(
                color = aiButtonColor.copy(alpha = 0.22f),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .border(1.5.dp, aiButtonColor, RoundedCornerShape(10.dp))
                    .clip(RoundedCornerShape(10.dp))
                    .semantics { contentDescription = aiCd }
                    .clickable {
                        if (isAiBusy) onCancelAiGeneration() else showAiGeneratorSheet = true
                    }
                    .testTag("seq_ai_generate_button"),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                ) {
                    if (isAiBusy) {
                        CircularProgressIndicator(
                            color = aiButtonColor,
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(14.dp),
                        )
                        Text(
                            text = stringResource(R.string.seq_ai_stop_button),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = aiButtonColor,
                            maxLines = 1,
                            softWrap = false,
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Filled.AutoAwesome,
                            contentDescription = null,
                            tint = aiButtonColor,
                            modifier = Modifier.size(15.dp),
                        )
                        Text(
                            text = stringResource(R.string.seq_ai_generate_button),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = aiButtonColor,
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                }
            }
        }

        // Outils piste sélectionnée
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
        ) {
            val selPad = pads.getOrNull(selectedPadIndex)
            val selColor = tokens.padColors.getOrElse(selectedPadIndex) { tokens.accentPrimary }
            Text(
                text = selPad?.shortName ?: "P${selectedPadIndex + 1}",
                style = MaterialTheme.typography.labelLarge,
                color = selColor,
                modifier = Modifier.padding(horizontal = 4.dp),
            )
            IconButton(
                onClick = { onCopyTrack(selectedPadIndex) },
                modifier = Modifier.testTag("seq_copy_track"),
            ) {
                Icon(Icons.Filled.ContentCopy, contentDescription = stringResource(R.string.action_copy), tint = tokens.textSecondary, modifier = Modifier.size(18.dp))
            }
            IconButton(
                onClick = { onPasteTrack(selectedPadIndex) },
                enabled = hasCopiedTrack,
                modifier = Modifier.testTag("seq_paste_track"),
            ) {
                Icon(
                    Icons.Filled.ContentPaste,
                    contentDescription = stringResource(R.string.action_paste),
                    tint = if (hasCopiedTrack) tokens.accentPrimary else tokens.textMuted,
                    modifier = Modifier.size(18.dp),
                )
            }
            SeqChip(
                label = "×2",
                active = false,
                accent = tokens.accentPrimary,
                onClick = { onDuplicateTrack(selectedPadIndex) },
                testTag = "seq_duplicate_track",
            )
            SeqChip(
                label = "◀",
                active = false,
                accent = tokens.textPrimary,
                onClick = { onShiftTrack(selectedPadIndex, -1) },
                testTag = "seq_shift_left",
            )
            SeqChip(
                label = "▶",
                active = false,
                accent = tokens.textPrimary,
                onClick = { onShiftTrack(selectedPadIndex, 1) },
                testTag = "seq_shift_right",
            )
            SeqChip(
                label = stringResource(R.string.action_reverse),
                active = false,
                accent = tokens.accentWarning,
                onClick = { onReverseTrack(selectedPadIndex) },
                testTag = "seq_reverse_track",
            )
            SeqChip(
                label = stringResource(R.string.action_clear),
                active = false,
                accent = tokens.accentDanger,
                onClick = { onClearTrack(selectedPadIndex) },
                testTag = "seq_clear_track",
            )
            IconButton(
                onClick = onClearPattern,
                modifier = Modifier.testTag("seq_clear_pattern"),
            ) {
                Icon(Icons.Filled.DeleteSweep, contentDescription = "Vider le pattern", tint = tokens.accentDanger, modifier = Modifier.size(19.dp))
            }
        }

        // En-tête numéros de pas (sans recomposition de la tête de lecture via Canvas)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 2.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Spacer(modifier = Modifier.width(86.dp))
                Box(modifier = Modifier.weight(1f).height(20.dp)) {
                    Row(modifier = Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                        val spb = pattern.timeSignature.stepsPerBeat
                        for (s in startStep until endStep) {
                            val isBeat = s % spb == 0
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxSize()
                                    .clip(RoundedCornerShape(4.dp))
                                    .background(if (isBeat) tokens.surfaceHighest else Color.Transparent),
                            ) {
                                Text(
                                    text = "${s + 1}",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = if (isBeat) FontWeight.Bold else FontWeight.Normal,
                                    color = if (isBeat) tokens.textPrimary else tokens.textMuted,
                                )
                            }
                        }
                    }
                    // Curseur tête de lecture en phase draw
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val stepIdx = if (exactStepProvider != null && isPlaying) {
                            val _tick = playheadFrameTick.longValue
                            val exact = exactStepProvider()
                            val wrapped = ((exact % pattern.safeLength) + pattern.safeLength) % pattern.safeLength
                            wrapped.toInt()
                        } else {
                            currentStep
                        }
                        if (stepIdx in startStep until endStep) {
                            val cellW = size.width / stepCount.toFloat()
                            val x = (stepIdx - startStep) * cellW
                            drawRoundRect(
                                color = tokens.accentPrimary.copy(alpha = 0.35f),
                                topLeft = Offset(x, 0f),
                                size = Size(cellW, size.height),
                                cornerRadius = CornerRadius(4.dp.toPx(), 4.dp.toPx()),
                            )
                            drawRoundRect(
                                color = tokens.accentPrimary,
                                topLeft = Offset(x, size.height - 3.dp.toPx()),
                                size = Size(cellW, 3.dp.toPx()),
                                cornerRadius = CornerRadius(2.dp.toPx(), 2.dp.toPx()),
                            )
                        }
                    }
                }
            }
        }

        // Lignes de pistes polyrythmiques — chaque grille rendue en 1 seul Canvas
        LazyColumn(
            verticalArrangement = Arrangement.spacedBy(5.dp),
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
        ) {
            items(visiblePads, key = { it }) { padIndex ->
                val pad = pads.getOrNull(padIndex)
                val track = pattern.track(padIndex)
                val color = tokens.padColors.getOrElse(padIndex) { tokens.accentPrimary }
                val isSelected = padIndex == selectedPadIndex

                SequencerTrackRowCanvas(
                    padIndex = padIndex,
                    shortName = pad?.shortName ?: "P${padIndex + 1}",
                    trackLength = track.safeLength,
                    patternLength = pattern.safeLength,
                    color = color,
                    isSelected = isSelected,
                    isMuted = pad?.muted == true,
                    startStep = startStep,
                    stepCount = stepCount,
                    stepsPerBeat = pattern.timeSignature.stepsPerBeat,
                    fallbackCurrentStep = if (currentStep >= 0) currentStep % track.safeLength else -1,
                    isPlaying = isPlaying,
                    exactStepProvider = exactStepProvider,
                    playheadFrameTick = { playheadFrameTick.longValue },
                    steps = track.steps,
                    detailMode = detailMode,
                    onSelectTrack = { onSelectPad(padIndex) },
                    onEditTrackLength = { editingTrackLenPad = padIndex },
                    onEditPad = { onEditPad(padIndex) },
                    onToggleStep = { s -> onToggleStep(padIndex, s) },
                    onPaintStep = { s, active -> onSetStepActive(padIndex, s, active) },
                    onOpenStepDetail = { s -> onOpenStepDetail(padIndex, s) },
                )
            }
        }
    }

    if (showSigDialog) {
        TimeSignatureDialog(
            current = pattern.timeSignature,
            onSelect = {
                onSetTimeSignature(it)
                showSigDialog = false
            },
            onDismiss = { showSigDialog = false },
        )
    }

    if (showPatLenDialog) {
        LengthPickerDialog(
            title = stringResource(R.string.seq_pattern_length_title),
            current = pattern.safeLength,
            onConfirm = {
                onSetPatternLength(it)
                showPatLenDialog = false
            },
            onDismiss = { showPatLenDialog = false },
        )
    }

    editingTrackLenPad?.let { pIdx ->
        val trk = pattern.track(pIdx)
        val pName = pads.getOrNull(pIdx)?.shortName ?: "P${pIdx + 1}"
        LengthPickerDialog(
            title = stringResource(R.string.seq_track_length_title, pName),
            current = trk.safeLength,
            onConfirm = {
                onSetTrackLength(pIdx, it)
                editingTrackLenPad = null
            },
            onDismiss = { editingTrackLenPad = null },
        )
    }

    if (showAiGeneratorSheet) {
        SequencerAiGeneratorSheet(
            pattern = pattern,
            pads = pads,
            selectedPadIndex = selectedPadIndex,
            isAiLocked = isAiLocked,
            isAiBusy = isAiBusy,
            onUnlockDrums = { onToggleAiLock(TrackAiLock.DRUMS) },
            onGenerateAi = onGenerateAiVariation,
            onGenerateInstant = onGenerateInstantVariation,
            onDismiss = { showAiGeneratorSheet = false },
        )
    }
}

@Composable
private fun SequencerTrackRowCanvas(
    padIndex: Int,
    shortName: String,
    trackLength: Int,
    patternLength: Int,
    color: Color,
    isSelected: Boolean,
    isMuted: Boolean,
    startStep: Int,
    stepCount: Int,
    stepsPerBeat: Int,
    fallbackCurrentStep: Int,
    isPlaying: Boolean,
    exactStepProvider: (() -> Double)?,
    playheadFrameTick: () -> Long,
    steps: List<StepData>,
    detailMode: Boolean,
    onSelectTrack: () -> Unit,
    onEditTrackLength: () -> Unit,
    onEditPad: () -> Unit,
    onToggleStep: (Int) -> Unit,
    onPaintStep: (Int, Boolean) -> Unit,
    onOpenStepDetail: (Int) -> Unit,
) {
    val tokens = PulseForgeTheme.tokens
    val polyDiff = trackLength != patternLength
    var paintTargetValue by remember { mutableStateOf<Boolean?>(null) }

    val bgOff = tokens.surfaceElevated
    val bgBeat = tokens.surfaceHighest
    val bgOut = tokens.background.copy(alpha = 0.55f)
    val borderNorm = tokens.border
    val borderOut = tokens.border.copy(alpha = 0.35f)
    val playheadColor = tokens.textPrimary
    val badgeBg = tokens.background

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .height(48.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(if (isSelected) tokens.surfaceHighest else tokens.surface)
            .border(
                width = if (isSelected) 1.5.dp else 1.dp,
                color = if (isSelected) color.copy(alpha = 0.7f) else tokens.border,
                shape = RoundedCornerShape(8.dp),
            )
            .padding(horizontal = 3.dp),
    ) {
        // Entête piste : nom + longueur polyrythmique
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .width(82.dp)
                .clickable(onClick = onSelectTrack)
                .padding(horizontal = 4.dp),
        ) {
            Box(
                modifier = Modifier
                    .width(4.dp)
                    .height(28.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(if (isMuted) tokens.textMuted else color),
            )
            Spacer(modifier = Modifier.width(5.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = shortName,
                    style = MaterialTheme.typography.labelLarge,
                    color = if (isMuted) tokens.textMuted else tokens.textPrimary,
                    maxLines = 1,
                )
                Text(
                    text = stringResource(R.string.seq_track_len_short, trackLength),
                    style = MaterialTheme.typography.labelSmall,
                    color = if (polyDiff) tokens.accentWarning else tokens.textMuted,
                    modifier = Modifier.clickable(onClick = onEditTrackLength),
                )
            }
            IconButton(
                onClick = onEditPad,
                modifier = Modifier.minimumInteractiveComponentSize().size(28.dp),
            ) {
                Icon(
                    Icons.Filled.Tune,
                    contentDescription = "Réglages $shortName",
                    tint = tokens.textMuted,
                    modifier = Modifier.size(14.dp),
                )
            }
        }

        // Grille complète des pas dessinée en 1 seul Canvas (0 composable par case)
        val rowCd = "Grille séquenceur $shortName"
        Canvas(
            modifier = Modifier
                .weight(1f)
                .height(38.dp)
                .semantics { contentDescription = rowCd }
                .testTag("seq_row_canvas_$padIndex")
                .pointerInput(startStep, stepCount, trackLength, padIndex, detailMode, steps) {
                    detectTapGestures { offset ->
                        val cellW = size.width.toFloat() / stepCount.coerceAtLeast(1)
                        val rel = (offset.x / cellW).toInt().coerceIn(0, stepCount - 1)
                        val s = startStep + rel
                        if (s < trackLength) {
                            onSelectTrack()
                            if (detailMode) onOpenStepDetail(s) else onToggleStep(s)
                        }
                    }
                }
                .pointerInput(startStep, stepCount, trackLength, padIndex, detailMode) {
                    if (!detailMode) {
                        detectHorizontalDragGestures(
                            onDragStart = { offset ->
                                val cellW = size.width.toFloat() / stepCount.coerceAtLeast(1)
                                val rel = (offset.x / cellW).toInt().coerceIn(0, stepCount - 1)
                                val s = startStep + rel
                                if (s < trackLength) {
                                    val target = !(steps.getOrNull(s)?.active ?: false)
                                    paintTargetValue = target
                                    onPaintStep(s, target)
                                }
                            },
                            onDragEnd = { paintTargetValue = null },
                            onDragCancel = { paintTargetValue = null },
                            onHorizontalDrag = { change, _ ->
                                val target = paintTargetValue ?: return@detectHorizontalDragGestures
                                val cellW = size.width.toFloat() / stepCount.coerceAtLeast(1)
                                val rel = (change.position.x / cellW).toInt().coerceIn(0, stepCount - 1)
                                val s = startStep + rel
                                if (s < trackLength) {
                                    onPaintStep(s, target)
                                }
                            },
                        )
                    }
                },
        ) {
            val gap = 2.dp.toPx()
            val radius = CornerRadius(5.dp.toPx(), 5.dp.toPx())
            val cellW = ((size.width - gap * (stepCount - 1)) / stepCount).coerceAtLeast(2f)
            val cellH = size.height

            // Lecture de la tête de lecture uniquement en phase draw
            val playStep = if (exactStepProvider != null && isPlaying) {
                val _tick = playheadFrameTick()
                val exact = exactStepProvider()
                val wrapped = ((exact % trackLength) + trackLength) % trackLength
                wrapped.toInt()
            } else {
                fallbackCurrentStep
            }

            for (i in 0 until stepCount) {
                val s = startStep + i
                val x = i * (cellW + gap)
                val outOfTrack = s >= trackLength
                val st = if (!outOfTrack) steps.getOrNull(s) else null
                val active = st?.active == true
                val isBeat = s % stepsPerBeat == 0
                val isCurrent = !outOfTrack && playStep == s

                val fillColor = when {
                    outOfTrack -> bgOut
                    active -> color.copy(alpha = (0.38f + (st?.velocity ?: 0.85f) * 0.62f).coerceIn(0.38f, 1f))
                    isBeat -> bgBeat
                    else -> bgOff
                }
                drawRoundRect(
                    color = fillColor,
                    topLeft = Offset(x, 0f),
                    size = Size(cellW, cellH),
                    cornerRadius = radius,
                )

                val strokeColor = when {
                    isCurrent -> playheadColor
                    outOfTrack -> borderOut
                    active -> color
                    else -> borderNorm
                }
                drawRoundRect(
                    color = strokeColor,
                    topLeft = Offset(x, 0f),
                    size = Size(cellW, cellH),
                    cornerRadius = radius,
                    style = Stroke(width = if (isCurrent) 2.dp.toPx() else 1.dp.toPx()),
                )

                // Indicateur compact ratchet / probabilité (point(s) en phase draw, zéro Text composable)
                if (!outOfTrack && active && st != null) {
                    if (st.ratchet > 1) {
                        val dots = st.ratchet.coerceAtMost(4)
                        val dotR = 2.dp.toPx()
                        val totalW = dots * (dotR * 2f + 1.5.dp.toPx()) - 1.5.dp.toPx()
                        val startX = x + (cellW - totalW) * 0.5f + dotR
                        val cy = cellH * 0.5f
                        for (d in 0 until dots) {
                            drawCircle(
                                color = badgeBg,
                                radius = dotR,
                                center = Offset(startX + d * (dotR * 2f + 1.5.dp.toPx()), cy),
                            )
                        }
                    } else if (st.probability < 0.99f) {
                        drawCircle(
                            color = badgeBg,
                            radius = 3.dp.toPx(),
                            center = Offset(x + cellW * 0.5f, cellH * 0.5f),
                            style = Stroke(width = 1.5.dp.toPx()),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SeqChip(
    label: String,
    active: Boolean,
    accent: Color,
    onClick: () -> Unit,
    testTag: String,
) {
    val tokens = PulseForgeTheme.tokens
    Surface(
        color = if (active) accent.copy(alpha = 0.22f) else tokens.surfaceElevated,
        shape = RoundedCornerShape(8.dp),
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .border(1.dp, if (active) accent else tokens.border, RoundedCornerShape(8.dp))
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .testTag(testTag),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = if (active) accent else tokens.textSecondary,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
        )
    }
}

@Composable
private fun TimeSignatureDialog(
    current: TimeSignature,
    onSelect: (TimeSignature) -> Unit,
    onDismiss: () -> Unit,
) {
    val tokens = PulseForgeTheme.tokens
    var num by remember { mutableFloatStateOf(current.safeNumerator.toFloat()) }
    var den by remember { mutableIntStateOf(current.safeDenominator) }
    var triplets by remember { mutableStateOf(current.triplets) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = tokens.surfaceElevated,
        title = { Text(stringResource(R.string.seq_custom_sig_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                ) {
                    TimeSignature.PRESETS.forEach { preset ->
                        FilterChip(
                            selected = preset == current,
                            onClick = { onSelect(preset) },
                            label = { Text(preset.displayLabel()) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = tokens.accentPrimary.copy(alpha = 0.25f),
                                selectedLabelColor = tokens.accentPrimary,
                            ),
                        )
                    }
                }
                Text("${stringResource(R.string.seq_sig_numerator)} : ${num.roundToInt()}")
                Slider(
                    value = num,
                    onValueChange = { num = it },
                    valueRange = 1f..16f,
                    colors = SliderDefaults.colors(thumbColor = tokens.accentPrimary, activeTrackColor = tokens.accentPrimary),
                )
                Text(stringResource(R.string.seq_sig_denominator))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(2, 4, 8, 16).forEach { d ->
                        FilterChip(
                            selected = den == d,
                            onClick = { den = d },
                            label = { Text("/$d") },
                        )
                    }
                }
                FilterChip(
                    selected = triplets,
                    onClick = { triplets = !triplets },
                    label = { Text(stringResource(R.string.seq_triplets)) },
                    leadingIcon = { Icon(Icons.Filled.SwapHoriz, contentDescription = null) },
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onSelect(TimeSignature(num.roundToInt(), den, triplets)) }) {
                Text(stringResource(R.string.action_apply))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) }
        },
    )
}

@Composable
private fun LengthPickerDialog(
    title: String,
    current: Int,
    onConfirm: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    val tokens = PulseForgeTheme.tokens
    var temp by remember { mutableFloatStateOf(current.toFloat()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = tokens.surfaceElevated,
        title = { Text(title) },
        text = {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = "${temp.roundToInt()} pas",
                    style = MaterialTheme.typography.displaySmall,
                    color = tokens.accentPrimary,
                )
                Slider(
                    value = temp,
                    onValueChange = { temp = it },
                    valueRange = MIN_STEPS.toFloat()..MAX_STEPS.toFloat(),
                    colors = SliderDefaults.colors(thumbColor = tokens.accentPrimary, activeTrackColor = tokens.accentPrimary),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(8, 12, 16, 24, 32, 64).forEach { preset ->
                        FilterChip(
                            selected = temp.roundToInt() == preset,
                            onClick = { temp = preset.toFloat() },
                            label = { Text("$preset", style = MaterialTheme.typography.labelSmall) },
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(temp.roundToInt()) }) {
                Text(stringResource(R.string.action_apply))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) }
        },
    )
}
