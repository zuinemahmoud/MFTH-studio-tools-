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
            val maxMonoSamples = targetSampleRate * AudioSampleProcessor.MAX_SAMPLE_SECONDS * 2
            val outChunks = ArrayList<FloatArray>(64)
            var totalMono = 0

            val bufferInfo = MediaCodec.BufferInfo()
            var inputEos = false
            var outputEos = false
            val timeoutUs = 10_000L

            while (!outputEos && totalMono < maxMonoSamples) {
                if (!inputEos) {
                    val inIdx = codec.dequeueInputBuffer(timeoutUs)
                    if (inIdx >= 0) {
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
                        val of = codec.outputFormat
                        if (of.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                            outSampleRate = of.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                        }
                        if (of.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                            outChannels = of.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceAtLeast(1)
                        }
                    }
                    outIdx >= 0 -> {
                        val outBuf = codec.getOutputBuffer(outIdx)
                        if (outBuf != null && bufferInfo.size > 0) {
                            outBuf.position(bufferInfo.offset)
                            outBuf.limit(bufferInfo.offset + bufferInfo.size)
                            outBuf.order(ByteOrder.LITTLE_ENDIAN)
                            val shortCount = bufferInfo.size / 2
                            val frames = shortCount / outChannels
                            if (frames > 0) {
                                val monoChunk = FloatArray(frames)
                                val invCh = 1f / outChannels
                                for (f in 0 until frames) {
                                    var sum = 0f
                                    for (c in 0 until outChannels) {
                                        sum += outBuf.short / 32768f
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
                }
            }

            if (totalMono == 0) error("Le fichier audio ne contient aucun échantillon exploitable.")
            val merged = FloatArray(totalMono)
            var offset = 0
            for (chunk in outChunks) {
                chunk.copyInto(merged, offset)
                offset += chunk.size
            }
            val resampled = AudioSampleProcessor.linearResample(merged, outSampleRate, targetSampleRate)
            return AudioSampleProcessor.DecodedAudio(
                AudioSampleProcessor.clampDuration(resampled, targetSampleRate),
                targetSampleRate,
            )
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
