package com.example.audio

import androidx.compose.runtime.Immutable

@Immutable
data class AudioEngineStats(
    val isRunning: Boolean = false,
    val isPlaying: Boolean = false,
    val isCountingIn: Boolean = false,
    val countInBeatRemaining: Int = 0,
    val currentStep: Int = -1,
    val barCount: Long = 0L,
    val sampleRate: Int = 48000,
    val bufferFrames: Int = 512,
    val nativeBurstFrames: Int = 256,
    val estimatedLatencyMs: Float = 0f,
    val underrunCount: Int = 0,
    val autoBufferGrowCount: Int = 0,
    val cpuLoadPercent: Float = 0f,
    val activeVoices: Int = 0,
    val drumsPeak: Float = 0f,
    val bassPeak: Float = 0f,
    val synthPeak: Float = 0f,
    val masterPeak: Float = 0f,
    val isClipping: Boolean = false,
    val hasAudioFocus: Boolean = true,
    val currentExactStep: Double = 0.0,
    val patternAdvanceCount: Long = 0L,
    val usedMemoryMb: Int = 0,
    val maxMemoryMb: Int = 0,
    val testSineEnabled: Boolean = false,
    val isStableMode: Boolean = true,
    val activeFormatLabel: String = "PCM Float 32",
    val outputRouteLabel: String = "Haut-parleur",
    val activeBurstMultiplier: Int = 6,
    val autoAdaptationCount: Int = 0,
    val lastAdaptationReason: String = "",
)
