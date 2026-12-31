package com.example.ai

import com.example.fx.FxType
import com.example.fx.MixerBus
import com.example.instruments.BassPreset
import com.example.instruments.SynthPreset
import com.example.music.MusicalScale
import com.example.sequencer.DrumKitType

enum class AiProviderType(val id: String, val label: String, val headerHint: String) {
    FIREBASE_GEMINI("firebase_gemini", "Gemini (Firebase IA)", "Intégré · App Check · sans clé API"),
    LOCAL_RUNTIME("local_file", "LLM local (LiteRT-LM CPU/GPU)", "Inférence embarquée sur l'appareil"),
    LAN_SERVER("lan", "Serveur LAN (Ollama / LM Studio)", "Réseau local privé (sans clé cloud)"),
    GEMINI_COMPAT("gemini", "Google Gemini (BYOK)", "En-tête x-goog-api-key"),
    OPENAI_COMPAT("openai", "API Custom / OpenAI", "Endpoint libre · découverte auto & modèles gratuits"),
    OFFLINE_ONLY("offline", "Local hors ligne uniquement", "Aucune requête réseau · 100% gratuit");

    companion object {
        fun fromId(id: String): AiProviderType = entries.firstOrNull { it.id == id } ?: FIREBASE_GEMINI
    }
}

enum class AiAuthType(val id: String, val label: String) {
    BEARER("bearer", "Bearer Token"),
    X_API_KEY("x_api_key", "En-tête x-api-key"),
    API_KEY("api_key", "En-tête api-key (Azure)"),
    NONE("none", "Sans clé (public)");

    companion object {
        fun fromId(id: String): AiAuthType = entries.firstOrNull { it.id == id } ?: BEARER
    }
}

data class AiFallbackNode(
    val id: String,
    val label: String,
    val provider: AiProviderType,
    val endpointUrl: String = "",
    val modelId: String = "",
    val authType: AiAuthType = AiAuthType.BEARER,
    val customHeadersJson: String = "",
    val lanProtocol: LocalServerProtocol = LocalServerProtocol.OLLAMA,
    val temperature: Float = 0.4f,
    val maxTokens: Int = 1400,
    val useJsonResponseFormat: Boolean = true,
    val enabled: Boolean = true,
    val apiKeyAlias: String? = null,
) {
    fun computedApiKeyAlias(): String = apiKeyAlias ?: "fallback_node_$id"
}

data class CloudConnectionTestResult(
    val ok: Boolean,
    val statusCode: Int = 0,
    val latencyMs: Long = 0L,
    val message: String,
    val sampleSnippet: String = "",
)

object FallbackChainCodec {
    fun encode(nodes: List<AiFallbackNode>): String {
        val arr = org.json.JSONArray()
        nodes.forEach { n ->
            arr.put(
                org.json.JSONObject().apply {
                    put("id", n.id)
                    put("label", n.label)
                    put("provider", n.provider.id)
                    put("endpoint", n.endpointUrl)
                    put("model", n.modelId)
                    put("auth", n.authType.id)
                    put("headers", n.customHeadersJson)
                    put("lanProto", n.lanProtocol.id)
                    put("temp", n.temperature.toDouble())
                    put("maxTok", n.maxTokens)
                    put("jsonMode", n.useJsonResponseFormat)
                    put("enabled", n.enabled)
                    put("keyAlias", n.apiKeyAlias ?: "")
                },
            )
        }
        return arr.toString()
    }

    fun decode(raw: String): List<AiFallbackNode> {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return emptyList()
        return runCatching {
            val arr = org.json.JSONArray(trimmed)
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val id = o.optString("id").trim().ifBlank { "node_$i" }
                    val alias = o.optString("keyAlias").trim().ifBlank { null }
                    add(
                        AiFallbackNode(
                            id = id,
                            label = o.optString("label").ifBlank { "Fallback ${i + 1}" },
                            provider = AiProviderType.fromId(o.optString("provider")),
                            endpointUrl = o.optString("endpoint"),
                            modelId = o.optString("model"),
                            authType = AiAuthType.fromId(o.optString("auth", AiAuthType.BEARER.id)),
                            customHeadersJson = o.optString("headers"),
                            lanProtocol = LocalServerProtocol.fromId(o.optString("lanProto", LocalServerProtocol.OLLAMA.id)),
                            temperature = o.optDouble("temp", 0.4).toFloat().let { if (it.isFinite()) it.coerceIn(0f, 1.5f) else 0.4f },
                            maxTokens = o.optInt("maxTok", 1400).coerceIn(128, 8192),
                            useJsonResponseFormat = o.optBoolean("jsonMode", true),
                            enabled = o.optBoolean("enabled", true),
                            apiKeyAlias = alias,
                        ),
                    )
                }
            }
        }.getOrDefault(emptyList())
    }
}

/**
 * Mode de pilotage du studio :
 * - MANUAL : l'utilisateur pilote tout seul (aucune application auto ni relance intrusive)
 * - ASSISTED : co-production avec l'IA (l'IA compose scripts/partitions & propose des idées à valider)
 * - AUTOMATIC : pilote automatique IA (génère, configure les sons/mastering/durée & applique directement)
 */
enum class AiControlMode(val id: String, val label: String, val description: String) {
    MANUAL("manual", "Manuel", "Tout seul : contrôle 100% humain, zéro modification automatique"),
    ASSISTED("assisted", "Assisté", "Ensemble : l'IA crée scripts, partitions et propositions à valider"),
    AUTOMATIC("automatic", "Automatique", "Pilote auto IA : compose, masterise et applique tout en 1 clic");

    companion object {
        fun fromId(id: String): AiControlMode = entries.firstOrNull { it.id == id } ?: ASSISTED
    }
}

/**
 * Profil de mastering applicable par l'IA ou en 1 tap.
 */
enum class MasteringProfile(val id: String, val label: String, val masterGain: Float, val summary: String) {
    PUNCHY_CLUB("punchy_club", "Club Punchy", 0.90f, "Compresseur actif, EQ punchy, sidechain basse"),
    WARM_ANALOG("warm_analog", "Analog Chaud", 0.86f, "Saturation douce, graves ronds, aigus soyeux"),
    LOFI_TAPE("lofi_tape", "Lo-Fi Tape", 0.82f, "Grain vintage, filtre adouci, dynamique feutrée"),
    RADIO_LOUD("radio_loud", "Radio Fort", 0.95f, "Niveau maximisé propre, présence vocale/synthé"),
    CLEAN_WIDE("clean_wide", "Neutre & Large", 0.85f, "Mix transparent équilibré sans compression lourde");

    companion object {
        fun fromId(id: String): MasteringProfile =
            entries.firstOrNull { it.id == id } ?: PUNCHY_CLUB
    }
}

/**
 * Modèle découvert automatiquement depuis un endpoint `/models` (OpenRouter, Groq, OpenAI, Custom…).
 */
data class DiscoveredCloudModel(
    val id: String,
    val displayName: String,
    val isFree: Boolean,
    val pricingHint: String = "",
    val contextLength: Int? = null,
)

/**
 * Proposition / idée de suite générée par l'IA pour itérer rapidement sur le morceau.
 */
data class AiSuggestionChip(
    val label: String,
    val prompt: String,
)

enum class AiFallbackStrategy(val id: String, val label: String, val hint: String) {
    ORDERED_CHAIN("ordered_chain", "Chaîne ordonnée", "Suit l'ordre principal → chaîne fallback → local → hors ligne"),
    LOCAL_FIRST("local_first", "Local d'abord", "Tente LiteRT-LM / LAN avant de solliciter le Cloud"),
    CLOUD_FIRST("cloud_first", "Cloud d'abord", "Privilégie Cloud/Firebase puis bascule sur Local / Hors ligne");

    companion object {
        fun fromId(id: String?): AiFallbackStrategy =
            entries.firstOrNull { it.id == id?.trim() } ?: ORDERED_CHAIN
    }
}

/**
 * Profil API sauvegardable (sans jamais stocker de clé API en clair : uniquement son alias Keystore).
 */
data class AiApiProfile(
    val id: String,
    val name: String,
    val provider: AiProviderType,
    val endpointUrl: String,
    val modelId: String,
    val authType: AiAuthType = AiAuthType.BEARER,
    val customHeadersJson: String = "",
    val temperature: Float = 0.4f,
    val maxTokens: Int = 1400,
    val useJsonResponseFormat: Boolean = true,
    val updatedAtMs: Long = System.currentTimeMillis(),
)

object AiApiProfileCodec {
    fun encode(profiles: List<AiApiProfile>): String {
        val arr = org.json.JSONArray()
        profiles.forEach { p ->
            arr.put(
                org.json.JSONObject().apply {
                    put("id", p.id)
                    put("name", p.name)
                    put("provider", p.provider.id)
                    put("endpoint", p.endpointUrl)
                    put("model", p.modelId)
                    put("auth", p.authType.id)
                    put("headers", p.customHeadersJson)
                    put("temp", p.temperature.toDouble())
                    put("maxTok", p.maxTokens)
                    put("jsonMode", p.useJsonResponseFormat)
                    put("updatedAt", p.updatedAtMs)
                },
            )
        }
        return arr.toString()
    }

    fun decode(raw: String): List<AiApiProfile> {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return emptyList()
        return runCatching {
            val arr = org.json.JSONArray(trimmed)
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val id = o.optString("id").trim().ifBlank { "profile_$i" }
                    add(
                        AiApiProfile(
                            id = id,
                            name = o.optString("name").trim().ifBlank { "Profil ${i + 1}" },
                            provider = AiProviderType.fromId(o.optString("provider")),
                            endpointUrl = o.optString("endpoint"),
                            modelId = o.optString("model"),
                            authType = AiAuthType.fromId(o.optString("auth", AiAuthType.BEARER.id)),
                            customHeadersJson = o.optString("headers"),
                            temperature = o.optDouble("temp", 0.4).toFloat().let { if (it.isFinite()) it.coerceIn(0f, 1.5f) else 0.4f },
                            maxTokens = o.optInt("maxTok", 1400).coerceIn(128, 8192),
                            useJsonResponseFormat = o.optBoolean("jsonMode", true),
                            updatedAtMs = o.optLong("updatedAt", 0L),
                        ),
                    )
                }
            }
        }.getOrDefault(emptyList())
    }
}

data class AiProviderConfig(
    val provider: AiProviderType = AiProviderType.OFFLINE_ONLY,
    val endpointUrl: String = "",
    val modelId: String = "",
    val autoFallback: Boolean = true,
    val lanConfig: LanServerConfig = LanServerConfig(),
    val microScoreMode: MicroScoreMode = MicroScoreMode.COMPACT_SCORE,
    val controlMode: AiControlMode = AiControlMode.ASSISTED,
    val authType: AiAuthType = AiAuthType.BEARER,
    val customHeadersJson: String = "",
    val temperature: Float = 0.4f,
    val maxTokens: Int = 1400,
    val useJsonResponseFormat: Boolean = true,
    val fallbackChain: List<AiFallbackNode> = emptyList(),
    val systemPromptOverride: String = "",
    val streamingEnabled: Boolean = true,
    val fallbackStrategy: AiFallbackStrategy = AiFallbackStrategy.ORDERED_CHAIN,
)

/**
 * Contexte musical compact envoyé à l'IA (aucune clé API, aucun buffer audio, aucune donnée perso).
 */
data class StudioAiContext(
    val bpm: Int,
    val swingPercent: Int,
    val kitId: String,
    val rootNote: Int,
    val scaleId: String,
    val bassPresetId: String,
    val synthPresetId: String,
    val patternLengthSteps: Int,
    val librarySamplesSummary: List<String> = emptyList(),
    val controlMode: AiControlMode = AiControlMode.ASSISTED,
)

/**
 * Actions typées et validables permettant à l'IA de piloter toute l'application
 * (batterie, basse, synthé, bibliothèque de samples, mastering, durée & live).
 */
sealed interface AiAction {
    val label: String

    data class SetTempo(val bpm: Int) : AiAction {
        override val label: String get() = "Tempo → $bpm BPM"
    }

    data class SetSwing(val swingPercent: Int) : AiAction {
        override val label: String get() = "Swing → $swingPercent%"
    }

    data class SetKit(val kit: DrumKitType) : AiAction {
        override val label: String get() = "Kit batterie → ${kit.id.uppercase()}"
    }

    data class SetBassPreset(val preset: BassPreset) : AiAction {
        override val label: String get() = "Basse → ${preset.label}"
    }

    data class SetSynthPreset(val preset: SynthPreset) : AiAction {
        override val label: String get() = "Synthé → ${preset.label}"
    }

    data class SetScale(val rootNote: Int, val scale: MusicalScale) : AiAction {
        override val label: String get() = "Gamme → ${scale.label}"
    }

    data class SetParameter(val paramId: String, val normalizedValue: Float, val prettyLabel: String) : AiAction {
        override val label: String get() = "$prettyLabel → ${(normalizedValue * 100).toInt()}%"
    }

    data class SetDrumStep(
        val padIndex: Int,
        val stepIndex: Int,
        val active: Boolean,
        val velocity: Float = 0.88f,
    ) : AiAction {
        override val label: String
            get() = "Pad ${padIndex + 1} pas ${stepIndex + 1} : ${if (active) "ON" else "OFF"}"
    }

    data class ClearTrack(val padIndex: Int) : AiAction {
        override val label: String get() = "Vider piste pad ${padIndex + 1}"
    }

    data class SetBassStep(
        val stepIndex: Int,
        val active: Boolean,
        val midiNote: Int = 36,
        val accent: Boolean = false,
        val slide: Boolean = false,
        val velocity: Float = 0.85f,
        val gateSteps: Float = 0.85f,
    ) : AiAction {
        override val label: String
            get() = "Basse pas ${stepIndex + 1} : ${if (active) "note $midiNote" else "OFF"}"
    }

    data class SetSynthStep(
        val stepIndex: Int,
        val active: Boolean,
        val chordDegree: Int = 0,
        val isChord: Boolean = true,
        val velocity: Float = 0.78f,
        val gateSteps: Float = 2.0f,
    ) : AiAction {
        override val label: String
            get() = "Synthé pas ${stepIndex + 1} : ${if (active) (if (isChord) "accord d°${chordDegree + 1}" else "note d°${chordDegree + 1}") else "OFF"}"
    }

    data class SetFxBypass(val bus: MixerBus, val fxType: FxType, val bypass: Boolean) : AiAction {
        override val label: String
            get() = "FX ${bus.label} ${fxType.label} : ${if (bypass) "OFF" else "ACTIF"}"
    }

    data class SetMixerVolume(val bus: MixerBus, val volume: Float) : AiAction {
        override val label: String
            get() = "Mixeur ${bus.label} : ${(volume * 100).toInt()}%"
    }

    data class AssignLibrarySample(
        val sampleId: String,
        val sampleName: String,
        val padIndex: Int,
    ) : AiAction {
        override val label: String
            get() = "Bibliothèque → Pad ${padIndex + 1} ($sampleName)"
    }

    data class SetTargetDuration(
        val durationSeconds: Int,
        val arrangementSummary: String = "",
    ) : AiAction {
        override val label: String
            get() = "Durée cible → ${durationSeconds}s ($arrangementSummary)".trimEnd(' ', '(', ')')
    }

    data class SetMasteringProfile(
        val profile: MasteringProfile,
    ) : AiAction {
        override val label: String
            get() = "Mastering → ${profile.label}"
    }

    data class TriggerLiveMacro(
        val macro: InstantLiveMacro,
    ) : AiAction {
        override val label: String
            get() = "Macro Live → ${macro.label}"
    }

    data class SetPatternLength(
        val lengthSteps: Int,
    ) : AiAction {
        override val label: String
            get() = "Longueur → ${lengthSteps} pas"
    }
}

data class AiPlanResult(
    val summary: String,
    val actions: List<AiAction>,
    val rejectedCount: Int = 0,
    val sourceLabel: String,
    val usedFallback: Boolean,
    val fallbackReason: String? = null,
    val inferenceLatencyMs: Long? = null,
    val errorMessage: String? = null,
    val scriptText: String = "",
    val suggestions: List<AiSuggestionChip> = emptyList(),
)

data class AiHistoryItem(
    val id: String,
    val prompt: String,
    val summary: String,
    val actionCount: Int,
    val sourceLabel: String,
    val usedFallback: Boolean,
    val applied: Boolean,
    val timestampMs: Long = System.currentTimeMillis(),
)

/**
 * Interface du moteur IA (remplaçable/testable).
 */
interface AiEngine {
    suspend fun generatePlan(
        prompt: String,
        context: StudioAiContext,
        config: AiProviderConfig,
    ): AiPlanResult
}
