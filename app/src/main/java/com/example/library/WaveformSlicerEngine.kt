package com.example.library

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Moteur pur et testable de découpe audio (Waveform Sample Slicer).
 * - Détection automatique de transitoires (enveloppe RMS locale + seuil adaptatif).
 * - Découpe égale (2..16 slices) ou par marqueurs manuels normalisés [0f..1f].
 * - Accrochage au passage par zéro (zero-crossing) et micro-fondu anti-clic.
 */
object WaveformSlicerEngine {

    /**
     * Retourne une liste triée de marqueurs de début normalisés dans [0f, 1f).
     * Le premier marqueur est toujours 0f. Chaque slice i couvre [markers[i], markers.getOrElse(i+1) { 1f }).
     */
    fun computeEqualMarkers(sliceCount: Int): List<Float> {
        val count = sliceCount.coerceIn(2, 16)
        return List(count) { idx -> idx.toFloat() / count.toFloat() }
    }

    /**
     * Détecte automatiquement les transitoires (attaques) dans [pcm].
     * @param sensitivity 0f (très sélectif) .. 1f (très sensible).
     */
    fun detectTransientMarkers(
        pcm: FloatArray,
        sampleRate: Int,
        sensitivity: Float = 0.55f,
        maxSlices: Int = 16,
    ): List<Float> {
        if (pcm.isEmpty()) return listOf(0f)
        val safeSr = sampleRate.coerceIn(8000, 96000)
        val safeSens = sensitivity.coerceIn(0f, 1f)
        val limit = maxSlices.coerceIn(2, 16)

        val hop = (safeSr * 0.008f).toInt().coerceAtLeast(64)
        val frameCount = pcm.size / hop
        if (frameCount < 4) return computeEqualMarkers(limit.coerceAtMost(4))

        // Énergie moyenne par fenêtre
        val env = FloatArray(frameCount)
        var maxEnergy = 0f
        for (f in 0 until frameCount) {
            var sum = 0f
            val base = f * hop
            val end = min(pcm.size, base + hop)
            for (i in base until end) {
                sum += abs(pcm[i])
            }
            val e = sum / (end - base).coerceAtLeast(1)
            env[f] = e
            if (e > maxEnergy) maxEnergy = e
        }
        if (maxEnergy < 0.005f) return computeEqualMarkers(limit.coerceAtMost(4))

        // Flux positif d'enveloppe (dérivée positive lissée)
        val flux = FloatArray(frameCount)
        var maxFlux = 0f
        for (f in 1 until frameCount) {
            val diff = (env[f] - env[f - 1]).coerceAtLeast(0f)
            flux[f] = diff
            if (diff > maxFlux) maxFlux = diff
        }
        if (maxFlux < 0.002f) return computeEqualMarkers(limit.coerceAtMost(4))

        val threshold = maxFlux * (0.48f - safeSens * 0.36f).coerceIn(0.08f, 0.5f)
        val minSpacingFrames = ((safeSr * (0.11f - safeSens * 0.06f)) / hop).toInt().coerceAtLeast(3)

        val candidates = mutableListOf<Pair<Int, Float>>()
        var lastAccepted = -minSpacingFrames
        for (f in 1 until frameCount - 1) {
            val v = flux[f]
            if (v >= threshold && v >= flux[f - 1] && v >= flux[f + 1] && env[f] >= maxEnergy * 0.12f) {
                if (f - lastAccepted >= minSpacingFrames) {
                    candidates.add(f to v)
                    lastAccepted = f
                } else if (candidates.isNotEmpty() && v > candidates.last().second) {
                    candidates[candidates.lastIndex] = f to v
                    lastAccepted = f
                }
            }
        }

        // Si trop de transitoires détectés, garde les plus forts tout en préservant l'ordre chronologique.
        val chosen = if (candidates.size > limit - 1) {
            candidates.sortedByDescending { it.second }.take(limit - 1).sortedBy { it.first }
        } else {
            candidates
        }

        val markers = mutableListOf(0f)
        chosen.forEach { (frame, _) ->
            val frac = ((frame * hop).toFloat() / pcm.size.toFloat()).coerceIn(0.01f, 0.97f)
            if (frac - markers.last() >= 0.02f) {
                markers.add(frac)
            }
        }

        return if (markers.size < 2) {
            computeEqualMarkers(4)
        } else {
            markers
        }
    }

    /** Normalise, trie et déduplique des marqueurs manuels [0f..1f). */
    fun sanitizeMarkers(markers: List<Float>, minGap: Float = 0.02f): List<Float> {
        val sorted = markers
            .filter { it.isFinite() }
            .map { it.coerceIn(0f, 0.98f) }
            .sorted()
        val result = mutableListOf(0f)
        sorted.forEach { m ->
            if (m > result.last() + minGap && m <= 0.98f && result.size < 16) {
                result.add(m)
            }
        }
        return result
    }

    /** Ajoute un marqueur au milieu de la tranche la plus longue si possible. */
    fun addMarkerInLongestSlice(markers: List<Float>): List<Float> {
        val clean = sanitizeMarkers(markers)
        if (clean.size >= 16) return clean
        var bestStart = 0f
        var bestLen = -1f
        for (i in clean.indices) {
            val s = clean[i]
            val e = if (i + 1 < clean.size) clean[i + 1] else 1f
            if (e - s > bestLen) {
                bestLen = e - s
                bestStart = s
            }
        }
        if (bestLen < 0.05f) return clean
        return sanitizeMarkers(clean + (bestStart + bestLen * 0.5f))
    }

    /** Extrait la tranche [startFrac..endFrac] avec zero-crossing optionnel et micro-fondu anti-clic. */
    fun extractSlice(
        pcm: FloatArray,
        startFrac: Float,
        endFrac: Float,
        sampleRate: Int,
        snapZeroCrossing: Boolean = true,
        fadeMs: Float = 3f,
    ): FloatArray {
        if (pcm.isEmpty()) return FloatArray(0)
        val sFrac = startFrac.coerceIn(0f, 0.99f)
        val eFrac = endFrac.coerceIn(sFrac + 0.005f, 1f)
        var startIdx = (sFrac * pcm.size).toInt().coerceIn(0, pcm.lastIndex)
        var endIdx = (eFrac * pcm.size).toInt().coerceIn(startIdx + 1, pcm.size)

        if (snapZeroCrossing && pcm.size > 64) {
            val searchRadius = (sampleRate * 0.004f).toInt().coerceIn(16, 256)
            startIdx = findNearestZeroCrossing(pcm, startIdx, searchRadius).coerceIn(0, (endIdx - 1).coerceAtLeast(0))
            if (endIdx < pcm.size) {
                endIdx = findNearestZeroCrossing(pcm, endIdx, searchRadius).coerceIn(startIdx + 1, pcm.size)
            }
        }

        val out = pcm.copyOfRange(startIdx, endIdx)
        val fadeSamples = ((sampleRate * fadeMs) / 1000f).toInt().coerceIn(0, out.size / 4)
        for (i in 0 until fadeSamples) {
            val g = i.toFloat() / max(1, fadeSamples).toFloat()
            out[i] *= g
            out[out.lastIndex - i] *= g
        }
        return out
    }

    /** Découpe tout [pcm] selon les marqueurs normalisés fournis. */
    fun sliceByMarkers(
        pcm: FloatArray,
        markers: List<Float>,
        sampleRate: Int,
        snapZeroCrossing: Boolean = true,
        fadeMs: Float = 3f,
    ): List<FloatArray> {
        if (pcm.isEmpty()) return emptyList()
        val clean = sanitizeMarkers(markers)
        return clean.mapIndexed { i, start ->
            val end = clean.getOrElse(i + 1) { 1f }
            extractSlice(pcm, start, end, sampleRate, snapZeroCrossing, fadeMs)
        }
    }

    private fun findNearestZeroCrossing(pcm: FloatArray, index: Int, radius: Int): Int {
        val lo = max(1, index - radius)
        val hi = min(pcm.lastIndex, index + radius)
        var bestIdx = index
        var bestDist = Int.MAX_VALUE
        for (i in lo..hi) {
            val prev = pcm[i - 1]
            val cur = pcm[i]
            if ((prev <= 0f && cur >= 0f) || (prev >= 0f && cur <= 0f)) {
                val dist = abs(i - index)
                if (dist < bestDist) {
                    bestDist = dist
                    bestIdx = i
                }
            }
        }
        return bestIdx
    }
}
