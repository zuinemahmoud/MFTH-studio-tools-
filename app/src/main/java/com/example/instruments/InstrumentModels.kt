package com.example.instruments

import com.example.music.MusicalScale
import com.example.sequencer.MAX_STEPS
import com.example.sequencer.MIN_STEPS

enum class WaveType(val id: String, val label: String) {
    SAW("saw", "Saw"),
    SQUARE("square", "Square"),
    TRIANGLE("triangle", "Tri"),
    SINE("sine", "Sine"),
    SUB("sub", "Sub");

    companion object {
        fun fromId(id: String): WaveType = entries.firstOrNull { it.id == id } ?: SAW
    }
}

enum class FilterMode(val id: String, val label: String) {
    LP("lp", "Passe-bas"),
    HP("hp", "Passe-haut"),
    BP("bp", "Passe-bande");

    companion object {
        fun fromId(id: String): FilterMode = entries.firstOrNull { it.id == id } ?: LP
    }
}

enum class ModSource(val id: String, val label: String) {
    NONE("none", "Aucune"),
    LFO1("lfo1", "LFO 1"),
    LFO2("lfo2", "LFO 2"),
    ENV2("env2", "Env 2"),
    VEL("vel", "Vélocité");

    companion object {
        fun fromId(id: String): ModSource = entries.firstOrNull { it.id == id } ?: NONE
    }
}

enum class ModDest(val id: String, val label: String) {
    NONE("none", "Aucune"),
    CUTOFF("cutoff", "Filtre"),
    PITCH("pitch", "Hauteur"),
    AMP("amp", "Volume"),
    DETUNE("detune", "Désaccord");

    companion object {
        fun fromId(id: String): ModDest = entries.firstOrNull { it.id == id } ?: NONE
    }
}

enum class ArpMode(val id: String, val label: String) {
    OFF("off", "Off"),
    UP("up", "Haut"),
    DOWN("down", "Bas"),
    UP_DOWN("up_down", "Aller-retour"),
    RANDOM("random", "Aléatoire");

    companion object {
        fun fromId(id: String): ArpMode = entries.firstOrNull { it.id == id } ?: OFF
    }
}

enum class BassInputMode(val id: String, val label: String) {
    STEPS("steps", "Grille"),
    PIANO_ROLL("roll", "Piano roll"),
    KEYBOARD("keys", "Clavier"),
}

enum class SynthInputMode(val id: String, val label: String) {
    KEYBOARD("keys", "Clavier"),
    CHORDS("chords", "Accords"),
    SCALE("scale", "Gamme"),
}

data class ModSlot(
    val source: ModSource = ModSource.NONE,
    val dest: ModDest = ModDest.NONE,
    val amount: Float = 0f, // -1f..1f
)

data class BassParams(
    val presetId: String = "acid",
    val wave: WaveType = WaveType.SAW,
    val subLevel: Float = 0.35f,
    val cutoffHz: Float = 1400f,
    val resonance: Float = 0.42f,
    val drive: Float = 0.25f,
    val glideMs: Float = 45f,
    val legato: Boolean = true,
    val ampAttackMs: Float = 4f,
    val ampDecayMs: Float = 260f,
    val ampSustain: Float = 0.45f,
    val ampReleaseMs: Float = 80f,
    val filterEnvAmount: Float = 0.65f,
    val filterDecayMs: Float = 210f,
    val lfoRateHz: Float = 2.0f,
    val lfoAmount: Float = 0.08f,
    val volume: Float = 0.85f,
    val scaleLock: Boolean = true,
    val rootNote: Int = 0, // 0=C .. 11=B
    val scale: MusicalScale = MusicalScale.MINOR,
)

data class BassStep(
    val index: Int,
    val active: Boolean = false,
    val midiNote: Int = 36,     // C2
    val centsOffset: Float = 0f,
    val velocity: Float = 0.85f,
    val accent: Boolean = false,
    val slide: Boolean = false,
    val gateSteps: Float = 0.8f,
)

data class BassPattern(
    val lengthSteps: Int = 16,
    val steps: List<BassStep> = List(MAX_STEPS) { BassStep(index = it) },
) {
    val safeLength: Int get() = lengthSteps.coerceIn(MIN_STEPS, MAX_STEPS)
    fun stepAt(i: Int): BassStep = steps.getOrNull(i) ?: BassStep(index = i)
}

enum class BassPreset(val id: String, val label: String) {
    SUB_808("808_sub", "808 Sub"),
    ACID("acid", "Acid"),
    REESE("reese", "Reese"),
    FUNK("funk", "Funk"),
    DEEP_HOUSE("deep_house", "Deep House"),
    PLUCK("pluck", "Pluck"),
    LOG_DRUM("log_drum", "Log Drum Amapiano"),
    DRILL_GLIDE("drill_glide", "Drill 808 Glide"),
    DONK("donk", "Donk Hardstyle"),
    SLAP_BASS("slap_bass", "Slap Bass Funk"),
    SYNTHWAVE_80S("synthwave_bass", "Synthwave 80s"),
    PHONK_DISTO("phonk_disto", "Phonk Raw 808"),
    DUB_SUB("dub_sub", "Dub Sub 40Hz"),
    GNAWA_GUEMBRI("gnawa_bass", "Guembri Gnawa"),
    NEURO_REESE("neuro_reese", "Neuro Reese"),
    ACOUSTIC_UPRIGHT("upright_bass", "Contrebasse Acoust."),
    ACID_RESO("acid_reso", "Acid 303 High Res"),
    INDUSTRIAL_SUB("industrial_sub", "Industrial Sub");

    fun params(currentRoot: Int = 0, currentScale: MusicalScale = MusicalScale.MINOR): BassParams = when (this) {
        SUB_808 -> BassParams(
            presetId = id, wave = WaveType.SINE, subLevel = 0.65f, cutoffHz = 360f, resonance = 0.1f,
            drive = 0.2f, glideMs = 65f, legato = true, ampAttackMs = 5f, ampDecayMs = 520f,
            ampSustain = 0.5f, ampReleaseMs = 180f, filterEnvAmount = 0.25f, filterDecayMs = 180f,
            lfoRateHz = 0.5f, lfoAmount = 0f, volume = 0.92f, rootNote = currentRoot, scale = currentScale,
        )
        ACID -> BassParams(
            presetId = id, wave = WaveType.SAW, subLevel = 0.2f, cutoffHz = 850f, resonance = 0.72f,
            drive = 0.42f, glideMs = 55f, legato = true, ampAttackMs = 2f, ampDecayMs = 240f,
            ampSustain = 0.3f, ampReleaseMs = 60f, filterEnvAmount = 0.85f, filterDecayMs = 170f,
            lfoRateHz = 1.5f, lfoAmount = 0.06f, volume = 0.84f, rootNote = currentRoot, scale = currentScale,
        )
        REESE -> BassParams(
            presetId = id, wave = WaveType.SAW, subLevel = 0.55f, cutoffHz = 950f, resonance = 0.28f,
            drive = 0.38f, glideMs = 90f, legato = true, ampAttackMs = 12f, ampDecayMs = 400f,
            ampSustain = 0.85f, ampReleaseMs = 180f, filterEnvAmount = 0.35f, filterDecayMs = 340f,
            lfoRateHz = 3.2f, lfoAmount = 0.25f, volume = 0.82f, rootNote = currentRoot, scale = currentScale,
        )
        FUNK -> BassParams(
            presetId = id, wave = WaveType.SQUARE, subLevel = 0.3f, cutoffHz = 1750f, resonance = 0.38f,
            drive = 0.16f, glideMs = 18f, legato = false, ampAttackMs = 2f, ampDecayMs = 190f,
            ampSustain = 0.35f, ampReleaseMs = 55f, filterEnvAmount = 0.62f, filterDecayMs = 135f,
            lfoRateHz = 2.5f, lfoAmount = 0.02f, volume = 0.86f, rootNote = currentRoot, scale = currentScale,
        )
        DEEP_HOUSE -> BassParams(
            presetId = id, wave = WaveType.TRIANGLE, subLevel = 0.55f, cutoffHz = 620f, resonance = 0.22f,
            drive = 0.14f, glideMs = 30f, legato = true, ampAttackMs = 6f, ampDecayMs = 280f,
            ampSustain = 0.6f, ampReleaseMs = 120f, filterEnvAmount = 0.45f, filterDecayMs = 200f,
            lfoRateHz = 1.0f, lfoAmount = 0.05f, volume = 0.88f, rootNote = currentRoot, scale = currentScale,
        )
        PLUCK -> BassParams(
            presetId = id, wave = WaveType.SAW, subLevel = 0.25f, cutoffHz = 520f, resonance = 0.32f,
            drive = 0.10f, glideMs = 10f, legato = false, ampAttackMs = 1f, ampDecayMs = 165f,
            ampSustain = 0.08f, ampReleaseMs = 95f, filterEnvAmount = 0.80f, filterDecayMs = 120f,
            lfoRateHz = 4.0f, lfoAmount = 0f, volume = 0.86f, rootNote = currentRoot, scale = currentScale,
        )
        LOG_DRUM -> BassParams(
            presetId = id, wave = WaveType.TRIANGLE, subLevel = 0.70f, cutoffHz = 480f, resonance = 0.15f,
            drive = 0.22f, glideMs = 25f, legato = true, ampAttackMs = 2f, ampDecayMs = 380f,
            ampSustain = 0.12f, ampReleaseMs = 90f, filterEnvAmount = 0.65f, filterDecayMs = 140f,
            lfoRateHz = 1.0f, lfoAmount = 0.02f, volume = 0.94f, rootNote = currentRoot, scale = currentScale,
        )
        DRILL_GLIDE -> BassParams(
            presetId = id, wave = WaveType.SINE, subLevel = 0.80f, cutoffHz = 520f, resonance = 0.12f,
            drive = 0.45f, glideMs = 120f, legato = true, ampAttackMs = 4f, ampDecayMs = 600f,
            ampSustain = 0.65f, ampReleaseMs = 220f, filterEnvAmount = 0.35f, filterDecayMs = 220f,
            lfoRateHz = 0.4f, lfoAmount = 0f, volume = 0.90f, rootNote = currentRoot, scale = currentScale,
        )
        DONK -> BassParams(
            presetId = id, wave = WaveType.SQUARE, subLevel = 0.40f, cutoffHz = 1450f, resonance = 0.58f,
            drive = 0.35f, glideMs = 8f, legato = false, ampAttackMs = 1f, ampDecayMs = 150f,
            ampSustain = 0.05f, ampReleaseMs = 70f, filterEnvAmount = 0.92f, filterDecayMs = 90f,
            lfoRateHz = 1.0f, lfoAmount = 0f, volume = 0.88f, rootNote = currentRoot, scale = currentScale,
        )
        SLAP_BASS -> BassParams(
            presetId = id, wave = WaveType.SAW, subLevel = 0.30f, cutoffHz = 2200f, resonance = 0.42f,
            drive = 0.25f, glideMs = 15f, legato = false, ampAttackMs = 2f, ampDecayMs = 210f,
            ampSustain = 0.20f, ampReleaseMs = 85f, filterEnvAmount = 0.75f, filterDecayMs = 110f,
            lfoRateHz = 2.0f, lfoAmount = 0.01f, volume = 0.86f, rootNote = currentRoot, scale = currentScale,
        )
        SYNTHWAVE_80S -> BassParams(
            presetId = id, wave = WaveType.SAW, subLevel = 0.45f, cutoffHz = 1200f, resonance = 0.35f,
            drive = 0.28f, glideMs = 20f, legato = false, ampAttackMs = 3f, ampDecayMs = 280f,
            ampSustain = 0.45f, ampReleaseMs = 120f, filterEnvAmount = 0.60f, filterDecayMs = 190f,
            lfoRateHz = 1.2f, lfoAmount = 0.04f, volume = 0.84f, rootNote = currentRoot, scale = currentScale,
        )
        PHONK_DISTO -> BassParams(
            presetId = id, wave = WaveType.SAW, subLevel = 0.70f, cutoffHz = 780f, resonance = 0.45f,
            drive = 0.65f, glideMs = 80f, legato = true, ampAttackMs = 3f, ampDecayMs = 480f,
            ampSustain = 0.50f, ampReleaseMs = 160f, filterEnvAmount = 0.50f, filterDecayMs = 200f,
            lfoRateHz = 0.8f, lfoAmount = 0f, volume = 0.85f, rootNote = currentRoot, scale = currentScale,
        )
        DUB_SUB -> BassParams(
            presetId = id, wave = WaveType.SINE, subLevel = 0.90f, cutoffHz = 240f, resonance = 0.08f,
            drive = 0.10f, glideMs = 40f, legato = true, ampAttackMs = 8f, ampDecayMs = 650f,
            ampSustain = 0.80f, ampReleaseMs = 260f, filterEnvAmount = 0.15f, filterDecayMs = 260f,
            lfoRateHz = 0.5f, lfoAmount = 0f, volume = 0.92f, rootNote = currentRoot, scale = currentScale,
        )
        GNAWA_GUEMBRI -> BassParams(
            presetId = id, wave = WaveType.TRIANGLE, subLevel = 0.50f, cutoffHz = 820f, resonance = 0.30f,
            drive = 0.30f, glideMs = 35f, legato = true, ampAttackMs = 2f, ampDecayMs = 340f,
            ampSustain = 0.25f, ampReleaseMs = 120f, filterEnvAmount = 0.70f, filterDecayMs = 160f,
            lfoRateHz = 1.4f, lfoAmount = 0.03f, volume = 0.88f, rootNote = currentRoot, scale = currentScale,
        )
        NEURO_REESE -> BassParams(
            presetId = id, wave = WaveType.SAW, subLevel = 0.60f, cutoffHz = 1100f, resonance = 0.52f,
            drive = 0.48f, glideMs = 95f, legato = true, ampAttackMs = 10f, ampDecayMs = 420f,
            ampSustain = 0.80f, ampReleaseMs = 190f, filterEnvAmount = 0.45f, filterDecayMs = 320f,
            lfoRateHz = 5.2f, lfoAmount = 0.35f, volume = 0.82f, rootNote = currentRoot, scale = currentScale,
        )
        ACOUSTIC_UPRIGHT -> BassParams(
            presetId = id, wave = WaveType.TRIANGLE, subLevel = 0.35f, cutoffHz = 650f, resonance = 0.18f,
            drive = 0.08f, glideMs = 12f, legato = false, ampAttackMs = 4f, ampDecayMs = 320f,
            ampSustain = 0.30f, ampReleaseMs = 160f, filterEnvAmount = 0.45f, filterDecayMs = 180f,
            lfoRateHz = 1.0f, lfoAmount = 0.01f, volume = 0.88f, rootNote = currentRoot, scale = currentScale,
        )
        ACID_RESO -> BassParams(
            presetId = id, wave = WaveType.SAW, subLevel = 0.15f, cutoffHz = 1200f, resonance = 0.88f,
            drive = 0.55f, glideMs = 60f, legato = true, ampAttackMs = 2f, ampDecayMs = 200f,
            ampSustain = 0.25f, ampReleaseMs = 60f, filterEnvAmount = 0.95f, filterDecayMs = 150f,
            lfoRateHz = 2.0f, lfoAmount = 0.08f, volume = 0.82f, rootNote = currentRoot, scale = currentScale,
        )
        INDUSTRIAL_SUB -> BassParams(
            presetId = id, wave = WaveType.SQUARE, subLevel = 0.75f, cutoffHz = 720f, resonance = 0.40f,
            drive = 0.58f, glideMs = 50f, legato = true, ampAttackMs = 6f, ampDecayMs = 450f,
            ampSustain = 0.65f, ampReleaseMs = 180f, filterEnvAmount = 0.55f, filterDecayMs = 220f,
            lfoRateHz = 0.8f, lfoAmount = 0.05f, volume = 0.84f, rootNote = currentRoot, scale = currentScale,
        )
    }

    companion object {
        fun fromId(id: String): BassPreset = entries.firstOrNull { it.id == id } ?: ACID
    }
}

data class SynthParams(
    val presetId: String = "lead",
    val osc1Wave: WaveType = WaveType.SAW,
    val osc2Wave: WaveType = WaveType.SQUARE,
    val oscMix: Float = 0.45f,    // 0 = osc1, 1 = osc2
    val osc2Semi: Int = 7,        // intervalle osc2
    val subLevel: Float = 0.22f,
    val noiseLevel: Float = 0.05f,
    val unisonVoices: Int = 2,    // 1..3
    val detuneCents: Float = 14f, // 0..60 cents
    val filterMode: FilterMode = FilterMode.LP,
    val cutoffHz: Float = 3200f,
    val resonance: Float = 0.28f,
    // Enveloppe 1 (Ampli)
    val env1AttackMs: Float = 8f,
    val env1DecayMs: Float = 260f,
    val env1Sustain: Float = 0.65f,
    val env1ReleaseMs: Float = 280f,
    // Enveloppe 2 (Filtre / Mod)
    val env2AttackMs: Float = 12f,
    val env2DecayMs: Float = 300f,
    val env2Sustain: Float = 0.25f,
    val env2ReleaseMs: Float = 260f,
    val env2FilterAmt: Float = 0.45f,
    // 2 LFO synchronisables
    val lfo1SyncDiv: Float = 1f,  // multiples de temps (0.25, 0.5, 1, 2, 4)
    val lfo1Amount: Float = 0.12f,
    val lfo2SyncDiv: Float = 0.5f,
    val lfo2Amount: Float = 0.08f,
    // Matrice de modulation (3 emplacements)
    val modSlots: List<ModSlot> = listOf(
        ModSlot(ModSource.LFO1, ModDest.CUTOFF, 0.18f),
        ModSlot(ModSource.ENV2, ModDest.CUTOFF, 0.45f),
        ModSlot(ModSource.LFO2, ModDest.PITCH, 0.04f),
    ),
    val arpMode: ArpMode = ArpMode.OFF,
    val arpRateDiv: Int = 2, // 1 = temps, 2 = croche, 4 = double-croche
    val holdEnabled: Boolean = false,
    val volume: Float = 0.78f,
    val rootNote: Int = 0,
    val scale: MusicalScale = MusicalScale.MINOR,
)

data class SynthStep(
    val index: Int,
    val active: Boolean = false,
    val chordDegree: Int = 0,
    val isChord: Boolean = true,
    val velocity: Float = 0.78f,
    val gateSteps: Float = 2.0f,
)

data class SynthPattern(
    val lengthSteps: Int = 16,
    val steps: List<SynthStep> = List(MAX_STEPS) { SynthStep(index = it) },
) {
    val safeLength: Int get() = lengthSteps.coerceIn(MIN_STEPS, MAX_STEPS)
    fun stepAt(i: Int): SynthStep = steps.getOrNull(i) ?: SynthStep(index = i)
}

enum class SynthPreset(val id: String, val label: String) {
    LEAD("lead", "Lead"),
    PAD("pad", "Pad"),
    KEYS("keys", "Keys"),
    PLUCK("pluck", "Pluck"),
    BRASS("brass", "Brass"),
    AMBIANCE("ambiance", "Ambiance"),
    RHODES("rhodes", "Rhodes Vintage"),
    SUPERSAW("supersaw", "Supersaw EDM"),
    KALIMBA("kalimba", "Kalimba & Bell"),
    FLUTE_ORIENTAL("flute", "Flûte Orientale"),
    ORGAN_HOUSE("organ_house", "Orgue House 90s"),
    STRINGS_WARM("strings", "Cordes Analog."),
    RETRO_8BIT("chiptune", "Chiptune 8-Bit"),
    VOX_CHOIR("vox", "Choeur Synth."),
    BELLS_CELESTE("bells", "Cloches Célestes"),
    G_FUNK_WHISTLE("gfunk", "G-Funk Whistle"),
    TRANCE_ARP("trance_arp", "Arpège Trance"),
    ACID_LEAD("acid_lead", "Acid Lead 303");

    fun params(currentRoot: Int = 0, currentScale: MusicalScale = MusicalScale.MINOR): SynthParams = when (this) {
        LEAD -> SynthParams(
            presetId = id, osc1Wave = WaveType.SAW, osc2Wave = WaveType.SQUARE, oscMix = 0.4f, osc2Semi = 0,
            subLevel = 0.25f, noiseLevel = 0.03f, unisonVoices = 2, detuneCents = 16f, filterMode = FilterMode.LP,
            cutoffHz = 4200f, resonance = 0.34f, env1AttackMs = 5f, env1DecayMs = 220f, env1Sustain = 0.72f,
            env1ReleaseMs = 190f, env2FilterAmt = 0.48f, volume = 0.72f, rootNote = currentRoot, scale = currentScale,
        )
        PAD -> SynthParams(
            presetId = id, osc1Wave = WaveType.SAW, osc2Wave = WaveType.TRIANGLE, oscMix = 0.55f, osc2Semi = 12,
            subLevel = 0.2f, noiseLevel = 0.06f, unisonVoices = 3, detuneCents = 24f, filterMode = FilterMode.LP,
            cutoffHz = 1600f, resonance = 0.2f, env1AttackMs = 360f, env1DecayMs = 450f, env1Sustain = 0.78f,
            env1ReleaseMs = 680f, env2FilterAmt = 0.3f, lfo1SyncDiv = 2f, lfo1Amount = 0.22f, volume = 0.68f,
            rootNote = currentRoot, scale = currentScale,
        )
        KEYS -> SynthParams(
            presetId = id, osc1Wave = WaveType.TRIANGLE, osc2Wave = WaveType.SINE, oscMix = 0.5f, osc2Semi = 12,
            subLevel = 0.1f, noiseLevel = 0.02f, unisonVoices = 1, detuneCents = 6f, filterMode = FilterMode.LP,
            cutoffHz = 2800f, resonance = 0.16f, env1AttackMs = 4f, env1DecayMs = 380f, env1Sustain = 0.35f,
            env1ReleaseMs = 320f, env2FilterAmt = 0.35f, volume = 0.78f, rootNote = currentRoot, scale = currentScale,
        )
        PLUCK -> SynthParams(
            presetId = id, osc1Wave = WaveType.SAW, osc2Wave = WaveType.TRIANGLE, oscMix = 0.35f, osc2Semi = 7,
            subLevel = 0.15f, noiseLevel = 0.08f, unisonVoices = 2, detuneCents = 10f, filterMode = FilterMode.LP,
            cutoffHz = 950f, resonance = 0.3f, env1AttackMs = 2f, env1DecayMs = 175f, env1Sustain = 0.05f,
            env1ReleaseMs = 140f, env2DecayMs = 140f, env2FilterAmt = 0.78f, volume = 0.78f,
            rootNote = currentRoot, scale = currentScale,
        )
        BRASS -> SynthParams(
            presetId = id, osc1Wave = WaveType.SAW, osc2Wave = WaveType.SAW, oscMix = 0.5f, osc2Semi = 0,
            subLevel = 0.28f, noiseLevel = 0.04f, unisonVoices = 3, detuneCents = 18f, filterMode = FilterMode.LP,
            cutoffHz = 1200f, resonance = 0.26f, env1AttackMs = 45f, env1DecayMs = 260f, env1Sustain = 0.78f,
            env1ReleaseMs = 220f, env2AttackMs = 65f, env2DecayMs = 320f, env2FilterAmt = 0.72f, volume = 0.70f,
            rootNote = currentRoot, scale = currentScale,
        )
        AMBIANCE -> SynthParams(
            presetId = id, osc1Wave = WaveType.TRIANGLE, osc2Wave = WaveType.SINE, oscMix = 0.6f, osc2Semi = 7,
            subLevel = 0.12f, noiseLevel = 0.16f, unisonVoices = 3, detuneCents = 32f, filterMode = FilterMode.BP,
            cutoffHz = 1350f, resonance = 0.42f, env1AttackMs = 520f, env1DecayMs = 700f, env1Sustain = 0.8f,
            env1ReleaseMs = 950f, env2FilterAmt = 0.28f, lfo1SyncDiv = 4f, lfo1Amount = 0.3f, volume = 0.66f,
            rootNote = currentRoot, scale = currentScale,
        )
        RHODES -> SynthParams(
            presetId = id, osc1Wave = WaveType.TRIANGLE, osc2Wave = WaveType.SINE, oscMix = 0.55f, osc2Semi = 12,
            subLevel = 0.15f, noiseLevel = 0.02f, unisonVoices = 2, detuneCents = 8f, filterMode = FilterMode.LP,
            cutoffHz = 2400f, resonance = 0.18f, env1AttackMs = 3f, env1DecayMs = 420f, env1Sustain = 0.40f,
            env1ReleaseMs = 350f, env2FilterAmt = 0.42f, volume = 0.80f, rootNote = currentRoot, scale = currentScale,
        )
        SUPERSAW -> SynthParams(
            presetId = id, osc1Wave = WaveType.SAW, osc2Wave = WaveType.SAW, oscMix = 0.5f, osc2Semi = 0,
            subLevel = 0.35f, noiseLevel = 0.04f, unisonVoices = 3, detuneCents = 36f, filterMode = FilterMode.LP,
            cutoffHz = 4800f, resonance = 0.32f, env1AttackMs = 6f, env1DecayMs = 320f, env1Sustain = 0.85f,
            env1ReleaseMs = 240f, env2FilterAmt = 0.55f, volume = 0.70f, rootNote = currentRoot, scale = currentScale,
        )
        KALIMBA -> SynthParams(
            presetId = id, osc1Wave = WaveType.SINE, osc2Wave = WaveType.TRIANGLE, oscMix = 0.4f, osc2Semi = 19,
            subLevel = 0.08f, noiseLevel = 0.01f, unisonVoices = 1, detuneCents = 4f, filterMode = FilterMode.LP,
            cutoffHz = 3600f, resonance = 0.22f, env1AttackMs = 1f, env1DecayMs = 220f, env1Sustain = 0.04f,
            env1ReleaseMs = 140f, env2FilterAmt = 0.65f, volume = 0.82f, rootNote = currentRoot, scale = currentScale,
        )
        FLUTE_ORIENTAL -> SynthParams(
            presetId = id, osc1Wave = WaveType.TRIANGLE, osc2Wave = WaveType.SINE, oscMix = 0.5f, osc2Semi = 0,
            subLevel = 0.05f, noiseLevel = 0.14f, unisonVoices = 2, detuneCents = 12f, filterMode = FilterMode.BP,
            cutoffHz = 2100f, resonance = 0.38f, env1AttackMs = 35f, env1DecayMs = 280f, env1Sustain = 0.75f,
            env1ReleaseMs = 220f, env2FilterAmt = 0.35f, lfo1SyncDiv = 0.5f, lfo1Amount = 0.15f, volume = 0.74f,
            rootNote = currentRoot, scale = currentScale,
        )
        ORGAN_HOUSE -> SynthParams(
            presetId = id, osc1Wave = WaveType.SQUARE, osc2Wave = WaveType.SINE, oscMix = 0.45f, osc2Semi = 12,
            subLevel = 0.20f, noiseLevel = 0.03f, unisonVoices = 2, detuneCents = 8f, filterMode = FilterMode.LP,
            cutoffHz = 3800f, resonance = 0.24f, env1AttackMs = 2f, env1DecayMs = 260f, env1Sustain = 0.55f,
            env1ReleaseMs = 180f, env2FilterAmt = 0.45f, volume = 0.76f, rootNote = currentRoot, scale = currentScale,
        )
        STRINGS_WARM -> SynthParams(
            presetId = id, osc1Wave = WaveType.SAW, osc2Wave = WaveType.SAW, oscMix = 0.5f, osc2Semi = 7,
            subLevel = 0.18f, noiseLevel = 0.04f, unisonVoices = 3, detuneCents = 22f, filterMode = FilterMode.LP,
            cutoffHz = 2200f, resonance = 0.25f, env1AttackMs = 220f, env1DecayMs = 450f, env1Sustain = 0.82f,
            env1ReleaseMs = 540f, env2FilterAmt = 0.38f, volume = 0.72f, rootNote = currentRoot, scale = currentScale,
        )
        RETRO_8BIT -> SynthParams(
            presetId = id, osc1Wave = WaveType.SQUARE, osc2Wave = WaveType.TRIANGLE, oscMix = 0.7f, osc2Semi = 12,
            subLevel = 0f, noiseLevel = 0.08f, unisonVoices = 1, detuneCents = 0f, filterMode = FilterMode.LP,
            cutoffHz = 5200f, resonance = 0.10f, env1AttackMs = 1f, env1DecayMs = 140f, env1Sustain = 0.65f,
            env1ReleaseMs = 80f, env2FilterAmt = 0.20f, volume = 0.80f, rootNote = currentRoot, scale = currentScale,
        )
        VOX_CHOIR -> SynthParams(
            presetId = id, osc1Wave = WaveType.SAW, osc2Wave = WaveType.TRIANGLE, oscMix = 0.5f, osc2Semi = 0,
            subLevel = 0.12f, noiseLevel = 0.08f, unisonVoices = 3, detuneCents = 20f, filterMode = FilterMode.BP,
            cutoffHz = 1750f, resonance = 0.55f, env1AttackMs = 180f, env1DecayMs = 380f, env1Sustain = 0.78f,
            env1ReleaseMs = 480f, env2FilterAmt = 0.30f, volume = 0.70f, rootNote = currentRoot, scale = currentScale,
        )
        BELLS_CELESTE -> SynthParams(
            presetId = id, osc1Wave = WaveType.SINE, osc2Wave = WaveType.SINE, oscMix = 0.45f, osc2Semi = 19,
            subLevel = 0.05f, noiseLevel = 0.02f, unisonVoices = 2, detuneCents = 14f, filterMode = FilterMode.LP,
            cutoffHz = 4200f, resonance = 0.28f, env1AttackMs = 2f, env1DecayMs = 520f, env1Sustain = 0.10f,
            env1ReleaseMs = 460f, env2FilterAmt = 0.55f, volume = 0.76f, rootNote = currentRoot, scale = currentScale,
        )
        G_FUNK_WHISTLE -> SynthParams(
            presetId = id, osc1Wave = WaveType.SINE, osc2Wave = WaveType.TRIANGLE, oscMix = 0.35f, osc2Semi = 12,
            subLevel = 0f, noiseLevel = 0.02f, unisonVoices = 1, detuneCents = 4f, filterMode = FilterMode.LP,
            cutoffHz = 6200f, resonance = 0.20f, env1AttackMs = 15f, env1DecayMs = 280f, env1Sustain = 0.88f,
            env1ReleaseMs = 210f, env2FilterAmt = 0.25f, lfo1SyncDiv = 0.5f, lfo1Amount = 0.06f, volume = 0.76f,
            rootNote = currentRoot, scale = currentScale,
        )
        TRANCE_ARP -> SynthParams(
            presetId = id, osc1Wave = WaveType.SAW, osc2Wave = WaveType.SQUARE, oscMix = 0.4f, osc2Semi = 7,
            subLevel = 0.22f, noiseLevel = 0.03f, unisonVoices = 2, detuneCents = 18f, filterMode = FilterMode.LP,
            cutoffHz = 3400f, resonance = 0.45f, env1AttackMs = 2f, env1DecayMs = 160f, env1Sustain = 0.20f,
            env1ReleaseMs = 120f, env2FilterAmt = 0.78f, arpMode = ArpMode.UP, arpRateDiv = 4, volume = 0.74f,
            rootNote = currentRoot, scale = currentScale,
        )
        ACID_LEAD -> SynthParams(
            presetId = id, osc1Wave = WaveType.SAW, osc2Wave = WaveType.SQUARE, oscMix = 0.5f, osc2Semi = 0,
            subLevel = 0.15f, noiseLevel = 0.02f, unisonVoices = 1, detuneCents = 6f, filterMode = FilterMode.LP,
            cutoffHz = 2800f, resonance = 0.75f, env1AttackMs = 2f, env1DecayMs = 220f, env1Sustain = 0.30f,
            env1ReleaseMs = 140f, env2FilterAmt = 0.85f, volume = 0.76f, rootNote = currentRoot, scale = currentScale,
        )
    }

    companion object {
        fun fromId(id: String): SynthPreset = entries.firstOrNull { it.id == id } ?: LEAD
    }
}

fun createStarterBassPattern(): BassPattern {
    val steps = MutableList(MAX_STEPS) { BassStep(index = it) }
    val notes = listOf(
        0 to Triple(36, true, false),   // C2 accent
        3 to Triple(36, false, false),
        6 to Triple(39, false, true),   // D#2 slide
        8 to Triple(41, true, false),   // F2 accent
        11 to Triple(39, false, false),
        14 to Triple(34, false, true),  // A#1 slide
    )
    notes.forEach { (idx, spec) ->
        steps[idx] = BassStep(
            index = idx,
            active = true,
            midiNote = spec.first,
            velocity = if (spec.second) 0.95f else 0.78f,
            accent = spec.second,
            slide = spec.third,
            gateSteps = if (spec.third) 1.35f else 0.85f,
        )
    }
    return BassPattern(lengthSteps = 16, steps = steps)
}

fun createStarterSynthPattern(): SynthPattern {
    val steps = MutableList(MAX_STEPS) { SynthStep(index = it) }
    steps[0] = SynthStep(index = 0, active = true, chordDegree = 0, isChord = true, velocity = 0.72f, gateSteps = 4f)
    steps[8] = SynthStep(index = 8, active = true, chordDegree = 3, isChord = true, velocity = 0.68f, gateSteps = 4f)
    steps[12] = SynthStep(index = 12, active = true, chordDegree = 4, isChord = true, velocity = 0.70f, gateSteps = 3.5f)
    return SynthPattern(lengthSteps = 16, steps = steps)
}

data class SynthChordHit(
    val stepIndex: Int,
    val degree: Int,
    val isChord: Boolean = true,
    val velocity: Float = 0.76f,
    val gateSteps: Float = 3.8f,
)

data class SynthChordProgression(
    val id: String,
    val label: String,
    val romanSummary: String,
    val hits: List<SynthChordHit>,
) {
    fun toPattern(lengthSteps: Int = 16): SynthPattern {
        val safeLen = lengthSteps.coerceIn(MIN_STEPS, MAX_STEPS)
        val steps = MutableList(MAX_STEPS) { SynthStep(index = it) }
        var offset = 0
        while (offset < safeLen) {
            hits.forEach { hit ->
                val targetIdx = offset + hit.stepIndex
                if (targetIdx in 0 until safeLen) {
                    steps[targetIdx] = SynthStep(
                        index = targetIdx,
                        active = true,
                        chordDegree = hit.degree.coerceIn(0, 6),
                        isChord = hit.isChord,
                        velocity = hit.velocity.coerceIn(0.1f, 1f),
                        gateSteps = hit.gateSteps.coerceIn(0.25f, 8f),
                    )
                }
            }
            offset += 16
        }
        return SynthPattern(lengthSteps = safeLen, steps = steps)
    }
}

fun BassPattern.resizedWithTile(targetLength: Int): BassPattern {
    val safeTarget = targetLength.coerceIn(MIN_STEPS, MAX_STEPS)
    val prevLen = safeLength.coerceAtLeast(1)
    if (safeTarget <= prevLen) return copy(lengthSteps = safeTarget)
    val hasUpperActive = steps.drop(prevLen).take((safeTarget - prevLen).coerceAtLeast(0)).any { it.active }
    val nextSteps = steps.mapIndexed { idx, step ->
        if (idx in prevLen until safeTarget && !hasUpperActive) {
            stepAt(idx % prevLen).copy(index = idx)
        } else {
            step
        }
    }
    return copy(lengthSteps = safeTarget, steps = nextSteps)
}

fun SynthPattern.resizedWithTile(targetLength: Int): SynthPattern {
    val safeTarget = targetLength.coerceIn(MIN_STEPS, MAX_STEPS)
    val prevLen = safeLength.coerceAtLeast(1)
    if (safeTarget <= prevLen) return copy(lengthSteps = safeTarget)
    val hasUpperActive = steps.drop(prevLen).take((safeTarget - prevLen).coerceAtLeast(0)).any { it.active }
    val nextSteps = steps.mapIndexed { idx, step ->
        if (idx in prevLen until safeTarget && !hasUpperActive) {
            stepAt(idx % prevLen).copy(index = idx)
        } else {
            step
        }
    }
    return copy(lengthSteps = safeTarget, steps = nextSteps)
}

val synthChordProgressions: List<SynthChordProgression> = listOf(
    SynthChordProgression(
        id = "pop_classic",
        label = "Pop",
        romanSummary = "I–V–vi–IV",
        hits = listOf(
            SynthChordHit(0, 0, velocity = 0.78f, gateSteps = 3.8f),
            SynthChordHit(4, 4, velocity = 0.74f, gateSteps = 3.8f),
            SynthChordHit(8, 5, velocity = 0.76f, gateSteps = 3.8f),
            SynthChordHit(12, 3, velocity = 0.72f, gateSteps = 3.8f),
        ),
    ),
    SynthChordProgression(
        id = "deep_house",
        label = "Deep House",
        romanSummary = "i–VI–III–VII",
        hits = listOf(
            SynthChordHit(0, 0, velocity = 0.80f, gateSteps = 3.5f),
            SynthChordHit(4, 5, velocity = 0.70f, gateSteps = 3.5f),
            SynthChordHit(8, 2, velocity = 0.76f, gateSteps = 3.5f),
            SynthChordHit(12, 6, velocity = 0.72f, gateSteps = 3.5f),
        ),
    ),
    SynthChordProgression(
        id = "trap_dark",
        label = "Trap Sombre",
        romanSummary = "i–II–i–V",
        hits = listOf(
            SynthChordHit(0, 0, velocity = 0.82f, gateSteps = 3.8f),
            SynthChordHit(4, 1, velocity = 0.70f, gateSteps = 3.2f),
            SynthChordHit(8, 0, velocity = 0.78f, gateSteps = 3.5f),
            SynthChordHit(12, 4, velocity = 0.74f, gateSteps = 3.8f),
        ),
    ),
    SynthChordProgression(
        id = "lofi_jazz",
        label = "Lo-Fi",
        romanSummary = "ii–V–I–VI",
        hits = listOf(
            SynthChordHit(0, 1, velocity = 0.68f, gateSteps = 3.9f),
            SynthChordHit(4, 4, velocity = 0.66f, gateSteps = 3.9f),
            SynthChordHit(8, 0, velocity = 0.72f, gateSteps = 3.9f),
            SynthChordHit(12, 5, velocity = 0.64f, gateSteps = 3.9f),
        ),
    ),
    SynthChordProgression(
        id = "club_hypno",
        label = "Club Hypno",
        romanSummary = "i–iv–v–i",
        hits = listOf(
            SynthChordHit(0, 0, velocity = 0.82f, gateSteps = 2.5f),
            SynthChordHit(3, 0, velocity = 0.60f, gateSteps = 1.5f),
            SynthChordHit(6, 3, velocity = 0.78f, gateSteps = 2.5f),
            SynthChordHit(10, 4, velocity = 0.76f, gateSteps = 2.5f),
            SynthChordHit(14, 0, velocity = 0.70f, gateSteps = 1.8f),
        ),
    ),
    SynthChordProgression(
        id = "oriental",
        label = "Oriental",
        romanSummary = "i–II–III–iv",
        hits = listOf(
            SynthChordHit(0, 0, velocity = 0.80f, gateSteps = 3.8f),
            SynthChordHit(4, 1, velocity = 0.74f, gateSteps = 3.5f),
            SynthChordHit(8, 2, velocity = 0.76f, gateSteps = 3.5f),
            SynthChordHit(12, 3, velocity = 0.72f, gateSteps = 3.8f),
        ),
    ),
)

