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

    @Test
    fun deviceAudioProfiler_recommendsCorrectTierAndSafeSettingsForAllPhoneTypes() {
        val baseFacts = com.example.audio.DeviceHardwareFacts(
            manufacturer = "Google",
            model = "Pixel 9",
            device = "tokay",
            hardware = "tensor",
            sdkInt = 35,
            cpuCores = 8,
            totalRamMb = 12000,
            maxHeapMb = 512,
            isLowRamDevice = false,
            hasLowLatencyFeature = true,
            hasProAudioFeature = true,
            nativeSampleRate = 48000,
            nativeBurstFrames = 192,
            minFloatBufferFrames = 192,
            outputRoute = com.example.audio.AudioOutputRoute.WIRED,
            isEmulator = false,
        )

        // 1. Flagship with low DSP benchmark -> PRO_LOW_LATENCY (still safe & stable)
        val fastBench = com.example.audio.DspBenchmarkResult(
            cpuLoadPercent = 8.5f,
            renderedFrames = 10560,
            sampleRate = 48000,
            isClean = true,
            elapsedMs = 18.7f,
        )
        val pro = com.example.audio.DeviceAudioProfiler.recommendProfile(baseFacts, fastBench)
        assertEquals(com.example.audio.AudioStabilityTier.PRO_LOW_LATENCY, pro.tier)
        assertFalse(pro.lowLatencyMode)
        assertFalse(pro.preferPcm16Fallback)
        assertEquals(6, pro.burstMultiplier)
        assertTrue(pro.bufferFrames in 512..1024)

        // 2. USB flagship allows tighter aligned buffer (>= 256)
        val usbPro = com.example.audio.DeviceAudioProfiler.recommendProfile(
            baseFacts.copy(outputRoute = com.example.audio.AudioOutputRoute.USB),
            fastBench,
        )
        assertEquals(com.example.audio.AudioStabilityTier.PRO_LOW_LATENCY, usbPro.tier)
        assertTrue(usbPro.bufferFrames in 256..1024)

        // 3. Mid-range phone without pro/low-latency feature -> BALANCED_STABLE
        val midFacts = baseFacts.copy(
            hasLowLatencyFeature = false,
            hasProAudioFeature = false,
            totalRamMb = 6000,
        )
        val balanced = com.example.audio.DeviceAudioProfiler.recommendProfile(midFacts, fastBench)
        assertEquals(com.example.audio.AudioStabilityTier.BALANCED_STABLE, balanced.tier)
        assertTrue(balanced.bufferFrames in 512..1024)

        // 4. Bluetooth output -> SAFE_COMPAT with +40 ms calibration & 8x burst multiplier
        val btProfile = com.example.audio.DeviceAudioProfiler.recommendProfile(
            baseFacts.copy(outputRoute = com.example.audio.AudioOutputRoute.BLUETOOTH),
            fastBench,
        )
        assertEquals(com.example.audio.AudioStabilityTier.SAFE_COMPAT, btProfile.tier)
        assertEquals(8, btProfile.burstMultiplier)
        assertEquals(40, btProfile.recommendedCalibrationMs)
        assertTrue(btProfile.bufferFrames >= 1024)

        // 5. Emulator -> ULTRA_SAFE
        val emuProfile = com.example.audio.DeviceAudioProfiler.recommendProfile(
            baseFacts.copy(isEmulator = true),
            fastBench,
        )
        assertEquals(com.example.audio.AudioStabilityTier.ULTRA_SAFE, emuProfile.tier)
        assertEquals(10, emuProfile.burstMultiplier)
        assertTrue(emuProfile.bufferFrames >= 1024)

        // 6. Low-RAM + unsupported Float32 -> ULTRA_SAFE + PCM16 fallback flag
        val lowRamProfile = com.example.audio.DeviceAudioProfiler.recommendProfile(
            baseFacts.copy(isLowRamDevice = true, totalRamMb = 1800, minFloatBufferFrames = -1),
            null,
        )
        assertEquals(com.example.audio.AudioStabilityTier.ULTRA_SAFE, lowRamProfile.tier)
        assertTrue(lowRamProfile.preferPcm16Fallback)

        // 7. Heavy DSP benchmark (>= 55%) -> ULTRA_SAFE
        val slowBench = fastBench.copy(cpuLoadPercent = 62f)
        val slowProfile = com.example.audio.DeviceAudioProfiler.recommendProfile(baseFacts, slowBench)
        assertEquals(com.example.audio.AudioStabilityTier.ULTRA_SAFE, slowProfile.tier)
    }

    @Test
    fun deviceAudioProfiler_detectsEmulatorAndRunsCleanBenchmark() {
        assertTrue(
            com.example.audio.DeviceAudioProfiler.isLikelyEmulator(
                manufacturer = "Google",
                model = "sdk_gphone64_x86_64",
                device = "emu64xa",
                hardware = "ranchu",
                fingerprint = "google/sdk_gphone64_x86_64",
            ),
        )
        assertFalse(
            com.example.audio.DeviceAudioProfiler.isLikelyEmulator(
                manufacturer = "Samsung",
                model = "SM-S928B",
                device = "e3q",
                hardware = "qcom",
                fingerprint = "samsung/e3qxxx/e3q:15/AP3A",
            ),
        )

        val bench = com.example.audio.DeviceAudioProfiler.runQuickDspBenchmark(48000, durationMs = 100)
        assertTrue("Expected clean DSP benchmark", bench.isClean)
        assertTrue("Expected renderedFrames > 0", bench.renderedFrames > 0)
        assertTrue("Expected cpuLoadPercent >= 0", bench.cpuLoadPercent >= 0f)
        assertTrue("Expected elapsedMs > 0", bench.elapsedMs > 0f)
        assertEquals(48000, bench.sampleRate)
    }

    @Test
    fun stutter_capturesCleanInputAfterDelayWithoutStaleBufferReads() {
        val sr = 48000
        val fx = BusFxChainProcessor(sr, maxSlots = 1)
        // Pollute delay buffer with loud impulse via DELAY
        val delaySlot = listOf(FxSlot(id = "s1", type = FxType.DELAY, mix = 1f, p1 = 0.5f, p2 = 0.8f, bypass = false))
        repeat(4000) {
            fx.processStereo(0.9f, -0.9f, delaySlot, bpm = 120, sidechainEnv = 0f)
        }
        // Switch to STUTTER with silent input -> must output silence, never stale delay buffer data
        val stutterSlot = listOf(FxSlot(id = "s1", type = FxType.STUTTER, mix = 1f, p1 = 0.8f, p2 = 0.5f, bypass = false))
        val loopLen = (sr * 60f / 120f * 0.125f).toInt() // 3000 samples
        var maxSilentLeak = 0f
        repeat(loopLen * 2 + 200) {
            fx.processStereo(0f, 0f, stutterSlot, bpm = 120, sidechainEnv = 0f)
            assertTrue("Stutter L non-finite", fx.outL.isFinite())
            assertTrue("Stutter R non-finite", fx.outR.isFinite())
            maxSilentLeak = maxOf(maxSilentLeak, abs(fx.outL), abs(fx.outR))
        }
        assertEquals("Stutter leaked stale delay buffer audio!", 0f, maxSilentLeak, 1e-6f)

        // Bypass resets capture; re-enable with constant tone 0.25f must capture and repeat 0.25f
        val bypassed = listOf(FxSlot(id = "s1", type = FxType.STUTTER, mix = 1f, p1 = 0.8f, p2 = 0.5f, bypass = true))
        fx.processStereo(0f, 0f, bypassed, bpm = 120, sidechainEnv = 0f)
        repeat(loopLen) {
            fx.processStereo(0.25f, -0.25f, stutterSlot, bpm = 120, sidechainEnv = 0f)
        }
        // During loop playback with 0f input, output must match captured 0.25f / -0.25f
        repeat(500) {
            fx.processStereo(0f, 0f, stutterSlot, bpm = 120, sidechainEnv = 0f)
            assertEquals(0.25f, fx.outL, 1e-4f)
            assertEquals(-0.25f, fx.outR, 1e-4f)
        }
    }

    @Test
    fun eq3_remainsFiniteAndBoundedAt22050HzAnd48000Hz() {
        for (sr in listOf(22050, 48000)) {
            val fx = BusFxChainProcessor(sr, maxSlots = 1)
            val eqSlot = listOf(FxSlot(id = "eq", type = FxType.EQ3, mix = 1f, p1 = 1f, p2 = 1f, bypass = false))
            var phase = 0f
            val inc = 1000f / sr
            for (i in 0 until sr / 4) {
                phase += inc
                if (phase >= 1f) phase -= 1f
                val sig = FastDsp.fastSin01(phase) * 0.8f
                fx.processStereo(sig, -sig, eqSlot, bpm = 120, sidechainEnv = 0f)
                assertTrue("EQ3 L non-finite at sr=$sr i=$i", fx.outL.isFinite())
                assertTrue("EQ3 R non-finite at sr=$sr i=$i", fx.outR.isFinite())
                assertTrue("EQ3 L runaway at sr=$sr: ${fx.outL}", abs(fx.outL) < 3f)
                assertTrue("EQ3 R runaway at sr=$sr: ${fx.outR}", abs(fx.outR) < 3f)
            }
        }
    }
}

