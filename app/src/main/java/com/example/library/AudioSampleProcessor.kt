package com.example.library

import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Traitements DSP purs (testables en JVM) pour la bibliothèque de samples :
 * rééchantillonnage linéaire, normalisation, coupe de silence, découpe (slicing),
 * trim avec fondu court anti-clic, et codec WAV RIFF 16 bits / float32.
 */
object AudioSampleProcessor {

    const val MAX_SAMPLE_SECONDS = 30

    /**
     * Rééchantillonne un buffer mono float32 de [srcRate] vers [dstRate].
     * Applique un pré-filtrage doux lors du sous-échantillonnage et une interpolation cubique
     * lors du sur-échantillonnage pour éviter le repliement spectral et les grésillements.
     */
    fun linearResample(input: FloatArray, srcRate: Int, dstRate: Int): FloatArray {
        if (input.isEmpty() || srcRate <= 0 || dstRate <= 0 || srcRate == dstRate) return input
        val ratio = srcRate.toDouble() / dstRate.toDouble()
        val outLen = ((input.size / ratio).roundToInt()).coerceAtLeast(1)
        val out = FloatArray(outLen)
        val maxIdx = input.size - 1
        if (ratio > 1.05) {
            // Sous-échantillonnage : lissage anti-repliement sur la fenêtre source
            val halfWin = (ratio * 0.5).toInt().coerceIn(1, 6)
            for (i in 0 until outLen) {
                val center = (i * ratio).roundToInt().coerceIn(0, maxIdx)
                val lo = max(0, center - halfWin)
                val hi = min(maxIdx, center + halfWin)
                var sum = 0.0
                var weightSum = 0.0
                for (k in lo..hi) {
                    val dist = abs(k - i * ratio)
                    val w = (1.0 - dist / (halfWin + 1.0)).coerceAtLeast(0.05)
                    sum += input[k] * w
                    weightSum += w
                }
                out[i] = (sum / weightSum).toFloat().coerceIn(-1f, 1f)
            }
        } else {
            // Interpolation cubique Catmull-Rom pour une restitution lisse sans artefacts
            for (i in 0 until outLen) {
                val srcPos = i * ratio
                val idx1 = srcPos.toInt().coerceIn(0, maxIdx)
                val idx0 = max(0, idx1 - 1)
                val idx2 = min(maxIdx, idx1 + 1)
                val idx3 = min(maxIdx, idx1 + 2)
                val t = (srcPos - idx1).toFloat()
                val y0 = input[idx0]
                val y1 = input[idx1]
                val y2 = input[idx2]
                val y3 = input[idx3]
                val a0 = -0.5f * y0 + 1.5f * y1 - 1.5f * y2 + 0.5f * y3
                val a1 = y0 - 2.5f * y1 + 2f * y2 - 0.5f * y3
                val a2 = -0.5f * y0 + 0.5f * y2
                val a3 = y1
                out[i] = (((a0 * t + a1) * t + a2) * t + a3).coerceIn(-1f, 1f)
            }
        }
        return out
    }

    /** Supprime la composante continue (DC offset) pour éviter les clics d'attaque/fin. */
    fun removeDcOffset(input: FloatArray): FloatArray {
        if (input.size < 8) return input
        var sum = 0.0
        for (s in input) sum += s
        val mean = (sum / input.size).toFloat()
        if (abs(mean) < 1e-4f) return input
        return FloatArray(input.size) { (input[it] - mean).coerceIn(-1f, 1f) }
    }

    /** Extrait une enveloppe crête normalisée (0..1) en [bins] barres pour l'aperçu forme d'onde UI. */
    fun computeWaveformPreview(input: FloatArray, bins: Int = 48): List<Float> {
        val count = bins.coerceIn(8, 128)
        if (input.isEmpty()) return List(count) { 0f }
        val step = (input.size.toDouble() / count).coerceAtLeast(1.0)
        val rawPeaks = FloatArray(count)
        var globalPeak = 0f
        for (b in 0 until count) {
            val start = (b * step).toInt().coerceIn(0, input.size - 1)
            val end = ((b + 1) * step).toInt().coerceIn(start + 1, input.size)
            var localPeak = 0f
            for (i in start until end) {
                val a = abs(input[i])
                if (a > localPeak) localPeak = a
            }
            rawPeaks[b] = localPeak
            if (localPeak > globalPeak) globalPeak = localPeak
        }
        val norm = if (globalPeak > 1e-4f) 1f / globalPeak else 1f
        return List(count) { (rawPeaks[it] * norm).coerceIn(0.04f, 1f) }
    }

    /** Normalise le pic absolu vers targetPeak (par défaut 0.95). */
    fun normalizePeak(input: FloatArray, targetPeak: Float = 0.95f): FloatArray {
        if (input.isEmpty()) return input
        var peak = 0f
        for (s in input) {
            val a = abs(s)
            if (a > peak) peak = a
        }
        if (peak < 1e-5f) return input.copyOf()
        val gain = (targetPeak.coerceIn(0.1f, 1.0f) / peak)
        return FloatArray(input.size) { (input[it] * gain).coerceIn(-1f, 1f) }
    }

    /** Calcule le niveau crête en dBFS (borné à -96 dB). */
    fun computePeakDb(input: FloatArray): Float {
        if (input.isEmpty()) return -96f
        var peak = 0f
        for (s in input) {
            val a = abs(s)
            if (a > peak) peak = a
        }
        return if (peak < 1e-5f) -96f else (20.0 * log10(peak.toDouble())).toFloat().coerceAtLeast(-96f)
    }

    /** Coupe le silence de début et fin tout en gardant un léger padding. */
    fun trimSilence(
        input: FloatArray,
        threshold: Float = 0.012f,
        paddingSamples: Int = 96,
    ): FloatArray {
        if (input.isEmpty()) return input
        var start = 0
        while (start < input.size && abs(input[start]) < threshold) start++
        if (start >= input.size) return input.copyOf()
        var end = input.size - 1
        while (end > start && abs(input[end]) < threshold) end--
        val safeStart = (start - paddingSamples).coerceAtLeast(0)
        val safeEnd = (end + paddingSamples).coerceAtMost(input.size - 1)
        return applyFadeEdges(input.copyOfRange(safeStart, safeEnd + 1), fadeSamples = 64)
    }

    /** Découpe selon des bornes normalisées [startFrac, endFrac] avec fondu anti-clic. */
    fun trimNormalized(
        input: FloatArray,
        startFrac: Float,
        endFrac: Float,
        fadeSamples: Int = 64,
    ): FloatArray {
        if (input.isEmpty()) return input
        val s = (startFrac.coerceIn(0f, 0.98f) * input.size).toInt().coerceIn(0, input.size - 1)
        val e = (endFrac.coerceIn(0.02f, 1f) * input.size).toInt().coerceIn(s + 1, input.size)
        return applyFadeEdges(input.copyOfRange(s, e), fadeSamples)
    }

    /** Applique de très courtes rampes d'entrée/sortie pour éviter les clics audio. */
    fun applyFadeEdges(input: FloatArray, fadeSamples: Int = 64): FloatArray {
        if (input.size < 4) return input
        val out = input.copyOf()
        val f = min(fadeSamples.coerceAtLeast(0), out.size / 2)
        for (i in 0 until f) {
            val g = i.toFloat() / f
            out[i] *= g
            out[out.size - 1 - i] *= g
        }
        return out
    }

    /** Découpe un sample en [sliceCount] tranches égales (chop). */
    fun sliceEqual(input: FloatArray, sliceCount: Int): List<FloatArray> {
        val count = sliceCount.coerceIn(2, 16)
        if (input.size < count * 8) return listOf(input)
        val step = input.size / count
        return (0 until count).map { idx ->
            val start = idx * step
            val end = if (idx == count - 1) input.size else (start + step)
            applyFadeEdges(input.copyOfRange(start, end), fadeSamples = 48)
        }
    }

    /** Mixage stéréo/multi-canal entrelacé vers mono float32. */
    fun mixToMono(interleaved: FloatArray, channels: Int): FloatArray {
        if (channels <= 1) return interleaved
        val frames = interleaved.size / channels
        val out = FloatArray(frames)
        val inv = 1f / channels
        for (f in 0 until frames) {
            var sum = 0f
            val base = f * channels
            for (c in 0 until channels) sum += interleaved[base + c]
            out[f] = (sum * inv).coerceIn(-1f, 1f)
        }
        return out
    }

    /** Encode un signal mono float32 en fichier WAV PCM 16 bits standard (44 bytes header). */
    fun encodeWav16(samples: FloatArray, sampleRate: Int): ByteArray {
        val numFrames = samples.size
        val dataSize = numFrames * 2
        val buf = ByteBuffer.allocate(44 + dataSize).order(ByteOrder.LITTLE_ENDIAN)
        buf.put("RIFF".toByteArray(Charsets.US_ASCII))
        buf.putInt(36 + dataSize)
        buf.put("WAVE".toByteArray(Charsets.US_ASCII))
        buf.put("fmt ".toByteArray(Charsets.US_ASCII))
        buf.putInt(16) // PCM chunk size
        buf.putShort(1) // PCM format = 1
        buf.putShort(1) // Mono
        buf.putInt(sampleRate)
        buf.putInt(sampleRate * 2) // byteRate
        buf.putShort(2) // blockAlign
        buf.putShort(16) // bitsPerSample
        buf.put("data".toByteArray(Charsets.US_ASCII))
        buf.putInt(dataSize)
        for (s in samples) {
            val clamped = s.coerceIn(-1f, 1f)
            val pcm = (clamped * 32767f).roundToInt().toShort()
            buf.putShort(pcm)
        }
        return buf.array()
    }

    data class DecodedAudio(val pcmMono: FloatArray, val sampleRate: Int)

    /**
     * Décode un fichier WAV PCM (16 bits, 24 bits, 32 bits int) ou IEEE Float 32 bits.
     * Retourne null si le format n'est pas un WAV reconnu (bascule vers MediaCodec).
     */
    fun decodeWav(bytes: ByteArray): DecodedAudio? {
        if (bytes.size < 44) return null
        val riff = String(bytes, 0, 4, Charsets.US_ASCII)
        val wave = String(bytes, 8, 4, Charsets.US_ASCII)
        if (riff != "RIFF" || wave != "WAVE") return null

        val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        var pos = 12
        var audioFormat = 0
        var channels = 0
        var sampleRate = 0
        var bitsPerSample = 0
        var dataOffset = -1
        var dataSize = 0

        while (pos + 8 <= bytes.size) {
            val id = String(bytes, pos, 4, Charsets.US_ASCII)
            val size = buf.getInt(pos + 4)
            if (size < 0) return null
            val bodyStart = pos + 8
            when (id) {
                "fmt " -> {
                    if (size < 16 || bodyStart + 16 > bytes.size) return null
                    audioFormat = buf.getShort(bodyStart).toInt() and 0xFFFF
                    channels = buf.getShort(bodyStart + 2).toInt() and 0xFFFF
                    sampleRate = buf.getInt(bodyStart + 4)
                    bitsPerSample = buf.getShort(bodyStart + 14).toInt() and 0xFFFF
                }
                "data" -> {
                    dataOffset = bodyStart
                    dataSize = min(size, bytes.size - bodyStart)
                    break
                }
            }
            val padded = if (size % 2 == 1) size + 1 else size
            pos = bodyStart + padded
        }

        if (dataOffset < 0 || channels <= 0 || channels > 8 || sampleRate !in 8000..192000) return null
        val bytesPerSample = bitsPerSample / 8
        if (bytesPerSample <= 0) return null
        val maxFrames = sampleRate * MAX_SAMPLE_SECONDS
        val totalFrames = min(dataSize / (channels * bytesPerSample), maxFrames)
        if (totalFrames <= 0) return null

        val mono = FloatArray(totalFrames)
        val invCh = 1f / channels
        var cursor = dataOffset

        when {
            audioFormat == 1 && bitsPerSample == 16 -> {
                for (f in 0 until totalFrames) {
                    var sum = 0f
                    for (c in 0 until channels) {
                        sum += buf.getShort(cursor) / 32768f
                        cursor += 2
                    }
                    mono[f] = (sum * invCh).coerceIn(-1f, 1f)
                }
            }
            audioFormat == 1 && bitsPerSample == 24 -> {
                for (f in 0 until totalFrames) {
                    var sum = 0f
                    for (c in 0 until channels) {
                        val b0 = bytes[cursor].toInt() and 0xFF
                        val b1 = bytes[cursor + 1].toInt() and 0xFF
                        val b2 = bytes[cursor + 2].toInt() // signé
                        val sample = (b2 shl 16) or (b1 shl 8) or b0
                        sum += sample / 8388608f
                        cursor += 3
                    }
                    mono[f] = (sum * invCh).coerceIn(-1f, 1f)
                }
            }
            audioFormat == 3 && bitsPerSample == 32 -> {
                for (f in 0 until totalFrames) {
                    var sum = 0f
                    for (c in 0 until channels) {
                        val v = buf.getFloat(cursor)
                        sum += if (v.isFinite()) v else 0f
                        cursor += 4
                    }
                    mono[f] = (sum * invCh).coerceIn(-1f, 1f)
                }
            }
            audioFormat == 1 && bitsPerSample == 32 -> {
                for (f in 0 until totalFrames) {
                    var sum = 0f
                    for (c in 0 until channels) {
                        sum += buf.getInt(cursor) / 2147483648f
                        cursor += 4
                    }
                    mono[f] = (sum * invCh).coerceIn(-1f, 1f)
                }
            }
            audioFormat == 1 && bitsPerSample == 8 -> {
                for (f in 0 until totalFrames) {
                    var sum = 0f
                    for (c in 0 until channels) {
                        val u = bytes[cursor].toInt() and 0xFF
                        sum += (u - 128) / 128f
                        cursor += 1
                    }
                    mono[f] = (sum * invCh).coerceIn(-1f, 1f)
                }
            }
            else -> return null
        }

        return DecodedAudio(mono, sampleRate)
    }

    /** Nettoie un nom de fichier utilisateur pour éviter toute traversée de chemin. */
    fun sanitizeFileName(raw: String): String {
        val base = raw.substringBeforeLast('.').trim().ifBlank { "sample" }
        val clean = base.replace(Regex("[^a-zA-Z0-9._-]"), "_").take(48)
        return clean.ifBlank { "sample" }
    }

    /** Estime la catégorie à partir du nom de fichier (par tokens pour éviter les faux positifs comme 'chaabi' -> 'ch'). */
    fun guessCategory(name: String): SampleCategory {
        val lower = name.substringBeforeLast('.').lowercase()
        val tokens = lower.split(Regex("[^a-z0-9]+")).filter { it.isNotEmpty() }.toSet()
        return when {
            listOf("bendir", "darb", "darbouka", "qraqeb", "taarija", "maroc", "chaabi", "gnawa").any { it in tokens || lower.contains(it) } -> SampleCategory.MOROCCAN
            listOf("kick", "bd", "bassdrum", "doum").any { it in tokens || lower.contains("kick") } -> SampleCategory.KICK
            listOf("snare", "sd", "rim", "rimshot").any { it in tokens || lower.contains("snare") } -> SampleCategory.SNARE
            listOf("hat", "hihat", "hh", "oh", "ch", "ohat", "chat").any { it in tokens || lower.contains("hat") } -> SampleCategory.HIHAT
            listOf("clap", "cp").any { it in tokens || lower.contains("clap") } -> SampleCategory.CLAP
            listOf("perc", "conga", "bongo", "tom", "shaker", "tamb").any { it in tokens || lower.contains("perc") } -> SampleCategory.PERC
            listOf("bass", "sub", "808").any { it in tokens || lower.contains("bass") } -> SampleCategory.BASS
            listOf("synth", "lead", "pad", "chord", "key", "keys", "pluck").any { it in tokens || lower.contains("synth") } -> SampleCategory.SYNTH
            listOf("vox", "vocal", "voice", "chant", "mic").any { it in tokens || lower.contains("vocal") } -> SampleCategory.VOCAL
            listOf("fx", "riser", "sweep", "impact", "noise", "crash").any { it in tokens } -> SampleCategory.FX
            else -> SampleCategory.OTHER
        }
    }

    /** Limite de taille en nombre d'échantillons (sécurité mémoire). */
    fun clampDuration(samples: FloatArray, sampleRate: Int): FloatArray {
        val maxLen = max(1, sampleRate * MAX_SAMPLE_SECONDS)
        return if (samples.size > maxLen) samples.copyOf(maxLen) else samples
    }
}
