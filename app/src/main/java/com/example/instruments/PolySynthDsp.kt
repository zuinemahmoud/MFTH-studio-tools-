package com.example.instruments

import com.example.music.MusicTheory
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.tanh

/**
 * Synthétiseur polyphonique 8 voix temps réel — zéro allocation dans la boucle audio.
 * 2 oscillateurs, sub, bruit, unisson (1–3) avec désaccord, filtres LP/HP/BP,
 * 2 enveloppes ADSR, 2 LFO synchronisables au tempo, matrice de modulation (3 slots).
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
        @JvmField var phase1 = DoubleArray(3)
        @JvmField var phase2 = 0.0
        @JvmField var subPhase = 0.0
        @JvmField var env1 = 0f
        @JvmField var env1Stage = 0 // 0=idle,1=A,2=D,3=S,4=R
        @JvmField var env2 = 0f
        @JvmField var env2Stage = 0
        @JvmField var lp = 0f
        @JvmField var bp = 0f
    }

    private val voices = Array(MAX_VOICES) { SynthVoice() }
    private var voiceAge = 0L
    private var lfo1Phase = 0.0
    private var lfo2Phase = 0.0
    private var rng = 0x9E3779B97F4A7C15uL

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

    private var cachedBpm = 120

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
        resonance = p.resonance.coerceIn(0f, 0.9f)
        env1A = p.env1AttackMs.coerceIn(3f, 2000f)
        env1D = p.env1DecayMs.coerceIn(20f, 2500f)
        env1S = p.env1Sustain.coerceIn(0f, 1f)
        env1R = p.env1ReleaseMs.coerceIn(20f, 3000f)
        env2A = p.env2AttackMs.coerceIn(3f, 2000f)
        env2D = p.env2DecayMs.coerceIn(20f, 2500f)
        env2S = p.env2Sustain.coerceIn(0f, 1f)
        env2R = p.env2ReleaseMs.coerceIn(20f, 3000f)
        env2FilterAmt = p.env2FilterAmt.coerceIn(-1f, 1f)
        lfo1SyncDiv = p.lfo1SyncDiv.coerceIn(0.125f, 8f)
        lfo1Amount = p.lfo1Amount.coerceIn(0f, 1f)
        lfo2SyncDiv = p.lfo2SyncDiv.coerceIn(0.125f, 8f)
        lfo2Amount = p.lfo2Amount.coerceIn(0f, 1f)
        holdEnabled = p.holdEnabled
        volume = p.volume.coerceIn(0f, 1.5f)
        for (i in 0 until 3) {
            val s = p.modSlots.getOrNull(i)
            modSrc[i] = s?.source ?: ModSource.NONE
            modDst[i] = s?.dest ?: ModDest.NONE
            modAmt[i] = s?.amount ?: 0f
        }
    }

    fun setBpm(bpm: Int) {
        cachedBpm = bpm.coerceIn(40, 240)
    }

    fun noteOn(midiNote: Int, centsOffset: Float, velocity: Float, gateSamples: Long = 0L) {
        // Réutilise une voix inactive ou la même note, sinon vole la plus faible/ancienne proprement
        var chosen = voices.firstOrNull { !it.active }
        val stealing = chosen == null
        if (chosen == null) {
            chosen = voices.minByOrNull { it.env1 * 10f + (it.age.toFloat() / (voiceAge + 1f)) } ?: voices[0]
        }
        chosen.active = true
        chosen.held = true
        chosen.midiNote = midiNote
        chosen.cents = centsOffset
        chosen.baseFreq = MusicTheory.midiToFrequency(midiNote, centsOffset).coerceIn(32f, 4200f)
        chosen.velocity = velocity.coerceIn(0.05f, 1f)
        chosen.gateSamplesLeft = gateSamples.coerceAtLeast(0L)
        chosen.age = ++voiceAge
        chosen.env1Stage = 1
        chosen.env2Stage = 1
        if (stealing) {
            // Repart depuis zéro en douceur pour éviter un saut brutal sur l'attaque
            chosen.env1 *= 0.25f
        } else {
            chosen.env1 = 0f
            chosen.env2 = 0f
            chosen.lp = 0f
            chosen.bp = 0f
        }
    }

    fun noteOff(midiNote: Int) {
        if (holdEnabled) return
        for (v in voices) {
            if (v.active && v.midiNote == midiNote && v.held) {
                v.held = false
                v.env1Stage = 4
                v.env2Stage = 4
            }
        }
    }

    fun releaseAllNotes() {
        for (v in voices) {
            if (v.active) {
                v.held = false
                v.env1Stage = 4
                v.env2Stage = 4
            }
        }
    }

    fun panic() {
        for (v in voices) {
            v.active = false
            v.held = false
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

    private fun oscSample(wave: WaveType, phase: Double, dt: Double): Float = when (wave) {
        WaveType.SAW -> (phase * 2.0 - 1.0 - polyBlep(phase, dt)).toFloat()
        WaveType.SQUARE -> {
            var sq = if (phase < 0.5) 1.0 else -1.0
            sq += polyBlep(phase, dt)
            sq -= polyBlep((phase + 0.5) % 1.0, dt)
            (sq * 0.80).toFloat()
        }
        WaveType.TRIANGLE -> (1.0 - 4.0 * abs(phase - 0.5)).toFloat()
        WaveType.SINE, WaveType.SUB -> sin(phase * 2.0 * PI).toFloat()
    }

    fun processSample(): Float {
        // LFO synchronisés au tempo
        val beatsPerSec = cachedBpm / 60.0
        lfo1Phase += (beatsPerSec / lfo1SyncDiv) / sampleRate
        if (lfo1Phase >= 1.0) lfo1Phase -= 1.0
        lfo2Phase += (beatsPerSec / lfo2SyncDiv) / sampleRate
        if (lfo2Phase >= 1.0) lfo2Phase -= 1.0
        val lfo1 = sin(lfo1Phase * 2.0 * PI).toFloat() * lfo1Amount
        val lfo2 = sin(lfo2Phase * 2.0 * PI).toFloat() * lfo2Amount

        val osc2Ratio = 2.0.pow(osc2Semi / 12.0).toFloat()
        var sum = 0f
        val uni = unisonVoices

        for (v in voices) {
            if (!v.active) continue

            if (v.gateSamplesLeft > 0L) {
                v.gateSamplesLeft--
                if (v.gateSamplesLeft == 0L && !holdEnabled) {
                    v.held = false
                    v.env1Stage = 4
                    v.env2Stage = 4
                }
            }

            // Enveloppe 1 (Ampli)
            v.env1 = stepAdsr(v.env1, v.env1Stage, env1A, env1D, env1S, env1R) { v.env1Stage = it }
            if (v.env1Stage == 0) {
                v.active = false
                continue
            }
            // Enveloppe 2 (Filtre / Mod)
            v.env2 = stepAdsr(v.env2, v.env2Stage, env2A, env2D, env2S, env2R) { v.env2Stage = it }

            // Évalue matrice de modulation
            var cutMod = v.env2 * env2FilterAmt * 2.4f
            var pitchModCents = 0f
            var ampMod = 1f
            var detuneMod = 0f
            for (m in 0 until 3) {
                val srcVal = when (modSrc[m]) {
                    ModSource.NONE -> 0f
                    ModSource.LFO1 -> lfo1
                    ModSource.LFO2 -> lfo2
                    ModSource.ENV2 -> v.env2
                    ModSource.VEL -> v.velocity
                }
                val weighted = srcVal * modAmt[m]
                when (modDst[m]) {
                    ModDest.NONE -> Unit
                    ModDest.CUTOFF -> cutMod += weighted * 2.4f
                    ModDest.PITCH -> pitchModCents += weighted * 200f
                    ModDest.AMP -> ampMod += weighted * 0.45f
                    ModDest.DETUNE -> detuneMod += weighted * 30f
                }
            }

            val pitchFactor = 2.0.pow(pitchModCents / 1200.0).toFloat()
            val effFreq = (v.baseFreq * pitchFactor).coerceIn(28f, 6000f)

            // Oscillateur 1 avec unisson (PolyBLEP)
            var o1 = 0f
            val effDetune = (detuneCents + detuneMod).coerceIn(0f, 80f)
            for (u in 0 until uni) {
                val offsetCents = if (uni == 1) 0f else ((u - (uni - 1) * 0.5f) * effDetune)
                val uFreq = effFreq * 2.0.pow(offsetCents / 1200.0).toFloat()
                val dt1 = (uFreq.toDouble() / sampleRate).coerceIn(1e-5, 0.45)
                v.phase1[u] += dt1
                if (v.phase1[u] >= 1.0) v.phase1[u] -= 1.0
                o1 += oscSample(osc1Wave, v.phase1[u], dt1)
            }
            o1 /= uni

            // Oscillateur 2 (PolyBLEP)
            val dt2 = ((effFreq * osc2Ratio).toDouble() / sampleRate).coerceIn(1e-5, 0.45)
            v.phase2 += dt2
            if (v.phase2 >= 1.0) v.phase2 -= 1.0
            val o2 = oscSample(osc2Wave, v.phase2, dt2)

            // Sub + Bruit
            v.subPhase += (effFreq * 0.5) / sampleRate
            if (v.subPhase >= 1.0) v.subPhase -= 1.0
            val sub = sin(v.subPhase * 2.0 * PI).toFloat() * subLevel
            val nz = if (noiseLevel > 0.005f) nextNoise() * noiseLevel else 0f

            val raw = (o1 * (1f - oscMix) + o2 * oscMix) * 0.62f + sub * 0.32f + nz

            // Filtre SVF LP / HP / BP suréchantillonné 2x
            val modCutoff = (cutoffHz * (1f + cutMod)).coerceIn(80f, sampleRate * 0.43f)
            val f = sin(PI * modCutoff / sampleRate).toFloat().coerceIn(0.005f, 0.72f)
            val q = (1f - resonance * 0.82f).coerceIn(0.22f, 1f)
            var hpOut = 0f
            for (step in 0 until 2) {
                hpOut = raw - v.lp - q * v.bp
                v.bp = (v.bp + f * hpOut).coerceIn(-3f, 3f)
                v.lp = (v.lp + f * v.bp).coerceIn(-3f, 3f)
            }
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

            sum += filtered * v.env1 * v.velocity * ampMod.coerceIn(0.2f, 1.6f)
        }

        return tanh((sum * 0.38f * volume).toDouble()).toFloat()
    }

    private inline fun stepAdsr(
        env: Float,
        stage: Int,
        aMs: Float,
        dMs: Float,
        sLevel: Float,
        rMs: Float,
        onStage: (Int) -> Unit,
    ): Float = when (stage) {
        1 -> {
            val next = env + 1000f / (aMs * sampleRate)
            if (next >= 1f) {
                onStage(2)
                1f
            } else next
        }
        2 -> {
            val dc = exp(-4.5 / ((dMs / 1000.0) * sampleRate)).toFloat()
            val next = sLevel + (env - sLevel) * dc
            if (abs(next - sLevel) < 0.002f) {
                onStage(3)
                sLevel
            } else next
        }
        3 -> sLevel
        4 -> {
            val rc = exp(-4.5 / ((rMs / 1000.0) * sampleRate)).toFloat()
            val next = env * rc
            if (next < 0.0008f) {
                onStage(0)
                0f
            } else next
        }
        else -> 0f
    }

    companion object {
        const val MAX_VOICES = 8
    }
}
