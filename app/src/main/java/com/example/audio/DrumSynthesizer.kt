package com.example.audio

import com.example.sequencer.DrumKitType
import com.example.sequencer.PADS_PER_BANK
import com.example.sequencer.TOTAL_PADS
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin
import kotlin.math.tanh
import kotlin.random.Random

/**
 * Synthétiseur hors-ligne des 6 kits de batterie (float32 mono préchargés en RAM).
 * Aucun accès réseau requis — tous les sons sont générés mathématiquement.
 */
object DrumSynthesizer {
    private const val TWO_PI = 2.0 * PI

    fun synthesizeKit(kit: DrumKitType, sampleRate: Int): Array<FloatArray> {
        val sr = sampleRate.coerceIn(22050, 96000)
        val bankA = Array(PADS_PER_BANK) { pad ->
            val raw = when (kit) {
                DrumKitType.TR_808 -> synth808(pad, sr)
                DrumKitType.TR_909 -> synth909(pad, sr)
                DrumKitType.LOFI -> synthLoFi(pad, sr)
                DrumKitType.TRAP -> synthTrap(pad, sr)
                DrumKitType.TECHNO -> synthTechno(pad, sr)
                DrumKitType.MOROCCAN -> synthMoroccan(pad, sr)
            }
            normalize(raw, 0.94f)
        }
        // Banque B : variantes pré-synthétisées plus punchy/harmoniques (chaque pad est réellement différent)
        return Array(TOTAL_PADS) { pad ->
            if (pad < PADS_PER_BANK) {
                bankA[pad]
            } else {
                val base = bankA[pad - PADS_PER_BANK]
                createBankBVariant(base, pad - PADS_PER_BANK, sr)
            }
        }
    }

    fun synthesizeMetronomeClick(sampleRate: Int, accent: Boolean): FloatArray {
        val sr = sampleRate.coerceIn(22050, 96000)
        val len = (sr * 0.045f).toInt()
        val freq = if (accent) 1680.0 else 1120.0
        val out = FloatArray(len)
        var phase = 0.0
        for (i in 0 until len) {
            val t = i.toDouble() / sr
            val env = exp(-t * 95.0)
            phase += TWO_PI * freq / sr
            out[i] = (sin(phase) * env * (if (accent) 0.72 else 0.45)).toFloat()
        }
        return out
    }

    private fun createBankBVariant(base: FloatArray, index: Int, sr: Int): FloatArray {
        val out = FloatArray(base.size)
        val driveAmt = if (index < 4) 1.55f else 1.25f
        val bitStep = if (index % 3 == 0) 0.04f else 0.0f
        for (i in base.indices) {
            var s = tanh((base[i] * driveAmt).toDouble()).toFloat()
            if (bitStep > 0f) {
                s = kotlin.math.round(s / bitStep) * bitStep
            }
            // Légère brillance transitoire
            if (i > 0 && i < sr / 30) {
                s = (s + (base[i] - base[i - 1]) * 0.35f).coerceIn(-1f, 1f)
            }
            out[i] = s
        }
        return normalize(out, 0.92f)
    }

    private fun synth808(pad: Int, sr: Int): FloatArray {
        val rng = Random(8080 + pad)
        return when (pad) {
            0 -> kick(sr, 0.65f, 145.0, 48.0, 26.0, 6.5, 0.14, 1.35) // Kick 808 rond
            1 -> snare(sr, 0.34f, 185.0, 12.0, 0.55, 2200.0, 0.25)
            2 -> clap(sr, 0.32f, 11.0, 1250.0, rng)
            3 -> rim(sr, 0.12f, 520.0, 1620.0)
            4 -> hat(sr, 0.11f, 34.0, 0.78f, rng)
            5 -> hat(sr, 0.46f, 6.8, 0.74f, rng)
            6 -> tom(sr, 0.42f, 130.0, 74.0, 7.2)
            7 -> tom(sr, 0.36f, 200.0, 118.0, 8.0)
            8 -> sub808(sr, 1.1f, 52.0, 2.3, 1.45)
            9 -> percWood(sr, 0.22f, 410.0, 18.0)
            10 -> percWood(sr, 0.19f, 680.0, 22.0)
            11 -> cowbell(sr, 0.32f, 540.0, 800.0, 10.0)
            12 -> shaker(sr, 0.18f, 18.0, rng)
            13 -> crash(sr, 1.25f, 2.6, rng)
            14 -> fxImpact(sr, 0.55f, 260.0, 65.0, rng)
            else -> zap(sr, 0.26f, 1900.0, 95.0, 14.0)
        }
    }

    private fun synth909(pad: Int, sr: Int): FloatArray {
        val rng = Random(9090 + pad)
        return when (pad) {
            0 -> kick(sr, 0.46f, 210.0, 56.0, 42.0, 9.0, 0.32, 1.85) // Punchy house
            1 -> snare(sr, 0.30f, 215.0, 15.0, 0.72, 2600.0, 0.35)
            2 -> clap(sr, 0.28f, 14.0, 1550.0, rng)
            3 -> rim(sr, 0.10f, 640.0, 1900.0)
            4 -> hat(sr, 0.09f, 42.0, 0.85f, rng)
            5 -> hat(sr, 0.42f, 7.8, 0.82f, rng)
            6 -> tom(sr, 0.36f, 155.0, 86.0, 8.8)
            7 -> tom(sr, 0.30f, 240.0, 140.0, 9.5)
            8 -> sub808(sr, 0.85f, 58.0, 3.2, 1.7)
            9 -> percWood(sr, 0.18f, 510.0, 22.0)
            10 -> percWood(sr, 0.15f, 830.0, 25.0)
            11 -> cowbell(sr, 0.26f, 587.0, 845.0, 13.0)
            12 -> shaker(sr, 0.15f, 22.0, rng)
            13 -> crash(sr, 1.35f, 2.2, rng)
            14 -> fxImpact(sr, 0.45f, 340.0, 80.0, rng)
            else -> zap(sr, 0.22f, 2400.0, 140.0, 18.0)
        }
    }

    private fun synthLoFi(pad: Int, sr: Int): FloatArray {
        val raw = synth808(pad, sr)
        // Saturation chaleureuse + léger filtrage passe-bas + réduction de résolution douce
        val out = FloatArray(raw.size)
        var lp = 0f
        val alpha = if (pad in 4..5 || pad == 12) 0.42f else 0.28f
        val hold = if (pad == 1 || pad == 2) 3 else 2
        var last = 0f
        for (i in raw.indices) {
            if (i % hold == 0) {
                last = kotlin.math.round(raw[i] * 48f) / 48f
            }
            lp += alpha * (last - lp)
            out[i] = tanh((lp * 1.45).toDouble()).toFloat()
        }
        return out
    }

    private fun synthTrap(pad: Int, sr: Int): FloatArray {
        val rng = Random(4040 + pad)
        return when (pad) {
            0 -> kick(sr, 0.48f, 180.0, 44.0, 38.0, 8.8, 0.36, 2.1)
            1 -> snare(sr, 0.22f, 245.0, 20.0, 0.85, 3100.0, 0.40)
            2 -> clap(sr, 0.24f, 16.0, 1850.0, rng)
            3 -> rim(sr, 0.08f, 760.0, 2150.0)
            4 -> hat(sr, 0.065f, 55.0, 0.90f, rng)
            5 -> hat(sr, 0.34f, 10.5, 0.84f, rng)
            6 -> tom(sr, 0.28f, 140.0, 68.0, 10.0)
            7 -> tom(sr, 0.24f, 220.0, 110.0, 11.5)
            8 -> sub808(sr, 1.35f, 41.2, 1.9, 2.0) // Longue 808 grondante
            9 -> percWood(sr, 0.14f, 620.0, 28.0)
            10 -> percWood(sr, 0.12f, 960.0, 32.0)
            11 -> cowbell(sr, 0.22f, 660.0, 990.0, 15.0)
            12 -> shaker(sr, 0.12f, 28.0, rng)
            13 -> crash(sr, 1.0f, 3.4, rng)
            14 -> fxImpact(sr, 0.6f, 220.0, 42.0, rng)
            else -> zap(sr, 0.19f, 3200.0, 120.0, 22.0)
        }
    }

    private fun synthTechno(pad: Int, sr: Int): FloatArray {
        val rng = Random(7070 + pad)
        return when (pad) {
            0 -> kick(sr, 0.52f, 260.0, 50.0, 34.0, 7.6, 0.48, 2.6) // Kick industriel
            1 -> snare(sr, 0.26f, 195.0, 16.0, 0.88, 2400.0, 0.55)
            2 -> clap(sr, 0.25f, 15.0, 1450.0, rng)
            3 -> rim(sr, 0.09f, 890.0, 2420.0)
            4 -> hat(sr, 0.075f, 48.0, 0.92f, rng)
            5 -> hat(sr, 0.38f, 8.6, 0.88f, rng)
            6 -> tom(sr, 0.32f, 120.0, 62.0, 9.2)
            7 -> tom(sr, 0.26f, 190.0, 98.0, 11.0)
            8 -> sub808(sr, 0.9f, 49.0, 2.8, 2.4)
            9 -> metallicPerc(sr, 0.22f, 380.0, 547.0, 712.0, 14.0)
            10 -> metallicPerc(sr, 0.18f, 610.0, 887.0, 1230.0, 18.0)
            11 -> cowbell(sr, 0.28f, 520.0, 785.0, 11.0)
            12 -> shaker(sr, 0.13f, 26.0, rng)
            13 -> crash(sr, 1.4f, 2.0, rng)
            14 -> fxImpact(sr, 0.7f, 180.0, 36.0, rng)
            else -> zap(sr, 0.24f, 2800.0, 80.0, 16.0)
        }
    }

    /**
     * Approximations synthétiques inspirées des percussions marocaines / maghrébines :
     * bendir (peau résonante + timbre), darbouka doum/tek/sak, qraqeb métalliques, taarija, guembri.
     */
    private fun synthMoroccan(pad: Int, sr: Int): FloatArray {
        val rng = Random(2120 + pad)
        return when (pad) {
            0 -> bendir(sr, 0.56f, 92.0, rng)               // Bendir chaud avec buzz de boyau
            1 -> darboukaDoum(sr, 0.45f, 108.0)             // Doum profond
            2 -> darboukaTek(sr, 0.18f, 420.0, rng)         // Tek sec
            3 -> darboukaSak(sr, 0.14f, 620.0, rng)         // Sak claqué
            4 -> qraqeb(sr, 0.16f, false, rng)              // Qraqeb fermé
            5 -> qraqeb(sr, 0.36f, true, rng)               // Qraqeb ouvert
            6 -> tom(sr, 0.30f, 175.0, 112.0, 11.0)         // Taarija bas
            7 -> darboukaTek(sr, 0.14f, 560.0, rng)         // Taarija sec
            8 -> guembriPluck(sr, 0.72f, 65.4, rng)         // Guembri grave pincé
            9 -> clap(sr, 0.22f, 13.0, 1650.0, rng)         // Clap Chaâbi
            10 -> metallicPerc(sr, 0.24f, 2240.0, 3180.0, 4690.0, 13.0) // Riq jingle
            11 -> rim(sr, 0.12f, 740.0, 1880.0)             // Frame rim
            12 -> shaker(sr, 0.18f, 17.0, rng)              // Shaker sable
            13 -> crash(sr, 0.95f, 3.0, rng)                // Cymbale douce
            14 -> kick(sr, 0.40f, 150.0, 62.0, 30.0, 9.5, 0.18, 1.3) // Pulse bas
            else -> metallicPerc(sr, 0.25f, 1180.0, 1720.0, 2560.0, 12.0) // Accent métal
        }
    }

    private fun kick(
        sr: Int,
        durationSec: Float,
        fStart: Double,
        fEnd: Double,
        pitchDecay: Double,
        ampDecay: Double,
        clickAmt: Double,
        drive: Double,
    ): FloatArray {
        val len = (sr * durationSec).toInt()
        val out = FloatArray(len)
        var phase = 0.0
        for (i in 0 until len) {
            val t = i.toDouble() / sr
            val freq = fEnd + (fStart - fEnd) * exp(-t * pitchDecay)
            phase += TWO_PI * freq / sr
            val body = sin(phase) * exp(-t * ampDecay)
            val click = sin(TWO_PI * 1900.0 * t) * exp(-t * 180.0) * clickAmt
            out[i] = tanh((body + click) * drive).toFloat()
        }
        return out
    }

    private fun sub808(
        sr: Int,
        durationSec: Float,
        freq: Double,
        ampDecay: Double,
        drive: Double,
    ): FloatArray {
        val len = (sr * durationSec).toInt()
        val out = FloatArray(len)
        var phase = 0.0
        for (i in 0 until len) {
            val t = i.toDouble() / sr
            val f = freq + 65.0 * exp(-t * 48.0)
            phase += TWO_PI * f / sr
            val env = (1.0 - exp(-t * 450.0)) * exp(-t * ampDecay)
            val s = (sin(phase) + 0.18 * sin(phase * 2.0)) * env
            out[i] = tanh(s * drive).toFloat()
        }
        return out
    }

    private fun snare(
        sr: Int,
        durationSec: Float,
        toneFreq: Double,
        decay: Double,
        noiseMix: Double,
        noiseCut: Double,
        drive: Double,
    ): FloatArray {
        val len = (sr * durationSec).toInt()
        val out = FloatArray(len)
        val rng = Random(1337)
        var phase = 0.0
        var lp = 0.0
        val alpha = (TWO_PI * noiseCut / sr).coerceIn(0.05, 0.9)
        for (i in 0 until len) {
            val t = i.toDouble() / sr
            val f = toneFreq * (1.0 + 0.65 * exp(-t * 50.0))
            phase += TWO_PI * f / sr
            val body = sin(phase) * exp(-t * decay * 1.15)
            val rawNoise = rng.nextDouble() * 2.0 - 1.0
            lp += alpha * (rawNoise - lp)
            val hp = rawNoise - lp * 0.6
            val noise = hp * exp(-t * decay)
            out[i] = tanh((body * (1.0 - noiseMix * 0.5) + noise * noiseMix) * (1.0 + drive)).toFloat()
        }
        return out
    }

    private fun clap(sr: Int, durationSec: Float, tailDecay: Double, centerHz: Double, rng: Random): FloatArray {
        val len = (sr * durationSec).toInt()
        val out = FloatArray(len)
        var lp = 0.0
        var prev = 0.0
        val alpha = (TWO_PI * centerHz / sr).coerceIn(0.05, 0.7)
        val burstOffsets = doubleArrayOf(0.0, 0.011, 0.022, 0.032)
        for (i in 0 until len) {
            val t = i.toDouble() / sr
            var env = 0.0
            for (b in 0..2) {
                val dt = t - burstOffsets[b]
                if (dt >= 0.0) env += exp(-dt * 120.0) * 0.65
            }
            val dtTail = t - burstOffsets[3]
            if (dtTail >= 0.0) env += exp(-dtTail * tailDecay) * 0.95
            val n = rng.nextDouble() * 2.0 - 1.0
            lp += alpha * (n - lp)
            val bp = lp - prev
            prev = lp * 0.55
            out[i] = tanh(bp * env * 2.2).toFloat()
        }
        return out
    }

    private fun rim(sr: Int, durationSec: Float, f1: Double, f2: Double): FloatArray {
        val len = (sr * durationSec).toInt()
        val out = FloatArray(len)
        for (i in 0 until len) {
            val t = i.toDouble() / sr
            val env = exp(-t * 68.0)
            val s = 0.6 * sin(TWO_PI * f1 * t) + 0.5 * sin(TWO_PI * f2 * t)
            out[i] = tanh(s * env * 1.9).toFloat()
        }
        return out
    }

    private fun hat(sr: Int, durationSec: Float, decay: Double, metalMix: Float, rng: Random): FloatArray {
        val len = (sr * durationSec).toInt()
        val out = FloatArray(len)
        val freqs = doubleArrayOf(205.3, 304.4, 369.6, 522.7, 540.0, 800.0)
        var prev = 0.0
        for (i in 0 until len) {
            val t = i.toDouble() / sr
            var sq = 0.0
            for (f in freqs) {
                sq += if (sin(TWO_PI * f * t) >= 0.0) 1.0 else -1.0
            }
            sq /= freqs.size
            val n = rng.nextDouble() * 2.0 - 1.0
            val mixed = sq * metalMix + n * (1f - metalMix)
            val hp = mixed - prev
            prev = mixed * 0.72
            val env = exp(-t * decay)
            out[i] = (hp * env * 0.85).toFloat()
        }
        return out
    }

    private fun tom(sr: Int, durationSec: Float, fStart: Double, fEnd: Double, decay: Double): FloatArray {
        val len = (sr * durationSec).toInt()
        val out = FloatArray(len)
        var phase = 0.0
        for (i in 0 until len) {
            val t = i.toDouble() / sr
            val f = fEnd + (fStart - fEnd) * exp(-t * 24.0)
            phase += TWO_PI * f / sr
            val s = (sin(phase) + 0.22 * sin(phase * 1.5)) * exp(-t * decay)
            out[i] = tanh(s * 1.35).toFloat()
        }
        return out
    }

    private fun percWood(sr: Int, durationSec: Float, freq: Double, decay: Double): FloatArray {
        val len = (sr * durationSec).toInt()
        val out = FloatArray(len)
        for (i in 0 until len) {
            val t = i.toDouble() / sr
            val s = (sin(TWO_PI * freq * t) + 0.35 * sin(TWO_PI * freq * 2.41 * t)) * exp(-t * decay)
            out[i] = tanh(s * 1.4).toFloat()
        }
        return out
    }

    private fun cowbell(sr: Int, durationSec: Float, f1: Double, f2: Double, decay: Double): FloatArray {
        val len = (sr * durationSec).toInt()
        val out = FloatArray(len)
        var lp = 0.0
        for (i in 0 until len) {
            val t = i.toDouble() / sr
            val s1 = if (sin(TWO_PI * f1 * t) >= 0.0) 1.0 else -1.0
            val s2 = if (sin(TWO_PI * f2 * t) >= 0.0) 1.0 else -1.0
            val raw = (s1 + s2) * 0.5
            lp += 0.28 * (raw - lp)
            val env = exp(-t * decay)
            out[i] = (lp * env * 0.9).toFloat()
        }
        return out
    }

    private fun shaker(sr: Int, durationSec: Float, decay: Double, rng: Random): FloatArray {
        val len = (sr * durationSec).toInt()
        val out = FloatArray(len)
        var prev = 0.0
        for (i in 0 until len) {
            val t = i.toDouble() / sr
            val attack = (1.0 - exp(-t * 140.0))
            val env = attack * exp(-t * decay)
            val n = rng.nextDouble() * 2.0 - 1.0
            val hp = n - prev
            prev = n * 0.8
            out[i] = (hp * env * 0.72).toFloat()
        }
        return out
    }

    private fun crash(sr: Int, durationSec: Float, decay: Double, rng: Random): FloatArray {
        val len = (sr * durationSec).toInt()
        val out = FloatArray(len)
        var prev = 0.0
        for (i in 0 until len) {
            val t = i.toDouble() / sr
            val n = rng.nextDouble() * 2.0 - 1.0
            val m = sin(TWO_PI * 733.0 * t) * sin(TWO_PI * 1190.0 * t)
            val raw = n * 0.7 + m * 0.3
            val hp = raw - prev
            prev = raw * 0.65
            val env = exp(-t * decay)
            out[i] = (hp * env * 0.65).toFloat()
        }
        return out
    }

    private fun fxImpact(sr: Int, durationSec: Float, fStart: Double, fEnd: Double, rng: Random): FloatArray {
        val len = (sr * durationSec).toInt()
        val out = FloatArray(len)
        var phase = 0.0
        for (i in 0 until len) {
            val t = i.toDouble() / sr
            val f = fEnd + (fStart - fEnd) * exp(-t * 12.0)
            phase += TWO_PI * f / sr
            val env = exp(-t * 4.5)
            val n = (rng.nextDouble() * 2.0 - 1.0) * 0.35 * exp(-t * 9.0)
            out[i] = tanh((sin(phase) * env + n) * 1.5).toFloat()
        }
        return out
    }

    private fun zap(sr: Int, durationSec: Float, fStart: Double, fEnd: Double, decay: Double): FloatArray {
        val len = (sr * durationSec).toInt()
        val out = FloatArray(len)
        var phase = 0.0
        for (i in 0 until len) {
            val t = i.toDouble() / sr
            val f = fEnd + (fStart - fEnd) * exp(-t * 36.0)
            phase += TWO_PI * f / sr
            out[i] = (sin(phase) * exp(-t * decay) * 0.9).toFloat()
        }
        return out
    }

    private fun metallicPerc(
        sr: Int,
        durationSec: Float,
        f1: Double,
        f2: Double,
        f3: Double,
        decay: Double,
    ): FloatArray {
        val len = (sr * durationSec).toInt()
        val out = FloatArray(len)
        for (i in 0 until len) {
            val t = i.toDouble() / sr
            val env = exp(-t * decay)
            val s = 0.45 * sin(TWO_PI * f1 * t) +
                0.32 * sin(TWO_PI * f2 * t) +
                0.23 * sin(TWO_PI * f3 * t)
            out[i] = tanh(s * env * 1.6).toFloat()
        }
        return out
    }

    private fun bendir(sr: Int, durationSec: Float, baseFreq: Double, rng: Random): FloatArray {
        val len = (sr * durationSec).toInt()
        val out = FloatArray(len)
        var phase = 0.0
        var lp = 0.0
        for (i in 0 until len) {
            val t = i.toDouble() / sr
            val f = baseFreq + 42.0 * exp(-t * 26.0)
            phase += TWO_PI * f / sr
            val skin = (sin(phase) + 0.34 * sin(phase * 1.59) + 0.16 * sin(phase * 2.13)) * exp(-t * 5.2)
            // Timbre de boyau caractéristique du bendir
            val buzzNoise = (rng.nextDouble() * 2.0 - 1.0) * (0.4 + 0.6 * kotlin.math.abs(sin(phase)))
            lp += 0.22 * (buzzNoise - lp)
            val buzz = lp * exp(-t * 8.5) * 0.35
            out[i] = tanh((skin + buzz) * 1.35).toFloat()
        }
        return out
    }

    private fun darboukaDoum(sr: Int, durationSec: Float, freq: Double): FloatArray {
        val len = (sr * durationSec).toInt()
        val out = FloatArray(len)
        var phase = 0.0
        for (i in 0 until len) {
            val t = i.toDouble() / sr
            val f = freq + 55.0 * exp(-t * 32.0)
            phase += TWO_PI * f / sr
            val body = (sin(phase) + 0.28 * sin(phase * 2.01) + 0.12 * sin(phase * 3.12)) * exp(-t * 6.8)
            out[i] = tanh(body * 1.45).toFloat()
        }
        return out
    }

    private fun darboukaTek(sr: Int, durationSec: Float, freq: Double, rng: Random): FloatArray {
        val len = (sr * durationSec).toInt()
        val out = FloatArray(len)
        var prev = 0.0
        for (i in 0 until len) {
            val t = i.toDouble() / sr
            val ring = (sin(TWO_PI * freq * t) + 0.55 * sin(TWO_PI * freq * 2.27 * t)) * exp(-t * 28.0)
            val n = rng.nextDouble() * 2.0 - 1.0
            val hp = n - prev
            prev = n * 0.55
            val slap = hp * exp(-t * 72.0) * 0.55
            out[i] = tanh((ring * 0.72 + slap) * 1.55).toFloat()
        }
        return out
    }

    private fun darboukaSak(sr: Int, durationSec: Float, freq: Double, rng: Random): FloatArray {
        val len = (sr * durationSec).toInt()
        val out = FloatArray(len)
        var prev = 0.0
        for (i in 0 until len) {
            val t = i.toDouble() / sr
            val ring = sin(TWO_PI * freq * t) * exp(-t * 38.0)
            val n = rng.nextDouble() * 2.0 - 1.0
            val hp = n - prev
            prev = n * 0.45
            val crack = hp * exp(-t * 95.0) * 0.85
            out[i] = tanh((ring * 0.45 + crack) * 1.8).toFloat()
        }
        return out
    }

    private fun qraqeb(sr: Int, durationSec: Float, open: Boolean, rng: Random): FloatArray {
        val len = (sr * durationSec).toInt()
        val out = FloatArray(len)
        val decay = if (open) 7.5 else 24.0
        val freqs = doubleArrayOf(1380.0, 2110.0, 2890.0, 3740.0, 4620.0)
        for (i in 0 until len) {
            val t = i.toDouble() / sr
            var ring = 0.0
            for (k in freqs.indices) {
                ring += sin(TWO_PI * freqs[k] * t) * (1.0 - k * 0.12)
            }
            ring /= freqs.size
            val transient = (rng.nextDouble() * 2.0 - 1.0) * exp(-t * 90.0) * 0.55
            val env = exp(-t * decay)
            out[i] = tanh((ring * env + transient) * 1.65).toFloat()
        }
        return out
    }

    private fun guembriPluck(sr: Int, durationSec: Float, freq: Double, rng: Random): FloatArray {
        val len = (sr * durationSec).toInt()
        val out = FloatArray(len)
        // Karplus-Strong simplifié pour une corde grave boisée (sans alloc en lecture)
        val period = (sr / freq).toInt().coerceIn(8, sr / 20)
        val delay = FloatArray(period) { (rng.nextFloat() * 2f - 1f) * 0.85f }
        var idx = 0
        var last = 0f
        for (i in 0 until len) {
            val cur = delay[idx]
            val next = 0.992f * (cur + last) * 0.5f
            delay[idx] = next
            last = cur
            idx++
            if (idx >= period) idx = 0
            val t = i.toDouble() / sr
            val body = sin(TWO_PI * freq * t) * exp(-t * 3.5) * 0.35
            out[i] = tanh((cur * 0.85 + body) * 1.4).toFloat()
        }
        return out
    }

    private fun normalize(buffer: FloatArray, targetPeak: Float): FloatArray {
        var maxAbs = 0f
        for (s in buffer) {
            val a = kotlin.math.abs(s)
            if (a > maxAbs) maxAbs = a
        }
        if (maxAbs < 1e-6f) return buffer
        val gain = targetPeak / maxAbs
        for (i in buffer.indices) {
            buffer[i] = (buffer[i] * gain).coerceIn(-1f, 1f)
        }
        return buffer
    }
}
