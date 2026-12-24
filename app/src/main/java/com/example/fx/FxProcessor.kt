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
                    val mod = (sin(st.lfoPhase * 2.0 * PI) * 0.5 + 0.5).toFloat()
                    val depth = (0.004f + p2 * 0.016f) * sampleRate
                    val dL = (0.012f * sampleRate + mod * depth).toInt().coerceIn(64, st.delayLen - 2)
                    val dR = (0.012f * sampleRate + (1f - mod) * depth).toInt().coerceIn(64, st.delayLen - 2)
                    st.delayL[st.delayWrite] = l
                    st.delayR[st.delayWrite] = r
                    val riL = (st.delayWrite - dL + st.delayLen) % st.delayLen
                    val riR = (st.delayWrite - dR + st.delayLen) % st.delayLen
                    wl = st.delayL[riL]
                    wr = st.delayR[riR]
                    st.delayWrite = (st.delayWrite + 1) % st.delayLen
                }

                FxType.FLANGER -> {
                    val rateHz = 0.12 + p1 * 2.2
                    st.lfoPhase += rateHz / sampleRate
                    if (st.lfoPhase >= 1.0) st.lfoPhase -= 1.0
                    val mod = (sin(st.lfoPhase * 2.0 * PI) * 0.5 + 0.5).toFloat()
                    val dSamples = (sampleRate * (0.0008f + mod * 0.006f)).toInt().coerceIn(8, 1024)
                    val ri = (st.delayWrite - dSamples + st.delayLen) % st.delayLen
                    val fb = (p2 * 0.78f).coerceIn(0f, 0.8f)
                    wl = st.delayL[ri]
                    wr = st.delayR[ri]
                    st.delayL[st.delayWrite] = (l + wl * fb).coerceIn(-2f, 2f)
                    st.delayR[st.delayWrite] = (r + wr * fb).coerceIn(-2f, 2f)
                    st.delayWrite = (st.delayWrite + 1) % st.delayLen
                }

                FxType.PHASER -> {
                    val rateHz = 0.18 + p1 * 3.5
                    st.lfoPhase += rateHz / sampleRate
                    if (st.lfoPhase >= 1.0) st.lfoPhase -= 1.0
                    val c = ((sin(st.lfoPhase * 2.0 * PI) * 0.5 + 0.5) * 0.72 + 0.12).toFloat()
                    val fb = p2 * 0.6f
                    val inPhL = l + st.apL2 * fb
                    val inPhR = r + st.apR2 * fb
                    st.apL1 = c * (inPhL - st.apL1) + st.apL1 * 0.5f
                    st.apL2 = c * (st.apL1 - st.apL2) + st.apL2 * 0.5f
                    st.apR1 = c * (inPhR - st.apR1) + st.apR1 * 0.5f
                    st.apR2 = c * (st.apR1 - st.apR2) + st.apR2 * 0.5f
                    wl = (l - st.apL2) * 0.8f
                    wr = (r - st.apR2) * 0.8f
                }

                FxType.DISTORTION -> {
                    val gain = 1.2f + p1 * 12f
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
                    val thresh = (0.85f - p1 * 0.68f).coerceIn(0.12f, 0.9f)
                    val ratio = 1f + p2 * 9f
                    val peak = maxOf(abs(l), abs(r))
                    val coeff = if (peak > st.env) 0.12f else 0.004f
                    st.env += coeff * (peak - st.env)
                    val gain = if (st.env > thresh) {
                        val over = st.env - thresh
                        (thresh + over / ratio) / st.env.coerceAtLeast(1e-5f)
                    } else 1f
                    val makeup = 1f + p1 * 0.45f
                    wl = l * gain * makeup
                    wr = r * gain * makeup
                }

                FxType.EQ3 -> {
                    // Graves (LP 260 Hz) + Aigus (HP) + Médiums
                    val lowGain = 0.2f + p1 * 1.6f
                    val highGain = 0.2f + p2 * 1.6f
                    val lowAlpha = 0.032f
                    val highAlpha = 0.26f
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
                    val q = (1f - p2 * 0.85f).coerceIn(0.15f, 1f)
                    if (p1 < 0.48f) {
                        // Passe-bas
                        val norm = (p1 / 0.48f).coerceIn(0.02f, 1f)
                        val cutoff = 90f + norm * norm * 12000f
                        val f = (2.0 * sin(PI * cutoff / sampleRate)).toFloat().coerceIn(0.01f, 1.3f)
                        st.bpL += f * (l - st.lpL - q * st.bpL)
                        st.lpL += f * st.bpL
                        st.bpR += f * (r - st.lpR - q * st.bpR)
                        st.lpR += f * st.bpR
                        wl = st.lpL
                        wr = st.lpR
                    } else if (p1 > 0.52f) {
                        // Passe-haut
                        val norm = ((p1 - 0.52f) / 0.48f).coerceIn(0.02f, 1f)
                        val cutoff = 80f + norm * norm * 6500f
                        val f = (2.0 * sin(PI * cutoff / sampleRate)).toFloat().coerceIn(0.01f, 1.3f)
                        val hpOutL = l - st.lpL - q * st.bpL
                        st.bpL += f * hpOutL
                        st.lpL += f * st.bpL
                        val hpOutR = r - st.lpR - q * st.bpR
                        st.bpR += f * hpOutR
                        st.lpR += f * st.bpR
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
                    val ri = ((st.tapeReadPos.toInt() % st.delayLen) + st.delayLen) % st.delayLen
                    wl = st.delayL[ri] * st.tapeSpeed.toFloat()
                    wr = st.delayR[ri] * st.tapeSpeed.toFloat()
                    st.tapeReadPos += st.tapeSpeed
                    st.delayWrite = (st.delayWrite + 1) % st.delayLen
                }
            }

            // Anti-NaN guard
            if (wl.isNaN()) wl = 0f
            if (wr.isNaN()) wr = 0f
            l = l * (1f - mix) + wl * mix
            r = r * (1f - mix) + wr * mix
        }

        outL = l
        outR = r
    }
}
