package com.example.export

import android.content.Context
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import java.io.File
import java.io.OutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Encodeur AAC-LC réel en conteneur MP4 (.m4a) via les API natives Android
 * [MediaCodec] + [MediaMuxer], sans aucune dépendance externe.
 */
object AndroidAacEncoder {

    private const val TIMEOUT_US = 10_000L

    fun encodePcm16StereoToM4a(
        context: Context,
        interleavedPcm: ShortArray,
        sampleRate: Int,
        bitRateBps: Int = 256_000,
        output: OutputStream,
        onProgress: ((Float) -> Unit)? = null,
    ): Long {
        val safeSr = sampleRate.coerceIn(8000, 48000)
        val tempFile = File.createTempFile("pf_aac_", ".m4a", context.cacheDir)
        var codec: MediaCodec? = null
        var muxer: MediaMuxer? = null
        var muxerStarted = false

        try {
            val format = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, safeSr, 2).apply {
                setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
                setInteger(MediaFormat.KEY_BIT_RATE, bitRateBps.coerceIn(96_000, 320_000))
                setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 16384)
            }
            codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
            codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            codec.start()

            muxer = MediaMuxer(tempFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            var trackIndex = -1
            val bufferInfo = MediaCodec.BufferInfo()

            val totalSamples = interleavedPcm.size
            var sampleCursor = 0
            var inputDone = false
            var outputDone = false
            var totalFramesSent = 0L

            while (!outputDone) {
                if (!inputDone) {
                    val inIdx = codec.dequeueInputBuffer(TIMEOUT_US)
                    if (inIdx >= 0) {
                        val inBuf: ByteBuffer? = codec.getInputBuffer(inIdx)
                        if (inBuf != null) {
                            inBuf.clear()
                            inBuf.order(ByteOrder.LITTLE_ENDIAN)
                            val maxShorts = (inBuf.remaining() / 2).and(0x7FFFFFFE.inv().inv()).let {
                                val raw = inBuf.remaining() / 2
                                if (raw % 2 == 0) raw else raw - 1
                            }
                            if (sampleCursor >= totalSamples) {
                                val ptsUs = (totalFramesSent * 1_000_000L) / safeSr.toLong()
                                codec.queueInputBuffer(inIdx, 0, 0, ptsUs, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                                inputDone = true
                            } else {
                                val toWrite = minOf(maxShorts, totalSamples - sampleCursor)
                                for (i in 0 until toWrite) {
                                    inBuf.putShort(interleavedPcm[sampleCursor + i])
                                }
                                val ptsUs = (totalFramesSent * 1_000_000L) / safeSr.toLong()
                                totalFramesSent += (toWrite / 2).toLong()
                                sampleCursor += toWrite
                                codec.queueInputBuffer(inIdx, 0, toWrite * 2, ptsUs, 0)
                                onProgress?.invoke((sampleCursor.toFloat() / totalSamples.coerceAtLeast(1).toFloat()) * 0.9f)
                            }
                        }
                    }
                }

                val outIdx = codec.dequeueOutputBuffer(bufferInfo, TIMEOUT_US)
                when {
                    outIdx == MediaCodec.INFO_TRY_AGAIN_LATER -> Unit
                    outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        if (!muxerStarted) {
                            trackIndex = muxer.addTrack(codec.outputFormat)
                            muxer.start()
                            muxerStarted = true
                        }
                    }
                    outIdx >= 0 -> {
                        val encodedBuf = codec.getOutputBuffer(outIdx)
                        if (encodedBuf != null && bufferInfo.size > 0 && (bufferInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0) {
                            if (muxerStarted && trackIndex >= 0) {
                                encodedBuf.position(bufferInfo.offset)
                                encodedBuf.limit(bufferInfo.offset + bufferInfo.size)
                                muxer.writeSampleData(trackIndex, encodedBuf, bufferInfo)
                            }
                        }
                        codec.releaseOutputBuffer(outIdx, false)
                        if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                            outputDone = true
                        }
                    }
                }
            }

            codec.stop()
            codec.release()
            codec = null
            if (muxerStarted) muxer.stop()
            muxer.release()
            muxer = null

            val fileSize = tempFile.length()
            tempFile.inputStream().use { input ->
                input.copyTo(output)
            }
            output.flush()
            onProgress?.invoke(1f)
            return fileSize
        } finally {
            runCatching { codec?.stop() }
            runCatching { codec?.release() }
            runCatching { if (muxerStarted) muxer?.stop() }
            runCatching { muxer?.release() }
            runCatching { tempFile.delete() }
        }
    }
}
