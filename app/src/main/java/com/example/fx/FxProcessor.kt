package com.example.fx

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.round
import kotlin.math.sin
import kotlin.math.tanh

/**
 * Processeur temps réel de chaîne d'effets stéréo par bus (zéro allocation en lecture).
 * Prend en charge les 14 effets requis, réordonnables par bus.
 */
class BusFxChainProcessor(
    private val sampleRate: Int,
    maxSlots: Int = 4,
) {
    private class SlotState(sr: Int) {
        // Delay / Stutter / Tape-stop / Chorus / Flanger buffers
        val delayLen = (sr * 1.2).toInt().coerceAtLeast(2048)
        val delayL = FloatArray(delayLen)
        val delayR = FloatArray(delayLen)
        var delayWrite = 0

        // Mini-reverb (2 peignes stéréo par slot)
        val combA = FloatArray((sr * 0.031).toInt().coerceAtLeast(128))
        val combB = FloatArray((sr * 0.043).toInt().coerceAtLeast(128))
        val combC = FloatArray((sr * 0.037).toInt().coerceAtLeast(128))
        val combD = FloatArray((sr * 0.049).toInt().coerceAtLeast(128))
        var idxA = 0
        var idxB = 0
        var idxC = 0
        var idxD = 0
        var storeA = 0f
        var storeB = 0f
        var storeC = 0f
        var storeD = 0f

        // LFO modulation (chorus, flanger, phaser)
        var lfoPhase = 0.0

        // Filtres (EQ3, DJ Filter, Phaser all-pass)
        var lpL = 0f
        var lpR = 0f
        var bpL = 0f
        var bpR = 0f
        var hpL = 0f
        var hpR = 0f
        var apL1 = 0f
        var apR1 = 0f
        var apL2 = 0f
        var apR2 = 0f

        // Bitcrusher
        var holdCounter = 0
        var holdL = 0f
        var holdR = 0f

        // Compresseur / Gate envelope
        var env = 0f

        // Stutter / Tape stop
        var stutterPos = 0
        var tapeReadPos = 0.0
        var tapeSpeed = 1.0
        var wasTapeActive = false

        fun clear() {
            delayL.fill(0f)
            delayR.fill(0f)
            combA.fill(0f)
            combB.fill(0f)
            combC.fill(0f)
            combD.fill(0f)
            lpL = 0f; lpR = 0f; bpL = 0f; bpR = 0f; hpL = 0f; hpR = 0f
            apL1 = 0f; apR1 = 0f; apL2 = 0f; apR2 = 0f
            env = 0f
            tapeSpeed = 1.0
            wasTapeActive = false
        }
    }

    private val states = Array(maxSlots) { SlotState(sampleRate) }

    // Résultat réutilisable (évite toute allocation de Pair/FloatArray par échantillon)
    @JvmField var outL: Float = 0f
    @JvmField var outR: Float = 0f

    fun clear() {
        for (st in states) st.clear()
    }

    fun processStereo(
        inL: Float,
        inR: Float,
        slots: List<FxSlot>,
        bpm: Int,
        sidechainEnv: Float,
    ) {
        var l = inL
        var r = inR
        val limit = minOf(slots.size, states.size)
        val beatSamples = (sampleRate * 60.0 / bpm.coerceIn(40, 240)).toFloat()

        for (i in 0 until limit) {
            val slot = slots[i]
            val st = states[i]
            if (slot.bypass) {
                st.wasTapeActive = false
                st.tapeSpeed = 1.0
                continue
            }
            val mix = slot.mix.coerceIn(0f, 1f)
            val p1 = slot.p1.coerceIn(0f, 1f)
            val p2 = slot.p2.coerceIn(0f, 1f)
            var wl = l
            var wr = r

            when (slot.type) {
                FxType.REVERB -> {
                    val fb = (0.45f + p1 * 0.43f).coerceIn(0.2f, 0.88f)
                    val damp = (0.1f + p2 * 0.65f).coerceIn(0.05f, 0.8f)
                    val mono = (l + r) * 0.36f
                    val oA = st.combA[st.idxA]
                    st.storeA = oA * (1f - damp) + st.storeA * damp
                    st.combA[st.idxA] = (mono + st.storeA * fb).coerceIn(-2f, 2f)
                    st.idxA = if (st.idxA + 1 >= st.combA.size) 0 else st.idxA + 1

                    val oB = st.combB[st.idxB]
                    st.storeB = oB * (1f - damp) + st.storeB * damp
                    st.combB[st.idxB] = (mono + st.storeB * fb).coerceIn(-2f, 2f)
                    st.idxB = if (st.idxB + 1 >= st.combB.size) 0 else st.idxB + 1

                    val oC = st.combC[st.idxC]
                    st.storeC = oC * (1f - damp) + st.storeC * damp
                    st.combC[st.idxC] = (mono + st.storeC * fb).coerceIn(-2f, 2f)
                    st.idxC = if (st.idxC + 1 >= st.combC.size) 0 else st.idxC + 1

                    val oD = st.combD[st.idxD]
                    st.storeD = oD * (1f - damp) + st.storeD * damp
                    st.combD[st.idxD] = (mono + st.storeD * fb).coerceIn(-2f, 2f)
                    st.idxD = if (st.idxD + 1 >= st.combD.size) 0 else st.idxD + 1

                    wl = (oA + oB) * 0.45f
                    wr = (oC + oD) * 0.45f
                }

                FxType.DELAY -> {
                    val mult = when {
                        p1 < 0.33f -> 0.5f  // croche
                        p1 < 0.66f -> 0.75f // croche pointée
                        else -> 1.0f        // noire
                    }
                    val dSamples = (beatSamples * mult).toInt().coerceIn(512, st.delayLen - 2)
                    val fb = (0.15f + p2 * 0.68f).coerceIn(0f, 0.85f)
                    var ri = st.delayWrite - dSamples
                    if (ri < 0) ri += st.delayLen
                    wl = st.delayL[ri]
                    wr = st.delayR[ri]
                    st.delayL[st.delayWrite] = (l + wr * fb).coerceIn(-2f, 2f)
                    st.delayR[st.delayWrite] = (r + wl * fb).coerceIn(-2f, 2f)
                    st.delayWrite++
                    if (st.delayWrite >= st.delayLen) st.delayWrite = 0
                }

                FxType.CHORUS -> {
                    val rateHz = 0.25 + p1 * 3.8
                    st.lfoPhase += rateHz / sampleRate
                    if (st.lfoPhase >= 1.0) st.lfoPhase -= 1.0
                    val mod = (sin(st.lfoPhase * 2.0 * PI) * 0.5 + 0.5)
                    val depth = (0.003 + p2 * 0.014) * sampleRate
                    val dL = (0.010 * sampleRate + mod * depth).coerceIn(16.0, (st.delayLen - 3).toDouble())
                    val dR = (0.010 * sampleRate + (1.0 - mod) * depth).coerceIn(16.0, (st.delayLen - 3).toDouble())
                    st.delayL[st.delayWrite] = l
                    st.delayR[st.delayWrite] = r
                    wl = readDelayLinear(st.delayL, st.delayWrite, dL)
                    wr = readDelayLinear(st.delayR, st.delayWrite, dR)
                    st.delayWrite = (st.delayWrite + 1) % st.delayLen
                }

                FxType.FLANGER -> {
                    val rateHz = 0.12 + p1 * 2.2
                    st.lfoPhase += rateHz / sampleRate
                    if (st.lfoPhase >= 1.0) st.lfoPhase -= 1.0
                    val mod = (sin(st.lfoPhase * 2.0 * PI) * 0.5 + 0.5)
                    val dSamples = (sampleRate * (0.0008 + mod * 0.0055)).coerceIn(4.0, (st.delayLen - 3).toDouble())
                    val fb = (p2 * 0.72f).coerceIn(0f, 0.76f)
                    wl = readDelayLinear(st.delayL, st.delayWrite, dSamples)
                    wr = readDelayLinear(st.delayR, st.delayWrite, dSamples)
                    st.delayL[st.delayWrite] = (l + wl * fb).coerceIn(-1.5f, 1.5f)
                    st.delayR[st.delayWrite] = (r + wr * fb).coerceIn(-1.5f, 1.5f)
                    st.delayWrite = (st.delayWrite + 1) % st.delayLen
                }

                FxType.PHASER -> {
                    val rateHz = 0.18 + p1 * 3.5
                    st.lfoPhase += rateHz / sampleRate
                    if (st.lfoPhase >= 1.0) st.lfoPhase -= 1.0
                    val c = ((sin(st.lfoPhase * 2.0 * PI) * 0.5 + 0.5) * 0.65 + 0.15).toFloat()
                    val fb = (p2 * 0.52f).coerceIn(0f, 0.6f)
                    val inPhL = (l + st.apL2 * fb).coerceIn(-2f, 2f)
                    val inPhR = (r + st.apR2 * fb).coerceIn(-2f, 2f)
                    // 2 étages passe-tout TDF-II stables
                    val outApL1 = -c * inPhL + st.apL1
                    st.apL1 = inPhL + c * outApL1
                    val outApL2 = -c * outApL1 + st.apL2
                    st.apL2 = outApL1 + c * outApL2
                    val outApR1 = -c * inPhR + st.apR1
                    st.apR1 = inPhR + c * outApR1
                    val outApR2 = -c * outApR1 + st.apR2
                    st.apR2 = outApR1 + c * outApR2
                    wl = (l + outApL2) * 0.55f
                    wr = (r + outApR2) * 0.55f
                }

                FxType.DISTORTION -> {
                    val gain = 1.2f + p1 * 10f
                    val dL = tanh((l * gain).toDouble()).toFloat()
                    val dR = tanh((r * gain).toDouble()).toFloat()
                    val alpha = (0.08f + p2 * 0.82f).coerceIn(0.05f, 0.95f)
                    st.lpL += alpha * (dL - st.lpL)
                    st.lpR += alpha * (dR - st.lpR)
                    wl = st.lpL
                    wr = st.lpR
                }

                FxType.BITCRUSHER -> {
                    val levels = (64f - p1 * 56f).coerceIn(4f, 64f)
                    val hold = (1 + (p2 * 14f).toInt()).coerceIn(1, 16)
                    if (st.holdCounter <= 0) {
                        st.holdL = round(l * levels) / levels
                        st.holdR = round(r * levels) / levels
                        st.holdCounter = hold
                    }
                    st.holdCounter--
                    wl = st.holdL
                    wr = st.holdR
                }

                FxType.COMPRESSOR -> {
                    val thresh = (0.85f - p1 * 0.62f).coerceIn(0.16f, 0.9f)
                    val ratio = 1f + p2 * 8f
                    val peak = maxOf(abs(l), abs(r))
                    // Attaque ~12 ms / Relâchement ~140 ms (calibrés à sampleRate, sans pompage sur graves)
                    val attCoeff = (1.0 - exp(-1.0 / (sampleRate * 0.012))).toFloat()
                    val relCoeff = (1.0 - exp(-1.0 / (sampleRate * 0.140))).toFloat()
                    val coeff = if (peak > st.env) attCoeff else relCoeff
                    st.env += coeff * (peak - st.env)
                    val gain = if (st.env > thresh) {
                        val over = st.env - thresh
                        (thresh + over / ratio) / st.env.coerceAtLeast(1e-5f)
                    } else 1f
                    val makeup = 1f + p1 * 0.25f
                    wl = l * gain * makeup
                    wr = r * gain * makeup
                }

                FxType.EQ3 -> {
                    // Graves (< 240 Hz) + Aigus (> 2.8 kHz) + Médiums calibrés sur sampleRate
                    val lowGain = 0.25f + p1 * 1.45f
                    val highGain = 0.25f + p2 * 1.45f
                    val lowAlpha = (2.0 * PI * 240.0 / sampleRate).toFloat().coerceIn(0.005f, 0.45f)
                    val highAlpha = (2.0 * PI * 2800.0 / sampleRate).toFloat().coerceIn(0.05f, 0.85f)
                    st.lpL += lowAlpha * (l - st.lpL)
                    st.lpR += lowAlpha * (r - st.lpR)
                    st.hpL += highAlpha * (l - st.hpL)
                    st.hpR += highAlpha * (r - st.hpR)
                    val hiL = l - st.hpL
                    val hiR = r - st.hpR
                    val midL = l - st.lpL - hiL
                    val midR = r - st.lpR - hiR
                    wl = st.lpL * lowGain + midL + hiL * highGain
                    wr = st.lpR * lowGain + midR + hiR * highGain
                }

                FxType.DJ_FILTER -> {
                    val q = (1f - p2 * 0.82f).coerceIn(0.22f, 1f)
                    if (p1 < 0.48f) {
                        val norm = (p1 / 0.48f).coerceIn(0.02f, 1f)
                        val cutoff = 90f + norm * norm * 12000f
                        val f = sin(PI * cutoff / sampleRate).toFloat().coerceIn(0.005f, 0.72f)
                        for (step in 0 until 2) {
                            st.bpL = (st.bpL + f * (l - st.lpL - q * st.bpL)).coerceIn(-3f, 3f)
                            st.lpL = (st.lpL + f * st.bpL).coerceIn(-3f, 3f)
                            st.bpR = (st.bpR + f * (r - st.lpR - q * st.bpR)).coerceIn(-3f, 3f)
                            st.lpR = (st.lpR + f * st.bpR).coerceIn(-3f, 3f)
                        }
                        wl = st.lpL
                        wr = st.lpR
                    } else if (p1 > 0.52f) {
                        val norm = ((p1 - 0.52f) / 0.48f).coerceIn(0.02f, 1f)
                        val cutoff = 80f + norm * norm * 6500f
                        val f = sin(PI * cutoff / sampleRate).toFloat().coerceIn(0.005f, 0.72f)
                        var hpOutL = 0f
                        var hpOutR = 0f
                        for (step in 0 until 2) {
                            hpOutL = l - st.lpL - q * st.bpL
                            st.bpL = (st.bpL + f * hpOutL).coerceIn(-3f, 3f)
                            st.lpL = (st.lpL + f * st.bpL).coerceIn(-3f, 3f)
                            hpOutR = r - st.lpR - q * st.bpR
                            st.bpR = (st.bpR + f * hpOutR).coerceIn(-3f, 3f)
                            st.lpR = (st.lpR + f * st.bpR).coerceIn(-3f, 3f)
                        }
                        wl = hpOutL
                        wr = hpOutR
                    }
                }

                FxType.GATE -> {
                    val thresh = 0.02f + p1 * 0.35f
                    val release = exp(-1.0 / ((0.02 + p2 * 0.25) * sampleRate)).toFloat()
                    val peak = maxOf(abs(l), abs(r))
                    if (peak > thresh) {
                        st.env = 1f
                    } else {
                        st.env *= release
                    }
                    wl = l * st.env
                    wr = r * st.env
                }

                FxType.SIDECHAIN -> {
                    val depth = p1.coerceIn(0f, 1f)
                    val gain = (1f - sidechainEnv * depth).coerceIn(0.05f, 1f)
                    wl = l * gain
                    wr = r * gain
                }

                FxType.STUTTER -> {
                    val div = when {
                        p1 < 0.33f -> 0.5f  // 1/8
                        p1 < 0.66f -> 0.25f // 1/16
                        else -> 0.125f      // 1/32
                    }
                    val loopLen = (beatSamples * div).toInt().coerceIn(256, st.delayLen - 1)
                    if (st.stutterPos == 0) {
                        st.delayL[st.delayWrite] = l
                        st.delayR[st.delayWrite] = r
                    }
                    val readIdx = (st.delayWrite - (loopLen - st.stutterPos) + st.delayLen) % st.delayLen
                    wl = st.delayL[readIdx]
                    wr = st.delayR[readIdx]
                    st.delayWrite = (st.delayWrite + 1) % st.delayLen
                    st.stutterPos = (st.stutterPos + 1) % loopLen
                }

                FxType.TAPE_STOP -> {
                    if (!st.wasTapeActive) {
                        st.wasTapeActive = true
                        st.tapeSpeed = 1.0
                        st.tapeReadPos = st.delayWrite.toDouble()
                    }
                    st.delayL[st.delayWrite] = l
                    st.delayR[st.delayWrite] = r
                    val brake = (0.000018 + (1f - p2) * 0.000085) * (0.4 + p1 * 1.4)
                    st.tapeSpeed = (st.tapeSpeed - brake).coerceAtLeast(0.0)
                    val offset = (st.delayWrite - st.tapeReadPos).let { d ->
                        var v = d % st.delayLen
                        if (v < 0.0) v += st.delayLen
                        v.coerceIn(0.0, (st.delayLen - 2).toDouble())
                    }
                    wl = readDelayLinear(st.delayL, st.delayWrite, offset) * st.tapeSpeed.toFloat()
                    wr = readDelayLinear(st.delayR, st.delayWrite, offset) * st.tapeSpeed.toFloat()
                    st.tapeReadPos += st.tapeSpeed
                    st.delayWrite = (st.delayWrite + 1) % st.delayLen
                }
            }

            // Anti-NaN guard
            if (!wl.isFinite()) wl = 0f
            if (!wr.isFinite()) wr = 0f
            l = l * (1f - mix) + wl * mix
            r = r * (1f - mix) + wr * mix
        }

        outL = l
        outR = r
    }

    private fun readDelayLinear(buf: FloatArray, writePos: Int, delaySamples: Double): Float {
        val len = buf.size
        val intD = delaySamples.toInt()
        val frac = (delaySamples - intD).toFloat()
        var i0 = writePos - intD
        while (i0 < 0) i0 += len
        if (i0 >= len) i0 %= len
        val i1 = if (i0 == 0) len - 1 else i0 - 1
        val s0 = buf[i0]
        val s1 = buf[i1]
        return s0 + (s1 - s0) * frac
    }
}
