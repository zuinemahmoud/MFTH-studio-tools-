package com.example.instruments

import com.example.music.MusicTheory
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.sin
import kotlin.math.tanh

/**
 * Synthétiseur basse monophonique temps réel — zéro allocation, zéro verrou.
 * Supporte : legato, glide, accent, slide, saw/square/triangle/sine/sub,
 * filtre passe-bas résonant SVF, enveloppes ampli & filtre, LFO et drive.
 */
class BassSynthDsp(private val sampleRate: Int) {
    private var phase = 0.0
    private var subPhase = 0.0
    private var lfoPhase = 0.0

    private var currentFreq = 65.406f
    private var targetFreq = 65.406f
    private var gateOpen = false
    private var gateSamplesLeft = 0L
    private var accentLevel = 0f
    private var slideActive = false

    // Enveloppe ampli ADSR
    private var ampEnv = 0f
    private var ampStage = 0 // 0=idle, 1=attack, 2=decay, 3=sustain, 4=release

    // Enveloppe filtre
    private var filtEnv = 0f

    // Filtre SVF
    private var lp = 0f
    private var bp = 0f

    // Paramètres instantanés (mis à jour sans verrou)
    @JvmField var wave: WaveType = WaveType.SAW
    @JvmField var subLevel: Float = 0.35f
    @JvmField var cutoffHz: Float = 1400f
    @JvmField var resonance: Float = 0.42f
    @JvmField var drive: Float = 0.25f
    @JvmField var glideMs: Float = 45f
    @JvmField var legato: Boolean = true
    @JvmField var ampAttackMs: Float = 4f
    @JvmField var ampDecayMs: Float = 260f
    @JvmField var ampSustain: Float = 0.45f
    @JvmField var ampReleaseMs: Float = 80f
    @JvmField var filterEnvAmount: Float = 0.65f
    @JvmField var filterDecayMs: Float = 210f
    @JvmField var lfoRateHz: Float = 2.0f
    @JvmField var lfoAmount: Float = 0.08f
    @JvmField var volume: Float = 0.85f

    fun applyParams(p: BassParams) {
        wave = p.wave
        subLevel = p.subLevel.coerceIn(0f, 1f)
        cutoffHz = p.cutoffHz.coerceIn(60f, 14000f)
        resonance = p.resonance.coerceIn(0f, 0.92f)
        drive = p.drive.coerceIn(0f, 1f)
        glideMs = p.glideMs.coerceIn(0f, 400f)
        legato = p.legato
        ampAttackMs = p.ampAttackMs.coerceIn(2f, 300f)
        ampDecayMs = p.ampDecayMs.coerceIn(20f, 2000f)
        ampSustain = p.ampSustain.coerceIn(0f, 1f)
        ampReleaseMs = p.ampReleaseMs.coerceIn(10f, 1500f)
        filterEnvAmount = p.filterEnvAmount.coerceIn(0f, 1f)
        filterDecayMs = p.filterDecayMs.coerceIn(20f, 1500f)
        lfoRateHz = p.lfoRateHz.coerceIn(0.05f, 18f)
        lfoAmount = p.lfoAmount.coerceIn(0f, 1f)
        volume = p.volume.coerceIn(0f, 1.5f)
    }

    fun noteOn(
        midiNote: Int,
        centsOffset: Float,
        velocity: Float,
        accent: Boolean,
        slide: Boolean,
        gateSamples: Long,
    ) {
        val freq = MusicTheory.midiToFrequency(midiNote, centsOffset).coerceIn(24f, 1200f)
        val shouldLegato = (gateOpen && legato) || slide
        targetFreq = freq
        slideActive = slide
        if (!shouldLegato) {
            currentFreq = freq
            ampStage = 1
            filtEnv = if (accent) 1.32f else 1.0f
        } else if (ampStage == 0 || ampStage == 4) {
            ampStage = 1
            filtEnv = if (accent) 1.22f else 0.9f
        }
        accentLevel = if (accent) 0.30f else 0f
        gateOpen = true
        gateSamplesLeft = gateSamples.coerceAtLeast(0L)
    }

    fun noteOff() {
        gateOpen = false
        gateSamplesLeft = 0L
        if (ampStage != 0) ampStage = 4
    }

    fun reset() {
        gateOpen = false
        gateSamplesLeft = 0L
        ampEnv = 0f
        ampStage = 0
        filtEnv = 0f
        lp = 0f
        bp = 0f
    }

    private fun polyBlep(t: Double, dt: Double): Double {
        if (dt <= 0.0) return 0.0
        return when {
            t < dt -> {
                val x = t / dt
                x + x - x * x - 1.0
            }
            t > 1.0 - dt -> {
                val x = (t - 1.0) / dt
                x * x + x + x + 1.0
            }
            else -> 0.0
        }
    }

    /** Retourne un échantillon mono float32 (aucune allocation). */
    fun processSample(): Float {
        if (gateSamplesLeft > 0L) {
            gateSamplesLeft--
            if (gateSamplesLeft == 0L) {
                noteOff()
            }
        }

        if (ampStage == 0 && ampEnv < 0.0005f) return 0f

        // Glide exponentiel doux
        val effGlideMs = if (slideActive) glideMs.coerceAtLeast(35f) else glideMs
        if (effGlideMs > 1f) {
            val glideCoeff = exp(-1000.0 / (effGlideMs * sampleRate)).toFloat()
            currentFreq = targetFreq + (currentFreq - targetFreq) * glideCoeff
        } else {
            currentFreq = targetFreq
        }

        // LFO
        lfoPhase += lfoRateHz.toDouble() / sampleRate
        if (lfoPhase >= 1.0) lfoPhase -= 1.0
        val lfo = sin(lfoPhase * 2.0 * PI).toFloat()

        // Oscillateur principal (PolyBLEP anti-aliasing) + sub octave
        val dt = (currentFreq.toDouble() / sampleRate).coerceIn(1e-5, 0.45)
        phase += dt
        if (phase >= 1.0) phase -= 1.0
        subPhase += (currentFreq * 0.5) / sampleRate
        if (subPhase >= 1.0) subPhase -= 1.0

        val mainOsc = when (wave) {
            WaveType.SAW -> (phase * 2.0 - 1.0 - polyBlep(phase, dt)).toFloat()
            WaveType.SQUARE -> {
                var sq = if (phase < 0.5) 1.0 else -1.0
                sq += polyBlep(phase, dt)
                sq -= polyBlep((phase + 0.5) % 1.0, dt)
                (sq * 0.84).toFloat()
            }
            WaveType.TRIANGLE -> (1.0 - 4.0 * abs(phase - 0.5)).toFloat()
            WaveType.SINE -> sin(phase * 2.0 * PI).toFloat()
            WaveType.SUB -> (sin(phase * 2.0 * PI) * 0.58 + sin(subPhase * 2.0 * PI) * 0.58).toFloat()
        }
        val subOsc = sin(subPhase * 2.0 * PI).toFloat() * subLevel
        var s = (mainOsc * 0.68f + subOsc * 0.52f) * (1f + accentLevel)

        // Drive doux
        if (drive > 0.01f) {
            s = tanh((s * (1f + drive * 3.4f)).toDouble()).toFloat()
        }

        // Enveloppe filtre
        val filtCoeff = exp(-5.0 / ((filterDecayMs / 1000.0) * sampleRate)).toFloat()
        filtEnv *= filtCoeff

        // Filtre SVF passe-bas résonant suréchantillonné 2x (zéro instabilité / zéro sifflement)
        val modCutoff = (cutoffHz * (1f + filtEnv * filterEnvAmount * 3.5f + lfo * lfoAmount * 0.80f))
            .coerceIn(60f, sampleRate * 0.42f)
        val f = sin(PI * modCutoff / sampleRate).toFloat().coerceIn(0.005f, 0.72f)
        val q = (1f - resonance * 0.82f).coerceIn(0.22f, 1f)
        for (step in 0 until 2) {
            val hp = s - lp - q * bp
            bp = (bp + f * hp).coerceIn(-3f, 3f)
            lp = (lp + f * bp).coerceIn(-3f, 3f)
        }
        if (!lp.isFinite() || !bp.isFinite()) {
            lp = 0f
            bp = 0f
        }

        // Enveloppe ampli ADSR
        val safeAttackMs = ampAttackMs.coerceAtLeast(2f)
        when (ampStage) {
            1 -> {
                ampEnv += 1000f / (safeAttackMs * sampleRate)
                if (ampEnv >= 1f) {
                    ampEnv = 1f
                    ampStage = 2
                }
            }
            2 -> {
                val dc = exp(-4.5 / ((ampDecayMs / 1000.0) * sampleRate)).toFloat()
                ampEnv = ampSustain + (ampEnv - ampSustain) * dc
                if (abs(ampEnv - ampSustain) < 0.002f) {
                    ampEnv = ampSustain
                    ampStage = 3
                }
            }
            3 -> {
                ampEnv = ampSustain
            }
            4 -> {
                val rc = exp(-4.5 / ((ampReleaseMs / 1000.0) * sampleRate)).toFloat()
                ampEnv *= rc
                if (ampEnv < 0.0005f) {
                    ampEnv = 0f
                    ampStage = 0
                }
            }
        }

        return tanh((lp * ampEnv * volume * 0.90f).toDouble()).toFloat()
    }
}
