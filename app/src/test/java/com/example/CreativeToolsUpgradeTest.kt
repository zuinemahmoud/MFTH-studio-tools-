package com.example

import com.example.fx.shapeSidechainEnv
import com.example.fx.sidechainGainAtPhase
import com.example.fx.sidechainQuickPresets
import com.example.instruments.synthChordProgressions
import com.example.sequencer.padTrimPresets
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CreativeToolsUpgradeTest {

    @Test
    fun chordProgressions_haveUniqueIdsAndValidPatternBounds() {
        assertTrue(synthChordProgressions.size >= 6)
        val ids = synthChordProgressions.map { it.id }
        assertEquals(ids.size, ids.toSet().size)

        synthChordProgressions.forEach { prog ->
            assertTrue("Empty hits for ${prog.id}", prog.hits.isNotEmpty())
            val pattern = prog.toPattern(16)
            assertEquals(16, pattern.safeLength)
            val activeSteps = pattern.steps.filter { it.active }
            assertEquals(prog.hits.size, activeSteps.size)
            prog.hits.forEach { hit ->
                assertTrue("Step out of bounds in ${prog.id}: ${hit.stepIndex}", hit.stepIndex in 0..15)
                assertTrue("Degree out of bounds in ${prog.id}: ${hit.degree}", hit.degree in 0..6)
                assertTrue("Gate must be positive in ${prog.id}", hit.gateSteps > 0f)
                assertTrue("Velocity out of bounds in ${prog.id}", hit.velocity in 0.1f..1f)
            }
        }
    }

    @Test
    fun sidechainPresets_coverOffToExtremeAndStayBounded() {
        val ids = sidechainQuickPresets.map { it.id }
        assertTrue("Must contain standard presets", ids.containsAll(listOf("off", "soft", "club", "extreme")))
        val off = sidechainQuickPresets.first { it.id == "off" }
        assertTrue(off.bypass)
        assertEquals(1f, sidechainGainAtPhase(0.05f, off.depth, off.release, off.mix, off.bypass), 0.0001f)

        val soft = sidechainQuickPresets.first { it.id == "soft" }
        val club = sidechainQuickPresets.first { it.id == "club" }
        val extreme = sidechainQuickPresets.first { it.id == "extreme" }

        val softDip = sidechainGainAtPhase(0.05f, soft.depth, soft.release, soft.mix, false)
        val clubDip = sidechainGainAtPhase(0.05f, club.depth, club.release, club.mix, false)
        val extremeDip = sidechainGainAtPhase(0.05f, extreme.depth, extreme.release, extreme.mix, false)

        assertTrue("Expected deeper dip from soft -> club -> extreme", softDip > clubDip && clubDip > extremeDip)
        assertTrue(extremeDip in 0.05f..1f)
    }

    @Test
    fun shapeSidechainEnv_matchesFastLinearAndSlowCurves() {
        val env = 0.5f
        val fast = shapeSidechainEnv(env, 0f)
        val linear = shapeSidechainEnv(env, 0.5f)
        val slow = shapeSidechainEnv(env, 1f)

        assertEquals(0.25f, fast, 0.0001f)
        assertEquals(0.50f, linear, 0.0001f)
        assertEquals(0.75f, slow, 0.0001f)

        // Clamping check for out-of-range inputs
        assertEquals(0f, shapeSidechainEnv(-1f, 0.5f), 0.0001f)
        assertEquals(1f, shapeSidechainEnv(2f, 0.5f), 0.0001f)
    }

    @Test
    fun padTrimPresets_haveUniqueIdsAndSafeGap() {
        assertTrue(padTrimPresets.size >= 5)
        val ids = padTrimPresets.map { it.id }
        assertEquals(ids.size, ids.toSet().size)
        padTrimPresets.forEach { preset ->
            assertTrue("Invalid start for ${preset.id}", preset.start in 0f..0.92f)
            assertTrue("Invalid end for ${preset.id}", preset.end in 0.08f..1f)
            assertTrue("Gap too small for ${preset.id}", preset.end - preset.start >= 0.08f)
        }
    }
}
