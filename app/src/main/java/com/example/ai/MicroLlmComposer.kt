package com.example.ai

import com.example.instruments.BassPreset
import com.example.instruments.SynthPreset
import com.example.music.MusicalScale
import com.example.sequencer.DrumKitType
import com.example.sequencer.MAX_BPM
import com.example.sequencer.MAX_STEPS
import com.example.sequencer.MIN_BPM
import com.example.sequencer.TOTAL_PADS
import org.json.JSONObject

enum class MicroScoreMode(val id: String, val label: String, val hint: String) {
    COMPACT_SCORE("score", "Partition rapide", "Grille batterie + basse + synthé compacte (recommandé 0.6B–2B)"),
    MELODY_CHORDS("melody", "Mélodie & Accords", "Priorité à la mélodie synthé, accords et basse harmonisée"),
    GROOVE_FAST("groove", "Groove express", "Ultra-court : tempo, kit, gamme et rythmique 16 pas"),
}

/**
 * Boîte à outils dédiée aux petits LLM embarqués (0.6B – 3B).
 * - Supporte un format JSON ultra-compact (~5x moins de tokens qu'une liste d'actions verbeuse).
 * - Nettoie automatiquement les balises <think>…</think> (Qwen 3 / DeepSeek), les blocs Markdown,
 *   les virgules finales invalides et les accolades tronquées.
 * - Complète proprement une couche manquante (basse ou synthé) si un micro-modèle omet une partie
 *   d'une partition demandée.
 */
object MicroLlmComposer {

    /** Supprime les blocs de réflexion <think>…</think> produits par Qwen 3 / modèles de raisonnement. */
    fun stripThinkingTags(raw: String): String {
        var cleaned = raw.replace(Regex("<think>[\\s\\S]*?</think>", RegexOption.IGNORE_CASE), "")
        // Cas tronqué où <think> n'a pas été fermé avant le JSON ou la fin
        val openIdx = cleaned.indexOf("<think>", ignoreCase = true)
        if (openIdx >= 0) {
            val braceAfter = cleaned.indexOf('{', openIdx)
            cleaned = if (braceAfter > openIdx) cleaned.substring(braceAfter) else cleaned.substring(0, openIdx)
        }
        return cleaned.trim()
    }

    /** Répare les erreurs JSON classiques des petits LLM (virgules en trop, accolades non fermées). */
    fun repairJsonString(raw: String): String {
        var s = raw.trim()
        // Retire les virgules juste avant } ou ]
        s = s.replace(Regex(",\\s*([}\\]])"), "$1")

        // Vérifie l'équilibre des accolades / crochets hors chaînes de caractères
        var inString = false
        var escaped = false
        val stack = ArrayDeque<Char>()
        for (ch in s) {
            if (escaped) {
                escaped = false
                continue
            }
            if (ch == '\\' && inString) {
                escaped = true
                continue
            }
            if (ch == '"') {
                inString = !inString
                continue
            }
            if (inString) continue
            when (ch) {
                '{' -> stack.addLast('}')
                '[' -> stack.addLast(']')
                '}', ']' -> if (stack.isNotEmpty() && stack.last() == ch) stack.removeLast()
            }
        }
        if (inString) s += "\""
        while (stack.isNotEmpty()) {
            s += stack.removeLast()
        }
        return s.replace(Regex(",\\s*([}\\]])"), "$1")
    }

    /** Convertit une grille compacte type `"X...X..X..X....."` en actions batterie valides. */
    fun parseDrumGrid(padIndex: Int, grid: String): List<AiAction> {
        if (padIndex !in 0 until TOTAL_PADS) return emptyList()
        val clean = grid.replace(" ", "").take(MAX_STEPS)
        if (clean.isEmpty()) return emptyList()
        val out = mutableListOf<AiAction>()
        out.add(AiAction.ClearTrack(padIndex))
        clean.forEachIndexed { step, ch ->
            when (ch) {
                'X', '1', '#' -> out.add(AiAction.SetDrumStep(padIndex, step, true, 0.96f))
                'x', '*' -> out.add(AiAction.SetDrumStep(padIndex, step, true, 0.72f))
                'g', 'o' -> out.add(AiAction.SetDrumStep(padIndex, step, true, 0.45f))
                else -> Unit // '.', '-', '_' = silence
            }
        }
        return out
    }

    /**
     * Convertit une ligne de basse compacte `"0:36a,3:39,6:36s,10:43"` en [AiAction.SetBassStep].
     * Suffixes optionnels : `a` = accent, `s` = slide.
     */
    fun parseCompactBass(spec: String): List<AiAction> {
        val out = mutableListOf<AiAction>()
        val tokens = spec.split(Regex("[,;\\s]+")).filter { it.isNotBlank() }
        for (tok in tokens) {
            val match = Regex("^(\\d{1,2}):(\\d{2})([asAS]{0,2})$").matchEntire(tok.trim()) ?: continue
            val step = match.groupValues[1].toIntOrNull() ?: continue
            val midi = match.groupValues[2].toIntOrNull() ?: continue
            if (step !in 0 until MAX_STEPS) continue
            val flags = match.groupValues[3].lowercase()
            out.add(
                AiAction.SetBassStep(
                    stepIndex = step,
                    active = true,
                    midiNote = midi.coerceIn(24, 64),
                    accent = 'a' in flags,
                    slide = 's' in flags,
                    velocity = if ('a' in flags) 0.95f else 0.82f,
                    gateSteps = if ('s' in flags) 1.35f else 0.85f,
                ),
            )
        }
        return out
    }

    /**
     * Convertit une mélodie/accord synthé compact `"0:0C,4:3C,8:4,12:5"` en [AiAction.SetSynthStep].
     * Suffixe `C` / `c` = accord, sinon note mélodique simple.
     */
    fun parseCompactSynth(spec: String): List<AiAction> {
        val out = mutableListOf<AiAction>()
        val tokens = spec.split(Regex("[,;\\s]+")).filter { it.isNotBlank() }
        for (tok in tokens) {
            val match = Regex("^(\\d{1,2}):(\\d{1,2})([cCmM]?)$").matchEntire(tok.trim()) ?: continue
            val step = match.groupValues[1].toIntOrNull() ?: continue
            val rawDeg = match.groupValues[2].toIntOrNull() ?: continue
            if (step !in 0 until MAX_STEPS) continue
            val deg = rawDeg.coerceIn(0, 6)
            val isChord = match.groupValues[3].equals("c", ignoreCase = true)
            out.add(
                AiAction.SetSynthStep(
                    stepIndex = step,
                    active = true,
                    chordDegree = deg,
                    isChord = isChord,
                    velocity = if (isChord) 0.78f else 0.86f,
                    gateSteps = if (isChord) 3.0f else 1.25f,
                ),
            )
        }
        return out
    }

    /** Vérifie si un objet JSON utilise la notation micro-LLM compacte (`d`, `b`, `y`, `bpm`, `kit`, `sc`...). */
    fun hasCompactKeys(root: JSONObject): Boolean {
        return root.has("d") || root.has("b") || root.has("y") ||
            root.has("bpm") || root.has("kit") || root.has("sc")
    }

    /** Extrait un plan complet depuis le format JSON ultra-compact dédié aux petits LLM. */
    fun parseCompactObject(root: JSONObject): AiActionValidator.ParsedPlan {
        val summary = root.optString("s")
            .ifBlank { root.optString("summary") }
            .trim()
            .take(240)
            .ifBlank { "Partition générée par le modèle local." }
        val actions = mutableListOf<AiAction>()
        var rejected = 0

        if (root.has("bpm")) {
            val bpm = root.optInt("bpm", -1)
            if (bpm > 0) actions.add(AiAction.SetTempo(bpm.coerceIn(MIN_BPM, MAX_BPM))) else rejected++
        }
        if (root.has("sw") || root.has("swing")) {
            val sw = if (root.has("sw")) root.optInt("sw", -1) else root.optInt("swing", -1)
            if (sw in 40..85) actions.add(AiAction.SetSwing(sw.coerceIn(50, 75))) else rejected++
        }
        if (root.has("kit")) {
            val kid = root.optString("kit").trim().lowercase()
            val kit = DrumKitType.entries.firstOrNull { it.id == kid || it.id.contains(kid) }
            if (kit != null) actions.add(AiAction.SetKit(kit)) else rejected++
        }
        val scaleStr = root.optString("sc").ifBlank { root.optString("scale") }.trim().lowercase()
        if (scaleStr.isNotEmpty()) {
            val scale = MusicalScale.entries.firstOrNull { it.id == scaleStr }
            if (scale != null) {
                val rootNote = root.optInt("r", root.optInt("root", 0)).coerceIn(0, 11)
                actions.add(AiAction.SetScale(rootNote, scale))
            } else {
                rejected++
            }
        }
        if (root.has("bp")) {
            val id = root.optString("bp").trim().lowercase()
            val preset = BassPreset.entries.firstOrNull { it.id == id }
            if (preset != null) actions.add(AiAction.SetBassPreset(preset)) else rejected++
        }
        if (root.has("sp")) {
            val id = root.optString("sp").trim().lowercase()
            val preset = SynthPreset.entries.firstOrNull { it.id == id }
            if (preset != null) actions.add(AiAction.SetSynthPreset(preset)) else rejected++
        }
        root.optJSONObject("d")?.let { drumsObj ->
            val keys = drumsObj.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                val padIdx = k.toIntOrNull()
                val grid = drumsObj.optString(k)
                if (padIdx != null && grid.isNotBlank()) {
                    actions.addAll(parseDrumGrid(padIdx, grid))
                } else {
                    rejected++
                }
            }
        }
        val bassSpec = root.optString("b").trim()
        if (bassSpec.isNotEmpty()) {
            actions.addAll(parseCompactBass(bassSpec))
        }
        val synthSpec = root.optString("y").trim()
        if (synthSpec.isNotEmpty()) {
            actions.addAll(parseCompactSynth(synthSpec))
        }
        val durSec = root.optInt("dur", 0)
        if (durSec > 0) {
            actions.add(
                AiAction.SetTargetDuration(
                    durationSeconds = durSec.coerceIn(8, 600),
                    arrangementSummary = root.optString("arrangement").trim().ifBlank { "${durSec.coerceIn(8, 600)}s structurées" },
                ),
            )
        }
        val masterId = root.optString("master").trim().lowercase()
        if (masterId.isNotEmpty()) {
            val profile = MasteringProfile.entries.firstOrNull { it.id == masterId }
            if (profile != null) actions.add(AiAction.SetMasteringProfile(profile)) else rejected++
        }
        val macroId = root.optString("macro").trim().lowercase()
        if (macroId.isNotEmpty()) {
            val macro = InstantLiveMacro.entries.firstOrNull { it.id == macroId }
            if (macro != null) actions.add(AiAction.TriggerLiveMacro(macro)) else rejected++
        }
        val scriptText = root.optString("script")
            .ifBlank { root.optString("arrangement") }
            .trim()
            .take(1500)
        val suggestions = AiActionValidator.parseSuggestionsArray(root.optJSONArray("suggestions"))

        return AiActionValidator.ParsedPlan(
            summary = summary,
            actions = actions,
            rejectedCount = rejected,
            scriptText = scriptText,
            suggestions = suggestions,
        )
    }

    /**
     * Si un micro-modèle produit un début de partition valide mais omet la basse ou le synthé alors que
     * la demande parle explicitement de mélodie/partition/score, complète proprement les couches manquantes,
     * et garantit la présence d'un script lisible et de suggestions d'évolution.
     */
    fun enrichIfPartial(
        prompt: String,
        context: StudioAiContext,
        plan: AiPlanResult,
    ): AiPlanResult {
        if (plan.actions.isEmpty()) return plan
        val low = prompt.lowercase()
        val wantsScore = listOf("mélod", "melod", "partition", "score", "accord", "compl", "morceau", "musique", "suno")
            .any { low.contains(it) }

        val hasBass = plan.actions.any { it is AiAction.SetBassStep }
        val hasSynth = plan.actions.any { it is AiAction.SetSynthStep }
        val needCompletion = wantsScore && (!hasBass || !hasSynth)
        val needMeta = plan.scriptText.isBlank() || plan.suggestions.isEmpty()

        if (!needCompletion && !needMeta) return plan

        val helper = OfflineMusicalFallback.generatePlan("$prompt mélodie", context)
        val extras = mutableListOf<AiAction>()
        if (needCompletion) {
            if (!hasBass) extras.addAll(helper.actions.filterIsInstance<AiAction.SetBassStep>())
            if (!hasSynth) extras.addAll(helper.actions.filterIsInstance<AiAction.SetSynthStep>())
        }

        val note = when {
            extras.isEmpty() -> ""
            !hasBass && !hasSynth -> " (basse & synthé complétés)"
            !hasBass -> " (basse complétée)"
            else -> " (synthé complété)"
        }
        return plan.copy(
            summary = plan.summary + note,
            actions = plan.actions + extras,
            scriptText = plan.scriptText.ifBlank { helper.scriptText },
            suggestions = if (plan.suggestions.isNotEmpty()) plan.suggestions else helper.suggestions,
        )
    }

    /** Ajoute automatiquement `/no_think` pour éviter les monologues lents sur Qwen 3 mobile. */
    fun optimizeUserPromptForModel(userPrompt: String, modelName: String?, mode: MicroScoreMode): String {
        val modeTag = when (mode) {
            MicroScoreMode.COMPACT_SCORE -> "[Format: grille batterie + basse + synthé]"
            MicroScoreMode.MELODY_CHORDS -> "[Format: mélodie synthé + accords + basse]"
            MicroScoreMode.GROOVE_FAST -> "[Format: tempo + kit + batterie 16 pas]"
        }
        val base = "$userPrompt $modeTag"
        val isQwen3 = modelName?.contains("qwen", ignoreCase = true) == true &&
            modelName.contains("3")
        return if (isQwen3) "$base /no_think" else base
    }

    /** Recommande le meilleur modèle du catalogue en fonction de la RAM réelle du téléphone. */
    fun recommendModelIdForRam(totalRamMb: Long): String = when {
        totalRamMb in 1L..4200L -> "litert-community/Qwen3-0.6B/Qwen3-0.6B_dynamic_wi4b32_afp32.litertlm"
        totalRamMb in 4201L..6800L -> "litert-community/Qwen3-0.6B/Qwen3-0.6B.litertlm"
        totalRamMb > 6800L -> "litert-community/gemma-4-E2B-it-litert-lm/gemma-4-E2B-it.litertlm"
        else -> "litert-community/Qwen3-0.6B/Qwen3-0.6B_dynamic_wi4b32_afp32.litertlm"
    }
}
