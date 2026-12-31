package com.example.fx

/**
 * Bus de mixage principaux de PulseForge.
 */
enum class MixerBus(val id: String, val label: String) {
    DRUMS("drums", "Batterie"),
    BASS("bass", "Basse"),
    SYNTH("synth", "Synthé"),
    MASTER("master", "Master");

    companion object {
        fun fromId(id: String): MixerBus = entries.firstOrNull { it.id == id } ?: MASTER
    }
}

data class MixerChannel(
    val bus: MixerBus,
    val volume: Float = 0.88f,
    val pan: Float = 0f,
    val muted: Boolean = false,
    val solo: Boolean = false,
    val sendA: Float = 0.12f,
    val sendB: Float = 0.10f,
)

/**
 * Les 14 effets temps réel exigés par le cahier des charges.
 */
enum class FxType(
    val id: String,
    val label: String,
    val p1Label: String,
    val p2Label: String,
    val defaultP1: Float,
    val defaultP2: Float,
    val presets: List<Triple<String, Float, Float>>,
) {
    REVERB(
        "reverb", "Réverb", "Taille", "Amortissement", 0.52f, 0.35f,
        listOf(
            Triple("Pièce", 0.28f, 0.45f),
            Triple("Salle", 0.55f, 0.32f),
            Triple("Cathédrale", 0.88f, 0.18f),
        ),
    ),
    DELAY(
        "delay", "Delay sync", "Temps", "Feedback", 0.5f, 0.42f,
        listOf(
            Triple("Croche", 0.25f, 0.38f),
            Triple("Pointée", 0.5f, 0.48f),
            Triple("Dub", 0.75f, 0.68f),
        ),
    ),
    CHORUS(
        "chorus", "Chorus", "Vitesse", "Profondeur", 0.35f, 0.55f,
        listOf(
            Triple("Subtil", 0.22f, 0.32f),
            Triple("Large", 0.45f, 0.65f),
            Triple("Ensemble", 0.72f, 0.82f),
        ),
    ),
    FLANGER(
        "flanger", "Flanger", "Vitesse", "Résonance", 0.28f, 0.58f,
        listOf(
            Triple("Lent", 0.15f, 0.45f),
            Triple("Jet", 0.45f, 0.78f),
            Triple("Métal", 0.75f, 0.88f),
        ),
    ),
    PHASER(
        "phaser", "Phaser", "Vitesse", "Feedback", 0.32f, 0.48f,
        listOf(
            Triple("Doux", 0.20f, 0.30f),
            Triple("Funk", 0.55f, 0.58f),
            Triple("Cosmique", 0.82f, 0.80f),
        ),
    ),
    DISTORTION(
        "distortion", "Distorsion", "Gain", "Tonalité", 0.45f, 0.65f,
        listOf(
            Triple("Chaude", 0.28f, 0.52f),
            Triple("Crunch", 0.58f, 0.68f),
            Triple("Industriel", 0.90f, 0.82f),
        ),
    ),
    BITCRUSHER(
        "bitcrusher", "Bitcrusher", "Bits", "Réduc. éch.", 0.45f, 0.35f,
        listOf(
            Triple("Lo-Fi 12b", 0.25f, 0.20f),
            Triple("Arcade 8b", 0.55f, 0.48f),
            Triple("Extrême", 0.85f, 0.78f),
        ),
    ),
    COMPRESSOR(
        "compressor", "Compresseur", "Seuil", "Ratio", 0.48f, 0.52f,
        listOf(
            Triple("Colle", 0.32f, 0.30f),
            Triple("Punch", 0.55f, 0.62f),
            Triple("Écrasé", 0.80f, 0.88f),
        ),
    ),
    EQ3(
        "eq3", "EQ 3 bandes", "Graves", "Aigus", 0.55f, 0.58f,
        listOf(
            Triple("Neutre", 0.50f, 0.50f),
            Triple("Chaleur", 0.72f, 0.42f),
            Triple("Air", 0.44f, 0.78f),
        ),
    ),
    DJ_FILTER(
        "dj_filter", "Filtre DJ", "Position", "Résonance", 0.50f, 0.35f,
        listOf(
            Triple("Ouvert", 0.50f, 0.15f),
            Triple("Sous-marin", 0.22f, 0.48f),
            Triple("Radio", 0.78f, 0.42f),
        ),
    ),
    GATE(
        "gate", "Gate", "Seuil", "Déclin", 0.32f, 0.40f,
        listOf(
            Triple("Serré", 0.48f, 0.22f),
            Triple("Rythmique", 0.62f, 0.38f),
            Triple("Doux", 0.22f, 0.68f),
        ),
    ),
    SIDECHAIN(
        "sidechain", "Sidechain", "Profondeur", "Relâche", 0.65f, 0.42f,
        listOf(
            Triple("Subtil", 0.35f, 0.30f),
            Triple("House", 0.72f, 0.45f),
            Triple("Pompe", 0.94f, 0.68f),
        ),
    ),
    STUTTER(
        "stutter", "Stutter", "Division", "Maintien", 0.50f, 0.50f,
        listOf(
            Triple("1/8", 0.25f, 0.50f),
            Triple("1/16", 0.55f, 0.55f),
            Triple("Glitch", 0.85f, 0.72f),
        ),
    ),
    TAPE_STOP(
        "tape_stop", "Tape Stop", "Vitesse", "Frein", 0.50f, 0.50f,
        listOf(
            Triple("Court", 0.25f, 0.65f),
            Triple("Vinyle", 0.55f, 0.50f),
            Triple("Ralenti", 0.82f, 0.30f),
        ),
    );

    companion object {
        fun fromId(id: String): FxType = entries.firstOrNull { it.id == id } ?: REVERB
    }
}

data class FxSlot(
    val id: String,
    val type: FxType,
    val bypass: Boolean = true,
    val mix: Float = 0.4f,
    val p1: Float = type.defaultP1,
    val p2: Float = type.defaultP2,
    val presetIndex: Int = 0,
)

data class MacroSlot(
    val index: Int,
    val label: String = "Macro ${index + 1}",
    val targetParamId: String = "",
    val value: Float = 0.5f,
)

data class AutomationPoint(
    val stepIndex: Int,
    val paramId: String,
    val value: Float, // normalisé 0..1
)

fun defaultMixerChannels(): List<MixerChannel> = listOf(
    MixerChannel(MixerBus.DRUMS, volume = 0.92f, pan = 0f, sendA = 0.08f, sendB = 0.08f),
    MixerChannel(MixerBus.BASS, volume = 0.84f, pan = 0f, sendA = 0.04f, sendB = 0.04f),
    MixerChannel(MixerBus.SYNTH, volume = 0.74f, pan = 0f, sendA = 0.22f, sendB = 0.24f),
    MixerChannel(MixerBus.MASTER, volume = 0.88f, pan = 0f, sendA = 0f, sendB = 0f),
)

fun defaultFxRack(): Map<MixerBus, List<FxSlot>> = mapOf(
    MixerBus.DRUMS to listOf(
        FxSlot("fx_d_0", FxType.COMPRESSOR, bypass = true, mix = 0.55f),
        FxSlot("fx_d_1", FxType.DISTORTION, bypass = true, mix = 0.30f),
        FxSlot("fx_d_2", FxType.DJ_FILTER, bypass = true, mix = 1.0f),
        FxSlot("fx_d_3", FxType.BITCRUSHER, bypass = true, mix = 0.35f),
    ),
    MixerBus.BASS to listOf(
        FxSlot("fx_b_0", FxType.SIDECHAIN, bypass = false, mix = 0.55f, p1 = 0.55f, p2 = 0.38f),
        FxSlot("fx_b_1", FxType.DISTORTION, bypass = true, mix = 0.28f),
        FxSlot("fx_b_2", FxType.EQ3, bypass = true, mix = 1.0f),
        FxSlot("fx_b_3", FxType.CHORUS, bypass = true, mix = 0.25f),
    ),
    MixerBus.SYNTH to listOf(
        FxSlot("fx_s_0", FxType.CHORUS, bypass = false, mix = 0.32f, p1 = 0.32f, p2 = 0.45f),
        FxSlot("fx_s_1", FxType.DELAY, bypass = true, mix = 0.38f),
        FxSlot("fx_s_2", FxType.REVERB, bypass = false, mix = 0.30f, p1 = 0.52f, p2 = 0.36f),
        FxSlot("fx_s_3", FxType.SIDECHAIN, bypass = true, mix = 0.48f),
    ),
    MixerBus.MASTER to listOf(
        FxSlot("fx_m_0", FxType.EQ3, bypass = true, mix = 1.0f),
        FxSlot("fx_m_1", FxType.COMPRESSOR, bypass = true, mix = 0.40f),
        FxSlot("fx_m_2", FxType.STUTTER, bypass = true, mix = 1.0f),
        FxSlot("fx_m_3", FxType.TAPE_STOP, bypass = true, mix = 1.0f),
    ),
)

fun defaultMacros(): List<MacroSlot> = listOf(
    MacroSlot(0, "Filtre Basse", "bass.cutoff", 0.35f),
    MacroSlot(1, "Drive Basse", "bass.drive", 0.25f),
    MacroSlot(2, "Filtre Synth", "synth.cutoff", 0.55f),
    MacroSlot(3, "Unisson Synth", "synth.detune", 0.28f),
    MacroSlot(4, "Volume Batt.", "mixer.drums.volume", 0.78f),
    MacroSlot(5, "Volume Basse", "mixer.bass.volume", 0.70f),
    MacroSlot(6, "Volume Synth", "mixer.synth.volume", 0.62f),
    MacroSlot(7, "Master Gain", "master.gain", 0.74f),
)

data class SidechainQuickPreset(
    val id: String,
    val label: String,
    val bypass: Boolean,
    val mix: Float,
    val depth: Float,
    val release: Float,
)

val sidechainQuickPresets: List<SidechainQuickPreset> = listOf(
    SidechainQuickPreset(id = "off", label = "Off", bypass = true, mix = 0f, depth = 0f, release = 0.35f),
    SidechainQuickPreset(id = "subtle", label = "Subtil", bypass = false, mix = 0.22f, depth = 0.25f, release = 0.20f),
    SidechainQuickPreset(id = "soft", label = "Doux", bypass = false, mix = 0.38f, depth = 0.38f, release = 0.28f),
    SidechainQuickPreset(id = "club", label = "Club 4/4", bypass = false, mix = 0.78f, depth = 0.72f, release = 0.50f),
    SidechainQuickPreset(id = "french", label = "French Touch", bypass = false, mix = 0.88f, depth = 0.85f, release = 0.62f),
    SidechainQuickPreset(id = "trap", label = "Trap 808", bypass = false, mix = 0.65f, depth = 0.90f, release = 0.32f),
    SidechainQuickPreset(id = "extreme", label = "Extrême", bypass = false, mix = 1.0f, depth = 0.96f, release = 0.80f),
)

/**
 * Façonne l'enveloppe sidechain (0..1) avec le paramètre de relâche (0..1) :
 * - 0.0 = remontée rapide (curve x²)
 * - 0.5 = linéaire (enveloppe brute)
 * - 1.0 = pompage prolongé (curve 1 - (1-x)²)
 * Zéro allocation et borné dans [0, 1].
 */
fun shapeSidechainEnv(env: Float, releaseParam: Float): Float {
    val e = env.coerceIn(0f, 1f)
    val r = releaseParam.coerceIn(0f, 1f)
    return if (r <= 0.5f) {
        val t = r * 2f
        val fast = e * e
        fast + (e - fast) * t
    } else {
        val t = (r - 0.5f) * 2f
        val inv = 1f - e
        val slow = 1f - inv * inv
        e + (slow - e) * t
    }.coerceIn(0f, 1f)
}

/**
 * Gain résultant (0.05..1.0) pour la courbe visuelle de ducking sur une phase normalisée de temps (0..1).
 */
fun sidechainGainAtPhase(
    phaseInBeat: Float,
    depth: Float,
    release: Float,
    mix: Float,
    bypass: Boolean,
): Float {
    if (bypass) return 1f
    val p = phaseInBeat.coerceIn(0f, 1f)
    val attackPortion = 0.05f
    val baseEnv = if (p < attackPortion) {
        p / attackPortion
    } else {
        val decayT = (p - attackPortion) / (1f - attackPortion)
        kotlin.math.exp(-decayT * 3.8f)
    }
    val shaped = shapeSidechainEnv(baseEnv, release)
    val wetGain = (1f - shaped * depth.coerceIn(0f, 1f)).coerceIn(0.05f, 1f)
    val m = mix.coerceIn(0f, 1f)
    return (1f - m + m * wetGain).coerceIn(0.05f, 1f)
}

