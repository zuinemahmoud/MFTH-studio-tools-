package com.example.audio

import android.app.ActivityManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioAttributes
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.Process
import androidx.core.content.ContextCompat
import com.example.core.AppErrorLog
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

/**
 * Moteur audio temps réel PulseForge (unique au niveau Application) :
 * - Thread dédié en priorité THREAD_PRIORITY_URGENT_AUDIO
 * - AudioTrack PCM float stéréo à la fréquence et taille de bloc natives
 * - Tampon initial >= 4 blocs natifs (6 en mode Stable, défaut) + agrandissement dynamique
 *   via setBufferSizeInFrames si getUnderrunCount augmente
 * - Boucle audio zéro allocation, zéro verrou, zéro trigonométrie/exp lourde, effets inactifs bypassés
 * - Marge >= 6 dB par voix, limiteur doux master [-0.995, 0.995], attaques/relâches >= 3 ms,
 *   fondu court au vol de voix, lissage des gains/pans/filtres, gardes NaN/Inf complets
 * - Mode « Test sinus » 440 Hz (-12 dB) intégré pour le diagnostic
 */
class AudioTrackEngine(
    context: Context,
    initialBufferFrames: Int = 512,
    initialLowLatency: Boolean = false,
) : AudioEngine {

    private val appContext = context.applicationContext
    private val audioManager = appContext.getSystemService(Context.AUDIO_SERVICE) as AudioManager

    override val currentSampleRate: Int = resolveNativeSampleRate()
    override val nativeBurstFrames: Int = resolveNativeBurstFrames()

    private val detectedTier: AudioPerformanceTier = detectInitialTier()
    private val deviceIsEmulator: Boolean = DeviceAudioProfiler.isLikelyEmulator(
        Build.MANUFACTURER.orEmpty(),
        Build.MODEL.orEmpty(),
        Build.DEVICE.orEmpty(),
        Build.HARDWARE.orEmpty(),
        Build.FINGERPRINT.orEmpty(),
    )

    @Volatile private var perfTierPrefId: String = "auto"
    @Volatile private var formatPrefId: String = "auto"
    @Volatile private var activeTier: AudioPerformanceTier = detectedTier
    @Volatile private var loadedKitType: DrumKitType = DrumKitType.TR_808

    private val minEnvSamples = FastDsp.minEnvelopeSamples(currentSampleRate, 3f)
    private val invSr = 1f / currentSampleRate.coerceAtLeast(8000)
    private val piOverTwoSr = (PI / (2.0 * currentSampleRate.coerceAtLeast(8000))).toFloat()
    private val maxPadCutoffHz = currentSampleRate * 0.44f
    private val paramSmoothCoeff = FastDsp.smoothingCoeff(12f, currentSampleRate)
    private val stealfadeStep = 1f / FastDsp.minEnvelopeSamples(currentSampleRate, 3.5f)
    private val testSineInc = 440f * invSr
    private val testSineFadeStep = 1f / FastDsp.minEnvelopeSamples(currentSampleRate, 10f)
    private val scDecay = FastDsp.decayMultiplierMs(190f, currentSampleRate)
    private val dcBlockerR = FastDsp.dcBlockerCoeff(currentSampleRate, 18f)
    private val lastFocusRequestNs = AtomicLong(0L)

    private val outputRouteRef = AtomicReference(DeviceAudioProfiler.detectOutputRoute(audioManager))
    private val mainHandler = Handler(Looper.getMainLooper())
    private var deviceCallbackRegistered = false

    private val initialBurstMult = maxOf(if (initialLowLatency) 4 else 6, detectedTier.defaultBurstMult)
    private val _stats = MutableStateFlow(
        AudioEngineStats(
            sampleRate = currentSampleRate,
            bufferFrames = computeInitialBufferFrames(initialBufferFrames, initialLowLatency, initialBurstMult),
            nativeBurstFrames = nativeBurstFrames,
            isStableMode = !initialLowLatency,
            activeFormatLabel = if (shouldUsePcm16()) "PCM 16 (sûr)" else "PCM Float 32",
            outputRouteLabel = outputRouteRef.get().label,
            activeBurstMultiplier = initialBurstMult,
            performanceTierLabel = detectedTier.label,
            maxVoices = detectedTier.maxDrumVoices,
            audioFormatId = "auto",
            isEcoMode = detectedTier == AudioPerformanceTier.ECO_2GB,
        ),
    )
    override val stats: StateFlow<AudioEngineStats> = _stats.asStateFlow()

    private val commandQueue = LockFreeCommandQueue(512)

    @Volatile private var running = false
    @Volatile private var restartRequested = false
    @Volatile private var dynamicBufferFramesPending = -1
    @Volatile private var targetBufferFrames = initialBufferFrames.coerceIn(128, 4096)
    @Volatile private var lowLatencyMode = initialLowLatency
    @Volatile private var targetBurstMultiplier = initialBurstMult
    @Volatile private var autoAdaptEnabled = true
    @Volatile private var pausedByLifecycle = false
    @Volatile private var forcePcm16 = detectedTier.preferPcm16ByDefault || deviceIsEmulator

    @Volatile private var activeIsPcm16 = forcePcm16
    @Volatile private var activeFormatLabel = if (forcePcm16) "PCM 16 (sûr)" else "PCM Float 32"
    @Volatile private var lastAdaptationReason = ""
    @Volatile private var sectionMuteDrums = false
    @Volatile private var sectionMuteBass = false
    @Volatile private var sectionMuteSynth = false

    private var audioThread: Thread? = null
    private var focusRequest: AudioFocusRequest? = null
    private var receiverRegistered = false

    private val hasFocus = AtomicInteger(1)
    private val exactStepBits = AtomicLong(0L)
    private val patternAdvanceCounter = AtomicLong(0L)
    private val underrunBaseline = AtomicInteger(0)
    private val autoGrowCounter = AtomicInteger(0)
    private val autoAdaptCounter = AtomicInteger(0)
    private val arrangerSnapRef = AtomicReference<com.example.arranger.ArrangerRuntimeSnapshot?>(null)
    private val songModeEnabledAtomic = AtomicInteger(0)
    private val pendingSeekSample = AtomicLong(-1L)
    private val songSampleAtomic = AtomicLong(0L)
    private val songBarAtomic = AtomicInteger(0)
    private val songSectionAtomic = AtomicInteger(-1)
    private val songLoopEnabledAtomic = AtomicInteger(0)
    private val songLoopStartBarAtomic = AtomicInteger(0)
    private val songLoopEndBarAtomic = AtomicInteger(4)

    private val audioDeviceCallback = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>?) {
            handleOutputRouteChange()
        }

        override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>?) {
            handleOutputRouteChange()
        }
    }

    // Snapshots immuables échangés sans verrou (kits compacts sur téléphones 2 Go RAM)
    private val kitSamplesRef = AtomicReference(
        DrumSynthesizer.synthesizeKit(DrumKitType.TR_808, currentSampleRate, compact = detectedTier.compactBuffers),
    )
    private val kitSynthGeneration = AtomicInteger(0)
    private val kitSynthExecutor = java.util.concurrent.Executors.newSingleThreadExecutor { r ->
        Thread(r, "PulseForge-KitSynth").apply {
            isDaemon = true
            priority = Thread.NORM_PRIORITY - 1
        }
    }
    private val customSamplesRef = AtomicReference(Array<FloatArray?>(TOTAL_PADS) { null })
    private val previewSampleRef = AtomicReference<FloatArray?>(null)
    private val metronomeAccent = DrumSynthesizer.synthesizeMetronomeClick(currentSampleRate, true)
    private val metronomeNormal = DrumSynthesizer.synthesizeMetronomeClick(currentSampleRate, false)
    private val patternSnapRef = AtomicReference(PatternSnapshot.empty())
    private val padSnapRef = AtomicReference(PadSnapshot.default(currentSampleRate))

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
            fun default(sampleRate: Int): PadSnapshot {
                val minAtt = FastDsp.minEnvelopeSamples(sampleRate, 3f)
                return PadSnapshot(
                    volume = FloatArray(TOTAL_PADS) { 0.85f },
                    pan = FloatArray(TOTAL_PADS),
                    pitchCents = FloatArray(TOTAL_PADS),
                    trimStart = FloatArray(TOTAL_PADS),
                    trimEnd = FloatArray(TOTAL_PADS) { 1f },
                    attackSamples = FloatArray(TOTAL_PADS) { minAtt },
                    holdSamples = FloatArray(TOTAL_PADS) { sampleRate * 0.02f },
                    decaySamples = FloatArray(TOTAL_PADS) { sampleRate * 0.45f },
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
            }

            fun fromPads(pads: List<PadParams>, sampleRate: Int): PadSnapshot {
                val srMs = sampleRate / 1000f
                val minEnv = FastDsp.minEnvelopeSamples(sampleRate, 3f)
                val anySolo = pads.any { it.solo }
                return PadSnapshot(
                    volume = FloatArray(TOTAL_PADS) { pads.getOrNull(it)?.volume ?: 0.85f },
                    pan = FloatArray(TOTAL_PADS) { pads.getOrNull(it)?.pan ?: 0f },
                    pitchCents = FloatArray(TOTAL_PADS) { pads.getOrNull(it)?.totalPitchCents ?: 0f },
                    trimStart = FloatArray(TOTAL_PADS) { (pads.getOrNull(it)?.trimStart ?: 0f).coerceIn(0f, 0.95f) },
                    trimEnd = FloatArray(TOTAL_PADS) { (pads.getOrNull(it)?.trimEnd ?: 1f).coerceIn(0.05f, 1f) },
                    attackSamples = FloatArray(TOTAL_PADS) { ((pads.getOrNull(it)?.attackMs ?: 3f) * srMs).coerceAtLeast(minEnv) },
                    holdSamples = FloatArray(TOTAL_PADS) { ((pads.getOrNull(it)?.holdMs ?: 20f) * srMs).coerceAtLeast(0f) },
                    decaySamples = FloatArray(TOTAL_PADS) { ((pads.getOrNull(it)?.decayMs ?: 450f) * srMs).coerceAtLeast(minEnv) },
                    filterCutoffHz = FloatArray(TOTAL_PADS) { (pads.getOrNull(it)?.filterCutoffHz ?: 18000f).coerceIn(80f, 18000f) },
                    filterRes = FloatArray(TOTAL_PADS) { (pads.getOrNull(it)?.filterResonance ?: 0.1f).coerceIn(0f, 0.88f) },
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
        @JvmField var isAudioClip = false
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
        @JvmField var gainL = 0.35f
        @JvmField var gainR = 0.35f
        @JvmField var targetGainL = 0.35f
        @JvmField var targetGainR = 0.35f
        @JvmField var velocity = 1f
        @JvmField var sendA = 0f
        @JvmField var sendB = 0f
        @JvmField var drive = 0f
        @JvmField var filterBypass = true
        @JvmField var filterAlpha = 0.5f
        @JvmField var targetFilterAlpha = 0.5f
        @JvmField var filterRes = 0.7f
        @JvmField var filterLp = 0f
        @JvmField var filterBp = 0f
        @JvmField var envStage = 0 // 0=attack, 1=hold, 2=decay, 3=release/choke
        @JvmField var envPos = 0f
        @JvmField var envLevel = 0f
        @JvmField var attackSamples = 144f
        @JvmField var attackStep = 1f / 144f
        @JvmField var holdSamples = 960f
        @JvmField var decaySamples = 16000f
        @JvmField var decayMult = 0.9997f
        @JvmField var fadeMult = 0.985f
        @JvmField var fadeSamples = 144f
        // Vol de voix avec fondu court anti-clic avant redémarrage
        @JvmField var stealingPending = false
        @JvmField var stealFadeGain = 1f
        @JvmField var pendingPad = -1
        @JvmField var pendingVel = 0.85f
        @JvmField var pendingCents = 0f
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
        registerDeviceCallback()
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
        unregisterDeviceCallback()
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
        requestAudioFocusIfNeeded()
        commandQueue.enqueue(
            LockFreeCommandQueue.Type.TRIGGER_PAD,
            intArg = padIndex,
            floatArg1 = clampFiniteArg(velocity, 0.85f, 0.05f, 1f),
            floatArg2 = clampFiniteArg(pitchCentsOffset, 0f, -2400f, 2400f),
        )
    }

    override fun bassNoteOn(midiNote: Int, centsOffset: Float, velocity: Float, accent: Boolean, slide: Boolean) {
        requestAudioFocusIfNeeded()
        val packedFlags = (if (accent) 1 else 0) or (if (slide) 2 else 0)
        commandQueue.enqueue(
            LockFreeCommandQueue.Type.BASS_NOTE_ON,
            intArg = midiNote.coerceIn(12, 96) or (packedFlags shl 8),
            floatArg1 = clampFiniteArg(centsOffset, 0f, -2400f, 2400f),
            floatArg2 = clampFiniteArg(velocity, 0.85f, 0.05f, 1f),
        )
    }

    override fun bassNoteOff() {
        commandQueue.enqueue(LockFreeCommandQueue.Type.BASS_NOTE_OFF)
    }

    override fun synthNoteOn(midiNote: Int, centsOffset: Float, velocity: Float) {
        requestAudioFocusIfNeeded()
        commandQueue.enqueue(
            LockFreeCommandQueue.Type.SYNTH_NOTE_ON,
            intArg = midiNote.coerceIn(24, 108),
            floatArg1 = clampFiniteArg(centsOffset, 0f, -2400f, 2400f),
            floatArg2 = clampFiniteArg(velocity, 0.85f, 0.05f, 1f),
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
        commandQueue.enqueue(LockFreeCommandQueue.Type.SET_MASTER_GAIN, floatArg1 = clampFiniteArg(gain, 0.85f, 0f, 1.2f))
    }

    override fun setMetronomeEnabled(enabled: Boolean) {
        commandQueue.enqueue(LockFreeCommandQueue.Type.SET_METRONOME, intArg = if (enabled) 1 else 0)
    }

    override fun setCountInEnabled(enabled: Boolean) {
        commandQueue.enqueue(LockFreeCommandQueue.Type.SET_COUNT_IN, intArg = if (enabled) 1 else 0)
    }

    override fun setBufferFrames(frames: Int) {
        val next = snapBufferFrames(frames)
        if (next != targetBufferFrames) {
            targetBufferFrames = next
            dynamicBufferFramesPending = next
        }
    }

    override fun setLowLatencyMode(enabled: Boolean) {
        if (enabled != lowLatencyMode) {
            lowLatencyMode = enabled
            targetBurstMultiplier = if (enabled) 4 else maxOf(targetBurstMultiplier, 6)
            restartRequested = true
        }
    }

    override fun setBurstMultiplier(multiplier: Int) {
        val next = multiplier.coerceIn(4, 12)
        if (next != targetBurstMultiplier) {
            targetBurstMultiplier = next
            restartRequested = true
        }
    }

    override fun setAutoAdaptEnabled(enabled: Boolean) {
        autoAdaptEnabled = enabled
    }

    override fun setPerformanceTierPref(tierId: String) {
        perfTierPrefId = tierId
        val next = AudioPerformanceTier.fromId(tierId) ?: detectedTier
        val prev = activeTier
        if (next != prev) {
            activeTier = next
            if (next.compactBuffers != prev.compactBuffers) {
                scheduleKitSynthesis(loadedKitType, next.compactBuffers)
            }
            targetBurstMultiplier = maxOf(targetBurstMultiplier, next.defaultBurstMult).coerceIn(4, 12)
            if (formatPrefId == "auto") {
                forcePcm16 = next.preferPcm16ByDefault || deviceIsEmulator
            }
            restartRequested = true
        }
    }

    override fun setAudioFormatPref(formatId: String) {
        val norm = AudioFormatPreference.fromId(formatId).id
        if (norm == formatPrefId) return
        formatPrefId = norm
        val wantPcm16 = shouldUsePcm16()
        if (wantPcm16 != forcePcm16 || wantPcm16 != activeIsPcm16) {
            forcePcm16 = wantPcm16
            restartRequested = true
        }
    }

    override fun applyAudioProfile(bufferFrames: Int, lowLatency: Boolean, burstMultiplier: Int) {
        val nextFrames = bufferFrames.coerceIn(128, 4096)
        val nextMult = maxOf(burstMultiplier.coerceIn(4, 12), if (activeTier == AudioPerformanceTier.ECO_2GB) 8 else 4)
        val changed = nextFrames != targetBufferFrames || lowLatency != lowLatencyMode || nextMult != targetBurstMultiplier
        targetBufferFrames = nextFrames
        lowLatencyMode = lowLatency
        targetBurstMultiplier = nextMult
        if (changed) {
            restartRequested = true
        }
    }

    override fun setTestSineEnabled(enabled: Boolean) {
        if (enabled && hasFocus.get() == 0) requestAudioFocus()
        commandQueue.enqueue(LockFreeCommandQueue.Type.SET_TEST_SINE, intArg = if (enabled) 1 else 0)
    }

    override fun resetUnderrunCounter() {
        autoGrowCounter.set(0)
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

    override fun setArrangementStemMutes(muteDrums: Boolean, muteBass: Boolean, muteSynth: Boolean) {
        sectionMuteDrums = muteDrums
        sectionMuteBass = muteBass
        sectionMuteSynth = muteSynth
    }

    override fun updateFxRack(rack: Map<MixerBus, List<FxSlot>>) {
        fxRackRef.set(rack)
    }

    override fun loadKit(kitType: DrumKitType) {
        loadedKitType = kitType
        scheduleKitSynthesis(kitType, activeTier.compactBuffers)
    }

    private fun scheduleKitSynthesis(kitType: DrumKitType, compact: Boolean) {
        val gen = kitSynthGeneration.incrementAndGet()
        val sr = currentSampleRate
        try {
            kitSynthExecutor.execute {
                if (gen != kitSynthGeneration.get()) return@execute
                val synthesized = runCatching {
                    DrumSynthesizer.synthesizeKit(kitType, sr, compact = compact)
                }.getOrNull() ?: return@execute
                if (gen == kitSynthGeneration.get()) {
                    kitSamplesRef.set(synthesized)
                }
            }
        } catch (_: Throwable) {
            // Exécuteur déjà arrêté lors de release()
        }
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
        requestAudioFocusIfNeeded()
        previewSampleRef.set(pcm)
        commandQueue.enqueue(LockFreeCommandQueue.Type.PREVIEW_SAMPLE)
    }

    override fun clearClipIndicator() {
        commandQueue.enqueue(LockFreeCommandQueue.Type.CLEAR_CLIP)
    }

    override fun exactStepPosition(): Double = java.lang.Double.longBitsToDouble(exactStepBits.get())

    override fun updateArrangement(snapshot: com.example.arranger.ArrangerRuntimeSnapshot?) {
        arrangerSnapRef.set(snapshot)
        if (snapshot != null) {
            songLoopEnabledAtomic.set(if (snapshot.loopEnabled) 1 else 0)
            songLoopStartBarAtomic.set(snapshot.loopStartBar)
            songLoopEndBarAtomic.set(snapshot.loopEndBar)
        }
    }

    override fun setSongPlaybackMode(enabled: Boolean) {
        songModeEnabledAtomic.set(if (enabled) 1 else 0)
        commandQueue.enqueue(LockFreeCommandQueue.Type.SET_SONG_MODE, intArg = if (enabled) 1 else 0)
    }

    override fun seekToSongSample(sampleFrame: Long) {
        val safe = sampleFrame.coerceAtLeast(0L)
        pendingSeekSample.set(safe)
        songSampleAtomic.set(safe)
        commandQueue.enqueue(LockFreeCommandQueue.Type.SEEK_SONG_SAMPLE)
    }

    override fun setSongLoopRegion(enabled: Boolean, startBar: Int, endBar: Int) {
        val safeStart = startBar.coerceAtLeast(0)
        val safeEnd = endBar.coerceAtLeast(safeStart + 1)
        songLoopEnabledAtomic.set(if (enabled) 1 else 0)
        songLoopStartBarAtomic.set(safeStart)
        songLoopEndBarAtomic.set(safeEnd)
        commandQueue.enqueue(
            LockFreeCommandQueue.Type.SET_SONG_LOOP,
            intArg = if (enabled) 1 else 0,
            floatArg1 = safeStart.toFloat(),
            floatArg2 = safeEnd.toFloat(),
        )
    }

    override fun exactSongSamplePosition(): Long = songSampleAtomic.get()

    override fun exactSongBarIndex(): Int = songBarAtomic.get()

    override fun release() {
        stopEngine()
        kitSynthGeneration.incrementAndGet()
        runCatching { kitSynthExecutor.shutdownNow() }
    }

    private fun resolveNativeSampleRate(): Int {
        val prop = audioManager.getProperty(AudioManager.PROPERTY_OUTPUT_SAMPLE_RATE)?.toIntOrNull()
        return if (prop != null && prop in 22050..192000) prop else 48000
    }

    private fun resolveNativeBurstFrames(): Int {
        val prop = audioManager.getProperty(AudioManager.PROPERTY_OUTPUT_FRAMES_PER_BUFFER)?.toIntOrNull()
        return if (prop != null && prop in 64..4096) prop else 256
    }

    private fun detectInitialTier(): AudioPerformanceTier {
        val am = appContext.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val isLowRam = try {
            am?.isLowRamDevice == true
        } catch (_: Throwable) {
            false
        }
        val totalRamMb = try {
            if (am != null) {
                val info = ActivityManager.MemoryInfo()
                am.getMemoryInfo(info)
                (info.totalMem / (1024L * 1024L)).toInt().coerceAtLeast(512)
            } else {
                2048
            }
        } catch (_: Throwable) {
            2048
        }
        val maxHeapMb = (Runtime.getRuntime().maxMemory() / (1024L * 1024L)).toInt().coerceAtLeast(64)
        val cores = Runtime.getRuntime().availableProcessors().coerceAtLeast(1)
        val isEmu = DeviceAudioProfiler.isLikelyEmulator(
            Build.MANUFACTURER.orEmpty(),
            Build.MODEL.orEmpty(),
            Build.DEVICE.orEmpty(),
            Build.HARDWARE.orEmpty(),
            Build.FINGERPRINT.orEmpty(),
        )
        return when {
            isLowRam || isEmu || totalRamMb <= 3200 || maxHeapMb <= 192 || (cores <= 4 && totalRamMb < 4200) ->
                AudioPerformanceTier.ECO_2GB
            totalRamMb >= 5600 && cores >= 6 ->
                AudioPerformanceTier.HIGH
            else ->
                AudioPerformanceTier.BALANCED
        }
    }

    private fun shouldUsePcm16(): Boolean = when (AudioFormatPreference.fromId(formatPrefId)) {
        AudioFormatPreference.PCM16 -> true
        AudioFormatPreference.FLOAT32 -> false
        AudioFormatPreference.AUTO -> forcePcm16 || activeTier.preferPcm16ByDefault || deviceIsEmulator
    }

    private fun computeInitialBufferFrames(
        requestedFrames: Int,
        lowLatency: Boolean,
        burstMultOverride: Int = targetBurstMultiplier,
    ): Int {
        val tier = activeTier
        val encoding = if (shouldUsePcm16()) AudioFormat.ENCODING_PCM_16BIT else AudioFormat.ENCODING_PCM_FLOAT
        val bytesPerFrame = if (encoding == AudioFormat.ENCODING_PCM_16BIT) BYTES_PER_STEREO_PCM16_FRAME else BYTES_PER_STEREO_FLOAT_FRAME
        val rawMinBytes = try {
            AudioTrack.getMinBufferSize(currentSampleRate, AudioFormat.CHANNEL_OUT_STEREO, encoding)
        } catch (_: Throwable) {
            -1
        }
        val minFrames = if (rawMinBytes > 0) (rawMinBytes / bytesPerFrame) else nativeBurstFrames * 4
        val burstMult = if (lowLatency) maxOf(4, burstMultOverride.coerceAtMost(6)) else maxOf(6, burstMultOverride)
        val minBurstFrames = nativeBurstFrames * burstMult
        return maxOf(minFrames, minBurstFrames, requestedFrames, tier.defaultRingBufferFloor)
    }

    /**
     * Clé anti-grésillement : on rend de PETITS blocs (256–512 fr = 5–10 ms)
     * dans un GRAND tampon circulaire AudioTrack (2048–8192+ fr).
     * Résultat : commandes ultra-réactives ET forte immunité aux pics GC / UI / IA.
     */
    private fun computeRenderBlockFrames(requestedFrames: Int, lowLatency: Boolean, burstMult: Int = targetBurstMultiplier): Int {
        val base = nativeBurstFrames.coerceIn(64, 512)
        val req = requestedFrames.coerceIn(128, 1024)
        val targetChunk = when {
            lowLatency -> minOf(req, base, 256).coerceAtLeast(128)
            req <= 192 -> 128
            req <= 320 -> 192
            req <= 512 -> 256
            activeTier == AudioPerformanceTier.ECO_2GB -> minOf(req, 512)
            burstMult >= 10 -> minOf(req, 512)
            else -> minOf(req, 384)
        }
        val snapped = ((targetChunk + 63) / 64) * 64
        return snapped.coerceIn(128, 512)
    }

    private fun requestAudioFocusIfNeeded() {
        if (hasFocus.get() == 1) return
        val nowNs = System.nanoTime()
        val prevNs = lastFocusRequestNs.get()
        if (nowNs - prevNs < FOCUS_RETRY_COOLDOWN_NS) return
        if (lastFocusRequestNs.compareAndSet(prevNs, nowNs)) {
            requestAudioFocus()
        }
    }

    private fun requestAudioFocus() {
        try {
            lastFocusRequestNs.set(System.nanoTime())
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
        } catch (_: Throwable) { }
    }

    private fun abandonAudioFocus() {
        try {
            focusRequest?.let { audioManager.abandonAudioFocusRequest(it) }
        } catch (_: Throwable) { }
        focusRequest = null
    }

    private fun registerNoisyReceiver() {
        if (receiverRegistered) return
        try {
            val filter = IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY)
            ContextCompat.registerReceiver(
                appContext,
                becomingNoisyReceiver,
                filter,
                ContextCompat.RECEIVER_NOT_EXPORTED,
            )
            receiverRegistered = true
        } catch (_: Throwable) { }
    }

    private fun unregisterNoisyReceiver() {
        if (!receiverRegistered) return
        try {
            appContext.unregisterReceiver(becomingNoisyReceiver)
        } catch (_: IllegalArgumentException) { }
        receiverRegistered = false
    }

    private fun handleOutputRouteChange() {
        val prev = outputRouteRef.get()
        val detected = DeviceAudioProfiler.detectOutputRoute(audioManager)
        outputRouteRef.set(detected)
        if (detected != prev && autoAdaptEnabled && detected == AudioOutputRoute.BLUETOOTH &&
            (lowLatencyMode || targetBurstMultiplier < 8)
        ) {
            lowLatencyMode = false
            targetBurstMultiplier = maxOf(targetBurstMultiplier, 8)
            val reason = "Bluetooth connecté : tampon sécurisé (8×)"
            lastAdaptationReason = reason
            autoAdaptCounter.incrementAndGet()
            AppErrorLog.warn("Audio", reason)
            restartRequested = true
        }
    }

    private fun registerDeviceCallback() {
        if (deviceCallbackRegistered) return
        try {
            outputRouteRef.set(DeviceAudioProfiler.detectOutputRoute(audioManager))
            audioManager.registerAudioDeviceCallback(audioDeviceCallback, mainHandler)
            deviceCallbackRegistered = true
        } catch (_: Throwable) { }
    }

    private fun unregisterDeviceCallback() {
        if (!deviceCallbackRegistered) return
        try {
            audioManager.unregisterAudioDeviceCallback(audioDeviceCallback)
        } catch (_: Throwable) { }
        deviceCallbackRegistered = false
    }

    /**
     * Pré-remplit le tampon AudioTrack avec du silence (non bloquant) avant play()
     * afin d'éviter les clics et décrochages dès le démarrage ou redémarrage.
     */
    private fun primeTrackBuffer(
        track: AudioTrack,
        floatSilence: FloatArray,
        pcm16Silence: ShortArray,
        isPcm16: Boolean,
    ): Long {
        var totalSamplesWritten = 0L
        try {
            if (isPcm16) {
                pcm16Silence.fill(0)
                var attempts = 0
                while (attempts < 16) {
                    val written = track.write(pcm16Silence, 0, pcm16Silence.size, AudioTrack.WRITE_NON_BLOCKING)
                    if (written <= 0) break
                    totalSamplesWritten += written
                    attempts++
                }
            } else {
                floatSilence.fill(0f)
                var attempts = 0
                while (attempts < 16) {
                    val written = track.write(floatSilence, 0, floatSilence.size, AudioTrack.WRITE_NON_BLOCKING)
                    if (written <= 0) break
                    totalSamplesWritten += written
                    attempts++
                }
            }
        } catch (_: Throwable) { }
        return totalSamplesWritten / 2L
    }

    private fun buildAudioTrack(requestedFrames: Int, lowLatency: Boolean, burstMult: Int): AudioTrack {
        val desiredFrames = computeInitialBufferFrames(requestedFrames, lowLatency, burstMult)

        fun createTrack(sampleRate: Int, encoding: Int, bytes: Int, perfMode: Int): AudioTrack {
            return AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build(),
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setSampleRate(sampleRate)
                        .setEncoding(encoding)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_STEREO)
                        .build(),
                )
                .setBufferSizeInBytes(bytes)
                .setTransferMode(AudioTrack.MODE_STREAM)
                .setPerformanceMode(perfMode)
                .build()
        }

        fun tryBuild(sampleRate: Int, encoding: Int, frames: Int, perfMode: Int, label: String, isPcm16: Boolean): AudioTrack? {
            val bytesPerFrame = if (isPcm16) BYTES_PER_STEREO_PCM16_FRAME else BYTES_PER_STEREO_FLOAT_FRAME
            val minBytes = try {
                AudioTrack.getMinBufferSize(sampleRate, AudioFormat.CHANNEL_OUT_STEREO, encoding)
            } catch (_: Throwable) {
                -1
            }
            if (minBytes <= 0) return null
            val bytes = maxOf(minBytes, frames * bytesPerFrame)
            return try {
                val t = createTrack(sampleRate, encoding, bytes, perfMode)
                if (t.state == AudioTrack.STATE_INITIALIZED) {
                    activeIsPcm16 = isPcm16
                    activeFormatLabel = label
                    t
                } else {
                    t.release()
                    null
                }
            } catch (_: Throwable) {
                null
            }
        }

        val primaryMode = if (lowLatency) {
            AudioTrack.PERFORMANCE_MODE_LOW_LATENCY
        } else {
            AudioTrack.PERFORMANCE_MODE_NONE
        }

        // 1 & 2. Float32 natif uniquement si autorisé et non forcé en PCM 16 bits
        val usePcm16 = shouldUsePcm16()
        if (!usePcm16) {
            tryBuild(currentSampleRate, AudioFormat.ENCODING_PCM_FLOAT, desiredFrames, primaryMode, "PCM Float 32", false)?.let { return it }
            tryBuild(currentSampleRate, AudioFormat.ENCODING_PCM_FLOAT, maxOf(desiredFrames * 2, nativeBurstFrames * 8), AudioTrack.PERFORMANCE_MODE_NONE, "PCM Float 32 (sûr)", false)?.let { return it }
        }
        // 3. PCM 16 bits universel avec dither TPDF (chemins HAL les plus propres sur 2 Go RAM / Android Go / émulateurs)
        val pcm16Frames = maxOf(desiredFrames, nativeBurstFrames * 8, activeTier.defaultRingBufferFloor, 2048)
        val pcm16Label = when {
            formatPrefId == "pcm16" -> "PCM 16 (forcé)"
            activeTier == AudioPerformanceTier.ECO_2GB -> "PCM 16 (Éco 2 Go)"
            usePcm16 -> "PCM 16 (stable)"
            else -> "PCM 16 (secours)"
        }
        tryBuild(currentSampleRate, AudioFormat.ENCODING_PCM_16BIT, pcm16Frames, AudioTrack.PERFORMANCE_MODE_NONE, pcm16Label, true)?.let { return it }
        // 4. Ultime repli PCM 16 bits en CONSERVANT currentSampleRate (corrige le bug de décalage 44.1/48 kHz)
        val fallbackMinBytes = try {
            AudioTrack.getMinBufferSize(currentSampleRate, AudioFormat.CHANNEL_OUT_STEREO, AudioFormat.ENCODING_PCM_16BIT)
        } catch (_: Throwable) {
            -1
        }.coerceAtLeast(8192)
        val lastResortBytes = maxOf(fallbackMinBytes, 4096 * BYTES_PER_STEREO_PCM16_FRAME)
        activeIsPcm16 = true
        activeFormatLabel = "PCM 16 (${currentSampleRate / 1000}k secours)"
        return createTrack(currentSampleRate, AudioFormat.ENCODING_PCM_16BIT, lastResortBytes, AudioTrack.PERFORMANCE_MODE_NONE)
    }

    private fun audioLoop() {
        Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_AUDIO)

        val voices = Array(MAX_VOICES) { Voice() }
        val scheduled = Array(MAX_SCHEDULED_HITS) { ScheduledHit() }
        val cmd = LockFreeCommandQueue.Command()
        val runtime = Runtime.getRuntime()

        // Tampons préalloués pour éviter MusicTheory.buildChord() (zéro List/Pair sur le thread audio)
        val chordMidiBuf = IntArray(4)
        val chordCentsBuf = FloatArray(4)

        val bassDsp = BassSynthDsp(currentSampleRate)
        val synthDsp = PolySynthDsp(currentSampleRate)

        val drumsFx = BusFxChainProcessor(currentSampleRate, 4, compactBuffers = activeTier.compactBuffers)
        val bassFx = BusFxChainProcessor(currentSampleRate, 4, compactBuffers = activeTier.compactBuffers)
        val synthFx = BusFxChainProcessor(currentSampleRate, 4, compactBuffers = activeTier.compactBuffers)
        val masterFx = BusFxChainProcessor(currentSampleRate, 4, compactBuffers = activeTier.compactBuffers)

        var lastAppliedBassParams: BassParams? = null
        var lastAppliedSynthParams: SynthParams? = null
        var lastAppliedRack: Map<MixerBus, List<FxSlot>>? = null
        var lastAppliedTier: AudioPerformanceTier? = null

        val maxDelaySamples = (currentSampleRate * (if (activeTier.compactBuffers) 1.0 else 1.35)).toInt()
        val delayL = FloatArray(maxDelaySamples)
        val delayR = FloatArray(maxDelaySamples)
        var delayWrite = 0
        var auxATailRemaining = 0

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
        val combFb = 0.70f
        val combDamp = 0.28f
        val combStoreL = FloatArray(4)
        val combStoreR = FloatArray(4)
        var auxBTailRemaining = 0

        // Tampons préalloués par pad (calculés une seule fois par bloc)
        val padTargetGainL = FloatArray(TOTAL_PADS)
        val padTargetGainR = FloatArray(TOTAL_PADS)
        val padTargetFilterAlpha = FloatArray(TOTAL_PADS)
        val padTargetFilterBypass = BooleanArray(TOTAL_PADS)

        var currentRoute = outputRouteRef.get()
        if (autoAdaptEnabled && currentRoute == AudioOutputRoute.BLUETOOTH && lowLatencyMode) {
            lowLatencyMode = false
            targetBurstMultiplier = maxOf(targetBurstMultiplier, 8)
            val reason = "Bluetooth détecté : mode stable activé"
            lastAdaptationReason = reason
            autoAdaptCounter.incrementAndGet()
            AppErrorLog.warn("Audio", reason)
        }

        var track: AudioTrack? = try {
            buildAudioTrack(targetBufferFrames, lowLatencyMode, targetBurstMultiplier)
        } catch (_: Throwable) {
            null
        }
        var actualBlockFrames = computeRenderBlockFrames(targetBufferFrames, lowLatencyMode, targetBurstMultiplier)
        var outBuffer = FloatArray(actualBlockFrames * 2)
        var pcm16OutBuffer = ShortArray(actualBlockFrames * 2)
        var totalFramesWritten = 0L
        var ignoreUnderrunsUntilNs = 0L
        var hadPlaybackGlitch = false
        if (track != null && track.state == AudioTrack.STATE_INITIALIZED) {
            try {
                totalFramesWritten = primeTrackBuffer(track, outBuffer, pcm16OutBuffer, activeIsPcm16)
                track.play()
                underrunBaseline.set(track.underrunCount)
                ignoreUnderrunsUntilNs = System.nanoTime() + WARMUP_GRACE_NS
            } catch (_: Throwable) {
                try { track.release() } catch (_: Throwable) { }
                track = null
            }
        } else {
            try { track?.release() } catch (_: Throwable) { }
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
        var testSineEnabled = false
        var testSinePhase = 0f
        var testSineGain = 0f

        var stepSampleAccum = 0.0
        var globalStep = -1L
        var currentPatternStep = -1
        var barCount = 0L
        var voiceAgeCounter = 0L
        val arrangerClock = com.example.arranger.ArrangerTransportClock()
        var songModeEnabled = songModeEnabledAtomic.get() == 1
        var songLoopEnabled = songLoopEnabledAtomic.get() == 1
        var songLoopStartBar = songLoopStartBarAtomic.get()
        var songLoopEndBar = songLoopEndBarAtomic.get()
        var currentSongBar = 0
        var currentSongSection = -1
        var rngState = 0x123456789ABCDEFuL
        var sidechainEnv = 0f
        var arpStepCounter = 0

        // Lissage des gains/pans de bus et master
        var smoothDGL = 0.6f; var smoothDGR = 0.6f
        var smoothBGL = 0.6f; var smoothBGR = 0.6f
        var smoothSGL = 0.5f; var smoothSGR = 0.5f
        var smoothMasterGain = masterGain

        var drumsPeakHold = 0f
        var bassPeakHold = 0f
        var synthPeakHold = 0f
        var masterPeakHold = 0f
        var clipFlag = false
        var lastStatsPushNs = 0L
        var lastMemoryPollNs = 0L
        var cachedUsedMb = ((runtime.totalMemory() - runtime.freeMemory()) / (1024L * 1024L)).toInt().coerceAtLeast(0)
        var cachedMaxMb = (runtime.maxMemory() / (1024L * 1024L)).toInt().coerceAtLeast(1)
        var cpuLoadEma = 0f
        var cpuPeakHold = 0f
        var lastObservedUnderruns = 0
        var underrunsAtLastAdapt = 0
        var lastAutoGrowNs = 0L
        var lastAutoAdaptNs = 0L
        var consecutiveWriteFailures = 0
        var restartBackoffMs = 60L
        var dcPrevInL = 0f; var dcPrevOutL = 0f
        var dcPrevInR = 0f; var dcPrevOutR = 0f
        var dFiltLpL = 0f; var dFiltLpR = 0f
        var bFiltLpL = 0f; var bFiltLpR = 0f
        var sFiltLpL = 0f; var sFiltLpR = 0f
        var mFiltLpL = 0f; var mFiltLpR = 0f

        val emptyFxSlots = emptyList<FxSlot>()

        fun nextRandFloat(): Float {
            rngState = rngState xor (rngState shr 12)
            rngState = rngState xor (rngState shl 25)
            rngState = rngState xor (rngState shr 27)
            val v = (rngState * 2685821657736338717uL) shr 40
            return (v.toFloat() / 16777216f)
        }

        fun initPadVoiceImmediate(v: Voice, padIndex: Int, velocity: Float, pitchCentsOffset: Float) {
            val pads = padSnapRef.get()
            if (pads.anySolo && !pads.solo[padIndex]) return
            if (!pads.anySolo && pads.muted[padIndex]) return
            val samples = kitSamplesRef.get()
            val buf = customSamplesRef.get()[padIndex] ?: samples[padIndex]
            if (buf.isEmpty()) return

            if (padIndex == 0 || padIndex == 16) {
                sidechainEnv = 1f
            }

            val len = buf.size
            val sStart = (pads.trimStart[padIndex] * len).toDouble().coerceIn(0.0, (len - 2).toDouble())
            val sEnd = (pads.trimEnd[padIndex] * len).toDouble().coerceIn(sStart + 2.0, (len - 1).toDouble())
            val rev = pads.reverse[padIndex]
            val totalCents = pads.pitchCents[padIndex] + pitchCentsOffset
            val rate = FastDsp.pitchRatioFromCents(totalCents).toDouble()

            val pan = pads.pan[padIndex]
            // Marge de >= 6 dB (0.5f) par voix
            val vel = velocity.coerceIn(0.05f, 1f)
            val gain = vel * pads.volume[padIndex] * VOICE_HEADROOM
            val gL = gain * FastDsp.panGainL(pan)
            val gR = gain * FastDsp.panGainR(pan)

            val cutoff = pads.filterCutoffHz[padIndex].coerceIn(80f, 18000f)
            val fc = cutoff.coerceAtMost(maxPadCutoffHz)
            // Coefficient SVF pour boucle suréchantillonnée 2x : sin(pi * fc / (2 * sr))
            val fNorm = fc * piOverTwoSr
            val fAlpha = (fNorm - fNorm * fNorm * fNorm * 0.16666667f).coerceIn(0.005f, 0.72f)

            val attSamples = pads.attackSamples[padIndex].coerceAtLeast(minEnvSamples)
            val decSamples = pads.decaySamples[padIndex].coerceAtLeast(minEnvSamples)

            v.active = true
            v.stealingPending = false
            v.stealFadeGain = 1f
            v.isMetronome = false
            v.isAudioClip = false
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
            v.velocity = vel
            v.gainL = gL
            v.gainR = gR
            v.targetGainL = gL
            v.targetGainR = gR
            v.sendA = pads.sendA[padIndex]
            v.sendB = pads.sendB[padIndex]
            v.drive = pads.drive[padIndex]
            v.filterBypass = cutoff >= 17500f
            v.filterAlpha = fAlpha
            v.targetFilterAlpha = fAlpha
            v.filterRes = (1f - pads.filterRes[padIndex] * 0.82f).coerceIn(0.22f, 1f)
            v.filterLp = 0f
            v.filterBp = 0f
            v.envStage = 0
            v.envPos = 0f
            v.envLevel = 0f
            v.attackSamples = attSamples
            v.attackStep = 1f / attSamples
            v.holdSamples = pads.holdSamples[padIndex]
            v.decaySamples = decSamples
            v.decayMult = FastDsp.decayMultiplier(decSamples)
            v.fadeSamples = minEnvSamples
            v.fadeMult = FastDsp.decayMultiplier(minEnvSamples)
        }

        fun allocateVoiceIndex(chokeGroup: Int): Int {
            val cap = activeTier.maxDrumVoices.coerceIn(8, MAX_VOICES)
            if (chokeGroup > 0) {
                for (vi in 0 until cap) {
                    val v = voices[vi]
                    if (v.active && !v.isMetronome && v.chokeGroup == chokeGroup && v.envStage != 3) {
                        v.envStage = 3
                        v.envPos = 0f
                        v.fadeSamples = minEnvSamples
                        v.fadeMult = FastDsp.decayMultiplier(minEnvSamples)
                    }
                }
            }
            for (vi in 0 until cap) {
                if (!voices[vi].active) return vi
            }
            var chosenIdx = 0
            var lowestScore = Float.MAX_VALUE
            var oldestAge = Long.MAX_VALUE
            for (vi in 0 until cap) {
                val v = voices[vi]
                val score = v.envLevel + (if (v.envStage == 3 || v.stealingPending) -2f else 0f)
                if (score < lowestScore || (score == lowestScore && v.age < oldestAge)) {
                    lowestScore = score
                    oldestAge = v.age
                    chosenIdx = vi
                }
            }
            return chosenIdx
        }

        fun spawnPadVoice(padIndex: Int, velocity: Float, pitchCentsOffset: Float) {
            val pads = padSnapRef.get()
            if (pads.anySolo && !pads.solo[padIndex]) return
            if (!pads.anySolo && pads.muted[padIndex]) return
            val vi = allocateVoiceIndex(pads.chokeGroup[padIndex])
            val v = voices[vi]
            if (v.active) {
                // Vol de voix : fondu court anti-clic puis redémarrage propre
                v.stealingPending = true
                v.pendingPad = padIndex
                v.pendingVel = velocity
                v.pendingCents = pitchCentsOffset
            } else {
                initPadVoiceImmediate(v, padIndex, velocity, pitchCentsOffset)
            }
        }

        fun spawnSimpleVoice(buf: FloatArray, gain: Float) {
            if (buf.isEmpty()) return
            val vi = allocateVoiceIndex(0)
            val v = voices[vi]
            val safeGain = gain * VOICE_HEADROOM
            v.active = true
            v.stealingPending = false
            v.stealFadeGain = 1f
            v.isMetronome = true
            v.isAudioClip = false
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
            v.gainL = safeGain
            v.gainR = safeGain
            v.targetGainL = safeGain
            v.targetGainR = safeGain
            v.sendA = 0f
            v.sendB = 0f
            v.drive = 0f
            v.filterBypass = true
            v.filterAlpha = 0.5f
            v.targetFilterAlpha = 0.5f
            v.filterRes = 0.9f
            v.filterLp = 0f
            v.filterBp = 0f
            v.envStage = 0
            v.envPos = 0f
            v.envLevel = 0f
            v.attackSamples = minEnvSamples
            v.attackStep = 1f / minEnvSamples
            v.holdSamples = buf.size.toFloat()
            v.decaySamples = minEnvSamples
            v.decayMult = FastDsp.decayMultiplier(minEnvSamples)
            v.fadeSamples = minEnvSamples
            v.fadeMult = FastDsp.decayMultiplier(minEnvSamples)
        }

        fun spawnAudioClipVoice(
            buf: FloatArray,
            gain: Float,
            pan: Float,
            sendA: Float,
            sendB: Float,
            filterCutoff: Float,
        ) {
            if (buf.isEmpty() || gain <= 0.0005f) return
            val vi = allocateVoiceIndex(0)
            val v = voices[vi]
            val safeGain = gain.coerceIn(0f, 1.5f) * VOICE_HEADROOM
            val gL = safeGain * FastDsp.panGainL(pan)
            val gR = safeGain * FastDsp.panGainR(pan)
            val cutoffNorm = filterCutoff.coerceIn(0.05f, 1f)
            val cutoffHz = 120f + cutoffNorm * cutoffNorm * (maxPadCutoffHz - 120f)
            val fNorm = cutoffHz.coerceIn(80f, maxPadCutoffHz) * piOverTwoSr
            val fAlpha = (fNorm - fNorm * fNorm * fNorm * 0.16666667f).coerceIn(0.005f, 0.72f)
            v.active = true
            v.stealingPending = false
            v.stealFadeGain = 1f
            v.isMetronome = false
            v.isAudioClip = true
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
            v.gainL = gL
            v.gainR = gR
            v.targetGainL = gL
            v.targetGainR = gR
            v.sendA = sendA.coerceIn(0f, 1f)
            v.sendB = sendB.coerceIn(0f, 1f)
            v.drive = 0f
            v.filterBypass = cutoffNorm >= 0.98f
            v.filterAlpha = fAlpha
            v.targetFilterAlpha = fAlpha
            v.filterRes = 0.85f
            v.filterLp = 0f
            v.filterBp = 0f
            v.envStage = 0
            v.envPos = 0f
            v.envLevel = 0f
            v.attackSamples = minEnvSamples
            v.attackStep = 1f / minEnvSamples
            v.holdSamples = buf.size.toFloat()
            v.decaySamples = minEnvSamples
            v.decayMult = FastDsp.decayMultiplier(minEnvSamples)
            v.fadeSamples = minEnvSamples
            v.fadeMult = FastDsp.decayMultiplier(minEnvSamples)
        }

        fun scheduleHit(delayFrames: Long, padIndex: Int, velocity: Float, pitchCents: Float) {
            if (delayFrames <= 0L) {
                spawnPadVoice(padIndex, velocity, pitchCents)
                return
            }
            for (si in 0 until MAX_SCHEDULED_HITS) {
                val sh = scheduled[si]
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

        fun fillScaleDegree(
            rootPc: Int,
            intervals: FloatArray,
            baseOctave: Int,
            degree: Int,
            outIdx: Int,
        ) {
            val n = intervals.size
            val octShift = Math.floorDiv(degree, n)
            val degIdx = Math.floorMod(degree, n)
            val cents = intervals[degIdx]
            val semi = (cents / 100f).toInt()
            val remCents = cents - semi * 100f
            val midi = (baseOctave + 1 + octShift) * 12 + rootPc.coerceIn(0, 11) + semi
            chordMidiBuf[outIdx] = midi.coerceIn(12, 108)
            chordCentsBuf[outIdx] = remCents
        }

        fun killAllVoices(clearDelay: Boolean) {
            for (vi in 0 until MAX_VOICES) {
                val v = voices[vi]
                v.active = false
                v.stealingPending = false
                v.envLevel = 0f
                v.filterLp = 0f
                v.filterBp = 0f
            }
            for (si in 0 until MAX_SCHEDULED_HITS) {
                scheduled[si].active = false
            }
            bassDsp.reset()
            synthDsp.panic()
            if (clearDelay) {
                delayL.fill(0f)
                delayR.fill(0f)
                auxATailRemaining = 0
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
                auxBTailRemaining = 0
                dcPrevInL = 0f; dcPrevOutL = 0f
                dcPrevInR = 0f; dcPrevOutR = 0f
            }
        }

        fun triggerSequencerStep(stepNum: Long, samplesPerStep: Double) {
            val pat = patternSnapRef.get()
            if (isCountingIn) {
                val beatIdx = (stepNum % pat.stepsPerBeat == 0L)
                if (beatIdx) {
                    spawnSimpleVoice(if (stepNum == 0L) metronomeAccent else metronomeNormal, if (stepNum == 0L) 0.9f else 0.7f)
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
                spawnSimpleVoice(if (currentPatternStep == 0) metronomeAccent else metronomeNormal, if (currentPatternStep == 0) 0.9f else 0.7f)
            }

            val swingFrac = SequencerMath.swingOffsetFraction(currentPatternStep, swingPercent)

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

            val sParams = synthParamsRef.get()
            val sPat = synthPatternRef.get()
            val sStepIdx = (stepNum % sPat.safeLength).toInt()
            val ss = sPat.stepAt(sStepIdx)
            if (ss.active) {
                val gateSamples = (ss.gateSteps * samplesPerStep).toLong().coerceAtLeast(256L)
                val intervals = sParams.scale.centsIntervals
                if (ss.isChord) {
                    fillScaleDegree(sParams.rootNote, intervals, 3, ss.chordDegree, 0)
                    fillScaleDegree(sParams.rootNote, intervals, 3, ss.chordDegree + 2, 1)
                    fillScaleDegree(sParams.rootNote, intervals, 3, ss.chordDegree + 4, 2)
                    if (sParams.arpMode == ArpMode.OFF) {
                        for (cIdx in 0 until 3) {
                            synthDsp.noteOn(chordMidiBuf[cIdx], chordCentsBuf[cIdx], ss.velocity, gateSamples)
                        }
                    } else {
                        val pickIdx = when (sParams.arpMode) {
                            ArpMode.UP -> arpStepCounter % 3
                            ArpMode.DOWN -> 2 - (arpStepCounter % 3)
                            ArpMode.UP_DOWN -> {
                                val pos = arpStepCounter % 4
                                if (pos < 3) pos else 4 - pos
                            }
                            ArpMode.RANDOM -> (nextRandFloat() * 3f).toInt().coerceIn(0, 2)
                            ArpMode.OFF -> 0
                        }
                        arpStepCounter++
                        synthDsp.noteOn(chordMidiBuf[pickIdx], chordCentsBuf[pickIdx], ss.velocity, (samplesPerStep * 1.1).toLong())
                    }
                } else {
                    fillScaleDegree(sParams.rootNote, intervals, 4, ss.chordDegree, 0)
                    synthDsp.noteOn(chordMidiBuf[0], chordCentsBuf[0], ss.velocity, gateSamples)
                }
            }
        }

        fun triggerArrangerStep(
            snap: com.example.arranger.ArrangerRuntimeSnapshot,
            barIdx: Int,
            stepNum: Long,
            samplesPerStep: Double,
        ) {
            val safeBar = barIdx.coerceIn(0, (snap.totalBars - 1).coerceAtLeast(0))
            val secIdx = if (safeBar < snap.barSectionIndex.size) snap.barSectionIndex[safeBar] else -1
            currentSongBar = safeBar
            currentSongSection = secIdx

            // Mute de section appliqué à l'échantillon exact
            sectionMuteDrums = safeBar < snap.barMuteDrums.size && snap.barMuteDrums[safeBar]
            sectionMuteBass = safeBar < snap.barMuteBass.size && snap.barMuteBass[safeBar]
            sectionMuteSynth = safeBar < snap.barMuteSynth.size && snap.barMuteSynth[safeBar]

            val stepInBar = (stepNum % snap.stepsPerBar.toLong()).toInt().coerceAtLeast(0)
            currentPatternStep = stepInBar
            if (stepInBar == 0 && stepNum > 0L) {
                barCount++
                patternAdvanceCounter.incrementAndGet()
            }

            if (metronomeEnabled && (stepInBar % snap.stepsPerBeat == 0)) {
                spawnSimpleVoice(
                    if (stepInBar == 0) metronomeAccent else metronomeNormal,
                    if (stepInBar == 0) 0.9f else 0.7f,
                )
            }

            val patIdx = if (safeBar < snap.barPatternIndex.size) snap.barPatternIndex[safeBar] else -1
            if (patIdx >= 0 && patIdx < snap.patterns.size) {
                val pat = snap.patterns[patIdx]
                val patOffset = if (safeBar < snap.barPatternStepOffset.size) snap.barPatternStepOffset[safeBar] else 0
                val patStep = (patOffset + stepInBar) % pat.lengthSteps.coerceAtLeast(1)
                currentPatternStep = patStep
                val swingFrac = SequencerMath.swingOffsetFraction(patStep, swingPercent)

                if (!sectionMuteDrums) {
                    for (p in 0 until TOTAL_PADS) {
                        val trkLen = pat.trackLengths[p]
                        val trkStep = ((patOffset + stepInBar) % trkLen).coerceAtLeast(0)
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
                }
            }

            val totalSongSteps = snap.totalBars * snap.stepsPerBar
            val stepInt = if (totalSongSteps > 0) (stepNum % totalSongSteps.toLong()).toInt().coerceAtLeast(0) else 0

            val hasBassMidi = safeBar < snap.barHasBassMidiBlock.size && snap.barHasBassMidiBlock[safeBar]
            if (!sectionMuteBass && !hasBassMidi) {
                val bassPat = bassPatternRef.get()
                val bassStepIdx = (stepNum % bassPat.safeLength).toInt().coerceAtLeast(0)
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
            }

            val hasSynthMidi = safeBar < snap.barHasSynthMidiBlock.size && snap.barHasSynthMidiBlock[safeBar]
            if (!sectionMuteSynth && !hasSynthMidi) {
                val sParams = synthParamsRef.get()
                val sPat = synthPatternRef.get()
                val sStepIdx = (stepNum % sPat.safeLength).toInt().coerceAtLeast(0)
                val ss = sPat.stepAt(sStepIdx)
                if (ss.active) {
                    val gateSamples = (ss.gateSteps * samplesPerStep).toLong().coerceAtLeast(256L)
                    val intervals = sParams.scale.centsIntervals
                    if (ss.isChord) {
                        fillScaleDegree(sParams.rootNote, intervals, 3, ss.chordDegree, 0)
                        fillScaleDegree(sParams.rootNote, intervals, 3, ss.chordDegree + 2, 1)
                        fillScaleDegree(sParams.rootNote, intervals, 3, ss.chordDegree + 4, 2)
                        if (sParams.arpMode == ArpMode.OFF) {
                            for (cIdx in 0 until 3) {
                                synthDsp.noteOn(chordMidiBuf[cIdx], chordCentsBuf[cIdx], ss.velocity, gateSamples)
                            }
                        } else {
                            val pickIdx = when (sParams.arpMode) {
                                ArpMode.UP -> arpStepCounter % 3
                                ArpMode.DOWN -> 2 - (arpStepCounter % 3)
                                ArpMode.UP_DOWN -> {
                                    val pos = arpStepCounter % 4
                                    if (pos < 3) pos else 4 - pos
                                }
                                ArpMode.RANDOM -> (nextRandFloat() * 3f).toInt().coerceIn(0, 2)
                                ArpMode.OFF -> 0
                            }
                            arpStepCounter++
                            synthDsp.noteOn(chordMidiBuf[pickIdx], chordCentsBuf[pickIdx], ss.velocity, (samplesPerStep * 1.1).toLong())
                        }
                    } else {
                        fillScaleDegree(sParams.rootNote, intervals, 4, ss.chordDegree, 0)
                        synthDsp.noteOn(chordMidiBuf[0], chordCentsBuf[0], ss.velocity, gateSamples)
                    }
                }
            }

            // Déclenchement O(log N) des blocs MIDI importés/placés sans aucune allocation
            if (snap.midiTriggerStep.isNotEmpty()) {
                var mi = snap.firstMidiIndexAtOrAfter(stepInt)
                val mSteps = snap.midiTriggerStep
                while (mi < mSteps.size && mSteps[mi] == stepInt) {
                    val isBassNote = snap.midiTriggerIsBass[mi]
                    val gate = (snap.midiTriggerDurSteps[mi] * samplesPerStep).toLong().coerceAtLeast(160L)
                    if (isBassNote && !sectionMuteBass) {
                        bassDsp.noteOn(
                            midiNote = snap.midiTriggerPitch[mi],
                            centsOffset = snap.midiTriggerCents[mi],
                            velocity = snap.midiTriggerVel[mi],
                            accent = snap.midiTriggerVel[mi] > 0.88f,
                            slide = false,
                            gateSamples = gate,
                        )
                    } else if (!isBassNote && !sectionMuteSynth) {
                        synthDsp.noteOn(
                            midiNote = snap.midiTriggerPitch[mi],
                            centsOffset = snap.midiTriggerCents[mi],
                            velocity = snap.midiTriggerVel[mi],
                            gateSamples = gate,
                        )
                    }
                    mi++
                }
            }

            // Déclenchement O(log N) des blocs Audio (WAV/MP3) sans allocation
            if (snap.audioTriggerStep.isNotEmpty()) {
                var ai = snap.firstAudioIndexAtOrAfter(stepInt)
                val aSteps = snap.audioTriggerStep
                while (ai < aSteps.size && aSteps[ai] == stepInt) {
                    val clipIdx = snap.audioTriggerClipIdx[ai]
                    if (clipIdx in snap.audioClipPcms.indices) {
                        val pcm = snap.audioClipPcms[clipIdx]
                        if (pcm != null && pcm.size >= 2) {
                            val gain = if (clipIdx < snap.audioClipGains.size) snap.audioClipGains[clipIdx] else 0.85f
                            val pan = if (clipIdx < snap.audioClipPans.size) snap.audioClipPans[clipIdx] else 0f
                            val sA = if (clipIdx < snap.audioClipSendAs.size) snap.audioClipSendAs[clipIdx] else 0f
                            val sB = if (clipIdx < snap.audioClipSendBs.size) snap.audioClipSendBs[clipIdx] else 0f
                            val filt = if (clipIdx < snap.audioClipFilters.size) snap.audioClipFilters[clipIdx] else 1f
                            spawnAudioClipVoice(pcm, gain, pan, sA, sB, filt)
                        }
                    }
                    ai++
                }
            }
        }

        try {
            while (running) {
                // Ajustement dynamique du tampon en direct (zéro coupure / zéro recréation AudioTrack)
                val pendingBuf = dynamicBufferFramesPending
                if (pendingBuf > 0 && track != null && track.state == AudioTrack.STATE_INITIALIZED) {
                    dynamicBufferFramesPending = -1
                    val nextBlock = computeRenderBlockFrames(pendingBuf, lowLatencyMode, targetBurstMultiplier)
                    if (nextBlock != actualBlockFrames) {
                        actualBlockFrames = nextBlock
                        outBuffer = FloatArray(actualBlockFrames * 2)
                        pcm16OutBuffer = ShortArray(actualBlockFrames * 2)
                    }
                    val bytesPerFrame = if (activeIsPcm16) BYTES_PER_STEREO_PCM16_FRAME else BYTES_PER_STEREO_FLOAT_FRAME
                    val encoding = if (activeIsPcm16) AudioFormat.ENCODING_PCM_16BIT else AudioFormat.ENCODING_PCM_FLOAT
                    val minBytes = try {
                        AudioTrack.getMinBufferSize(currentSampleRate, AudioFormat.CHANNEL_OUT_STEREO, encoding)
                    } catch (_: Throwable) {
                        -1
                    }
                    val minHardwareFrames = if (minBytes > 0) minBytes / bytesPerFrame else 256
                    val capFrames = try { track.bufferCapacityInFrames } catch (_: Throwable) { pendingBuf }
                    val safeRequested = maxOf(pendingBuf, minHardwareFrames, nextBlock * 2)
                    if (safeRequested > capFrames) {
                        restartRequested = true
                    } else {
                        val applied = try { track.setBufferSizeInFrames(safeRequested) } catch (_: Throwable) { -1 }
                        if (applied < 0) {
                            restartRequested = true
                        }
                    }
                }

                if (restartRequested || track == null || track.state != AudioTrack.STATE_INITIALIZED) {
                    restartRequested = false
                    try {
                        track?.stop()
                        track?.release()
                    } catch (_: Throwable) { }
                    track = try {
                        buildAudioTrack(targetBufferFrames, lowLatencyMode, targetBurstMultiplier)
                    } catch (_: Throwable) {
                        null
                    }
                    actualBlockFrames = computeRenderBlockFrames(targetBufferFrames, lowLatencyMode, targetBurstMultiplier)
                    if (outBuffer.size != actualBlockFrames * 2) {
                        outBuffer = FloatArray(actualBlockFrames * 2)
                        pcm16OutBuffer = ShortArray(actualBlockFrames * 2)
                    }
                    dcPrevInL = 0f; dcPrevOutL = 0f
                    dcPrevInR = 0f; dcPrevOutR = 0f
                    if (track != null && track.state == AudioTrack.STATE_INITIALIZED) {
                        try {
                            totalFramesWritten = primeTrackBuffer(track, outBuffer, pcm16OutBuffer, activeIsPcm16)
                            track.play()
                            val base = track.underrunCount
                            underrunBaseline.set(base)
                            ignoreUnderrunsUntilNs = System.nanoTime() + WARMUP_GRACE_NS
                            lastObservedUnderruns = 0
                            underrunsAtLastAdapt = 0
                            restartBackoffMs = 60L
                        } catch (_: Throwable) {
                            try { track.release() } catch (_: Throwable) { }
                            track = null
                            try { Thread.sleep(restartBackoffMs) } catch (_: InterruptedException) { }
                            restartBackoffMs = (restartBackoffMs * 2L).coerceAtMost(250L)
                            continue
                        }
                    } else {
                        try { track?.release() } catch (_: Throwable) { }
                        track = null
                        try { Thread.sleep(restartBackoffMs) } catch (_: InterruptedException) { }
                        restartBackoffMs = (restartBackoffMs * 2L).coerceAtMost(250L)
                        continue
                    }
                }

                val blockStartNs = System.nanoTime()

                // Synchronisation palier matériel (zéro alloc en régime permanent)
                val tierNow = activeTier
                if (tierNow !== lastAppliedTier) {
                    lastAppliedTier = tierNow
                    val eco = tierNow == AudioPerformanceTier.ECO_2GB
                    bassDsp.ecoMode = eco
                    synthDsp.ecoMode = eco
                    synthDsp.maxVoicesCap = tierNow.maxSynthVoices
                    drumsFx.ecoMode = eco
                    bassFx.ecoMode = eco
                    synthFx.ecoMode = eco
                    masterFx.ecoMode = eco
                }

                // Snapshots paramètres une fois par bloc (ignorés si la référence n'a pas changé)
                val bp = bassParamsRef.get()
                if (bp !== lastAppliedBassParams) {
                    lastAppliedBassParams = bp
                    bassDsp.applyParams(bp)
                }
                val sp = synthParamsRef.get()
                if (sp !== lastAppliedSynthParams) {
                    lastAppliedSynthParams = sp
                    synthDsp.applyParams(sp)
                }
                synthDsp.setBpm(bpm)

                val mixerList = mixerChannelsRef.get()
                val mixerSize = mixerList.size
                val chDrums = if (mixerSize > 0) mixerList[0] else null
                val chBass = if (mixerSize > 1) mixerList[1] else null
                val chSynth = if (mixerSize > 2) mixerList[2] else null
                val chMaster = if (mixerSize > 3) mixerList[3] else null
                val anyBusSolo = (chDrums?.solo == true) || (chBass?.solo == true) || (chSynth?.solo == true)

                val rack = fxRackRef.get()
                val fxDrumsSlots = rack[MixerBus.DRUMS] ?: emptyFxSlots
                val fxBassSlots = rack[MixerBus.BASS] ?: emptyFxSlots
                val fxSynthSlots = rack[MixerBus.SYNTH] ?: emptyFxSlots
                val fxMasterSlots = rack[MixerBus.MASTER] ?: emptyFxSlots
                if (rack !== lastAppliedRack) {
                    lastAppliedRack = rack
                    drumsFx.releaseUnusedBuffers(fxDrumsSlots)
                    bassFx.releaseUnusedBuffers(fxBassSlots)
                    synthFx.releaseUnusedBuffers(fxSynthSlots)
                    masterFx.releaseUnusedBuffers(fxMasterSlots)
                }
                val drumsFxActive = drumsFx.hasActiveEffect(fxDrumsSlots)
                val bassFxActive = bassFx.hasActiveEffect(fxBassSlots)
                val synthFxActive = synthFx.hasActiveEffect(fxSynthSlots)
                val masterFxActive = masterFx.hasActiveEffect(fxMasterSlots)
                if (drumsFxActive) drumsFx.prepareBlock(fxDrumsSlots, bpm)
                if (bassFxActive) bassFx.prepareBlock(fxBassSlots, bpm)
                if (synthFxActive) synthFx.prepareBlock(fxSynthSlots, bpm)
                if (masterFxActive) masterFx.prepareBlock(fxMasterSlots, bpm)

                // File de commandes lock-free côté audio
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
                                val aSnap = arrangerSnapRef.get()
                                if (songModeEnabled && aSnap != null) {
                                    arrangerClock.configure(
                                        sampleRate = currentSampleRate,
                                        bpm = bpm,
                                        timeSignature = aSnap.timeSignature,
                                        totalBars = aSnap.totalBars,
                                        loopEnabled = songLoopEnabled,
                                        loopStartBar = songLoopStartBar,
                                        loopEndBar = songLoopEndBar,
                                    )
                                    isCountingIn = false
                                    countInBeatRemaining = 0
                                } else {
                                    globalStep = -1L
                                    val pat = patternSnapRef.get()
                                    stepSampleAccum = SequencerMath.samplesPerStepDouble(currentSampleRate, bpm, pat.stepsPerBeat)
                                    if (withCi || countInEnabled) {
                                        isCountingIn = true
                                        countInRemainingSteps = pat.beatsPerBar * pat.stepsPerBeat
                                        countInBeatRemaining = pat.beatsPerBar
                                    } else {
                                        isCountingIn = false
                                        countInBeatRemaining = 0
                                    }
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
                            arrangerClock.reset()
                            currentSongBar = 0
                            currentSongSection = -1
                            songSampleAtomic.set(0L)
                            songBarAtomic.set(0)
                            songSectionAtomic.set(-1)
                            killAllVoices(clearDelay = false)
                        }
                        LockFreeCommandQueue.Type.PANIC -> {
                            isPlaying = false
                            isCountingIn = false
                            testSineEnabled = false
                            killAllVoices(clearDelay = true)
                            clipFlag = false
                        }
                        LockFreeCommandQueue.Type.SET_TEMPO -> bpm = cmd.intArg.coerceIn(MIN_BPM, MAX_BPM)
                        LockFreeCommandQueue.Type.SET_SWING -> swingPercent = cmd.intArg.coerceIn(50, 75)
                        LockFreeCommandQueue.Type.SET_MASTER_GAIN -> masterGain = cmd.floatArg1.coerceIn(0f, 1.2f)
                        LockFreeCommandQueue.Type.SET_METRONOME -> metronomeEnabled = cmd.intArg == 1
                        LockFreeCommandQueue.Type.SET_COUNT_IN -> countInEnabled = cmd.intArg == 1
                        LockFreeCommandQueue.Type.CLEAR_CLIP -> clipFlag = false
                        LockFreeCommandQueue.Type.RESET_UNDERRUNS -> {
                            try {
                                underrunBaseline.set(track.underrunCount)
                            } catch (_: Throwable) { }
                            hadPlaybackGlitch = false
                            lastObservedUnderruns = 0
                            underrunsAtLastAdapt = 0
                        }
                        LockFreeCommandQueue.Type.PREVIEW_SAMPLE -> {
                            previewSampleRef.get()?.let { spawnSimpleVoice(it, 1.0f) }
                        }
                        LockFreeCommandQueue.Type.SET_TEST_SINE -> {
                            testSineEnabled = cmd.intArg == 1
                        }
                        LockFreeCommandQueue.Type.SET_SONG_MODE -> {
                            songModeEnabled = cmd.intArg == 1
                            if (songModeEnabled) {
                                val aSnap = arrangerSnapRef.get()
                                if (aSnap != null) {
                                    arrangerClock.configure(
                                        sampleRate = currentSampleRate,
                                        bpm = bpm,
                                        timeSignature = aSnap.timeSignature,
                                        totalBars = aSnap.totalBars,
                                        loopEnabled = songLoopEnabled,
                                        loopStartBar = songLoopStartBar,
                                        loopEndBar = songLoopEndBar,
                                    )
                                }
                            }
                        }
                        LockFreeCommandQueue.Type.SEEK_SONG_SAMPLE -> {
                            val target = pendingSeekSample.getAndSet(-1L)
                            if (target >= 0L) {
                                val aSnap = arrangerSnapRef.get()
                                if (aSnap != null) {
                                    arrangerClock.configure(
                                        sampleRate = currentSampleRate,
                                        bpm = bpm,
                                        timeSignature = aSnap.timeSignature,
                                        totalBars = aSnap.totalBars,
                                        loopEnabled = songLoopEnabled,
                                        loopStartBar = songLoopStartBar,
                                        loopEndBar = songLoopEndBar,
                                    )
                                }
                                arrangerClock.seekToSample(target)
                                currentSongBar = arrangerClock.currentBarIndex
                                currentSongSection = if (aSnap != null && currentSongBar in aSnap.barSectionIndex.indices) {
                                    aSnap.barSectionIndex[currentSongBar]
                                } else -1
                                songSampleAtomic.set(arrangerClock.songSampleFrame)
                                songBarAtomic.set(currentSongBar)
                                songSectionAtomic.set(currentSongSection)
                            }
                        }
                        LockFreeCommandQueue.Type.SET_SONG_LOOP -> {
                            songLoopEnabled = cmd.intArg == 1
                            songLoopStartBar = cmd.floatArg1.toInt().coerceAtLeast(0)
                            songLoopEndBar = cmd.floatArg2.toInt().coerceAtLeast(songLoopStartBar + 1)
                        }
                        LockFreeCommandQueue.Type.NONE -> Unit
                    }
                }

                val pat = patternSnapRef.get()
                val samplesPerStep = SequencerMath.samplesPerStepDouble(currentSampleRate, bpm, pat.stepsPerBeat)
                val delayFrames = (samplesPerStep * 3.0).toInt().coerceIn(512, maxDelaySamples - 1)
                val delayFb = 0.42f

                val drumsActive = (if (anyBusSolo) (chDrums?.solo == true) else (chDrums?.muted != true)) && !sectionMuteDrums
                val bassActive = (if (anyBusSolo) (chBass?.solo == true) else (chBass?.muted != true)) && !sectionMuteBass
                val synthActive = (if (anyBusSolo) (chSynth?.solo == true) else (chSynth?.muted != true)) && !sectionMuteSynth

                var dVol = if (drumsActive) (chDrums?.volume ?: 0.9f) else 0f
                var dPan = chDrums?.pan ?: 0f
                var dSendA = chDrums?.sendA ?: 0f
                var dSendB = chDrums?.sendB ?: 0f
                var dFilterNorm = 1f

                var bVol = if (bassActive) (chBass?.volume ?: 0.85f) else 0f
                var bPan = chBass?.pan ?: 0f
                var bSendA = chBass?.sendA ?: 0f
                var bSendB = chBass?.sendB ?: 0f
                var bFilterNorm = 1f

                var sVol = if (synthActive) (chSynth?.volume ?: 0.75f) else 0f
                var sPan = chSynth?.pan ?: 0f
                var sSendA = chSynth?.sendA ?: 0f
                var sSendB = chSynth?.sendB ?: 0f
                var sFilterNorm = 1f

                var targetMasterGain = (chMaster?.volume ?: masterGain) * (if (chMaster?.muted == true) 0f else 1f)
                var mFilterNorm = 1f
                var mFxSend = 0f

                if (songModeEnabled) {
                    val aSnap = arrangerSnapRef.get()
                    if (aSnap != null) {
                        val curStep = (arrangerClock.currentStepIndex).toInt()
                        dVol *= aSnap.drumsTrackGain * aSnap.getDrumsVolumeAtStep(curStep)
                        dPan = (dPan + aSnap.drumsTrackPan + aSnap.getDrumsPanAtStep(curStep)).coerceIn(-1f, 1f)
                        val dAutoFx = aSnap.getDrumsFxSendAtStep(curStep)
                        dSendA = (dSendA + aSnap.drumsTrackSendA + dAutoFx * 0.5f).coerceIn(0f, 1f)
                        dSendB = (dSendB + aSnap.drumsTrackSendB + dAutoFx * 0.7f).coerceIn(0f, 1f)
                        dFilterNorm = minOf(aSnap.drumsTrackFilterCutoff, aSnap.getDrumsFilterCutoffAtStep(curStep)).coerceIn(0.05f, 1f)

                        bVol *= aSnap.bassTrackGain * aSnap.getBassVolumeAtStep(curStep)
                        bPan = (bPan + aSnap.bassTrackPan + aSnap.getBassPanAtStep(curStep)).coerceIn(-1f, 1f)
                        val bAutoFx = aSnap.getBassFxSendAtStep(curStep)
                        bSendA = (bSendA + aSnap.bassTrackSendA + bAutoFx * 0.5f).coerceIn(0f, 1f)
                        bSendB = (bSendB + aSnap.bassTrackSendB + bAutoFx * 0.7f).coerceIn(0f, 1f)
                        bFilterNorm = minOf(aSnap.bassTrackFilterCutoff, aSnap.getBassFilterCutoffAtStep(curStep)).coerceIn(0.05f, 1f)

                        sVol *= aSnap.synthTrackGain * aSnap.getSynthVolumeAtStep(curStep)
                        sPan = (sPan + aSnap.synthTrackPan + aSnap.getSynthPanAtStep(curStep)).coerceIn(-1f, 1f)
                        val sAutoFx = aSnap.getSynthFxSendAtStep(curStep)
                        sSendA = (sSendA + aSnap.synthTrackSendA + sAutoFx * 0.5f).coerceIn(0f, 1f)
                        sSendB = (sSendB + aSnap.synthTrackSendB + sAutoFx * 0.7f).coerceIn(0f, 1f)
                        sFilterNorm = minOf(aSnap.synthTrackFilterCutoff, aSnap.getSynthFilterCutoffAtStep(curStep)).coerceIn(0.05f, 1f)

                        targetMasterGain *= aSnap.getMasterVolumeAtStep(curStep)
                        mFilterNorm = aSnap.getMasterFilterCutoffAtStep(curStep).coerceIn(0.05f, 1f)
                        mFxSend = aSnap.getMasterFxSendAtStep(curStep).coerceIn(0f, 1f)
                    }
                }
                val dFiltAlpha = if (dFilterNorm < 0.98f) (0.015f + dFilterNorm * dFilterNorm * 0.85f).coerceIn(0.015f, 0.92f) else 1f
                val bFiltAlpha = if (bFilterNorm < 0.98f) (0.015f + bFilterNorm * bFilterNorm * 0.85f).coerceIn(0.015f, 0.92f) else 1f
                val sFiltAlpha = if (sFilterNorm < 0.98f) (0.015f + sFilterNorm * sFilterNorm * 0.85f).coerceIn(0.015f, 0.92f) else 1f
                val mFiltAlpha = if (mFilterNorm < 0.98f) (0.015f + mFilterNorm * mFilterNorm * 0.85f).coerceIn(0.015f, 0.92f) else 1f

                val targetDGL = dVol * FastDsp.panGainL(dPan)
                val targetDGR = dVol * FastDsp.panGainR(dPan)
                val targetBGL = bVol * FastDsp.panGainL(bPan)
                val targetBGR = bVol * FastDsp.panGainR(bPan)
                val targetSGL = sVol * FastDsp.panGainL(sPan)
                val targetSGR = sVol * FastDsp.panGainR(sPan)
                val padsSnapshot = padSnapRef.get()

                // Précalcul par bloc des gains/pans/filtres de chaque pad (zéro trig/polynôme par échantillon)
                for (p in 0 until TOTAL_PADS) {
                    val pan = padsSnapshot.pan[p]
                    val pGain = padsSnapshot.volume[p] * VOICE_HEADROOM
                    padTargetGainL[p] = pGain * FastDsp.panGainL(pan)
                    padTargetGainR[p] = pGain * FastDsp.panGainR(pan)
                    val cut = padsSnapshot.filterCutoffHz[p]
                    if (cut < 17500f) {
                        padTargetFilterBypass[p] = false
                        val fNorm = cut.coerceIn(80f, maxPadCutoffHz) * piOverTwoSr
                        padTargetFilterAlpha[p] = (fNorm - fNorm * fNorm * fNorm * 0.16666667f).coerceIn(0.005f, 0.72f)
                    } else {
                        padTargetFilterBypass[p] = true
                        padTargetFilterAlpha[p] = 0.72f
                    }
                }

                var blockDrumsPeak = 0f
                var blockBassPeak = 0f
                var blockSynthPeak = 0f
                var blockMasterPeak = 0f
                var latestExactStep = 0.0
                var updatedExactStep = false

                val activeArrangerSnap = if (songModeEnabled) arrangerSnapRef.get() else null
                if (activeArrangerSnap != null) {
                    arrangerClock.configure(
                        sampleRate = currentSampleRate,
                        bpm = bpm,
                        timeSignature = activeArrangerSnap.timeSignature,
                        totalBars = activeArrangerSnap.totalBars,
                        loopEnabled = songLoopEnabled,
                        loopStartBar = songLoopStartBar,
                        loopEndBar = songLoopEndBar,
                    )
                }

                for (i in 0 until actualBlockFrames) {
                    if (isPlaying) {
                        if (activeArrangerSnap != null) {
                            val flags = arrangerClock.processCurrentSampleAndAdvance()
                            if ((flags and com.example.arranger.ArrangerTransportClock.FLAG_SONG_ENDED) != 0) {
                                isPlaying = false
                                bassDsp.noteOff()
                                synthDsp.releaseAllNotes()
                                arrangerClock.reset()
                                currentSongBar = 0
                                currentSongSection = -1
                            } else {
                                if ((flags and com.example.arranger.ArrangerTransportClock.FLAG_STEP_TRIGGERED) != 0) {
                                    val arrangerSpStep = com.example.arranger.ArrangerClock.samplesPerStepDouble(
                                        currentSampleRate,
                                        bpm,
                                        activeArrangerSnap.stepsPerBeat,
                                    )
                                    triggerArrangerStep(
                                        snap = activeArrangerSnap,
                                        barIdx = arrangerClock.currentBarIndex,
                                        stepNum = arrangerClock.currentStepIndex,
                                        samplesPerStep = arrangerSpStep,
                                    )
                                }
                                currentSongBar = arrangerClock.currentBarIndex
                                currentSongSection = if (currentSongBar in activeArrangerSnap.barSectionIndex.indices) {
                                    activeArrangerSnap.barSectionIndex[currentSongBar]
                                } else -1
                                latestExactStep = (arrangerClock.currentStepIndex % activeArrangerSnap.stepsPerBar.toLong()).toDouble()
                                updatedExactStep = true
                            }
                        } else {
                            stepSampleAccum += 1.0
                            if (stepSampleAccum >= samplesPerStep) {
                                stepSampleAccum -= samplesPerStep
                                globalStep++
                                triggerSequencerStep(globalStep, samplesPerStep)
                            }
                            latestExactStep = if (globalStep < 0L) 0.0 else (globalStep % pat.lengthSteps).toDouble() + (stepSampleAccum / samplesPerStep)
                            updatedExactStep = true
                        }
                    }

                    for (si in 0 until MAX_SCHEDULED_HITS) {
                        val sh = scheduled[si]
                        if (sh.active) {
                            if (sh.framesRemaining <= 0L) {
                                sh.active = false
                                spawnPadVoice(sh.padIndex, sh.velocity, sh.pitchCents)
                            } else {
                                sh.framesRemaining--
                            }
                        }
                    }

                    // Lissage 1-pôle des gains et panoramiques de bus (sauté dès convergence)
                    if (abs(targetDGL - smoothDGL) > 1e-5f) smoothDGL += (targetDGL - smoothDGL) * paramSmoothCoeff
                    if (abs(targetDGR - smoothDGR) > 1e-5f) smoothDGR += (targetDGR - smoothDGR) * paramSmoothCoeff
                    if (abs(targetBGL - smoothBGL) > 1e-5f) smoothBGL += (targetBGL - smoothBGL) * paramSmoothCoeff
                    if (abs(targetBGR - smoothBGR) > 1e-5f) smoothBGR += (targetBGR - smoothBGR) * paramSmoothCoeff
                    if (abs(targetSGL - smoothSGL) > 1e-5f) smoothSGL += (targetSGL - smoothSGL) * paramSmoothCoeff
                    if (abs(targetSGR - smoothSGR) > 1e-5f) smoothSGR += (targetSGR - smoothSGR) * paramSmoothCoeff
                    if (abs(targetMasterGain - smoothMasterGain) > 1e-5f) smoothMasterGain += (targetMasterGain - smoothMasterGain) * paramSmoothCoeff

                    sidechainEnv = FastDsp.flushDenormal(sidechainEnv * scDecay)

                    // ---- Bus 1 : Batterie (plafonné par palier matériel : 16 / 24 / 32 voix) ----
                    var drumL = 0f
                    var drumR = 0f
                    var clipL = 0f
                    var clipR = 0f
                    var sendAL = 0f
                    var sendAR = 0f
                    var sendBL = 0f
                    var sendBR = 0f
                    val drumVoiceCap = tierNow.maxDrumVoices.coerceIn(8, MAX_VOICES)

                    for (vi in 0 until drumVoiceCap) {
                        val v = voices[vi]
                        if (!v.active) continue

                        if (v.stealingPending) {
                            v.stealFadeGain -= stealfadeStep
                            if (v.stealFadeGain <= 0f) {
                                val nextPad = v.pendingPad
                                val nextVel = v.pendingVel
                                val nextCents = v.pendingCents
                                v.stealingPending = false
                                v.active = false
                                initPadVoiceImmediate(v, nextPad, nextVel, nextCents)
                                continue
                            }
                        }

                        // Lissage dynamique volume/pan/filtre par voix à partir des valeurs précalculées du bloc
                        if (!v.isMetronome && !v.isAudioClip && v.padIndex >= 0) {
                            val pIdx = v.padIndex
                            v.targetGainL = v.velocity * padTargetGainL[pIdx]
                            v.targetGainR = v.velocity * padTargetGainR[pIdx]
                            if (abs(v.targetGainL - v.gainL) > 1e-5f) v.gainL += (v.targetGainL - v.gainL) * paramSmoothCoeff
                            if (abs(v.targetGainR - v.gainR) > 1e-5f) v.gainR += (v.targetGainR - v.gainR) * paramSmoothCoeff
                            if (!padTargetFilterBypass[pIdx]) {
                                // Correction anti-clic : remet à zéro l'état SVF lors de la réactivation du filtre
                                if (v.filterBypass) {
                                    v.filterLp = 0f
                                    v.filterBp = 0f
                                    v.filterBypass = false
                                    v.filterAlpha = padTargetFilterAlpha[pIdx]
                                }
                                v.targetFilterAlpha = padTargetFilterAlpha[pIdx]
                                v.filterAlpha += (v.targetFilterAlpha - v.filterAlpha) * paramSmoothCoeff
                            } else {
                                v.filterBypass = true
                            }
                        }

                        val buf = v.sample
                        val lastIdx = buf.size - 1
                        val idx0 = v.pos.toInt().coerceIn(0, lastIdx)
                        val idx1 = (idx0 + 1).coerceAtMost(lastIdx)
                        val frac = (v.pos - idx0).toFloat().coerceIn(0f, 1f)
                        var s = buf[idx0] + (buf[idx1] - buf[idx0]) * frac
                        if (!s.isFinite()) s = 0f

                        if (v.drive > 0.01f) {
                            s = FastDsp.fastTanh(s * (1f + v.drive * 3f))
                        }
                        if (!v.filterBypass) {
                            val a = v.filterAlpha
                            val r = v.filterRes
                            val hp1 = s - v.filterLp - r * v.filterBp
                            v.filterBp = (v.filterBp + a * hp1).coerceIn(-3f, 3f)
                            v.filterLp = (v.filterLp + a * v.filterBp).coerceIn(-3f, 3f)
                            if (tierNow != AudioPerformanceTier.ECO_2GB) {
                                val hp2 = s - v.filterLp - r * v.filterBp
                                v.filterBp = (v.filterBp + a * hp2).coerceIn(-3f, 3f)
                                v.filterLp = (v.filterLp + a * v.filterBp).coerceIn(-3f, 3f)
                            }
                            v.filterLp = FastDsp.flushDenormal(v.filterLp)
                            v.filterBp = FastDsp.flushDenormal(v.filterBp)
                            if (!v.filterLp.isFinite() || !v.filterBp.isFinite()) {
                                v.filterLp = 0f
                                v.filterBp = 0f
                                s = 0f
                            } else {
                                s = v.filterLp
                            }
                        }

                        when (v.envStage) {
                            0 -> {
                                v.envPos += 1f
                                v.envLevel = (v.envPos * v.attackStep).coerceIn(0f, 1f)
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
                                v.envLevel *= v.decayMult
                                if (v.envLevel < 0.001f || v.envPos >= v.decaySamples * 1.6f) {
                                    v.active = false
                                    continue
                                }
                            }
                            else -> {
                                v.envPos += 1f
                                v.envLevel *= v.fadeMult
                                if (v.envPos >= v.fadeSamples || v.envLevel < 0.001f) {
                                    v.active = false
                                    continue
                                }
                            }
                        }

                        // Micro-fondu de fin de région (48 échantillons ~1 ms) pour supprimer les clics de découpe/boucle
                        val distToEdge = if (v.reverse) (v.pos - v.startPos) else (v.endPos - v.pos)
                        val edgeFade = if (distToEdge < 48.0) (distToEdge / 48.0).toFloat().coerceIn(0f, 1f) else 1f
                        val outS = s * v.envLevel * v.stealFadeGain * edgeFade
                        val l = outS * v.gainL
                        val r = outS * v.gainR
                        if (v.isAudioClip) {
                            clipL += l
                            clipR += r
                        } else {
                            drumL += l
                            drumR += r
                        }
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

                    var dOutL: Float
                    var dOutR: Float
                    if (drumsFxActive) {
                        drumsFx.processStereo(drumL, drumR, fxDrumsSlots, bpm, 0f)
                        dOutL = drumsFx.outL * smoothDGL
                        dOutR = drumsFx.outR * smoothDGR
                    } else {
                        dOutL = drumL * smoothDGL
                        dOutR = drumR * smoothDGR
                    }
                    if (dFiltAlpha < 0.99f) {
                        dFiltLpL = FastDsp.flushDenormal(dFiltLpL + dFiltAlpha * (dOutL - dFiltLpL))
                        dFiltLpR = FastDsp.flushDenormal(dFiltLpR + dFiltAlpha * (dOutR - dFiltLpR))
                        dOutL = dFiltLpL
                        dOutR = dFiltLpR
                    }
                    val dPk = maxOf(abs(dOutL), abs(dOutR))
                    if (dPk > blockDrumsPeak) blockDrumsPeak = dPk
                    if (dSendA > 0.005f) {
                        sendAL += dOutL * dSendA
                        sendAR += dOutR * dSendA
                    }
                    if (dSendB > 0.005f) {
                        sendBL += dOutL * dSendB
                        sendBR += dOutR * dSendB
                    }

                    // ---- Bus 2 : Basse ----
                    val bassMono = bassDsp.processSample()
                    var bOutL: Float
                    var bOutR: Float
                    if (bassFxActive) {
                        bassFx.processStereo(bassMono, bassMono, fxBassSlots, bpm, sidechainEnv)
                        bOutL = bassFx.outL * smoothBGL
                        bOutR = bassFx.outR * smoothBGR
                    } else {
                        bOutL = bassMono * smoothBGL
                        bOutR = bassMono * smoothBGR
                    }
                    if (bFiltAlpha < 0.99f) {
                        bFiltLpL = FastDsp.flushDenormal(bFiltLpL + bFiltAlpha * (bOutL - bFiltLpL))
                        bFiltLpR = FastDsp.flushDenormal(bFiltLpR + bFiltAlpha * (bOutR - bFiltLpR))
                        bOutL = bFiltLpL
                        bOutR = bFiltLpR
                    }
                    val bPk = maxOf(abs(bOutL), abs(bOutR))
                    if (bPk > blockBassPeak) blockBassPeak = bPk
                    if (bSendA > 0.005f) {
                        sendAL += bOutL * bSendA
                        sendAR += bOutR * bSendA
                    }
                    if (bSendB > 0.005f) {
                        sendBL += bOutL * bSendB
                        sendBR += bOutR * bSendB
                    }

                    // ---- Bus 3 : Synthé ----
                    val synthMono = synthDsp.processSample()
                    var sOutL: Float
                    var sOutR: Float
                    if (synthFxActive) {
                        synthFx.processStereo(synthMono, synthMono, fxSynthSlots, bpm, sidechainEnv)
                        sOutL = synthFx.outL * smoothSGL
                        sOutR = synthFx.outR * smoothSGR
                    } else {
                        sOutL = synthMono * smoothSGL
                        sOutR = synthMono * smoothSGR
                    }
                    if (sFiltAlpha < 0.99f) {
                        sFiltLpL = FastDsp.flushDenormal(sFiltLpL + sFiltAlpha * (sOutL - sFiltLpL))
                        sFiltLpR = FastDsp.flushDenormal(sFiltLpR + sFiltAlpha * (sOutR - sFiltLpR))
                        sOutL = sFiltLpL
                        sOutR = sFiltLpR
                    }
                    val sPk = maxOf(abs(sOutL), abs(sOutR))
                    if (sPk > blockSynthPeak) blockSynthPeak = sPk
                    if (sSendA > 0.005f) {
                        sendAL += sOutL * sSendA
                        sendAR += sOutR * sSendA
                    }
                    if (sSendB > 0.005f) {
                        sendBL += sOutL * sSendB
                        sendBR += sOutR * sSendB
                    }
                    if (mFxSend > 0.005f) {
                        val mSnd = mFxSend * 0.5f
                        sendAL += (dOutL + bOutL + sOutL + clipL) * mSnd
                        sendAR += (dOutR + bOutR + sOutR + clipR) * mSnd
                        sendBL += (dOutL + bOutL + sOutL + clipL) * mSnd
                        sendBR += (dOutR + bOutR + sOutR + clipR) * mSnd
                    }

                    // ---- Bus Aux A : Écho ping-pong (bypassé si inactif & queue terminée) ----
                    var auxDL = 0f
                    var auxDR = 0f
                    if (abs(sendAL) > 0.0005f || abs(sendAR) > 0.0005f) {
                        auxATailRemaining = delayFrames * 3
                    }
                    if (auxATailRemaining > 0) {
                        var readIdx = delayWrite - delayFrames
                        if (readIdx < 0) readIdx += maxDelaySamples
                        auxDL = delayL[readIdx]
                        auxDR = delayR[readIdx]
                        val writeL = sendAL + auxDR * delayFb
                        val writeR = sendAR + auxDL * delayFb
                        if (!writeL.isFinite() || !writeR.isFinite()) {
                            delayL.fill(0f)
                            delayR.fill(0f)
                            auxDL = 0f
                            auxDR = 0f
                            auxATailRemaining = 0
                        } else {
                            delayL[delayWrite] = writeL.coerceIn(-2f, 2f)
                            delayR[delayWrite] = writeR.coerceIn(-2f, 2f)
                            delayWrite = if (delayWrite + 1 >= maxDelaySamples) 0 else delayWrite + 1
                            auxATailRemaining--
                        }
                    }

                    // ---- Bus Aux B : Réverb salle (bypassée si inactive & queue terminée) ----
                    var revL = 0f
                    var revR = 0f
                    val revIn = (sendBL + sendBR) * 0.35f
                    val revCombCount = if (tierNow == AudioPerformanceTier.ECO_2GB) 2 else 4
                    if (abs(revIn) > 0.0005f) {
                        auxBTailRemaining = if (tierNow == AudioPerformanceTier.ECO_2GB) currentSampleRate else (currentSampleRate * 3) / 2
                    }
                    if (auxBTailRemaining > 0) {
                        var nanDetected = false
                        var revEnergy = 0f
                        for (c in 0 until revCombCount) {
                            val bufL = combsL[c]
                            val iL = combIdxL[c]
                            val oL = bufL[iL]
                            val stL = FastDsp.flushDenormal(oL * (1f - combDamp) + combStoreL[c] * combDamp)
                            val nextL = revIn + stL * combFb
                            if (!nextL.isFinite()) {
                                nanDetected = true
                                break
                            }
                            combStoreL[c] = stL
                            bufL[iL] = FastDsp.flushDenormal(nextL.coerceIn(-2f, 2f))
                            combIdxL[c] = if (iL + 1 >= bufL.size) 0 else iL + 1
                            revL += oL

                            val bufR = combsR[c]
                            val iR = combIdxR[c]
                            val oR = bufR[iR]
                            val stR = FastDsp.flushDenormal(oR * (1f - combDamp) + combStoreR[c] * combDamp)
                            val nextR = revIn + stR * combFb
                            if (!nextR.isFinite()) {
                                nanDetected = true
                                break
                            }
                            combStoreR[c] = stR
                            bufR[iR] = FastDsp.flushDenormal(nextR.coerceIn(-2f, 2f))
                            combIdxR[c] = if (iR + 1 >= bufR.size) 0 else iR + 1
                            revR += oR
                            revEnergy += abs(oL) + abs(oR)
                        }
                        if (nanDetected) {
                            for (c in 0 until 4) {
                                combsL[c].fill(0f)
                                combsR[c].fill(0f)
                                combStoreL[c] = 0f
                                combStoreR[c] = 0f
                            }
                            revL = 0f
                            revR = 0f
                            auxBTailRemaining = 0
                        } else if (revEnergy < 1e-5f && abs(revIn) < 1e-5f) {
                            auxBTailRemaining = (auxBTailRemaining - 16).coerceAtLeast(0)
                        } else {
                            auxBTailRemaining--
                        }
                    }

                    // ---- Bus Master (équilibré, protégé par le limiteur doux ±0.995) ----
                    var sumL = (dOutL + bOutL + sOutL + clipL) + auxDL * 0.36f + revL * 0.16f
                    var sumR = (dOutR + bOutR + sOutR + clipR) + auxDR * 0.36f + revR * 0.16f

                    if (mFiltAlpha < 0.99f) {
                        mFiltLpL = FastDsp.flushDenormal(mFiltLpL + mFiltAlpha * (sumL - mFiltLpL))
                        mFiltLpR = FastDsp.flushDenormal(mFiltLpR + mFiltAlpha * (sumR - mFiltLpR))
                        sumL = mFiltLpL
                        sumR = mFiltLpR
                    }

                    // Test sinus 440 Hz (-12 dB) avec rampe douce 10 ms
                    if (testSineEnabled) {
                        testSineGain = (testSineGain + testSineFadeStep).coerceAtMost(1f)
                    } else if (testSineGain > 0f) {
                        testSineGain = (testSineGain - testSineFadeStep).coerceAtLeast(0f)
                    }
                    if (testSineGain > 0f) {
                        testSinePhase += testSineInc
                        if (testSinePhase >= 1f) testSinePhase -= 1f
                        val tone = FastDsp.fastSin01(testSinePhase) * 0.25f * testSineGain
                        sumL += tone
                        sumR += tone
                    }

                    val preMasterL: Float
                    val preMasterR: Float
                    if (masterFxActive) {
                        masterFx.processStereo(sumL, sumR, fxMasterSlots, bpm, 0f)
                        preMasterL = masterFx.outL * smoothMasterGain
                        preMasterR = masterFx.outR * smoothMasterGain
                    } else {
                        preMasterL = sumL * smoothMasterGain
                        preMasterR = sumR * smoothMasterGain
                    }

                    var rawL = FastDsp.sanitize(preMasterL)
                    var rawR = FastDsp.sanitize(preMasterR)

                    // Filtre DC 1-pôle (~18 Hz) respectant les basses sub 808 + anti-dénormalisé
                    val dcL = FastDsp.flushDenormal(rawL - dcPrevInL + dcBlockerR * dcPrevOutL)
                    dcPrevInL = rawL
                    if (dcL.isFinite()) dcPrevOutL = dcL else { dcPrevInL = 0f; dcPrevOutL = 0f }
                    val dcR = FastDsp.flushDenormal(rawR - dcPrevInR + dcBlockerR * dcPrevOutR)
                    dcPrevInR = rawR
                    if (dcR.isFinite()) dcPrevOutR = dcR else { dcPrevInR = 0f; dcPrevOutR = 0f }

                    val cleanL = dcPrevOutL
                    val cleanR = dcPrevOutR
                    val rawPeak = maxOf(abs(cleanL), abs(cleanR))
                    if (rawPeak > 1.02f) clipFlag = true
                    if (rawPeak > blockMasterPeak) blockMasterPeak = rawPeak

                    // Limiteur doux master strictement borné dans [-0.995, 0.995]
                    val outL = FastDsp.softLimit(cleanL)
                    val outR = FastDsp.softLimit(cleanR)

                    val base = i * 2
                    outBuffer[base] = outL
                    outBuffer[base + 1] = outR
                }

                // Une seule barrière atomique par bloc au lieu de 48 000/s
                if (updatedExactStep) {
                    exactStepBits.set(java.lang.Double.doubleToRawLongBits(latestExactStep))
                    if (activeArrangerSnap != null) {
                        songSampleAtomic.set(arrangerClock.songSampleFrame)
                        songBarAtomic.set(currentSongBar)
                        songSectionAtomic.set(currentSongSection)
                    }
                }

                var activeVoicesCount = synthDsp.activeVoiceCount()
                if (bassDsp.isActive) activeVoicesCount++
                for (vi in 0 until MAX_VOICES) {
                    if (voices[vi].active) activeVoicesCount++
                }

                val procEndNs = System.nanoTime()
                val blockDurationNs = (actualBlockFrames.toDouble() / currentSampleRate.toDouble()) * 1_000_000_000.0
                val isAudiblyActive = isPlaying || isCountingIn || testSineEnabled || activeVoicesCount > 0 || blockMasterPeak > 0.0005f
                val rawLoad = ((procEndNs - blockStartNs).toDouble() / blockDurationNs * 100.0).toFloat().coerceIn(0f, 100f)
                // Évite que la préemption OS pendant un silence inactif (émulateur / démarrage à froid) fasse clignoter CPU en rouge
                val effectiveLoad = if (isAudiblyActive) rawLoad else minOf(rawLoad, 15f)
                cpuLoadEma = cpuLoadEma * 0.85f + effectiveLoad * 0.15f
                cpuPeakHold = maxOf(effectiveLoad, cpuPeakHold * 0.96f)

                drumsPeakHold = maxOf(blockDrumsPeak, drumsPeakHold * 0.86f)
                bassPeakHold = maxOf(blockBassPeak, bassPeakHold * 0.86f)
                synthPeakHold = maxOf(blockSynthPeak, synthPeakHold * 0.86f)
                masterPeakHold = maxOf(blockMasterPeak, masterPeakHold * 0.88f)

                val activeTrack = track

                // Écriture bloquante complète (Float32 natif ou repli PCM 16 bits sécurisé)
                var offset = 0
                val totalSamples = outBuffer.size
                if (activeIsPcm16) {
                    for (si in 0 until totalSamples) {
                        val dither = nextRandFloat() - nextRandFloat()
                        pcm16OutBuffer[si] = FastDsp.floatToPcm16Dithered(outBuffer[si], dither)
                    }
                }
                var writeFailed = false
                var zeroRetries = 0
                while (offset < totalSamples && running) {
                    val written = try {
                        if (activeIsPcm16) {
                            activeTrack.write(pcm16OutBuffer, offset, totalSamples - offset, AudioTrack.WRITE_BLOCKING)
                        } else {
                            activeTrack.write(outBuffer, offset, totalSamples - offset, AudioTrack.WRITE_BLOCKING)
                        }
                    } catch (_: Throwable) {
                        -1
                    }
                    if (written < 0) {
                        writeFailed = true
                        break
                    }
                    if (written == 0) {
                        zeroRetries++
                        if (zeroRetries > MAX_ZERO_WRITE_RETRIES) {
                            writeFailed = true
                            break
                        }
                        try { Thread.sleep(1L) } catch (_: InterruptedException) { }
                        continue
                    }
                    zeroRetries = 0
                    offset += written
                    totalFramesWritten += written / 2L
                }
                if (writeFailed) {
                    consecutiveWriteFailures++
                    if (autoAdaptEnabled && !activeIsPcm16 && consecutiveWriteFailures >= 2) {
                        forcePcm16 = true
                        consecutiveWriteFailures = 0
                        val reason = "Erreurs d'écriture Float32 : bascule auto en PCM 16 bits"
                        lastAdaptationReason = reason
                        autoAdaptCounter.incrementAndGet()
                        AppErrorLog.warn("Audio", reason)
                    }
                    restartRequested = true
                    try { Thread.sleep(30L) } catch (_: InterruptedException) { }
                    continue
                } else {
                    consecutiveWriteFailures = 0
                }

                val nowNs = System.nanoTime()
                if (nowNs - lastStatsPushNs >= STATS_INTERVAL_NS) {
                    lastStatsPushNs = nowNs
                    // Route mise à jour par AudioDeviceCallback (zéro Binder IPC sur le thread audio)
                    currentRoute = outputRouteRef.get()

                    val rawUnderruns = try { activeTrack.underrunCount } catch (_: Throwable) { 0 }
                    if (shouldReanchorUnderrunBaseline(nowNs, ignoreUnderrunsUntilNs, isAudiblyActive, hadPlaybackGlitch)) {
                        underrunBaseline.set(rawUnderruns)
                        lastObservedUnderruns = 0
                        underrunsAtLastAdapt = 0
                    }
                    val underruns = (rawUnderruns - underrunBaseline.get()).coerceAtLeast(0)
                    if (underruns > 0 && isAudiblyActive) {
                        hadPlaybackGlitch = true
                    }
                    if (underruns < lastObservedUnderruns) {
                        lastObservedUnderruns = underruns
                        underrunsAtLastAdapt = underruns
                    }
                    var framesCount = try { activeTrack.bufferSizeInFrames } catch (_: Throwable) { actualBlockFrames }
                    if (framesCount < 1) framesCount = actualBlockFrames
                    val capacityFrames = try { activeTrack.bufferCapacityInFrames } catch (_: Throwable) { framesCount }
                    val headFrames = try { activeTrack.playbackHeadPosition.toLong() and 0xFFFFFFFFL } catch (_: Throwable) { 0L }
                    val queuedFrames = computeQueuedFrames(totalFramesWritten, headFrames, framesCount)
                    val bufferLoadPct = computeBufferLoadPercent(queuedFrames, framesCount)

                    // Agrandissement automatique du tampon + escalade Stable (6->8->10->12x) + repli PCM 16 si nécessaire
                    if (isAudiblyActive && underruns > lastObservedUnderruns) {
                        lastObservedUnderruns = underruns
                        var grownNow = false
                        if ((nowNs - lastAutoGrowNs) > AUTO_GROW_COOLDOWN_NS) {
                            val maxFrames = maxOf(nativeBurstFrames * 24, 16384)
                            val capFrames = try { activeTrack.bufferCapacityInFrames } catch (_: Throwable) { maxFrames }
                            val ceiling = minOf(maxFrames, capFrames.coerceAtLeast(framesCount))
                            if (framesCount < ceiling) {
                                val grown = minOf(framesCount + nativeBurstFrames * 2, ceiling)
                                val applied = try { activeTrack.setBufferSizeInFrames(grown) } catch (_: Throwable) { -1 }
                                if (applied > framesCount) {
                                    framesCount = applied
                                    autoGrowCounter.incrementAndGet()
                                    lastAutoGrowNs = nowNs
                                    grownNow = true
                                }
                            }
                        }

                        if (autoAdaptEnabled && (nowNs - lastAutoAdaptNs) > AUTO_ADAPT_COOLDOWN_NS) {
                            val deltaSinceAdapt = underruns - underrunsAtLastAdapt
                            when {
                                lowLatencyMode && (underruns >= 4 || (!grownNow && deltaSinceAdapt >= 2)) -> {
                                    lowLatencyMode = false
                                    targetBurstMultiplier = maxOf(targetBurstMultiplier, 8)
                                    val reason = "Coupures répétées : passage auto en mode Stable (8×)"
                                    lastAdaptationReason = reason
                                    autoAdaptCounter.incrementAndGet()
                                    lastAutoAdaptNs = nowNs
                                    underrunsAtLastAdapt = underruns
                                    AppErrorLog.warn("Audio", reason)
                                    restartRequested = true
                                }
                                !grownNow && targetBurstMultiplier < 12 && deltaSinceAdapt >= 2 -> {
                                    val nextMult = (targetBurstMultiplier + 2).coerceAtMost(12)
                                    targetBurstMultiplier = nextMult
                                    val reason = "Tampon saturé : élargissement auto (${nextMult}×)"
                                    lastAdaptationReason = reason
                                    autoAdaptCounter.incrementAndGet()
                                    lastAutoAdaptNs = nowNs
                                    underrunsAtLastAdapt = underruns
                                    AppErrorLog.warn("Audio", reason)
                                    restartRequested = true
                                }
                                !grownNow && !activeIsPcm16 && formatPrefId != "float32" && (targetBurstMultiplier >= 8 || underruns >= 6) && deltaSinceAdapt >= 2 -> {
                                    forcePcm16 = true
                                    val reason = "Coupures en Float32 : bascule auto en PCM 16 bits ditherisé"
                                    lastAdaptationReason = reason
                                    autoAdaptCounter.incrementAndGet()
                                    lastAutoAdaptNs = nowNs
                                    underrunsAtLastAdapt = underruns
                                    AppErrorLog.warn("Audio", reason)
                                    restartRequested = true
                                }
                            }
                        }
                    }

                    val estLatency = (framesCount.toFloat() / currentSampleRate.toFloat()) * 1000f
                    if (nowNs - lastMemoryPollNs >= MEMORY_POLL_INTERVAL_NS) {
                        lastMemoryPollNs = nowNs
                        cachedUsedMb = ((runtime.totalMemory() - runtime.freeMemory()) / (1024L * 1024L)).toInt().coerceAtLeast(0)
                        cachedMaxMb = (runtime.maxMemory() / (1024L * 1024L)).toInt().coerceAtLeast(1)
                    }
                    val usedMb = cachedUsedMb
                    val maxMb = cachedMaxMb
                    val fxRamKb = (
                        drumsFx.allocatedBufferBytes() +
                            bassFx.allocatedBufferBytes() +
                            synthFx.allocatedBufferBytes() +
                            masterFx.allocatedBufferBytes()
                        ) / 1024

                    _stats.value = AudioEngineStats(
                        isRunning = true,
                        isPlaying = isPlaying,
                        isCountingIn = isCountingIn,
                        countInBeatRemaining = countInBeatRemaining,
                        currentStep = currentPatternStep,
                        barCount = barCount,
                        sampleRate = currentSampleRate,
                        bufferFrames = framesCount,
                        nativeBurstFrames = nativeBurstFrames,
                        estimatedLatencyMs = estLatency,
                        underrunCount = underruns,
                        autoBufferGrowCount = autoGrowCounter.get(),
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
                        usedMemoryMb = usedMb,
                        maxMemoryMb = maxMb,
                        testSineEnabled = testSineEnabled,
                        isStableMode = !lowLatencyMode,
                        activeFormatLabel = activeFormatLabel,
                        outputRouteLabel = currentRoute.label,
                        activeBurstMultiplier = targetBurstMultiplier,
                        autoAdaptationCount = autoAdaptCounter.get(),
                        lastAdaptationReason = lastAdaptationReason,
                        performanceTierLabel = activeTier.label,
                        maxVoices = activeTier.maxDrumVoices,
                        fxBufferKb = fxRamKb,
                        audioFormatId = formatPrefId,
                        isEcoMode = activeTier == AudioPerformanceTier.ECO_2GB,
                        cpuPeakPercent = cpuPeakHold,
                        bufferCapacityFrames = capacityFrames,
                        bufferLoadPercent = bufferLoadPct,
                        currentSongSample = songSampleAtomic.get(),
                        currentSongBar = songBarAtomic.get(),
                        currentSongSectionIndex = songSectionAtomic.get(),
                    )
                }
            }
        } finally {
            running = false
            _stats.value = _stats.value.copy(isRunning = false, isPlaying = false, testSineEnabled = false)
            try {
                track?.stop()
                track?.release()
            } catch (_: Throwable) { }
        }
    }

    companion object {
        private const val MAX_VOICES = 32
        private const val MAX_SCHEDULED_HITS = 64
        private const val BYTES_PER_STEREO_FLOAT_FRAME = 8
        private const val BYTES_PER_STEREO_PCM16_FRAME = 4
        private const val VOICE_HEADROOM = 0.5f // -6 dB par voix
        private const val STATS_INTERVAL_NS = 66_000_000L // ~15 Hz (fluide pour les vumètres, léger pour l'UI)
        private const val MEMORY_POLL_INTERVAL_NS = 500_000_000L // 2 Hz pour les stats RAM
        private const val AUTO_GROW_COOLDOWN_NS = 800_000_000L
        private const val AUTO_ADAPT_COOLDOWN_NS = 3_000_000_000L
        private const val FOCUS_RETRY_COOLDOWN_NS = 2_000_000_000L
        const val MIN_USER_BUFFER_FRAMES = 128
        const val MAX_USER_BUFFER_FRAMES = 1024
        const val BUFFER_STEP_FRAMES = 64

        /** Aligne une taille de tampon demandée sur un pas propre de 64 échantillons dans [128..1024]. */
        fun snapBufferFrames(frames: Int): Int {
            val clamped = frames.coerceIn(MIN_USER_BUFFER_FRAMES, MAX_USER_BUFFER_FRAMES)
            val snapped = ((clamped + BUFFER_STEP_FRAMES / 2) / BUFFER_STEP_FRAMES) * BUFFER_STEP_FRAMES
            return snapped.coerceIn(MIN_USER_BUFFER_FRAMES, MAX_USER_BUFFER_FRAMES)
        }

        /** Calcule le nombre de frames encore en attente dans le tampon circulaire AudioTrack. */
        fun computeQueuedFrames(
            totalFramesWritten: Long,
            playbackHeadFrames: Long,
            activeBufferFrames: Int,
        ): Long {
            if (activeBufferFrames <= 0 || totalFramesWritten <= 0L) return 0L
            val written32 = totalFramesWritten and 0xFFFFFFFFL
            val head32 = playbackHeadFrames and 0xFFFFFFFFL
            val rawDiff = written32 - head32
            return when {
                rawDiff < -activeBufferFrames.toLong() * 4L ->
                    (rawDiff + 0x1_0000_0000L).coerceIn(0L, activeBufferFrames.toLong())
                rawDiff <= 0L -> 0L
                else -> rawDiff.coerceIn(0L, activeBufferFrames.toLong())
            }
        }

        /** Convertit les frames en attente en pourcentage de remplissage du tampon [0..100]. */
        fun computeBufferLoadPercent(queuedFrames: Long, activeBufferFrames: Int): Float {
            if (activeBufferFrames <= 0) return 0f
            return ((queuedFrames.toFloat() / activeBufferFrames.toFloat()) * 100f).coerceIn(0f, 100f)
        }

        /** Borne un argument flottant entrant en rejetant NaN / Infini vers une valeur sûre. */
        fun clampFiniteArg(value: Float, defaultValue: Float, min: Float, max: Float): Float =
            if (value.isFinite()) value.coerceIn(min, max) else defaultValue.coerceIn(min, max)

        /**
         * Ignore les micro-coupures de silence survenant pendant le démarrage à froid
         * (émulateur / ART JIT) ou tant qu'aucun son n'est joué, afin d'éviter les faux voyants rouges.
         */
        fun shouldReanchorUnderrunBaseline(
            nowNs: Long,
            ignoreUntilNs: Long,
            isAudiblyActive: Boolean,
            hadPlaybackGlitch: Boolean,
        ): Boolean = nowNs < ignoreUntilNs || (!isAudiblyActive && !hadPlaybackGlitch)

        private const val WARMUP_GRACE_NS = 1_500_000_000L
        private const val MAX_ZERO_WRITE_RETRIES = 25
        private val EMPTY_SAMPLES = FloatArray(1)
    }
}
