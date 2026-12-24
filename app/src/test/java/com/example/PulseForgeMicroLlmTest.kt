package com.example

import com.example.ai.AiAction
import com.example.ai.AiActionValidator
import com.example.ai.AiPlanResult
import com.example.ai.MicroLlmComposer
import com.example.ai.MicroScoreMode
import com.example.ai.StudioAiContext
import com.example.instruments.BassPreset
import com.example.instruments.SynthPreset
import com.example.music.MusicalScale
import com.example.sequencer.DrumKitType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class PulseForgeMicroLlmTest {

    private fun baseContext() = StudioAiContext(
        bpm = 120,
        swingPercent = 52,
        kitId = DrumKitType.TR_808.id,
        rootNote = 2,
        scaleId = MusicalScale.HIJAZ.id,
        bassPresetId = BassPreset.DEEP_HOUSE.id,
        synthPresetId = SynthPreset.PLUCK.id,
        patternLengthSteps = 16,
    )

    @Test
    fun stripThinkingTags_removesCompleteAndTruncatedThinkBlocks() {
        val complete = "<think>Analyse le style trap 140</think>\n{\"s\":\"Trap\",\"bpm\":140}"
        assertEquals("{\"s\":\"Trap\",\"bpm\":140}", MicroLlmComposer.stripThinkingTags(complete))

        val truncated = "<think>Je réfléchis longuement... {\"s\":\"Trap\",\"bpm\":140}"
        assertEquals("{\"s\":\"Trap\",\"bpm\":140}", MicroLlmComposer.stripThinkingTags(truncated))
    }

    @Test
    fun repairJsonString_closesBracketsAndStripsTrailingCommas() {
        val broken = "{\"s\":\"Test\",\"bpm\":128,\"d\":{\"0\":\"X...X...X...X...\",}"
        val fixed = MicroLlmComposer.repairJsonString(broken)
        assertEquals("{\"s\":\"Test\",\"bpm\":128,\"d\":{\"0\":\"X...X...X...X...\"}}", fixed)
    }

    @Test
    fun parseDrumGrid_bass_andSynthCompactNotations() {
        val drums = MicroLlmComposer.parseDrumGrid(0, "X...x...g.......")
        assertEquals(4, drums.size) // ClearTrack + 3 hits
        assertTrue(drums[0] is AiAction.ClearTrack)
        assertEquals(0.96f, (drums[1] as AiAction.SetDrumStep).velocity, 0.01f)
        assertEquals(0.72f, (drums[2] as AiAction.SetDrumStep).velocity, 0.01f)
        assertEquals(0.45f, (drums[3] as AiAction.SetDrumStep).velocity, 0.01f)

        val bass = MicroLlmComposer.parseCompactBass("0:36a,6:39s,10:43")
        assertEquals(3, bass.size)
        val b0 = bass[0] as AiAction.SetBassStep
        assertTrue(b0.accent)
        assertFalse(b0.slide)
        assertEquals(36, b0.midiNote)
        val b1 = bass[1] as AiAction.SetBassStep
        assertTrue(b1.slide)
        assertEquals(39, b1.midiNote)

        val synth = MicroLlmComposer.parseCompactSynth("0:0C,4:3,8:4C,12:9")
        assertEquals(4, synth.size)
        assertTrue((synth[0] as AiAction.SetSynthStep).isChord)
        assertFalse((synth[1] as AiAction.SetSynthStep).isChord)
        assertEquals(6, (synth[3] as AiAction.SetSynthStep).chordDegree) // borné à 6
    }

    @Test
    fun parseAndValidateJson_parsesRealQwen3ThinkingAndTruncatedCompactScore() {
        val raw = """
            <think>L'utilisateur veut un beat Hijaz 118 bpm rapide.</think>
            ```json
            {"s":"Hijaz Maroc","bpm":118,"sw":58,"kit":"moroccan","sc":"hijaz","r":2,"bp":"deep_house","sp":"pluck","d":{"0":"X.....X.X.....X.","1":"..x.X.....x.X...",},"b":"0:38a,6:39,8:42,14:39s","y":"0:0C,4:1,8:4C,12:2"
        """.trimIndent()
        val parsed = AiActionValidator.parseAndValidateJson(raw).getOrThrow()
        assertEquals("Hijaz Maroc", parsed.summary)
        assertTrue(parsed.actions.any { it == AiAction.SetTempo(118) })
        assertTrue(parsed.actions.any { it == AiAction.SetKit(DrumKitType.MOROCCAN) })
        assertTrue(parsed.actions.any { it == AiAction.SetScale(2, MusicalScale.HIJAZ) })
        assertTrue(parsed.actions.count { it is AiAction.SetDrumStep } >= 8)
        assertEquals(4, parsed.actions.count { it is AiAction.SetBassStep })
        assertEquals(4, parsed.actions.count { it is AiAction.SetSynthStep })
    }

    @Test
    fun optimizeUserPromptForModel_addsNoThinkForQwen3Only() {
        val qwen = MicroLlmComposer.optimizeUserPromptForModel("Beat trap", "Qwen 3 0.6B (INT4)", MicroScoreMode.GROOVE_FAST)
        assertTrue(qwen.endsWith("/no_think"))

        val gemma = MicroLlmComposer.optimizeUserPromptForModel("Beat trap", "Gemma 4 E2B IT", MicroScoreMode.MELODY_CHORDS)
        assertFalse(gemma.contains("/no_think"))
    }

    @Test
    fun recommendModelIdForRam_picksAppropriateSizeTier() {
        assertTrue(MicroLlmComposer.recommendModelIdForRam(3072L).contains("wi4b32"))
        assertTrue(MicroLlmComposer.recommendModelIdForRam(6144L).endsWith("Qwen3-0.6B.litertlm"))
        assertTrue(MicroLlmComposer.recommendModelIdForRam(8192L).contains("gemma-4-E2B"))
    }

    @Test
    fun enrichIfPartial_completesMissingBassAndSynthForScorePrompts() {
        val partial = AiPlanResult(
            summary = "Rythme Hijaz",
            actions = listOf(AiAction.SetTempo(118), AiAction.SetKit(DrumKitType.MOROCCAN)),
            sourceLabel = "LiteRT-LM CPU",
            usedFallback = false,
        )
        val enriched = MicroLlmComposer.enrichIfPartial("Compose une partition Hijaz complète", baseContext(), partial)
        assertTrue(enriched.actions.any { it is AiAction.SetBassStep })
        assertTrue(enriched.actions.any { it is AiAction.SetSynthStep })
        assertTrue(enriched.summary.contains("complét"))
    }
}
