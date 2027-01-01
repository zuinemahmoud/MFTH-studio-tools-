package com.example.arranger

import com.example.sequencer.MAX_STEPS
import com.example.sequencer.PatternData
import com.example.sequencer.ProjectState
import java.util.UUID

enum class SongStructureTemplateId(
    val id: String,
    val label: String,
    val defaultBpm: Int,
    val description: String,
) {
    POP(
        id = "pop",
        label = "Pop",
        defaultBpm = 120,
        description = "Intro → Couplets → Montées → Refrains → Pont → Outro (64 mesures)",
    ),
    DEEP_HOUSE(
        id = "deep_house",
        label = "Deep House",
        defaultBpm = 124,
        description = "Progression hypnotique, build-ups et double drop (88 mesures)",
    ),
    UK_GARAGE(
        id = "uk_garage",
        label = "UK Garage",
        defaultBpm = 132,
        description = "Rythme 2-step syncopé, drop percutant et break mélodique (76 mesures)",
    ),
    LOUNGE(
        id = "lounge",
        label = "Lounge",
        defaultBpm = 90,
        description = "Atmosphère feutrée, groove chill et pont contemplatif (56 mesures)",
    ),
    EMPTY(
        id = "empty",
        label = "Structure vide",
        defaultBpm = 120,
        description = "Réinitialise la timeline avec une seule section Intro de 4 mesures",
    );

    companion object {
        fun fromId(id: String): SongStructureTemplateId =
            entries.firstOrNull { it.id == id } ?: POP
    }
}

data class TemplateSectionSpec(
    val type: ArrangerSectionType,
    val name: String,
    val lengthBars: Int,
    val activeTrackTypes: Set<ArrangerTrackType>,
)

data class SongStructureTemplate(
    val id: SongStructureTemplateId,
    val sections: List<TemplateSectionSpec>,
) {
    val totalBars: Int get() = sections.sumOf { it.lengthBars }
}

object ArrangerStructureTemplates {

    val POP_TEMPLATE = SongStructureTemplate(
        id = SongStructureTemplateId.POP,
        sections = listOf(
            TemplateSectionSpec(ArrangerSectionType.INTRO, "Intro", 4, setOf(ArrangerTrackType.DRUMS)),
            TemplateSectionSpec(ArrangerSectionType.VERSE, "Couplet 1", 8, setOf(ArrangerTrackType.DRUMS, ArrangerTrackType.BASS)),
            TemplateSectionSpec(ArrangerSectionType.BUILD, "Montée", 4, setOf(ArrangerTrackType.DRUMS, ArrangerTrackType.SYNTH)),
            TemplateSectionSpec(ArrangerSectionType.CHORUS, "Refrain 1", 8, setOf(ArrangerTrackType.DRUMS, ArrangerTrackType.BASS, ArrangerTrackType.SYNTH)),
            TemplateSectionSpec(ArrangerSectionType.VERSE, "Couplet 2", 8, setOf(ArrangerTrackType.DRUMS, ArrangerTrackType.BASS)),
            TemplateSectionSpec(ArrangerSectionType.BUILD, "Montée 2", 4, setOf(ArrangerTrackType.DRUMS, ArrangerTrackType.SYNTH)),
            TemplateSectionSpec(ArrangerSectionType.CHORUS, "Refrain 2", 8, setOf(ArrangerTrackType.DRUMS, ArrangerTrackType.BASS, ArrangerTrackType.SYNTH)),
            TemplateSectionSpec(ArrangerSectionType.BRIDGE, "Pont", 8, setOf(ArrangerTrackType.SYNTH, ArrangerTrackType.VOCAL_AUDIO)),
            TemplateSectionSpec(ArrangerSectionType.CHORUS, "Refrain 3", 8, setOf(ArrangerTrackType.DRUMS, ArrangerTrackType.BASS, ArrangerTrackType.SYNTH, ArrangerTrackType.FX)),
            TemplateSectionSpec(ArrangerSectionType.OUTRO, "Outro", 4, setOf(ArrangerTrackType.BASS, ArrangerTrackType.SYNTH)),
        ),
    )

    val DEEP_HOUSE_TEMPLATE = SongStructureTemplate(
        id = SongStructureTemplateId.DEEP_HOUSE,
        sections = listOf(
            TemplateSectionSpec(ArrangerSectionType.INTRO, "Intro Beat", 16, setOf(ArrangerTrackType.DRUMS)),
            TemplateSectionSpec(ArrangerSectionType.BUILD, "Montée 1", 8, setOf(ArrangerTrackType.DRUMS, ArrangerTrackType.SYNTH)),
            TemplateSectionSpec(ArrangerSectionType.CHORUS, "Drop 1", 16, setOf(ArrangerTrackType.DRUMS, ArrangerTrackType.BASS, ArrangerTrackType.SYNTH)),
            TemplateSectionSpec(ArrangerSectionType.BREAK, "Break Chords", 8, setOf(ArrangerTrackType.SYNTH, ArrangerTrackType.FX)),
            TemplateSectionSpec(ArrangerSectionType.BUILD, "Montée 2 (Riser)", 8, setOf(ArrangerTrackType.DRUMS, ArrangerTrackType.SYNTH, ArrangerTrackType.FX)),
            TemplateSectionSpec(ArrangerSectionType.CHORUS, "Drop 2 (Peak)", 16, setOf(ArrangerTrackType.DRUMS, ArrangerTrackType.BASS, ArrangerTrackType.SYNTH, ArrangerTrackType.FX)),
            TemplateSectionSpec(ArrangerSectionType.OUTRO, "Outro", 16, setOf(ArrangerTrackType.DRUMS, ArrangerTrackType.BASS)),
        ),
    )

    val UK_GARAGE_TEMPLATE = SongStructureTemplate(
        id = SongStructureTemplateId.UK_GARAGE,
        sections = listOf(
            TemplateSectionSpec(ArrangerSectionType.INTRO, "Intro 2-Step", 8, setOf(ArrangerTrackType.DRUMS)),
            TemplateSectionSpec(ArrangerSectionType.VERSE, "Couplet 1", 16, setOf(ArrangerTrackType.DRUMS, ArrangerTrackType.BASS)),
            TemplateSectionSpec(ArrangerSectionType.BUILD, "Montée", 4, setOf(ArrangerTrackType.DRUMS, ArrangerTrackType.FX)),
            TemplateSectionSpec(ArrangerSectionType.CHORUS, "Drop 1", 16, setOf(ArrangerTrackType.DRUMS, ArrangerTrackType.BASS, ArrangerTrackType.SYNTH)),
            TemplateSectionSpec(ArrangerSectionType.BREAK, "Break Pad", 8, setOf(ArrangerTrackType.SYNTH)),
            TemplateSectionSpec(ArrangerSectionType.CHORUS, "Drop 2 (Sub Bass)", 16, setOf(ArrangerTrackType.DRUMS, ArrangerTrackType.BASS, ArrangerTrackType.SYNTH, ArrangerTrackType.FX)),
            TemplateSectionSpec(ArrangerSectionType.OUTRO, "Outro", 8, setOf(ArrangerTrackType.DRUMS)),
        ),
    )

    val LOUNGE_TEMPLATE = SongStructureTemplate(
        id = SongStructureTemplateId.LOUNGE,
        sections = listOf(
            TemplateSectionSpec(ArrangerSectionType.INTRO, "Intro Chill", 8, setOf(ArrangerTrackType.SYNTH)),
            TemplateSectionSpec(ArrangerSectionType.VERSE, "Couplet 1", 16, setOf(ArrangerTrackType.DRUMS, ArrangerTrackType.BASS, ArrangerTrackType.SYNTH)),
            TemplateSectionSpec(ArrangerSectionType.BRIDGE, "Pont Contemplatif", 8, setOf(ArrangerTrackType.SYNTH, ArrangerTrackType.VOCAL_AUDIO)),
            TemplateSectionSpec(ArrangerSectionType.VERSE, "Couplet 2", 16, setOf(ArrangerTrackType.DRUMS, ArrangerTrackType.BASS, ArrangerTrackType.SYNTH, ArrangerTrackType.FX)),
            TemplateSectionSpec(ArrangerSectionType.OUTRO, "Outro", 8, setOf(ArrangerTrackType.SYNTH)),
        ),
    )

    val EMPTY_TEMPLATE = SongStructureTemplate(
        id = SongStructureTemplateId.EMPTY,
        sections = listOf(
            TemplateSectionSpec(ArrangerSectionType.INTRO, "Intro", 4, setOf(ArrangerTrackType.DRUMS, ArrangerTrackType.BASS, ArrangerTrackType.SYNTH)),
        ),
    )

    val ALL_TEMPLATES: List<SongStructureTemplate> = listOf(
        POP_TEMPLATE,
        DEEP_HOUSE_TEMPLATE,
        UK_GARAGE_TEMPLATE,
        LOUNGE_TEMPLATE,
        EMPTY_TEMPLATE,
    )

    fun getTemplate(id: SongStructureTemplateId): SongStructureTemplate = when (id) {
        SongStructureTemplateId.POP -> POP_TEMPLATE
        SongStructureTemplateId.DEEP_HOUSE -> DEEP_HOUSE_TEMPLATE
        SongStructureTemplateId.UK_GARAGE -> UK_GARAGE_TEMPLATE
        SongStructureTemplateId.LOUNGE -> LOUNGE_TEMPLATE
        SongStructureTemplateId.EMPTY -> EMPTY_TEMPLATE
    }

    /**
     * Génère un [ArrangementState] complet basé sur un modèle de structure,
     * en réutilisant intelligemment les patterns et instruments du projet actif.
     */
    fun buildArrangementFromTemplate(
        template: SongStructureTemplate,
        baseArrangement: ArrangementState,
        activePatternId: String?,
        patterns: List<PatternData>,
    ): ArrangementState {
        val stepsPerBar = baseArrangement.stepsPerBar.coerceAtLeast(1)
        val tracks = baseArrangement.tracks.ifEmpty { ArrangementState.defaultTracks() }
        val drumsTrackId = tracks.firstOrNull { it.type == ArrangerTrackType.DRUMS }?.id ?: ArrangementState.TRACK_ID_DRUMS
        val bassTrackId = tracks.firstOrNull { it.type == ArrangerTrackType.BASS }?.id ?: ArrangementState.TRACK_ID_BASS
        val synthTrackId = tracks.firstOrNull { it.type == ArrangerTrackType.SYNTH }?.id ?: ArrangementState.TRACK_ID_SYNTH

        val defaultPatternId = activePatternId ?: patterns.firstOrNull()?.id ?: "pat_default"

        val sections = mutableListOf<ArrangerSection>()
        val blocks = mutableListOf<ArrangerBlock>()
        var cursorBar = 0

        template.sections.forEach { spec ->
            val secId = UUID.randomUUID().toString()
            val startBar = cursorBar
            val secBars = spec.lengthBars.coerceAtLeast(1)
            val secSteps = secBars * stepsPerBar
            val startStep = startBar * stepsPerBar

            // Détermine les pistes muettes pour cette section
            val mutedIds = buildSet {
                if (ArrangerTrackType.DRUMS !in spec.activeTrackTypes) add(drumsTrackId)
                if (ArrangerTrackType.BASS !in spec.activeTrackTypes) add(bassTrackId)
                if (ArrangerTrackType.SYNTH !in spec.activeTrackTypes) add(synthTrackId)
            }

            sections.add(
                ArrangerSection(
                    id = secId,
                    name = spec.name,
                    type = spec.type,
                    startBar = startBar,
                    lengthBars = secBars,
                    mutedTrackIds = mutedIds,
                ),
            )

            // Si ce n'est pas le template vide, crée les blocs correspondants
            if (template.id != SongStructureTemplateId.EMPTY) {
                if (ArrangerTrackType.DRUMS in spec.activeTrackTypes) {
                    blocks.add(
                        ArrangerBlock(
                            id = UUID.randomUUID().toString(),
                            trackId = drumsTrackId,
                            startStep = startStep,
                            lengthSteps = secSteps,
                            content = ArrangerBlockContent.PatternBlock(
                                patternId = defaultPatternId,
                                linkGroupId = defaultPatternId,
                            ),
                        ),
                    )
                }
                if (ArrangerTrackType.BASS in spec.activeTrackTypes) {
                    blocks.add(
                        ArrangerBlock(
                            id = UUID.randomUUID().toString(),
                            trackId = bassTrackId,
                            startStep = startStep,
                            lengthSteps = secSteps,
                            content = ArrangerBlockContent.PatternBlock(
                                patternId = defaultPatternId,
                                linkGroupId = "bass_main",
                            ),
                        ),
                    )
                }
                if (ArrangerTrackType.SYNTH in spec.activeTrackTypes) {
                    blocks.add(
                        ArrangerBlock(
                            id = UUID.randomUUID().toString(),
                            trackId = synthTrackId,
                            startStep = startStep,
                            lengthSteps = secSteps,
                            content = ArrangerBlockContent.PatternBlock(
                                patternId = defaultPatternId,
                                linkGroupId = "synth_main",
                            ),
                        ),
                    )
                }
            }

            cursorBar += secBars
        }

        return baseArrangement.copy(
            sections = sections,
            blocks = blocks,
            loopRegion = ArrangerLoopRegion(enabled = false, startBar = 0, endBar = cursorBar),
            updatedAtMs = System.currentTimeMillis(),
        )
    }
}

/**
 * Commande unifiée pour appliquer un modèle de structure de morceau.
 * 100% annulable via [UndoRedoManager].
 */
class ApplyStructureTemplateCommand(
    private val template: SongStructureTemplate,
    private val updateBpm: Boolean = false,
    override val label: String = "Structure : ${template.id.label}",
) : ArrangerCommand {
    override fun apply(project: ProjectState): ProjectState {
        val currentArr = project.effectiveArrangement()
        val nextArr = ArrangerStructureTemplates.buildArrangementFromTemplate(
            template = template,
            baseArrangement = currentArr,
            activePatternId = project.activePatternId,
            patterns = project.patterns,
        )
        val targetBpm = if (updateBpm) template.id.defaultBpm else project.bpm
        return project.copy(
            bpm = targetBpm,
            arrangement = nextArr,
            updatedAtMs = System.currentTimeMillis(),
        )
    }
}

/**
 * Proposition de structure pour « Boucle → Morceau ».
 */
data class LoopToSongProposal(
    val title: String,
    val summary: String,
    val totalBars: Int,
    val estimatedDurationSeconds: Float,
    val plannedArrangement: ArrangementState,
    val command: ArrangerCommand,
)

object LoopToSongPlanner {

    /**
     * Analyse la boucle ou le pattern actif et produit un morceau complet
     * (~2m30s, 64 à 80 mesures) structuré avec entrée et sortie progressive des instruments.
     */
    fun planFromCurrentLoop(project: ProjectState): LoopToSongProposal {
        val arr = project.effectiveArrangement()
        val template = when {
            project.bpm >= 128 -> ArrangerStructureTemplates.UK_GARAGE_TEMPLATE
            project.bpm >= 122 -> ArrangerStructureTemplates.DEEP_HOUSE_TEMPLATE
            project.bpm <= 100 -> ArrangerStructureTemplates.LOUNGE_TEMPLATE
            else -> ArrangerStructureTemplates.POP_TEMPLATE
        }

        val plannedArr = ArrangerStructureTemplates.buildArrangementFromTemplate(
            template = template,
            baseArrangement = arr,
            activePatternId = project.activePatternId,
            patterns = project.patterns,
        )

        val totalBars = plannedArr.totalBars(minimumBars = 1)
        val durSec = ArrangerClock.durationSeconds(totalBars, project.bpm, plannedArr.timeSignature)
        val min = (durSec / 60).toInt()
        val sec = (durSec % 60).toInt()

        val summary = "${template.sections.size} sections, $totalBars mesures · Durée estimée $min min ${sec.toString().padStart(2, '0')} s (${template.id.label})"

        val cmd = object : ArrangerCommand {
            override val label: String = "Boucle → Morceau (${template.id.label})"
            override fun apply(p: ProjectState): ProjectState {
                return p.copy(arrangement = plannedArr, updatedAtMs = System.currentTimeMillis())
            }
        }

        return LoopToSongProposal(
            title = "Boucle → Morceau (${template.id.label})",
            summary = summary,
            totalBars = totalBars,
            estimatedDurationSeconds = durSec,
            plannedArrangement = plannedArr,
            command = cmd,
        )
    }
}
