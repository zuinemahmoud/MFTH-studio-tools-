package com.example.arranger

import com.example.sequencer.MAX_BPM
import com.example.sequencer.MAX_STEPS
import com.example.sequencer.MIN_BPM
import com.example.sequencer.PatternData
import com.example.sequencer.ProjectState
import com.example.sequencer.TOTAL_PADS
import com.example.sequencer.TimeSignature
import kotlin.math.floor
import kotlin.math.roundToLong

/**
 * Horloge d'arrangement sample-accurate en virgule flottante double précision.
 * Utilise des formules fermées (frame = round(index * durée)) pour garantir
 * ZÉRO dérive cumulative sur toute la durée d'un morceau, quel que soit le BPM ou le sampleRate.
 */
object ArrangerClock {

    fun samplesPerBeatDouble(sampleRate: Int, bpm: Int): Double {
        val sr = sampleRate.coerceAtLeast(8000).toDouble()
        val safeBpm = bpm.coerceIn(MIN_BPM, MAX_BPM).toDouble()
        return sr * 60.0 / safeBpm
    }

    fun samplesPerStepDouble(sampleRate: Int, bpm: Int, stepsPerBeat: Int): Double {
        val spb = stepsPerBeat.coerceAtLeast(1).toDouble()
        return samplesPerBeatDouble(sampleRate, bpm) / spb
    }

    fun samplesPerBarDouble(sampleRate: Int, bpm: Int, timeSignature: TimeSignature): Double {
        val beatsPerBar = timeSignature.safeNumerator.toDouble()
        return beatsPerBar * samplesPerBeatDouble(sampleRate, bpm)
    }

    /**
     * Index d'échantillon exact où démarre le pas [stepIndex] (0-based).
     * Calcul fermé : aucune erreur d'accumulation possible.
     */
    fun sampleIndexForStep(
        stepIndex: Long,
        sampleRate: Int,
        bpm: Int,
        stepsPerBeat: Int,
    ): Long {
        if (stepIndex <= 0L) return 0L
        val exact = stepIndex.toDouble() * samplesPerStepDouble(sampleRate, bpm, stepsPerBeat)
        return exact.roundToLong()
    }

    /**
     * Index d'échantillon exact où démarre la mesure [barIndex] (0-based).
     * Calcul fermé : garantit que chaque début de mesure tombe au bon échantillon sans dérive.
     */
    fun sampleIndexForBar(
        barIndex: Long,
        sampleRate: Int,
        bpm: Int,
        timeSignature: TimeSignature,
    ): Long {
        if (barIndex <= 0L) return 0L
        val exact = barIndex.toDouble() * samplesPerBarDouble(sampleRate, bpm, timeSignature)
        return exact.roundToLong()
    }

    fun totalSongSamples(
        totalBars: Int,
        sampleRate: Int,
        bpm: Int,
        timeSignature: TimeSignature,
    ): Long = sampleIndexForBar(totalBars.coerceAtLeast(1).toLong(), sampleRate, bpm, timeSignature)

    fun barIndexAtSample(
        sampleFrame: Long,
        sampleRate: Int,
        bpm: Int,
        timeSignature: TimeSignature,
    ): Int {
        if (sampleFrame <= 0L) return 0
        val spBar = samplesPerBarDouble(sampleRate, bpm, timeSignature)
        if (spBar <= 0.0) return 0
        val est = floor((sampleFrame.toDouble() + 1e-6) / spBar).toLong().coerceAtLeast(0L)
        // Vérification exacte autour de la frontière arrondie
        val candidate = if (sampleIndexForBar(est + 1L, sampleRate, bpm, timeSignature) <= sampleFrame) {
            est + 1L
        } else if (est > 0L && sampleIndexForBar(est, sampleRate, bpm, timeSignature) > sampleFrame) {
            est - 1L
        } else {
            est
        }
        return candidate.coerceIn(0L, Int.MAX_VALUE.toLong()).toInt()
    }

    fun stepIndexAtSample(
        sampleFrame: Long,
        sampleRate: Int,
        bpm: Int,
        stepsPerBeat: Int,
    ): Long {
        if (sampleFrame <= 0L) return 0L
        val spStep = samplesPerStepDouble(sampleRate, bpm, stepsPerBeat)
        if (spStep <= 0.0) return 0L
        val est = floor((sampleFrame.toDouble() + 1e-6) / spStep).toLong().coerceAtLeast(0L)
        return when {
            sampleIndexForStep(est + 1L, sampleRate, bpm, stepsPerBeat) <= sampleFrame -> est + 1L
            est > 0L && sampleIndexForStep(est, sampleRate, bpm, stepsPerBeat) > sampleFrame -> est - 1L
            else -> est
        }
    }

    fun durationSeconds(
        totalBars: Int,
        bpm: Int,
        timeSignature: TimeSignature,
    ): Float {
        val beats = totalBars.coerceAtLeast(0).toDouble() * timeSignature.safeNumerator.toDouble()
        val safeBpm = bpm.coerceIn(MIN_BPM, MAX_BPM).toDouble()
        return (beats * (60.0 / safeBpm)).toFloat()
    }
}

/**
 * Snapshot immuable aplati d'un pattern batterie pour lecture O(1) zéro-allocation
 * dans le thread audio.
 */
class ArrangerCompiledPattern(
    val patternId: String,
    val lengthSteps: Int,
    val trackLengths: IntArray,
    val active: BooleanArray,
    val velocity: FloatArray,
    val probability: FloatArray,
    val ratchet: IntArray,
    val microOffset: FloatArray,
    val pitchCents: FloatArray,
) {
    companion object {
        fun fromPattern(pattern: PatternData): ArrangerCompiledPattern {
            val total = TOTAL_PADS * MAX_STEPS
            val trkLen = IntArray(TOTAL_PADS) { pattern.safeLength }
            val active = BooleanArray(total)
            val vel = FloatArray(total) { 0.85f }
            val prob = FloatArray(total) { 1f }
            val ratch = IntArray(total) { 1 }
            val micro = FloatArray(total)
            val pitch = FloatArray(total)
            for (p in 0 until TOTAL_PADS) {
                val track = pattern.track(p)
                trkLen[p] = track.safeLength
                val base = p * MAX_STEPS
                for (s in 0 until MAX_STEPS) {
                    val st = track.stepAt(s)
                    val idx = base + s
                    active[idx] = st.active
                    vel[idx] = st.velocity.coerceIn(0.05f, 1f)
                    prob[idx] = st.probability.coerceIn(0f, 1f)
                    ratch[idx] = st.ratchet.coerceIn(1, 8)
                    micro[idx] = st.microOffset.coerceIn(-0.45f, 0.45f)
                    pitch[idx] = st.pitchCents.coerceIn(-2400f, 2400f)
                }
            }
            return ArrangerCompiledPattern(
                patternId = pattern.id,
                lengthSteps = pattern.safeLength,
                trackLengths = trkLen,
                active = active,
                velocity = vel,
                probability = prob,
                ratchet = ratch,
                microOffset = micro,
                pitchCents = pitch,
            )
        }
    }
}

/**
 * Table immuable pré-compilée indexée par mesure (`barIndex`) pour un accès O(1)
 * sans verrou ni allocation dans le callback audio temps réel.
 */
class ArrangerRuntimeSnapshot(
    val totalBars: Int,
    val timeSignature: TimeSignature,
    val stepsPerBar: Int,
    val stepsPerBeat: Int,
    val beatsPerBar: Int,
    val loopEnabled: Boolean,
    val loopStartBar: Int,
    val loopEndBar: Int,
    val patterns: Array<ArrangerCompiledPattern>,
    val barPatternIndex: IntArray,
    val barPatternStepOffset: IntArray,
    val barMuteDrums: BooleanArray,
    val barMuteBass: BooleanArray,
    val barMuteSynth: BooleanArray,
    val barSectionIndex: IntArray,
    val barHasBassMidiBlock: BooleanArray = BooleanArray(totalBars),
    val barHasSynthMidiBlock: BooleanArray = BooleanArray(totalBars),
    val midiTriggerStep: IntArray = IntArray(0),
    val midiTriggerIsBass: BooleanArray = BooleanArray(0),
    val midiTriggerPitch: IntArray = IntArray(0),
    val midiTriggerCents: FloatArray = FloatArray(0),
    val midiTriggerDurSteps: IntArray = IntArray(0),
    val midiTriggerVel: FloatArray = FloatArray(0),
    val audioClipPcms: Array<FloatArray?> = emptyArray(),
    val audioClipGains: FloatArray = FloatArray(0),
    val audioTriggerStep: IntArray = IntArray(0),
    val audioTriggerClipIdx: IntArray = IntArray(0),
    val drumsVolAuto: FloatArray? = null,
    val drumsFilterAuto: FloatArray? = null,
    val drumsPanAuto: FloatArray? = null,
    val drumsFxSendAuto: FloatArray? = null,
    val bassVolAuto: FloatArray? = null,
    val bassFilterAuto: FloatArray? = null,
    val bassPanAuto: FloatArray? = null,
    val bassFxSendAuto: FloatArray? = null,
    val synthVolAuto: FloatArray? = null,
    val synthFilterAuto: FloatArray? = null,
    val synthPanAuto: FloatArray? = null,
    val synthFxSendAuto: FloatArray? = null,
    val masterVolAuto: FloatArray? = null,
    val masterFilterAuto: FloatArray? = null,
    val masterFxSendAuto: FloatArray? = null,
    val drumsTrackGain: Float = 1f,
    val drumsTrackPan: Float = 0f,
    val drumsTrackSendA: Float = 0f,
    val drumsTrackSendB: Float = 0f,
    val drumsTrackFilterCutoff: Float = 1f,
    val bassTrackGain: Float = 1f,
    val bassTrackPan: Float = 0f,
    val bassTrackSendA: Float = 0f,
    val bassTrackSendB: Float = 0f,
    val bassTrackFilterCutoff: Float = 1f,
    val synthTrackGain: Float = 1f,
    val synthTrackPan: Float = 0f,
    val synthTrackSendA: Float = 0f,
    val synthTrackSendB: Float = 0f,
    val synthTrackFilterCutoff: Float = 1f,
    val audioClipPans: FloatArray = FloatArray(0),
    val audioClipSendAs: FloatArray = FloatArray(0),
    val audioClipSendBs: FloatArray = FloatArray(0),
    val audioClipFilters: FloatArray = FloatArray(0),
    val audioClipTrackTypes: Array<ArrangerTrackType> = emptyArray(),
    val barMuteVocal: BooleanArray = BooleanArray(totalBars),
    val barMuteFx: BooleanArray = BooleanArray(totalBars),
) {
    fun getDrumsVolumeAtStep(step: Int): Float = drumsVolAuto?.let { if (step in it.indices) it[step] else 1f } ?: 1f
    fun getBassVolumeAtStep(step: Int): Float = bassVolAuto?.let { if (step in it.indices) it[step] else 1f } ?: 1f
    fun getSynthVolumeAtStep(step: Int): Float = synthVolAuto?.let { if (step in it.indices) it[step] else 1f } ?: 1f
    fun getMasterVolumeAtStep(step: Int): Float = masterVolAuto?.let { if (step in it.indices) it[step] else 1f } ?: 1f

    fun getDrumsPanAtStep(step: Int): Float = drumsPanAuto?.let { if (step in it.indices) it[step] else 0f } ?: 0f
    fun getBassPanAtStep(step: Int): Float = bassPanAuto?.let { if (step in it.indices) it[step] else 0f } ?: 0f
    fun getSynthPanAtStep(step: Int): Float = synthPanAuto?.let { if (step in it.indices) it[step] else 0f } ?: 0f

    fun getDrumsFilterCutoffAtStep(step: Int): Float = drumsFilterAuto?.let { if (step in it.indices) it[step] else 1f } ?: 1f
    fun getBassFilterCutoffAtStep(step: Int): Float = bassFilterAuto?.let { if (step in it.indices) it[step] else 1f } ?: 1f
    fun getSynthFilterCutoffAtStep(step: Int): Float = synthFilterAuto?.let { if (step in it.indices) it[step] else 1f } ?: 1f
    fun getMasterFilterCutoffAtStep(step: Int): Float = masterFilterAuto?.let { if (step in it.indices) it[step] else 1f } ?: 1f

    fun getDrumsFxSendAtStep(step: Int): Float = drumsFxSendAuto?.let { if (step in it.indices) it[step] else 0f } ?: 0f
    fun getBassFxSendAtStep(step: Int): Float = bassFxSendAuto?.let { if (step in it.indices) it[step] else 0f } ?: 0f
    fun getSynthFxSendAtStep(step: Int): Float = synthFxSendAuto?.let { if (step in it.indices) it[step] else 0f } ?: 0f
    fun getMasterFxSendAtStep(step: Int): Float = masterFxSendAuto?.let { if (step in it.indices) it[step] else 0f } ?: 0f

    fun firstMidiIndexAtOrAfter(step: Int): Int {
        var lo = 0
        var hi = midiTriggerStep.size
        while (lo < hi) {
            val mid = (lo + hi) ushr 1
            if (midiTriggerStep[mid] < step) lo = mid + 1 else hi = mid
        }
        return lo
    }

    fun firstAudioIndexAtOrAfter(step: Int): Int {
        var lo = 0
        var hi = audioTriggerStep.size
        while (lo < hi) {
            val mid = (lo + hi) ushr 1
            if (audioTriggerStep[mid] < step) lo = mid + 1 else hi = mid
        }
        return lo
    }

    companion object {
        private data class MidiEvtTmp(
            val step: Int,
            val isBass: Boolean,
            val pitch: Int,
            val cents: Float,
            val durSteps: Int,
            val vel: Float,
        )

        private data class AudioEvtTmp(
            val step: Int,
            val clipIdx: Int,
        )

        fun compile(
            project: ProjectState,
            audioPcmBySampleId: Map<String, FloatArray> = emptyMap(),
            sampleRate: Int = 48000,
        ): ArrangerRuntimeSnapshot {
            val arrangement = project.effectiveArrangement()
            val timeSig = arrangement.timeSignature
            val stepsPerBar = timeSig.defaultBarSteps.coerceIn(4, MAX_STEPS)
            val stepsPerBeat = timeSig.stepsPerBeat.coerceAtLeast(1)
            val beatsPerBar = timeSig.safeNumerator
            val totalBars = arrangement.totalBars(minimumBars = 1).coerceAtLeast(1)
            val normLoop = arrangement.loopRegion.normalized(totalBars)

            val compiledPatterns = project.patterns.map { ArrangerCompiledPattern.fromPattern(it) }.toTypedArray()
            val patternIndexById = HashMap<String, Int>(compiledPatterns.size)
            compiledPatterns.forEachIndexed { idx, cp -> patternIndexById[cp.patternId] = idx }

            val barPatternIndex = IntArray(totalBars) { -1 }
            val barPatternStepOffset = IntArray(totalBars)
            val barMuteDrums = BooleanArray(totalBars)
            val barMuteBass = BooleanArray(totalBars)
            val barMuteSynth = BooleanArray(totalBars)
            val barMuteVocal = BooleanArray(totalBars)
            val barMuteFx = BooleanArray(totalBars)
            val barSectionIndex = IntArray(totalBars) { -1 }
            val barHasBassMidiBlock = BooleanArray(totalBars)
            val barHasSynthMidiBlock = BooleanArray(totalBars)

            val drumsTrack = arrangement.trackByType(ArrangerTrackType.DRUMS)
            val bassTrack = arrangement.trackByType(ArrangerTrackType.BASS)
            val synthTrack = arrangement.trackByType(ArrangerTrackType.SYNTH)
            val vocalTrack = arrangement.trackByType(ArrangerTrackType.VOCAL_AUDIO)
            val fxTrack = arrangement.trackByType(ArrangerTrackType.FX)

            val anyTrackSolo = arrangement.tracks.any { it.solo }
            val drumsTrackGlobalMute = drumsTrack?.let { if (anyTrackSolo) !it.solo else it.muted } ?: false
            val bassTrackGlobalMute = bassTrack?.let { if (anyTrackSolo) !it.solo else it.muted } ?: false
            val synthTrackGlobalMute = synthTrack?.let { if (anyTrackSolo) !it.solo else it.muted } ?: false
            val vocalTrackGlobalMute = vocalTrack?.let { if (anyTrackSolo) !it.solo else it.muted } ?: false
            val fxTrackGlobalMute = fxTrack?.let { if (anyTrackSolo) !it.solo else it.muted } ?: false

            val drumsId = drumsTrack?.id ?: ArrangementState.TRACK_ID_DRUMS
            val bassId = bassTrack?.id ?: ArrangementState.TRACK_ID_BASS
            val synthId = synthTrack?.id ?: ArrangementState.TRACK_ID_SYNTH
            val vocalId = vocalTrack?.id ?: ArrangementState.TRACK_ID_VOCAL_AUDIO
            val fxId = fxTrack?.id ?: ArrangementState.TRACK_ID_FX

            val sortedSections = arrangement.sections.sortedBy { it.startBar }

            val anyBassTrackBlocks = arrangement.blocks.any { it.trackId == bassId }
            val anySynthTrackBlocks = arrangement.blocks.any { it.trackId == synthId }

            for (bar in 0 until totalBars) {
                val barStartStep = bar * stepsPerBar
                val barEndStep = barStartStep + stepsPerBar

                val secIdx = sortedSections.indexOfFirst { bar >= it.startBar && bar < it.endBar }
                barSectionIndex[bar] = secIdx
                val sec = if (secIdx >= 0) sortedSections[secIdx] else null

                val drumBlock = arrangement.blocks.firstOrNull { blk ->
                    blk.trackId == drumsId &&
                        blk.content is ArrangerBlockContent.PatternBlock &&
                        blk.startStep < barEndStep &&
                        blk.endStep > barStartStep
                } ?: arrangement.blocks.firstOrNull { blk ->
                    blk.content is ArrangerBlockContent.PatternBlock &&
                        blk.startStep < barEndStep &&
                        blk.endStep > barStartStep
                }

                val bassBlock = arrangement.blocks.firstOrNull { blk ->
                    blk.trackId == bassId &&
                        blk.startStep < barEndStep &&
                        blk.endStep > barStartStep
                }
                val synthBlock = arrangement.blocks.firstOrNull { blk ->
                    blk.trackId == synthId &&
                        blk.startStep < barEndStep &&
                        blk.endStep > barStartStep
                }

                barHasBassMidiBlock[bar] = bassBlock?.content is ArrangerBlockContent.MidiBlock
                barHasSynthMidiBlock[bar] = synthBlock?.content is ArrangerBlockContent.MidiBlock

                val patBlock = drumBlock?.content as? ArrangerBlockContent.PatternBlock
                val patIdx = patBlock?.let { patternIndexById[it.patternId] } ?: -1
                barPatternIndex[bar] = patIdx
                if (drumBlock != null && patIdx >= 0) {
                    val relSteps = (barStartStep - drumBlock.startStep + drumBlock.offsetSteps).coerceAtLeast(0)
                    val patLen = compiledPatterns[patIdx].lengthSteps.coerceAtLeast(1)
                    barPatternStepOffset[bar] = relSteps % patLen
                }

                barMuteDrums[bar] = drumsTrackGlobalMute ||
                    (sec != null && drumsId in sec.mutedTrackIds) ||
                    (drumBlock?.muted == true)
                barMuteBass[bar] = bassTrackGlobalMute ||
                    (sec != null && bassId in sec.mutedTrackIds) ||
                    (bassBlock?.muted == true) ||
                    (anyBassTrackBlocks && bassBlock == null)
                barMuteSynth[bar] = synthTrackGlobalMute ||
                    (sec != null && synthId in sec.mutedTrackIds) ||
                    (synthBlock?.muted == true) ||
                    (anySynthTrackBlocks && synthBlock == null)
                barMuteVocal[bar] = vocalTrackGlobalMute ||
                    (sec != null && vocalId in sec.mutedTrackIds)
                barMuteFx[bar] = fxTrackGlobalMute ||
                    (sec != null && fxId in sec.mutedTrackIds)
            }

            // Pré-aplatissement des blocs MIDI pour déclenchement O(1) sans allocation
            val midiTmp = ArrayList<MidiEvtTmp>(64)
            arrangement.blocks.forEach { blk ->
                val mc = blk.content as? ArrangerBlockContent.MidiBlock ?: return@forEach
                val trk = arrangement.tracks.firstOrNull { it.id == blk.trackId }
                val trkMuted = trk?.let { if (anyTrackSolo) !it.solo else it.muted } ?: false
                if (blk.muted || trkMuted || mc.notes.isEmpty()) return@forEach
                val isBass = mc.targetTrackType == ArrangerTrackType.BASS || trk?.type == ArrangerTrackType.BASS
                val cycleSteps = (mc.notes.maxOfOrNull { it.startStep + it.durationSteps } ?: stepsPerBar)
                    .coerceAtLeast(stepsPerBar)
                var repOffset = 0
                while (blk.startStep + repOffset < blk.endStep) {
                    mc.notes.forEach { n ->
                        val absStep = blk.startStep + repOffset + n.startStep
                        if (absStep < blk.endStep) {
                            val noteBar = (absStep / stepsPerBar).coerceIn(0, totalBars - 1)
                            val sec = barSectionIndex[noteBar].let { sIdx -> if (sIdx >= 0) sortedSections[sIdx] else null }
                            val mutedInSec = sec != null && blk.trackId in sec.mutedTrackIds
                            if (!mutedInSec) {
                                midiTmp.add(
                                    MidiEvtTmp(
                                        step = absStep,
                                        isBass = isBass,
                                        pitch = n.pitch,
                                        cents = n.centsOffset,
                                        durSteps = n.durationSteps.coerceAtLeast(1),
                                        vel = n.velocity,
                                    ),
                                )
                            }
                        }
                    }
                    repOffset += cycleSteps
                }
            }
            midiTmp.sortBy { it.step }

            // Pré-aplatissement des blocs Audio (prises WAV/MP3)
            val clipPcms = ArrayList<FloatArray?>()
            val clipGains = ArrayList<Float>()
            val clipPans = ArrayList<Float>()
            val clipSendAs = ArrayList<Float>()
            val clipSendBs = ArrayList<Float>()
            val clipFilters = ArrayList<Float>()
            val clipTypes = ArrayList<ArrangerTrackType>()
            val audioEvts = ArrayList<AudioEvtTmp>()
            arrangement.blocks.forEach { blk ->
                val ac = blk.content as? ArrangerBlockContent.AudioBlock ?: return@forEach
                val trk = arrangement.tracks.firstOrNull { it.id == blk.trackId }
                val trkMuted = trk?.let { if (anyTrackSolo) !it.solo else it.muted } ?: false
                if (blk.muted || trkMuted) return@forEach
                val rawPcm = audioPcmBySampleId[ac.sampleId] ?: return@forEach
                if (rawPcm.size < 4) return@forEach
                val sIdx = (ac.trimStart * rawPcm.size).toInt().coerceIn(0, rawPcm.size - 2)
                val eIdx = (ac.trimEnd * rawPcm.size).toInt().coerceIn(sIdx + 2, rawPcm.size)
                val trimmed = if (sIdx == 0 && eIdx == rawPcm.size) rawPcm else rawPcm.copyOfRange(sIdx, eIdx)
                val clipIdx = clipPcms.size
                val gainLinear = (trk?.volume ?: 0.85f) * kotlin.math.exp(blk.gainDb * 0.11512925f)
                clipPcms.add(trimmed)
                clipGains.add(gainLinear.coerceIn(0f, 1.5f))
                clipPans.add((trk?.pan ?: 0f).coerceIn(-1f, 1f))
                clipSendAs.add((trk?.sendA ?: 0f).coerceIn(0f, 1f))
                clipSendBs.add((trk?.sendB ?: 0f).coerceIn(0f, 1f))
                clipFilters.add((trk?.filterCutoff ?: 1f).coerceIn(0.05f, 1f))
                clipTypes.add(trk?.type ?: ArrangerTrackType.VOCAL_AUDIO)

                val durMs = if (ac.durationMs > 0L) ac.durationMs else (trimmed.size * 1000L / sampleRate.coerceAtLeast(8000))
                val cycleSteps = ArrangerImporter.computeSyncedAudioLengthSteps(
                    durationMs = durMs,
                    projectBpm = project.bpm,
                    stepsPerBar = stepsPerBar,
                    stepsPerBeat = stepsPerBeat,
                ).coerceAtLeast(stepsPerBeat)

                var cur = blk.startStep
                while (cur < blk.endStep) {
                    val curBar = (cur / stepsPerBar).coerceIn(0, totalBars - 1)
                    val sec = barSectionIndex[curBar].let { secIdx -> if (secIdx >= 0) sortedSections[secIdx] else null }
                    val mutedInSection = sec != null && blk.trackId in sec.mutedTrackIds
                    if (!mutedInSection) {
                        audioEvts.add(AudioEvtTmp(step = cur, clipIdx = clipIdx))
                    }
                    cur += cycleSteps
                }
            }
            audioEvts.sortBy { it.step }

            val totalSteps = totalBars * stepsPerBar
            val autoLanes = arrangement.automationLanes

            val drumsVolAuto = ArrangerAutomation.compileTrackAutomation(autoLanes, drumsId, ArrangerAutomationTarget.VOLUME, totalSteps)
            val drumsFilterAuto = ArrangerAutomation.compileTrackAutomation(autoLanes, drumsId, ArrangerAutomationTarget.FILTER_CUTOFF, totalSteps)
            val drumsPanAuto = ArrangerAutomation.compileTrackAutomation(autoLanes, drumsId, ArrangerAutomationTarget.PAN, totalSteps)
            val drumsFxSendAuto = ArrangerAutomation.compileTrackAutomation(autoLanes, drumsId, ArrangerAutomationTarget.FX_SEND, totalSteps)

            val bassVolAuto = ArrangerAutomation.compileTrackAutomation(autoLanes, bassId, ArrangerAutomationTarget.VOLUME, totalSteps)
            val bassFilterAuto = ArrangerAutomation.compileTrackAutomation(autoLanes, bassId, ArrangerAutomationTarget.FILTER_CUTOFF, totalSteps)
            val bassPanAuto = ArrangerAutomation.compileTrackAutomation(autoLanes, bassId, ArrangerAutomationTarget.PAN, totalSteps)
            val bassFxSendAuto = ArrangerAutomation.compileTrackAutomation(autoLanes, bassId, ArrangerAutomationTarget.FX_SEND, totalSteps)

            val synthVolAuto = ArrangerAutomation.compileTrackAutomation(autoLanes, synthId, ArrangerAutomationTarget.VOLUME, totalSteps)
            val synthFilterAuto = ArrangerAutomation.compileTrackAutomation(autoLanes, synthId, ArrangerAutomationTarget.FILTER_CUTOFF, totalSteps)
            val synthPanAuto = ArrangerAutomation.compileTrackAutomation(autoLanes, synthId, ArrangerAutomationTarget.PAN, totalSteps)
            val synthFxSendAuto = ArrangerAutomation.compileTrackAutomation(autoLanes, synthId, ArrangerAutomationTarget.FX_SEND, totalSteps)

            val masterVolAuto = ArrangerAutomation.compileTrackAutomation(autoLanes, "master", ArrangerAutomationTarget.VOLUME, totalSteps)
            val masterFilterAuto = ArrangerAutomation.compileTrackAutomation(autoLanes, "master", ArrangerAutomationTarget.FILTER_CUTOFF, totalSteps)
            val masterFxSendAuto = ArrangerAutomation.compileTrackAutomation(autoLanes, "master", ArrangerAutomationTarget.FX_SEND, totalSteps)

            val drumsGainMult = ((drumsTrack?.volume ?: 0.90f) / 0.90f).coerceIn(0f, 1.8f)
            val bassGainMult = ((bassTrack?.volume ?: 0.85f) / 0.85f).coerceIn(0f, 1.8f)
            val synthGainMult = ((synthTrack?.volume ?: 0.78f) / 0.78f).coerceIn(0f, 1.8f)

            return ArrangerRuntimeSnapshot(
                totalBars = totalBars,
                timeSignature = timeSig,
                stepsPerBar = stepsPerBar,
                stepsPerBeat = stepsPerBeat,
                beatsPerBar = beatsPerBar,
                loopEnabled = normLoop.enabled,
                loopStartBar = normLoop.startBar,
                loopEndBar = normLoop.endBar,
                patterns = compiledPatterns,
                barPatternIndex = barPatternIndex,
                barPatternStepOffset = barPatternStepOffset,
                barMuteDrums = barMuteDrums,
                barMuteBass = barMuteBass,
                barMuteSynth = barMuteSynth,
                barSectionIndex = barSectionIndex,
                barHasBassMidiBlock = barHasBassMidiBlock,
                barHasSynthMidiBlock = barHasSynthMidiBlock,
                midiTriggerStep = IntArray(midiTmp.size) { midiTmp[it].step },
                midiTriggerIsBass = BooleanArray(midiTmp.size) { midiTmp[it].isBass },
                midiTriggerPitch = IntArray(midiTmp.size) { midiTmp[it].pitch },
                midiTriggerCents = FloatArray(midiTmp.size) { midiTmp[it].cents },
                midiTriggerDurSteps = IntArray(midiTmp.size) { midiTmp[it].durSteps },
                midiTriggerVel = FloatArray(midiTmp.size) { midiTmp[it].vel },
                audioClipPcms = clipPcms.toTypedArray(),
                audioClipGains = FloatArray(clipGains.size) { clipGains[it] },
                audioTriggerStep = IntArray(audioEvts.size) { audioEvts[it].step },
                audioTriggerClipIdx = IntArray(audioEvts.size) { audioEvts[it].clipIdx },
                drumsVolAuto = drumsVolAuto,
                drumsFilterAuto = drumsFilterAuto,
                drumsPanAuto = drumsPanAuto,
                drumsFxSendAuto = drumsFxSendAuto,
                bassVolAuto = bassVolAuto,
                bassFilterAuto = bassFilterAuto,
                bassPanAuto = bassPanAuto,
                bassFxSendAuto = bassFxSendAuto,
                synthVolAuto = synthVolAuto,
                synthFilterAuto = synthFilterAuto,
                synthPanAuto = synthPanAuto,
                synthFxSendAuto = synthFxSendAuto,
                masterVolAuto = masterVolAuto,
                masterFilterAuto = masterFilterAuto,
                masterFxSendAuto = masterFxSendAuto,
                drumsTrackGain = drumsGainMult,
                drumsTrackPan = drumsTrack?.pan ?: 0f,
                drumsTrackSendA = drumsTrack?.sendA ?: 0f,
                drumsTrackSendB = drumsTrack?.sendB ?: 0f,
                drumsTrackFilterCutoff = drumsTrack?.filterCutoff ?: 1f,
                bassTrackGain = bassGainMult,
                bassTrackPan = bassTrack?.pan ?: 0f,
                bassTrackSendA = bassTrack?.sendA ?: 0f,
                bassTrackSendB = bassTrack?.sendB ?: 0f,
                bassTrackFilterCutoff = bassTrack?.filterCutoff ?: 1f,
                synthTrackGain = synthGainMult,
                synthTrackPan = synthTrack?.pan ?: 0f,
                synthTrackSendA = synthTrack?.sendA ?: 0f,
                synthTrackSendB = synthTrack?.sendB ?: 0f,
                synthTrackFilterCutoff = synthTrack?.filterCutoff ?: 1f,
                audioClipPans = FloatArray(clipPans.size) { clipPans[it] },
                audioClipSendAs = FloatArray(clipSendAs.size) { clipSendAs[it] },
                audioClipSendBs = FloatArray(clipSendBs.size) { clipSendBs[it] },
                audioClipFilters = FloatArray(clipFilters.size) { clipFilters[it] },
                audioClipTrackTypes = clipTypes.toTypedArray(),
                barMuteVocal = barMuteVocal,
                barMuteFx = barMuteFx,
            )
        }
    }
}

/**
 * Horloge d'exécution temps réel sans allocation ni verrou.
 * À chaque échantillon, compare `songSampleFrame` à l'index fermé exact du prochain pas/mesure.
 */
class ArrangerTransportClock {
    companion object {
        const val FLAG_NONE = 0
        const val FLAG_STEP_TRIGGERED = 1
        const val FLAG_BAR_START = 2
        const val FLAG_LOOP_WRAPPED = 4
        const val FLAG_SONG_ENDED = 8
    }

    @JvmField var songSampleFrame: Long = 0L
    @JvmField var currentStepIndex: Long = 0L
    @JvmField var currentBarIndex: Int = 0
    @JvmField var nextStepSampleFrame: Long = 0L
    @JvmField var nextBarSampleFrame: Long = 0L

    private var cachedSampleRate = 48000
    private var cachedBpm = 120
    private var cachedTimeSig = TimeSignature(4, 4, false)
    private var cachedTotalBars = 4
    private var cachedLoopEnabled = false
    private var cachedLoopStartBar = 0
    private var cachedLoopEndBar = 4

    @JvmField var totalSongFrames: Long = 0L
    @JvmField var loopStartFrame: Long = 0L
    @JvmField var loopEndFrame: Long = 0L

    fun configure(
        sampleRate: Int,
        bpm: Int,
        timeSignature: TimeSignature,
        totalBars: Int,
        loopEnabled: Boolean,
        loopStartBar: Int,
        loopEndBar: Int,
    ) {
        val sr = sampleRate.coerceAtLeast(8000)
        val safeBpm = bpm.coerceIn(MIN_BPM, MAX_BPM)
        val safeTotal = totalBars.coerceAtLeast(1)
        val safeLoopStart = loopStartBar.coerceIn(0, safeTotal - 1)
        val safeLoopEnd = loopEndBar.coerceIn(safeLoopStart + 1, safeTotal)

        val changed = sr != cachedSampleRate ||
            safeBpm != cachedBpm ||
            timeSignature != cachedTimeSig ||
            safeTotal != cachedTotalBars

        cachedSampleRate = sr
        cachedBpm = safeBpm
        cachedTimeSig = timeSignature
        cachedTotalBars = safeTotal
        cachedLoopEnabled = loopEnabled
        cachedLoopStartBar = safeLoopStart
        cachedLoopEndBar = safeLoopEnd

        totalSongFrames = ArrangerClock.totalSongSamples(safeTotal, sr, safeBpm, timeSignature)
        loopStartFrame = ArrangerClock.sampleIndexForBar(safeLoopStart.toLong(), sr, safeBpm, timeSignature)
        loopEndFrame = ArrangerClock.sampleIndexForBar(safeLoopEnd.toLong(), sr, safeBpm, timeSignature)

        if (changed) {
            recomputeNextTargets()
        }
    }

    fun seekToSample(frame: Long) {
        val maxFrame = (totalSongFrames - 1L).coerceAtLeast(0L)
        songSampleFrame = frame.coerceIn(0L, maxFrame)
        val stepsPerBeat = cachedTimeSig.stepsPerBeat.coerceAtLeast(1)
        currentStepIndex = ArrangerClock.stepIndexAtSample(songSampleFrame, cachedSampleRate, cachedBpm, stepsPerBeat)
        currentBarIndex = ArrangerClock.barIndexAtSample(songSampleFrame, cachedSampleRate, cachedBpm, cachedTimeSig)
            .coerceIn(0, (cachedTotalBars - 1).coerceAtLeast(0))
        // Arme le déclenchement immédiat si le curseur tombe exactement sur un pas/mesure
        val curStepStart = ArrangerClock.sampleIndexForStep(currentStepIndex, cachedSampleRate, cachedBpm, stepsPerBeat)
        nextStepSampleFrame = if (songSampleFrame == curStepStart) curStepStart else ArrangerClock.sampleIndexForStep(currentStepIndex + 1L, cachedSampleRate, cachedBpm, stepsPerBeat)
        val curBarStart = ArrangerClock.sampleIndexForBar(currentBarIndex.toLong(), cachedSampleRate, cachedBpm, cachedTimeSig)
        nextBarSampleFrame = if (songSampleFrame == curBarStart) curBarStart else ArrangerClock.sampleIndexForBar(currentBarIndex.toLong() + 1L, cachedSampleRate, cachedBpm, cachedTimeSig)
    }

    fun seekToBar(barIndex: Int) {
        val safeBar = barIndex.coerceIn(0, (cachedTotalBars - 1).coerceAtLeast(0))
        val targetFrame = ArrangerClock.sampleIndexForBar(safeBar.toLong(), cachedSampleRate, cachedBpm, cachedTimeSig)
        seekToSample(targetFrame)
    }

    fun reset() {
        seekToSample(0L)
    }

    private fun recomputeNextTargets() {
        val stepsPerBeat = cachedTimeSig.stepsPerBeat.coerceAtLeast(1)
        currentStepIndex = ArrangerClock.stepIndexAtSample(songSampleFrame, cachedSampleRate, cachedBpm, stepsPerBeat)
        currentBarIndex = ArrangerClock.barIndexAtSample(songSampleFrame, cachedSampleRate, cachedBpm, cachedTimeSig)
            .coerceIn(0, (cachedTotalBars - 1).coerceAtLeast(0))
        val curStepStart = ArrangerClock.sampleIndexForStep(currentStepIndex, cachedSampleRate, cachedBpm, stepsPerBeat)
        nextStepSampleFrame = if (songSampleFrame <= curStepStart) curStepStart else ArrangerClock.sampleIndexForStep(currentStepIndex + 1L, cachedSampleRate, cachedBpm, stepsPerBeat)
        val curBarStart = ArrangerClock.sampleIndexForBar(currentBarIndex.toLong(), cachedSampleRate, cachedBpm, cachedTimeSig)
        nextBarSampleFrame = if (songSampleFrame <= curBarStart) curBarStart else ArrangerClock.sampleIndexForBar(currentBarIndex.toLong() + 1L, cachedSampleRate, cachedBpm, cachedTimeSig)
    }

    /**
     * Évalue l'échantillon courant puis avance d'1 échantillon.
     * Zéro allocation, zéro verrou, précision exacte à l'échantillon.
     */
    fun processCurrentSampleAndAdvance(): Int {
        var flags = FLAG_NONE

        // Bouclage de zone exact à l'échantillon
        if (cachedLoopEnabled && loopEndFrame > loopStartFrame && songSampleFrame >= loopEndFrame) {
            songSampleFrame = loopStartFrame
            recomputeNextTargets()
            flags = flags or FLAG_LOOP_WRAPPED
        } else if (totalSongFrames > 0L && songSampleFrame >= totalSongFrames) {
            // Fin du morceau (repart à 0 si boucle globale)
            return FLAG_SONG_ENDED
        }

        val stepsPerBeat = cachedTimeSig.stepsPerBeat.coerceAtLeast(1)
        if (songSampleFrame == nextBarSampleFrame) {
            currentBarIndex = ArrangerClock.barIndexAtSample(songSampleFrame, cachedSampleRate, cachedBpm, cachedTimeSig)
                .coerceIn(0, (cachedTotalBars - 1).coerceAtLeast(0))
            nextBarSampleFrame = ArrangerClock.sampleIndexForBar(
                currentBarIndex.toLong() + 1L,
                cachedSampleRate,
                cachedBpm,
                cachedTimeSig,
            )
            flags = flags or FLAG_BAR_START
        }

        if (songSampleFrame == nextStepSampleFrame) {
            currentStepIndex = ArrangerClock.stepIndexAtSample(songSampleFrame, cachedSampleRate, cachedBpm, stepsPerBeat)
            nextStepSampleFrame = ArrangerClock.sampleIndexForStep(
                currentStepIndex + 1L,
                cachedSampleRate,
                cachedBpm,
                stepsPerBeat,
            )
            flags = flags or FLAG_STEP_TRIGGERED
        }

        songSampleFrame++
        return flags
    }
}
