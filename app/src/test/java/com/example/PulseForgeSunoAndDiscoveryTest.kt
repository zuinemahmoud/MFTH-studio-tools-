package com.example

import com.example.ai.AiAction
import com.example.ai.AiActionValidator
import com.example.ai.AiControlMode
import com.example.ai.AiPlanResult
import com.example.ai.AiProviderType
import com.example.ai.CloudModelDiscovery
import com.example.ai.InstantLiveMacro
import com.example.ai.MasteringProfile
import com.example.ai.MicroLlmComposer
import com.example.ai.OfflineMusicalFallback
import com.example.ai.SmartActionType
import com.example.ai.SmartFloatingAdvisor
import com.example.ai.StudioAiContext
import com.example.export.ProjectJsonCodec
import com.example.fx.FxType
import com.example.fx.MixerBus
import com.example.sequencer.PatternData
import com.example.sequencer.ProjectState
import com.example.sequencer.SequencerMath
import com.example.sequencer.SongEntry
import com.example.sequencer.StepData
import com.example.sequencer.TrackData
import com.example.ui.StudioDestination
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PulseForgeSunoAndDiscoveryTest {

    private fun baseProject(): ProjectState {
        val pat = SequencerMath.createStarterPattern("pat_suno", "Suno Test")
        return ProjectState(
            id = "proj_suno",
            name = "Suno Demo",
            bpm = 120,
            swingPercent = 54,
            patterns = listOf(pat),
            activePatternId = pat.id,
        )
    }

    @Test
    fun cloudModelDiscovery_derivesAndNormalizesUrlsSafely() {
        assertEquals(
            "https://openrouter.ai/api/v1/models",
            CloudModelDiscovery.deriveModelsUrl(
                "https://openrouter.ai/api/v1/chat/completions",
                AiProviderType.OPENAI_COMPAT,
            ).getOrThrow(),
        )
        assertEquals(
            "https://openrouter.ai/api/v1/models",
            CloudModelDiscovery.deriveModelsUrl(
                "https://openrouter.ai/api/v1",
                AiProviderType.OPENAI_COMPAT,
            ).getOrThrow(),
        )
        assertEquals(
            "https://generativelanguage.googleapis.com/v1beta/models",
            CloudModelDiscovery.deriveModelsUrl(
                "https://generativelanguage.googleapis.com/v1beta/models/gemini-2.5-flash:generateContent",
                AiProviderType.GEMINI_COMPAT,
            ).getOrThrow(),
        )
        assertTrue(
            CloudModelDiscovery.deriveModelsUrl(
                "http://insecure.example.com/v1",
                AiProviderType.OPENAI_COMPAT,
            ).isFailure,
        )

        assertEquals(
            "https://api.groq.com/openai/v1/chat/completions",
            CloudModelDiscovery.normalizeChatEndpoint(
                "https://api.groq.com/openai/v1/models",
                AiProviderType.OPENAI_COMPAT,
            ),
        )
        assertEquals(
            "https://generativelanguage.googleapis.com/v1beta/models/gemini-2.5-flash-lite:generateContent",
            CloudModelDiscovery.normalizeChatEndpoint(
                "https://generativelanguage.googleapis.com/v1beta/models",
                AiProviderType.GEMINI_COMPAT,
                "gemini-2.5-flash-lite",
            ),
        )
    }

    @Test
    fun cloudModelDiscovery_parsesFreeModelsAndSortsFreeFirst() {
        val openRouterJson = """
            {
              "data": [
                {
                  "id": "openai/gpt-4o",
                  "name": "GPT-4o",
                  "context_length": 128000,
                  "pricing": { "prompt": "0.0000025", "completion": "0.00001" }
                },
                {
                  "id": "google/gemma-3-27b-it:free",
                  "name": "Gemma 3 27B (Free)",
                  "context_length": 96000,
                  "pricing": { "prompt": "0", "completion": "0" }
                },
                {
                  "id": "meta-llama/llama-3.3-70b-instruct:free",
                  "name": "Llama 3.3 70B",
                  "pricing": { "prompt": "0", "completion": "0" }
                }
              ]
            }
        """.trimIndent()

        val models = CloudModelDiscovery.parseModelsJson(
            body = openRouterJson,
            host = "openrouter.ai",
            provider = AiProviderType.OPENAI_COMPAT,
        )
        assertEquals(3, models.size)
        // Les modèles gratuits doivent remonter en tête de liste
        assertTrue(models[0].isFree)
        assertTrue(models[1].isFree)
        assertFalse(models[2].isFree)
        assertEquals("openai/gpt-4o", models[2].id)

        val geminiJson = """
            {
              "models": [
                {
                  "name": "models/embedding-001",
                  "displayName": "Embedding 001",
                  "supportedGenerationMethods": ["embedContent"]
                },
                {
                  "name": "models/gemini-2.5-flash",
                  "displayName": "Gemini 2.5 Flash",
                  "inputTokenLimit": 1048576,
                  "supportedGenerationMethods": ["generateContent"]
                }
              ]
            }
        """.trimIndent()
        val geminiModels = CloudModelDiscovery.parseModelsJson(
            body = geminiJson,
            host = "generativelanguage.googleapis.com",
            provider = AiProviderType.GEMINI_COMPAT,
        )
        assertEquals(1, geminiModels.size)
        assertEquals("gemini-2.5-flash", geminiModels[0].id)
        assertTrue(geminiModels[0].isFree)
        assertEquals(1048576, geminiModels[0].contextLength)
    }

    @Test
    fun aiActionValidator_parsesAndAppliesSunoScriptDurationMasteringAndLibrary() {
        val rawJson = """
            {
              "summary": "Composition Techno Club 45s",
              "script": "• Style : Techno\n• Structure : Intro · Drop",
              "suggestions": [
                { "label": "Passer en Break", "prompt": "Passe en break dramatique" },
                "Version 90s"
              ],
              "actions": [
                { "type": "set_tempo", "bpm": 130 },
                { "type": "assign_library_sample", "sample_id": "lib_kick_1", "sample_name": "Kick Warehouse", "pad_index": 0 },
                { "type": "set_target_duration", "duration_seconds": 45, "arrangement": "Intro · Drop" },
                { "type": "set_mastering_profile", "profile_id": "punchy_club" },
                { "type": "trigger_live_macro", "macro_id": "drop" }
              ]
            }
        """.trimIndent()

        val parsed = AiActionValidator.parseAndValidateJson(rawJson).getOrThrow()
        assertEquals("Composition Techno Club 45s", parsed.summary)
        assertTrue(parsed.scriptText.contains("Techno"))
        assertEquals(2, parsed.suggestions.size)
        assertEquals("Passer en Break", parsed.suggestions[0].label)
        assertEquals(5, parsed.actions.size)

        val updated = AiActionValidator.applyActions(baseProject(), parsed.actions)
        assertEquals(130, updated.bpm)
        assertEquals("Kick Warehouse", updated.pads[0].name)
        assertTrue(updated.songMode)
        assertTrue(updated.songChain.isNotEmpty())
        assertTrue(updated.songChain.first().repeats >= 10)
        assertEquals(MasteringProfile.PUNCHY_CLUB.masterGain, updated.masterGain, 0.001f)
        val masterFx = updated.fxRack[MixerBus.MASTER].orEmpty()
        assertTrue(masterFx.any { it.type == FxType.COMPRESSOR && !it.bypass })
        assertTrue(masterFx.any { it.type == FxType.EQ3 && !it.bypass })
    }

    @Test
    fun offlineMusicalFallback_buildsCompleteSunoCompositionWithLibraryAndDuration() {
        val ctx = StudioAiContext(
            bpm = 120,
            swingPercent = 52,
            kitId = "808",
            rootNote = 0,
            scaleId = "minor",
            bassPresetId = "sub_808",
            synthPresetId = "pad",
            patternLengthSteps = 16,
            librarySamplesSummary = listOf(
                "smp_k1|Kick Analog|kick",
                "smp_s1|Snare Crisp|snare",
            ),
            controlMode = AiControlMode.ASSISTED,
        )

        val plan = OfflineMusicalFallback.generatePlan(
            prompt = "Compose un morceau Synthwave épique de 1 min avec mastering analog chaud et ma bibliothèque",
            context = ctx,
        )

        assertTrue(plan.actions.any { it is AiAction.SetTargetDuration && it.durationSeconds == 60 })
        assertTrue(plan.actions.any { it is AiAction.SetMasteringProfile && it.profile == MasteringProfile.WARM_ANALOG })
        assertTrue(plan.actions.any { it is AiAction.AssignLibrarySample && it.sampleId == "smp_k1" && it.padIndex == 0 })
        assertTrue(plan.actions.any { it is AiAction.AssignLibrarySample && it.sampleId == "smp_s1" && it.padIndex == 1 })
        assertTrue(plan.scriptText.contains("Synthwave"))
        assertTrue(plan.scriptText.contains("Analog Chaud"))
        assertEquals(3, plan.suggestions.size)
    }

    @Test
    fun smartFloatingAdvisor_respectsManualAssistedAndAutomaticModes() {
        val manualAlert = SmartFloatingAdvisor.advise(
            destination = StudioDestination.PADS,
            isPlaying = true,
            isRecording = false,
            isAiBusy = false,
            isClipping = true,
            underrunCount = 0,
            cpuLoadPercent = 30,
            hasMutedBuses = false,
            hasActivePerfFx = false,
            hasPendingAiPlan = false,
            controlMode = AiControlMode.MANUAL,
        )
        assertEquals(SmartActionType.STABILIZE_AUDIO, manualAlert.actionType)

        val manualIdle = SmartFloatingAdvisor.advise(
            destination = StudioDestination.PADS,
            isPlaying = false,
            isRecording = false,
            isAiBusy = false,
            isClipping = false,
            underrunCount = 0,
            cpuLoadPercent = 15,
            hasMutedBuses = false,
            hasActivePerfFx = false,
            hasPendingAiPlan = false,
            controlMode = AiControlMode.MANUAL,
        )
        // En mode Manuel, ne force jamais une action IA
        assertEquals(SmartActionType.HUMANIZE, manualIdle.actionType)

        val autoRec = SmartFloatingAdvisor.advise(
            destination = StudioDestination.MIXER_FX,
            isPlaying = false,
            isRecording = false,
            isAiBusy = false,
            isClipping = false,
            underrunCount = 0,
            cpuLoadPercent = 15,
            hasMutedBuses = false,
            hasActivePerfFx = false,
            hasPendingAiPlan = false,
            controlMode = AiControlMode.AUTOMATIC,
        )
        assertEquals("AUTO", autoRec.badgeText)
    }

    @Test
    fun aiActionValidator_compactJsonPreservesScriptSuggestionsDurationAndMastering() {
        val compactJson = """
            {
              "bpm": 128,
              "k": "808",
              "sc": "minor",
              "r": 2,
              "d": { "0": "x...x...x...x...", "2": "..x...x...x...x." },
              "b": "0:38a 4:38 8:41s 12:38",
              "y": "0:0c 8:4n",
              "dur": 90,
              "master": "warm_analog",
              "macro": "drop",
              "script": "• Script compact conservé",
              "suggestions": [
                { "label": "Plus sombre", "prompt": "Rend la ligne plus sombre" },
                "Ajouter reverb"
              ]
            }
        """.trimIndent()

        val parsed = AiActionValidator.parseAndValidateJson(compactJson).getOrThrow()
        assertTrue(parsed.scriptText.contains("Script compact conservé"))
        assertEquals(2, parsed.suggestions.size)
        assertEquals("Plus sombre", parsed.suggestions[0].label)
        assertTrue(parsed.actions.any { it is AiAction.SetTargetDuration && it.durationSeconds == 90 })
        assertTrue(parsed.actions.any { it is AiAction.SetMasteringProfile && it.profile == MasteringProfile.WARM_ANALOG })
        assertTrue(parsed.actions.any { it is AiAction.TriggerLiveMacro && it.macro == InstantLiveMacro.DROP })
        assertTrue(parsed.actions.any { it is AiAction.SetDrumStep })
        assertTrue(parsed.actions.any { it is AiAction.SetBassStep })
        assertTrue(parsed.actions.any { it is AiAction.SetSynthStep })
    }

    @Test
    fun microLlmComposer_enrichIfPartialPopulatesScriptAndSuggestionsEvenWhenTracksExist() {
        val ctx = StudioAiContext(
            bpm = 124,
            swingPercent = 54,
            kitId = "808",
            rootNote = 0,
            scaleId = "minor",
            bassPresetId = "sub_808",
            synthPresetId = "pad",
            patternLengthSteps = 16,
        )
        val planWithoutMeta = AiPlanResult(
            summary = "Groove complet",
            actions = listOf(
                AiAction.SetDrumStep(0, 0, true),
                AiAction.SetBassStep(0, true, 36),
                AiAction.SetSynthStep(0, true, 0),
            ),
            sourceLabel = "MicroLLM",
            usedFallback = false,
            scriptText = "",
            suggestions = emptyList(),
        )

        val enriched = MicroLlmComposer.enrichIfPartial("Compose une musique house", ctx, planWithoutMeta)
        assertTrue(enriched.scriptText.isNotBlank())
        assertTrue(enriched.suggestions.isNotEmpty())
        assertEquals(3, enriched.actions.size)
    }

    @Test
    fun projectJsonCodec_preserves64RepeatsAndClampsMasterGain() {
        val base = baseProject().copy(
            masterGain = 1.5f,
            songMode = true,
            songChain = listOf(
                SongEntry(
                    id = "s1",
                    patternId = "pat_suno",
                    orderIndex = 0,
                    repeats = 42,
                ),
            ),
        )
        val json = ProjectJsonCodec.encode(base)
        val decoded = ProjectJsonCodec.decode(json).getOrThrow()
        assertEquals(42, decoded.songChain.first().repeats)
        assertEquals(1.2f, decoded.masterGain, 0.001f)
    }

    @Test
    fun aiActionValidator_applyActionsIgnoresOutOfBoundsTracksAndStepsSafely() {
        val undersizedPattern = PatternData(
            id = "pat_small",
            name = "Small",
            orderIndex = 0,
            lengthSteps = 4,
            tracks = listOf(
                TrackData(
                    padIndex = 0,
                    lengthSteps = 4,
                    steps = List(4) { StepData(index = it) },
                ),
            ),
        )
        val smallProject = baseProject().copy(
            patterns = listOf(undersizedPattern),
            activePatternId = undersizedPattern.id,
        )
        val actions = listOf(
            AiAction.SetDrumStep(padIndex = 12, stepIndex = 0, active = true),
            AiAction.SetDrumStep(padIndex = 0, stepIndex = 15, active = true),
            AiAction.ClearTrack(padIndex = 10),
            AiAction.SetBassStep(stepIndex = 20, active = true, midiNote = 40),
            AiAction.SetSynthStep(stepIndex = 20, active = true, chordDegree = 2),
        )
        val result = AiActionValidator.applyActions(smallProject, actions)
        assertEquals(1, result.activePattern?.tracks?.size)
    }

    @Test
    fun cloudModelDiscovery_readBoundedTextCapsOversizedStreams() {
        val payload = "A".repeat(5000).toByteArray(Charsets.UTF_8)
        val text = CloudModelDiscovery.readBoundedText(ByteArrayInputStream(payload), maxChars = 1024)
        assertEquals(1024, text.length)
    }
}
