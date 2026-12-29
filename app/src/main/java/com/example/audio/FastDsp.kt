package com.example.audio

import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.sin

/**
 * Tables précalculées et primitives DSP zéro allocation (float32 pur)
 * pour le thread audio temps réel.
 */
object FastDsp {
    const val SINE_TABLE_SIZE = 4096
    private const val SINE_TABLE_MASK = SINE_TABLE_SIZE - 1
    private const val TWO_PI = 2.0 * PI

    // Table sinus précalculée (+1 pour interpolation sans modulo sur le 2e point)
    private val sineTable = FloatArray(SINE_TABLE_SIZE + 1) { i ->
        sin(TWO_PI * (i % SINE_TABLE_SIZE) / SINE_TABLE_SIZE).toFloat()
    }

    // Table de fréquences MIDI 0..127 (A4 = 69 = 440 Hz)
    private val midiFreqTable = FloatArray(128) { midi ->
        (440.0 * 2.0.pow((midi - 69) / 12.0)).toFloat()
    }

    // Table de rapports de hauteur pour décalage fin en cents [-2400..+2400] (pas de 10 cents)
    private const val CENTS_MIN = -2400
    private const val CENTS_MAX = 2400
    private const val CENTS_STEP = 10
    private const val CENTS_TABLE_SIZE = ((CENTS_MAX - CENTS_MIN) / CENTS_STEP) + 1
    private val centsRatioTable = FloatArray(CENTS_TABLE_SIZE) { i ->
        val cents = CENTS_MIN + i * CENTS_STEP
        2.0.pow(cents / 1200.0).toFloat()
    }

    /** Sinus rapide par interpolation linéaire sur table [phase01] dans [0, 1). */
    fun fastSin01(phase01: Float): Float {
        var p = phase01
        if (p < 0f) {
            p -= kotlin.math.floor(p)
        } else if (p >= 1f) {
            p -= kotlin.math.floor(p)
        }
        val pos = p * SINE_TABLE_SIZE
        val idx = pos.toInt() and SINE_TABLE_MASK
        val frac = pos - pos.toInt()
        val a = sineTable[idx]
        val b = sineTable[idx + 1]
        return a + (b - a) * frac
    }

    /** Cosinus rapide via table sinus décalée de +0.25. */
    fun fastCos01(phase01: Float): Float = fastSin01(phase01 + 0.25f)

    /** Sinus rapide pour angle en radians dans [0, PI/2] (ex. pan / cutoff). */
    fun fastSinHalfPi(norm01: Float): Float = fastSin01(norm01.coerceIn(0f, 1f) * 0.25f)

    /** Panoramique puissance constante (gauche) sans trigonométrie lourde. */
    fun panGainL(pan: Float): Float {
        val norm = ((pan.coerceIn(-1f, 1f) + 1f) * 0.5f)
        return fastCos01(norm * 0.25f)
    }

    /** Panoramique puissance constante (droite) sans trigonométrie lourde. */
    fun panGainR(pan: Float): Float {
        val norm = ((pan.coerceIn(-1f, 1f) + 1f) * 0.5f)
        return fastSin01(norm * 0.25f)
    }

    /** Fréquence MIDI précalculée avec interpolation de cents [-2400..+2400]. */
    fun midiToFreq(midiNote: Int, centsOffset: Float = 0f): Float {
        val m = midiNote.coerceIn(0, 127)
        val base = midiFreqTable[m]
        if (centsOffset == 0f) return base
        return base * pitchRatioFromCents(centsOffset)
    }

    /** Ratio de fréquence pour un décalage en cents via LUT + interpolation linéaire. */
    fun pitchRatioFromCents(cents: Float): Float {
        val clamped = cents.coerceIn(CENTS_MIN.toFloat(), CENTS_MAX.toFloat())
        val pos = (clamped - CENTS_MIN) / CENTS_STEP
        val idx = pos.toInt().coerceIn(0, CENTS_TABLE_SIZE - 2)
        val frac = pos - idx
        val a = centsRatioTable[idx]
        val b = centsRatioTable[idx + 1]
        return a + (b - a) * frac
    }

    /** Approximation rationnelle rapide et strictement bornée de tanh(x) dans [-1, 1]. */
    fun fastTanh(x: Float): Float {
        if (!x.isFinite()) return 0f
        if (x >= 3.2f) return 1f
        if (x <= -3.2f) return -1f
        val x2 = x * x
        return (x * (27f + x2) / (27f + 9f * x2)).coerceIn(-1f, 1f)
    }

    /** Limiteur doux master : transparent sous 0.72, compression souple vers ±0.995. */
    fun softLimit(x: Float): Float {
        if (!x.isFinite()) return 0f
        val ax = if (x < 0f) -x else x
        if (ax <= 0.72f) return x
        val sign = if (x < 0f) -1f else 1f
        val over = ax - 0.72f
        val compressed = 0.72f + 0.275f * fastTanh(over / 0.275f)
        return (sign * compressed).coerceIn(-0.995f, 0.995f)
    }

    /** Correction anti-aliasing PolyBLEP (float32, zéro allocation). */
    fun polyBlep(t: Float, dt: Float): Float {
        if (dt <= 0f) return 0f
        return when {
            t < dt -> {
                val x = t / dt
                x + x - x * x - 1f
            }
            t > 1f - dt -> {
                val x = (t - 1f) / dt
                x * x + x + x + 1f
            }
            else -> 0f
        }
    }

    /** Coefficient de lissage 1-pôle (par échantillon) pour un temps de réponse en ms. */
    fun smoothingCoeff(timeMs: Float, sampleRate: Int): Float {
        val sr = sampleRate.coerceAtLeast(8000)
        if (timeMs <= 0.1f) return 1f
        return (1.0 - exp(-1000.0 / (timeMs * sr))).toFloat().coerceIn(0.0005f, 1f)
    }

    /** Coefficient de décroissance exponentielle multiplicative pour atteindre ~0.006 (-44 dB) en [durationSamples]. */
    fun decayMultiplier(durationSamples: Float): Float {
        val n = durationSamples.coerceAtLeast(16f)
        return exp(-5.0 / n.toDouble()).toFloat().coerceIn(0.5f, 0.99999f)
    }

    /** Coefficient de décroissance exponentielle multiplicative depuis ms et sampleRate. */
    fun decayMultiplierMs(durationMs: Float, sampleRate: Int): Float {
        val samples = (durationMs.coerceAtLeast(3f) * 0.001f * sampleRate.coerceAtLeast(8000))
        return decayMultiplier(samples)
    }

    /** Nettoie une valeur flottante contre NaN/Inf. */
    fun sanitize(x: Float): Float = if (x.isFinite()) x else 0f

    /** Élimine les nombres dénormalisés (évite les chutes de perf x10 sur CPU ARM entrée de gamme). */
    fun flushDenormal(x: Float): Float = if (x > -1e-15f && x < 1e-15f) 0f else x

    /** Arrondi rapide sans appel natif Math.round() pour le bitcrusher temps réel. */
    fun fastRound(x: Float): Float = if (x >= 0f) (x + 0.5f).toInt().toFloat() else (x - 0.5f).toInt().toFloat()

    /**
     * Conversion Float32 [-1, 1] -> PCM 16 bits avec arrondi et léger dither triangulaire TPDF
     * (supprime le grain de quantification sur les fins de réverb et les faibles volumes).
     */
    fun floatToPcm16Dithered(sample: Float, ditherNeg1To1: Float): Short {
        val safe = if (sample.isFinite()) sample else 0f
        val scaled = safe * 32767f + ditherNeg1To1 * 0.5f
        val rounded = if (scaled >= 0f) (scaled + 0.5f).toInt() else (scaled - 0.5f).toInt()
        return rounded.coerceIn(-32767, 32767).toShort()
    }

    /** Coefficient passe-haut bloqueur de DC (~18 Hz) respectant les basses sub 808. */
    fun dcBlockerCoeff(sampleRate: Int, cutoffHz: Float = 18f): Float {
        val sr = sampleRate.coerceAtLeast(8000).toDouble()
        val r = 1.0 - (TWO_PI * cutoffHz.coerceIn(5f, 40f).toDouble() / sr)
        return r.toFloat().coerceIn(0.985f, 0.9992f)
    }

    /** Nombre minimal d'échantillons pour 3 ms (protection anti-clic). */
    fun minEnvelopeSamples(sampleRate: Int, minMs: Float = 3f): Float {
        return (sampleRate.coerceAtLeast(8000) * (minMs * 0.001f)).coerceAtLeast(24f)
    }
}
