package com.example

import com.example.ai.AiAction
import com.example.ai.SeqAiIntensity
import com.example.ai.SeqAiMode
import com.example.ai.SeqAiScope
import com.example.ai.SequencerAiGenerator
import com.example.sequencer.DrumKitType
import com.example.sequencer.ProjectState
import com.example.sequencer.SequencerMath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SequencerAiGeneratorTest {

    private fun starterProject(): ProjectState {
        val pat = SequencerMath.createStarterPattern("pat_1", "Pattern 1")
        return ProjectState(
            id = "proj_seq_ai",
            name = "Test Seq AI",
            patterns = listOf(pat),
            activePatternId = pat.id,
        )
    }

    @Test
    fun resolveTargetPads_targetsOnlyActiveUnmutedTracksByDefault() {
        val base = starterProject()
        val pat = base.activePattern!!
        // Clear all tracks then activate only pad 0, 1, and 2 (pad 1 muted with active step)
        val tracks = pat.tracks.map { trk ->
            when (trk.padIndex) {
                0, 1, 2 -> trk.copy(
                    steps = trk.steps.map { if (it.index == 0) it.copy(active = true) else it.copy(active = false) },
                )
                else -> trk.copy(steps = trk.steps.map { it.copy(active = false) })
            }
        }
        val updatedPat = pat.copy(tracks = tracks)
        val pads = base.pads.map { if (it.padIndex == 1) it.copy(muted = true) else it }

        val targets = SequencerAiGenerator.resolveTargetPads(updatedPat, pads, SeqAiScope.ACTIVE_TRACKS, selectedPadIndex = 4)
        assertEquals(listOf(0, 2), targets)

        val selectedOnly = SequencerAiGenerator.resolveTargetPads(updatedPat, pads, SeqAiScope.SELECTED_TRACK, selectedPadIndex = 4)
        assertEquals(listOf(4), selectedOnly)
    }

    @Test
    fun applyScopedAiActions_filtersOutUntargetedTracksAndNonDrumActions() {
        val project = starterProject()
        val initialBpm = project.bpm
        val pad5Before = project.activePattern!!.track(5).steps.map { it.active }

        val actions = listOf(
            AiAction.SetTempo(175),
            AiAction.SetKit(DrumKitType.TECHNO),
            AiAction.SetDrumStep(padIndex = 0, stepIndex = 3, active = true, velocity = 0.85f),
            AiAction.SetDrumStep(padIndex = 5, stepIndex = 2, active = true, velocity = 0.90f),
            AiAction.ClearTrack(padIndex = 5),
            AiAction.ClearTrack(padIndex = 0),
        )

        val result = SequencerAiGenerator.applyScopedAiActions(
            project = project,
            actions = actions,
            targetPadIndices = setOf(0),
            allowClearTrack = false,
        )

        assertEquals(1, result.appliedChanges)
        assertEquals(initialBpm, result.project.bpm)
        assertEquals(project.kitType, result.project.kitType)
        assertTrue(result.project.activePattern!!.track(0).stepAt(3).active)
        assertEquals(pad5Before, result.project.activePattern!!.track(5).steps.map { it.active })
    }

    @Test
    fun buildPrompt_mentionsActivePadsLengthAndModeRules() {
        val project = starterProject()
        val pat = project.activePattern!!
        val prompt = SequencerAiGenerator.buildPrompt(
            pattern = pat,
            pads = project.pads,
            targetPadIndices = listOf(0, 1),
            mode = SeqAiMode.FILL,
            intensity = SeqAiIntensity.INTENSE,
            bpm = 128,
            swingPercent = 54,
            kitType = project.kitType,
        )
        assertTrue(prompt.contains("pad_index=0"))
        assertTrue(prompt.contains("pad_index=1"))
        assertTrue(prompt.contains("128 BPM"))
        assertTrue(prompt.contains("set_drum_step"))
        assertFalse(prompt.contains("clear_track"))
    }

    @Test
    fun applyLocalFallbackVariation_handlesFillAndAllModesWithoutTouchingOtherTracks() {
        val base = starterProject()
        val otherTrackBefore = base.activePattern!!.track(7).steps

        SeqAiMode.entries.forEach { mode ->
            val result = SequencerAiGenerator.applyLocalFallbackVariation(
                project = base,
                targetPadIndices = listOf(0, 1, 2),
                mode = mode,
                intensity = SeqAiIntensity.BALANCED,
                seed = 42L,
            )
            assertTrue("Expected changes for mode $mode", result.appliedChanges > 0)
            assertEquals(otherTrackBefore, result.project.activePattern!!.track(7).steps)
        }
    }
}
