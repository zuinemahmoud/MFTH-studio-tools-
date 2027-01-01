package com.example.ui.screens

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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.FiberManualRecord
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ai.AiQuickAction
import com.example.ai.TrackAiLock
import com.example.audio.AudioEngineStats
import com.example.core.params.ParameterRegistry
import com.example.fx.AutomationPoint
import com.example.fx.FxSlot
import com.example.fx.FxType
import com.example.fx.MacroSlot
import com.example.fx.MixerBus
import com.example.fx.MixerChannel
import com.example.fx.sidechainGainAtPhase
import com.example.fx.sidechainQuickPresets
import com.example.ui.components.AutomationLaneEditor
import com.example.ui.components.SpectrumEqVisualizer
import com.example.ui.components.StudioKnob
import com.example.ui.components.TrackAiControlStrip
import com.example.ui.theme.PulseForgeTheme
import kotlinx.coroutines.flow.StateFlow
import kotlin.math.abs
import kotlin.math.roundToInt

@Composable
fun MixerFxScreen(
    channels: List<MixerChannel>,
    fxRack: Map<MixerBus, List<FxSlot>>,
    macros: List<MacroSlot>,
    automationPoints: List<AutomationPoint>,
    isAutomationRecording: Boolean,
    stats: AudioEngineStats,
    onUpdateChannel: (MixerBus, (MixerChannel) -> MixerChannel) -> Unit,
    onUpdateFxSlot: (MixerBus, Int, (FxSlot) -> FxSlot) -> Unit,
    onChangeFxType: (MixerBus, Int, FxType) -> Unit,
    onMoveFxSlot: (MixerBus, Int, Int) -> Unit,
    onToggleAutoRec: () -> Unit,
    onSetMacroTarget: (index: Int, paramId: String, label: String) -> Unit,
    onSetMacroValue: (index: Int, normValue: Float) -> Unit,
    onClearAutomation: () -> Unit,
    onSetAutomationPoint: (stepIndex: Int, paramId: String, normValue: Float) -> Unit = { _, _, _ -> },
    onApplyAutomationCurve: (paramId: String, values: List<Float>) -> Unit = { _, _ -> },
    onClearAutomationForParam: (paramId: String) -> Unit = {},
    patternLength: Int = 16,
    statsFlow: StateFlow<AudioEngineStats>? = null,
    isMixAiLocked: Boolean = false,
    quickAiActions: List<AiQuickAction> = emptyList(),
    onToggleMixAiLock: (TrackAiLock) -> Unit = {},
    onTriggerQuickAiAction: (AiQuickAction) -> Unit = {},
    onOpenAiQuickSheet: () -> Unit = {},
    onAutoMix: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val tokens = PulseForgeTheme.tokens
    var subTab by remember { mutableIntStateOf(0) } // 0=Mixeur, 1=Effets, 2=Macros
    var selectedBus by remember { mutableStateOf(MixerBus.DRUMS) }
    var pickingFxSlot by remember { mutableStateOf<Pair<MixerBus, Int>?>(null) }
    var pickingMacroIdx by remember { mutableStateOf<Int?>(null) }

    Column(
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 10.dp, vertical = 8.dp),
    ) {
        if (quickAiActions.isNotEmpty()) {
            TrackAiControlStrip(
                lock = TrackAiLock.MIXER,
                isLocked = isMixAiLocked,
                quickActions = quickAiActions,
                onToggleLock = onToggleMixAiLock,
                onTriggerQuickAction = onTriggerQuickAiAction,
                onOpenAiQuickSheet = onOpenAiQuickSheet,
            )
        }

        // Sous-onglets Mixeur / Effets / Macros & Auto
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
        ) {
            listOf("Mixeur", "Effets (14)", "Macros & Auto").forEachIndexed { idx, label ->
                FilterChip(
                    selected = subTab == idx,
                    onClick = { subTab = idx },
                    label = { Text(label, style = MaterialTheme.typography.labelLarge) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = tokens.accentPrimary.copy(alpha = 0.22f),
                        selectedLabelColor = tokens.accentPrimary,
                    ),
                    modifier = Modifier.testTag("mixfx_tab_$idx"),
                )
            }
            FilterChip(
                selected = false,
                onClick = onAutoMix,
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Filled.AutoFixHigh,
                        contentDescription = null,
                        tint = tokens.accentSuccess,
                    )
                },
                label = { Text("Auto-Mix", style = MaterialTheme.typography.labelLarge, color = tokens.accentSuccess) },
                modifier = Modifier.testTag("mixer_auto_mix_chip"),
            )
        }

        when (subTab) {
            0 -> {
                // Console Mixeur 4 bus + EQ/Spectre : les vumètres ne sont collectés que lorsque cet onglet est visible
                val liveStats = if (statsFlow != null) {
                    val collected by statsFlow.collectAsStateWithLifecycle()
                    collected
                } else {
                    stats
                }
                SpectrumEqVisualizer(
                    stats = liveStats,
                    fxRack = fxRack,
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    channels.forEach { ch ->
                        val meter = when (ch.bus) {
                            MixerBus.DRUMS -> liveStats.drumsPeak
                            MixerBus.BASS -> liveStats.bassPeak
                            MixerBus.SYNTH -> liveStats.synthPeak
                            MixerBus.MASTER -> liveStats.masterPeak
                        }
                        val busColor = when (ch.bus) {
                            MixerBus.DRUMS -> tokens.accentPrimary
                            MixerBus.BASS -> tokens.accentWarning
                            MixerBus.SYNTH -> tokens.accentSecondary
                            MixerBus.MASTER -> tokens.accentSuccess
                        }
                        MixerStripCard(
                            channel = ch,
                            peak = meter,
                            accent = busColor,
                            onUpdate = { fn -> onUpdateChannel(ch.bus, fn) },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }

            1 -> {
                // Chaîne d'effets réordonnable par bus (14 effets)
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                ) {
                    MixerBus.entries.forEach { bus ->
                        FilterChip(
                            selected = selectedBus == bus,
                            onClick = { selectedBus = bus },
                            label = { Text(bus.label, style = MaterialTheme.typography.labelMedium) },
                        )
                    }
                }
                val slots = fxRack[selectedBus].orEmpty()
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    slots.forEachIndexed { idx, slot ->
                        Surface(
                            color = tokens.surfaceElevated,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .border(
                                    1.dp,
                                    if (!slot.bypass) tokens.accentPrimary else tokens.border,
                                    RoundedCornerShape(12.dp),
                                ),
                        ) {
                            Column(
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.padding(10.dp),
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Text(
                                        text = "${idx + 1}. ${slot.type.label}",
                                        style = MaterialTheme.typography.titleSmall,
                                        color = if (!slot.bypass) tokens.accentPrimary else tokens.textSecondary,
                                        modifier = Modifier
                                            .weight(1f)
                                            .clickable { pickingFxSlot = selectedBus to idx },
                                    )
                                    IconButton(
                                        onClick = { onMoveFxSlot(selectedBus, idx, -1) },
                                        enabled = idx > 0,
                                    ) {
                                        Icon(Icons.Filled.ArrowUpward, contentDescription = "Monter", tint = if (idx > 0) tokens.textPrimary else tokens.textMuted)
                                    }
                                    IconButton(
                                        onClick = { onMoveFxSlot(selectedBus, idx, 1) },
                                        enabled = idx < slots.lastIndex,
                                    ) {
                                        Icon(Icons.Filled.ArrowDownward, contentDescription = "Descendre", tint = if (idx < slots.lastIndex) tokens.textPrimary else tokens.textMuted)
                                    }
                                    Switch(
                                        checked = !slot.bypass,
                                        onCheckedChange = { active -> onUpdateFxSlot(selectedBus, idx) { it.copy(bypass = !active) } },
                                        colors = SwitchDefaults.colors(checkedTrackColor = tokens.accentPrimary),
                                    )
                                }

                                // Presets effet (ou presets rapides + courbe visuelle dédiés au Sidechain)
                                if (slot.type == FxType.SIDECHAIN) {
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                                    ) {
                                        sidechainQuickPresets.forEach { preset ->
                                            val isSelected = if (preset.bypass) {
                                                slot.bypass
                                            } else {
                                                !slot.bypass &&
                                                    abs(slot.mix - preset.mix) < 0.04f &&
                                                    abs(slot.p1 - preset.depth) < 0.04f &&
                                                    abs(slot.p2 - preset.release) < 0.04f
                                            }
                                            FilterChip(
                                                selected = isSelected,
                                                onClick = {
                                                    onUpdateFxSlot(selectedBus, idx) {
                                                        it.copy(
                                                            bypass = preset.bypass,
                                                            mix = if (preset.bypass) it.mix else preset.mix,
                                                            p1 = if (preset.bypass) it.p1 else preset.depth,
                                                            p2 = if (preset.bypass) it.p2 else preset.release,
                                                        )
                                                    }
                                                },
                                                label = {
                                                    Text(
                                                        preset.label,
                                                        style = MaterialTheme.typography.labelSmall,
                                                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                                                    )
                                                },
                                                colors = FilterChipDefaults.filterChipColors(
                                                    selectedContainerColor = if (preset.bypass) {
                                                        tokens.surfaceHighest
                                                    } else {
                                                        tokens.accentSecondary.copy(alpha = 0.25f)
                                                    },
                                                    selectedLabelColor = if (preset.bypass) {
                                                        tokens.textSecondary
                                                    } else {
                                                        tokens.accentSecondary
                                                    },
                                                ),
                                                modifier = Modifier.testTag("sidechain_preset_${preset.id}"),
                                            )
                                        }
                                        TextButton(onClick = { pickingFxSlot = selectedBus to idx }) {
                                            Text("Changer FX", color = tokens.accentWarning)
                                        }
                                    }
                                    SidechainDuckCurve(
                                        depth = slot.p1,
                                        release = slot.p2,
                                        mix = slot.mix,
                                        bypass = slot.bypass,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(64.dp)
                                            .testTag("sidechain_curve_canvas"),
                                    )
                                } else {
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                                    ) {
                                        slot.type.presets.forEachIndexed { pIdx, triple ->
                                            FilterChip(
                                                selected = slot.presetIndex == pIdx,
                                                onClick = {
                                                    onUpdateFxSlot(selectedBus, idx) {
                                                        it.copy(p1 = triple.second, p2 = triple.third, presetIndex = pIdx, bypass = false)
                                                    }
                                                },
                                                label = { Text(triple.first, style = MaterialTheme.typography.labelSmall) },
                                            )
                                        }
                                        TextButton(onClick = { pickingFxSlot = selectedBus to idx }) {
                                            Text("Changer FX", color = tokens.accentWarning)
                                        }
                                    }
                                }

                                Row(horizontalArrangement = Arrangement.SpaceEvenly, modifier = Modifier.fillMaxWidth()) {
                                    StudioKnob(
                                        label = "Dry/Wet",
                                        value = slot.mix,
                                        min = 0f,
                                        max = 1f,
                                        defaultValue = 0.4f,
                                        valueText = "${(slot.mix * 100).roundToInt()}%",
                                        accentColor = tokens.accentPrimary,
                                        onValueChange = { v -> onUpdateFxSlot(selectedBus, idx) { it.copy(mix = v) } },
                                        size = 48.dp,
                                    )
                                    StudioKnob(
                                        label = slot.type.p1Label,
                                        value = slot.p1,
                                        min = 0f,
                                        max = 1f,
                                        defaultValue = slot.type.defaultP1,
                                        valueText = "${(slot.p1 * 100).roundToInt()}%",
                                        accentColor = tokens.accentSecondary,
                                        onValueChange = { v -> onUpdateFxSlot(selectedBus, idx) { it.copy(p1 = v) } },
                                        size = 48.dp,
                                    )
                                    StudioKnob(
                                        label = slot.type.p2Label,
                                        value = slot.p2,
                                        min = 0f,
                                        max = 1f,
                                        defaultValue = slot.type.defaultP2,
                                        valueText = "${(slot.p2 * 100).roundToInt()}%",
                                        accentColor = tokens.accentWarning,
                                        onValueChange = { v -> onUpdateFxSlot(selectedBus, idx) { it.copy(p2 = v) } },
                                        size = 48.dp,
                                    )
                                }
                            }
                        }
                    }
                }
            }

            2 -> {
                // 8 Macros assignables + enregistrement automation en direct
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    FilterChip(
                        selected = isAutomationRecording,
                        onClick = onToggleAutoRec,
                        leadingIcon = {
                            Icon(
                                Icons.Filled.FiberManualRecord,
                                contentDescription = null,
                                tint = if (isAutomationRecording) tokens.accentDanger else tokens.textMuted,
                            )
                        },
                        label = {
                            Text(if (isAutomationRecording) "REC Auto actif" else "Enregistrer automation")
                        },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = tokens.accentDanger.copy(alpha = 0.25f),
                            selectedLabelColor = tokens.accentDanger,
                        ),
                    )
                    TextButton(onClick = onClearAutomation) {
                        Icon(Icons.Filled.DeleteSweep, contentDescription = null, tint = tokens.accentDanger)
                        Text("Effacer (${automationPoints.size})", color = tokens.accentDanger)
                    }
                }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(tokens.surfaceElevated)
                        .border(1.dp, tokens.border, RoundedCornerShape(14.dp))
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    for (row in 0 until 2) {
                        Row(
                            horizontalArrangement = Arrangement.SpaceEvenly,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            for (col in 0 until 4) {
                                val m = macros.getOrNull(row * 4 + col) ?: continue
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    StudioKnob(
                                        label = m.label,
                                        value = m.value,
                                        min = 0f,
                                        max = 1f,
                                        defaultValue = 0.5f,
                                        valueText = "${(m.value * 100).roundToInt()}%",
                                        accentColor = if (isAutomationRecording) tokens.accentDanger else tokens.accentPrimary,
                                        onValueChange = { v -> onSetMacroValue(m.index, v) },
                                        size = 54.dp,
                                    )
                                    TextButton(onClick = { pickingMacroIdx = m.index }) {
                                        Text("Assigner", style = MaterialTheme.typography.labelSmall, color = tokens.textMuted)
                                    }
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(6.dp))
                val liveStepStats = statsFlow?.collectAsStateWithLifecycle()?.value ?: stats
                AutomationLaneEditor(
                    macros = macros,
                    automationPoints = automationPoints,
                    patternLength = patternLength,
                    currentStep = liveStepStats.currentStep,
                    isPlaying = liveStepStats.isPlaying,
                    isRecording = isAutomationRecording,
                    onSetPoint = onSetAutomationPoint,
                    onApplyCurve = onApplyAutomationCurve,
                    onClearParam = onClearAutomationForParam,
                )
            }
        }
        Spacer(modifier = Modifier.height(10.dp))
    }

    pickingFxSlot?.let { (bus, slotIdx) ->
        AlertDialog(
            onDismissRequest = { pickingFxSlot = null },
            containerColor = tokens.surfaceElevated,
            title = { Text("Choisir un effet (${bus.label})") },
            text = {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    FxType.entries.forEach { t ->
                        TextButton(
                            onClick = {
                                onChangeFxType(bus, slotIdx, t)
                                pickingFxSlot = null
                            },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(t.label, color = tokens.textPrimary)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { pickingFxSlot = null }) { Text("Fermer") }
            },
        )
    }

    pickingMacroIdx?.let { idx ->
        AlertDialog(
            onDismissRequest = { pickingMacroIdx = null },
            containerColor = tokens.surfaceElevated,
            title = { Text("Assigner Macro ${idx + 1}") },
            text = {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    ParameterRegistry.macroAssignableTargets.forEach { desc ->
                        TextButton(
                            onClick = {
                                onSetMacroTarget(idx, desc.id, desc.label.substringAfter(": ").take(12))
                                pickingMacroIdx = null
                            },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(desc.label, color = tokens.textPrimary)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { pickingMacroIdx = null }) { Text("Fermer") }
            },
        )
    }
}

@Composable
private fun MixerStripCard(
    channel: MixerChannel,
    peak: Float,
    accent: androidx.compose.ui.graphics.Color,
    onUpdate: ((MixerChannel) -> MixerChannel) -> Unit,
    modifier: Modifier = Modifier,
) {
    val tokens = PulseForgeTheme.tokens
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(tokens.surfaceElevated)
            .border(1.dp, accent.copy(alpha = 0.55f), RoundedCornerShape(12.dp))
            .padding(8.dp),
    ) {
        Text(
            text = channel.bus.label,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Bold,
            color = accent,
            maxLines = 1,
        )
        // Vumètre crête horizontal compact
        Canvas(modifier = Modifier.fillMaxWidth().height(8.dp)) {
            drawRoundRect(color = tokens.surfaceHighest, cornerRadius = CornerRadius(4.dp.toPx()))
            val f = peak.coerceIn(0f, 1f)
            if (f > 0.01f) {
                drawRoundRect(
                    brush = Brush.horizontalGradient(listOf(tokens.accentSuccess, tokens.accentWarning, tokens.accentDanger)),
                    size = Size(size.width * f, size.height),
                    cornerRadius = CornerRadius(4.dp.toPx()),
                )
            }
        }
        StudioKnob(
            label = "Vol",
            value = channel.volume,
            min = 0f,
            max = 1.2f,
            defaultValue = 0.85f,
            valueText = "${(channel.volume * 100).roundToInt()}%",
            accentColor = accent,
            onValueChange = { v -> onUpdate { it.copy(volume = v) } },
            size = 48.dp,
        )
        StudioKnob(
            label = "Pan",
            value = channel.pan,
            min = -1f,
            max = 1f,
            defaultValue = 0f,
            valueText = if (channel.pan < -0.05f) "G" else if (channel.pan > 0.05f) "D" else "C",
            accentColor = tokens.textSecondary,
            onValueChange = { v -> onUpdate { it.copy(pan = v) } },
            size = 44.dp,
        )
        if (channel.bus != MixerBus.MASTER) {
            StudioKnob(
                label = "Écho A",
                value = channel.sendA,
                min = 0f,
                max = 1f,
                defaultValue = 0.1f,
                valueText = "${(channel.sendA * 100).roundToInt()}%",
                accentColor = tokens.accentPrimary,
                onValueChange = { v -> onUpdate { it.copy(sendA = v) } },
                size = 40.dp,
            )
            StudioKnob(
                label = "Salle B",
                value = channel.sendB,
                min = 0f,
                max = 1f,
                defaultValue = 0.1f,
                valueText = "${(channel.sendB * 100).roundToInt()}%",
                accentColor = tokens.accentSuccess,
                onValueChange = { v -> onUpdate { it.copy(sendB = v) } },
                size = 40.dp,
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Surface(
                color = if (channel.muted) tokens.accentDanger.copy(alpha = 0.25f) else tokens.surfaceHighest,
                shape = RoundedCornerShape(6.dp),
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .clip(RoundedCornerShape(6.dp))
                    .clickable { onUpdate { it.copy(muted = !it.muted) } }
                    .padding(horizontal = 8.dp, vertical = 4.dp),
            ) { Text("M", color = if (channel.muted) tokens.accentDanger else tokens.textSecondary, style = MaterialTheme.typography.labelMedium) }

            if (channel.bus != MixerBus.MASTER) {
                Surface(
                    color = if (channel.solo) tokens.accentWarning.copy(alpha = 0.25f) else tokens.surfaceHighest,
                    shape = RoundedCornerShape(6.dp),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(6.dp))
                        .clickable { onUpdate { it.copy(solo = !it.solo) } }
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                ) { Text("S", color = if (channel.solo) tokens.accentWarning else tokens.textSecondary, style = MaterialTheme.typography.labelMedium) }
            }
        }
    }
}

@Composable
private fun SidechainDuckCurve(
    depth: Float,
    release: Float,
    mix: Float,
    bypass: Boolean,
    modifier: Modifier = Modifier,
) {
    val tokens = PulseForgeTheme.tokens
    val strokeColor = if (bypass) tokens.textMuted else tokens.accentSecondary
    val fillStart = if (bypass) tokens.textMuted.copy(alpha = 0.08f) else tokens.accentSecondary.copy(alpha = 0.28f)
    val fillEnd = tokens.background.copy(alpha = 0.02f)

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(tokens.surface)
            .border(1.dp, if (bypass) tokens.border else strokeColor.copy(alpha = 0.45f), RoundedCornerShape(10.dp))
            .padding(horizontal = 8.dp, vertical = 6.dp),
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val padTop = 4.dp.toPx()
            val padBottom = 4.dp.toPx()
            val drawH = (h - padTop - padBottom).coerceAtLeast(1f)
            val beats = 2
            val samples = 72

            // Lignes de repère 0dB / -50% / repère temps
            drawLine(
                color = tokens.border.copy(alpha = 0.55f),
                start = Offset(0f, padTop),
                end = Offset(w, padTop),
                strokeWidth = 1.dp.toPx(),
            )
            drawLine(
                color = tokens.border.copy(alpha = 0.45f),
                start = Offset(w * 0.5f, 0f),
                end = Offset(w * 0.5f, h),
                strokeWidth = 1.dp.toPx(),
            )
            drawLine(
                color = tokens.border.copy(alpha = 0.35f),
                start = Offset(0f, padTop + drawH * 0.5f),
                end = Offset(w, padTop + drawH * 0.5f),
                strokeWidth = 1.dp.toPx(),
            )

            val curvePath = Path()
            val fillPath = Path()
            for (i in 0..samples) {
                val u = i.toFloat() / samples
                val phase = (u * beats) % 1f
                val gain = sidechainGainAtPhase(phase, depth, release, mix, bypass)
                val x = u * w
                val y = padTop + (1f - gain) * drawH
                if (i == 0) {
                    curvePath.moveTo(x, y)
                    fillPath.moveTo(x, h)
                    fillPath.lineTo(x, y)
                } else {
                    curvePath.lineTo(x, y)
                    fillPath.lineTo(x, y)
                }
            }
            fillPath.lineTo(w, h)
            fillPath.close()

            drawPath(
                path = fillPath,
                brush = Brush.verticalGradient(listOf(fillStart, fillEnd)),
            )
            drawPath(
                path = curvePath,
                color = strokeColor,
                style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round),
            )
        }
        Text(
            text = if (bypass) "Contourné (0 dB)" else "Pompe · ${((depth * mix) * 100).roundToInt()}%",
            style = MaterialTheme.typography.labelSmall,
            color = if (bypass) tokens.textMuted else strokeColor,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(horizontal = 4.dp),
        )
    }
}

