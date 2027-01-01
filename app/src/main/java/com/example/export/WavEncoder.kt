package com.example.export

import com.example.arranger.ArrangerClock
import com.example.arranger.ArrangerRuntimeSnapshot
import com.example.arranger.ArrangerTrackType
import com.example.arranger.ArrangerTransportClock
import com.example.audio.DrumSynthesizer
import com.example.audio.FastDsp
import com.example.fx.BusFxChainProcessor
import com.example.fx.MixerBus
import com.example.instruments.ArpMode
import com.example.instruments.BassSynthDsp
import com.example.instruments.PolySynthDsp
import com.example.music.MusicTheory
import com.example.sequencer.MAX_STEPS
import com.example.sequencer.PatternData
import com.example.sequencer.ProjectState
import com.example.sequencer.SequencerMath
import com.example.sequencer.TOTAL_PADS
import java.io.ByteArrayOutputStream
import java.io.OutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.math.abs

enum class WavBitDepth(val id: String, val label: String, val bits: Int) {
    PCM_16("pcm16", "WAV 16-bit PCM", 16),
    FLOAT_32("float32", "WAV 32-bit float", 32),
}

enum class ExportStem(val id: String, val label: String) {
    MASTER("master", "Mix Master"),
    DRUMS("drums", "Batterie"),
    BASS("bass", "Basse"),
    SYNTH("synth", "Synthé"),
}

enum class ArrangerExportStem(val id: String, val label: String) {
    MASTER("master", "Mix Master"),
    DRUMS("drums", "Batterie"),
    BASS("bass", "Basse"),
    SYNTH("synth", "Synthé"),
    VOCAL_AUDIO("vocal_audio", "Audio / Voix"),
    FX("fx", "Effets / FX"),
}

enum class ExportScope(val id: String, val label: String) {
    ACTIVE_PATTERN("pattern", "Pattern actif"),
    FULL_SONG("song", "Morceau entier"),
}

data class WavRenderResult(
    val bytesWritten: Long,
    val totalFrames: Long,
    val durationSec: Float,
    val peakLevel: Float,
)

/**
 * Moteur de rendu hors-ligne (bounce) unifié avec le moteur temps réel AudioTrackEngine :
 * - En portée ACTIVE_PATTERN : rend le pattern actif répété [repeatCount] fois.
 * - En portée FULL_SONG : compile [ArrangerRuntimeSnapshot] et pilote les événements
 *   via [ArrangerTransportClock] à l'échantillon exact, avec pistes mixeur, mutes par section,
 *   automation (Volume, Pan, Filtre, Envoi FX), bus Aux A/B, effets et limiteur doux identiques.
 */
object WavEncoder {

    private const val VOICE_HEADROOM = 0.5f

    private class OfflineVoice(
        val samples: FloatArray,
        var pos: Double = 0.0,
        val startPos: Double = 0.0,
        val endPos: Double = (samples.size - 1).toDouble().coerceAtLeast(0.0),
        val stepRate: Double = 1.0,
        val reverse: Boolean = false,
        val gainL: Float = 0.5f,
        val gainR: Float = 0.5f,
        val sendA: Float = 0f,
        val sendB: Float = 0f,
        val isAudioClip: Boolean = false,
    )

    private class ScheduledPadTrigger(
        var framesRemaining: Long,
        val padIndex: Int,
        val velocity: Float,
        val pitchCents: Float,
    )

    fun renderProjectToWav(
        project: ProjectState,
        output: OutputStream,
        sampleRate: Int = 48000,
        bitDepth: WavBitDepth = WavBitDepth.PCM_16,
        stem: ExportStem = ExportStem.MASTER,
        scope: ExportScope = ExportScope.ACTIVE_PATTERN,
        repeatCount: Int = 1,
        customPadSamples: Array<FloatArray?>? = null,
        includeTail: Boolean = true,
        audioPcmBySampleId: Map<String, FloatArray> = emptyMap(),
        arrangerStem: ArrangerExportStem? = null,
        onProgress: ((Float) -> Unit)? = null,
    ): WavRenderResult {
        val targetStem = arrangerStem ?: when (stem) {
            ExportStem.MASTER -> ArrangerExportStem.MASTER
            ExportStem.DRUMS -> ArrangerExportStem.DRUMS
            ExportStem.BASS -> ArrangerExportStem.BASS
            ExportStem.SYNTH -> ArrangerExportStem.SYNTH
        }
        return if (scope == ExportScope.FULL_SONG) {
            renderFullArrangement(
                project = project,
                output = output,
                pcm16Out = null,
                sampleRate = sampleRate,
                bitDepth = bitDepth,
                stem = targetStem,
                customPadSamples = customPadSamples,
                includeTail = includeTail,
                audioPcmBySampleId = audioPcmBySampleId,
                onProgress = onProgress,
            )
        } else {
            renderPatternScope(
                project = project,
                output = output,
                pcm16Out = null,
                sampleRate = sampleRate,
                bitDepth = bitDepth,
                stem = targetStem,
                repeatCount = repeatCount.coerceIn(1, 8),
                customPadSamples = customPadSamples,
                includeTail = includeTail,
                onProgress = onProgress,
            )
        }
    }

    /**
     * Rend l'arrangement complet en PCM 16-bit stéréo entrelacé (L, R, L, R…)
     * pour alimenter directement les encodeurs FLAC / AAC avec le même moteur exact.
     */
    fun renderArrangementPcm16(
        project: ProjectState,
        sampleRate: Int = 48000,
        stem: ArrangerExportStem = ArrangerExportStem.MASTER,
        scope: ExportScope = ExportScope.FULL_SONG,
        repeatCount: Int = 1,
        customPadSamples: Array<FloatArray?>? = null,
        includeTail: Boolean = false,
        audioPcmBySampleId: Map<String, FloatArray> = emptyMap(),
        onProgress: ((Float) -> Unit)? = null,
    ): Pair<ShortArray, WavRenderResult> {
        val pcmSink = ShortArrayBuilder()
        val result = if (scope == ExportScope.FULL_SONG) {
            renderFullArrangement(
                project = project,
                output = null,
                pcm16Out = pcmSink,
                sampleRate = sampleRate,
                bitDepth = WavBitDepth.PCM_16,
                stem = stem,
                customPadSamples = customPadSamples,
                includeTail = includeTail,
                audioPcmBySampleId = audioPcmBySampleId,
                onProgress = onProgress,
            )
        } else {
            renderPatternScope(
                project = project,
                output = null,
                pcm16Out = pcmSink,
                sampleRate = sampleRate,
                bitDepth = WavBitDepth.PCM_16,
                stem = stem,
                repeatCount = repeatCount.coerceIn(1, 8),
                customPadSamples = customPadSamples,
                includeTail = includeTail,
                onProgress = onProgress,
            )
        }
        return pcmSink.toShortArray() to result
    }

    fun renderToByteArray(
        project: ProjectState,
        sampleRate: Int = 22050,
        bitDepth: WavBitDepth = WavBitDepth.PCM_16,
        stem: ExportStem = ExportStem.MASTER,
        scope: ExportScope = ExportScope.ACTIVE_PATTERN,
        customPadSamples: Array<FloatArray?>? = null,
        includeTail: Boolean = true,
        audioPcmBySampleId: Map<String, FloatArray> = emptyMap(),
        arrangerStem: ArrangerExportStem? = null,
    ): Pair<ByteArray, WavRenderResult> {
        val baos = ByteArrayOutputStream()
        val res = renderProjectToWav(
            project = project,
            output = baos,
            sampleRate = sampleRate,
            bitDepth = bitDepth,
            stem = stem,
            scope = scope,
            repeatCount = 1,
            customPadSamples = customPadSamples,
            includeTail = includeTail,
            audioPcmBySampleId = audioPcmBySampleId,
            arrangerStem = arrangerStem,
        )
        return baos.toByteArray() to res
    }

    /**
     * Exporte en lot les 4 stems WAV historiques (Master, Batterie, Basse, Synthé) dans une archive ZIP.
     */
    fun renderStemsZip(
        project: ProjectState,
        output: OutputStream,
        baseName: String,
        sampleRate: Int = 48000,
        bitDepth: WavBitDepth = WavBitDepth.PCM_16,
        scope: ExportScope = ExportScope.ACTIVE_PATTERN,
        repeatCount: Int = 1,
        customPadSamples: Array<FloatArray?>? = null,
        includeTail: Boolean = true,
        audioPcmBySampleId: Map<String, FloatArray> = emptyMap(),
        onProgress: ((Float) -> Unit)? = null,
    ): Pair<Long, Float> {
        val safeBase = sanitizeFileBase(baseName)
        val stems = ExportStem.entries
        var totalUncompressed = 0L
        var durationSec = 0f

        ZipOutputStream(output).use { zip ->
            stems.forEachIndexed { idx, stem ->
                val baos = ByteArrayOutputStream()
                val res = renderProjectToWav(
                    project = project,
                    output = baos,
                    sampleRate = sampleRate,
                    bitDepth = bitDepth,
                    stem = stem,
                    scope = scope,
                    repeatCount = repeatCount,
                    customPadSamples = customPadSamples,
                    includeTail = includeTail,
                    audioPcmBySampleId = audioPcmBySampleId,
                    onProgress = { p ->
                        val overall = (idx.toFloat() + p.coerceIn(0f, 1f)) / stems.size.toFloat()
                        onProgress?.invoke(overall.coerceIn(0f, 1f))
                    },
                )
                val bytes = baos.toByteArray()
                zip.putNextEntry(ZipEntry("${safeBase}_${stem.id}.wav"))
                zip.write(bytes)
                zip.closeEntry()
                totalUncompressed += bytes.size.toLong()
                durationSec = maxOf(durationSec, res.durationSec)
            }
            zip.finish()
        }
        onProgress?.invoke(1f)
        return totalUncompressed to durationSec
    }

    /**
     * Exporte en lot toutes les pistes séparées de l'Arrangeur (Master, Batterie, Basse, Synthé,
     * Audio/Voix, FX) au format WAV dans une archive ZIP.
     */
    fun renderArrangerStemsZip(
        project: ProjectState,
        output: OutputStream,
        baseName: String,
        sampleRate: Int = 48000,
        bitDepth: WavBitDepth = WavBitDepth.PCM_16,
        customPadSamples: Array<FloatArray?>? = null,
        includeTail: Boolean = false,
        audioPcmBySampleId: Map<String, FloatArray> = emptyMap(),
        onProgress: ((Float) -> Unit)? = null,
    ): Pair<Long, Float> {
        val safeBase = sanitizeFileBase(baseName)
        val stems = ArrangerExportStem.entries
        var totalUncompressed = 0L
        var durationSec = 0f

        ZipOutputStream(output).use { zip ->
            stems.forEachIndexed { idx, stem ->
                val baos = ByteArrayOutputStream()
                val res = renderFullArrangement(
                    project = project,
                    output = baos,
                    pcm16Out = null,
                    sampleRate = sampleRate,
                    bitDepth = bitDepth,
                    stem = stem,
                    customPadSamples = customPadSamples,
                    includeTail = includeTail,
                    audioPcmBySampleId = audioPcmBySampleId,
                    onProgress = { p ->
                        val overall = (idx.toFloat() + p.coerceIn(0f, 1f)) / stems.size.toFloat()
                        onProgress?.invoke(overall.coerceIn(0f, 1f))
                    },
                )
                val bytes = baos.toByteArray()
                zip.putNextEntry(ZipEntry("${safeBase}_${stem.id}.wav"))
                zip.write(bytes)
                zip.closeEntry()
                totalUncompressed += bytes.size.toLong()
                durationSec = maxOf(durationSec, res.durationSec)
            }
            zip.finish()
        }
        onProgress?.invoke(1f)
        return totalUncompressed to durationSec
    }

    private fun renderFullArrangement(
        project: ProjectState,
        output: OutputStream?,
        pcm16Out: ShortArrayBuilder?,
        sampleRate: Int,
        bitDepth: WavBitDepth,
        stem: ArrangerExportStem,
        customPadSamples: Array<FloatArray?>?,
        includeTail: Boolean,
        audioPcmBySampleId: Map<String, FloatArray>,
        onProgress: ((Float) -> Unit)?,
    ): WavRenderResult {
        val safeSr = sampleRate.coerceAtLeast(8000)
        val snap = ArrangerRuntimeSnapshot.compile(project, audioPcmBySampleId, safeSr)
        val clock = ArrangerTransportClock().apply {
            configure(
                sampleRate = safeSr,
                bpm = project.bpm,
                timeSignature = snap.timeSignature,
                totalBars = snap.totalBars,
                loopEnabled = false,
                loopStartBar = 0,
                loopEndBar = snap.totalBars,
            )
            reset()
        }

        val songFrames = ArrangerClock.totalSongSamples(snap.totalBars, safeSr, project.bpm, snap.timeSignature)
        val tailFrames = if (includeTail) (safeSr * 0.5).toLong() else 0L
        val totalFrames = (songFrames + tailFrames).coerceAtLeast(1L)

        val kitBuffers = DrumSynthesizer.synthesizeKit(project.kitType, safeSr)
        val bassDsp = BassSynthDsp(safeSr).apply { applyParams(project.bassParams) }
        val synthDsp = PolySynthDsp(safeSr).apply {
            applyParams(project.synthParams)
            setBpm(project.bpm)
        }
        val drumsFx = BusFxChainProcessor(safeSr)
        val bassFx = BusFxChainProcessor(safeSr)
        val synthFx = BusFxChainProcessor(safeSr)
        val masterFx = BusFxChainProcessor(safeSr)

        val chDrums = project.mixerChannels.firstOrNull { it.bus == MixerBus.DRUMS }
        val chBass = project.mixerChannels.firstOrNull { it.bus == MixerBus.BASS }
        val chSynth = project.mixerChannels.firstOrNull { it.bus == MixerBus.SYNTH }
        val chMaster = project.mixerChannels.firstOrNull { it.bus == MixerBus.MASTER }
        val anyBusSolo = (chDrums?.solo == true) || (chBass?.solo == true) || (chSynth?.solo == true)

        val baseDrumsActive = if (anyBusSolo) (chDrums?.solo == true) else (chDrums?.muted != true)
        val baseBassActive = if (anyBusSolo) (chBass?.solo == true) else (chBass?.muted != true)
        val baseSynthActive = if (anyBusSolo) (chSynth?.solo == true) else (chSynth?.muted != true)

        val includeDrums = stem == ArrangerExportStem.MASTER || stem == ArrangerExportStem.DRUMS
        val includeBass = stem == ArrangerExportStem.MASTER || stem == ArrangerExportStem.BASS
        val includeSynth = stem == ArrangerExportStem.MASTER || stem == ArrangerExportStem.SYNTH
        val includeVocalClips = stem == ArrangerExportStem.MASTER || stem == ArrangerExportStem.VOCAL_AUDIO
        val includeFxTrack = stem == ArrangerExportStem.MASTER || stem == ArrangerExportStem.FX
        val isIsolatedStem = stem != ArrangerExportStem.MASTER

        val fxDrumsSlots = project.fxRack[MixerBus.DRUMS].orEmpty()
        val fxBassSlots = project.fxRack[MixerBus.BASS].orEmpty()
        val fxSynthSlots = project.fxRack[MixerBus.SYNTH].orEmpty()
        val fxMasterSlots = project.fxRack[MixerBus.MASTER].orEmpty()
        val drumsFxActive = drumsFx.hasActiveEffect(fxDrumsSlots)
        val bassFxActive = bassFx.hasActiveEffect(fxBassSlots)
        val synthFxActive = synthFx.hasActiveEffect(fxSynthSlots)
        val masterFxActive = masterFx.hasActiveEffect(fxMasterSlots)

        val bytesPerSample = bitDepth.bits / 8
        val dataSize = totalFrames * 2L * bytesPerSample
        if (output != null) {
            writeWavHeader(output, safeSr, 2, bitDepth, dataSize)
        }
        pcm16Out?.ensureCapacity((totalFrames * 2L).coerceAtMost(Int.MAX_VALUE.toLong()).toInt())

        val activeVoices = ArrayList<OfflineVoice>(48)
        val scheduledHits = ArrayList<ScheduledPadTrigger>(32)
        val chunkFrames = 1024
        val byteBuf = ByteBuffer.allocate(chunkFrames * 2 * bytesPerSample).order(ByteOrder.LITTLE_ENDIAN)

        // Aux A (Ping-Pong Delay) & Aux B (Schroeder Reverb)
        val maxDelaySamples = (safeSr * 1.35).toInt()
        val delayL = FloatArray(maxDelaySamples)
        val delayR = FloatArray(maxDelaySamples)
        var delayWrite = 0
        var auxATailRemaining = 0

        val combSizes = intArrayOf(
            (safeSr * 0.0297).toInt().coerceAtLeast(64),
            (safeSr * 0.0371).toInt().coerceAtLeast(64),
            (safeSr * 0.0411).toInt().coerceAtLeast(64),
            (safeSr * 0.0437).toInt().coerceAtLeast(64),
        )
        val combsL = Array(4) { FloatArray(combSizes[it]) }
        val combsR = Array(4) { FloatArray(combSizes[it] + 23) }
        val combIdxL = IntArray(4)
        val combIdxR = IntArray(4)
        val combStoreL = FloatArray(4)
        val combStoreR = FloatArray(4)
        var auxBTailRemaining = 0

        val spStep = ArrangerClock.samplesPerStepDouble(safeSr, project.bpm, snap.stepsPerBeat)
        val delayFrames = (spStep * 3.0).toInt().coerceIn(512, maxDelaySamples - 1)
        val scDecay = FastDsp.decayMultiplierMs(190f, safeSr)
        val dcCoeff = FastDsp.dcBlockerCoeff(safeSr, 18f)
        val paramSmooth = FastDsp.smoothingCoeff(12f, safeSr)

        var sidechainEnv = 0f
        var peak = 0f
        var writtenFrames = 0L
        var arpStepCounter = 0
        var rngState = 0x123456789ABCDEFuL

        fun nextRandFloat(): Float {
            rngState = rngState xor (rngState shr 12)
            rngState = rngState xor (rngState shl 25)
            rngState = rngState xor (rngState shr 27)
            val v = (rngState * 2685821657736338717uL) shr 40
            return v.toFloat() / 16777216f
        }

        fun spawnPad(padIndex: Int, vel: Float, pitchOffsetCents: Float) {
            if (!includeDrums) return
            val padCfg = project.pads.getOrNull(padIndex)
            if (padCfg?.muted == true) return
            val buf = customPadSamples?.getOrNull(padIndex)?.takeIf { it.size >= 2 }
                ?: kitBuffers.getOrNull(padIndex) ?: return
            if (buf.isEmpty()) return
            if (padIndex == 0 || padIndex == 16) sidechainEnv = 1f
            val trimS = (padCfg?.trimStart ?: 0f).coerceIn(0f, 0.95f)
            val trimE = (padCfg?.trimEnd ?: 1f).coerceIn(trimS + 0.02f, 1f)
            val startP = (trimS * buf.size).toDouble().coerceIn(0.0, (buf.size - 2).toDouble().coerceAtLeast(0.0))
            val endP = (trimE * buf.size).toDouble().coerceIn(startP + 1.0, (buf.size - 1).toDouble().coerceAtLeast(0.0))
            val rev = padCfg?.reverse == true
            val vGain = vel.coerceIn(0.05f, 1f) * (padCfg?.volume ?: 0.85f) * VOICE_HEADROOM
            val pan = (padCfg?.pan ?: 0f).coerceIn(-1f, 1f)
            val rate = SequencerMath.pitchRatioFromCents((padCfg?.totalPitchCents ?: 0f) + pitchOffsetCents).toDouble()
            activeVoices.add(
                OfflineVoice(
                    samples = buf,
                    pos = if (rev) endP else startP,
                    startPos = startP,
                    endPos = endP,
                    stepRate = rate,
                    reverse = rev,
                    gainL = vGain * FastDsp.panGainL(pan),
                    gainR = vGain * FastDsp.panGainR(pan),
                    sendA = padCfg?.sendA ?: 0f,
                    sendB = padCfg?.sendB ?: 0f,
                    isAudioClip = false,
                ),
            )
            if (activeVoices.size > 64) activeVoices.removeAt(0)
        }

        var dcPrevInL = 0f; var dcPrevOutL = 0f
        var dcPrevInR = 0f; var dcPrevOutR = 0f
        var dFiltLpL = 0f; var dFiltLpR = 0f
        var bFiltLpL = 0f; var bFiltLpR = 0f
        var sFiltLpL = 0f; var sFiltLpR = 0f
        var mFiltLpL = 0f; var mFiltLpR = 0f

        var smoothDGL = 0.8f; var smoothDGR = 0.8f
        var smoothBGL = 0.8f; var smoothBGR = 0.8f
        var smoothSGL = 0.7f; var smoothSGR = 0.7f
        var smoothMasterGain = if (stem == ArrangerExportStem.MASTER) project.masterGain else 0.95f

        var sectionMuteDrums = false
        var sectionMuteBass = false
        var sectionMuteSynth = false

        val chordMidi = IntArray(4)
        val chordCents = FloatArray(4)

        fun fillScaleDegree(rootPc: Int, intervals: FloatArray, baseOctave: Int, degree: Int, outIdx: Int) {
            val n = intervals.size
            val octShift = Math.floorDiv(degree, n)
            val degIdx = Math.floorMod(degree, n)
            val cents = intervals[degIdx]
            val semi = (cents / 100f).toInt()
            val remCents = cents - semi * 100f
            val midi = (baseOctave + 1 + octShift) * 12 + rootPc.coerceIn(0, 11) + semi
            chordMidi[outIdx] = midi.coerceIn(12, 108)
            chordCents[outIdx] = remCents
        }

        fun triggerArrangerStep(barIdx: Int, stepNum: Long) {
            val safeBar = barIdx.coerceIn(0, (snap.totalBars - 1).coerceAtLeast(0))
            sectionMuteDrums = safeBar < snap.barMuteDrums.size && snap.barMuteDrums[safeBar]
            sectionMuteBass = safeBar < snap.barMuteBass.size && snap.barMuteBass[safeBar]
            sectionMuteSynth = safeBar < snap.barMuteSynth.size && snap.barMuteSynth[safeBar]

            val stepInBar = (stepNum % snap.stepsPerBar.toLong()).toInt().coerceAtLeast(0)
            val patIdx = if (safeBar < snap.barPatternIndex.size) snap.barPatternIndex[safeBar] else -1
            if (patIdx >= 0 && patIdx < snap.patterns.size && includeDrums && !sectionMuteDrums) {
                val pat = snap.patterns[patIdx]
                val patOffset = if (safeBar < snap.barPatternStepOffset.size) snap.barPatternStepOffset[safeBar] else 0
                val patStep = (patOffset + stepInBar) % pat.lengthSteps.coerceAtLeast(1)
                val swingFrac = SequencerMath.swingOffsetFraction(patStep, project.swingPercent)
                for (p in 0 until TOTAL_PADS) {
                    val trkLen = pat.trackLengths[p]
                    val trkStep = ((patOffset + stepInBar) % trkLen).coerceAtLeast(0)
                    val idx = p * MAX_STEPS + trkStep
                    if (!pat.active[idx]) continue
                    val prob = pat.probability[idx]
                    if (prob < 0.999f && nextRandFloat() > prob) continue

                    val vel = pat.velocity[idx]
                    val micro = pat.microOffset[idx].toDouble()
                    val pitch = pat.pitchCents[idx]
                    val ratch = pat.ratchet[idx]
                    val baseDelayFrames = ((swingFrac + micro) * spStep).toLong().coerceAtLeast(0L)
                    if (ratch <= 1) {
                        if (baseDelayFrames <= 0L) spawnPad(p, vel, pitch)
                        else scheduledHits.add(ScheduledPadTrigger(baseDelayFrames, p, vel, pitch))
                    } else {
                        val subInterval = spStep / ratch.toDouble()
                        for (r in 0 until ratch) {
                            val subDelay = baseDelayFrames + (r * subInterval).toLong()
                            val subVel = (vel * (1f - r * 0.06f)).coerceAtLeast(0.25f)
                            if (subDelay <= 0L) spawnPad(p, subVel, pitch)
                            else scheduledHits.add(ScheduledPadTrigger(subDelay, p, subVel, pitch))
                        }
                    }
                }
            }

            val totalSongSteps = snap.totalBars * snap.stepsPerBar
            val stepInt = if (totalSongSteps > 0) (stepNum % totalSongSteps.toLong()).toInt().coerceAtLeast(0) else 0

            val hasBassMidi = safeBar < snap.barHasBassMidiBlock.size && snap.barHasBassMidiBlock[safeBar]
            if (includeBass && !sectionMuteBass && !hasBassMidi) {
                val bs = project.bassPattern.stepAt((stepNum % project.bassPattern.safeLength).toInt().coerceAtLeast(0))
                if (bs.active) {
                    val gateS = (bs.gateSteps * spStep).toLong().coerceAtLeast(128L)
                    bassDsp.noteOn(bs.midiNote, bs.centsOffset, bs.velocity, bs.accent, bs.slide, gateS)
                }
            }

            val hasSynthMidi = safeBar < snap.barHasSynthMidiBlock.size && snap.barHasSynthMidiBlock[safeBar]
            if (includeSynth && !sectionMuteSynth && !hasSynthMidi) {
                val ss = project.synthPattern.stepAt((stepNum % project.synthPattern.safeLength).toInt().coerceAtLeast(0))
                if (ss.active) {
                    val gateS = (ss.gateSteps * spStep).toLong().coerceAtLeast(256L)
                    val sp = project.synthParams
                    val intervals = sp.scale.centsIntervals
                    if (ss.isChord) {
                        fillScaleDegree(sp.rootNote, intervals, 3, ss.chordDegree, 0)
                        fillScaleDegree(sp.rootNote, intervals, 3, ss.chordDegree + 2, 1)
                        fillScaleDegree(sp.rootNote, intervals, 3, ss.chordDegree + 4, 2)
                        if (sp.arpMode == ArpMode.OFF) {
                            for (c in 0 until 3) synthDsp.noteOn(chordMidi[c], chordCents[c], ss.velocity, gateS)
                        } else {
                            val pick = when (sp.arpMode) {
                                ArpMode.UP -> arpStepCounter % 3
                                ArpMode.DOWN -> 2 - (arpStepCounter % 3)
                                ArpMode.UP_DOWN -> {
                                    val pos = arpStepCounter % 4
                                    if (pos < 3) pos else 4 - pos
                                }
                                ArpMode.RANDOM -> (nextRandFloat() * 3f).toInt().coerceIn(0, 2)
                                ArpMode.OFF -> 0
                            }
                            arpStepCounter++
                            synthDsp.noteOn(chordMidi[pick], chordCents[pick], ss.velocity, (spStep * 1.1).toLong())
                        }
                    } else {
                        fillScaleDegree(sp.rootNote, intervals, 4, ss.chordDegree, 0)
                        synthDsp.noteOn(chordMidi[0], chordCents[0], ss.velocity, gateS)
                    }
                }
            }

            if (snap.midiTriggerStep.isNotEmpty()) {
                var mi = snap.firstMidiIndexAtOrAfter(stepInt)
                val mSteps = snap.midiTriggerStep
                while (mi < mSteps.size && mSteps[mi] == stepInt) {
                    val isBassNote = snap.midiTriggerIsBass[mi]
                    val gate = (snap.midiTriggerDurSteps[mi] * spStep).toLong().coerceAtLeast(160L)
                    if (isBassNote && includeBass && !sectionMuteBass) {
                        bassDsp.noteOn(
                            midiNote = snap.midiTriggerPitch[mi],
                            centsOffset = snap.midiTriggerCents[mi],
                            velocity = snap.midiTriggerVel[mi],
                            accent = snap.midiTriggerVel[mi] > 0.88f,
                            slide = false,
                            gateSamples = gate,
                        )
                    } else if (!isBassNote && includeSynth && !sectionMuteSynth) {
                        synthDsp.noteOn(
                            midiNote = snap.midiTriggerPitch[mi],
                            centsOffset = snap.midiTriggerCents[mi],
                            velocity = snap.midiTriggerVel[mi],
                            gateSamples = gate,
                        )
                    }
                    mi++
                }
            }

            if (snap.audioTriggerStep.isNotEmpty()) {
                var ai = snap.firstAudioIndexAtOrAfter(stepInt)
                val aSteps = snap.audioTriggerStep
                while (ai < aSteps.size && aSteps[ai] == stepInt) {
                    val clipIdx = snap.audioTriggerClipIdx[ai]
                    if (clipIdx in snap.audioClipPcms.indices) {
                        val pcm = snap.audioClipPcms[clipIdx]
                        val trkType = snap.audioClipTrackTypes.getOrNull(clipIdx) ?: ArrangerTrackType.VOCAL_AUDIO
                        val clipWanted = when (trkType) {
                            ArrangerTrackType.FX -> includeFxTrack
                            ArrangerTrackType.DRUMS -> includeDrums
                            ArrangerTrackType.BASS -> includeBass
                            ArrangerTrackType.SYNTH -> includeSynth
                            ArrangerTrackType.VOCAL_AUDIO -> includeVocalClips
                        }
                        if (clipWanted && pcm != null && pcm.size >= 2) {
                            val gain = ((if (clipIdx < snap.audioClipGains.size) snap.audioClipGains[clipIdx] else 0.85f) * VOICE_HEADROOM).coerceIn(0f, 1.5f)
                            val pan = if (clipIdx < snap.audioClipPans.size) snap.audioClipPans[clipIdx] else 0f
                            val sA = if (clipIdx < snap.audioClipSendAs.size) snap.audioClipSendAs[clipIdx] else 0f
                            val sB = if (clipIdx < snap.audioClipSendBs.size) snap.audioClipSendBs[clipIdx] else 0f
                            activeVoices.add(
                                OfflineVoice(
                                    samples = pcm,
                                    pos = 0.0,
                                    startPos = 0.0,
                                    endPos = (pcm.size - 1).toDouble(),
                                    stepRate = 1.0,
                                    reverse = false,
                                    gainL = gain * FastDsp.panGainL(pan),
                                    gainR = gain * FastDsp.panGainR(pan),
                                    sendA = sA,
                                    sendB = sB,
                                    isAudioClip = true,
                                ),
                            )
                            if (activeVoices.size > 64) activeVoices.removeAt(0)
                        }
                    }
                    ai++
                }
            }
        }

        while (writtenFrames < totalFrames) {
            byteBuf.clear()
            val framesThisChunk = minOf(chunkFrames.toLong(), totalFrames - writtenFrames).toInt()
            if (drumsFxActive) drumsFx.prepareBlock(fxDrumsSlots, project.bpm)
            if (bassFxActive) bassFx.prepareBlock(fxBassSlots, project.bpm)
            if (synthFxActive) synthFx.prepareBlock(fxSynthSlots, project.bpm)
            if (masterFxActive) masterFx.prepareBlock(fxMasterSlots, project.bpm)

            for (f in 0 until framesThisChunk) {
                val frameIdx = writtenFrames + f
                val inSong = frameIdx < songFrames
                if (inSong) {
                    val flags = clock.processCurrentSampleAndAdvance()
                    if ((flags and ArrangerTransportClock.FLAG_STEP_TRIGGERED) != 0) {
                        triggerArrangerStep(clock.currentBarIndex, clock.currentStepIndex)
                    }
                } else if (frameIdx == songFrames) {
                    bassDsp.noteOff()
                    synthDsp.releaseAllNotes()
                }

                var hi = scheduledHits.size - 1
                while (hi >= 0) {
                    val sh = scheduledHits[hi]
                    if (sh.framesRemaining <= 0L) {
                        scheduledHits.removeAt(hi)
                        spawnPad(sh.padIndex, sh.velocity, sh.pitchCents)
                    } else {
                        sh.framesRemaining--
                    }
                    hi--
                }

                val curStep = clock.currentStepIndex.toInt().coerceAtLeast(0)

                val dAct = includeDrums && (isIsolatedStem || baseDrumsActive) && !sectionMuteDrums
                val bAct = includeBass && (isIsolatedStem || baseBassActive) && !sectionMuteBass
                val sAct = includeSynth && (isIsolatedStem || baseSynthActive) && !sectionMuteSynth

                var dVol = if (dAct) ((if (isIsolatedStem) 0.9f else (chDrums?.volume ?: 0.9f)) * snap.drumsTrackGain * snap.getDrumsVolumeAtStep(curStep)) else 0f
                val dPan = ((chDrums?.pan ?: 0f) + snap.drumsTrackPan + snap.getDrumsPanAtStep(curStep)).coerceIn(-1f, 1f)
                val dAutoFx = snap.getDrumsFxSendAtStep(curStep)
                val dSendA = ((chDrums?.sendA ?: 0f) + snap.drumsTrackSendA + dAutoFx * 0.5f).coerceIn(0f, 1f)
                val dSendB = ((chDrums?.sendB ?: 0f) + snap.drumsTrackSendB + dAutoFx * 0.7f).coerceIn(0f, 1f)
                val dFiltNorm = minOf(snap.drumsTrackFilterCutoff, snap.getDrumsFilterCutoffAtStep(curStep)).coerceIn(0.05f, 1f)
                val dFiltAlpha = if (dFiltNorm < 0.98f) (0.015f + dFiltNorm * dFiltNorm * 0.85f).coerceIn(0.015f, 0.92f) else 1f

                var bVol = if (bAct) ((if (isIsolatedStem) 0.85f else (chBass?.volume ?: 0.85f)) * snap.bassTrackGain * snap.getBassVolumeAtStep(curStep)) else 0f
                val bPan = ((chBass?.pan ?: 0f) + snap.bassTrackPan + snap.getBassPanAtStep(curStep)).coerceIn(-1f, 1f)
                val bAutoFx = snap.getBassFxSendAtStep(curStep)
                val bSendA = ((chBass?.sendA ?: 0f) + snap.bassTrackSendA + bAutoFx * 0.5f).coerceIn(0f, 1f)
                val bSendB = ((chBass?.sendB ?: 0f) + snap.bassTrackSendB + bAutoFx * 0.7f).coerceIn(0f, 1f)
                val bFiltNorm = minOf(snap.bassTrackFilterCutoff, snap.getBassFilterCutoffAtStep(curStep)).coerceIn(0.05f, 1f)
                val bFiltAlpha = if (bFiltNorm < 0.98f) (0.015f + bFiltNorm * bFiltNorm * 0.85f).coerceIn(0.015f, 0.92f) else 1f

                var sVol = if (sAct) ((if (isIsolatedStem) 0.78f else (chSynth?.volume ?: 0.78f)) * snap.synthTrackGain * snap.getSynthVolumeAtStep(curStep)) else 0f
                val sPan = ((chSynth?.pan ?: 0f) + snap.synthTrackPan + snap.getSynthPanAtStep(curStep)).coerceIn(-1f, 1f)
                val sAutoFx = snap.getSynthFxSendAtStep(curStep)
                val sSendA = ((chSynth?.sendA ?: 0f) + snap.synthTrackSendA + sAutoFx * 0.5f).coerceIn(0f, 1f)
                val sSendB = ((chSynth?.sendB ?: 0f) + snap.synthTrackSendB + sAutoFx * 0.7f).coerceIn(0f, 1f)
                val sFiltNorm = minOf(snap.synthTrackFilterCutoff, snap.getSynthFilterCutoffAtStep(curStep)).coerceIn(0.05f, 1f)
                val sFiltAlpha = if (sFiltNorm < 0.98f) (0.015f + sFiltNorm * sFiltNorm * 0.85f).coerceIn(0.015f, 0.92f) else 1f

                val mFiltNorm = snap.getMasterFilterCutoffAtStep(curStep).coerceIn(0.05f, 1f)
                val mFiltAlpha = if (mFiltNorm < 0.98f) (0.015f + mFiltNorm * mFiltNorm * 0.85f).coerceIn(0.015f, 0.92f) else 1f
                val mFxSend = snap.getMasterFxSendAtStep(curStep).coerceIn(0f, 1f)

                val tDGL = dVol * FastDsp.panGainL(dPan)
                val tDGR = dVol * FastDsp.panGainR(dPan)
                val tBGL = bVol * FastDsp.panGainL(bPan)
                val tBGR = bVol * FastDsp.panGainR(bPan)
                val tSGL = sVol * FastDsp.panGainL(sPan)
                val tSGR = sVol * FastDsp.panGainR(sPan)
                val tMG = (if (stem == ArrangerExportStem.MASTER) ((chMaster?.volume ?: project.masterGain) * (if (chMaster?.muted == true) 0f else 1f)) else 0.95f) *
                    snap.getMasterVolumeAtStep(curStep)

                smoothDGL += (tDGL - smoothDGL) * paramSmooth
                smoothDGR += (tDGR - smoothDGR) * paramSmooth
                smoothBGL += (tBGL - smoothBGL) * paramSmooth
                smoothBGR += (tBGR - smoothBGR) * paramSmooth
                smoothSGL += (tSGL - smoothSGL) * paramSmooth
                smoothSGR += (tSGR - smoothSGR) * paramSmooth
                smoothMasterGain += (tMG - smoothMasterGain) * paramSmooth

                var drumL = 0f; var drumR = 0f
                var clipL = 0f; var clipR = 0f
                var sendAL = 0f; var sendAR = 0f
                var sendBL = 0f; var sendBR = 0f

                var i = activeVoices.size - 1
                while (i >= 0) {
                    val v = activeVoices[i]
                    val done = if (v.reverse) v.pos <= v.startPos else v.pos >= v.endPos
                    if (done || v.samples.isEmpty()) {
                        activeVoices.removeAt(i)
                    } else {
                        val idx0 = v.pos.toInt().coerceIn(0, v.samples.size - 1)
                        val idx1 = if (v.reverse) (idx0 - 1).coerceAtLeast(0) else (idx0 + 1).coerceAtMost(v.samples.size - 1)
                        val frac = abs(v.pos - idx0).toFloat()
                        val s = v.samples[idx0] + (v.samples[idx1] - v.samples[idx0]) * frac
                        val l = s * v.gainL
                        val r = s * v.gainR
                        if (v.isAudioClip) {
                            clipL += l
                            clipR += r
                        } else {
                            drumL += l
                            drumR += r
                        }
                        if (v.sendA > 0.01f) {
                            sendAL += l * v.sendA
                            sendAR += r * v.sendA
                        }
                        if (v.sendB > 0.01f) {
                            sendBL += l * v.sendB
                            sendBR += r * v.sendB
                        }
                        if (v.reverse) v.pos -= v.stepRate else v.pos += v.stepRate
                    }
                    i--
                }
                sidechainEnv = FastDsp.flushDenormal(sidechainEnv * scDecay)

                var dOutL: Float; var dOutR: Float
                if (drumsFxActive && includeDrums) {
                    drumsFx.processStereo(drumL, drumR, fxDrumsSlots, project.bpm, 0f)
                    dOutL = drumsFx.outL * smoothDGL
                    dOutR = drumsFx.outR * smoothDGR
                } else {
                    dOutL = drumL * smoothDGL
                    dOutR = drumR * smoothDGR
                }
                if (dFiltAlpha < 0.99f) {
                    dFiltLpL = FastDsp.flushDenormal(dFiltLpL + dFiltAlpha * (dOutL - dFiltLpL))
                    dFiltLpR = FastDsp.flushDenormal(dFiltLpR + dFiltAlpha * (dOutR - dFiltLpR))
                    dOutL = dFiltLpL; dOutR = dFiltLpR
                }
                if (dSendA > 0.005f) { sendAL += dOutL * dSendA; sendAR += dOutR * dSendA }
                if (dSendB > 0.005f) { sendBL += dOutL * dSendB; sendBR += dOutR * dSendB }

                val bMono = bassDsp.processSample()
                var bOutL: Float; var bOutR: Float
                if (bassFxActive && includeBass) {
                    bassFx.processStereo(bMono, bMono, fxBassSlots, project.bpm, sidechainEnv)
                    bOutL = bassFx.outL * smoothBGL
                    bOutR = bassFx.outR * smoothBGR
                } else {
                    bOutL = bMono * smoothBGL
                    bOutR = bMono * smoothBGR
                }
                if (bFiltAlpha < 0.99f) {
                    bFiltLpL = FastDsp.flushDenormal(bFiltLpL + bFiltAlpha * (bOutL - bFiltLpL))
                    bFiltLpR = FastDsp.flushDenormal(bFiltLpR + bFiltAlpha * (bOutR - bFiltLpR))
                    bOutL = bFiltLpL; bOutR = bFiltLpR
                }
                if (bSendA > 0.005f) { sendAL += bOutL * bSendA; sendAR += bOutR * bSendA }
                if (bSendB > 0.005f) { sendBL += bOutL * bSendB; sendBR += bOutR * bSendB }

                val sMono = synthDsp.processSample()
                var sOutL: Float; var sOutR: Float
                if (synthFxActive && includeSynth) {
                    synthFx.processStereo(sMono, sMono, fxSynthSlots, project.bpm, sidechainEnv)
                    sOutL = synthFx.outL * smoothSGL
                    sOutR = synthFx.outR * smoothSGR
                } else {
                    sOutL = sMono * smoothSGL
                    sOutR = sMono * smoothSGR
                }
                if (sFiltAlpha < 0.99f) {
                    sFiltLpL = FastDsp.flushDenormal(sFiltLpL + sFiltAlpha * (sOutL - sFiltLpL))
                    sFiltLpR = FastDsp.flushDenormal(sFiltLpR + sFiltAlpha * (sOutR - sFiltLpR))
                    sOutL = sFiltLpL; sOutR = sFiltLpR
                }
                if (sSendA > 0.005f) { sendAL += sOutL * sSendA; sendAR += sOutR * sSendA }
                if (sSendB > 0.005f) { sendBL += sOutL * sSendB; sendBR += sOutR * sSendB }
                if (mFxSend > 0.005f) {
                    val mS = mFxSend * 0.5f
                    sendAL += (dOutL + bOutL + sOutL + clipL) * mS
                    sendAR += (dOutR + bOutR + sOutR + clipR) * mS
                    sendBL += (dOutL + bOutL + sOutL + clipL) * mS
                    sendBR += (dOutR + bOutR + sOutR + clipR) * mS
                }

                // Aux A Delay
                var auxDL = 0f; var auxDR = 0f
                if (abs(sendAL) > 0.0005f || abs(sendAR) > 0.0005f) auxATailRemaining = delayFrames * 3
                if (auxATailRemaining > 0) {
                    var rIdx = delayWrite - delayFrames
                    if (rIdx < 0) rIdx += maxDelaySamples
                    auxDL = delayL[rIdx]; auxDR = delayR[rIdx]
                    delayL[delayWrite] = (sendAL + auxDR * 0.42f).coerceIn(-2f, 2f)
                    delayR[delayWrite] = (sendAR + auxDL * 0.42f).coerceIn(-2f, 2f)
                    delayWrite = if (delayWrite + 1 >= maxDelaySamples) 0 else delayWrite + 1
                    auxATailRemaining--
                }

                // Aux B Reverb
                var revL = 0f; var revR = 0f
                val revIn = (sendBL + sendBR) * 0.35f
                if (abs(revIn) > 0.0005f) auxBTailRemaining = (safeSr * 3) / 2
                if (auxBTailRemaining > 0) {
                    for (c in 0 until 4) {
                        val bL = combsL[c]; val iL = combIdxL[c]; val oL = bL[iL]
                        val stL = FastDsp.flushDenormal(oL * 0.72f + combStoreL[c] * 0.28f)
                        combStoreL[c] = stL
                        bL[iL] = FastDsp.flushDenormal((revIn + stL * 0.70f).coerceIn(-2f, 2f))
                        combIdxL[c] = if (iL + 1 >= bL.size) 0 else iL + 1
                        revL += oL

                        val bR = combsR[c]; val iR = combIdxR[c]; val oR = bR[iR]
                        val stR = FastDsp.flushDenormal(oR * 0.72f + combStoreR[c] * 0.28f)
                        combStoreR[c] = stR
                        bR[iR] = FastDsp.flushDenormal((revIn + stR * 0.70f).coerceIn(-2f, 2f))
                        combIdxR[c] = if (iR + 1 >= bR.size) 0 else iR + 1
                        revR += oR
                    }
                    auxBTailRemaining--
                }

                val includeAux = (stem == ArrangerExportStem.MASTER || stem == ArrangerExportStem.FX)
                var sumL = (dOutL + bOutL + sOutL + clipL) + (if (includeAux) auxDL * 0.36f + revL * 0.16f else 0f)
                var sumR = (dOutR + bOutR + sOutR + clipR) + (if (includeAux) auxDR * 0.36f + revR * 0.16f else 0f)

                if (mFiltAlpha < 0.99f) {
                    mFiltLpL = FastDsp.flushDenormal(mFiltLpL + mFiltAlpha * (sumL - mFiltLpL))
                    mFiltLpR = FastDsp.flushDenormal(mFiltLpR + mFiltAlpha * (sumR - mFiltLpR))
                    sumL = mFiltLpL; sumR = mFiltLpR
                }

                val preMasterL: Float; val preMasterR: Float
                if (stem == ArrangerExportStem.MASTER && masterFxActive) {
                    masterFx.processStereo(sumL, sumR, fxMasterSlots, project.bpm, 0f)
                    preMasterL = masterFx.outL * smoothMasterGain
                    preMasterR = masterFx.outR * smoothMasterGain
                } else {
                    preMasterL = sumL * smoothMasterGain
                    preMasterR = sumR * smoothMasterGain
                }

                val rawL = FastDsp.sanitize(preMasterL)
                val rawR = FastDsp.sanitize(preMasterR)
                val dcL = FastDsp.flushDenormal(rawL - dcPrevInL + dcCoeff * dcPrevOutL)
                dcPrevInL = rawL
                dcPrevOutL = if (dcL.isFinite()) dcL else 0f
                val dcR = FastDsp.flushDenormal(rawR - dcPrevInR + dcCoeff * dcPrevOutR)
                dcPrevInR = rawR
                dcPrevOutR = if (dcR.isFinite()) dcR else 0f

                val outL = FastDsp.softLimit(dcPrevOutL)
                val outR = FastDsp.softLimit(dcPrevOutR)
                val absMax = maxOf(abs(outL), abs(outR))
                if (absMax > peak) peak = absMax

                if (pcm16Out != null) {
                    pcm16Out.add((outL * 32767f).toInt().coerceIn(-32768, 32767).toShort())
                    pcm16Out.add((outR * 32767f).toInt().coerceIn(-32768, 32767).toShort())
                }
                if (output != null) {
                    if (bitDepth == WavBitDepth.PCM_16) {
                        byteBuf.putShort((outL * 32767f).toInt().coerceIn(-32768, 32767).toShort())
                        byteBuf.putShort((outR * 32767f).toInt().coerceIn(-32768, 32767).toShort())
                    } else {
                        byteBuf.putFloat(outL)
                        byteBuf.putFloat(outR)
                    }
                }
            }
            if (output != null) {
                output.write(byteBuf.array(), 0, byteBuf.position())
            }
            writtenFrames += framesThisChunk
            onProgress?.invoke((writtenFrames.toFloat() / totalFrames.toFloat()).coerceIn(0f, 1f))
        }
        output?.flush()
        return WavRenderResult(
            bytesWritten = 44L + dataSize,
            totalFrames = totalFrames,
            durationSec = totalFrames.toFloat() / safeSr.toFloat(),
            peakLevel = peak,
        )
    }

    private fun renderPatternScope(
        project: ProjectState,
        output: OutputStream?,
        pcm16Out: ShortArrayBuilder?,
        sampleRate: Int,
        bitDepth: WavBitDepth,
        stem: ArrangerExportStem,
        repeatCount: Int,
        customPadSamples: Array<FloatArray?>?,
        includeTail: Boolean,
        onProgress: ((Float) -> Unit)?,
    ): WavRenderResult {
        val sequence = buildPatternSequence(project, ExportScope.ACTIVE_PATTERN, repeatCount)
        val kitBuffers = DrumSynthesizer.synthesizeKit(project.kitType, sampleRate)
        val bassDsp = BassSynthDsp(sampleRate).apply { applyParams(project.bassParams) }
        val synthDsp = PolySynthDsp(sampleRate).apply {
            applyParams(project.synthParams)
            setBpm(project.bpm)
        }
        val drumsFx = BusFxChainProcessor(sampleRate)
        val bassFx = BusFxChainProcessor(sampleRate)
        val synthFx = BusFxChainProcessor(sampleRate)
        val masterFx = BusFxChainProcessor(sampleRate)

        val chDrums = project.mixerChannels.firstOrNull { it.bus == MixerBus.DRUMS }
        val chBass = project.mixerChannels.firstOrNull { it.bus == MixerBus.BASS }
        val chSynth = project.mixerChannels.firstOrNull { it.bus == MixerBus.SYNTH }
        val chMaster = project.mixerChannels.firstOrNull { it.bus == MixerBus.MASTER }

        val drumsGain = if (stem == ArrangerExportStem.MASTER || stem == ArrangerExportStem.DRUMS) {
            if (chDrums?.muted == true && stem == ArrangerExportStem.MASTER) 0f else (chDrums?.volume ?: 0.9f)
        } else 0f
        val bassGain = if (stem == ArrangerExportStem.MASTER || stem == ArrangerExportStem.BASS) {
            if (chBass?.muted == true && stem == ArrangerExportStem.MASTER) 0f else (chBass?.volume ?: 0.85f)
        } else 0f
        val synthGain = if (stem == ArrangerExportStem.MASTER || stem == ArrangerExportStem.SYNTH) {
            if (chSynth?.muted == true && stem == ArrangerExportStem.MASTER) 0f else (chSynth?.volume ?: 0.78f)
        } else 0f
        val masterGain = if (stem == ArrangerExportStem.MASTER) {
            if (chMaster?.muted == true) 0f else project.masterGain
        } else 0.95f

        val fxDrumsSlots = project.fxRack[MixerBus.DRUMS].orEmpty()
        val fxBassSlots = project.fxRack[MixerBus.BASS].orEmpty()
        val fxSynthSlots = project.fxRack[MixerBus.SYNTH].orEmpty()
        val fxMasterSlots = project.fxRack[MixerBus.MASTER].orEmpty()

        val tailFrames = if (includeTail) (sampleRate * 0.5).toLong() else 0L
        var seqFramesDouble = 0.0
        sequence.forEach { block ->
            val pat = block.pattern
            val spb = pat.timeSignature.stepsPerBeat.coerceAtLeast(1)
            val spStep = ArrangerClock.samplesPerStepDouble(sampleRate, project.bpm, spb)
            seqFramesDouble += pat.safeLength.toDouble() * spStep
        }
        val seqFrames = kotlin.math.round(seqFramesDouble).toLong()
        val totalFrames = (seqFrames + tailFrames).coerceAtLeast(1L)

        val bytesPerSample = bitDepth.bits / 8
        val dataSize = totalFrames * 2L * bytesPerSample
        if (output != null) {
            writeWavHeader(output, sampleRate, 2, bitDepth, dataSize)
        }
        pcm16Out?.ensureCapacity((totalFrames * 2L).coerceAtMost(Int.MAX_VALUE.toLong()).toInt())

        val activeVoices = ArrayList<OfflineVoice>(32)
        val chunkFrames = 1024
        val byteBuf = ByteBuffer.allocate(chunkFrames * 2 * bytesPerSample).order(ByteOrder.LITTLE_ENDIAN)

        var patIdx = 0
        var stepInPat = 0
        var globalStep = 0L
        var sampleInStep = 0.0
        var nextStepSample = 0.0
        var sidechainEnv = 0f
        var peak = 0f
        var writtenFrames = 0L
        val scDecay = kotlin.math.exp(-1.0 / (sampleRate * 0.14)).toFloat()
        var dcPrevInL = 0f; var dcPrevOutL = 0f
        var dcPrevInR = 0f; var dcPrevOutR = 0f

        while (writtenFrames < totalFrames) {
            byteBuf.clear()
            val framesThisChunk = minOf(chunkFrames.toLong(), totalFrames - writtenFrames).toInt()
            for (f in 0 until framesThisChunk) {
                val activeBlock = if (patIdx < sequence.size) sequence[patIdx] else null
                if (activeBlock != null) {
                    val pat = activeBlock.pattern
                    val spb = pat.timeSignature.stepsPerBeat.coerceAtLeast(1)
                    val spStep = ArrangerClock.samplesPerStepDouble(sampleRate, project.bpm, spb)
                    val swingRatio = (project.swingPercent - 50) / 100.0
                    val swingOffset = if (stepInPat % 2 == 1) spStep * swingRatio * 0.5 else 0.0
                    val nextStepBoundary = kotlin.math.round((globalStep + 1L).toDouble() * spStep).toLong()
                    val triggerFrame = kotlin.math.round(nextStepSample + swingOffset).toLong()
                        .coerceIn(0L, (nextStepBoundary - 1L).coerceAtLeast(0L))
                    val currentFrame = writtenFrames + f

                    if (currentFrame >= triggerFrame && sampleInStep == 0.0) {
                        if (!activeBlock.muteDrums && drumsGain > 0.001f) {
                            for (t in 0 until minOf(pat.tracks.size, kitBuffers.size)) {
                                val trk = pat.tracks[t]
                                val padStepIdx = stepInPat % trk.safeLength
                                val st = trk.stepAt(padStepIdx)
                                if (st.active) {
                                    val padCfg = project.pads.getOrNull(t)
                                    if (padCfg?.muted != true) {
                                        val buf = customPadSamples?.getOrNull(t)?.takeIf { it.size >= 2 } ?: kitBuffers[t]
                                        val vGain = st.velocity * (padCfg?.volume ?: 0.85f)
                                        val pan = (padCfg?.pan ?: 0f).coerceIn(-1f, 1f)
                                        val trimS = (padCfg?.trimStart ?: 0f).coerceIn(0f, 0.95f)
                                        val trimE = (padCfg?.trimEnd ?: 1f).coerceIn(trimS + 0.02f, 1f)
                                        val startP = (trimS * buf.size).toDouble().coerceIn(0.0, (buf.size - 2).toDouble().coerceAtLeast(0.0))
                                        val endP = (trimE * buf.size).toDouble().coerceIn(startP + 1.0, (buf.size - 1).toDouble().coerceAtLeast(0.0))
                                        val rev = padCfg?.reverse == true
                                        val rate = SequencerMath.pitchRatioFromCents((padCfg?.totalPitchCents ?: 0f) + st.pitchCents).toDouble()
                                        activeVoices.add(
                                            OfflineVoice(
                                                samples = buf,
                                                pos = if (rev) endP else startP,
                                                startPos = startP,
                                                endPos = endP,
                                                stepRate = rate,
                                                reverse = rev,
                                                gainL = vGain * FastDsp.panGainL(pan),
                                                gainR = vGain * FastDsp.panGainR(pan),
                                            ),
                                        )
                                        if (t == 0 || t == 16) sidechainEnv = 1f
                                        if (activeVoices.size > 48) activeVoices.removeAt(0)
                                    }
                                }
                            }
                        }
                        if (!activeBlock.muteBass && bassGain > 0.001f) {
                            val bStepIdx = stepInPat % project.bassPattern.safeLength
                            val bs = project.bassPattern.stepAt(bStepIdx)
                            if (bs.active) {
                                val gateS = (bs.gateSteps * spStep).toLong().coerceAtLeast(120L)
                                bassDsp.noteOn(bs.midiNote, bs.centsOffset, bs.velocity, bs.accent, bs.slide, gateS)
                            }
                        }
                        if (!activeBlock.muteSynth && synthGain > 0.001f) {
                            val yStepIdx = stepInPat % project.synthPattern.safeLength
                            val ys = project.synthPattern.stepAt(yStepIdx)
                            if (ys.active) {
                                val gateS = (ys.gateSteps * spStep).toLong().coerceAtLeast(120L)
                                val sp = project.synthParams
                                if (ys.isChord) {
                                    MusicTheory.buildChord(sp.rootNote, sp.scale, 3, ys.chordDegree, false)
                                        .forEach { (midi, cents) ->
                                            synthDsp.noteOn(midi, cents, ys.velocity * 0.72f, gateS)
                                        }
                                } else {
                                    val (midi, cents) = MusicTheory.scaleDegreeToMidiCents(sp.rootNote, sp.scale, 4, ys.chordDegree)
                                    synthDsp.noteOn(midi, cents, ys.velocity, gateS)
                                }
                            }
                        }
                        sampleInStep = 1.0
                    }

                    val nextFrameTarget = kotlin.math.round((globalStep + 1L).toDouble() * spStep).toLong()
                    if (currentFrame + 1L >= nextFrameTarget) {
                        sampleInStep = 0.0
                        globalStep++
                        nextStepSample = globalStep.toDouble() * spStep
                        stepInPat++
                        if (stepInPat >= pat.safeLength) {
                            stepInPat = 0
                            patIdx++
                        }
                    }
                }

                var dL = 0f; var dR = 0f
                var i = activeVoices.size - 1
                while (i >= 0) {
                    val v = activeVoices[i]
                    val done = if (v.reverse) v.pos <= v.startPos else v.pos >= v.endPos
                    if (done || v.samples.isEmpty()) {
                        activeVoices.removeAt(i)
                    } else {
                        val idx0 = v.pos.toInt().coerceIn(0, v.samples.size - 1)
                        val idx1 = if (v.reverse) (idx0 - 1).coerceAtLeast(0) else (idx0 + 1).coerceAtMost(v.samples.size - 1)
                        val frac = abs(v.pos - idx0).toFloat()
                        val interp = v.samples[idx0] + (v.samples[idx1] - v.samples[idx0]) * frac
                        dL += interp * v.gainL
                        dR += interp * v.gainR
                        if (v.reverse) v.pos -= v.stepRate else v.pos += v.stepRate
                    }
                    i--
                }
                sidechainEnv *= scDecay

                val bSample = bassDsp.processSample()
                val sSample = synthDsp.processSample()

                drumsFx.processStereo(dL * drumsGain, dR * drumsGain, fxDrumsSlots, project.bpm, 0f)
                bassFx.processStereo(bSample * bassGain, bSample * bassGain, fxBassSlots, project.bpm, sidechainEnv)
                synthFx.processStereo(sSample * synthGain, sSample * synthGain, fxSynthSlots, project.bpm, sidechainEnv)

                var sumL = (drumsFx.outL + bassFx.outL + synthFx.outL) * 0.76f
                var sumR = (drumsFx.outR + bassFx.outR + synthFx.outR) * 0.76f

                if (stem == ArrangerExportStem.MASTER) {
                    masterFx.processStereo(sumL, sumR, fxMasterSlots, project.bpm, 0f)
                    sumL = masterFx.outL * masterGain
                    sumR = masterFx.outR * masterGain
                }

                val rawL = if (sumL.isFinite()) sumL else 0f
                val rawR = if (sumR.isFinite()) sumR else 0f
                val dcL = rawL - dcPrevInL + 0.995f * dcPrevOutL
                dcPrevInL = rawL
                dcPrevOutL = if (dcL.isFinite()) dcL else 0f
                val dcR = rawR - dcPrevInR + 0.995f * dcPrevOutR
                dcPrevInR = rawR
                dcPrevOutR = if (dcR.isFinite()) dcR else 0f

                val outL = FastDsp.softLimit(dcPrevOutL)
                val outR = FastDsp.softLimit(dcPrevOutR)
                val absMax = maxOf(abs(outL), abs(outR))
                if (absMax > peak) peak = absMax

                if (pcm16Out != null) {
                    pcm16Out.add((outL * 32767f).toInt().coerceIn(-32768, 32767).toShort())
                    pcm16Out.add((outR * 32767f).toInt().coerceIn(-32768, 32767).toShort())
                }
                if (output != null) {
                    if (bitDepth == WavBitDepth.PCM_16) {
                        byteBuf.putShort((outL * 32767f).toInt().coerceIn(-32768, 32767).toShort())
                        byteBuf.putShort((outR * 32767f).toInt().coerceIn(-32768, 32767).toShort())
                    } else {
                        byteBuf.putFloat(outL)
                        byteBuf.putFloat(outR)
                    }
                }
            }
            if (output != null) {
                output.write(byteBuf.array(), 0, byteBuf.position())
            }
            writtenFrames += framesThisChunk
            onProgress?.invoke((writtenFrames.toFloat() / totalFrames.toFloat()).coerceIn(0f, 1f))
        }
        output?.flush()
        return WavRenderResult(
            bytesWritten = 44L + dataSize,
            totalFrames = totalFrames,
            durationSec = totalFrames.toFloat() / sampleRate.toFloat(),
            peakLevel = peak,
        )
    }

    private data class RenderedSectionBlock(
        val pattern: PatternData,
        val muteDrums: Boolean = false,
        val muteBass: Boolean = false,
        val muteSynth: Boolean = false,
    )

    private fun buildPatternSequence(
        project: ProjectState,
        scope: ExportScope,
        repeatCount: Int,
    ): List<RenderedSectionBlock> {
        if (scope == ExportScope.FULL_SONG && project.songChain.isNotEmpty()) {
            val out = mutableListOf<RenderedSectionBlock>()
            project.songChain.sortedBy { it.orderIndex }.forEach { entry ->
                val pat = project.patterns.firstOrNull { it.id == entry.patternId } ?: return@forEach
                repeat(entry.repeats.coerceIn(1, 8)) {
                    out.add(
                        RenderedSectionBlock(
                            pattern = pat,
                            muteDrums = entry.muteDrums,
                            muteBass = entry.muteBass,
                            muteSynth = entry.muteSynth,
                        ),
                    )
                }
            }
            if (out.isNotEmpty()) return out
        }
        val active = project.activePattern ?: project.patterns.firstOrNull() ?: return emptyList()
        return List(repeatCount) { RenderedSectionBlock(pattern = active) }
    }

    private fun writeWavHeader(
        out: OutputStream,
        sampleRate: Int,
        channels: Int,
        bitDepth: WavBitDepth,
        dataSize: Long,
    ) {
        val audioFormat: Short = if (bitDepth == WavBitDepth.FLOAT_32) 3 else 1
        val byteRate = sampleRate * channels * (bitDepth.bits / 8)
        val blockAlign = (channels * (bitDepth.bits / 8)).toShort()
        val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
        header.put("RIFF".toByteArray(Charsets.US_ASCII))
        header.putInt((36L + dataSize).coerceAtMost(0xFFFFFFFFL).toInt())
        header.put("WAVE".toByteArray(Charsets.US_ASCII))
        header.put("fmt ".toByteArray(Charsets.US_ASCII))
        header.putInt(16)
        header.putShort(audioFormat)
        header.putShort(channels.toShort())
        header.putInt(sampleRate)
        header.putInt(byteRate)
        header.putShort(blockAlign)
        header.putShort(bitDepth.bits.toShort())
        header.put("data".toByteArray(Charsets.US_ASCII))
        header.putInt(dataSize.coerceAtMost(0xFFFFFFFFL).toInt())
        out.write(header.array())
    }

    private fun sanitizeFileBase(baseName: String): String =
        baseName.lowercase()
            .replace(Regex("[^a-z0-9]+"), "_")
            .trim('_')
            .ifBlank { "pulseforge" }

    private class ShortArrayBuilder(initialCap: Int = 65536) {
        private var data = ShortArray(initialCap.coerceAtLeast(1024))
        private var size = 0

        fun ensureCapacity(cap: Int) {
            if (cap > data.size) {
                data = data.copyOf(maxOf(cap, data.size * 2))
            }
        }

        fun add(v: Short) {
            if (size >= data.size) {
                data = data.copyOf(data.size * 2)
            }
            data[size++] = v
        }

        fun toShortArray(): ShortArray = data.copyOf(size)
    }
}
