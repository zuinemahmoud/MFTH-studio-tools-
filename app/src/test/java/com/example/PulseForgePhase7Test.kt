package com.example

import com.example.composer.StyleTemplates
import com.example.export.ExportScope
import com.example.export.ExportStem
import com.example.export.MidiFileCodec
import com.example.export.ProjectJsonCodec
import com.example.export.WavBitDepth
import com.example.export.WavEncoder
import com.example.live.LiveSceneController
import com.example.live.defaultLiveScenes
import com.example.midi.MidiMessageParser
import com.example.midi.ParsedMidiEvent
import com.example.sequencer.ProjectState
import com.example.sequencer.SequencerMath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class PulseForgePhase7Test {

    private fun styledProject(): ProjectState {
        val pat = SequencerMath.createStarterPattern("pat_p7", "Groove P7")
        val base = ProjectState(
            id = "proj_p7",
            name = "Export Demo",
            patterns = listOf(pat),
            activePatternId = pat.id,
        )
        return StyleTemplates.applyStyle(base, StyleTemplates.findById("house")!!)
    }

    @Test
    fun wavEncoder_rendersValid16BitAnd32BitFloatStereoWavWithRealEnergy() {
        val proj = styledProject()

        val (pcmBytes, pcmRes) = WavEncoder.renderToByteArray(
            project = proj,
            sampleRate = 22050,
            bitDepth = WavBitDepth.PCM_16,
            stem = ExportStem.MASTER,
            scope = ExportScope.ACTIVE_PATTERN,
        )
        assertEquals("RIFF", String(pcmBytes, 0, 4, Charsets.US_ASCII))
        assertEquals("WAVE", String(pcmBytes, 8, 4, Charsets.US_ASCII))
        assertEquals(1, pcmBytes[20].toInt()) // PCM format = 1
        assertEquals(2, pcmBytes[22].toInt()) // Stereo
        assertEquals(16, pcmBytes[34].toInt()) // 16-bit
        assertTrue("Signal audio Master trop faible : ${pcmRes.peakLevel}", pcmRes.peakLevel > 0.05f)
        assertTrue(pcmBytes.size > 44_000)

        val (floatBytes, floatRes) = WavEncoder.renderToByteArray(
            project = proj,
            sampleRate = 22050,
            bitDepth = WavBitDepth.FLOAT_32,
            stem = ExportStem.BASS,
            scope = ExportScope.ACTIVE_PATTERN,
        )
        assertEquals(3, floatBytes[20].toInt()) // IEEE Float format = 3
        assertEquals(32, floatBytes[34].toInt()) // 32-bit
        assertTrue("Signal stem Basse trop faible : ${floatRes.peakLevel}", floatRes.peakLevel > 0.02f)
    }

    @Test
    fun midiFileCodec_encodesAndParsesMultiTrackSmfRoundTrip() {
        val proj = styledProject()
        val midiBytes = MidiFileCodec.encodeProject(proj)
        assertTrue(midiBytes.size > 60)
        assertEquals("MThd", String(midiBytes, 0, 4, Charsets.US_ASCII))

        val parsed = MidiFileCodec.parseMidi(midiBytes, proj.synthParams.rootNote).getOrThrow()
        assertEquals(proj.bpm, parsed.bpm)
        assertTrue("Coups batterie MIDI manquants", parsed.drumHits.isNotEmpty())
        assertTrue("Notes basse MIDI manquantes", parsed.bassHits.isNotEmpty())
        assertTrue("Notes synthé MIDI manquantes", parsed.synthHits.isNotEmpty())
        assertTrue(parsed.totalEvents >= 10)
    }

    @Test
    fun projectJsonCodec_roundTripsFullStateWithoutApiKeys() {
        val proj = styledProject()
        val scene = LiveSceneController.capture(proj.copy(bpm = 132), 2, "Break")
        val withScene = proj.copy(
            liveScenes = defaultLiveScenes().map { if (it.index == 2) scene else it },
        )

        val json = ProjectJsonCodec.encode(withScene)
        assertFalse(json.contains("api_key", ignoreCase = true))
        assertFalse(json.contains("AIza", ignoreCase = false))
        assertFalse(json.contains("hf_", ignoreCase = false))

        val decoded = ProjectJsonCodec.decode(json).getOrThrow()
        assertEquals(withScene.name, decoded.name)
        assertEquals(withScene.bpm, decoded.bpm)
        assertEquals(withScene.swingPercent, decoded.swingPercent)
        assertEquals(withScene.kitType, decoded.kitType)
        assertEquals(withScene.patterns.size, decoded.patterns.size)
        assertTrue(decoded.liveScenes[2].populated)
        assertEquals(132, decoded.liveScenes[2].bpm)
    }

    @Test
    fun midiMessageParser_handlesNoteOnOffVelocityZeroCcAndRunningStatus() {
        val bytes = byteArrayOf(
            0x90.toByte(), 60, 100, // Note On C4 v=100
            64, 90,                 // Running status Note On E4 v=90
            60, 0,                  // Running status Note Off C4 (vel=0)
            0x80.toByte(), 64, 0,   // Note Off E4
            0xB0.toByte(), 74, 110, // CC 74 Cutoff = 110
            0xFA.toByte(),          // Transport Start
            0xFC.toByte(),          // Transport Stop
        )
        val events = MidiMessageParser.parseBytes(bytes, 0, bytes.size)
        assertEquals(7, events.size)
        assertEquals(ParsedMidiEvent.NoteOn(0, 60, 100), events[0])
        assertEquals(ParsedMidiEvent.NoteOn(0, 64, 90), events[1])
        assertEquals(ParsedMidiEvent.NoteOff(0, 60), events[2])
        assertEquals(ParsedMidiEvent.NoteOff(0, 64), events[3])
        assertEquals(ParsedMidiEvent.ControlChange(0, 74, 110), events[4])
        assertEquals(ParsedMidiEvent.TransportStart, events[5])
        assertEquals(ParsedMidiEvent.TransportStop, events[6])
    }
}
