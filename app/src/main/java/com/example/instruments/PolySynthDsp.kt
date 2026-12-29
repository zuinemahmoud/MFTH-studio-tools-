package com.example.instruments

import com.example.audio.FastDsp
import kotlin.math.PI
import kotlin.math.abs

/**
 * Synthétiseur polyphonique 8 voix temps réel — zéro allocation, zéro verrou, zéro trigonométrie lourde.
 * - Oscillateurs PolyBLEP anti-aliasés (scie / carré) + unisson (1-3)
 * - Vol de voix avec fondu court anti-clic (3-4 ms)
 * - Enveloppes >= 3 ms précalculées (zéro exp() par échantillon)
 * - Lissage 1-pôle sur le filtre, la résonance et le volume
 * - Garde NaN/Inf réinitialisant le filtre SVF concerné
 * - Marge >= 6 dB par voix
 */
class PolySynthDsp(private val sampleRate: Int) {
    private class SynthVoice {
        @JvmField var active = false
        @JvmField var held = false
        @JvmField var midiNote = 60
        @JvmField var cents = 0f
        @JvmField var baseFreq = 261.63f
        @JvmField var velocity = 0.8f
        @JvmField var gateSamplesLeft = 0L
        @JvmField var age = 0L
        @JvmField var phase1 = FloatArray(3)
        @JvmField var phase2 = 0f
        @JvmField var subPhase = 0f
        @JvmField var env1 = 0f
        @JvmField var env1Stage = 0 // 0=idle,1=A,2=D,3=S,4=R
        @JvmField var env2 = 0f
        @JvmField var env2Stage = 0
        @JvmField var lp = 0f
        @JvmField var bp = 0f
        // Fondu anti-clic lors du vol de voix
        @JvmField var stealingFade = false
        @JvmField var stealGain = 1f
        @JvmField var pendingMidi = 60
        @JvmField var pendingCents = 0f
        @JvmField var pendingVel = 0.8f
        @JvmField var pendingGate = 0L
    }

    private val voices = Array(MAX_VOICES) { SynthVoice() }
    private var voiceAge = 0L
    private var lfo1Phase = 0f
    private var lfo2Phase = 0f
    private var rng = 0x9E3779B97F4A7C15uL

    private val invSr = 1f / sampleRate.coerceAtLeast(8000)
    private val maxCutoffHz = sampleRate * 0.43f
    private val maxEcoCutoffHz = sampleRate * 0.28f
    private val piOverSr = (PI / sampleRate.coerceAtLeast(8000)).toFloat()
    private val piOverTwoSr = (PI / (2.0 * sampleRate.coerceAtLeast(8000))).toFloat()
    private val minEnvSamples = FastDsp.minEnvelopeSamples(sampleRate, 3f)
    private val stealFadeStep = 1f / FastDsp.minEnvelopeSamples(sampleRate, 4f)
    private val paramSmoothCoeff = FastDsp.smoothingCoeff(12f, sampleRate)

    /** Mode éco (téléphones 2 Go RAM) : max 6 voix, max 2 unissons, SVF simple passe. */
    @JvmField var ecoMode: Boolean = false
    @JvmField var maxVoicesCap: Int = MAX_VOICES

    private var smoothCutoffHz = 3200f
    private var smoothResonance = 0.28f
    private var smoothVolume = 0.78f

    // Coefficients précalculés (zéro exp() / pow() par échantillon)
    private var osc2Ratio = FastDsp.pitchRatioFromCents(700f)
    private var lastOsc2Semi = 7
    private var e1AttackStep = 1f / (8f * 0.001f * sampleRate).coerceAtLeast(minEnvSamples)
    private var e1DecayMult = FastDsp.decayMultiplierMs(260f, sampleRate)
    private var e1ReleaseMult = FastDsp.decayMultiplierMs(280f, sampleRate)
    private var e2AttackStep = 1f / (12f * 0.001f * sampleRate).coerceAtLeast(minEnvSamples)
    private var e2DecayMult = FastDsp.decayMultiplierMs(300f, sampleRate)
    private var e2ReleaseMult = FastDsp.decayMultiplierMs(260f, sampleRate)
    private var lastE1A = -1f
    private var lastE1D = -1f
    private var lastE1R = -1f
    private var lastE2A = -1f
    private var lastE2D = -1f
    private var lastE2R = -1f

    @JvmField var osc1Wave: WaveType = WaveType.SAW
    @JvmField var osc2Wave: WaveType = WaveType.SQUARE
    @JvmField var oscMix: Float = 0.45f
    @JvmField var osc2Semi: Int = 7
    @JvmField var subLevel: Float = 0.22f
    @JvmField var noiseLevel: Float = 0.05f
    @JvmField var unisonVoices: Int = 2
    @JvmField var detuneCents: Float = 14f
    @JvmField var filterMode: FilterMode = FilterMode.LP
    @JvmField var cutoffHz: Float = 3200f
    @JvmField var resonance: Float = 0.28f
    @JvmField var env1A = 8f
    @JvmField var env1D = 260f
    @JvmField var env1S = 0.65f
    @JvmField var env1R = 280f
    @JvmField var env2A = 12f
    @JvmField var env2D = 300f
    @JvmField var env2S = 0.25f
    @JvmField var env2R = 260f
    @JvmField var env2FilterAmt = 0.45f
    @JvmField var lfo1SyncDiv = 1f
    @JvmField var lfo1Amount = 0.12f
    @JvmField var lfo2SyncDiv = 0.5f
    @JvmField var lfo2Amount = 0.08f
    @JvmField var holdEnabled = false
    @JvmField var volume = 0.78f

    // Matrice de modulation (3 emplacements pré-alloués)
    @JvmField var modSrc = Array(3) { ModSource.NONE }
    @JvmField var modDst = Array(3) { ModDest.NONE }
    @JvmField var modAmt = FloatArray(3)
    private var hasActiveMod = false

    private var cachedBpm = 120
    private var beatsPerSec = 2f

    fun applyParams(p: SynthParams) {
        osc1Wave = p.osc1Wave
        osc2Wave = p.osc2Wave
        oscMix = p.oscMix.coerceIn(0f, 1f)
        osc2Semi = p.osc2Semi.coerceIn(-24, 24)
        subLevel = p.subLevel.coerceIn(0f, 1f)
        noiseLevel = p.noiseLevel.coerceIn(0f, 0.8f)
        unisonVoices = p.unisonVoices.coerceIn(1, 3)
        detuneCents = p.detuneCents.coerceIn(0f, 60f)
        filterMode = p.filterMode
        cutoffHz = p.cutoffHz.coerceIn(80f, 16000f)
        resonance = p.resonance.coerceIn(0f, 0.90f)
        env1A = p.env1AttackMs.coerceIn(3f, 2000f)
        env1D = p.env1DecayMs.coerceIn(20f, 2500f)
        env1S = p.env1Sustain.coerceIn(0f, 1f)
        env1R = p.env1ReleaseMs.coerceIn(3f, 3000f)
        env2A = p.env2AttackMs.coerceIn(3f, 2000f)
        env2D = p.env2DecayMs.coerceIn(20f, 2500f)
        env2S = p.env2Sustain.coerceIn(0f, 1f)
        env2R = p.env2ReleaseMs.coerceIn(3f, 3000f)
        env2FilterAmt = p.env2FilterAmt.coerceIn(-1f, 1f)
        lfo1SyncDiv = p.lfo1SyncDiv.coerceIn(0.125f, 8f)
        lfo1Amount = p.lfo1Amount.coerceIn(0f, 1f)
        lfo2SyncDiv = p.lfo2SyncDiv.coerceIn(0.125f, 8f)
        lfo2Amount = p.lfo2Amount.coerceIn(0f, 1f)
        holdEnabled = p.holdEnabled
        volume = p.volume.coerceIn(0f, 1.5f)
        var anyMod = false
        for (i in 0 until 3) {
            val s = p.modSlots.getOrNull(i)
            val src = s?.source ?: ModSource.NONE
            val dst = s?.dest ?: ModDest.NONE
            val amt = s?.amount ?: 0f
            modSrc[i] = src
            modDst[i] = dst
            modAmt[i] = amt
            if (src != ModSource.NONE && dst != ModDest.NONE && abs(amt) > 0.001f) anyMod = true
        }
        hasActiveMod = anyMod
        recomputeCoeffsIfNeeded()
    }

    private fun recomputeCoeffsIfNeeded() {
        if (osc2Semi != lastOsc2Semi) {
            lastOsc2Semi = osc2Semi
            osc2Ratio = FastDsp.pitchRatioFromCents(osc2Semi * 100f)
        }
        if (env1A != lastE1A) {
            lastE1A = env1A
            e1AttackStep = 1f / (env1A * 0.001f * sampleRate).coerceAtLeast(minEnvSamples)
        }
        if (env1D != lastE1D) {
            lastE1D = env1D
            e1DecayMult = FastDsp.decayMultiplierMs(env1D, sampleRate)
        }
        if (env1R != lastE1R) {
            lastE1R = env1R
            e1ReleaseMult = FastDsp.decayMultiplierMs(env1R, sampleRate)
        }
        if (env2A != lastE2A) {
            lastE2A = env2A
            e2AttackStep = 1f / (env2A * 0.001f * sampleRate).coerceAtLeast(minEnvSamples)
        }
        if (env2D != lastE2D) {
            lastE2D = env2D
            e2DecayMult = FastDsp.decayMultiplierMs(env2D, sampleRate)
        }
        if (env2R != lastE2R) {
            lastE2R = env2R
            e2ReleaseMult = FastDsp.decayMultiplierMs(env2R, sampleRate)
        }
    }

    fun setBpm(bpm: Int) {
        val safe = bpm.coerceIn(40, 240)
        if (safe != cachedBpm) {
            cachedBpm = safe
            beatsPerSec = safe / 60f
        }
    }

    fun activeVoiceCount(): Int {
        var count = 0
        val cap = maxVoicesCap.coerceIn(2, MAX_VOICES)
        for (i in 0 until cap) {
            if (voices[i].active) count++
        }
        return count
    }

    private fun startVoiceImmediate(v: SynthVoice, midiNote: Int, centsOffset: Float, velocity: Float, gateSamples: Long) {
        v.active = true
        v.held = true
        v.stealingFade = false
        v.stealGain = 1f
        v.midiNote = midiNote
        v.cents = centsOffset
        v.baseFreq = FastDsp.midiToFreq(midiNote, centsOffset).coerceIn(32f, 4200f)
        v.velocity = velocity.coerceIn(0.05f, 1f)
        v.gateSamplesLeft = gateSamples.coerceAtLeast(0L)
        v.age = ++voiceAge
        v.env1Stage = 1
        v.env2Stage = 1
        v.env1 = 0f
        v.env2 = 0f
        v.lp = 0f
        v.bp = 0f
    }

    fun noteOn(midiNote: Int, centsOffset: Float, velocity: Float, gateSamples: Long = 0L) {
        recomputeCoeffsIfNeeded()
        val cap = (if (ecoMode) minOf(maxVoicesCap, 6) else maxVoicesCap).coerceIn(2, MAX_VOICES)
        // Recherche indexée (zéro allocation de lambda/itérateur)
        var freeIdx = -1
        for (i in 0 until cap) {
            if (!voices[i].active) {
                freeIdx = i
                break
            }
        }
        if (freeIdx >= 0) {
            startVoiceImmediate(voices[freeIdx], midiNote, centsOffset, velocity, gateSamples)
            return
        }
        // Vol de voix : choisit la plus faible/ancienne et applique un fondu court anti-clic
        var bestIdx = 0
        var lowestScore = Float.MAX_VALUE
        val denom = (voiceAge + 1L).toFloat()
        for (i in 0 until cap) {
            val v = voices[i]
            val score = v.env1 * 10f + (v.age.toFloat() / denom) + (if (v.stealingFade) -5f else 0f)
            if (score < lowestScore) {
                lowestScore = score
                bestIdx = i
            }
        }
        val chosen = voices[bestIdx]
        chosen.stealingFade = true
        chosen.pendingMidi = midiNote
        chosen.pendingCents = centsOffset
        chosen.pendingVel = velocity
        chosen.pendingGate = gateSamples
    }

    fun noteOff(midiNote: Int) {
        if (holdEnabled) return
        for (i in 0 until MAX_VOICES) {
            val v = voices[i]
            if (v.active && v.midiNote == midiNote && v.held) {
                v.held = false
                v.env1Stage = 4
                v.env2Stage = 4
            }
        }
    }

    fun releaseAllNotes() {
        for (i in 0 until MAX_VOICES) {
            val v = voices[i]
            if (v.active) {
                v.held = false
                v.env1Stage = 4
                v.env2Stage = 4
            }
        }
    }

    fun panic() {
        for (i in 0 until MAX_VOICES) {
            val v = voices[i]
            v.active = false
            v.held = false
            v.stealingFade = false
            v.stealGain = 1f
            v.env1 = 0f
            v.env2 = 0f
            v.env1Stage = 0
            v.env2Stage = 0
            v.lp = 0f
            v.bp = 0f
        }
    }

    private fun nextNoise(): Float {
        rng = rng xor (rng shr 12)
        rng = rng xor (rng shl 25)
        rng = rng xor (rng shr 27)
        val v = (rng * 2685821657736338717uL) shr 40
        return (v.toFloat() / 8388608f) - 1f
    }

    private fun oscSample(wave: WaveType, phase: Float, dt: Float): Float = when (wave) {
        WaveType.SAW -> phase * 2f - 1f - FastDsp.polyBlep(phase, dt)
        WaveType.SQUARE -> {
            var sq = if (phase < 0.5f) 1f else -1f
            sq += FastDsp.polyBlep(phase, dt)
            val p2 = if (phase >= 0.5f) phase - 0.5f else phase + 0.5f
            sq -= FastDsp.polyBlep(p2, dt)
            sq * 0.80f
        }
        WaveType.TRIANGLE -> 1f - 4f * abs(phase - 0.5f)
        WaveType.SINE, WaveType.SUB -> FastDsp.fastSin01(phase)
    }

    fun processSample(): Float {
        // Lissage des paramètres globaux (sauté quand convergé)
        if (abs(cutoffHz - smoothCutoffHz) > 0.2f) {
            smoothCutoffHz += (cutoffHz - smoothCutoffHz) * paramSmoothCoeff
        }
        if (abs(resonance - smoothResonance) > 0.0005f) {
            smoothResonance += (resonance - smoothResonance) * paramSmoothCoeff
        }
        if (abs(volume - smoothVolume) > 0.0005f) {
            smoothVolume += (volume - smoothVolume) * paramSmoothCoeff
        }

        // LFO synchronisés au tempo (table sinus)
        var lfo1 = 0f
        var lfo2 = 0f
        if (hasActiveMod) {
            lfo1Phase += (beatsPerSec / lfo1SyncDiv) * invSr
            if (lfo1Phase >= 1f) lfo1Phase -= 1f
            lfo2Phase += (beatsPerSec / lfo2SyncDiv) * invSr
            if (lfo2Phase >= 1f) lfo2Phase -= 1f
            lfo1 = FastDsp.fastSin01(lfo1Phase) * lfo1Amount
            lfo2 = FastDsp.fastSin01(lfo2Phase) * lfo2Amount
        }

        var sum = 0f
        val uni = if (ecoMode) minOf(unisonVoices, 2) else unisonVoices
        val invUni = 1f / uni
        val q = (1f - smoothResonance * 0.80f).coerceIn(0.24f, 1f)
        val cutMax = if (ecoMode) maxEcoCutoffHz else maxCutoffHz
        val srFactor = if (ecoMode) piOverSr else piOverTwoSr
        val fMax = if (ecoMode) 0.56f else 0.72f
        val filterPasses = if (ecoMode) 1 else 2

        for (i in 0 until MAX_VOICES) {
            val v = voices[i]
            if (!v.active) continue

            if (v.stealingFade) {
                v.stealGain -= stealFadeStep
                if (v.stealGain <= 0f) {
                    startVoiceImmediate(v, v.pendingMidi, v.pendingCents, v.pendingVel, v.pendingGate)
                    continue
                }
            }

            if (v.gateSamplesLeft > 0L) {
                v.gateSamplesLeft--
                if (v.gateSamplesLeft == 0L && !holdEnabled) {
                    v.held = false
                    v.env1Stage = 4
                    v.env2Stage = 4
                }
            }

            // Enveloppe 1 (Ampli) sans exp() ni lambda
            when (v.env1Stage) {
                1 -> {
                    v.env1 += e1AttackStep
                    if (v.env1 >= 1f) {
                        v.env1 = 1f
                        v.env1Stage = 2
                    }
                }
                2 -> {
                    v.env1 = env1S + (v.env1 - env1S) * e1DecayMult
                    if (abs(v.env1 - env1S) < 0.002f) {
                        v.env1 = env1S
                        v.env1Stage = 3
                    }
                }
                3 -> v.env1 = env1S
                4 -> {
                    v.env1 *= e1ReleaseMult
                    if (v.env1 < 0.0008f) {
                        v.env1 = 0f
                        v.env1Stage = 0
                        v.active = false
                        continue
                    }
                }
                else -> {
                    v.active = false
                    continue
                }
            }

            // Enveloppe 2 (Filtre / Mod)
            when (v.env2Stage) {
                1 -> {
                    v.env2 += e2AttackStep
                    if (v.env2 >= 1f) {
                        v.env2 = 1f
                        v.env2Stage = 2
                    }
                }
                2 -> {
                    v.env2 = env2S + (v.env2 - env2S) * e2DecayMult
                    if (abs(v.env2 - env2S) < 0.002f) {
                        v.env2 = env2S
                        v.env2Stage = 3
                    }
                }
                3 -> v.env2 = env2S
                4 -> {
                    v.env2 *= e2ReleaseMult
                    if (v.env2 < 0.0008f) {
                        v.env2 = 0f
                        v.env2Stage = 0
                    }
                }
                else -> v.env2 = 0f
            }

            // Matrice de modulation (bypassée si aucun slot actif)
            var cutMod = v.env2 * env2FilterAmt * 2.2f
            var pitchModCents = 0f
            var ampMod = 1f
            var detuneMod = 0f
            if (hasActiveMod) {
                for (m in 0 until 3) {
                    val srcVal = when (modSrc[m]) {
                        ModSource.NONE -> continue
                        ModSource.LFO1 -> lfo1
                        ModSource.LFO2 -> lfo2
                        ModSource.ENV2 -> v.env2
                        ModSource.VEL -> v.velocity
                    }
                    val weighted = srcVal * modAmt[m]
                    when (modDst[m]) {
                        ModDest.NONE -> Unit
                        ModDest.CUTOFF -> cutMod += weighted * 2.2f
                        ModDest.PITCH -> pitchModCents += weighted * 200f
                        ModDest.AMP -> ampMod += weighted * 0.45f
                        ModDest.DETUNE -> detuneMod += weighted * 30f
                    }
                }
            }

            val effFreq = if (pitchModCents == 0f) {
                v.baseFreq
            } else {
                (v.baseFreq * FastDsp.pitchRatioFromCents(pitchModCents)).coerceIn(28f, 6000f)
            }

            // Oscillateur 1 avec unisson (PolyBLEP + LUT cents)
            var o1 = 0f
            val effDetune = (detuneCents + detuneMod).coerceIn(0f, 80f)
            val halfSpan = (uni - 1) * 0.5f
            for (u in 0 until uni) {
                val uFreq = if (uni == 1 || effDetune < 0.5f) {
                    effFreq
                } else {
                    effFreq * FastDsp.pitchRatioFromCents((u - halfSpan) * effDetune)
                }
                val dt1 = (uFreq * invSr).coerceIn(1e-5f, 0.45f)
                var p1 = v.phase1[u] + dt1
                if (p1 >= 1f) p1 -= 1f
                v.phase1[u] = p1
                o1 += oscSample(osc1Wave, p1, dt1)
            }
            o1 *= invUni

            // Oscillateur 2 (PolyBLEP)
            val dt2 = (effFreq * osc2Ratio * invSr).coerceIn(1e-5f, 0.45f)
            v.phase2 += dt2
            if (v.phase2 >= 1f) v.phase2 -= 1f
            val o2 = oscSample(osc2Wave, v.phase2, dt2)

            // Sub + Bruit
            val subDt = effFreq * 0.5f * invSr
            v.subPhase += subDt
            if (v.subPhase >= 1f) v.subPhase -= 1f
            val sub = if (subLevel > 0.005f) FastDsp.fastSin01(v.subPhase) * subLevel else 0f
            val nz = if (noiseLevel > 0.005f) nextNoise() * noiseLevel else 0f

            var raw = (o1 * (1f - oscMix) + o2 * oscMix) * 0.78f + sub * 0.34f + nz
            if (!raw.isFinite()) raw = 0f

            // Filtre SVF LP / HP / BP (1x éco 2 Go, 2x normal) + garde NaN/Inf + anti-dénormalisé
            val modCutoff = (smoothCutoffHz * (1f + cutMod)).coerceIn(80f, cutMax)
            val fNorm = modCutoff * srFactor
            val f = (fNorm - fNorm * fNorm * fNorm * 0.16666667f).coerceIn(0.005f, fMax)
            var hpOut = 0f
            for (step in 0 until filterPasses) {
                hpOut = raw - v.lp - q * v.bp
                v.bp = (v.bp + f * hpOut).coerceIn(-3f, 3f)
                v.lp = (v.lp + f * v.bp).coerceIn(-3f, 3f)
            }
            v.lp = FastDsp.flushDenormal(v.lp)
            v.bp = FastDsp.flushDenormal(v.bp)
            if (!v.lp.isFinite() || !v.bp.isFinite()) {
                v.lp = 0f
                v.bp = 0f
                hpOut = 0f
            }
            val filtered = when (filterMode) {
                FilterMode.LP -> v.lp
                FilterMode.HP -> hpOut
                FilterMode.BP -> v.bp
            }

            // Marge propre pour les accords (0.34f par voix : évite l'écrasement saturé à 6–8 notes)
            sum += filtered * v.env1 * v.velocity * v.stealGain * ampMod.coerceIn(0.2f, 1.5f) * 0.34f
        }

        return FastDsp.softLimit(sum * smoothVolume)
    }

    companion object {
        const val MAX_VOICES = 8
    }
}
