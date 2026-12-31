package com.example.ai

import com.example.core.params.ParameterRegistry
import com.example.fx.FxSlot
import com.example.fx.FxType
import com.example.fx.MixerBus
import com.example.instruments.BassPreset
import com.example.instruments.SynthPreset
import com.example.music.MusicTheory
import com.example.music.MusicalScale
import com.example.sequencer.DrumKitType
import com.example.sequencer.MAX_BPM
import com.example.sequencer.MAX_STEPS
import com.example.sequencer.MIN_BPM
import com.example.sequencer.ProjectState
import com.example.sequencer.TOTAL_PADS
import org.json.JSONArray
import org.json.JSONObject

/**
 * Validateur strict et applicateur atomique des actions IA vers le [ProjectState].
 * Toutes les valeurs sont bornées via [ParameterRegistry] avant toute modification.
 */
object AiActionValidator {

    data class ParsedPlan(
        val summary: String,
        val actions: List<AiAction>,
        val rejectedCount: Int,
        val scriptText: String = "",
        val suggestions: List<AiSuggestionChip> = emptyList(),
    )

    /** Extrait un objet JSON depuis une réponse LLM (retire <think>, Markdown et répare les troncatures). */
    fun extractJsonObject(raw: String): String {
        val noThink = MicroLlmComposer.stripThinkingTags(raw)
        val fenceRegex = Regex("```(?:json)?\\s*(\\{[\\s\\S]*?\\})\\s*```", RegexOption.IGNORE_CASE)
        fenceRegex.find(noThink)?.groupValues?.getOrNull(1)?.let { return it.trim() }

        val start = noThink.indexOf('{')
        if (start < 0) return noThink.trim()

        var depth = 0
        var inString = false
        var escaped = false
        for (i in start until noThink.length) {
            val ch = noThink[i]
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
            if (ch == '{') depth++
            else if (ch == '}') {
                depth--
                if (depth == 0) {
                    return noThink.substring(start, i + 1).trim()
                }
            }
        }
        // JSON tronqué (accolade externe non fermée) : conserve tout jusqu'à la fin pour réparation
        return noThink.substring(start).trim()
    }

    /** Parse et valide strictement un plan JSON structuré (notation compacte micro-LLM ou liste d'actions). */
    fun parseAndValidateJson(rawText: String): Result<ParsedPlan> = runCatching {
        val extracted = extractJsonObject(rawText)
        val root = runCatching { JSONObject(extracted) }.getOrElse {
            JSONObject(MicroLlmComposer.repairJsonString(extracted))
        }
        val compactPlan = if (MicroLlmComposer.hasCompactKeys(root)) {
            MicroLlmComposer.parseCompactObject(root)
        } else null

        val arr = root.optJSONArray("actions") ?: JSONArray()
        val summary = root.optString("summary")
            .ifBlank { root.optString("s") }
            .ifBlank { compactPlan?.summary.orEmpty() }
            .trim()
            .take(280)
            .ifBlank { "Plan d'actions prêt à appliquer." }
        val scriptText = root.optString("script")
            .ifBlank { root.optString("arrangement") }
            .ifBlank { compactPlan?.scriptText.orEmpty() }
            .trim()
            .take(1500)
        val parsedSuggestions = parseSuggestionsArray(root.optJSONArray("suggestions"))
        val suggestions = if (parsedSuggestions.isNotEmpty()) parsedSuggestions else compactPlan?.suggestions.orEmpty()

        val valid = ArrayList<AiAction>(arr.length().coerceAtMost(128))
        var rejected = 0

        for (i in 0 until arr.length().coerceAtMost(128)) {
            val obj = arr.optJSONObject(i)
            if (obj == null) {
                rejected++
                continue
            }
            val parsed = parseSingleAction(obj)
            if (parsed != null) valid.add(parsed) else rejected++
        }
        val combined = (compactPlan?.actions.orEmpty()) + valid
        ParsedPlan(
            summary = summary,
            actions = combined,
            rejectedCount = rejected + (compactPlan?.rejectedCount ?: 0),
            scriptText = scriptText,
            suggestions = suggestions,
        )
    }

    internal fun parseSuggestionsArray(arr: JSONArray?): List<AiSuggestionChip> {
        if (arr == null) return emptyList()
        val out = mutableListOf<AiSuggestionChip>()
        for (i in 0 until arr.length().coerceAtMost(4)) {
            when (val item = arr.opt(i)) {
                is JSONObject -> {
                    val label = item.optString("label").trim().take(36)
                    val prompt = item.optString("prompt").trim().take(240)
                    if (label.isNotEmpty() && prompt.isNotEmpty()) {
                        out.add(AiSuggestionChip(label, prompt))
                    }
                }
                is String -> {
                    val clean = item.trim()
                    if (clean.isNotEmpty()) {
                        out.add(AiSuggestionChip(clean.take(28), clean.take(240)))
                    }
                }
            }
        }
        return out
    }

    private fun safeFiniteFloat(obj: JSONObject, key: String, defaultValue: Float, min: Float, max: Float): Float {
        val raw = obj.optDouble(key, defaultValue.toDouble()).toFloat()
        return if (raw.isFinite()) raw.coerceIn(min, max) else defaultValue.coerceIn(min, max)
    }

    private fun clampFinite(value: Float, defaultValue: Float, min: Float, max: Float): Float =
        if (value.isFinite()) value.coerceIn(min, max) else defaultValue.coerceIn(min, max)

    private fun parseSingleAction(obj: JSONObject): AiAction? {
        return when (obj.optString("type").trim().lowercase()) {
            "set_tempo", "tempo" -> {
                if (!obj.has("bpm")) return null
                AiAction.SetTempo(obj.optInt("bpm", 120).coerceIn(MIN_BPM, MAX_BPM))
            }
            "set_swing", "swing" -> {
                if (!obj.has("swing")) return null
                AiAction.SetSwing(obj.optInt("swing", 50).coerceIn(50, 75))
            }
            "set_kit", "kit" -> {
                val id = obj.optString("kit_id").trim().lowercase()
                val kit = DrumKitType.entries.firstOrNull { it.id == id } ?: return null
                AiAction.SetKit(kit)
            }
            "set_bass_preset" -> {
                val id = obj.optString("preset_id").trim().lowercase()
                val preset = BassPreset.entries.firstOrNull { it.id == id } ?: return null
                AiAction.SetBassPreset(preset)
            }
            "set_synth_preset" -> {
                val id = obj.optString("preset_id").trim().lowercase()
                val preset = SynthPreset.entries.firstOrNull { it.id == id } ?: return null
                AiAction.SetSynthPreset(preset)
            }
            "set_scale" -> {
                val scaleId = obj.optString("scale_id").trim().lowercase()
                val scale = MusicalScale.entries.firstOrNull { it.id == scaleId } ?: return null
                val root = obj.optInt("root_note", 0).coerceIn(0, 11)
                AiAction.SetScale(root, scale)
            }
            "set_param" -> {
                val pid = obj.optString("param_id").trim()
                val desc = ParameterRegistry.get(pid) ?: return null
                if (!obj.has("value")) return null
                val v = safeFiniteFloat(obj, "value", 0.5f, 0f, 1f)
                AiAction.SetParameter(pid, v, desc.label)
            }
            "set_drum_step" -> {
                val pad = obj.optInt("pad_index", -1)
                val step = obj.optInt("step_index", -1)
                if (pad !in 0 until TOTAL_PADS || step !in 0 until MAX_STEPS) return null
                val active = obj.optBoolean("active", true)
                val vel = safeFiniteFloat(obj, "velocity", 0.85f, 0.1f, 1f)
                AiAction.SetDrumStep(pad, step, active, vel)
            }
            "clear_track" -> {
                val pad = obj.optInt("pad_index", -1)
                if (pad !in 0 until TOTAL_PADS) return null
                AiAction.ClearTrack(pad)
            }
            "set_bass_step" -> {
                val step = obj.optInt("step_index", -1)
                if (step !in 0 until MAX_STEPS) return null
                val active = obj.optBoolean("active", true)
                val midi = obj.optInt("midi_note", 36).coerceIn(24, 64)
                val accent = obj.optBoolean("accent", false)
                val slide = obj.optBoolean("slide", false)
                val vel = safeFiniteFloat(obj, "velocity", 0.85f, 0.1f, 1f)
                val gate = safeFiniteFloat(obj, "gate", 0.85f, 0.2f, 4.0f)
                AiAction.SetBassStep(step, active, midi, accent, slide, vel, gate)
            }
            "set_synth_step" -> {
                val step = obj.optInt("step_index", -1)
                if (step !in 0 until MAX_STEPS) return null
                val active = obj.optBoolean("active", true)
                val deg = obj.optInt("chord_degree", 0).coerceIn(0, 6)
                val isChord = obj.optBoolean("is_chord", true)
                val vel = safeFiniteFloat(obj, "velocity", 0.78f, 0.1f, 1f)
                val gate = safeFiniteFloat(obj, "gate", 2.0f, 0.25f, 8.0f)
                AiAction.SetSynthStep(step, active, deg, isChord, vel, gate)
            }
            "set_fx_bypass" -> {
                val busId = obj.optString("bus_id").trim().lowercase()
                val fxId = obj.optString("fx_type").trim().lowercase()
                val bus = MixerBus.entries.firstOrNull { it.id == busId } ?: return null
                val fx = FxType.entries.firstOrNull { it.id == fxId } ?: return null
                AiAction.SetFxBypass(bus, fx, obj.optBoolean("bypass", false))
            }
            "set_mixer_volume" -> {
                val busId = obj.optString("bus_id").trim().lowercase()
                val bus = MixerBus.entries.firstOrNull { it.id == busId } ?: return null
                val vol = safeFiniteFloat(obj, "volume", 0.85f, 0f, 1.2f)
                AiAction.SetMixerVolume(bus, vol)
            }
            "assign_library_sample" -> {
                val sampleId = obj.optString("sample_id").trim()
                val sampleName = obj.optString("sample_name").trim().ifBlank { sampleId }
                val pad = obj.optInt("pad_index", -1)
                if (sampleId.isBlank() || pad !in 0 until TOTAL_PADS) return null
                AiAction.AssignLibrarySample(sampleId, sampleName.take(24), pad)
            }
            "set_target_duration" -> {
                val sec = obj.optInt("duration_seconds", 0).coerceIn(8, 600)
                val arrangement = obj.optString("arrangement").trim().take(80)
                AiAction.SetTargetDuration(sec, arrangement.ifBlank { "${sec}s structurées" })
            }
            "set_mastering_profile" -> {
                val profileId = obj.optString("profile_id").trim().lowercase()
                val profile = MasteringProfile.entries.firstOrNull { it.id == profileId } ?: return null
                AiAction.SetMasteringProfile(profile)
            }
            "trigger_live_macro" -> {
                val macroId = obj.optString("macro_id").trim().lowercase()
                val macro = InstantLiveMacro.entries.firstOrNull { it.id == macroId } ?: return null
                AiAction.TriggerLiveMacro(macro)
            }
            "set_pattern_length", "pattern_length" -> {
                val rawLen = obj.optInt("length_steps", obj.optInt("length", 16))
                val snapped = when {
                    rawLen >= 48 -> 64
                    rawLen >= 24 -> 32
                    else -> 16
                }
                AiAction.SetPatternLength(snapped)
            }
            else -> null
        }
    }

    /** Applique atomiquement une liste d'actions validées sur un [ProjectState]. */
    fun applyActions(project: ProjectState, actions: List<AiAction>): ProjectState {
        var current = project
        for (action in actions) {
            current = when (action) {
                is AiAction.SetTempo -> current.copy(bpm = action.bpm.coerceIn(MIN_BPM, MAX_BPM))
                is AiAction.SetSwing -> current.copy(swingPercent = action.swingPercent.coerceIn(50, 75))
                is AiAction.SetKit -> current.copy(kitType = action.kit)
                is AiAction.SetBassPreset -> current.copy(
                    bassParams = action.preset.params(current.bassParams.rootNote, current.bassParams.scale),
                )
                is AiAction.SetSynthPreset -> current.copy(
                    synthParams = action.preset.params(current.synthParams.rootNote, current.synthParams.scale),
                )
                is AiAction.SetScale -> {
                    val safeRoot = ((action.rootNote % 12) + 12) % 12
                    current.copy(
                        bassParams = current.bassParams.copy(rootNote = safeRoot, scale = action.scale),
                        synthParams = current.synthParams.copy(rootNote = safeRoot, scale = action.scale),
                    )
                }
                is AiAction.SetParameter -> ParameterRegistry.applyNormalizedToProject(
                    current,
                    action.paramId,
                    clampFinite(action.normalizedValue, 0.5f, 0f, 1f),
                )
                is AiAction.SetDrumStep -> {
                    val pat = current.activePattern ?: continue
                    val tracks = pat.tracks.toMutableList()
                    if (action.padIndex !in tracks.indices) continue
                    val trk = tracks[action.padIndex]
                    val steps = trk.steps.toMutableList()
                    if (action.stepIndex !in steps.indices) continue
                    steps[action.stepIndex] = steps[action.stepIndex].copy(
                        active = action.active,
                        velocity = clampFinite(action.velocity, 0.85f, 0.1f, 1f),
                    )
                    tracks[action.padIndex] = trk.copy(steps = steps)
                    val updatedPat = pat.copy(tracks = tracks)
                    current.copy(patterns = current.patterns.map { if (it.id == updatedPat.id) updatedPat else it })
                }
                is AiAction.ClearTrack -> {
                    val pat = current.activePattern ?: continue
                    val tracks = pat.tracks.toMutableList()
                    if (action.padIndex !in tracks.indices) continue
                    val trk = tracks[action.padIndex]
                    tracks[action.padIndex] = trk.copy(steps = trk.steps.map { it.copy(active = false) })
                    val updatedPat = pat.copy(tracks = tracks)
                    current.copy(patterns = current.patterns.map { if (it.id == updatedPat.id) updatedPat else it })
                }
                is AiAction.SetBassStep -> {
                    val steps = current.bassPattern.steps.toMutableList()
                    if (action.stepIndex !in steps.indices) continue
                    val (qMidi, qCents) = if (current.bassParams.scaleLock) {
                        MusicTheory.quantizeMidiToScale(action.midiNote, current.bassParams.rootNote, current.bassParams.scale)
                    } else action.midiNote to 0f
                    steps[action.stepIndex] = steps[action.stepIndex].copy(
                        active = action.active,
                        midiNote = qMidi,
                        centsOffset = qCents,
                        velocity = clampFinite(action.velocity, 0.85f, 0.1f, 1f),
                        accent = action.accent,
                        slide = action.slide,
                        gateSteps = clampFinite(action.gateSteps, 0.85f, 0.2f, 4.0f),
                    )
                    current.copy(bassPattern = current.bassPattern.copy(steps = steps))
                }
                is AiAction.SetSynthStep -> {
                    val steps = current.synthPattern.steps.toMutableList()
                    if (action.stepIndex !in steps.indices) continue
                    steps[action.stepIndex] = steps[action.stepIndex].copy(
                        active = action.active,
                        chordDegree = action.chordDegree.coerceIn(0, 6),
                        isChord = action.isChord,
                        velocity = clampFinite(action.velocity, 0.78f, 0.1f, 1f),
                        gateSteps = clampFinite(action.gateSteps, 2.0f, 0.25f, 8.0f),
                    )
                    current.copy(synthPattern = current.synthPattern.copy(steps = steps))
                }
                is AiAction.SetFxBypass -> {
                    val rack = current.fxRack.toMutableMap()
                    val list = rack[action.bus].orEmpty().toMutableList()
                    val idx = list.indexOfFirst { it.type == action.fxType }
                    if (idx >= 0) {
                        list[idx] = list[idx].copy(bypass = action.bypass)
                    } else if (list.isNotEmpty()) {
                        list[list.lastIndex] = list.last().copy(type = action.fxType, bypass = action.bypass)
                    } else {
                        list.add(FxSlot("fx_ai_${action.bus.id}", action.fxType, bypass = action.bypass))
                    }
                    rack[action.bus] = list
                    current.copy(fxRack = rack)
                }
                is AiAction.SetMixerVolume -> {
                    val safeVol = clampFinite(action.volume, 0.85f, 0f, 1.2f)
                    val channels = current.mixerChannels.map { ch ->
                        if (ch.bus == action.bus) ch.copy(volume = safeVol) else ch
                    }
                    val mg = if (action.bus == MixerBus.MASTER) safeVol else current.masterGain
                    current.copy(mixerChannels = channels, masterGain = mg)
                }
                is AiAction.AssignLibrarySample -> {
                    val shortName = action.sampleName.uppercase()
                        .replace(Regex("[^A-Z0-9]"), "")
                        .take(6)
                        .ifBlank { "LIB" }
                    current.copy(
                        pads = current.pads.map { p ->
                            if (p.padIndex == action.padIndex) {
                                p.copy(
                                    name = action.sampleName.take(18),
                                    shortName = shortName,
                                    customSampleId = action.sampleId,
                                )
                            } else p
                        },
                    )
                }
                is AiAction.SetTargetDuration -> {
                    val pat = current.activePattern ?: current.patterns.firstOrNull()
                    if (pat == null) {
                        current
                    } else {
                        val safeSec = action.durationSeconds.coerceIn(8, 600)
                        val barSec = (60.0 / current.bpm.coerceIn(MIN_BPM, MAX_BPM)) * pat.timeSignature.numerator.coerceAtLeast(1)
                        val barsNeeded = kotlin.math.ceil(safeSec / barSec.coerceAtLeast(0.5))
                            .toInt()
                            .coerceIn(1, 64)
                        val songList = listOf(
                            com.example.sequencer.SongEntry(
                                id = "ai_song_${pat.id}",
                                patternId = pat.id,
                                orderIndex = 0,
                                repeats = barsNeeded,
                            ),
                        )
                        current.copy(songChain = songList, songMode = safeSec >= 20)
                    }
                }
                is AiAction.SetMasteringProfile -> {
                    applyMasteringProfile(current, action.profile)
                }
                is AiAction.TriggerLiveMacro -> {
                    com.example.live.StudioQuickTransforms.applyInstantMacro(current, action.macro)
                }
                is AiAction.SetPatternLength -> {
                    com.example.live.StudioQuickTransforms.syncAllModuleLengths(current, action.lengthSteps)
                }
            }
        }
        return current
    }

    private fun applyMasteringProfile(project: ProjectState, profile: MasteringProfile): ProjectState {
        val rack = project.fxRack.toMutableMap()
        val masterList = rack[MixerBus.MASTER].orEmpty().toMutableList()

        fun upsertFx(list: MutableList<FxSlot>, type: FxType, bypass: Boolean, v1: Float, v2: Float, mix: Float) {
            val idx = list.indexOfFirst { it.type == type }
            val slot = if (idx >= 0) {
                list[idx].copy(bypass = bypass, p1 = v1, p2 = v2, mix = mix)
            } else {
                FxSlot("fx_master_${type.id}", type, bypass = bypass, p1 = v1, p2 = v2, mix = mix)
            }
            if (idx >= 0) list[idx] = slot else list.add(slot)
        }

        when (profile) {
            MasteringProfile.PUNCHY_CLUB -> {
                upsertFx(masterList, FxType.EQ3, bypass = false, v1 = 0.62f, v2 = 0.56f, mix = 1f)
                upsertFx(masterList, FxType.COMPRESSOR, bypass = false, v1 = 0.58f, v2 = 0.45f, mix = 0.85f)
            }
            MasteringProfile.WARM_ANALOG -> {
                upsertFx(masterList, FxType.EQ3, bypass = false, v1 = 0.60f, v2 = 0.44f, mix = 0.9f)
                upsertFx(masterList, FxType.COMPRESSOR, bypass = false, v1 = 0.42f, v2 = 0.65f, mix = 0.72f)
            }
            MasteringProfile.LOFI_TAPE -> {
                upsertFx(masterList, FxType.EQ3, bypass = false, v1 = 0.55f, v2 = 0.28f, mix = 0.95f)
                upsertFx(masterList, FxType.COMPRESSOR, bypass = false, v1 = 0.50f, v2 = 0.70f, mix = 0.75f)
            }
            MasteringProfile.RADIO_LOUD -> {
                upsertFx(masterList, FxType.EQ3, bypass = false, v1 = 0.58f, v2 = 0.66f, mix = 1f)
                upsertFx(masterList, FxType.COMPRESSOR, bypass = false, v1 = 0.75f, v2 = 0.35f, mix = 0.95f)
            }
            MasteringProfile.CLEAN_WIDE -> {
                upsertFx(masterList, FxType.EQ3, bypass = false, v1 = 0.52f, v2 = 0.54f, mix = 0.7f)
                upsertFx(masterList, FxType.COMPRESSOR, bypass = true, v1 = 0.3f, v2 = 0.5f, mix = 0.5f)
            }
        }
        rack[MixerBus.MASTER] = masterList
        return project.copy(masterGain = profile.masterGain, fxRack = rack)
    }

    /**
     * Filtre les actions IA en ignorant celles qui ciblent une piste verrouillée en mode « Manuel ».
     * Retourne `(actionsAutorisées, nombreIgnorées)`.
     */
    fun filterByLockedTracks(
        actions: List<AiAction>,
        lockedTracks: Set<TrackAiLock>,
    ): Pair<List<AiAction>, Int> {
        if (lockedTracks.isEmpty() || actions.isEmpty()) return actions to 0
        val allowed = ArrayList<AiAction>(actions.size)
        var skipped = 0
        actions.forEach { action ->
            val target = action.targetTrackLock()
            if (target != null && target in lockedTracks) {
                skipped++
            } else {
                allowed.add(action)
            }
        }
        return allowed to skipped
    }
}
