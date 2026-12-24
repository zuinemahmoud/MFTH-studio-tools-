package com.example.core.params

import com.example.fx.MixerBus
import com.example.sequencer.PadParams
import com.example.sequencer.ProjectState
import com.example.sequencer.TOTAL_PADS

/**
 * Définition stable d'un paramètre d'instrument, d'effet, de mixeur ou global.
 * Utilisée comme source de vérité unique pour l'UI, les Macros, l'automation, le MIDI et l'IA.
 */
data class ParameterDescriptor(
    val id: String,
    val label: String,
    val min: Float,
    val max: Float,
    val defaultValue: Float,
    val unit: String,
    val isBoolean: Boolean = false,
    val isInteger: Boolean = false,
) {
    fun normalize(value: Float): Float = ((value - min) / (max - min).coerceAtLeast(0.0001f)).coerceIn(0f, 1f)
    fun denormalize(norm: Float): Float = (min + norm.coerceIn(0f, 1f) * (max - min)).let {
        when {
            isBoolean -> if (it >= 0.5f) 1f else 0f
            isInteger -> kotlin.math.round(it)
            else -> it
        }
    }
}

object ParameterRegistry {
    const val MASTER_BPM = "master.bpm"
    const val MASTER_SWING = "master.swing"
    const val MASTER_GAIN = "master.gain"

    // Basse
    const val BASS_CUTOFF = "bass.cutoff"
    const val BASS_RES = "bass.resonance"
    const val BASS_DRIVE = "bass.drive"
    const val BASS_GLIDE = "bass.glide"
    const val BASS_SUB = "bass.sub"
    const val BASS_ENV_AMT = "bass.env_amt"
    const val BASS_LFO_AMT = "bass.lfo_amt"
    const val BASS_VOLUME = "bass.volume"

    // Synthé
    const val SYNTH_CUTOFF = "synth.cutoff"
    const val SYNTH_RES = "synth.resonance"
    const val SYNTH_DETUNE = "synth.detune"
    const val SYNTH_OSC_MIX = "synth.osc_mix"
    const val SYNTH_SUB = "synth.sub"
    const val SYNTH_NOISE = "synth.noise"
    const val SYNTH_LFO1_AMT = "synth.lfo1_amt"
    const val SYNTH_VOLUME = "synth.volume"

    fun padParamId(padIndex: Int, key: String): String = "pad.$padIndex.$key"
    fun mixerParamId(bus: MixerBus, key: String): String = "mixer.${bus.id}.$key"
    fun macroParamId(index: Int): String = "macro.$index"

    private val masterDescriptors: List<ParameterDescriptor> = listOf(
        ParameterDescriptor(MASTER_BPM, "Tempo", 40f, 240f, 120f, "BPM", isInteger = true),
        ParameterDescriptor(MASTER_SWING, "Swing", 50f, 75f, 50f, "%", isInteger = true),
        ParameterDescriptor(MASTER_GAIN, "Master Gain", 0f, 1.2f, 0.88f, "%"),
    )

    private val bassDescriptors: List<ParameterDescriptor> = listOf(
        ParameterDescriptor(BASS_CUTOFF, "Basse : Filtre", 60f, 10000f, 1400f, "Hz"),
        ParameterDescriptor(BASS_RES, "Basse : Résonance", 0f, 0.92f, 0.42f, "%"),
        ParameterDescriptor(BASS_DRIVE, "Basse : Drive", 0f, 1f, 0.25f, "%"),
        ParameterDescriptor(BASS_GLIDE, "Basse : Glide", 0f, 350f, 45f, "ms"),
        ParameterDescriptor(BASS_SUB, "Basse : Sub", 0f, 1f, 0.35f, "%"),
        ParameterDescriptor(BASS_ENV_AMT, "Basse : Env Filtre", 0f, 1f, 0.65f, "%"),
        ParameterDescriptor(BASS_LFO_AMT, "Basse : LFO", 0f, 1f, 0.08f, "%"),
        ParameterDescriptor(BASS_VOLUME, "Basse : Volume", 0f, 1.2f, 0.85f, "%"),
    )

    private val synthDescriptors: List<ParameterDescriptor> = listOf(
        ParameterDescriptor(SYNTH_CUTOFF, "Synthé : Filtre", 80f, 14000f, 3200f, "Hz"),
        ParameterDescriptor(SYNTH_RES, "Synthé : Résonance", 0f, 0.9f, 0.28f, "%"),
        ParameterDescriptor(SYNTH_DETUNE, "Synthé : Désaccord", 0f, 60f, 14f, "ct"),
        ParameterDescriptor(SYNTH_OSC_MIX, "Synthé : Mix Osc", 0f, 1f, 0.45f, "%"),
        ParameterDescriptor(SYNTH_SUB, "Synthé : Sub", 0f, 1f, 0.22f, "%"),
        ParameterDescriptor(SYNTH_NOISE, "Synthé : Bruit", 0f, 0.6f, 0.05f, "%"),
        ParameterDescriptor(SYNTH_LFO1_AMT, "Synthé : LFO 1", 0f, 1f, 0.12f, "%"),
        ParameterDescriptor(SYNTH_VOLUME, "Synthé : Volume", 0f, 1.2f, 0.78f, "%"),
    )

    private val mixerDescriptors: List<ParameterDescriptor> = MixerBus.entries.flatMap { bus ->
        listOf(
            ParameterDescriptor(mixerParamId(bus, "volume"), "${bus.label} : Volume", 0f, 1.2f, 0.85f, "%"),
            ParameterDescriptor(mixerParamId(bus, "pan"), "${bus.label} : Pan", -1f, 1f, 0f, ""),
            ParameterDescriptor(mixerParamId(bus, "send_a"), "${bus.label} : Écho (A)", 0f, 1f, 0.1f, "%"),
            ParameterDescriptor(mixerParamId(bus, "send_b"), "${bus.label} : Salle (B)", 0f, 1f, 0.1f, "%"),
        )
    }

    /** Liste des cibles assignables aux 8 Macros (compacte et explicite). */
    val macroAssignableTargets: List<ParameterDescriptor> by lazy {
        bassDescriptors + synthDescriptors + mixerDescriptors + listOf(
            ParameterDescriptor(MASTER_GAIN, "Master Gain", 0f, 1.2f, 0.88f, "%"),
            ParameterDescriptor(MASTER_SWING, "Swing", 50f, 75f, 50f, "%", isInteger = true),
        )
    }

    private fun padDescriptors(padIndex: Int): List<ParameterDescriptor> = listOf(
        ParameterDescriptor(padParamId(padIndex, "volume"), "Volume", 0f, 1.5f, 0.85f, "%"),
        ParameterDescriptor(padParamId(padIndex, "pan"), "Pan", -1f, 1f, 0f, ""),
        ParameterDescriptor(padParamId(padIndex, "pitch_semi"), "Hauteur", -24f, 24f, 0f, "st", isInteger = true),
        ParameterDescriptor(padParamId(padIndex, "pitch_cents"), "Hauteur fine", -100f, 100f, 0f, "ct", isInteger = true),
        ParameterDescriptor(padParamId(padIndex, "trim_start"), "Début", 0f, 0.95f, 0f, "%"),
        ParameterDescriptor(padParamId(padIndex, "trim_end"), "Fin", 0.05f, 1f, 1f, "%"),
        ParameterDescriptor(padParamId(padIndex, "attack_ms"), "Attaque", 0f, 250f, 1f, "ms"),
        ParameterDescriptor(padParamId(padIndex, "hold_ms"), "Maintien", 0f, 500f, 20f, "ms"),
        ParameterDescriptor(padParamId(padIndex, "decay_ms"), "Déclin", 20f, 2500f, 450f, "ms"),
        ParameterDescriptor(padParamId(padIndex, "filter_cutoff"), "Filtre", 80f, 18000f, 18000f, "Hz"),
        ParameterDescriptor(padParamId(padIndex, "filter_res"), "Résonance", 0f, 0.9f, 0.1f, ""),
        ParameterDescriptor(padParamId(padIndex, "drive"), "Drive", 0f, 1f, 0f, "%"),
        ParameterDescriptor(padParamId(padIndex, "send_a"), "Écho (A)", 0f, 1f, 0f, "%"),
        ParameterDescriptor(padParamId(padIndex, "send_b"), "Salle (B)", 0f, 1f, 0f, "%"),
        ParameterDescriptor(padParamId(padIndex, "choke_group"), "Choke", 0f, 4f, 0f, "", isInteger = true),
        ParameterDescriptor(padParamId(padIndex, "reverse"), "Inverser", 0f, 1f, 0f, "", isBoolean = true),
        ParameterDescriptor(padParamId(padIndex, "loop"), "Boucle", 0f, 1f, 0f, "", isBoolean = true),
        ParameterDescriptor(padParamId(padIndex, "muted"), "Mute", 0f, 1f, 0f, "", isBoolean = true),
        ParameterDescriptor(padParamId(padIndex, "solo"), "Solo", 0f, 1f, 0f, "", isBoolean = true),
    )

    val allDescriptors: Map<String, ParameterDescriptor> by lazy {
        buildMap {
            masterDescriptors.forEach { put(it.id, it) }
            bassDescriptors.forEach { put(it.id, it) }
            synthDescriptors.forEach { put(it.id, it) }
            mixerDescriptors.forEach { put(it.id, it) }
            for (p in 0 until TOTAL_PADS) {
                padDescriptors(p).forEach { put(it.id, it) }
            }
        }
    }

    fun get(id: String): ParameterDescriptor? = allDescriptors[id]

    fun clamp(id: String, value: Float): Float {
        val d = allDescriptors[id] ?: return value
        val c = value.coerceIn(d.min, d.max)
        return when {
            d.isBoolean -> if (c >= 0.5f) 1f else 0f
            d.isInteger -> kotlin.math.round(c)
            else -> c
        }
    }

    fun applyToPad(pad: PadParams, key: String, rawValue: Float): PadParams {
        val id = padParamId(pad.padIndex, key)
        val v = clamp(id, rawValue)
        return when (key) {
            "volume" -> pad.copy(volume = v)
            "pan" -> pad.copy(pan = v)
            "pitch_semi" -> pad.copy(pitchSemitones = v)
            "pitch_cents" -> pad.copy(pitchCents = v)
            "trim_start" -> pad.copy(trimStart = v.coerceAtMost(pad.trimEnd - 0.05f).coerceAtLeast(0f))
            "trim_end" -> pad.copy(trimEnd = v.coerceAtLeast(pad.trimStart + 0.05f).coerceAtMost(1f))
            "attack_ms" -> pad.copy(attackMs = v)
            "hold_ms" -> pad.copy(holdMs = v)
            "decay_ms" -> pad.copy(decayMs = v)
            "filter_cutoff" -> pad.copy(filterCutoffHz = v)
            "filter_res" -> pad.copy(filterResonance = v)
            "drive" -> pad.copy(drive = v)
            "send_a" -> pad.copy(sendA = v)
            "send_b" -> pad.copy(sendB = v)
            "choke_group" -> pad.copy(chokeGroup = v.toInt())
            "reverse" -> pad.copy(reverse = v >= 0.5f)
            "loop" -> pad.copy(loop = v >= 0.5f)
            "muted" -> pad.copy(muted = v >= 0.5f)
            "solo" -> pad.copy(solo = v >= 0.5f)
            else -> pad
        }
    }

    /**
     * Applique un paramètre normalisé (0..1) par son ID stable à tout le projet.
     * Utilisé par les 8 Macros, l'automation temps réel, le MIDI et l'IA.
     */
    fun applyNormalizedToProject(project: ProjectState, paramId: String, normValue: Float): ProjectState {
        val desc = get(paramId) ?: return project
        val value = desc.denormalize(normValue)
        return when (paramId) {
            MASTER_BPM -> project.copy(bpm = value.toInt())
            MASTER_SWING -> project.copy(swingPercent = value.toInt())
            MASTER_GAIN -> project.copy(
                masterGain = value,
                mixerChannels = project.mixerChannels.map {
                    if (it.bus == MixerBus.MASTER) it.copy(volume = value) else it
                },
            )
            BASS_CUTOFF -> project.copy(bassParams = project.bassParams.copy(cutoffHz = value))
            BASS_RES -> project.copy(bassParams = project.bassParams.copy(resonance = value))
            BASS_DRIVE -> project.copy(bassParams = project.bassParams.copy(drive = value))
            BASS_GLIDE -> project.copy(bassParams = project.bassParams.copy(glideMs = value))
            BASS_SUB -> project.copy(bassParams = project.bassParams.copy(subLevel = value))
            BASS_ENV_AMT -> project.copy(bassParams = project.bassParams.copy(filterEnvAmount = value))
            BASS_LFO_AMT -> project.copy(bassParams = project.bassParams.copy(lfoAmount = value))
            BASS_VOLUME -> project.copy(bassParams = project.bassParams.copy(volume = value))
            SYNTH_CUTOFF -> project.copy(synthParams = project.synthParams.copy(cutoffHz = value))
            SYNTH_RES -> project.copy(synthParams = project.synthParams.copy(resonance = value))
            SYNTH_DETUNE -> project.copy(synthParams = project.synthParams.copy(detuneCents = value))
            SYNTH_OSC_MIX -> project.copy(synthParams = project.synthParams.copy(oscMix = value))
            SYNTH_SUB -> project.copy(synthParams = project.synthParams.copy(subLevel = value))
            SYNTH_NOISE -> project.copy(synthParams = project.synthParams.copy(noiseLevel = value))
            SYNTH_LFO1_AMT -> project.copy(synthParams = project.synthParams.copy(lfo1Amount = value))
            SYNTH_VOLUME -> project.copy(synthParams = project.synthParams.copy(volume = value))
            else -> {
                if (paramId.startsWith("mixer.")) {
                    val parts = paramId.split('.')
                    if (parts.size == 3) {
                        val bus = MixerBus.fromId(parts[1])
                        val key = parts[2]
                        val updated = project.mixerChannels.map { ch ->
                            if (ch.bus == bus) {
                                when (key) {
                                    "volume" -> ch.copy(volume = value)
                                    "pan" -> ch.copy(pan = value)
                                    "send_a" -> ch.copy(sendA = value)
                                    "send_b" -> ch.copy(sendB = value)
                                    else -> ch
                                }
                            } else ch
                        }
                        return project.copy(mixerChannels = updated)
                    }
                }
                project
            }
        }
    }
}
