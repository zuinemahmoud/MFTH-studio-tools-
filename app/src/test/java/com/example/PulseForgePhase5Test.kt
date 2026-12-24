package com.example

import com.example.ai.AiProviderConfig
import com.example.ai.AiProviderType
import com.example.ai.ApiKeyVault
import com.example.ai.CloudAiEngine
import com.example.ai.LanAiEngine
import com.example.ai.LanServerConfig
import com.example.ai.LocalServerProtocol
import com.example.ai.StudioAiContext
import com.example.instruments.BassPreset
import com.example.instruments.SynthPreset
import com.example.music.MusicalScale
import com.example.sequencer.DrumKitType
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PulseForgePhase5Test {

    private class FakeKeyVault : ApiKeyVault {
        override fun saveKey(providerId: String, rawKey: String) = Unit
        override fun loadKey(providerId: String): String? = null
        override fun deleteKey(providerId: String) = Unit
        override fun hasKey(providerId: String): Boolean = false
        override fun maskedPreview(providerId: String): String? = null
    }

    private fun baseContext() = StudioAiContext(
        bpm = 124,
        swingPercent = 54,
        kitId = DrumKitType.TR_909.id,
        rootNote = 0,
        scaleId = MusicalScale.MINOR.id,
        bassPresetId = BassPreset.DEEP_HOUSE.id,
        synthPresetId = SynthPreset.KEYS.id,
        patternLengthSteps = 16,
    )

    @Test
    fun isLocalHost_acceptsRfc1918LoopbackMdnsAndTailscale() {
        assertTrue(LanAiEngine.isLocalHost("localhost"))
        assertTrue(LanAiEngine.isLocalHost("127.0.0.1"))
        assertTrue(LanAiEngine.isLocalHost("::1"))
        assertTrue(LanAiEngine.isLocalHost("192.168.1.42"))
        assertTrue(LanAiEngine.isLocalHost("10.0.0.5"))
        assertTrue(LanAiEngine.isLocalHost("172.16.0.1"))
        assertTrue(LanAiEngine.isLocalHost("172.31.255.254"))
        assertTrue(LanAiEngine.isLocalHost("pc-studio.local"))
        assertTrue(LanAiEngine.isLocalHost("BOX.TS.NET"))
    }

    @Test
    fun isLocalHost_rejectsPublicHostsAndInvalidRanges() {
        assertFalse(LanAiEngine.isLocalHost("example.com"))
        assertFalse(LanAiEngine.isLocalHost("8.8.8.8"))
        assertFalse(LanAiEngine.isLocalHost("172.32.0.1"))
        assertFalse(LanAiEngine.isLocalHost("172.15.255.255"))
        assertFalse(LanAiEngine.isLocalHost("192.169.0.1"))
        assertFalse(LanAiEngine.isLocalHost("192.168.999.1"))
    }

    @Test
    fun validateLanBaseUrl_normalizesAndEnforcesLocalHttpRule() {
        val httpsOk = LanAiEngine.validateLanBaseUrl("https://pc-studio.local:11434/")
        assertTrue(httpsOk.isSuccess)
        assertEquals("https://pc-studio.local:11434", httpsOk.getOrNull())

        val httpLocalOk = LanAiEngine.validateLanBaseUrl("http://192.168.1.10:11434")
        assertTrue(httpLocalOk.isSuccess)
        assertEquals("http://192.168.1.10:11434", httpLocalOk.getOrNull())

        assertTrue(LanAiEngine.validateLanBaseUrl("http://example.com/v1").isFailure)
        assertTrue(LanAiEngine.validateLanBaseUrl("   ").isFailure)
        assertTrue(LanAiEngine.validateLanBaseUrl("ftp://192.168.1.10/models").isFailure)
    }

    @Test
    fun localServerProtocol_exposesExpectedEndpointsAndFromIdFallback() {
        assertEquals("/api/tags", LocalServerProtocol.OLLAMA.modelsPath)
        assertEquals("/api/chat", LocalServerProtocol.OLLAMA.chatPath)
        assertEquals("/v1/models", LocalServerProtocol.OPENAI_COMPAT.modelsPath)
        assertEquals("/v1/chat/completions", LocalServerProtocol.OPENAI_COMPAT.chatPath)

        assertEquals(LocalServerProtocol.OLLAMA, LocalServerProtocol.fromId("ollama"))
        assertEquals(LocalServerProtocol.OPENAI_COMPAT, LocalServerProtocol.fromId("openai_lan"))
        assertEquals(LocalServerProtocol.OLLAMA, LocalServerProtocol.fromId("unknown"))
    }

    @Test
    fun cloudAiEngine_routesLocalRuntimeToHonestFallback() = runBlocking {
        val engine = CloudAiEngine(FakeKeyVault())
        val config = AiProviderConfig(provider = AiProviderType.LOCAL_RUNTIME, autoFallback = true)
        val result = engine.generatePlan("Beat techno 132 bpm", baseContext(), config)

        assertTrue(result.usedFallback)
        assertNotNull(result.fallbackReason)
        assertTrue(result.fallbackReason!!.contains(".litertlm", ignoreCase = true))
        assertTrue(result.actions.isNotEmpty())
    }

    @Test
    fun cloudAiEngine_lanServerWithoutModelRespectsAutoFallbackFlag() = runBlocking {
        val engine = CloudAiEngine(FakeKeyVault())
        val lanConfig = LanServerConfig(
            protocol = LocalServerProtocol.OLLAMA,
            baseUrl = "https://pc-studio.local:11434",
            modelId = "",
        )

        val fallbackResult = engine.generatePlan(
            prompt = "Groove trap 140 bpm",
            context = baseContext(),
            config = AiProviderConfig(
                provider = AiProviderType.LAN_SERVER,
                autoFallback = true,
                lanConfig = lanConfig,
            ),
        )
        assertTrue(fallbackResult.usedFallback)
        assertTrue(fallbackResult.actions.isNotEmpty())

        val strictResult = engine.generatePlan(
            prompt = "Groove trap 140 bpm",
            context = baseContext(),
            config = AiProviderConfig(
                provider = AiProviderType.LAN_SERVER,
                autoFallback = false,
                lanConfig = lanConfig,
            ),
        )
        assertFalse(strictResult.usedFallback)
        assertTrue(strictResult.actions.isEmpty())
        assertNotNull(strictResult.fallbackReason)
    }

    @Test
    fun aiProviderType_resolvesPhase5Providers() {
        assertEquals(AiProviderType.LAN_SERVER, AiProviderType.fromId("lan"))
        assertEquals(AiProviderType.LOCAL_RUNTIME, AiProviderType.fromId("local_file"))
    }
}
