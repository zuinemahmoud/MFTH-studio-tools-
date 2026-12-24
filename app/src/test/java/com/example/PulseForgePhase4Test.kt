package com.example

import com.example.ai.AiAction
import com.example.ai.AiActionValidator
import com.example.ai.OfflineMusicalFallback
import com.example.ai.StudioAiContext
import com.example.core.params.ParameterRegistry
import com.example.fx.FxType
import com.example.fx.MixerBus
import com.example.instruments.BassPreset
import com.example.instruments.SynthPreset
import com.example.music.MusicalScale
import com.example.sequencer.DrumKitType
import com.example.sequencer.ProjectState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PulseForgePhase4Test {

    private fun baseContext() = StudioAiContext(
        bpm = 120,
        swingPercent = 50,
        kitId = DrumKitType.TR_808.id,
        rootNote = 0,
        scaleId = MusicalScale.MINOR.id,
        bassPresetId = BassPreset.ACID.id,
        synthPresetId = SynthPreset.LEAD.id,
        patternLengthSteps = 16,
    )

    @Test
    fun offlineFallback_trapAndTempoAndSidechain() {
        val plan = OfflineMusicalFallback.generatePlan(
            prompt = "Fais un beat trap 144 bpm avec basse et sidechain",
            context = baseContext(),
            reason = "Hors ligne",
        )
        assertTrue(plan.usedFallback)
        assertEquals("Hors ligne", plan.fallbackReason)
        assertTrue(plan.actions.any { it == AiAction.SetTempo(144) })
        assertTrue(plan.actions.any { it == AiAction.SetKit(DrumKitType.TRAP) })
        assertTrue(plan.actions.any { it == AiAction.SetBassPreset(BassPreset.SUB_808) })
        assertTrue(plan.actions.any { it == AiAction.SetFxBypass(MixerBus.BASS, FxType.SIDECHAIN, false) })
    }

    @Test
    fun offlineFallback_moroccanMaqamBayatiAndReverbOff() {
        val plan = OfflineMusicalFallback.generatePlan(
            prompt = "Groove marocain maqam bayati et coupe la réverb synthé",
            context = baseContext(),
        )
        assertFalse(plan.usedFallback)
        assertTrue(plan.actions.any { it == AiAction.SetKit(DrumKitType.MOROCCAN) })
        assertTrue(plan.actions.any { it == AiAction.SetScale(2, MusicalScale.BAYATI) })
        assertTrue(plan.actions.any { it == AiAction.SetFxBypass(MixerBus.SYNTH, FxType.REVERB, true) })
    }

    @Test
    fun offlineFallback_clampsExtremeTempo() {
        val fast = OfflineMusicalFallback.generatePlan("techno 999 bpm", baseContext())
        assertTrue(fast.actions.any { it == AiAction.SetTempo(240) })

        val slow = OfflineMusicalFallback.generatePlan("lo-fi 10 bpm", baseContext())
        assertTrue(slow.actions.any { it == AiAction.SetTempo(40) })
    }

    @Test
    fun extractJsonObject_stripsMarkdownCodeFence() {
        val raw = "Voici le plan :\n```json\n{\"summary\":\"OK\",\"actions\":[]}\n```\nBonne session !"
        val extracted = AiActionValidator.extractJsonObject(raw)
        assertEquals("{\"summary\":\"OK\",\"actions\":[]}", extracted)
    }

    @Test
    fun applyActions_mutatesProjectAtomicallyAndClampsValues() {
        val initial = ProjectState(id = "p", name = "Session")
        val actions = listOf(
            AiAction.SetTempo(138),
            AiAction.SetSwing(99), // doit être borné à 75
            AiAction.SetKit(DrumKitType.TECHNO),
            AiAction.SetBassPreset(BassPreset.REESE),
            AiAction.SetSynthPreset(SynthPreset.BRASS),
            AiAction.SetScale(2, MusicalScale.RAST),
            AiAction.SetParameter(ParameterRegistry.BASS_DRIVE, 0.8f, "Basse : Drive"),
            AiAction.SetDrumStep(padIndex = 0, stepIndex = 4, active = true, velocity = 0.9f),
            AiAction.SetBassStep(stepIndex = 2, active = true, midiNote = 38, accent = true, slide = true),
            AiAction.SetSynthStep(stepIndex = 0, active = true, chordDegree = 3, isChord = true),
            AiAction.SetFxBypass(MixerBus.SYNTH, FxType.REVERB, true),
            AiAction.SetMixerVolume(MixerBus.MASTER, 1.5f), // doit être borné à 1.2
        )

        val result = AiActionValidator.applyActions(initial, actions)
        assertEquals(138, result.bpm)
        assertEquals(75, result.swingPercent)
        assertEquals(DrumKitType.TECHNO, result.kitType)
        assertEquals("reese", result.bassParams.presetId)
        assertEquals("brass", result.synthParams.presetId)
        assertEquals(MusicalScale.RAST, result.bassParams.scale)
        assertEquals(0.8f, result.bassParams.drive, 0.01f)
        assertTrue(result.bassPattern.stepAt(2).active)
        assertTrue(result.bassPattern.stepAt(2).accent)
        assertTrue(result.bassPattern.stepAt(2).slide)
        assertEquals(3, result.synthPattern.stepAt(0).chordDegree)
        assertEquals(1.2f, result.masterGain, 0.01f)
        val reverbSlot = result.fxRack[MixerBus.SYNTH]?.firstOrNull { it.type == FxType.REVERB }
        assertTrue(reverbSlot?.bypass == true)
    }
}
