package com.example

import com.example.ai.AiAction
import com.example.ai.AiActionValidator
import com.example.ai.OfflineMusicalFallback
import com.example.ai.SmartActionType
import com.example.ai.SmartFloatingAdvisor
import com.example.ai.StudioAiContext
import com.example.export.MidiFileCodec
import com.example.instruments.BassPattern
import com.example.instruments.BassStep
import com.example.instruments.SynthPattern
import com.example.library.FactorySamplePack
import com.example.library.LibrarySampleMatcher
import com.example.library.SampleCategory
import com.example.library.SampleItem
import com.example.library.SampleSource
import com.example.live.StudioQuickTransforms
import com.example.music.MusicalScale
import com.example.sequencer.DrumKitType
import com.example.sequencer.PatternData
import com.example.sequencer.ProjectState
import com.example.sequencer.TimeSignature
import com.example.sequencer.defaultPadsForKit
import com.example.audio.DrumSynthesizer
import com.example.composer.StyleTemplates
import com.example.fx.sidechainQuickPresets
import com.example.instruments.BassPreset
import com.example.instruments.SynthPreset
import com.example.sequencer.ArrangementPreset
import com.example.ui.StudioDestination
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.math.abs

@RunWith(RobolectricTestRunner::class)
class EcosystemUpgradeTest {

    @Test
    fun factorySamplePack_v3_adds40ValidSamplesAndIncrementalMissingSpecs() {
        val sr = 48000
        assertEquals(125, FactorySamplePack.allSpecs.size)
        assertEquals(20, FactorySamplePack.v2Specs.size)
        assertEquals(45, FactorySamplePack.v3Specs.size)

        val uniqueIds = FactorySamplePack.allSpecs.map { it.id }.toSet()
        assertEquals(125, uniqueIds.size)

        val vocalCount = FactorySamplePack.allSpecs.count { it.category == SampleCategory.VOCAL }
        val moroccanCount = FactorySamplePack.allSpecs.count { it.category == SampleCategory.MOROCCAN }
        assertTrue("Expected >= 8 vocal samples, got $vocalCount", vocalCount >= 8)
        assertTrue("Expected >= 10 moroccan samples, got $moroccanCount", moroccanCount >= 10)

        // Fresh install: missing returns all 125
        val fresh = FactorySamplePack.generateMissingSpecs(emptyList(), emptySet(), sr)
        assertEquals(125, fresh.size)

        // Existing v1+v2 install: incremental seed returns only the 40 v3 items
        val onlyV3 = FactorySamplePack.generateMissingSpecs(
            existingTags = listOf("kick 808 ${FactorySamplePack.PACK_TAG}", FactorySamplePack.PACK_TAG_V2),
            existingNames = (FactorySamplePack.specs + FactorySamplePack.v2Specs).map { it.name.lowercase() }.toSet(),
            sampleRate = sr,
        )
        assertEquals(45, onlyV3.size)

        // Fully seeded install: returns 0
        val none = FactorySamplePack.generateMissingSpecs(
            existingTags = listOf(FactorySamplePack.PACK_TAG, FactorySamplePack.PACK_TAG_V2, FactorySamplePack.PACK_TAG_V3),
            existingNames = emptySet(),
            sampleRate = sr,
        )
        assertEquals(0, none.size)
    }

    @Test
    fun librarySampleMatcher_buildsDistinct16PadAutoKitPrioritizingFavorites() {
        val samples = listOf(
            SampleItem("k1", "Kick Plain", SampleCategory.KICK, "/tmp/k1.wav", 300, 48000, -1f, tags = "kick"),
            SampleItem("k2", "Kick Favorite Trap", SampleCategory.KICK, "/tmp/k2.wav", 300, 48000, -1f, tags = "kick trap 808", isFavorite = true),
            SampleItem("s1", "Snare Trap", SampleCategory.SNARE, "/tmp/s1.wav", 200, 48000, -1f, tags = "snare trap"),
            SampleItem("h1", "Hat Closed", SampleCategory.HIHAT, "/tmp/h1.wav", 90, 48000, -1f, tags = "hat closed trap"),
            SampleItem("v1", "Vocal Hey", SampleCategory.VOCAL, "/tmp/v1.wav", 220, 48000, -1f, tags = "vocal hey", isFavorite = true),
            SampleItem("m1", "Oud Maqam", SampleCategory.MOROCCAN, "/tmp/m1.wav", 600, 48000, -1f, tags = "maroc oud"),
            SampleItem("b1", "Log Drum", SampleCategory.BASS, "/tmp/b1.wav", 500, 48000, -1f, tags = "bass amapiano", source = SampleSource.LOCAL_IMPORT),
        )

        val mapping = LibrarySampleMatcher.buildAutoKitMapping(samples, styleHint = "trap", bankIndex = 0)
        assertEquals(samples.size, mapping.size)
        val assignedSampleIds = mapping.map { it.second.id }.toSet()
        assertEquals(samples.size, assignedSampleIds.size)
        val pad0Sample = mapping.firstOrNull { it.first == 0 }?.second
        assertEquals("k2", pad0Sample?.id)

        val bankBMapping = LibrarySampleMatcher.buildAutoKitMapping(samples, styleHint = "trap", bankIndex = 1)
        assertTrue(bankBMapping.all { it.first in 16..31 })
    }

    @Test
    fun offlineFallback_supports32StepsAndAmapianoPhonkDrillStyles() {
        val libSummary = listOf(
            "fav_k|Kick Amapiano Fav|kick|kick amapiano soft|1",
            "plain_k|Kick Standard|kick|kick|0",
            "fav_v|Vocal Hey Shout|vocal|vocal hey|1",
        )
        val ctx = StudioAiContext(
            bpm = 120,
            swingPercent = 50,
            kitId = "808",
            rootNote = 0,
            scaleId = "minor",
            bassPresetId = "808_sub",
            synthPresetId = "keys",
            patternLengthSteps = 16,
            librarySamplesSummary = libSummary,
        )

        val amapianoPlan = OfflineMusicalFallback.generatePlan(
            prompt = "Passe en 32 pas et compose un groove amapiano afrobeat",
            context = ctx,
        )
        assertTrue(amapianoPlan.actions.any { it is AiAction.SetPatternLength && it.lengthSteps == 32 })
        assertTrue(amapianoPlan.actions.any { it is AiAction.SetDrumStep && it.stepIndex >= 16 })
        val assignedPad0 = amapianoPlan.actions.filterIsInstance<AiAction.AssignLibrarySample>().firstOrNull { it.padIndex == 0 }
        assertEquals("fav_k", assignedPad0?.sampleId)

        val phonkPlan = OfflineMusicalFallback.generatePlan("Beat phonk drift 145 bpm", ctx)
        assertTrue(phonkPlan.actions.any { it is AiAction.SetTempo && it.bpm == 145 })

        val drillPlan = OfflineMusicalFallback.generatePlan("UK drill sombre 32 pas", ctx)
        assertTrue(drillPlan.actions.any { it is AiAction.SetPatternLength && it.lengthSteps == 32 })
    }

    @Test
    fun aiActionValidator_parsesAndAppliesSetPatternLengthAcrossAllModules() {
        val json = """
            {
              "summary": "Passage en 32 pas",
              "actions": [
                {"type": "set_pattern_length", "length_steps": 32},
                {"type": "set_tempo", "bpm": 128}
              ]
            }
        """.trimIndent()
        val parsed = AiActionValidator.parseAndValidateJson(json).getOrThrow()
        assertEquals(2, parsed.actions.size)
        assertTrue(parsed.actions[0] is AiAction.SetPatternLength)

        val baseProject = ProjectState(
            id = "p1",
            name = "Test",
            pads = defaultPadsForKit(DrumKitType.TR_808),
            patterns = listOf(PatternData(id = "pat1", name = "Pattern 1", orderIndex = 0, lengthSteps = 16)),
            activePatternId = "pat1",
            bassPattern = BassPattern(lengthSteps = 16),
            synthPattern = SynthPattern(lengthSteps = 16),
        )
        val updated = AiActionValidator.applyActions(baseProject, parsed.actions)
        assertEquals(128, updated.bpm)
        assertEquals(32, updated.activePattern?.safeLength)
        assertEquals(32, updated.bassPattern.safeLength)
        assertEquals(32, updated.synthPattern.safeLength)
    }

    @Test
    fun studioQuickTransforms_syncHarmonyAndAllModuleLengths() {
        val pat = PatternData(id = "pat1", name = "Pattern 1", orderIndex = 0, lengthSteps = 16)
        val proj = ProjectState(
            id = "p1",
            name = "SyncTest",
            pads = defaultPadsForKit(DrumKitType.TR_808),
            patterns = listOf(pat),
            activePatternId = "pat1",
            bassPattern = BassPattern(
                lengthSteps = 16,
                steps = List(16) { idx -> BassStep(index = idx, active = idx == 0, midiNote = 38) },
            ),
            synthPattern = SynthPattern(lengthSteps = 16),
        )

        val withSynthHijaz = proj.copy(
            synthParams = proj.synthParams.copy(rootNote = 2, scale = MusicalScale.HIJAZ),
        )
        val syncedFromSynth = StudioQuickTransforms.syncHarmony(withSynthHijaz, fromBass = false)
        assertEquals(2, syncedFromSynth.bassParams.rootNote)
        assertEquals(MusicalScale.HIJAZ, syncedFromSynth.bassParams.scale)

        val resized64 = StudioQuickTransforms.syncAllModuleLengths(syncedFromSynth, 64)
        assertEquals(64, resized64.activePattern?.safeLength)
        assertEquals(64, resized64.bassPattern.safeLength)
        assertEquals(64, resized64.synthPattern.safeLength)

        val libAdvisor = SmartFloatingAdvisor.advise(
            destination = StudioDestination.LIBRARY,
            isPlaying = false,
            isRecording = false,
            isAiBusy = false,
            isClipping = false,
            underrunCount = 0,
            cpuLoadPercent = 18,
            hasMutedBuses = false,
            hasActivePerfFx = false,
            hasPendingAiPlan = false,
        )
        assertEquals(SmartActionType.AUTO_KIT_LIBRARY, libAdvisor.actionType)
    }

    @Test
    fun midiCodec_exportsCompoundAnd32StepProjectsCleanly() {
        val pat32 = PatternData(
            id = "pat32",
            name = "Groove 32",
            orderIndex = 0,
            lengthSteps = 32,
            timeSignature = TimeSignature(6, 8, false),
        )
        val proj = ProjectState(
            id = "p_midi",
            name = "Midi32",
            bpm = 122,
            pads = defaultPadsForKit(DrumKitType.TR_808),
            patterns = listOf(pat32),
            activePatternId = "pat32",
            bassPattern = BassPattern(
                lengthSteps = 16,
                steps = List(16) { idx -> BassStep(index = idx, active = idx % 4 == 0, midiNote = 36) },
            ),
            synthPattern = SynthPattern(lengthSteps = 32),
        )
        val bytes = MidiFileCodec.encodeProject(proj)
        assertTrue(bytes.size > 40)
        assertEquals("MThd", String(bytes, 0, 4, Charsets.US_ASCII))
    }

    @Test
    fun massiveLibraryAndPresetExpansion_validatesAllNewElements() {
        assertTrue("Expected >= 18 bass presets, got ${BassPreset.entries.size}", BassPreset.entries.size >= 18)
        assertTrue("Expected >= 18 synth presets, got ${SynthPreset.entries.size}", SynthPreset.entries.size >= 18)
        assertTrue("Expected >= 12 drum kits, got ${DrumKitType.entries.size}", DrumKitType.entries.size >= 12)
        assertTrue("Expected >= 24 musical scales, got ${MusicalScale.entries.size}", MusicalScale.entries.size >= 24)
        assertTrue("Expected >= 26 style templates, got ${StyleTemplates.allStyles.size}", StyleTemplates.allStyles.size >= 26)
        assertTrue("Expected >= 8 arrangement presets, got ${ArrangementPreset.entries.size}", ArrangementPreset.entries.size >= 8)
        assertTrue("Expected >= 7 sidechain presets, got ${sidechainQuickPresets.size}", sidechainQuickPresets.size >= 7)

        // Verify each drum kit can synthesize non-empty audio without crash
        DrumKitType.entries.forEach { kit ->
            val buffers = DrumSynthesizer.synthesizeKit(kit, 48000, compact = true)
            assertEquals(32, buffers.size)
            assertTrue("Kit ${kit.id} pad 0 is empty", buffers[0].isNotEmpty())
        }

        // Verify each preset produces valid parameters
        BassPreset.entries.forEach { p ->
            val params = p.params()
            assertEquals(p.id, params.presetId)
            assertTrue(params.cutoffHz > 50f)
        }
        SynthPreset.entries.forEach { p ->
            val params = p.params()
            assertEquals(p.id, params.presetId)
            assertTrue(params.cutoffHz > 50f)
        }
    }
}
