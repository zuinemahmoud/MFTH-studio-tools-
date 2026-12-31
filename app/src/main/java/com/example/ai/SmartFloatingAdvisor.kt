package com.example.ai

import com.example.ui.StudioDestination

/**
 * Types d'actions déclenchables directement depuis le bouton flottant intelligent.
 */
enum class SmartActionType {
    STABILIZE_AUDIO,
    UNMUTE_ALL,
    CLEAR_PERF_FX,
    OPEN_AI_SHEET,
    HUMANIZE,
    VARIATION,
    CAPTURE_SCENE,
    BASS_FOLLOW_DRUMS,
    AUTO_MIX,
    LIVE_DROP,
    RANDOM_STYLE,
    EXPORT_STUDIO,
    OPEN_DIAGNOSTIC,
    QUICK_AI_ACTION,
    AUTO_KIT_LIBRARY,
    SYNC_ALL_32,
}

/**
 * Recommandation contextuelle calculée en temps réel pour le bouton flottant intelligent.
 */
data class SmartRecommendation(
    val id: String,
    val label: String,
    val subtitle: String,
    val actionType: SmartActionType,
    val quickActionId: String? = null,
    val badgeText: String? = null,
    val isAlert: Boolean = false,
)

/**
 * Moteur déterministe (0 latence) qui analyse l'écran courant, la santé audio
 * et l'état du mix pour proposer l'action la plus pertinente en 1 tap.
 */
object SmartFloatingAdvisor {

    fun advise(
        destination: StudioDestination,
        isPlaying: Boolean,
        isRecording: Boolean,
        isAiBusy: Boolean,
        isClipping: Boolean,
        underrunCount: Int,
        cpuLoadPercent: Int,
        hasMutedBuses: Boolean,
        hasActivePerfFx: Boolean,
        hasPendingAiPlan: Boolean,
        controlMode: AiControlMode = AiControlMode.ASSISTED,
    ): SmartRecommendation {
        // Priorité 1 : santé audio critique (saturation, coupures ou surcharge DSP) — actif même en Manuel
        if (isClipping || underrunCount >= 3 || cpuLoadPercent >= 80) {
            val detail = when {
                isClipping -> "Saturation master détectée"
                underrunCount >= 3 -> "$underrunCount xruns détectés"
                else -> "Charge DSP élevée ($cpuLoadPercent%)"
            }
            return SmartRecommendation(
                id = "alert_stabilize",
                label = "Stabiliser audio",
                subtitle = detail,
                actionType = SmartActionType.STABILIZE_AUDIO,
                badgeText = "!",
                isAlert = true,
            )
        }

        // Priorité 2 : plan IA prêt à valider ou génération en cours
        if (hasPendingAiPlan) {
            return SmartRecommendation(
                id = "ai_plan_ready",
                label = "Plan IA prêt · Voir",
                subtitle = "Aperçu et application en 1 tap",
                actionType = SmartActionType.OPEN_AI_SHEET,
                badgeText = "IA",
            )
        }

        if (isAiBusy) {
            return SmartRecommendation(
                id = "ai_busy",
                label = "IA en cours…",
                subtitle = "Suivre la génération en direct",
                actionType = SmartActionType.OPEN_AI_SHEET,
                badgeText = "IA",
            )
        }

        // Priorité 3 : état live inattendu pendant la lecture
        if (hasMutedBuses && isPlaying) {
            return SmartRecommendation(
                id = "unmute_live",
                label = "Bus muet · Démuter",
                subtitle = "Réactive immédiatement les pistes muettes",
                actionType = SmartActionType.UNMUTE_ALL,
                badgeText = "M",
                isAlert = true,
            )
        }

        if (hasActivePerfFx && destination != StudioDestination.LIVE) {
            return SmartRecommendation(
                id = "clear_perf_fx",
                label = "Perf FX actif · Couper",
                subtitle = "Désactive l'effet Live sur le master",
                actionType = SmartActionType.CLEAR_PERF_FX,
                badgeText = "FX",
            )
        }

        // Mode Manuel : n'impose aucune relance IA, garde des raccourcis studio purement manuels
        if (controlMode == AiControlMode.MANUAL) {
            return when (destination) {
                StudioDestination.MIXER_FX -> SmartRecommendation(
                    id = "manual_automix",
                    label = "Auto-Mix 4 bus",
                    subtitle = "Mode Manuel · équilibrage direct",
                    actionType = SmartActionType.AUTO_MIX,
                    badgeText = if (isRecording) "REC" else null,
                )
                StudioDestination.LIVE -> SmartRecommendation(
                    id = "manual_scene",
                    label = "Capturer scène",
                    subtitle = "Mode Manuel · sauvegarde slot libre",
                    actionType = SmartActionType.CAPTURE_SCENE,
                    badgeText = if (isRecording) "REC" else null,
                )
                else -> SmartRecommendation(
                    id = "manual_humanize",
                    label = "Humaniser groove",
                    subtitle = "Mode Manuel · contrôle 100% direct",
                    actionType = SmartActionType.HUMANIZE,
                    badgeText = if (isRecording) "REC" else null,
                )
            }
        }

        val recBadge = when {
            isRecording -> "REC"
            controlMode == AiControlMode.AUTOMATIC -> "AUTO"
            else -> null
        }

        // Priorité 4 : recommandation contextuelle par écran
        return when (destination) {
            StudioDestination.PADS -> if (isPlaying) {
                SmartRecommendation(
                    id = "pads_humanize",
                    label = "Humaniser groove",
                    subtitle = "Micro-vélocités et swing naturel",
                    actionType = SmartActionType.HUMANIZE,
                    badgeText = recBadge,
                )
            } else {
                SmartRecommendation(
                    id = "pads_ai_groove",
                    label = "Groove + dense (IA)",
                    subtitle = "Enrichit kick, caisse claire et hats",
                    actionType = SmartActionType.QUICK_AI_ACTION,
                    quickActionId = "rhythm_dense",
                    badgeText = recBadge ?: "IA",
                )
            }

            StudioDestination.SEQUENCER -> SmartRecommendation(
                id = "seq_humanize",
                label = "Humaniser groove",
                subtitle = "Ajoute des variations subtiles aux pas",
                actionType = SmartActionType.HUMANIZE,
                badgeText = recBadge,
            )

            StudioDestination.CREATE -> SmartRecommendation(
                id = "create_random",
                label = "Style surprise",
                subtitle = "Génère un nouveau kit et groove complet",
                actionType = SmartActionType.RANDOM_STYLE,
                badgeText = recBadge,
            )

            StudioDestination.BASS -> SmartRecommendation(
                id = "bass_follow",
                label = "Caler basse / kick",
                subtitle = "Synchronise la basse sur la grosse caisse",
                actionType = SmartActionType.BASS_FOLLOW_DRUMS,
                badgeText = recBadge,
            )

            StudioDestination.SYNTH -> SmartRecommendation(
                id = "synth_hijaz",
                label = "Mélodie Hijaz (IA)",
                subtitle = "Génère un motif pluck hypnotique",
                actionType = SmartActionType.QUICK_AI_ACTION,
                quickActionId = "melody_hijaz",
                badgeText = recBadge ?: "IA",
            )

            StudioDestination.MIXER_FX -> SmartRecommendation(
                id = "mixer_automix",
                label = "Auto-Mix 4 bus",
                subtitle = "Équilibre instantanément les niveaux",
                actionType = SmartActionType.AUTO_MIX,
                badgeText = recBadge,
            )

            StudioDestination.LIVE -> if (isPlaying) {
                SmartRecommendation(
                    id = "live_capture",
                    label = "Capturer scène",
                    subtitle = "Sauvegarde l'état live dans le slot libre",
                    actionType = SmartActionType.CAPTURE_SCENE,
                    badgeText = recBadge,
                )
            } else {
                SmartRecommendation(
                    id = "live_drop",
                    label = "Drop + instantané",
                    subtitle = "Boost énergie batterie, basse & filtre",
                    actionType = SmartActionType.LIVE_DROP,
                    badgeText = recBadge,
                )
            }

            StudioDestination.LIBRARY -> SmartRecommendation(
                id = "lib_auto_kit",
                label = "Auto-Kit 16 Pads",
                subtitle = "Remplit automatiquement les 16 pads avec ta bibliothèque",
                actionType = SmartActionType.AUTO_KIT_LIBRARY,
                badgeText = recBadge ?: "KIT",
            )

            StudioDestination.AI -> SmartRecommendation(
                id = "ai_remix",
                label = "Remix surprise (IA)",
                subtitle = "Réinvente le morceau en 1 tap",
                actionType = SmartActionType.QUICK_AI_ACTION,
                quickActionId = "live_remix",
                badgeText = recBadge ?: "IA",
            )

            StudioDestination.PATTERNS -> SmartRecommendation(
                id = "patterns_capture",
                label = "Capturer scène Live",
                subtitle = "Figer ce pattern dans une scène",
                actionType = SmartActionType.CAPTURE_SCENE,
                badgeText = recBadge,
            )

            StudioDestination.EXPORT_MIDI -> SmartRecommendation(
                id = "export_automix",
                label = "Auto-Mix avant export",
                subtitle = "Équilibre les bus avant rendu WAV/MIDI",
                actionType = SmartActionType.AUTO_MIX,
                badgeText = recBadge,
            )

            StudioDestination.DIAGNOSTIC -> SmartRecommendation(
                id = "diag_stabilize",
                label = "Optimiser audio",
                subtitle = "Nettoie xruns et stabilise la latence",
                actionType = SmartActionType.STABILIZE_AUDIO,
                badgeText = recBadge,
            )
        }
    }
}
