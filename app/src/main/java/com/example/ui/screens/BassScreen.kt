package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitFirstDown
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
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.instruments.BassInputMode
import com.example.instruments.BassParams
import com.example.instruments.BassPattern
import com.example.instruments.BassPreset
import com.example.instruments.BassStep
import com.example.instruments.WaveType
import com.example.music.MusicTheory
import com.example.music.MusicalScale
import com.example.ui.components.StudioKnob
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
    modifier: Modifier = Modifier,
) {
    val tokens = PulseForgeTheme.tokens
    var inputMode by remember { mutableStateOf(BassInputMode.STEPS) }
    var selectedStepIdx by remember { mutableIntStateOf(0) }
    val selectedStep = pattern.stepAt(selectedStepIdx)
    val accent = tokens.accentWarning

    Column(
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 10.dp, vertical = 8.dp),
    ) {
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

        when (inputMode) {
            BassInputMode.STEPS -> {
                // Grille 16 pas + éditeur accent / slide / note du pas sélectionné
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(3.dp), modifier = Modifier.fillMaxWidth()) {
                        for (s in 0 until 8) {
                            BassStepCell(
                                step = pattern.stepAt(s),
                                isSelected = s == selectedStepIdx,
                                isCurrent = currentStep % pattern.safeLength == s,
                                accent = accent,
                                onClick = {
                                    selectedStepIdx = s
                                    onToggleStep(s)
                                },
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(3.dp), modifier = Modifier.fillMaxWidth()) {
                        for (s in 8 until 16) {
                            BassStepCell(
                                step = pattern.stepAt(s),
                                isSelected = s == selectedStepIdx,
                                isCurrent = currentStep % pattern.safeLength == s,
                                accent = accent,
                                onClick = {
                                    selectedStepIdx = s
                                    onToggleStep(s)
                                },
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }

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
                // Mini Piano Roll 12 demi-tons × 16 pas (verrouillé sur la gamme si actif)
                val notes = (0 until 8).reversed().map { deg ->
                    MusicTheory.scaleDegreeToMidiCents(params.rootNote, params.scale, 2, deg)
                }
                Column(
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(tokens.surface)
                        .border(1.dp, tokens.border, RoundedCornerShape(10.dp))
                        .padding(6.dp),
                ) {
                    notes.forEach { (midi, cents) ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(2.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                text = MusicTheory.noteLabel(midi, cents),
                                style = MaterialTheme.typography.labelSmall,
                                color = tokens.textSecondary,
                                modifier = Modifier.width(34.dp),
                            )
                            for (s in 0 until 16) {
                                val st = pattern.stepAt(s)
                                val hit = st.active && st.midiNote == midi
                                val isCur = currentStep % pattern.safeLength == s
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(26.dp)
                                        .clip(RoundedCornerShape(4.dp))
                                        .background(
                                            when {
                                                hit -> accent
                                                isCur -> tokens.surfaceHighest
                                                s % 4 == 0 -> tokens.surfaceElevated
                                                else -> tokens.background
                                            },
                                        )
                                        .border(1.dp, if (hit) accent else tokens.border, RoundedCornerShape(4.dp))
                                        .clickable {
                                            if (hit) {
                                                onUpdateStep(st.copy(active = false))
                                            } else {
                                                onUpdateStep(st.copy(active = true, midiNote = midi, centsOffset = cents))
                                                onNoteOn(midi, cents, st.accent, st.slide)
                                            }
                                        },
                                )
                            }
                        }
                    }
                }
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
private fun BassStepCell(
    step: BassStep,
    isSelected: Boolean,
    isCurrent: Boolean,
    accent: androidx.compose.ui.graphics.Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val tokens = PulseForgeTheme.tokens
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier = modifier
            .minimumInteractiveComponentSize()
            .height(50.dp)
            .clip(RoundedCornerShape(7.dp))
            .background(
                when {
                    step.active -> accent.copy(alpha = if (step.accent) 0.92f else 0.55f)
                    step.index % 4 == 0 -> tokens.surfaceHighest
                    else -> tokens.surfaceElevated
                },
            )
            .border(
                width = if (isCurrent || isSelected) 2.dp else 1.dp,
                color = when {
                    isCurrent -> tokens.textPrimary
                    isSelected -> accent
                    step.active -> accent
                    else -> tokens.border
                },
                shape = RoundedCornerShape(7.dp),
            )
            .clickable(onClick = onClick),
    ) {
        Text(
            text = "${step.index + 1}",
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            color = if (step.active) tokens.background else tokens.textMuted,
        )
        Text(
            text = if (step.active) MusicTheory.noteLabel(step.midiNote, step.centsOffset) else if (step.slide) "~" else "",
            style = MaterialTheme.typography.labelSmall,
            color = if (step.active) tokens.background else tokens.textSecondary,
            maxLines = 1,
        )
    }
}
