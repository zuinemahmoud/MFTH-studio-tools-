package com.example.data

import com.example.sequencer.DrumKitType
import com.example.sequencer.MAX_STEPS
import com.example.sequencer.PadParams
import com.example.sequencer.PatternData
import com.example.sequencer.ProjectState
import com.example.sequencer.SequencerMath
import com.example.sequencer.SongEntry
import com.example.sequencer.StepData
import com.example.sequencer.TOTAL_PADS
import com.example.sequencer.TimeSignature
import com.example.sequencer.TrackData
import com.example.sequencer.defaultPadsForKit
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.util.UUID

data class ProjectSummary(
    val id: String,
    val name: String,
    val bpm: Int,
    val kitType: DrumKitType,
    val updatedAtMs: Long,
)

interface ProjectRepository {
    val projects: Flow<List<ProjectSummary>>
    suspend fun loadProject(projectId: String): ProjectState?
    suspend fun saveProject(state: ProjectState)
    suspend fun deleteProject(projectId: String)
    suspend fun ensureStarterProject(): ProjectState
    fun createBlankProject(name: String, kitType: DrumKitType = DrumKitType.TR_808): ProjectState
}

class RoomProjectRepository(
    private val dao: PulseForgeDao,
) : ProjectRepository {

    override val projects: Flow<List<ProjectSummary>> = dao.observeProjects().map { list ->
        list.map {
            ProjectSummary(
                id = it.id,
                name = it.name,
                bpm = it.bpm,
                kitType = DrumKitType.fromId(it.kitId),
                updatedAtMs = it.updatedAtMs,
            )
        }
    }

    override suspend fun loadProject(projectId: String): ProjectState? {
        val proj = dao.getProject(projectId) ?: return null
        val kit = DrumKitType.fromId(proj.kitId)
        val padEntities = dao.getPads(projectId)
        val defaults = defaultPadsForKit(kit)
        val pads = List(TOTAL_PADS) { idx ->
            val e = padEntities.firstOrNull { it.padIndex == idx }
            if (e != null) {
                PadParams(
                    padIndex = e.padIndex,
                    name = e.name,
                    shortName = e.shortName,
                    volume = e.volume,
                    pan = e.pan,
                    pitchSemitones = e.pitchSemitones,
                    pitchCents = e.pitchCents,
                    trimStart = e.trimStart,
                    trimEnd = e.trimEnd,
                    attackMs = e.attackMs,
                    holdMs = e.holdMs,
                    decayMs = e.decayMs,
                    filterCutoffHz = e.filterCutoffHz,
                    filterResonance = e.filterResonance,
                    drive = e.drive,
                    reverse = e.reverse,
                    loop = e.loop,
                    chokeGroup = e.chokeGroup,
                    sendA = e.sendA,
                    sendB = e.sendB,
                    muted = e.muted,
                    solo = e.solo,
                )
            } else {
                defaults[idx]
            }
        }

        val patternEntities = dao.getPatterns(projectId)
        val patterns = patternEntities.map { pe ->
            val trackEntities = dao.getTracks(pe.id)
            val stepEntities = dao.getSteps(pe.id)
            val stepsByPad = stepEntities.groupBy { it.padIndex }
            val tracks = List(TOTAL_PADS) { padIdx ->
                val trkLen = trackEntities.firstOrNull { it.padIndex == padIdx }?.lengthSteps ?: pe.lengthSteps
                val sparse = stepsByPad[padIdx].orEmpty().associateBy { it.stepIndex }
                val steps = List(MAX_STEPS) { sIdx ->
                    val se = sparse[sIdx]
                    if (se != null) {
                        StepData(
                            index = sIdx,
                            active = se.active,
                            velocity = se.velocity,
                            probability = se.probability,
                            ratchet = se.ratchet,
                            microOffset = se.microOffset,
                            pitchCents = se.pitchCents,
                        )
                    } else {
                        StepData(index = sIdx)
                    }
                }
                TrackData(padIndex = padIdx, lengthSteps = trkLen, steps = steps)
            }
            PatternData(
                id = pe.id,
                name = pe.name,
                orderIndex = pe.orderIndex,
                lengthSteps = pe.lengthSteps,
                timeSignature = TimeSignature(pe.sigNumerator, pe.sigDenominator, pe.triplets),
                tracks = tracks,
            )
        }

        val songEntries = dao.getSongEntries(projectId).map {
            SongEntry(id = it.id, patternId = it.patternId, orderIndex = it.orderIndex, repeats = it.repeats)
        }

        val finalPatterns = if (patterns.isEmpty()) {
            listOf(SequencerMath.createStarterPattern(UUID.randomUUID().toString(), "Pattern 1"))
        } else {
            patterns
        }

        val activeId = if (finalPatterns.any { it.id == proj.activePatternId }) {
            proj.activePatternId
        } else {
            finalPatterns.first().id
        }

        val studioBundle = StudioStateCodec.decode(dao.getStudioState(projectId)?.payloadJson)
        val mergedSongEntries = songEntries.mapIndexed { idx, entry ->
            val muteMatch = studioBundle.songSectionMutes.firstOrNull { it.entryId == entry.id }
                ?: studioBundle.songSectionMutes.firstOrNull { it.orderIndex == entry.orderIndex || it.orderIndex == idx }
            if (muteMatch != null) {
                entry.copy(
                    muteDrums = muteMatch.muteDrums,
                    muteBass = muteMatch.muteBass,
                    muteSynth = muteMatch.muteSynth,
                )
            } else {
                entry
            }
        }
        val padsWithSamples = pads.map { p ->
            val customId = studioBundle.padSampleIds[p.padIndex]
            if (customId != null) p.copy(customSampleId = customId) else p
        }

        return ProjectState(
            id = proj.id,
            name = proj.name,
            bpm = proj.bpm,
            swingPercent = proj.swingPercent,
            masterGain = proj.masterGain,
            kitType = kit,
            pads = padsWithSamples,
            patterns = finalPatterns,
            activePatternId = activeId,
            songChain = mergedSongEntries,
            songMode = proj.songMode,
            bassParams = studioBundle.bassParams,
            bassPattern = studioBundle.bassPattern,
            synthParams = studioBundle.synthParams,
            synthPattern = studioBundle.synthPattern,
            mixerChannels = studioBundle.mixerChannels,
            fxRack = studioBundle.fxRack,
            macros = studioBundle.macros,
            automationPoints = studioBundle.automationPoints,
            liveScenes = studioBundle.liveScenes,
            arrangement = studioBundle.arrangement,
            updatedAtMs = proj.updatedAtMs,
        )
    }

    override suspend fun saveProject(state: ProjectState) {
        val now = System.currentTimeMillis()
        val projEntity = ProjectEntity(
            id = state.id,
            name = state.name,
            bpm = state.bpm,
            swingPercent = state.swingPercent,
            masterGain = state.masterGain,
            kitId = state.kitType.id,
            activePatternId = state.activePatternId,
            songMode = state.songMode,
            updatedAtMs = now,
        )
        val padEntities = state.pads.map { p ->
            PadConfigEntity(
                projectId = state.id,
                padIndex = p.padIndex,
                name = p.name,
                shortName = p.shortName,
                volume = p.volume,
                pan = p.pan,
                pitchSemitones = p.pitchSemitones,
                pitchCents = p.pitchCents,
                trimStart = p.trimStart,
                trimEnd = p.trimEnd,
                attackMs = p.attackMs,
                holdMs = p.holdMs,
                decayMs = p.decayMs,
                filterCutoffHz = p.filterCutoffHz,
                filterResonance = p.filterResonance,
                drive = p.drive,
                reverse = p.reverse,
                loop = p.loop,
                chokeGroup = p.chokeGroup,
                sendA = p.sendA,
                sendB = p.sendB,
                muted = p.muted,
                solo = p.solo,
            )
        }
        val patternEntities = mutableListOf<PatternEntity>()
        val trackEntities = mutableListOf<TrackEntity>()
        val stepEntities = mutableListOf<StepEntity>()

        state.patterns.forEachIndexed { orderIdx, pat ->
            patternEntities.add(
                PatternEntity(
                    id = pat.id,
                    projectId = state.id,
                    name = pat.name,
                    orderIndex = orderIdx,
                    lengthSteps = pat.safeLength,
                    sigNumerator = pat.timeSignature.safeNumerator,
                    sigDenominator = pat.timeSignature.safeDenominator,
                    triplets = pat.timeSignature.triplets,
                ),
            )
            pat.tracks.forEach { trk ->
                trackEntities.add(
                    TrackEntity(
                        patternId = pat.id,
                        padIndex = trk.padIndex,
                        lengthSteps = trk.safeLength,
                    ),
                )
                // Stockage clairsemé : seuls les pas actifs ou modifiés sont écrits
                trk.steps.forEach { st ->
                    val modified = st.active ||
                        st.velocity != 0.85f ||
                        st.probability != 1f ||
                        st.ratchet != 1 ||
                        st.microOffset != 0f ||
                        st.pitchCents != 0f
                    if (modified) {
                        stepEntities.add(
                            StepEntity(
                                patternId = pat.id,
                                padIndex = trk.padIndex,
                                stepIndex = st.index,
                                active = st.active,
                                velocity = st.velocity,
                                probability = st.probability,
                                ratchet = st.ratchet,
                                microOffset = st.microOffset,
                                pitchCents = st.pitchCents,
                            ),
                        )
                    }
                }
            }
        }

        val songEntities = state.songChain.mapIndexed { idx, s ->
            SongEntryEntity(
                id = s.id,
                projectId = state.id,
                patternId = s.patternId,
                orderIndex = idx,
                repeats = s.repeats,
            )
        }

        val studioEntity = ProjectStudioStateEntity(
            projectId = state.id,
            payloadJson = StudioStateCodec.encode(state),
        )

        dao.saveFullProject(
            project = projEntity,
            pads = padEntities,
            patterns = patternEntities,
            tracks = trackEntities,
            steps = stepEntities,
            songEntries = songEntities,
            studioState = studioEntity,
        )
    }

    override suspend fun deleteProject(projectId: String) {
        dao.deleteProjectById(projectId)
    }

    override suspend fun ensureStarterProject(): ProjectState {
        val id = UUID.randomUUID().toString()
        val pat1 = SequencerMath.createStarterPattern(UUID.randomUUID().toString(), "Pattern 1")
        val pat2Id = UUID.randomUUID().toString()
        val pat2Tracks = pat1.tracks.map { trk ->
            if (trk.padIndex == 4) {
                // Variation charley plus tendue pour démontrer le mode Song !
                val steps = trk.steps.map { st ->
                    if (st.index in listOf(7, 11, 15)) st.copy(active = true, velocity = 0.62f, ratchet = 2) else st
                }
                trk.copy(steps = steps)
            } else {
                trk
            }
        }
        val pat2 = pat1.copy(id = pat2Id, name = "Pattern 2", orderIndex = 1, tracks = pat2Tracks)

        val starter = ProjectState(
            id = id,
            name = "Groove Démo",
            bpm = 122,
            swingPercent = 54,
            masterGain = 0.88f,
            kitType = DrumKitType.TR_808,
            pads = defaultPadsForKit(DrumKitType.TR_808),
            patterns = listOf(pat1, pat2),
            activePatternId = pat1.id,
            songChain = listOf(
                SongEntry(UUID.randomUUID().toString(), pat1.id, 0, repeats = 1),
                SongEntry(UUID.randomUUID().toString(), pat2.id, 1, repeats = 1),
            ),
            songMode = false,
        )
        saveProject(starter)
        return starter
    }

    override fun createBlankProject(name: String, kitType: DrumKitType): ProjectState {
        val pat = PatternData(
            id = UUID.randomUUID().toString(),
            name = "Pattern 1",
            orderIndex = 0,
            lengthSteps = 16,
            timeSignature = TimeSignature(4, 4, false),
        )
        return ProjectState(
            id = UUID.randomUUID().toString(),
            name = name.ifBlank { "Nouveau projet" },
            bpm = 120,
            swingPercent = 50,
            masterGain = 0.88f,
            kitType = kitType,
            pads = defaultPadsForKit(kitType),
            patterns = listOf(pat),
            activePatternId = pat.id,
            songChain = emptyList(),
            songMode = false,
        )
    }
}
