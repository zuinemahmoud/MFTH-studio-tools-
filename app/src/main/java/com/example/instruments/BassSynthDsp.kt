package com.example.instruments

import com.example.audio.FastDsp
import kotlin.math.PI
import kotlin.math.abs

/**
 * Synthétiseur basse monophonique temps réel — zéro allocation, zéro verrou, zéro trigonométrie lourde.
 * - Oscillateurs PolyBLEP anti-aliasés (scie / carré) + triangle / sinus / sub
 * - Attaque et relâche >= 3 ms (anti-clic)
 * - Lissage 1-pôle sur le volume, le filtre et la résonance
 * - Garde NaN/Inf réinitialisant le filtre SVF
 * - Marge >= 6 dB en sortie
 */
class BassSynthDsp(private val sampleRate: Int) {
    private var phase = 0f
    private var subPhase = 0f
    private var lfoPhase = 0f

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

    // Valeurs lissées
    private var smoothCutoffHz = 1400f
    private var smoothResonance = 0.42f
    private var smoothVolume = 0.85f
    private val paramSmoothCoeff = FastDsp.smoothingCoeff(12f, sampleRate)

    // Coefficients précalculés (évite exp() par échantillon)
    private var attackStep = 1f / FastDsp.minEnvelopeSamples(sampleRate, 3f)
    private var decayMult = FastDsp.decayMultiplierMs(260f, sampleRate)
    private var releaseMult = FastDsp.decayMultiplierMs(80f, sampleRate)
    private var filtDecayMult = FastDsp.decayMultiplierMs(210f, sampleRate)
    private var glideCoeff = 0.99f
    private var slideGlideCoeff = 0.99f

    private var lastAttackMs = -1f
    private var lastDecayMs = -1f
    private var lastReleaseMs = -1f
    private var lastFiltDecayMs = -1f
    private var lastGlideMs = -1f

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

    private val invSr = 1f / sampleRate.coerceAtLeast(8000)
    private val maxCutoffHz = sampleRate * 0.42f
    private val maxEcoCutoffHz = sampleRate * 0.28f
    private val piOverSr = (PI / sampleRate.coerceAtLeast(8000)).toFloat()
    private val piOverTwoSr = (PI / (2.0 * sampleRate.coerceAtLeast(8000))).toFloat()

    /** Mode éco (téléphones 2 Go RAM) : filtre SVF simple passe sûr et rapide. */
    @JvmField var ecoMode: Boolean = false

    fun applyParams(p: BassParams) {
        wave = p.wave
        subLevel = p.subLevel.coerceIn(0f, 1f)
        cutoffHz = p.cutoffHz.coerceIn(60f, 14000f)
        resonance = p.resonance.coerceIn(0f, 0.90f)
        drive = p.drive.coerceIn(0f, 1f)
        glideMs = p.glideMs.coerceIn(0f, 400f)
        legato = p.legato
        ampAttackMs = p.ampAttackMs.coerceIn(3f, 300f)
        ampDecayMs = p.ampDecayMs.coerceIn(20f, 2000f)
        ampSustain = p.ampSustain.coerceIn(0f, 1f)
        ampReleaseMs = p.ampReleaseMs.coerceIn(3f, 1500f)
        filterEnvAmount = p.filterEnvAmount.coerceIn(0f, 1f)
        filterDecayMs = p.filterDecayMs.coerceIn(20f, 1500f)
        lfoRateHz = p.lfoRateHz.coerceIn(0.05f, 18f)
        lfoAmount = p.lfoAmount.coerceIn(0f, 1f)
        volume = p.volume.coerceIn(0f, 1.5f)
        recomputeCoeffsIfNeeded()
    }

    private fun recomputeCoeffsIfNeeded() {
        if (ampAttackMs != lastAttackMs) {
            lastAttackMs = ampAttackMs
            val attSamples = (ampAttackMs.coerceAtLeast(3f) * 0.001f * sampleRate)
                .coerceAtLeast(FastDsp.minEnvelopeSamples(sampleRate, 3f))
            attackStep = 1f / attSamples
        }
        if (ampDecayMs != lastDecayMs) {
            lastDecayMs = ampDecayMs
            decayMult = FastDsp.decayMultiplierMs(ampDecayMs, sampleRate)
        }
        if (ampReleaseMs != lastReleaseMs) {
            lastReleaseMs = ampReleaseMs
            releaseMult = FastDsp.decayMultiplierMs(ampReleaseMs.coerceAtLeast(3f), sampleRate)
        }
        if (filterDecayMs != lastFiltDecayMs) {
            lastFiltDecayMs = filterDecayMs
            filtDecayMult = FastDsp.decayMultiplierMs(filterDecayMs, sampleRate)
        }
        if (glideMs != lastGlideMs) {
            lastGlideMs = glideMs
            glideCoeff = if (glideMs > 1f) 1f - FastDsp.smoothingCoeff(glideMs, sampleRate) else 0f
            val slideMs = glideMs.coerceAtLeast(35f)
            slideGlideCoeff = 1f - FastDsp.smoothingCoeff(slideMs, sampleRate)
        }
    }

    fun noteOn(
        midiNote: Int,
        centsOffset: Float,
        velocity: Float,
        accent: Boolean,
        slide: Boolean,
        gateSamples: Long,
    ) {
        val freq = FastDsp.midiToFreq(midiNote, centsOffset).coerceIn(24f, 1200f)
        val shouldLegato = (gateOpen && legato) || slide
        val wasIdle = ampStage == 0 && ampEnv < 0.001f
        targetFreq = freq
        slideActive = slide
        if (!shouldLegato) {
            currentFreq = freq
            ampStage = 1
            filtEnv = if (accent) 1.25f else 1.0f
            if (wasIdle) {
                lp = 0f
                bp = 0f
            }
        } else if (ampStage == 0 || ampStage == 4) {
            ampStage = 1
            filtEnv = if (accent) 1.15f else 0.9f
            if (wasIdle) {
                lp = 0f
                bp = 0f
            }
        }
        accentLevel = (if (accent) 0.25f else 0f) + (velocity.coerceIn(0.1f, 1f) - 0.85f) * 0.15f
        gateOpen = true
        gateSamplesLeft = gateSamples.coerceAtLeast(0L)
        recomputeCoeffsIfNeeded()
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

    val isActive: Boolean
        get() = ampStage != 0 || ampEnv >= 0.0005f

    /** Retourne un échantillon mono float32 (aucune allocation, marge >= 6 dB). */
    fun processSample(): Float {
        if (gateSamplesLeft > 0L) {
            gateSamplesLeft--
            if (gateSamplesLeft == 0L) {
                noteOff()
            }
        }

        if (ampStage == 0 && ampEnv < 0.0005f) return 0f

        // Lissage des paramètres (supprime les bruits de fermeture éclair)
        if (abs(cutoffHz - smoothCutoffHz) > 0.2f) {
            smoothCutoffHz += (cutoffHz - smoothCutoffHz) * paramSmoothCoeff
        }
        if (abs(resonance - smoothResonance) > 0.0005f) {
            smoothResonance += (resonance - smoothResonance) * paramSmoothCoeff
        }
        if (abs(volume - smoothVolume) > 0.0005f) {
            smoothVolume += (volume - smoothVolume) * paramSmoothCoeff
        }

        // Glide exponentiel doux (coefficient précalculé)
        val gc = if (slideActive) slideGlideCoeff else glideCoeff
        currentFreq = if (gc > 0f && abs(targetFreq - currentFreq) > 0.02f) {
            targetFreq + (currentFreq - targetFreq) * gc
        } else {
            targetFreq
        }

        // LFO par table sinus précalculée
        lfoPhase += lfoRateHz * invSr
        if (lfoPhase >= 1f) lfoPhase -= 1f
        val lfo = if (lfoAmount > 0.001f) FastDsp.fastSin01(lfoPhase) * lfoAmount else 0f

        // Oscillateur principal (PolyBLEP anti-aliasing) + sub octave
        val dt = (currentFreq * invSr).coerceIn(1e-5f, 0.45f)
        phase += dt
        if (phase >= 1f) phase -= 1f
        val subDt = dt * 0.5f
        subPhase += subDt
        if (subPhase >= 1f) subPhase -= 1f

        val mainOsc = when (wave) {
            WaveType.SAW -> phase * 2f - 1f - FastDsp.polyBlep(phase, dt)
            WaveType.SQUARE -> {
                var sq = if (phase < 0.5f) 1f else -1f
                sq += FastDsp.polyBlep(phase, dt)
                val p2 = if (phase >= 0.5f) phase - 0.5f else phase + 0.5f
                sq -= FastDsp.polyBlep(p2, dt)
                sq * 0.84f
            }
            WaveType.TRIANGLE -> 1f - 4f * abs(phase - 0.5f)
            WaveType.SINE -> FastDsp.fastSin01(phase)
            WaveType.SUB -> FastDsp.fastSin01(phase) * 0.58f + FastDsp.fastSin01(subPhase) * 0.58f
        }
        val subOsc = if (subLevel > 0.005f) FastDsp.fastSin01(subPhase) * subLevel else 0f
        var s = (mainOsc * 0.62f + subOsc * 0.48f) * (1f + accentLevel)

        // Drive doux (fastTanh)
        if (drive > 0.01f) {
            s = FastDsp.fastTanh(s * (1f + drive * 2.8f))
        }

        // Enveloppe filtre multiplicative (zéro exp(), anti-dénormalisé)
        filtEnv = FastDsp.flushDenormal(filtEnv * filtDecayMult)

        // Filtre SVF passe-bas résonant (1x en mode Éco 2 Go, 2x sinon) + garde NaN/Inf
        val cutMax = if (ecoMode) maxEcoCutoffHz else maxCutoffHz
        val modCutoff = (smoothCutoffHz * (1f + filtEnv * filterEnvAmount * 3.0f + lfo * 0.78f))
            .coerceIn(60f, cutMax)
        val fNorm = modCutoff * (if (ecoMode) piOverSr else piOverTwoSr)
        val fMax = if (ecoMode) 0.56f else 0.72f
        val f = (fNorm - fNorm * fNorm * fNorm * 0.16666667f).coerceIn(0.005f, fMax)
        val q = (1f - smoothResonance * 0.80f).coerceIn(0.24f, 1f)
        if (!s.isFinite()) s = 0f
        val passes = if (ecoMode) 1 else 2
        for (step in 0 until passes) {
            val hp = s - lp - q * bp
            bp = (bp + f * hp).coerceIn(-3f, 3f)
            lp = (lp + f * bp).coerceIn(-3f, 3f)
        }
        lp = FastDsp.flushDenormal(lp)
        bp = FastDsp.flushDenormal(bp)
        if (!lp.isFinite() || !bp.isFinite()) {
            lp = 0f
            bp = 0f
        }

        // Enveloppe ampli ADSR sans exp()
        when (ampStage) {
            1 -> {
                ampEnv += attackStep
                if (ampEnv >= 1f) {
                    ampEnv = 1f
                    ampStage = 2
                }
            }
            2 -> {
                ampEnv = ampSustain + (ampEnv - ampSustain) * decayMult
                if (abs(ampEnv - ampSustain) < 0.002f) {
                    ampEnv = ampSustain
                    ampStage = 3
                }
            }
            3 -> {
                ampEnv = ampSustain
            }
            4 -> {
                ampEnv *= releaseMult
                if (ampEnv < 0.0005f) {
                    ampEnv = 0f
                    ampStage = 0
                    lp = 0f
                    bp = 0f
                }
            }
        }

        // Marge de >= 6 dB (0.48f) + limite douce sans écrasement agressif
        val out = lp * ampEnv * smoothVolume * 0.48f
        return FastDsp.softLimit(out)
    }
}
