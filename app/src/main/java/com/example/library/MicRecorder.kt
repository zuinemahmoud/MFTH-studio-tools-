package com.example.library

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.abs

/**
 * Enregistreur microphone temps réel basé sur AudioRecord (PCM 16 bits mono).
 * Nécessite la permission RECORD_AUDIO accordée au moment de l'appel.
 */
class MicRecorder(private val sampleRate: Int) {

    private val recording = AtomicBoolean(false)
    private var workerThread: Thread? = null
    private var audioRecord: AudioRecord? = null
    private var collectedSamples = ArrayList<ShortArray>()
    private var totalSamples = 0

    private val _isRecording = MutableStateFlow(false)
    val isRecording: StateFlow<Boolean> = _isRecording.asStateFlow()

    private val _peakLevel = MutableStateFlow(0f)
    val peakLevel: StateFlow<Float> = _peakLevel.asStateFlow()

    private val _durationSec = MutableStateFlow(0f)
    val durationSec: StateFlow<Float> = _durationSec.asStateFlow()

    @SuppressLint("MissingPermission")
    fun start(): Result<Unit> {
        if (recording.get()) return Result.success(Unit)
        return runCatching {
            val minBuf = AudioRecord.getMinBufferSize(
                sampleRate,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
            )
            if (minBuf <= 0) error("Microphone indisponible sur cet appareil.")
            val bufSize = (minBuf * 2).coerceAtLeast(4096)
            val rec = AudioRecord(
                MediaRecorder.AudioSource.MIC,
                sampleRate,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                bufSize,
            )
            if (rec.state != AudioRecord.STATE_INITIALIZED) {
                rec.release()
                error("Impossible d'initialiser le microphone.")
            }

            synchronized(this) {
                collectedSamples = ArrayList(64)
                totalSamples = 0
            }
            audioRecord = rec
            recording.set(true)
            _isRecording.value = true
            _peakLevel.value = 0f
            _durationSec.value = 0f

            rec.startRecording()
            val maxSamples = sampleRate * AudioSampleProcessor.MAX_SAMPLE_SECONDS
            workerThread = Thread({
                val chunk = ShortArray(1024)
                while (recording.get()) {
                    val read = rec.read(chunk, 0, chunk.size)
                    if (read > 0) {
                        var peak = 0
                        for (i in 0 until read) {
                            val a = abs(chunk[i].toInt())
                            if (a > peak) peak = a
                        }
                        _peakLevel.value = (peak / 32768f).coerceIn(0f, 1f)
                        val copy = chunk.copyOf(read)
                        val currentTotal = synchronized(this) {
                            collectedSamples.add(copy)
                            totalSamples += read
                            totalSamples
                        }
                        _durationSec.value = currentTotal.toFloat() / sampleRate
                        if (currentTotal >= maxSamples) {
                            recording.set(false)
                            break
                        }
                    }
                }
            }, "PulseForge-Mic").apply {
                priority = Thread.MAX_PRIORITY - 1
                start()
            }
        }
    }

    /** Arrête l'enregistrement et renvoie le buffer mono float32. */
    fun stopAndGetPcm(): FloatArray {
        recording.set(false)
        try {
            workerThread?.join(600L)
        } catch (_: InterruptedException) {
        }
        workerThread = null
        try {
            audioRecord?.stop()
            audioRecord?.release()
        } catch (_: Throwable) {
        }
        audioRecord = null
        _isRecording.value = false
        _peakLevel.value = 0f

        val merged = synchronized(this) {
            val out = FloatArray(totalSamples)
            var offset = 0
            for (c in collectedSamples) {
                for (s in c) {
                    out[offset++] = (s / 32768f).coerceIn(-1f, 1f)
                }
            }
            collectedSamples.clear()
            totalSamples = 0
            out
        }
        val clamped = AudioSampleProcessor.clampDuration(merged, sampleRate)
        val dcCleaned = AudioSampleProcessor.removeDcOffset(clamped)
        AudioSampleProcessor.applyFadeEdges(dcCleaned, 64)
        return dcCleaned
    }

    fun release() {
        stopAndGetPcm()
    }
}
