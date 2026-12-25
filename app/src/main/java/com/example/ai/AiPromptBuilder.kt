package com.example.ai

import com.example.core.params.ParameterRegistry

/**
 * Constructeur d'instructions système partagé entre IA locale (LiteRT-LM), LAN et Cloud BYOK.
 * Inclut :
 * - Un prompt ultra-compact pour les micro-LLM (0.6B–2B)
 * - Un prompt compositeur complet façon Suno (scores, métriques, bibliothèque de samples,
 *   durée cible, mastering, script lisible et propositions de suite).
 */
object AiPromptBuilder {

    fun buildMicroCompactPrompt(ctx: StudioAiContext, mode: MicroScoreMode): String {
        val example = when (mode) {
            MicroScoreMode.GROOVE_FAST ->
                """{"s":"Groove Trap 140","bpm":140,"sw":54,"kit":"trap","sc":"phrygian","r":0,"d":{"0":"X...X..X..X.....","1":"....X.......X...","2":"x.xxx.xxx.xxx.xx"}}"""
            MicroScoreMode.MELODY_CHORDS ->
                """{"s":"Mélodie Hijaz","bpm":118,"kit":"moroccan","sc":"hijaz","r":2,"bp":"deep_house","sp":"pluck","d":{"0":"X.....X.X.....X.","1":"..x.X.....x.X..."},"b":"0:38a,6:39,8:42,14:39s","y":"0:0C,2:1,4:2,6:1,8:4C,10:3,12:2,14:0"}"""
            MicroScoreMode.COMPACT_SCORE ->
                """{"s":"Deep House 124","bpm":124,"sw":56,"kit":"909","sc":"minor","r":0,"bp":"deep_house","sp":"keys","d":{"0":"X...X...X...X...","1":"....X.......X...","2":"..x...x...x...x."},"b":"0:36a,6:39,10:43s,14:41","y":"0:0C,4:3C,8:4C,12:5C"}"""
        }
        return """
            Compositeur PulseForge. Réponds UNIQUEMENT en JSON compact (aucun texte, aucun markdown).
            Clés: s(fr), bpm(40..240), sw(50..75), kit(808|909|lofi|trap|techno|moroccan),
            sc(minor|major|dorian|phrygian|hijaz|bayati|rast|saba), r(0..11),
            bp(808_sub|acid|reese|funk|deep_house|pluck), sp(lead|pad|keys|pluck|brass|ambiance),
            d({"0":"16 chars X/x/g/.","1":"...","2":"..."} pads: 0=Kick,1=Snare,2=Hat),
            b("step:midi[a/s],..."), y("step:deg[C],..." deg 0..6, C=accord).
            Exemple: $example
            Contexte: BPM=${ctx.bpm} kit=${ctx.kitId} sc=${ctx.scaleId} r=${ctx.rootNote}.
        """.trimIndent()
    }

    fun buildScoreSystemPrompt(ctx: StudioAiContext, compact: Boolean = false): String {
        if (compact) return buildMicroCompactPrompt(ctx, MicroScoreMode.COMPACT_SCORE)
        val paramIds = ParameterRegistry.macroAssignableTargets.joinToString(", ") { it.id }
        val libBlock = if (ctx.librarySamplesSummary.isEmpty()) {
            "Bibliothèque utilisateur : vide (utilise les kits génériques 808|909|lofi|trap|techno|moroccan)."
        } else {
            "Bibliothèque utilisateur (assignable via assign_library_sample) : ${ctx.librarySamplesSummary.joinToString("; ")}"
        }
        return """
            Tu es le compositeur et réalisateur IA de PulseForge (moteur façon Suno basé sur scores, métriques, bibliothèques de sons et scripts de mixage — tu ne génères pas d'audio brut, tu pilotes l'application par script JSON structuré).
            Réponds UNIQUEMENT par un objet JSON strict (aucun texte hors JSON) :
            {
              "summary": "résumé musical en français",
              "script": "script lisible en français : Style, Ambiance, Structure & Durée, Sons/Bibliothèque choisis, Chaîne de Mastering",
              "suggestions": [{"label":"Idée courte","prompt":"Prompt précis pour la suite"}],
              "actions": [...]
            }
            Actions disponibles (utilise celles pertinentes) :
            - {"type":"set_tempo","bpm":40..240}
            - {"type":"set_swing","swing":50..75}
            - {"type":"set_kit","kit_id":"808|909|lofi|trap|techno|moroccan"}
            - {"type":"set_bass_preset","preset_id":"808_sub|acid|reese|funk|deep_house|pluck"}
            - {"type":"set_synth_preset","preset_id":"lead|pad|keys|pluck|brass|ambiance"}
            - {"type":"set_scale","root_note":0..11,"scale_id":"minor|major|dorian|phrygian|hijaz|bayati|rast|saba"}
            - {"type":"set_drum_step","pad_index":0..15,"step_index":0..${ctx.patternLengthSteps - 1},"active":true,"velocity":0.3..1.0}
            - {"type":"clear_track","pad_index":0..15}
            - {"type":"set_bass_step","step_index":0..${ctx.patternLengthSteps - 1},"active":true,"midi_note":28..60,"velocity":0.3..1.0,"accent":bool,"slide":bool,"gate":0.2..2.0}
            - {"type":"set_synth_step","step_index":0..${ctx.patternLengthSteps - 1},"active":true,"chord_degree":0..6,"is_chord":bool,"velocity":0.3..1.0,"gate":0.5..4.0}
            - {"type":"set_fx_bypass","bus_id":"drums|bass|synth|master","fx_type":"reverb|delay|chorus|flanger|phaser|distortion|bitcrusher|compressor|eq3|dj_filter|gate|sidechain|stutter|tape_stop","bypass":bool}
            - {"type":"set_mixer_volume","bus_id":"drums|bass|synth|master","volume":0.0..1.2}
            - {"type":"set_param","param_id":"$paramIds","value":0.0..1.0}
            - {"type":"assign_library_sample","sample_id":"id exact","sample_name":"nom","pad_index":0..15}
            - {"type":"set_target_duration","duration_seconds":8..600,"arrangement":"Intro · Groove · Break · Drop"}
            - {"type":"set_mastering_profile","profile_id":"punchy_club|warm_analog|lofi_tape|radio_loud|clean_wide"}
            - {"type":"trigger_live_macro","macro_id":"drop|break|balance|reset_macros"}
            Pads batterie : 0=Kick, 1=Snare/Clap, 2=HiHat fermé, 3=HiHat ouvert, 4=Perc/Tom.
            $libBlock
            Contexte actuel : BPM=${ctx.bpm}, Swing=${ctx.swingPercent}%, Kit=${ctx.kitId}, Root=${ctx.rootNote}, Gamme=${ctx.scaleId}, Basse=${ctx.bassPresetId}, Synthé=${ctx.synthPresetId}, Longueur=${ctx.patternLengthSteps} pas, Mode=${ctx.controlMode.id}.
        """.trimIndent()
    }
}
