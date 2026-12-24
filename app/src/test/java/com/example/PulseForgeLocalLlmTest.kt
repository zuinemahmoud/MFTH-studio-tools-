package com.example

import com.example.ai.AiAction
import com.example.ai.AiActionValidator
import com.example.ai.AiPromptBuilder
import com.example.ai.AiProviderConfig
import com.example.ai.AiProviderType
import com.example.ai.ApiKeyVault
import com.example.ai.CloudAiEngine
import com.example.ai.LocalBackendChoice
import com.example.ai.LocalLlmEngine
import com.example.ai.LocalModelCatalog
import com.example.ai.LocalRuntimeState
import com.example.ai.OfflineMusicalFallback
import com.example.ai.StudioAiContext
import com.example.instruments.BassPreset
import com.example.instruments.SynthPreset
import com.example.music.MusicalScale
import com.example.sequencer.DrumKitType
import com.example.sequencer.ProjectState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PulseForgeLocalLlmTest {

    private class FakeVault : ApiKeyVault {
        override fun saveKey(providerId: String, rawKey: String) = Unit
        override fun loadKey(providerId: String): String? = null
        override fun deleteKey(providerId: String) = Unit
        override fun hasKey(providerId: String): Boolean = false
        override fun maskedPreview(providerId: String): String? = null
    }

    private class FakeLocalRuntime(
        initialState: LocalRuntimeState,
        private val response: Result<String>,
    ) : LocalLlmEngine {
        private val _state = MutableStateFlow(initialState)
        override val runtimeState: StateFlow<LocalRuntimeState> = _state
        var lastSystemPrompt: String? = null
        var lastUserPrompt: String? = null

        override suspend fun loadModel(
            modelId: String,
            modelName: String,
            absolutePath: String,
            backendChoice: LocalBackendChoice,
        ): Result<String> = Result.success("GPU")

        override suspend fun unloadModel() = Unit

        override suspend fun generateRawJson(
            systemPrompt: String,
            userPrompt: String,
            onToken: (String) -> Unit,
        ): Result<String> {
            lastSystemPrompt = systemPrompt
            lastUserPrompt = userPrompt
            response.getOrNull()?.let(onToken)
            return response
        }

        override fun cancelGeneration() = Unit
        override fun releaseAll() = Unit
    }

    private fun baseContext() = StudioAiContext(
        bpm = 122,
        swingPercent = 54,
        kitId = DrumKitType.TR_909.id,
        rootNote = 2,
        scaleId = MusicalScale.HIJAZ.id,
        bassPresetId = BassPreset.DEEP_HOUSE.id,
        synthPresetId = SynthPreset.PLUCK.id,
        patternLengthSteps = 16,
    )

    @Test
    fun curatedCatalog_containsVerifiedHttpsLiteRtLmModels() {
        val list = LocalModelCatalog.curatedStarterModels
        assertTrue(list.size >= 4)
        list.forEach { item ->
            assertTrue(item.downloadUrl.startsWith("https://huggingface.co/litert-community/"))
            assertTrue(item.downloadUrl.contains("/resolve/main/"))
            assertTrue(item.isNativeLiteRtLm)
            assertTrue(item.recommendedRamMb >= 2048L)
        }
    }

    @Test
    fun isCompatibleModelFileName_filtersOutWebAndNpuBuilds() {
        assertTrue(LocalModelCatalog.isCompatibleModelFileName("Qwen3-0.6B.litertlm"))
        assertTrue(LocalModelCatalog.isCompatibleModelFileName("gemma-4-E2B-it.litertlm"))
        assertTrue(LocalModelCatalog.isCompatibleModelFileName("model.task"))
        assertFalse(LocalModelCatalog.isCompatibleModelFileName("Qwen3-0.6B-web.litertlm"))
        assertFalse(LocalModelCatalog.isCompatibleModelFileName("Qwen3-0.6B.mediatek.mt6993.litertlm"))
        assertFalse(LocalModelCatalog.isCompatibleModelFileName("model_Google_Tensor_G5.litertlm"))
        assertFalse(LocalModelCatalog.isCompatibleModelFileName("README.md"))
    }

    @Test
    fun promptBuilder_includesScoreActionsAndContext() {
        val compact = AiPromptBuilder.buildScoreSystemPrompt(baseContext(), compact = true)
        assertTrue(compact.contains("bpm("))
        assertTrue(compact.contains("hijaz"))
        assertTrue(compact.contains("BPM=122"))

        val full = AiPromptBuilder.buildScoreSystemPrompt(baseContext(), compact = false)
        assertTrue(full.contains("set_drum_step"))
        assertTrue(full.contains("set_bass_step"))
        assertTrue(full.contains("set_synth_step"))
    }

    @Test
    fun offlineFallback_composesRichMelodicHijazScoreAndHouseChords() {
        val melodyPlan = OfflineMusicalFallback.generatePlan(
            prompt = "Compose une mélodie Hijaz hypnotique",
            context = baseContext(),
        )
        assertTrue(melodyPlan.actions.any { it is AiAction.SetScale && it.scale == MusicalScale.HIJAZ })
        assertTrue(melodyPlan.actions.count { it is AiAction.SetSynthStep && !it.isChord } >= 6)
        assertTrue(melodyPlan.actions.count { it is AiAction.SetBassStep } >= 4)

        val chordsPlan = OfflineMusicalFallback.generatePlan(
            prompt = "Partition deep house avec accords synthé",
            context = baseContext(),
        )
        assertTrue(chordsPlan.actions.count { it is AiAction.SetSynthStep && it.isChord } >= 4)
    }

    @Test
    fun applyActions_preservesExpressiveVelocityAndGateOnScoreSteps() {
        val initial = ProjectState(id = "p1", name = "Score Test")
        val actions = listOf(
            AiAction.SetBassStep(stepIndex = 4, active = true, midiNote = 40, accent = true, slide = true, velocity = 0.94f, gateSteps = 1.6f),
            AiAction.SetSynthStep(stepIndex = 8, active = true, chordDegree = 4, isChord = false, velocity = 0.68f, gateSteps = 2.5f),
        )
        val updated = AiActionValidator.applyActions(initial, actions)
        val bassStep = updated.bassPattern.stepAt(4)
        assertEquals(0.94f, bassStep.velocity, 0.01f)
        assertEquals(1.6f, bassStep.gateSteps, 0.01f)
        assertTrue(bassStep.accent)
        assertTrue(bassStep.slide)

        val synthStep = updated.synthPattern.stepAt(8)
        assertEquals(4, synthStep.chordDegree)
        assertFalse(synthStep.isChord)
        assertEquals(0.68f, synthStep.velocity, 0.01f)
        assertEquals(2.5f, synthStep.gateSteps, 0.01f)
    }

    @Test
    fun cloudAiEngine_fallsBackWhenLocalRuntimeErrors() = runBlocking {
        val fakeRuntime = FakeLocalRuntime(
            initialState = LocalRuntimeState(
                loadedModelId = "m1",
                loadedModelName = "Qwen 3 0.6B",
                loadedModelPath = "/data/user/0/com.example/files/models/qwen.litertlm",
                activeBackend = "GPU",
            ),
            response = Result.failure(RuntimeException("Mémoire insuffisante")),
        )
        val engine = CloudAiEngine(FakeVault(), fakeRuntime)
        val res = engine.generatePlan(
            prompt = "Compose une mélodie trap 140 bpm",
            context = baseContext(),
            config = AiProviderConfig(provider = AiProviderType.LOCAL_RUNTIME, autoFallback = true),
        )
        assertTrue(fakeRuntime.lastUserPrompt?.startsWith("Compose une mélodie trap 140 bpm") == true)
        assertTrue(fakeRuntime.lastSystemPrompt?.contains("bpm(") == true)
        assertTrue(res.usedFallback)
        assertTrue(res.fallbackReason?.contains("LiteRT-LM", ignoreCase = true) == true)
        assertTrue(res.actions.isNotEmpty())
    }
}
