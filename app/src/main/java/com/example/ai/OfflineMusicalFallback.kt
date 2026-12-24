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

/**
 * Moteur de secours musical déterministe 100 % hors ligne.
 * Analyse l'intention en français et génère un plan d'actions [AiAction] valide et borné.
 * Ne prétend pas être un LLM : signale toujours explicitement son origine locale.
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

        // 1. Extraction explicite d'un tempo (ex: "140 bpm", "à 92")
        val bpmMatch = Regex("(\\d{2,3})\\s*bpm").find(text)
            ?: Regex("(?:tempo|vitesse|à)\\s*(\\d{2,3})").find(text)
        if (bpmMatch != null) {
            val bpm = bpmMatch.groupValues[1].toIntOrNull()
            if (bpm != null) {
                actions.add(AiAction.SetTempo(bpm.coerceIn(MIN_BPM, MAX_BPM)))
                notes.add("tempo ${bpm.coerceIn(MIN_BPM, MAX_BPM)} BPM")
            }
        } else if (text.contains("plus vite") || text.contains("accél")) {
            val next = (context.bpm + 12).coerceIn(MIN_BPM, MAX_BPM)
            actions.add(AiAction.SetTempo(next))
            notes.add("tempo +12 BPM")
        } else if (text.contains("plus lent") || text.contains("ralent")) {
            val next = (context.bpm - 12).coerceIn(MIN_BPM, MAX_BPM)
            actions.add(AiAction.SetTempo(next))
            notes.add("tempo -12 BPM")
        }

        // 2. Styles complets
        when {
            text.contains("trap") -> {
                if (bpmMatch == null) actions.add(AiAction.SetTempo(140))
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
                if (bpmMatch == null) actions.add(AiAction.SetTempo(132))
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
            listOf("maroc", "chaabi", "gnawa", "bayati", "hijaz", "rast", "saba").any { text.contains(it) } -> {
                if (bpmMatch == null) actions.add(AiAction.SetTempo(118))
                actions.add(AiAction.SetKit(DrumKitType.MOROCCAN))
                actions.add(AiAction.SetSwing(58))
                val scale = when {
                    text.contains("hijaz") -> MusicalScale.HIJAZ
                    text.contains("rast") -> MusicalScale.RAST
                    text.contains("saba") -> MusicalScale.SABA
                    else -> MusicalScale.BAYATI
                }
                actions.add(AiAction.SetScale(2, scale)) // Ré par défaut pour maqâms
                actions.add(AiAction.SetBassPreset(BassPreset.DEEP_HOUSE))
                actions.add(AiAction.SetSynthPreset(SynthPreset.PLUCK))
                actions.add(AiAction.ClearTrack(0))
                listOf(0, 6, 8, 14).forEach { actions.add(AiAction.SetDrumStep(0, it, true, 0.95f)) }
                actions.add(AiAction.ClearTrack(1))
                listOf(2, 4, 10, 12).forEach { actions.add(AiAction.SetDrumStep(1, it, true, 0.82f)) }
                notes.add("groove Maroc Synth (${scale.label}, swing 58%)")
            }
            text.contains("lo-fi") || text.contains("lofi") || text.contains("chill") -> {
                if (bpmMatch == null) actions.add(AiAction.SetTempo(88))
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
                if (bpmMatch == null) actions.add(AiAction.SetTempo(126))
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

        // 3. Composition de mélodie / partition synthé & basse (même sans style nommé)
        if (listOf("mélod", "melod", "partition", "score", "accord", "arp", "thème", "theme").any { text.contains(it) }) {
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

        // 4. Modificateurs précis (FX, drive, filtre, réverb, swing, mute)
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

        // Si aucune intention spécifique détectée, applique une variation rythmique subtile et sûre
        if (actions.isEmpty()) {
            actions.add(AiAction.SetSwing(((context.swingPercent + 4).coerceIn(50, 75))))
            actions.add(AiAction.SetSynthPreset(SynthPreset.PLUCK))
            actions.add(AiAction.SetParameter(ParameterRegistry.SYNTH_CUTOFF, 0.58f, "Synthé : Filtre"))
            notes.add("légère variation swing & synthé Pluck")
        }

        val summary = "Moteur local : ${notes.distinct().joinToString(" · ")}."
        return AiPlanResult(
            summary = summary,
            actions = actions,
            rejectedCount = 0,
            sourceLabel = "Moteur local hors ligne",
            usedFallback = reason != null,
            fallbackReason = reason,
        )
    }
}
