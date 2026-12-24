package com.example.live

import com.example.fx.FxType
import com.example.fx.MixerBus
import com.example.sequencer.ProjectState

/**
 * Instantané complet d'une scène Live (rappelable en un geste pendant un set).
 */
data class LiveScene(
    val index: Int,
    val name: String,
    val patternId: String = "",
    val bpm: Int = 120,
    val swingPercent: Int = 50,
    val mutedBuses: Set<String> = emptySet(),
    val activeFxMaster: List<String> = emptyList(),
    val macroValues: List<Float> = emptyList(),
    val populated: Boolean = false,
)

/**
 * Effets de performance live à déclenchement instantané (maintien ou bascule).
 */
enum class LivePerformanceFx(
    val id: String,
    val label: String,
    val fxType: FxType,
    val bus: MixerBus,
    val p1: Float,
    val p2: Float,
    val mix: Float,
) {
    STUTTER("stutter", "Stutter", FxType.STUTTER, MixerBus.MASTER, 0.72f, 0.50f, 1.0f),
    TAPE_STOP("tape_stop", "Tape Stop", FxType.TAPE_STOP, MixerBus.MASTER, 0.85f, 0.40f, 1.0f),
    FILTER_LOW("filter_low", "Filtre Grave", FxType.DJ_FILTER, MixerBus.MASTER, 0.22f, 0.42f, 1.0f),
    FILTER_HIGH("filter_high", "Filtre Aigu", FxType.DJ_FILTER, MixerBus.MASTER, 0.78f, 0.42f, 1.0f),
    GATE("gate", "Gate Chop", FxType.GATE, MixerBus.MASTER, 0.65f, 0.45f, 0.90f),
    REVERB_WASH("reverb_wash", "Reverb Wash", FxType.REVERB, MixerBus.MASTER, 0.88f, 0.60f, 0.72f),
}

fun defaultLiveScenes(): List<LiveScene> = listOf(
    LiveScene(0, "Intro"),
    LiveScene(1, "Groove A"),
    LiveScene(2, "Break"),
    LiveScene(3, "Build-up"),
    LiveScene(4, "Drop A"),
    LiveScene(5, "Drop B"),
    LiveScene(6, "Solo"),
    LiveScene(7, "Outro"),
)

object LiveSceneController {

    /** Capture l'état actuel du projet dans un slot de scène Live. */
    fun capture(project: ProjectState, index: Int, existingName: String): LiveScene {
        val mutedBuses = project.mixerChannels.filter { it.muted }.map { it.bus.id }.toSet()
        val activeMasterFx = project.fxRack[MixerBus.MASTER]
            .orEmpty()
            .filter { !it.bypass }
            .map { it.type.id }
        return LiveScene(
            index = index,
            name = existingName,
            patternId = project.activePatternId,
            bpm = project.bpm,
            swingPercent = project.swingPercent,
            mutedBuses = mutedBuses,
            activeFxMaster = activeMasterFx,
            macroValues = project.macros.map { it.value },
            populated = true,
        )
    }

    /** Applique instantanément une scène Live enregistrée sur le projet. */
    fun apply(project: ProjectState, scene: LiveScene): ProjectState {
        if (!scene.populated) return project
        val targetPatternId = if (project.patterns.any { it.id == scene.patternId }) {
            scene.patternId
        } else project.activePatternId

        val updatedMixer = project.mixerChannels.map { ch ->
            ch.copy(muted = ch.bus.id in scene.mutedBuses)
        }
        val updatedRack = project.fxRack.toMutableMap()
        updatedRack[MixerBus.MASTER] = updatedRack[MixerBus.MASTER].orEmpty().map { slot ->
            slot.copy(bypass = slot.type.id !in scene.activeFxMaster)
        }
        val updatedMacros = project.macros.mapIndexed { idx, mac ->
            val v = scene.macroValues.getOrNull(idx) ?: mac.value
            mac.copy(value = v.coerceIn(0f, 1f))
        }
        return project.copy(
            activePatternId = targetPatternId,
            bpm = scene.bpm,
            swingPercent = scene.swingPercent,
            mixerChannels = updatedMixer,
            fxRack = updatedRack,
            macros = updatedMacros,
        )
    }
}
