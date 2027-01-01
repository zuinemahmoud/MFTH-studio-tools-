package com.example.arranger

import com.example.sequencer.TimeSignature
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt

/**
 * Mathématiques pures de la vue timeline de l'Arrangeur (LOT 2).
 * Gère le zoom pincé ancré, le « Tout voir », le culling pour 200+ blocs,
 * la mini-carte et le suivi automatique de la tête de lecture.
 */
object ArrangerViewportMath {
    const val MIN_PX_PER_BAR = 4f
    const val MAX_PX_PER_BAR = 260f
    const val DEFAULT_PX_PER_BAR = 52f

    data class VisibleBlockSlice<T>(
        val visible: List<T>,
        val startStep: Int,
        val endStep: Int,
    )

    fun clampPxPerBar(pxPerBar: Float, minPx: Float = MIN_PX_PER_BAR, maxPx: Float = MAX_PX_PER_BAR): Float =
        if (!pxPerBar.isFinite()) DEFAULT_PX_PER_BAR else pxPerBar.coerceIn(minPx, maxPx)

    fun contentWidthPx(totalBars: Int, pxPerBar: Float): Float =
        totalBars.coerceAtLeast(1).toFloat() * clampPxPerBar(pxPerBar)

    fun maxScrollPx(totalBars: Int, pxPerBar: Float, viewportWidthPx: Float): Float =
        (contentWidthPx(totalBars, pxPerBar) - viewportWidthPx.coerceAtLeast(1f)).coerceAtLeast(0f)

    fun clampScrollPx(scrollPx: Float, totalBars: Int, pxPerBar: Float, viewportWidthPx: Float): Float {
        if (!scrollPx.isFinite()) return 0f
        return scrollPx.coerceIn(0f, maxScrollPx(totalBars, pxPerBar, viewportWidthPx))
    }

    /**
     * Calcule le niveau de zoom exact pour afficher 100 % du morceau à l'écran (« Tout voir »).
     */
    fun computeFitAllPxPerBar(
        totalBars: Int,
        viewportWidthPx: Float,
        minPx: Float = MIN_PX_PER_BAR,
        maxPx: Float = MAX_PX_PER_BAR,
    ): Float {
        val safeBars = totalBars.coerceAtLeast(1).toFloat()
        val safeWidth = viewportWidthPx.coerceAtLeast(1f)
        return (safeWidth / safeBars).coerceIn(minPx, maxPx)
    }

    /**
     * Zoom à deux doigts ancré autour du centroïde du geste :
     * la mesure située sous les doigts reste immobile pendant le pincement.
     */
    fun zoomAroundAnchor(
        currentPxPerBar: Float,
        zoomFactor: Float,
        anchorScreenX: Float,
        currentScrollPx: Float,
        totalBars: Int,
        viewportWidthPx: Float,
    ): Pair<Float, Float> {
        val safeCurrent = clampPxPerBar(currentPxPerBar)
        val safeZoom = if (zoomFactor.isFinite() && zoomFactor > 0f) zoomFactor else 1f
        val nextPxPerBar = clampPxPerBar(safeCurrent * safeZoom)
        val anchorBar = (currentScrollPx + anchorScreenX.coerceAtLeast(0f)) / safeCurrent
        val rawNextScroll = anchorBar * nextPxPerBar - anchorScreenX.coerceAtLeast(0f)
        val nextScroll = clampScrollPx(rawNextScroll, totalBars, nextPxPerBar, viewportWidthPx)
        return nextPxPerBar to nextScroll
    }

    /**
     * Retourne uniquement les blocs intersectant la fenêtre horizontale visible.
     * Permet de rendre 200+ blocs de façon fluide sans dessiner hors écran.
     */
    fun cullVisibleBlocks(
        blocks: List<ArrangerBlock>,
        stepsPerBar: Int,
        scrollPx: Float,
        viewportWidthPx: Float,
        pxPerBar: Float,
        marginBars: Float = 0.5f,
    ): VisibleBlockSlice<ArrangerBlock> {
        if (blocks.isEmpty()) return VisibleBlockSlice(emptyList(), 0, 0)
        val safePxPerBar = clampPxPerBar(pxPerBar)
        val safeStepsPerBar = stepsPerBar.coerceAtLeast(1)
        val startBar = (scrollPx / safePxPerBar - marginBars).coerceAtLeast(0f)
        val endBar = ((scrollPx + viewportWidthPx.coerceAtLeast(1f)) / safePxPerBar + marginBars).coerceAtLeast(startBar)
        val startStep = floor(startBar * safeStepsPerBar).toInt().coerceAtLeast(0)
        val endStep = ceil(endBar * safeStepsPerBar).toInt().coerceAtLeast(startStep + 1)

        val visible = ArrayList<ArrangerBlock>(minOf(blocks.size, 64))
        for (i in blocks.indices) {
            val blk = blocks[i]
            if (blk.endStep > startStep && blk.startStep < endStep) {
                visible.add(blk)
            }
        }
        return VisibleBlockSlice(visible, startStep, endStep)
    }

    /**
     * Pas d'affichage des numéros de mesures sur la règle selon le zoom pour éviter tout chevauchement.
     */
    fun rulerLabelStride(pxPerBar: Float): Int = when {
        pxPerBar >= 44f -> 1
        pxPerBar >= 22f -> 2
        pxPerBar >= 11f -> 4
        pxPerBar >= 5.5f -> 8
        else -> 16
    }

    /**
     * Calcule la nouvelle position de défilement pour suivre la tête de lecture à l'écran.
     * Retourne `null` si la tête est déjà confortablement visible.
     */
    fun computePlayheadFollowScrollPx(
        playheadBar: Float,
        pxPerBar: Float,
        currentScrollPx: Float,
        viewportWidthPx: Float,
        totalBars: Int,
    ): Float? {
        val safeWidth = viewportWidthPx.coerceAtLeast(1f)
        val safePx = clampPxPerBar(pxPerBar)
        val playheadPx = playheadBar.coerceAtLeast(0f) * safePx
        val leftMargin = safeWidth * 0.08f
        val rightThreshold = safeWidth * 0.82f

        val target = when {
            playheadPx < currentScrollPx + leftMargin -> playheadPx - safeWidth * 0.15f
            playheadPx > currentScrollPx + rightThreshold -> playheadPx - safeWidth * 0.25f
            else -> return null
        }
        val clamped = clampScrollPx(target, totalBars, safePx, safeWidth)
        return if (kotlin.math.abs(clamped - currentScrollPx) < 1f) null else clamped
    }

    /**
     * Convertit un toucher horizontal sur la mini-carte en mesure cible (centrage du viewport).
     */
    fun minimapTouchToScrollPx(
        touchX: Float,
        minimapWidthPx: Float,
        totalBars: Int,
        pxPerBar: Float,
        viewportWidthPx: Float,
    ): Float {
        val safeMiniW = minimapWidthPx.coerceAtLeast(1f)
        val ratio = (touchX / safeMiniW).coerceIn(0f, 1f)
        val targetBar = ratio * totalBars.coerceAtLeast(1).toFloat()
        val rawScroll = targetBar * clampPxPerBar(pxPerBar) - viewportWidthPx.coerceAtLeast(1f) * 0.5f
        return clampScrollPx(rawScroll, totalBars, pxPerBar, viewportWidthPx)
    }

    fun barFractionFromSample(
        sampleFrame: Long,
        sampleRate: Int,
        bpm: Int,
        timeSignature: TimeSignature,
        totalBars: Int,
    ): Float {
        if (sampleFrame <= 0L) return 0f
        val spBar = ArrangerClock.samplesPerBarDouble(sampleRate, bpm, timeSignature)
        if (spBar <= 0.0) return 0f
        return (sampleFrame.toDouble() / spBar).toFloat().coerceIn(0f, totalBars.coerceAtLeast(1).toFloat())
    }

    fun formatDurationSeconds(seconds: Float): String {
        val safe = seconds.coerceAtLeast(0f).roundToInt()
        val mins = safe / 60
        val secs = safe % 60
        return String.format(java.util.Locale.FRANCE, "%d:%02d", mins, secs)
    }

    fun formatTotalDuration(totalBars: Int, bpm: Int, timeSignature: TimeSignature): String =
        formatDurationSeconds(ArrangerClock.durationSeconds(totalBars, bpm, timeSignature))
}
