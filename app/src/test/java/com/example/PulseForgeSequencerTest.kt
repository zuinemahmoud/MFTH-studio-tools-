package com.example

import com.example.audio.DrumSynthesizer
import com.example.audio.LockFreeCommandQueue
import com.example.core.params.ParameterRegistry
import com.example.sequencer.DrumKitType
import com.example.sequencer.ProjectState
import com.example.sequencer.QuantizeAmount
import com.example.sequencer.SequencerMath
import com.example.sequencer.StepData
import com.example.sequencer.TimeSignature
import com.example.sequencer.TrackData
import com.example.sequencer.UndoRedoManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class PulseForgeSequencerTest {

    @Test
    fun samplesPerStep_hasZeroDriftAt120BpmAnd48kHz() {
        val spStep = SequencerMath.samplesPerStepDouble(48000, 120, 4)
        assertEquals(6000.0, spStep, 0.0001)
        // 10 minutes à 120 BPM = 1200 temps = 4800 doubles-croches = 28 800 000 échantillons
        val tenMinSamples = spStep * 4800.0
        assertEquals(48000.0 * 600.0, tenMinSamples, 0.001)
    }

    @Test
    fun timeSignature_6_8_computesCorrectBarSteps() {
        val sig = TimeSignature(6, 8, false)
        assertEquals(2, sig.stepsPerBeat)
        assertEquals(12, sig.defaultBarSteps)
        val triplet = TimeSignature(4, 4, true)
        assertEquals(3, triplet.stepsPerBeat)
        assertEquals(12, triplet.defaultBarSteps)
    }

    @Test
    fun pitchRatioFromCents_handlesQuarterToneAndOctave() {
        val octaveUp = SequencerMath.pitchRatioFromCents(1200f)
        assertEquals(2.0f, octaveUp, 0.001f)
        val quarterTone = SequencerMath.pitchRatioFromCents(50f)
        assertTrue(quarterTone > 1.028f && quarterTone < 1.031f)
    }

    @Test
    fun quantizeHit_respectsStrengthAndWrapping() {
        val (idxFull, offFull) = SequencerMath.quantizeHit(15.82, 16, QuantizeAmount.Q100)
        assertEquals(0, idxFull)
        assertEquals(0f, offFull, 0.0001f)

        val (idxFree, offFree) = SequencerMath.quantizeHit(3.30, 16, QuantizeAmount.OFF)
        assertEquals(3, idxFree)
        assertTrue(abs(offFree - 0.30f) < 0.01f)
    }

    @Test
    fun shiftAndReverseTrack_respectPolyrhythmicLength() {
        val steps = MutableList(64) { StepData(index = it) }
        steps[0] = steps[0].copy(active = true)
        steps[2] = steps[2].copy(active = true)
        val track = TrackData(padIndex = 0, lengthSteps = 6, steps = steps)

        val shifted = SequencerMath.shiftTrack(track, 1)
        assertTrue(shifted.stepAt(1).active)
        assertTrue(shifted.stepAt(3).active)
        assertFalse(shifted.stepAt(0).active)

        val reversed = SequencerMath.reverseTrack(track)
        assertTrue(reversed.stepAt(5).active)
        assertTrue(reversed.stepAt(3).active)
        assertFalse(reversed.stepAt(0).active)
    }

    @Test
    fun tapTempo_computesAccurateBpm() {
        val taps = listOf(0L, 500L, 1000L, 1500L) // 120 BPM
        assertEquals(120, SequencerMath.computeTapBpm(taps))
    }

    @Test
    fun undoRedo_restoresStatesAndTracksFrenchLabels() {
        val mgr = UndoRedoManager()
        val s0 = ProjectState(id = "p", name = "A", bpm = 120)
        val s1 = s0.copy(bpm = 132)
        mgr.push(s0, "Tempo : 132 BPM")
        assertTrue(mgr.canUndo)
        assertEquals("Tempo : 132 BPM", mgr.undoLabel)

        val undone = mgr.undo(s1)
        assertNotNull(undone)
        assertEquals(120, undone!!.first.bpm)
        assertTrue(mgr.canRedo)

        val redone = mgr.redo(undone.first)
        assertNotNull(redone)
        assertEquals(132, redone!!.first.bpm)
    }

    @Test
    fun parameterRegistry_clampsValuesSafely() {
        assertEquals(240f, ParameterRegistry.clamp(ParameterRegistry.MASTER_BPM, 999f), 0.001f)
        assertEquals(40f, ParameterRegistry.clamp(ParameterRegistry.MASTER_BPM, 10f), 0.001f)
        assertEquals(50f, ParameterRegistry.clamp(ParameterRegistry.MASTER_SWING, 10f), 0.001f)
        assertEquals(75f, ParameterRegistry.clamp(ParameterRegistry.MASTER_SWING, 99f), 0.001f)
    }

    @Test
    fun lockFreeQueue_preservesFifoOrder() {
        val q = LockFreeCommandQueue(16)
        assertTrue(q.enqueue(LockFreeCommandQueue.Type.SET_TEMPO, intArg = 128))
        assertTrue(q.enqueue(LockFreeCommandQueue.Type.TRIGGER_PAD, intArg = 3, floatArg1 = 0.75f))

        val out = LockFreeCommandQueue.Command()
        assertTrue(q.poll(out))
        assertEquals(LockFreeCommandQueue.Type.SET_TEMPO, out.type)
        assertEquals(128, out.intArg)

        assertTrue(q.poll(out))
        assertEquals(LockFreeCommandQueue.Type.TRIGGER_PAD, out.type)
        assertEquals(3, out.intArg)
        assertEquals(0.75f, out.floatArg1, 0.001f)

        assertFalse(q.poll(out))
    }

    @Test
    fun drumSynthesizer_generatesAll6KitsWith32NonEmptyPads() {
        DrumKitType.entries.forEach { kit ->
            val buffers = DrumSynthesizer.synthesizeKit(kit, 48000)
            assertEquals(32, buffers.size)
            buffers.forEach { buf ->
                assertTrue("Kit ${kit.id} buffer empty", buf.size > 100)
                val peak = buf.maxOfOrNull { abs(it) } ?: 0f
                assertTrue("Kit ${kit.id} buffer silent", peak > 0.1f)
            }
        }
    }
}
