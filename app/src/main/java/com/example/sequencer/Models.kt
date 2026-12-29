package com.example.sequencer

import com.example.R

const val PADS_PER_BANK = 16
const val TOTAL_PADS = 32
const val MAX_PATTERNS_PER_PROJECT = 64
const val MIN_STEPS = 1
const val MAX_STEPS = 64
const val MIN_BPM = 40
const val MAX_BPM = 240

enum class DrumKitType(
    val id: String,
    val labelRes: Int,
    val isApproximation: Boolean = false,
) {
    TR_808("808", R.string.kit_808),
    TR_909("909", R.string.kit_909),
    LOFI("lofi", R.string.kit_lofi),
    TRAP("trap", R.string.kit_trap),
    TECHNO("techno", R.string.kit_techno),
    MOROCCAN("moroccan", R.string.kit_moroccan, isApproximation = true);

    companion object {
        fun fromId(id: String): DrumKitType = entries.firstOrNull { it.id == id } ?: TR_808
    }
}

enum class VelocityCurve(val id: String, val labelRes: Int) {
    LINEAR("linear", R.string.diag_vel_linear),
    SOFT("soft", R.string.diag_vel_soft),
    HARD("hard", R.string.diag_vel_hard),
    FIXED("fixed", R.string.diag_vel_fixed);

    fun apply(raw: Float): Float {
        val v = raw.coerceIn(0.05f, 1f)
        return when (this) {
            LINEAR -> v
            SOFT -> kotlin.math.sqrt(v)
            HARD -> v * v
            FIXED -> 1f
        }.coerceIn(0.05f, 1f)
    }

    companion object {
        fun fromId(id: String): VelocityCurve = entries.firstOrNull { it.id == id } ?: LINEAR
    }
}

enum class QuantizeAmount(val percent: Int, val label: String) {
    OFF(0, "Libre"),
    Q25(25, "25%"),
    Q50(50, "50%"),
    Q75(75, "75%"),
    Q100(100, "100%");

    companion object {
        fun fromPercent(percent: Int): QuantizeAmount =
            entries.firstOrNull { it.percent == percent } ?: Q100
    }
}

data class TimeSignature(
    val numerator: Int = 4,
    val denominator: Int = 4,
    val triplets: Boolean = false,
) {
    val safeNumerator: Int get() = numerator.coerceIn(1, 16)
    val safeDenominator: Int get() = when (denominator) {
        2, 4, 8, 16 -> denominator
        else -> 4
    }

    /**
     * Nombre de pas par temps (par défaut 4 doubles-croches pour /4, 3 triolets si triolets activés).
     * Pour 6/8 ou 12/8, chaque croche vaut 2 pas en grille standard.
     */
    val stepsPerBeat: Int
        get() = when {
            triplets -> 3
            safeDenominator == 8 -> 2
            safeDenominator == 16 -> 1
            safeDenominator == 2 -> 8
            else -> 4
        }

    /** Nombre de temps par mesure. */
    val beatsPerBar: Int get() = safeNumerator

    /** Nombre total de pas suggéré pour 1 mesure. */
    val defaultBarSteps: Int get() = (safeNumerator * stepsPerBeat).coerceIn(MIN_STEPS, MAX_STEPS)

    fun displayLabel(): String {
        val base = "$safeNumerator/$safeDenominator"
        return if (triplets) "$base (3)" else base
    }

    companion object {
        val PRESETS = listOf(
            TimeSignature(4, 4, false),
            TimeSignature(3, 4, false),
            TimeSignature(6, 8, false),
            TimeSignature(12, 8, false),
            TimeSignature(4, 4, true),
        )
    }
}

data class PadParams(
    val padIndex: Int,
    val name: String,
    val shortName: String,
    val volume: Float = 0.85f,
    val pan: Float = 0f,
    val pitchSemitones: Float = 0f,
    val pitchCents: Float = 0f,
    val trimStart: Float = 0f,
    val trimEnd: Float = 1f,
    val attackMs: Float = 1f,
    val holdMs: Float = 20f,
    val decayMs: Float = 450f,
    val filterCutoffHz: Float = 18000f,
    val filterResonance: Float = 0.1f,
    val drive: Float = 0f,
    val reverse: Boolean = false,
    val loop: Boolean = false,
    val chokeGroup: Int = 0, // 0 = aucun, 1..4 = groupe exclusif
    val sendA: Float = 0f,   // Écho stéréo synchronisé
    val sendB: Float = 0f,   // Salle (réverb courte)
    val muted: Boolean = false,
    val solo: Boolean = false,
    val customSampleId: String? = null,
) {
    /** Décalage total de hauteur en cents (demi-tons * 100 + cents fins). */
    val totalPitchCents: Float get() = pitchSemitones * 100f + pitchCents
}

data class PadTrimPreset(
    val id: String,
    val label: String,
    val start: Float,
    val end: Float,
)

val padTrimPresets: List<PadTrimPreset> = listOf(
    PadTrimPreset(id = "full", label = "Complet", start = 0f, end = 1f),
    PadTrimPreset(id = "attack", label = "Attaque", start = 0f, end = 0.45f),
    PadTrimPreset(id = "body", label = "Corps", start = 0.12f, end = 0.75f),
    PadTrimPreset(id = "tail", label = "Queue", start = 0.35f, end = 1f),
    PadTrimPreset(id = "tight", label = "Fin serré", start = 0f, end = 0.25f),
)

data class StepData(
    val index: Int,
    val active: Boolean = false,
    val velocity: Float = 0.85f,
    val probability: Float = 1f,
    val ratchet: Int = 1,          // 1 = normal, 2..8 = répétitions dans le pas
    val microOffset: Float = 0f,   // -0.45..+0.45 fraction de pas
    val pitchCents: Float = 0f,    // -2400..+2400 cents (micro-tonal / maqâms prêt!)
)

data class TrackData(
    val padIndex: Int,
    val lengthSteps: Int = 16,
    val steps: List<StepData> = List(MAX_STEPS) { StepData(index = it) },
) {
    val safeLength: Int get() = lengthSteps.coerceIn(MIN_STEPS, MAX_STEPS)
    fun stepAt(index: Int): StepData =
        steps.getOrNull(index) ?: StepData(index = index)
}

data class PatternData(
    val id: String,
    val name: String,
    val orderIndex: Int,
    val lengthSteps: Int = 16,
    val timeSignature: TimeSignature = TimeSignature(4, 4, false),
    val tracks: List<TrackData> = List(TOTAL_PADS) { TrackData(padIndex = it, lengthSteps = 16) },
) {
    val safeLength: Int get() = lengthSteps.coerceIn(MIN_STEPS, MAX_STEPS)
    fun track(padIndex: Int): TrackData =
        tracks.getOrNull(padIndex) ?: TrackData(padIndex = padIndex, lengthSteps = safeLength)
}

data class SongEntry(
    val id: String,
    val patternId: String,
    val orderIndex: Int,
    val repeats: Int = 1,
)

data class ProjectState(
    val id: String,
    val name: String,
    val bpm: Int = 120,
    val swingPercent: Int = 50,
    val masterGain: Float = 0.88f,
    val kitType: DrumKitType = DrumKitType.TR_808,
    val pads: List<PadParams> = defaultPadsForKit(DrumKitType.TR_808),
    val patterns: List<PatternData> = emptyList(),
    val activePatternId: String = "",
    val songChain: List<SongEntry> = emptyList(),
    val songMode: Boolean = false,
    // Phase 2 : Basse, Synthé, Mixeur, Effets, Macros & Automation
    val bassParams: com.example.instruments.BassParams = com.example.instruments.BassParams(),
    val bassPattern: com.example.instruments.BassPattern = com.example.instruments.createStarterBassPattern(),
    val synthParams: com.example.instruments.SynthParams = com.example.instruments.SynthParams(),
    val synthPattern: com.example.instruments.SynthPattern = com.example.instruments.createStarterSynthPattern(),
    val mixerChannels: List<com.example.fx.MixerChannel> = com.example.fx.defaultMixerChannels(),
    val fxRack: Map<com.example.fx.MixerBus, List<com.example.fx.FxSlot>> = com.example.fx.defaultFxRack(),
    val macros: List<com.example.fx.MacroSlot> = com.example.fx.defaultMacros(),
    val automationPoints: List<com.example.fx.AutomationPoint> = emptyList(),
    // Phase 6 : Scènes Live
    val liveScenes: List<com.example.live.LiveScene> = com.example.live.defaultLiveScenes(),
    val updatedAtMs: Long = System.currentTimeMillis(),
) {
    val activePattern: PatternData?
        get() = patterns.firstOrNull { it.id == activePatternId } ?: patterns.firstOrNull()
}

data class PadLabelSpec(
    val name: String,
    val shortName: String,
    val defaultDecayMs: Float = 450f,
    val defaultChoke: Int = 0,
    val defaultVolume: Float = 0.85f,
    val defaultPan: Float = 0f,
    val defaultSendB: Float = 0f,
)

fun padSpecsForKit(kit: DrumKitType): List<PadLabelSpec> = when (kit) {
    DrumKitType.MOROCCAN -> listOf(
        PadLabelSpec("Bendir", "BND", 520f, 0, 0.92f, 0f, 0.14f),
        PadLabelSpec("Darbouka Doum", "DUM", 460f, 0, 0.90f, -0.05f, 0.12f),
        PadLabelSpec("Darbouka Tek", "TEK", 180f, 0, 0.82f, 0.08f, 0.10f),
        PadLabelSpec("Darbouka Sak", "SAK", 140f, 0, 0.78f, -0.10f, 0.08f),
        PadLabelSpec("Qraqeb Fer", "QRQ", 160f, 1, 0.72f, 0.18f, 0.14f),
        PadLabelSpec("Qraqeb Ouvert", "QRO", 340f, 1, 0.68f, 0.22f, 0.18f),
        PadLabelSpec("Taarija Bas", "TRB", 300f, 0, 0.84f, -0.18f, 0.10f),
        PadLabelSpec("Taarija Sec", "TRS", 150f, 0, 0.78f, 0.15f, 0.10f),
        PadLabelSpec("Guembri Basse", "GMB", 680f, 2, 0.85f, 0f, 0.12f),
        PadLabelSpec("Clap Chaâbi", "CLM", 220f, 0, 0.80f, 0f, 0.18f),
        PadLabelSpec("Riq Jingle", "RIQ", 260f, 0, 0.68f, 0.25f, 0.16f),
        PadLabelSpec("Frame Rim", "FRM", 120f, 0, 0.75f, -0.22f, 0.10f),
        PadLabelSpec("Shaker Sable", "SHK", 170f, 0, 0.58f, -0.30f, 0.08f),
        PadLabelSpec("Cymbale Douce", "CYM", 900f, 0, 0.55f, 0.30f, 0.25f),
        PadLabelSpec("Pulse Bas", "PLS", 400f, 0, 0.72f, -0.10f, 0.15f),
        PadLabelSpec("Accent Métal", "ACT", 240f, 0, 0.70f, 0.12f, 0.20f),
    )
    else -> listOf(
        PadLabelSpec("Kick", "KCK", 520f, 0, 0.94f, 0f, 0f),
        PadLabelSpec("Snare", "SNR", 320f, 0, 0.86f, 0f, 0.08f),
        PadLabelSpec("Clap", "CLP", 280f, 0, 0.80f, 0.05f, 0.12f),
        PadLabelSpec("Rim", "RIM", 110f, 0, 0.74f, -0.15f, 0.06f),
        PadLabelSpec("Charley fermé", "CH", 110f, 1, 0.68f, 0.18f, 0.04f),
        PadLabelSpec("Charley ouvert", "OH", 420f, 1, 0.64f, 0.22f, 0.10f),
        PadLabelSpec("Tom grave", "TML", 420f, 0, 0.82f, -0.25f, 0.08f),
        PadLabelSpec("Tom aigu", "TMH", 340f, 0, 0.78f, 0.25f, 0.08f),
        PadLabelSpec("Sub 808", "SUB", 880f, 2, 0.88f, 0f, 0f),
        PadLabelSpec("Perc 1", "PC1", 220f, 0, 0.74f, -0.20f, 0.10f),
        PadLabelSpec("Perc 2", "PC2", 180f, 0, 0.72f, 0.20f, 0.10f),
        PadLabelSpec("Cowbell", "CWB", 260f, 0, 0.66f, 0.12f, 0.08f),
        PadLabelSpec("Shaker", "SHK", 160f, 0, 0.56f, -0.28f, 0.06f),
        PadLabelSpec("Crash", "CRS", 1100f, 0, 0.55f, 0.28f, 0.24f),
        PadLabelSpec("FX Hit", "FX1", 520f, 0, 0.70f, -0.12f, 0.22f),
        PadLabelSpec("Zap", "ZAP", 260f, 0, 0.68f, 0.12f, 0.16f),
    )
}

fun defaultPadsForKit(kit: DrumKitType): List<PadParams> {
    val bankA = padSpecsForKit(kit)
    return List(TOTAL_PADS) { index ->
        if (index < PADS_PER_BANK) {
            val s = bankA[index]
            PadParams(
                padIndex = index,
                name = s.name,
                shortName = s.shortName,
                volume = s.defaultVolume,
                pan = s.defaultPan,
                decayMs = s.defaultDecayMs,
                chokeGroup = s.defaultChoke,
                sendB = s.defaultSendB,
            )
        } else {
            val base = bankA[index - PADS_PER_BANK]
            PadParams(
                padIndex = index,
                name = "${base.name} B",
                shortName = "${base.shortName}2",
                volume = base.defaultVolume * 0.92f,
                pan = -base.defaultPan,
                pitchSemitones = if (index % 2 == 0) 3f else -4f,
                decayMs = (base.defaultDecayMs * 0.85f).coerceIn(60f, 2000f),
                chokeGroup = base.defaultChoke,
                drive = if (index in 16..19) 0.18f else 0f,
                sendA = if (index >= 28) 0.18f else 0f,
                sendB = base.defaultSendB,
            )
        }
    }
}
