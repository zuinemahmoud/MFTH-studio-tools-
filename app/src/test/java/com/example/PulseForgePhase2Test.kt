package com.example

import com.example.core.params.ParameterRegistry
import com.example.fx.BusFxChainProcessor
import com.example.fx.FxSlot
import com.example.fx.FxType
import com.example.fx.MixerBus
import com.example.fx.defaultFxRack
import com.example.fx.defaultMacros
import com.example.fx.defaultMixerChannels
import com.example.instruments.BassPreset
import com.example.instruments.BassSynthDsp
import com.example.instruments.FilterMode
import com.example.instruments.PolySynthDsp
import com.example.instruments.SynthPreset
import com.example.music.MusicTheory
import com.example.music.MusicalScale
import com.example.sequencer.ProjectState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.sin

class PulseForgePhase2Test {

    @Test
    fun musicTheory_midiToFrequency_a4AndQuarterTone() {
        assertEquals(440f, MusicTheory.midiToFrequency(69, 0f), 0.01f)
        assertEquals(880f, MusicTheory.midiToFrequency(81, 0f), 0.01f)
        val a4QuarterSharp = MusicTheory.midiToFrequency(69, 50f)
        assertTrue(a4QuarterSharp > 452f && a4QuarterSharp < 454f)
    }

    @Test
    fun musicalScales_maqamsPreserveQuarterTonesInCents() {
        // Maqâm Bayati (root D = 2) : second degré = +150 cents (mi demi-bémol)
        val (midi, cents) = MusicTheory.scaleDegreeToMidiCents(2, MusicalScale.BAYATI, 4, 1)
        assertEquals(63, midi) // D#4 / Eb4
        assertEquals(50f, cents, 0.01f)
        assertTrue(MusicTheory.noteLabel(midi, cents).endsWith("‡"))

        // Maqâm Rast (root C = 0) : 3e degré = +350 cents, 7e degré = +1050 cents
        val (rast3Midi, rast3Cents) = MusicTheory.scaleDegreeToMidiCents(0, MusicalScale.RAST, 4, 2)
        assertEquals(63, rast3Midi)
        assertEquals(50f, rast3Cents, 0.01f)
        val (_, rast7Cents) = MusicTheory.scaleDegreeToMidiCents(0, MusicalScale.RAST, 4, 6)
        assertEquals(50f, rast7Cents, 0.01f)

        assertTrue(MusicalScale.BAYATI.isMicrotonal)
        assertTrue(MusicalScale.RAST.isMicrotonal)
        assertTrue(MusicalScale.SABA.isMicrotonal)
        assertFalse(MusicalScale.MINOR.isMicrotonal)
    }

    @Test
    fun musicTheory_quantizeAndBuildChord() {
        // C# (61) en Do majeur doit se verrouiller vers Do (60) ou Ré (62) avec 0 cents
        val (qMidi, qCents) = MusicTheory.quantizeMidiToScale(61, 0, MusicalScale.MAJOR)
        assertTrue(qMidi == 60 || qMidi == 62)
        assertEquals(0f, qCents, 0.01f)

        val triad = MusicTheory.buildChord(0, MusicalScale.MINOR, 3, 0, includeSeventh = false)
        assertEquals(3, triad.size)
        assertEquals(48, triad[0].first) // C3
        assertEquals(51, triad[1].first) // D#3
        assertEquals(55, triad[2].first) // G3

        val seventh = MusicTheory.buildChord(0, MusicalScale.MINOR, 3, 0, includeSeventh = true)
        assertEquals(4, seventh.size)
        assertEquals(58, seventh[3].first) // A#3
    }

    @Test
    fun bassSynthDsp_rendersAll6PresetsWithFiniteNonSilentAudio() {
        assertEquals(6, BassPreset.entries.size)
        val sr = 48000
        BassPreset.entries.forEach { preset ->
            val dsp = BassSynthDsp(sr)
            dsp.applyParams(preset.params(currentRoot = 0, currentScale = MusicalScale.MINOR))
            dsp.noteOn(midiNote = 36, centsOffset = 0f, velocity = 0.9f, accent = true, slide = false, gateSamples = 4000)

            var peak = 0f
            for (i in 0 until 2048) {
                val s = dsp.processSample()
                assertTrue("Bass ${preset.id} NaN/Inf at $i", s.isFinite())
                val a = abs(s)
                if (a > peak) peak = a
            }
            assertTrue("Bass ${preset.id} silent (peak=$peak)", peak > 0.05f)

            // Test slide/legato sans NaN ni clic infini
            dsp.noteOn(midiNote = 43, centsOffset = 50f, velocity = 0.8f, accent = false, slide = true, gateSamples = 4000)
            for (i in 0 until 512) {
                val s = dsp.processSample()
                assertTrue("Bass slide ${preset.id} NaN/Inf at $i", s.isFinite())
            }

            dsp.reset()
            assertEquals(0f, dsp.processSample(), 0.0001f)
        }
    }

    @Test
    fun polySynthDsp_rendersAll6PresetsAllFiltersAndVoiceStealing() {
        assertEquals(6, SynthPreset.entries.size)
        val sr = 48000
        SynthPreset.entries.forEach { preset ->
            val dsp = PolySynthDsp(sr)
            dsp.setBpm(128)
            dsp.applyParams(preset.params(currentRoot = 0, currentScale = MusicalScale.MINOR))
            // 12 notes simultanées > 8 voix pour vérifier le vol de voix propre
            for (n in 0 until 12) {
                dsp.noteOn(midiNote = 48 + n, centsOffset = if (n % 2 == 0) 0f else 50f, velocity = 0.7f)
            }
            var peak = 0f
            for (i in 0 until 16384) {
                val s = dsp.processSample()
                assertTrue("Synth ${preset.id} NaN/Inf at $i", s.isFinite())
                val a = abs(s)
                if (a > peak) peak = a
            }
            assertTrue("Synth ${preset.id} silent (peak=$peak)", peak > 0.02f)

            dsp.panic()
            assertEquals(0f, dsp.processSample(), 0.0001f)
        }

        // Tous les modes de filtre LP / HP / BP
        FilterMode.entries.forEach { mode ->
            val dsp = PolySynthDsp(sr)
            dsp.applyParams(SynthPreset.LEAD.params().copy(filterMode = mode, holdEnabled = true))
            dsp.noteOn(60, 0f, 0.85f)
            dsp.noteOff(60) // doit rester actif car holdEnabled = true
            var peak = 0f
            for (i in 0 until 1024) {
                val s = dsp.processSample()
                assertTrue("Filter ${mode.id} NaN/Inf", s.isFinite())
                if (abs(s) > peak) peak = abs(s)
            }
            assertTrue("Filter ${mode.id} should stay active with hold", peak > 0.02f)
            dsp.releaseAllNotes()
        }
    }

    @Test
    fun busFxChainProcessor_all14EffectsFiniteBypassAndSidechain() {
        assertEquals(14, FxType.entries.size)
        val sr = 48000
        FxType.entries.forEach { fxType ->
            val proc = BusFxChainProcessor(sr, maxSlots = 4)
            val slot = FxSlot(id = "t_${fxType.id}", type = fxType, bypass = false, mix = 0.7f)
            var peak = 0f
            for (i in 0 until 2048) {
                val x = (sin(i * 0.05) * 0.6).toFloat()
                proc.processStereo(x, -x * 0.8f, listOf(slot), bpm = 124, sidechainEnv = if (i < 500) 0.9f else 0.1f)
                assertTrue("FX ${fxType.id} outL NaN/Inf", proc.outL.isFinite())
                assertTrue("FX ${fxType.id} outR NaN/Inf", proc.outR.isFinite())
                peak = maxOf(peak, abs(proc.outL), abs(proc.outR))
            }
            assertTrue("FX ${fxType.id} should emit valid signal (peak=$peak)", peak > 0f || fxType == FxType.TAPE_STOP)
        }

        // Bypass laisse passer le signal dry intact
        val proc = BusFxChainProcessor(sr, maxSlots = 4)
        val bypassed = FxSlot("b", FxType.DISTORTION, bypass = true, mix = 1f)
        proc.processStereo(0.42f, -0.31f, listOf(bypassed), bpm = 120, sidechainEnv = 0f)
        assertEquals(0.42f, proc.outL, 0.0001f)
        assertEquals(-0.31f, proc.outR, 0.0001f)

        // Mix = 0 laisse passer le signal dry intact
        val dryOnly = FxSlot("d", FxType.BITCRUSHER, bypass = false, mix = 0f)
        proc.processStereo(0.25f, 0.75f, listOf(dryOnly), bpm = 120, sidechainEnv = 0f)
        assertEquals(0.25f, proc.outL, 0.0001f)
        assertEquals(0.75f, proc.outR, 0.0001f)

        // Sidechain atténue fortement quand sidechainEnv = 1
        val sc = FxSlot("sc", FxType.SIDECHAIN, bypass = false, mix = 1f, p1 = 0.9f)
        proc.processStereo(0.8f, 0.8f, listOf(sc), bpm = 120, sidechainEnv = 1f)
        assertTrue("Sidechain must duck signal (outL=${proc.outL})", abs(proc.outL) < 0.2f)
    }

    @Test
    fun parameterRegistry_appliesNormalizedPhase2TargetsAndClamps() {
        var proj = ProjectState(id = "test", name = "Test")

        // Basse cutoff min/max clamp
        proj = ParameterRegistry.applyNormalizedToProject(proj, ParameterRegistry.BASS_CUTOFF, 1.5f)
        assertEquals(10000f, proj.bassParams.cutoffHz, 0.1f)
        proj = ParameterRegistry.applyNormalizedToProject(proj, ParameterRegistry.BASS_CUTOFF, -0.5f)
        assertEquals(60f, proj.bassParams.cutoffHz, 0.1f)

        // Synth detune
        proj = ParameterRegistry.applyNormalizedToProject(proj, ParameterRegistry.SYNTH_DETUNE, 0.5f)
        assertEquals(30f, proj.synthParams.detuneCents, 0.1f)

        // Mixer pan
        val bassPanId = ParameterRegistry.mixerParamId(MixerBus.BASS, "pan")
        proj = ParameterRegistry.applyNormalizedToProject(proj, bassPanId, 0f)
        assertEquals(-1f, proj.mixerChannels.first { it.bus == MixerBus.BASS }.pan, 0.01f)
        proj = ParameterRegistry.applyNormalizedToProject(proj, bassPanId, 1f)
        assertEquals(1f, proj.mixerChannels.first { it.bus == MixerBus.BASS }.pan, 0.01f)

        // Master gain synchronise aussi le canal MASTER du mixeur
        proj = ParameterRegistry.applyNormalizedToProject(proj, ParameterRegistry.MASTER_GAIN, 0.5f)
        assertEquals(0.6f, proj.masterGain, 0.01f)
        assertEquals(0.6f, proj.mixerChannels.first { it.bus == MixerBus.MASTER }.volume, 0.01f)

        // Toutes les cibles assignables aux macros existent dans allDescriptors
        assertTrue(ParameterRegistry.macroAssignableTargets.isNotEmpty())
        ParameterRegistry.macroAssignableTargets.forEach { d ->
            assertNotNull("Missing descriptor ${d.id}", ParameterRegistry.get(d.id))
        }
    }

    @Test
    fun phase2Defaults_coverAll4Buses8MacrosAndStarterPatterns() {
        assertEquals(4, defaultMixerChannels().size)
        assertEquals(4, defaultFxRack().size)
        MixerBus.entries.forEach { bus ->
            assertTrue("Missing FX rack for $bus", defaultFxRack().containsKey(bus))
        }
        assertEquals(8, defaultMacros().size)
    }
}
