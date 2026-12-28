package com.example

import com.example.ai.AiAction
import com.example.ai.AiActionValidator
import com.example.ai.MasteringProfile
import com.example.ai.TrackAiLock
import com.example.ai.targetTrackLock
import com.example.export.ExportScope
import com.example.export.ExportStem
import com.example.export.WavBitDepth
import com.example.export.WavEncoder
import com.example.fx.FxType
import com.example.fx.MixerBus
import com.example.sequencer.ArrangementPreset
import com.example.sequencer.DrumKitType
import com.example.sequencer.PatternData
import com.example.sequencer.ProjectState
import com.example.sequencer.SongEntry
import com.example.sequencer.SongSectionType
import com.example.sequencer.SongTimelinePlanner
import com.example.ui.components.EqCurveMath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.ZipInputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PulseForgePhase458Test {

    @Test
    fun trackAiLock_parseEncodeRoundTripAndActionMapping() {
        val initial = setOf(TrackAiLock.MIXER, TrackAiLock.DRUMS)
        val encoded = TrackAiLock.encodeSet(initial)
        assertEquals("drums,mixer", encoded)
        assertEquals(initial, TrackAiLock.parseSet(encoded))
        assertTrue(TrackAiLock.parseSet("").isEmpty())
        assertEquals(setOf(TrackAiLock.BASS), TrackAiLock.parseSet("bass,unknown, BASS "))

        assertEquals(TrackAiLock.DRUMS, AiAction.SetKit(DrumKitType.TR_808).targetTrackLock())
        assertEquals(TrackAiLock.BASS, AiAction.SetBassStep(0, true, 36, accent = false, slide = false, velocity = 0.8f).targetTrackLock())
        assertEquals(TrackAiLock.SYNTH, AiAction.SetSynthStep(0, true, 0, true, 0.7f).targetTrackLock())
        assertEquals(TrackAiLock.MIXER, AiAction.SetMasteringProfile(MasteringProfile.PUNCHY_CLUB).targetTrackLock())
        assertEquals(TrackAiLock.BASS, AiAction.SetFxBypass(MixerBus.BASS, FxType.EQ3, true).targetTrackLock())
        assertEquals(TrackAiLock.MIXER, AiAction.SetFxBypass(MixerBus.MASTER, FxType.COMPRESSOR, false).targetTrackLock())
        assertEquals(TrackAiLock.SYNTH, AiAction.SetParameter("synth.cutoff", 0.5f, "Cutoff").targetTrackLock())
        assertEquals(TrackAiLock.BASS, AiAction.SetParameter("bass.drive", 0.4f, "Drive").targetTrackLock())
        assertNull(AiAction.SetTempo(128).targetTrackLock())
        assertNull(AiAction.SetSwing(56).targetTrackLock())
    }

    @Test
    fun aiActionValidator_filterByLockedTracks_protectsManualTracksOnly() {
        val actions = listOf(
            AiAction.SetTempo(132),
            AiAction.SetKit(DrumKitType.TR_909),
            AiAction.SetBassStep(0, true, 36, accent = true, slide = false, velocity = 0.9f),
            AiAction.SetSynthStep(4, true, 2, false, 0.8f),
            AiAction.SetMasteringProfile(MasteringProfile.RADIO_LOUD),
            AiAction.SetFxBypass(MixerBus.DRUMS, FxType.EQ3, false),
        )
        val (allowed, skipped) = AiActionValidator.filterByLockedTracks(
            actions = actions,
            lockedTracks = setOf(TrackAiLock.DRUMS, TrackAiLock.MIXER),
        )
        assertEquals(3, skipped)
        assertEquals(3, allowed.size)
        assertTrue(allowed.any { it is AiAction.SetTempo })
        assertTrue(allowed.any { it is AiAction.SetBassStep })
        assertTrue(allowed.any { it is AiAction.SetSynthStep })
    }

    @Test
    fun songTimelinePlanner_supportsMoveDuplicateCycleDurationAndPresets() {
        val p1 = PatternData(id = "p1", name = "Intro", orderIndex = 0, lengthSteps = 16)
        val p2 = PatternData(id = "p2", name = "Drop", orderIndex = 1, lengthSteps = 16)
        val p3 = PatternData(id = "p3", name = "Break", orderIndex = 2, lengthSteps = 16)
        val patterns = listOf(p1, p2, p3)

        assertEquals(SongSectionType.INTRO, SongSectionType.inferFromPatternName("Intro douce"))
        assertEquals(SongSectionType.DROP, SongSectionType.inferFromPatternName("Drop Principal"))
        assertEquals(SongSectionType.BREAK, SongSectionType.inferFromPatternName("Pont / Break"))

        val base = listOf(
            SongEntry("e1", "p1", 0, 2),
            SongEntry("e2", "p2", 1, 4),
            SongEntry("e3", "p3", 2, 2),
        )
        val moved = SongTimelinePlanner.moveEntry(base, 0, 2)
        assertEquals(listOf("e2", "e3", "e1"), moved.map { it.id })
        assertEquals(listOf(0, 1, 2), moved.map { it.orderIndex })

        val duplicated = SongTimelinePlanner.duplicateEntry(base, "e2")
        assertEquals(4, duplicated.size)
        assertEquals("p2", duplicated[2].patternId)
        assertEquals(listOf(0, 1, 2, 3), duplicated.map { it.orderIndex })

        assertEquals(2, SongTimelinePlanner.cycleRepeats(1))
        assertEquals(4, SongTimelinePlanner.cycleRepeats(2))
        assertEquals(8, SongTimelinePlanner.cycleRepeats(4))
        assertEquals(1, SongTimelinePlanner.cycleRepeats(8))

        assertEquals(8, SongTimelinePlanner.totalBars(base))
        // 8 mesures de 4 temps à 120 BPM = 16 secondes
        assertEquals(16f, SongTimelinePlanner.estimateDurationSeconds(base, patterns, 120), 0.05f)

        val radio = SongTimelinePlanner.buildPresetArrangement(ArrangementPreset.RADIO_STRUCTURE, patterns, "p1")
        val club = SongTimelinePlanner.buildPresetArrangement(ArrangementPreset.CLUB_DROP, patterns, "p1")
        val live = SongTimelinePlanner.buildPresetArrangement(ArrangementPreset.MINIMAL_LIVE, patterns, "p1")
        assertEquals(6, radio.size)
        assertEquals(6, club.size)
        assertEquals(4, live.size)
        assertTrue(SongTimelinePlanner.totalBars(club) >= 16)
    }

    @Test
    fun wavEncoder_renderStemsZip_containsFourValidRiffWavFiles() {
        val pat = PatternData(id = "p_test", name = "Couplet", orderIndex = 0, lengthSteps = 16)
        val project = ProjectState(
            id = "proj_zip",
            name = "Test Session",
            bpm = 128,
            patterns = listOf(pat),
            activePatternId = pat.id,
        )
        val out = ByteArrayOutputStream()
        val (uncompressedBytes, durationSec) = WavEncoder.renderStemsZip(
            project = project,
            output = out,
            baseName = "Test Session",
            sampleRate = 11025,
            bitDepth = WavBitDepth.PCM_16,
            scope = ExportScope.ACTIVE_PATTERN,
            repeatCount = 1,
        )
        assertTrue(uncompressedBytes > 44L * 4)
        assertTrue(durationSec > 0.5f)

        val found = mutableMapOf<String, String>()
        ZipInputStream(ByteArrayInputStream(out.toByteArray())).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                val head = ByteArray(4)
                val read = zis.read(head)
                assertEquals(4, read)
                found[entry.name] = String(head, Charsets.US_ASCII)
                zis.closeEntry()
                entry = zis.nextEntry
            }
        }
        assertEquals(ExportStem.entries.size, found.size)
        ExportStem.entries.forEach { stem ->
            val key = "test_session_${stem.id}.wav"
            assertEquals("Expected valid RIFF header for $key", "RIFF", found[key])
        }
    }

    @Test
    fun eqCurveMath_isNeutralAtHalfAndStrictlyBounded() {
        val neutral = EqCurveMath.sampleResponseDb(0.5f, 0.5f, 0.5f, 0.5f)
        assertEquals(0f, neutral, 0.001f)
        assertEquals("+0.0 dB", EqCurveMath.dbLabel(0.5f))

        val extremeLow = EqCurveMath.sampleResponseDb(0.0f, 1.0f, 1.0f, 1.0f)
        val extremeNeg = EqCurveMath.sampleResponseDb(0.5f, 0.0f, 0.0f, 0.0f)
        assertTrue(extremeLow.isFinite() && extremeLow in -12f..12f)
        assertTrue(extremeNeg.isFinite() && extremeNeg in -12f..12f)
        assertTrue(extremeLow > 5f)
        assertTrue(extremeNeg < -5f)
    }
}
