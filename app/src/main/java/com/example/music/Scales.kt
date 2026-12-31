package com.example.music

import kotlin.math.pow

/**
 * Gammes occidentales, orientales et maqâms (intervalles en cents depuis la tonique).
 * 100 cents = 1 demi-ton, 50 cents = 1 quart de ton (ex: Rast, Bayati, Saba, Hijaz).
 */
enum class MusicalScale(
    val id: String,
    val label: String,
    val centsIntervals: FloatArray,
    val isMicrotonal: Boolean = false,
) {
    MINOR("minor", "Mineure", floatArrayOf(0f, 200f, 300f, 500f, 700f, 800f, 1000f)),
    MAJOR("major", "Majeure", floatArrayOf(0f, 200f, 400f, 500f, 700f, 900f, 1100f)),
    HARMONIC_MINOR("harmonic_min", "Mineure harm.", floatArrayOf(0f, 200f, 300f, 500f, 700f, 800f, 1100f)),
    MELODIC_MINOR("melodic_min", "Mineure mélod.", floatArrayOf(0f, 200f, 300f, 500f, 700f, 900f, 1100f)),
    DORIAN("dorian", "Dorien", floatArrayOf(0f, 200f, 300f, 500f, 700f, 900f, 1000f)),
    PHRYGIAN("phrygian", "Phrygien", floatArrayOf(0f, 100f, 300f, 500f, 700f, 800f, 1000f)),
    LYDIAN("lydian", "Lydien", floatArrayOf(0f, 200f, 400f, 600f, 700f, 900f, 1100f)),
    MIXOLYDIAN("mixolydian", "Mixolydien", floatArrayOf(0f, 200f, 400f, 500f, 700f, 900f, 1000f)),
    LOCRIAN("locrian", "Locrien", floatArrayOf(0f, 100f, 300f, 500f, 600f, 800f, 1000f)),
    BLUES("blues", "Blues", floatArrayOf(0f, 300f, 500f, 600f, 700f, 1000f)),
    PENTATONIC_MINOR("penta_min", "Penta min.", floatArrayOf(0f, 300f, 500f, 700f, 1000f)),
    PENTATONIC_MAJOR("penta_maj", "Penta maj.", floatArrayOf(0f, 200f, 400f, 700f, 900f)),
    WHOLE_TONE("whole_tone", "Par tons", floatArrayOf(0f, 200f, 400f, 600f, 800f, 1000f)),
    HIJAZ("hijaz", "Maqâm Hijaz", floatArrayOf(0f, 100f, 400f, 500f, 700f, 800f, 1000f)),
    BAYATI("bayati", "Maqâm Bayati", floatArrayOf(0f, 150f, 300f, 500f, 700f, 800f, 1000f), isMicrotonal = true),
    RAST("rast", "Maqâm Rast", floatArrayOf(0f, 200f, 350f, 500f, 700f, 900f, 1050f), isMicrotonal = true),
    SIKAH("sikah", "Maqâm Sikah", floatArrayOf(0f, 150f, 350f, 500f, 700f, 850f, 1050f), isMicrotonal = true),
    SABA("saba", "Maqâm Saba", floatArrayOf(0f, 150f, 300f, 400f, 700f, 800f, 1000f), isMicrotonal = true),
    NAHAWAND("nahawand", "Maqâm Nahawand", floatArrayOf(0f, 200f, 300f, 500f, 700f, 800f, 1100f)),
    KURD("kurd", "Maqâm Kurd", floatArrayOf(0f, 100f, 300f, 500f, 700f, 800f, 1000f)),
    AJAM("ajam", "Maqâm Ajam", floatArrayOf(0f, 200f, 400f, 500f, 700f, 900f, 1100f)),
    IN_SEN("in_sen", "In Sen (Japon)", floatArrayOf(0f, 100f, 500f, 700f, 1000f)),
    HIRAJOSHI("hirajoshi", "Hirajōshi", floatArrayOf(0f, 200f, 300f, 700f, 800f)),
    CHROMATIC("chromatic", "Chromatique", floatArrayOf(0f, 100f, 200f, 300f, 400f, 500f, 600f, 700f, 800f, 900f, 1000f, 1100f));

    companion object {
        fun fromId(id: String): MusicalScale = entries.firstOrNull { it.id == id } ?: MINOR
    }
}

object MusicTheory {
    val ROOT_NAMES = listOf("C", "C#", "D", "D#", "E", "F", "F#", "G", "G#", "A", "A#", "B")

    /** Fréquence en Hz depuis un numéro de note MIDI + décalage en cents (A4 = MIDI 69 = 440 Hz). */
    fun midiToFrequency(midiNote: Int, centsOffset: Float = 0f): Float {
        val semitones = (midiNote - 69) + centsOffset / 100.0
        return (440.0 * 2.0.pow(semitones / 12.0)).toFloat()
    }

    /**
     * Retourne la hauteur totale en (midiNote, centsOffset) d'un degré de la gamme
     * verrouillée sur (rootPitchClass, scale).
     */
    fun scaleDegreeToMidiCents(
        rootPitchClass: Int,
        scale: MusicalScale,
        baseOctave: Int,
        degree: Int,
    ): Pair<Int, Float> {
        val n = scale.centsIntervals.size
        val octShift = Math.floorDiv(degree, n)
        val degIdx = Math.floorMod(degree, n)
        val cents = scale.centsIntervals[degIdx]
        val semi = (cents / 100f).toInt()
        val remCents = cents - semi * 100f
        val midi = (baseOctave + 1 + octShift) * 12 + (rootPitchClass.coerceIn(0, 11)) + semi
        return midi.coerceIn(12, 108) to remCents
    }

    /**
     * Verrouille une note MIDI libre vers la note la plus proche de la gamme choisie
     * (en retournant la note et son décalage en cents pour préserver les quarts de ton).
     */
    fun quantizeMidiToScale(
        midiNote: Int,
        rootPitchClass: Int,
        scale: MusicalScale,
    ): Pair<Int, Float> {
        if (scale == MusicalScale.CHROMATIC) return midiNote to 0f
        val rel = Math.floorMod(midiNote - rootPitchClass, 12) * 100f
        val octBase = midiNote - Math.floorMod(midiNote - rootPitchClass, 12)
        var bestCents = scale.centsIntervals[0]
        var bestDist = Float.MAX_VALUE
        for (c in scale.centsIntervals) {
            val d = kotlin.math.abs(c - rel)
            val wrap = kotlin.math.min(d, 1200f - d)
            if (wrap < bestDist) {
                bestDist = wrap
                bestCents = c
            }
        }
        val semi = (bestCents / 100f).toInt()
        val rem = bestCents - semi * 100f
        return (octBase + semi).coerceIn(12, 108) to rem
    }

    /** Construit une triade ou septième diatonique sur un degré donné. */
    fun buildChord(
        rootPitchClass: Int,
        scale: MusicalScale,
        baseOctave: Int,
        degree: Int,
        includeSeventh: Boolean = false,
    ): List<Pair<Int, Float>> {
        val degrees = if (includeSeventh) listOf(0, 2, 4, 6) else listOf(0, 2, 4)
        return degrees.map { d -> scaleDegreeToMidiCents(rootPitchClass, scale, baseOctave, degree + d) }
    }

    fun noteLabel(midiNote: Int, centsOffset: Float = 0f): String {
        val pc = Math.floorMod(midiNote, 12)
        val oct = (midiNote / 12) - 1
        val quarterSuffix = if (kotlin.math.abs(centsOffset) >= 25f) "‡" else ""
        return "${ROOT_NAMES[pc]}$oct$quarterSuffix"
    }
}
