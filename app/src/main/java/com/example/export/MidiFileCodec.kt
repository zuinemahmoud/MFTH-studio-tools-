package com.example.export

import com.example.arranger.effectiveArrangement
import com.example.instruments.BassStep
import com.example.instruments.SynthStep
import com.example.music.MusicTheory
import com.example.sequencer.MAX_BPM
import com.example.sequencer.MAX_STEPS
import com.example.sequencer.MIN_BPM
import com.example.sequencer.ProjectState
import java.io.ByteArrayOutputStream
import kotlin.math.roundToInt

/**
 * Événement MIDI brut importé depuis un fichier SMF (.mid).
 */
data class ImportedMidiScore(
    val bpm: Int?,
    val drumHits: List<Triple<Int, Int, Float>>, // (padIndex, stepIndex, velocity)
    val bassHits: List<BassStep>,
    val synthHits: List<SynthStep>,
    val totalEvents: Int,
)

/**
 * Encodeur / Décodeur Standard MIDI File (SMF Format 1, 480 PPQ).
 * - Piste 0 : Meta (Tempo + Signature rythmique)
 * - Piste 1 : Batterie (canal 10 GM)
 * - Piste 2 : Basse (canal 1)
 * - Piste 3 : Synthé (canal 2, accords & mélodies)
 */
object MidiFileCodec {

    const val PPQ = 480

    // Correspondance General MIDI pour les 16 pads de la banque A
    val GM_DRUM_MAP: IntArray = intArrayOf(
        36, // 0 Kick (Bass Drum 1)
        38, // 1 Snare (Acoustic Snare)
        42, // 2 Closed Hi-Hat
        46, // 3 Open Hi-Hat
        39, // 4 Clap (Hand Clap)
        41, // 5 Low Floor Tom
        45, // 6 Low Tom
        47, // 7 Mid Tom
        49, // 8 Crash Cymbal 1
        51, // 9 Ride Cymbal 1
        37, // 10 Side Stick / Rim
        56, // 11 Cowbell
        70, // 12 Maracas / Shaker
        54, // 13 Tambourine
        60, // 14 Hi Bongo
        61, // 15 Low Bongo
    )

    private data class MidiEvt(val tick: Long, val bytes: ByteArray)

    fun encodeProject(project: ProjectState): ByteArray {
        val pat = project.activePattern ?: return ByteArray(0)
        val ticksPerStep = (PPQ * 4) / (pat.timeSignature.denominator.coerceAtLeast(1) * 4 / 4).coerceAtLeast(1)
        val spb = pat.timeSignature.stepsPerBeat.coerceAtLeast(1)
        val stepTicks = (PPQ / spb).toLong().coerceAtLeast(30L)
        val bp = project.bassPattern
        val yp = project.synthPattern
        val exportSteps = maxOf(pat.safeLength, bp.safeLength, yp.safeLength)
        val patternTicks = (exportSteps * stepTicks).coerceAtLeast(stepTicks)

        // Piste 0 : Tempo + Signature
        val metaEvents = mutableListOf<MidiEvt>()
        val usPerQuarter = (60_000_000L / project.bpm.coerceIn(MIN_BPM, MAX_BPM))
        metaEvents.add(
            MidiEvt(
                0L,
                byteArrayOf(
                    0xFF.toByte(), 0x51.toByte(), 0x03.toByte(),
                    ((usPerQuarter shr 16) and 0xFF).toByte(),
                    ((usPerQuarter shr 8) and 0xFF).toByte(),
                    (usPerQuarter and 0xFF).toByte(),
                ),
            ),
        )
        val denomPow = when (pat.timeSignature.denominator) {
            2 -> 1
            8 -> 3
            16 -> 4
            else -> 2
        }
        metaEvents.add(
            MidiEvt(
                0L,
                byteArrayOf(
                    0xFF.toByte(), 0x58.toByte(), 0x04.toByte(),
                    pat.timeSignature.numerator.coerceIn(1, 16).toByte(),
                    denomPow.toByte(),
                    24.toByte(),
                    8.toByte(),
                ),
            ),
        )

        // Piste 1 : Batterie (canal 9 = canal 10 GM)
        val drumEvents = mutableListOf<MidiEvt>()
        for (padIdx in 0 until minOf(pat.tracks.size, GM_DRUM_MAP.size)) {
            val trk = pat.tracks[padIdx]
            val gmNote = GM_DRUM_MAP[padIdx]
            val trkLen = trk.safeLength
            for (stepIdx in 0 until exportSteps) {
                val st = trk.stepAt(stepIdx % trkLen)
                if (!st.active) continue
                val startTick = stepIdx * stepTicks
                val endTick = startTick + (stepTicks * 0.45).toLong().coerceAtLeast(10L)
                val vel = (st.velocity * 127f).roundToInt().coerceIn(1, 127)
                drumEvents.add(MidiEvt(startTick, byteArrayOf(0x99.toByte(), gmNote.toByte(), vel.toByte())))
                drumEvents.add(MidiEvt(endTick, byteArrayOf(0x89.toByte(), gmNote.toByte(), 0)))
            }
        }

        // Piste 2 : Basse (canal 0 = canal 1)
        val bassEvents = mutableListOf<MidiEvt>()
        val bassLen = bp.safeLength
        for (s in 0 until exportSteps) {
            val st = bp.stepAt(s % bassLen)
            if (!st.active) continue
            val note = st.midiNote.coerceIn(0, 127)
            val startTick = s * stepTicks
            val dur = (st.gateSteps * stepTicks).toLong().coerceAtLeast(15L)
            val endTick = (startTick + dur).coerceAtMost(patternTicks + PPQ)
            val vel = (st.velocity * 127f).roundToInt().coerceIn(1, 127)
            bassEvents.add(MidiEvt(startTick, byteArrayOf(0x90.toByte(), note.toByte(), vel.toByte())))
            bassEvents.add(MidiEvt(endTick, byteArrayOf(0x80.toByte(), note.toByte(), 0)))
        }

        // Piste 3 : Synthé (canal 1 = canal 2)
        val synthEvents = mutableListOf<MidiEvt>()
        val sp = project.synthParams
        val synthLen = yp.safeLength
        for (s in 0 until exportSteps) {
            val st = yp.stepAt(s % synthLen)
            if (!st.active) continue
            val startTick = s * stepTicks
            val dur = (st.gateSteps * stepTicks).toLong().coerceAtLeast(20L)
            val endTick = (startTick + dur).coerceAtMost(patternTicks + PPQ)
            val vel = (st.velocity * 127f).roundToInt().coerceIn(1, 127)
            val notes = if (st.isChord) {
                MusicTheory.buildChord(sp.rootNote, sp.scale, 3, st.chordDegree, false).map { it.first }
            } else {
                listOf(MusicTheory.scaleDegreeToMidiCents(sp.rootNote, sp.scale, 4, st.chordDegree).first)
            }
            notes.forEach { n ->
                val safe = n.coerceIn(0, 127)
                synthEvents.add(MidiEvt(startTick, byteArrayOf(0x91.toByte(), safe.toByte(), vel.toByte())))
                synthEvents.add(MidiEvt(endTick, byteArrayOf(0x81.toByte(), safe.toByte(), 0)))
            }
        }

        val tracks = listOf(metaEvents, drumEvents, bassEvents, synthEvents)
        val out = ByteArrayOutputStream()
        // Header chunk MThd (Format 1)
        out.write("MThd".toByteArray(Charsets.US_ASCII))
        out.write(int32Bytes(6))
        out.write(int16Bytes(1)) // Format 1 multi-track
        out.write(int16Bytes(tracks.size))
        out.write(int16Bytes(PPQ))

        tracks.forEach { evts ->
            val trackBytes = encodeTrack(evts)
            out.write("MTrk".toByteArray(Charsets.US_ASCII))
            out.write(int32Bytes(trackBytes.size))
            out.write(trackBytes)
        }
        // Evite unused warning
        @Suppress("UNUSED_VARIABLE") val unused = ticksPerStep
        return out.toByteArray()
    }

    /**
     * Exporte l'arrangement complet au format Standard MIDI File Format 1 :
     * - Piste 0 : Meta (Tempo, Signature rythmique et Marqueurs de sections)
     * - Piste 1 : Batterie (canal 10 GM) sur toute la longueur du morceau
     * - Piste 2 : Basse (canal 1) — MidiBlocks + pattern basse actif selon sections
     * - Piste 3 : Synthé (canal 2) — MidiBlocks + pattern synthé actif selon sections
     */
    fun encodeArrangement(project: ProjectState): ByteArray {
        val snap = com.example.arranger.ArrangerRuntimeSnapshot.compile(project)
        val arrangement = project.effectiveArrangement()
        val spb = snap.stepsPerBeat.coerceAtLeast(1)
        val stepTicks = (PPQ / spb).toLong().coerceAtLeast(30L)
        val totalBars = snap.totalBars.coerceAtLeast(1)
        val stepsPerBar = snap.stepsPerBar.coerceAtLeast(1)
        val totalSongTicks = totalBars.toLong() * stepsPerBar.toLong() * stepTicks

        val metaEvents = mutableListOf<MidiEvt>()
        val usPerQuarter = (60_000_000L / project.bpm.coerceIn(MIN_BPM, MAX_BPM))
        metaEvents.add(
            MidiEvt(
                0L,
                byteArrayOf(
                    0xFF.toByte(), 0x51.toByte(), 0x03.toByte(),
                    ((usPerQuarter shr 16) and 0xFF).toByte(),
                    ((usPerQuarter shr 8) and 0xFF).toByte(),
                    (usPerQuarter and 0xFF).toByte(),
                ),
            ),
        )
        val denomPow = when (snap.timeSignature.denominator) {
            2 -> 1
            8 -> 3
            16 -> 4
            else -> 2
        }
        metaEvents.add(
            MidiEvt(
                0L,
                byteArrayOf(
                    0xFF.toByte(), 0x58.toByte(), 0x04.toByte(),
                    snap.timeSignature.safeNumerator.coerceIn(1, 16).toByte(),
                    denomPow.toByte(),
                    24.toByte(),
                    8.toByte(),
                ),
            ),
        )
        // Marqueurs MIDI de sections (Meta Event 0xFF 0x06)
        arrangement.sections.sortedBy { it.startBar }.forEach { sec ->
            val secTick = sec.startBar.toLong() * stepsPerBar.toLong() * stepTicks
            val txt = sec.name.toByteArray(Charsets.UTF_8)
            val markerOut = ByteArrayOutputStream()
            markerOut.write(0xFF)
            markerOut.write(0x06)
            writeVarLen(markerOut, txt.size.toLong())
            markerOut.write(txt)
            metaEvents.add(MidiEvt(secTick, markerOut.toByteArray()))
        }

        val drumEvents = mutableListOf<MidiEvt>()
        val bassEvents = mutableListOf<MidiEvt>()
        val synthEvents = mutableListOf<MidiEvt>()
        val sp = project.synthParams

        for (bar in 0 until totalBars) {
            val barStartStep = bar * stepsPerBar
            val muteDrums = snap.barMuteDrums.getOrElse(bar) { false }
            val muteBass = snap.barMuteBass.getOrElse(bar) { false }
            val muteSynth = snap.barMuteSynth.getOrElse(bar) { false }
            val patIdx = snap.barPatternIndex.getOrElse(bar) { -1 }
            val patOffset = snap.barPatternStepOffset.getOrElse(bar) { 0 }
            val hasBassMidi = snap.barHasBassMidiBlock.getOrElse(bar) { false }
            val hasSynthMidi = snap.barHasSynthMidiBlock.getOrElse(bar) { false }

            for (stepInBar in 0 until stepsPerBar) {
                val absStep = barStartStep + stepInBar
                val startTick = absStep.toLong() * stepTicks

                if (!muteDrums && patIdx in snap.patterns.indices) {
                    val cp = snap.patterns[patIdx]
                    for (padIdx in 0 until minOf(16, GM_DRUM_MAP.size)) {
                        val trkLen = cp.trackLengths[padIdx]
                        val trkStep = (patOffset + stepInBar) % trkLen.coerceAtLeast(1)
                        val idx = padIdx * MAX_STEPS + trkStep
                        if (cp.active[idx]) {
                            val vel = (cp.velocity[idx] * 127f).roundToInt().coerceIn(1, 127)
                            val gmNote = GM_DRUM_MAP[padIdx]
                            val endTick = startTick + (stepTicks * 0.45).toLong().coerceAtLeast(10L)
                            drumEvents.add(MidiEvt(startTick, byteArrayOf(0x99.toByte(), gmNote.toByte(), vel.toByte())))
                            drumEvents.add(MidiEvt(endTick, byteArrayOf(0x89.toByte(), gmNote.toByte(), 0)))
                        }
                    }
                }

                if (!muteBass && !hasBassMidi) {
                    val bs = project.bassPattern.stepAt(absStep % project.bassPattern.safeLength)
                    if (bs.active) {
                        val note = bs.midiNote.coerceIn(0, 127)
                        val dur = (bs.gateSteps * stepTicks).toLong().coerceAtLeast(15L)
                        val endTick = (startTick + dur).coerceAtMost(totalSongTicks + PPQ)
                        val vel = (bs.velocity * 127f).roundToInt().coerceIn(1, 127)
                        bassEvents.add(MidiEvt(startTick, byteArrayOf(0x90.toByte(), note.toByte(), vel.toByte())))
                        bassEvents.add(MidiEvt(endTick, byteArrayOf(0x80.toByte(), note.toByte(), 0)))
                    }
                }

                if (!muteSynth && !hasSynthMidi) {
                    val st = project.synthPattern.stepAt(absStep % project.synthPattern.safeLength)
                    if (st.active) {
                        val dur = (st.gateSteps * stepTicks).toLong().coerceAtLeast(20L)
                        val endTick = (startTick + dur).coerceAtMost(totalSongTicks + PPQ)
                        val vel = (st.velocity * 127f).roundToInt().coerceIn(1, 127)
                        val notes = if (st.isChord) {
                            MusicTheory.buildChord(sp.rootNote, sp.scale, 3, st.chordDegree, false).map { it.first }
                        } else {
                            listOf(MusicTheory.scaleDegreeToMidiCents(sp.rootNote, sp.scale, 4, st.chordDegree).first)
                        }
                        notes.forEach { n ->
                            val safe = n.coerceIn(0, 127)
                            synthEvents.add(MidiEvt(startTick, byteArrayOf(0x91.toByte(), safe.toByte(), vel.toByte())))
                            synthEvents.add(MidiEvt(endTick, byteArrayOf(0x81.toByte(), safe.toByte(), 0)))
                        }
                    }
                }
            }
        }

        // Notes des MidiBlocks importés/placés dans l'arrangement
        for (mi in snap.midiTriggerStep.indices) {
            val step = snap.midiTriggerStep[mi]
            val startTick = step.toLong() * stepTicks
            val dur = (snap.midiTriggerDurSteps[mi] * stepTicks).toLong().coerceAtLeast(20L)
            val endTick = (startTick + dur).coerceAtMost(totalSongTicks + PPQ)
            val note = snap.midiTriggerPitch[mi].coerceIn(0, 127)
            val vel = (snap.midiTriggerVel[mi] * 127f).roundToInt().coerceIn(1, 127)
            if (snap.midiTriggerIsBass[mi]) {
                bassEvents.add(MidiEvt(startTick, byteArrayOf(0x90.toByte(), note.toByte(), vel.toByte())))
                bassEvents.add(MidiEvt(endTick, byteArrayOf(0x80.toByte(), note.toByte(), 0)))
            } else {
                synthEvents.add(MidiEvt(startTick, byteArrayOf(0x91.toByte(), note.toByte(), vel.toByte())))
                synthEvents.add(MidiEvt(endTick, byteArrayOf(0x81.toByte(), note.toByte(), 0)))
            }
        }

        val tracks = listOf(metaEvents, drumEvents, bassEvents, synthEvents)
        val out = ByteArrayOutputStream()
        out.write("MThd".toByteArray(Charsets.US_ASCII))
        out.write(int32Bytes(6))
        out.write(int16Bytes(1))
        out.write(int16Bytes(tracks.size))
        out.write(int16Bytes(PPQ))

        tracks.forEach { evts ->
            val trackBytes = encodeTrack(evts)
            out.write("MTrk".toByteArray(Charsets.US_ASCII))
            out.write(int32Bytes(trackBytes.size))
            out.write(trackBytes)
        }
        return out.toByteArray()
    }

    fun parseMidi(data: ByteArray, rootNote: Int = 0): Result<ImportedMidiScore> = runCatching {
        require(data.size >= 14) { "Fichier MIDI trop court ou invalide." }
        val headerTag = String(data, 0, 4, Charsets.US_ASCII)
        require(headerTag == "MThd") { "En-tête MThd manquant (pas un fichier .mid valide)." }
        val headerLen = readInt32(data, 4).coerceAtLeast(6)
        val trackCount = readInt16(data, 10).coerceIn(0, 64)
        val division = readInt16(data, 12).coerceAtLeast(24)
        val ticksPerStep = (division / 4.0).coerceAtLeast(6.0)

        var pos = (8L + headerLen.toLong()).coerceAtMost(data.size.toLong()).toInt()
        var parsedBpm: Int? = null
        val drumHits = mutableListOf<Triple<Int, Int, Float>>()
        val bassMap = mutableMapOf<Int, BassStep>()
        val synthMap = mutableMapOf<Int, SynthStep>()
        var totalEvents = 0

        val gmReverse = GM_DRUM_MAP.withIndex().associate { (i, n) -> n to i }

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

                        if (type == 0x90 && d2 > 0) {
                            val stepIdx = (absTick / ticksPerStep).roundToInt().coerceIn(0, MAX_STEPS - 1)
                            val vel = (d2 / 127f).coerceIn(0.15f, 1f)
                            totalEvents++
                            when {
                                ch == 9 -> {
                                    val padIdx = gmReverse[d1] ?: 0
                                    drumHits.add(Triple(padIdx, stepIdx, vel))
                                }
                                ch == 0 || d1 < 48 -> {
                                    bassMap[stepIdx] = BassStep(
                                        index = stepIdx,
                                        active = true,
                                        midiNote = d1.coerceIn(24, 64),
                                        velocity = vel,
                                        accent = vel > 0.85f,
                                    )
                                }
                                else -> {
                                    val deg = ((d1 - rootNote + 120) % 12) * 7 / 12
                                    synthMap[stepIdx] = SynthStep(
                                        index = stepIdx,
                                        active = true,
                                        chordDegree = deg.coerceIn(0, 6),
                                        isChord = false,
                                        velocity = vel,
                                    )
                                }
                            }
                        }
                    }
                }
            }
            pos = end
        }

        ImportedMidiScore(
            bpm = parsedBpm,
            drumHits = drumHits,
            bassHits = bassMap.values.sortedBy { it.index },
            synthHits = synthMap.values.sortedBy { it.index },
            totalEvents = totalEvents,
        )
    }

    private fun encodeTrack(events: List<MidiEvt>): ByteArray {
        val sorted = events.sortedBy { it.tick }
        val out = ByteArrayOutputStream()
        var lastTick = 0L
        sorted.forEach { evt ->
            val delta = (evt.tick - lastTick).coerceAtLeast(0L)
            lastTick = evt.tick
            writeVarLen(out, delta)
            out.write(evt.bytes)
        }
        // End of track
        writeVarLen(out, 0L)
        out.write(byteArrayOf(0xFF.toByte(), 0x2F.toByte(), 0x00.toByte()))
        return out.toByteArray()
    }

    private fun writeVarLen(out: ByteArrayOutputStream, value: Long) {
        var v = value
        val buf = IntArray(5)
        var count = 0
        buf[count++] = (v and 0x7F).toInt()
        v = v ushr 7
        while (v > 0) {
            buf[count++] = ((v and 0x7F) or 0x80).toInt()
            v = v ushr 7
        }
        for (i in count - 1 downTo 0) out.write(buf[i])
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

    private fun int32Bytes(v: Int): ByteArray = byteArrayOf(
        ((v shr 24) and 0xFF).toByte(),
        ((v shr 16) and 0xFF).toByte(),
        ((v shr 8) and 0xFF).toByte(),
        (v and 0xFF).toByte(),
    )

    private fun int16Bytes(v: Int): ByteArray = byteArrayOf(
        ((v shr 8) and 0xFF).toByte(),
        (v and 0xFF).toByte(),
    )

    private fun readInt32(data: ByteArray, off: Int): Int =
        ((data[off].toInt() and 0xFF) shl 24) or
            ((data[off + 1].toInt() and 0xFF) shl 16) or
            ((data[off + 2].toInt() and 0xFF) shl 8) or
            (data[off + 3].toInt() and 0xFF)

    private fun readInt16(data: ByteArray, off: Int): Int =
        ((data[off].toInt() and 0xFF) shl 8) or (data[off + 1].toInt() and 0xFF)
}
