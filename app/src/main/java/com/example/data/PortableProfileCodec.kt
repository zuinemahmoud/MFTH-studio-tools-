package com.example.data

import com.example.ai.AiApiProfile
import com.example.ai.AiApiProfileCodec
import com.example.ai.AiFallbackNode
import com.example.ai.AiFallbackStrategy
import com.example.ai.FallbackChainCodec
import com.example.sequencer.VelocityCurve
import com.example.ui.theme.ThemeCatalog
import org.json.JSONObject

/**
 * Codec de profil portable MFTH Studio (.pulseforge-profile.json).
 * Exporte et restaure les préférences (thème, taille texte, mode éco, audio, profils IA et chaîne fallback)
 * en excluant strictement toute clé API ou jeton secret.
 */
data class PortableProfile(
    val format: String = FORMAT_ID,
    val version: Int = CURRENT_VERSION,
    val studioBrand: String = "MFTH Studio",
    val themeId: String,
    val textScaleFactor: Float,
    val lowPowerMode: Boolean,
    val bufferFrames: Int,
    val lowLatencyMode: Boolean,
    val audioBurstMultiplier: Int,
    val autoAudioAdapt: Boolean,
    val hapticsEnabled: Boolean,
    val velocityCurveId: String,
    val calibrationMs: Int,
    val quantizePercent: Int,
    val aiControlModeId: String,
    val aiProviderId: String,
    val aiEndpointUrl: String,
    val aiModelId: String,
    val aiAutoFallback: Boolean,
    val aiFallbackStrategyId: String,
    val aiStreamingEnabled: Boolean,
    val aiSystemPromptOverride: String,
    val aiProfiles: List<AiApiProfile>,
    val aiFallbackNodes: List<AiFallbackNode>,
    val lanProtocolId: String,
    val lanBaseUrl: String,
    val lanModelId: String,
) {
    companion object {
        const val FORMAT_ID = "mfth_studio_portable_profile"
        const val CURRENT_VERSION = 1

        fun fromSettings(s: StudioSettings): PortableProfile = PortableProfile(
            themeId = ThemeCatalog.byId(s.themeId).id,
            textScaleFactor = s.textScaleFactor.coerceIn(0.9f, 1.25f),
            lowPowerMode = s.lowPowerMode,
            bufferFrames = s.bufferFrames.coerceIn(256, 2048),
            lowLatencyMode = s.lowLatencyMode,
            audioBurstMultiplier = s.audioBurstMultiplier.coerceIn(4, 12),
            autoAudioAdapt = s.autoAudioAdapt,
            hapticsEnabled = s.hapticsEnabled,
            velocityCurveId = s.velocityCurve.id,
            calibrationMs = s.calibrationMs.coerceIn(-100, 200),
            quantizePercent = s.quantizePercent.coerceIn(0, 100),
            aiControlModeId = s.aiControlModeId,
            aiProviderId = s.aiProviderId,
            aiEndpointUrl = s.aiEndpointUrl,
            aiModelId = s.aiModelId,
            aiAutoFallback = s.aiAutoFallback,
            aiFallbackStrategyId = s.aiFallbackStrategyId,
            aiStreamingEnabled = s.aiStreamingEnabled,
            aiSystemPromptOverride = s.aiSystemPromptOverride,
            aiProfiles = AiApiProfileCodec.decode(s.aiApiProfilesJson),
            aiFallbackNodes = FallbackChainCodec.decode(s.aiFallbackChainJson).map {
                // On retire tout alias interne lors de l'export portable
                it.copy(apiKeyAlias = null)
            },
            lanProtocolId = s.lanProtocolId,
            lanBaseUrl = s.lanBaseUrl,
            lanModelId = s.lanModelId,
        )
    }
}

object PortableProfileCodec {
    fun encode(profile: PortableProfile): String {
        val root = JSONObject().apply {
            put("format", PortableProfile.FORMAT_ID)
            put("version", PortableProfile.CURRENT_VERSION)
            put("studioBrand", profile.studioBrand)
            put("exportedAtMs", System.currentTimeMillis())
            put("themeId", profile.themeId)
            put("textScaleFactor", profile.textScaleFactor.toDouble())
            put("lowPowerMode", profile.lowPowerMode)
            put(
                "audio",
                JSONObject().apply {
                    put("bufferFrames", profile.bufferFrames)
                    put("lowLatencyMode", profile.lowLatencyMode)
                    put("burstMultiplier", profile.audioBurstMultiplier)
                    put("autoAdapt", profile.autoAudioAdapt)
                    put("haptics", profile.hapticsEnabled)
                    put("velocityCurve", profile.velocityCurveId)
                    put("calibrationMs", profile.calibrationMs)
                    put("quantizePercent", profile.quantizePercent)
                },
            )
            put(
                "ai",
                JSONObject().apply {
                    put("controlMode", profile.aiControlModeId)
                    put("provider", profile.aiProviderId)
                    put("endpointUrl", profile.aiEndpointUrl)
                    put("modelId", profile.aiModelId)
                    put("autoFallback", profile.aiAutoFallback)
                    put("fallbackStrategy", profile.aiFallbackStrategyId)
                    put("streamingEnabled", profile.aiStreamingEnabled)
                    put("systemPromptOverride", profile.aiSystemPromptOverride)
                    put("profilesJson", AiApiProfileCodec.encode(profile.aiProfiles))
                    put("fallbackChainJson", FallbackChainCodec.encode(profile.aiFallbackNodes))
                    put("lanProtocol", profile.lanProtocolId)
                    put("lanBaseUrl", profile.lanBaseUrl)
                    put("lanModelId", profile.lanModelId)
                },
            )
        }
        return root.toString(2)
    }

    fun decode(rawJson: String): Result<PortableProfile> = runCatching {
        val clean = rawJson.trim()
        require(clean.isNotEmpty()) { "Fichier de profil vide." }
        val root = JSONObject(clean)
        val format = root.optString("format")
        require(format == PortableProfile.FORMAT_ID) {
            "Format non reconnu ($format). Un fichier .pulseforge-profile.json est requis."
        }
        val version = root.optInt("version", 0)
        require(version in 1..PortableProfile.CURRENT_VERSION) {
            "Version de profil non supportée ($version)."
        }

        val audio = root.optJSONObject("audio") ?: JSONObject()
        val ai = root.optJSONObject("ai") ?: JSONObject()

        PortableProfile(
            studioBrand = root.optString("studioBrand", "MFTH Studio"),
            themeId = ThemeCatalog.byId(root.optString("themeId")).id,
            textScaleFactor = root.optDouble("textScaleFactor", 1.0).toFloat().coerceIn(0.9f, 1.25f),
            lowPowerMode = root.optBoolean("lowPowerMode", false),
            bufferFrames = audio.optInt("bufferFrames", 512).coerceIn(256, 2048),
            lowLatencyMode = audio.optBoolean("lowLatencyMode", false),
            audioBurstMultiplier = audio.optInt("burstMultiplier", 6).coerceIn(4, 12),
            autoAudioAdapt = audio.optBoolean("autoAdapt", true),
            hapticsEnabled = audio.optBoolean("haptics", true),
            velocityCurveId = VelocityCurve.fromId(audio.optString("velocityCurve", "linear")).id,
            calibrationMs = audio.optInt("calibrationMs", 0).coerceIn(-100, 200),
            quantizePercent = audio.optInt("quantizePercent", 100).coerceIn(0, 100),
            aiControlModeId = ai.optString("controlMode", "assisted"),
            aiProviderId = ai.optString("provider", "firebase_gemini"),
            aiEndpointUrl = ai.optString("endpointUrl", ""),
            aiModelId = ai.optString("modelId", ""),
            aiAutoFallback = ai.optBoolean("autoFallback", true),
            aiFallbackStrategyId = AiFallbackStrategy.fromId(ai.optString("fallbackStrategy")).id,
            aiStreamingEnabled = ai.optBoolean("streamingEnabled", true),
            aiSystemPromptOverride = ai.optString("systemPromptOverride", "").take(800),
            aiProfiles = AiApiProfileCodec.decode(ai.optString("profilesJson", "")),
            aiFallbackNodes = FallbackChainCodec.decode(ai.optString("fallbackChainJson", "")),
            lanProtocolId = ai.optString("lanProtocol", "ollama"),
            lanBaseUrl = ai.optString("lanBaseUrl", ""),
            lanModelId = ai.optString("lanModelId", ""),
        )
    }
}
