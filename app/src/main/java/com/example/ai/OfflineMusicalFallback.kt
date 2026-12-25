package com.example.ai

import com.example.core.params.ParameterRegistry
import com.example.fx.FxType
import com.example.fx.MixerBus
import com.example.instruments.BassPreset
import com.example.instruments.SynthPreset
import com.example.music.MusicalScale
import com.example.sequencer.DrumKitType
import com.example.sequencer.MAX_BPM
import com.example.sequencer.MIN_BPM
import kotlin.math.ceil

/**
 * Compositeur musical 100 % hors ligne & gratuit (mode secours et mode Offline).
 * Fonctionne comme un moteur Suno orienté scores, métriques, bibliothèques et scripts :
 * - Style, ambiance, BPM, gamme, batterie, basse, synthé
 * - Durée cible (ex. 30s, 1 min, 2 min) traduite en structure Song
 * - Profil de mastering (Club, Analog, Lo-Fi, Radio, Neutre)
 * - Sélection intelligente depuis la bibliothèque de samples utilisateur ou les kits génériques
 * - Génère un script lisible + 3 propositions d'évolution en 1 tap.
 */
object OfflineMusicalFallback {

    fun generatePlan(
        prompt: String,
        context: StudioAiContext,
        reason: String? = null,
    ): AiPlanResult {
        val text = prompt.lowercase().trim()
        val actions = mutableListOf<AiAction>()
        val notes = mutableListOf<String>()
        var targetBpm = context.bpm

        // 1. Extraction explicite d'un tempo (ex: "140 bpm", "à 92")
        val bpmMatch = Regex("(\\d{2,3})\\s*bpm").find(text)
            ?: Regex("(?:tempo|vitesse|à)\\s*(\\d{2,3})").find(text)
        if (bpmMatch != null) {
            val bpm = bpmMatch.groupValues[1].toIntOrNull()
            if (bpm != null) {
                targetBpm = bpm.coerceIn(MIN_BPM, MAX_BPM)
                actions.add(AiAction.SetTempo(targetBpm))
                notes.add("tempo $targetBpm BPM")
            }
        } else if (text.contains("plus vite") || text.contains("accél")) {
            targetBpm = (context.bpm + 12).coerceIn(MIN_BPM, MAX_BPM)
            actions.add(AiAction.SetTempo(targetBpm))
            notes.add("tempo +12 BPM")
        } else if (text.contains("plus lent") || text.contains("ralent")) {
            targetBpm = (context.bpm - 12).coerceIn(MIN_BPM, MAX_BPM)
            actions.add(AiAction.SetTempo(targetBpm))
            notes.add("tempo -12 BPM")
        }

        // 2. Durée cible ("30s", "45 sec", "2 min", "1m30")
        val minMatch = Regex("(\\d+)\\s*(?:min|minute|minutes|m)\\b").find(text)
        val secMatch = Regex("(\\d+)\\s*(?:sec|seconde|secondes|s)\\b").find(text)
        val requestedDurationSec: Int? = when {
            minMatch != null -> {
                val mins = minMatch.groupValues[1].toIntOrNull() ?: 1
                val extraSec = secMatch?.groupValues?.get(1)?.toIntOrNull() ?: 0
                (mins * 60 + extraSec).coerceIn(8, 600)
            }
            secMatch != null -> secMatch.groupValues[1].toIntOrNull()?.coerceIn(8, 600)
            else -> null
        }

        // 3. Styles complets
        var chosenStyle = "Groove Studio"
        when {
            text.contains("trap") -> {
                chosenStyle = "Trap 808"
                if (bpmMatch == null) {
                    targetBpm = 140
                    actions.add(AiAction.SetTempo(140))
                }
                actions.add(AiAction.SetKit(DrumKitType.TRAP))
                actions.add(AiAction.SetBassPreset(BassPreset.SUB_808))
                actions.add(AiAction.SetSynthPreset(SynthPreset.PAD))
                actions.add(AiAction.SetScale(context.rootNote, MusicalScale.PHRYGIAN))
                actions.add(AiAction.ClearTrack(0))
                listOf(0, 7, 10).forEach { actions.add(AiAction.SetDrumStep(0, it, true, 0.96f)) }
                actions.add(AiAction.ClearTrack(1))
                listOf(4, 12).forEach { actions.add(AiAction.SetDrumStep(1, it, true, 0.92f)) }
                actions.add(AiAction.ClearTrack(2))
                for (s in 0 until 16) actions.add(AiAction.SetDrumStep(2, s, true, if (s % 2 == 0) 0.78f else 0.52f))
                actions.add(AiAction.SetFxBypass(MixerBus.BASS, FxType.SIDECHAIN, false))
                notes.add("groove Trap (140 BPM, 808 Sub, hi-hats rapides)")
            }
            text.contains("techno") -> {
                chosenStyle = "Techno 4/4"
                if (bpmMatch == null) {
                    targetBpm = 132
                    actions.add(AiAction.SetTempo(132))
                }
                actions.add(AiAction.SetKit(DrumKitType.TECHNO))
                actions.add(AiAction.SetBassPreset(BassPreset.ACID))
                actions.add(AiAction.SetSynthPreset(SynthPreset.LEAD))
                actions.add(AiAction.ClearTrack(0))
                listOf(0, 4, 8, 12).forEach { actions.add(AiAction.SetDrumStep(0, it, true, 0.98f)) }
                actions.add(AiAction.ClearTrack(2))
                listOf(2, 6, 10, 14).forEach { actions.add(AiAction.SetDrumStep(2, it, true, 0.85f)) }
                actions.add(AiAction.SetFxBypass(MixerBus.BASS, FxType.SIDECHAIN, false))
                actions.add(AiAction.SetFxBypass(MixerBus.DRUMS, FxType.COMPRESSOR, false))
                notes.add("groove Techno 4/4 (132 BPM, Acid, sidechain)")
            }
            text.contains("dnb") || text.contains("drum & bass") || text.contains("drum and bass") -> {
                chosenStyle = "Drum & Bass"
                if (bpmMatch == null) {
                    targetBpm = 172
                    actions.add(AiAction.SetTempo(172))
                }
                actions.add(AiAction.SetKit(DrumKitType.TR_909))
                actions.add(AiAction.SetBassPreset(BassPreset.REESE))
                actions.add(AiAction.SetSynthPreset(SynthPreset.PAD))
                actions.add(AiAction.ClearTrack(0))
                listOf(0, 10).forEach { actions.add(AiAction.SetDrumStep(0, it, true, 0.98f)) }
                actions.add(AiAction.ClearTrack(1))
                listOf(4, 12).forEach { actions.add(AiAction.SetDrumStep(1, it, true, 0.95f)) }
                actions.add(AiAction.ClearTrack(2))
                for (s in 0 until 16 step 2) actions.add(AiAction.SetDrumStep(2, s, true, 0.78f))
                actions.add(AiAction.SetBassStep(0, true, 36, accent = true, gateSteps = 3.5f))
                actions.add(AiAction.SetBassStep(8, true, 39, slide = true, gateSteps = 3.0f))
                notes.add("Drum & Bass 172 BPM (Reese & breakbeat)")
            }
            text.contains("afro") -> {
                chosenStyle = "Afrobeat Groove"
                if (bpmMatch == null) {
                    targetBpm = 108
                    actions.add(AiAction.SetTempo(108))
                }
                actions.add(AiAction.SetKit(DrumKitType.TR_808))
                actions.add(AiAction.SetSwing(58))
                actions.add(AiAction.SetBassPreset(BassPreset.FUNK))
                actions.add(AiAction.SetSynthPreset(SynthPreset.PLUCK))
                actions.add(AiAction.SetScale(context.rootNote, MusicalScale.DORIAN))
                actions.add(AiAction.ClearTrack(0))
                listOf(0, 6, 8, 14).forEach { actions.add(AiAction.SetDrumStep(0, it, true, 0.92f)) }
                actions.add(AiAction.ClearTrack(4))
                listOf(3, 7, 11, 15).forEach { actions.add(AiAction.SetDrumStep(4, it, true, 0.80f)) }
                notes.add("groove Afrobeat 108 BPM")
            }
            text.contains("synthwave") || text.contains("retro") || text.contains("80s") -> {
                chosenStyle = "Synthwave 80s"
                if (bpmMatch == null) {
                    targetBpm = 114
                    actions.add(AiAction.SetTempo(114))
                }
                actions.add(AiAction.SetKit(DrumKitType.TR_808))
                actions.add(AiAction.SetBassPreset(BassPreset.PLUCK))
                actions.add(AiAction.SetSynthPreset(SynthPreset.BRASS))
                actions.add(AiAction.ClearTrack(0))
                listOf(0, 4, 8, 12).forEach { actions.add(AiAction.SetDrumStep(0, it, true, 0.96f)) }
                actions.add(AiAction.ClearTrack(1))
                listOf(4, 12).forEach { actions.add(AiAction.SetDrumStep(1, it, true, 0.92f)) }
                for (s in 0 until 16 step 2) {
                    actions.add(AiAction.SetBassStep(s, true, if (s < 8) 36 else 41, velocity = 0.85f))
                }
                actions.add(AiAction.SetFxBypass(MixerBus.SYNTH, FxType.REVERB, false))
                notes.add("Synthwave 80s (114 BPM, Brass & basse arpégée)")
            }
            listOf("maroc", "chaabi", "gnawa", "bayati", "hijaz", "rast", "saba").any { text.contains(it) } -> {
                chosenStyle = "Maroc Maqâm Synth"
                if (bpmMatch == null) {
                    targetBpm = 118
                    actions.add(AiAction.SetTempo(118))
                }
                actions.add(AiAction.SetKit(DrumKitType.MOROCCAN))
                actions.add(AiAction.SetSwing(58))
                val scale = when {
                    text.contains("hijaz") -> MusicalScale.HIJAZ
                    text.contains("rast") -> MusicalScale.RAST
                    text.contains("saba") -> MusicalScale.SABA
                    else -> MusicalScale.BAYATI
                }
                actions.add(AiAction.SetScale(2, scale))
                actions.add(AiAction.SetBassPreset(BassPreset.DEEP_HOUSE))
                actions.add(AiAction.SetSynthPreset(SynthPreset.PLUCK))
                actions.add(AiAction.ClearTrack(0))
                listOf(0, 6, 8, 14).forEach { actions.add(AiAction.SetDrumStep(0, it, true, 0.95f)) }
                actions.add(AiAction.ClearTrack(1))
                listOf(2, 4, 10, 12).forEach { actions.add(AiAction.SetDrumStep(1, it, true, 0.82f)) }
                notes.add("groove Maroc Synth (${scale.label}, swing 58%)")
            }
            text.contains("lo-fi") || text.contains("lofi") || text.contains("chill") -> {
                chosenStyle = "Lo-Fi Chill"
                if (bpmMatch == null) {
                    targetBpm = 88
                    actions.add(AiAction.SetTempo(88))
                }
                actions.add(AiAction.SetKit(DrumKitType.LOFI))
                actions.add(AiAction.SetSwing(62))
                actions.add(AiAction.SetBassPreset(BassPreset.DEEP_HOUSE))
                actions.add(AiAction.SetSynthPreset(SynthPreset.KEYS))
                actions.add(AiAction.SetScale(context.rootNote, MusicalScale.DORIAN))
                actions.add(AiAction.SetFxBypass(MixerBus.SYNTH, FxType.REVERB, false))
                actions.add(AiAction.SetFxBypass(MixerBus.DRUMS, FxType.BITCRUSHER, false))
                notes.add("ambiance Lo-Fi (88 BPM, swing 62%, Keys Dorien)")
            }
            text.contains("acid") || text.contains("house") -> {
                chosenStyle = "Deep / Acid House"
                if (bpmMatch == null) {
                    targetBpm = 126
                    actions.add(AiAction.SetTempo(126))
                }
                actions.add(AiAction.SetKit(DrumKitType.TR_909))
                actions.add(AiAction.SetSwing(56))
                actions.add(AiAction.SetBassPreset(BassPreset.ACID))
                actions.add(AiAction.SetParameter(ParameterRegistry.BASS_RES, 0.82f, "Basse : Résonance"))
                actions.add(AiAction.SetParameter(ParameterRegistry.BASS_DRIVE, 0.62f, "Basse : Drive"))
                listOf(0, 4, 8, 12).forEach { actions.add(AiAction.SetDrumStep(0, it, true, 0.96f)) }
                listOf(0 to 36, 3 to 39, 6 to 36, 10 to 43, 14 to 41).forEach { (step, note) ->
                    actions.add(AiAction.SetBassStep(step, true, note, accent = step % 4 == 0, slide = step == 6 || step == 14))
                }
                actions.add(AiAction.SetFxBypass(MixerBus.BASS, FxType.SIDECHAIN, false))
                notes.add("Acid House 909 (126 BPM, résonance & slide)")
            }
        }

        // 4. Ambiance (Sombre, Épique, Lumineux, Hypnotique)
        var chosenMood = "Équilibrée"
        when {
            text.contains("sombre") || text.contains("dark") -> {
                chosenMood = "Sombre & Tendue"
                actions.add(AiAction.SetScale(context.rootNote, MusicalScale.PHRYGIAN))
                actions.add(AiAction.SetParameter(ParameterRegistry.SYNTH_CUTOFF, 0.36f, "Synthé : Filtre"))
                notes.add("ambiance sombre (Phrygien)")
            }
            text.contains("épique") || text.contains("epique") || text.contains("ciné") -> {
                chosenMood = "Épique & Ample"
                actions.add(AiAction.SetSynthPreset(SynthPreset.BRASS))
                actions.add(AiAction.SetFxBypass(MixerBus.SYNTH, FxType.REVERB, false))
                notes.add("ambiance épique (Brass & Reverb)")
            }
            text.contains("lumin") || text.contains("joy") || text.contains("solaire") -> {
                chosenMood = "Lumineuse"
                actions.add(AiAction.SetScale(context.rootNote, MusicalScale.MAJOR))
                actions.add(AiAction.SetParameter(ParameterRegistry.SYNTH_CUTOFF, 0.78f, "Synthé : Filtre"))
                notes.add("ambiance lumineuse (Majeur)")
            }
            text.contains("hypno") -> {
                chosenMood = "Hypnotique"
                actions.add(AiAction.SetFxBypass(MixerBus.SYNTH, FxType.DELAY, false))
                notes.add("ambiance hypnotique (Delay)")
            }
        }

        // 5. Composition de mélodie / partition synthé & basse (ou morceau complet)
        val wantsFullSong = listOf("morceau", "musique", "chanson", "compos", "crée", "cree", "suno", "complet", "mélod", "melod", "partition", "score", "accord", "arp", "thème", "theme")
            .any { text.contains(it) } || requestedDurationSec != null
        if (wantsFullSong) {
            val isArabic = listOf("hijaz", "bayati", "rast", "saba", "orient", "maroc", "oud").any { text.contains(it) }
            val prog = if (isArabic) listOf(0, 1, 2, 1, 4, 3, 2, 0) else listOf(0, 2, 4, 5, 4, 2, 1, 0)
            val useChords = text.contains("accord") || text.contains("pad") || text.contains("house") || text.contains("lo-fi") || text.contains("lofi")
            if (useChords) {
                listOf(0, 4, 8, 12).forEachIndexed { idx, step ->
                    actions.add(AiAction.SetSynthStep(step, true, prog[idx % prog.size], isChord = true, velocity = 0.80f, gateSteps = 3.5f))
                }
                notes.add("progression d'accords synthé")
            } else {
                listOf(0, 2, 3, 6, 8, 10, 12, 14).forEachIndexed { idx, step ->
                    actions.add(
                        AiAction.SetSynthStep(
                            stepIndex = step,
                            active = true,
                            chordDegree = prog[idx % prog.size],
                            isChord = false,
                            velocity = if (idx % 2 == 0) 0.90f else 0.72f,
                            gateSteps = if (idx == 7) 2.0f else 1.1f,
                        ),
                    )
                }
                notes.add("mélodie synthé sur 16 pas")
            }
            val baseMidi = 36 + context.rootNote.coerceIn(0, 11)
            val bassOffsets = if (isArabic) listOf(0 to 0, 6 to 1, 8 to 4, 14 to 1) else listOf(0 to 0, 4 to 7, 8 to 5, 12 to 3)
            bassOffsets.forEach { (step, semi) ->
                actions.add(
                    AiAction.SetBassStep(
                        stepIndex = step,
                        active = true,
                        midiNote = (baseMidi + semi).coerceIn(28, 60),
                        accent = step % 8 == 0,
                        slide = step == 14,
                        velocity = 0.88f,
                        gateSteps = 1.4f,
                    ),
                )
            }
            notes.add("ligne de basse harmonisée")
        }

        // 6. Sélection intelligente depuis la bibliothèque de samples (si demandée ou disponible)
        val matchedLibraryActions = mutableListOf<AiAction.AssignLibrarySample>()
        val wantsLibrary = text.contains("biblioth") || text.contains("sample") || text.contains("mes sons") || wantsFullSong
        if (wantsLibrary && context.librarySamplesSummary.isNotEmpty() && !text.contains("générique seul")) {
            val categoryToPad = mapOf(
                "kick" to 0,
                "snare" to 1,
                "hihat" to 2,
                "clap" to 4,
                "perc" to 5,
                "moroccan" to 6,
                "fx" to 8,
                "vocal" to 9,
            )
            val assignedPads = mutableSetOf<Int>()
            context.librarySamplesSummary.forEach { entry ->
                // Format attendu: "id|name|cat"
                val parts = entry.split("|")
                if (parts.size >= 3) {
                    val sid = parts[0].trim()
                    val sname = parts[1].trim()
                    val scat = parts[2].trim().lowercase()
                    val targetPad = categoryToPad[scat]
                    if (sid.isNotEmpty() && targetPad != null && targetPad !in assignedPads) {
                        assignedPads.add(targetPad)
                        matchedLibraryActions.add(AiAction.AssignLibrarySample(sid, sname, targetPad))
                    }
                }
            }
            if (matchedLibraryActions.isNotEmpty()) {
                actions.addAll(matchedLibraryActions)
                notes.add("${matchedLibraryActions.size} son(s) de la bibliothèque assigné(s)")
            }
        }

        // 7. Mastering automatique
        val masteringProfile: MasteringProfile? = when {
            text.contains("radio") || text.contains("fort") || text.contains("loud") -> MasteringProfile.RADIO_LOUD
            text.contains("analog") || text.contains("chaud") -> MasteringProfile.WARM_ANALOG
            text.contains("tape") || text.contains("lo-fi") || text.contains("lofi") || text.contains("vintage") -> MasteringProfile.LOFI_TAPE
            text.contains("neutre") || text.contains("clean") || text.contains("transparent") -> MasteringProfile.CLEAN_WIDE
            text.contains("master") || text.contains("club") || text.contains("punch") || wantsFullSong -> MasteringProfile.PUNCHY_CLUB
            else -> null
        }
        if (masteringProfile != null) {
            actions.add(AiAction.SetMasteringProfile(masteringProfile))
            notes.add("mastering ${masteringProfile.label}")
        }

        // 8. Durée & structure Song
        val arrangementSummary = if (requestedDurationSec != null) {
            val barSec = (60.0 / targetBpm.coerceIn(MIN_BPM, MAX_BPM)) * 4.0
            val bars = ceil(requestedDurationSec / barSec.coerceAtLeast(0.5)).toInt().coerceIn(1, 64)
            val structure = when {
                requestedDurationSec >= 90 -> "Intro · Couplet · Break · Drop · Outro ($bars mes.)"
                requestedDurationSec >= 30 -> "Intro · Groove · Drop ($bars mes.)"
                else -> "Boucle directe ($bars mes.)"
            }
            actions.add(AiAction.SetTargetDuration(requestedDurationSec, structure))
            notes.add("durée ${requestedDurationSec}s ($bars mes.)")
            structure
        } else {
            "Boucle 16 pas en continu"
        }

        // 9. Modificateurs précis (FX, drive, filtre, réverb, swing, live)
        if (text.contains("sidechain") || text.contains("pompe")) {
            val off = text.contains("coupe") || text.contains("enlève") || text.contains("désactive")
            actions.add(AiAction.SetFxBypass(MixerBus.BASS, FxType.SIDECHAIN, off))
            notes.add("sidechain basse ${if (off) "désactivé" else "activé"}")
        }
        if (text.contains("réverb") || text.contains("reverb")) {
            val off = text.contains("coupe") || text.contains("enlève") || text.contains("désactive")
            actions.add(AiAction.SetFxBypass(MixerBus.SYNTH, FxType.REVERB, off))
            notes.add("réverb synthé ${if (off) "coupée" else "activée"}")
        }
        if (text.contains("agress") || text.contains("drive") || text.contains("disto")) {
            actions.add(AiAction.SetParameter(ParameterRegistry.BASS_DRIVE, 0.78f, "Basse : Drive"))
            actions.add(AiAction.SetParameter(ParameterRegistry.BASS_CUTOFF, 0.65f, "Basse : Filtre"))
            notes.add("basse plus agressive (drive & ouverture filtre)")
        }
        if (text.contains("doux") || text.contains("rond") || text.contains("sub")) {
            actions.add(AiAction.SetParameter(ParameterRegistry.BASS_CUTOFF, 0.22f, "Basse : Filtre"))
            actions.add(AiAction.SetParameter(ParameterRegistry.BASS_SUB, 0.85f, "Basse : Sub"))
            notes.add("basse plus douce et sub")
        }
        if (text.contains("swing")) {
            val swMatch = Regex("(\\d{2})\\s*%").find(text)
            val sw = swMatch?.groupValues?.get(1)?.toIntOrNull()?.coerceIn(50, 75) ?: 60
            actions.add(AiAction.SetSwing(sw))
            notes.add("swing $sw%")
        }
        if (text.contains("break")) {
            actions.add(AiAction.TriggerLiveMacro(InstantLiveMacro.BREAK))
        } else if (text.contains("drop")) {
            actions.add(AiAction.TriggerLiveMacro(InstantLiveMacro.DROP))
        }

        if (actions.isEmpty()) {
            actions.add(AiAction.SetSwing(((context.swingPercent + 4).coerceIn(50, 75))))
            actions.add(AiAction.SetSynthPreset(SynthPreset.PLUCK))
            actions.add(AiAction.SetParameter(ParameterRegistry.SYNTH_CUTOFF, 0.58f, "Synthé : Filtre"))
            notes.add("légère variation swing & synthé Pluck")
        }

        val soundsLine = if (matchedLibraryActions.isNotEmpty()) {
            "Bibliothèque (${matchedLibraryActions.joinToString(", ") { it.sampleName }}) + Kit générateur"
        } else {
            "Sons génériques intégrés (Batterie + Basse + Synthé)"
        }
        val scriptText = buildString {
            appendLine("• Style : $chosenStyle · Ambiance : $chosenMood")
            appendLine("• Métriques : $targetBpm BPM · Pattern ${context.patternLengthSteps} pas · $arrangementSummary")
            appendLine("• Sources : $soundsLine")
            masteringProfile?.let { append("• Mastering : ${it.label} (${it.summary})") }
        }.trim()

        val suggestions = listOf(
            AiSuggestionChip("Passer en Break", "Fais un break dramatique avec réverb sur le synthé"),
            AiSuggestionChip("Drop + punchy", "Passe en drop avec mastering club punchy et basse agressive"),
            AiSuggestionChip("Version 1 min", "Structure ce morceau sur une durée de 60 secondes avec progression d'accords"),
        )

        val summary = "Moteur local : ${notes.distinct().joinToString(" · ")}."
        return AiPlanResult(
            summary = summary,
            actions = actions,
            rejectedCount = 0,
            sourceLabel = "Compositeur local gratuit",
            usedFallback = reason != null,
            fallbackReason = reason,
            scriptText = scriptText,
            suggestions = suggestions,
        )
    }
}
