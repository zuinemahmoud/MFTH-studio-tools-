package com.example.arranger

import com.example.sequencer.ProjectState
import java.util.Locale
import java.util.UUID

data class AiArrangementProposal(
    val userQuery: String,
    val summary: String,
    val details: List<String>,
    val originalArrangement: ArrangementState,
    val plannedArrangement: ArrangementState,
    val command: ArrangerCommand,
)

object ArrangerAiPlanner {

    /**
     * Analyse en langage naturel (français ou anglais) une commande utilisateur d'arrangement,
     * calcule le nouvel arrangement correspondant et prépare un diff précis avec commande annulable.
     */
    fun planCommand(project: ProjectState, rawQuery: String): AiArrangementProposal {
        val query = rawQuery.trim().lowercase(Locale.FRENCH)
        val origArr = project.effectiveArrangement()

        // 1. Structure / Templates
        if (query.contains("pop") && (query.contains("structure") || query.contains("morceau") || query.contains("modèle"))) {
            val template = ArrangerStructureTemplates.POP_TEMPLATE
            val planned = ArrangerStructureTemplates.buildArrangementFromTemplate(
                template,
                origArr,
                project.activePatternId,
                project.patterns,
            )
            val cmd = ApplyStructureTemplateCommand(template)
            return AiArrangementProposal(
                userQuery = rawQuery,
                summary = "Application de la structure Pop (${template.totalBars} mesures)",
                details = listOf(
                    "Création de 10 sections : Intro, Couplets, Montées, Refrains, Pont et Outro",
                    "Distribution intelligente des patterns sur les pistes Batterie, Basse et Synthé",
                ),
                originalArrangement = origArr,
                plannedArrangement = planned,
                command = cmd,
            )
        }

        if (query.contains("house") && (query.contains("structure") || query.contains("morceau") || query.contains("modèle"))) {
            val template = ArrangerStructureTemplates.DEEP_HOUSE_TEMPLATE
            val planned = ArrangerStructureTemplates.buildArrangementFromTemplate(
                template,
                origArr,
                project.activePatternId,
                project.patterns,
            )
            val cmd = ApplyStructureTemplateCommand(template)
            return AiArrangementProposal(
                userQuery = rawQuery,
                summary = "Application de la structure Deep House (${template.totalBars} mesures)",
                details = listOf(
                    "Progression en 7 sections avec build-ups de 8 mesures et double Drop de 16 mesures",
                    "Arrangement progressif calé sur le tempo house",
                ),
                originalArrangement = origArr,
                plannedArrangement = planned,
                command = cmd,
            )
        }

        if ((query.contains("garage") || query.contains("2-step")) && (query.contains("structure") || query.contains("morceau"))) {
            val template = ArrangerStructureTemplates.UK_GARAGE_TEMPLATE
            val planned = ArrangerStructureTemplates.buildArrangementFromTemplate(
                template,
                origArr,
                project.activePatternId,
                project.patterns,
            )
            val cmd = ApplyStructureTemplateCommand(template)
            return AiArrangementProposal(
                userQuery = rawQuery,
                summary = "Application de la structure UK Garage (${template.totalBars} mesures)",
                details = listOf(
                    "Structure 2-step syncopée en 7 sections (76 mesures)",
                    "Alternance de drops percutants et breaks aérés",
                ),
                originalArrangement = origArr,
                plannedArrangement = planned,
                command = cmd,
            )
        }

        if (query.contains("lounge") || query.contains("chill")) {
            val template = ArrangerStructureTemplates.LOUNGE_TEMPLATE
            val planned = ArrangerStructureTemplates.buildArrangementFromTemplate(
                template,
                origArr,
                project.activePatternId,
                project.patterns,
            )
            val cmd = ApplyStructureTemplateCommand(template)
            return AiArrangementProposal(
                userQuery = rawQuery,
                summary = "Application de la structure Lounge / Chill (${template.totalBars} mesures)",
                details = listOf(
                    "Structure feutrée de 5 sections contemplatives",
                    "Entrées douces des instruments et pont atmosphérique",
                ),
                originalArrangement = origArr,
                plannedArrangement = planned,
                command = cmd,
            )
        }

        // 2. « Boucle → Morceau »
        if (query.contains("boucle") && (query.contains("morceau") || query.contains("construis") || query.contains("transforme"))) {
            val proposal = LoopToSongPlanner.planFromCurrentLoop(project)
            return AiArrangementProposal(
                userQuery = rawQuery,
                summary = proposal.summary,
                details = listOf(
                    "Génération d'un morceau structuré complet à partir de votre boucle active",
                    "Progression d'énergie avec entrée et sortie calculée des instruments par section",
                ),
                originalArrangement = origArr,
                plannedArrangement = proposal.plannedArrangement,
                command = proposal.command,
            )
        }

        // 3. Couper / Retirer un instrument dans une section (ex. « enlève la basse dans le couplet 2 », « coupe la batterie dans le pont »)
        val isMuteRequest = query.contains("enlève") || query.contains("coupe") || query.contains("retire") || query.contains("supprime") || query.contains("mute")
        if (isMuteRequest) {
            val targetTrackType = when {
                query.contains("basse") || query.contains("bass") -> ArrangerTrackType.BASS
                query.contains("batterie") || query.contains("drum") -> ArrangerTrackType.DRUMS
                query.contains("synth") || query.contains("mélodie") -> ArrangerTrackType.SYNTH
                query.contains("voix") || query.contains("vocal") || query.contains("audio") -> ArrangerTrackType.VOCAL_AUDIO
                query.contains("fx") -> ArrangerTrackType.FX
                else -> null
            }

            if (targetTrackType != null) {
                val targetSec = findTargetSection(origArr.sections, query)
                if (targetSec != null) {
                    val trackId = origArr.trackByType(targetTrackType)?.id ?: targetTrackType.id
                    val nextMuted = targetSec.mutedTrackIds + trackId
                    val nextSections = origArr.sections.map {
                        if (it.id == targetSec.id) it.copy(mutedTrackIds = nextMuted) else it
                    }
                    val planned = origArr.copy(sections = nextSections, updatedAtMs = System.currentTimeMillis())
                    val cmd = object : ArrangerCommand {
                        override val label: String = "Couper ${targetTrackType.label} dans ${targetSec.name}"
                        override fun apply(p: ProjectState): ProjectState =
                            p.copy(arrangement = planned, updatedAtMs = System.currentTimeMillis())
                    }
                    return AiArrangementProposal(
                        userQuery = rawQuery,
                        summary = "Piste ${targetTrackType.label} coupée dans « ${targetSec.name} »",
                        details = listOf(
                            "La section « ${targetSec.name} » (mes. ${targetSec.startBar + 1}–${targetSec.endBar}) jouera sans ${targetTrackType.label.lowercase(Locale.FRENCH)}",
                            "Toutes les autres sections conservent leur instrumentation intacte",
                        ),
                        originalArrangement = origArr,
                        plannedArrangement = planned,
                        command = cmd,
                    )
                }
            }
        }

        // 4. Allonger / Doubler une section (ex. « allonge le refrain à 16 mesures », « double la montée »)
        val isDoubleRequest = query.contains("double")
        if (isDoubleRequest) {
            val targetSec = findTargetSection(origArr.sections, query)
            if (targetSec != null) {
                val planned = ArrangerEditor.resizeSectionWithContent(origArr, targetSec.id, targetSec.lengthBars * 2)
                val cmd = DoubleSectionCommand(targetSec.id)
                return AiArrangementProposal(
                    userQuery = rawQuery,
                    summary = "Section « ${targetSec.name} » doublée (${targetSec.lengthBars * 2} mesures)",
                    details = listOf(
                        "La section passe de ${targetSec.lengthBars} à ${targetSec.lengthBars * 2} mesures",
                        "Les blocs internes sont répétés et les sections suivantes décalées sans perte",
                    ),
                    originalArrangement = origArr,
                    plannedArrangement = planned,
                    command = cmd,
                )
            }
        }

        val extractBars = Regex("""(\d{1,3})\s*(?:mesure|mesures|bars|bar)""").find(query)?.groupValues?.get(1)?.toIntOrNull()
        if (extractBars != null && (query.contains("allonge") || query.contains("passe") || query.contains("met"))) {
            val targetSec = findTargetSection(origArr.sections, query)
            if (targetSec != null) {
                val planned = ArrangerEditor.resizeSectionWithContent(origArr, targetSec.id, extractBars)
                val cmd = SetSectionLengthBarsCommand(targetSec.id, extractBars)
                return AiArrangementProposal(
                    userQuery = rawQuery,
                    summary = "Section « ${targetSec.name} » passée à $extractBars mesures",
                    details = listOf(
                        "Ajustement précis de la section à $extractBars mesures",
                        "Décalage automatique de la suite du morceau",
                    ),
                    originalArrangement = origArr,
                    plannedArrangement = planned,
                    command = cmd,
                )
            }
        }

        // 5. Insertion de break / montée / section (ex. « ajoute un break de 8 mesures avant le dernier refrain »)
        val isAddSection = query.contains("ajoute") || query.contains("insère") || query.contains("crée")
        if (isAddSection && (query.contains("break") || query.contains("montée") || query.contains("pont") || query.contains("intro") || query.contains("section"))) {
            val countBars = extractBars ?: 8
            val secType = when {
                query.contains("break") -> ArrangerSectionType.BREAK
                query.contains("montée") || query.contains("build") -> ArrangerSectionType.BUILD
                query.contains("pont") || query.contains("bridge") -> ArrangerSectionType.BRIDGE
                query.contains("intro") -> ArrangerSectionType.INTRO
                query.contains("refrain") || query.contains("drop") -> ArrangerSectionType.CHORUS
                else -> ArrangerSectionType.VERSE
            }

            // Détection de position (« avant le dernier refrain », « après le couplet 1 », etc.)
            val insertBar = determineInsertionBar(origArr.sections, query, defaultBar = origArr.totalBars(minimumBars = 1))

            val shifted = ArrangerEditor.insertBars(origArr, insertBar, countBars)
            val newSec = ArrangerSection(
                id = UUID.randomUUID().toString(),
                name = "${secType.label} (IA)",
                type = secType,
                startBar = insertBar,
                lengthBars = countBars,
            )
            val planned = shifted.copy(
                sections = (shifted.sections + newSec).sortedBy { it.startBar },
                updatedAtMs = System.currentTimeMillis(),
            )
            val cmd = object : ArrangerCommand {
                override val label: String = "Ajouter ${secType.label} ($countBars mes.)"
                override fun apply(p: ProjectState): ProjectState =
                    p.copy(arrangement = planned, updatedAtMs = System.currentTimeMillis())
            }

            return AiArrangementProposal(
                userQuery = rawQuery,
                summary = "Section « ${secType.label} » ($countBars mesures) insérée à la mesure ${insertBar + 1}",
                details = listOf(
                    "Insertion de $countBars mesures à l'emplacement demandé",
                    "Décalage de toutes les sections et blocs suivants sans altérer les sons existants",
                ),
                originalArrangement = origArr,
                plannedArrangement = planned,
                command = cmd,
            )
        }

        // 6. Transitions (« ajoute un fill de batterie avant le refrain », « ajoute un crash »)
        if (query.contains("fill")) {
            val suggestions = ArrangerTransitions.analyzeSuggestions(project)
            val fill = suggestions.firstOrNull { it.type == ArrangerTransitionType.DRUM_FILL }
            if (fill != null) {
                val planned = fill.command.apply(project).effectiveArrangement()
                return AiArrangementProposal(
                    userQuery = rawQuery,
                    summary = fill.title,
                    details = listOf(fill.description, "Calé à l'échantillon près sur le moteur audio natif"),
                    originalArrangement = origArr,
                    plannedArrangement = planned,
                    command = fill.command,
                )
            }
        }

        if (query.contains("crash") || query.contains("impact")) {
            val suggestions = ArrangerTransitions.analyzeSuggestions(project)
            val crash = suggestions.firstOrNull { it.type == ArrangerTransitionType.CRASH_DOWNBEAT }
            if (crash != null) {
                val planned = crash.command.apply(project).effectiveArrangement()
                return AiArrangementProposal(
                    userQuery = rawQuery,
                    summary = crash.title,
                    details = listOf(crash.description, "Déclenchement direct sur le temps fort"),
                    originalArrangement = origArr,
                    plannedArrangement = planned,
                    command = crash.command,
                )
            }
        }

        // 7. Proposition par défaut intelligente (Aide / Guide d'arrangement)
        val defaultTemplate = ArrangerStructureTemplates.POP_TEMPLATE
        val planned = ArrangerStructureTemplates.buildArrangementFromTemplate(
            defaultTemplate,
            origArr,
            project.activePatternId,
            project.patterns,
        )
        val cmd = ApplyStructureTemplateCommand(defaultTemplate)
        return AiArrangementProposal(
            userQuery = rawQuery,
            summary = "Optimisation de structure globale (${defaultTemplate.id.label})",
            details = listOf(
                "Commande comprise comme une demande d'agencement complet du morceau",
                "Application d'une structure Pop équilibrée avec transitions et pont mélodique",
            ),
            originalArrangement = origArr,
            plannedArrangement = planned,
            command = cmd,
        )
    }

    private fun findTargetSection(sections: List<ArrangerSection>, query: String): ArrangerSection? {
        val sorted = sections.sortedBy { it.startBar }
        if (sorted.isEmpty()) return null

        val isLast = query.contains("dernier") || query.contains("dernière") || query.contains("last")
        val isFirst = query.contains("premier") || query.contains("première") || query.contains("first") || query.contains("1")
        val isSecond = query.contains("deuxième") || query.contains("2")

        val candidates = when {
            query.contains("refrain") || query.contains("drop") || query.contains("chorus") ->
                sorted.filter { it.type == ArrangerSectionType.CHORUS }
            query.contains("couplet") || query.contains("verse") ->
                sorted.filter { it.type == ArrangerSectionType.VERSE }
            query.contains("montée") || query.contains("build") ->
                sorted.filter { it.type == ArrangerSectionType.BUILD }
            query.contains("break") ->
                sorted.filter { it.type == ArrangerSectionType.BREAK }
            query.contains("pont") || query.contains("bridge") ->
                sorted.filter { it.type == ArrangerSectionType.BRIDGE }
            query.contains("intro") ->
                sorted.filter { it.type == ArrangerSectionType.INTRO }
            query.contains("outro") ->
                sorted.filter { it.type == ArrangerSectionType.OUTRO }
            else -> sorted
        }

        if (candidates.isEmpty()) return sorted.firstOrNull()

        return when {
            isLast -> candidates.last()
            isFirst -> candidates.first()
            isSecond && candidates.size > 1 -> candidates[1]
            else -> candidates.first()
        }
    }

    private fun determineInsertionBar(
        sections: List<ArrangerSection>,
        query: String,
        defaultBar: Int,
    ): Int {
        val sorted = sections.sortedBy { it.startBar }
        if (sorted.isEmpty()) return 0

        val isBefore = query.contains("avant") || query.contains("before")
        val isAfter = query.contains("après") || query.contains("after")

        val targetSec = findTargetSection(sections, query)
        if (targetSec != null) {
            return if (isBefore) {
                targetSec.startBar
            } else if (isAfter) {
                targetSec.endBar
            } else {
                targetSec.startBar
            }
        }

        return defaultBar
    }
}
