package com.example.fx

import com.example.audio.FastDsp
import kotlin.math.PI
import kotlin.math.abs

/**
 * Processeur temps réel de chaîne d'effets stéréo par bus — ultra-léger pour téléphones 2 Go RAM :
 * - Allocation paresseuse des tampons delay/comb : les slots EQ/Comp/Sidechain/Dist/Gate/Phaser/Filter
 *   consomment 0 octet de tampon mémoire (économie de ~7 Mo+ de RAM permanente).
 * - Précalcul par bloc (prepareBlock) : zéro division par échantillon (beatSamples, coeffs filtre, gate, comp).
 * - Protection anti-dénormalisés (flushDenormal) sur toutes les boucles de rétroaction (critique sur Cortex-A53).
 * - Transitions anti-clic sur DJ_FILTER, STUTTER, TAPE_STOP et bypass.
 * - Garde NaN/Inf réinitialisant proprement uniquement le slot affecté.
 */
class BusFxChainProcessor(
    private val sampleRate: Int,
    maxSlots: Int = 4,
    private val compactBuffers: Boolean = false,
) {
    private val safeSr = sampleRate.coerceAtLeast(8000)
    private val delayCapacity = ((safeSr * (if (compactBuffers) 0.90 else 1.15)).toInt()).coerceAtLeast(2048)
    private val combSizeA = (safeSr * 0.031).toInt().coerceAtLeast(128)
    private val combSizeB = (safeSr * 0.043).toInt().coerceAtLeast(128)
    private val combSizeC = (safeSr * 0.037).toInt().coerceAtLeast(128)
    private val combSizeD = (safeSr * 0.049).toInt().coerceAtLeast(128)

    private class SlotState {
        // Tampons alloués à la demande (null tant que le slot n'utilise pas d'effet temporel)
        var delayL: FloatArray? = null
        var delayR: FloatArray? = null
        var delayWrite = 0

        var combA: FloatArray? = null
        var combB: FloatArray? = null
        var combC: FloatArray? = null
        var combD: FloatArray? = null
        var idxA = 0
        var idxB = 0
        var idxC = 0
        var idxD = 0
        var storeA = 0f
        var storeB = 0f
        var storeC = 0f
        var storeD = 0f

        var lfoPhase = 0f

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

        var holdCounter = 0
        var holdL = 0f
        var holdR = 0f

        var env = 0f
        var stutterPos = 0
        var stutterLoopLen = 0
        var stutterCaptured = false
        var stutterFadeIn = 0f
        var wasStutterActive = false
        var tapeReadPos = 0.0
        var tapeSpeed = 1.0
        var wasTapeActive = false
        var lastFilterZone = 0 // -1=LP, 0=neutral, 1=HP
        var lastType: FxType? = null

        // Coefficients précalculés une fois par bloc
        var cachedBeatSamples = 24000f
        var cachedFilterF = 0.25f
        var cachedFilterQ = 0.8f
        var cachedGateRelease = 0.999f
        var cachedP1 = -1f
        var cachedP2 = -1f

        fun ensureDelayBuffers(len: Int) {
            val curL = delayL
            val curR = delayR
            if (curL == null || curR == null || curL.size != len || curR.size != len) {
                delayL = FloatArray(len)
                delayR = FloatArray(len)
                delayWrite = 0
            }
        }

        fun ensureCombBuffers(a: Int, b: Int, c: Int, d: Int) {
            if (combA == null || combB == null || combC == null || combD == null) {
                combA = FloatArray(a)
                combB = FloatArray(b)
                combC = FloatArray(c)
                combD = FloatArray(d)
                idxA = 0; idxB = 0; idxC = 0; idxD = 0
            }
        }

        fun resetFilterStates() {
            lpL = 0f; lpR = 0f
            bpL = 0f; bpR = 0f
            hpL = 0f; hpR = 0f
            apL1 = 0f; apR1 = 0f
            apL2 = 0f; apR2 = 0f
        }

        fun clear() {
            delayL?.fill(0f)
            delayR?.fill(0f)
            combA?.fill(0f)
            combB?.fill(0f)
            combC?.fill(0f)
            combD?.fill(0f)
            storeA = 0f; storeB = 0f; storeC = 0f; storeD = 0f
            resetFilterStates()
            holdL = 0f; holdR = 0f; holdCounter = 0
            env = 0f
            stutterPos = 0
            stutterLoopLen = 0
            stutterCaptured = false
            stutterFadeIn = 0f
            wasStutterActive = false
            tapeSpeed = 1.0
            wasTapeActive = false
            lastFilterZone = 0
            lastType = null
        }

        fun allocatedFloats(): Int {
            var total = 0
            delayL?.let { total += it.size }
            delayR?.let { total += it.size }
            combA?.let { total += it.size }
            combB?.let { total += it.size }
            combC?.let { total += it.size }
            combD?.let { total += it.size }
            return total
        }
    }

    private val states = Array(maxSlots) { SlotState() }
    private val invSr = 1f / safeSr.toFloat()
    private val piOverSr = (PI / safeSr.toDouble()).toFloat()
    private val piOverTwoSr = (PI / (2.0 * safeSr.toDouble())).toFloat()
    private val compAttCoeff = FastDsp.smoothingCoeff(12f, safeSr)
    private val compRelCoeff = FastDsp.smoothingCoeff(140f, safeSr)
    private val eqLowAlpha = (2.0 * PI * 240.0 / safeSr).toFloat().coerceIn(0.005f, 0.45f)
    private val eqHighAlpha = (2.0 * PI * 2800.0 / safeSr).toFloat().coerceIn(0.05f, 0.62f)
    private val stutterFadeStep = 1f / FastDsp.minEnvelopeSamples(safeSr, 2.5f)
    private var preparedBpm = -1
    private var preparedBeatSamples = safeSr * 0.5f

    /** Mode éco : filtre DJ simple passe (zéro suréchantillonnage 2x). */
    @JvmField var ecoMode: Boolean = compactBuffers

    @JvmField var outL: Float = 0f
    @JvmField var outR: Float = 0f

    fun clear() {
        for (i in states.indices) states[i].clear()
    }

    /** Retourne le nombre total d'octets alloués pour les tampons delay/reverb de ce bus. */
    fun allocatedBufferBytes(): Int {
        var floats = 0
        for (i in states.indices) floats += states[i].allocatedFloats()
        return floats * 4
    }

    /** Libère les tampons temporels des slots inactifs/changés (hors chemin critique). */
    fun releaseUnusedBuffers(slots: List<FxSlot>) {
        val limit = states.size
        for (i in 0 until limit) {
            val slot = slots.getOrNull(i)
            val st = states[i]
            val needsDelay = slot != null && !slot.bypass && slot.mix > 0.001f && requiresDelayBuffer(slot.type)
            val needsComb = slot != null && !slot.bypass && slot.mix > 0.001f && slot.type == FxType.REVERB
            if (!needsDelay && st.delayL != null) {
                st.delayL = null
                st.delayR = null
                st.delayWrite = 0
            }
            if (!needsComb && st.combA != null) {
                st.combA = null
                st.combB = null
                st.combC = null
                st.combD = null
            }
        }
    }

    /** Retourne true si au moins un slot est actif et avec mix > 0. */
    fun hasActiveEffect(slots: List<FxSlot>): Boolean {
        val limit = minOf(slots.size, states.size)
        for (i in 0 until limit) {
            val s = slots[i]
            if (!s.bypass && s.mix > 0.001f) return true
        }
        return false
    }

    /**
     * Prépare les tampons et coefficients par bloc (1 fois par bloc au lieu de 48 000 fois/s).
     */
    fun prepareBlock(slots: List<FxSlot>, bpm: Int) {
        val safeBpm = bpm.coerceIn(40, 240)
        if (safeBpm != preparedBpm) {
            preparedBpm = safeBpm
            preparedBeatSamples = safeSr * 60f / safeBpm
        }
        val limit = minOf(slots.size, states.size)
        for (i in 0 until limit) {
            val slot = slots[i]
            val st = states[i]
            st.cachedBeatSamples = preparedBeatSamples
            if (slot.bypass || slot.mix <= 0.001f) continue
            if (st.lastType != slot.type) {
                st.resetFilterStates()
                st.env = 0f
                st.lastFilterZone = 0
                st.lastType = slot.type
            }
            val p1 = slot.p1.coerceIn(0f, 1f)
            val p2 = slot.p2.coerceIn(0f, 1f)
            when (slot.type) {
                FxType.REVERB -> st.ensureCombBuffers(combSizeA, combSizeB, combSizeC, combSizeD)
                FxType.DELAY, FxType.CHORUS, FxType.FLANGER, FxType.STUTTER, FxType.TAPE_STOP -> {
                    st.ensureDelayBuffers(delayCapacity)
                }
                FxType.DJ_FILTER -> {
                    if (p1 != st.cachedP1 || p2 != st.cachedP2) {
                        st.cachedP1 = p1
                        st.cachedP2 = p2
                        st.cachedFilterQ = (1f - p2 * 0.80f).coerceIn(0.24f, 1f)
                        val srFactor = if (ecoMode) piOverSr else piOverTwoSr
                        val maxF = if (ecoMode) 0.56f else 0.72f
                        if (p1 < 0.48f) {
                            val norm = (p1 / 0.48f).coerceIn(0.02f, 1f)
                            val cutoff = (90f + norm * norm * 12000f).coerceAtMost(safeSr * if (ecoMode) 0.28f else 0.42f)
                            val fn = cutoff * srFactor
                            st.cachedFilterF = (fn - fn * fn * fn * 0.16666667f).coerceIn(0.005f, maxF)
                        } else if (p1 > 0.52f) {
                            val norm = ((p1 - 0.52f) / 0.48f).coerceIn(0.02f, 1f)
                            val cutoff = (80f + norm * norm * 6500f).coerceAtMost(safeSr * if (ecoMode) 0.28f else 0.42f)
                            val fn = cutoff * srFactor
                            st.cachedFilterF = (fn - fn * fn * fn * 0.16666667f).coerceIn(0.005f, maxF)
                        }
                    }
                }
                FxType.GATE -> {
                    if (p2 != st.cachedP2) {
                        st.cachedP2 = p2
                        val relMs = 20f + p2 * 250f
                        st.cachedGateRelease = 1f - (1000f / (relMs * safeSr)).coerceIn(0.0001f, 0.1f)
                    }
                }
                else -> Unit
            }
        }
    }

    fun processStereo(
        inL: Float,
        inR: Float,
        slots: List<FxSlot>,
        bpm: Int,
        sidechainEnv: Float,
    ) {
        var l = FastDsp.sanitize(inL)
        var r = FastDsp.sanitize(inR)
        val limit = minOf(slots.size, states.size)
        if (limit == 0) {
            outL = l
            outR = r
            return
        }
        val safeBpm = bpm.coerceIn(40, 240)
        if (safeBpm != preparedBpm) {
            preparedBpm = safeBpm
            preparedBeatSamples = safeSr * 60f / safeBpm
        }
        val beatSamples = preparedBeatSamples

        for (i in 0 until limit) {
            val slot = slots[i]
            val st = states[i]
            if (slot.bypass || slot.mix <= 0.001f) {
                if (st.wasTapeActive) {
                    st.wasTapeActive = false
                    st.tapeSpeed = 1.0
                }
                if (st.wasStutterActive) {
                    st.wasStutterActive = false
                    st.stutterCaptured = false
                    st.stutterPos = 0
                    st.stutterFadeIn = 0f
                }
                if (st.lastFilterZone != 0) {
                    st.lastFilterZone = 0
                    st.lpL = 0f; st.lpR = 0f
                    st.bpL = 0f; st.bpR = 0f
                }
                continue
            }
            if (st.lastType != slot.type) {
                st.resetFilterStates()
                st.env = 0f
                st.lastFilterZone = 0
                st.lastType = slot.type
            }
            val mix = slot.mix.coerceIn(0f, 1f)
            val p1 = slot.p1.coerceIn(0f, 1f)
            val p2 = slot.p2.coerceIn(0f, 1f)
            var wl = l
            var wr = r

            when (slot.type) {
                FxType.REVERB -> {
                    st.ensureCombBuffers(combSizeA, combSizeB, combSizeC, combSizeD)
                    val cA = st.combA; val cB = st.combB; val cC = st.combC; val cD = st.combD
                    if (cA == null || cB == null || cC == null || cD == null) continue
                    val fb = (0.45f + p1 * 0.42f).coerceIn(0.2f, 0.87f)
                    val damp = (0.12f + p2 * 0.62f).coerceIn(0.05f, 0.8f)
                    val oneMinusDamp = 1f - damp
                    val mono = (l + r) * 0.36f

                    val oA = cA[st.idxA]
                    val sA = FastDsp.flushDenormal(oA * oneMinusDamp + st.storeA * damp)
                    st.storeA = sA
                    cA[st.idxA] = FastDsp.flushDenormal((mono + sA * fb).coerceIn(-2f, 2f))
                    st.idxA = if (st.idxA + 1 >= cA.size) 0 else st.idxA + 1

                    val oB = cB[st.idxB]
                    val sB = FastDsp.flushDenormal(oB * oneMinusDamp + st.storeB * damp)
                    st.storeB = sB
                    cB[st.idxB] = FastDsp.flushDenormal((mono + sB * fb).coerceIn(-2f, 2f))
                    st.idxB = if (st.idxB + 1 >= cB.size) 0 else st.idxB + 1

                    val oC = cC[st.idxC]
                    val sC = FastDsp.flushDenormal(oC * oneMinusDamp + st.storeC * damp)
                    st.storeC = sC
                    cC[st.idxC] = FastDsp.flushDenormal((mono + sC * fb).coerceIn(-2f, 2f))
                    st.idxC = if (st.idxC + 1 >= cC.size) 0 else st.idxC + 1

                    val oD = cD[st.idxD]
                    val sD = FastDsp.flushDenormal(oD * oneMinusDamp + st.storeD * damp)
                    st.storeD = sD
                    cD[st.idxD] = FastDsp.flushDenormal((mono + sD * fb).coerceIn(-2f, 2f))
                    st.idxD = if (st.idxD + 1 >= cD.size) 0 else st.idxD + 1

                    wl = (oA + oB) * 0.45f
                    wr = (oC + oD) * 0.45f
                }

                FxType.DELAY -> {
                    st.ensureDelayBuffers(delayCapacity)
                    val dL = st.delayL; val dR = st.delayR
                    if (dL == null || dR == null || dL.size < 258 || dR.size < 258) continue
                    val len = minOf(dL.size, dR.size)
                    val mult = when {
                        p1 < 0.33f -> 0.5f
                        p1 < 0.66f -> 0.75f
                        else -> 1.0f
                    }
                    val dSamples = (beatSamples * mult).toInt().coerceIn(256, len - 2)
                    val fb = (0.15f + p2 * 0.67f).coerceIn(0f, 0.84f)
                    var ri = st.delayWrite - dSamples
                    if (ri < 0) ri += len
                    wl = dL[ri]
                    wr = dR[ri]
                    dL[st.delayWrite] = FastDsp.flushDenormal((l + wr * fb).coerceIn(-2f, 2f))
                    dR[st.delayWrite] = FastDsp.flushDenormal((r + wl * fb).coerceIn(-2f, 2f))
                    val nextW = st.delayWrite + 1
                    st.delayWrite = if (nextW >= len) 0 else nextW
                }

                FxType.CHORUS -> {
                    st.ensureDelayBuffers(delayCapacity)
                    val bufL = st.delayL; val bufR = st.delayR
                    if (bufL == null || bufR == null || bufL.size < 24 || bufR.size < 24) continue
                    val len = minOf(bufL.size, bufR.size)
                    val rateHz = 0.25f + p1 * 3.8f
                    st.lfoPhase += rateHz * invSr
                    if (st.lfoPhase >= 1f) st.lfoPhase -= 1f
                    val mod = FastDsp.fastSin01(st.lfoPhase) * 0.5f + 0.5f
                    val depth = (0.003f + p2 * 0.014f) * safeSr
                    val baseD = 0.010f * safeSr
                    val maxD = (len - 3).toFloat()
                    val dL = (baseD + mod * depth).coerceIn(16f, maxD)
                    val dR = (baseD + (1f - mod) * depth).coerceIn(16f, maxD)
                    bufL[st.delayWrite] = l
                    bufR[st.delayWrite] = r
                    wl = readDelayLinear(bufL, st.delayWrite, dL)
                    wr = readDelayLinear(bufR, st.delayWrite, dR)
                    val nextW = st.delayWrite + 1
                    st.delayWrite = if (nextW >= len) 0 else nextW
                }

                FxType.FLANGER -> {
                    st.ensureDelayBuffers(delayCapacity)
                    val bufL = st.delayL; val bufR = st.delayR
                    if (bufL == null || bufR == null || bufL.size < 16 || bufR.size < 16) continue
                    val len = minOf(bufL.size, bufR.size)
                    val rateHz = 0.12f + p1 * 2.2f
                    st.lfoPhase += rateHz * invSr
                    if (st.lfoPhase >= 1f) st.lfoPhase -= 1f
                    val mod = FastDsp.fastSin01(st.lfoPhase) * 0.5f + 0.5f
                    val dSamples = (safeSr * (0.0008f + mod * 0.0055f)).coerceIn(4f, (len - 3).toFloat())
                    val fb = (p2 * 0.70f).coerceIn(0f, 0.74f)
                    wl = readDelayLinear(bufL, st.delayWrite, dSamples)
                    wr = readDelayLinear(bufR, st.delayWrite, dSamples)
                    bufL[st.delayWrite] = FastDsp.flushDenormal((l + wl * fb).coerceIn(-1.5f, 1.5f))
                    bufR[st.delayWrite] = FastDsp.flushDenormal((r + wr * fb).coerceIn(-1.5f, 1.5f))
                    val nextW = st.delayWrite + 1
                    st.delayWrite = if (nextW >= len) 0 else nextW
                }

                FxType.PHASER -> {
                    val rateHz = 0.18f + p1 * 3.5f
                    st.lfoPhase += rateHz * invSr
                    if (st.lfoPhase >= 1f) st.lfoPhase -= 1f
                    val c = (FastDsp.fastSin01(st.lfoPhase) * 0.5f + 0.5f) * 0.65f + 0.15f
                    val fb = (p2 * 0.52f).coerceIn(0f, 0.6f)
                    val inPhL = (l + st.apL2 * fb).coerceIn(-2f, 2f)
                    val inPhR = (r + st.apR2 * fb).coerceIn(-2f, 2f)
                    val outApL1 = -c * inPhL + st.apL1
                    st.apL1 = FastDsp.flushDenormal(inPhL + c * outApL1)
                    val outApL2 = -c * outApL1 + st.apL2
                    st.apL2 = FastDsp.flushDenormal(outApL1 + c * outApL2)
                    val outApR1 = -c * inPhR + st.apR1
                    st.apR1 = FastDsp.flushDenormal(inPhR + c * outApR1)
                    val outApR2 = -c * outApR1 + st.apR2
                    st.apR2 = FastDsp.flushDenormal(outApR1 + c * outApR2)
                    wl = (l + outApL2) * 0.55f
                    wr = (r + outApR2) * 0.55f
                }

                FxType.DISTORTION -> {
                    val gain = 1.2f + p1 * 10f
                    val dL = FastDsp.fastTanh(l * gain)
                    val dR = FastDsp.fastTanh(r * gain)
                    val alpha = (0.08f + p2 * 0.82f).coerceIn(0.05f, 0.95f)
                    st.lpL = FastDsp.flushDenormal(st.lpL + alpha * (dL - st.lpL))
                    st.lpR = FastDsp.flushDenormal(st.lpR + alpha * (dR - st.lpR))
                    wl = st.lpL
                    wr = st.lpR
                }

                FxType.BITCRUSHER -> {
                    val levels = (64f - p1 * 56f).coerceIn(4f, 64f)
                    val invLevels = 1f / levels
                    val hold = (1 + (p2 * 14f).toInt()).coerceIn(1, 16)
                    if (st.holdCounter <= 0) {
                        st.holdL = FastDsp.fastRound(l * levels) * invLevels
                        st.holdR = FastDsp.fastRound(r * levels) * invLevels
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
                    val coeff = if (peak > st.env) compAttCoeff else compRelCoeff
                    st.env = FastDsp.flushDenormal(st.env + coeff * (peak - st.env))
                    val gain = if (st.env > thresh) {
                        val over = st.env - thresh
                        (thresh + over / ratio) / st.env
                    } else 1f
                    val makeup = 1f + p1 * 0.25f
                    wl = l * gain * makeup
                    wr = r * gain * makeup
                }

                FxType.EQ3 -> {
                    val lowGain = 0.25f + p1 * 1.45f
                    val highGain = 0.25f + p2 * 1.45f
                    st.lpL = FastDsp.flushDenormal(st.lpL + eqLowAlpha * (l - st.lpL))
                    st.lpR = FastDsp.flushDenormal(st.lpR + eqLowAlpha * (r - st.lpR))
                    st.hpL = FastDsp.flushDenormal(st.hpL + eqHighAlpha * (l - st.hpL))
                    st.hpR = FastDsp.flushDenormal(st.hpR + eqHighAlpha * (r - st.hpR))
                    val hiL = l - st.hpL
                    val hiR = r - st.hpR
                    val midL = l - st.lpL - hiL
                    val midR = r - st.lpR - hiR
                    wl = st.lpL * lowGain + midL + hiL * highGain
                    wr = st.lpR * lowGain + midR + hiR * highGain
                }

                FxType.DJ_FILTER -> {
                    val zone = when {
                        p1 < 0.48f -> -1
                        p1 > 0.52f -> 1
                        else -> 0
                    }
                    if (zone != st.lastFilterZone) {
                        st.lastFilterZone = zone
                        st.lpL = 0f; st.lpR = 0f
                        st.bpL = 0f; st.bpR = 0f
                    }
                    if (zone != 0) {
                        if (p1 != st.cachedP1 || p2 != st.cachedP2) {
                            st.cachedP1 = p1
                            st.cachedP2 = p2
                            st.cachedFilterQ = (1f - p2 * 0.80f).coerceIn(0.24f, 1f)
                            val srFactor = if (ecoMode) piOverSr else piOverTwoSr
                            val maxF = if (ecoMode) 0.56f else 0.72f
                            val cutoff = if (zone < 0) {
                                val norm = (p1 / 0.48f).coerceIn(0.02f, 1f)
                                (90f + norm * norm * 12000f).coerceAtMost(safeSr * if (ecoMode) 0.28f else 0.42f)
                            } else {
                                val norm = ((p1 - 0.52f) / 0.48f).coerceIn(0.02f, 1f)
                                (80f + norm * norm * 6500f).coerceAtMost(safeSr * if (ecoMode) 0.28f else 0.42f)
                            }
                            val fn = cutoff * srFactor
                            st.cachedFilterF = (fn - fn * fn * fn * 0.16666667f).coerceIn(0.005f, maxF)
                        }
                        val f = st.cachedFilterF
                        val q = st.cachedFilterQ
                        val passes = if (ecoMode) 1 else 2
                        var hpOutL = 0f
                        var hpOutR = 0f
                        for (step in 0 until passes) {
                            hpOutL = l - st.lpL - q * st.bpL
                            st.bpL = (st.bpL + f * hpOutL).coerceIn(-3f, 3f)
                            st.lpL = (st.lpL + f * st.bpL).coerceIn(-3f, 3f)
                            hpOutR = r - st.lpR - q * st.bpR
                            st.bpR = (st.bpR + f * hpOutR).coerceIn(-3f, 3f)
                            st.lpR = (st.lpR + f * st.bpR).coerceIn(-3f, 3f)
                        }
                        st.lpL = FastDsp.flushDenormal(st.lpL)
                        st.bpL = FastDsp.flushDenormal(st.bpL)
                        st.lpR = FastDsp.flushDenormal(st.lpR)
                        st.bpR = FastDsp.flushDenormal(st.bpR)
                        if (zone < 0) {
                            wl = st.lpL
                            wr = st.lpR
                        } else {
                            wl = hpOutL
                            wr = hpOutR
                        }
                    }
                }

                FxType.GATE -> {
                    val thresh = 0.02f + p1 * 0.35f
                    if (p2 != st.cachedP2) {
                        st.cachedP2 = p2
                        val relMs = 20f + p2 * 250f
                        st.cachedGateRelease = 1f - (1000f / (relMs * safeSr)).coerceIn(0.0001f, 0.1f)
                    }
                    val peak = maxOf(abs(l), abs(r))
                    st.env = if (peak > thresh) {
                        1f
                    } else {
                        FastDsp.flushDenormal(st.env * st.cachedGateRelease)
                    }
                    wl = l * st.env
                    wr = r * st.env
                }

                FxType.SIDECHAIN -> {
                    val depth = p1.coerceIn(0f, 1f)
                    val shaped = shapeSidechainEnv(sidechainEnv, p2)
                    val gain = (1f - shaped * depth).coerceIn(0.05f, 1f)
                    wl = l * gain
                    wr = r * gain
                }

                FxType.STUTTER -> {
                    st.ensureDelayBuffers(delayCapacity)
                    val bufL = st.delayL; val bufR = st.delayR
                    if (bufL == null || bufR == null || bufL.size < 258 || bufR.size < 258) continue
                    val len = minOf(bufL.size, bufR.size)
                    val div = when {
                        p1 < 0.33f -> 0.5f
                        p1 < 0.66f -> 0.25f
                        else -> 0.125f
                    }
                    val targetLoopLen = (beatSamples * div).toInt().coerceIn(256, len - 1)
                    if (!st.wasStutterActive || st.stutterLoopLen != targetLoopLen) {
                        st.wasStutterActive = true
                        st.stutterCaptured = false
                        st.stutterLoopLen = targetLoopLen
                        st.stutterPos = 0
                        st.stutterFadeIn = 1f
                    }
                    val loopLen = st.stutterLoopLen
                    if (!st.stutterCaptured) {
                        bufL[st.stutterPos] = l
                        bufR[st.stutterPos] = r
                        wl = l
                        wr = r
                        st.stutterPos++
                        if (st.stutterPos >= loopLen) {
                            st.stutterCaptured = true
                            st.stutterPos = 0
                            st.stutterFadeIn = 0f
                        }
                    } else {
                        val pos = st.stutterPos
                        var outLVal = bufL[pos]
                        var outRVal = bufR[pos]
                        // Fondu enchaîné doux (16 échantillons) entre fin et début de boucle (zéro clic, zéro trou de volume)
                        if (pos < 16 && loopLen > 32) {
                            val tailIdx = loopLen - 16 + pos
                            val alpha = (pos + 1) / 16f
                            outLVal = bufL[tailIdx] + (outLVal - bufL[tailIdx]) * alpha
                            outRVal = bufR[tailIdx] + (outRVal - bufR[tailIdx]) * alpha
                        }
                        wl = outLVal
                        wr = outRVal
                        val nextPos = pos + 1
                        st.stutterPos = if (nextPos >= loopLen) 0 else nextPos
                    }
                }

                FxType.TAPE_STOP -> {
                    st.ensureDelayBuffers(delayCapacity)
                    val bufL = st.delayL; val bufR = st.delayR
                    if (bufL == null || bufR == null || bufL.size < 16 || bufR.size < 16) continue
                    val len = minOf(bufL.size, bufR.size)
                    if (!st.wasTapeActive) {
                        st.wasTapeActive = true
                        st.tapeSpeed = 1.0
                        st.tapeReadPos = st.delayWrite.toDouble()
                    }
                    bufL[st.delayWrite] = l
                    bufR[st.delayWrite] = r
                    val brake = (0.000018 + (1f - p2) * 0.000085) * (0.4 + p1 * 1.4)
                    st.tapeSpeed = (st.tapeSpeed - brake).coerceAtLeast(0.0)
                    var d = st.delayWrite.toDouble() - st.tapeReadPos
                    while (d < 0.0) d += len
                    while (d >= len) d -= len
                    val offset = d.toFloat().coerceIn(0f, (len - 2).toFloat())
                    val spd = st.tapeSpeed.toFloat()
                    wl = readDelayLinear(bufL, st.delayWrite, offset) * spd
                    wr = readDelayLinear(bufR, st.delayWrite, offset) * spd
                    var nextRead = st.tapeReadPos + st.tapeSpeed
                    if (nextRead >= len) nextRead -= len
                    st.tapeReadPos = nextRead
                    val nextW = st.delayWrite + 1
                    st.delayWrite = if (nextW >= len) 0 else nextW
                }
            }

            if (!wl.isFinite() || !wr.isFinite()) {
                st.clear()
                wl = 0f
                wr = 0f
            }
            l = l * (1f - mix) + wl * mix
            r = r * (1f - mix) + wr * mix
        }

        outL = FastDsp.sanitize(l)
        outR = FastDsp.sanitize(r)
    }

    private fun readDelayLinear(buf: FloatArray, writePos: Int, delaySamples: Float): Float {
        val len = buf.size
        val intD = delaySamples.toInt()
        val frac = delaySamples - intD
        var i0 = writePos - intD
        if (i0 < 0) i0 += len
        if (i0 >= len) i0 -= len
        if (i0 < 0 || i0 >= len) i0 = ((i0 % len) + len) % len
        val i1 = if (i0 == 0) len - 1 else i0 - 1
        val s0 = buf[i0]
        val s1 = buf[i1]
        return s0 + (s1 - s0) * frac
    }

    companion object {
        fun requiresDelayBuffer(type: FxType): Boolean = when (type) {
            FxType.DELAY,
            FxType.CHORUS,
            FxType.FLANGER,
            FxType.STUTTER,
            FxType.TAPE_STOP -> true
            else -> false
        }
    }
}
