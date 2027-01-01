package com.example

import com.example.arranger.ArrangerBlock
import com.example.arranger.ArrangerBlockContent
import com.example.arranger.ArrangerClock
import com.example.arranger.ArrangerSectionType
import com.example.arranger.ArrangerViewportMath
import com.example.arranger.ArrangementState
import com.example.sequencer.TimeSignature
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ArrangerLot2Test {

    @Test
    fun viewportCulling_handles200BlocksEfficientlyAndAccurately() {
        val stepsPerBar = 16
        val blocks = (0 until 200).map { i ->
            ArrangerBlock(
                id = "blk_$i",
                trackId = ArrangementState.TRACK_ID_DRUMS,
                startStep = i * stepsPerBar,
                lengthSteps = stepsPerBar,
                content = ArrangerBlockContent.PatternBlock("pat_${i % 4}"),
            )
        }

        val pxPerBar = 40f
        val viewportWidthPx = 400f // 10 bars visible
        val scrollPx = 40f * 50f // starts at bar 50

        val startNs = System.nanoTime()
        val slice = ArrangerViewportMath.cullVisibleBlocks(
            blocks = blocks,
            stepsPerBar = stepsPerBar,
            scrollPx = scrollPx,
            viewportWidthPx = viewportWidthPx,
            pxPerBar = pxPerBar,
            marginBars = 0.5f,
        )
        val elapsedMs = (System.nanoTime() - startNs) / 1_000_000.0

        assertTrue("Expected culled subset far smaller than 200, got ${slice.visible.size}", slice.visible.size in 10..12)
        assertTrue("Culling should be sub-millisecond, took ${elapsedMs}ms", elapsedMs < 50.0)
        assertTrue(slice.visible.all { it.endStep > slice.startStep && it.startStep < slice.endStep })
    }

    @Test
    fun zoomAroundAnchor_keepsBarUnderFingerLocked() {
        val currentPx = 48f
        val currentScroll = 480f // bar 10 at left edge
        val anchorX = 192f // bar 14 under fingers
        val barBefore = (currentScroll + anchorX) / currentPx

        val (nextPx, nextScroll) = ArrangerViewportMath.zoomAroundAnchor(
            currentPxPerBar = currentPx,
            zoomFactor = 2.0f,
            anchorScreenX = anchorX,
            currentScrollPx = currentScroll,
            totalBars = 96,
            viewportWidthPx = 400f,
        )
        val barAfter = (nextScroll + anchorX) / nextPx

        assertEquals(96f, nextPx, 0.01f)
        assertEquals(barBefore, barAfter, 0.01f)
    }

    @Test
    fun fitAll_adaptsToPortraitAndLandscapeWidths() {
        val portraitPx = ArrangerViewportMath.computeFitAllPxPerBar(totalBars = 64, viewportWidthPx = 320f)
        val landscapePx = ArrangerViewportMath.computeFitAllPxPerBar(totalBars = 64, viewportWidthPx = 960f)

        assertEquals(5f, portraitPx, 0.01f)
        assertEquals(15f, landscapePx, 0.01f)
        assertTrue(landscapePx > portraitPx)
    }

    @Test
    fun minimapTouch_centersViewportAtTargetBarAndClampsBounds() {
        val left = ArrangerViewportMath.minimapTouchToScrollPx(
            touchX = 0f,
            minimapWidthPx = 400f,
            totalBars = 64,
            pxPerBar = 40f,
            viewportWidthPx = 400f,
        )
        assertEquals(0f, left, 0.01f)

        val mid = ArrangerViewportMath.minimapTouchToScrollPx(
            touchX = 200f,
            minimapWidthPx = 400f,
            totalBars = 64,
            pxPerBar = 40f,
            viewportWidthPx = 400f,
        )
        // Center at bar 32 => scroll = 32*40 - 200 = 1080
        assertEquals(1080f, mid, 0.01f)

        val right = ArrangerViewportMath.minimapTouchToScrollPx(
            touchX = 400f,
            minimapWidthPx = 400f,
            totalBars = 64,
            pxPerBar = 40f,
            viewportWidthPx = 400f,
        )
        val maxScroll = ArrangerViewportMath.maxScrollPx(64, 40f, 400f)
        assertEquals(maxScroll, right, 0.01f)
    }

    @Test
    fun playheadFollow_scrollsOnlyWhenApproachingEdges() {
        val inside = ArrangerViewportMath.computePlayheadFollowScrollPx(
            playheadBar = 4f,
            pxPerBar = 50f,
            currentScrollPx = 0f,
            viewportWidthPx = 500f,
            totalBars = 64,
        )
        assertNull(inside)

        val pastRight = ArrangerViewportMath.computePlayheadFollowScrollPx(
            playheadBar = 9.5f,
            pxPerBar = 50f,
            currentScrollPx = 0f,
            viewportWidthPx = 500f,
            totalBars = 64,
        )
        assertNotNull(pastRight)
        assertTrue(pastRight!! > 0f)
    }

    @Test
    fun rulerStride_durationFormatting_andAllSevenSectionTypes() {
        assertEquals(1, ArrangerViewportMath.rulerLabelStride(60f))
        assertEquals(2, ArrangerViewportMath.rulerLabelStride(30f))
        assertEquals(4, ArrangerViewportMath.rulerLabelStride(14f))
        assertEquals(8, ArrangerViewportMath.rulerLabelStride(7f))
        assertEquals(16, ArrangerViewportMath.rulerLabelStride(4f))

        val sig = TimeSignature(4, 4, false)
        assertEquals("3:12", ArrangerViewportMath.formatTotalDuration(96, 120, sig))

        val sampleAtBar12Half = ArrangerClock.sampleIndexForBar(12, 48000, 120, sig) + 48000L
        val barFrac = ArrangerViewportMath.barFractionFromSample(sampleAtBar12Half, 48000, 120, sig, 96)
        assertEquals(12.5f, barFrac, 0.001f)

        val expectedIds = setOf("intro", "verse", "build", "chorus", "break", "bridge", "outro")
        assertEquals(expectedIds, ArrangerSectionType.entries.map { it.id }.toSet())
    }
}
