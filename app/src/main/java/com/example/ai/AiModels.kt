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

data class AiProviderConfig(
    val provider: AiProviderType = AiProviderType.OFFLINE_ONLY,
    val endpointUrl: String = "",
    val modelId: String = "",
    val autoFallback: Boolean = true,
    val lanConfig: LanServerConfig = LanServerConfig(),
    val microScoreMode: MicroScoreMode = MicroScoreMode.COMPACT_SCORE,
    val controlMode: AiControlMode = AiControlMode.ASSISTED,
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
