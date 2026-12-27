package com.example

import com.example.audio.FastDsp
import com.example.audio.LockFreeCommandQueue
import com.example.fx.BusFxChainProcessor
import com.example.fx.FxSlot
import com.example.fx.FxType
import com.example.instruments.BassSynthDsp
import com.example.instruments.PolySynthDsp
import com.example.instruments.WaveType
import com.example.library.AudioSampleProcessor
import com.example.library.FactorySamplePack
import com.example.library.SampleCategory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.abs

class AudioUrgentFixTest {

    @Test
    fun factorySamplePack_contains60DistinctValidWavSamplesWithExactCategoryCounts() {
        val sr = 48000
        val pack = FactorySamplePack.generateAll(sr)
        assertTrue("Expected at least 60 samples, got ${pack.size}", pack.size >= 60)

        val uniqueIds = pack.map { it.spec.id }.toSet()
        assertEquals("All factory sample IDs must be unique", pack.size, uniqueIds.size)

        val kicks = pack.count { it.spec.category == SampleCategory.KICK }
        val snaresClaps = pack.count {
            it.spec.category == SampleCategory.SNARE || it.spec.category == SampleCategory.CLAP
        }
        val hats = pack.count { it.spec.category == SampleCategory.HIHAT }
        val percs = pack.count {
            it.spec.category == SampleCategory.PERC || it.spec.category == SampleCategory.MOROCCAN
        }
        val basses = pack.count { it.spec.category == SampleCategory.BASS }
        val fx = pack.count { it.spec.category == SampleCategory.FX }
        val synth = pack.count { it.spec.category == SampleCategory.SYNTH }

        assertEquals("10 kicks required", 10, kicks)
        assertEquals("10 snares/claps required", 10, snaresClaps)
        assertEquals("10 hats required", 10, hats)
        assertEquals("10 percussions required", 10, percs)
        assertEquals("8 basses 808 required", 8, basses)
        assertEquals("6 FX required", 6, fx)
        assertEquals("6 chords/leads required", 6, synth)

        pack.forEach { sample ->
            assertTrue("Sample ${sample.spec.id} is empty", sample.pcm.isNotEmpty())
            var sum = 0.0
            var peak = 0f
            for (v in sample.pcm) {
                assertTrue("Sample ${sample.spec.id} has non-finite value", v.isFinite())
                assertTrue("Sample ${sample.spec.id} exceeds [-1, 1]: $v", v in -1f..1f)
                sum += v
                val a = abs(v)
                if (a > peak) peak = a
            }
            val dc = abs(sum / sample.pcm.size)
            assertTrue("Sample ${sample.spec.id} has DC offset $dc", dc < 0.02)
            assertTrue("Sample ${sample.spec.id} is silent (peak=$peak)", peak > 0.2f)
        }

        // Round-trip WAV16 encoding/decoding on first kick
        val kick = pack.first()
        val wavBytes = AudioSampleProcessor.encodeWav16(kick.pcm, sr)
        val decoded = AudioSampleProcessor.decodeWav(wavBytes)
        assertTrue("WAV round-trip failed", decoded != null)
        assertEquals(sr, decoded!!.sampleRate)
        assertEquals(kick.pcm.size, decoded.pcmMono.size)
    }

    @Test
    fun fastDsp_tablesAndSoftLimiterAndEnvelopesAreSafe() {
        assertEquals(440f, FastDsp.midiToFreq(69), 0.1f)
        assertEquals(261.63f, FastDsp.midiToFreq(60), 0.2f)
        assertEquals(1f, FastDsp.pitchRatioFromCents(0f), 1e-4f)
        assertEquals(2f, FastDsp.pitchRatioFromCents(1200f), 0.02f)

        // Soft limiter bounds
        assertEquals(0.995f, FastDsp.softLimit(10f), 0.005f)
        assertEquals(-0.995f, FastDsp.softLimit(-10f), 0.005f)
        assertEquals(0f, FastDsp.softLimit(Float.NaN), 1e-6f)
        assertEquals(0f, FastDsp.softLimit(Float.POSITIVE_INFINITY), 1e-6f)
        assertEquals(0f, FastDsp.sanitize(Float.NaN), 1e-6f)

        // Minimum envelope >= 3 ms
        assertTrue(FastDsp.minEnvelopeSamples(48000, 3f) >= 144f)
        assertTrue(FastDsp.minEnvelopeSamples(44100, 3f) >= 132f)
        assertTrue(FastDsp.minEnvelopeSamples(96000, 3f) >= 288f)

        // PolyBLEP bounded
        for (i in 0..100) {
            val t = i / 100f
            val b = FastDsp.polyBlep(t, 0.01f)
            assertTrue("polyBlep non-finite at $t", b.isFinite())
            assertTrue("polyBlep out of bounds: $b", b in -1.5f..1.5f)
        }
    }

    @Test
    fun bassAndPolySynth_renderFiniteBoundedAudioWithAntiClickAndHeadroom() {
        val sr = 48000
        val bass = BassSynthDsp(sr)
        bass.wave = WaveType.SAW
        bass.noteOn(36, 0f, 1.0f, accent = true, slide = false, gateSamples = 12000L)

        val poly = PolySynthDsp(sr)
        poly.osc1Wave = WaveType.SAW
        poly.osc2Wave = WaveType.SQUARE
        listOf(57, 60, 64, 67, 71, 74, 76, 79, 81).forEach { note ->
            poly.noteOn(note, 0f, 0.9f, gateSamples = 20000L)
        }
        assertTrue("Active voices capped at 8 for poly synth", poly.activeVoiceCount() <= 8)

        var peakBass = 0f
        var peakPoly = 0f
        var firstBassAbs = 0f
        for (i in 0 until 24000) {
            val b = bass.processSample()
            val p = poly.processSample()
            assertTrue("Bass non-finite at $i", b.isFinite())
            assertTrue("Poly non-finite at $i", p.isFinite())
            if (i == 0) firstBassAbs = abs(b)
            peakBass = maxOf(peakBass, abs(b))
            peakPoly = maxOf(peakPoly, abs(p))
        }
        // Anti-click: first sample must ramp up gently from 0
        assertTrue("First bass sample should start near zero (anti-click): $firstBassAbs", firstBassAbs < 0.05f)
        assertTrue("Bass must produce signal", peakBass > 0.05f)
        assertTrue("Poly must produce signal", peakPoly > 0.05f)
        assertTrue("Bass output exceeds safe headroom: $peakBass", peakBass <= 1.2f)
        assertTrue("Poly output exceeds safe headroom: $peakPoly", peakPoly <= 2.0f)
    }

    @Test
    fun fxChain_bypassesInactiveEffectsAndRecoversFromNaN() {
        val sr = 48000
        val fx = BusFxChainProcessor(sr, maxSlots = 4)
        val bypassedSlots = listOf(
            FxSlot(id = "fx1", type = FxType.DELAY, mix = 0.5f, p1 = 0.5f, p2 = 0.5f, bypass = true),
            FxSlot(id = "fx2", type = FxType.REVERB, mix = 0.0f, p1 = 0.5f, p2 = 0.5f, bypass = false),
        )
        assertFalse("All bypassed/zero-mix slots must report inactive", fx.hasActiveEffect(bypassedSlots))

        fx.processStereo(0.32f, -0.44f, bypassedSlots, bpm = 120, sidechainEnv = 0f)
        assertEquals(0.32f, fx.outL, 1e-5f)
        assertEquals(-0.44f, fx.outR, 1e-5f)

        val activeSlots = listOf(
            FxSlot(id = "fx3", type = FxType.REVERB, mix = 0.5f, p1 = 0.6f, p2 = 0.5f, bypass = false),
            FxSlot(id = "fx4", type = FxType.DELAY, mix = 0.4f, p1 = 0.5f, p2 = 0.4f, bypass = false),
        )
        assertTrue(fx.hasActiveEffect(activeSlots))
        // Inject NaN and verify recovery
        fx.processStereo(Float.NaN, Float.POSITIVE_INFINITY, activeSlots, bpm = 120, sidechainEnv = 0f)
        assertTrue(fx.outL.isFinite())
        assertTrue(fx.outR.isFinite())
        fx.processStereo(0.25f, 0.25f, activeSlots, bpm = 120, sidechainEnv = 0f)
        assertTrue(fx.outL.isFinite())
        assertTrue(fx.outR.isFinite())
    }

    @Test
    fun commandQueue_multiProducerSingleConsumerNoLoss() {
        val queue = LockFreeCommandQueue(capacity = 1024)
        val producers = 4
        val perProducer = 200
        val total = producers * perProducer
        val start = CountDownLatch(1)
        val doneProducers = CountDownLatch(producers)
        val consumed = AtomicInteger(0)

        val consumer = Thread {
            val cmd = LockFreeCommandQueue.Command()
            while (consumed.get() < total) {
                if (queue.poll(cmd)) {
                    assertEquals(LockFreeCommandQueue.Type.TRIGGER_PAD, cmd.type)
                    consumed.incrementAndGet()
                } else {
                    Thread.yield()
                }
            }
        }
        consumer.start()

        val threads = (0 until producers).map { p ->
            Thread {
                start.await()
                var i = 0
                while (i < perProducer) {
                    if (queue.enqueue(LockFreeCommandQueue.Type.TRIGGER_PAD, intArg = p * 1000 + i)) {
                        i++
                    } else {
                        Thread.yield()
                    }
                }
                doneProducers.countDown()
            }.also { it.start() }
        }

        start.countDown()
        doneProducers.await()
        threads.forEach { it.join(5000) }
        consumer.join(5000)
        assertEquals("Expected all $total commands consumed", total, consumed.get())
    }

    @Test
    fun dspRenderBenchmark_under50PercentRealtimeBudget() {
        val sr = 48000
        val totalFrames = sr * 2 // 2 seconds audio
        val bass = BassSynthDsp(sr).apply {
            wave = WaveType.SAW
            noteOn(36, 0f, 0.9f, accent = true, slide = false, gateSamples = sr.toLong())
        }
        val poly = PolySynthDsp(sr).apply {
            osc1Wave = WaveType.SAW
            osc2Wave = WaveType.SQUARE
            listOf(57, 60, 64, 67, 71, 74).forEach { noteOn(it, 0f, 0.8f, gateSamples = sr.toLong()) }
        }
        val fx = BusFxChainProcessor(sr, maxSlots = 2)
        val slots = listOf(
            FxSlot(id = "b1", type = FxType.EQ3, mix = 1f, p1 = 0.55f, p2 = 0.45f, bypass = false),
            FxSlot(id = "b2", type = FxType.DELAY, mix = 0.25f, p1 = 0.4f, p2 = 0.35f, bypass = false),
        )

        val t0 = System.nanoTime()
        for (i in 0 until totalFrames) {
            val b = bass.processSample() * 0.5f
            val p = poly.processSample() * 0.5f
            fx.processStereo(b + p, b + p, slots, bpm = 128, sidechainEnv = 0f)
            val outL = FastDsp.softLimit(fx.outL)
            val outR = FastDsp.softLimit(fx.outR)
            if (!outL.isFinite() || !outR.isFinite() || outL !in -1f..1f || outR !in -1f..1f) {
                throw AssertionError("Invalid sample at frame $i: $outL, $outR")
            }
        }
        val elapsedNs = System.nanoTime() - t0
        val audioDurationNs = (totalFrames.toDouble() / sr.toDouble()) * 1_000_000_000.0
        val loadPct = (elapsedNs / audioDurationNs) * 100.0
        assertTrue("Expected DSP load < 50%, got ${"%.2f".format(loadPct)}%", loadPct < 50.0)
    }

    @Test
    fun svfHighCutoffResonance_remainsStableAndBounded() {
        val sr = 48000
        val bass = BassSynthDsp(sr).apply {
            wave = WaveType.SAW
            cutoffHz = 14000f
            resonance = 0.90f
            drive = 0.85f
            noteOn(48, 0f, 1.0f, accent = true, slide = false, gateSamples = sr.toLong())
        }
        val poly = PolySynthDsp(sr).apply {
            osc1Wave = WaveType.SQUARE
            cutoffHz = 16000f
            resonance = 0.90f
            noteOn(72, 0f, 1.0f, gateSamples = sr.toLong())
        }
        val fx = BusFxChainProcessor(sr, maxSlots = 1)
        val djSlots = listOf(
            FxSlot(id = "dj_lp", type = FxType.DJ_FILTER, mix = 1f, p1 = 0.46f, p2 = 0.95f, bypass = false),
        )
        for (i in 0 until 4800) {
            val b = bass.processSample()
            val p = poly.processSample()
            assertTrue("Bass sample non-finite/out of bounds at $i: $b", b.isFinite() && b in -1f..1f)
            assertTrue("Poly sample non-finite/out of bounds at $i: $p", p.isFinite() && p in -1f..1f)
            fx.processStereo(b + p, b - p, djSlots, bpm = 128, sidechainEnv = 0f)
            assertTrue("DJ filter L invalid at $i: ${fx.outL}", fx.outL.isFinite())
            assertTrue("DJ filter R invalid at $i: ${fx.outR}", fx.outR.isFinite())
        }
    }

    @Test
    fun contextualAiQuickActions_mapEachDestination() {
        assertEquals(
            com.example.ai.AiActionCategory.RHYTHM,
            com.example.ai.AiQuickActionsCatalog.recommendedCategoryFor("pads"),
        )
        assertEquals(
            com.example.ai.AiActionCategory.BASS,
            com.example.ai.AiQuickActionsCatalog.recommendedCategoryFor("bass"),
        )
        assertEquals(
            com.example.ai.AiActionCategory.MELODY,
            com.example.ai.AiQuickActionsCatalog.recommendedCategoryFor("synth"),
        )
        assertEquals(
            com.example.ai.AiActionCategory.MIX_FX,
            com.example.ai.AiQuickActionsCatalog.recommendedCategoryFor("mixer_fx"),
        )
        assertEquals(
            com.example.ai.AiActionCategory.LIVE,
            com.example.ai.AiQuickActionsCatalog.recommendedCategoryFor("live"),
        )

        val bassActions = com.example.ai.AiQuickActionsCatalog.contextualActionsFor("bass", limit = 4)
        assertEquals(4, bassActions.size)
        assertEquals(com.example.ai.AiActionCategory.BASS, bassActions.first().category)
    }
}
