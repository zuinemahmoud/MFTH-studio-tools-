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
    OPENAI_COMPAT("openai", "Compatible OpenAI (BYOK)", "En-tête Authorization: Bearer"),
    OFFLINE_ONLY("offline", "Local hors ligne uniquement", "Aucune requête réseau");

    companion object {
        fun fromId(id: String): AiProviderType = entries.firstOrNull { it.id == id } ?: FIREBASE_GEMINI
    }
}

data class AiProviderConfig(
    val provider: AiProviderType = AiProviderType.OFFLINE_ONLY,
    val endpointUrl: String = "",
    val modelId: String = "",
    val autoFallback: Boolean = true,
    val lanConfig: LanServerConfig = LanServerConfig(),
    val microScoreMode: MicroScoreMode = MicroScoreMode.COMPACT_SCORE,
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
)

/**
 * Actions typées et validables permettant à l'IA de piloter toute l'application.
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
