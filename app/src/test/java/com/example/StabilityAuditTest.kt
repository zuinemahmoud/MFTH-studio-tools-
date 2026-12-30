package com.example

import com.example.ai.AiAction
import com.example.ai.AiActionValidator
import com.example.ai.AiApiProfileCodec
import com.example.ai.FallbackChainCodec
import com.example.ai.SmartActionType
import com.example.ai.SmartFloatingAdvisor
import com.example.fx.BusFxChainProcessor
import com.example.fx.FxSlot
import com.example.fx.FxType
import com.example.fx.MixerBus
import com.example.music.MusicalScale
import com.example.sequencer.ProjectState
import com.example.ui.StudioDestination
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class StabilityAuditTest {

    @Test
    fun aiActionValidator_sanitizesNanInfinityAndOutOfRangeValues() {
        val raw = """
            {
              "summary": "Test NaN",
              "actions": [
                {"type": "set_drum_step", "pad_index": 0, "step_index": 0, "active": true, "velocity": "NaN"},
                {"type": "set_bass_step", "step_index": 0, "active": true, "midi_note": 36, "velocity": null, "gate": "Infinity"},
                {"type": "set_synth_step", "step_index": 0, "active": true, "chord_degree": 9, "velocity": "-Infinity", "gate": "bad"},
                {"type": "set_mixer_volume", "bus_id": "master", "volume": "NaN"}
              ]
            }
        """.trimIndent()
        val parsed = AiActionValidator.parseAndValidateJson(raw).getOrThrow()
        assertEquals(4, parsed.actions.size)
        parsed.actions.forEach { action ->
            when (action) {
                is AiAction.SetDrumStep -> {
                    assertTrue(action.velocity.isFinite())
                    assertTrue(action.velocity in 0.1f..1f)
                }
                is AiAction.SetBassStep -> {
                    assertTrue(action.velocity.isFinite() && action.velocity in 0.1f..1f)
                    assertTrue(action.gateSteps.isFinite() && action.gateSteps in 0.2f..4f)
                }
                is AiAction.SetSynthStep -> {
                    assertEquals(6, action.chordDegree)
                    assertTrue(action.velocity.isFinite() && action.velocity in 0.1f..1f)
                    assertTrue(action.gateSteps.isFinite() && action.gateSteps in 0.25f..8f)
                }
                is AiAction.SetMixerVolume -> {
                    assertTrue(action.volume.isFinite() && action.volume in 0f..1.2f)
                }
                else -> Unit
            }
        }

        // Défense en profondeur sur applyActions avec valeurs directement corrompues
        val starter = com.example.sequencer.SequencerMath.createStarterPattern("pat_audit", "Audit")
        val base = ProjectState(id = "audit", name = "Audit", patterns = listOf(starter), activePatternId = starter.id)
        val applied = AiActionValidator.applyActions(
            base,
            listOf(
                AiAction.SetScale(rootNote = -3, scale = MusicalScale.MINOR),
                AiAction.SetDrumStep(0, 0, true, Float.NaN),
                AiAction.SetMixerVolume(MixerBus.MASTER, Float.POSITIVE_INFINITY),
                AiAction.SetTargetDuration(durationSeconds = -10, arrangementSummary = "Court"),
            ),
        )
        assertEquals(9, applied.bassParams.rootNote)
        assertTrue(applied.masterGain.isFinite() && applied.masterGain in 0f..1.2f)
        assertTrue(applied.activePattern!!.tracks[0].steps[0].velocity.isFinite())
        assertTrue(applied.songChain.isNotEmpty() && applied.songChain[0].repeats >= 1)
    }

    @Test
    fun aiModels_sanitizeNanTemperatureWhenDeserializing() {
        val nodeJson = """[{"id":"n1","provider":"openai_compat","temp":"NaN","maxTok":1000}]"""
        val nodes = FallbackChainCodec.decode(nodeJson)
        assertEquals(1, nodes.size)
        assertTrue(nodes[0].temperature.isFinite())
        assertEquals(0.4f, nodes[0].temperature, 0.001f)

        val profileJson = """[{"id":"p1","provider":"openai_compat","temp":"Infinity","maxTok":1000}]"""
        val profiles = AiApiProfileCodec.decode(profileJson)
        assertEquals(1, profiles.size)
        assertTrue(profiles[0].temperature.isFinite())
        assertEquals(0.4f, profiles[0].temperature, 0.001f)
    }

    @Test
    fun smartFloatingAdvisor_triggersProactiveStabilizeAt80PercentCpu() {
        val alertRec = SmartFloatingAdvisor.advise(
            destination = StudioDestination.PADS,
            isPlaying = true,
            isRecording = false,
            isAiBusy = false,
            isClipping = false,
            underrunCount = 0,
            cpuLoadPercent = 80,
            hasMutedBuses = false,
            hasActivePerfFx = false,
            hasPendingAiPlan = false,
        )
        assertEquals(SmartActionType.STABILIZE_AUDIO, alertRec.actionType)
        assertTrue(alertRec.isAlert)

        val calmRec = SmartFloatingAdvisor.advise(
            destination = StudioDestination.PADS,
            isPlaying = true,
            isRecording = false,
            isAiBusy = false,
            isClipping = false,
            underrunCount = 0,
            cpuLoadPercent = 40,
            hasMutedBuses = false,
            hasActivePerfFx = false,
            hasPendingAiPlan = false,
        )
        assertFalse(calmRec.isAlert)
    }

    @Test
    fun fxProcessor_remainsCrashFreeAfterReleaseAndRapidTypeSwitching() {
        val fx = BusFxChainProcessor(sampleRate = 48000, maxSlots = 2, compactBuffers = true)
        val temporalTypes = listOf(
            FxType.REVERB,
            FxType.DELAY,
            FxType.CHORUS,
            FxType.FLANGER,
            FxType.STUTTER,
            FxType.TAPE_STOP,
        )
        temporalTypes.forEach { fxType ->
            val slots = listOf(FxSlot(id = "s0", type = fxType, mix = 0.8f, p1 = 0.7f, p2 = 0.6f, bypass = false))
            // Appelle volontairement releaseUnusedBuffers avant processStereo sans prepareBlock
            fx.releaseUnusedBuffers(emptyList())
            for (i in 0 until 128) {
                val sample = if (i == 16) Float.NaN else 0.2f
                fx.processStereo(sample, -sample, slots, bpm = 128, sidechainEnv = 0.3f)
                assertTrue("${fxType.name} non-finite L", fx.outL.isFinite())
                assertTrue("${fxType.name} non-finite R", fx.outR.isFinite())
            }
        }
        fx.releaseUnusedBuffers(emptyList())
        assertEquals(0, fx.allocatedBufferBytes())
    }
}
