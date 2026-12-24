package com.example.sequencer

import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.random.Random

/**
 * Fonctions mathématiques pures du séquenceur, testables unitairement sans Android.
 * Garantit la précision à l'échantillon près (aucune dérive de tempo).
 */
object SequencerMath {

    /**
     * Nombre exact d'échantillons par pas (en virgule flottante double pour éviter toute dérive sur 10+ min).
     */
    fun samplesPerStepDouble(
        sampleRate: Int,
        bpm: Int,
        stepsPerBeat: Int,
    ): Double {
        val safeRate = sampleRate.coerceAtLeast(8000).toDouble()
        val safeBpm = bpm.coerceIn(MIN_BPM, MAX_BPM).toDouble()
        val safeSpb = stepsPerBeat.coerceIn(1, 8).toDouble()
        return (safeRate * 60.0) / (safeBpm * safeSpb)
    }

    /**
     * Décalage de swing en fraction de pas pour les pas impairs (1, 3, 5...).
     * 50% -> 0.0, 66% -> +0.32, 75% -> +0.50 (limité à 0.45 pour rester propre).
     */
    fun swingOffsetFraction(stepIndex: Int, swingPercent: Int): Double {
        if (stepIndex % 2 == 0) return 0.0
        val norm = ((swingPercent.coerceIn(50, 75) - 50) / 25.0)
        return (norm * 0.42).coerceIn(0.0, 0.42)
    }

    /**
     * Facteur de vitesse de lecture pour un décalage en cents.
     * 100 cents = 1 demi-ton, 1200 cents = 1 octave.
     */
    fun pitchRatioFromCents(cents: Float): Float {
        val clamped = cents.coerceIn(-3600f, 3600f)
        return 2.0.pow(clamped / 1200.0).toFloat()
    }

    /**
     * Détermine si un pas doit se déclencher selon sa probabilité (0..1).
     */
    fun shouldTrigger(probability: Float, random: Random = Random.Default): Boolean {
        val p = probability.coerceIn(0f, 1f)
        if (p >= 0.999f) return true
        if (p <= 0.001f) return false
        return random.nextFloat() <= p
    }

    /**
     * Calcule la quantification lors de l'enregistrement en direct.
     * @param exactStepPosition position continue en pas (ex: 4.38)
     * @param trackLength longueur de la piste (1..64)
     * @param amount force de quantification (OFF = micro-offset préservé, 100% = calé pile)
     * @return Pair(stepIndex, microOffset)
     */
    fun quantizeHit(
        exactStepPosition: Double,
        trackLength: Int,
        amount: QuantizeAmount,
    ): Pair<Int, Float> {
        val len = trackLength.coerceIn(MIN_STEPS, MAX_STEPS)
        val wrapped = ((exactStepPosition % len) + len) % len
        val nearest = wrapped.roundToInt() % len
        var error = wrapped - nearest.toDouble()
        if (error > len / 2.0) error -= len
        if (error < -len / 2.0) error += len

        val retainedError = when (amount) {
            QuantizeAmount.OFF -> error
            QuantizeAmount.Q100 -> 0.0
            else -> error * (1.0 - amount.percent / 100.0)
        }
        return nearest to retainedError.toFloat().coerceIn(-0.45f, 0.45f)
    }

    /**
     * Décale circulairement les pas actifs d'une piste sur sa propre longueur (polyrythmie respectée).
     */
    fun shiftTrack(track: TrackData, delta: Int): TrackData {
        val len = track.safeLength
        val updated = track.steps.toMutableList()
        for (i in 0 until len) {
            val srcIdx = ((i - delta) % len + len) % len
            val src = track.stepAt(srcIdx)
            updated[i] = src.copy(index = i)
        }
        return track.copy(steps = updated)
    }

    /**
     * Inverse l'ordre des pas d'une piste sur sa propre longueur.
     */
    fun reverseTrack(track: TrackData): TrackData {
        val len = track.safeLength
        val updated = track.steps.toMutableList()
        for (i in 0 until len) {
            val src = track.stepAt(len - 1 - i)
            updated[i] = src.copy(index = i)
        }
        return track.copy(steps = updated)
    }

    /**
     * Vide tous les pas d'une piste.
     */
    fun clearTrack(track: TrackData): TrackData =
        track.copy(steps = List(MAX_STEPS) { StepData(index = it) })

    /**
     * Duplique la première moitié vers la seconde moitié (jusqu'à 64 pas max).
     */
    fun duplicateTrackHalf(track: TrackData): TrackData {
        val len = track.safeLength
        val newLen = (len * 2).coerceAtMost(MAX_STEPS)
        val updated = track.steps.toMutableList()
        for (i in len until newLen) {
            val src = track.stepAt(i - len)
            updated[i] = src.copy(index = i)
        }
        return track.copy(lengthSteps = newLen, steps = updated)
    }

    /**
     * Calcule les BPM à partir d'une liste d'horodatages (Tap Tempo).
     */
    fun computeTapBpm(timestampsMs: List<Long>): Int? {
        if (timestampsMs.size < 2) return null
        val intervals = mutableListOf<Long>()
        for (i in 1 until timestampsMs.size) {
            val dt = timestampsMs[i] - timestampsMs[i - 1]
            if (dt in 200L..2000L) intervals.add(dt)
        }
        if (intervals.isEmpty()) return null
        val avgMs = intervals.average()
        return (60000.0 / avgMs).roundToInt().coerceIn(MIN_BPM, MAX_BPM)
    }

    /**
     * Crée un groove initial immédiat pour que l'utilisateur entende un beat en 1 clic.
     */
    fun createStarterPattern(id: String, name: String): PatternData {
        val tracks = MutableList(TOTAL_PADS) { pad ->
            TrackData(padIndex = pad, lengthSteps = 16)
        }

        fun setSteps(pad: Int, spec: List<Pair<Int, Float>>, ratchets: Map<Int, Int> = emptyMap(), trackLen: Int = 16) {
            val steps = MutableList(MAX_STEPS) { StepData(index = it) }
            spec.forEach { (idx, vel) ->
                if (idx in 0 until MAX_STEPS) {
                    steps[idx] = steps[idx].copy(
                        active = true,
                        velocity = vel,
                        ratchet = ratchets[idx] ?: 1,
                    )
                }
            }
            tracks[pad] = TrackData(padIndex = pad, lengthSteps = trackLen, steps = steps)
        }

        // Kick (0) : punch syncopé
        setSteps(0, listOf(0 to 0.98f, 6 to 0.78f, 8 to 0.94f, 11 to 0.72f))
        // Snare (1) : backbeat classique
        setSteps(1, listOf(4 to 0.92f, 12 to 0.94f))
        // Clap (2) : couche sur le 12 et ghost
        setSteps(2, listOf(4 to 0.62f, 12 to 0.78f))
        // Charley fermé (4) : groove dynamique avec ratchet subtil au pas 14
        setSteps(
            4,
            listOf(
                0 to 0.80f, 2 to 0.56f, 4 to 0.78f, 6 to 0.58f,
                8 to 0.80f, 10 to 0.54f, 12 to 0.78f, 14 to 0.68f, 15 to 0.52f,
            ),
            ratchets = mapOf(14 to 2),
        )
        // Charley ouvert (5) : contre-temps
        setSteps(5, listOf(10 to 0.66f))
        // Perc 1 (9) : boucle polyrythmique de 12 pas !
        setSteps(9, listOf(0 to 0.68f, 3 to 0.55f, 7 to 0.72f, 10 to 0.58f), trackLen = 12)
        // Sub 808 (8) : répond au kick
        setSteps(8, listOf(0 to 0.82f, 8 to 0.76f))

        return PatternData(
            id = id,
            name = name,
            orderIndex = 0,
            lengthSteps = 16,
            timeSignature = TimeSignature(4, 4, false),
            tracks = tracks,
        )
    }
}
