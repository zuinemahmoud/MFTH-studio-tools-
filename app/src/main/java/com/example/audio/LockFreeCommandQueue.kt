package com.example.audio

import java.util.concurrent.atomic.AtomicInteger

/**
 * File de commandes SPSC (Single-Producer / Single-Consumer) sans verrou ni allocation.
 * Pré-alloue un tableau fixe d'objets commandes réutilisés en boucle.
 */
class LockFreeCommandQueue(capacity: Int = 512) {
    enum class Type {
        NONE,
        TRIGGER_PAD,
        BASS_NOTE_ON,
        BASS_NOTE_OFF,
        SYNTH_NOTE_ON,
        SYNTH_NOTE_OFF,
        SYNTH_ALL_OFF,
        SET_PLAYING,
        STOP_RESET,
        PANIC,
        SET_TEMPO,
        SET_SWING,
        SET_MASTER_GAIN,
        SET_METRONOME,
        SET_COUNT_IN,
        CLEAR_CLIP,
        RESET_UNDERRUNS,
        PREVIEW_SAMPLE,
    }

    class Command {
        @JvmField var type: Type = Type.NONE
        @JvmField var intArg: Int = 0
        @JvmField var floatArg1: Float = 0f
        @JvmField var floatArg2: Float = 0f
    }

    private val size: Int = if (capacity and (capacity - 1) == 0) capacity else 512
    private val mask: Int = size - 1
    private val buffer: Array<Command> = Array(size) { Command() }
    private val writeIndex = AtomicInteger(0)
    private val readIndex = AtomicInteger(0)

    /** Producteur (thread UI). Retourne false si la file est pleine. */
    fun enqueue(
        type: Type,
        intArg: Int = 0,
        floatArg1: Float = 0f,
        floatArg2: Float = 0f,
    ): Boolean {
        val w = writeIndex.get()
        val r = readIndex.get()
        if (w - r >= size) return false
        val slot = buffer[w and mask]
        slot.type = type
        slot.intArg = intArg
        slot.floatArg1 = floatArg1
        slot.floatArg2 = floatArg2
        writeIndex.lazySet(w + 1)
        return true
    }

    /** Consommateur (thread audio uniquement). Aucune allocation. */
    fun poll(out: Command): Boolean {
        val r = readIndex.get()
        val w = writeIndex.get()
        if (r >= w) return false
        val slot = buffer[r and mask]
        out.type = slot.type
        out.intArg = slot.intArg
        out.floatArg1 = slot.floatArg1
        out.floatArg2 = slot.floatArg2
        readIndex.lazySet(r + 1)
        return true
    }
}
