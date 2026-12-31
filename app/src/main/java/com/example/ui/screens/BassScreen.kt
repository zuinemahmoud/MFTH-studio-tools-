package com.example.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.waitForUpOrCancellation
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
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
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.isActive
import com.example.ai.AiQuickAction
import com.example.ai.TrackAiLock
import com.example.instruments.BassInputMode
import com.example.instruments.BassParams
import com.example.instruments.BassPattern
import com.example.instruments.BassPreset
import com.example.instruments.BassStep
import com.example.instruments.WaveType
import com.example.music.MusicTheory
import com.example.music.MusicalScale
import com.example.ui.components.StudioKnob
import com.example.ui.components.TrackAiControlStrip
import com.example.ui.theme.PulseForgeTheme
import kotlin.math.roundToInt

@Composable
fun BassScreen(
    params: BassParams,
    pattern: BassPattern,
    currentStep: Int,
    onSelectPreset: (BassPreset) -> Unit,
    onUpdateParams: (transform: (BassParams) -> BassParams) -> Unit,
    onToggleStep: (Int) -> Unit,
    onUpdateStep: (BassStep) -> Unit,
    onNoteOn: (midiNote: Int, cents: Float, accent: Boolean, slide: Boolean) -> Unit,
    onNoteOff: () -> Unit,
    onFollowDrums: () -> Unit,
    onFollowChords: () -> Unit,
    isPlaying: Boolean = false,
    exactStepProvider: (() -> Double)? = null,
    isAiLocked: Boolean = false,
    quickAiActions: List<AiQuickAction> = emptyList(),
    onToggleAiLock: (TrackAiLock) -> Unit = {},
    onTriggerQuickAiAction: (AiQuickAction) -> Unit = {},
    onOpenAiQuickSheet: () -> Unit = {},
    onSetPatternLength: (Int) -> Unit = {},
    onSyncToSynth: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val tokens = PulseForgeTheme.tokens
    var inputMode by remember { mutableStateOf(BassInputMode.STEPS) }
    var selectedStepIdx by remember { mutableIntStateOf(0) }
    var pageIndex by remember { mutableIntStateOf(0) }
    val safeLength = pattern.safeLength
    val pageSize = 16
    val totalPages = ((safeLength - 1) / pageSize) + 1
    val safePage = pageIndex.coerceIn(0, totalPages - 1)
    val startStep = safePage * pageSize
    val endStep = (startStep + pageSize).coerceAtMost(safeLength)
    val stepCount = (endStep - startStep).coerceAtLeast(1)
    val safeSelectedStepIdx = selectedStepIdx.coerceIn(0, (safeLength - 1).coerceAtLeast(0))
    val selectedStep = pattern.stepAt(safeSelectedStepIdx)
    val accent = tokens.accentWarning

    Column(
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 10.dp, vertical = 8.dp),
    ) {
        if (quickAiActions.isNotEmpty()) {
            TrackAiControlStrip(
                lock = TrackAiLock.BASS,
                isLocked = isAiLocked,
                quickActions = quickAiActions,
                onToggleLock = onToggleAiLock,
                onTriggerQuickAction = onTriggerQuickAiAction,
                onOpenAiQuickSheet = onOpenAiQuickSheet,
            )
        }
        // Presets Basse (6)
        Row(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
        ) {
            BassPreset.entries.forEach { preset ->
                val active = params.presetId == preset.id
                FilterChip(
                    selected = active,
                    onClick = { onSelectPreset(preset) },
                    label = { Text(preset.label, style = MaterialTheme.typography.labelMedium) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = accent.copy(alpha = 0.25f),
                        selectedLabelColor = accent,
                    ),
                    modifier = Modifier.testTag("bass_preset_${preset.id}"),
                )
            }
        }

        // Boutons Suivre batterie / Suivre accords + Gamme verrouillée
        Row(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
        ) {
            Button(
                onClick = onFollowDrums,
                colors = ButtonDefaults.buttonColors(
                    containerColor = tokens.accentPrimary.copy(alpha = 0.22f),
                    contentColor = tokens.accentPrimary,
                ),
                modifier = Modifier.testTag("bass_follow_drums_button"),
            ) { Text("Suivre la batterie", style = MaterialTheme.typography.labelMedium) }

            Button(
                onClick = onFollowChords,
                colors = ButtonDefaults.buttonColors(
                    containerColor = tokens.accentSecondary.copy(alpha = 0.22f),
                    contentColor = tokens.accentSecondary,
                ),
                modifier = Modifier.testTag("bass_follow_chords_button"),
            ) { Text("Suivre les accords", style = MaterialTheme.typography.labelMedium) }

            Button(
                onClick = onSyncToSynth,
                colors = ButtonDefaults.buttonColors(
                    containerColor = tokens.accentSuccess.copy(alpha = 0.20f),
                    contentColor = tokens.accentSuccess,
                ),
                modifier = Modifier.testTag("bass_sync_to_synth_button"),
            ) { Text("Sync → Synthé", style = MaterialTheme.typography.labelMedium) }

            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Gamme", style = MaterialTheme.typography.labelSmall, color = tokens.textSecondary)
                Switch(
                    checked = params.scaleLock,
                    onCheckedChange = { onUpdateParams { p -> p.copy(scaleLock = it) } },
                    colors = SwitchDefaults.colors(checkedTrackColor = accent),
                )
            }
        }

        // Sélecteur tonalité + gamme (incl. maqâms avec quarts de ton)
        Row(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
        ) {
            MusicTheory.ROOT_NAMES.forEachIndexed { idx, name ->
                FilterChip(
                    selected = params.rootNote == idx,
                    onClick = { onUpdateParams { it.copy(rootNote = idx) } },
                    label = { Text(name, style = MaterialTheme.typography.labelSmall) },
                )
            }
        }
        Row(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
        ) {
            MusicalScale.entries.forEach { sc ->
                FilterChip(
                    selected = params.scale == sc,
                    onClick = { onUpdateParams { it.copy(scale = sc) } },
                    label = {
                        Text(
                            if (sc.isMicrotonal) "${sc.label} (¼)" else sc.label,
                            style = MaterialTheme.typography.labelSmall,
                        )
                    },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = tokens.accentSuccess.copy(alpha = 0.22f),
                        selectedLabelColor = tokens.accentSuccess,
                    ),
                )
            }
        }

        // Sélecteur de forme d'onde + modes de saisie
        Row(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
        ) {
            WaveType.entries.forEach { w ->
                FilterChip(
                    selected = params.wave == w,
                    onClick = { onUpdateParams { it.copy(wave = w) } },
                    label = { Text(w.label, style = MaterialTheme.typography.labelSmall) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = accent.copy(alpha = 0.22f),
                        selectedLabelColor = accent,
                    ),
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Legato", style = MaterialTheme.typography.labelSmall, color = tokens.textSecondary)
                Switch(
                    checked = params.legato,
                    onCheckedChange = { onUpdateParams { p -> p.copy(legato = it) } },
                    colors = SwitchDefaults.colors(checkedTrackColor = accent),
                )
            }
        }

        // Potentiomètres Basse
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(tokens.surfaceElevated)
                .border(1.dp, tokens.border, RoundedCornerShape(12.dp))
                .padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(horizontalArrangement = Arrangement.SpaceEvenly, modifier = Modifier.fillMaxWidth()) {
                StudioKnob(
                    label = "Filtre",
                    value = params.cutoffHz,
                    min = 60f,
                    max = 10000f,
                    defaultValue = 1400f,
                    valueText = if (params.cutoffHz >= 1000f) "%.1fk".format(params.cutoffHz / 1000f) else "${params.cutoffHz.roundToInt()}Hz",
                    accentColor = accent,
                    onValueChange = { v -> onUpdateParams { it.copy(cutoffHz = v) } },
                    size = 50.dp,
                )
                StudioKnob(
                    label = "Réso.",
                    value = params.resonance,
                    min = 0f,
                    max = 0.92f,
                    defaultValue = 0.42f,
                    valueText = "${(params.resonance * 100).roundToInt()}%",
                    accentColor = accent,
                    onValueChange = { v -> onUpdateParams { it.copy(resonance = v) } },
                    size = 50.dp,
                )
                StudioKnob(
                    label = "Drive",
                    value = params.drive,
                    min = 0f,
                    max = 1f,
                    defaultValue = 0.25f,
                    valueText = "${(params.drive * 100).roundToInt()}%",
                    accentColor = tokens.accentSecondary,
                    onValueChange = { v -> onUpdateParams { it.copy(drive = v) } },
                    size = 50.dp,
                )
                StudioKnob(
                    label = "Sub",
                    value = params.subLevel,
                    min = 0f,
                    max = 1f,
                    defaultValue = 0.35f,
                    valueText = "${(params.subLevel * 100).roundToInt()}%",
                    accentColor = tokens.accentPrimary,
                    onValueChange = { v -> onUpdateParams { it.copy(subLevel = v) } },
                    size = 50.dp,
                )
            }
            Row(horizontalArrangement = Arrangement.SpaceEvenly, modifier = Modifier.fillMaxWidth()) {
                StudioKnob(
                    label = "Glide",
                    value = params.glideMs,
                    min = 0f,
                    max = 350f,
                    defaultValue = 45f,
                    valueText = "${params.glideMs.roundToInt()}ms",
                    accentColor = tokens.accentPrimary,
                    onValueChange = { v -> onUpdateParams { it.copy(glideMs = v) } },
                    size = 50.dp,
                )
                StudioKnob(
                    label = "Env Filt.",
                    value = params.filterEnvAmount,
                    min = 0f,
                    max = 1f,
                    defaultValue = 0.65f,
                    valueText = "${(params.filterEnvAmount * 100).roundToInt()}%",
                    accentColor = tokens.accentSuccess,
                    onValueChange = { v -> onUpdateParams { it.copy(filterEnvAmount = v) } },
                    size = 50.dp,
                )
                StudioKnob(
                    label = "LFO",
                    value = params.lfoAmount,
                    min = 0f,
                    max = 1f,
                    defaultValue = 0.08f,
                    valueText = "${(params.lfoAmount * 100).roundToInt()}%",
                    accentColor = tokens.accentSecondary,
                    onValueChange = { v -> onUpdateParams { it.copy(lfoAmount = v) } },
                    size = 50.dp,
                )
                StudioKnob(
                    label = "Volume",
                    value = params.volume,
                    min = 0f,
                    max = 1.2f,
                    defaultValue = 0.85f,
                    valueText = "${(params.volume * 100).roundToInt()}%",
                    accentColor = accent,
                    onValueChange = { v -> onUpdateParams { it.copy(volume = v) } },
                    size = 50.dp,
                )
            }
        }

        // Onglets saisie : Grille / Piano roll / Clavier tactile
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
            BassInputMode.entries.forEach { mode ->
                FilterChip(
                    selected = inputMode == mode,
                    onClick = { inputMode = mode },
                    label = { Text(mode.label, style = MaterialTheme.typography.labelMedium) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = tokens.accentPrimary.copy(alpha = 0.22f),
                        selectedLabelColor = tokens.accentPrimary,
                    ),
                )
            }
        }

        // Longueur 16 / 32 / 64 pas & pagination 16 pas
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
        ) {
            listOf(16, 32, 64).forEach { lenPreset ->
                FilterChip(
                    selected = safeLength == lenPreset,
                    onClick = { onSetPatternLength(lenPreset) },
                    label = { Text("${lenPreset}p", style = MaterialTheme.typography.labelSmall) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = accent.copy(alpha = 0.25f),
                        selectedLabelColor = accent,
                    ),
                    modifier = Modifier.testTag("bass_len_${lenPreset}_chip"),
                )
            }
            if (totalPages > 1) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = { pageIndex = (safePage - 1).coerceAtLeast(0) },
                        enabled = safePage > 0,
                        modifier = Modifier.testTag("bass_page_prev"),
                    ) {
                        Icon(Icons.Filled.ChevronLeft, contentDescription = "Page précédente")
                    }
                    Text(
                        text = "Page ${safePage + 1}/$totalPages",
                        style = MaterialTheme.typography.labelMedium,
                        color = tokens.textPrimary,
                    )
                    IconButton(
                        onClick = { pageIndex = (safePage + 1).coerceAtMost(totalPages - 1) },
                        enabled = safePage < totalPages - 1,
                        modifier = Modifier.testTag("bass_page_next"),
                    ) {
                        Icon(Icons.Filled.ChevronRight, contentDescription = "Page suivante")
                    }
                }
            }
        }

        when (inputMode) {
            BassInputMode.STEPS -> {
                // Grille 16 pas par page dessinée sur un seul Canvas + éditeur du pas sélectionné
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    BassStepsCanvas(
                        pattern = pattern,
                        startStep = startStep,
                        stepCount = stepCount,
                        selectedStepIdx = safeSelectedStepIdx,
                        currentStep = currentStep,
                        isPlaying = isPlaying,
                        exactStepProvider = exactStepProvider,
                        accent = accent,
                        onTapStep = { s ->
                            selectedStepIdx = s
                            onToggleStep(s)
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(108.dp),
                    )

                    // Détail rapide du pas sélectionné
                    Surface(
                        color = tokens.surfaceElevated,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, tokens.border, RoundedCornerShape(10.dp)),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier
                                .padding(8.dp)
                                .horizontalScroll(rememberScrollState()),
                        ) {
                            Text(
                                "Pas ${selectedStep.index + 1} (${MusicTheory.noteLabel(selectedStep.midiNote, selectedStep.centsOffset)})",
                                style = MaterialTheme.typography.labelLarge,
                                color = accent,
                            )
                            FilterChip(
                                selected = selectedStep.accent,
                                onClick = { onUpdateStep(selectedStep.copy(active = true, accent = !selectedStep.accent)) },
                                label = { Text("Accent", style = MaterialTheme.typography.labelSmall) },
                            )
                            FilterChip(
                                selected = selectedStep.slide,
                                onClick = { onUpdateStep(selectedStep.copy(active = true, slide = !selectedStep.slide)) },
                                label = { Text("Slide", style = MaterialTheme.typography.labelSmall) },
                            )
                            FilterChip(
                                selected = false,
                                onClick = {
                                    val m = (selectedStep.midiNote - 1).coerceAtLeast(24)
                                    onUpdateStep(selectedStep.copy(active = true, midiNote = m))
                                    onNoteOn(m, selectedStep.centsOffset, selectedStep.accent, selectedStep.slide)
                                },
                                label = { Text("-1 st", style = MaterialTheme.typography.labelSmall) },
                            )
                            FilterChip(
                                selected = false,
                                onClick = {
                                    val m = (selectedStep.midiNote + 1).coerceAtMost(60)
                                    onUpdateStep(selectedStep.copy(active = true, midiNote = m))
                                    onNoteOn(m, selectedStep.centsOffset, selectedStep.accent, selectedStep.slide)
                                },
                                label = { Text("+1 st", style = MaterialTheme.typography.labelSmall) },
                            )
                        }
                    }
                }
            }

            BassInputMode.PIANO_ROLL -> {
                // Piano Roll 8 degrés × 16 pas dessiné sur un seul Canvas
                val notes = remember(params.rootNote, params.scale) {
                    (0 until 8).reversed().map { deg ->
                        MusicTheory.scaleDegreeToMidiCents(params.rootNote, params.scale, 2, deg)
                    }
                }
                BassPianoRollCanvas(
                    notes = notes,
                    pattern = pattern,
                    startStep = startStep,
                    stepCount = stepCount,
                    currentStep = currentStep,
                    isPlaying = isPlaying,
                    exactStepProvider = exactStepProvider,
                    accent = accent,
                    onTapCell = { midi, cents, s ->
                        selectedStepIdx = s
                        val st = pattern.stepAt(s)
                        val hit = st.active && st.midiNote == midi
                        if (hit) {
                            onUpdateStep(st.copy(active = false))
                        } else {
                            onUpdateStep(st.copy(active = true, midiNote = midi, centsOffset = cents))
                            onNoteOn(midi, cents, st.accent, st.slide)
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(232.dp),
                )
            }

            BassInputMode.KEYBOARD -> {
                // Clavier tactile basse (10 touches verrouillées en gamme ou chromatiques)
                Row(
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(120.dp),
                ) {
                    for (deg in 0 until 10) {
                        val (midi, cents) = if (params.scaleLock) {
                            MusicTheory.scaleDegreeToMidiCents(params.rootNote, params.scale, 2, deg)
                        } else {
                            (36 + params.rootNote + deg) to 0f
                        }
                        Box(
                            contentAlignment = Alignment.BottomCenter,
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxSize()
                                .clip(RoundedCornerShape(8.dp))
                                .background(tokens.surfaceHighest)
                                .border(1.dp, accent.copy(alpha = 0.7f), RoundedCornerShape(8.dp))
                                .pointerInput(midi, cents) {
                                    awaitPointerEventScope {
                                        while (true) {
                                            awaitFirstDown(requireUnconsumed = false)
                                            onNoteOn(midi, cents, false, false)
                                            waitForUpOrCancellation()
                                            onNoteOff()
                                        }
                                    }
                                }
                                .padding(bottom = 10.dp),
                        ) {
                            Text(
                                text = MusicTheory.noteLabel(midi, cents),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = accent,
                            )
                        }
                    }
                }
            }
        }
        Spacer(modifier = Modifier.height(10.dp))
    }
}

@Composable
private fun BassStepsCanvas(
    pattern: BassPattern,
    startStep: Int,
    stepCount: Int,
    selectedStepIdx: Int,
    currentStep: Int,
    isPlaying: Boolean,
    exactStepProvider: (() -> Double)?,
    accent: Color,
    onTapStep: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val tokens = PulseForgeTheme.tokens
    val textMeasurer = rememberTextMeasurer()
    val frameTick = remember { mutableLongStateOf(0L) }
    val currentOnTap by rememberUpdatedState(onTapStep)
    val currentStartStep by rememberUpdatedState(startStep)
    val currentStepCount by rememberUpdatedState(stepCount)

    LaunchedEffect(isPlaying, exactStepProvider) {
        if (!isPlaying || exactStepProvider == null) return@LaunchedEffect
        while (isActive) {
            withFrameNanos { ns -> frameTick.longValue = ns }
        }
    }

    val numStyle = remember { TextStyle(fontSize = 10.sp, fontWeight = FontWeight.Bold) }
    val noteStyle = remember { TextStyle(fontSize = 9.sp, fontWeight = FontWeight.Medium) }

    Canvas(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(tokens.surface)
            .border(1.dp, tokens.border, RoundedCornerShape(10.dp))
            .padding(4.dp)
            .pointerInput(Unit) {
                detectTapGestures { offset ->
                    val count = currentStepCount.coerceIn(1, 16)
                    val cols = if (count >= 8) 8 else count
                    val rows = if (count > 8) 2 else 1
                    val col = ((offset.x / size.width.coerceAtLeast(1)) * cols).toInt().coerceIn(0, cols - 1)
                    val row = ((offset.y / size.height.coerceAtLeast(1)) * rows).toInt().coerceIn(0, rows - 1)
                    val rel = row * cols + col
                    if (rel < count) {
                        currentOnTap(currentStartStep + rel)
                    }
                }
            }
            .testTag("bass_steps_canvas"),
    ) {
        val _tick = frameTick.longValue
        val safeLen = pattern.safeLength.coerceAtLeast(1)
        val liveStep = if (isPlaying && exactStepProvider != null) {
            (((exactStepProvider() % safeLen) + safeLen) % safeLen).toInt()
        } else if (currentStep >= 0) {
            currentStep % safeLen
        } else {
            -1
        }

        val count = stepCount.coerceIn(1, 16)
        val cols = if (count >= 8) 8 else count
        val rows = if (count > 8) 2 else 1
        val gapX = 4.dp.toPx()
        val gapY = 5.dp.toPx()
        val cellW = (size.width - gapX * (cols - 1)) / cols
        val cellH = (size.height - gapY * (rows - 1)) / rows
        val radius = CornerRadius(6.dp.toPx(), 6.dp.toPx())

        for (i in 0 until count) {
            val s = startStep + i
            val row = i / cols
            val col = i % cols
            val x = col * (cellW + gapX)
            val y = row * (cellH + gapY)
            val st = pattern.stepAt(s)
            val isSelected = s == selectedStepIdx
            val isCur = liveStep == s

            val bg = when {
                st.active -> accent.copy(alpha = if (st.accent) 0.92f else 0.58f)
                s % 4 == 0 -> tokens.surfaceHighest
                else -> tokens.surfaceElevated
            }
            val borderColor = when {
                isCur -> tokens.textPrimary
                isSelected -> accent
                st.active -> accent
                else -> tokens.border
            }
            drawRoundRect(
                color = bg,
                topLeft = Offset(x, y),
                size = Size(cellW, cellH),
                cornerRadius = radius,
            )
            drawRoundRect(
                color = borderColor,
                topLeft = Offset(x, y),
                size = Size(cellW, cellH),
                cornerRadius = radius,
                style = Stroke(width = if (isCur || isSelected) 2.dp.toPx() else 1.dp.toPx()),
            )

            val numColor = if (st.active) tokens.background else tokens.textMuted
            val numLayout = textMeasurer.measure("${s + 1}", style = numStyle.copy(color = numColor))
            drawText(
                textLayoutResult = numLayout,
                topLeft = Offset(x + (cellW - numLayout.size.width) * 0.5f, y + cellH * 0.16f),
            )
            val label = if (st.active) MusicTheory.noteLabel(st.midiNote, st.centsOffset) else if (st.slide) "~" else ""
            if (label.isNotEmpty()) {
                val lblColor = if (st.active) tokens.background else tokens.textSecondary
                val lblLayout = textMeasurer.measure(label, style = noteStyle.copy(color = lblColor))
                drawText(
                    textLayoutResult = lblLayout,
                    topLeft = Offset(x + (cellW - lblLayout.size.width) * 0.5f, y + cellH * 0.54f),
                )
            }
        }
    }
}

@Composable
private fun BassPianoRollCanvas(
    notes: List<Pair<Int, Float>>,
    pattern: BassPattern,
    startStep: Int,
    stepCount: Int,
    currentStep: Int,
    isPlaying: Boolean,
    exactStepProvider: (() -> Double)?,
    accent: Color,
    onTapCell: (midi: Int, cents: Float, step: Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val tokens = PulseForgeTheme.tokens
    val textMeasurer = rememberTextMeasurer()
    val frameTick = remember { mutableLongStateOf(0L) }
    val currentOnTap by rememberUpdatedState(onTapCell)
    val currentNotes by rememberUpdatedState(notes)
    val currentStartStep by rememberUpdatedState(startStep)
    val currentStepCount by rememberUpdatedState(stepCount)

    LaunchedEffect(isPlaying, exactStepProvider) {
        if (!isPlaying || exactStepProvider == null) return@LaunchedEffect
        while (isActive) {
            withFrameNanos { ns -> frameTick.longValue = ns }
        }
    }

    val labels = remember(notes) {
        notes.map { (midi, cents) -> MusicTheory.noteLabel(midi, cents) }
    }
    val labelStyle = remember(tokens.textSecondary) {
        TextStyle(color = tokens.textSecondary, fontSize = 9.sp, fontWeight = FontWeight.SemiBold)
    }

    Canvas(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(tokens.surface)
            .border(1.dp, tokens.border, RoundedCornerShape(10.dp))
            .padding(6.dp)
            .pointerInput(Unit) {
                detectTapGestures { offset ->
                    val labelW = 36.dp.toPx()
                    if (offset.x < labelW) return@detectTapGestures
                    val gridW = (size.width - labelW).coerceAtLeast(1f)
                    val rows = currentNotes.size.coerceAtLeast(1)
                    val cols = currentStepCount.coerceIn(1, 16)
                    val row = ((offset.y / size.height.coerceAtLeast(1)) * rows).toInt().coerceIn(0, rows - 1)
                    val col = (((offset.x - labelW) / gridW) * cols).toInt().coerceIn(0, cols - 1)
                    val (midi, cents) = currentNotes[row]
                    currentOnTap(midi, cents, currentStartStep + col)
                }
            }
            .testTag("bass_piano_roll_canvas"),
    ) {
        val _tick = frameTick.longValue
        val rows = notes.size.coerceAtLeast(1)
        val cols = stepCount.coerceIn(1, 16)
        val labelW = 36.dp.toPx()
        val gap = 2.dp.toPx()
        val gridW = (size.width - labelW).coerceAtLeast(1f)
        val cellW = (gridW - gap * (cols - 1)) / cols
        val cellH = (size.height - gap * (rows - 1)) / rows
        val radius = CornerRadius(3.dp.toPx(), 3.dp.toPx())

        val safeLen = pattern.safeLength.coerceAtLeast(1)
        val exactStep = if (isPlaying && exactStepProvider != null) {
            ((exactStepProvider() % safeLen) + safeLen) % safeLen
        } else if (currentStep >= 0) {
            (currentStep % safeLen).toDouble()
        } else {
            -1.0
        }
        val activeAbsStep = exactStep.toInt()

        for (r in 0 until rows) {
            val y = r * (cellH + gap)
            val (midi, _) = notes[r]
            val layout = textMeasurer.measure(labels[r], style = labelStyle)
            drawText(
                textLayoutResult = layout,
                topLeft = Offset(2.dp.toPx(), y + (cellH - layout.size.height) * 0.5f),
            )
            for (c in 0 until cols) {
                val s = startStep + c
                val x = labelW + c * (cellW + gap)
                val st = pattern.stepAt(s)
                val hit = st.active && st.midiNote == midi
                val isCur = activeAbsStep == s
                val bg = when {
                    hit -> accent
                    isCur -> tokens.surfaceHighest
                    s % 4 == 0 -> tokens.surfaceElevated
                    else -> tokens.background
                }
                drawRoundRect(
                    color = bg,
                    topLeft = Offset(x, y),
                    size = Size(cellW, cellH),
                    cornerRadius = radius,
                )
                drawRoundRect(
                    color = if (hit) accent else tokens.border,
                    topLeft = Offset(x, y),
                    size = Size(cellW, cellH),
                    cornerRadius = radius,
                    style = Stroke(width = 1.dp.toPx()),
                )
            }
        }

        val localExact = exactStep - startStep
        if (isPlaying && localExact >= 0.0 && localExact < cols) {
            val playheadX = labelW + localExact.toFloat() * (cellW + gap)
            drawLine(
                color = tokens.textPrimary.copy(alpha = 0.85f),
                start = Offset(playheadX, 0f),
                end = Offset(playheadX, size.height),
                strokeWidth = 2.dp.toPx(),
            )
        }
    }
}
