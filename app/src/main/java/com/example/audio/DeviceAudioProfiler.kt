package com.example.audio

import android.app.ActivityManager
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.os.Build
import com.example.fx.BusFxChainProcessor
import com.example.fx.FxSlot
import com.example.fx.FxType
import com.example.instruments.BassSynthDsp
import com.example.instruments.PolySynthDsp
import com.example.instruments.WaveType

/** Route de sortie audio active détectée sur l'appareil (aucune permission requise). */
enum class AudioOutputRoute(val id: String, val label: String) {
    SPEAKER("speaker", "Haut-parleur"),
    WIRED("wired", "Casque / Aux"),
    BLUETOOTH("bluetooth", "Bluetooth"),
    USB("usb", "Audio USB"),
}

/** Profil de stabilité recommandé en fonction du matériel et du benchmark DSP réel. */
enum class AudioStabilityTier(val id: String, val label: String) {
    PRO_LOW_LATENCY("pro", "Pro réactif"),
    BALANCED_STABLE("balanced", "Équilibré stable"),
    SAFE_COMPAT("safe", "Compatibilité"),
    ULTRA_SAFE("ultra_safe", "Ultra-stable"),
}

/**
 * Niveau de performance / budget mémoire du moteur audio :
 * - ECO_2GB : calibré pour téléphones Android à 2–3 Go RAM (zéro grésillement, PCM 16 bits sûr, 16 voix, FX compacts)
 * - BALANCED : téléphones milieu de gamme (4–5 Go RAM, 24 voix)
 * - HIGH : téléphones performants (6 Go+ RAM, 32 voix)
 */
enum class AudioPerformanceTier(
    val id: String,
    val label: String,
    val maxDrumVoices: Int,
    val maxSynthVoices: Int,
    val compactBuffers: Boolean,
    val defaultBurstMult: Int,
    val defaultRingBufferFloor: Int,
    val preferPcm16ByDefault: Boolean,
) {
    ECO_2GB(
        id = "eco_2gb",
        label = "Éco 2 Go",
        maxDrumVoices = 16,
        maxSynthVoices = 6,
        compactBuffers = true,
        defaultBurstMult = 10,
        defaultRingBufferFloor = 4096,
        preferPcm16ByDefault = true,
    ),
    BALANCED(
        id = "balanced",
        label = "Équilibré",
        maxDrumVoices = 24,
        maxSynthVoices = 8,
        compactBuffers = false,
        defaultBurstMult = 8,
        defaultRingBufferFloor = 2048,
        preferPcm16ByDefault = false,
    ),
    HIGH(
        id = "high",
        label = "Haute perf",
        maxDrumVoices = 32,
        maxSynthVoices = 8,
        compactBuffers = false,
        defaultBurstMult = 6,
        defaultRingBufferFloor = 1024,
        preferPcm16ByDefault = false,
    );

    companion object {
        fun fromId(id: String): AudioPerformanceTier? = entries.firstOrNull { it.id == id }
    }
}

/** Choix du format PCM de sortie (Auto choisit PCM 16 bits sûr sur les téléphones 2 Go RAM). */
enum class AudioFormatPreference(val id: String, val label: String) {
    AUTO("auto", "Auto"),
    PCM16("pcm16", "PCM 16 (sûr)"),
    FLOAT32("float32", "Float 32");

    companion object {
        fun fromId(id: String): AudioFormatPreference = entries.firstOrNull { it.id == id } ?: AUTO
    }
}

/** Caractéristiques matérielles et audio mesurées sur le téléphone. */
data class DeviceHardwareFacts(
    val manufacturer: String,
    val model: String,
    val device: String,
    val hardware: String,
    val sdkInt: Int,
    val cpuCores: Int,
    val totalRamMb: Int,
    val maxHeapMb: Int,
    val isLowRamDevice: Boolean,
    val hasLowLatencyFeature: Boolean,
    val hasProAudioFeature: Boolean,
    val nativeSampleRate: Int,
    val nativeBurstFrames: Int,
    val minFloatBufferFrames: Int,
    val outputRoute: AudioOutputRoute,
    val isEmulator: Boolean,
)

/** Résultat d'un micro-benchmark DSP réel exécuté hors thread UI. */
data class DspBenchmarkResult(
    val cpuLoadPercent: Float,
    val renderedFrames: Int,
    val sampleRate: Int,
    val isClean: Boolean,
    val elapsedMs: Float,
)

/** Configuration audio optimale calculée pour cet appareil précis. */
data class RecommendedAudioProfile(
    val tier: AudioStabilityTier,
    val bufferFrames: Int,
    val lowLatencyMode: Boolean,
    val burstMultiplier: Int,
    val preferPcm16Fallback: Boolean,
    val recommendedCalibrationMs: Int,
    val summary: String,
    val reasons: List<String>,
    val facts: DeviceHardwareFacts,
    val benchmark: DspBenchmarkResult? = null,
    val performanceTier: AudioPerformanceTier = AudioPerformanceTier.BALANCED,
)

/**
 * Détecteur universel du meilleur setup audio pour chaque téléphone Android :
 * - Inspecte les capacités matérielles (CPU, RAM, SDK, burst natif, route Bluetooth/USB/Casque)
 * - Mesure réellement la vitesse DSP via un court benchmark hors thread UI
 * - Calcule un profil stable garanti sans décrochages ni grésillements
 * - 100 % hors-ligne, aucune permission sensible requise
 */
object DeviceAudioProfiler {

    private const val BYTES_PER_STEREO_FLOAT_FRAME = 8

    fun collectFacts(context: Context): DeviceHardwareFacts {
        val appContext = context.applicationContext
        val audioManager = appContext.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val activityManager = appContext.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val pm = appContext.packageManager

        val nativeSr = audioManager.getProperty(AudioManager.PROPERTY_OUTPUT_SAMPLE_RATE)
            ?.toIntOrNull()
            ?.takeIf { it in 22050..192000 }
            ?: 48000
        val nativeBurst = audioManager.getProperty(AudioManager.PROPERTY_OUTPUT_FRAMES_PER_BUFFER)
            ?.toIntOrNull()
            ?.takeIf { it in 64..4096 }
            ?: 256

        val rawMinBytes = try {
            AudioTrack.getMinBufferSize(
                nativeSr,
                AudioFormat.CHANNEL_OUT_STEREO,
                AudioFormat.ENCODING_PCM_FLOAT,
            )
        } catch (_: Throwable) {
            -1
        }
        val minFloatFrames = if (rawMinBytes > 0) {
            rawMinBytes / BYTES_PER_STEREO_FLOAT_FRAME
        } else {
            -1
        }

        val totalRamMb = try {
            if (activityManager != null) {
                val info = ActivityManager.MemoryInfo()
                activityManager.getMemoryInfo(info)
                (info.totalMem / (1024L * 1024L)).toInt().coerceAtLeast(512)
            } else {
                2048
            }
        } catch (_: Throwable) {
            2048
        }

        val maxHeapMb = (Runtime.getRuntime().maxMemory() / (1024L * 1024L)).toInt().coerceAtLeast(64)
        val isLowRam = try {
            activityManager?.isLowRamDevice == true
        } catch (_: Throwable) {
            false
        }

        val hasLowLatency = try {
            pm.hasSystemFeature(PackageManager.FEATURE_AUDIO_LOW_LATENCY)
        } catch (_: Throwable) {
            false
        }
        val hasProAudio = try {
            pm.hasSystemFeature(PackageManager.FEATURE_AUDIO_PRO)
        } catch (_: Throwable) {
            false
        }

        val manufacturer = Build.MANUFACTURER.orEmpty()
        val model = Build.MODEL.orEmpty()
        val device = Build.DEVICE.orEmpty()
        val hardware = Build.HARDWARE.orEmpty()
        val fingerprint = Build.FINGERPRINT.orEmpty()
        val isEmulator = isLikelyEmulator(manufacturer, model, device, hardware, fingerprint)

        return DeviceHardwareFacts(
            manufacturer = manufacturer,
            model = model,
            device = device,
            hardware = hardware,
            sdkInt = Build.VERSION.SDK_INT,
            cpuCores = Runtime.getRuntime().availableProcessors().coerceAtLeast(1),
            totalRamMb = totalRamMb,
            maxHeapMb = maxHeapMb,
            isLowRamDevice = isLowRam,
            hasLowLatencyFeature = hasLowLatency,
            hasProAudioFeature = hasProAudio,
            nativeSampleRate = nativeSr,
            nativeBurstFrames = nativeBurst,
            minFloatBufferFrames = minFloatFrames,
            outputRoute = detectOutputRoute(audioManager),
            isEmulator = isEmulator,
        )
    }

    fun detectOutputRoute(audioManager: AudioManager): AudioOutputRoute {
        val devices = try {
            audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
        } catch (_: Throwable) {
            return AudioOutputRoute.SPEAKER
        }
        var hasBluetooth = false
        var hasUsb = false
        var hasWired = false
        for (dev in devices) {
            when (dev.type) {
                AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
                AudioDeviceInfo.TYPE_BLUETOOTH_SCO,
                AudioDeviceInfo.TYPE_BLE_HEADSET,
                AudioDeviceInfo.TYPE_BLE_SPEAKER,
                AudioDeviceInfo.TYPE_HEARING_AID -> hasBluetooth = true

                AudioDeviceInfo.TYPE_USB_DEVICE,
                AudioDeviceInfo.TYPE_USB_HEADSET,
                AudioDeviceInfo.TYPE_USB_ACCESSORY -> hasUsb = true

                AudioDeviceInfo.TYPE_WIRED_HEADSET,
                AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
                AudioDeviceInfo.TYPE_LINE_ANALOG,
                AudioDeviceInfo.TYPE_LINE_DIGITAL -> hasWired = true
            }
        }
        return when {
            hasUsb -> AudioOutputRoute.USB
            hasWired -> AudioOutputRoute.WIRED
            hasBluetooth -> AudioOutputRoute.BLUETOOTH
            else -> AudioOutputRoute.SPEAKER
        }
    }

    fun isLikelyEmulator(
        manufacturer: String,
        model: String,
        device: String,
        hardware: String,
        fingerprint: String,
    ): Boolean {
        val m = manufacturer.lowercase()
        val mod = model.lowercase()
        val dev = device.lowercase()
        val hw = hardware.lowercase()
        val fp = fingerprint.lowercase()
        return hw.contains("goldfish") ||
            hw.contains("ranchu") ||
            hw.contains("vbox") ||
            mod.contains("emulator") ||
            mod.contains("sdk_gphone") ||
            mod.contains("android sdk built for") ||
            dev.startsWith("generic") ||
            fp.startsWith("generic") ||
            fp.startsWith("unknown") ||
            m.contains("genymotion")
    }

    /** Détermine le palier mémoire/CPU (spécialement calibré dès 2 Go de RAM). */
    fun detectPerformanceTier(facts: DeviceHardwareFacts): AudioPerformanceTier = when {
        facts.isLowRamDevice ||
            facts.isEmulator ||
            facts.totalRamMb <= 3200 ||
            facts.maxHeapMb <= 192 ||
            (facts.cpuCores <= 4 && facts.totalRamMb < 4200) ->
            AudioPerformanceTier.ECO_2GB

        facts.totalRamMb >= 5600 && facts.cpuCores >= 6 ->
            AudioPerformanceTier.HIGH

        else -> AudioPerformanceTier.BALANCED
    }

    /**
     * Calcul pur et déterministe du profil optimal (testable unitairement sans Android).
     */
    fun recommendProfile(
        facts: DeviceHardwareFacts,
        benchmark: DspBenchmarkResult? = null,
    ): RecommendedAudioProfile {
        val reasons = mutableListOf<String>()
        val floatUnsupported = facts.minFloatBufferFrames <= 0
        val perfTier = detectPerformanceTier(facts)

        if (perfTier == AudioPerformanceTier.ECO_2GB) {
            reasons.add("Mode Éco 2 Go activé : PCM 16 bits ditherisé, 16 voix batterie, FX compacts.")
        }
        if (floatUnsupported) {
            reasons.add("Float32 non signalé par le pilote : repli PCM 16 bits sécurisé.")
        }
        if (facts.isEmulator) {
            reasons.add("Émulateur détecté : tampon étendu et mode stable forcé.")
        }
        if (facts.outputRoute == AudioOutputRoute.BLUETOOTH) {
            reasons.add("Sortie Bluetooth détectée : marge anti-coupure et calibration +40 ms.")
        } else if (facts.outputRoute == AudioOutputRoute.USB) {
            reasons.add("Interface audio USB détectée : trajet audio optimisé.")
        }
        if (facts.isLowRamDevice || facts.totalRamMb < 2500) {
            reasons.add("Mémoire limitée (${facts.totalRamMb} Mo) : profil ultra-stable.")
        } else if (facts.totalRamMb < 4000 || facts.cpuCores <= 4) {
            reasons.add("Matériel modeste (${facts.cpuCores} cœurs, ${facts.totalRamMb} Mo) : marge CPU élargie.")
        }
        if (facts.nativeBurstFrames >= 512) {
            reasons.add("Bloc natif large (${facts.nativeBurstFrames} fr) : alignement automatique.")
        }
        if (facts.sdkInt < 29) {
            reasons.add("Android API ${facts.sdkInt} : mode de performance standard privilégié.")
        }

        val benchLoad = benchmark?.cpuLoadPercent ?: 0f
        if (benchmark != null) {
            if (!benchmark.isClean) {
                reasons.add("Anomalie détectée pendant le test DSP : profil sécurisé.")
            } else {
                reasons.add("Benchmark DSP réel : ${"%.1f".format(benchLoad)}% du temps réel.")
            }
        }

        val tier = when {
            facts.isEmulator ||
                floatUnsupported ||
                facts.isLowRamDevice ||
                facts.totalRamMb < 2200 ||
                (benchmark != null && (!benchmark.isClean || benchLoad >= 55f)) ->
                AudioStabilityTier.ULTRA_SAFE

            facts.outputRoute == AudioOutputRoute.BLUETOOTH ||
                facts.sdkInt < 29 ||
                facts.totalRamMb < 3600 ||
                facts.cpuCores <= 4 ||
                facts.nativeBurstFrames >= 512 ||
                (benchmark != null && benchLoad >= 32f) ->
                AudioStabilityTier.SAFE_COMPAT

            (facts.hasProAudioFeature || (facts.hasLowLatencyFeature && facts.sdkInt >= 29)) &&
                facts.cpuCores >= 6 &&
                facts.totalRamMb >= 5500 &&
                facts.nativeBurstFrames <= 256 &&
                (benchmark == null || benchLoad < 18f) ->
                AudioStabilityTier.PRO_LOW_LATENCY

            else -> AudioStabilityTier.BALANCED_STABLE
        }

        // Alignement du tampon : reste toujours confortable et stable par défaut
        val baseBurst = facts.nativeBurstFrames.coerceIn(64, 1024)
        val (bufferFrames, burstMult, lowLatency, calMs) = when (tier) {
            AudioStabilityTier.PRO_LOW_LATENCY -> {
                val aligned = if (facts.outputRoute == AudioOutputRoute.USB) {
                    maxOf(256, baseBurst * 2)
                } else {
                    maxOf(512, baseBurst * 2)
                }.coerceIn(256, 1024)
                reasons.add("Matériel performant détecté : profil réactif propre et sans glitch.")
                Quad(aligned, 6, false, 0)
            }
            AudioStabilityTier.BALANCED_STABLE -> {
                val aligned = maxOf(512, baseBurst * 2).coerceIn(512, 1024)
                Quad(aligned, 6, false, 0)
            }
            AudioStabilityTier.SAFE_COMPAT -> {
                val aligned = maxOf(1024, baseBurst * 2).coerceIn(1024, 2048)
                val cal = if (facts.outputRoute == AudioOutputRoute.BLUETOOTH) 40 else 10
                Quad(aligned, 8, false, cal)
            }
            AudioStabilityTier.ULTRA_SAFE -> {
                val aligned = maxOf(1024, baseBurst * 3).coerceIn(1024, 2048)
                val cal = if (facts.outputRoute == AudioOutputRoute.BLUETOOTH) 60 else 15
                Quad(aligned, 10, false, cal)
            }
        }

        // Garantie de dépasser la taille minimale matérielle si disponible
        val safeBufferFrames = if (facts.minFloatBufferFrames > 0) {
            maxOf(bufferFrames, roundUpStandardBuffer(facts.minFloatBufferFrames))
        } else {
            bufferFrames
        }.coerceIn(256, 2048)

        val summary = when (tier) {
            AudioStabilityTier.PRO_LOW_LATENCY ->
                "Profil Pro réactif · $safeBufferFrames fr · Stable (${burstMult}× bloc natif)"
            AudioStabilityTier.BALANCED_STABLE ->
                "Profil Équilibré · $safeBufferFrames fr · Stable (${burstMult}× bloc natif)"
            AudioStabilityTier.SAFE_COMPAT ->
                "Profil Compatibilité · $safeBufferFrames fr · Anti-coupures (${burstMult}× bloc natif)"
            AudioStabilityTier.ULTRA_SAFE ->
                "Profil Ultra-stable · $safeBufferFrames fr · Protection max (${burstMult}× bloc natif)"
        }

        val preferPcm16 = floatUnsupported || perfTier.preferPcm16ByDefault || facts.isEmulator
        return RecommendedAudioProfile(
            tier = tier,
            bufferFrames = safeBufferFrames,
            lowLatencyMode = lowLatency,
            burstMultiplier = burstMult,
            preferPcm16Fallback = preferPcm16,
            recommendedCalibrationMs = calMs,
            summary = summary,
            reasons = reasons.ifEmpty { listOf("Configuration standard optimisée pour cet appareil.") },
            facts = facts,
            benchmark = benchmark,
            performanceTier = perfTier,
        )
    }

    /**
     * Exécute un vrai benchmark DSP court (~220 ms de synthèse poly + basse + FX)
     * pour mesurer la marge CPU réelle du téléphone.
     */
    fun runQuickDspBenchmark(sampleRate: Int, durationMs: Int = 220): DspBenchmarkResult {
        val sr = sampleRate.coerceIn(22050, 96000)
        val totalFrames = ((sr * durationMs.coerceIn(80, 1000)) / 1000).coerceAtLeast(1024)
        val bass = BassSynthDsp(sr).apply {
            wave = WaveType.SAW
            noteOn(36, 0f, 0.9f, accent = true, slide = false, gateSamples = totalFrames.toLong())
        }
        val poly = PolySynthDsp(sr).apply {
            osc1Wave = WaveType.SAW
            osc2Wave = WaveType.SQUARE
            listOf(57, 60, 64, 67, 71).forEach { noteOn(it, 0f, 0.75f, gateSamples = totalFrames.toLong()) }
        }
        val fx = BusFxChainProcessor(sr, maxSlots = 2)
        val slots = listOf(
            FxSlot(id = "bench_eq", type = FxType.EQ3, mix = 1f, p1 = 0.55f, p2 = 0.45f, bypass = false),
            FxSlot(id = "bench_delay", type = FxType.DELAY, mix = 0.25f, p1 = 0.4f, p2 = 0.3f, bypass = false),
        )

        var clean = true
        val t0 = System.nanoTime()
        for (i in 0 until totalFrames) {
            val b = bass.processSample() * 0.5f
            val p = poly.processSample() * 0.5f
            fx.processStereo(b + p, b + p, slots, bpm = 124, sidechainEnv = 0f)
            val l = FastDsp.softLimit(fx.outL)
            val r = FastDsp.softLimit(fx.outR)
            if (!l.isFinite() || !r.isFinite() || l !in -1f..1f || r !in -1f..1f) {
                clean = false
                break
            }
        }
        val elapsedNs = (System.nanoTime() - t0).coerceAtLeast(1L)
        val audioDurationNs = (totalFrames.toDouble() / sr.toDouble()) * 1_000_000_000.0
        val loadPct = ((elapsedNs.toDouble() / audioDurationNs) * 100.0).toFloat().coerceIn(0f, 200f)
        val elapsedMs = (elapsedNs / 1_000_000.0).toFloat()

        return DspBenchmarkResult(
            cpuLoadPercent = loadPct,
            renderedFrames = totalFrames,
            sampleRate = sr,
            isClean = clean,
            elapsedMs = elapsedMs,
        )
    }

    /** Détection complète matériel + route audio + micro-benchmark DSP réel. */
    fun detectAndRecommend(context: Context, withBenchmark: Boolean = true): RecommendedAudioProfile {
        val facts = collectFacts(context)
        val bench = if (withBenchmark) {
            runCatching { runQuickDspBenchmark(facts.nativeSampleRate) }.getOrNull()
        } else {
            null
        }
        return recommendProfile(facts, bench)
    }

    private fun roundUpStandardBuffer(frames: Int): Int = when {
        frames <= 256 -> 256
        frames <= 512 -> 512
        frames <= 1024 -> 1024
        else -> 2048
    }

    private data class Quad(
        val bufferFrames: Int,
        val burstMult: Int,
        val lowLatency: Boolean,
        val calibrationMs: Int,
    )
}
