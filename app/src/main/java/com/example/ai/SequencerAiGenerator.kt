package com.example.ai

import com.example.sequencer.DrumKitType
import com.example.sequencer.PadParams
import com.example.sequencer.PatternData
import com.example.sequencer.ProjectState
import com.example.sequencer.StepData
import com.example.sequencer.TOTAL_PADS
import kotlin.random.Random

/**
 * Type de variation / fill généré par l'IA directement depuis le séquenceur.
 */
enum class SeqAiMode(val id: String, val label: String, val subtitle: String) {
    VARIATION("variation", "Variation", "Évolution subtile qui garde le groove de base"),
    FILL("fill", "Fill fin", "Transition dynamique sur les 4 derniers pas"),
    ROLLS("rolls", "Roulements", "Ghosts, ratchets et vélocités expressives"),
    SYNCOPATE("syncopate", "Syncope", "Déplacements rythmiques et contretemps"),
    REBUILD("rebuild", "Réinventer", "Nouveau motif complet sur les pistes ciblées"),
}

/**
 * Portée d'application de la génération IA dans le séquenceur.
 */
enum class SeqAiScope(val id: String, val label: String) {
    ACTIVE_TRACKS("active", "Pistes actives"),
    SELECTED_TRACK("selected", "Piste sélectionnée"),
}

/**
 * Intensité des modifications appliquées au pattern.
 */
enum class SeqAiIntensity(val id: String, val label: String, val factor: Float) {
    SUBTLE("subtle", "Subtile", 0.32f),
    BALANCED("balanced", "Équilibrée", 0.58f),
    INTENSE("intense", "Intense", 0.88f),
}

data class ScopedApplyResult(
    val project: ProjectState,
    val appliedChanges: Int,
)

/**
 * Moteur de prompts ciblés, filtrage strict par pistes actives et secours local instantané
 * pour le générateur IA en direct du séquenceur.
 */
object SequencerAiGenerator {

    /** Retourne les indices de pistes qui possèdent au moins un pas actif dans la longueur courante. */
    fun activeTrackIndices(pattern: PatternData, pads: List<PadParams>): List<Int> {
        val unmutedWithSteps = pattern.tracks
            .filter { trk ->
                val pad = pads.getOrNull(trk.padIndex)
                val isMuted = pad?.muted == true
                !isMuted && trk.steps.any { it.index < trk.safeLength && it.active }
            }
            .map { it.padIndex }
            .sorted()
        if (unmutedWithSteps.isNotEmpty()) return unmutedWithSteps

        return pattern.tracks
            .filter { trk -> trk.steps.any { it.index < trk.safeLength && it.active } }
            .map { it.padIndex }
            .sorted()
    }

    /** Détermine les pistes ciblées selon la portée choisie (avec fallback sûr si pattern vide). */
    fun resolveTargetPads(
        pattern: PatternData,
        pads: List<PadParams>,
        scope: SeqAiScope,
        selectedPadIndex: Int,
    ): List<Int> {
        val safeSelected = selectedPadIndex.coerceIn(0, TOTAL_PADS - 1)
        if (scope == SeqAiScope.SELECTED_TRACK) return listOf(safeSelected)
        val actives = activeTrackIndices(pattern, pads)
        if (actives.isNotEmpty()) return actives
        // Pattern totalement vide : amorce un trio rythmique de base + la piste sélectionnée
        return listOf(0, 1, 2, safeSelected).distinct().sorted()
    }

    /** Construit un prompt concis et structuré pour Gemini / LLM configuré (mode GROOVE_FAST). */
    fun buildPrompt(
        pattern: PatternData,
        pads: List<PadParams>,
        targetPadIndices: List<Int>,
        mode: SeqAiMode,
        intensity: SeqAiIntensity,
        bpm: Int,
        swingPercent: Int,
        kitType: DrumKitType,
    ): String {
        val modeInstruction = when (mode) {
            SeqAiMode.VARIATION ->
                "Crée une variation live vivante en conservant la structure principale (ajoute quelques ghost notes et variations de vélocité, modifie peu de temps forts)."
            SeqAiMode.FILL ->
                "Crée un fill de transition dynamique sur les 4 derniers pas (pas ${((pattern.safeLength - 4).coerceAtLeast(0))} à ${pattern.safeLength - 1}) avec montée en vélocité ; ne touche pas au début de la boucle."
            SeqAiMode.ROLLS ->
                "Ajoute des roulements expressifs, contretemps et ghost notes légères (vélocité 0.35 à 0.65) pour dynamiser le groove."
            SeqAiMode.SYNCOPATE ->
                "Déplace et syncope certains coups vers des contretemps entraînants tout en gardant un groove solide."
            SeqAiMode.REBUILD ->
                "Réécris un nouveau pattern complet, créatif et dansant sur les pistes ciblées."
        }

        val trackSummary = targetPadIndices.joinToString("; ") { padIdx ->
            val padName = pads.getOrNull(padIdx)?.shortName ?: "P${padIdx + 1}"
            val trk = pattern.track(padIdx)
            val activeSteps = trk.steps
                .filter { it.index < trk.safeLength && it.active }
                .joinToString(",") { it.index.toString() }
                .ifEmpty { "aucun" }
            "pad_index=$padIdx ($padName, len=${trk.safeLength}, actifs=[$activeSteps])"
        }

        return buildString {
            append(modeInstruction)
            append(" Intensité : ${intensity.label}.")
            append(" Contexte : $bpm BPM, swing $swingPercent%, kit ${kitType.id}, ")
            append("signature ${pattern.timeSignature.displayLabel()}, longueur ${pattern.safeLength} pas.")
            append(" Pistes autorisées UNIQUEMENT : $trackSummary.")
            append(" RÈGLE STRICTE : renvoie UNIQUEMENT des actions ")
            if (mode == SeqAiMode.REBUILD) {
                append("clear_track et set_drum_step (pad_index, step_index 0-based, active, velocity 0.1..1.0)")
            } else {
                append("set_drum_step (pad_index, step_index 0-based, active, velocity 0.1..1.0)")
            }
            append(" sur ces pad_index autorisés. Ne modifie ni tempo, ni kit, ni basse, ni synthé, ni mixeur.")
        }
    }

    /**
     * Filtre strictement les actions IA pour n'appliquer que les modifications de pas
     * sur les pistes ciblées et dans la longueur de chaque piste.
     */
    fun applyScopedAiActions(
        project: ProjectState,
        actions: List<AiAction>,
        targetPadIndices: Set<Int>,
        allowClearTrack: Boolean,
    ): ScopedApplyResult {
        val pattern = project.activePattern ?: return ScopedApplyResult(project, 0)
        val filtered = actions.filter { action ->
            when (action) {
                is AiAction.SetDrumStep -> {
                    if (action.padIndex !in targetPadIndices) return@filter false
                    val trk = pattern.track(action.padIndex)
                    action.stepIndex in 0 until trk.safeLength
                }
                is AiAction.ClearTrack -> allowClearTrack && action.padIndex in targetPadIndices
                else -> false
            }
        }
        if (filtered.isEmpty()) return ScopedApplyResult(project, 0)
        val updated = AiActionValidator.applyActions(project, filtered)
        val count = filtered.count { it is AiAction.SetDrumStep }
            .takeIf { it > 0 } ?: filtered.size
        return ScopedApplyResult(updated, count)
    }

    /**
     * Fallback local musical instantané utilisé uniquement si l'IA distante est indisponible
     * ou ne renvoie aucune action de pas exploitable sur les pistes ciblées.
     */
    fun applyLocalFallbackVariation(
        project: ProjectState,
        targetPadIndices: List<Int>,
        mode: SeqAiMode,
        intensity: SeqAiIntensity,
        seed: Long = System.nanoTime(),
    ): ScopedApplyResult {
        val pattern = project.activePattern ?: return ScopedApplyResult(project, 0)
        if (targetPadIndices.isEmpty()) return ScopedApplyResult(project, 0)
        val rng = Random(seed)
        val targetSet = targetPadIndices.toSet()
        var changes = 0

        val updatedTracks = pattern.tracks.map { trk ->
            if (trk.padIndex !in targetSet) return@map trk
            val steps = trk.steps.toMutableList()
            val len = minOf(trk.safeLength, steps.size)
            if (len <= 0) return@map trk
            val role = trk.padIndex % 8 // 0=Kick, 1=Snare, 2=CH, 3=OH, 4+=Perc/Clap/Tom

            when (mode) {
                SeqAiMode.FILL -> {
                    val fillWindow = if (len >= 8) 4 else (len / 2).coerceAtLeast(1)
                    val start = (len - fillWindow).coerceAtLeast(0)
                    for (s in start until len) {
                        val prog = (s - start + 1).toFloat() / fillWindow.toFloat()
                        val density = when (role) {
                            0 -> if (intensity == SeqAiIntensity.INTENSE) 0.55f else 0.25f
                            1 -> 0.55f + intensity.factor * 0.40f
                            2 -> 0.65f + intensity.factor * 0.30f
                            else -> 0.35f + intensity.factor * 0.45f
                        }
                        if (rng.nextFloat() < density) {
                            val vel = (0.48f + prog * 0.48f).coerceIn(0.35f, 1f)
                            val ratchet = when {
                                role == 2 && s >= len - 2 && intensity != SeqAiIntensity.SUBTLE -> if (rng.nextBoolean()) 2 else 3
                                role == 1 && s == len - 1 && intensity == SeqAiIntensity.INTENSE -> 2
                                else -> 1
                            }
                            steps[s] = steps[s].copy(
                                active = true,
                                velocity = vel,
                                ratchet = ratchet,
                                probability = 1f,
                            )
                            changes++
                        }
                    }
                }
                SeqAiMode.ROLLS -> {
                    for (s in 0 until len) {
                        val cur = steps[s]
                        if (!cur.active && s % 2 == 1 && rng.nextFloat() < intensity.factor * 0.65f) {
                            steps[s] = cur.copy(
                                active = true,
                                velocity = (0.34f + rng.nextFloat() * 0.32f).coerceIn(0.25f, 0.72f),
                                ratchet = if (role == 2 && s >= len - 4 && rng.nextFloat() < 0.5f) 2 else 1,
                                microOffset = (rng.nextFloat() - 0.5f) * 0.14f,
                            )
                            changes++
                        } else if (cur.active && role in setOf(1, 2) && s >= len - 4 && rng.nextFloat() < intensity.factor) {
                            steps[s] = cur.copy(
                                ratchet = if (intensity == SeqAiIntensity.INTENSE) 3 else 2,
                                velocity = (cur.velocity + 0.08f).coerceIn(0.4f, 1f),
                            )
                            changes++
                        }
                    }
                }
                SeqAiMode.SYNCOPATE -> {
                    val shiftProb = intensity.factor * 0.5f
                    val copy = steps.toList()
                    for (s in 0 until len) {
                        val isOffbeat = s % 2 == 1
                        if (!isOffbeat && copy[s].active && s > 0 && s + 1 < len && role != 0 && rng.nextFloat() < shiftProb) {
                            val target = if (rng.nextBoolean()) s + 1 else s - 1
                            if (!steps[target].active) {
                                steps[target] = copy[s].copy(
                                    index = target,
                                    active = true,
                                    velocity = (copy[s].velocity * 0.92f).coerceIn(0.45f, 1f),
                                )
                                steps[s] = copy[s].copy(active = false)
                                changes += 2
                            }
                        }
                    }
                    // Assure au moins un accent syncopé si la probabilité n'a rien déplacé
                    if (changes == 0 && len >= 4) {
                        val pick = listOf(1, 3, 6, 11, 14).filter { it < len }.randomOrNull(rng)
                        if (pick != null) {
                            steps[pick] = steps[pick].copy(active = true, velocity = 0.78f, ratchet = 1)
                            changes++
                        }
                    }
                }
                SeqAiMode.VARIATION -> {
                    val mutateProb = intensity.factor * 0.45f
                    for (s in 0 until len) {
                        val cur = steps[s]
                        if (cur.active) {
                            if (s != 0 && rng.nextFloat() < mutateProb * 0.35f) {
                                steps[s] = cur.copy(active = false)
                                changes++
                            } else if (rng.nextFloat() < mutateProb) {
                                val nextVel = (cur.velocity + (rng.nextFloat() - 0.5f) * 0.32f).coerceIn(0.32f, 1f)
                                steps[s] = cur.copy(
                                    velocity = nextVel,
                                    microOffset = (rng.nextFloat() - 0.5f) * 0.12f,
                                )
                                changes++
                            }
                        } else if (rng.nextFloat() < mutateProb * 0.42f) {
                            val ghostVel = if (s % 2 == 1) 0.48f else 0.76f
                            steps[s] = cur.copy(
                                active = true,
                                velocity = (ghostVel + (rng.nextFloat() - 0.5f) * 0.16f).coerceIn(0.3f, 0.96f),
                                ratchet = 1,
                            )
                            changes++
                        }
                    }
                }
                SeqAiMode.REBUILD -> {
                    for (s in 0 until len) {
                        steps[s] = StepData(index = s)
                    }
                    when (role) {
                        0 -> { // Kick
                            val base = listOf(0, 4, 8, 12).filter { it < len }
                            base.forEach { steps[it] = steps[it].copy(active = true, velocity = 0.95f) }
                            val extras = (1 until len).filter { it % 4 != 0 && rng.nextFloat() < intensity.factor * 0.35f }
                            extras.forEach { steps[it] = steps[it].copy(active = true, velocity = 0.78f) }
                        }
                        1 -> { // Snare
                            listOf(4, 12).filter { it < len }.forEach {
                                steps[it] = steps[it].copy(active = true, velocity = 0.92f)
                            }
                            (0 until len).filter { it % 4 != 0 && rng.nextFloat() < intensity.factor * 0.28f }.forEach {
                                steps[it] = steps[it].copy(active = true, velocity = 0.45f)
                            }
                        }
                        2 -> { // Hi-hat
                            val stride = if (intensity == SeqAiIntensity.SUBTLE) 2 else 1
                            for (s in 0 until len step stride) {
                                if (stride == 2 || rng.nextFloat() < 0.78f) {
                                    steps[s] = steps[s].copy(
                                        active = true,
                                        velocity = if (s % 2 == 0) 0.76f else 0.48f,
                                        ratchet = if (s >= len - 2 && intensity == SeqAiIntensity.INTENSE) 2 else 1,
                                    )
                                }
                            }
                        }
                        else -> { // Perc / Clap / Tom
                            val density = 0.18f + intensity.factor * 0.28f
                            for (s in 0 until len) {
                                if (rng.nextFloat() < density) {
                                    steps[s] = steps[s].copy(
                                        active = true,
                                        velocity = (0.52f + rng.nextFloat() * 0.36f).coerceIn(0.4f, 0.95f),
                                    )
                                }
                            }
                        }
                    }
                    changes += steps.count { it.active }
                }
            }
            trk.copy(steps = steps)
        }

        val updatedPattern = pattern.copy(tracks = updatedTracks)
        val updatedProject = project.copy(
            patterns = project.patterns.map { if (it.id == updatedPattern.id) updatedPattern else it },
        )
        return ScopedApplyResult(updatedProject, changes)
    }
}
