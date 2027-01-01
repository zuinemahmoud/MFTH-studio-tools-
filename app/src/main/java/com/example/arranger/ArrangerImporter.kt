package com.example.arranger

import com.example.export.MidiFileCodec
import com.example.sequencer.MAX_BPM
import com.example.sequencer.MAX_STEPS
import com.example.sequencer.MIN_BPM
import com.example.sequencer.PatternData
import com.example.sequencer.StepData
import com.example.sequencer.TOTAL_PADS
import com.example.sequencer.TimeSignature
import com.example.sequencer.TrackData
import java.util.UUID
import kotlin.math.ceil
import kotlin.math.roundToInt

/**
 * Importateur audio/MIDI dédié à l'Arrangeur (LOT 3) :
 * - Cale les fichiers WAV/MP3 sur la grille tempo du projet sans détruire les originaux.
 * - Analyse les fichiers MIDI multipistes sans troncature à 16 pas pour produire des blocs
 *   Batterie (PatternData + PatternBlock) et des blocs MIDI (Basse / Synthé) calés sur le tempo.
 */
object ArrangerImporter {

    data class ImportedMidiArrangementResult(
        val detectedBpm: Int?,
        val totalSteps: Int,
        val drumPattern: PatternData?,
        val bassNotes: List<ArrangerMidiNote>,
        val synthNotes: List<ArrangerMidiNote>,
        val totalEvents: Int,
    )

    /**
     * Déduit un éventuel BPM inscrit dans le nom d'un fichier (ex. "loop_124bpm.wav" ou "128_bpm").
     */
    fun inferBpmFromName(name: String): Int? {
        val regex = Regex(
            """(?:^|[^0-9])(\d{2,3})[\s_-]*bpm(?:[^0-9]|$)|(?:^|[^0-9])bpm[\s_-]*(\d{2,3})(?:[^0-9]|$)""",
            RegexOption.IGNORE_CASE,
        )
        val match = regex.find(name) ?: return null
        val raw = (match.groupValues[1].ifBlank { match.groupValues[2] }).toIntOrNull() ?: return null
        return raw.takeIf { it in MIN_BPM..MAX_BPM }
    }

    /**
     * Calcule la durée en pas sur la timeline pour un sample audio importé selon le tempo du projet.
     * Aligne proprement sur la mesure ou le temps le plus proche pour les boucles.
     */
    fun computeSyncedAudioLengthSteps(
        durationMs: Long,
        projectBpm: Int,
        stepsPerBar: Int,
        stepsPerBeat: Int,
    ): Int {
        if (durationMs <= 0L) return stepsPerBar.coerceAtLeast(1)
        val spb = stepsPerBeat.coerceAtLeast(1)
        val barSteps = stepsPerBar.coerceAtLeast(1)
        val rawSteps = ((durationMs.toDouble() / 1000.0) * (projectBpm.coerceIn(MIN_BPM, MAX_BPM).toDouble() / 60.0) * spb.toDouble())
        return when {
            rawSteps >= barSteps * 0.75 -> {
                val bars = ceil(rawSteps / barSteps.toDouble()).toInt().coerceAtLeast(1)
                bars * barSteps
            }
            else -> {
                val beats = ceil(rawSteps / spb.toDouble()).toInt().coerceAtLeast(1)
                beats * spb
            }
        }
    }

    /**
     * Parse un fichier MIDI complet (.mid) sur toute sa longueur réelle (pas limité à 16 pas),
     * en convertissant les ticks PPQ vers la grille du projet.
     */
    fun parseMidiForArranger(
        data: ByteArray,
        patternName: String = "Import MIDI",
        stepsPerBar: Int = 16,
        stepsPerBeat: Int = 4,
    ): Result<ImportedMidiArrangementResult> = runCatching {
        require(data.size >= 14) { "Fichier MIDI trop court ou invalide." }
        val headerTag = String(data, 0, 4, Charsets.US_ASCII)
        require(headerTag == "MThd") { "En-tête MThd manquant (pas un fichier .mid valide)." }
        val headerLen = readInt32(data, 4).coerceAtLeast(6)
        val trackCount = readInt16(data, 10).coerceIn(0, 64)
        val division = readInt16(data, 12).coerceAtLeast(24)
        val spb = stepsPerBeat.coerceAtLeast(1)
        val ticksPerStep = (division.toDouble() / spb.toDouble()).coerceAtLeast(1.0)

        var pos = (8L + headerLen.toLong()).coerceAtMost(data.size.toLong()).toInt()
        var parsedBpm: Int? = null
        val drumHits = mutableListOf<Triple<Int, Int, Float>>()
        val bassNotes = mutableListOf<ArrangerMidiNote>()
        val synthNotes = mutableListOf<ArrangerMidiNote>()
        var maxStepSeen = 0
        var totalEvents = 0

        val gmReverse = MidiFileCodec.GM_DRUM_MAP.withIndex().associate { (i, n) -> n to i }

        for (t in 0 until trackCount) {
            if (pos < 0 || pos + 8 > data.size) break
            val tag = String(data, pos, 4, Charsets.US_ASCII)
            val len = readInt32(data, pos + 4)
            if (len < 0) break
            pos += 8
            val end = (pos.toLong() + len.toLong()).coerceAtMost(data.size.toLong()).toInt()
            if (tag != "MTrk") {
                pos = end
                continue
            }
            var cur = pos
            var absTick = 0L
            var runningStatus = 0
            val activeNotes = HashMap<Int, Pair<Long, Float>>() // (ch shl 8) or pitch -> (startTick, vel)

            while (cur < end) {
                val (delta, nextCur) = readVarLen(data, cur, end)
                cur = nextCur
                absTick += delta
                if (cur >= end) break
                val first = data[cur].toInt() and 0xFF
                val status: Int
                if (first and 0x80 != 0) {
                    status = first
                    cur++
                    if (status < 0xF0) runningStatus = status
                } else {
                    if (runningStatus == 0) {
                        cur++
                        continue
                    }
                    status = runningStatus
                }
                when {
                    status == 0xFF -> {
                        if (cur >= end) break
                        val metaType = data[cur++].toInt() and 0xFF
                        val (metaLen, dataStart) = readVarLen(data, cur, end)
                        cur = dataStart
                        val mLen = metaLen.coerceIn(0L, (end - cur).toLong()).toInt()
                        if (metaType == 0x51 && mLen == 3 && cur + 3 <= end) {
                            val us = ((data[cur].toInt() and 0xFF) shl 16) or
                                ((data[cur + 1].toInt() and 0xFF) shl 8) or
                                (data[cur + 2].toInt() and 0xFF)
                            if (us > 0) parsedBpm = (60_000_000 / us).coerceIn(MIN_BPM, MAX_BPM)
                        }
                        cur = (cur + mLen).coerceAtMost(end)
                    }
                    status == 0xF0 || status == 0xF7 -> {
                        val (sysLen, dataStart) = readVarLen(data, cur, end)
                        val sLen = sysLen.coerceIn(0L, (end - dataStart).toLong()).toInt()
                        cur = (dataStart + sLen).coerceAtMost(end)
                    }
                    else -> {
                        val type = status and 0xF0
                        val ch = status and 0x0F
                        val dataBytes = if (type == 0xC0 || type == 0xD0) 1 else 2
                        if (cur + dataBytes > end) break
                        val d1 = data[cur].toInt() and 0xFF
                        val d2 = if (dataBytes == 2) data[cur + 1].toInt() and 0xFF else 0
                        cur += dataBytes

                        val noteKey = (ch shl 8) or d1
                        if (type == 0x90 && d2 > 0) {
                            val stepIdx = (absTick / ticksPerStep).roundToInt().coerceAtLeast(0)
                            if (stepIdx > maxStepSeen) maxStepSeen = stepIdx
                            val vel = (d2 / 127f).coerceIn(0.15f, 1f)
                            totalEvents++
                            if (ch == 9) {
                                val padIdx = gmReverse[d1] ?: 0
                                drumHits.add(Triple(padIdx, stepIdx, vel))
                            } else {
                                activeNotes[noteKey] = absTick to vel
                            }
                        } else if (type == 0x80 || (type == 0x90 && d2 == 0)) {
                            val started = activeNotes.remove(noteKey)
                            if (started != null && ch != 9) {
                                val startStep = (started.first / ticksPerStep).roundToInt().coerceAtLeast(0)
                                val durSteps = (((absTick - started.first).coerceAtLeast(1L)) / ticksPerStep)
                                    .roundToInt()
                                    .coerceIn(1, 64)
                                if (startStep + durSteps > maxStepSeen) maxStepSeen = startStep + durSteps
                                val note = ArrangerMidiNote(
                                    pitch = d1.coerceIn(21, 108),
                                    startStep = startStep,
                                    durationSteps = durSteps,
                                    velocity = started.second,
                                )
                                if (ch == 0 || d1 < 48) {
                                    bassNotes.add(note)
                                } else {
                                    synthNotes.add(note)
                                }
                            }
                        }
                    }
                }
            }

            // Clôture les notes éventuellement restées ouvertes en fin de piste
            activeNotes.forEach { (key, started) ->
                val ch = key ushr 8
                val pitch = key and 0xFF
                if (ch != 9) {
                    val startStep = (started.first / ticksPerStep).roundToInt().coerceAtLeast(0)
                    val note = ArrangerMidiNote(
                        pitch = pitch.coerceIn(21, 108),
                        startStep = startStep,
                        durationSteps = 2,
                        velocity = started.second,
                    )
                    if (ch == 0 || pitch < 48) bassNotes.add(note) else synthNotes.add(note)
                }
            }
            pos = end
        }

        val barSteps = stepsPerBar.coerceAtLeast(1)
        val totalBars = ceil((maxStepSeen + 1).toDouble() / barSteps.toDouble()).toInt().coerceAtLeast(1)
        val totalSteps = totalBars * barSteps

        val drumPattern = if (drumHits.isNotEmpty()) {
            val patLen = totalSteps.coerceIn(barSteps, MAX_STEPS)
            val tracks = MutableList(TOTAL_PADS) { padIdx ->
                val steps = MutableList(MAX_STEPS) { StepData(it) }
                drumHits.forEach { (p, step, vel) ->
                    if (p == padIdx && step in 0 until patLen) {
                        steps[step] = steps[step].copy(active = true, velocity = vel)
                    }
                }
                TrackData(padIndex = padIdx, lengthSteps = patLen, steps = steps)
            }
            PatternData(
                id = UUID.randomUUID().toString(),
                name = patternName,
                orderIndex = 0,
                lengthSteps = patLen,
                timeSignature = TimeSignature(4, 4, false),
                tracks = tracks,
            )
        } else null

        ImportedMidiArrangementResult(
            detectedBpm = parsedBpm,
            totalSteps = totalSteps,
            drumPattern = drumPattern,
            bassNotes = bassNotes.sortedBy { it.startStep },
            synthNotes = synthNotes.sortedBy { it.startStep },
            totalEvents = totalEvents,
        )
    }

    private fun readVarLen(data: ByteArray, start: Int, end: Int): Pair<Long, Int> {
        var value = 0L
        var i = start
        while (i < end) {
            val b = data[i++].toInt() and 0xFF
            value = (value shl 7) or (b and 0x7F).toLong()
            if (b and 0x80 == 0) break
        }
        return value to i
    }

    private fun readInt32(data: ByteArray, off: Int): Int =
        ((data[off].toInt() and 0xFF) shl 24) or
            ((data[off + 1].toInt() and 0xFF) shl 16) or
            ((data[off + 2].toInt() and 0xFF) shl 8) or
            (data[off + 3].toInt() and 0xFF)

    private fun readInt16(data: ByteArray, off: Int): Int =
        ((data[off].toInt() and 0xFF) shl 8) or (data[off + 1].toInt() and 0xFF)
}
