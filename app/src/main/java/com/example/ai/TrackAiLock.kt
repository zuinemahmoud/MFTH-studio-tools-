package com.example.ai

import com.example.fx.MixerBus

/**
 * Verrouillage Manuel / Automatique par piste (Phase 4).
 * Quand une piste est verrouillée en « Manuel », l'IA ignore toute action ciblant cette piste
 * lors de l'application d'un plan (tout en laissant les autres pistes évoluer librement).
 */
enum class TrackAiLock(val id: String, val label: String, val shortLabel: String) {
    DRUMS("drums", "Batterie & Pads", "Drums"),
    BASS("bass", "Basse", "Basse"),
    SYNTH("synth", "Synthé", "Synthé"),
    MIXER("mixer", "Mixeur & FX", "Mix/FX");

    companion object {
        fun fromId(id: String?): TrackAiLock? =
            entries.firstOrNull { it.id.equals(id?.trim(), ignoreCase = true) }

        fun parseSet(raw: String): Set<TrackAiLock> {
            if (raw.isBlank()) return emptySet()
            return raw.split(',')
                .mapNotNull { fromId(it) }
                .toSet()
        }

        fun encodeSet(locks: Set<TrackAiLock>): String =
            locks.sortedBy { it.ordinal }.joinToString(",") { it.id }
    }
}

/**
 * Retourne la piste logique protégée par une [AiAction], ou `null` si l'action est globale.
 */
fun AiAction.targetTrackLock(): TrackAiLock? = when (this) {
    is AiAction.SetKit,
    is AiAction.SetDrumStep,
    is AiAction.ClearTrack,
    is AiAction.AssignLibrarySample -> TrackAiLock.DRUMS

    is AiAction.SetBassPreset,
    is AiAction.SetBassStep -> TrackAiLock.BASS

    is AiAction.SetSynthPreset,
    is AiAction.SetSynthStep -> TrackAiLock.SYNTH

    is AiAction.SetMixerVolume,
    is AiAction.SetMasteringProfile -> TrackAiLock.MIXER

    is AiAction.SetFxBypass -> when (bus) {
        MixerBus.DRUMS -> TrackAiLock.DRUMS
        MixerBus.BASS -> TrackAiLock.BASS
        MixerBus.SYNTH -> TrackAiLock.SYNTH
        MixerBus.MASTER -> TrackAiLock.MIXER
    }

    is AiAction.SetParameter -> when {
        paramId.startsWith("bass.") -> TrackAiLock.BASS
        paramId.startsWith("synth.") -> TrackAiLock.SYNTH
        paramId.startsWith("pad.") || paramId.startsWith("drums.") -> TrackAiLock.DRUMS
        paramId.startsWith("mixer.") || paramId.startsWith("fx.") || paramId.startsWith("master.") -> TrackAiLock.MIXER
        else -> null
    }

    is AiAction.SetTempo,
    is AiAction.SetSwing,
    is AiAction.SetScale,
    is AiAction.SetTargetDuration,
    is AiAction.SetPatternLength,
    is AiAction.TriggerLiveMacro -> null
}
