package com.example

import com.example.library.AudioSampleProcessor
import com.example.library.CreditItem
import com.example.library.SampleCategory
import com.example.library.SampleDownloader
import com.example.library.SampleLicense
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

class PulseForgePhase3Test {

    @Test
    fun wavCodec_roundTripPreservesLengthRateAndWaveform() {
        val sr = 44100
        val src = FloatArray(1000) { i -> (sin(2.0 * PI * 440.0 * i / sr) * 0.7).toFloat() }
        val bytes = AudioSampleProcessor.encodeWav16(src, sr)
        val decoded = AudioSampleProcessor.decodeWav(bytes)
        assertNotNull(decoded)
        assertEquals(sr, decoded!!.sampleRate)
        assertEquals(src.size, decoded.pcmMono.size)
        for (i in src.indices) {
            assertEquals(src[i], decoded.pcmMono[i], 0.001f)
        }
    }

    @Test
    fun linearResample_changesLengthAccurately() {
        val src = FloatArray(4410) { i -> sin(2.0 * PI * 100.0 * i / 44100.0).toFloat() }
        val resampled = AudioSampleProcessor.linearResample(src, 44100, 48000)
        assertEquals(4800, resampled.size)
        assertTrue(resampled.all { it.isFinite() })
    }

    @Test
    fun normalizeAndPeakDb_behaveAccurately() {
        val quiet = FloatArray(256) { if (it == 10) 0.25f else 0f }
        val dbBefore = AudioSampleProcessor.computePeakDb(quiet)
        assertEquals(-12.04f, dbBefore, 0.2f)

        val norm = AudioSampleProcessor.normalizePeak(quiet, 0.95f)
        assertEquals(0.95f, norm.maxOf { abs(it) }, 0.001f)
        assertEquals(-0.45f, AudioSampleProcessor.computePeakDb(norm), 0.2f)
    }

    @Test
    fun trimSilence_andTrimNormalized_removeEdgesSafely() {
        val padded = FloatArray(1000)
        for (i in 300..500) padded[i] = 0.6f
        val trimmed = AudioSampleProcessor.trimSilence(padded, threshold = 0.05f, paddingSamples = 10)
        assertTrue("Expected trimmed < 1000, got ${trimmed.size}", trimmed.size < 300)
        assertTrue(trimmed.size >= 200)

        val sub = AudioSampleProcessor.trimNormalized(padded, 0.2f, 0.6f, fadeSamples = 16)
        assertEquals(400, sub.size)
        assertEquals(0f, sub[0], 0.001f)
        assertEquals(0f, sub.last(), 0.001f)
    }

    @Test
    fun sliceEqual_splitsIntoRequestedCountWithCleanFades() {
        val buf = FloatArray(1600) { 0.5f }
        val slices = AudioSampleProcessor.sliceEqual(buf, 8)
        assertEquals(8, slices.size)
        assertEquals(1600, slices.sumOf { it.size })
        slices.forEach { sl ->
            assertEquals(0f, sl[0], 0.001f)
            assertEquals(0f, sl.last(), 0.001f)
        }
    }

    @Test
    fun sanitizeFileName_preventsPathTraversal() {
        val evil = "../../etc/passwd?.wav"
        val clean = AudioSampleProcessor.sanitizeFileName(evil)
        assertFalse(clean.contains('/'))
        assertFalse(clean.contains('\\'))
        assertFalse(clean.contains('?'))
    }

    @Test
    fun guessCategory_detectsCommonAndMoroccanNames() {
        assertEquals(SampleCategory.KICK, AudioSampleProcessor.guessCategory("TR808_Kick_01.wav"))
        assertEquals(SampleCategory.SNARE, AudioSampleProcessor.guessCategory("tight_snare.flac"))
        assertEquals(SampleCategory.HIHAT, AudioSampleProcessor.guessCategory("Closed_HH.ogg"))
        assertEquals(SampleCategory.MOROCCAN, AudioSampleProcessor.guessCategory("Bendir_Chaabi_Loop.wav"))
        assertEquals(SampleCategory.VOCAL, AudioSampleProcessor.guessCategory("vox_chop.mp3"))
    }

    @Test
    fun sampleDownloader_enforcesHttpsAndBlocksLocalHosts() {
        assertTrue(SampleDownloader.validateHttpsUrl("https://example.org/sound.wav").isSuccess)
        assertTrue(SampleDownloader.validateHttpsUrl("http://example.org/sound.wav").isFailure)
        assertTrue(SampleDownloader.validateHttpsUrl("file:///etc/passwd").isFailure)
        assertTrue(SampleDownloader.validateHttpsUrl("https://localhost/secret.wav").isFailure)
        assertTrue(SampleDownloader.validateHttpsUrl("https://printer.local/a.wav").isFailure)

        val text = SampleDownloader.formatCreditsText(
            listOf(
                CreditItem(
                    id = "1",
                    sampleId = "s1",
                    title = "Darbouka Hit",
                    author = "Studio Atlas",
                    license = SampleLicense.CC_BY,
                    sourceUrl = "https://example.org/darbouka.wav",
                ),
            ),
        )
        assertTrue(text.contains("Darbouka Hit"))
        assertTrue(text.contains("Studio Atlas"))
        assertTrue(text.contains("CC BY"))
    }
}
