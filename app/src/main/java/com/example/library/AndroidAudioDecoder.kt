package com.example.library

import android.content.Context
import android.media.MediaCodec
import android.media.MediaDataSource
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import android.provider.OpenableColumns
import java.io.ByteArrayOutputStream
import java.nio.ByteOrder

/**
 * Décodeur audio Android universel (WAV natif 8/16/24/32-bit/float + MediaCodec pour FLAC/OGG/MP3/M4A).
 * Retourne un signal mono float32 rééchantillonné vers [targetSampleRate] et borné à 30 secondes.
 */
object AndroidAudioDecoder {
    private const val MAX_IMPORT_BYTES = 25 * 1024 * 1024 // 25 Mo max

    data class ImportResult(val name: String, val pcmMono: FloatArray, val sampleRate: Int)

    fun queryDisplayName(context: Context, uri: Uri): String {
        return try {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0) else null
            } ?: uri.lastPathSegment?.substringAfterLast('/') ?: "sample"
        } catch (_: Throwable) {
            "sample"
        }
    }

    fun decodeFromUri(context: Context, uri: Uri, targetSampleRate: Int): ImportResult {
        val rawName = queryDisplayName(context, uri)
        val cleanName = rawName.substringBeforeLast('.').trim().ifBlank { "sample" }
        val bytes = context.contentResolver.openInputStream(uri)?.use { input ->
            readBounded(input, MAX_IMPORT_BYTES)
        } ?: error("Impossible d'ouvrir le fichier audio sélectionné.")
        val decoded = decodeBytes(bytes, targetSampleRate)
        return ImportResult(cleanName, decoded.pcmMono, targetSampleRate)
    }

    fun decodeBytes(bytes: ByteArray, targetSampleRate: Int): AudioSampleProcessor.DecodedAudio {
        // 1. Fast-path WAV RIFF exact (PCM 8/16/24/32 ou IEEE float32)
        AudioSampleProcessor.decodeWav(bytes)?.let { wav ->
            val resampled = AudioSampleProcessor.linearResample(wav.pcmMono, wav.sampleRate, targetSampleRate)
            return AudioSampleProcessor.DecodedAudio(
                AudioSampleProcessor.clampDuration(resampled, targetSampleRate),
                targetSampleRate,
            )
        }
        // 2. Fallback MediaExtractor + MediaCodec (FLAC, OGG, MP3, M4A, AAC)
        return decodeWithMediaCodec(bytes, targetSampleRate)
    }

    private fun decodeWithMediaCodec(bytes: ByteArray, targetSampleRate: Int): AudioSampleProcessor.DecodedAudio {
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        try {
            extractor.setDataSource(ByteArrayMediaDataSource(bytes))
            var audioTrackIndex = -1
            var inputFormat: MediaFormat? = null
            for (i in 0 until extractor.trackCount) {
                val fmt = extractor.getTrackFormat(i)
                val mime = fmt.getString(MediaFormat.KEY_MIME) ?: continue
                if (mime.startsWith("audio/")) {
                    audioTrackIndex = i
                    inputFormat = fmt
                    break
                }
            }
            if (audioTrackIndex < 0 || inputFormat == null) {
                error("Aucune piste audio trouvée dans ce fichier.")
            }
            val mime = inputFormat.getString(MediaFormat.KEY_MIME) ?: error("Format audio inconnu.")
            extractor.selectTrack(audioTrackIndex)
            codec = MediaCodec.createDecoderByType(mime)
            codec.configure(inputFormat, null, null, 0)
            codec.start()

            val srcRateInit = if (inputFormat.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                inputFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            } else targetSampleRate
            val srcChannelsInit = if (inputFormat.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                inputFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceAtLeast(1)
            } else 1

            var outSampleRate = srcRateInit
            var outChannels = srcChannelsInit
            var pcmEncoding = if (inputFormat.containsKey(MediaFormat.KEY_PCM_ENCODING)) {
                inputFormat.getInteger(MediaFormat.KEY_PCM_ENCODING)
            } else android.media.AudioFormat.ENCODING_PCM_16BIT

            val maxMonoSamples = targetSampleRate * AudioSampleProcessor.MAX_SAMPLE_SECONDS * 2
            val outChunks = ArrayList<FloatArray>(64)
            var totalMono = 0

            val bufferInfo = MediaCodec.BufferInfo()
            var inputEos = false
            var outputEos = false
            val timeoutUs = 10_000L
            var idleCount = 0

            while (!outputEos && totalMono < maxMonoSamples) {
                var hadActivity = false
                if (!inputEos) {
                    val inIdx = codec.dequeueInputBuffer(timeoutUs)
                    if (inIdx >= 0) {
                        hadActivity = true
                        val inBuf = codec.getInputBuffer(inIdx)
                        if (inBuf != null) {
                            val size = extractor.readSampleData(inBuf, 0)
                            if (size < 0) {
                                codec.queueInputBuffer(inIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                                inputEos = true
                            } else {
                                codec.queueInputBuffer(inIdx, 0, size, extractor.sampleTime, 0)
                                extractor.advance()
                            }
                        }
                    }
                }
                val outIdx = codec.dequeueOutputBuffer(bufferInfo, timeoutUs)
                when {
                    outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        hadActivity = true
                        val of = codec.outputFormat
                        if (of.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                            outSampleRate = of.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                        }
                        if (of.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                            outChannels = of.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceAtLeast(1)
                        }
                        if (of.containsKey(MediaFormat.KEY_PCM_ENCODING)) {
                            pcmEncoding = of.getInteger(MediaFormat.KEY_PCM_ENCODING)
                        }
                    }
                    outIdx >= 0 -> {
                        hadActivity = true
                        val outBuf = codec.getOutputBuffer(outIdx)
                        if (outBuf != null && bufferInfo.size > 0) {
                            outBuf.position(bufferInfo.offset)
                            outBuf.limit(bufferInfo.offset + bufferInfo.size)
                            outBuf.order(ByteOrder.LITTLE_ENDIAN)

                            val bytesPerSample = when (pcmEncoding) {
                                android.media.AudioFormat.ENCODING_PCM_FLOAT -> 4
                                android.media.AudioFormat.ENCODING_PCM_32BIT -> 4
                                android.media.AudioFormat.ENCODING_PCM_24BIT_PACKED -> 3
                                else -> 2 // ENCODING_PCM_16BIT
                            }
                            val sampleCount = bufferInfo.size / bytesPerSample
                            val frames = sampleCount / outChannels
                            if (frames > 0) {
                                val monoChunk = FloatArray(frames)
                                val invCh = 1f / outChannels
                                for (f in 0 until frames) {
                                    var sum = 0f
                                    for (c in 0 until outChannels) {
                                        val sampleVal: Float = when (pcmEncoding) {
                                            android.media.AudioFormat.ENCODING_PCM_FLOAT -> outBuf.float
                                            android.media.AudioFormat.ENCODING_PCM_32BIT -> outBuf.int / 2147483648f
                                            android.media.AudioFormat.ENCODING_PCM_24BIT_PACKED -> {
                                                val b0 = outBuf.get().toInt() and 0xFF
                                                val b1 = outBuf.get().toInt() and 0xFF
                                                val b2 = outBuf.get().toInt() // signed byte
                                                val s24 = (b2 shl 16) or (b1 shl 8) or b0
                                                s24 / 8388608f
                                            }
                                            else -> outBuf.short / 32768f
                                        }
                                        sum += sampleVal
                                    }
                                    monoChunk[f] = (sum * invCh).coerceIn(-1f, 1f)
                                }
                                outChunks.add(monoChunk)
                                totalMono += frames
                            }
                        }
                        codec.releaseOutputBuffer(outIdx, false)
                        if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                            outputEos = true
                        }
                    }
                    else -> {
                        if (!hadActivity) {
                            idleCount++
                            if (idleCount > 250) break
                        } else {
                            idleCount = 0
                        }
                    }
                }
            }

            if (totalMono == 0) error("Le fichier audio ne contient aucun échantillon exploitable.")
            val merged = FloatArray(totalMono)
            var offset = 0
            for (chunk in outChunks) {
                chunk.copyInto(merged, offset)
                offset += chunk.size
            }
            val dcCleaned = AudioSampleProcessor.removeDcOffset(merged)
            val resampled = AudioSampleProcessor.linearResample(dcCleaned, outSampleRate, targetSampleRate)
            val clamped = AudioSampleProcessor.clampDuration(resampled, targetSampleRate)
            AudioSampleProcessor.applyFadeEdges(clamped, 32)
            return AudioSampleProcessor.DecodedAudio(clamped, targetSampleRate)
        } finally {
            try {
                codec?.stop()
                codec?.release()
            } catch (_: Throwable) {
            }
            try {
                extractor.release()
            } catch (_: Throwable) {
            }
        }
    }

    private fun readBounded(input: java.io.InputStream, maxBytes: Int): ByteArray {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(16 * 1024)
        var total = 0
        while (true) {
            val n = input.read(buf)
            if (n < 0) break
            total += n
            if (total > maxBytes) error("Fichier trop volumineux (max 25 Mo).")
            out.write(buf, 0, n)
        }
        return out.toByteArray()
    }

    private class ByteArrayMediaDataSource(private val data: ByteArray) : MediaDataSource() {
        override fun readAt(position: Long, buffer: ByteArray, offset: Int, size: Int): Int {
            if (position >= data.size) return -1
            val pos = position.toInt()
            val len = minOf(size, data.size - pos)
            System.arraycopy(data, pos, buffer, offset, len)
            return len
        }

        override fun getSize(): Long = data.size.toLong()
        override fun close() = Unit
    }
}
