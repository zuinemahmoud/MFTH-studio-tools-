package com.example.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.isActive
import com.example.ai.AiQuickAction
import com.example.ai.TrackAiLock
import com.example.instruments.ArpMode
import com.example.instruments.FilterMode
import com.example.instruments.ModDest
import com.example.instruments.ModSlot
import com.example.instruments.ModSource
import com.example.instruments.SynthChordProgression
import com.example.instruments.SynthInputMode
import com.example.instruments.SynthParams
import com.example.instruments.SynthPattern
import com.example.instruments.SynthPreset
import com.example.instruments.WaveType
import com.example.instruments.synthChordProgressions
import com.example.music.MusicTheory
import com.example.music.MusicalScale
import com.example.ui.components.StudioKnob
import com.example.ui.components.TrackAiControlStrip
import com.example.ui.theme.PulseForgeTheme
import kotlin.math.roundToInt

@Composable
fun SynthScreen(
    params: SynthParams,
    pattern: SynthPattern,
    currentStep: Int,
    onSelectPreset: (SynthPreset) -> Unit,
    onUpdateParams: (transform: (SynthParams) -> SynthParams) -> Unit,
    onUpdateModSlot: (index: Int, slot: ModSlot) -> Unit,
    onToggleStep: (Int) -> Unit,
    onSetStepDegree: (stepIndex: Int, degree: Int) -> Unit,
    onNoteOn: (midiNote: Int, cents: Float) -> Unit,
    onNoteOff: (midiNote: Int) -> Unit,
    onPlayChord: (degree: Int) -> Unit,
    onReleaseChord: (degree: Int) -> Unit,
    onReleaseAll: () -> Unit,
    isPlaying: Boolean = false,
    exactStepProvider: (() -> Double)? = null,
    isAiLocked: Boolean = false,
    quickAiActions: List<AiQuickAction> = emptyList(),
    onToggleAiLock: (TrackAiLock) -> Unit = {},
    onTriggerQuickAiAction: (AiQuickAction) -> Unit = {},
    onOpenAiQuickSheet: () -> Unit = {},
    onApplyChordProgression: ((SynthChordProgression) -> Unit)? = null,
    onSetPatternLength: (Int) -> Unit = {},
    onSyncToBass: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val tokens = PulseForgeTheme.tokens
    var inputMode by remember { mutableStateOf(SynthInputMode.CHORDS) }
    var pageIndex by remember { mutableIntStateOf(0) }
    val safeLength = pattern.safeLength
    val pageSize = 16
    val totalPages = ((safeLength - 1) / pageSize) + 1
    val safePage = pageIndex.coerceIn(0, totalPages - 1)
    val startStep = safePage * pageSize
    val endStep = (startStep + pageSize).coerceAtMost(safeLength)
    val stepCount = (endStep - startStep).coerceAtLeast(1)
    val accent = tokens.accentSecondary
    val romanDegrees = listOf("I", "II", "III", "IV", "V", "VI", "VII")

    Column(
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 10.dp, vertical = 8.dp),
    ) {
        if (quickAiActions.isNotEmpty()) {
            TrackAiControlStrip(
                lock = TrackAiLock.SYNTH,
                isLocked = isAiLocked,
                quickActions = quickAiActions,
                onToggleLock = onToggleAiLock,
                onTriggerQuickAction = onTriggerQuickAiAction,
                onOpenAiQuickSheet = onOpenAiQuickSheet,
            )
        }
        // 6 Presets Synthé
        Row(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
        ) {
            SynthPreset.entries.forEach { preset ->
                FilterChip(
                    selected = params.presetId == preset.id,
                    onClick = { onSelectPreset(preset) },
                    label = { Text(preset.label, style = MaterialTheme.typography.labelMedium) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = accent.copy(alpha = 0.25f),
                        selectedLabelColor = accent,
                    ),
                    modifier = Modifier.testTag("synth_preset_${preset.id}"),
                )
            }
        }

        // Oscillateurs + Filtre mode + Hold + Arpégiateur
        Row(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
        ) {
            FilterMode.entries.forEach { fm ->
                FilterChip(
                    selected = params.filterMode == fm,
                    onClick = { onUpdateParams { it.copy(filterMode = fm) } },
                    label = { Text(fm.label, style = MaterialTheme.typography.labelSmall) },
                )
            }
            WaveType.entries.take(4).forEach { w ->
                FilterChip(
                    selected = params.osc1Wave == w,
                    onClick = { onUpdateParams { it.copy(osc1Wave = w) } },
                    label = { Text("O1:${w.label}", style = MaterialTheme.typography.labelSmall) },
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Hold", style = MaterialTheme.typography.labelSmall, color = tokens.textSecondary)
                Switch(
                    checked = params.holdEnabled,
                    onCheckedChange = {
                        onUpdateParams { p -> p.copy(holdEnabled = it) }
                        if (!it) onReleaseAll()
                    },
                    colors = SwitchDefaults.colors(checkedTrackColor = accent),
                )
            }
        }

        // Arpégiateur + Gamme
        Row(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
        ) {
            ArpMode.entries.forEach { arp ->
                FilterChip(
                    selected = params.arpMode == arp,
                    onClick = { onUpdateParams { it.copy(arpMode = arp) } },
                    label = { Text("Arp:${arp.label}", style = MaterialTheme.typography.labelSmall) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = tokens.accentPrimary.copy(alpha = 0.22f),
                        selectedLabelColor = tokens.accentPrimary,
                    ),
                )
            }
            MusicalScale.entries.forEach { sc ->
                FilterChip(
                    selected = params.scale == sc,
                    onClick = { onUpdateParams { it.copy(scale = sc) } },
                    label = { Text(sc.label, style = MaterialTheme.typography.labelSmall) },
                )
            }
        }

        // Tonalité + Synchronisation directe avec la Basse
        Row(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
        ) {
            FilterChip(
                selected = false,
                onClick = onSyncToBass,
                label = {
                    Text(
                        "Sync → Basse",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                    )
                },
                colors = FilterChipDefaults.filterChipColors(
                    containerColor = tokens.accentSuccess.copy(alpha = 0.20f),
                    labelColor = tokens.accentSuccess,
                ),
                modifier = Modifier.testTag("synth_sync_to_bass_button"),
            )
            MusicTheory.ROOT_NAMES.forEachIndexed { idx, name ->
                FilterChip(
                    selected = params.rootNote == idx,
                    onClick = { onUpdateParams { it.copy(rootNote = idx) } },
                    label = { Text(name, style = MaterialTheme.typography.labelSmall) },
                    modifier = Modifier.testTag("synth_root_chip_$idx"),
                )
            }
        }

        // Potentiomètres Synthé (2 Osc, Sub, Bruit, Unisson, Désaccord, Filtre, 2 ADSR, 2 LFO)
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
                    label = "Mix Osc",
                    value = params.oscMix,
                    min = 0f,
                    max = 1f,
                    defaultValue = 0.45f,
                    valueText = "${(params.oscMix * 100).roundToInt()}%",
                    accentColor = accent,
                    onValueChange = { v -> onUpdateParams { it.copy(oscMix = v) } },
                    size = 48.dp,
                )
                StudioKnob(
                    label = "Désaccord",
                    value = params.detuneCents,
                    min = 0f,
                    max = 60f,
                    defaultValue = 14f,
                    valueText = "${params.detuneCents.roundToInt()}ct",
                    accentColor = tokens.accentPrimary,
                    onValueChange = { v -> onUpdateParams { it.copy(detuneCents = v) } },
                    size = 48.dp,
                )
                StudioKnob(
                    label = "Sub",
                    value = params.subLevel,
                    min = 0f,
                    max = 1f,
                    defaultValue = 0.22f,
                    valueText = "${(params.subLevel * 100).roundToInt()}%",
                    accentColor = tokens.accentWarning,
                    onValueChange = { v -> onUpdateParams { it.copy(subLevel = v) } },
                    size = 48.dp,
                )
                StudioKnob(
                    label = "Bruit",
                    value = params.noiseLevel,
                    min = 0f,
                    max = 0.6f,
                    defaultValue = 0.05f,
                    valueText = "${(params.noiseLevel * 100).roundToInt()}%",
                    accentColor = tokens.textSecondary,
                    onValueChange = { v -> onUpdateParams { it.copy(noiseLevel = v) } },
                    size = 48.dp,
                )
            }
            Row(horizontalArrangement = Arrangement.SpaceEvenly, modifier = Modifier.fillMaxWidth()) {
                StudioKnob(
                    label = "Filtre",
                    value = params.cutoffHz,
                    min = 80f,
                    max = 14000f,
                    defaultValue = 3200f,
                    valueText = if (params.cutoffHz >= 1000f) "%.1fk".format(params.cutoffHz / 1000f) else "${params.cutoffHz.roundToInt()}Hz",
                    accentColor = accent,
                    onValueChange = { v -> onUpdateParams { it.copy(cutoffHz = v) } },
                    size = 48.dp,
                )
                StudioKnob(
                    label = "Réso.",
                    value = params.resonance,
                    min = 0f,
                    max = 0.9f,
                    defaultValue = 0.28f,
                    valueText = "${(params.resonance * 100).roundToInt()}%",
                    accentColor = accent,
                    onValueChange = { v -> onUpdateParams { it.copy(resonance = v) } },
                    size = 48.dp,
                )
                StudioKnob(
                    label = "Attaque",
                    value = params.env1AttackMs,
                    min = 1f,
                    max = 1500f,
                    defaultValue = 8f,
                    valueText = "${params.env1AttackMs.roundToInt()}ms",
                    accentColor = tokens.accentSuccess,
                    onValueChange = { v -> onUpdateParams { it.copy(env1AttackMs = v) } },
                    size = 48.dp,
                )
                StudioKnob(
                    label = "Relâche",
                    value = params.env1ReleaseMs,
                    min = 20f,
                    max = 2500f,
                    defaultValue = 280f,
                    valueText = "${params.env1ReleaseMs.roundToInt()}ms",
                    accentColor = tokens.accentSuccess,
                    onValueChange = { v -> onUpdateParams { it.copy(env1ReleaseMs = v) } },
                    size = 48.dp,
                )
            }
            Row(horizontalArrangement = Arrangement.SpaceEvenly, modifier = Modifier.fillMaxWidth()) {
                StudioKnob(
                    label = "Env2 Filt.",
                    value = params.env2FilterAmt,
                    min = -1f,
                    max = 1f,
                    defaultValue = 0.45f,
                    valueText = "${(params.env2FilterAmt * 100).roundToInt()}%",
                    accentColor = tokens.accentWarning,
                    onValueChange = { v -> onUpdateParams { it.copy(env2FilterAmt = v) } },
                    size = 48.dp,
                )
                StudioKnob(
                    label = "LFO 1",
                    value = params.lfo1Amount,
                    min = 0f,
                    max = 1f,
                    defaultValue = 0.12f,
                    valueText = "${(params.lfo1Amount * 100).roundToInt()}%",
                    accentColor = tokens.accentPrimary,
                    onValueChange = { v -> onUpdateParams { it.copy(lfo1Amount = v) } },
                    size = 48.dp,
                )
                StudioKnob(
                    label = "LFO 2",
                    value = params.lfo2Amount,
                    min = 0f,
                    max = 1f,
                    defaultValue = 0.08f,
                    valueText = "${(params.lfo2Amount * 100).roundToInt()}%",
                    accentColor = tokens.accentPrimary,
                    onValueChange = { v -> onUpdateParams { it.copy(lfo2Amount = v) } },
                    size = 48.dp,
                )
                StudioKnob(
                    label = "Volume",
                    value = params.volume,
                    min = 0f,
                    max = 1.2f,
                    defaultValue = 0.78f,
                    valueText = "${(params.volume * 100).roundToInt()}%",
                    accentColor = accent,
                    onValueChange = { v -> onUpdateParams { it.copy(volume = v) } },
                    size = 48.dp,
                )
            }
        }

        // Matrice de modulation compacte (3 slots)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(tokens.surface)
                .border(1.dp, tokens.border, RoundedCornerShape(10.dp))
                .padding(8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text("Matrice de modulation", style = MaterialTheme.typography.labelLarge, color = tokens.accentPrimary)
            (0 until 3).forEach { idx ->
                val slot = params.modSlots.getOrElse(idx) { ModSlot() }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    FilterChip(
                        selected = slot.source != ModSource.NONE,
                        onClick = {
                            val list = ModSource.entries
                            val next = list[(list.indexOf(slot.source) + 1) % list.size]
                            onUpdateModSlot(idx, slot.copy(source = next))
                        },
                        label = { Text(slot.source.label, style = MaterialTheme.typography.labelSmall) },
                    )
                    Text("→", color = tokens.textMuted)
                    FilterChip(
                        selected = slot.dest != ModDest.NONE,
                        onClick = {
                            val list = ModDest.entries
                            val next = list[(list.indexOf(slot.dest) + 1) % list.size]
                            onUpdateModSlot(idx, slot.copy(dest = next))
                        },
                        label = { Text(slot.dest.label, style = MaterialTheme.typography.labelSmall) },
                    )
                    Text(
                        text = "${(slot.amount * 100).roundToInt()}%",
                        style = MaterialTheme.typography.labelSmall,
                        color = accent,
                        modifier = Modifier
                            .clickable {
                                val nextAmt = if (slot.amount >= 0.8f) 0f else slot.amount + 0.25f
                                onUpdateModSlot(idx, slot.copy(amount = nextAmt.coerceIn(-1f, 1f)))
                            }
                            .padding(horizontal = 6.dp),
                    )
                }
            }
        }

        // Presets de progressions d'accords verrouillées sur la gamme active
        val rootLabel = MusicTheory.ROOT_NAMES[Math.floorMod(params.rootNote, 12)]
        val activeProgressionId = remember(pattern) {
            val activeHits = pattern.steps
                .take(pattern.safeLength)
                .map { it.active to it.chordDegree }
            synthChordProgressions.firstOrNull { prog ->
                prog.toPattern(pattern.safeLength).steps
                    .take(pattern.safeLength)
                    .map { it.active to it.chordDegree } == activeHits
            }?.id
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(tokens.surface)
                .border(1.dp, tokens.border, RoundedCornerShape(10.dp))
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = "Progressions en 1 geste",
                    style = MaterialTheme.typography.labelLarge,
                    color = accent,
                    fontWeight = FontWeight.SemiBold,
                )
                Surface(
                    color = tokens.accentSuccess.copy(alpha = 0.16f),
                    shape = RoundedCornerShape(999.dp),
                    modifier = Modifier
                        .border(1.dp, tokens.accentSuccess.copy(alpha = 0.45f), RoundedCornerShape(999.dp))
                        .testTag("synth_scale_lock_badge"),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                    ) {
                        Icon(
                            Icons.Filled.Lock,
                            contentDescription = "Gamme verrouillée",
                            tint = tokens.accentSuccess,
                            modifier = Modifier.height(12.dp),
                        )
                        Text(
                            text = "$rootLabel ${params.scale.label}",
                            style = MaterialTheme.typography.labelSmall,
                            color = tokens.accentSuccess,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
            ) {
                synthChordProgressions.forEach { prog ->
                    val isSelected = activeProgressionId == prog.id
                    FilterChip(
                        selected = isSelected,
                        onClick = {
                            if (onApplyChordProgression != null) {
                                onApplyChordProgression(prog)
                            } else {
                                prog.hits.forEach { onSetStepDegree(it.stepIndex, it.degree) }
                            }
                        },
                        label = {
                            Text(
                                text = "${prog.label} · ${prog.romanSummary}",
                                style = MaterialTheme.typography.labelSmall,
                                maxLines = 1,
                                softWrap = false,
                            )
                        },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = accent.copy(alpha = 0.25f),
                            selectedLabelColor = accent,
                        ),
                        modifier = Modifier.testTag("synth_progression_${prog.id}"),
                    )
                }
            }

            // Longueur 16 / 32 / 64 pas & pagination 16 pas pour accords Synthé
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
                        modifier = Modifier.testTag("synth_len_${lenPreset}_chip"),
                    )
                }
                if (totalPages > 1) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = { pageIndex = (safePage - 1).coerceAtLeast(0) },
                            enabled = safePage > 0,
                            modifier = Modifier.testTag("synth_page_prev"),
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
                            modifier = Modifier.testTag("synth_page_next"),
                        ) {
                            Icon(Icons.Filled.ChevronRight, contentDescription = "Page suivante")
                        }
                    }
                }
            }

            // Progression d'accords (16 pas par page) dessinée sur un seul Canvas
            SynthChordStripCanvas(
                pattern = pattern,
                startStep = startStep,
                stepCount = stepCount,
                romanDegrees = romanDegrees,
                currentStep = currentStep,
                isPlaying = isPlaying,
                exactStepProvider = exactStepProvider,
                accent = accent,
                onTapStep = { s ->
                    val st = pattern.stepAt(s)
                    if (st.active) onToggleStep(s) else onSetStepDegree(s, (s / 4) % 7)
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp),
            )
        }

        // Modes de jeu : Accords / Gamme / Clavier
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            SynthInputMode.entries.forEach { m ->
                FilterChip(
                    selected = inputMode == m,
                    onClick = { inputMode = m },
                    label = { Text(m.label, style = MaterialTheme.typography.labelMedium) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = accent.copy(alpha = 0.24f),
                        selectedLabelColor = accent,
                    ),
                )
            }
        }

        when (inputMode) {
            SynthInputMode.CHORDS -> {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(100.dp),
                ) {
                    romanDegrees.forEachIndexed { deg, label ->
                        Surface(
                            color = tokens.surfaceHighest,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxSize()
                                .border(1.5.dp, accent.copy(alpha = 0.75f), RoundedCornerShape(10.dp))
                                .pointerInput(deg) {
                                    awaitPointerEventScope {
                                        while (true) {
                                            awaitFirstDown(requireUnconsumed = false)
                                            onPlayChord(deg)
                                            waitForUpOrCancellation()
                                            onReleaseChord(deg)
                                        }
                                    }
                                },
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(label, style = MaterialTheme.typography.titleMedium, color = accent, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }

            SynthInputMode.SCALE, SynthInputMode.KEYBOARD -> {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(110.dp),
                ) {
                    for (deg in 0 until 10) {
                        val (midi, cents) = if (inputMode == SynthInputMode.SCALE) {
                            MusicTheory.scaleDegreeToMidiCents(params.rootNote, params.scale, 4, deg)
                        } else {
                            (60 + params.rootNote + deg) to 0f
                        }
                        Box(
                            contentAlignment = Alignment.BottomCenter,
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxSize()
                                .clip(RoundedCornerShape(8.dp))
                                .background(tokens.surfaceHighest)
                                .border(1.dp, tokens.accentPrimary.copy(alpha = 0.7f), RoundedCornerShape(8.dp))
                                .pointerInput(midi, cents) {
                                    awaitPointerEventScope {
                                        while (true) {
                                            awaitFirstDown(requireUnconsumed = false)
                                            onNoteOn(midi, cents)
                                            waitForUpOrCancellation()
                                            onNoteOff(midi)
                                        }
                                    }
                                }
                                .padding(bottom = 10.dp),
                        ) {
                            Text(
                                text = MusicTheory.noteLabel(midi, cents),
                                style = MaterialTheme.typography.labelSmall,
                                color = tokens.accentPrimary,
                                fontWeight = FontWeight.Bold,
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
private fun SynthChordStripCanvas(
    pattern: SynthPattern,
    startStep: Int,
    stepCount: Int,
    romanDegrees: List<String>,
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

    val labelStyle = remember(tokens.background) {
        TextStyle(color = tokens.background, fontSize = 10.sp, fontWeight = FontWeight.Bold)
    }
    val stepNumStyle = remember(tokens.textMuted) {
        TextStyle(color = tokens.textMuted, fontSize = 8.sp, fontWeight = FontWeight.Medium)
    }

    Canvas(
        modifier = modifier
            .pointerInput(Unit) {
                detectTapGestures { offset ->
                    val cols = currentStepCount.coerceIn(1, 16)
                    val col = ((offset.x / size.width.coerceAtLeast(1)) * cols).toInt().coerceIn(0, cols - 1)
                    currentOnTap(currentStartStep + col)
                }
            }
            .testTag("synth_chord_strip_canvas"),
    ) {
        val _tick = frameTick.longValue
        val cols = stepCount.coerceIn(1, 16)
        val gap = 2.dp.toPx()
        val cellW = (size.width - gap * (cols - 1)) / cols
        val radius = CornerRadius(5.dp.toPx(), 5.dp.toPx())
        val safeLen = pattern.safeLength.coerceAtLeast(1)
        val liveStep = if (isPlaying && exactStepProvider != null) {
            (((exactStepProvider() % safeLen) + safeLen) % safeLen).toInt()
        } else if (currentStep >= 0) {
            currentStep % safeLen
        } else {
            -1
        }

        for (c in 0 until cols) {
            val s = startStep + c
            val x = c * (cellW + gap)
            val st = pattern.stepAt(s)
            val isCur = liveStep == s
            val bg = when {
                st.active -> accent.copy(alpha = 0.82f)
                s % 4 == 0 -> tokens.surfaceHighest
                else -> tokens.surfaceElevated
            }
            drawRoundRect(
                color = bg,
                topLeft = Offset(x, 0f),
                size = Size(cellW, size.height),
                cornerRadius = radius,
            )
            drawRoundRect(
                color = if (isCur) tokens.textPrimary else if (st.active) accent else tokens.border,
                topLeft = Offset(x, 0f),
                size = Size(cellW, size.height),
                cornerRadius = radius,
                style = Stroke(width = if (isCur) 2.dp.toPx() else 1.dp.toPx()),
            )
            if (st.active) {
                val lbl = romanDegrees[Math.floorMod(st.chordDegree, romanDegrees.size)]
                val layout = textMeasurer.measure(lbl, style = labelStyle)
                drawText(
                    textLayoutResult = layout,
                    topLeft = Offset(
                        x + (cellW - layout.size.width) * 0.5f,
                        (size.height - layout.size.height) * 0.5f,
                    ),
                )
            } else if (s % 4 == 0) {
                val numLayout = textMeasurer.measure("${s + 1}", style = stepNumStyle)
                drawText(
                    textLayoutResult = numLayout,
                    topLeft = Offset(
                        x + (cellW - numLayout.size.width) * 0.5f,
                        (size.height - numLayout.size.height) * 0.5f,
                    ),
                )
            }
        }
    }
}
