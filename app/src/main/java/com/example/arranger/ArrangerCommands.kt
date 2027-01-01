package com.example.arranger

import com.example.sequencer.ProjectState
import com.example.sequencer.TimeSignature
import com.example.sequencer.UndoRedoManager

/**
 * Commande unifiée d'édition pour l'Arrangeur.
 * Toutes les mutations (interface ET IA) passent par cette interface afin
 * que « Annuler / Rétablir » fonctionne partout et sans détruire les sons/patterns d'origine.
 */
interface ArrangerCommand {
    val label: String
    fun apply(project: ProjectState): ProjectState
}

class SetLoopRegionCommand(
    private val loopRegion: ArrangerLoopRegion,
    override val label: String = if (loopRegion.enabled) {
        "Boucle mes. ${loopRegion.startBar + 1}–${loopRegion.endBar}"
    } else {
        "Boucle désactivée"
    },
) : ArrangerCommand {
    override fun apply(project: ProjectState): ProjectState {
        val current = project.effectiveArrangement()
        val normalized = loopRegion.normalized(current.totalBars(minimumBars = 1))
        return project.copy(
            arrangement = current.copy(
                loopRegion = normalized,
                updatedAtMs = System.currentTimeMillis(),
            ),
        )
    }
}

class AddSectionCommand(
    private val section: ArrangerSection,
    override val label: String = "Section ajoutée : ${section.name}",
) : ArrangerCommand {
    override fun apply(project: ProjectState): ProjectState {
        val current = project.effectiveArrangement()
        val updatedSections = (current.sections + section).sortedBy { it.startBar }
        return project.copy(
            arrangement = current.copy(
                sections = updatedSections,
                updatedAtMs = System.currentTimeMillis(),
            ),
        )
    }
}

class AddBlockCommand(
    private val block: ArrangerBlock,
    override val label: String = "Bloc ajouté",
) : ArrangerCommand {
    override fun apply(project: ProjectState): ProjectState {
        val current = project.effectiveArrangement()
        return project.copy(
            arrangement = current.copy(
                blocks = current.blocks + block,
                updatedAtMs = System.currentTimeMillis(),
            ),
        )
    }
}

class ToggleBlockMuteCommand(
    private val blockId: String,
    override val label: String = "Muet bloc",
) : ArrangerCommand {
    override fun apply(project: ProjectState): ProjectState {
        val current = project.effectiveArrangement()
        val updatedBlocks = current.blocks.map { blk ->
            if (blk.id == blockId) blk.copy(muted = !blk.muted) else blk
        }
        return project.copy(
            arrangement = current.copy(
                blocks = updatedBlocks,
                updatedAtMs = System.currentTimeMillis(),
            ),
        )
    }
}

class SetTrackMuteCommand(
    private val trackId: String,
    private val muted: Boolean,
    override val label: String = if (muted) "Piste muette" else "Piste réactivée",
) : ArrangerCommand {
    override fun apply(project: ProjectState): ProjectState {
        val current = project.effectiveArrangement()
        val updatedTracks = current.tracks.map { trk ->
            if (trk.id == trackId) trk.copy(muted = muted) else trk
        }
        return project.copy(
            arrangement = current.copy(
                tracks = updatedTracks,
                updatedAtMs = System.currentTimeMillis(),
            ),
        )
    }
}

class SetMusicalKeyCommand(
    private val key: MusicalKey,
    override val label: String = "Tonalité : ${key.displayLabel()}",
) : ArrangerCommand {
    override fun apply(project: ProjectState): ProjectState {
        val current = project.effectiveArrangement()
        return project.copy(
            arrangement = current.copy(
                key = key,
                updatedAtMs = System.currentTimeMillis(),
            ),
        )
    }
}

class SetSongTimeSignatureCommand(
    private val timeSignature: TimeSignature,
    override val label: String = "Mesure : ${timeSignature.safeNumerator}/${timeSignature.safeDenominator}",
) : ArrangerCommand {
    override fun apply(project: ProjectState): ProjectState {
        val current = project.effectiveArrangement()
        return project.copy(
            arrangement = current.copy(
                timeSignature = timeSignature,
                updatedAtMs = System.currentTimeMillis(),
            ),
        )
    }
}

class UpdateArrangementCommand(
    override val label: String,
    private val transform: (ArrangementState) -> ArrangementState,
) : ArrangerCommand {
    override fun apply(project: ProjectState): ProjectState {
        val current = project.effectiveArrangement()
        val next = transform(current).copy(updatedAtMs = System.currentTimeMillis())
        return project.copy(arrangement = next)
    }
}

/**
 * Exécuteur pur et testable reliant toute commande à [UndoRedoManager].
 */
object ArrangerCommandExecutor {
    fun execute(
        currentProject: ProjectState,
        command: ArrangerCommand,
        undoRedo: UndoRedoManager,
        recordUndo: Boolean = true,
    ): ProjectState {
        val next = command.apply(currentProject)
        if (next == currentProject) return currentProject
        if (recordUndo) {
            undoRedo.push(currentProject, command.label)
        }
        return next
    }
}
