package com.example

import com.example.ai.AiAction
import com.example.ai.AiProviderConfig
import com.example.ai.AiProviderType
import com.example.ai.ApiKeyVault
import com.example.ai.CloudAiEngine
import com.example.ai.MicroLlmComposer
import com.example.ai.StudioAiContext
import com.example.data.StudioSettings
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class PulseForgeFirebaseAiTest {

    private val emptyVault = object : ApiKeyVault {
        override fun saveKey(providerId: String, rawKey: String) = Unit
        override fun loadKey(providerId: String): String? = null
        override fun hasKey(providerId: String): Boolean = false
        override fun deleteKey(providerId: String) = Unit
        override fun maskedPreview(providerId: String): String? = null
    }

    private val sampleCtx = StudioAiContext(
        bpm = 124,
        swingPercent = 54,
        kitId = "909",
        rootNote = 2,
        scaleId = "hijaz",
        bassPresetId = "deep_house",
        synthPresetId = "pluck",
        patternLengthSteps = 16,
    )

    @Test
    fun firebaseGemini_isDefaultProviderAndCoexistsWithAllEngines() {
        assertEquals("firebase_gemini", StudioSettings().aiProviderId)
        assertEquals(AiProviderType.FIREBASE_GEMINI, AiProviderType.fromId("firebase_gemini"))
        assertEquals(AiProviderType.FIREBASE_GEMINI, AiProviderType.fromId("unknown_id"))
        assertEquals(6, AiProviderType.entries.size)
        assertTrue(AiProviderType.entries.contains(AiProviderType.LOCAL_RUNTIME))
        assertTrue(AiProviderType.entries.contains(AiProviderType.LAN_SERVER))
        assertTrue(AiProviderType.entries.contains(AiProviderType.GEMINI_COMPAT))
        assertTrue(AiProviderType.entries.contains(AiProviderType.OPENAI_COMPAT))
        assertTrue(AiProviderType.entries.contains(AiProviderType.OFFLINE_ONLY))
    }

    @Test
    fun cloudAiEngine_surfacesTransparentErrorWhenFirebaseEngineMissing() = runBlocking {
        val engine = CloudAiEngine(emptyVault, localRuntime = null, firebaseGemini = null)
        val result = engine.generatePlan(
            prompt = "Compose un beat Trap 140 bpm",
            context = sampleCtx,
            config = AiProviderConfig(provider = AiProviderType.FIREBASE_GEMINI),
        )
        assertFalse(result.usedFallback)
        assertTrue(result.actions.isEmpty())
        assertNotNull(result.errorMessage)
    }

    @Test
    fun structuredCompactSchemaJson_parsesCleanlyIntoMusicalActions() {
        val rawGeminiJson = """
            {
              "s": "Groove Hijaz 118 BPM avec basse profonde",
              "bpm": 118,
              "sw": 58,
              "kit": "moroccan",
              "sc": "hijaz",
              "r": 2,
              "bp": "deep_house",
              "sp": "pluck",
              "d": {
                "0": "X.....X.X.....X.",
                "1": "..x.X.....x.X...",
                "2": "x.x.x.x.x.x.x.x."
              },
              "b": "0:38a,6:39,8:42,14:39s",
              "y": "0:0C,4:1,8:4C,12:2"
            }
        """.trimIndent()

        val parsed = MicroLlmComposer.parseCompactObject(JSONObject(rawGeminiJson))
        assertEquals("Groove Hijaz 118 BPM avec basse profonde", parsed.summary)
        assertTrue(parsed.actions.any { it is AiAction.SetTempo && it.bpm == 118 })
        assertTrue(parsed.actions.any { it is AiAction.SetDrumStep })
        assertTrue(parsed.actions.any { it is AiAction.SetBassStep })
        assertTrue(parsed.actions.any { it is AiAction.SetSynthStep })
        assertEquals(0, parsed.rejectedCount)
    }
}
