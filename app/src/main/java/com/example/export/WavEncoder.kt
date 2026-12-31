package com.example.export

import com.example.audio.DrumSynthesizer
import com.example.fx.BusFxChainProcessor
import com.example.fx.MixerBus
import com.example.instruments.BassSynthDsp
import com.example.instruments.PolySynthDsp
import com.example.music.MusicTheory
import com.example.sequencer.PatternData
import com.example.sequencer.ProjectState
import com.example.sequencer.SequencerMath
import java.io.ByteArrayOutputStream
import java.io.OutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.math.tanh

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
 * Moteur de rendu hors-ligne (bounce) réutilisant les vrais DSP PulseForge
 * (DrumSynthesizer, BassSynthDsp, PolySynthDsp, BusFxChainProcessor) pour exporter
 * en WAV stéréo 16-bit PCM ou 32-bit float IEEE.
 */
object WavEncoder {

    private class ActivePadVoice(
        val samples: FloatArray,
        var pos: Double = 0.0,
        val startPos: Double = 0.0,
        val endPos: Double = (samples.size - 1).toDouble().coerceAtLeast(0.0),
        val stepRate: Double = 1.0,
        val reverse: Boolean = false,
        val gain: Float = 1f,
        val panL: Float = 0.707f,
        val panR: Float = 0.707f,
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
        onProgress: ((Float) -> Unit)? = null,
    ): WavRenderResult {
        val sequence = buildPatternSequence(project, scope, repeatCount.coerceIn(1, 8))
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

        val drumsGain = if (stem == ExportStem.MASTER || stem == ExportStem.DRUMS) {
            if (chDrums?.muted == true && stem == ExportStem.MASTER) 0f else (chDrums?.volume ?: 0.9f)
        } else 0f
        val bassGain = if (stem == ExportStem.MASTER || stem == ExportStem.BASS) {
            if (chBass?.muted == true && stem == ExportStem.MASTER) 0f else (chBass?.volume ?: 0.85f)
        } else 0f
        val synthGain = if (stem == ExportStem.MASTER || stem == ExportStem.SYNTH) {
            if (chSynth?.muted == true && stem == ExportStem.MASTER) 0f else (chSynth?.volume ?: 0.78f)
        } else 0f
        val masterGain = if (stem == ExportStem.MASTER) {
            if (chMaster?.muted == true) 0f else project.masterGain
        } else 0.95f

        val fxDrumsSlots = project.fxRack[MixerBus.DRUMS].orEmpty()
        val fxBassSlots = project.fxRack[MixerBus.BASS].orEmpty()
        val fxSynthSlots = project.fxRack[MixerBus.SYNTH].orEmpty()
        val fxMasterSlots = project.fxRack[MixerBus.MASTER].orEmpty()

        // Pré-calcule la durée totale (avec 0.5 s de queue de réverb/release)
        val tailFrames = (sampleRate * 0.5).toLong()
        var seqFrames = 0L
        sequence.forEach { block ->
            val pat = block.pattern
            val spb = pat.timeSignature.stepsPerBeat.coerceAtLeast(1)
            val spStep = SequencerMath.samplesPerStepDouble(sampleRate, project.bpm, spb)
            seqFrames += (pat.safeLength * spStep).toLong()
        }
        val totalFrames = (seqFrames + tailFrames).coerceAtLeast(1L)

        val bytesPerSample = bitDepth.bits / 8
        val dataSize = totalFrames * 2L * bytesPerSample
        writeWavHeader(output, sampleRate, 2, bitDepth, dataSize)

        val activeVoices = ArrayList<ActivePadVoice>(32)
        val chunkFrames = 1024
        val byteBuf = ByteBuffer.allocate(chunkFrames * 2 * bytesPerSample).order(ByteOrder.LITTLE_ENDIAN)

        var patIdx = 0
        var stepInPat = 0
        var sampleInStep = 0.0
        var sidechainEnv = 0f
        var peak = 0f
        var writtenFrames = 0L
        val scDecay = kotlin.math.exp(-1.0 / (sampleRate * 0.14)).toFloat()
        var dcPrevInL = 0f
        var dcPrevOutL = 0f
        var dcPrevInR = 0f
        var dcPrevOutR = 0f

        while (writtenFrames < totalFrames) {
            byteBuf.clear()
            val framesThisChunk = minOf(chunkFrames.toLong(), totalFrames - writtenFrames).toInt()
            for (f in 0 until framesThisChunk) {
                val activeBlock = if (patIdx < sequence.size) sequence[patIdx] else null
                if (activeBlock != null) {
                    val pat = activeBlock.pattern
                    val spb = pat.timeSignature.stepsPerBeat.coerceAtLeast(1)
                    val spStep = SequencerMath.samplesPerStepDouble(sampleRate, project.bpm, spb)
                    val swingRatio = (project.swingPercent - 50) / 100.0
                    val effectiveStepLen = if (stepInPat % 2 == 1) {
                        spStep * (1.0 - swingRatio * 0.5)
                    } else {
                        spStep * (1.0 + swingRatio * 0.5)
                    }.coerceAtLeast(64.0)

                    if (sampleInStep == 0.0) {
                        // Déclenche les pads actifs (sauf si piste batterie coupée dans cette section)
                        if (!activeBlock.muteDrums) {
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
                                    val panL = kotlin.math.cos((pan + 1f) * 0.25 * Math.PI).toFloat()
                                    val panR = kotlin.math.sin((pan + 1f) * 0.25 * Math.PI).toFloat()
                                    val trimS = (padCfg?.trimStart ?: 0f).coerceIn(0f, 0.95f)
                                    val trimE = (padCfg?.trimEnd ?: 1f).coerceIn(trimS + 0.02f, 1f)
                                    val startP = (trimS * buf.size).toDouble().coerceIn(0.0, (buf.size - 2).toDouble().coerceAtLeast(0.0))
                                    val endP = (trimE * buf.size).toDouble().coerceIn(startP + 1.0, (buf.size - 1).toDouble().coerceAtLeast(0.0))
                                    val rev = padCfg?.reverse == true
                                    val rate = SequencerMath.pitchRatioFromCents((padCfg?.totalPitchCents ?: 0f) + st.pitchCents).toDouble()
                                    activeVoices.add(
                                        ActivePadVoice(
                                            samples = buf,
                                            pos = if (rev) endP else startP,
                                            startPos = startP,
                                            endPos = endP,
                                            stepRate = rate,
                                            reverse = rev,
                                            gain = vGain,
                                            panL = panL,
                                            panR = panR,
                                        ),
                                    )
                                    if (t == 0 || t == 16) sidechainEnv = 1f
                                    if (activeVoices.size > 48) activeVoices.removeAt(0)
                                }
                            }
                            }
                        }
                        // Basse
                        if (!activeBlock.muteBass) {
                            val bStepIdx = stepInPat % project.bassPattern.safeLength
                            val bs = project.bassPattern.stepAt(bStepIdx)
                            if (bs.active) {
                                val gateS = (bs.gateSteps * spStep).toLong().coerceAtLeast(120L)
                                bassDsp.noteOn(bs.midiNote, bs.centsOffset, bs.velocity, bs.accent, bs.slide, gateS)
                            }
                        }
                        // Synthé
                        if (!activeBlock.muteSynth) {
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
                    }

                    sampleInStep += 1.0
                    if (sampleInStep >= effectiveStepLen) {
                        sampleInStep = 0.0
                        stepInPat++
                        if (stepInPat >= pat.safeLength) {
                            stepInPat = 0
                            patIdx++
                        }
                    }
                }

                // Mix batterie avec interpolation linéaire
                var dL = 0f
                var dR = 0f
                var i = activeVoices.size - 1
                while (i >= 0) {
                    val v = activeVoices[i]
                    val done = if (v.reverse) v.pos <= v.startPos else v.pos >= v.endPos
                    if (done || v.samples.isEmpty()) {
                        activeVoices.removeAt(i)
                    } else {
                        val idx0 = v.pos.toInt().coerceIn(0, v.samples.size - 1)
                        val idx1 = if (v.reverse) (idx0 - 1).coerceAtLeast(0) else (idx0 + 1).coerceAtMost(v.samples.size - 1)
                        val frac = kotlin.math.abs(v.pos - idx0).toFloat()
                        val interp = v.samples[idx0] + (v.samples[idx1] - v.samples[idx0]) * frac
                        val s = interp * v.gain
                        dL += s * v.panL
                        dR += s * v.panR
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

                if (stem == ExportStem.MASTER) {
                    masterFx.processStereo(sumL, sumR, fxMasterSlots, project.bpm, 0f)
                    sumL = masterFx.outL * masterGain
                    sumR = masterFx.outR * masterGain
                }

                // Filtre DC 1-pôle avant soft limiter
                val rawL = if (sumL.isFinite()) sumL else 0f
                val rawR = if (sumR.isFinite()) sumR else 0f
                val dcL = rawL - dcPrevInL + 0.995f * dcPrevOutL
                dcPrevInL = rawL
                dcPrevOutL = if (dcL.isFinite()) dcL else 0f
                val dcR = rawR - dcPrevInR + 0.995f * dcPrevOutR
                dcPrevInR = rawR
                dcPrevOutR = if (dcR.isFinite()) dcR else 0f

                // Soft limiter de sécurité anti-saturation
                val outL = tanh(dcPrevOutL.toDouble()).toFloat().coerceIn(-0.995f, 0.995f)
                val outR = tanh(dcPrevOutR.toDouble()).toFloat().coerceIn(-0.995f, 0.995f)
                val absMax = maxOf(kotlin.math.abs(outL), kotlin.math.abs(outR))
                if (absMax > peak) peak = absMax

                if (bitDepth == WavBitDepth.PCM_16) {
                    byteBuf.putShort((outL * 32767f).toInt().coerceIn(-32768, 32767).toShort())
                    byteBuf.putShort((outR * 32767f).toInt().coerceIn(-32768, 32767).toShort())
                } else {
                    byteBuf.putFloat(outL)
                    byteBuf.putFloat(outR)
                }
            }
            output.write(byteBuf.array(), 0, byteBuf.position())
            writtenFrames += framesThisChunk
            onProgress?.invoke((writtenFrames.toFloat() / totalFrames.toFloat()).coerceIn(0f, 1f))
        }
        output.flush()
        return WavRenderResult(
            bytesWritten = 44L + dataSize,
            totalFrames = totalFrames,
            durationSec = totalFrames.toFloat() / sampleRate.toFloat(),
            peakLevel = peak,
        )
    }

    fun renderToByteArray(
        project: ProjectState,
        sampleRate: Int = 22050,
        bitDepth: WavBitDepth = WavBitDepth.PCM_16,
        stem: ExportStem = ExportStem.MASTER,
        scope: ExportScope = ExportScope.ACTIVE_PATTERN,
        customPadSamples: Array<FloatArray?>? = null,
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
        )
        return baos.toByteArray() to res
    }

    /**
     * Exporte en lot les 4 stems WAV (Master, Batterie, Basse, Synthé) dans une archive ZIP.
     * Retourne `(octetsNonCompressés, duréeSecondes)` sans nécessiter aucune permission supplémentaire.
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
        onProgress: ((Float) -> Unit)? = null,
    ): Pair<Long, Float> {
        val safeBase = baseName.lowercase()
            .replace(Regex("[^a-z0-9]+"), "_")
            .trim('_')
            .ifBlank { "pulseforge" }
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
}
