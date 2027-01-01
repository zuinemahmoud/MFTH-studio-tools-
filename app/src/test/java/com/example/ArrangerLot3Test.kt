package com.example

import com.example.arranger.AddBlockCommand
import com.example.arranger.AddSectionCommand
import com.example.arranger.ArrangerBlock
import com.example.arranger.ArrangerBlockContent
import com.example.arranger.ArrangerCommandExecutor
import com.example.arranger.ArrangerEditor
import com.example.arranger.ArrangerImporter
import com.example.arranger.ArrangerMidiNote
import com.example.arranger.ArrangerRuntimeSnapshot
import com.example.arranger.ArrangerSection
import com.example.arranger.ArrangerSectionType
import com.example.arranger.ArrangerSnapMode
import com.example.arranger.ArrangerTrackType
import com.example.arranger.ArrangementState
import com.example.arranger.DeleteBlockCommand
import com.example.arranger.DeleteSectionWithContentCommand
import com.example.arranger.DoubleSectionCommand
import com.example.arranger.DuplicateBlockCommand
import com.example.arranger.DuplicateSectionWithContentCommand
import com.example.arranger.InsertBarsCommand
import com.example.arranger.MakeBlockUniqueCommand
import com.example.arranger.MoveBlockCommand
import com.example.arranger.MoveSectionWithContentCommand
import com.example.arranger.PasteBlockCommand
import com.example.arranger.RenameSectionCommand
import com.example.arranger.ResizeBlockCommand
import com.example.arranger.SetSectionLengthBarsCommand
import com.example.arranger.SplitBlockCommand
import com.example.arranger.effectiveArrangement
import com.example.export.MidiFileCodec
import com.example.sequencer.DrumKitType
import com.example.sequencer.ProjectState
import com.example.sequencer.SequencerMath
import com.example.sequencer.UndoRedoManager
import com.example.sequencer.defaultPadsForKit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class ArrangerLot3Test {

    private fun baseProject(): ProjectState {
        val patIntro = SequencerMath.createStarterPattern("pat_intro", "Intro")
        val patChorus = SequencerMath.createStarterPattern("pat_chorus", "Refrain")
        val arr = ArrangementState(
            id = "arr_test",
            name = "Test Song",
            tracks = ArrangementState.defaultTracks(),
            sections = listOf(
                ArrangerSection("sec_1", "Intro", ArrangerSectionType.INTRO, startBar = 0, lengthBars = 4),
                ArrangerSection("sec_2", "Couplet 1", ArrangerSectionType.VERSE, startBar = 4, lengthBars = 8),
                ArrangerSection("sec_3", "Refrain 1", ArrangerSectionType.CHORUS, startBar = 12, lengthBars = 8),
            ),
            blocks = listOf(
                ArrangerBlock(
                    id = "blk_intro_d",
                    trackId = ArrangementState.TRACK_ID_DRUMS,
                    startStep = 0,
                    lengthSteps = 64,
                    content = ArrangerBlockContent.PatternBlock("pat_intro", linkGroupId = "pat_intro"),
                ),
                ArrangerBlock(
                    id = "blk_verse_d",
                    trackId = ArrangementState.TRACK_ID_DRUMS,
                    startStep = 64,
                    lengthSteps = 128,
                    content = ArrangerBlockContent.PatternBlock("pat_intro", linkGroupId = "pat_intro"),
                ),
                ArrangerBlock(
                    id = "blk_chorus_d",
                    trackId = ArrangementState.TRACK_ID_DRUMS,
                    startStep = 192,
                    lengthSteps = 128,
                    content = ArrangerBlockContent.PatternBlock("pat_chorus", linkGroupId = "pat_chorus"),
                ),
                ArrangerBlock(
                    id = "blk_chorus_2",
                    trackId = ArrangementState.TRACK_ID_DRUMS,
                    startStep = 320,
                    lengthSteps = 128,
                    content = ArrangerBlockContent.PatternBlock("pat_chorus", linkGroupId = "pat_chorus"),
                ),
            ),
        )
        return ProjectState(
            id = "proj_lot3",
            name = "Lot 3 Test",
            bpm = 124,
            kitType = DrumKitType.TR_808,
            pads = defaultPadsForKit(DrumKitType.TR_808),
            patterns = listOf(patIntro, patChorus),
            activePatternId = patIntro.id,
            arrangement = arr,
            songMode = true,
        )
    }

    @Test
    fun snapModes_alignBarBeatAndOffAccurately() {
        assertEquals(32, ArrangerEditor.snapStep(29f, stepsPerBar = 16, stepsPerBeat = 4, snapMode = ArrangerSnapMode.BAR))
        assertEquals(28, ArrangerEditor.snapStep(29f, stepsPerBar = 16, stepsPerBeat = 4, snapMode = ArrangerSnapMode.BEAT))
        assertEquals(29, ArrangerEditor.snapStep(29f, stepsPerBar = 16, stepsPerBeat = 4, snapMode = ArrangerSnapMode.OFF))

        assertEquals(16, ArrangerEditor.snapLength(3f, stepsPerBar = 16, stepsPerBeat = 4, snapMode = ArrangerSnapMode.BAR))
        assertEquals(4, ArrangerEditor.snapLength(3f, stepsPerBar = 16, stepsPerBeat = 4, snapMode = ArrangerSnapMode.BEAT))
        assertEquals(3, ArrangerEditor.snapLength(3f, stepsPerBar = 16, stepsPerBeat = 4, snapMode = ArrangerSnapMode.OFF))
    }

    @Test
    fun blockEditCommands_moveDuplicatePasteSplitResizeDeleteAndUndo() {
        val undo = UndoRedoManager()
        var state = baseProject()

        // Move
        state = ArrangerCommandExecutor.execute(
            state,
            MoveBlockCommand("blk_intro_d", ArrangementState.TRACK_ID_BASS, 16),
            undo,
        )
        val moved = state.effectiveArrangement().blocks.first { it.id == "blk_intro_d" }
        assertEquals(ArrangementState.TRACK_ID_BASS, moved.trackId)
        assertEquals(16, moved.startStep)

        // Split preserves loop offset on right half
        state = ArrangerCommandExecutor.execute(
            state,
            SplitBlockCommand("blk_verse_d", splitStep = 128, secondBlockId = "blk_verse_r"),
            undo,
        )
        val left = state.effectiveArrangement().blocks.first { it.id == "blk_verse_d" }
        val right = state.effectiveArrangement().blocks.first { it.id == "blk_verse_r" }
        assertEquals(64, left.lengthSteps)
        assertEquals(128, right.startStep)
        assertEquals(64, right.lengthSteps)
        assertEquals(64, right.offsetSteps)

        // Resize / Stretch by edge
        state = ArrangerCommandExecutor.execute(state, ResizeBlockCommand("blk_verse_r", 128), undo)
        assertEquals(128, state.effectiveArrangement().blocks.first { it.id == "blk_verse_r" }.lengthSteps)

        // Duplicate free & linked
        state = ArrangerCommandExecutor.execute(
            state,
            DuplicateBlockCommand("blk_chorus_d", linked = false, targetStartStep = 448, newBlockId = "blk_dup_free"),
            undo,
        )
        val dupFree = state.effectiveArrangement().blocks.first { it.id == "blk_dup_free" }
        val dupContent = dupFree.content as ArrangerBlockContent.PatternBlock
        assertEquals(null, dupContent.linkGroupId)

        // Paste & Delete
        state = ArrangerCommandExecutor.execute(
            state,
            PasteBlockCommand(moved, ArrangementState.TRACK_ID_SYNTH, 512, newBlockId = "blk_pasted"),
            undo,
        )
        assertTrue(state.effectiveArrangement().blocks.any { it.id == "blk_pasted" })
        state = ArrangerCommandExecutor.execute(state, DeleteBlockCommand("blk_pasted"), undo)
        assertFalse(state.effectiveArrangement().blocks.any { it.id == "blk_pasted" })
    }

    @Test
    fun sectionEditingAndLengthening_shiftsContentWithoutLoss() {
        val undo = UndoRedoManager()
        var state = baseProject()

        // Rename
        state = ArrangerCommandExecutor.execute(
            state,
            RenameSectionCommand("sec_2", "Couplet Principal", ArrangerSectionType.VERSE),
            undo,
        )
        assertEquals("Couplet Principal", state.effectiveArrangement().sections.first { it.id == "sec_2" }.name)

        // Lengthen: Double Intro (4 -> 8 bars) shifts Couplet (4->8) & Refrain (12->16)
        state = ArrangerCommandExecutor.execute(state, DoubleSectionCommand("sec_1"), undo)
        var arr = state.effectiveArrangement()
        assertEquals(8, arr.sections.first { it.id == "sec_1" }.lengthBars)
        assertEquals(8, arr.sections.first { it.id == "sec_2" }.startBar)
        assertEquals(128, arr.blocks.first { it.id == "blk_intro_d" }.lengthSteps)
        assertEquals(128, arr.blocks.first { it.id == "blk_verse_d" }.startStep)

        // Lengthen: Set Refrain to 16 bars and check 32 bars support
        state = ArrangerCommandExecutor.execute(state, SetSectionLengthBarsCommand("sec_3", 16), undo)
        arr = state.effectiveArrangement()
        assertEquals(16, arr.sections.first { it.id == "sec_3" }.lengthBars)
        state = ArrangerCommandExecutor.execute(state, SetSectionLengthBarsCommand("sec_3", 32), undo)
        arr = state.effectiveArrangement()
        assertEquals(32, arr.sections.first { it.id == "sec_3" }.lengthBars)

        // Insert 4 bars at bar 4 -> shifts Couplet & Refrain by 4 bars (64 steps)
        val verseBefore = arr.sections.first { it.id == "sec_2" }.startBar
        state = ArrangerCommandExecutor.execute(state, InsertBarsCommand(atBar = 8, countBars = 4), undo)
        arr = state.effectiveArrangement()
        assertEquals(verseBefore + 4, arr.sections.first { it.id == "sec_2" }.startBar)

        // Duplicate section with content
        val countBeforeDup = arr.sections.size
        state = ArrangerCommandExecutor.execute(state, DuplicateSectionWithContentCommand("sec_2"), undo)
        arr = state.effectiveArrangement()
        assertEquals(countBeforeDup + 1, arr.sections.size)

        // Move section with content to index 0 -> blocks relocate cleanly
        val lastSecId = arr.sections.sortedBy { it.startBar }.last().id
        state = ArrangerCommandExecutor.execute(state, MoveSectionWithContentCommand(lastSecId, 0), undo)
        arr = state.effectiveArrangement()
        assertEquals(lastSecId, arr.sections.sortedBy { it.startBar }.first().id)

        // Delete section with content
        val secsBeforeDel = arr.sections.size
        state = ArrangerCommandExecutor.execute(state, DeleteSectionWithContentCommand(lastSecId), undo)
        arr = state.effectiveArrangement()
        assertEquals(secsBeforeDel - 1, arr.sections.size)
    }

    @Test
    fun linkedCopies_editAllVsMakeUniquePreservesOriginalPattern() {
        val undo = UndoRedoManager()
        val initial = baseProject()
        val arr = initial.effectiveArrangement()

        // Chorus has 2 linked copies (blk_chorus_d, blk_chorus_2)
        assertTrue(ArrangerEditor.isLinkedCopy(arr, "blk_chorus_d"))
        assertEquals(2, ArrangerEditor.countLinkedCopies(arr, "blk_chorus_d"))

        // "Seulement ici" clones pattern non destructively for blk_chorus_2
        val afterUnique = ArrangerCommandExecutor.execute(
            initial,
            MakeBlockUniqueCommand("blk_chorus_2", newPatternId = "pat_chorus_unique"),
            undo,
        )
        assertEquals(3, afterUnique.patterns.size)
        val origChorus = afterUnique.patterns.first { it.id == "pat_chorus" }
        val clonedChorus = afterUnique.patterns.first { it.id == "pat_chorus_unique" }
        assertTrue(clonedChorus.name.contains("Unique"))
        assertEquals(origChorus.tracks, clonedChorus.tracks)

        val blk1 = afterUnique.effectiveArrangement().blocks.first { it.id == "blk_chorus_d" }.content as ArrangerBlockContent.PatternBlock
        val blk2 = afterUnique.effectiveArrangement().blocks.first { it.id == "blk_chorus_2" }.content as ArrangerBlockContent.PatternBlock
        assertEquals("pat_chorus", blk1.patternId)
        assertEquals("pat_chorus_unique", blk2.patternId)
        assertNotEquals(blk1.patternId, blk2.patternId)
    }

    @Test
    fun bpmChange_warnsOnAudioBlocksWithDifferentOrUnknownBpm() {
        val base = baseProject()
        val withAudio = base.copy(
            arrangement = base.effectiveArrangement().copy(
                blocks = base.effectiveArrangement().blocks + listOf(
                    ArrangerBlock(
                        id = "blk_vox_124",
                        trackId = ArrangementState.TRACK_ID_VOCAL_AUDIO,
                        startStep = 0,
                        lengthSteps = 32,
                        content = ArrangerBlockContent.AudioBlock("smp_1", sourceBpm = 124, durationMs = 3870L),
                    ),
                    ArrangerBlock(
                        id = "blk_fx_unknown",
                        trackId = ArrangementState.TRACK_ID_FX,
                        startStep = 32,
                        lengthSteps = 16,
                        content = ArrangerBlockContent.AudioBlock("smp_2", sourceBpm = null, durationMs = 2000L),
                    ),
                ),
            ),
        )

        // À 124 BPM : seule la prise sans BPM connu avertit
        val at124 = ArrangerEditor.analyzeAudioBpmWarnings(withAudio, 124)
        assertEquals(1, at124.size)
        assertEquals("blk_fx_unknown", at124.first().blockId)

        // À 130 BPM : les deux prises audio déclenchent un avertissement
        val at130 = ArrangerEditor.analyzeAudioBpmWarnings(withAudio, 130)
        assertEquals(2, at130.size)
    }

    @Test
    fun importer_inferredBpmSyncedAudioAndMultiBarMidiCompilation() {
        assertEquals(128, ArrangerImporter.inferBpmFromName("house_loop_128bpm.wav"))
        assertEquals(95, ArrangerImporter.inferBpmFromName("vocal_bpm95_take2.mp3"))
        assertEquals(null, ArrangerImporter.inferBpmFromName("snare_dry.wav"))

        // 4000 ms at 120 BPM = 8 beats = 2 bars = 32 steps
        val syncedSteps = ArrangerImporter.computeSyncedAudioLengthSteps(
            durationMs = 4000L,
            projectBpm = 120,
            stepsPerBar = 16,
            stepsPerBeat = 4,
        )
        assertEquals(32, syncedSteps)

        // Round-trip via MidiFileCodec to verify multi-bar MIDI import + runtime snapshot
        val midiBytes = MidiFileCodec.encodeProject(baseProject())
        val parsed = ArrangerImporter.parseMidiForArranger(midiBytes, "Test MIDI", stepsPerBar = 16, stepsPerBeat = 4).getOrThrow()
        assertNotNull(parsed.drumPattern)
        assertTrue(parsed.totalEvents > 0)

        // Runtime snapshot compiles MidiBlock + AudioBlock triggers accurately
        val base = baseProject()
        val pcm = FloatArray(1024) { 0.25f }
        val richProj = base.copy(
            arrangement = base.effectiveArrangement().copy(
                blocks = base.effectiveArrangement().blocks + listOf(
                    ArrangerBlock(
                        id = "blk_midi_synth",
                        trackId = ArrangementState.TRACK_ID_SYNTH,
                        startStep = 16,
                        lengthSteps = 32,
                        content = ArrangerBlockContent.MidiBlock(
                            notes = listOf(ArrangerMidiNote(64, 0, 4, 0.8f), ArrangerMidiNote(67, 8, 4, 0.75f)),
                            targetTrackType = ArrangerTrackType.SYNTH,
                        ),
                    ),
                    ArrangerBlock(
                        id = "blk_audio_vox",
                        trackId = ArrangementState.TRACK_ID_VOCAL_AUDIO,
                        startStep = 32,
                        lengthSteps = 32,
                        content = ArrangerBlockContent.AudioBlock("smp_vox", sourceBpm = 124, durationMs = 2000L),
                    ),
                ),
            ),
        )
        val snap = ArrangerRuntimeSnapshot.compile(richProj, mapOf("smp_vox" to pcm), sampleRate = 48000)
        assertTrue(snap.barHasSynthMidiBlock[1])
        assertFalse(snap.barHasSynthMidiBlock[0])
        assertTrue(snap.midiTriggerStep.contains(16))
        assertTrue(snap.midiTriggerStep.contains(24))
        assertTrue(snap.audioTriggerStep.contains(32))
        val mi = snap.firstMidiIndexAtOrAfter(24)
        assertEquals(24, snap.midiTriggerStep[mi])
    }

    @Test
    fun undoRedoManager_supportsMoreThan200ArrangerEditsWithoutCap() {
        val undo = UndoRedoManager()
        val initial = baseProject()
        var state = initial

        // Exécute 220 commandes consécutives (dépasse largement l'ancienne limite de 60)
        repeat(220) { i ->
            state = ArrangerCommandExecutor.execute(
                state,
                AddBlockCommand(
                    ArrangerBlock(
                        id = "blk_many_$i",
                        trackId = ArrangementState.TRACK_ID_FX,
                        startStep = i * 4,
                        lengthSteps = 4,
                        content = ArrangerBlockContent.MidiBlock(
                            notes = listOf(ArrangerMidiNote(60, 0, 2)),
                            targetTrackType = ArrangerTrackType.FX,
                        ),
                    ),
                    label = "Ajout $i",
                ),
                undo,
            )
        }
        assertEquals(initial.effectiveArrangement().blocks.size + 220, state.effectiveArrangement().blocks.size)

        var undoCount = 0
        while (undo.canUndo) {
            state = undo.undo(state)!!.first
            undoCount++
        }
        assertEquals(220, undoCount)
        assertEquals(initial, state)
    }
}
