package com.example.sequencer

import java.util.UUID

/**
 * Types de sections d'arrangement (Timeline Song Mode — Phase 5).
 */
enum class SongSectionType(
    val id: String,
    val label: String,
    val shortLabel: String,
    val defaultRepeats: Int,
) {
    INTRO("intro", "Intro", "INT", 2),
    VERSE("verse", "Couplet", "CPL", 4),
    CHORUS("chorus", "Refrain", "REF", 4),
    BREAK("break", "Break", "BRK", 2),
    DROP("drop", "Drop", "DRP", 4),
    OUTRO("outro", "Outro", "OUT", 2);

    companion object {
        fun inferFromPatternName(name: String): SongSectionType {
            val low = name.lowercase()
            return when {
                low.contains("intro") -> INTRO
                low.contains("couplet") || low.contains("verse") -> VERSE
                low.contains("refrain") || low.contains("chorus") -> CHORUS
                low.contains("break") || low.contains("pont") || low.contains("bridge") -> BREAK
                low.contains("drop") -> DROP
                low.contains("outro") || low.contains("fin") -> OUTRO
                else -> VERSE
            }
        }
    }
}

enum class ArrangementPreset(val id: String, val label: String) {
    RADIO_STRUCTURE("radio", "Radio (Intro/Cpl/Ref/Break/Ref)"),
    CLUB_DROP("club", "Club Drop (Intro/Build/Drop/Break/Drop)"),
    MINIMAL_LIVE("live", "Live compact (A ×2 / B ×2)");
}

/**
 * Helpers purs et testables pour manipuler la timeline d'arrangement (Song Mode).
 */
object SongTimelinePlanner {

    fun moveEntry(chain: List<SongEntry>, fromIndex: Int, toIndex: Int): List<SongEntry> {
        if (chain.size <= 1) return chain
        if (fromIndex !in chain.indices || toIndex !in chain.indices || fromIndex == toIndex) return chain
        val mutable = chain.sortedBy { it.orderIndex }.toMutableList()
        val moved = mutable.removeAt(fromIndex)
        mutable.add(toIndex, moved)
        return mutable.mapIndexed { idx, entry -> entry.copy(orderIndex = idx) }
    }

    fun duplicateEntry(chain: List<SongEntry>, entryId: String): List<SongEntry> {
        val sorted = chain.sortedBy { it.orderIndex }
        val idx = sorted.indexOfFirst { it.id == entryId }
        if (idx < 0) return sorted
        val original = sorted[idx]
        val copy = original.copy(id = UUID.randomUUID().toString())
        val out = sorted.toMutableList()
        out.add(idx + 1, copy)
        return out.mapIndexed { i, e -> e.copy(orderIndex = i) }
    }

    fun cycleRepeats(repeats: Int): Int = when {
        repeats < 2 -> 2
        repeats < 4 -> 4
        repeats < 8 -> 8
        else -> 1
    }

    fun totalBars(chain: List<SongEntry>): Int =
        chain.sumOf { it.repeats.coerceIn(1, 16) }

    fun estimateDurationSeconds(
        chain: List<SongEntry>,
        patterns: List<PatternData>,
        bpm: Int,
    ): Float {
        if (chain.isEmpty()) return 0f
        val safeBpm = bpm.coerceIn(MIN_BPM, MAX_BPM).toFloat()
        var totalBeats = 0f
        chain.forEach { entry ->
            val pat = patterns.firstOrNull { it.id == entry.patternId } ?: return@forEach
            val stepsPerBeat = pat.timeSignature.stepsPerBeat.coerceAtLeast(1).toFloat()
            val patBeats = pat.safeLength.toFloat() / stepsPerBeat
            totalBeats += patBeats * entry.repeats.coerceIn(1, 16)
        }
        return totalBeats * (60f / safeBpm)
    }

    /**
     * Génère une structure d'arrangement complète à partir des patterns existants du projet.
     * Si le projet n'a qu'un seul pattern, il est réutilisé proprement sans rien écraser.
     */
    fun buildPresetArrangement(
        preset: ArrangementPreset,
        patterns: List<PatternData>,
        activePatternId: String,
    ): List<SongEntry> {
        if (patterns.isEmpty()) return emptyList()
        val first = patterns.firstOrNull { it.id == activePatternId } ?: patterns.first()
        val second = patterns.firstOrNull { it.id != first.id } ?: first
        val third = patterns.firstOrNull { it.id != first.id && it.id != second.id } ?: second

        val blocks: List<Pair<PatternData, Int>> = when (preset) {
            ArrangementPreset.RADIO_STRUCTURE -> listOf(
                first to 2,   // Intro
                first to 4,   // Couplet
                second to 4,  // Refrain
                third to 2,   // Break
                second to 4,  // Refrain final
                first to 2,   // Outro
            )
            ArrangementPreset.CLUB_DROP -> listOf(
                first to 2,   // Intro
                third to 2,   // Build / Break
                second to 4,  // Drop 1
                third to 2,   // Break
                second to 8,  // Drop 2
                first to 2,   // Outro
            )
            ArrangementPreset.MINIMAL_LIVE -> listOf(
                first to 2,
                second to 2,
                first to 2,
                second to 2,
            )
        }
        return blocks.mapIndexed { idx, (pat, reps) ->
            SongEntry(
                id = UUID.randomUUID().toString(),
                patternId = pat.id,
                orderIndex = idx,
                repeats = reps,
            )
        }
    }
}
