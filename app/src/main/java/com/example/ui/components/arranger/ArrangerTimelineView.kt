package com.example.ui.components.arranger

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.FitScreen
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.GridOn
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.Piano
import androidx.compose.material.icons.filled.VolumeOff
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material.icons.filled.ZoomIn
import androidx.compose.material.icons.filled.ZoomOut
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
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.arranger.ArrangerBlock
import com.example.arranger.ArrangerBlockContent
import com.example.arranger.ArrangerEditor
import com.example.arranger.ArrangerSection
import com.example.arranger.ArrangerSectionType
import com.example.arranger.ArrangerSnapMode
import com.example.arranger.ArrangerTrack
import com.example.arranger.ArrangerTrackType
import com.example.arranger.ArrangerViewportMath
import com.example.arranger.ArrangementState
import com.example.sequencer.PatternData
import com.example.ui.theme.PulseForgeTheme
import com.example.ui.theme.PulseForgeThemeTokens
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.roundToInt

/**
 * Couleur thématique dédiée pour chacun des 7 types de sections de l'Arrangeur.
 * Dérivée exclusivement des jetons de thème (aucune couleur hex codée en dur).
 */
fun arrangerSectionColor(type: ArrangerSectionType, tokens: PulseForgeThemeTokens): Color = when (type) {
    ArrangerSectionType.INTRO -> tokens.accentPrimary
    ArrangerSectionType.VERSE -> tokens.accentSecondary
    ArrangerSectionType.BUILD -> tokens.accentWarning
    ArrangerSectionType.CHORUS -> tokens.accentSuccess
    ArrangerSectionType.BREAK -> tokens.accentDanger
    ArrangerSectionType.BRIDGE -> tokens.accentPrimary.copy(alpha = 0.78f)
    ArrangerSectionType.OUTRO -> tokens.textMuted
}

private fun arrangerTrackColor(type: ArrangerTrackType, tokens: PulseForgeThemeTokens): Color = when (type) {
    ArrangerTrackType.DRUMS -> tokens.accentPrimary
    ArrangerTrackType.BASS -> tokens.accentSecondary
    ArrangerTrackType.SYNTH -> tokens.accentSuccess
    ArrangerTrackType.VOCAL_AUDIO -> tokens.accentWarning
    ArrangerTrackType.FX -> tokens.accentDanger
}

private fun arrangerTrackIcon(type: ArrangerTrackType): ImageVector = when (type) {
    ArrangerTrackType.DRUMS -> Icons.Default.GraphicEq
    ArrangerTrackType.BASS -> Icons.Default.MusicNote
    ArrangerTrackType.SYNTH -> Icons.Default.Piano
    ArrangerTrackType.VOCAL_AUDIO -> Icons.Default.Mic
    ArrangerTrackType.FX -> Icons.Default.AutoAwesome
}

private data class TimelineBlockDragPreview(
    val blockId: String,
    val isResize: Boolean,
    val previewTrackIdx: Int,
    val previewStartStep: Int,
    val previewLengthSteps: Int,
)

private data class TimelineExternalDropPreview(
    val trackId: String,
    val trackIdx: Int,
    val startStep: Int,
    val lengthSteps: Int,
)

/**
 * Vue timeline complète et interactive de l'Arrangeur (LOT 2 + LOT 3) :
 * - Ligne de temps en mesures + sections colorées (7 types)
 * - Une ligne par instrument avec en-tête fixe et mute réel
 * - Zoom pincé à deux doigts ancré, boutons +/-, bouton « Tout voir », mini-carte interactive
 * - Édition directe LOT 3 : tap bloc -> studio / copies liées, appui long -> menu,
 *   glisser bloc (déplacer), glisser bord droit (étirer en boucle), aimant Mesure/Temps/Libre,
 *   surbrillance dépôt glisser-déposer depuis la bibliothèque, Undo/Redo illimités.
 */
@Composable
fun ArrangerTimelineView(
    arrangement: ArrangementState,
    patterns: List<PatternData>,
    bpm: Int,
    sampleRate: Int,
    currentSongSample: Long,
    currentSongBar: Int,
    isPlaying: Boolean,
    songMode: Boolean,
    onSeekToBar: (Int) -> Unit,
    onToggleTrackMute: (trackId: String, muted: Boolean) -> Unit,
    snapMode: ArrangerSnapMode = ArrangerSnapMode.BAR,
    selectedBlockId: String? = null,
    canUndo: Boolean = false,
    canRedo: Boolean = false,
    onUndo: () -> Unit = {},
    onRedo: () -> Unit = {},
    onCycleSnapMode: () -> Unit = {},
    onSelectBlock: (String?) -> Unit = {},
    onTapBlock: (blockId: String) -> Unit = {},
    onLongPressBlock: (blockId: String) -> Unit = {},
    onLongPressEmptyLane: (trackId: String, rawStep: Float) -> Unit = { _, _ -> },
    onMoveBlock: (blockId: String, targetTrackId: String, rawStep: Float) -> Unit = { _, _, _ -> },
    onResizeBlock: (blockId: String, rawLengthSteps: Float) -> Unit = { _, _ -> },
    externalDragWindowPos: Offset? = null,
    externalDragLengthSteps: Int = 16,
    onDropTargetUpdated: (Pair<String, Float>?) -> Unit = {},
    automationMode: Boolean = false,
    activeAutomationTarget: com.example.arranger.ArrangerAutomationTarget = com.example.arranger.ArrangerAutomationTarget.VOLUME,
    activeAutomationTrackId: String? = null,
    onCommitAutomation: (trackId: String, target: com.example.arranger.ArrangerAutomationTarget, points: List<com.example.arranger.AutomationPoint>) -> Unit = { _, _, _ -> },
    modifier: Modifier = Modifier,
) {
    val tokens = PulseForgeTheme.tokens
    val density = LocalDensity.current
    val touchSlop = LocalViewConfiguration.current.touchSlop
    val textMeasurer = rememberTextMeasurer()

    val totalBars = remember(arrangement) { arrangement.totalBars(minimumBars = 4) }
    val stepsPerBar = remember(arrangement) { arrangement.stepsPerBar.coerceAtLeast(1) }
    val stepsPerBeat = remember(arrangement) { arrangement.timeSignature.stepsPerBeat.coerceAtLeast(1) }
    val normLoop = remember(arrangement, totalBars) { arrangement.loopRegion.normalized(totalBars) }
    val sortedTracks = remember(arrangement.tracks) { arrangement.tracks.sortedBy { it.orderIndex } }
    val sortedSections = remember(arrangement.sections) { arrangement.sections.sortedBy { it.startBar } }
    val patternNames = remember(patterns) { patterns.associate { it.id to it.name } }
    val patternLengths = remember(patterns) { patterns.associate { it.id to it.safeLength.coerceAtLeast(1) } }
    val totalDurationLabel = remember(totalBars, bpm, arrangement.timeSignature) {
        ArrangerViewportMath.formatTotalDuration(totalBars, bpm, arrangement.timeSignature)
    }

    var pxPerBar by remember(arrangement.id) { mutableFloatStateOf(ArrangerViewportMath.DEFAULT_PX_PER_BAR) }
    var scrollPx by remember(arrangement.id) { mutableFloatStateOf(0f) }
    var viewportWidthPx by remember { mutableFloatStateOf(320f) }
    var canvasBoundsWindow by remember { mutableStateOf<Rect?>(null) }
    var followPlayhead by remember { mutableStateOf(true) }
    var didInitialFit by remember(arrangement.id) { mutableStateOf(false) }
    var blockGesturePreview by remember { mutableStateOf<TimelineBlockDragPreview?>(null) }
    var activeAutomationStroke by remember { mutableStateOf<List<com.example.arranger.AutomationPoint>?>(null) }
    var activeAutomationTrackIndex by remember { mutableStateOf<Int?>(null) }

    val latestBlocks by rememberUpdatedState(arrangement.blocks)
    val latestTracks by rememberUpdatedState(sortedTracks)
    val latestSnapMode by rememberUpdatedState(snapMode)
    val latestAutomationMode by rememberUpdatedState(automationMode)
    val latestAutomationTarget by rememberUpdatedState(activeAutomationTarget)
    val latestAutomationTrackId by rememberUpdatedState(activeAutomationTrackId)
    val latestCommitAutomation by rememberUpdatedState(onCommitAutomation)

    val playheadBar = remember(currentSongSample, currentSongBar, sampleRate, bpm, arrangement.timeSignature, totalBars, songMode) {
        if (songMode && currentSongSample > 0L) {
            ArrangerViewportMath.barFractionFromSample(
                sampleFrame = currentSongSample,
                sampleRate = sampleRate,
                bpm = bpm,
                timeSignature = arrangement.timeSignature,
                totalBars = totalBars,
            )
        } else {
            currentSongBar.coerceIn(0, (totalBars - 1).coerceAtLeast(0)).toFloat()
        }
    }

    LaunchedEffect(viewportWidthPx, totalBars) {
        if (!didInitialFit && viewportWidthPx > 60f) {
            val fitPx = ArrangerViewportMath.computeFitAllPxPerBar(totalBars, viewportWidthPx)
            if (totalBars <= 32) {
                pxPerBar = fitPx.coerceAtLeast(18f)
                scrollPx = 0f
            }
            didInitialFit = true
        }
    }

    LaunchedEffect(playheadBar, isPlaying, followPlayhead, pxPerBar, viewportWidthPx, totalBars) {
        if (followPlayhead && (isPlaying || songMode)) {
            val nextScroll = ArrangerViewportMath.computePlayheadFollowScrollPx(
                playheadBar = playheadBar,
                pxPerBar = pxPerBar,
                currentScrollPx = scrollPx,
                viewportWidthPx = viewportWidthPx,
                totalBars = totalBars,
            )
            if (nextScroll != null) {
                scrollPx = nextScroll
            }
        }
    }

    val trackIndexById = remember(sortedTracks) {
        sortedTracks.mapIndexed { idx, trk -> trk.id to idx }.toMap()
    }

    val rulerHeight = 22.dp
    val sectionStripHeight = 22.dp
    val timelineCd = stringResource(R.string.arranger_timeline_cd)

    Surface(
        color = tokens.surface,
        shape = RoundedCornerShape(14.dp),
        modifier = modifier
            .fillMaxWidth()
            .border(1.dp, tokens.borderBright, RoundedCornerShape(14.dp))
            .testTag("arranger_lot2_timeline_card"),
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .padding(10.dp),
        ) {
            val isLandscapeOrWide = maxWidth >= 600.dp
            val headerWidth: Dp = if (isLandscapeOrWide) 128.dp else 88.dp
            val laneHeight: Dp = if (isLandscapeOrWide) 46.dp else 40.dp
            val totalGridHeight: Dp = rulerHeight + sectionStripHeight + laneHeight * sortedTracks.size.coerceAtLeast(1)

            val rulerHeightPx = with(density) { rulerHeight.toPx() }
            val sectionStripHeightPx = with(density) { sectionStripHeight.toPx() }
            val tracksTopYPx = rulerHeightPx + sectionStripHeightPx
            val laneHeightPx = with(density) { laneHeight.toPx() }
            val blockPadVPx = with(density) { 4.dp.toPx() }
            val edgeHandleHitPx = with(density) { 16.dp.toPx() }

            // Calcul en direct de la cible glisser-déposer externe depuis la bibliothèque du projet
            val externalDropPreview = remember(
                externalDragWindowPos,
                canvasBoundsWindow,
                sortedTracks,
                pxPerBar,
                scrollPx,
                tracksTopYPx,
                laneHeightPx,
                stepsPerBar,
                stepsPerBeat,
                snapMode,
                externalDragLengthSteps,
            ) {
                val pos = externalDragWindowPos
                val rect = canvasBoundsWindow
                if (pos == null || rect == null || sortedTracks.isEmpty() || !rect.contains(pos)) {
                    null
                } else {
                    val localX = (pos.x - rect.left).coerceAtLeast(0f)
                    val localY = (pos.y - rect.top).coerceAtLeast(tracksTopYPx)
                    val tIdx = floor((localY - tracksTopYPx) / laneHeightPx).toInt().coerceIn(0, sortedTracks.lastIndex)
                    val safePx = ArrangerViewportMath.clampPxPerBar(pxPerBar)
                    val rawStep = ((scrollPx + localX) / safePx) * stepsPerBar.toFloat()
                    val snappedStart = ArrangerEditor.snapStep(rawStep, stepsPerBar, stepsPerBeat, snapMode)
                    TimelineExternalDropPreview(
                        trackId = sortedTracks[tIdx].id,
                        trackIdx = tIdx,
                        startStep = snappedStart,
                        lengthSteps = externalDragLengthSteps.coerceAtLeast(stepsPerBeat),
                    )
                }
            }

            LaunchedEffect(externalDropPreview) {
                if (externalDropPreview != null) {
                    onDropTargetUpdated(externalDropPreview.trackId to externalDropPreview.startStep.toFloat())
                } else {
                    onDropTargetUpdated(null)
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                ArrangerTimelineHeader(
                    totalBars = totalBars,
                    blockCount = arrangement.blocks.size,
                    totalDurationLabel = totalDurationLabel,
                    keyLabel = arrangement.key.displayLabel(),
                    timeSigLabel = "${arrangement.timeSignature.safeNumerator}/${arrangement.timeSignature.safeDenominator}",
                    followPlayhead = followPlayhead,
                    snapMode = snapMode,
                    canUndo = canUndo,
                    canRedo = canRedo,
                    onUndo = onUndo,
                    onRedo = onRedo,
                    onCycleSnapMode = onCycleSnapMode,
                    onToggleFollow = { followPlayhead = !followPlayhead },
                    onFitAll = {
                        pxPerBar = ArrangerViewportMath.computeFitAllPxPerBar(totalBars, viewportWidthPx)
                        scrollPx = 0f
                    },
                    onZoomOut = {
                        val (nextPx, nextScroll) = ArrangerViewportMath.zoomAroundAnchor(
                            currentPxPerBar = pxPerBar,
                            zoomFactor = 0.72f,
                            anchorScreenX = viewportWidthPx * 0.5f,
                            currentScrollPx = scrollPx,
                            totalBars = totalBars,
                            viewportWidthPx = viewportWidthPx,
                        )
                        pxPerBar = nextPx
                        scrollPx = nextScroll
                    },
                    onZoomIn = {
                        val (nextPx, nextScroll) = ArrangerViewportMath.zoomAroundAnchor(
                            currentPxPerBar = pxPerBar,
                            zoomFactor = 1.38f,
                            anchorScreenX = viewportWidthPx * 0.5f,
                            currentScrollPx = scrollPx,
                            totalBars = totalBars,
                            viewportWidthPx = viewportWidthPx,
                        )
                        pxPerBar = nextPx
                        scrollPx = nextScroll
                    },
                )

                // Légende rapide des 7 types de sections colorées
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                ) {
                    ArrangerSectionType.entries.forEach { secType ->
                        val c = arrangerSectionColor(secType, tokens)
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(c.copy(alpha = 0.14f))
                                .border(1.dp, c.copy(alpha = 0.45f), RoundedCornerShape(6.dp))
                                .padding(horizontal = 6.dp, vertical = 2.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .clip(RoundedCornerShape(2.dp))
                                    .background(c),
                            )
                            Text(
                                text = secType.label,
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                color = tokens.textSecondary,
                                maxLines = 1,
                            )
                        }
                    }
                }

                // Mini-carte interactive de l'intégralité du morceau
                ArrangerMinimap(
                    totalBars = totalBars,
                    stepsPerBar = stepsPerBar,
                    trackCount = sortedTracks.size.coerceAtLeast(1),
                    trackIndexById = trackIndexById,
                    tracks = sortedTracks,
                    sections = sortedSections,
                    blocks = arrangement.blocks,
                    loopEnabled = normLoop.enabled,
                    loopStartBar = normLoop.startBar,
                    loopEndBar = normLoop.endBar,
                    playheadBar = playheadBar,
                    scrollPx = scrollPx,
                    viewportWidthPx = viewportWidthPx,
                    pxPerBar = pxPerBar,
                    tokens = tokens,
                    onJumpScroll = { targetScroll ->
                        followPlayhead = false
                        scrollPx = targetScroll
                    },
                )

                // Corps principal : en-têtes fixes des pistes + Canvas interactif
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(totalGridHeight)
                        .clip(RoundedCornerShape(10.dp))
                        .background(tokens.background)
                        .border(1.dp, tokens.border, RoundedCornerShape(10.dp)),
                ) {
                    Column(
                        modifier = Modifier
                            .width(headerWidth)
                            .fillMaxHeight()
                            .background(tokens.surfaceElevated),
                    ) {
                        Box(
                            contentAlignment = Alignment.CenterStart,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(rulerHeight + sectionStripHeight)
                                .border(0.5.dp, tokens.border)
                                .padding(horizontal = 8.dp),
                        ) {
                            Text(
                                text = if (isLandscapeOrWide) "Pistes / Mes." else "Pistes",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = tokens.textMuted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        sortedTracks.forEach { track ->
                            val trkColor = arrangerTrackColor(track.type, tokens)
                            val muteCd = stringResource(R.string.arranger_track_mute_cd, track.name)
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(laneHeight)
                                    .border(0.5.dp, tokens.border)
                                    .padding(start = 6.dp),
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                    modifier = Modifier.weight(1f),
                                ) {
                                    Icon(
                                        imageVector = arrangerTrackIcon(track.type),
                                        contentDescription = null,
                                        tint = if (track.muted) tokens.textMuted else trkColor,
                                        modifier = Modifier.size(14.dp),
                                    )
                                    Text(
                                        text = if (isLandscapeOrWide) track.name else track.type.shortLabel,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = if (track.muted) tokens.textMuted else tokens.textPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                IconButton(
                                    onClick = { onToggleTrackMute(track.id, !track.muted) },
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .testTag("arranger_track_mute_${track.id}"),
                                ) {
                                    Icon(
                                        imageVector = if (track.muted) Icons.Default.VolumeOff else Icons.Default.VolumeUp,
                                        contentDescription = muteCd,
                                        tint = if (track.muted) tokens.accentDanger else tokens.textSecondary,
                                        modifier = Modifier.size(16.dp),
                                    )
                                }
                            }
                        }
                    }

                    val visibleSlice = remember(arrangement.blocks, stepsPerBar, scrollPx, viewportWidthPx, pxPerBar) {
                        ArrangerViewportMath.cullVisibleBlocks(
                            blocks = arrangement.blocks,
                            stepsPerBar = stepsPerBar,
                            scrollPx = scrollPx,
                            viewportWidthPx = viewportWidthPx,
                            pxPerBar = pxPerBar,
                        )
                    }
                    val sectionLabelStyle = remember(tokens.textPrimary) {
                        TextStyle(color = tokens.textPrimary, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                    }
                    val rulerLabelStyle = remember(tokens.textMuted) {
                        TextStyle(color = tokens.textMuted, fontSize = 9.sp, fontWeight = FontWeight.Medium)
                    }
                    val blockLabelStyle = remember(tokens.textPrimary) {
                        TextStyle(color = tokens.textPrimary, fontSize = 9.sp, fontWeight = FontWeight.SemiBold)
                    }

                    fun hitTestBlock(offset: Offset): Pair<ArrangerBlock, Boolean>? {
                        if (offset.y <= tracksTopYPx || sortedTracks.isEmpty()) return null
                        val safePx = ArrangerViewportMath.clampPxPerBar(pxPerBar)
                        val tIdx = floor((offset.y - tracksTopYPx) / laneHeightPx).toInt()
                        if (tIdx !in sortedTracks.indices) return null
                        val targetTrackId = sortedTracks[tIdx].id
                        val hit = latestBlocks.lastOrNull { blk ->
                            if (blk.trackId != targetTrackId) return@lastOrNull false
                            val bx = (blk.startStep.toFloat() / stepsPerBar.toFloat()) * safePx - scrollPx
                            val bw = ((blk.lengthSteps.toFloat() / stepsPerBar.toFloat()) * safePx).coerceAtLeast(10f)
                            val by = tracksTopYPx + tIdx * laneHeightPx + blockPadVPx
                            val bh = (laneHeightPx - blockPadVPx * 2f).coerceAtLeast(8f)
                            offset.x in (bx - 4f)..(bx + bw + 8f) && offset.y in by..(by + bh)
                        } ?: return null
                        val bx = (hit.startStep.toFloat() / stepsPerBar.toFloat()) * safePx - scrollPx
                        val bw = ((hit.lengthSteps.toFloat() / stepsPerBar.toFloat()) * safePx).coerceAtLeast(10f)
                        val isRightHandle = bw >= 22f && offset.x >= (bx + bw - edgeHandleHitPx)
                        return hit to isRightHandle
                    }

                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .onGloballyPositioned { coords ->
                                canvasBoundsWindow = coords.boundsInWindow()
                            }
                            .onSizeChanged { sz ->
                                if (sz.width > 0) {
                                    viewportWidthPx = sz.width.toFloat()
                                    scrollPx = ArrangerViewportMath.clampScrollPx(
                                        scrollPx,
                                        totalBars,
                                        pxPerBar,
                                        viewportWidthPx,
                                    )
                                }
                            }
                            .semantics { contentDescription = timelineCd }
                            .pointerInput(totalBars, pxPerBar, scrollPx, viewportWidthPx, tracksTopYPx, laneHeightPx, sortedTracks.size) {
                                detectTapGestures(
                                    onTap = { offset ->
                                        if (offset.y <= tracksTopYPx) {
                                            val clickedBar = floor((scrollPx + offset.x) / ArrangerViewportMath.clampPxPerBar(pxPerBar))
                                                .toInt()
                                                .coerceIn(0, (totalBars - 1).coerceAtLeast(0))
                                            onSeekToBar(clickedBar)
                                        } else if (latestAutomationMode) {
                                            val tIdx = floor((offset.y - tracksTopYPx) / laneHeightPx).toInt().coerceIn(0, (latestTracks.size - 1).coerceAtLeast(0))
                                            val safePx = ArrangerViewportMath.clampPxPerBar(pxPerBar)
                                            val curStep = (((scrollPx + offset.x) / safePx) * stepsPerBar).toInt().coerceAtLeast(0)
                                            val laneTop = tracksTopYPx + tIdx * laneHeightPx
                                            val normY = (1f - ((offset.y - laneTop) / laneHeightPx)).coerceIn(0f, 1f)
                                            val valActual = when (latestAutomationTarget) {
                                                com.example.arranger.ArrangerAutomationTarget.PAN -> (normY * 2f - 1f).coerceIn(-1f, 1f)
                                                else -> normY
                                            }
                                            val tid = latestAutomationTrackId ?: latestTracks[tIdx].id
                                            latestCommitAutomation(tid, latestAutomationTarget, listOf(com.example.arranger.AutomationPoint(curStep, valActual)))
                                        } else {
                                            val hit = hitTestBlock(offset)
                                            if (hit != null) {
                                                onSelectBlock(hit.first.id)
                                                onTapBlock(hit.first.id)
                                            } else {
                                                onSelectBlock(null)
                                            }
                                        }
                                    },
                                    onLongPress = { offset ->
                                        if (offset.y > tracksTopYPx && !latestAutomationMode) {
                                            val hit = hitTestBlock(offset)
                                            if (hit != null) {
                                                onSelectBlock(hit.first.id)
                                                onLongPressBlock(hit.first.id)
                                            } else if (sortedTracks.isNotEmpty()) {
                                                val tIdx = floor((offset.y - tracksTopYPx) / laneHeightPx).toInt().coerceIn(0, sortedTracks.lastIndex)
                                                val safePx = ArrangerViewportMath.clampPxPerBar(pxPerBar)
                                                val rawStep = ((scrollPx + offset.x) / safePx) * stepsPerBar.toFloat()
                                                onLongPressEmptyLane(sortedTracks[tIdx].id, rawStep)
                                            }
                                        }
                                    },
                                )
                            }
                            .pointerInput(totalBars, viewportWidthPx, tracksTopYPx, laneHeightPx, stepsPerBar, stepsPerBeat, latestAutomationMode) {
                                awaitEachGesture {
                                    val down = awaitFirstDown(requireUnconsumed = false)
                                    val downHit = hitTestBlock(down.position)
                                    var totalDragDist = 0f
                                    var gestureMode = 0 // 0=pending, 1=pan_or_zoom, 2=move_block, 3=resize_block, 4=draw_automation
                                    var activeBlock = downHit?.first
                                    val initialIsResize = downHit?.second == true
                                    var dragDeltaTotalX = 0f
                                    var dragDeltaTotalY = 0f

                                    try {
                                        do {
                                            val event = awaitPointerEvent()
                                            val pressed = event.changes.count { it.pressed }
                                            if (pressed >= 2) {
                                                gestureMode = 1
                                                blockGesturePreview = null
                                                activeAutomationStroke = null
                                                val zoomChange = event.calculateZoom()
                                                val panChange = event.calculatePan()
                                                val centroid = event.calculateCentroid(useCurrent = false)
                                                if (zoomChange != 1f || panChange.x != 0f) {
                                                    followPlayhead = false
                                                    val (nextPx, zoomedScroll) = ArrangerViewportMath.zoomAroundAnchor(
                                                        currentPxPerBar = pxPerBar,
                                                        zoomFactor = zoomChange,
                                                        anchorScreenX = centroid.x,
                                                        currentScrollPx = scrollPx,
                                                        totalBars = totalBars,
                                                        viewportWidthPx = viewportWidthPx,
                                                    )
                                                    pxPerBar = nextPx
                                                    scrollPx = ArrangerViewportMath.clampScrollPx(
                                                        zoomedScroll - panChange.x,
                                                        totalBars,
                                                        nextPx,
                                                        viewportWidthPx,
                                                    )
                                                    event.changes.forEach { if (it.positionChanged()) it.consume() }
                                                }
                                            } else if (pressed == 1) {
                                                val pan = event.calculatePan()
                                                dragDeltaTotalX += pan.x
                                                dragDeltaTotalY += pan.y
                                                totalDragDist = hypot(dragDeltaTotalX, dragDeltaTotalY)

                                                if (gestureMode == 0 && totalDragDist > touchSlop) {
                                                    gestureMode = when {
                                                        latestAutomationMode && down.position.y > tracksTopYPx -> 4
                                                        activeBlock != null && initialIsResize -> 3
                                                        activeBlock != null -> 2
                                                        else -> 1
                                                    }
                                                }

                                                val safePx = ArrangerViewportMath.clampPxPerBar(pxPerBar)
                                                when (gestureMode) {
                                                    1 -> {
                                                        if (abs(pan.x) > 0.4f) {
                                                            followPlayhead = false
                                                            scrollPx = ArrangerViewportMath.clampScrollPx(
                                                                scrollPx - pan.x,
                                                                totalBars,
                                                                pxPerBar,
                                                                viewportWidthPx,
                                                            )
                                                            event.changes.forEach { if (it.positionChanged()) it.consume() }
                                                        }
                                                    }
                                                    2 -> {
                                                        val blk = activeBlock
                                                        if (blk != null) {
                                                            val origTIdx = trackIndexById[blk.trackId] ?: 0
                                                            val laneOffset = (dragDeltaTotalY / laneHeightPx).roundToInt()
                                                            val targetTIdx = (origTIdx + laneOffset).coerceIn(0, (latestTracks.size - 1).coerceAtLeast(0))
                                                            val rawStep = blk.startStep + (dragDeltaTotalX / safePx) * stepsPerBar.toFloat()
                                                            val snappedStart = ArrangerEditor.snapStep(rawStep, stepsPerBar, stepsPerBeat, latestSnapMode)
                                                            blockGesturePreview = TimelineBlockDragPreview(
                                                                blockId = blk.id,
                                                                isResize = false,
                                                                previewTrackIdx = targetTIdx,
                                                                previewStartStep = snappedStart,
                                                                previewLengthSteps = blk.lengthSteps,
                                                            )
                                                            event.changes.forEach { if (it.positionChanged()) it.consume() }
                                                        }
                                                    }
                                                    3 -> {
                                                        val blk = activeBlock
                                                        if (blk != null) {
                                                            val origTIdx = trackIndexById[blk.trackId] ?: 0
                                                            val rawLen = blk.lengthSteps + (dragDeltaTotalX / safePx) * stepsPerBar.toFloat()
                                                            val snappedLen = ArrangerEditor.snapLength(rawLen, stepsPerBar, stepsPerBeat, latestSnapMode)
                                                            blockGesturePreview = TimelineBlockDragPreview(
                                                                blockId = blk.id,
                                                                isResize = true,
                                                                previewTrackIdx = origTIdx,
                                                                previewStartStep = blk.startStep,
                                                                previewLengthSteps = snappedLen,
                                                            )
                                                            event.changes.forEach { if (it.positionChanged()) it.consume() }
                                                        }
                                                    }
                                                    4 -> {
                                                        val pos = event.changes.firstOrNull()?.position ?: down.position
                                                        val tIdx = floor((pos.y - tracksTopYPx) / laneHeightPx).toInt().coerceIn(0, (latestTracks.size - 1).coerceAtLeast(0))
                                                        activeAutomationTrackIndex = tIdx
                                                        val curStep = (((scrollPx + pos.x) / safePx) * stepsPerBar).toInt().coerceAtLeast(0)
                                                        val laneTop = tracksTopYPx + tIdx * laneHeightPx
                                                        val normY = (1f - ((pos.y - laneTop) / laneHeightPx)).coerceIn(0f, 1f)
                                                        val valActual = when (latestAutomationTarget) {
                                                            com.example.arranger.ArrangerAutomationTarget.PAN -> (normY * 2f - 1f).coerceIn(-1f, 1f)
                                                            else -> normY
                                                        }
                                                        val newPt = com.example.arranger.AutomationPoint(curStep, valActual)
                                                        val currentList = activeAutomationStroke.orEmpty()
                                                        if (currentList.isEmpty() || currentList.last().step != curStep || abs(currentList.last().value - valActual) > 0.02f) {
                                                            activeAutomationStroke = currentList + newPt
                                                        }
                                                        event.changes.forEach { if (it.positionChanged()) it.consume() }
                                                    }
                                                }
                                            }
                                        } while (event.changes.any { it.pressed })

                                        if (gestureMode == 4) {
                                            val stroke = activeAutomationStroke
                                            val tIdx = activeAutomationTrackIndex
                                            if (!stroke.isNullOrEmpty() && tIdx != null && tIdx in latestTracks.indices) {
                                                val tid = latestAutomationTrackId ?: latestTracks[tIdx].id
                                                latestCommitAutomation(tid, latestAutomationTarget, stroke)
                                            }
                                            activeAutomationStroke = null
                                            activeAutomationTrackIndex = null
                                        }

                                        val preview = blockGesturePreview
                                        val blk = activeBlock
                                        if (preview != null && blk != null) {
                                            if (gestureMode == 2 && preview.previewTrackIdx in latestTracks.indices) {
                                                val targetTrackId = latestTracks[preview.previewTrackIdx].id
                                                if (targetTrackId != blk.trackId || preview.previewStartStep != blk.startStep) {
                                                    onMoveBlock(blk.id, targetTrackId, preview.previewStartStep.toFloat())
                                                }
                                            } else if (gestureMode == 3 && preview.previewLengthSteps != blk.lengthSteps) {
                                                onResizeBlock(blk.id, preview.previewLengthSteps.toFloat())
                                            }
                                        }
                                    } finally {
                                        blockGesturePreview = null
                                        activeAutomationStroke = null
                                        activeAutomationTrackIndex = null
                                    }
                                }
                            }
                            .testTag("arranger_timeline_canvas"),
                    ) {
                        val loopDividerPathEffect = remember { PathEffect.dashPathEffect(floatArrayOf(5f, 4f), 0f) }

                        Canvas(modifier = Modifier.fillMaxSize()) {
                            val w = size.width
                            val h = size.height
                            val safePxPerBar = ArrangerViewportMath.clampPxPerBar(pxPerBar)
                            val firstVisBar = floor(scrollPx / safePxPerBar).toInt().coerceAtLeast(0)
                            val lastVisBar = ceil((scrollPx + w) / safePxPerBar).toInt().coerceAtMost(totalBars)

                            // 1. Fonds des bandes de sections colorées
                            for (si in sortedSections.indices) {
                                val sec = sortedSections[si]
                                if (sec.endBar <= firstVisBar || sec.startBar >= lastVisBar) continue
                                val secX = sec.startBar * safePxPerBar - scrollPx
                                val secW = sec.lengthBars * safePxPerBar
                                val secColor = arrangerSectionColor(sec.type, tokens)

                                drawRect(
                                    color = secColor.copy(alpha = 0.28f),
                                    topLeft = Offset(secX, rulerHeightPx),
                                    size = Size(secW, sectionStripHeightPx),
                                )
                                drawRect(
                                    color = secColor,
                                    topLeft = Offset(secX, rulerHeightPx),
                                    size = Size(secW, 2.dp.toPx()),
                                )
                                drawRect(
                                    color = secColor.copy(alpha = 0.055f),
                                    topLeft = Offset(secX, tracksTopYPx),
                                    size = Size(secW, (h - tracksTopYPx).coerceAtLeast(0f)),
                                )
                                if (secW >= 28f) {
                                    drawSectionLabel(
                                        textMeasurer = textMeasurer,
                                        section = sec,
                                        x = secX + 4f,
                                        y = rulerHeightPx + 4f,
                                        maxWidthPx = (secW - 6f).roundToInt(),
                                        style = sectionLabelStyle,
                                    )
                                }
                            }

                            // 2. Séparateurs horizontaux entre pistes
                            for (ti in 0..sortedTracks.size) {
                                val y = tracksTopYPx + ti * laneHeightPx
                                drawLine(
                                    color = tokens.border.copy(alpha = 0.7f),
                                    start = Offset(0f, y),
                                    end = Offset(w, y),
                                    strokeWidth = 1f,
                                )
                            }

                            // 3. Grille verticale en mesures & temps + règle graduée
                            val stride = ArrangerViewportMath.rulerLabelStride(safePxPerBar)
                            val showBeats = safePxPerBar >= 68f || snapMode == ArrangerSnapMode.BEAT
                            val beatsPerBar = arrangement.timeSignature.safeNumerator.coerceAtLeast(1)

                            drawRect(
                                color = tokens.surfaceElevated.copy(alpha = 0.9f),
                                topLeft = Offset.Zero,
                                size = Size(w, rulerHeightPx),
                            )

                            for (bar in firstVisBar..lastVisBar) {
                                val x = bar * safePxPerBar - scrollPx
                                val isPhrase = bar % 4 == 0
                                drawLine(
                                    color = if (isPhrase) tokens.borderBright else tokens.border.copy(alpha = 0.55f),
                                    start = Offset(x, if (isPhrase) 0f else rulerHeightPx * 0.45f),
                                    end = Offset(x, h),
                                    strokeWidth = if (isPhrase) 1.4f else 0.8f,
                                )
                                if (showBeats && bar < lastVisBar) {
                                    val beatPx = safePxPerBar / beatsPerBar.toFloat()
                                    for (b in 1 until beatsPerBar) {
                                        val bx = x + b * beatPx
                                        drawLine(
                                            color = tokens.border.copy(alpha = 0.25f),
                                            start = Offset(bx, tracksTopYPx),
                                            end = Offset(bx, h),
                                            strokeWidth = 0.6f,
                                        )
                                    }
                                }
                                if (bar < totalBars && bar % stride == 0 && x >= -16f && x < w - 12f) {
                                    val label = textMeasurer.measure(
                                        text = "${bar + 1}",
                                        style = rulerLabelStyle,
                                        maxLines = 1,
                                    )
                                    drawText(textLayoutResult = label, topLeft = Offset(x + 3f, 4f))
                                }
                            }

                            // 4. Zone de boucle active
                            if (normLoop.enabled) {
                                val lx = normLoop.startBar * safePxPerBar - scrollPx
                                val lw = (normLoop.endBar - normLoop.startBar).coerceAtLeast(1) * safePxPerBar
                                drawRect(
                                    color = tokens.accentPrimary.copy(alpha = 0.14f),
                                    topLeft = Offset(lx, 0f),
                                    size = Size(lw, rulerHeightPx),
                                )
                                drawLine(tokens.accentPrimary, Offset(lx, 0f), Offset(lx, h), strokeWidth = 2.2f)
                                drawLine(tokens.accentPrimary, Offset(lx + lw, 0f), Offset(lx + lw, h), strokeWidth = 2.2f)
                            }

                            // 5. Rendu des blocs visibles (culling O(visible)) + répétitions de boucle + poignée droite
                            val blockRadius = CornerRadius(5.dp.toPx(), 5.dp.toPx())
                            for (bi in visibleSlice.visible.indices) {
                                val blk = visibleSlice.visible[bi]
                                val tIdx = trackIndexById[blk.trackId] ?: continue
                                val track = sortedTracks[tIdx]
                                val baseColor = arrangerTrackColor(track.type, tokens)
                                val bx = (blk.startStep.toFloat() / stepsPerBar.toFloat()) * safePxPerBar - scrollPx
                                val bw = ((blk.lengthSteps.toFloat() / stepsPerBar.toFloat()) * safePxPerBar).coerceAtLeast(2f)
                                val by = tracksTopYPx + tIdx * laneHeightPx + blockPadVPx
                                val bh = (laneHeightPx - blockPadVPx * 2f).coerceAtLeast(6f)
                                val isMuted = blk.muted || track.muted
                                val isSelected = blk.id == selectedBlockId

                                drawRoundRect(
                                    color = baseColor.copy(alpha = if (isMuted) 0.18f else if (isSelected) 0.88f else 0.72f),
                                    topLeft = Offset(bx + 0.5f, by),
                                    size = Size((bw - 1f).coerceAtLeast(1f), bh),
                                    cornerRadius = blockRadius,
                                )
                                drawRoundRect(
                                    color = if (isSelected) tokens.textPrimary else baseColor.copy(alpha = if (isMuted) 0.4f else 1f),
                                    topLeft = Offset(bx + 0.5f, by),
                                    size = Size((bw - 1f).coerceAtLeast(1f), bh),
                                    cornerRadius = blockRadius,
                                    style = Stroke(width = if (isSelected) 2.2f else 1f),
                                )

                                // Lignes de boucle lorsque le bloc est étiré au-delà d'une boucle d'origine
                                val patContent = blk.content as? ArrangerBlockContent.PatternBlock
                                val baseLoopSteps = patContent?.let { patternLengths[it.patternId] } ?: stepsPerBar
                                if (blk.lengthSteps > baseLoopSteps && safePxPerBar >= 14f) {
                                    var repStep = baseLoopSteps
                                    while (repStep < blk.lengthSteps) {
                                        val rx = bx + (repStep.toFloat() / stepsPerBar.toFloat()) * safePxPerBar
                                        drawLine(
                                            color = tokens.textPrimary.copy(alpha = 0.45f),
                                            start = Offset(rx, by + 2f),
                                            end = Offset(rx, by + bh - 2f),
                                            strokeWidth = 1f,
                                            pathEffect = loopDividerPathEffect,
                                        )
                                        repStep += baseLoopSteps
                                    }
                                }

                                // Poignée d'étirement droite
                                if (bw >= 18f) {
                                    val hx = bx + bw - 4.5f
                                    drawLine(
                                        color = tokens.textPrimary.copy(alpha = if (isSelected) 0.95f else 0.55f),
                                        start = Offset(hx, by + bh * 0.25f),
                                        end = Offset(hx, by + bh * 0.75f),
                                        strokeWidth = if (isSelected) 2.2f else 1.4f,
                                    )
                                }

                                drawBlockInnerHint(
                                    blk = blk,
                                    x = bx + 2f,
                                    y = by + 2f,
                                    w = (bw - 6f).coerceAtLeast(0f),
                                    h = (bh - 4f).coerceAtLeast(0f),
                                    tint = tokens.textPrimary,
                                )

                                if (bw >= 38f) {
                                    val title = when (val c = blk.content) {
                                        is ArrangerBlockContent.PatternBlock -> patternNames[c.patternId] ?: "Pat"
                                        is ArrangerBlockContent.MidiBlock -> "MIDI (${c.notes.size})"
                                        is ArrangerBlockContent.AudioBlock -> "Audio"
                                    }
                                    val measured = textMeasurer.measure(
                                        text = title,
                                        style = blockLabelStyle.copy(
                                            color = if (isMuted) tokens.textMuted else tokens.textPrimary,
                                        ),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        constraints = androidx.compose.ui.unit.Constraints(maxWidth = (bw - 10f).roundToInt().coerceAtLeast(1)),
                                    )
                                    drawText(textLayoutResult = measured, topLeft = Offset(bx + 4f, by + 3f))
                                }
                            }

                            // 5b. Fantôme d'édition directe (déplacement ou étirement bord droit)
                            blockGesturePreview?.let { prev ->
                                val px = (prev.previewStartStep.toFloat() / stepsPerBar.toFloat()) * safePxPerBar - scrollPx
                                val pw = ((prev.previewLengthSteps.toFloat() / stepsPerBar.toFloat()) * safePxPerBar).coerceAtLeast(6f)
                                val py = tracksTopYPx + prev.previewTrackIdx * laneHeightPx + blockPadVPx
                                val ph = (laneHeightPx - blockPadVPx * 2f).coerceAtLeast(8f)
                                drawRoundRect(
                                    color = tokens.accentPrimary.copy(alpha = 0.25f),
                                    topLeft = Offset(px, py),
                                    size = Size(pw, ph),
                                    cornerRadius = blockRadius,
                                )
                                drawRoundRect(
                                    color = tokens.textPrimary,
                                    topLeft = Offset(px, py),
                                    size = Size(pw, ph),
                                    cornerRadius = blockRadius,
                                    style = Stroke(width = 2.4f, pathEffect = loopDividerPathEffect),
                                )
                            }

                            // 5c. Surbrillance de dépôt depuis la Bibliothèque du projet
                            externalDropPreview?.let { drop ->
                                val dx = (drop.startStep.toFloat() / stepsPerBar.toFloat()) * safePxPerBar - scrollPx
                                val dw = ((drop.lengthSteps.toFloat() / stepsPerBar.toFloat()) * safePxPerBar).coerceAtLeast(10f)
                                val dy = tracksTopYPx + drop.trackIdx * laneHeightPx + blockPadVPx
                                val dh = (laneHeightPx - blockPadVPx * 2f).coerceAtLeast(8f)
                                drawRoundRect(
                                    color = tokens.accentSuccess.copy(alpha = 0.34f),
                                    topLeft = Offset(dx, dy),
                                    size = Size(dw, dh),
                                    cornerRadius = blockRadius,
                                )
                                drawRoundRect(
                                    color = tokens.accentSuccess,
                                    topLeft = Offset(dx, dy),
                                    size = Size(dw, dh),
                                    cornerRadius = blockRadius,
                                    style = Stroke(width = 2.4f),
                                )
                            }

                            // 5d. Courbes d'automation dessinées au doigt (LOT 4)
                            val autoLanes = arrangement.automationLanes
                            if (autoLanes.isNotEmpty() || !activeAutomationStroke.isNullOrEmpty()) {
                                autoLanes.forEach { lane ->
                                    if (lane.enabled && lane.points.isNotEmpty()) {
                                        val tIdx = sortedTracks.indexOfFirst { it.id == lane.trackId }
                                        val laneTop = if (tIdx >= 0) tracksTopYPx + tIdx * laneHeightPx else tracksTopYPx
                                        val laneH = laneHeightPx
                                        val laneColor = when (lane.target) {
                                            com.example.arranger.ArrangerAutomationTarget.VOLUME -> tokens.accentPrimary
                                            com.example.arranger.ArrangerAutomationTarget.FILTER_CUTOFF -> tokens.accentWarning
                                            com.example.arranger.ArrangerAutomationTarget.PAN -> tokens.accentSecondary
                                            com.example.arranger.ArrangerAutomationTarget.FX_SEND -> tokens.accentDanger
                                        }
                                        val path = androidx.compose.ui.graphics.Path()
                                        var started = false
                                        lane.points.forEach { pt ->
                                            val px = (pt.step.toFloat() / stepsPerBar.toFloat()) * safePxPerBar - scrollPx
                                            val normVal = when (lane.target) {
                                                com.example.arranger.ArrangerAutomationTarget.PAN -> ((pt.value + 1f) * 0.5f).coerceIn(0f, 1f)
                                                else -> pt.value.coerceIn(0f, 1f)
                                            }
                                            val py = laneTop + (1f - normVal) * (laneH - 8f) + 4f
                                            if (!started) {
                                                path.moveTo(px, py)
                                                started = true
                                            } else {
                                                path.lineTo(px, py)
                                            }
                                            drawCircle(color = laneColor, radius = 3.dp.toPx(), center = Offset(px, py))
                                        }
                                        drawPath(path = path, color = laneColor.copy(alpha = 0.85f), style = Stroke(width = 2.4f))
                                    }
                                }

                                // Tracé direct en cours de dessin au doigt
                                activeAutomationStroke?.let { stroke ->
                                    val tIdx = activeAutomationTrackIndex ?: 0
                                    val laneTop = tracksTopYPx + tIdx * laneHeightPx
                                    val laneH = laneHeightPx
                                    val laneColor = tokens.accentSecondary
                                    val strokePath = androidx.compose.ui.graphics.Path()
                                    var started = false
                                    stroke.forEach { pt ->
                                        val px = (pt.step.toFloat() / stepsPerBar.toFloat()) * safePxPerBar - scrollPx
                                        val normVal = when (latestAutomationTarget) {
                                            com.example.arranger.ArrangerAutomationTarget.PAN -> ((pt.value + 1f) * 0.5f).coerceIn(0f, 1f)
                                            else -> pt.value.coerceIn(0f, 1f)
                                        }
                                        val py = laneTop + (1f - normVal) * (laneH - 8f) + 4f
                                        if (!started) {
                                            strokePath.moveTo(px, py)
                                            started = true
                                        } else {
                                            strokePath.lineTo(px, py)
                                        }
                                        drawCircle(color = laneColor, radius = 4.dp.toPx(), center = Offset(px, py))
                                    }
                                    drawPath(path = strokePath, color = laneColor, style = Stroke(width = 3.2f))
                                }
                            }

                            // 6. Tête de lecture temps réel calée sur l'échantillon moteur
                            val phX = playheadBar * safePxPerBar - scrollPx
                            if (phX in -2f..(w + 2f)) {
                                drawLine(tokens.accentDanger, Offset(phX, 0f), Offset(phX, h), strokeWidth = 2.6f)
                                drawCircle(tokens.accentDanger, radius = 5.dp.toPx(), center = Offset(phX, 6.dp.toPx()))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ArrangerTimelineHeader(
    totalBars: Int,
    blockCount: Int,
    totalDurationLabel: String,
    keyLabel: String,
    timeSigLabel: String,
    followPlayhead: Boolean,
    snapMode: ArrangerSnapMode,
    canUndo: Boolean,
    canRedo: Boolean,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    onCycleSnapMode: () -> Unit,
    onToggleFollow: () -> Unit,
    onFitAll: () -> Unit,
    onZoomOut: () -> Unit,
    onZoomIn: () -> Unit,
) {
    val tokens = PulseForgeTheme.tokens
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.weight(1f),
            ) {
                Text(
                    text = stringResource(R.string.arranger_total_duration, totalDurationLabel),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = tokens.accentSuccess,
                    modifier = Modifier.testTag("arranger_total_duration_text"),
                )
                Text(
                    text = "· $totalBars mes. · $timeSigLabel · $keyLabel",
                    style = MaterialTheme.typography.labelSmall,
                    color = tokens.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Surface(
                color = tokens.surfaceElevated,
                shape = RoundedCornerShape(6.dp),
            ) {
                Text(
                    text = stringResource(R.string.arranger_blocks_count, blockCount),
                    style = MaterialTheme.typography.labelSmall,
                    color = tokens.textMuted,
                    modifier = Modifier
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                        .testTag("arranger_blocks_count_badge"),
                )
            }
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
        ) {
            IconButton(
                onClick = onUndo,
                enabled = canUndo,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("arranger_undo_button"),
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.Undo,
                    contentDescription = stringResource(R.string.transport_undo),
                    tint = if (canUndo) tokens.accentPrimary else tokens.textMuted,
                )
            }
            IconButton(
                onClick = onRedo,
                enabled = canRedo,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("arranger_redo_button"),
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.Redo,
                    contentDescription = stringResource(R.string.transport_redo),
                    tint = if (canRedo) tokens.accentPrimary else tokens.textMuted,
                )
            }
            FilterChip(
                selected = snapMode != ArrangerSnapMode.OFF,
                onClick = onCycleSnapMode,
                leadingIcon = {
                    Icon(Icons.Default.GridOn, contentDescription = null, modifier = Modifier.size(16.dp))
                },
                label = {
                    Text(
                        text = stringResource(R.string.arranger_snap_prefix, snapMode.label),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                    )
                },
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = tokens.accentWarning.copy(alpha = 0.2f),
                    selectedLabelColor = tokens.accentWarning,
                ),
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("arranger_snap_chip"),
            )
            FilterChip(
                selected = false,
                onClick = onFitAll,
                leadingIcon = {
                    Icon(Icons.Default.FitScreen, contentDescription = null, modifier = Modifier.size(16.dp))
                },
                label = {
                    Text(
                        text = stringResource(R.string.arranger_fit_all),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                    )
                },
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("arranger_fit_all_button"),
            )
            FilterChip(
                selected = followPlayhead,
                onClick = onToggleFollow,
                leadingIcon = {
                    Icon(Icons.Default.MyLocation, contentDescription = null, modifier = Modifier.size(16.dp))
                },
                label = {
                    Text(
                        text = stringResource(R.string.arranger_follow_playhead),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                    )
                },
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = tokens.accentPrimary.copy(alpha = 0.25f),
                    selectedLabelColor = tokens.accentPrimary,
                ),
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("arranger_follow_playhead_toggle"),
            )
            IconButton(
                onClick = onZoomOut,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("arranger_zoom_out_button"),
            ) {
                Icon(
                    imageVector = Icons.Default.ZoomOut,
                    contentDescription = stringResource(R.string.arranger_zoom_out),
                    tint = tokens.textSecondary,
                )
            }
            IconButton(
                onClick = onZoomIn,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("arranger_zoom_in_button"),
            ) {
                Icon(
                    imageVector = Icons.Default.ZoomIn,
                    contentDescription = stringResource(R.string.arranger_zoom_in),
                    tint = tokens.textSecondary,
                )
            }
        }
    }
}

@Composable
private fun ArrangerMinimap(
    totalBars: Int,
    stepsPerBar: Int,
    trackCount: Int,
    trackIndexById: Map<String, Int>,
    tracks: List<ArrangerTrack>,
    sections: List<ArrangerSection>,
    blocks: List<ArrangerBlock>,
    loopEnabled: Boolean,
    loopStartBar: Int,
    loopEndBar: Int,
    playheadBar: Float,
    scrollPx: Float,
    viewportWidthPx: Float,
    pxPerBar: Float,
    tokens: PulseForgeThemeTokens,
    onJumpScroll: (Float) -> Unit,
) {
    var minimapWidthPx by remember { mutableFloatStateOf(300f) }
    val minimapCd = stringResource(R.string.arranger_minimap_label)

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(34.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(tokens.background)
            .border(1.dp, tokens.border, RoundedCornerShape(8.dp))
            .onSizeChanged { if (it.width > 0) minimapWidthPx = it.width.toFloat() }
            .semantics { contentDescription = minimapCd }
            .pointerInput(totalBars, pxPerBar, viewportWidthPx, minimapWidthPx) {
                detectTapGestures { offset ->
                    val target = ArrangerViewportMath.minimapTouchToScrollPx(
                        touchX = offset.x,
                        minimapWidthPx = minimapWidthPx,
                        totalBars = totalBars,
                        pxPerBar = pxPerBar,
                        viewportWidthPx = viewportWidthPx,
                    )
                    onJumpScroll(target)
                }
            }
            .pointerInput(totalBars, pxPerBar, viewportWidthPx, minimapWidthPx) {
                detectHorizontalDragGestures { change, _ ->
                    change.consume()
                    val target = ArrangerViewportMath.minimapTouchToScrollPx(
                        touchX = change.position.x,
                        minimapWidthPx = minimapWidthPx,
                        totalBars = totalBars,
                        pxPerBar = pxPerBar,
                        viewportWidthPx = viewportWidthPx,
                    )
                    onJumpScroll(target)
                }
            }
            .testTag("arranger_minimap"),
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val safeTotal = totalBars.coerceAtLeast(1).toFloat()
            val barW = w / safeTotal

            for (i in sections.indices) {
                val sec = sections[i]
                val c = arrangerSectionColor(sec.type, tokens)
                drawRect(
                    color = c.copy(alpha = 0.25f),
                    topLeft = Offset(sec.startBar * barW, 0f),
                    size = Size((sec.lengthBars * barW).coerceAtLeast(1f), h),
                )
            }

            val laneH = h / trackCount.coerceAtLeast(1).toFloat()
            val totalSteps = safeTotal * stepsPerBar.coerceAtLeast(1)
            for (i in blocks.indices) {
                val blk = blocks[i]
                val tIdx = trackIndexById[blk.trackId] ?: continue
                val trk = tracks[tIdx]
                val c = arrangerTrackColor(trk.type, tokens)
                val bx = (blk.startStep.toFloat() / totalSteps) * w
                val bw = ((blk.lengthSteps.toFloat() / totalSteps) * w).coerceAtLeast(1.2f)
                drawRect(
                    color = c.copy(alpha = if (blk.muted || trk.muted) 0.2f else 0.78f),
                    topLeft = Offset(bx, tIdx * laneH + 1f),
                    size = Size(bw, (laneH - 2f).coerceAtLeast(1.5f)),
                )
            }

            if (loopEnabled) {
                drawRect(
                    color = tokens.accentPrimary.copy(alpha = 0.22f),
                    topLeft = Offset(loopStartBar * barW, 0f),
                    size = Size((loopEndBar - loopStartBar).coerceAtLeast(1) * barW, h),
                    style = Stroke(width = 1.4f),
                )
            }

            val safePx = ArrangerViewportMath.clampPxPerBar(pxPerBar)
            val visStartRatio = (scrollPx / safePx / safeTotal).coerceIn(0f, 1f)
            val visWidthRatio = (viewportWidthPx / safePx / safeTotal).coerceIn(0.03f, 1f)
            val vx = visStartRatio * w
            val vw = (visWidthRatio * w).coerceAtMost(w - vx)
            drawRoundRect(
                color = tokens.textPrimary.copy(alpha = 0.14f),
                topLeft = Offset(vx, 1f),
                size = Size(vw.coerceAtLeast(4f), h - 2f),
                cornerRadius = CornerRadius(4f, 4f),
            )
            drawRoundRect(
                color = tokens.textPrimary.copy(alpha = 0.9f),
                topLeft = Offset(vx, 1f),
                size = Size(vw.coerceAtLeast(4f), h - 2f),
                cornerRadius = CornerRadius(4f, 4f),
                style = Stroke(width = 1.6f),
            )

            val phX = (playheadBar / safeTotal).coerceIn(0f, 1f) * w
            drawLine(tokens.accentDanger, Offset(phX, 0f), Offset(phX, h), strokeWidth = 2f)
        }
    }
}

private fun DrawScope.drawSectionLabel(
    textMeasurer: TextMeasurer,
    section: ArrangerSection,
    x: Float,
    y: Float,
    maxWidthPx: Int,
    style: TextStyle,
) {
    if (maxWidthPx < 16) return
    val text = if (maxWidthPx < 56) section.type.shortLabel else section.name
    val layout = textMeasurer.measure(
        text = text,
        style = style,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        constraints = androidx.compose.ui.unit.Constraints(maxWidth = maxWidthPx),
    )
    drawText(textLayoutResult = layout, topLeft = Offset(x, y))
}

private fun DrawScope.drawBlockInnerHint(
    blk: ArrangerBlock,
    x: Float,
    y: Float,
    w: Float,
    h: Float,
    tint: Color,
) {
    if (w < 12f || h < 8f) return
    when (val c = blk.content) {
        is ArrangerBlockContent.MidiBlock -> {
            val count = minOf(c.notes.size, 8)
            for (i in 0 until count) {
                val n = c.notes[i]
                val nx = x + (n.startStep.toFloat() / blk.lengthSteps.coerceAtLeast(1).toFloat()).coerceIn(0f, 0.9f) * w
                val nw = ((n.durationSteps.toFloat() / blk.lengthSteps.coerceAtLeast(1).toFloat()) * w).coerceIn(2f, w * 0.4f)
                val ny = y + (1f - ((n.pitch - 36).toFloat() / 48f).coerceIn(0.1f, 0.9f)) * h
                drawLine(
                    color = tint.copy(alpha = 0.65f),
                    start = Offset(nx, ny),
                    end = Offset((nx + nw).coerceAtMost(x + w), ny),
                    strokeWidth = 2f,
                )
            }
        }
        is ArrangerBlockContent.AudioBlock -> {
            val bars = ((w / 4f).toInt()).coerceIn(3, 28)
            val step = w / bars.toFloat()
            val midY = y + h * 0.58f
            for (i in 0 until bars) {
                val amp = (0.25f + ((i * 37) % 10) / 14f) * (h * 0.36f)
                val lx = x + i * step
                drawLine(
                    color = tint.copy(alpha = 0.5f),
                    start = Offset(lx, midY - amp),
                    end = Offset(lx, midY + amp),
                    strokeWidth = 1.4f,
                )
            }
        }
        is ArrangerBlockContent.PatternBlock -> Unit
    }
}
