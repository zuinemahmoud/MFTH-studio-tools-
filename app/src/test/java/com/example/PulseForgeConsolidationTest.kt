package com.example

import com.example.ai.AiApiProfile
import com.example.ai.AiApiProfileCodec
import com.example.ai.AiAuthType
import com.example.ai.AiFallbackStrategy
import com.example.ai.AiPromptBuilder
import com.example.ai.AiProviderConfig
import com.example.ai.AiProviderType
import com.example.ai.ApiKeyVault
import com.example.ai.CloudAiEngine
import com.example.ai.StudioAiContext
import com.example.ai.SystemPromptTemplate
import com.example.core.AppErrorLog
import com.example.core.LogSeverity
import com.example.data.PortableProfile
import com.example.data.PortableProfileCodec
import com.example.data.StudioSettings
import com.example.ui.StudioDestination
import com.example.ui.theme.DaylightStudioTokens
import com.example.ui.theme.HighContrastTokens
import com.example.ui.theme.MidnightOledTokens
import com.example.ui.theme.StudioNeonTokens
import com.example.ui.theme.ThemeCatalog
import com.example.ui.theme.ZelligeGoldTokens
import com.example.wiki.StudioWikiCatalog
import com.example.wiki.WikiCategory
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.net.SocketTimeoutException
import java.util.concurrent.atomic.AtomicInteger

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PulseForgeConsolidationTest {

    private fun vaultWithKey(secret: String): ApiKeyVault = object : ApiKeyVault {
        override fun saveKey(providerId: String, rawKey: String) = Unit
        override fun loadKey(providerId: String): String = secret
        override fun hasKey(providerId: String): Boolean = secret.isNotBlank()
        override fun deleteKey(providerId: String) = Unit
        override fun maskedPreview(providerId: String): String = "***1234"
    }

    private val ctx = StudioAiContext(
        bpm = 128,
        swingPercent = 54,
        kitId = "trap",
        rootNote = 0,
        scaleId = "hijaz",
        bassPresetId = "808_sub",
        synthPresetId = "pluck",
        patternLengthSteps = 16,
    )

    @Test
    fun appErrorLog_capsRingBufferAndRedactsSecrets() {
        AppErrorLog.clear()
        val sensitive = "Bearer sk-proj-abc1234567890 hf_SecretTokenXYZ123 AIzaSyFakeKeyValue9988"
        AppErrorLog.warn("IA", "Échec auth $sensitive", "x-api-key: mysecretvalue")
        val first = AppErrorLog.entries.value.first()
        assertFalse(first.message.contains("abc1234567890"))
        assertFalse(first.message.contains("hf_SecretTokenXYZ123"))
        assertFalse(first.message.contains("AIzaSyFakeKeyValue9988"))
        assertFalse(first.detail.contains("mysecretvalue"))
        assertTrue(first.message.contains("***"))

        repeat(180) { idx ->
            AppErrorLog.record(LogSeverity.INFO, "Test", "Entry $idx")
        }
        assertEquals(150, AppErrorLog.entries.value.size)

        val report = AppErrorLog.exportReport("1.0", "studio_neon")
        assertTrue(report.contains("MFTH Studio"))
        assertTrue(report.contains("studio_neon"))
        AppErrorLog.clear()
    }

    @Test
    fun portableProfileCodec_roundTripClampsValuesAndStripsSecrets() {
        val profileItem = AiApiProfile(
            id = "prof_groq",
            name = "Groq Llama Free",
            provider = AiProviderType.OPENAI_COMPAT,
            endpointUrl = "https://api.groq.com/openai/v1",
            modelId = "llama-3.3-70b-versatile",
            authType = AiAuthType.BEARER,
            temperature = 0.55f,
            maxTokens = 2048,
        )
        val settings = StudioSettings(
            themeId = ZelligeGoldTokens.id,
            textScaleFactor = 1.15f,
            lowPowerMode = true,
            bufferFrames = 512,
            audioBurstMultiplier = 6,
            aiFallbackStrategyId = AiFallbackStrategy.LOCAL_FIRST.id,
            aiSystemPromptOverride = SystemPromptTemplate.COMPOSER_PRO.instruction,
            aiApiProfilesJson = AiApiProfileCodec.encode(listOf(profileItem)),
        )
        val json = PortableProfileCodec.encode(PortableProfile.fromSettings(settings))
        assertFalse(json.contains("sk-"))
        assertFalse(json.contains("Bearer"))

        val decoded = PortableProfileCodec.decode(json).getOrThrow()
        assertEquals(ZelligeGoldTokens.id, decoded.themeId)
        assertEquals(1.15f, decoded.textScaleFactor, 0.001f)
        assertTrue(decoded.lowPowerMode)
        assertEquals(AiFallbackStrategy.LOCAL_FIRST.id, decoded.aiFallbackStrategyId)
        assertEquals(1, decoded.aiProfiles.size)
        assertEquals("Groq Llama Free", decoded.aiProfiles.first().name)

        assertTrue(PortableProfileCodec.decode("{\"format\":\"wrong\"}").isFailure)
        assertTrue(PortableProfileCodec.decode("   ").isFailure)
    }

    @Test
    fun themeCatalog_exposesFiveDistinctThemesWithLightAndContrastSupport() {
        assertEquals(5, ThemeCatalog.allThemes.size)
        assertFalse(StudioNeonTokens.isLight)
        assertFalse(MidnightOledTokens.isLight)
        assertTrue(DaylightStudioTokens.isLight)
        assertFalse(ZelligeGoldTokens.isLight)
        assertFalse(HighContrastTokens.isLight)
        assertEquals(StudioNeonTokens, ThemeCatalog.byId("inexistant"))
        assertEquals(DaylightStudioTokens, ThemeCatalog.byId("daylight_studio"))
    }

    @Test
    fun wikiCatalog_searchesCategoriesAndAnswersOffline() {
        val all = StudioWikiCatalog.search("", null)
        assertTrue(all.size >= 8)

        val audioOnly = StudioWikiCatalog.search("grésillement", WikiCategory.AUDIO)
        assertTrue(audioOnly.any { it.targetDestination == StudioDestination.DIAGNOSTIC })

        val answer = StudioWikiCatalog.solveOfflineQuestion("Mon son grésille en Bluetooth")
        assertTrue(answer.text.isNotBlank())
        assertTrue(answer.relatedArticles.isNotEmpty())
        assertTrue(StudioWikiCatalog.buildAiSystemContext().contains("MFTH Studio"))
    }

    @Test
    fun promptBuilder_includesCustomDirectiveSafely() {
        val prompt = AiPromptBuilder.buildScoreSystemPrompt(
            ctx = ctx,
            compact = false,
            systemPromptOverride = "Mélodie chaâbi énergique",
        )
        assertTrue(prompt.contains("Mélodie chaâbi énergique"))
    }

    @Test
    fun cloudAiEngine_retriesTransientFailureAndInjectsSystemPrompt() = runBlocking {
        val attempts = AtomicInteger(0)
        var capturedBody = ""
        val engine = CloudAiEngine(
            keyVault = vaultWithKey("sk-test-token"),
            postOverride = { _, body, _ ->
                capturedBody = body
                val n = attempts.incrementAndGet()
                if (n == 1) {
                    throw SocketTimeoutException("timeout")
                }
                """
                {
                  "choices": [{
                    "message": {
                      "content": "{\"summary\":\"Groove Hijaz\",\"script\":\"Test\",\"actions\":[{\"type\":\"set_tempo\",\"bpm\":130}]}"
                    }
                  }]
                }
                """.trimIndent()
            },
        )
        val cfg = AiProviderConfig(
            provider = AiProviderType.OPENAI_COMPAT,
            endpointUrl = "https://openrouter.ai/api/v1",
            modelId = "google/gemma-3-27b-it:free",
            autoFallback = false,
            systemPromptOverride = "Style Zellige Club",
        )
        val plan = engine.generatePlan("Fais un beat Hijaz", ctx, cfg)
        assertEquals(2, attempts.get())
        assertEquals(null, plan.errorMessage)
        assertTrue(capturedBody.contains("Style Zellige Club"))
        assertEquals(1, plan.actions.size)
    }
}
