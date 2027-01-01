package com.example.arranger

import com.example.sequencer.ProjectState
import java.util.UUID

/**
 * Gestionnaire de versions d'arrangement (Version A, Version B…) pour comparer
 * deux structures/mixages non destructivement, avec prise en charge complète d'Annuler/Rétablir.
 */
object ArrangerVersions {

    fun ensureInitialized(arr: ArrangementState): ArrangementState {
        if (arr.versionSnapshots.isNotEmpty()) return arr
        val now = System.currentTimeMillis()
        val verA = ArrangerVersionSnapshot(
            id = arr.activeVersionId.ifBlank { "ver_a" },
            label = "Version A",
            createdAtMs = now,
            snapshot = arr.toTimelineSnapshot(),
        )
        return arr.copy(
            activeVersionId = verA.id,
            versionSnapshots = listOf(verA),
            versions = listOf(ArrangerVersionMeta(verA.id, verA.label, verA.createdAtMs)),
        )
    }

    fun syncActiveSnapshot(arr: ArrangementState): ArrangementState {
        val initialized = ensureInitialized(arr)
        val curSnap = initialized.toTimelineSnapshot()
        val now = System.currentTimeMillis()
        val found = initialized.versionSnapshots.any { it.id == initialized.activeVersionId }
        val updatedList = if (found) {
            initialized.versionSnapshots.map { vs ->
                if (vs.id == initialized.activeVersionId) vs.copy(snapshot = curSnap, createdAtMs = now) else vs
            }
        } else {
            initialized.versionSnapshots + ArrangerVersionSnapshot(
                id = initialized.activeVersionId,
                label = nextVersionLabel(initialized.versionSnapshots),
                createdAtMs = now,
                snapshot = curSnap,
            )
        }
        return initialized.copy(
            versionSnapshots = updatedList,
            versions = updatedList.map { ArrangerVersionMeta(it.id, it.label, it.createdAtMs) },
        )
    }

    fun nextVersionLabel(existing: List<ArrangerVersionSnapshot>): String {
        val used = existing.map { it.label }.toSet()
        for (idx in 0 until 26) {
            val letter = ('A'.code + idx).toChar()
            val candidate = "Version $letter"
            if (candidate !in used) return candidate
        }
        return "Version ${existing.size + 1}"
    }
}

class CreateVersionCommand(
    private val customLabel: String? = null,
    private val cloneCurrent: Boolean = true,
    override val label: String = "Nouvelle version du morceau",
) : ArrangerCommand {
    override fun apply(project: ProjectState): ProjectState {
        val current = ArrangerVersions.syncActiveSnapshot(project.effectiveArrangement())
        val now = System.currentTimeMillis()
        val newId = "ver_${UUID.randomUUID().toString().take(8)}"
        val newLabel = customLabel?.trim()?.takeIf { it.isNotEmpty() }
            ?: ArrangerVersions.nextVersionLabel(current.versionSnapshots)

        val snap = if (cloneCurrent) {
            current.toTimelineSnapshot()
        } else {
            ArrangerTimelineSnapshot(
                key = current.key,
                timeSignature = current.timeSignature,
                tracks = ArrangementState.defaultTracks(),
                blocks = emptyList(),
                sections = listOf(
                    ArrangerSection(
                        id = "sec_${UUID.randomUUID().toString().take(8)}",
                        name = "Intro",
                        type = ArrangerSectionType.INTRO,
                        startBar = 0,
                        lengthBars = 4,
                    ),
                ),
            )
        }

        val newVer = ArrangerVersionSnapshot(
            id = newId,
            label = newLabel,
            createdAtMs = now,
            snapshot = snap,
        )
        val nextList = current.versionSnapshots + newVer
        return project.copy(
            arrangement = current.withTimelineSnapshot(snap).copy(
                activeVersionId = newId,
                versionSnapshots = nextList,
                versions = nextList.map { ArrangerVersionMeta(it.id, it.label, it.createdAtMs) },
                updatedAtMs = now,
            ),
        )
    }
}

class SwitchVersionCommand(
    private val targetVersionId: String,
    override val label: String = "Comparer version",
) : ArrangerCommand {
    override fun apply(project: ProjectState): ProjectState {
        val current = ArrangerVersions.syncActiveSnapshot(project.effectiveArrangement())
        if (current.activeVersionId == targetVersionId) return project
        val target = current.versionSnapshots.firstOrNull { it.id == targetVersionId } ?: return project
        val nextArr = current.withTimelineSnapshot(target.snapshot).copy(
            activeVersionId = target.id,
            versionSnapshots = current.versionSnapshots,
            versions = current.versionSnapshots.map { ArrangerVersionMeta(it.id, it.label, it.createdAtMs) },
        )
        return project.copy(arrangement = nextArr)
    }
}

class RenameVersionCommand(
    private val versionId: String,
    private val newLabel: String,
    override val label: String = "Renommer version",
) : ArrangerCommand {
    override fun apply(project: ProjectState): ProjectState {
        val clean = newLabel.trim().take(28)
        if (clean.isEmpty()) return project
        val current = ArrangerVersions.ensureInitialized(project.effectiveArrangement())
        val updated = current.versionSnapshots.map { vs ->
            if (vs.id == versionId) vs.copy(label = clean) else vs
        }
        return project.copy(
            arrangement = current.copy(
                versionSnapshots = updated,
                versions = updated.map { ArrangerVersionMeta(it.id, it.label, it.createdAtMs) },
                updatedAtMs = System.currentTimeMillis(),
            ),
        )
    }
}

class DeleteVersionCommand(
    private val versionId: String,
    override val label: String = "Supprimer version",
) : ArrangerCommand {
    override fun apply(project: ProjectState): ProjectState {
        val current = ArrangerVersions.ensureInitialized(project.effectiveArrangement())
        if (current.versionSnapshots.size <= 1) return project
        val remaining = current.versionSnapshots.filterNot { it.id == versionId }
        if (remaining.size == current.versionSnapshots.size) return project
        val nextActive = if (current.activeVersionId == versionId) {
            remaining.first()
        } else {
            remaining.firstOrNull { it.id == current.activeVersionId } ?: remaining.first()
        }
        val switched = if (current.activeVersionId == versionId) {
            current.withTimelineSnapshot(nextActive.snapshot)
        } else {
            current
        }
        return project.copy(
            arrangement = switched.copy(
                activeVersionId = nextActive.id,
                versionSnapshots = remaining,
                versions = remaining.map { ArrangerVersionMeta(it.id, it.label, it.createdAtMs) },
                updatedAtMs = System.currentTimeMillis(),
            ),
        )
    }
}
