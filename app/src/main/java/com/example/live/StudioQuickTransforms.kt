package com.example.live

import com.example.ai.InstantLiveMacro
import com.example.fx.MixerBus
import com.example.instruments.resizedWithTile
import com.example.music.MusicTheory
import com.example.sequencer.MAX_STEPS
import com.example.sequencer.MIN_STEPS
import com.example.sequencer.ProjectState
import com.example.sequencer.SongTimelinePlanner
import kotlin.random.Random

/**
 * Transformations pures de qualité de vie et de performance live (sans effet de bord).
 * Permettent de réagir instantanément en session (0 latence) et sont facilement testables.
 */
object StudioQuickTransforms {

    /**
     * Réactive les 4 bus du mixer et les 16 pads (supprime tous les mutes/solos).
     */
    fun unmuteAll(project: ProjectState): ProjectState {
        return project.copy(
            pads = project.pads.map { it.copy(muted = false, solo = false) },
            mixerChannels = project.mixerChannels.map { it.copy(muted = false, solo = false) },
        )
    }

    /**
     * Humanise subtilement les vélocités et micro-décalages du pattern actif.
     */
    fun humanizeActivePattern(
        project: ProjectState,
        seed: Long? = null,
    ): ProjectState {
        val activePat = project.activePattern ?: return project
        val rng = if (seed != null) Random(seed) else Random.Default
        val newTracks = activePat.tracks.map { track ->
            val newSteps = track.steps.map { step ->
                if (!step.active) {
                    step
                } else {
                    val isDownbeat = step.index % 4 == 0
                    val velDelta = (rng.nextFloat() * 0.22f - 0.11f) * if (isDownbeat) 0.5f else 1f
                    val offsetDelta = if (isDownbeat) {
                        (rng.nextFloat() * 0.04f - 0.02f)
                    } else {
                        (rng.nextFloat() * 0.12f - 0.06f)
                    }
                    step.copy(
                        velocity = (step.velocity + velDelta).coerceIn(0.28f, 1.0f),
                        microOffset = (step.microOffset + offsetDelta).coerceIn(-0.35f, 0.35f),
                    )
                }
            }
            track.copy(steps = newSteps)
        }
        val updatedPat = activePat.copy(tracks = newTracks)
        return project.copy(
            patterns = project.patterns.map { if (it.id == activePat.id) updatedPat else it },
        )
    }

    /**
     * Retourne l'index de la première scène vide, sinon la scène active, sinon 0.
     */
    fun findNextCaptureSceneIndex(
        scenes: List<LiveScene>,
        activeSceneIndex: Int?,
    ): Int {
        scenes.firstOrNull { !it.populated }?.let { return it.index }
        return activeSceneIndex ?: scenes.firstOrNull()?.index ?: 0
    }

    /**
     * Applique une macro live instantanée sur les niveaux de bus et les macros du projet.
     */
    fun applyInstantMacro(
        project: ProjectState,
        macro: InstantLiveMacro,
    ): ProjectState {
        return when (macro) {
            InstantLiveMacro.DROP -> {
                val channels = project.mixerChannels.map { ch ->
                    when (ch.bus) {
                        MixerBus.DRUMS -> ch.copy(muted = false, solo = false, volume = 0.96f)
                        MixerBus.BASS -> ch.copy(muted = false, solo = false, volume = 0.94f)
                        MixerBus.SYNTH -> ch.copy(muted = false, solo = false, volume = 0.82f)
                        MixerBus.MASTER -> ch.copy(muted = false, solo = false, volume = 0.92f)
                    }
                }
                val macros = project.macros.map { m ->
                    when (m.index) {
                        0 -> m.copy(value = 0.82f)
                        1 -> m.copy(value = 0.62f)
                        2 -> m.copy(value = 0.88f)
                        else -> m.copy(value = 0.72f)
                    }
                }
                project.copy(
                    mixerChannels = channels,
                    macros = macros,
                )
            }
            InstantLiveMacro.BREAK -> {
                val channels = project.mixerChannels.map { ch ->
                    when (ch.bus) {
                        MixerBus.DRUMS -> ch.copy(muted = true)
                        MixerBus.BASS -> ch.copy(muted = true)
                        MixerBus.SYNTH -> ch.copy(muted = false, sendA = 0.45f, sendB = 0.52f)
                        MixerBus.MASTER -> ch.copy(muted = false)
                    }
                }
                val macros = project.macros.map { m ->
                    when (m.index) {
                        0 -> m.copy(value = 0.35f)
                        2 -> m.copy(value = 0.68f)
                        else -> m
                    }
                }
                project.copy(
                    mixerChannels = channels,
                    macros = macros,
                )
            }
            InstantLiveMacro.BALANCE -> {
                val channels = project.mixerChannels.map { ch ->
                    when (ch.bus) {
                        MixerBus.DRUMS -> ch.copy(volume = 0.88f, pan = 0f, muted = false, solo = false, sendA = 0.08f, sendB = 0.10f)
                        MixerBus.BASS -> ch.copy(volume = 0.84f, pan = 0f, muted = false, solo = false, sendA = 0.02f, sendB = 0.04f)
                        MixerBus.SYNTH -> ch.copy(volume = 0.74f, pan = 0f, muted = false, solo = false, sendA = 0.24f, sendB = 0.26f)
                        MixerBus.MASTER -> ch.copy(volume = 0.90f, pan = 0f, muted = false, solo = false)
                    }
                }
                project.copy(mixerChannels = channels, masterGain = 0.88f)
            }
            InstantLiveMacro.RESET_MACROS -> {
                project.copy(
                    macros = project.macros.map { it.copy(value = 0.5f) },
                )
            }
        }
    }

    /**
     * Synchronise l'harmonie entre Basse et Synthé :
     * - Si [fromBass] == true : copie tonalité + gamme de la Basse vers le Synthé.
     * - Sinon : copie tonalité + gamme du Synthé vers la Basse et requantifie les notes actives.
     */
    fun syncHarmony(project: ProjectState, fromBass: Boolean): ProjectState {
        val targetRoot = if (fromBass) project.bassParams.rootNote else project.synthParams.rootNote
        val targetScale = if (fromBass) project.bassParams.scale else project.synthParams.scale
        val safeRoot = ((targetRoot % 12) + 12) % 12
        val newBassParams = project.bassParams.copy(rootNote = safeRoot, scale = targetScale)
        val newSynthParams = project.synthParams.copy(rootNote = safeRoot, scale = targetScale)
        val newBassSteps = project.bassPattern.steps.map { step ->
            if (!step.active) {
                step
            } else {
                val (qMidi, qCents) = MusicTheory.quantizeMidiToScale(step.midiNote, safeRoot, targetScale)
                step.copy(midiNote = qMidi, centsOffset = qCents)
            }
        }
        return project.copy(
            bassParams = newBassParams,
            synthParams = newSynthParams,
            bassPattern = project.bassPattern.copy(steps = newBassSteps),
        )
    }

    /**
     * Aligne la longueur (16 / 32 / 64 pas) du pattern actif, de la Basse et du Synthé en une seule étape.
     * Utilise une copie en tuile (tile) pour préserver le groove existant lors d'un passage à 32 ou 64 pas.
     */
    fun syncAllModuleLengths(project: ProjectState, targetLength: Int): ProjectState {
        val safeLen = targetLength.coerceIn(MIN_STEPS, MAX_STEPS)
        val activePat = project.activePattern
        val updatedPatterns = if (activePat == null) {
            project.patterns
        } else {
            val resized = SongTimelinePlanner.resizePatternWithTile(activePat, safeLen)
            project.patterns.map { if (it.id == activePat.id) resized else it }
        }
        return project.copy(
            patterns = updatedPatterns,
            bassPattern = project.bassPattern.resizedWithTile(safeLen),
            synthPattern = project.synthPattern.resizedWithTile(safeLen),
        )
    }
}
