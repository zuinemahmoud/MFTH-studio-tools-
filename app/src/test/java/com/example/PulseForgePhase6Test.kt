package com.example

import com.example.composer.StyleTemplates
import com.example.data.StudioStateCodec
import com.example.fx.MixerBus
import com.example.live.LivePerformanceFx
import com.example.live.LiveSceneController
import com.example.live.defaultLiveScenes
import com.example.sequencer.ProjectState
import com.example.sequencer.SequencerMath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class PulseForgePhase6Test {

    private fun starterProject(): ProjectState {
        val pat1 = SequencerMath.createStarterPattern("pat_1", "Pattern 1")
        val pat2 = SequencerMath.createStarterPattern("pat_2", "Pattern 2")
        return ProjectState(
            id = "proj_p6",
            name = "Test Phase 6",
            patterns = listOf(pat1, pat2),
            activePatternId = pat1.id,
        )
    }

    @Test
    fun allTwelveStyles_haveUniqueIdsAndValidRanges() {
        val styles = StyleTemplates.allStyles
        assertTrue("Styles count must be >= 18, got ${styles.size}", styles.size >= 18)
        assertEquals(styles.size, styles.map { it.id }.toSet().size)
        listOf(
            com.example.composer.StylePack.CLUB,
            com.example.composer.StylePack.URBAN,
            com.example.composer.StylePack.SUN,
            com.example.composer.StylePack.CHILL,
        ).forEach { pack ->
            val inPack = StyleTemplates.filterByPack(pack)
            assertTrue("Pack ${pack.id} doit contenir au moins 4 styles", inPack.size >= 4)
        }
        styles.forEach { style ->
            assertTrue("BPM invalide pour ${style.id}", style.bpm in 40..240)
            assertTrue("Swing invalide pour ${style.id}", style.swingPercent in 50..75)
            assertTrue("Grille batterie vide pour ${style.id}", style.drumGrids.isNotEmpty())
            assertTrue("Basse vide pour ${style.id}", style.bassSpec.isNotBlank())
            assertTrue("Synthé vide pour ${style.id}", style.synthSpec.isNotBlank())
            assertTrue("FX vides pour ${style.id}", style.activeFx.isNotEmpty())
        }
    }

    @Test
    fun applyStyle_populatesDrumsBassSynthAndFxForAllStyles() {
        val base = starterProject()
        StyleTemplates.allStyles.forEach { style ->
            val applied = StyleTemplates.applyStyle(base, style)
            assertEquals(style.bpm, applied.bpm)
            assertEquals(style.swingPercent, applied.swingPercent)
            assertEquals(style.kitType, applied.kitType)
            assertEquals(style.scale, applied.bassParams.scale)
            assertEquals(style.scale, applied.synthParams.scale)

            val pat = applied.activePattern!!
            val activeDrumSteps = pat.tracks.sumOf { tr -> tr.steps.count { it.active } }
            assertTrue("Pas batterie manquants pour ${style.id}", activeDrumSteps >= 4)

            val activeBassSteps = applied.bassPattern.steps.count { it.active }
            assertTrue("Pas basse manquants pour ${style.id}", activeBassSteps >= 3)

            val activeSynthSteps = applied.synthPattern.steps.count { it.active }
            assertTrue("Pas synthé manquants pour ${style.id}", activeSynthSteps >= 2)

            val activeFxCount = applied.fxRack.values.flatten().count { !it.bypass }
            assertTrue("FX non activés pour ${style.id}", activeFxCount >= 1)
        }
    }

    @Test
    fun createVariation_preservesLengthsAndKeepsValidState() {
        val trap = StyleTemplates.findById("trap")!!
        val applied = StyleTemplates.applyStyle(starterProject(), trap)
        val varied = StyleTemplates.createVariation(applied, seed = 42)

        assertEquals(applied.activePattern!!.lengthSteps, varied.activePattern!!.lengthSteps)
        assertEquals(applied.bassParams.scale, varied.bassParams.scale)
        assertEquals(applied.synthParams.scale, varied.synthParams.scale)
        assertTrue(varied.activePattern!!.tracks.first().steps.any { it.active })
        assertTrue(varied.bassPattern.steps.all { !it.active || it.midiNote in 24..72 })
    }

    @Test
    fun liveSceneController_captureAndApplyRoundTrip() {
        val base = starterProject().copy(
            bpm = 136,
            swingPercent = 59,
            activePatternId = "pat_2",
        )
        val mutated = base.copy(
            mixerChannels = base.mixerChannels.map {
                if (it.bus == MixerBus.BASS) it.copy(muted = true) else it
            },
            macros = base.macros.mapIndexed { idx, m ->
                if (idx == 0) m.copy(value = 0.82f) else m
            },
        )
        val captured = LiveSceneController.capture(mutated, index = 4, existingName = "Drop A")
        assertTrue(captured.populated)
        assertEquals(136, captured.bpm)
        assertEquals(59, captured.swingPercent)
        assertEquals("pat_2", captured.patternId)
        assertTrue(MixerBus.BASS.id in captured.mutedBuses)

        val reset = starterProject().copy(bpm = 90, swingPercent = 50, activePatternId = "pat_1")
        val recalled = LiveSceneController.apply(reset, captured)
        assertEquals(136, recalled.bpm)
        assertEquals(59, recalled.swingPercent)
        assertEquals("pat_2", recalled.activePatternId)
        assertTrue(recalled.mixerChannels.first { it.bus == MixerBus.BASS }.muted)
        assertEquals(0.82f, recalled.macros[0].value, 0.001f)
    }

    @Test
    fun performanceFx_containsSixDistinctMasterPads() {
        val all = LivePerformanceFx.entries
        assertEquals(6, all.size)
        assertEquals(6, all.map { it.id }.toSet().size)
        assertTrue(all.all { it.bus == MixerBus.MASTER })
    }

    @Test
    fun studioStateCodec_roundTripsLiveScenesAndHandlesLegacyJson() {
        val base = starterProject()
        val captured = LiveSceneController.capture(base.copy(bpm = 148, swingPercent = 61), 1, "Groove A")
        val withScenes = base.copy(
            liveScenes = defaultLiveScenes().map { if (it.index == 1) captured else it },
        )

        val json = StudioStateCodec.encode(withScenes)
        val decoded = StudioStateCodec.decode(json)

        assertEquals(8, decoded.liveScenes.size)
        val scene1 = decoded.liveScenes[1]
        assertTrue(scene1.populated)
        assertEquals("Groove A", scene1.name)
        assertEquals(148, scene1.bpm)
        assertEquals(61, scene1.swingPercent)
        assertFalse(decoded.liveScenes[0].populated)

        // Rétrocompatibilité si un ancien projet n'a pas la clé liveScenes
        val legacy = StudioStateCodec.decode("{}")
        assertEquals(8, legacy.liveScenes.size)
        assertEquals("Intro", legacy.liveScenes[0].name)
        assertFalse(legacy.liveScenes[0].populated)
    }
}
