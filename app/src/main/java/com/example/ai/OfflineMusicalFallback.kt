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
 * - Style (Trap, Techno, DnB, Afrobeat/Amapiano, Phonk/Drift, UK Drill, Maroc Maqâm, Lo-Fi, Acid/House, Synthwave)
 * - Longueur multi-mesures (16 / 32 / 64 pas) avec fills automatiques et variations mélodiques
 * - Durée cible (ex. 30s, 1 min, 2 min) traduite en structure Song
 * - Profil de mastering (Club, Analog, Lo-Fi, Radio, Neutre)
 * - Sélection intelligente depuis la bibliothèque de samples utilisateur (tags + favoris + style)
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

        // 0. Détection de longueur cible (16 / 32 / 64 pas)
        val requestedSteps: Int? = when {
            text.contains("64 pas") || text.contains("64 step") || text.contains("4 mes") -> 64
            text.contains("32 pas") || text.contains("32 step") || text.contains("2 mes") ||
                text.contains("évolutif") || text.contains("evolutif") || text.contains("progressif") -> 32
            text.contains("16 pas") || text.contains("16 step") || text.contains("1 mes") -> 16
            else -> null
        }
        val targetSteps = (requestedSteps ?: context.patternLengthSteps).let { len ->
            when {
                len >= 48 -> 64
                len >= 24 -> 32
                else -> 16
            }
        }
        if (requestedSteps != null && requestedSteps != context.patternLengthSteps) {
            actions.add(AiAction.SetPatternLength(targetSteps))
            notes.add("longueur $targetSteps pas")
        }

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

        // Helper interne : duplique une base 16 pas sur 32/64 pas + fill final si >= 32 pas
        fun addTiledDrumTrack(padIndex: Int, steps16: List<Int>, baseVel: Float, addFillAtEnd: Boolean = false) {
            actions.add(AiAction.ClearTrack(padIndex))
            val bars = (targetSteps / 16).coerceAtLeast(1)
            for (bar in 0 until bars) {
                val offset = bar * 16
                steps16.forEach { s ->
                    val idx = offset + s
                    if (idx < targetSteps) {
                        val vel = if (bar > 0 && s % 4 != 0) (baseVel - 0.06f).coerceIn(0.3f, 1f) else baseVel
                        actions.add(AiAction.SetDrumStep(padIndex, idx, true, vel))
                    }
                }
            }
            if (addFillAtEnd && targetSteps >= 32) {
                val fillBase = targetSteps - 4
                for (f in 0 until 4) {
                    actions.add(AiAction.SetDrumStep(padIndex, fillBase + f, true, (0.68f + f * 0.08f).coerceAtMost(0.98f)))
                }
            }
        }

        // 3. Styles complets
        var chosenStyle = "Groove Studio"
        when {
            text.contains("phonk") || text.contains("drift") || text.contains("memphis") -> {
                chosenStyle = "Phonk Drift"
                if (bpmMatch == null) {
                    targetBpm = 145
                    actions.add(AiAction.SetTempo(145))
                }
                actions.add(AiAction.SetKit(DrumKitType.TRAP))
                actions.add(AiAction.SetBassPreset(BassPreset.SUB_808))
                actions.add(AiAction.SetSynthPreset(SynthPreset.PLUCK))
                actions.add(AiAction.SetScale(4, MusicalScale.PHRYGIAN))
                actions.add(AiAction.SetParameter(ParameterRegistry.BASS_DRIVE, 0.80f, "Basse : Drive"))
                addTiledDrumTrack(0, listOf(0, 6, 10), 0.98f)
                addTiledDrumTrack(1, listOf(4, 12), 0.94f, addFillAtEnd = true)
                addTiledDrumTrack(2, (0 until 16).toList(), 0.72f)
                addTiledDrumTrack(11, listOf(0, 3, 6, 10, 12, 14), 0.84f)
                actions.add(AiAction.SetFxBypass(MixerBus.BASS, FxType.SIDECHAIN, false))
                actions.add(AiAction.SetFxBypass(MixerBus.DRUMS, FxType.DISTORTION, false))
                notes.add("Phonk Drift 145 BPM (808 saturée, cowbell & hats serrés)")
            }
            text.contains("drill") -> {
                chosenStyle = "UK Drill"
                if (bpmMatch == null) {
                    targetBpm = 142
                    actions.add(AiAction.SetTempo(142))
                }
                actions.add(AiAction.SetKit(DrumKitType.TRAP))
                actions.add(AiAction.SetBassPreset(BassPreset.REESE))
                actions.add(AiAction.SetSynthPreset(SynthPreset.PAD))
                actions.add(AiAction.SetScale(3, MusicalScale.PHRYGIAN))
                addTiledDrumTrack(0, listOf(0, 7, 10), 0.97f)
                addTiledDrumTrack(1, listOf(6, 12), 0.92f, addFillAtEnd = true)
                addTiledDrumTrack(2, listOf(0, 3, 6, 9, 12, 14, 15), 0.76f)
                actions.add(AiAction.SetBassStep(0, true, 39, accent = true, gateSteps = 2.5f))
                actions.add(AiAction.SetBassStep(10, true, 46, slide = true, gateSteps = 2.0f))
                if (targetSteps >= 32) {
                    actions.add(AiAction.SetBassStep(16, true, 39, accent = true, gateSteps = 2.5f))
                    actions.add(AiAction.SetBassStep(26, true, 42, slide = true, gateSteps = 2.5f))
                }
                actions.add(AiAction.SetFxBypass(MixerBus.BASS, FxType.SIDECHAIN, false))
                notes.add("UK Drill 142 BPM (counter-hats, snare syncopée & slides 808)")
            }
            text.contains("amapiano") || text.contains("afro") -> {
                val isAmapiano = text.contains("amapiano") || text.contains("log drum")
                chosenStyle = if (isAmapiano) "Amapiano Groove" else "Afrobeat Groove"
                if (bpmMatch == null) {
                    targetBpm = if (isAmapiano) 112 else 108
                    actions.add(AiAction.SetTempo(targetBpm))
                }
                actions.add(AiAction.SetKit(DrumKitType.TR_808))
                actions.add(AiAction.SetSwing(58))
                actions.add(AiAction.SetBassPreset(if (isAmapiano) BassPreset.DEEP_HOUSE else BassPreset.FUNK))
                actions.add(AiAction.SetSynthPreset(SynthPreset.KEYS))
                actions.add(AiAction.SetScale(7, MusicalScale.DORIAN))
                addTiledDrumTrack(0, listOf(0, 4, 8, 12), 0.90f)
                addTiledDrumTrack(4, listOf(3, 6, 11, 14), 0.82f, addFillAtEnd = true)
                addTiledDrumTrack(9, listOf(0, 2, 4, 6, 8, 10, 12, 14), 0.68f)
                listOf(3 to 43, 6 to 45, 10 to 43, 14 to 48).forEach { (st, note) ->
                    actions.add(AiAction.SetBassStep(st, true, note, accent = st == 3, slide = st == 14, velocity = 0.88f, gateSteps = 1.2f))
                    if (targetSteps >= 32 && st + 16 < targetSteps) {
                        actions.add(AiAction.SetBassStep(st + 16, true, note - 2, accent = st == 10, slide = st == 14, velocity = 0.85f, gateSteps = 1.2f))
                    }
                }
                notes.add("$chosenStyle $targetBpm BPM (log drum & percussions afro)")
            }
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
                addTiledDrumTrack(0, listOf(0, 7, 10), 0.96f)
                addTiledDrumTrack(1, listOf(4, 12), 0.92f, addFillAtEnd = true)
                addTiledDrumTrack(2, (0 until 16).toList(), 0.72f, addFillAtEnd = true)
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
                addTiledDrumTrack(0, listOf(0, 4, 8, 12), 0.98f)
                addTiledDrumTrack(2, listOf(2, 6, 10, 14), 0.85f, addFillAtEnd = true)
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
                addTiledDrumTrack(0, listOf(0, 10), 0.98f)
                addTiledDrumTrack(1, listOf(4, 12), 0.95f, addFillAtEnd = true)
                addTiledDrumTrack(2, (0 until 16 step 2).toList(), 0.78f)
                actions.add(AiAction.SetBassStep(0, true, 36, accent = true, gateSteps = 3.5f))
                actions.add(AiAction.SetBassStep(8, true, 39, slide = true, gateSteps = 3.0f))
                notes.add("Drum & Bass 172 BPM (Reese & breakbeat)")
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
                addTiledDrumTrack(0, listOf(0, 4, 8, 12), 0.96f)
                addTiledDrumTrack(1, listOf(4, 12), 0.92f, addFillAtEnd = true)
                for (s in 0 until targetSteps step 2) {
                    val midi = if ((s / 8) % 2 == 0) 36 else 41
                    actions.add(AiAction.SetBassStep(s, true, midi, velocity = 0.85f))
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
                addTiledDrumTrack(0, listOf(0, 6, 8, 14), 0.95f)
                addTiledDrumTrack(1, listOf(2, 4, 10, 12), 0.82f, addFillAtEnd = true)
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
                addTiledDrumTrack(0, listOf(0, 7, 10), 0.82f)
                addTiledDrumTrack(1, listOf(4, 12), 0.78f)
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
                addTiledDrumTrack(0, listOf(0, 4, 8, 12), 0.96f)
                val acidBar = listOf(0 to 36, 3 to 39, 6 to 36, 10 to 43, 14 to 41)
                for (bar in 0 until (targetSteps / 16)) {
                    val shift = if (bar % 2 == 1) 2 else 0
                    acidBar.forEach { (step, note) ->
                        val abs = bar * 16 + step
                        if (abs < targetSteps) {
                            actions.add(AiAction.SetBassStep(abs, true, note + shift, accent = step % 4 == 0, slide = step == 6 || step == 14))
                        }
                    }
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

        // 5. Composition de mélodie / partition synthé & basse (16 / 32 / 64 pas)
        val wantsFullSong = listOf(
            "morceau", "musique", "chanson", "compos", "crée", "cree", "suno",
            "complet", "mélod", "melod", "partition", "score", "accord", "arp",
            "thème", "theme", "32 pas", "64 pas", "évolutif", "evolutif",
        ).any { text.contains(it) } || requestedDurationSec != null || requestedSteps != null
        if (wantsFullSong) {
            val isArabic = listOf("hijaz", "bayati", "rast", "saba", "orient", "maroc", "oud").any { text.contains(it) }
            val prog = if (isArabic) listOf(0, 1, 2, 1, 4, 3, 2, 0) else listOf(0, 2, 4, 5, 4, 2, 1, 0)
            val useChords = text.contains("accord") || text.contains("pad") || text.contains("house") ||
                text.contains("lo-fi") || text.contains("lofi") || text.contains("rhodes") || text.contains("afro")
            val bars = (targetSteps / 16).coerceAtLeast(1)
            for (bar in 0 until bars) {
                val offset = bar * 16
                val degShift = if (bar % 2 == 1) 1 else 0
                if (useChords) {
                    listOf(0, 4, 8, 12).forEachIndexed { idx, step ->
                        val abs = offset + step
                        if (abs < targetSteps) {
                            val deg = (prog[(idx + degShift) % prog.size]) % 7
                            actions.add(AiAction.SetSynthStep(abs, true, deg, isChord = true, velocity = 0.80f, gateSteps = 3.5f))
                        }
                    }
                } else {
                    listOf(0, 2, 3, 6, 8, 10, 12, 14).forEachIndexed { idx, step ->
                        val abs = offset + step
                        if (abs < targetSteps) {
                            val deg = (prog[(idx + degShift) % prog.size]) % 7
                            actions.add(
                                AiAction.SetSynthStep(
                                    stepIndex = abs,
                                    active = true,
                                    chordDegree = deg,
                                    isChord = false,
                                    velocity = if (idx % 2 == 0) 0.90f else 0.72f,
                                    gateSteps = if (idx == 7) 2.0f else 1.1f,
                                ),
                            )
                        }
                    }
                }
            }
            notes.add(if (useChords) "accords synthé sur $targetSteps pas" else "mélodie synthé sur $targetSteps pas")

            val baseMidi = 36 + context.rootNote.coerceIn(0, 11)
            val bassOffsets = if (isArabic) listOf(0 to 0, 6 to 1, 8 to 4, 14 to 1) else listOf(0 to 0, 4 to 7, 8 to 5, 12 to 3)
            for (bar in 0 until bars) {
                val offset = bar * 16
                bassOffsets.forEach { (step, semi) ->
                    val abs = offset + step
                    if (abs < targetSteps) {
                        val barTurn = if (bar == bars - 1 && step == 12) semi + 2 else semi
                        actions.add(
                            AiAction.SetBassStep(
                                stepIndex = abs,
                                active = true,
                                midiNote = (baseMidi + barTurn).coerceIn(28, 60),
                                accent = step % 8 == 0,
                                slide = step == 14,
                                velocity = 0.88f,
                                gateSteps = 1.4f,
                            ),
                        )
                    }
                }
            }
            notes.add("ligne de basse harmonisée ($targetSteps pas)")
        }

        // 6. Sélection intelligente depuis la bibliothèque (format "id|name|cat|tags|fav")
        val matchedLibraryActions = mutableListOf<AiAction.AssignLibrarySample>()
        val wantsLibrary = text.contains("biblioth") || text.contains("sample") || text.contains("mes sons") ||
            text.contains("kit") || wantsFullSong
        if (wantsLibrary && context.librarySamplesSummary.isNotEmpty() && !text.contains("générique seul")) {
            data class ParsedLibRow(
                val id: String,
                val name: String,
                val cat: String,
                val tags: String,
                val isFav: Boolean,
                val score: Int,
            )

            val promptTerms = Regex("[a-z0-9éèêàûôîç]{2,}")
                .findAll(text)
                .map { it.value }
                .toList()

            val parsedRows = context.librarySamplesSummary.mapNotNull { entry ->
                val parts = entry.split("|")
                if (parts.size < 3) return@mapNotNull null
                val sid = parts[0].trim()
                val sname = parts[1].trim()
                val scat = parts[2].trim().lowercase()
                val stags = parts.getOrNull(3)?.trim().orEmpty().lowercase()
                val isFav = parts.getOrNull(4)?.trim() == "1"
                if (sid.isEmpty()) return@mapNotNull null
                val hay = "$sname $scat $stags".lowercase()
                var score = if (isFav) 35 else 0
                promptTerms.forEach { term ->
                    if (hay.contains(term)) score += 20
                }
                ParsedLibRow(sid, sname, scat, stags, isFav, score)
            }.sortedByDescending { it.score }

            val categoryToPad = mapOf(
                "kick" to 0,
                "snare" to 1,
                "hihat" to 2,
                "clap" to 4,
                "perc" to 5,
                "moroccan" to 6,
                "fx" to 8,
                "vocal" to 12,
            )
            val assignedPads = mutableSetOf<Int>()
            parsedRows.forEach { row ->
                val targetPad = categoryToPad[row.cat]
                if (targetPad != null && targetPad !in assignedPads) {
                    assignedPads.add(targetPad)
                    matchedLibraryActions.add(AiAction.AssignLibrarySample(row.id, row.name, targetPad))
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
            "Boucle $targetSteps pas en continu"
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
            appendLine("• Métriques : $targetBpm BPM · Pattern $targetSteps pas · $arrangementSummary")
            appendLine("• Sources : $soundsLine")
            masteringProfile?.let { append("• Mastering : ${it.label} (${it.summary})") }
        }.trim()

        val suggestions = listOf(
            AiSuggestionChip("Passer en 32 pas", "Passe en 32 pas avec groove évolutif et fills batterie"),
            AiSuggestionChip("Amapiano Afro", "Compose un groove amapiano afrobeat 112 bpm sur 32 pas avec log drum"),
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
