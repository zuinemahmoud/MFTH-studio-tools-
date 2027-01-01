package com.example.arranger

import com.example.sequencer.ProjectState
import java.util.UUID

enum class ArrangerTransitionType(
    val id: String,
    val label: String,
    val defaultDurationBars: Int,
) {
    DRUM_FILL("drum_fill", "Fill de batterie", 1),
    RISER_BUILD("riser_build", "Montée / Riser FX", 2),
    CRASH_DOWNBEAT("crash_downbeat", "Crash d'impact", 1),
    FILTER_SWEEP_FADE("filter_fade", "Fondu de filtre", 2);

    companion object {
        fun fromId(id: String): ArrangerTransitionType =
            entries.firstOrNull { it.id == id } ?: DRUM_FILL
    }
}

data class ArrangerTransitionSuggestion(
    val id: String,
    val type: ArrangerTransitionType,
    val targetBar: Int,
    val durationBars: Int,
    val title: String,
    val description: String,
    val isApplied: Boolean,
    val command: ArrangerCommand,
)

object ArrangerTransitions {

    /**
     * Analyse l'arrangement pour détecter les opportunités de transition naturelles entre les sections
     * (fills avant refrains, montées/risers avant les drops, crashs sur les temps forts, fondus avant les breaks).
     * Suggestions intelligentes non intrusives, jamais imposées.
     */
    fun analyzeSuggestions(project: ProjectState): List<ArrangerTransitionSuggestion> {
        val arr = project.effectiveArrangement()
        val sortedSections = arr.sections.sortedBy { it.startBar }
        if (sortedSections.isEmpty()) return emptyList()

        val stepsPerBar = arr.stepsPerBar.coerceAtLeast(1)
        val fxTrackId = arr.tracks.firstOrNull { it.type == ArrangerTrackType.FX }?.id ?: ArrangementState.TRACK_ID_FX
        val drumsTrackId = arr.tracks.firstOrNull { it.type == ArrangerTrackType.DRUMS }?.id ?: ArrangementState.TRACK_ID_DRUMS
        val synthTrackId = arr.tracks.firstOrNull { it.type == ArrangerTrackType.SYNTH }?.id ?: ArrangementState.TRACK_ID_SYNTH

        val suggestions = mutableListOf<ArrangerTransitionSuggestion>()

        sortedSections.forEachIndexed { idx, sec ->
            val prevSec = if (idx > 0) sortedSections[idx - 1] else null
            val nextSec = if (idx < sortedSections.lastIndex) sortedSections[idx + 1] else null

            // 1. Crash d'impact sur le 1er temps du Refrain / Drop
            if (sec.type == ArrangerSectionType.CHORUS) {
                val crashBar = sec.startBar
                val crashStep = crashBar * stepsPerBar
                val alreadyHasCrash = arr.blocks.any {
                    it.trackId == fxTrackId && it.startStep >= crashStep && it.startStep < crashStep + stepsPerBar
                }
                val cmd = CreateCrashTransitionCommand(
                    trackId = fxTrackId,
                    startStep = crashStep,
                    lengthSteps = stepsPerBar,
                )
                suggestions.add(
                    ArrangerTransitionSuggestion(
                        id = "trans_crash_${sec.id}",
                        type = ArrangerTransitionType.CRASH_DOWNBEAT,
                        targetBar = crashBar,
                        durationBars = 1,
                        title = "Crash d'impact (Mesure ${crashBar + 1})",
                        description = "Impact percussif et résonance sur le downbeat de « ${sec.name} »",
                        isApplied = alreadyHasCrash,
                        command = cmd,
                    ),
                )
            }

            // 2. Fill de batterie sur la dernière mesure avant un Refrain / Drop ou Break
            if (nextSec != null && (nextSec.type == ArrangerSectionType.CHORUS || nextSec.type == ArrangerSectionType.BREAK)) {
                val fillBar = sec.endBar - 1
                if (fillBar >= sec.startBar) {
                    val fillStep = fillBar * stepsPerBar
                    val alreadyHasFill = arr.blocks.any {
                        it.trackId == drumsTrackId && it.startStep == fillStep && it.lengthSteps == stepsPerBar
                    }
                    val cmd = CreateDrumFillTransitionCommand(
                        trackId = drumsTrackId,
                        startStep = fillStep,
                        lengthSteps = stepsPerBar,
                    )
                    suggestions.add(
                        ArrangerTransitionSuggestion(
                            id = "trans_fill_${sec.id}",
                            type = ArrangerTransitionType.DRUM_FILL,
                            targetBar = fillBar,
                            durationBars = 1,
                            title = "Fill de batterie (Mesure ${fillBar + 1})",
                            description = "Roulement dynamique de caisse claire préparant l'entrée de « ${nextSec.name} »",
                            isApplied = alreadyHasFill,
                            command = cmd,
                        ),
                    )
                }
            }

            // 3. Montée / Riser FX sur une section de type BUILD
            if (sec.type == ArrangerSectionType.BUILD) {
                val riserBars = minOf(sec.lengthBars, 2)
                val riserStartBar = sec.endBar - riserBars
                val riserStartStep = riserStartBar * stepsPerBar
                val riserLenSteps = riserBars * stepsPerBar
                val alreadyHasRiser = arr.blocks.any {
                    it.trackId == fxTrackId && it.startStep >= riserStartStep && it.endStep <= sec.endBar * stepsPerBar
                }
                val cmd = CreateRiserTransitionCommand(
                    trackId = fxTrackId,
                    startStep = riserStartStep,
                    lengthSteps = riserLenSteps,
                )
                suggestions.add(
                    ArrangerTransitionSuggestion(
                        id = "trans_riser_${sec.id}",
                        type = ArrangerTransitionType.RISER_BUILD,
                        targetBar = riserStartBar,
                        durationBars = riserBars,
                        title = "Montée / Riser FX (Mesures ${riserStartBar + 1}–${sec.endBar})",
                        description = "Sweep de bruit blanc montant vers le point culminant de « ${sec.name} »",
                        isApplied = alreadyHasRiser,
                        command = cmd,
                    ),
                )
            }

            // 4. Fondu de filtre avant un Break ou l'Outro
            if (nextSec != null && (nextSec.type == ArrangerSectionType.BREAK || nextSec.type == ArrangerSectionType.OUTRO)) {
                val fadeBars = minOf(sec.lengthBars, 2)
                val fadeStartBar = sec.endBar - fadeBars
                val fadeStartStep = fadeStartBar * stepsPerBar
                val fadeEndStep = sec.endBar * stepsPerBar
                val alreadyHasFade = arr.automationLanes.any { lane ->
                    lane.target == ArrangerAutomationTarget.FILTER_CUTOFF &&
                        lane.points.any { it.step in fadeStartStep..fadeEndStep }
                }
                val cmd = CreateFilterFadeTransitionCommand(
                    trackId = synthTrackId,
                    startStep = fadeStartStep,
                    endStep = fadeEndStep,
                )
                suggestions.add(
                    ArrangerTransitionSuggestion(
                        id = "trans_fade_${sec.id}",
                        type = ArrangerTransitionType.FILTER_SWEEP_FADE,
                        targetBar = fadeStartBar,
                        durationBars = fadeBars,
                        title = "Fondu de filtre (Mesures ${fadeStartBar + 1}–${sec.endBar})",
                        description = "Fermeture progressive du filtre vers « ${nextSec.name} » pour créer un espace aéré",
                        isApplied = alreadyHasFade,
                        command = cmd,
                    ),
                )
            }
        }

        return suggestions
    }
}

class CreateCrashTransitionCommand(
    private val trackId: String,
    private val startStep: Int,
    private val lengthSteps: Int,
    override val label: String = "Ajouter Crash d'impact",
) : ArrangerCommand {
    override fun apply(project: ProjectState): ProjectState {
        val arr = project.effectiveArrangement()
        val crashNotes = listOf(
            ArrangerMidiNote(pitch = 49, startStep = 0, durationSteps = lengthSteps, velocity = 0.95f),
        )
        val block = ArrangerBlock(
            id = UUID.randomUUID().toString(),
            trackId = trackId,
            startStep = startStep,
            lengthSteps = lengthSteps,
            content = ArrangerBlockContent.MidiBlock(notes = crashNotes, targetTrackType = ArrangerTrackType.FX),
            gainDb = 0f,
        )
        return project.copy(arrangement = arr.copy(blocks = arr.blocks + block, updatedAtMs = System.currentTimeMillis()))
    }
}

class CreateDrumFillTransitionCommand(
    private val trackId: String,
    private val startStep: Int,
    private val lengthSteps: Int,
    override val label: String = "Ajouter Fill de batterie",
) : ArrangerCommand {
    override fun apply(project: ProjectState): ProjectState {
        val arr = project.effectiveArrangement()
        val fillNotes = mutableListOf<ArrangerMidiNote>()
        val quarter = lengthSteps / 4
        // Roulement de caisse claire en crescendo sur les 4 temps
        for (i in 0 until 4) {
            val step = i * quarter
            val vel = 0.6f + (i * 0.12f)
            fillNotes.add(ArrangerMidiNote(pitch = 38, startStep = step, durationSteps = quarter, velocity = vel))
            if (i >= 2) {
                // Double coup sur les 2 derniers temps
                fillNotes.add(ArrangerMidiNote(pitch = 38, startStep = step + quarter / 2, durationSteps = quarter / 2, velocity = vel + 0.05f))
            }
        }
        val block = ArrangerBlock(
            id = UUID.randomUUID().toString(),
            trackId = trackId,
            startStep = startStep,
            lengthSteps = lengthSteps,
            content = ArrangerBlockContent.MidiBlock(notes = fillNotes, targetTrackType = ArrangerTrackType.DRUMS),
            gainDb = 1.0f,
        )
        return project.copy(arrangement = arr.copy(blocks = arr.blocks + block, updatedAtMs = System.currentTimeMillis()))
    }
}

class CreateRiserTransitionCommand(
    private val trackId: String,
    private val startStep: Int,
    private val lengthSteps: Int,
    override val label: String = "Ajouter Montée FX",
) : ArrangerCommand {
    override fun apply(project: ProjectState): ProjectState {
        val arr = project.effectiveArrangement()
        val riserNotes = listOf(
            ArrangerMidiNote(pitch = 60, startStep = 0, durationSteps = lengthSteps, velocity = 0.85f),
        )
        val block = ArrangerBlock(
            id = UUID.randomUUID().toString(),
            trackId = trackId,
            startStep = startStep,
            lengthSteps = lengthSteps,
            content = ArrangerBlockContent.MidiBlock(notes = riserNotes, targetTrackType = ArrangerTrackType.FX),
            gainDb = 0.5f,
        )
        // Ajoute également une courbe d'automation de filtre montante pour le riser
        val autoPts = listOf(
            AutomationPoint(startStep, 0.2f),
            AutomationPoint(startStep + lengthSteps, 1.0f),
        )
        val lane = ArrangerAutomationLane(
            id = UUID.randomUUID().toString(),
            trackId = trackId,
            target = ArrangerAutomationTarget.FILTER_CUTOFF,
            points = autoPts,
        )
        return project.copy(
            arrangement = arr.copy(
                blocks = arr.blocks + block,
                automationLanes = arr.automationLanes + lane,
                updatedAtMs = System.currentTimeMillis(),
            ),
        )
    }
}

class CreateFilterFadeTransitionCommand(
    private val trackId: String,
    private val startStep: Int,
    private val endStep: Int,
    override val label: String = "Ajouter Fondu de filtre",
) : ArrangerCommand {
    override fun apply(project: ProjectState): ProjectState {
        val arr = project.effectiveArrangement()
        val autoPts = listOf(
            AutomationPoint(startStep, 1.0f),
            AutomationPoint(endStep, 0.25f),
        )
        val lane = ArrangerAutomationLane(
            id = UUID.randomUUID().toString(),
            trackId = trackId,
            target = ArrangerAutomationTarget.FILTER_CUTOFF,
            points = autoPts,
        )
        return project.copy(
            arrangement = arr.copy(
                automationLanes = arr.automationLanes + lane,
                updatedAtMs = System.currentTimeMillis(),
            ),
        )
    }
}
