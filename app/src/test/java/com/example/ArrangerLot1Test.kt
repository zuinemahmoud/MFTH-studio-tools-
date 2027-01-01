package com.example

import com.example.arranger.ARRANGER_SCHEMA_VERSION
import com.example.arranger.AddBlockCommand
import com.example.arranger.AddSectionCommand
import com.example.arranger.ArrangerBlock
import com.example.arranger.ArrangerBlockContent
import com.example.arranger.ArrangerClock
import com.example.arranger.ArrangerCodec
import com.example.arranger.ArrangerCommandExecutor
import com.example.arranger.ArrangerLoopRegion
import com.example.arranger.ArrangerMidiNote
import com.example.arranger.ArrangerRecoveryStore
import com.example.arranger.ArrangerRuntimeSnapshot
import com.example.arranger.ArrangerSection
import com.example.arranger.ArrangerSectionType
import com.example.arranger.ArrangerTrackType
import com.example.arranger.ArrangerTransportClock
import com.example.arranger.ArrangementState
import com.example.arranger.MusicalKey
import com.example.arranger.SetLoopRegionCommand
import com.example.arranger.SetMusicalKeyCommand
import com.example.arranger.ToggleBlockMuteCommand
import com.example.arranger.effectiveArrangement
import com.example.export.ExportScope
import com.example.export.ExportStem
import com.example.export.ProjectJsonCodec
import com.example.export.WavBitDepth
import com.example.export.WavEncoder
import com.example.music.MusicalScale
import com.example.sequencer.DrumKitType
import com.example.sequencer.ProjectState
import com.example.sequencer.SequencerMath
import com.example.sequencer.SongEntry
import com.example.sequencer.TimeSignature
import com.example.sequencer.UndoRedoManager
import com.example.sequencer.defaultPadsForKit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.ByteArrayOutputStream
import java.nio.file.Files
import kotlin.math.roundToLong

@RunWith(RobolectricTestRunner::class)
class ArrangerLot1Test {

    @Test
    fun barStarts_hitExactSampleWithZeroCumulativeDrift_overThreeMinutes() {
        val configs = listOf(
            Triple(48000, 120, 96), // 3:12 min exact integer
            Triple(44100, 128, 100), // 3:07.5 min fractional samples/beat
            Triple(44100, 137, 108), // 3:09 min odd prime BPM (worst case drift)
            Triple(48000, 137, 108), // 3:09 min 48 kHz + odd prime BPM
        )
        val timeSig = TimeSignature(4, 4, false)

        configs.forEach { (sampleRate, bpm, totalBars) ->
            val clock = ArrangerTransportClock()
            clock.configure(
                sampleRate = sampleRate,
                bpm = bpm,
                timeSignature = timeSig,
                totalBars = totalBars,
                loopEnabled = false,
                loopStartBar = 0,
                loopEndBar = totalBars,
            )
            clock.reset()

            val expectedSamplesPerBar = sampleRate.toDouble() * 60.0 * timeSig.safeNumerator.toDouble() / bpm.toDouble()
            val expectedTotalFrames = (totalBars.toDouble() * expectedSamplesPerBar).roundToLong()
            assertEquals("Total song frames mismatch for $sampleRate Hz / $bpm BPM", expectedTotalFrames, clock.totalSongFrames)

            val observedBarStarts = mutableListOf<Long>()
            var frame = 0L
            var ended = false
            while (frame <= expectedTotalFrames + 16L) {
                val flags = clock.processCurrentSampleAndAdvance()
                if ((flags and ArrangerTransportClock.FLAG_SONG_ENDED) != 0) {
                    ended = true
                    break
                }
                if ((flags and ArrangerTransportClock.FLAG_BAR_START) != 0) {
                    observedBarStarts.add(frame)
                }
                frame++
            }

            assertTrue("Song did not end at $sampleRate Hz / $bpm BPM", ended)
            assertEquals("Song end frame drifted at $sampleRate Hz / $bpm BPM", expectedTotalFrames, frame)
            assertEquals("Wrong bar count at $sampleRate Hz / $bpm BPM", totalBars, observedBarStarts.size)

            observedBarStarts.forEachIndexed { barIdx, actualFrame ->
                val expectedFrame = (barIdx.toDouble() * expectedSamplesPerBar).roundToLong()
                assertEquals(
                    "Bar $barIdx drifted at $sampleRate Hz / $bpm BPM",
                    expectedFrame,
                    actualFrame,
                )
            }
        }
    }

    @Test
    fun loopRegion_wrapsAtExactSampleBoundaryAcrossMultiplePasses() {
        val sampleRate = 48000
        val bpm = 120
        val timeSig = TimeSignature(4, 4, false)
        val clock = ArrangerTransportClock()
        clock.configure(
            sampleRate = sampleRate,
            bpm = bpm,
            timeSignature = timeSig,
            totalBars = 12,
            loopEnabled = true,
            loopStartBar = 4,
            loopEndBar = 6,
        )
        clock.seekToBar(4)

        val expectedStartFrame = ArrangerClock.sampleIndexForBar(4, sampleRate, bpm, timeSig)
        val expectedLoopLen = ArrangerClock.sampleIndexForBar(6, sampleRate, bpm, timeSig) - expectedStartFrame
        assertEquals(expectedStartFrame, clock.songSampleFrame)

        var wraps = 0
        var samplesSinceLastWrap = 0L
        repeat((expectedLoopLen * 3L + 10L).toInt()) {
            val flags = clock.processCurrentSampleAndAdvance()
            if ((flags and ArrangerTransportClock.FLAG_LOOP_WRAPPED) != 0) {
                assertEquals("Loop wrapped at wrong sample", expectedLoopLen, samplesSinceLastWrap)
                wraps++
                samplesSinceLastWrap = 1L
            } else {
                samplesSinceLastWrap++
            }
        }
        assertEquals(3, wraps)
    }

    @Test
    fun seekToBar_resolvesExactSampleAndRuntimeSectionMutes() {
        val pat1 = SequencerMath.createStarterPattern("pat_1", "Intro")
        val pat2 = SequencerMath.createStarterPattern("pat_2", "Refrain")
        val project = ProjectState(
            id = "proj_seek",
            name = "Test Seek",
            bpm = 125,
            kitType = DrumKitType.TR_808,
            pads = defaultPadsForKit(DrumKitType.TR_808),
            patterns = listOf(pat1, pat2),
            activePatternId = pat1.id,
            songChain = listOf(
                SongEntry("sec_intro", pat1.id, orderIndex = 0, repeats = 4, muteDrums = false, muteBass = true, muteSynth = false),
                SongEntry("sec_chorus", pat2.id, orderIndex = 1, repeats = 8, muteDrums = false, muteBass = false, muteSynth = false),
            ),
            songMode = true,
        )

        val snapshot = ArrangerRuntimeSnapshot.compile(project)
        assertEquals(12, snapshot.totalBars)
        assertTrue(snapshot.barMuteBass[0])
        assertFalse(snapshot.barMuteBass[4])
        assertEquals("pat_1", snapshot.patterns[snapshot.barPatternIndex[0]].patternId)
        assertEquals("pat_2", snapshot.patterns[snapshot.barPatternIndex[4]].patternId)

        val clock = ArrangerTransportClock()
        clock.configure(48000, 125, snapshot.timeSignature, snapshot.totalBars, false, 0, snapshot.totalBars)
        clock.seekToBar(6)
        assertEquals(6, clock.currentBarIndex)
        assertEquals(
            ArrangerClock.sampleIndexForBar(6, 48000, 125, snapshot.timeSignature),
            clock.songSampleFrame,
        )
        val flags = clock.processCurrentSampleAndAdvance()
        assertTrue((flags and ArrangerTransportClock.FLAG_BAR_START) != 0)
        assertTrue((flags and ArrangerTransportClock.FLAG_STEP_TRIGGERED) != 0)
    }

    @Test
    fun legacyMigration_andVersionedJsonRoundTrip_preserveAllBlockTypes() {
        val pat = SequencerMath.createStarterPattern("pat_a", "Couplet A")
        val legacyProject = ProjectState(
            id = "proj_v1",
            name = "Morceau Legacy",
            bpm = 122,
            patterns = listOf(pat),
            activePatternId = pat.id,
            songChain = listOf(
                SongEntry("s1", pat.id, orderIndex = 0, repeats = 2, muteDrums = false, muteBass = true, muteSynth = false),
                SongEntry("s2", pat.id, orderIndex = 1, repeats = 4, muteDrums = false, muteBass = false, muteSynth = false),
            ),
            songMode = true,
        )

        val migrated = legacyProject.effectiveArrangement()
        assertEquals(ARRANGER_SCHEMA_VERSION, migrated.schemaVersion)
        assertEquals(2, migrated.sections.size)
        assertEquals(6, migrated.totalBars(minimumBars = 1))
        assertTrue(ArrangementState.TRACK_ID_BASS in migrated.sections[0].mutedTrackIds)

        val enriched = migrated.copy(
            blocks = migrated.blocks + listOf(
                ArrangerBlock(
                    id = "blk_midi_1",
                    trackId = ArrangementState.TRACK_ID_SYNTH,
                    startStep = 0,
                    lengthSteps = 16,
                    content = ArrangerBlockContent.MidiBlock(
                        notes = listOf(ArrangerMidiNote(60, 0, 4, 0.9f)),
                        targetTrackType = ArrangerTrackType.SYNTH,
                    ),
                ),
                ArrangerBlock(
                    id = "blk_audio_1",
                    trackId = ArrangementState.TRACK_ID_VOCAL_AUDIO,
                    startStep = 16,
                    lengthSteps = 32,
                    content = ArrangerBlockContent.AudioBlock(
                        sampleId = "vox_take_1",
                        trimStart = 0.05f,
                        trimEnd = 0.95f,
                        sourceBpm = 122,
                        durationMs = 3934L,
                    ),
                ),
            ),
            loopRegion = ArrangerLoopRegion(enabled = true, startBar = 2, endBar = 6),
        )

        val encoded = ArrangerCodec.encode(enriched)
        val decoded = ArrangerCodec.decode(encoded)
        assertNotNull(decoded)
        assertEquals(enriched.schemaVersion, decoded!!.schemaVersion)
        assertEquals(enriched.loopRegion, decoded.loopRegion)
        assertEquals(enriched.blocks.size, decoded.blocks.size)
        assertTrue(decoded.blocks.any { it.content is ArrangerBlockContent.MidiBlock })
        assertTrue(decoded.blocks.any { it.content is ArrangerBlockContent.AudioBlock })

        val projectWithArr = legacyProject.copy(arrangement = decoded)
        val projectJson = ProjectJsonCodec.encode(projectWithArr)
        val projectDecoded = ProjectJsonCodec.decode(projectJson).getOrThrow()
        assertNotNull(projectDecoded.arrangement)
        assertEquals(decoded.loopRegion, projectDecoded.arrangement!!.loopRegion)
        assertEquals(decoded.blocks.size, projectDecoded.arrangement.blocks.size)
    }

    @Test
    fun recoveryStore_tracksDirtyFlagAndClearsCleanly() {
        val tempDir = Files.createTempDirectory("arranger_recovery_test").toFile()
        try {
            val store = ArrangerRecoveryStore(tempDir)
            assertFalse(store.hasPendingRecovery())
            assertNull(store.loadPendingCheckpoint())

            val saved = store.saveCheckpoint(
                projectId = "p1",
                projectName = "Session Test",
                projectJson = """{"format":"pulseforge_project","version":2}""",
                savedAtMs = 123456L,
                markDirty = true,
            )
            assertTrue(saved)
            assertTrue(store.hasPendingRecovery())

            val loaded = store.loadPendingCheckpoint()
            assertNotNull(loaded)
            assertEquals("p1", loaded!!.projectId)
            assertEquals("Session Test", loaded.projectName)
            assertEquals(123456L, loaded.savedAtMs)

            // Sauvegarde propre Room -> flag dirty retiré
            store.markClean()
            assertFalse(store.hasPendingRecovery())
            assertNull(store.loadPendingCheckpoint())

            store.clearCheckpoint()
            assertFalse(tempDir.listFiles().orEmpty().any { it.name.contains("recovery_checkpoint") })
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun commands_supportUndoRedoWithoutMutatingOriginalPatterns() {
        val originalPattern = SequencerMath.createStarterPattern("pat_orig", "Loop Batterie")
        val initialProject = ProjectState(
            id = "proj_cmd",
            name = "Command Test",
            patterns = listOf(originalPattern),
            activePatternId = originalPattern.id,
        )
        val undoRedo = UndoRedoManager()

        var state = initialProject
        state = ArrangerCommandExecutor.execute(
            state,
            AddSectionCommand(ArrangerSection("sec_1", "Intro", ArrangerSectionType.INTRO, startBar = 0, lengthBars = 4)),
            undoRedo,
        )
        state = ArrangerCommandExecutor.execute(
            state,
            AddBlockCommand(
                ArrangerBlock(
                    id = "blk_1",
                    trackId = ArrangementState.TRACK_ID_DRUMS,
                    startStep = 0,
                    lengthSteps = 64,
                    content = ArrangerBlockContent.PatternBlock(patternId = originalPattern.id),
                ),
            ),
            undoRedo,
        )
        state = ArrangerCommandExecutor.execute(state, ToggleBlockMuteCommand("blk_1"), undoRedo)
        state = ArrangerCommandExecutor.execute(state, SetMusicalKeyCommand(MusicalKey(9, MusicalScale.MINOR)), undoRedo)
        state = ArrangerCommandExecutor.execute(state, SetLoopRegionCommand(ArrangerLoopRegion(true, 0, 4)), undoRedo)

        assertTrue(state.arrangement!!.blocks.first { it.id == "blk_1" }.muted)
        assertTrue(state.arrangement.loopRegion.enabled)
        assertEquals(9, state.arrangement.key.safeRootNote)
        // Pattern d'origine intact et non muté
        assertEquals(originalPattern, state.patterns.first())

        // Undo x5 revient à l'état initial
        repeat(5) {
            state = undoRedo.undo(state)!!.first
        }
        assertEquals(initialProject, state)
        assertEquals(originalPattern, state.patterns.first())
    }

    @Test
    fun wavEncoder_fullSongFrameCountMatchesArrangerClockWithoutDrift() {
        val pat = SequencerMath.createStarterPattern("pat_wav", "Loop")
        val project = ProjectState(
            id = "proj_wav",
            name = "WAV Drift Test",
            bpm = 137,
            patterns = listOf(pat),
            activePatternId = pat.id,
            songChain = listOf(
                SongEntry("e1", pat.id, 0, repeats = 4),
                SongEntry("e2", pat.id, 1, repeats = 4),
            ),
            songMode = true,
        )
        val sr = 22050
        val baos = ByteArrayOutputStream()
        val result = WavEncoder.renderProjectToWav(
            project = project,
            output = baos,
            sampleRate = sr,
            bitDepth = WavBitDepth.PCM_16,
            stem = ExportStem.MASTER,
            scope = ExportScope.FULL_SONG,
        )

        val expectedSeqFrames = ArrangerClock.totalSongSamples(8, sr, 137, pat.timeSignature)
        val expectedTailFrames = (sr * 0.5).toLong()
        assertEquals(expectedSeqFrames + expectedTailFrames, result.totalFrames)
        assertEquals(44L + result.totalFrames * 4L, result.bytesWritten)
    }
}
