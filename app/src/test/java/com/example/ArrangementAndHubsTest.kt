package com.example

import com.example.data.StudioStateCodec
import com.example.export.ExportScope
import com.example.export.ProjectJsonCodec
import com.example.export.WavBitDepth
import com.example.export.WavEncoder
import com.example.instruments.BassPattern
import com.example.instruments.BassStep
import com.example.instruments.SynthPattern
import com.example.instruments.SynthStep
import com.example.instruments.resizedWithTile
import com.example.instruments.synthChordProgressions
import com.example.sequencer.ArrangementPreset
import com.example.sequencer.MAX_STEPS
import com.example.sequencer.PatternData
import com.example.sequencer.ProjectState
import com.example.sequencer.SongEntry
import com.example.sequencer.SongStem
import com.example.sequencer.SongTimelinePlanner
import com.example.sequencer.StepData
import com.example.sequencer.TrackData
import com.example.ui.StudioDestination
import com.example.ui.StudioHub
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ArrangementAndHubsTest {

    @Test
    fun studioHubs_coverAllDestinationsUniquely() {
        assertEquals(5, StudioHub.entries.size)
        val mapped = StudioHub.entries.flatMap { it.destinations }
        assertEquals(StudioDestination.entries.size, mapped.size)
        assertEquals(StudioDestination.entries.toSet(), mapped.toSet())
        StudioDestination.entries.forEach { dest ->
            val hub = StudioHub.hubFor(dest)
            assertTrue(dest in hub.destinations)
        }
    }

    @Test
    fun patterns_resize32And64_tilesMusically() {
        val baseSteps = MutableList(MAX_STEPS) { idx ->
            StepData(index = idx, active = idx == 0 || idx == 4 || idx == 12, velocity = 0.9f)
        }
        val baseTrack = TrackData(padIndex = 0, lengthSteps = 16, steps = baseSteps)
        val pat16 = PatternData(id = "p1", name = "Pattern 1", orderIndex = 0, lengthSteps = 16, tracks = listOf(baseTrack))

        val pat32 = SongTimelinePlanner.resizePatternWithTile(pat16, 32)
        assertEquals(32, pat32.safeLength)
        assertEquals(32, pat32.track(0).safeLength)
        assertTrue(pat32.track(0).stepAt(16).active)
        assertTrue(pat32.track(0).stepAt(20).active)
        assertTrue(pat32.track(0).stepAt(28).active)

        val pat64 = SongTimelinePlanner.resizePatternWithTile(pat32, 64)
        assertEquals(64, pat64.safeLength)
        assertEquals(64, pat64.track(0).safeLength)
        assertTrue(pat64.track(0).stepAt(32).active)
        assertTrue(pat64.track(0).stepAt(48).active)

        val bassSteps = MutableList(MAX_STEPS) { idx ->
            BassStep(index = idx, active = idx == 0 || idx == 8, midiNote = if (idx == 8) 43 else 36)
        }
        val bass64 = BassPattern(lengthSteps = 16, steps = bassSteps).resizedWithTile(64)
        assertEquals(64, bass64.safeLength)
        assertEquals(36, bass64.stepAt(16).midiNote)
        assertEquals(43, bass64.stepAt(40).midiNote)
        assertTrue(bass64.stepAt(48).active)

        val prog = synthChordProgressions.first()
        val synth32 = prog.toPattern(32)
        assertEquals(32, synth32.safeLength)
        assertTrue(synth32.stepAt(0).active)
        assertTrue(synth32.stepAt(16).active)
        assertEquals(synth32.stepAt(4).chordDegree, synth32.stepAt(20).chordDegree)

        val synthSteps = MutableList(MAX_STEPS) { idx ->
            SynthStep(index = idx, active = idx == 0, chordDegree = 4)
        }
        val synth64 = SynthPattern(lengthSteps = 16, steps = synthSteps).resizedWithTile(64)
        assertEquals(64, synth64.safeLength)
        assertTrue(synth64.stepAt(16).active)
        assertTrue(synth64.stepAt(48).active)
        assertEquals(4, synth64.stepAt(32).chordDegree)
    }

    @Test
    fun arrangerStemMutes_andProgressive64_persistAndRenderCorrectly() {
        val pat32 = PatternData(id = "p32", name = "Pattern 1", orderIndex = 0, lengthSteps = 32)
        val pat64 = PatternData(id = "p64", name = "Drop", orderIndex = 1, lengthSteps = 64)
        val chain = SongTimelinePlanner.buildPresetArrangement(
            preset = ArrangementPreset.PROGRESSIVE_64,
            patterns = listOf(pat32, pat64),
            activePatternId = "p32",
        )
        assertTrue(chain.size >= 4)
        assertTrue(SongTimelinePlanner.totalSteps(chain, listOf(pat32, pat64)) >= 128)

        val firstId = chain.first().id
        assertTrue(chain.first().muteDrums)
        assertTrue(chain.first().muteBass)
        assertFalse(chain.first().muteSynth)
        val toggled = SongTimelinePlanner.toggleStemMute(chain, firstId, SongStem.SYNTH)
        assertTrue(toggled.first().muteSynth)

        val project = ProjectState(
            id = "proj_arr",
            name = "Test Arr",
            patterns = listOf(pat32, pat64),
            activePatternId = "p32",
            songMode = true,
            songChain = toggled,
        )

        // StudioStateCodec preserves stem mutes in bundle JSON
        val bundleJson = StudioStateCodec.encode(project)
        val decodedBundle = StudioStateCodec.decode(bundleJson)
        val mutesMap = decodedBundle.songSectionMutes.associateBy { it.entryId }
        assertTrue(mutesMap[firstId]?.muteBass == true)
        assertTrue(mutesMap[firstId]?.muteSynth == true)

        // ProjectJsonCodec round-trips SongEntry stem mutes directly
        val projectJson = ProjectJsonCodec.encode(project)
        val decodedProject = ProjectJsonCodec.decode(projectJson).getOrThrow()
        assertTrue(decodedProject.songChain.first().muteBass)
        assertTrue(decodedProject.songChain.first().muteSynth)

        // Full song WAV render handles muted stems and 32/64 step sections cleanly
        val bassHit = MutableList(MAX_STEPS) { idx ->
            BassStep(index = idx, active = idx % 4 == 0, midiNote = 36, velocity = 0.9f)
        }
        val mutedBassProject = project.copy(
            bassPattern = BassPattern(lengthSteps = 16, steps = bassHit),
            songChain = listOf(
                SongEntry(id = "s1", patternId = "p32", orderIndex = 0, repeats = 1, muteDrums = true, muteBass = true, muteSynth = true),
            ),
        )
        val out = ByteArrayOutputStream()
        WavEncoder.renderProjectToWav(
            project = mutedBassProject,
            output = out,
            sampleRate = 44100,
            bitDepth = WavBitDepth.PCM_16,
            scope = ExportScope.FULL_SONG,
        )
        val bytes = out.toByteArray()
        assertTrue("WAV output should contain valid PCM payload for 32-step section", bytes.size > 44 + 44100)
    }
}
