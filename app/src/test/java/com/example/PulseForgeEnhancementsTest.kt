package com.example

import com.example.ai.AiActionCategory
import com.example.ai.AiQuickActionsCatalog
import com.example.ai.InstantLiveMacro
import com.example.ai.SmartActionType
import com.example.ai.SmartFloatingAdvisor
import com.example.ai.StudioAiContext
import com.example.export.MidiFileCodec
import com.example.fx.MixerBus
import com.example.live.LiveSceneController
import com.example.live.StudioQuickTransforms
import com.example.live.defaultLiveScenes
import com.example.sequencer.ProjectState
import com.example.sequencer.SequencerMath
import com.example.ui.StudioDestination
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PulseForgeEnhancementsTest {

    private fun baseProject(): ProjectState {
        val pat = SequencerMath.createStarterPattern("pat_enh", "Groove Test")
        return ProjectState(
            id = "proj_enh",
            name = "Enhance Demo",
            bpm = 128,
            swingPercent = 56,
            patterns = listOf(pat),
            activePatternId = pat.id,
        )
    }

    @Test
    fun aiQuickActionsCatalog_hasUniqueIdsCoversAllCategoriesAndInjectsContext() {
        val all = AiQuickActionsCatalog.defaultActions
        assertTrue(all.size >= 15)
        assertEquals(all.size, all.map { it.id }.toSet().size)

        AiActionCategory.entries.filter { it != AiActionCategory.ALL }.forEach { cat ->
            val items = AiQuickActionsCatalog.filterByCategory(cat)
            assertTrue("Catégorie ${cat.label} vide", items.isNotEmpty())
            assertTrue(items.all { it.category == cat })
        }

        val ctx = StudioAiContext(
            bpm = 132,
            swingPercent = 58,
            kitId = "909",
            rootNote = 2,
            scaleId = "hijaz",
            bassPresetId = "acid",
            synthPresetId = "pluck",
            patternLengthSteps = 16,
        )
        val enriched = AiQuickActionsCatalog.buildContextualPrompt("Ajoute un break", ctx)
        assertTrue(enriched.contains("132 BPM"))
        assertTrue(enriched.contains("58%"))
        assertTrue(enriched.contains("909"))
        assertTrue(enriched.contains("hijaz"))
        assertTrue(enriched.contains("16 pas"))
    }

    @Test
    fun studioQuickTransforms_unmuteAllClearsAllMutesAndSolos() {
        val proj = baseProject()
        val mutedProj = proj.copy(
            pads = proj.pads.mapIndexed { idx, p ->
                if (idx % 2 == 0) p.copy(muted = true, solo = true) else p
            },
            mixerChannels = proj.mixerChannels.map { it.copy(muted = true, solo = true) },
        )

        val restored = StudioQuickTransforms.unmuteAll(mutedProj)
        assertTrue(restored.pads.none { it.muted || it.solo })
        assertTrue(restored.mixerChannels.none { it.muted || it.solo })
    }

    @Test
    fun studioQuickTransforms_humanizeActivePatternAltersOnlyActiveStepsWithinBounds() {
        val proj = baseProject()
        val activePat = proj.activePattern!!
        // Active les 4 premiers pas de la piste kick
        val modifiedTracks = activePat.tracks.mapIndexed { tIdx, trk ->
            if (tIdx == 0) {
                trk.copy(
                    steps = trk.steps.mapIndexed { sIdx, st ->
                        if (sIdx in 0..3) st.copy(active = true, velocity = 0.85f, microOffset = 0f)
                        else st.copy(active = false, velocity = 0.85f, microOffset = 0f)
                    },
                )
            } else trk
        }
        val ready = proj.copy(patterns = listOf(activePat.copy(tracks = modifiedTracks)))

        val humanized = StudioQuickTransforms.humanizeActivePattern(ready, seed = 42L)
        val track0 = humanized.activePattern!!.track(0)
        val activeSteps = track0.steps.take(4)
        val inactiveSteps = track0.steps.drop(4)

        assertTrue(activeSteps.all { it.velocity in 0.28f..1.0f && it.microOffset in -0.35f..0.35f })
        assertTrue(activeSteps.any { it.velocity != 0.85f || it.microOffset != 0f })
        assertTrue(inactiveSteps.all { !it.active && it.velocity == 0.85f && it.microOffset == 0f })
    }

    @Test
    fun studioQuickTransforms_findNextCaptureSceneIndexPrefersFirstEmpty() {
        val proj = baseProject()
        val s0 = LiveSceneController.capture(proj, 0, "Intro")
        val s1 = LiveSceneController.capture(proj, 1, "Verse")
        val scenes = defaultLiveScenes().map {
            when (it.index) {
                0 -> s0
                1 -> s1
                else -> it
            }
        }
        assertEquals(2, StudioQuickTransforms.findNextCaptureSceneIndex(scenes, activeSceneIndex = 0))

        val allFull = scenes.map { LiveSceneController.capture(proj, it.index, it.name) }
        assertEquals(3, StudioQuickTransforms.findNextCaptureSceneIndex(allFull, activeSceneIndex = 3))
    }

    @Test
    fun studioQuickTransforms_instantLiveMacrosUpdateBusesAndMacros() {
        val proj = baseProject()
        val broken = StudioQuickTransforms.applyInstantMacro(proj, InstantLiveMacro.BREAK)
        assertTrue(broken.mixerChannels.first { it.bus == MixerBus.DRUMS }.muted)
        assertTrue(broken.mixerChannels.first { it.bus == MixerBus.BASS }.muted)
        assertFalse(broken.mixerChannels.first { it.bus == MixerBus.SYNTH }.muted)

        val dropped = StudioQuickTransforms.applyInstantMacro(broken, InstantLiveMacro.DROP)
        assertFalse(dropped.mixerChannels.first { it.bus == MixerBus.DRUMS }.muted)
        assertFalse(dropped.mixerChannels.first { it.bus == MixerBus.BASS }.muted)
        assertTrue(dropped.mixerChannels.first { it.bus == MixerBus.DRUMS }.volume > 0.9f)

        val balanced = StudioQuickTransforms.applyInstantMacro(dropped, InstantLiveMacro.BALANCE)
        assertEquals(0.88f, balanced.masterGain, 0.001f)
        assertNotEquals(balanced.mixerChannels.first { it.bus == MixerBus.DRUMS }.volume, dropped.mixerChannels.first { it.bus == MixerBus.DRUMS }.volume)

        val reset = StudioQuickTransforms.applyInstantMacro(dropped, InstantLiveMacro.RESET_MACROS)
        assertTrue(reset.macros.all { it.value == 0.5f })
    }

    @Test
    fun smartFloatingAdvisor_prioritizesAudioAlertsAndContextPerScreen() {
        val alertRec = SmartFloatingAdvisor.advise(
            destination = StudioDestination.PADS,
            isPlaying = true,
            isRecording = false,
            isAiBusy = false,
            isClipping = true,
            underrunCount = 0,
            cpuLoadPercent = 30,
            hasMutedBuses = true,
            hasActivePerfFx = false,
            hasPendingAiPlan = true,
        )
        assertEquals(SmartActionType.STABILIZE_AUDIO, alertRec.actionType)
        assertTrue(alertRec.isAlert)

        val mutedRec = SmartFloatingAdvisor.advise(
            destination = StudioDestination.LIVE,
            isPlaying = true,
            isRecording = false,
            isAiBusy = false,
            isClipping = false,
            underrunCount = 0,
            cpuLoadPercent = 20,
            hasMutedBuses = true,
            hasActivePerfFx = false,
            hasPendingAiPlan = false,
        )
        assertEquals(SmartActionType.UNMUTE_ALL, mutedRec.actionType)
        assertTrue(mutedRec.isAlert)

        val bassRec = SmartFloatingAdvisor.advise(
            destination = StudioDestination.BASS,
            isPlaying = false,
            isRecording = false,
            isAiBusy = false,
            isClipping = false,
            underrunCount = 0,
            cpuLoadPercent = 15,
            hasMutedBuses = false,
            hasActivePerfFx = false,
            hasPendingAiPlan = false,
        )
        assertEquals(SmartActionType.BASS_FOLLOW_DRUMS, bassRec.actionType)

        val padsAiRec = SmartFloatingAdvisor.advise(
            destination = StudioDestination.PADS,
            isPlaying = false,
            isRecording = false,
            isAiBusy = false,
            isClipping = false,
            underrunCount = 0,
            cpuLoadPercent = 15,
            hasMutedBuses = false,
            hasActivePerfFx = false,
            hasPendingAiPlan = false,
        )
        assertEquals(SmartActionType.QUICK_AI_ACTION, padsAiRec.actionType)
        assertEquals("rhythm_dense", padsAiRec.quickActionId)
    }

    @Test
    fun midiFileCodec_handlesCorruptedOrTruncatedDataSafely() {
        val invalidHeader = ByteArray(20) { 0x41 }
        assertTrue(MidiFileCodec.parseMidi(invalidHeader).isFailure)

        val negativeChunkLen = byteArrayOf(
            'M'.code.toByte(), 'T'.code.toByte(), 'h'.code.toByte(), 'd'.code.toByte(),
            0, 0, 0, 6,
            0, 1, 0, 1, 1, 0xE0.toByte(),
            'M'.code.toByte(), 'T'.code.toByte(), 'r'.code.toByte(), 'k'.code.toByte(),
            0xFF.toByte(), 0xFF.toByte(), 0xFF.toByte(), 0xFF.toByte(),
        )
        val parsed = MidiFileCodec.parseMidi(negativeChunkLen)
        assertTrue(parsed.isSuccess)
        assertEquals(0, parsed.getOrThrow().totalEvents)
    }
}
