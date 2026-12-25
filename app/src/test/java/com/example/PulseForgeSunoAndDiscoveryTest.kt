package com.example

import com.example.ai.AiAction
import com.example.ai.AiActionValidator
import com.example.ai.AiControlMode
import com.example.ai.AiProviderType
import com.example.ai.CloudModelDiscovery
import com.example.ai.InstantLiveMacro
import com.example.ai.MasteringProfile
import com.example.ai.OfflineMusicalFallback
import com.example.ai.SmartActionType
import com.example.ai.SmartFloatingAdvisor
import com.example.ai.StudioAiContext
import com.example.fx.FxType
import com.example.fx.MixerBus
import com.example.sequencer.ProjectState
import com.example.sequencer.SequencerMath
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
}
