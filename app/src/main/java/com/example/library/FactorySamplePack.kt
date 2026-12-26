package com.example.library

import com.example.audio.FastDsp
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.sin
import kotlin.math.tanh
import kotlin.random.Random

/**
 * Définition d'un son d'usine synthétisé localement et enregistré en WAV au premier lancement.
 */
data class FactorySampleSpec(
    val id: String,
    val name: String,
    val category: SampleCategory,
    val tags: String,
    val musicalKey: String? = null,
    val bpm: Int? = null,
)

data class GeneratedFactorySample(
    val spec: FactorySampleSpec,
    val pcm: FloatArray,
    val sampleRate: Int,
)

/**
 * Pack d'usine hors-ligne (60 sons distincts, zéro réseau, zéro licence tierce) :
 * - 10 Kicks
 * - 10 Snares / Claps (6 snares + 4 claps)
 * - 10 Hats (closed, open, pedal, shaker)
 * - 10 Percussions (toms, rim, conga, cowbell, woodblock, bendir, darbouka, qraqeb)
 * - 8 Basses 808
 * - 6 FX (riser, downlifter, impact, sweep, zap, glitch)
 * - 6 Accords / Leads
 */
object FactorySamplePack {
    const val PACK_TAG = "factory_pack_v1"
    const val AUTHOR = "PulseForge Synth"

    val specs: List<FactorySampleSpec> = listOf(
        // --- 10 Kicks ---
        FactorySampleSpec("kick_01", "Kick 808 Deep", SampleCategory.KICK, "kick 808 sub deep", "C"),
        FactorySampleSpec("kick_02", "Kick 808 Long", SampleCategory.KICK, "kick 808 trap long", "F"),
        FactorySampleSpec("kick_03", "Kick 909 Punch", SampleCategory.KICK, "kick 909 techno punch"),
        FactorySampleSpec("kick_04", "Kick Club Tight", SampleCategory.KICK, "kick house club tight"),
        FactorySampleSpec("kick_05", "Kick Acoustic Warm", SampleCategory.KICK, "kick acoustic warm boombap"),
        FactorySampleSpec("kick_06", "Kick Hard Techno", SampleCategory.KICK, "kick hard techno drive"),
        FactorySampleSpec("kick_07", "Kick Lo-Fi Soft", SampleCategory.KICK, "kick lofi soft dust"),
        FactorySampleSpec("kick_08", "Kick Drill Punch", SampleCategory.KICK, "kick drill sharp"),
        FactorySampleSpec("kick_09", "Kick Minimal Click", SampleCategory.KICK, "kick minimal click"),
        FactorySampleSpec("kick_10", "Kick Stomp Big", SampleCategory.KICK, "kick stomp big fat"),

        // --- 10 Snares / Claps (6 snares + 4 claps) ---
        FactorySampleSpec("snare_01", "Snare 808 Crisp", SampleCategory.SNARE, "snare 808 crisp"),
        FactorySampleSpec("snare_02", "Snare 909 Snap", SampleCategory.SNARE, "snare 909 snap"),
        FactorySampleSpec("snare_03", "Snare Trap Tight", SampleCategory.SNARE, "snare trap tight"),
        FactorySampleSpec("snare_04", "Snare Lo-Fi Tape", SampleCategory.SNARE, "snare lofi tape"),
        FactorySampleSpec("snare_05", "Snare Boom Bap", SampleCategory.SNARE, "snare boombap classic"),
        FactorySampleSpec("snare_06", "Snare Electro Rim", SampleCategory.SNARE, "snare electro rim"),
        FactorySampleSpec("clap_01", "Clap 808 Classic", SampleCategory.CLAP, "clap 808 classic"),
        FactorySampleSpec("clap_02", "Clap 909 Bright", SampleCategory.CLAP, "clap 909 bright"),
        FactorySampleSpec("clap_03", "Clap Studio Stack", SampleCategory.CLAP, "clap stack wide"),
        FactorySampleSpec("clap_04", "Clap Snap Finger", SampleCategory.CLAP, "clap snap finger"),

        // --- 10 Hi-Hats ---
        FactorySampleSpec("hat_01", "Hat Closed 808", SampleCategory.HIHAT, "hat closed 808"),
        FactorySampleSpec("hat_02", "Hat Closed 909", SampleCategory.HIHAT, "hat closed 909"),
        FactorySampleSpec("hat_03", "Hat Trap Tick", SampleCategory.HIHAT, "hat trap tight tick"),
        FactorySampleSpec("hat_04", "Hat Closed Dusty", SampleCategory.HIHAT, "hat closed lofi dusty"),
        FactorySampleSpec("hat_05", "Hat Pedal Chick", SampleCategory.HIHAT, "hat pedal chick"),
        FactorySampleSpec("hat_06", "Hat Open 808", SampleCategory.HIHAT, "hat open 808"),
        FactorySampleSpec("hat_07", "Hat Open 909", SampleCategory.HIHAT, "hat open 909"),
        FactorySampleSpec("hat_08", "Hat Open House", SampleCategory.HIHAT, "hat open house"),
        FactorySampleSpec("hat_09", "Shaker Crisp", SampleCategory.HIHAT, "shaker perc hat"),
        FactorySampleSpec("hat_10", "Shaker Swung", SampleCategory.HIHAT, "shaker groove lofi"),

        // --- 10 Percussions (7 Perc + 3 Maroc) ---
        FactorySampleSpec("perc_01", "Tom Low 808", SampleCategory.PERC, "perc tom low"),
        FactorySampleSpec("perc_02", "Tom Mid 909", SampleCategory.PERC, "perc tom mid"),
        FactorySampleSpec("perc_03", "Tom High Crisp", SampleCategory.PERC, "perc tom high"),
        FactorySampleSpec("perc_04", "Rimshot Woody", SampleCategory.PERC, "perc rimshot wood"),
        FactorySampleSpec("perc_05", "Conga High", SampleCategory.PERC, "perc conga latin"),
        FactorySampleSpec("perc_06", "Cowbell Classic", SampleCategory.PERC, "perc cowbell 808"),
        FactorySampleSpec("perc_07", "Woodblock Dry", SampleCategory.PERC, "perc woodblock dry"),
        FactorySampleSpec("perc_08", "Bendir Doum", SampleCategory.MOROCCAN, "maroc bendir doum perc"),
        FactorySampleSpec("perc_09", "Darbouka Tek", SampleCategory.MOROCCAN, "maroc darbouka tek perc"),
        FactorySampleSpec("perc_10", "Qraqeb Clank", SampleCategory.MOROCCAN, "maroc qraqeb gnawa perc"),

        // --- 8 Basses 808 ---
        FactorySampleSpec("bass_01", "808 Sub Pure C", SampleCategory.BASS, "bass 808 sub pure", "C"),
        FactorySampleSpec("bass_02", "808 Punch F", SampleCategory.BASS, "bass 808 punch", "F"),
        FactorySampleSpec("bass_03", "808 Distorted A", SampleCategory.BASS, "bass 808 distorted drive", "A"),
        FactorySampleSpec("bass_04", "808 Glide G", SampleCategory.BASS, "bass 808 glide slide", "G"),
        FactorySampleSpec("bass_05", "808 Short Drill E", SampleCategory.BASS, "bass 808 drill short", "E"),
        FactorySampleSpec("bass_06", "808 Warm Analog D", SampleCategory.BASS, "bass 808 analog warm", "D"),
        FactorySampleSpec("bass_07", "808 Deep Sustain C#", SampleCategory.BASS, "bass 808 deep sustain", "C#"),
        FactorySampleSpec("bass_08", "808 Growl Saw A", SampleCategory.BASS, "bass 808 growl saw", "A"),

        // --- 6 FX ---
        FactorySampleSpec("fx_01", "FX Riser Tension", SampleCategory.FX, "fx riser build"),
        FactorySampleSpec("fx_02", "FX Downlifter Drop", SampleCategory.FX, "fx downlifter drop"),
        FactorySampleSpec("fx_03", "FX Impact Boom", SampleCategory.FX, "fx impact boom"),
        FactorySampleSpec("fx_04", "FX Air Sweep", SampleCategory.FX, "fx sweep noise"),
        FactorySampleSpec("fx_05", "FX Laser Zap", SampleCategory.FX, "fx laser zap retro"),
        FactorySampleSpec("fx_06", "FX Glitch Burst", SampleCategory.FX, "fx glitch digital"),

        // --- 6 Accords / Leads ---
        FactorySampleSpec("synth_01", "Accord Min7 Am", SampleCategory.SYNTH, "chord minor7 pad", "Am"),
        FactorySampleSpec("synth_02", "Accord Maj7 C", SampleCategory.SYNTH, "chord major7 warm", "C"),
        FactorySampleSpec("synth_03", "Stab House Fm", SampleCategory.SYNTH, "chord stab house", "Fm"),
        FactorySampleSpec("synth_04", "Pad Warm Drone Dm", SampleCategory.SYNTH, "pad warm analog", "Dm"),
        FactorySampleSpec("synth_05", "Pluck Crisp G", SampleCategory.SYNTH, "lead pluck bright", "G"),
        FactorySampleSpec("synth_06", "Lead Saw AntiAlias A", SampleCategory.SYNTH, "lead saw synth", "A"),
    )

    fun generateAll(sampleRate: Int): List<GeneratedFactorySample> {
        val sr = sampleRate.coerceIn(22050, 96000)
        return specs.mapIndexed { idx, spec ->
            GeneratedFactorySample(
                spec = spec,
                pcm = generate(spec.id, sr, seed = 1000 + idx * 97),
                sampleRate = sr,
            )
        }
    }

    fun generate(id: String, sampleRate: Int, seed: Int = 42): FloatArray {
        val sr = sampleRate.coerceIn(22050, 96000)
        val rng = Random(seed)
        val raw = when (id) {
            // Kicks
            "kick_01" -> synthKick(sr, startHz = 148f, endHz = 44f, durSec = 0.56f, pDec = 0.045f, aDec = 0.24f, click = 0.20f, drive = 1.15f)
            "kick_02" -> synthKick(sr, startHz = 128f, endHz = 41f, durSec = 0.85f, pDec = 0.055f, aDec = 0.42f, click = 0.14f, drive = 1.25f)
            "kick_03" -> synthKick(sr, startHz = 195f, endHz = 52f, durSec = 0.34f, pDec = 0.032f, aDec = 0.14f, click = 0.45f, drive = 1.65f)
            "kick_04" -> synthKick(sr, startHz = 175f, endHz = 56f, durSec = 0.28f, pDec = 0.025f, aDec = 0.11f, click = 0.35f, drive = 1.35f)
            "kick_05" -> synthKick(sr, startHz = 152f, endHz = 58f, durSec = 0.36f, pDec = 0.040f, aDec = 0.13f, click = 0.28f, drive = 1.05f)
            "kick_06" -> synthKick(sr, startHz = 215f, endHz = 48f, durSec = 0.42f, pDec = 0.028f, aDec = 0.18f, click = 0.55f, drive = 2.4f)
            "kick_07" -> synthKick(sr, startHz = 132f, endHz = 54f, durSec = 0.32f, pDec = 0.035f, aDec = 0.12f, click = 0.10f, drive = 1.1f, lpfAlpha = 0.22f)
            "kick_08" -> synthKick(sr, startHz = 240f, endHz = 49f, durSec = 0.30f, pDec = 0.022f, aDec = 0.12f, click = 0.50f, drive = 1.9f)
            "kick_09" -> synthKick(sr, startHz = 260f, endHz = 60f, durSec = 0.22f, pDec = 0.016f, aDec = 0.085f, click = 0.60f, drive = 1.2f)
            "kick_10" -> synthKick(sr, startHz = 165f, endHz = 42f, durSec = 0.62f, pDec = 0.050f, aDec = 0.26f, click = 0.32f, drive = 1.85f)

            // Snares
            "snare_01" -> synthSnare(sr, toneHz = 185f, durSec = 0.24f, toneMix = 0.45f, noiseDec = 0.075f, drive = 1.2f, rng = rng)
            "snare_02" -> synthSnare(sr, toneHz = 210f, durSec = 0.22f, toneMix = 0.55f, noiseDec = 0.068f, drive = 1.5f, rng = rng)
            "snare_03" -> synthSnare(sr, toneHz = 245f, durSec = 0.17f, toneMix = 0.35f, noiseDec = 0.048f, drive = 1.6f, rng = rng)
            "snare_04" -> synthSnare(sr, toneHz = 162f, durSec = 0.26f, toneMix = 0.50f, noiseDec = 0.080f, drive = 1.1f, lpfAlpha = 0.35f, rng = rng)
            "snare_05" -> synthSnare(sr, toneHz = 195f, durSec = 0.28f, toneMix = 0.60f, noiseDec = 0.095f, drive = 1.4f, rng = rng)
            "snare_06" -> synthSnare(sr, toneHz = 360f, durSec = 0.14f, toneMix = 0.72f, noiseDec = 0.032f, drive = 1.3f, rng = rng)

            // Claps
            "clap_01" -> synthClap(sr, durSec = 0.28f, bursts = 4, spacingMs = 11f, tailDec = 0.095f, toneHz = 1200f, rng = rng)
            "clap_02" -> synthClap(sr, durSec = 0.26f, bursts = 3, spacingMs = 9f, tailDec = 0.082f, toneHz = 1750f, rng = rng)
            "clap_03" -> synthClap(sr, durSec = 0.34f, bursts = 5, spacingMs = 13f, tailDec = 0.115f, toneHz = 1050f, rng = rng)
            "clap_04" -> synthClap(sr, durSec = 0.12f, bursts = 2, spacingMs = 6f, tailDec = 0.030f, toneHz = 2200f, rng = rng)

            // Hi-Hats & Shakers
            "hat_01" -> synthHat(sr, durSec = 0.09f, decay = 0.022f, metallic = true, brightness = 0.72f, rng = rng)
            "hat_02" -> synthHat(sr, durSec = 0.11f, decay = 0.028f, metallic = true, brightness = 0.85f, rng = rng)
            "hat_03" -> synthHat(sr, durSec = 0.06f, decay = 0.014f, metallic = true, brightness = 0.90f, rng = rng)
            "hat_04" -> synthHat(sr, durSec = 0.10f, decay = 0.025f, metallic = false, brightness = 0.50f, rng = rng)
            "hat_05" -> synthHat(sr, durSec = 0.14f, decay = 0.036f, metallic = true, brightness = 0.65f, rng = rng)
            "hat_06" -> synthHat(sr, durSec = 0.36f, decay = 0.115f, metallic = true, brightness = 0.78f, rng = rng)
            "hat_07" -> synthHat(sr, durSec = 0.44f, decay = 0.145f, metallic = true, brightness = 0.88f, rng = rng)
            "hat_08" -> synthHat(sr, durSec = 0.32f, decay = 0.095f, metallic = false, brightness = 0.82f, rng = rng)
            "hat_09" -> synthShaker(sr, durSec = 0.14f, attackMs = 8f, decay = 0.042f, rng = rng)
            "hat_10" -> synthShaker(sr, durSec = 0.22f, attackMs = 20f, decay = 0.068f, rng = rng)

            // Percussions & Moroccan
            "perc_01" -> synthKick(sr, startHz = 120f, endHz = 78f, durSec = 0.34f, pDec = 0.045f, aDec = 0.13f, click = 0.12f, drive = 1.05f)
            "perc_02" -> synthKick(sr, startHz = 190f, endHz = 124f, durSec = 0.28f, pDec = 0.035f, aDec = 0.10f, click = 0.15f, drive = 1.1f)
            "perc_03" -> synthKick(sr, startHz = 290f, endHz = 185f, durSec = 0.22f, pDec = 0.025f, aDec = 0.075f, click = 0.20f, drive = 1.1f)
            "perc_04" -> synthRim(sr, hz1 = 440f, hz2 = 1650f, durSec = 0.09f)
            "perc_05" -> synthKick(sr, startHz = 360f, endHz = 265f, durSec = 0.24f, pDec = 0.020f, aDec = 0.085f, click = 0.25f, drive = 1.15f)
            "perc_06" -> synthCowbell(sr, durSec = 0.26f)
            "perc_07" -> synthRim(sr, hz1 = 760f, hz2 = 1140f, durSec = 0.08f)
            "perc_08" -> synthBendir(sr, durSec = 0.48f, rng = rng)
            "perc_09" -> synthDarboukaTek(sr, durSec = 0.22f, rng = rng)
            "perc_10" -> synthQraqeb(sr, durSec = 0.24f, rng = rng)

            // 808 Basses
            "bass_01" -> synth808(sr, midi = 36, durSec = 1.1f, drive = 1.05f, glideSemis = 0f, sawMix = 0f)
            "bass_02" -> synth808(sr, midi = 41, durSec = 0.85f, drive = 1.65f, glideSemis = 12f, sawMix = 0.12f)
            "bass_03" -> synth808(sr, midi = 33, durSec = 1.0f, drive = 2.8f, glideSemis = 7f, sawMix = 0.22f)
            "bass_04" -> synth808(sr, midi = 43, durSec = 1.05f, drive = 1.45f, glideSemis = -5f, sawMix = 0.08f)
            "bass_05" -> synth808(sr, midi = 40, durSec = 0.48f, drive = 2.0f, glideSemis = 14f, sawMix = 0.15f)
            "bass_06" -> synth808(sr, midi = 38, durSec = 0.95f, drive = 1.35f, glideSemis = 5f, sawMix = 0.18f)
            "bass_07" -> synth808(sr, midi = 37, durSec = 1.35f, drive = 1.55f, glideSemis = 3f, sawMix = 0.06f)
            "bass_08" -> synth808(sr, midi = 33, durSec = 0.90f, drive = 2.2f, glideSemis = 4f, sawMix = 0.48f)

            // FX
            "fx_01" -> synthRiser(sr, durSec = 1.6f, rng = rng)
            "fx_02" -> synthDownlifter(sr, durSec = 1.4f, rng = rng)
            "fx_03" -> synthImpact(sr, durSec = 1.2f, rng = rng)
            "fx_04" -> synthSweep(sr, durSec = 0.9f, rng = rng)
            "fx_05" -> synthLaser(sr, durSec = 0.35f)
            "fx_06" -> synthGlitch(sr, durSec = 0.38f, rng = rng)

            // Chords / Leads
            "synth_01" -> synthChord(sr, midis = intArrayOf(57, 60, 64, 67), durSec = 1.25f, saw = true, cutoffAlpha = 0.22f)
            "synth_02" -> synthChord(sr, midis = intArrayOf(60, 64, 67, 71), durSec = 1.25f, saw = false, cutoffAlpha = 0.30f)
            "synth_03" -> synthChord(sr, midis = intArrayOf(53, 56, 60, 63), durSec = 0.42f, saw = true, cutoffAlpha = 0.42f)
            "synth_04" -> synthChord(sr, midis = intArrayOf(50, 53, 57, 60), durSec = 1.6f, saw = true, cutoffAlpha = 0.14f)
            "synth_05" -> synthPluck(sr, midi = 67, durSec = 0.55f)
            "synth_06" -> synthLead(sr, midi = 69, durSec = 0.85f)

            else -> synthKick(sr, 150f, 50f, 0.35f, 0.04f, 0.15f, 0.2f, 1.2f)
        }

        val cleaned = AudioSampleProcessor.removeDcOffset(raw)
        val fadeSamples = ((sr * 0.004f).toInt()).coerceAtLeast(16)
        val faded = AudioSampleProcessor.applyFadeEdges(cleaned, fadeSamples = fadeSamples)
        return AudioSampleProcessor.normalizePeak(faded, targetPeak = 0.84f)
    }

    private fun synthKick(
        sr: Int,
        startHz: Float,
        endHz: Float,
        durSec: Float,
        pDec: Float,
        aDec: Float,
        click: Float,
        drive: Float,
        lpfAlpha: Float = 1f,
    ): FloatArray {
        val n = (sr * durSec).toInt().coerceAtLeast(64)
        val out = FloatArray(n)
        var phase = 0f
        var lp = 0f
        val invSr = 1f / sr
        val attackSamples = (sr * 0.003f).coerceAtLeast(1f)
        for (i in 0 until n) {
            val t = i * invSr
            val freq = endHz + (startHz - endHz) * exp(-t / pDec)
            phase += freq * invSr
            phase -= phase.toInt()
            val atk = (i / attackSamples).coerceAtMost(1f)
            val env = atk * exp(-t / aDec)
            val body = FastDsp.fastSin01(phase) * env
            val transient = click * exp(-t / 0.0045f) * FastDsp.fastSin01((t * 1450f) % 1f)
            var s = tanh(((body + transient) * drive).toDouble()).toFloat()
            if (lpfAlpha < 0.99f) {
                lp += (s - lp) * lpfAlpha
                s = lp
            }
            out[i] = FastDsp.sanitize(s)
        }
        return out
    }

    private fun synthSnare(
        sr: Int,
        toneHz: Float,
        durSec: Float,
        toneMix: Float,
        noiseDec: Float,
        drive: Float,
        lpfAlpha: Float = 0.85f,
        rng: Random,
    ): FloatArray {
        val n = (sr * durSec).toInt().coerceAtLeast(64)
        val out = FloatArray(n)
        val invSr = 1f / sr
        var phase = 0f
        var prevNoise = 0f
        var lp = 0f
        val atkS = (sr * 0.003f).coerceAtLeast(1f)
        for (i in 0 until n) {
            val t = i * invSr
            val atk = (i / atkS).coerceAtMost(1f)
            val freq = toneHz * (1f + 0.6f * exp(-t / 0.018f))
            phase += freq * invSr
            phase -= phase.toInt()
            val tone = FastDsp.fastSin01(phase) * exp(-t / 0.048f)
            val rawNoise = rng.nextFloat() * 2f - 1f
            val hpNoise = rawNoise - prevNoise * 0.65f
            prevNoise = rawNoise
            val noise = hpNoise * exp(-t / noiseDec)
            var s = tanh(((tone * toneMix + noise * (1f - toneMix * 0.45f)) * atk * drive).toDouble()).toFloat()
            lp += (s - lp) * lpfAlpha
            out[i] = FastDsp.sanitize(lp)
        }
        return out
    }

    private fun synthClap(
        sr: Int,
        durSec: Float,
        bursts: Int,
        spacingMs: Float,
        tailDec: Float,
        toneHz: Float,
        rng: Random,
    ): FloatArray {
        val n = (sr * durSec).toInt().coerceAtLeast(64)
        val out = FloatArray(n)
        val invSr = 1f / sr
        val spacingSec = spacingMs * 0.001f
        var bpLp = 0f
        var bpHp = 0f
        val c = (2f * PI.toFloat() * toneHz / sr).coerceIn(0.05f, 0.7f)
        for (i in 0 until n) {
            val t = i * invSr
            var env = 0f
            for (b in 0 until bursts) {
                val bt = t - b * spacingSec
                if (bt >= 0f) {
                    val dec = if (b == bursts - 1) tailDec else 0.0085f
                    env += exp(-bt / dec) * if (b == bursts - 1) 1f else 0.72f
                }
            }
            val nVal = rng.nextFloat() * 2f - 1f
            bpLp += c * (nVal - bpLp)
            bpHp += (c * 0.35f) * (bpLp - bpHp)
            val band = (bpLp - bpHp) * 2.2f
            out[i] = FastDsp.sanitize(FastDsp.softLimit(band * env * 0.65f))
        }
        return out
    }

    private fun synthHat(
        sr: Int,
        durSec: Float,
        decay: Float,
        metallic: Boolean,
        brightness: Float,
        rng: Random,
    ): FloatArray {
        val n = (sr * durSec).toInt().coerceAtLeast(64)
        val out = FloatArray(n)
        val invSr = 1f / sr
        val freqs = floatArrayOf(263f, 400f, 421f, 474f, 587f, 845f)
        val phases = FloatArray(6)
        var prev = 0f
        val atkS = (sr * 0.003f).coerceAtLeast(1f)
        for (i in 0 until n) {
            val t = i * invSr
            val atk = (i / atkS).coerceAtMost(1f)
            val env = atk * exp(-t / decay)
            var metal = 0f
            if (metallic) {
                for (k in 0 until 6) {
                    phases[k] += freqs[k] * invSr
                    if (phases[k] >= 1f) phases[k] -= 1f
                    metal += if (phases[k] < 0.5f) 1f else -1f
                }
                metal *= 0.16f
            }
            val noise = rng.nextFloat() * 2f - 1f
            val sig = if (metallic) metal * 0.55f + noise * 0.55f else noise
            val hp = sig - prev * (0.55f + 0.38f * brightness)
            prev = sig
            out[i] = FastDsp.sanitize(FastDsp.softLimit(hp * env * 1.4f))
        }
        return out
    }

    private fun synthShaker(sr: Int, durSec: Float, attackMs: Float, decay: Float, rng: Random): FloatArray {
        val n = (sr * durSec).toInt().coerceAtLeast(64)
        val out = FloatArray(n)
        val invSr = 1f / sr
        val atkS = (sr * attackMs * 0.001f).coerceAtLeast(16f)
        var prev = 0f
        for (i in 0 until n) {
            val t = i * invSr
            val env = if (i < atkS) i / atkS else exp(-(t - attackMs * 0.001f) / decay)
            val noise = rng.nextFloat() * 2f - 1f
            val hp = noise - prev * 0.85f
            prev = noise
            out[i] = FastDsp.sanitize(hp * env * 0.9f)
        }
        return out
    }

    private fun synthRim(sr: Int, hz1: Float, hz2: Float, durSec: Float): FloatArray {
        val n = (sr * durSec).toInt().coerceAtLeast(64)
        val out = FloatArray(n)
        val invSr = 1f / sr
        var p1 = 0f
        var p2 = 0f
        for (i in 0 until n) {
            val t = i * invSr
            p1 += hz1 * invSr
            p2 += hz2 * invSr
            val env = exp(-t / 0.015f)
            val s = (FastDsp.fastSin01(p1 % 1f) * 0.6f + FastDsp.fastSin01(p2 % 1f) * 0.5f) * env
            out[i] = FastDsp.sanitize(FastDsp.softLimit(s * 1.4f))
        }
        return out
    }

    private fun synthCowbell(sr: Int, durSec: Float): FloatArray {
        val n = (sr * durSec).toInt().coerceAtLeast(64)
        val out = FloatArray(n)
        val invSr = 1f / sr
        var p1 = 0f
        var p2 = 0f
        var lp = 0f
        var hp = 0f
        val d1 = 540f * invSr
        val d2 = 800f * invSr
        for (i in 0 until n) {
            val t = i * invSr
            p1 = (p1 + d1) % 1f
            p2 = (p2 + d2) % 1f
            val sq1 = if (p1 < 0.5f) 1f else -1f
            val sq2 = if (p2 < 0.5f) 1f else -1f
            val raw = (sq1 + sq2) * 0.5f
            lp += 0.16f * (raw - lp)
            hp += 0.05f * (lp - hp)
            val env = 0.7f * exp(-t / 0.018f) + 0.5f * exp(-t / 0.11f)
            out[i] = FastDsp.sanitize((lp - hp) * env * 1.9f)
        }
        return out
    }

    private fun synthBendir(sr: Int, durSec: Float, rng: Random): FloatArray {
        val n = (sr * durSec).toInt().coerceAtLeast(64)
        val out = FloatArray(n)
        val invSr = 1f / sr
        var p = 0f
        var buzzP = 0f
        for (i in 0 until n) {
            val t = i * invSr
            val freq = 86f + 62f * exp(-t / 0.032f)
            p = (p + freq * invSr) % 1f
            buzzP = (buzzP + 215f * invSr) % 1f
            val skin = FastDsp.fastSin01(p) * exp(-t / 0.19f)
            val buzz = (rng.nextFloat() * 2f - 1f) * abs(FastDsp.fastSin01(buzzP)) * exp(-t / 0.07f) * 0.28f
            out[i] = FastDsp.sanitize(FastDsp.softLimit(skin + buzz))
        }
        return out
    }

    private fun synthDarboukaTek(sr: Int, durSec: Float, rng: Random): FloatArray {
        val n = (sr * durSec).toInt().coerceAtLeast(64)
        val out = FloatArray(n)
        val invSr = 1f / sr
        var p1 = 0f
        var p2 = 0f
        for (i in 0 until n) {
            val t = i * invSr
            p1 = (p1 + (580f + 220f * exp(-t / 0.01f)) * invSr) % 1f
            p2 = (p2 + 1290f * invSr) % 1f
            val tone = FastDsp.fastSin01(p1) * exp(-t / 0.042f) + FastDsp.fastSin01(p2) * exp(-t / 0.024f) * 0.5f
            val slap = (rng.nextFloat() * 2f - 1f) * exp(-t / 0.009f) * 0.55f
            out[i] = FastDsp.sanitize(FastDsp.softLimit(tone + slap))
        }
        return out
    }

    private fun synthQraqeb(sr: Int, durSec: Float, rng: Random): FloatArray {
        val n = (sr * durSec).toInt().coerceAtLeast(64)
        val out = FloatArray(n)
        val invSr = 1f / sr
        val freqs = floatArrayOf(1820f, 2410f, 3190f, 4350f)
        val phases = FloatArray(4)
        for (i in 0 until n) {
            val t = i * invSr
            var s = 0f
            for (k in 0 until 4) {
                phases[k] = (phases[k] + freqs[k] * invSr) % 1f
                s += FastDsp.fastSin01(phases[k]) * 0.25f
            }
            val hit = (rng.nextFloat() * 2f - 1f) * exp(-t / 0.012f) * 0.45f
            val env = exp(-t / 0.075f) + 0.45f * exp(-((t - 0.03f).coerceAtLeast(0f)) / 0.045f)
            out[i] = FastDsp.sanitize(FastDsp.softLimit((s + hit) * env))
        }
        return out
    }

    private fun synth808(
        sr: Int,
        midi: Int,
        durSec: Float,
        drive: Float,
        glideSemis: Float,
        sawMix: Float,
    ): FloatArray {
        val n = (sr * durSec).toInt().coerceAtLeast(64)
        val out = FloatArray(n)
        val invSr = 1f / sr
        val baseHz = FastDsp.midiToFreq(midi)
        val startHz = baseHz * FastDsp.pitchRatioFromCents(glideSemis * 100f)
        var phase = 0f
        var lp = 0f
        val atkS = (sr * 0.005f).coerceAtLeast(16f)
        for (i in 0 until n) {
            val t = i * invSr
            val hz = if (glideSemis == 0f) baseHz else baseHz + (startHz - baseHz) * exp(-t / 0.045f)
            val dt = hz * invSr
            phase += dt
            if (phase >= 1f) phase -= 1f
            val sinW = FastDsp.fastSin01(phase)
            var sawW = 2f * phase - 1f
            sawW -= FastDsp.polyBlep(phase, dt)
            val raw = sinW * (1f - sawMix) + sawW * sawMix
            val env = (i / atkS).coerceAtMost(1f) * exp(-t / (durSec * 0.44f))
            val sat = FastDsp.fastTanh(raw * drive)
            lp += (sat - lp) * 0.14f
            out[i] = FastDsp.sanitize(lp * env)
        }
        return out
    }

    private fun synthRiser(sr: Int, durSec: Float, rng: Random): FloatArray {
        val n = (sr * durSec).toInt().coerceAtLeast(64)
        val out = FloatArray(n)
        val invSr = 1f / sr
        var p = 0f
        var lp = 0f
        for (i in 0 until n) {
            val u = i.toFloat() / n
            val hz = 110f + 1600f * u * u
            val dt = hz * invSr
            p += dt
            if (p >= 1f) p -= 1f
            var saw = 2f * p - 1f
            saw -= FastDsp.polyBlep(p, dt)
            val noise = rng.nextFloat() * 2f - 1f
            val alpha = (0.04f + 0.55f * u).coerceIn(0.02f, 0.7f)
            lp += (saw * 0.45f + noise * 0.55f - lp) * alpha
            out[i] = FastDsp.sanitize(lp * (u * u))
        }
        return out
    }

    private fun synthDownlifter(sr: Int, durSec: Float, rng: Random): FloatArray {
        val n = (sr * durSec).toInt().coerceAtLeast(64)
        val out = FloatArray(n)
        val invSr = 1f / sr
        var p = 0f
        var lp = 0f
        for (i in 0 until n) {
            val u = 1f - i.toFloat() / n
            val hz = 55f + 980f * u * u
            p = (p + hz * invSr) % 1f
            val tone = FastDsp.fastSin01(p)
            val noise = rng.nextFloat() * 2f - 1f
            lp += (tone * 0.6f + noise * 0.4f - lp) * (0.03f + 0.45f * u)
            out[i] = FastDsp.sanitize(lp * u)
        }
        return out
    }

    private fun synthImpact(sr: Int, durSec: Float, rng: Random): FloatArray {
        val n = (sr * durSec).toInt().coerceAtLeast(64)
        val out = FloatArray(n)
        val invSr = 1f / sr
        var p = 0f
        var lp = 0f
        for (i in 0 until n) {
            val t = i * invSr
            val hz = 34f + 160f * exp(-t / 0.12f)
            p = (p + hz * invSr) % 1f
            val sub = FastDsp.fastSin01(p) * exp(-t / 0.48f)
            val boom = (rng.nextFloat() * 2f - 1f) * exp(-t / 0.35f)
            lp += (boom - lp) * 0.08f
            out[i] = FastDsp.sanitize(FastDsp.softLimit((sub * 0.8f + lp * 0.9f) * 1.4f))
        }
        return out
    }

    private fun synthSweep(sr: Int, durSec: Float, rng: Random): FloatArray {
        val n = (sr * durSec).toInt().coerceAtLeast(64)
        val out = FloatArray(n)
        var lp = 0f
        var bp = 0f
        for (i in 0 until n) {
            val u = i.toFloat() / n
            val env = sin(u * PI).toFloat()
            val c = (0.05f + 0.55f * env).coerceIn(0.02f, 0.7f)
            val noise = rng.nextFloat() * 2f - 1f
            lp += c * (noise - lp)
            bp += (c * 0.4f) * (lp - bp)
            out[i] = FastDsp.sanitize((lp - bp) * env * 1.8f)
        }
        return out
    }

    private fun synthLaser(sr: Int, durSec: Float): FloatArray {
        val n = (sr * durSec).toInt().coerceAtLeast(64)
        val out = FloatArray(n)
        val invSr = 1f / sr
        var p = 0f
        for (i in 0 until n) {
            val t = i * invSr
            val hz = 160f + 2200f * exp(-t / 0.065f)
            val dt = hz * invSr
            p += dt
            if (p >= 1f) p -= 1f
            var saw = 2f * p - 1f
            saw -= FastDsp.polyBlep(p, dt)
            val env = exp(-t / 0.11f)
            out[i] = FastDsp.sanitize(saw * env * 0.75f)
        }
        return out
    }

    private fun synthGlitch(sr: Int, durSec: Float, rng: Random): FloatArray {
        val n = (sr * durSec).toInt().coerceAtLeast(64)
        val out = FloatArray(n)
        val invSr = 1f / sr
        var p = 0f
        var hold = 0f
        var holdCount = 0
        for (i in 0 until n) {
            val t = i * invSr
            if (holdCount <= 0) {
                holdCount = 8 + rng.nextInt(48)
                val f = 140f + rng.nextFloat() * 1400f
                hold = f
            }
            holdCount--
            p = (p + hold * invSr) % 1f
            val sq = if (p < 0.5f) 0.7f else -0.7f
            val env = exp(-t / 0.16f)
            out[i] = FastDsp.sanitize(sq * env)
        }
        return out
    }

    private fun synthChord(
        sr: Int,
        midis: IntArray,
        durSec: Float,
        saw: Boolean,
        cutoffAlpha: Float,
    ): FloatArray {
        val n = (sr * durSec).toInt().coerceAtLeast(64)
        val out = FloatArray(n)
        val invSr = 1f / sr
        val phases = FloatArray(midis.size)
        val dts = FloatArray(midis.size) { FastDsp.midiToFreq(midis[it]) * invSr }
        var lp = 0f
        val atkS = (sr * 0.015f).coerceAtLeast(32f)
        val relStart = (n * 0.65f).toInt()
        val relLen = (n - relStart).coerceAtLeast(1)
        val invVoices = 1f / midis.size.coerceAtLeast(1)
        for (i in 0 until n) {
            var sum = 0f
            for (v in midis.indices) {
                val dt = dts[v]
                var p = phases[v] + dt
                if (p >= 1f) p -= 1f
                phases[v] = p
                sum += if (saw) {
                    (2f * p - 1f) - FastDsp.polyBlep(p, dt)
                } else {
                    FastDsp.fastSin01(p)
                }
            }
            val s = sum * invVoices
            lp += (s - lp) * cutoffAlpha
            val env = when {
                i < atkS -> i / atkS
                i > relStart -> 1f - (i - relStart).toFloat() / relLen
                else -> 1f
            }
            out[i] = FastDsp.sanitize(lp * env)
        }
        return out
    }

    private fun synthPluck(sr: Int, midi: Int, durSec: Float): FloatArray {
        val n = (sr * durSec).toInt().coerceAtLeast(64)
        val out = FloatArray(n)
        val invSr = 1f / sr
        val dt = FastDsp.midiToFreq(midi) * invSr
        var p = 0f
        var lp = 0f
        val atkS = (sr * 0.004f).coerceAtLeast(16f)
        for (i in 0 until n) {
            val t = i * invSr
            p += dt
            if (p >= 1f) p -= 1f
            var saw = 2f * p - 1f
            saw -= FastDsp.polyBlep(p, dt)
            val env = (i / atkS).coerceAtMost(1f) * exp(-t / 0.16f)
            val alpha = (0.08f + 0.55f * exp(-t / 0.08f)).coerceIn(0.05f, 0.7f)
            lp += (saw - lp) * alpha
            out[i] = FastDsp.sanitize(lp * env)
        }
        return out
    }

    private fun synthLead(sr: Int, midi: Int, durSec: Float): FloatArray {
        val n = (sr * durSec).toInt().coerceAtLeast(64)
        val out = FloatArray(n)
        val invSr = 1f / sr
        val baseHz = FastDsp.midiToFreq(midi)
        var p1 = 0f
        var p2 = 0f
        var lp = 0f
        val atkS = (sr * 0.012f).coerceAtLeast(24f)
        val relStart = (n * 0.7f).toInt()
        val relLen = (n - relStart).coerceAtLeast(1)
        for (i in 0 until n) {
            val t = i * invSr
            val vib = 1f + 0.004f * FastDsp.fastSin01((t * 5.2f) % 1f)
            val dt1 = baseHz * vib * invSr
            val dt2 = baseHz * 1.006f * vib * invSr
            p1 += dt1
            p2 += dt2
            if (p1 >= 1f) p1 -= 1f
            if (p2 >= 1f) p2 -= 1f
            val s1 = (2f * p1 - 1f) - FastDsp.polyBlep(p1, dt1)
            val s2 = (2f * p2 - 1f) - FastDsp.polyBlep(p2, dt2)
            lp += ((s1 + s2) * 0.5f - lp) * 0.35f
            val env = when {
                i < atkS -> i / atkS
                i > relStart -> 1f - (i - relStart).toFloat() / relLen
                else -> 1f
            }
            out[i] = FastDsp.sanitize(lp * env)
        }
        return out
    }
}
