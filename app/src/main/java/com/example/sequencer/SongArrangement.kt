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

enum class SongStem(val id: String, val label: String, val shortLabel: String) {
    DRUMS("drums", "Batterie", "BAT"),
    BASS("bass", "Basse", "BAS"),
    SYNTH("synth", "Synthé", "SYN"),
}

enum class ArrangementPreset(val id: String, val label: String) {
    RADIO_STRUCTURE("radio", "Radio (Intro/Cpl/Ref/Break/Ref)"),
    CLUB_DROP("club", "Club Drop (Intro/Build/Drop/Break/Drop)"),
    MINIMAL_LIVE("live", "Live compact (A ×2 / B ×2)"),
    PROGRESSIVE_64("prog_64", "Progressif 32/64 pas"),
    AMAPIANO_JOURNEY("amapiano_build", "Amapiano (Intro/Perc/Log/Climax)"),
    PHONK_DRIFT("phonk_drift", "Phonk Drift (Intro/Drift/Drop/Ride)"),
    DRILL_WAR_STORY("drill_flow", "UK Drill (Slide In/Drop/Switch/Out)"),
    TECHNO_HYPNOSIS("techno_hypno", "Techno Hypnose (Kick/Rumble/Acid/Drop)");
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

    fun toggleStemMute(chain: List<SongEntry>, entryId: String, stem: SongStem): List<SongEntry> =
        chain.map { entry ->
            if (entry.id != entryId) {
                entry
            } else {
                when (stem) {
                    SongStem.DRUMS -> entry.copy(muteDrums = !entry.muteDrums)
                    SongStem.BASS -> entry.copy(muteBass = !entry.muteBass)
                    SongStem.SYNTH -> entry.copy(muteSynth = !entry.muteSynth)
                }
            }
        }

    fun cycleRepeats(repeats: Int): Int = when {
        repeats < 2 -> 2
        repeats < 4 -> 4
        repeats < 8 -> 8
        else -> 1
    }

    fun entrySteps(entry: SongEntry, patterns: List<PatternData>): Int {
        val pat = patterns.firstOrNull { it.id == entry.patternId } ?: return 16 * entry.repeats.coerceIn(1, 16)
        return pat.safeLength * entry.repeats.coerceIn(1, 16)
    }

    fun entryBars(entry: SongEntry, patterns: List<PatternData>): Int {
        val pat = patterns.firstOrNull { it.id == entry.patternId } ?: return entry.repeats.coerceIn(1, 16)
        val barSteps = pat.timeSignature.defaultBarSteps.coerceAtLeast(1)
        val barsPerCycle = kotlin.math.ceil(pat.safeLength.toDouble() / barSteps.toDouble()).toInt().coerceAtLeast(1)
        return barsPerCycle * entry.repeats.coerceIn(1, 16)
    }

    fun totalSteps(chain: List<SongEntry>, patterns: List<PatternData>): Int =
        chain.sumOf { entrySteps(it, patterns) }

    fun totalBars(chain: List<SongEntry>): Int =
        chain.sumOf { it.repeats.coerceIn(1, 16) }

    fun totalBars(chain: List<SongEntry>, patterns: List<PatternData>): Int =
        chain.sumOf { entryBars(it, patterns) }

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
     * Étend ou ajuste un pattern (ex. 16 -> 32 -> 64 pas) en dupliquant musicalement
     * le motif existant si la zone étendue est encore vide.
     */
    fun resizePatternWithTile(pattern: PatternData, targetLength: Int): PatternData {
        val safeTarget = targetLength.coerceIn(MIN_STEPS, MAX_STEPS)
        val prevLen = pattern.safeLength.coerceAtLeast(1)
        if (safeTarget <= prevLen) {
            return pattern.copy(lengthSteps = safeTarget)
        }
        val updatedTracks = pattern.tracks.map { trk ->
            val tPrev = trk.safeLength.coerceAtLeast(1)
            val hasUpperActive = trk.steps.drop(tPrev).take((safeTarget - tPrev).coerceAtLeast(0)).any { it.active }
            val nextSteps = trk.steps.mapIndexed { idx, step ->
                if (idx >= tPrev && idx < safeTarget && !hasUpperActive) {
                    val src = trk.stepAt(idx % tPrev)
                    src.copy(index = idx)
                } else {
                    step
                }
            }
            val nextTrkLen = if (trk.lengthSteps == prevLen) safeTarget else trk.lengthSteps.coerceAtLeast(safeTarget)
            trk.copy(lengthSteps = nextTrkLen.coerceIn(MIN_STEPS, MAX_STEPS), steps = nextSteps)
        }
        return pattern.copy(lengthSteps = safeTarget, tracks = updatedTracks)
    }

    /**
     * Génère une structure d'arrangement complète à partir des patterns existants du projet.
     * Applique des mutes de pistes progressifs (Intro sans basse, Break sans batterie) pour
     * obtenir immédiatement un arrangement dynamique sur 32/64 pas et plus.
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

        val specs: List<SongEntry> = when (preset) {
            ArrangementPreset.RADIO_STRUCTURE -> listOf(
                SongEntry(UUID.randomUUID().toString(), first.id, 0, repeats = 2, muteDrums = false, muteBass = true, muteSynth = false),
                SongEntry(UUID.randomUUID().toString(), first.id, 1, repeats = 4),
                SongEntry(UUID.randomUUID().toString(), second.id, 2, repeats = 4),
                SongEntry(UUID.randomUUID().toString(), third.id, 3, repeats = 2, muteDrums = true, muteBass = false, muteSynth = false),
                SongEntry(UUID.randomUUID().toString(), second.id, 4, repeats = 4),
                SongEntry(UUID.randomUUID().toString(), first.id, 5, repeats = 2, muteDrums = false, muteBass = true, muteSynth = false),
            )
            ArrangementPreset.CLUB_DROP -> listOf(
                SongEntry(UUID.randomUUID().toString(), first.id, 0, repeats = 2, muteDrums = false, muteBass = true, muteSynth = false),
                SongEntry(UUID.randomUUID().toString(), third.id, 1, repeats = 2, muteDrums = false, muteBass = true, muteSynth = false),
                SongEntry(UUID.randomUUID().toString(), second.id, 2, repeats = 4),
                SongEntry(UUID.randomUUID().toString(), third.id, 3, repeats = 2, muteDrums = true, muteBass = true, muteSynth = false),
                SongEntry(UUID.randomUUID().toString(), second.id, 4, repeats = 8),
                SongEntry(UUID.randomUUID().toString(), first.id, 5, repeats = 2, muteDrums = false, muteBass = true, muteSynth = false),
            )
            ArrangementPreset.MINIMAL_LIVE -> listOf(
                SongEntry(UUID.randomUUID().toString(), first.id, 0, repeats = 2),
                SongEntry(UUID.randomUUID().toString(), second.id, 1, repeats = 2),
                SongEntry(UUID.randomUUID().toString(), first.id, 2, repeats = 2),
                SongEntry(UUID.randomUUID().toString(), second.id, 3, repeats = 2),
            )
            ArrangementPreset.PROGRESSIVE_64 -> listOf(
                SongEntry(UUID.randomUUID().toString(), first.id, 0, repeats = 1, muteDrums = true, muteBass = true, muteSynth = false),
                SongEntry(UUID.randomUUID().toString(), first.id, 1, repeats = 1, muteDrums = false, muteBass = true, muteSynth = false),
                SongEntry(UUID.randomUUID().toString(), second.id, 2, repeats = 2),
                SongEntry(UUID.randomUUID().toString(), third.id, 3, repeats = 1, muteDrums = true, muteBass = false, muteSynth = false),
                SongEntry(UUID.randomUUID().toString(), second.id, 4, repeats = 2),
            )
            ArrangementPreset.AMAPIANO_JOURNEY -> listOf(
                SongEntry(UUID.randomUUID().toString(), first.id, 0, repeats = 2, muteDrums = false, muteBass = true, muteSynth = false),
                SongEntry(UUID.randomUUID().toString(), first.id, 1, repeats = 2, muteDrums = false, muteBass = false, muteSynth = true),
                SongEntry(UUID.randomUUID().toString(), second.id, 2, repeats = 4, muteDrums = false, muteBass = false, muteSynth = false),
                SongEntry(UUID.randomUUID().toString(), third.id, 3, repeats = 2, muteDrums = true, muteBass = false, muteSynth = false),
                SongEntry(UUID.randomUUID().toString(), second.id, 4, repeats = 4, muteDrums = false, muteBass = false, muteSynth = false),
            )
            ArrangementPreset.PHONK_DRIFT -> listOf(
                SongEntry(UUID.randomUUID().toString(), first.id, 0, repeats = 2, muteDrums = true, muteBass = true, muteSynth = false),
                SongEntry(UUID.randomUUID().toString(), first.id, 1, repeats = 2, muteDrums = false, muteBass = true, muteSynth = false),
                SongEntry(UUID.randomUUID().toString(), second.id, 2, repeats = 4, muteDrums = false, muteBass = false, muteSynth = false),
                SongEntry(UUID.randomUUID().toString(), third.id, 3, repeats = 2, muteDrums = true, muteBass = false, muteSynth = false),
                SongEntry(UUID.randomUUID().toString(), second.id, 4, repeats = 6, muteDrums = false, muteBass = false, muteSynth = false),
            )
            ArrangementPreset.DRILL_WAR_STORY -> listOf(
                SongEntry(UUID.randomUUID().toString(), first.id, 0, repeats = 2, muteDrums = false, muteBass = true, muteSynth = false),
                SongEntry(UUID.randomUUID().toString(), second.id, 1, repeats = 4, muteDrums = false, muteBass = false, muteSynth = false),
                SongEntry(UUID.randomUUID().toString(), third.id, 2, repeats = 2, muteDrums = false, muteBass = false, muteSynth = true),
                SongEntry(UUID.randomUUID().toString(), second.id, 3, repeats = 4, muteDrums = false, muteBass = false, muteSynth = false),
                SongEntry(UUID.randomUUID().toString(), first.id, 4, repeats = 2, muteDrums = false, muteBass = true, muteSynth = false),
            )
            ArrangementPreset.TECHNO_HYPNOSIS -> listOf(
                SongEntry(UUID.randomUUID().toString(), first.id, 0, repeats = 4, muteDrums = false, muteBass = true, muteSynth = true),
                SongEntry(UUID.randomUUID().toString(), first.id, 1, repeats = 4, muteDrums = false, muteBass = false, muteSynth = true),
                SongEntry(UUID.randomUUID().toString(), second.id, 2, repeats = 8, muteDrums = false, muteBass = false, muteSynth = false),
                SongEntry(UUID.randomUUID().toString(), third.id, 3, repeats = 2, muteDrums = true, muteBass = false, muteSynth = false),
                SongEntry(UUID.randomUUID().toString(), second.id, 4, repeats = 8, muteDrums = false, muteBass = false, muteSynth = false),
            )
        }
        return specs
    }
}
