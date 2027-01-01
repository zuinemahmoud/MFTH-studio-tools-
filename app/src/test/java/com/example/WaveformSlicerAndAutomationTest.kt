package com.example

import com.example.core.params.ParameterRegistry
import com.example.library.WaveformSlicerEngine
import com.example.sequencer.DrumKitType
import com.example.sequencer.ProjectState
import com.example.sequencer.SequencerMath
import com.example.sequencer.defaultPadsForKit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.sin

class WaveformSlicerAndAutomationTest {

    @Test
    fun equalMarkers_returnsSortedNormalizedBoundaries() {
        val m4 = WaveformSlicerEngine.computeEqualMarkers(4)
        assertEquals(4, m4.size)
        assertEquals(0f, m4[0], 0.0001f)
        assertEquals(0.25f, m4[1], 0.0001f)
        assertEquals(0.50f, m4[2], 0.0001f)
        assertEquals(0.75f, m4[3], 0.0001f)

        val m16 = WaveformSlicerEngine.computeEqualMarkers(32) // clamped to 16
        assertEquals(16, m16.size)
    }

    @Test
    fun transientDetection_findsFourDistinctDrumHits() {
        val sr = 48000
        val len = sr * 2 // 2 seconds, hits at 0.0s, 0.5s, 1.0s, 1.5s
        val pcm = FloatArray(len)
        listOf(0, sr / 2, sr, (sr * 3) / 2).forEach { onset ->
            for (i in 0 until sr / 8) {
                if (onset + i >= len) break
                val t = i.toDouble() / sr.toDouble()
                pcm[onset + i] += (sin(2.0 * PI * 140.0 * t) * exp(-t * 28.0)).toFloat() * 0.9f
            }
        }
        val markers = WaveformSlicerEngine.detectTransientMarkers(pcm, sr, sensitivity = 0.6f, maxSlices = 8)
        assertTrue("Expected at least 3 detected transients, got ${markers.size}: $markers", markers.size >= 3)
        assertEquals(0f, markers.first(), 0.0001f)
        for (i in 1 until markers.size) {
            assertTrue("Markers must be strictly increasing", markers[i] > markers[i - 1])
        }
    }

    @Test
    fun sliceByMarkers_appliesAntiClickFadeAndHandlesEdgeCases() {
        val sr = 48000
        val pcm = FloatArray(sr) { i -> sin(2.0 * PI * 220.0 * i / sr).toFloat() * 0.8f }
        val markers = WaveformSlicerEngine.addMarkerInLongestSlice(listOf(0f, 0.5f))
        assertEquals(3, markers.size)

        val slices = WaveformSlicerEngine.sliceByMarkers(pcm, markers, sr, snapZeroCrossing = true, fadeMs = 3f)
        assertEquals(3, slices.size)
        slices.forEach { s ->
            assertTrue("Slice must be non-empty", s.isNotEmpty())
            assertTrue("Slice edge should fade to near zero", abs(s.first()) < 0.05f && abs(s.last()) < 0.05f)
            assertTrue("All samples must be finite", s.all { it.isFinite() })
        }
    }

    @Test
    fun automationLaneParams_allApplyCleanlyViaParameterRegistry() {
        val base = ProjectState(
            id = "auto_test",
            name = "AutomationTest",
            pads = defaultPadsForKit(DrumKitType.TR_808),
            patterns = listOf(SequencerMath.createStarterPattern("p1", "P1")),
            activePatternId = "p1",
        )
        val laneParams = listOf(
            ParameterRegistry.BASS_CUTOFF,
            ParameterRegistry.BASS_DRIVE,
            ParameterRegistry.SYNTH_CUTOFF,
            ParameterRegistry.SYNTH_RES,
            ParameterRegistry.SYNTH_DETUNE,
            ParameterRegistry.BASS_VOLUME,
            ParameterRegistry.SYNTH_VOLUME,
        )
        var current = base
        laneParams.forEach { paramId ->
            assertTrue("Param $paramId should exist in ParameterRegistry", ParameterRegistry.get(paramId) != null)
            current = ParameterRegistry.applyNormalizedToProject(current, paramId, 0.72f)
        }
        assertTrue("Expected updated project state after automation lane params", current != base)
    }
}
