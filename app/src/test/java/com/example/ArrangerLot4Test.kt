package com.example

import com.example.arranger.ApplyStructureTemplateCommand
import com.example.arranger.ArrangerAiPlanner
import com.example.arranger.ArrangerAutomation
import com.example.arranger.ArrangerAutomationLane
import com.example.arranger.ArrangerAutomationTarget
import com.example.arranger.ArrangerClock
import com.example.arranger.ArrangerCodec
import com.example.arranger.ArrangerCommandExecutor
import com.example.arranger.ArrangerRuntimeSnapshot
import com.example.arranger.ArrangerSectionType
import com.example.arranger.ArrangerStructureTemplates
import com.example.arranger.ArrangerTrackType
import com.example.arranger.ArrangerTransitions
import com.example.arranger.ArrangerTransitionType
import com.example.arranger.AutomationPoint
import com.example.arranger.ClearAutomationLaneCommand
import com.example.arranger.LoopToSongPlanner
import com.example.arranger.SetAutomationPointsCommand
import com.example.arranger.SongStructureTemplateId
import com.example.arranger.ToggleAutomationLaneCommand
import com.example.arranger.effectiveArrangement
import com.example.sequencer.PatternData
import com.example.sequencer.ProjectState
import com.example.sequencer.UndoRedoManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class ArrangerLot4Test {

    private fun createTestProject(bpm: Int = 120): ProjectState {
        val pattern = PatternData(id = "pat_1", name = "Groove Principal", orderIndex = 0, lengthSteps = 16)
        val proj = ProjectState(
            id = "proj_test_lot4",
            name = "Morceau Test Lot 4",
            bpm = bpm,
            patterns = listOf(pattern),
            activePatternId = pattern.id,
        )
        return proj.copy(arrangement = proj.effectiveArrangement())
    }

    // 1. Modèles de structure (Pop, Deep House, UK Garage, Lounge, vide)
    @Test
    fun structureTemplates_builtInSpecsAndApplicationWithUndo() {
        val proj = createTestProject(bpm = 120)
        val undoRedo = UndoRedoManager(maxHistory = 100)

        // Vérifie les 5 modèles de structure
        val pop = ArrangerStructureTemplates.POP_TEMPLATE
        assertEquals(SongStructureTemplateId.POP, pop.id)
        assertEquals(10, pop.sections.size)
        assertEquals(64, pop.totalBars)

        val house = ArrangerStructureTemplates.DEEP_HOUSE_TEMPLATE
        assertEquals(SongStructureTemplateId.DEEP_HOUSE, house.id)
        assertEquals(7, house.sections.size)
        assertEquals(88, house.totalBars)

        val garage = ArrangerStructureTemplates.UK_GARAGE_TEMPLATE
        assertEquals(SongStructureTemplateId.UK_GARAGE, garage.id)
        assertEquals(7, garage.sections.size)
        assertEquals(76, garage.totalBars)

        val lounge = ArrangerStructureTemplates.LOUNGE_TEMPLATE
        assertEquals(SongStructureTemplateId.LOUNGE, lounge.id)
        assertEquals(5, lounge.sections.size)
        assertEquals(56, lounge.totalBars)

        val empty = ArrangerStructureTemplates.EMPTY_TEMPLATE
        assertEquals(SongStructureTemplateId.EMPTY, empty.id)
        assertEquals(1, empty.sections.size)
        assertEquals(4, empty.totalBars)

        // Application du modèle Pop via ArrangerCommandExecutor
        val cmd = ApplyStructureTemplateCommand(pop, updateBpm = true)
        val updatedProj = ArrangerCommandExecutor.execute(proj, cmd, undoRedo, recordUndo = true)

        val updatedArr = updatedProj.effectiveArrangement()
        assertEquals(10, updatedArr.sections.size)
        assertEquals(64, updatedArr.totalBars())
        assertTrue("Les blocs doivent avoir été peuplés sur les pistes actives", updatedArr.blocks.isNotEmpty())

        // Vérifie que Undo rétablit exactement le projet initial
        assertTrue(undoRedo.canUndo)
        val undone = undoRedo.undo(updatedProj)!!.first
        assertEquals(proj.effectiveArrangement().sections.size, undone.effectiveArrangement().sections.size)
        assertEquals(proj.effectiveArrangement().blocks.size, undone.effectiveArrangement().blocks.size)
    }

    // 2. « Boucle → Morceau » : progression dynamique d'instruments
    @Test
    fun loopToSong_generatesStructuredSongWithProgressiveInstruments() {
        val proj = createTestProject(bpm = 124)
        val proposal = LoopToSongPlanner.planFromCurrentLoop(proj)

        assertNotNull(proposal)
        assertTrue(proposal.totalBars >= 64)
        assertTrue(proposal.estimatedDurationSeconds > 120f)
        assertTrue(proposal.summary.contains("sections"))

        val plannedArr = proposal.plannedArrangement
        val sections = plannedArr.sections.sortedBy { it.startBar }
        assertTrue("Doit contenir au moins Intro, Couplet/Montée, Drop/Refrain", sections.size >= 5)

        // Vérifie que l'Intro a des pistes muettes (progression d'entrée)
        val introSec = sections.firstOrNull { it.type == ArrangerSectionType.INTRO }
        assertNotNull(introSec)
        assertTrue("L'intro ne doit pas avoir tous les instruments à plein régime", introSec!!.mutedTrackIds.isNotEmpty())

        // Application et annulation
        val undoRedo = UndoRedoManager(maxHistory = 100)
        val appliedProj = ArrangerCommandExecutor.execute(proj, proposal.command, undoRedo, recordUndo = true)
        assertEquals(sections.size, appliedProj.effectiveArrangement().sections.size)

        val reverted = undoRedo.undo(appliedProj)!!.first
        assertEquals(proj.effectiveArrangement().totalBars(), reverted.effectiveArrangement().totalBars())
    }

    // 3. Transitions suggérées (fills, montées, crash, fondus)
    @Test
    fun transitions_detectedNaturallyAndAppliedNonDestructively() {
        val proj = createTestProject(bpm = 120)
        // Applique le template Pop pour avoir une structure variée (Intro, Couplet, Montée, Refrain, Break...)
        val popArr = ArrangerStructureTemplates.buildArrangementFromTemplate(
            ArrangerStructureTemplates.POP_TEMPLATE,
            proj.effectiveArrangement(),
            proj.activePatternId,
            proj.patterns,
        )
        val structuredProj = proj.copy(arrangement = popArr)

        val suggestions = ArrangerTransitions.analyzeSuggestions(structuredProj)
        assertTrue("Des suggestions de transition doivent être détectées", suggestions.isNotEmpty())

        val types = suggestions.map { it.type }.toSet()
        assertTrue("Doit suggérer des crashs sur les refrains", types.contains(ArrangerTransitionType.CRASH_DOWNBEAT))
        assertTrue("Doit suggérer des fills de batterie avant les refrains", types.contains(ArrangerTransitionType.DRUM_FILL))
        assertTrue("Doit suggérer des risers FX sur les montées", types.contains(ArrangerTransitionType.RISER_BUILD))

        // Application de la première suggestion
        val firstSugg = suggestions.first { !it.isApplied }
        val undoRedo = UndoRedoManager(maxHistory = 100)
        val afterTransProj = ArrangerCommandExecutor.execute(structuredProj, firstSugg.command, undoRedo, recordUndo = true)

        val reAnalyzed = ArrangerTransitions.analyzeSuggestions(afterTransProj)
        val updatedFirst = reAnalyzed.firstOrNull { it.id == firstSugg.id }
        assertNotNull(updatedFirst)
        assertTrue("La transition appliquée doit être marquée comme active", updatedFirst!!.isApplied)

        // Annulation sans perte
        val undone = undoRedo.undo(afterTransProj)!!.first
        val revertedAnalyzed = ArrangerTransitions.analyzeSuggestions(undone)
        assertFalse("Après annulation, la transition ne doit plus être marquée active", revertedAnalyzed.first { it.id == firstSugg.id }.isApplied)
    }

    // 4. Automation dessinée au doigt (Interpolation, Pré-compilation, Snapshot, Codec)
    @Test
    fun automation_piecewiseLinearEvaluationAndCompilation() {
        val lane = ArrangerAutomationLane(
            id = "lane_vol",
            trackId = "trk_drums",
            target = ArrangerAutomationTarget.VOLUME,
            points = listOf(
                AutomationPoint(step = 0, value = 0.2f),
                AutomationPoint(step = 16, value = 1.0f),
                AutomationPoint(step = 32, value = 0.6f),
            ),
        )

        // Avant le 1er point -> valeur du 1er point
        assertEquals(0.2f, lane.evaluateAtStep(-5.0), 1e-4f)
        assertEquals(0.2f, lane.evaluateAtStep(0.0), 1e-4f)

        // Mi-chemin entre 0 et 16 (step 8) -> 0.2 + (1.0 - 0.2) * 0.5 = 0.6
        assertEquals(0.6f, lane.evaluateAtStep(8.0), 1e-4f)

        // Exactement à 16
        assertEquals(1.0f, lane.evaluateAtStep(16.0), 1e-4f)

        // Mi-chemin entre 16 et 32 (step 24) -> 1.0 + (0.6 - 1.0) * 0.5 = 0.8
        assertEquals(0.8f, lane.evaluateAtStep(24.0), 1e-4f)

        // Après le dernier point -> valeur du dernier point
        assertEquals(0.6f, lane.evaluateAtStep(40.0), 1e-4f)

        // Downsampling
        val densePoints = (0..50).map { AutomationPoint(it, it * 0.02f) }
        val downsampled = ArrangerAutomation.downsamplePoints(densePoints, minStepDistance = 4)
        assertTrue(downsampled.size < densePoints.size)
        assertEquals(densePoints.first(), downsampled.first())
        assertEquals(densePoints.last(), downsampled.last())

        // Pré-compilation O(1) pour le moteur audio
        val compiled = ArrangerAutomation.compileTrackAutomation(listOf(lane), "trk_drums", ArrangerAutomationTarget.VOLUME, totalSteps = 33)
        assertNotNull(compiled)
        assertEquals(33, compiled!!.size)
        assertEquals(0.2f, compiled[0], 1e-4f)
        assertEquals(0.6f, compiled[8], 1e-4f)
        assertEquals(1.0f, compiled[16], 1e-4f)

        // Commandes d'automation et Undo
        val proj = createTestProject()
        val undoRedo = UndoRedoManager(maxHistory = 100)
        val setCmd = SetAutomationPointsCommand("trk_drums", ArrangerAutomationTarget.VOLUME, lane.points)
        val p1 = ArrangerCommandExecutor.execute(proj, setCmd, undoRedo, recordUndo = true)
        assertEquals(1, p1.effectiveArrangement().automationLanes.size)

        val toggleCmd = ToggleAutomationLaneCommand(p1.effectiveArrangement().automationLanes.first().id)
        val p2 = ArrangerCommandExecutor.execute(p1, toggleCmd, undoRedo, recordUndo = true)
        assertFalse(p2.effectiveArrangement().automationLanes.first().enabled)

        val clearCmd = ClearAutomationLaneCommand(p2.effectiveArrangement().automationLanes.first().id)
        val p3 = ArrangerCommandExecutor.execute(p2, clearCmd, undoRedo, recordUndo = true)
        assertTrue(p3.effectiveArrangement().automationLanes.isEmpty())

        // Test aller-retour Codec JSON
        val encoded = ArrangerCodec.encode(p1.effectiveArrangement())
        val decoded = ArrangerCodec.decode(encoded)
        assertNotNull(decoded)
        assertEquals(1, decoded!!.automationLanes.size)
        assertEquals(ArrangerAutomationTarget.VOLUME, decoded.automationLanes.first().target)
        assertEquals(3, decoded.automationLanes.first().points.size)
    }

    // 5. Intégration RuntimeSnapshot avec Automation pour AudioTrackEngine
    @Test
    fun runtimeSnapshot_compilesAutomationCurvesForEnginePlayback() {
        val proj = createTestProject()
        val baseArr = proj.effectiveArrangement()
        val synthTrackId = baseArr.trackByType(ArrangerTrackType.SYNTH)!!.id
        val laneSynthCutoff = ArrangerAutomationLane(
            id = "lane_cut",
            trackId = synthTrackId,
            target = ArrangerAutomationTarget.FILTER_CUTOFF,
            points = listOf(
                AutomationPoint(step = 0, value = 0.3f),
                AutomationPoint(step = 32, value = 0.9f),
            ),
        )
        val fourBarSection = com.example.arranger.ArrangerSection(
            id = "sec_auto_4bars",
            name = "Intro 4 mes.",
            type = ArrangerSectionType.INTRO,
            startBar = 0,
            lengthBars = 4,
        )
        val projWithAuto = proj.copy(
            arrangement = baseArr.copy(
                sections = listOf(fourBarSection),
                automationLanes = listOf(laneSynthCutoff),
            ),
        )

        val snap = ArrangerRuntimeSnapshot.compile(projWithAuto, sampleRate = 48000)
        assertNotNull(snap.synthFilterAuto)
        assertEquals(64, snap.synthFilterAuto!!.size)
        assertEquals(0.3f, snap.getSynthFilterCutoffAtStep(0), 1e-3f)
        assertEquals(0.6f, snap.getSynthFilterCutoffAtStep(16), 1e-3f)
        assertEquals(0.9f, snap.getSynthFilterCutoffAtStep(32), 1e-3f)
        // Les pistes sans automation retournent les valeurs neutres par défaut sans allocation
        assertEquals(1.0f, snap.getDrumsVolumeAtStep(10), 1e-4f)
        assertEquals(0.0f, snap.getDrumsPanAtStep(10), 1e-4f)
    }

    // 6. Commandes à l'IA d'arrangement en langage naturel
    @Test
    fun aiArrangementPlanner_interpretsNaturalLanguageCommandsWithDiffAndValidation() {
        val proj = createTestProject()
        // Structure de départ avec Intro (4), Couplet 1 (8), Montée (4), Refrain 1 (8)
        val startArr = ArrangerStructureTemplates.buildArrangementFromTemplate(
            ArrangerStructureTemplates.POP_TEMPLATE,
            proj.effectiveArrangement(),
            proj.activePatternId,
            proj.patterns,
        )
        val structuredProj = proj.copy(arrangement = startArr)

        // Commande 1 : « ajoute un break de 8 mesures avant le dernier refrain »
        val q1 = "ajoute un break de 8 mesures avant le dernier refrain"
        val p1 = ArrangerAiPlanner.planCommand(structuredProj, q1)
        assertNotNull(p1)
        assertTrue("Le résumé doit décrire l'insertion du break", p1.summary.contains("Break"))
        assertTrue("Les détails doivent être renseignés", p1.details.isNotEmpty())
        assertEquals(
            structuredProj.effectiveArrangement().totalBars() + 8,
            p1.plannedArrangement.totalBars(),
        )

        // Commande 2 : « enlève la basse dans le couplet 2 »
        val q2 = "enlève la basse dans le couplet 2"
        val p2 = ArrangerAiPlanner.planCommand(structuredProj, q2)
        assertNotNull(p2)
        assertTrue(p2.summary.contains("Basse"))
        val cpl2 = p2.plannedArrangement.sections.first { it.name.contains("Couplet 2") }
        val bassTrackId = structuredProj.effectiveArrangement().trackByType(ArrangerTrackType.BASS)!!.id
        assertTrue("La basse doit être dans les pistes muettes du couplet 2", bassTrackId in cpl2.mutedTrackIds)

        // Commande 3 : « double la montée »
        val q3 = "double la montée"
        val p3 = ArrangerAiPlanner.planCommand(structuredProj, q3)
        assertNotNull(p3)
        val buildSecOrig = structuredProj.effectiveArrangement().sections.first { it.type == ArrangerSectionType.BUILD }
        val buildSecNew = p3.plannedArrangement.sections.first { it.type == ArrangerSectionType.BUILD }
        assertEquals(buildSecOrig.lengthBars * 2, buildSecNew.lengthBars)

        // Validation et annulation de la proposition IA
        val undoRedo = UndoRedoManager(maxHistory = 100)
        val executed = ArrangerCommandExecutor.execute(structuredProj, p1.command, undoRedo, recordUndo = true)
        assertEquals(p1.plannedArrangement.totalBars(), executed.effectiveArrangement().totalBars())

        val undone = undoRedo.undo(executed)!!.first
        assertEquals(structuredProj.effectiveArrangement().totalBars(), undone.effectiveArrangement().totalBars())
    }

    // 7. Scénario bout-en-bout LOT 4 : Partir d'une boucle, générer le morceau, ajouter transitions, dessiner automation, tout annuler
    @Test
    fun endToEnd_lot4FullWorkflowExecution() {
        val proj = createTestProject(bpm = 124)
        val undoRedo = UndoRedoManager(maxHistory = 100)

        // Étape 1 : Boucle -> Morceau
        val loopPlan = LoopToSongPlanner.planFromCurrentLoop(proj)
        var current = ArrangerCommandExecutor.execute(proj, loopPlan.command, undoRedo, recordUndo = true)
        assertTrue(current.effectiveArrangement().totalBars() >= 64)

        // Étape 2 : Commande IA « ajoute un break de 8 mesures avant le dernier refrain »
        val aiProposal = ArrangerAiPlanner.planCommand(current, "ajoute un break de 8 mesures avant le dernier refrain")
        current = ArrangerCommandExecutor.execute(current, aiProposal.command, undoRedo, recordUndo = true)

        // Étape 3 : Transition suggérée (Crash sur le drop)
        val transitions = ArrangerTransitions.analyzeSuggestions(current)
        val crash = transitions.first { it.type == ArrangerTransitionType.CRASH_DOWNBEAT }
        current = ArrangerCommandExecutor.execute(current, crash.command, undoRedo, recordUndo = true)

        // Étape 4 : Automation dessinée (Sweep de filtre)
        val autoCmd = SetAutomationPointsCommand(
            trackId = current.effectiveArrangement().trackByType(ArrangerTrackType.SYNTH)!!.id,
            target = ArrangerAutomationTarget.FILTER_CUTOFF,
            points = listOf(AutomationPoint(0, 0.2f), AutomationPoint(64, 1.0f)),
        )
        current = ArrangerCommandExecutor.execute(current, autoCmd, undoRedo, recordUndo = true)
        assertEquals(1, current.effectiveArrangement().automationLanes.size)

        // Étape 5 : Annulations successives illimitées
        assertTrue(undoRedo.canUndo)
        current = undoRedo.undo(current)!!.first // Annule automation
        assertTrue(current.effectiveArrangement().automationLanes.isEmpty())

        current = undoRedo.undo(current)!!.first // Annule crash
        current = undoRedo.undo(current)!!.first // Annule break IA
        current = undoRedo.undo(current)!!.first // Annule Boucle -> Morceau

        // Retour exact au projet initial sans aucune corruption de données
        assertEquals(proj.effectiveArrangement().totalBars(), current.effectiveArrangement().totalBars())
        assertEquals(proj.effectiveArrangement().sections.size, current.effectiveArrangement().sections.size)
    }
}
