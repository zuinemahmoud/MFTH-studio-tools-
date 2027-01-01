package com.example.export

import com.example.data.StudioStateCodec
import com.example.sequencer.DrumKitType
import com.example.sequencer.MAX_BPM
import com.example.sequencer.MAX_STEPS
import com.example.sequencer.MIN_BPM
import com.example.sequencer.PadParams
import com.example.sequencer.PatternData
import com.example.sequencer.ProjectState
import com.example.sequencer.SongEntry
import com.example.sequencer.StepData
import com.example.sequencer.TOTAL_PADS
import com.example.sequencer.TimeSignature
import com.example.sequencer.TrackData
import com.example.sequencer.defaultPadsForKit
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/**
 * Export / Import JSON complet d'un projet PulseForge (.pulseforge.json).
 * Garantie sécurité : aucune clé API, aucun jeton ni secret Keystore n'est jamais inclus.
 */
object ProjectJsonCodec {

    private const val FORMAT_ID = "pulseforge_project"
    private const val FORMAT_VERSION = 2

    fun encode(project: ProjectState): String {
        val root = JSONObject()
        root.put("format", FORMAT_ID)
        root.put("version", FORMAT_VERSION)
        root.put("name", project.name)
        root.put("bpm", project.bpm)
        root.put("swingPercent", project.swingPercent)
        root.put("masterGain", project.masterGain.toDouble())
        root.put("kitId", project.kitType.id)
        root.put("activePatternId", project.activePatternId)
        root.put("songMode", project.songMode)

        val padsArr = JSONArray()
        project.pads.forEach { p ->
            padsArr.put(
                JSONObject().apply {
                    put("padIndex", p.padIndex)
                    put("name", p.name)
                    put("shortName", p.shortName)
                    put("volume", p.volume.toDouble())
                    put("pan", p.pan.toDouble())
                    put("pitchSemitones", p.pitchSemitones)
                    put("pitchCents", p.pitchCents.toDouble())
                    put("muted", p.muted)
                    put("solo", p.solo)
                    p.customSampleId?.let { put("customSampleId", it) }
                },
            )
        }
        root.put("pads", padsArr)

        val patsArr = JSONArray()
        project.patterns.forEach { pat ->
            val tracksArr = JSONArray()
            pat.tracks.forEach { trk ->
                val stepsArr = JSONArray()
                trk.steps.forEach { st ->
                    if (st.active || st.ratchet > 1 || st.probability < 1f || st.microOffset != 0f || st.pitchCents != 0f) {
                        stepsArr.put(
                            JSONObject().apply {
                                put("i", st.index)
                                put("a", st.active)
                                put("v", st.velocity.toDouble())
                                put("p", st.probability.toDouble())
                                put("r", st.ratchet)
                                put("m", st.microOffset.toDouble())
                                put("c", st.pitchCents.toDouble())
                            },
                        )
                    }
                }
                tracksArr.put(
                    JSONObject().apply {
                        put("padIndex", trk.padIndex)
                        put("lengthSteps", trk.lengthSteps)
                        put("steps", stepsArr)
                    },
                )
            }
            patsArr.put(
                JSONObject().apply {
                    put("id", pat.id)
                    put("name", pat.name)
                    put("lengthSteps", pat.lengthSteps)
                    put("sigNum", pat.timeSignature.numerator)
                    put("sigDen", pat.timeSignature.denominator)
                    put("triplets", pat.timeSignature.triplets)
                    put("tracks", tracksArr)
                },
            )
        }
        root.put("patterns", patsArr)

        val songArr = JSONArray()
        project.songChain.forEach { s ->
            songArr.put(
                JSONObject().apply {
                    put("patternId", s.patternId)
                    put("orderIndex", s.orderIndex)
                    put("repeats", s.repeats)
                    put("md", s.muteDrums)
                    put("mb", s.muteBass)
                    put("ms", s.muteSynth)
                },
            )
        }
        root.put("songChain", songArr)

        // Réutilise StudioStateCodec pour basse, synthé, mixeur, rack FX, macros, automation & scènes Live
        root.put("studio", JSONObject(StudioStateCodec.encode(project)))
        return root.toString(2)
    }

    fun decode(jsonStr: String): Result<ProjectState> = runCatching {
        val root = JSONObject(jsonStr)
        val fmt = root.optString("format")
        require(fmt == FORMAT_ID) { "Format de fichier non reconnu (attendu : $FORMAT_ID)." }

        val kit = DrumKitType.fromId(root.optString("kitId", "808"))
        val studioBundle = StudioStateCodec.decode(root.optJSONObject("studio")?.toString())
        val defaultPads = defaultPadsForKit(kit).toMutableList()
        root.optJSONArray("pads")?.let { arr ->
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val idx = obj.optInt("padIndex", -1)
                if (idx in 0 until TOTAL_PADS) {
                    val base = defaultPads[idx]
                    val customId = obj.optString("customSampleId").takeIf { it.isNotBlank() } ?: studioBundle.padSampleIds[idx]
                    defaultPads[idx] = PadParams(
                        padIndex = idx,
                        name = obj.optString("name", base.name),
                        shortName = obj.optString("shortName", base.shortName),
                        volume = obj.optDouble("volume", base.volume.toDouble()).toFloat().coerceIn(0f, 1.5f),
                        pan = obj.optDouble("pan", 0.0).toFloat().coerceIn(-1f, 1f),
                        pitchSemitones = obj.optDouble("pitchSemitones", 0.0).toFloat().coerceIn(-24f, 24f),
                        pitchCents = obj.optDouble("pitchCents", 0.0).toFloat().coerceIn(-100f, 100f),
                        muted = obj.optBoolean("muted", false),
                        solo = obj.optBoolean("solo", false),
                        customSampleId = customId,
                    )
                }
            }
        }

        val patterns = mutableListOf<PatternData>()
        root.optJSONArray("patterns")?.let { arr ->
            for (i in 0 until arr.length()) {
                val po = arr.optJSONObject(i) ?: continue
                val patId = po.optString("id", UUID.randomUUID().toString())
                val patLen = po.optInt("lengthSteps", 16).coerceIn(1, MAX_STEPS)
                val tracks = MutableList(TOTAL_PADS) { pIdx ->
                    TrackData(pIdx, patLen, List(MAX_STEPS) { StepData(it) })
                }
                po.optJSONArray("tracks")?.let { ta ->
                    for (t in 0 until ta.length()) {
                        val to = ta.optJSONObject(t) ?: continue
                        val padIdx = to.optInt("padIndex", -1)
                        if (padIdx !in 0 until TOTAL_PADS) continue
                        val tLen = to.optInt("lengthSteps", patLen).coerceIn(1, MAX_STEPS)
                        val steps = MutableList(MAX_STEPS) { StepData(it) }
                        to.optJSONArray("steps")?.let { sa ->
                            for (s in 0 until sa.length()) {
                                val so = sa.optJSONObject(s) ?: continue
                                val idx = so.optInt("i", -1)
                                if (idx !in 0 until MAX_STEPS) continue
                                steps[idx] = StepData(
                                    index = idx,
                                    active = so.optBoolean("a", false),
                                    velocity = so.optDouble("v", 0.85).toFloat().coerceIn(0.05f, 1f),
                                    probability = so.optDouble("p", 1.0).toFloat().coerceIn(0f, 1f),
                                    ratchet = so.optInt("r", 1).coerceIn(1, 8),
                                    microOffset = so.optDouble("m", 0.0).toFloat().coerceIn(-0.45f, 0.45f),
                                    pitchCents = so.optDouble("c", 0.0).toFloat().coerceIn(-1200f, 1200f),
                                )
                            }
                        }
                        tracks[padIdx] = TrackData(padIdx, tLen, steps)
                    }
                }
                patterns.add(
                    PatternData(
                        id = patId,
                        name = po.optString("name", "Pattern ${i + 1}"),
                        orderIndex = i,
                        lengthSteps = patLen,
                        timeSignature = TimeSignature(
                            numerator = po.optInt("sigNum", 4).coerceIn(1, 16),
                            denominator = po.optInt("sigDen", 4).let { if (it in listOf(2, 4, 8, 16)) it else 4 },
                            triplets = po.optBoolean("triplets", false),
                        ),
                        tracks = tracks,
                    ),
                )
            }
        }
        require(patterns.isNotEmpty()) { "Le projet importé ne contient aucun pattern." }

        val songChain = mutableListOf<SongEntry>()
        root.optJSONArray("songChain")?.let { arr ->
            for (i in 0 until arr.length()) {
                val so = arr.optJSONObject(i) ?: continue
                val orderIdx = so.optInt("orderIndex", i)
                val bundleMute = studioBundle.songSectionMutes.firstOrNull { it.orderIndex == orderIdx || it.orderIndex == i }
                songChain.add(
                    SongEntry(
                        id = UUID.randomUUID().toString(),
                        patternId = so.optString("patternId", ""),
                        orderIndex = orderIdx,
                        repeats = so.optInt("repeats", 1).coerceIn(1, 64),
                        muteDrums = if (so.has("md")) so.optBoolean("md", false) else (bundleMute?.muteDrums == true),
                        muteBass = if (so.has("mb")) so.optBoolean("mb", false) else (bundleMute?.muteBass == true),
                        muteSynth = if (so.has("ms")) so.optBoolean("ms", false) else (bundleMute?.muteSynth == true),
                    ),
                )
            }
        }

        val activeId = root.optString("activePatternId", patterns.first().id).let { id ->
            if (patterns.any { it.id == id }) id else patterns.first().id
        }

        ProjectState(
            id = UUID.randomUUID().toString(),
            name = root.optString("name", "Projet importé").take(64),
            bpm = root.optInt("bpm", 120).coerceIn(MIN_BPM, MAX_BPM),
            swingPercent = root.optInt("swingPercent", 50).coerceIn(50, 75),
            masterGain = root.optDouble("masterGain", 0.85).toFloat().coerceIn(0f, 1.2f),
            kitType = kit,
            pads = defaultPads,
            patterns = patterns,
            activePatternId = activeId,
            songChain = songChain,
            songMode = root.optBoolean("songMode", false),
            bassParams = studioBundle.bassParams,
            bassPattern = studioBundle.bassPattern,
            synthParams = studioBundle.synthParams,
            synthPattern = studioBundle.synthPattern,
            mixerChannels = studioBundle.mixerChannels,
            fxRack = studioBundle.fxRack,
            macros = studioBundle.macros,
            automationPoints = studioBundle.automationPoints,
            liveScenes = studioBundle.liveScenes,
            arrangement = studioBundle.arrangement,
        )
    }
}
