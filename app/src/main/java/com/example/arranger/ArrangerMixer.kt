package com.example.arranger

import com.example.sequencer.ProjectState

/**
 * Commandes unifiées (LOT 5) pour le mixage par piste et les mutes par section.
 * Toutes les opérations passent par [ArrangerCommand] pour être annulables à l'infini.
 */
class UpdateTrackMixCommand(
    private val trackId: String,
    override val label: String = "Mix piste",
    private val transform: (ArrangerTrack) -> ArrangerTrack,
) : ArrangerCommand {
    override fun apply(project: ProjectState): ProjectState {
        val current = project.effectiveArrangement()
        val updatedTracks = current.tracks.map { trk ->
            if (trk.id == trackId) {
                val edited = transform(trk)
                edited.copy(
                    volume = edited.volume.coerceIn(0f, 1.5f),
                    pan = edited.pan.coerceIn(-1f, 1f),
                    sendA = edited.sendA.coerceIn(0f, 1f),
                    sendB = edited.sendB.coerceIn(0f, 1f),
                    filterCutoff = edited.filterCutoff.coerceIn(0.05f, 1f),
                )
            } else trk
        }
        return project.copy(
            arrangement = current.copy(
                tracks = updatedTracks,
                updatedAtMs = System.currentTimeMillis(),
            ),
        )
    }
}

class ToggleTrackSoloCommand(
    private val trackId: String,
    override val label: String = "Solo piste",
) : ArrangerCommand {
    override fun apply(project: ProjectState): ProjectState {
        val current = project.effectiveArrangement()
        val updatedTracks = current.tracks.map { trk ->
            if (trk.id == trackId) trk.copy(solo = !trk.solo) else trk
        }
        return project.copy(
            arrangement = current.copy(
                tracks = updatedTracks,
                updatedAtMs = System.currentTimeMillis(),
            ),
        )
    }
}

class ToggleSectionTrackMuteCommand(
    private val sectionId: String,
    private val trackId: String,
    override val label: String = "Couper piste dans section",
) : ArrangerCommand {
    override fun apply(project: ProjectState): ProjectState {
        val current = project.effectiveArrangement()
        val updatedSections = current.sections.map { sec ->
            if (sec.id == sectionId) {
                val nextMuted = if (trackId in sec.mutedTrackIds) {
                    sec.mutedTrackIds - trackId
                } else {
                    sec.mutedTrackIds + trackId
                }
                sec.copy(mutedTrackIds = nextMuted)
            } else sec
        }
        return project.copy(
            arrangement = current.copy(
                sections = updatedSections,
                updatedAtMs = System.currentTimeMillis(),
            ),
        )
    }
}

class ResetArrangerMixerCommand(
    override val label: String = "Réinitialiser mix pistes",
) : ArrangerCommand {
    override fun apply(project: ProjectState): ProjectState {
        val current = project.effectiveArrangement()
        val defaults = ArrangementState.defaultTracks().associateBy { it.id }
        val resetTracks = current.tracks.map { trk ->
            val def = defaults[trk.id]
            trk.copy(
                volume = def?.volume ?: 0.85f,
                pan = 0f,
                muted = false,
                solo = false,
                sendA = 0f,
                sendB = 0f,
                filterCutoff = 1f,
            )
        }
        return project.copy(
            arrangement = current.copy(
                tracks = resetTracks,
                updatedAtMs = System.currentTimeMillis(),
            ),
        )
    }
}
