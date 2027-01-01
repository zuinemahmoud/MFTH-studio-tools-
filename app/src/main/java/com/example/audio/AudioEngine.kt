package com.example.audio

import com.example.fx.FxSlot
import com.example.fx.MixerBus
import com.example.fx.MixerChannel
import com.example.instruments.BassParams
import com.example.instruments.BassPattern
import com.example.instruments.SynthParams
import com.example.instruments.SynthPattern
import com.example.sequencer.DrumKitType
import com.example.sequencer.PadParams
import com.example.sequencer.PatternData
import kotlinx.coroutines.flow.StateFlow

/**
 * Interface du moteur audio temps réel.
 * Permet d'isoler la couche audio de l'interface et des tests unitaires.
 */
interface AudioEngine {
    val stats: StateFlow<AudioEngineStats>
    val currentSampleRate: Int
    val nativeBurstFrames: Int get() = 256

    fun start()
    fun stopEngine()
    fun pauseForLifecycle()
    fun resumeForLifecycle()

    fun setPlaying(playing: Boolean, withCountIn: Boolean = false)
    fun stopAndReset()
    fun panic()

    fun triggerPad(padIndex: Int, velocity: Float, pitchCentsOffset: Float = 0f)
    fun bassNoteOn(midiNote: Int, centsOffset: Float = 0f, velocity: Float = 0.85f, accent: Boolean = false, slide: Boolean = false)
    fun bassNoteOff()
    fun synthNoteOn(midiNote: Int, centsOffset: Float = 0f, velocity: Float = 0.8f)
    fun synthNoteOff(midiNote: Int)
    fun synthReleaseAll()

    fun setTempo(bpm: Int)
    fun setSwing(swingPercent: Int)
    fun setMasterGain(gain: Float)
    fun setMetronomeEnabled(enabled: Boolean)
    fun setCountInEnabled(enabled: Boolean)
    fun setBufferFrames(frames: Int)
    fun setLowLatencyMode(enabled: Boolean)
    fun setBurstMultiplier(multiplier: Int) {}
    fun setAutoAdaptEnabled(enabled: Boolean) {}
    fun setPerformanceTierPref(tierId: String) {}
    fun setAudioFormatPref(formatId: String) {}
    fun applyAudioProfile(bufferFrames: Int, lowLatency: Boolean, burstMultiplier: Int) {
        setBurstMultiplier(burstMultiplier)
        setLowLatencyMode(lowLatency)
        setBufferFrames(bufferFrames)
    }
    fun setTestSineEnabled(enabled: Boolean) {}
    fun resetUnderrunCounter()

    fun updatePattern(pattern: PatternData)
    fun updatePads(pads: List<PadParams>)
    fun updateBass(params: BassParams, pattern: BassPattern)
    fun updateSynth(params: SynthParams, pattern: SynthPattern)
    fun updateMixer(channels: List<MixerChannel>)
    fun setArrangementStemMutes(muteDrums: Boolean, muteBass: Boolean, muteSynth: Boolean) {}
    fun updateFxRack(rack: Map<MixerBus, List<FxSlot>>)
    fun loadKit(kitType: DrumKitType)
    fun setCustomPadSample(padIndex: Int, pcm: FloatArray)
    fun clearCustomPadSample(padIndex: Int)
    fun clearAllCustomPadSamples()
    fun getCustomPadSamplesSnapshot(): Array<FloatArray?> = Array(com.example.sequencer.TOTAL_PADS) { null }
    fun previewSample(pcm: FloatArray)
    fun clearClipIndicator()

    /** Position exacte actuelle en pas (utile pour l'enregistrement live / quantification / tête de lecture en phase draw). */
    fun exactStepPosition(): Double

    // ---- Module Arrangeur (timeline native sample-accurate) ----
    fun updateArrangement(snapshot: com.example.arranger.ArrangerRuntimeSnapshot?) {}
    fun setSongPlaybackMode(enabled: Boolean) {}
    fun seekToSongSample(sampleFrame: Long) {}
    fun setSongLoopRegion(enabled: Boolean, startBar: Int, endBar: Int) {}
    fun exactSongSamplePosition(): Long = 0L
    fun exactSongBarIndex(): Int = 0

    fun release()
}
