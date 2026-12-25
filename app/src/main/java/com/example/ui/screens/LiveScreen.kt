package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.Casino
import androidx.compose.material.icons.filled.Equalizer
import androidx.compose.material.icons.filled.FastRewind
import androidx.compose.material.icons.filled.FilterAlt
import androidx.compose.material.icons.filled.Grain
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.StopCircle
import androidx.compose.material.icons.filled.VolumeOff
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material.icons.filled.Waves
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.ai.InstantLiveMacro
import com.example.fx.MacroSlot
import com.example.fx.MixerBus
import com.example.fx.MixerChannel
import com.example.live.LivePerformanceFx
import com.example.live.LiveScene
import com.example.sequencer.PatternData
import com.example.ui.theme.PulseForgeTheme
import kotlin.math.roundToInt

/**
 * Scène Live : 8 scènes rappelables et sauvegardées, 6 pads FX de performance,
 * mutes rapides des 4 bus, 4 macros live, Variation et bouton PANIC.
 */
@Composable
fun LiveScreen(
    scenes: List<LiveScene>,
    patterns: List<PatternData>,
    activeSceneIndex: Int?,
    activePerformanceFxId: String?,
    bpm: Int,
    swingPercent: Int,
    mixerChannels: List<MixerChannel>,
    macros: List<MacroSlot>,
    onTriggerScene: (Int) -> Unit,
    onCaptureScene: (Int) -> Unit,
    onTogglePerformanceFx: (LivePerformanceFx) -> Unit,
    onToggleBusMute: (MixerBus) -> Unit,
    onSetMacroValue: (Int, Float) -> Unit,
    onVariation: () -> Unit,
    onPanic: () -> Unit,
    onUnmuteAll: () -> Unit = {},
    onHumanize: () -> Unit = {},
    onRandomStyle: () -> Unit = {},
    onCaptureNextScene: () -> Unit = {},
    onClearPerfFx: () -> Unit = {},
    onApplyInstantMacro: (InstantLiveMacro) -> Unit = {},
    onOpenAiQuickSheet: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val tokens = PulseForgeTheme.tokens
    val patternNames = patterns.associate { it.id to it.name }
    val activeSceneLabel = activeSceneIndex?.let { idx -> scenes.getOrNull(idx)?.name }

    Column(
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = modifier
            .fillMaxSize()
            .background(tokens.background)
            .verticalScroll(rememberScrollState())
            .padding(12.dp)
            .testTag("live_screen"),
    ) {
        // Barre de contrôle Scène Live : état + Variation + PANIC
        Surface(
            color = tokens.surfaceElevated,
            shape = RoundedCornerShape(tokens.cardCornerRadius),
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, tokens.borderBright, RoundedCornerShape(tokens.cardCornerRadius)),
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.padding(12.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Scène Live",
                            style = MaterialTheme.typography.titleMedium,
                            color = tokens.textPrimary,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            text = if (activeSceneLabel != null) {
                                "Active : $activeSceneLabel · $bpm BPM · Swing $swingPercent%"
                            } else {
                                "$bpm BPM · Swing $swingPercent% · Prêt pour le set"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = tokens.textSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (activePerformanceFxId != null) {
                        Surface(
                            color = tokens.accentSecondary.copy(alpha = 0.2f),
                            shape = RoundedCornerShape(6.dp),
                            modifier = Modifier.border(
                                1.dp,
                                tokens.accentSecondary,
                                RoundedCornerShape(6.dp),
                            ),
                        ) {
                            Text(
                                text = "FX ACTIF",
                                style = MaterialTheme.typography.labelSmall,
                                color = tokens.accentSecondary,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            )
                        }
                    }
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    OutlinedButton(
                        onClick = onVariation,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("live_variation_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Shuffle,
                            contentDescription = "Créer une variation",
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text("Variation", maxLines = 1)
                    }
                    Button(
                        onClick = onPanic,
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = tokens.accentDanger,
                            contentColor = tokens.textPrimary,
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("live_panic_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.StopCircle,
                            contentDescription = "Couper tout immédiatement",
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text("PANIC", fontWeight = FontWeight.Bold, maxLines = 1)
                    }
                }
            }
        }

        // Barre Qualité de vie Live & Macros instantanées (0 latence)
        LiveSectionHeader(
            title = "Macros & Actions rapides Live",
            subtitle = "Transitions sans latence et outils de secours sur scène",
        )
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
        ) {
            InstantLiveMacro.entries.forEach { macro ->
                FilterChip(
                    selected = false,
                    onClick = { onApplyInstantMacro(macro) },
                    label = { Text(macro.label, maxLines = 1) },
                    modifier = Modifier.testTag("live_instant_macro_${macro.id}"),
                )
            }
        }
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
        ) {
            FilterChip(
                selected = false,
                onClick = onUnmuteAll,
                leadingIcon = { Icon(Icons.Filled.VolumeUp, contentDescription = null, modifier = Modifier.size(16.dp)) },
                label = { Text("Tout démuter", maxLines = 1) },
                modifier = Modifier.testTag("live_qol_unmute_all"),
            )
            FilterChip(
                selected = false,
                onClick = onCaptureNextScene,
                leadingIcon = { Icon(Icons.Filled.BookmarkAdd, contentDescription = null, modifier = Modifier.size(16.dp)) },
                label = { Text("Capturer scène", maxLines = 1) },
                modifier = Modifier.testTag("live_qol_capture_next"),
            )
            FilterChip(
                selected = false,
                onClick = onHumanize,
                leadingIcon = { Icon(Icons.Filled.Grain, contentDescription = null, modifier = Modifier.size(16.dp)) },
                label = { Text("Humaniser", maxLines = 1) },
                modifier = Modifier.testTag("live_qol_humanize"),
            )
            FilterChip(
                selected = false,
                onClick = onRandomStyle,
                leadingIcon = { Icon(Icons.Filled.Casino, contentDescription = null, modifier = Modifier.size(16.dp)) },
                label = { Text("Style surprise", maxLines = 1) },
                modifier = Modifier.testTag("live_qol_random_style"),
            )
            if (activePerformanceFxId != null) {
                FilterChip(
                    selected = true,
                    onClick = onClearPerfFx,
                    label = { Text("Couper FX", maxLines = 1) },
                    modifier = Modifier.testTag("live_qol_clear_fx"),
                )
            }
            FilterChip(
                selected = false,
                onClick = onOpenAiQuickSheet,
                leadingIcon = { Icon(Icons.Filled.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp), tint = tokens.accentSecondary) },
                label = { Text("IA Live", maxLines = 1) },
                modifier = Modifier.testTag("live_qol_ai_sheet"),
            )
        }

        // Section 1 : 8 Scènes Live persistantes
        LiveSectionHeader(
            title = "Scènes (8 slots)",
            subtitle = "Appuyez pour rappeler ou capturer · Icône pour écraser",
        )
        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
            val cols = if (maxWidth >= 600.dp) 4 else 2
            val rows = scenes.chunked(cols)
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                rows.forEach { rowItems ->
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        rowItems.forEach { scene ->
                            LiveSceneCard(
                                scene = scene,
                                patternName = patternNames[scene.patternId] ?: "Pattern",
                                isActive = activeSceneIndex == scene.index,
                                onTrigger = { onTriggerScene(scene.index) },
                                onCapture = { onCaptureScene(scene.index) },
                                modifier = Modifier.weight(1f),
                            )
                        }
                        repeat(cols - rowItems.size) {
                            Spacer(modifier = Modifier.weight(1f))
                        }
                    }
                }
            }
        }

        // Section 2 : 6 Pads FX Performance
        LiveSectionHeader(
            title = "FX de performance",
            subtitle = "Bascule instantanée sur le bus Master",
        )
        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
            val cols = if (maxWidth >= 680.dp) 6 else 3
            val rows = LivePerformanceFx.entries.chunked(cols)
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                rows.forEach { rowItems ->
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        rowItems.forEachIndexed { colIdx, fx ->
                            val accent = when (fx) {
                                LivePerformanceFx.STUTTER -> tokens.accentPrimary
                                LivePerformanceFx.TAPE_STOP -> tokens.accentDanger
                                LivePerformanceFx.FILTER_LOW -> tokens.accentWarning
                                LivePerformanceFx.FILTER_HIGH -> tokens.padColors.getOrElse(9) { tokens.accentPrimary }
                                LivePerformanceFx.GATE -> tokens.accentSuccess
                                LivePerformanceFx.REVERB_WASH -> tokens.accentSecondary
                            }
                            PerformanceFxPad(
                                fx = fx,
                                icon = iconForPerfFx(fx),
                                accent = accent,
                                active = activePerformanceFxId == fx.id,
                                onClick = { onTogglePerformanceFx(fx) },
                                modifier = Modifier.weight(1f),
                            )
                        }
                        repeat(cols - rowItems.size) {
                            Spacer(modifier = Modifier.weight(1f))
                        }
                    }
                }
            }
        }

        // Section 3 : Mutes rapides des bus
        LiveSectionHeader(
            title = "Mutes de bus",
            subtitle = "Coupez ou réactivez chaque section en rythme",
        )
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            MixerBus.entries.forEach { bus ->
                val ch = mixerChannels.firstOrNull { it.bus == bus }
                val muted = ch?.muted ?: false
                BusMutePad(
                    bus = bus,
                    muted = muted,
                    onClick = { onToggleBusMute(bus) },
                    modifier = Modifier.weight(1f),
                )
            }
        }

        // Section 4 : 4 Macros Live
        LiveSectionHeader(
            title = "Macros live",
            subtitle = "Contrôlez le filtre, le drive et l'énergie en direct",
        )
        Surface(
            color = tokens.surfaceElevated,
            shape = RoundedCornerShape(tokens.cardCornerRadius),
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, tokens.border, RoundedCornerShape(tokens.cardCornerRadius)),
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.padding(12.dp),
            ) {
                macros.take(4).forEach { macro ->
                    val pct = (macro.value * 100f).roundToInt()
                    val accent = tokens.padColors.getOrElse(macro.index * 2) { tokens.accentPrimary }
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                text = macro.label,
                                style = MaterialTheme.typography.labelLarge,
                                color = tokens.textPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = "$pct%",
                                style = MaterialTheme.typography.labelMedium,
                                color = accent,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                        Slider(
                            value = macro.value,
                            onValueChange = { onSetMacroValue(macro.index, it) },
                            colors = SliderDefaults.colors(
                                thumbColor = accent,
                                activeTrackColor = accent,
                                inactiveTrackColor = tokens.surfaceHighest,
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("live_macro_${macro.index}"),
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(96.dp))
    }
}

@Composable
private fun LiveSectionHeader(title: String, subtitle: String) {
    val tokens = PulseForgeTheme.tokens
    Column(modifier = Modifier.padding(top = 2.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            color = tokens.textPrimary,
            fontWeight = FontWeight.Bold,
        )
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodySmall,
            color = tokens.textMuted,
        )
    }
}

@Composable
private fun LiveSceneCard(
    scene: LiveScene,
    patternName: String,
    isActive: Boolean,
    onTrigger: () -> Unit,
    onCapture: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val tokens = PulseForgeTheme.tokens
    val shape = RoundedCornerShape(12.dp)
    val borderColor = when {
        isActive -> tokens.accentPrimary
        scene.populated -> tokens.borderBright
        else -> tokens.border
    }

    Surface(
        color = when {
            isActive -> tokens.accentPrimary.copy(alpha = 0.16f)
            scene.populated -> tokens.surfaceElevated
            else -> tokens.surface
        },
        shape = shape,
        modifier = modifier
            .heightIn(min = 76.dp)
            .border(if (isActive) 2.dp else 1.dp, borderColor, shape)
            .clip(shape)
            .clickable(onClick = onTrigger)
            .testTag("live_scene_card_${scene.index}"),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 10.dp, end = 2.dp, top = 6.dp, bottom = 6.dp),
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(2.dp),
                modifier = Modifier.weight(1f),
            ) {
                Text(
                    text = "0${scene.index + 1} · ${scene.name}",
                    style = MaterialTheme.typography.labelLarge,
                    color = if (isActive) tokens.accentPrimary else tokens.textPrimary,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = if (scene.populated) {
                        "${scene.bpm} BPM · $patternName"
                    } else {
                        "Vide · Capturer"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = if (scene.populated) tokens.textSecondary else tokens.textMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (scene.populated && scene.mutedBuses.isNotEmpty()) {
                    Text(
                        text = "${scene.mutedBuses.size} bus muet(s)",
                        style = MaterialTheme.typography.labelSmall,
                        color = tokens.accentWarning,
                        maxLines = 1,
                    )
                }
            }
            IconButton(
                onClick = onCapture,
                modifier = Modifier.testTag("live_scene_save_${scene.index}"),
            ) {
                Icon(
                    imageVector = if (scene.populated) Icons.Filled.Save else Icons.Filled.BookmarkAdd,
                    contentDescription = "Capturer l'état actuel dans la scène ${scene.name}",
                    tint = if (isActive) tokens.accentPrimary else tokens.textSecondary,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
    }
}

@Composable
private fun PerformanceFxPad(
    fx: LivePerformanceFx,
    icon: ImageVector,
    accent: Color,
    active: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val tokens = PulseForgeTheme.tokens
    val shape = RoundedCornerShape(12.dp)
    Surface(
        color = if (active) accent.copy(alpha = 0.24f) else tokens.surfaceElevated,
        shape = shape,
        modifier = modifier
            .heightIn(min = 72.dp)
            .border(if (active) 2.dp else 1.dp, if (active) accent else tokens.border, shape)
            .clip(shape)
            .clickable(onClick = onClick)
            .testTag("live_fx_${fx.id}"),
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 6.dp, vertical = 10.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = fx.label,
                tint = if (active) accent else tokens.textSecondary,
                modifier = Modifier.size(22.dp),
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = fx.label,
                style = MaterialTheme.typography.labelMedium,
                color = if (active) accent else tokens.textPrimary,
                fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun BusMutePad(
    bus: MixerBus,
    muted: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val tokens = PulseForgeTheme.tokens
    val shape = RoundedCornerShape(10.dp)
    val accent = if (muted) tokens.accentDanger else tokens.accentSuccess
    Surface(
        color = if (muted) tokens.accentDanger.copy(alpha = 0.18f) else tokens.surfaceElevated,
        shape = shape,
        modifier = modifier
            .heightIn(min = 56.dp)
            .border(1.dp, accent.copy(alpha = if (muted) 0.9f else 0.45f), shape)
            .clip(shape)
            .clickable(onClick = onClick)
            .testTag("live_mute_${bus.id}"),
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            modifier = Modifier.padding(horizontal = 4.dp, vertical = 6.dp),
        ) {
            Icon(
                imageVector = if (muted) Icons.Filled.VolumeOff else Icons.Filled.VolumeUp,
                contentDescription = if (muted) "Réactiver ${bus.label}" else "Couper ${bus.label}",
                tint = accent,
                modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = bus.label,
                style = MaterialTheme.typography.labelSmall,
                color = if (muted) tokens.accentDanger else tokens.textPrimary,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

private fun iconForPerfFx(fx: LivePerformanceFx): ImageVector = when (fx) {
    LivePerformanceFx.STUTTER -> Icons.Filled.Repeat
    LivePerformanceFx.TAPE_STOP -> Icons.Filled.FastRewind
    LivePerformanceFx.FILTER_LOW -> Icons.Filled.FilterAlt
    LivePerformanceFx.FILTER_HIGH -> Icons.Filled.Equalizer
    LivePerformanceFx.GATE -> Icons.Filled.Grain
    LivePerformanceFx.REVERB_WASH -> Icons.Filled.Waves
}
