package com.example.arranger

import com.example.music.MusicalScale
import com.example.sequencer.MAX_STEPS
import com.example.sequencer.ProjectState
import com.example.sequencer.SongEntry
import com.example.sequencer.SongSectionType
import com.example.sequencer.TimeSignature
import java.util.UUID

const val ARRANGER_SCHEMA_VERSION = 2

data class MusicalKey(
    val rootNote: Int = 0, // 0 = C .. 11 = B
    val scale: MusicalScale = MusicalScale.MINOR,
) {
    val safeRootNote: Int get() = ((rootNote % 12) + 12) % 12

    fun displayLabel(): String {
        val names = NOTE_NAMES
        return "${names[safeRootNote]} ${scale.label}"
    }

    companion object {
        private val NOTE_NAMES = arrayOf("C", "C#", "D", "D#", "E", "F", "F#", "G", "G#", "A", "A#", "B")
    }
}

enum class ArrangerTrackType(
    val id: String,
    val label: String,
    val shortLabel: String,
) {
    DRUMS("drums", "Batterie", "BAT"),
    BASS("bass", "Basse", "BAS"),
    SYNTH("synth", "Synthé", "SYN"),
    VOCAL_AUDIO("vocal_audio", "Audio / Voix", "AUD"),
    FX("fx", "FX", "FX");

    companion object {
        fun fromId(id: String): ArrangerTrackType =
            entries.firstOrNull { it.id == id } ?: DRUMS
    }
}

data class ArrangerTrack(
    val id: String,
    val type: ArrangerTrackType,
    val name: String,
    val volume: Float = 0.85f,
    val pan: Float = 0f,
    val muted: Boolean = false,
    val solo: Boolean = false,
    val orderIndex: Int = 0,
    val sendA: Float = 0f,
    val sendB: Float = 0f,
    val filterCutoff: Float = 1f,
)

data class ArrangerMidiNote(
    val pitch: Int,
    val startStep: Int,
    val durationSteps: Int = 1,
    val velocity: Float = 0.85f,
    val centsOffset: Float = 0f,
)

sealed interface ArrangerBlockContent {
    data class PatternBlock(
        val patternId: String,
        val linkGroupId: String? = null,
    ) : ArrangerBlockContent

    data class MidiBlock(
        val notes: List<ArrangerMidiNote>,
        val targetTrackType: ArrangerTrackType,
    ) : ArrangerBlockContent

    data class AudioBlock(
        val sampleId: String,
        val trimStart: Float = 0f,
        val trimEnd: Float = 1f,
        val sourceBpm: Int? = null,
        val durationMs: Long = 0L,
    ) : ArrangerBlockContent
}

data class ArrangerBlock(
    val id: String,
    val trackId: String,
    val startStep: Int,
    val lengthSteps: Int,
    val content: ArrangerBlockContent,
    val offsetSteps: Int = 0,
    val gainDb: Float = 0f,
    val fadeInMs: Float = 0f,
    val fadeOutMs: Float = 0f,
    val muted: Boolean = false,
) {
    val endStep: Int get() = startStep + lengthSteps.coerceAtLeast(1)
}

enum class ArrangerSectionType(
    val id: String,
    val label: String,
    val shortLabel: String,
    val defaultBars: Int,
) {
    INTRO("intro", "Intro", "INT", 4),
    VERSE("verse", "Couplet", "CPL", 8),
    BUILD("build", "Montée", "MNT", 4),
    CHORUS("chorus", "Refrain / Drop", "REF", 8),
    BREAK("break", "Break", "BRK", 4),
    BRIDGE("bridge", "Pont", "PNT", 4),
    OUTRO("outro", "Outro", "OUT", 4);

    companion object {
        fun fromId(id: String): ArrangerSectionType =
            entries.firstOrNull { it.id == id } ?: VERSE

        fun fromLegacy(legacy: SongSectionType): ArrangerSectionType = when (legacy) {
            SongSectionType.INTRO -> INTRO
            SongSectionType.VERSE -> VERSE
            SongSectionType.CHORUS -> CHORUS
            SongSectionType.BREAK -> BREAK
            SongSectionType.DROP -> CHORUS
            SongSectionType.OUTRO -> OUTRO
        }
    }
}

data class ArrangerSection(
    val id: String,
    val name: String,
    val type: ArrangerSectionType,
    val startBar: Int,
    val lengthBars: Int,
    val mutedTrackIds: Set<String> = emptySet(),
) {
    val endBar: Int get() = startBar + lengthBars.coerceAtLeast(1)
}

data class ArrangerLoopRegion(
    val enabled: Boolean = false,
    val startBar: Int = 0,
    val endBar: Int = 4,
) {
    fun normalized(totalBars: Int): ArrangerLoopRegion {
        val safeTotal = totalBars.coerceAtLeast(1)
        val safeStart = startBar.coerceIn(0, safeTotal - 1)
        val safeEnd = endBar.coerceIn(safeStart + 1, safeTotal)
        return copy(startBar = safeStart, endBar = safeEnd)
    }
}

data class ArrangerVersionMeta(
    val id: String,
    val label: String,
    val createdAtMs: Long,
)

data class ArrangerTimelineSnapshot(
    val key: MusicalKey = MusicalKey(),
    val timeSignature: TimeSignature = TimeSignature(4, 4, false),
    val tracks: List<ArrangerTrack> = ArrangementState.defaultTracks(),
    val blocks: List<ArrangerBlock> = emptyList(),
    val sections: List<ArrangerSection> = emptyList(),
    val loopRegion: ArrangerLoopRegion = ArrangerLoopRegion(),
    val automationLanes: List<ArrangerAutomationLane> = emptyList(),
)

data class ArrangerVersionSnapshot(
    val id: String,
    val label: String,
    val createdAtMs: Long,
    val snapshot: ArrangerTimelineSnapshot,
)

enum class ArrangerAutomationTarget(
    val id: String,
    val label: String,
    val minVal: Float,
    val maxVal: Float,
    val defaultVal: Float,
    val unit: String,
) {
    VOLUME("volume", "Volume", 0f, 1f, 0.85f, "%"),
    FILTER_CUTOFF("filter_cutoff", "Filtre Cutoff", 0f, 1f, 1.0f, "%"),
    PAN("pan", "Panoramique", -1f, 1f, 0f, ""),
    FX_SEND("fx_send", "Envoi FX", 0f, 1f, 0f, "%");

    companion object {
        fun fromId(id: String): ArrangerAutomationTarget =
            entries.firstOrNull { it.id == id } ?: VOLUME
    }
}

data class AutomationPoint(
    val step: Int,
    val value: Float,
)

data class ArrangerAutomationLane(
    val id: String = UUID.randomUUID().toString(),
    val trackId: String, // ID de piste (ex. "trk_drums", "trk_bass") ou "master"
    val target: ArrangerAutomationTarget,
    val points: List<AutomationPoint> = emptyList(),
    val enabled: Boolean = true,
) {
    /**
     * Évalue la valeur de l'automation au pas [step] par interpolation linéaire par morceaux.
     * Zéro allocation si la liste de points est vide.
     */
    fun evaluateAtStep(step: Double, fallback: Float = target.defaultVal): Float {
        if (!enabled || points.isEmpty()) return fallback
        if (points.size == 1) return points[0].value.coerceIn(target.minVal, target.maxVal)
        val s = step.toFloat()
        if (s <= points.first().step) return points.first().value.coerceIn(target.minVal, target.maxVal)
        if (s >= points.last().step) return points.last().value.coerceIn(target.minVal, target.maxVal)

        // Recherche dichotomique
        var lo = 0
        var hi = points.size - 1
        while (lo <= hi) {
            val mid = (lo + hi) ushr 1
            val pMid = points[mid]
            if (pMid.step == s.toInt()) return pMid.value.coerceIn(target.minVal, target.maxVal)
            if (pMid.step < s) lo = mid + 1 else hi = mid - 1
        }
        val idx1 = (lo - 1).coerceIn(0, points.size - 2)
        val idx2 = idx1 + 1
        val p1 = points[idx1]
        val p2 = points[idx2]
        val stepDiff = (p2.step - p1.step).coerceAtLeast(1)
        val progress = ((s - p1.step) / stepDiff.toFloat()).coerceIn(0f, 1f)
        val interpolated = p1.value + (p2.value - p1.value) * progress
        return interpolated.coerceIn(target.minVal, target.maxVal)
    }
}

data class ArrangementState(
    val schemaVersion: Int = ARRANGER_SCHEMA_VERSION,
    val id: String = "arr_default",
    val name: String = "Arrangement",
    val key: MusicalKey = MusicalKey(),
    val timeSignature: TimeSignature = TimeSignature(4, 4, false),
    val tracks: List<ArrangerTrack> = defaultTracks(),
    val blocks: List<ArrangerBlock> = emptyList(),
    val sections: List<ArrangerSection> = emptyList(),
    val loopRegion: ArrangerLoopRegion = ArrangerLoopRegion(),
    val versions: List<ArrangerVersionMeta> = emptyList(),
    val activeVersionId: String = "ver_a",
    val versionSnapshots: List<ArrangerVersionSnapshot> = emptyList(),
    val automationLanes: List<ArrangerAutomationLane> = emptyList(),
    val updatedAtMs: Long = System.currentTimeMillis(),
) {
    val stepsPerBar: Int get() = timeSignature.defaultBarSteps.coerceIn(4, MAX_STEPS)

    fun toTimelineSnapshot(): ArrangerTimelineSnapshot = ArrangerTimelineSnapshot(
        key = key,
        timeSignature = timeSignature,
        tracks = tracks,
        blocks = blocks,
        sections = sections,
        loopRegion = loopRegion,
        automationLanes = automationLanes,
    )

    fun withTimelineSnapshot(snap: ArrangerTimelineSnapshot): ArrangementState = copy(
        key = snap.key,
        timeSignature = snap.timeSignature,
        tracks = snap.tracks.ifEmpty { defaultTracks() },
        blocks = snap.blocks,
        sections = snap.sections,
        loopRegion = snap.loopRegion,
        automationLanes = snap.automationLanes,
        updatedAtMs = System.currentTimeMillis(),
    )

    fun totalBars(minimumBars: Int = 4): Int {
        val maxSectionBar = sections.maxOfOrNull { it.endBar } ?: 0
        val barSteps = stepsPerBar.coerceAtLeast(1)
        val maxBlockBar = blocks.maxOfOrNull {
            kotlin.math.ceil(it.endStep.toDouble() / barSteps.toDouble()).toInt()
        } ?: 0
        return maxOf(maxSectionBar, maxBlockBar, minimumBars).coerceAtLeast(1)
    }

    fun totalSteps(minimumBars: Int = 4): Int = totalBars(minimumBars) * stepsPerBar

    fun trackByType(type: ArrangerTrackType): ArrangerTrack? =
        tracks.firstOrNull { it.type == type }

    fun sectionAtBar(barIndex: Int): ArrangerSection? =
        sections.firstOrNull { barIndex >= it.startBar && barIndex < it.endBar }

    fun toLegacySongChain(): List<SongEntry> {
        val drumsTrackId = trackByType(ArrangerTrackType.DRUMS)?.id ?: TRACK_ID_DRUMS
        val bassTrackId = trackByType(ArrangerTrackType.BASS)?.id ?: TRACK_ID_BASS
        val synthTrackId = trackByType(ArrangerTrackType.SYNTH)?.id ?: TRACK_ID_SYNTH
        val barSteps = stepsPerBar.coerceAtLeast(1)

        if (sections.isNotEmpty()) {
            return sections.sortedBy { it.startBar }.mapIndexedNotNull { idx, sec ->
                val secStartStep = sec.startBar * barSteps
                val secEndStep = sec.endBar * barSteps
                val patternBlock = blocks.firstOrNull { blk ->
                    blk.trackId == drumsTrackId &&
                        blk.content is ArrangerBlockContent.PatternBlock &&
                        blk.startStep < secEndStep &&
                        blk.endStep > secStartStep
                } ?: blocks.firstOrNull { blk ->
                    blk.content is ArrangerBlockContent.PatternBlock &&
                        blk.startStep < secEndStep &&
                        blk.endStep > secStartStep
                }
                val patId = (patternBlock?.content as? ArrangerBlockContent.PatternBlock)?.patternId
                    ?: return@mapIndexedNotNull null
                SongEntry(
                    id = sec.id,
                    patternId = patId,
                    orderIndex = idx,
                    repeats = sec.lengthBars.coerceIn(1, 32),
                    muteDrums = drumsTrackId in sec.mutedTrackIds,
                    muteBass = bassTrackId in sec.mutedTrackIds,
                    muteSynth = synthTrackId in sec.mutedTrackIds,
                )
            }
        }
        return blocks
            .filter { it.content is ArrangerBlockContent.PatternBlock }
            .sortedBy { it.startStep }
            .mapIndexed { idx, blk ->
                val patId = (blk.content as ArrangerBlockContent.PatternBlock).patternId
                val bars = kotlin.math.ceil(blk.lengthSteps.toDouble() / barSteps.toDouble()).toInt().coerceIn(1, 32)
                SongEntry(id = blk.id, patternId = patId, orderIndex = idx, repeats = bars)
            }
    }

    companion object {
        const val TRACK_ID_DRUMS = "trk_drums"
        const val TRACK_ID_BASS = "trk_bass"
        const val TRACK_ID_SYNTH = "trk_synth"
        const val TRACK_ID_VOCAL_AUDIO = "trk_vocal_audio"
        const val TRACK_ID_FX = "trk_fx"

        fun defaultTracks(): List<ArrangerTrack> = listOf(
            ArrangerTrack(TRACK_ID_DRUMS, ArrangerTrackType.DRUMS, "Batterie", volume = 0.90f, orderIndex = 0),
            ArrangerTrack(TRACK_ID_BASS, ArrangerTrackType.BASS, "Basse", volume = 0.85f, orderIndex = 1),
            ArrangerTrack(TRACK_ID_SYNTH, ArrangerTrackType.SYNTH, "Synthé", volume = 0.78f, orderIndex = 2),
            ArrangerTrack(TRACK_ID_VOCAL_AUDIO, ArrangerTrackType.VOCAL_AUDIO, "Audio / Voix", volume = 0.85f, orderIndex = 3),
            ArrangerTrack(TRACK_ID_FX, ArrangerTrackType.FX, "FX", volume = 0.70f, orderIndex = 4),
        )

        /**
         * Migre de manière non destructive un projet v1 (`songChain`) vers `ArrangementState` v2.
         */
        fun fromLegacyProject(project: ProjectState): ArrangementState {
            val baseTimeSig = project.activePattern?.timeSignature ?: TimeSignature(4, 4, false)
            val barSteps = baseTimeSig.defaultBarSteps.coerceIn(4, MAX_STEPS)
            val key = MusicalKey(
                rootNote = project.bassParams.rootNote,
                scale = project.bassParams.scale,
            )
            val tracks = defaultTracks()
            val blocks = mutableListOf<ArrangerBlock>()
            val sections = mutableListOf<ArrangerSection>()

            var cursorBar = 0
            var cursorStep = 0
            val sortedChain = project.songChain.sortedBy { it.orderIndex }

            if (sortedChain.isNotEmpty()) {
                sortedChain.forEach { entry ->
                    val pat = project.patterns.firstOrNull { it.id == entry.patternId } ?: project.activePattern
                    val patLen = pat?.safeLength?.coerceAtLeast(1) ?: barSteps
                    val repeats = entry.repeats.coerceAtLeast(1)
                    val totalStepsForEntry = patLen * repeats
                    val entryBars = kotlin.math.ceil(totalStepsForEntry.toDouble() / barSteps.toDouble())
                        .toInt()
                        .coerceAtLeast(1)
                    val patId = pat?.id ?: entry.patternId
                    val patName = pat?.name ?: "Section ${sections.size + 1}"
                    val inferred = ArrangerSectionType.fromLegacy(SongSectionType.inferFromPatternName(patName))

                    val mutedIds = buildSet {
                        if (entry.muteDrums) add(TRACK_ID_DRUMS)
                        if (entry.muteBass) add(TRACK_ID_BASS)
                        if (entry.muteSynth) add(TRACK_ID_SYNTH)
                    }

                    sections.add(
                        ArrangerSection(
                            id = entry.id.ifBlank { UUID.randomUUID().toString() },
                            name = patName,
                            type = inferred,
                            startBar = cursorBar,
                            lengthBars = entryBars,
                            mutedTrackIds = mutedIds,
                        ),
                    )

                    blocks.add(
                        ArrangerBlock(
                            id = "blk_d_${entry.id}",
                            trackId = TRACK_ID_DRUMS,
                            startStep = cursorStep,
                            lengthSteps = totalStepsForEntry,
                            content = ArrangerBlockContent.PatternBlock(patternId = patId, linkGroupId = patId),
                            muted = entry.muteDrums,
                        ),
                    )
                    blocks.add(
                        ArrangerBlock(
                            id = "blk_b_${entry.id}",
                            trackId = TRACK_ID_BASS,
                            startStep = cursorStep,
                            lengthSteps = totalStepsForEntry,
                            content = ArrangerBlockContent.PatternBlock(patternId = patId, linkGroupId = "bass_main"),
                            muted = entry.muteBass,
                        ),
                    )
                    blocks.add(
                        ArrangerBlock(
                            id = "blk_s_${entry.id}",
                            trackId = TRACK_ID_SYNTH,
                            startStep = cursorStep,
                            lengthSteps = totalStepsForEntry,
                            content = ArrangerBlockContent.PatternBlock(patternId = patId, linkGroupId = "synth_main"),
                            muted = entry.muteSynth,
                        ),
                    )

                    cursorBar += entryBars
                    cursorStep += entryBars * barSteps
                }
            } else {
                val active = project.activePattern ?: project.patterns.firstOrNull()
                if (active != null) {
                    val bars = kotlin.math.ceil(active.safeLength.toDouble() / barSteps.toDouble())
                        .toInt()
                        .coerceAtLeast(1)
                    sections.add(
                        ArrangerSection(
                            id = "sec_default",
                            name = active.name,
                            type = ArrangerSectionType.VERSE,
                            startBar = 0,
                            lengthBars = bars,
                        ),
                    )
                    blocks.add(
                        ArrangerBlock(
                            id = "blk_d_default",
                            trackId = TRACK_ID_DRUMS,
                            startStep = 0,
                            lengthSteps = bars * barSteps,
                            content = ArrangerBlockContent.PatternBlock(patternId = active.id, linkGroupId = active.id),
                        ),
                    )
                    blocks.add(
                        ArrangerBlock(
                            id = "blk_b_default",
                            trackId = TRACK_ID_BASS,
                            startStep = 0,
                            lengthSteps = bars * barSteps,
                            content = ArrangerBlockContent.PatternBlock(patternId = active.id, linkGroupId = "bass_main"),
                        ),
                    )
                    blocks.add(
                        ArrangerBlock(
                            id = "blk_s_default",
                            trackId = TRACK_ID_SYNTH,
                            startStep = 0,
                            lengthSteps = bars * barSteps,
                            content = ArrangerBlockContent.PatternBlock(patternId = active.id, linkGroupId = "synth_main"),
                        ),
                    )
                }
            }

            val totalBars = cursorBar.coerceAtLeast(sections.maxOfOrNull { it.endBar } ?: 4)
            return ArrangementState(
                schemaVersion = ARRANGER_SCHEMA_VERSION,
                id = "arr_${project.id}",
                name = project.name,
                key = key,
                timeSignature = baseTimeSig,
                tracks = tracks,
                blocks = blocks,
                sections = sections,
                loopRegion = ArrangerLoopRegion(enabled = false, startBar = 0, endBar = totalBars.coerceAtLeast(1)),
                updatedAtMs = project.updatedAtMs,
            )
        }
    }
}

fun ProjectState.effectiveArrangement(): ArrangementState =
    arrangement ?: ArrangementState.fromLegacyProject(this)
