package com.example.arranger

import com.example.sequencer.ProjectState
import java.util.UUID

object ArrangerAutomation {

    /**
     * Réduit la densité des points capturés au doigt pour ne garder que les points significatifs
     * (évite les surcharges tout en conservant une courbe parfaitement lisse).
     */
    fun downsamplePoints(
        rawPoints: List<AutomationPoint>,
        minStepDistance: Int = 1,
    ): List<AutomationPoint> {
        if (rawPoints.size <= 2) return rawPoints
        val sorted = rawPoints.sortedBy { it.step }
        val result = mutableListOf<AutomationPoint>()
        result.add(sorted.first())

        var lastStep = sorted.first().step
        for (i in 1 until sorted.lastIndex) {
            val pt = sorted[i]
            if (pt.step - lastStep >= minStepDistance) {
                result.add(pt)
                lastStep = pt.step
            }
        }
        result.add(sorted.last())
        return result
    }

    /**
     * Pré-compile une courbe d'automation complète sur [totalSteps] pour un accès O(1)
     * sans calcul ni allocation dans le callback audio temps réel.
     */
    fun compileTrackAutomation(
        lanes: List<ArrangerAutomationLane>,
        trackId: String,
        target: ArrangerAutomationTarget,
        totalSteps: Int,
    ): FloatArray? {
        val lane = lanes.firstOrNull { it.trackId == trackId && it.target == target && it.enabled && it.points.isNotEmpty() }
            ?: return null
        val safeSteps = totalSteps.coerceAtLeast(1)
        val array = FloatArray(safeSteps)
        for (s in 0 until safeSteps) {
            array[s] = lane.evaluateAtStep(s.toDouble(), target.defaultVal)
        }
        return array
    }
}

class SetAutomationPointsCommand(
    private val trackId: String,
    private val target: ArrangerAutomationTarget,
    private val points: List<AutomationPoint>,
    private val laneId: String = UUID.randomUUID().toString(),
    override val label: String = "Dessiner automation : ${target.label}",
) : ArrangerCommand {
    override fun apply(project: ProjectState): ProjectState {
        val arr = project.effectiveArrangement()
        val cleanedPoints = points.sortedBy { it.step }
        val existingIdx = arr.automationLanes.indexOfFirst {
            (it.id == laneId) || (it.trackId == trackId && it.target == target)
        }
        val newLane = ArrangerAutomationLane(
            id = if (existingIdx >= 0) arr.automationLanes[existingIdx].id else laneId,
            trackId = trackId,
            target = target,
            points = cleanedPoints,
            enabled = true,
        )
        val updatedLanes = if (existingIdx >= 0) {
            arr.automationLanes.mapIndexed { idx, lane -> if (idx == existingIdx) newLane else lane }
        } else {
            arr.automationLanes + newLane
        }
        return project.copy(
            arrangement = arr.copy(automationLanes = updatedLanes, updatedAtMs = System.currentTimeMillis()),
        )
    }
}

class ClearAutomationLaneCommand(
    private val laneId: String,
    override val label: String = "Effacer automation",
) : ArrangerCommand {
    override fun apply(project: ProjectState): ProjectState {
        val arr = project.effectiveArrangement()
        val next = arr.automationLanes.filterNot { it.id == laneId }
        return project.copy(
            arrangement = arr.copy(automationLanes = next, updatedAtMs = System.currentTimeMillis()),
        )
    }
}

class ToggleAutomationLaneCommand(
    private val laneId: String,
    override val label: String = "Activer/désactiver automation",
) : ArrangerCommand {
    override fun apply(project: ProjectState): ProjectState {
        val arr = project.effectiveArrangement()
        val next = arr.automationLanes.map {
            if (it.id == laneId) it.copy(enabled = !it.enabled) else it
        }
        return project.copy(
            arrangement = arr.copy(automationLanes = next, updatedAtMs = System.currentTimeMillis()),
        )
    }
}
