package com.example

import com.example.audio.AudioOutputRoute
import com.example.audio.AudioPerformanceTier
import com.example.audio.DeviceAudioProfiler
import com.example.audio.DeviceHardwareFacts
import com.example.audio.DrumSynthesizer
import com.example.audio.FastDsp
import com.example.fx.BusFxChainProcessor
import com.example.fx.FxSlot
import com.example.fx.FxType
import com.example.instruments.BassSynthDsp
import com.example.instruments.PolySynthDsp
import com.example.instruments.WaveType
import com.example.sequencer.DrumKitType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class AudioEngineRebuildTest {

    private fun fakeFacts(
        totalRamMb: Int,
        cpuCores: Int = 4,
        maxHeapMb: Int = 256,
        isLowRamDevice: Boolean = false,
        isEmulator: Boolean = false,
        minFloatBufferFrames: Int = 512,
        outputRoute: AudioOutputRoute = AudioOutputRoute.SPEAKER,
    ) = DeviceHardwareFacts(
        manufacturer = "Test",
        model = "Phone",
        device = "dev",
        hardware = "hw",
        sdkInt = 31,
        cpuCores = cpuCores,
        totalRamMb = totalRamMb,
        maxHeapMb = maxHeapMb,
        isLowRamDevice = isLowRamDevice,
        hasLowLatencyFeature = false,
        hasProAudioFeature = false,
        nativeSampleRate = 48000,
        nativeBurstFrames = 256,
        minFloatBufferFrames = minFloatBufferFrames,
        outputRoute = outputRoute,
        isEmulator = isEmulator,
    )

    @Test
    fun performanceTierDetection_targets2GbLowRamAndEmulatorCorrectly() {
        val phone2Gb = fakeFacts(totalRamMb = 2048, cpuCores = 4, maxHeapMb = 192)
        val profile2Gb = DeviceAudioProfiler.recommendProfile(phone2Gb)
        assertEquals(AudioPerformanceTier.ECO_2GB, profile2Gb.performanceTier)
        assertTrue("2 GB phone must prefer safe PCM16", profile2Gb.preferPcm16Fallback)
        assertTrue("2 GB phone must use compact buffers", profile2Gb.performanceTier.compactBuffers)
        assertEquals(16, profile2Gb.performanceTier.maxDrumVoices)

        val phoneLowRam = fakeFacts(totalRamMb = 4096, cpuCores = 8, isLowRamDevice = true)
        assertEquals(AudioPerformanceTier.ECO_2GB, DeviceAudioProfiler.detectPerformanceTier(phoneLowRam))

        val emulator = fakeFacts(totalRamMb = 6144, cpuCores = 8, isEmulator = true)
        val emuProfile = DeviceAudioProfiler.recommendProfile(emulator)
        assertEquals(AudioPerformanceTier.ECO_2GB, emuProfile.performanceTier)
        assertTrue("Emulator must prefer safe PCM16", emuProfile.preferPcm16Fallback)

        val midPhone = fakeFacts(totalRamMb = 4096, cpuCores = 6, maxHeapMb = 384)
        assertEquals(AudioPerformanceTier.BALANCED, DeviceAudioProfiler.detectPerformanceTier(midPhone))

        val flagship = fakeFacts(totalRamMb = 8192, cpuCores = 8, maxHeapMb = 512)
        assertEquals(AudioPerformanceTier.HIGH, DeviceAudioProfiler.detectPerformanceTier(flagship))
    }

    @Test
    fun fxChain_lazyBufferAllocationSavesMassiveRam() {
        val sr = 48000
        val fx = BusFxChainProcessor(sr, maxSlots = 4, compactBuffers = true)
        val nonTemporalSlots = listOf(
            FxSlot(id = "s1", type = FxType.EQ3, mix = 1f, p1 = 0.6f, p2 = 0.4f, bypass = false),
            FxSlot(id = "s2", type = FxType.COMPRESSOR, mix = 1f, p1 = 0.5f, p2 = 0.5f, bypass = false),
            FxSlot(id = "s3", type = FxType.SIDECHAIN, mix = 1f, p1 = 0.7f, p2 = 0.4f, bypass = false),
            FxSlot(id = "s4", type = FxType.DJ_FILTER, mix = 1f, p1 = 0.35f, p2 = 0.3f, bypass = false),
        )
        fx.prepareBlock(nonTemporalSlots, bpm = 124)
        for (i in 0 until 1024) {
            fx.processStereo(0.3f, -0.25f, nonTemporalSlots, bpm = 124, sidechainEnv = 0.5f)
        }
        assertEquals("Non-delay/reverb FX must allocate 0 buffer bytes", 0, fx.allocatedBufferBytes())

        // Enabling one DELAY allocates only that single slot's buffer
        val withDelay = listOf(
            FxSlot(id = "s1", type = FxType.DELAY, mix = 0.4f, p1 = 0.5f, p2 = 0.4f, bypass = false),
        )
        fx.prepareBlock(withDelay, bpm = 124)
        val delayBytes = fx.allocatedBufferBytes()
        assertTrue("DELAY should allocate compact buffer > 0 and < 400 KB, got $delayBytes", delayBytes in 1..400_000)

        // Switching back releases unused delay buffers
        fx.releaseUnusedBuffers(nonTemporalSlots)
        assertEquals("Releasing unused FX buffers must drop back to 0 bytes", 0, fx.allocatedBufferBytes())
    }

    @Test
    fun fxChain_all14EffectsSurviveExtremeParamsBypassAndNan() {
        val sr = 48000
        val fx = BusFxChainProcessor(sr, maxSlots = 4, compactBuffers = true)
        FxType.entries.forEach { fxType ->
            val slotActive = listOf(FxSlot(id = "t", type = fxType, mix = 1f, p1 = 0.99f, p2 = 0.95f, bypass = false))
            val slotLow = listOf(FxSlot(id = "t", type = fxType, mix = 1f, p1 = 0.01f, p2 = 0.05f, bypass = false))
            val slotBypass = listOf(FxSlot(id = "t", type = fxType, mix = 1f, p1 = 0.5f, p2 = 0.5f, bypass = true))
            fx.prepareBlock(slotActive, bpm = 128)
            for (i in 0 until 600) {
                val x = FastDsp.fastSin01(i * 0.011f) * 0.7f
                val active = when {
                    i in 200..220 -> slotBypass
                    i > 400 -> slotLow
                    else -> slotActive
                }
                fx.processStereo(if (i == 300) Float.NaN else x, if (i == 300) Float.NEGATIVE_INFINITY else -x, active, bpm = 128, sidechainEnv = 0.8f)
                assertTrue("${fxType.name} produced non-finite L at $i", fx.outL.isFinite())
                assertTrue("${fxType.name} produced non-finite R at $i", fx.outR.isFinite())
            }
            fx.releaseUnusedBuffers(emptyList())
        }
    }

    @Test
    fun fastDsp_denormalFlushDitherPcm16AndDcBlockerAreAccurate() {
        assertEquals(0f, FastDsp.flushDenormal(1e-20f), 0f)
        assertEquals(0f, FastDsp.flushDenormal(-1e-18f), 0f)
        assertEquals(0.001f, FastDsp.flushDenormal(0.001f), 0f)

        assertEquals(2f, FastDsp.fastRound(1.6f), 0f)
        assertEquals(-2f, FastDsp.fastRound(-1.6f), 0f)
        assertEquals(0f, FastDsp.fastRound(0.2f), 0f)

        assertEquals(0.toShort(), FastDsp.floatToPcm16Dithered(0f, 0f))
        assertEquals(32767.toShort(), FastDsp.floatToPcm16Dithered(1.5f, 1f))
        assertEquals((-32767).toShort(), FastDsp.floatToPcm16Dithered(-1.5f, -1f))
        assertEquals(0.toShort(), FastDsp.floatToPcm16Dithered(Float.NaN, 0f))

        val r48 = FastDsp.dcBlockerCoeff(48000, 18f)
        val r44 = FastDsp.dcBlockerCoeff(44100, 18f)
        assertTrue("DC coeff at 48 kHz should preserve 808 sub: $r48", r48 in 0.996f..0.999f)
        assertTrue("DC coeff at 44.1 kHz should preserve 808 sub: $r44", r44 in 0.996f..0.999f)
    }

    @Test
    fun drumSynthesizer_compactModeSavesRamAndAllKitsAreClean() {
        val sr = 48000
        var standardFloats = 0L
        var compactFloats = 0L
        DrumKitType.entries.forEach { kit ->
            val std = DrumSynthesizer.synthesizeKit(kit, sr, compact = false)
            val cmp = DrumSynthesizer.synthesizeKit(kit, sr, compact = true)
            assertEquals(32, std.size)
            assertEquals(32, cmp.size)
            for (padIdx in cmp.indices) {
                standardFloats += std[padIdx].size
                compactFloats += cmp[padIdx].size
                val buf = cmp[padIdx]
                var peak = 0f
                var sum = 0.0
                for (s in buf) {
                    assertTrue("${kit.name} pad $padIdx non-finite", s.isFinite())
                    assertTrue("${kit.name} pad $padIdx out of bounds: $s", s in -1f..1f)
                    val a = abs(s)
                    if (a > peak) peak = a
                    sum += s
                }
                val dc = abs(sum / buf.size)
                assertTrue("${kit.name} pad $padIdx DC offset too high: $dc", dc < 0.02)
                assertTrue("${kit.name} pad $padIdx peak headroom exceeded: $peak", peak <= 0.92f)
                assertTrue("${kit.name} pad $padIdx end click risk: ${abs(buf.last())}", abs(buf.last()) < 0.01f)
            }
        }
        assertTrue(
            "Compact mode should reduce drum kit RAM meaningfully ($compactFloats vs $standardFloats)",
            compactFloats < standardFloats * 0.90,
        )
    }

    @Test
    fun ecoModeSynths_capVoicesKeepCleanHeadroomAndStayFast() {
        val sr = 48000
        val bass = BassSynthDsp(sr).apply {
            ecoMode = true
            wave = WaveType.SAW
            resonance = 0.85f
            drive = 0.6f
        }
        val poly = PolySynthDsp(sr).apply {
            ecoMode = true
            maxVoicesCap = 6
            unisonVoices = 3 // must internally cap to 2 in ecoMode
            osc1Wave = WaveType.SAW
            osc2Wave = WaveType.SQUARE
            resonance = 0.7f
        }
        val fx = BusFxChainProcessor(sr, maxSlots = 4, compactBuffers = true)
        val slots = listOf(
            FxSlot(id = "e1", type = FxType.EQ3, mix = 1f, p1 = 0.55f, p2 = 0.45f, bypass = false),
            FxSlot(id = "e2", type = FxType.COMPRESSOR, mix = 0.8f, p1 = 0.45f, p2 = 0.5f, bypass = false),
            FxSlot(id = "e3", type = FxType.DJ_FILTER, mix = 0.7f, p1 = 0.38f, p2 = 0.35f, bypass = false),
            FxSlot(id = "e4", type = FxType.SIDECHAIN, mix = 1f, p1 = 0.6f, p2 = 0.4f, bypass = false),
        )
        fx.prepareBlock(slots, bpm = 126)

        listOf(57, 60, 64, 67, 71, 74, 76, 79).forEach { n ->
            poly.noteOn(n, 0f, 0.85f, gateSamples = (sr * 2).toLong())
        }
        assertTrue("Eco mode poly synth must cap voices at <= 6, got ${poly.activeVoiceCount()}", poly.activeVoiceCount() <= 6)
        bass.noteOn(36, 0f, 0.9f, accent = true, slide = false, gateSamples = (sr * 2).toLong())

        val totalFrames = sr * 2
        val t0 = System.nanoTime()
        var peak = 0f
        for (i in 0 until totalFrames) {
            if (i % 6000 == 0 && i > 0) {
                bass.noteOn(36 + ((i / 6000) % 7), 0f, 0.85f, accent = (i % 12000 == 0), slide = true, gateSamples = 5800L)
            }
            val b = bass.processSample() * 0.6f
            val p = poly.processSample() * 0.6f
            fx.processStereo(b + p, b + p, slots, bpm = 126, sidechainEnv = 0.3f)
            val l = FastDsp.softLimit(fx.outL)
            val r = FastDsp.softLimit(fx.outR)
            assertTrue("Non-finite L at $i", l.isFinite())
            assertTrue("Non-finite R at $i", r.isFinite())
            peak = maxOf(peak, abs(l), abs(r))
        }
        val elapsedNs = System.nanoTime() - t0
        val audioNs = (totalFrames.toDouble() / sr.toDouble()) * 1_000_000_000.0
        val loadPct = (elapsedNs / audioNs) * 100.0
        assertTrue("Signal must be audible: peak=$peak", peak > 0.1f)
        assertTrue("Signal must stay strictly limited <= 0.996: peak=$peak", peak <= 0.996f)
        assertTrue("Eco mode DSP load should be very fast (< 35%), got ${"%.2f".format(loadPct)}%", loadPct < 35.0)
    }

    @Test
    fun snapBufferFrames_clampsAndAlignsTo64SampleSteps() {
        assertEquals(128, com.example.audio.AudioTrackEngine.snapBufferFrames(0))
        assertEquals(128, com.example.audio.AudioTrackEngine.snapBufferFrames(64))
        assertEquals(128, com.example.audio.AudioTrackEngine.snapBufferFrames(-512))
        assertEquals(1024, com.example.audio.AudioTrackEngine.snapBufferFrames(2048))
        assertEquals(1024, com.example.audio.AudioTrackEngine.snapBufferFrames(1025))

        listOf(128, 256, 512, 768, 1024).forEach { preset ->
            assertEquals(preset, com.example.audio.AudioTrackEngine.snapBufferFrames(preset))
        }

        assertEquals(128, com.example.audio.AudioTrackEngine.snapBufferFrames(150))
        assertEquals(192, com.example.audio.AudioTrackEngine.snapBufferFrames(170))
        assertEquals(512, com.example.audio.AudioTrackEngine.snapBufferFrames(500))
        assertEquals(1024, com.example.audio.AudioTrackEngine.snapBufferFrames(1000))
    }

    @Test
    fun bufferLoadCalculations_handleNormalWrapJitterAndBounds() {
        // Cas nominal : 450 frames en attente sur un tampon de 512 frames (~87.9 %)
        val queued = com.example.audio.AudioTrackEngine.computeQueuedFrames(10_000L, 9_550L, 512)
        assertEquals(450L, queued)
        assertEquals(87.89f, com.example.audio.AudioTrackEngine.computeBufferLoadPercent(queued, 512), 0.05f)

        // Légère avance HAL (jitter négatif faible) : ramené à 0 plutôt qu'à ~2^32
        assertEquals(0L, com.example.audio.AudioTrackEngine.computeQueuedFrames(10_000L, 10_016L, 512))

        // Débordement 32 bits (wrap-around après ~24 h à 48 kHz)
        val wrappedQueued = com.example.audio.AudioTrackEngine.computeQueuedFrames(0x1_0000_0078L, 0xFFFF_FEF0L, 512)
        assertEquals(392L, wrappedQueued)

        // Bornes de sécurité
        assertEquals(0L, com.example.audio.AudioTrackEngine.computeQueuedFrames(0L, 0L, 512))
        assertEquals(0L, com.example.audio.AudioTrackEngine.computeQueuedFrames(500L, 0L, 0))
        assertEquals(512L, com.example.audio.AudioTrackEngine.computeQueuedFrames(2_000L, 1_000L, 512))
        assertEquals(0f, com.example.audio.AudioTrackEngine.computeBufferLoadPercent(100L, 0), 0f)
        assertEquals(100f, com.example.audio.AudioTrackEngine.computeBufferLoadPercent(1024L, 512), 0f)
        assertEquals(0f, com.example.audio.AudioTrackEngine.computeBufferLoadPercent(-10L, 512), 0f)
    }
}
