package com.example.audio

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.os.Process
import androidx.core.content.ContextCompat
import com.example.fx.BusFxChainProcessor
import com.example.fx.FxSlot
import com.example.fx.MixerBus
import com.example.fx.MixerChannel
import com.example.fx.defaultFxRack
import com.example.fx.defaultMixerChannels
import com.example.instruments.ArpMode
import com.example.instruments.BassParams
import com.example.instruments.BassPattern
import com.example.instruments.BassSynthDsp
import com.example.instruments.PolySynthDsp
import com.example.instruments.SynthParams
import com.example.instruments.SynthPattern
import com.example.instruments.createStarterBassPattern
import com.example.instruments.createStarterSynthPattern
import com.example.music.MusicTheory
import com.example.sequencer.DrumKitType
import com.example.sequencer.MAX_BPM
import com.example.sequencer.MAX_STEPS
import com.example.sequencer.MIN_BPM
import com.example.sequencer.PadParams
import com.example.sequencer.PatternData
import com.example.sequencer.SequencerMath
import com.example.sequencer.TOTAL_PADS
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin
import kotlin.math.tanh

/**
 * Moteur audio temps réel PulseForge (Phase 2) :
 * - AudioTrack float32 basse latence sur thread URGENT_AUDIO
 * - Zéro allocation mémoire, zéro verrou bloquant, zéro I/O dans la boucle audio
 * - 32 voix batterie + Basse mono + Synthé polyphonique 8 voix + arpégiateur
 * - Mixeur 4 bus (Batterie, Basse, Synthé, Master) avecMute/Solo/Pan/Sends et vumètres
 * - 4 chaînes FX réordonnables (14 effets temps réel) + sidechain réel piloté par le Kick
 */
class AudioTrackEngine(
    context: Context,
    initialBufferFrames: Int = 512,
    initialLowLatency: Boolean = false,
) : AudioEngine {

    private val appContext = context.applicationContext
    private val audioManager = appContext.getSystemService(Context.AUDIO_SERVICE) as AudioManager

    override val currentSampleRate: Int = resolveNativeSampleRate()

    private val _stats = MutableStateFlow(AudioEngineStats(sampleRate = currentSampleRate, bufferFrames = initialBufferFrames))
    override val stats: StateFlow<AudioEngineStats> = _stats.asStateFlow()

    private val commandQueue = LockFreeCommandQueue(512)

    @Volatile private var running = false
    @Volatile private var restartRequested = false
    @Volatile private var targetBufferFrames = initialBufferFrames.coerceIn(128, 2048)
    @Volatile private var lowLatencyMode = initialLowLatency
    @Volatile private var pausedByLifecycle = false

    private var audioThread: Thread? = null
    private var focusRequest: AudioFocusRequest? = null
    private var receiverRegistered = false

    private val hasFocus = AtomicInteger(1)
    private val exactStepBits = AtomicLong(0L)
    private val patternAdvanceCounter = AtomicLong(0L)
    private val underrunBaseline = AtomicInteger(0)

    // Snapshots immuables échangés sans verrou
    private val kitSamplesRef = AtomicReference(DrumSynthesizer.synthesizeKit(DrumKitType.TR_808, currentSampleRate))
    private val customSamplesRef = AtomicReference(Array<FloatArray?>(TOTAL_PADS) { null })
    private val previewSampleRef = AtomicReference<FloatArray?>(null)
    private val metronomeAccent = DrumSynthesizer.synthesizeMetronomeClick(currentSampleRate, true)
    private val metronomeNormal = DrumSynthesizer.synthesizeMetronomeClick(currentSampleRate, false)
    private val patternSnapRef = AtomicReference(PatternSnapshot.empty())
    private val padSnapRef = AtomicReference(PadSnapshot.default())

    private val bassParamsRef = AtomicReference(BassParams())
    private val bassPatternRef = AtomicReference(createStarterBassPattern())
    private val synthParamsRef = AtomicReference(SynthParams())
    private val synthPatternRef = AtomicReference(createStarterSynthPattern())
    private val mixerChannelsRef = AtomicReference(defaultMixerChannels())
    private val fxRackRef = AtomicReference(defaultFxRack())

    private val becomingNoisyReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == AudioManager.ACTION_AUDIO_BECOMING_NOISY) {
                setPlaying(false)
            }
        }
    }

    private val focusChangeListener = AudioManager.OnAudioFocusChangeListener { focusChange ->
        when (focusChange) {
            AudioManager.AUDIOFOCUS_GAIN -> hasFocus.set(1)
            AudioManager.AUDIOFOCUS_LOSS,
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> {
                hasFocus.set(0)
                setPlaying(false)
            }
        }
    }

    private class PatternSnapshot(
        val lengthSteps: Int,
        val stepsPerBeat: Int,
        val beatsPerBar: Int,
        val trackLengths: IntArray,
        val active: BooleanArray,
        val velocity: FloatArray,
        val probability: FloatArray,
        val ratchet: IntArray,
        val microOffset: FloatArray,
        val pitchCents: FloatArray,
    ) {
        companion object {
            fun empty(): PatternSnapshot = PatternSnapshot(
                lengthSteps = 16,
                stepsPerBeat = 4,
                beatsPerBar = 4,
                trackLengths = IntArray(TOTAL_PADS) { 16 },
                active = BooleanArray(TOTAL_PADS * MAX_STEPS),
                velocity = FloatArray(TOTAL_PADS * MAX_STEPS) { 0.85f },
                probability = FloatArray(TOTAL_PADS * MAX_STEPS) { 1f },
                ratchet = IntArray(TOTAL_PADS * MAX_STEPS) { 1 },
                microOffset = FloatArray(TOTAL_PADS * MAX_STEPS),
                pitchCents = FloatArray(TOTAL_PADS * MAX_STEPS),
            )

            fun fromPattern(pattern: PatternData): PatternSnapshot {
                val total = TOTAL_PADS * MAX_STEPS
                val trkLen = IntArray(TOTAL_PADS) { pattern.safeLength }
                val active = BooleanArray(total)
                val vel = FloatArray(total) { 0.85f }
                val prob = FloatArray(total) { 1f }
                val ratch = IntArray(total) { 1 }
                val micro = FloatArray(total)
                val pitch = FloatArray(total)
                for (p in 0 until TOTAL_PADS) {
                    val track = pattern.track(p)
                    trkLen[p] = track.safeLength
                    val base = p * MAX_STEPS
                    for (s in 0 until MAX_STEPS) {
                        val st = track.stepAt(s)
                        val idx = base + s
                        active[idx] = st.active
                        vel[idx] = st.velocity.coerceIn(0.05f, 1f)
                        prob[idx] = st.probability.coerceIn(0f, 1f)
                        ratch[idx] = st.ratchet.coerceIn(1, 8)
                        micro[idx] = st.microOffset.coerceIn(-0.45f, 0.45f)
                        pitch[idx] = st.pitchCents.coerceIn(-2400f, 2400f)
                    }
                }
                return PatternSnapshot(
                    lengthSteps = pattern.safeLength,
                    stepsPerBeat = pattern.timeSignature.stepsPerBeat,
                    beatsPerBar = pattern.timeSignature.beatsPerBar,
                    trackLengths = trkLen,
                    active = active,
                    velocity = vel,
                    probability = prob,
                    ratchet = ratch,
                    microOffset = micro,
                    pitchCents = pitch,
                )
            }
        }
    }

    private class PadSnapshot(
        val volume: FloatArray,
        val pan: FloatArray,
        val pitchCents: FloatArray,
        val trimStart: FloatArray,
        val trimEnd: FloatArray,
        val attackSamples: FloatArray,
        val holdSamples: FloatArray,
        val decaySamples: FloatArray,
        val filterCutoffHz: FloatArray,
        val filterRes: FloatArray,
        val drive: FloatArray,
        val reverse: BooleanArray,
        val loop: BooleanArray,
        val chokeGroup: IntArray,
        val sendA: FloatArray,
        val sendB: FloatArray,
        val muted: BooleanArray,
        val solo: BooleanArray,
        val anySolo: Boolean,
    ) {
        companion object {
            fun default(): PadSnapshot = PadSnapshot(
                volume = FloatArray(TOTAL_PADS) { 0.85f },
                pan = FloatArray(TOTAL_PADS),
                pitchCents = FloatArray(TOTAL_PADS),
                trimStart = FloatArray(TOTAL_PADS),
                trimEnd = FloatArray(TOTAL_PADS) { 1f },
                attackSamples = FloatArray(TOTAL_PADS) { 48f },
                holdSamples = FloatArray(TOTAL_PADS) { 960f },
                decaySamples = FloatArray(TOTAL_PADS) { 21600f },
                filterCutoffHz = FloatArray(TOTAL_PADS) { 18000f },
                filterRes = FloatArray(TOTAL_PADS) { 0.1f },
                drive = FloatArray(TOTAL_PADS),
                reverse = BooleanArray(TOTAL_PADS),
                loop = BooleanArray(TOTAL_PADS),
                chokeGroup = IntArray(TOTAL_PADS),
                sendA = FloatArray(TOTAL_PADS),
                sendB = FloatArray(TOTAL_PADS),
                muted = BooleanArray(TOTAL_PADS),
                solo = BooleanArray(TOTAL_PADS),
                anySolo = false,
            )

            fun fromPads(pads: List<PadParams>, sampleRate: Int): PadSnapshot {
                val srMs = sampleRate / 1000f
                val anySolo = pads.any { it.solo }
                return PadSnapshot(
                    volume = FloatArray(TOTAL_PADS) { pads.getOrNull(it)?.volume ?: 0.85f },
                    pan = FloatArray(TOTAL_PADS) { pads.getOrNull(it)?.pan ?: 0f },
                    pitchCents = FloatArray(TOTAL_PADS) { pads.getOrNull(it)?.totalPitchCents ?: 0f },
                    trimStart = FloatArray(TOTAL_PADS) { (pads.getOrNull(it)?.trimStart ?: 0f).coerceIn(0f, 0.95f) },
                    trimEnd = FloatArray(TOTAL_PADS) { (pads.getOrNull(it)?.trimEnd ?: 1f).coerceIn(0.05f, 1f) },
                    attackSamples = FloatArray(TOTAL_PADS) { ((pads.getOrNull(it)?.attackMs ?: 1f) * srMs).coerceAtLeast(24f) },
                    holdSamples = FloatArray(TOTAL_PADS) { ((pads.getOrNull(it)?.holdMs ?: 20f) * srMs).coerceAtLeast(0f) },
                    decaySamples = FloatArray(TOTAL_PADS) { ((pads.getOrNull(it)?.decayMs ?: 450f) * srMs).coerceAtLeast(64f) },
                    filterCutoffHz = FloatArray(TOTAL_PADS) { (pads.getOrNull(it)?.filterCutoffHz ?: 18000f).coerceIn(80f, 18000f) },
                    filterRes = FloatArray(TOTAL_PADS) { (pads.getOrNull(it)?.filterResonance ?: 0.1f).coerceIn(0f, 0.9f) },
                    drive = FloatArray(TOTAL_PADS) { (pads.getOrNull(it)?.drive ?: 0f).coerceIn(0f, 1f) },
                    reverse = BooleanArray(TOTAL_PADS) { pads.getOrNull(it)?.reverse ?: false },
                    loop = BooleanArray(TOTAL_PADS) { pads.getOrNull(it)?.loop ?: false },
                    chokeGroup = IntArray(TOTAL_PADS) { pads.getOrNull(it)?.chokeGroup ?: 0 },
                    sendA = FloatArray(TOTAL_PADS) { (pads.getOrNull(it)?.sendA ?: 0f).coerceIn(0f, 1f) },
                    sendB = FloatArray(TOTAL_PADS) { (pads.getOrNull(it)?.sendB ?: 0f).coerceIn(0f, 1f) },
                    muted = BooleanArray(TOTAL_PADS) { pads.getOrNull(it)?.muted ?: false },
                    solo = BooleanArray(TOTAL_PADS) { pads.getOrNull(it)?.solo ?: false },
                    anySolo = anySolo,
                )
            }
        }
    }

    private class Voice {
        @JvmField var active = false
        @JvmField var isMetronome = false
        @JvmField var padIndex = 0
        @JvmField var chokeGroup = 0
        @JvmField var age = 0L
        @JvmField var sample: FloatArray = EMPTY_SAMPLES
        @JvmField var pos = 0.0
        @JvmField var startPos = 0.0
        @JvmField var endPos = 0.0
        @JvmField var stepRate = 1.0
        @JvmField var reverse = false
        @JvmField var loop = false
        @JvmField var gainL = 0.7f
        @JvmField var gainR = 0.7f
        @JvmField var sendA = 0f
        @JvmField var sendB = 0f
        @JvmField var drive = 0f
        @JvmField var filterBypass = true
        @JvmField var filterAlpha = 0.5f
        @JvmField var filterRes = 0.7f
        @JvmField var filterLp = 0f
        @JvmField var filterBp = 0f
        @JvmField var envStage = 0
        @JvmField var envPos = 0f
        @JvmField var envLevel = 0f
        @JvmField var attackSamples = 48f
        @JvmField var holdSamples = 480f
        @JvmField var decaySamples = 16000f
        @JvmField var fadeSamples = 96f
    }

    private class ScheduledHit {
        @JvmField var active = false
        @JvmField var framesRemaining = 0L
        @JvmField var padIndex = 0
        @JvmField var velocity = 0.85f
        @JvmField var pitchCents = 0f
    }

    override fun start() {
        if (running) return
        running = true
        registerNoisyReceiver()
        requestAudioFocus()
        audioThread = Thread(::audioLoop, "PulseForge-Audio").apply {
            isDaemon = true
            start()
        }
    }

    override fun stopEngine() {
        running = false
        audioThread?.join(1500)
        audioThread = null
        unregisterNoisyReceiver()
        abandonAudioFocus()
    }

    override fun pauseForLifecycle() {
        pausedByLifecycle = true
        setPlaying(false)
    }

    override fun resumeForLifecycle() {
        pausedByLifecycle = false
        if (running && hasFocus.get() == 0) {
            requestAudioFocus()
        }
    }

    override fun setPlaying(playing: Boolean, withCountIn: Boolean) {
        if (playing) requestAudioFocus()
        commandQueue.enqueue(
            LockFreeCommandQueue.Type.SET_PLAYING,
            intArg = if (playing) 1 else 0,
            floatArg1 = if (withCountIn) 1f else 0f,
        )
    }

    override fun stopAndReset() {
        commandQueue.enqueue(LockFreeCommandQueue.Type.STOP_RESET)
    }

    override fun panic() {
        commandQueue.enqueue(LockFreeCommandQueue.Type.PANIC)
    }

    override fun triggerPad(padIndex: Int, velocity: Float, pitchCentsOffset: Float) {
        if (padIndex !in 0 until TOTAL_PADS) return
        if (hasFocus.get() == 0) requestAudioFocus()
        commandQueue.enqueue(
            LockFreeCommandQueue.Type.TRIGGER_PAD,
            intArg = padIndex,
            floatArg1 = velocity.coerceIn(0.05f, 1f),
            floatArg2 = pitchCentsOffset.coerceIn(-2400f, 2400f),
        )
    }

    override fun bassNoteOn(midiNote: Int, centsOffset: Float, velocity: Float, accent: Boolean, slide: Boolean) {
        if (hasFocus.get() == 0) requestAudioFocus()
        val packedFlags = (if (accent) 1 else 0) or (if (slide) 2 else 0)
        commandQueue.enqueue(
            LockFreeCommandQueue.Type.BASS_NOTE_ON,
            intArg = midiNote.coerceIn(12, 96) or (packedFlags shl 8),
            floatArg1 = centsOffset,
            floatArg2 = velocity.coerceIn(0.05f, 1f),
        )
    }

    override fun bassNoteOff() {
        commandQueue.enqueue(LockFreeCommandQueue.Type.BASS_NOTE_OFF)
    }

    override fun synthNoteOn(midiNote: Int, centsOffset: Float, velocity: Float) {
        if (hasFocus.get() == 0) requestAudioFocus()
        commandQueue.enqueue(
            LockFreeCommandQueue.Type.SYNTH_NOTE_ON,
            intArg = midiNote.coerceIn(24, 108),
            floatArg1 = centsOffset,
            floatArg2 = velocity.coerceIn(0.05f, 1f),
        )
    }

    override fun synthNoteOff(midiNote: Int) {
        commandQueue.enqueue(LockFreeCommandQueue.Type.SYNTH_NOTE_OFF, intArg = midiNote)
    }

    override fun synthReleaseAll() {
        commandQueue.enqueue(LockFreeCommandQueue.Type.SYNTH_ALL_OFF)
    }

    override fun setTempo(bpm: Int) {
        commandQueue.enqueue(LockFreeCommandQueue.Type.SET_TEMPO, intArg = bpm.coerceIn(MIN_BPM, MAX_BPM))
    }

    override fun setSwing(swingPercent: Int) {
        commandQueue.enqueue(LockFreeCommandQueue.Type.SET_SWING, intArg = swingPercent.coerceIn(50, 75))
    }

    override fun setMasterGain(gain: Float) {
        commandQueue.enqueue(LockFreeCommandQueue.Type.SET_MASTER_GAIN, floatArg1 = gain.coerceIn(0f, 1.2f))
    }

    override fun setMetronomeEnabled(enabled: Boolean) {
        commandQueue.enqueue(LockFreeCommandQueue.Type.SET_METRONOME, intArg = if (enabled) 1 else 0)
    }

    override fun setCountInEnabled(enabled: Boolean) {
        commandQueue.enqueue(LockFreeCommandQueue.Type.SET_COUNT_IN, intArg = if (enabled) 1 else 0)
    }

    override fun setBufferFrames(frames: Int) {
        targetBufferFrames = frames.coerceIn(128, 2048)
        restartRequested = true
    }

    override fun setLowLatencyMode(enabled: Boolean) {
        lowLatencyMode = enabled
        restartRequested = true
    }

    override fun resetUnderrunCounter() {
        commandQueue.enqueue(LockFreeCommandQueue.Type.RESET_UNDERRUNS)
    }

    override fun updatePattern(pattern: PatternData) {
        patternSnapRef.set(PatternSnapshot.fromPattern(pattern))
    }

    override fun updatePads(pads: List<PadParams>) {
        padSnapRef.set(PadSnapshot.fromPads(pads, currentSampleRate))
    }

    override fun updateBass(params: BassParams, pattern: BassPattern) {
        bassParamsRef.set(params)
        bassPatternRef.set(pattern)
    }

    override fun updateSynth(params: SynthParams, pattern: SynthPattern) {
        synthParamsRef.set(params)
        synthPatternRef.set(pattern)
    }

    override fun updateMixer(channels: List<MixerChannel>) {
        mixerChannelsRef.set(channels)
    }

    override fun updateFxRack(rack: Map<MixerBus, List<FxSlot>>) {
        fxRackRef.set(rack)
    }

    override fun loadKit(kitType: DrumKitType) {
        val synthesized = DrumSynthesizer.synthesizeKit(kitType, currentSampleRate)
        kitSamplesRef.set(synthesized)
    }

    override fun setCustomPadSample(padIndex: Int, pcm: FloatArray) {
        if (padIndex !in 0 until TOTAL_PADS || pcm.isEmpty()) return
        val next = customSamplesRef.get().copyOf()
        next[padIndex] = pcm
        customSamplesRef.set(next)
    }

    override fun clearCustomPadSample(padIndex: Int) {
        if (padIndex !in 0 until TOTAL_PADS) return
        val next = customSamplesRef.get().copyOf()
        next[padIndex] = null
        customSamplesRef.set(next)
    }

    override fun clearAllCustomPadSamples() {
        customSamplesRef.set(Array(TOTAL_PADS) { null })
    }

    override fun getCustomPadSamplesSnapshot(): Array<FloatArray?> {
        return customSamplesRef.get().copyOf()
    }

    override fun previewSample(pcm: FloatArray) {
        if (pcm.isEmpty()) return
        previewSampleRef.set(pcm)
        commandQueue.enqueue(LockFreeCommandQueue.Type.PREVIEW_SAMPLE)
    }

    override fun clearClipIndicator() {
        commandQueue.enqueue(LockFreeCommandQueue.Type.CLEAR_CLIP)
    }

    override fun exactStepPosition(): Double = java.lang.Double.longBitsToDouble(exactStepBits.get())

    override fun release() {
        stopEngine()
    }

    private fun resolveNativeSampleRate(): Int {
        val prop = audioManager.getProperty(AudioManager.PROPERTY_OUTPUT_SAMPLE_RATE)?.toIntOrNull()
        return when (prop) {
            44100, 48000 -> prop
            else -> 48000
        }
    }

    private fun requestAudioFocus() {
        runCatching {
            val attrs = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                .build()
            val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                .setAudioAttributes(attrs)
                .setOnAudioFocusChangeListener(focusChangeListener)
                .build()
            focusRequest = req
            val result = audioManager.requestAudioFocus(req)
            hasFocus.set(if (result == AudioManager.AUDIOFOCUS_REQUEST_GRANTED) 1 else 0)
        }
    }

    private fun abandonAudioFocus() {
        runCatching {
            focusRequest?.let { audioManager.abandonAudioFocusRequest(it) }
        }
        focusRequest = null
    }

    private fun registerNoisyReceiver() {
        if (receiverRegistered) return
        runCatching {
            val filter = IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY)
            ContextCompat.registerReceiver(
                appContext,
                becomingNoisyReceiver,
                filter,
                ContextCompat.RECEIVER_NOT_EXPORTED,
            )
            receiverRegistered = true
        }
    }

    private fun unregisterNoisyReceiver() {
        if (!receiverRegistered) return
        try {
            appContext.unregisterReceiver(becomingNoisyReceiver)
        } catch (_: IllegalArgumentException) { }
        receiverRegistered = false
    }

    private fun buildAudioTrack(requestedFrames: Int, lowLatency: Boolean): AudioTrack {
        val rawMinBytes = AudioTrack.getMinBufferSize(
            currentSampleRate,
            AudioFormat.CHANNEL_OUT_STEREO,
            AudioFormat.ENCODING_PCM_FLOAT,
        )
        // Stereo Float32 = 8 bytes/frame ; prévoir un tampon anneau généreux pour éviter tout underrun
        val hardwareMinBytes = if (rawMinBytes > 0) rawMinBytes else 8192
        val minBytes = hardwareMinBytes.coerceAtLeast(requestedFrames * 8)
        val blockMultiplier = if (lowLatency) 3 else 4
        val desiredBytes = maxOf(requestedFrames * blockMultiplier * 8, hardwareMinBytes * 2)

        fun createTrack(bytes: Int, perfMode: Int): AudioTrack {
            return AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build(),
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setSampleRate(currentSampleRate)
                        .setEncoding(AudioFormat.ENCODING_PCM_FLOAT)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_STEREO)
                        .build(),
                )
                .setBufferSizeInBytes(bytes)
                .setTransferMode(AudioTrack.MODE_STREAM)
                .setPerformanceMode(perfMode)
                .build()
        }

        // Ne jamais utiliser PERFORMANCE_MODE_POWER_SAVING (génère des micro-coupures OS en temps réel)
        val primaryMode = if (lowLatency) {
            AudioTrack.PERFORMANCE_MODE_LOW_LATENCY
        } else {
            AudioTrack.PERFORMANCE_MODE_NONE
        }
        val primary = runCatching { createTrack(desiredBytes, primaryMode) }.getOrNull()
        if (primary != null && primary.state == AudioTrack.STATE_INITIALIZED) {
            return primary
        }
        runCatching { primary?.release() }

        // Fallback sûr en mode standard avec tampon doublé
        val safeBytes = maxOf(desiredBytes * 2, minBytes * 2)
        return createTrack(safeBytes, AudioTrack.PERFORMANCE_MODE_NONE)
    }

    private fun audioLoop() {
        Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_AUDIO)

        val voices = Array(MAX_VOICES) { Voice() }
        val scheduled = Array(MAX_SCHEDULED_HITS) { ScheduledHit() }
        val cmd = LockFreeCommandQueue.Command()

        // Instruments Phase 2 pré-alloués
        val bassDsp = BassSynthDsp(currentSampleRate)
        val synthDsp = PolySynthDsp(currentSampleRate)

        // Processeurs FX pré-alloués par bus
        val drumsFx = BusFxChainProcessor(currentSampleRate, 4)
        val bassFx = BusFxChainProcessor(currentSampleRate, 4)
        val synthFx = BusFxChainProcessor(currentSampleRate, 4)
        val masterFx = BusFxChainProcessor(currentSampleRate, 4)

        // Buffers Aux FX partagés pré-alloués
        val maxDelaySamples = (currentSampleRate * 1.5).toInt()
        val delayL = FloatArray(maxDelaySamples)
        val delayR = FloatArray(maxDelaySamples)
        var delayWrite = 0

        val combSizes = intArrayOf(
            (currentSampleRate * 0.0297).toInt().coerceAtLeast(64),
            (currentSampleRate * 0.0371).toInt().coerceAtLeast(64),
            (currentSampleRate * 0.0411).toInt().coerceAtLeast(64),
            (currentSampleRate * 0.0437).toInt().coerceAtLeast(64),
        )
        val combsL = Array(4) { FloatArray(combSizes[it]) }
        val combsR = Array(4) { FloatArray(combSizes[it] + 23) }
        val combIdxL = IntArray(4)
        val combIdxR = IntArray(4)
        val combFb = 0.72f
        val combDamp = 0.25f
        val combStoreL = FloatArray(4)
        val combStoreR = FloatArray(4)

        var track: AudioTrack? = runCatching { buildAudioTrack(targetBufferFrames, lowLatencyMode) }.getOrNull()
        var actualBlockFrames = targetBufferFrames.coerceIn(128, 2048)
        var outBuffer = FloatArray(actualBlockFrames * 2)
        if (track?.state == AudioTrack.STATE_INITIALIZED) {
            runCatching { track.play() }
        } else {
            runCatching { track?.release() }
            track = null
        }

        var isPlaying = false
        var isCountingIn = false
        var countInRemainingSteps = 0
        var countInBeatRemaining = 0
        var bpm = 120
        var swingPercent = 50
        var masterGain = 0.88f
        var metronomeEnabled = false
        var countInEnabled = false

        var stepSampleAccum = 0.0
        var globalStep = -1L
        var currentPatternStep = -1
        var barCount = 0L
        var voiceAgeCounter = 0L
        var rngState = 0x123456789ABCDEFuL
        var sidechainEnv = 0f
        var arpStepCounter = 0

        var drumsPeakHold = 0f
        var bassPeakHold = 0f
        var synthPeakHold = 0f
        var masterPeakHold = 0f
        var clipFlag = false
        var lastStatsPushNs = 0L
        var cpuLoadEma = 0f
        var dcPrevInL = 0f
        var dcPrevOutL = 0f
        var dcPrevInR = 0f
        var dcPrevOutR = 0f

        fun nextRandFloat(): Float {
            rngState = rngState xor (rngState shr 12)
            rngState = rngState xor (rngState shl 25)
            rngState = rngState xor (rngState shr 27)
            val v = (rngState * 2685821657736338717uL) shr 40
            return (v.toFloat() / 16777216f)
        }

        fun allocateVoice(chokeGroup: Int): Voice {
            if (chokeGroup > 0) {
                for (v in voices) {
                    if (v.active && !v.isMetronome && v.chokeGroup == chokeGroup && v.envStage != 3) {
                        v.envStage = 3
                        v.envPos = 0f
                        v.fadeSamples = (currentSampleRate * 0.003f).coerceAtLeast(32f)
                    }
                }
            }
            for (v in voices) {
                if (!v.active) return v
            }
            var chosen = voices[0]
            var lowestScore = Float.MAX_VALUE
            for (v in voices) {
                val score = v.envLevel + (if (v.envStage == 3) -2f else 0f)
                if (score < lowestScore || (score == lowestScore && v.age < chosen.age)) {
                    lowestScore = score
                    chosen = v
                }
            }
            return chosen
        }

        fun spawnPadVoice(padIndex: Int, velocity: Float, pitchCentsOffset: Float) {
            val pads = padSnapRef.get()
            if (pads.anySolo && !pads.solo[padIndex]) return
            if (!pads.anySolo && pads.muted[padIndex]) return
            val samples = kitSamplesRef.get()
            val buf = customSamplesRef.get()[padIndex] ?: samples[padIndex]
            if (buf.isEmpty()) return

            // Le Kick (pad 0 ou pad 16) déclenche le ducking Sidechain
            if (padIndex == 0 || padIndex == 16) {
                sidechainEnv = 1f
            }

            val v = allocateVoice(pads.chokeGroup[padIndex])
            val len = buf.size
            val sStart = (pads.trimStart[padIndex] * len).toDouble().coerceIn(0.0, (len - 2).toDouble())
            val sEnd = (pads.trimEnd[padIndex] * len).toDouble().coerceIn(sStart + 2.0, (len - 1).toDouble())
            val rev = pads.reverse[padIndex]
            val totalCents = pads.pitchCents[padIndex] + pitchCentsOffset
            val rate = SequencerMath.pitchRatioFromCents(totalCents).toDouble()

            val pan = pads.pan[padIndex].coerceIn(-1f, 1f)
            val angle = ((pan + 1f) * 0.25f) * PI
            val gain = velocity.coerceIn(0.05f, 1f) * pads.volume[padIndex]

            v.active = true
            v.isMetronome = false
            v.padIndex = padIndex
            v.chokeGroup = pads.chokeGroup[padIndex]
            v.age = ++voiceAgeCounter
            v.sample = buf
            v.startPos = sStart
            v.endPos = sEnd
            v.pos = if (rev) sEnd else sStart
            v.stepRate = rate
            v.reverse = rev
            v.loop = pads.loop[padIndex]
            v.gainL = (gain * cos(angle)).toFloat()
            v.gainR = (gain * sin(angle)).toFloat()
            v.sendA = pads.sendA[padIndex]
            v.sendB = pads.sendB[padIndex]
            v.drive = pads.drive[padIndex]
            val cutoff = pads.filterCutoffHz[padIndex].coerceIn(80f, 18000f)
            v.filterBypass = cutoff >= 17500f
            val fc = cutoff.coerceAtMost(currentSampleRate * 0.44f)
            v.filterAlpha = sin(PI * fc / currentSampleRate).toFloat().coerceIn(0.005f, 0.72f)
            v.filterRes = (1f - pads.filterRes[padIndex] * 0.82f).coerceIn(0.22f, 1f)
            v.filterLp = 0f
            v.filterBp = 0f
            v.envStage = 0
            v.envPos = 0f
            v.envLevel = 0f
            v.attackSamples = pads.attackSamples[padIndex].coerceAtLeast(24f)
            v.holdSamples = pads.holdSamples[padIndex]
            v.decaySamples = pads.decaySamples[padIndex]
        }

        fun spawnMetronomeVoice(accent: Boolean) {
            val buf = if (accent) metronomeAccent else metronomeNormal
            val v = allocateVoice(0)
            v.active = true
            v.isMetronome = true
            v.padIndex = -1
            v.chokeGroup = 0
            v.age = ++voiceAgeCounter
            v.sample = buf
            v.startPos = 0.0
            v.endPos = (buf.size - 1).toDouble()
            v.pos = 0.0
            v.stepRate = 1.0
            v.reverse = false
            v.loop = false
            v.gainL = 0.65f
            v.gainR = 0.65f
            v.sendA = 0f
            v.sendB = 0f
            v.drive = 0f
            v.filterBypass = true
            v.filterAlpha = 0.5f
            v.filterRes = 0.9f
            v.filterLp = 0f
            v.filterBp = 0f
            v.envStage = 0
            v.envPos = 0f
            v.envLevel = 0f
            v.attackSamples = 24f
            v.holdSamples = buf.size.toFloat()
            v.decaySamples = 256f
        }

        fun spawnPreviewVoice(buf: FloatArray) {
            if (buf.isEmpty()) return
            val v = allocateVoice(0)
            v.active = true
            v.isMetronome = true
            v.padIndex = -1
            v.chokeGroup = 0
            v.age = ++voiceAgeCounter
            v.sample = buf
            v.startPos = 0.0
            v.endPos = (buf.size - 1).toDouble()
            v.pos = 0.0
            v.stepRate = 1.0
            v.reverse = false
            v.loop = false
            v.gainL = 0.82f
            v.gainR = 0.82f
            v.sendA = 0f
            v.sendB = 0f
            v.drive = 0f
            v.filterBypass = true
            v.filterAlpha = 0.5f
            v.filterRes = 0.9f
            v.filterLp = 0f
            v.filterBp = 0f
            v.envStage = 0
            v.envPos = 0f
            v.envLevel = 0f
            v.attackSamples = 32f
            v.holdSamples = buf.size.toFloat()
            v.decaySamples = 256f
        }

        fun scheduleHit(delayFrames: Long, padIndex: Int, velocity: Float, pitchCents: Float) {
            if (delayFrames <= 0L) {
                spawnPadVoice(padIndex, velocity, pitchCents)
                return
            }
            for (sh in scheduled) {
                if (!sh.active) {
                    sh.active = true
                    sh.framesRemaining = delayFrames
                    sh.padIndex = padIndex
                    sh.velocity = velocity
                    sh.pitchCents = pitchCents
                    return
                }
            }
        }

        fun killAllVoices(clearDelay: Boolean) {
            for (v in voices) {
                v.active = false
                v.envLevel = 0f
            }
            for (sh in scheduled) {
                sh.active = false
            }
            bassDsp.reset()
            synthDsp.panic()
            if (clearDelay) {
                delayL.fill(0f)
                delayR.fill(0f)
                drumsFx.clear()
                bassFx.clear()
                synthFx.clear()
                masterFx.clear()
                for (c in 0 until 4) {
                    combsL[c].fill(0f)
                    combsR[c].fill(0f)
                    combStoreL[c] = 0f
                    combStoreR[c] = 0f
                }
                dcPrevInL = 0f
                dcPrevOutL = 0f
                dcPrevInR = 0f
                dcPrevOutR = 0f
            }
        }

        fun triggerSequencerStep(stepNum: Long, samplesPerStep: Double) {
            val pat = patternSnapRef.get()
            if (isCountingIn) {
                val beatIdx = (stepNum % pat.stepsPerBeat == 0L)
                if (beatIdx) {
                    spawnMetronomeVoice(stepNum == 0L)
                    countInBeatRemaining = (countInRemainingSteps / pat.stepsPerBeat).coerceAtLeast(1)
                }
                countInRemainingSteps--
                if (countInRemainingSteps <= 0) {
                    isCountingIn = false
                    countInBeatRemaining = 0
                    globalStep = -1L
                    stepSampleAccum = 0.0
                }
                return
            }

            currentPatternStep = (stepNum % pat.lengthSteps).toInt()
            if (currentPatternStep == 0 && stepNum > 0L) {
                barCount++
                patternAdvanceCounter.incrementAndGet()
            }

            if (metronomeEnabled && (currentPatternStep % pat.stepsPerBeat == 0)) {
                spawnMetronomeVoice(currentPatternStep == 0)
            }

            val swingFrac = SequencerMath.swingOffsetFraction(currentPatternStep, swingPercent)

            // 1) Batterie (32 pistes polyrythmiques)
            for (p in 0 until TOTAL_PADS) {
                val trkLen = pat.trackLengths[p]
                val trkStep = (stepNum % trkLen).toInt()
                val idx = p * MAX_STEPS + trkStep
                if (!pat.active[idx]) continue
                val prob = pat.probability[idx]
                if (prob < 0.999f && nextRandFloat() > prob) continue

                val vel = pat.velocity[idx]
                val micro = pat.microOffset[idx].toDouble()
                val pitch = pat.pitchCents[idx]
                val ratch = pat.ratchet[idx]
                val baseDelayFrames = ((swingFrac + micro) * samplesPerStep).toLong().coerceAtLeast(0L)

                if (ratch <= 1) {
                    scheduleHit(baseDelayFrames, p, vel, pitch)
                } else {
                    val subInterval = samplesPerStep / ratch.toDouble()
                    for (r in 0 until ratch) {
                        val subDelay = baseDelayFrames + (r * subInterval).toLong()
                        val subVel = (vel * (1f - r * 0.06f)).coerceAtLeast(0.25f)
                        scheduleHit(subDelay, p, subVel, pitch)
                    }
                }
            }

            // 2) Basse monophonique
            val bassPat = bassPatternRef.get()
            val bassStepIdx = (stepNum % bassPat.safeLength).toInt()
            val bs = bassPat.stepAt(bassStepIdx)
            if (bs.active) {
                val gateSamples = (bs.gateSteps * samplesPerStep).toLong().coerceAtLeast(128L)
                bassDsp.noteOn(
                    midiNote = bs.midiNote,
                    centsOffset = bs.centsOffset,
                    velocity = bs.velocity,
                    accent = bs.accent,
                    slide = bs.slide,
                    gateSamples = gateSamples,
                )
            }

            // 3) Synthé polyphonique 8 voix (+ arpégiateur)
            val sParams = synthParamsRef.get()
            val sPat = synthPatternRef.get()
            val sStepIdx = (stepNum % sPat.safeLength).toInt()
            val ss = sPat.stepAt(sStepIdx)
            if (ss.active) {
                val gateSamples = (ss.gateSteps * samplesPerStep).toLong().coerceAtLeast(256L)
                if (ss.isChord) {
                    val chord = MusicTheory.buildChord(sParams.rootNote, sParams.scale, 3, ss.chordDegree, includeSeventh = false)
                    if (sParams.arpMode == ArpMode.OFF) {
                        for (cIdx in chord.indices) {
                            val pair = chord[cIdx]
                            synthDsp.noteOn(pair.first, pair.second, ss.velocity, gateSamples)
                        }
                    } else {
                        val pickIdx = when (sParams.arpMode) {
                            ArpMode.UP -> arpStepCounter % chord.size
                            ArpMode.DOWN -> (chord.size - 1) - (arpStepCounter % chord.size)
                            ArpMode.UP_DOWN -> {
                                val span = (chord.size * 2 - 2).coerceAtLeast(1)
                                val pos = arpStepCounter % span
                                if (pos < chord.size) pos else span - pos
                            }
                            ArpMode.RANDOM -> (nextRandFloat() * chord.size).toInt().coerceIn(0, chord.size - 1)
                            ArpMode.OFF -> 0
                        }
                        arpStepCounter++
                        val pair = chord[pickIdx]
                        synthDsp.noteOn(pair.first, pair.second, ss.velocity, (samplesPerStep * 1.1).toLong())
                    }
                } else {
                    val notePair = MusicTheory.scaleDegreeToMidiCents(sParams.rootNote, sParams.scale, 4, ss.chordDegree)
                    synthDsp.noteOn(notePair.first, notePair.second, ss.velocity, gateSamples)
                }
            }
        }

        val emptyFxSlots = emptyList<FxSlot>()

        try {
        while (running) {
            if (restartRequested || track == null || track.state != AudioTrack.STATE_INITIALIZED) {
                restartRequested = false
                try {
                    track?.stop()
                    track?.release()
                } catch (_: Exception) { }
                track = runCatching { buildAudioTrack(targetBufferFrames, lowLatencyMode) }.getOrNull()
                actualBlockFrames = targetBufferFrames.coerceIn(128, 2048)
                if (outBuffer.size != actualBlockFrames * 2) {
                    outBuffer = FloatArray(actualBlockFrames * 2)
                }
                dcPrevInL = 0f
                dcPrevOutL = 0f
                dcPrevInR = 0f
                dcPrevOutR = 0f
                if (track != null && track.state == AudioTrack.STATE_INITIALIZED) {
                    runCatching { track.play() }
                    underrunBaseline.set(runCatching { track.underrunCount }.getOrDefault(0))
                } else {
                    runCatching { track?.release() }
                    track = null
                    runCatching { Thread.sleep(80L) }
                    continue
                }
            }

            val blockStartNs = System.nanoTime()

            // Synchronise les snapshots paramètres une fois par bloc audio (rapide & sans verrou)
            bassDsp.applyParams(bassParamsRef.get())
            synthDsp.applyParams(synthParamsRef.get())
            synthDsp.setBpm(bpm)

            val mixerList = mixerChannelsRef.get()
            var chDrums = mixerList.getOrNull(0)
            var chBass = mixerList.getOrNull(1)
            var chSynth = mixerList.getOrNull(2)
            var chMaster = mixerList.getOrNull(3)
            val anyBusSolo = (chDrums?.solo == true) || (chBass?.solo == true) || (chSynth?.solo == true)

            val rack = fxRackRef.get()
            val fxDrumsSlots = rack[MixerBus.DRUMS] ?: emptyFxSlots
            val fxBassSlots = rack[MixerBus.BASS] ?: emptyFxSlots
            val fxSynthSlots = rack[MixerBus.SYNTH] ?: emptyFxSlots
            val fxMasterSlots = rack[MixerBus.MASTER] ?: emptyFxSlots

            // Traitement de la file de commandes sans verrou
            while (commandQueue.poll(cmd)) {
                when (cmd.type) {
                    LockFreeCommandQueue.Type.TRIGGER_PAD -> spawnPadVoice(cmd.intArg, cmd.floatArg1, cmd.floatArg2)
                    LockFreeCommandQueue.Type.BASS_NOTE_ON -> {
                        val midi = cmd.intArg and 0xFF
                        val flags = cmd.intArg shr 8
                        val acc = (flags and 1) != 0
                        val sld = (flags and 2) != 0
                        bassDsp.noteOn(midi, cmd.floatArg1, cmd.floatArg2, acc, sld, gateSamples = 0L)
                    }
                    LockFreeCommandQueue.Type.BASS_NOTE_OFF -> bassDsp.noteOff()
                    LockFreeCommandQueue.Type.SYNTH_NOTE_ON -> synthDsp.noteOn(cmd.intArg, cmd.floatArg1, cmd.floatArg2, gateSamples = 0L)
                    LockFreeCommandQueue.Type.SYNTH_NOTE_OFF -> synthDsp.noteOff(cmd.intArg)
                    LockFreeCommandQueue.Type.SYNTH_ALL_OFF -> synthDsp.releaseAllNotes()
                    LockFreeCommandQueue.Type.SET_PLAYING -> {
                        val wantPlay = cmd.intArg == 1
                        val withCi = cmd.floatArg1 > 0.5f
                        if (wantPlay && !isPlaying) {
                            isPlaying = true
                            globalStep = -1L
                            stepSampleAccum = SequencerMath.samplesPerStepDouble(currentSampleRate, bpm, patternSnapRef.get().stepsPerBeat)
                            if (withCi || countInEnabled) {
                                val pat = patternSnapRef.get()
                                isCountingIn = true
                                countInRemainingSteps = pat.beatsPerBar * pat.stepsPerBeat
                                countInBeatRemaining = pat.beatsPerBar
                            } else {
                                isCountingIn = false
                                countInBeatRemaining = 0
                            }
                        } else if (!wantPlay) {
                            isPlaying = false
                            isCountingIn = false
                            countInBeatRemaining = 0
                            bassDsp.noteOff()
                            synthDsp.releaseAllNotes()
                        }
                    }
                    LockFreeCommandQueue.Type.STOP_RESET -> {
                        isPlaying = false
                        isCountingIn = false
                        countInBeatRemaining = 0
                        globalStep = -1L
                        currentPatternStep = -1
                        barCount = 0L
                        stepSampleAccum = 0.0
                        killAllVoices(clearDelay = false)
                    }
                    LockFreeCommandQueue.Type.PANIC -> {
                        isPlaying = false
                        isCountingIn = false
                        killAllVoices(clearDelay = true)
                        clipFlag = false
                    }
                    LockFreeCommandQueue.Type.SET_TEMPO -> bpm = cmd.intArg.coerceIn(MIN_BPM, MAX_BPM)
                    LockFreeCommandQueue.Type.SET_SWING -> swingPercent = cmd.intArg.coerceIn(50, 75)
                    LockFreeCommandQueue.Type.SET_MASTER_GAIN -> masterGain = cmd.floatArg1.coerceIn(0f, 1.2f)
                    LockFreeCommandQueue.Type.SET_METRONOME -> metronomeEnabled = cmd.intArg == 1
                    LockFreeCommandQueue.Type.SET_COUNT_IN -> countInEnabled = cmd.intArg == 1
                    LockFreeCommandQueue.Type.CLEAR_CLIP -> clipFlag = false
                    LockFreeCommandQueue.Type.RESET_UNDERRUNS -> underrunBaseline.set(runCatching { track?.underrunCount ?: 0 }.getOrDefault(0))
                    LockFreeCommandQueue.Type.PREVIEW_SAMPLE -> {
                        previewSampleRef.get()?.let { spawnPreviewVoice(it) }
                    }
                    LockFreeCommandQueue.Type.NONE -> Unit
                }
            }

            val pat = patternSnapRef.get()
            val samplesPerStep = SequencerMath.samplesPerStepDouble(currentSampleRate, bpm, pat.stepsPerBeat)
            val delayFrames = (samplesPerStep * 3.0).toInt().coerceIn(512, maxDelaySamples - 1)
            val delayFb = 0.42f
            val scDecay = exp(-1.0 / (0.19 * currentSampleRate)).toFloat()

            // Gains / Pans par bus
            val drumsActive = if (anyBusSolo) (chDrums?.solo == true) else (chDrums?.muted != true)
            val bassActive = if (anyBusSolo) (chBass?.solo == true) else (chBass?.muted != true)
            val synthActive = if (anyBusSolo) (chSynth?.solo == true) else (chSynth?.muted != true)

            val dVol = if (drumsActive) (chDrums?.volume ?: 0.9f) else 0f
            val dPanA = (((chDrums?.pan ?: 0f) + 1f) * 0.25f) * PI
            val dGL = (dVol * cos(dPanA)).toFloat()
            val dGR = (dVol * sin(dPanA)).toFloat()

            val bVol = if (bassActive) (chBass?.volume ?: 0.85f) else 0f
            val bPanA = (((chBass?.pan ?: 0f) + 1f) * 0.25f) * PI
            val bGL = (bVol * cos(bPanA)).toFloat()
            val bGR = (bVol * sin(bPanA)).toFloat()

            val sVol = if (synthActive) (chSynth?.volume ?: 0.75f) else 0f
            val sPanA = (((chSynth?.pan ?: 0f) + 1f) * 0.25f) * PI
            val sGL = (sVol * cos(sPanA)).toFloat()
            val sGR = (sVol * sin(sPanA)).toFloat()

            val masterBusGain = (chMaster?.volume ?: masterGain) * (if (chMaster?.muted == true) 0f else 1f)

            var blockDrumsPeak = 0f
            var blockBassPeak = 0f
            var blockSynthPeak = 0f
            var blockMasterPeak = 0f
            var activeVoicesCount = 0

            for (i in 0 until actualBlockFrames) {
                if (isPlaying) {
                    stepSampleAccum += 1.0
                    if (stepSampleAccum >= samplesPerStep) {
                        stepSampleAccum -= samplesPerStep
                        globalStep++
                        triggerSequencerStep(globalStep, samplesPerStep)
                    }
                    val stepFrac = if (globalStep < 0L) 0.0 else (globalStep % pat.lengthSteps).toDouble() + (stepSampleAccum / samplesPerStep)
                    exactStepBits.set(java.lang.Double.doubleToRawLongBits(stepFrac))
                }

                for (sh in scheduled) {
                    if (sh.active) {
                        if (sh.framesRemaining <= 0L) {
                            sh.active = false
                            spawnPadVoice(sh.padIndex, sh.velocity, sh.pitchCents)
                        } else {
                            sh.framesRemaining--
                        }
                    }
                }

                sidechainEnv *= scDecay

                // ---- Bus 1 : Batterie ----
                var drumL = 0f
                var drumR = 0f
                var sendAL = 0f
                var sendAR = 0f
                var sendBL = 0f
                var sendBR = 0f

                for (v in voices) {
                    if (!v.active) continue
                    val buf = v.sample
                    val idx0 = v.pos.toInt().coerceIn(0, buf.size - 1)
                    val idx1 = if (v.reverse) (idx0 - 1).coerceAtLeast(0) else (idx0 + 1).coerceAtMost(buf.size - 1)
                    val frac = abs(v.pos - idx0).toFloat()
                    var s = buf[idx0] + (buf[idx1] - buf[idx0]) * frac

                    if (v.drive > 0.01f) {
                        s = tanh((s * (1f + v.drive * 3f)).toDouble()).toFloat()
                    }
                    if (!v.filterBypass) {
                        val a = v.filterAlpha
                        val r = v.filterRes
                        val hp1 = s - v.filterLp - r * v.filterBp
                        v.filterBp += a * hp1
                        v.filterLp += a * v.filterBp
                        val hp2 = s - v.filterLp - r * v.filterBp
                        v.filterBp += a * hp2
                        v.filterLp += a * v.filterBp
                        if (!v.filterLp.isFinite() || !v.filterBp.isFinite()) {
                            v.filterLp = 0f
                            v.filterBp = 0f
                        } else {
                            s = v.filterLp.coerceIn(-4f, 4f)
                        }
                    }

                    when (v.envStage) {
                        0 -> {
                            v.envPos += 1f
                            v.envLevel = (v.envPos / v.attackSamples).coerceIn(0f, 1f)
                            if (v.envPos >= v.attackSamples) {
                                v.envStage = 1
                                v.envPos = 0f
                            }
                        }
                        1 -> {
                            v.envPos += 1f
                            v.envLevel = 1f
                            if (v.envPos >= v.holdSamples) {
                                v.envStage = 2
                                v.envPos = 0f
                            }
                        }
                        2 -> {
                            v.envPos += 1f
                            v.envLevel = exp(-v.envPos * 5.0 / v.decaySamples).toFloat()
                            if (v.envLevel < 0.001f || v.envPos >= v.decaySamples * 1.4f) {
                                v.active = false
                                continue
                            }
                        }
                        else -> {
                            v.envPos += 1f
                            v.envLevel *= 0.96f
                            if (v.envPos >= v.fadeSamples || v.envLevel < 0.001f) {
                                v.active = false
                                continue
                            }
                        }
                    }

                    val outS = s * v.envLevel
                    val l = outS * v.gainL
                    val r = outS * v.gainR
                    drumL += l
                    drumR += r
                    if (v.sendA > 0.01f) {
                        sendAL += l * v.sendA
                        sendAR += r * v.sendA
                    }
                    if (v.sendB > 0.01f) {
                        sendBL += l * v.sendB
                        sendBR += r * v.sendB
                    }

                    if (v.reverse) {
                        v.pos -= v.stepRate
                        if (v.pos <= v.startPos) {
                            if (v.loop) v.pos = v.endPos else v.active = false
                        }
                    } else {
                        v.pos += v.stepRate
                        if (v.pos >= v.endPos) {
                            if (v.loop) v.pos = v.startPos else v.active = false
                        }
                    }
                }

                drumsFx.processStereo(drumL, drumR, fxDrumsSlots, bpm, 0f)
                val dOutL = drumsFx.outL * dGL
                val dOutR = drumsFx.outR * dGR
                val dPk = maxOf(abs(dOutL), abs(dOutR))
                if (dPk > blockDrumsPeak) blockDrumsPeak = dPk
                sendAL += dOutL * (chDrums?.sendA ?: 0f)
                sendAR += dOutR * (chDrums?.sendA ?: 0f)
                sendBL += dOutL * (chDrums?.sendB ?: 0f)
                sendBR += dOutR * (chDrums?.sendB ?: 0f)

                // ---- Bus 2 : Basse ----
                val bassMono = bassDsp.processSample()
                bassFx.processStereo(bassMono, bassMono, fxBassSlots, bpm, sidechainEnv)
                val bOutL = bassFx.outL * bGL
                val bOutR = bassFx.outR * bGR
                val bPk = maxOf(abs(bOutL), abs(bOutR))
                if (bPk > blockBassPeak) blockBassPeak = bPk
                sendAL += bOutL * (chBass?.sendA ?: 0f)
                sendAR += bOutR * (chBass?.sendA ?: 0f)
                sendBL += bOutL * (chBass?.sendB ?: 0f)
                sendBR += bOutR * (chBass?.sendB ?: 0f)

                // ---- Bus 3 : Synthé ----
                val synthMono = synthDsp.processSample()
                synthFx.processStereo(synthMono, synthMono, fxSynthSlots, bpm, sidechainEnv)
                val sOutL = synthFx.outL * sGL
                val sOutR = synthFx.outR * sGR
                val sPk = maxOf(abs(sOutL), abs(sOutR))
                if (sPk > blockSynthPeak) blockSynthPeak = sPk
                sendAL += sOutL * (chSynth?.sendA ?: 0f)
                sendAR += sOutR * (chSynth?.sendA ?: 0f)
                sendBL += sOutL * (chSynth?.sendB ?: 0f)
                sendBR += sOutR * (chSynth?.sendB ?: 0f)

                // ---- Bus Aux A : Écho ping-pong synchronisé ----
                var readIdx = delayWrite - delayFrames
                if (readIdx < 0) readIdx += maxDelaySamples
                val auxDL = delayL[readIdx]
                val auxDR = delayR[readIdx]
                delayL[delayWrite] = (sendAL + auxDR * delayFb).coerceIn(-2f, 2f)
                delayR[delayWrite] = (sendAR + auxDL * delayFb).coerceIn(-2f, 2f)
                delayWrite++
                if (delayWrite >= maxDelaySamples) delayWrite = 0

                // ---- Bus Aux B : Réverb salle ----
                var revL = 0f
                var revR = 0f
                val revIn = (sendBL + sendBR) * 0.35f
                for (c in 0 until 4) {
                    val bufL = combsL[c]
                    val iL = combIdxL[c]
                    val oL = bufL[iL]
                    combStoreL[c] = oL * (1f - combDamp) + combStoreL[c] * combDamp
                    bufL[iL] = (revIn + combStoreL[c] * combFb).coerceIn(-2f, 2f)
                    combIdxL[c] = if (iL + 1 >= bufL.size) 0 else iL + 1
                    revL += oL

                    val bufR = combsR[c]
                    val iR = combIdxR[c]
                    val oR = bufR[iR]
                    combStoreR[c] = oR * (1f - combDamp) + combStoreR[c] * combDamp
                    bufR[iR] = (revIn + combStoreR[c] * combFb).coerceIn(-2f, 2f)
                    combIdxR[c] = if (iR + 1 >= bufR.size) 0 else iR + 1
                    revR += oR
                }

                // ---- Bus Master ----
                val sumL = (dOutL + bOutL + sOutL) * 0.76f + auxDL * 0.36f + revL * 0.14f
                val sumR = (dOutR + bOutR + sOutR) * 0.76f + auxDR * 0.36f + revR * 0.14f
                masterFx.processStereo(sumL, sumR, fxMasterSlots, bpm, 0f)

                var rawL = masterFx.outL * masterBusGain
                var rawR = masterFx.outR * masterBusGain
                if (!rawL.isFinite()) rawL = 0f
                if (!rawR.isFinite()) rawR = 0f

                // Filtre DC 1-pôle avant limiteur pour supprimer tout offset basse fréquence
                val dcL = rawL - dcPrevInL + 0.995f * dcPrevOutL
                dcPrevInL = rawL
                dcPrevOutL = if (dcL.isFinite()) dcL else 0f
                val dcR = rawR - dcPrevInR + 0.995f * dcPrevOutR
                dcPrevInR = rawR
                dcPrevOutR = if (dcR.isFinite()) dcR else 0f

                val cleanL = dcPrevOutL
                val cleanR = dcPrevOutR
                val rawPeak = maxOf(abs(cleanL), abs(cleanR))
                if (rawPeak > 1.05f) clipFlag = true
                if (rawPeak > blockMasterPeak) blockMasterPeak = rawPeak

                val outL = tanh(cleanL.toDouble()).toFloat().coerceIn(-0.995f, 0.995f)
                val outR = tanh(cleanR.toDouble()).toFloat().coerceIn(-0.995f, 0.995f)

                val base = i * 2
                outBuffer[base] = outL
                outBuffer[base + 1] = outR
            }

            for (v in voices) {
                if (v.active) activeVoicesCount++
            }

            val procEndNs = System.nanoTime()
            val blockDurationNs = (actualBlockFrames.toDouble() / currentSampleRate.toDouble()) * 1_000_000_000.0
            val load = ((procEndNs - blockStartNs).toDouble() / blockDurationNs * 100.0).toFloat().coerceIn(0f, 100f)
            cpuLoadEma = cpuLoadEma * 0.85f + load * 0.15f

            drumsPeakHold = maxOf(blockDrumsPeak, drumsPeakHold * 0.86f)
            bassPeakHold = maxOf(blockBassPeak, bassPeakHold * 0.86f)
            synthPeakHold = maxOf(blockSynthPeak, synthPeakHold * 0.86f)
            masterPeakHold = maxOf(blockMasterPeak, masterPeakHold * 0.88f)

            val activeTrack = track
            val written = if (activeTrack != null) {
                runCatching { activeTrack.write(outBuffer, 0, outBuffer.size, AudioTrack.WRITE_BLOCKING) }.getOrDefault(-1)
            } else -1
            if (written < 0) {
                // Récupération automatique (ex. casque Bluetooth débranché / ERROR_DEAD_OBJECT)
                restartRequested = true
                runCatching { Thread.sleep(30L) }
                continue
            }

            val nowNs = System.nanoTime()
            if (nowNs - lastStatsPushNs >= 38_000_000L) {
                lastStatsPushNs = nowNs
                val underruns = (runCatching { activeTrack.underrunCount }.getOrDefault(0) - underrunBaseline.get()).coerceAtLeast(0)
                val framesCount = runCatching { activeTrack.bufferSizeInFrames }.getOrDefault(actualBlockFrames).coerceAtLeast(1)
                val estLatency = (framesCount.toFloat() / currentSampleRate.toFloat()) * 1000f
                _stats.value = AudioEngineStats(
                    isRunning = true,
                    isPlaying = isPlaying,
                    isCountingIn = isCountingIn,
                    countInBeatRemaining = countInBeatRemaining,
                    currentStep = currentPatternStep,
                    barCount = barCount,
                    sampleRate = currentSampleRate,
                    bufferFrames = framesCount,
                    estimatedLatencyMs = estLatency,
                    underrunCount = underruns,
                    cpuLoadPercent = cpuLoadEma,
                    activeVoices = activeVoicesCount,
                    drumsPeak = drumsPeakHold.coerceIn(0f, 1.2f),
                    bassPeak = bassPeakHold.coerceIn(0f, 1.2f),
                    synthPeak = synthPeakHold.coerceIn(0f, 1.2f),
                    masterPeak = masterPeakHold.coerceIn(0f, 1.2f),
                    isClipping = clipFlag,
                    hasAudioFocus = hasFocus.get() == 1,
                    currentExactStep = exactStepPosition(),
                    patternAdvanceCount = patternAdvanceCounter.get(),
                )
            }
        }
        } finally {
            running = false
            _stats.value = _stats.value.copy(isRunning = false, isPlaying = false)
            try {
                track?.stop()
                track?.release()
            } catch (_: Exception) { }
        }
    }

    companion object {
        private const val MAX_VOICES = 32
        private const val MAX_SCHEDULED_HITS = 64
        private val EMPTY_SAMPLES = FloatArray(1)
    }
}
