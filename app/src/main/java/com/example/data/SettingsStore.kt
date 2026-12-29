package com.example.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.ai.AiApiProfile
import com.example.ai.AiApiProfileCodec
import com.example.ai.AiAuthType
import com.example.ai.AiFallbackNode
import com.example.ai.AiFallbackStrategy
import com.example.ai.FallbackChainCodec
import com.example.sequencer.VelocityCurve
import com.example.ui.theme.ThemeCatalog
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.pulseForgeDataStore by preferencesDataStore(name = "pulseforge_settings")

data class StudioSettings(
    val bufferFrames: Int = 512,
    val lowLatencyMode: Boolean = false,
    val audioBurstMultiplier: Int = 6,
    val autoAudioAdapt: Boolean = true,
    val autoSetupApplied: Boolean = false,
    val autoSetupProfileLabel: String = "",
    val audioTierPref: String = "auto",
    val audioFormatPref: String = "auto",
    val hapticsEnabled: Boolean = true,
    val velocityCurve: VelocityCurve = VelocityCurve.LINEAR,
    val calibrationMs: Int = 0,
    val quantizePercent: Int = 100,
    val themeId: String = "studio_neon",
    val textScaleFactor: Float = 1.0f,
    val lowPowerMode: Boolean = false,
    val lastProjectId: String? = null,
    val onboardingDismissed: Boolean = false,
    val aiProviderId: String = "firebase_gemini",
    val aiEndpointUrl: String = "",
    val aiModelId: String = "",
    val aiAutoFallback: Boolean = true,
    val aiAuthTypeId: String = AiAuthType.BEARER.id,
    val aiCustomHeadersJson: String = "",
    val aiTemperature: Float = 0.4f,
    val aiMaxTokens: Int = 1400,
    val aiUseJsonFormat: Boolean = true,
    val aiFallbackChainJson: String = "",
    val aiSystemPromptOverride: String = "",
    val aiStreamingEnabled: Boolean = true,
    val aiFallbackStrategyId: String = AiFallbackStrategy.ORDERED_CHAIN.id,
    val aiApiProfilesJson: String = "",
    val activeAiProfileId: String = "",
    val lanProtocolId: String = "ollama",
    val lanBaseUrl: String = "",
    val lanModelId: String = "",
    val localModelName: String = "",
    val localModelSizeMb: Long = 0L,
    val localModelHash: String = "",
    val localBackendId: String = "auto",
    val activeLocalModelId: String = "",
    val aiControlModeId: String = "assisted",
    val aiLockedTracks: String = "",
)

class SettingsStore(private val context: Context) {
    private object Keys {
        val BUFFER_FRAMES = intPreferencesKey("buffer_frames")
        val LOW_LATENCY = booleanPreferencesKey("low_latency")
        val AUDIO_BURST_MULT = intPreferencesKey("audio_burst_mult")
        val AUTO_AUDIO_ADAPT = booleanPreferencesKey("auto_audio_adapt")
        val AUTO_SETUP_APPLIED = booleanPreferencesKey("auto_setup_applied")
        val AUTO_SETUP_LABEL = stringPreferencesKey("auto_setup_label")
        val AUDIO_TIER_PREF = stringPreferencesKey("audio_tier_pref")
        val AUDIO_FORMAT_PREF = stringPreferencesKey("audio_format_pref")
        val HAPTICS = booleanPreferencesKey("haptics")
        val VELOCITY_CURVE = stringPreferencesKey("velocity_curve")
        val CALIBRATION_MS = intPreferencesKey("calibration_ms")
        val QUANTIZE_PCT = intPreferencesKey("quantize_pct")
        val THEME_ID = stringPreferencesKey("theme_id")
        val TEXT_SCALE_FACTOR = floatPreferencesKey("text_scale_factor")
        val LOW_POWER_MODE = booleanPreferencesKey("low_power_mode")
        val LAST_PROJECT_ID = stringPreferencesKey("last_project_id")
        val ONBOARDING_DISMISSED = booleanPreferencesKey("onboarding_dismissed")
        val AI_PROVIDER_ID = stringPreferencesKey("ai_provider_id")
        val AI_ENDPOINT_URL = stringPreferencesKey("ai_endpoint_url")
        val AI_MODEL_ID = stringPreferencesKey("ai_model_id")
        val AI_AUTO_FALLBACK = booleanPreferencesKey("ai_auto_fallback")
        val AI_AUTH_TYPE = stringPreferencesKey("ai_auth_type")
        val AI_CUSTOM_HEADERS = stringPreferencesKey("ai_custom_headers")
        val AI_TEMPERATURE = floatPreferencesKey("ai_temperature")
        val AI_MAX_TOKENS = intPreferencesKey("ai_max_tokens")
        val AI_USE_JSON_FORMAT = booleanPreferencesKey("ai_use_json_format")
        val AI_FALLBACK_CHAIN = stringPreferencesKey("ai_fallback_chain")
        val AI_SYSTEM_PROMPT_OVERRIDE = stringPreferencesKey("ai_system_prompt_override")
        val AI_STREAMING_ENABLED = booleanPreferencesKey("ai_streaming_enabled")
        val AI_FALLBACK_STRATEGY = stringPreferencesKey("ai_fallback_strategy")
        val AI_API_PROFILES = stringPreferencesKey("ai_api_profiles")
        val ACTIVE_AI_PROFILE_ID = stringPreferencesKey("active_ai_profile_id")
        val LAN_PROTOCOL_ID = stringPreferencesKey("lan_protocol_id")
        val LAN_BASE_URL = stringPreferencesKey("lan_base_url")
        val LAN_MODEL_ID = stringPreferencesKey("lan_model_id")
        val LOCAL_MODEL_NAME = stringPreferencesKey("local_model_name")
        val LOCAL_MODEL_SIZE = intPreferencesKey("local_model_size_mb")
        val LOCAL_MODEL_HASH = stringPreferencesKey("local_model_hash")
        val LOCAL_BACKEND_ID = stringPreferencesKey("local_backend_id")
        val ACTIVE_LOCAL_MODEL_ID = stringPreferencesKey("active_local_model_id")
        val AI_CONTROL_MODE_ID = stringPreferencesKey("ai_control_mode_id")
        val AI_LOCKED_TRACKS = stringPreferencesKey("ai_locked_tracks")
    }

    val settings: Flow<StudioSettings> = context.pulseForgeDataStore.data.map { prefs ->
        StudioSettings(
            bufferFrames = prefs[Keys.BUFFER_FRAMES] ?: 512,
            lowLatencyMode = prefs[Keys.LOW_LATENCY] ?: false,
            audioBurstMultiplier = prefs[Keys.AUDIO_BURST_MULT] ?: 6,
            autoAudioAdapt = prefs[Keys.AUTO_AUDIO_ADAPT] ?: true,
            autoSetupApplied = prefs[Keys.AUTO_SETUP_APPLIED] ?: false,
            autoSetupProfileLabel = prefs[Keys.AUTO_SETUP_LABEL] ?: "",
            audioTierPref = prefs[Keys.AUDIO_TIER_PREF] ?: "auto",
            audioFormatPref = prefs[Keys.AUDIO_FORMAT_PREF] ?: "auto",
            hapticsEnabled = prefs[Keys.HAPTICS] ?: true,
            velocityCurve = VelocityCurve.fromId(prefs[Keys.VELOCITY_CURVE] ?: "linear"),
            calibrationMs = prefs[Keys.CALIBRATION_MS] ?: 0,
            quantizePercent = prefs[Keys.QUANTIZE_PCT] ?: 100,
            themeId = prefs[Keys.THEME_ID] ?: "studio_neon",
            textScaleFactor = (prefs[Keys.TEXT_SCALE_FACTOR] ?: 1.0f).coerceIn(0.9f, 1.25f),
            lowPowerMode = prefs[Keys.LOW_POWER_MODE] ?: false,
            lastProjectId = prefs[Keys.LAST_PROJECT_ID],
            onboardingDismissed = prefs[Keys.ONBOARDING_DISMISSED] ?: false,
            aiProviderId = prefs[Keys.AI_PROVIDER_ID] ?: "firebase_gemini",
            aiEndpointUrl = prefs[Keys.AI_ENDPOINT_URL] ?: "",
            aiModelId = prefs[Keys.AI_MODEL_ID] ?: "",
            aiAutoFallback = prefs[Keys.AI_AUTO_FALLBACK] ?: true,
            aiAuthTypeId = prefs[Keys.AI_AUTH_TYPE] ?: AiAuthType.BEARER.id,
            aiCustomHeadersJson = prefs[Keys.AI_CUSTOM_HEADERS] ?: "",
            aiTemperature = prefs[Keys.AI_TEMPERATURE] ?: 0.4f,
            aiMaxTokens = prefs[Keys.AI_MAX_TOKENS] ?: 1400,
            aiUseJsonFormat = prefs[Keys.AI_USE_JSON_FORMAT] ?: true,
            aiFallbackChainJson = prefs[Keys.AI_FALLBACK_CHAIN] ?: "",
            aiSystemPromptOverride = prefs[Keys.AI_SYSTEM_PROMPT_OVERRIDE] ?: "",
            aiStreamingEnabled = prefs[Keys.AI_STREAMING_ENABLED] ?: true,
            aiFallbackStrategyId = prefs[Keys.AI_FALLBACK_STRATEGY] ?: AiFallbackStrategy.ORDERED_CHAIN.id,
            aiApiProfilesJson = prefs[Keys.AI_API_PROFILES] ?: "",
            activeAiProfileId = prefs[Keys.ACTIVE_AI_PROFILE_ID] ?: "",
            lanProtocolId = prefs[Keys.LAN_PROTOCOL_ID] ?: "ollama",
            lanBaseUrl = prefs[Keys.LAN_BASE_URL] ?: "",
            lanModelId = prefs[Keys.LAN_MODEL_ID] ?: "",
            localModelName = prefs[Keys.LOCAL_MODEL_NAME] ?: "",
            localModelSizeMb = (prefs[Keys.LOCAL_MODEL_SIZE] ?: 0).toLong(),
            localModelHash = prefs[Keys.LOCAL_MODEL_HASH] ?: "",
            localBackendId = prefs[Keys.LOCAL_BACKEND_ID] ?: "auto",
            activeLocalModelId = prefs[Keys.ACTIVE_LOCAL_MODEL_ID] ?: "",
            aiControlModeId = prefs[Keys.AI_CONTROL_MODE_ID] ?: "assisted",
            aiLockedTracks = prefs[Keys.AI_LOCKED_TRACKS] ?: "",
        )
    }

    suspend fun setBufferFrames(frames: Int) {
        context.pulseForgeDataStore.edit { it[Keys.BUFFER_FRAMES] = frames }
    }

    suspend fun setLowLatency(enabled: Boolean) {
        context.pulseForgeDataStore.edit { it[Keys.LOW_LATENCY] = enabled }
    }

    suspend fun setAutoAudioAdapt(enabled: Boolean) {
        context.pulseForgeDataStore.edit { it[Keys.AUTO_AUDIO_ADAPT] = enabled }
    }

    suspend fun setAudioTierPref(tierId: String) {
        context.pulseForgeDataStore.edit { it[Keys.AUDIO_TIER_PREF] = tierId }
    }

    suspend fun setAudioFormatPref(formatId: String) {
        context.pulseForgeDataStore.edit { it[Keys.AUDIO_FORMAT_PREF] = formatId }
    }

    suspend fun saveAutoSetupProfile(
        bufferFrames: Int,
        lowLatencyMode: Boolean,
        burstMultiplier: Int,
        profileLabel: String,
    ) {
        context.pulseForgeDataStore.edit {
            it[Keys.BUFFER_FRAMES] = bufferFrames
            it[Keys.LOW_LATENCY] = lowLatencyMode
            it[Keys.AUDIO_BURST_MULT] = burstMultiplier.coerceIn(4, 12)
            it[Keys.AUTO_SETUP_APPLIED] = true
            it[Keys.AUTO_SETUP_LABEL] = profileLabel
        }
    }

    suspend fun setHaptics(enabled: Boolean) {
        context.pulseForgeDataStore.edit { it[Keys.HAPTICS] = enabled }
    }

    suspend fun setVelocityCurve(curve: VelocityCurve) {
        context.pulseForgeDataStore.edit { it[Keys.VELOCITY_CURVE] = curve.id }
    }

    suspend fun setCalibrationMs(ms: Int) {
        context.pulseForgeDataStore.edit { it[Keys.CALIBRATION_MS] = ms.coerceIn(-100, 200) }
    }

    suspend fun setQuantizePercent(pct: Int) {
        context.pulseForgeDataStore.edit { it[Keys.QUANTIZE_PCT] = pct }
    }

    suspend fun setThemeId(themeId: String) {
        val valid = ThemeCatalog.byId(themeId).id
        context.pulseForgeDataStore.edit { it[Keys.THEME_ID] = valid }
    }

    suspend fun setTextScaleFactor(scale: Float) {
        context.pulseForgeDataStore.edit { it[Keys.TEXT_SCALE_FACTOR] = scale.coerceIn(0.9f, 1.25f) }
    }

    suspend fun setLowPowerMode(enabled: Boolean) {
        context.pulseForgeDataStore.edit { it[Keys.LOW_POWER_MODE] = enabled }
    }

    suspend fun setLastProjectId(id: String) {
        context.pulseForgeDataStore.edit { it[Keys.LAST_PROJECT_ID] = id }
    }

    suspend fun setOnboardingDismissed(dismissed: Boolean) {
        context.pulseForgeDataStore.edit { it[Keys.ONBOARDING_DISMISSED] = dismissed }
    }

    suspend fun setAiConfig(providerId: String, endpointUrl: String, modelId: String, autoFallback: Boolean) {
        context.pulseForgeDataStore.edit {
            it[Keys.AI_PROVIDER_ID] = providerId
            it[Keys.AI_ENDPOINT_URL] = endpointUrl.trim()
            it[Keys.AI_MODEL_ID] = modelId.trim()
            it[Keys.AI_AUTO_FALLBACK] = autoFallback
        }
    }

    suspend fun setAiAdvancedOptions(
        authTypeId: String,
        customHeadersJson: String,
        temperature: Float,
        maxTokens: Int,
        useJsonFormat: Boolean,
    ) {
        context.pulseForgeDataStore.edit {
            it[Keys.AI_AUTH_TYPE] = authTypeId
            it[Keys.AI_CUSTOM_HEADERS] = customHeadersJson.trim()
            it[Keys.AI_TEMPERATURE] = temperature.coerceIn(0f, 1.5f)
            it[Keys.AI_MAX_TOKENS] = maxTokens.coerceIn(128, 8192)
            it[Keys.AI_USE_JSON_FORMAT] = useJsonFormat
        }
    }

    suspend fun setAiFallbackChain(nodes: List<AiFallbackNode>) {
        val json = FallbackChainCodec.encode(nodes)
        context.pulseForgeDataStore.edit {
            it[Keys.AI_FALLBACK_CHAIN] = json
        }
    }

    suspend fun setAiSystemPromptOverride(prompt: String) {
        context.pulseForgeDataStore.edit {
            it[Keys.AI_SYSTEM_PROMPT_OVERRIDE] = prompt.trim().take(800)
        }
    }

    suspend fun setAiStreamingEnabled(enabled: Boolean) {
        context.pulseForgeDataStore.edit { it[Keys.AI_STREAMING_ENABLED] = enabled }
    }

    suspend fun setAiFallbackStrategy(strategy: AiFallbackStrategy) {
        context.pulseForgeDataStore.edit { it[Keys.AI_FALLBACK_STRATEGY] = strategy.id }
    }

    suspend fun setAiApiProfiles(profiles: List<AiApiProfile>, activeProfileId: String? = null) {
        val encoded = AiApiProfileCodec.encode(profiles)
        context.pulseForgeDataStore.edit {
            it[Keys.AI_API_PROFILES] = encoded
            if (activeProfileId != null) {
                it[Keys.ACTIVE_AI_PROFILE_ID] = activeProfileId
            }
        }
    }

    suspend fun setActiveAiProfileId(profileId: String) {
        context.pulseForgeDataStore.edit { it[Keys.ACTIVE_AI_PROFILE_ID] = profileId }
    }

    suspend fun setLanConfig(protocolId: String, baseUrl: String, modelId: String) {
        context.pulseForgeDataStore.edit {
            it[Keys.LAN_PROTOCOL_ID] = protocolId
            it[Keys.LAN_BASE_URL] = baseUrl.trim().trimEnd('/')
            it[Keys.LAN_MODEL_ID] = modelId.trim()
        }
    }

    suspend fun setLocalModelInfo(name: String, sizeMb: Long, hash: String) {
        context.pulseForgeDataStore.edit {
            it[Keys.LOCAL_MODEL_NAME] = name
            it[Keys.LOCAL_MODEL_SIZE] = sizeMb.coerceIn(0L, Int.MAX_VALUE.toLong()).toInt()
            it[Keys.LOCAL_MODEL_HASH] = hash
        }
    }

    suspend fun setLocalBackend(backendId: String) {
        context.pulseForgeDataStore.edit { it[Keys.LOCAL_BACKEND_ID] = backendId }
    }

    suspend fun setActiveLocalModelId(modelId: String) {
        context.pulseForgeDataStore.edit { it[Keys.ACTIVE_LOCAL_MODEL_ID] = modelId }
    }

    suspend fun setAiControlMode(modeId: String) {
        context.pulseForgeDataStore.edit { it[Keys.AI_CONTROL_MODE_ID] = modeId }
    }

    suspend fun setAiLockedTracks(raw: String) {
        context.pulseForgeDataStore.edit { it[Keys.AI_LOCKED_TRACKS] = raw.trim() }
    }

    suspend fun applyPortableProfile(profile: PortableProfile) {
        context.pulseForgeDataStore.edit {
            it[Keys.THEME_ID] = ThemeCatalog.byId(profile.themeId).id
            it[Keys.TEXT_SCALE_FACTOR] = profile.textScaleFactor.coerceIn(0.9f, 1.25f)
            it[Keys.LOW_POWER_MODE] = profile.lowPowerMode
            it[Keys.BUFFER_FRAMES] = profile.bufferFrames.coerceIn(256, 2048)
            it[Keys.LOW_LATENCY] = profile.lowLatencyMode
            it[Keys.AUDIO_BURST_MULT] = profile.audioBurstMultiplier.coerceIn(4, 12)
            it[Keys.AUTO_AUDIO_ADAPT] = profile.autoAudioAdapt
            it[Keys.HAPTICS] = profile.hapticsEnabled
            it[Keys.VELOCITY_CURVE] = profile.velocityCurveId
            it[Keys.CALIBRATION_MS] = profile.calibrationMs.coerceIn(-100, 200)
            it[Keys.QUANTIZE_PCT] = profile.quantizePercent.coerceIn(0, 100)
            it[Keys.AI_CONTROL_MODE_ID] = profile.aiControlModeId
            it[Keys.AI_PROVIDER_ID] = profile.aiProviderId
            it[Keys.AI_ENDPOINT_URL] = profile.aiEndpointUrl
            it[Keys.AI_MODEL_ID] = profile.aiModelId
            it[Keys.AI_AUTO_FALLBACK] = profile.aiAutoFallback
            it[Keys.AI_FALLBACK_STRATEGY] = profile.aiFallbackStrategyId
            it[Keys.AI_STREAMING_ENABLED] = profile.aiStreamingEnabled
            it[Keys.AI_SYSTEM_PROMPT_OVERRIDE] = profile.aiSystemPromptOverride
            it[Keys.AI_API_PROFILES] = AiApiProfileCodec.encode(profile.aiProfiles)
            it[Keys.AI_FALLBACK_CHAIN] = FallbackChainCodec.encode(profile.aiFallbackNodes)
            it[Keys.LAN_PROTOCOL_ID] = profile.lanProtocolId
            it[Keys.LAN_BASE_URL] = profile.lanBaseUrl
            it[Keys.LAN_MODEL_ID] = profile.lanModelId
        }
    }
}
