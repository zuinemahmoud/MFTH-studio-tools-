package com.example.arranger

import com.example.sequencer.MAX_STEPS
import com.example.sequencer.PatternData
import com.example.sequencer.ProjectState
import java.util.UUID
import kotlin.math.roundToInt

enum class ArrangerSnapMode(
    val id: String,
    val label: String,
) {
    BAR("bar", "Mesure"),
    BEAT("beat", "Temps"),
    OFF("off", "Libre");

    fun next(): ArrangerSnapMode = when (this) {
        BAR -> BEAT
        BEAT -> OFF
        OFF -> BAR
    }
}

data class AudioBpmWarning(
    val blockId: String,
    val sampleId: String,
    val sourceBpm: Int?,
    val projectBpm: Int,
)

/**
 * Fonctions pures et commandes unifiées d'édition pour le LOT 3 :
 * - Magnétisme (mesure / temps / libre)
 * - Déplacement, copie, duplication, coupure, étirement par bord, suppression
 * - Sections : ajouter, renommer, dupliquer, supprimer, déplacer avec tout leur contenu
 * - Allonger : insérer des mesures partout, doubler une section, passer à 8 / 16 / 32 mesures
 * - Copies liées : « modifier partout » vs « seulement ici »
 * - Détection des prises audio incompatibles lors d'un changement de BPM
 */
object ArrangerEditor {

    fun snapStep(
        rawStep: Float,
        stepsPerBar: Int,
        stepsPerBeat: Int,
        snapMode: ArrangerSnapMode,
    ): Int {
        val safeRaw = rawStep.coerceAtLeast(0f)
        val unit = when (snapMode) {
            ArrangerSnapMode.BAR -> stepsPerBar.coerceAtLeast(1)
            ArrangerSnapMode.BEAT -> stepsPerBeat.coerceAtLeast(1)
            ArrangerSnapMode.OFF -> 1
        }
        return ((safeRaw / unit.toFloat()).roundToInt() * unit).coerceAtLeast(0)
    }

    fun snapLength(
        rawLength: Float,
        stepsPerBar: Int,
        stepsPerBeat: Int,
        snapMode: ArrangerSnapMode,
    ): Int {
        val minLen = when (snapMode) {
            ArrangerSnapMode.BAR -> stepsPerBar.coerceAtLeast(1)
            ArrangerSnapMode.BEAT -> stepsPerBeat.coerceAtLeast(1)
            ArrangerSnapMode.OFF -> 1
        }
        return snapStep(rawLength, stepsPerBar, stepsPerBeat, snapMode).coerceAtLeast(minLen)
    }

    fun linkGroupKey(block: ArrangerBlock): String? = when (val c = block.content) {
        is ArrangerBlockContent.PatternBlock -> c.linkGroupId ?: c.patternId
        else -> null
    }

    fun countLinkedCopies(arrangement: ArrangementState, blockId: String): Int {
        val target = arrangement.blocks.firstOrNull { it.id == blockId } ?: return 0
        val key = linkGroupKey(target) ?: return 1
        return arrangement.blocks.count { linkGroupKey(it) == key }
    }

    fun isLinkedCopy(arrangement: ArrangementState, blockId: String): Boolean =
        countLinkedCopies(arrangement, blockId) > 1

    fun analyzeAudioBpmWarnings(project: ProjectState, targetBpm: Int = project.bpm): List<AudioBpmWarning> {
        val arr = project.effectiveArrangement()
        return arr.blocks.mapNotNull { blk ->
            val audio = blk.content as? ArrangerBlockContent.AudioBlock ?: return@mapNotNull null
            if (audio.sourceBpm == null || audio.sourceBpm != targetBpm) {
                AudioBpmWarning(
                    blockId = blk.id,
                    sampleId = audio.sampleId,
                    sourceBpm = audio.sourceBpm,
                    projectBpm = targetBpm,
                )
            } else {
                null
            }
        }
    }

    fun targetTrackIdForDrop(
        arrangement: ArrangementState,
        preferredType: ArrangerTrackType,
    ): String = arrangement.trackByType(preferredType)?.id
        ?: arrangement.tracks.firstOrNull()?.id
        ?: ArrangementState.TRACK_ID_DRUMS

    /**
     * Duplique ou découpe un bloc dans une nouvelle copie [newId].
     */
    fun duplicateBlock(
        arrangement: ArrangementState,
        blockId: String,
        newBlockId: String = UUID.randomUUID().toString(),
        linked: Boolean = true,
        targetStartStep: Int? = null,
    ): ArrangementState {
        val orig = arrangement.blocks.firstOrNull { it.id == blockId } ?: return arrangement
        val start = (targetStartStep ?: orig.endStep).coerceAtLeast(0)
        val nextContent = if (linked) {
            orig.content
        } else {
            when (val c = orig.content) {
                is ArrangerBlockContent.PatternBlock -> c.copy(linkGroupId = null)
                else -> c
            }
        }
        val copy = orig.copy(
            id = newBlockId,
            startStep = start,
            content = nextContent,
        )
        return arrangement.copy(
            blocks = arrangement.blocks + copy,
            updatedAtMs = System.currentTimeMillis(),
        )
    }

    /**
     * Découpe un bloc à [splitStep] en deux blocs contigus.
     * Préserve l'offset de boucle sur la deuxième moitié pour un rendu identique.
     */
    fun splitBlock(
        arrangement: ArrangementState,
        blockId: String,
        splitStep: Int,
        secondBlockId: String = UUID.randomUUID().toString(),
    ): ArrangementState {
        val blk = arrangement.blocks.firstOrNull { it.id == blockId } ?: return arrangement
        if (splitStep <= blk.startStep || splitStep >= blk.endStep) return arrangement
        val leftLen = splitStep - blk.startStep
        val rightLen = blk.endStep - splitStep
        val left = blk.copy(lengthSteps = leftLen)
        val right = blk.copy(
            id = secondBlockId,
            startStep = splitStep,
            lengthSteps = rightLen,
            offsetSteps = blk.offsetSteps + leftLen,
        )
        val nextBlocks = arrangement.blocks.flatMap {
            if (it.id == blockId) listOf(left, right) else listOf(it)
        }
        return arrangement.copy(blocks = nextBlocks, updatedAtMs = System.currentTimeMillis())
    }

    /**
     * Insère [countBars] mesures à partir de [atBar] :
     * - Les sections et blocs après [atBar] se décalent vers la droite.
     * - Si [atBar] tombe à l'intérieur d'une section, celle-ci s'allonge de [countBars].
     */
    fun insertBars(
        arrangement: ArrangementState,
        atBar: Int,
        countBars: Int,
    ): ArrangementState {
        if (countBars <= 0) return arrangement
        val safeAtBar = atBar.coerceAtLeast(0)
        val stepsPerBar = arrangement.stepsPerBar.coerceAtLeast(1)
        val shiftSteps = countBars * stepsPerBar
        val atStep = safeAtBar * stepsPerBar

        val nextSections = arrangement.sections.map { sec ->
            when {
                sec.startBar >= safeAtBar -> sec.copy(startBar = sec.startBar + countBars)
                sec.endBar > safeAtBar -> sec.copy(lengthBars = sec.lengthBars + countBars)
                else -> sec
            }
        }
        val nextBlocks = arrangement.blocks.map { blk ->
            if (blk.startStep >= atStep) {
                blk.copy(startStep = blk.startStep + shiftSteps)
            } else {
                blk
            }
        }
        return arrangement.copy(
            sections = nextSections,
            blocks = nextBlocks,
            updatedAtMs = System.currentTimeMillis(),
        )
    }

    /**
     * Change la longueur d'une section vers [targetBars] (ex. 8, 16, 32 ou ×2).
     * Décale toutes les sections et blocs suivants sans perte et répète en boucle les blocs
     * contenus dans la section lorsqu'elle s'allonge.
     */
    fun resizeSectionWithContent(
        arrangement: ArrangementState,
        sectionId: String,
        targetBars: Int,
    ): ArrangementState {
        val sortedSections = arrangement.sections.sortedBy { it.startBar }
        val secIdx = sortedSections.indexOfFirst { it.id == sectionId }
        if (secIdx < 0) return arrangement
        val sec = sortedSections[secIdx]
        val safeTargetBars = targetBars.coerceIn(1, 256)
        val deltaBars = safeTargetBars - sec.lengthBars
        if (deltaBars == 0) return arrangement

        val stepsPerBar = arrangement.stepsPerBar.coerceAtLeast(1)
        val secStartStep = sec.startBar * stepsPerBar
        val oldEndStep = sec.endBar * stepsPerBar
        val newEndStep = (sec.startBar + safeTargetBars) * stepsPerBar
        val deltaSteps = deltaBars * stepsPerBar

        val nextSections = sortedSections.mapIndexed { idx, s ->
            when {
                idx == secIdx -> s.copy(lengthBars = safeTargetBars)
                idx > secIdx -> s.copy(startBar = (s.startBar + deltaBars).coerceAtLeast(0))
                else -> s
            }
        }

        val updatedBlocks = mutableListOf<ArrangerBlock>()
        arrangement.blocks.forEach { blk ->
            when {
                // Blocs strictement après cette section -> décalés
                blk.startStep >= oldEndStep -> {
                    updatedBlocks.add(blk.copy(startStep = (blk.startStep + deltaSteps).coerceAtLeast(0)))
                }
                // Blocs à l'intérieur de la section
                blk.startStep >= secStartStep && blk.startStep < oldEndStep -> {
                    if (deltaBars < 0) {
                        if (blk.startStep < newEndStep) {
                            val clippedLen = minOf(blk.endStep, newEndStep) - blk.startStep
                            if (clippedLen > 0) {
                                updatedBlocks.add(blk.copy(lengthSteps = clippedLen))
                            }
                        }
                    } else {
                        // Allongement : si le bloc se terminait avec la section, on le prolonge en boucle
                        val touchesOldEnd = blk.endStep >= oldEndStep - 1
                        if (touchesOldEnd) {
                            updatedBlocks.add(blk.copy(lengthSteps = newEndStep - blk.startStep))
                        } else {
                            updatedBlocks.add(blk)
                        }
                    }
                }
                else -> updatedBlocks.add(blk)
            }
        }

        // Lors d'un allongement, si la section contenait des blocs courts qui ne touchaient pas la fin,
        // on répète aussi les blocs entiers pour remplir les nouvelles mesures si aucun bloc n'y figure encore.
        if (deltaBars > 0) {
            val oldLenSteps = (oldEndStep - secStartStep).coerceAtLeast(stepsPerBar)
            val insideBlocks = arrangement.blocks.filter {
                it.startStep >= secStartStep && it.endStep < oldEndStep
            }
            insideBlocks.forEach { orig ->
                var cursor = orig.startStep + oldLenSteps
                while (cursor + orig.lengthSteps <= newEndStep) {
                    val occupied = updatedBlocks.any {
                        it.trackId == orig.trackId && it.startStep < cursor + orig.lengthSteps && it.endStep > cursor
                    }
                    if (!occupied) {
                        updatedBlocks.add(
                            orig.copy(
                                id = UUID.randomUUID().toString(),
                                startStep = cursor,
                            ),
                        )
                    }
                    cursor += oldLenSteps
                }
            }
        }

        return arrangement.copy(
            sections = nextSections,
            blocks = updatedBlocks,
            updatedAtMs = System.currentTimeMillis(),
        )
    }

    /**
     * Duplique une section et tout son contenu juste après l'originale, en décalant la suite.
     */
    fun duplicateSectionWithContent(
        arrangement: ArrangementState,
        sectionId: String,
    ): ArrangementState {
        val sortedSections = arrangement.sections.sortedBy { it.startBar }
        val secIdx = sortedSections.indexOfFirst { it.id == sectionId }
        if (secIdx < 0) return arrangement
        val orig = sortedSections[secIdx]
        val stepsPerBar = arrangement.stepsPerBar.coerceAtLeast(1)
        val insertBar = orig.endBar
        val deltaBars = orig.lengthBars
        val origStartStep = orig.startBar * stepsPerBar
        val origEndStep = orig.endBar * stepsPerBar
        val deltaSteps = deltaBars * stepsPerBar

        val dupSection = orig.copy(
            id = UUID.randomUUID().toString(),
            name = "${orig.name} (copie)",
            startBar = insertBar,
        )

        val nextSections = mutableListOf<ArrangerSection>()
        sortedSections.forEachIndexed { idx, s ->
            when {
                idx < secIdx -> nextSections.add(s)
                idx == secIdx -> {
                    nextSections.add(s)
                    nextSections.add(dupSection)
                }
                else -> nextSections.add(s.copy(startBar = s.startBar + deltaBars))
            }
        }

        val nextBlocks = mutableListOf<ArrangerBlock>()
        arrangement.blocks.forEach { blk ->
            when {
                blk.startStep >= origEndStep -> nextBlocks.add(blk.copy(startStep = blk.startStep + deltaSteps))
                blk.startStep >= origStartStep && blk.startStep < origEndStep -> {
                    nextBlocks.add(blk)
                    val clippedLen = minOf(blk.endStep, origEndStep) - blk.startStep
                    if (clippedLen > 0) {
                        nextBlocks.add(
                            blk.copy(
                                id = UUID.randomUUID().toString(),
                                startStep = blk.startStep + deltaSteps,
                                lengthSteps = clippedLen,
                            ),
                        )
                    }
                }
                else -> nextBlocks.add(blk)
            }
        }

        return arrangement.copy(
            sections = nextSections,
            blocks = nextBlocks,
            updatedAtMs = System.currentTimeMillis(),
        )
    }

    /**
     * Supprime une section et tout son contenu, puis resserre la suite (ripple) pour éviter un trou vide.
     */
    fun deleteSectionWithContent(
        arrangement: ArrangementState,
        sectionId: String,
    ): ArrangementState {
        val sortedSections = arrangement.sections.sortedBy { it.startBar }
        val secIdx = sortedSections.indexOfFirst { it.id == sectionId }
        if (secIdx < 0) return arrangement
        val target = sortedSections[secIdx]
        val stepsPerBar = arrangement.stepsPerBar.coerceAtLeast(1)
        val startStep = target.startBar * stepsPerBar
        val endStep = target.endBar * stepsPerBar
        val deltaBars = target.lengthBars
        val deltaSteps = deltaBars * stepsPerBar

        val nextSections = sortedSections.filterNot { it.id == sectionId }.map { s ->
            if (s.startBar >= target.endBar) {
                s.copy(startBar = (s.startBar - deltaBars).coerceAtLeast(0))
            } else s
        }
        val nextBlocks = arrangement.blocks.mapNotNull { blk ->
            when {
                blk.startStep >= startStep && blk.startStep < endStep -> null
                blk.startStep >= endStep -> blk.copy(startStep = (blk.startStep - deltaSteps).coerceAtLeast(0))
                else -> blk
            }
        }

        return arrangement.copy(
            sections = nextSections,
            blocks = nextBlocks,
            updatedAtMs = System.currentTimeMillis(),
        )
    }

    /**
     * Déplace une section vers [targetIndex] en emportant tous ses blocs et en recalant
     * proprement toutes les mesures de la timeline.
     */
    fun moveSectionWithContent(
        arrangement: ArrangementState,
        sectionId: String,
        targetIndex: Int,
    ): ArrangementState {
        val sorted = arrangement.sections.sortedBy { it.startBar }
        val fromIdx = sorted.indexOfFirst { it.id == sectionId }
        if (fromIdx < 0 || sorted.size <= 1) return arrangement
        val safeTarget = targetIndex.coerceIn(0, sorted.lastIndex)
        if (fromIdx == safeTarget) return arrangement

        val stepsPerBar = arrangement.stepsPerBar.coerceAtLeast(1)
        // Capture les blocs relatifs de chaque section avant réordonnancement
        val blocksBySection = sorted.associate { sec ->
            val sStart = sec.startBar * stepsPerBar
            val sEnd = sec.endBar * stepsPerBar
            val inside = arrangement.blocks
                .filter { it.startStep >= sStart && it.startStep < sEnd }
                .map { blk ->
                    val clampedLen = minOf(blk.lengthSteps, (sEnd - blk.startStep).coerceAtLeast(1))
                    blk.copy(
                        startStep = blk.startStep - sStart,
                        lengthSteps = clampedLen,
                    )
                }
            sec.id to inside
        }
        val outsideBlocks = arrangement.blocks.filter { blk ->
            sorted.none { sec ->
                val sStart = sec.startBar * stepsPerBar
                val sEnd = sec.endBar * stepsPerBar
                blk.startStep >= sStart && blk.startStep < sEnd
            }
        }

        val reordered = sorted.toMutableList()
        val moved = reordered.removeAt(fromIdx)
        reordered.add(safeTarget, moved)

        val newSections = mutableListOf<ArrangerSection>()
        val newBlocks = mutableListOf<ArrangerBlock>()
        var cursorBar = 0
        reordered.forEach { sec ->
            val placedSec = sec.copy(startBar = cursorBar)
            newSections.add(placedSec)
            val secStartStep = cursorBar * stepsPerBar
            blocksBySection[sec.id].orEmpty().forEach { relBlk ->
                newBlocks.add(relBlk.copy(startStep = secStartStep + relBlk.startStep))
            }
            cursorBar += sec.lengthBars.coerceAtLeast(1)
        }
        newBlocks.addAll(outsideBlocks)

        return arrangement.copy(
            sections = newSections,
            blocks = newBlocks,
            updatedAtMs = System.currentTimeMillis(),
        )
    }

    /**
     * Clone un pattern non destructivement en conservant le nom suffixé « (Unique) ».
     */
    fun clonePatternAsUnique(
        original: PatternData,
        newPatternId: String = UUID.randomUUID().toString(),
        nextOrderIndex: Int,
    ): PatternData {
        val baseName = original.name.removeSuffix(" (Unique)").trim()
        return original.copy(
            id = newPatternId,
            name = "$baseName (Unique)",
            orderIndex = nextOrderIndex,
        )
    }
}

class MoveBlockCommand(
    private val blockId: String,
    private val targetTrackId: String,
    private val newStartStep: Int,
    override val label: String = "Déplacer bloc",
) : ArrangerCommand {
    override fun apply(project: ProjectState): ProjectState {
        val arr = project.effectiveArrangement()
        val safeStart = newStartStep.coerceAtLeast(0)
        val validTrack = if (arr.tracks.any { it.id == targetTrackId }) targetTrackId else null
        val updated = arr.blocks.map { blk ->
            if (blk.id == blockId) {
                blk.copy(
                    trackId = validTrack ?: blk.trackId,
                    startStep = safeStart,
                )
            } else blk
        }
        return project.copy(arrangement = arr.copy(blocks = updated, updatedAtMs = System.currentTimeMillis()))
    }
}

class DuplicateBlockCommand(
    private val blockId: String,
    private val linked: Boolean = true,
    private val targetStartStep: Int? = null,
    private val newBlockId: String = UUID.randomUUID().toString(),
    override val label: String = if (linked) "Dupliquer bloc (lié)" else "Dupliquer bloc (copie libre)",
) : ArrangerCommand {
    override fun apply(project: ProjectState): ProjectState {
        val arr = project.effectiveArrangement()
        val next = ArrangerEditor.duplicateBlock(arr, blockId, newBlockId, linked, targetStartStep)
        return project.copy(arrangement = next)
    }
}

class SplitBlockCommand(
    private val blockId: String,
    private val splitStep: Int,
    private val secondBlockId: String = UUID.randomUUID().toString(),
    override val label: String = "Couper bloc",
) : ArrangerCommand {
    override fun apply(project: ProjectState): ProjectState {
        val arr = project.effectiveArrangement()
        val next = ArrangerEditor.splitBlock(arr, blockId, splitStep, secondBlockId)
        return project.copy(arrangement = next)
    }
}

class DeleteBlockCommand(
    private val blockId: String,
    override val label: String = "Supprimer bloc",
) : ArrangerCommand {
    override fun apply(project: ProjectState): ProjectState {
        val arr = project.effectiveArrangement()
        val next = arr.copy(
            blocks = arr.blocks.filterNot { it.id == blockId },
            updatedAtMs = System.currentTimeMillis(),
        )
        return project.copy(arrangement = next)
    }
}

class ResizeBlockCommand(
    private val blockId: String,
    private val newLengthSteps: Int,
    override val label: String = "Étirer bloc",
) : ArrangerCommand {
    override fun apply(project: ProjectState): ProjectState {
        val arr = project.effectiveArrangement()
        val safeLen = newLengthSteps.coerceIn(1, MAX_STEPS * 64)
        val next = arr.copy(
            blocks = arr.blocks.map { if (it.id == blockId) it.copy(lengthSteps = safeLen) else it },
            updatedAtMs = System.currentTimeMillis(),
        )
        return project.copy(arrangement = next)
    }
}

class PasteBlockCommand(
    private val sourceBlock: ArrangerBlock,
    private val targetTrackId: String,
    private val targetStartStep: Int,
    private val linked: Boolean = true,
    private val newBlockId: String = UUID.randomUUID().toString(),
    override val label: String = "Coller bloc",
) : ArrangerCommand {
    override fun apply(project: ProjectState): ProjectState {
        val arr = project.effectiveArrangement()
        val content = if (linked) {
            sourceBlock.content
        } else {
            when (val c = sourceBlock.content) {
                is ArrangerBlockContent.PatternBlock -> c.copy(linkGroupId = null)
                else -> c
            }
        }
        val pasted = sourceBlock.copy(
            id = newBlockId,
            trackId = if (arr.tracks.any { it.id == targetTrackId }) targetTrackId else sourceBlock.trackId,
            startStep = targetStartStep.coerceAtLeast(0),
            content = content,
        )
        return project.copy(
            arrangement = arr.copy(
                blocks = arr.blocks + pasted,
                updatedAtMs = System.currentTimeMillis(),
            ),
        )
    }
}

class MakeBlockUniqueCommand(
    private val blockId: String,
    private val newPatternId: String = UUID.randomUUID().toString(),
    override val label: String = "Rendre copie unique",
) : ArrangerCommand {
    override fun apply(project: ProjectState): ProjectState {
        val arr = project.effectiveArrangement()
        val blk = arr.blocks.firstOrNull { it.id == blockId } ?: return project
        val patBlk = blk.content as? ArrangerBlockContent.PatternBlock ?: return project
        val origPat = project.patterns.firstOrNull { it.id == patBlk.patternId } ?: return project
        val clonedPat = ArrangerEditor.clonePatternAsUnique(
            original = origPat,
            newPatternId = newPatternId,
            nextOrderIndex = project.patterns.size,
        )
        val updatedBlocks = arr.blocks.map {
            if (it.id == blockId) {
                it.copy(
                    content = ArrangerBlockContent.PatternBlock(
                        patternId = clonedPat.id,
                        linkGroupId = clonedPat.id,
                    ),
                )
            } else it
        }
        return project.copy(
            patterns = project.patterns + clonedPat,
            activePatternId = clonedPat.id,
            arrangement = arr.copy(blocks = updatedBlocks, updatedAtMs = System.currentTimeMillis()),
        )
    }
}

class RenameSectionCommand(
    private val sectionId: String,
    private val newName: String,
    private val newType: ArrangerSectionType? = null,
    override val label: String = "Renommer section : $newName",
) : ArrangerCommand {
    override fun apply(project: ProjectState): ProjectState {
        val arr = project.effectiveArrangement()
        val clean = newName.trim().ifBlank { "Section" }
        val next = arr.sections.map { sec ->
            if (sec.id == sectionId) {
                sec.copy(name = clean, type = newType ?: sec.type)
            } else sec
        }
        return project.copy(arrangement = arr.copy(sections = next, updatedAtMs = System.currentTimeMillis()))
    }
}

class DuplicateSectionWithContentCommand(
    private val sectionId: String,
    override val label: String = "Dupliquer section + contenu",
) : ArrangerCommand {
    override fun apply(project: ProjectState): ProjectState {
        val arr = project.effectiveArrangement()
        return project.copy(arrangement = ArrangerEditor.duplicateSectionWithContent(arr, sectionId))
    }
}

class DeleteSectionWithContentCommand(
    private val sectionId: String,
    override val label: String = "Supprimer section + contenu",
) : ArrangerCommand {
    override fun apply(project: ProjectState): ProjectState {
        val arr = project.effectiveArrangement()
        return project.copy(arrangement = ArrangerEditor.deleteSectionWithContent(arr, sectionId))
    }
}

class MoveSectionWithContentCommand(
    private val sectionId: String,
    private val targetIndex: Int,
    override val label: String = "Déplacer section + contenu",
) : ArrangerCommand {
    override fun apply(project: ProjectState): ProjectState {
        val arr = project.effectiveArrangement()
        return project.copy(arrangement = ArrangerEditor.moveSectionWithContent(arr, sectionId, targetIndex))
    }
}

class InsertBarsCommand(
    private val atBar: Int,
    private val countBars: Int,
    override val label: String = "Insérer $countBars mesure(s)",
) : ArrangerCommand {
    override fun apply(project: ProjectState): ProjectState {
        val arr = project.effectiveArrangement()
        return project.copy(arrangement = ArrangerEditor.insertBars(arr, atBar, countBars))
    }
}

class DoubleSectionCommand(
    private val sectionId: String,
    override val label: String = "Doubler la section",
) : ArrangerCommand {
    override fun apply(project: ProjectState): ProjectState {
        val arr = project.effectiveArrangement()
        val sec = arr.sections.firstOrNull { it.id == sectionId } ?: return project
        return project.copy(
            arrangement = ArrangerEditor.resizeSectionWithContent(arr, sectionId, sec.lengthBars * 2),
        )
    }
}

class SetSectionLengthBarsCommand(
    private val sectionId: String,
    private val targetBars: Int,
    override val label: String = "Section à $targetBars mesures",
) : ArrangerCommand {
    override fun apply(project: ProjectState): ProjectState {
        val arr = project.effectiveArrangement()
        return project.copy(
            arrangement = ArrangerEditor.resizeSectionWithContent(arr, sectionId, targetBars),
        )
    }
}
