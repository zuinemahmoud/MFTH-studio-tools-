package com.example.data

import com.example.core.AppErrorLog
import com.example.fx.AutomationPoint
import com.example.fx.FxSlot
import com.example.fx.FxType
import com.example.fx.MacroSlot
import com.example.fx.MixerBus
import com.example.fx.MixerChannel
import com.example.fx.defaultFxRack
import com.example.fx.defaultMacros
import com.example.fx.defaultMixerChannels
import com.example.instruments.ArpMode
import com.example.instruments.BassParams
import com.example.instruments.BassPattern
import com.example.instruments.BassStep
import com.example.instruments.FilterMode
import com.example.instruments.ModDest
import com.example.instruments.ModSlot
import com.example.instruments.ModSource
import com.example.instruments.SynthParams
import com.example.instruments.SynthPattern
import com.example.instruments.SynthStep
import com.example.instruments.WaveType
import com.example.instruments.createStarterBassPattern
import com.example.instruments.createStarterSynthPattern
import com.example.music.MusicalScale
import com.example.sequencer.MAX_STEPS
import com.example.sequencer.ProjectState
import org.json.JSONArray
import org.json.JSONObject

data class SongSectionMuteState(
    val entryId: String = "",
    val orderIndex: Int = 0,
    val muteDrums: Boolean = false,
    val muteBass: Boolean = false,
    val muteSynth: Boolean = false,
)

data class StudioBundle(
    val bassParams: BassParams = BassParams(),
    val bassPattern: BassPattern = createStarterBassPattern(),
    val synthParams: SynthParams = SynthParams(),
    val synthPattern: SynthPattern = createStarterSynthPattern(),
    val mixerChannels: List<MixerChannel> = defaultMixerChannels(),
    val fxRack: Map<MixerBus, List<FxSlot>> = defaultFxRack(),
    val macros: List<MacroSlot> = defaultMacros(),
    val automationPoints: List<AutomationPoint> = emptyList(),
    val liveScenes: List<com.example.live.LiveScene> = com.example.live.defaultLiveScenes(),
    val padSampleIds: Map<Int, String> = emptyMap(),
    val songSectionMutes: List<SongSectionMuteState> = emptyList(),
    val arrangement: com.example.arranger.ArrangementState? = null,
)

/**
 * Sérialisation compacte JSON (org.json intégré Android) pour les réglages Phase 2.
 */
object StudioStateCodec {
    fun encode(project: ProjectState): String {
        val root = JSONObject()
        root.put("bassParams", encodeBassParams(project.bassParams))
        root.put("bassPattern", encodeBassPattern(project.bassPattern))
        root.put("synthParams", encodeSynthParams(project.synthParams))
        root.put("synthPattern", encodeSynthPattern(project.synthPattern))

        val mixArr = JSONArray()
        project.mixerChannels.forEach { ch ->
            mixArr.put(
                JSONObject()
                    .put("bus", ch.bus.id)
                    .put("vol", ch.volume.toDouble())
                    .put("pan", ch.pan.toDouble())
                    .put("m", ch.muted)
                    .put("s", ch.solo)
                    .put("sa", ch.sendA.toDouble())
                    .put("sb", ch.sendB.toDouble()),
            )
        }
        root.put("mixer", mixArr)

        val fxObj = JSONObject()
        project.fxRack.forEach { (bus, slots) ->
            val arr = JSONArray()
            slots.forEach { sl ->
                arr.put(
                    JSONObject()
                        .put("id", sl.id)
                        .put("type", sl.type.id)
                        .put("bp", sl.bypass)
                        .put("mix", sl.mix.toDouble())
                        .put("p1", sl.p1.toDouble())
                        .put("p2", sl.p2.toDouble())
                        .put("pi", sl.presetIndex),
                )
            }
            fxObj.put(bus.id, arr)
        }
        root.put("fx", fxObj)

        val macArr = JSONArray()
        project.macros.forEach { m ->
            macArr.put(
                JSONObject()
                    .put("i", m.index)
                    .put("l", m.label)
                    .put("t", m.targetParamId)
                    .put("v", m.value.toDouble()),
            )
        }
        root.put("macros", macArr)

        val autoArr = JSONArray()
        project.automationPoints.forEach { a ->
            autoArr.put(
                JSONObject()
                    .put("s", a.stepIndex)
                    .put("p", a.paramId)
                    .put("v", a.value.toDouble()),
            )
        }
        root.put("auto", autoArr)

        val scArr = JSONArray()
        project.liveScenes.forEach { sc ->
            val mBuses = JSONArray()
            sc.mutedBuses.forEach { mBuses.put(it) }
            val fxM = JSONArray()
            sc.activeFxMaster.forEach { fxM.put(it) }
            val macV = JSONArray()
            sc.macroValues.forEach { macV.put(it.toDouble()) }
            scArr.put(
                JSONObject()
                    .put("i", sc.index)
                    .put("n", sc.name)
                    .put("pid", sc.patternId)
                    .put("bpm", sc.bpm)
                    .put("sw", sc.swingPercent)
                    .put("mb", mBuses)
                    .put("fx", fxM)
                    .put("mv", macV)
                    .put("pop", sc.populated),
            )
        }
        root.put("scenes", scArr)

        val padSamplesObj = JSONObject()
        project.pads.forEach { p ->
            p.customSampleId?.let { id ->
                if (id.isNotBlank()) padSamplesObj.put(p.padIndex.toString(), id)
            }
        }
        root.put("padSamples", padSamplesObj)

        val songMutesArr = JSONArray()
        project.songChain.sortedBy { it.orderIndex }.forEachIndexed { idx, s ->
            if (s.muteDrums || s.muteBass || s.muteSynth) {
                songMutesArr.put(
                    JSONObject()
                        .put("id", s.id)
                        .put("i", idx)
                        .put("d", s.muteDrums)
                        .put("b", s.muteBass)
                        .put("s", s.muteSynth),
                )
            }
        }
        root.put("songMutes", songMutesArr)
        root.put("schemaVersion", com.example.arranger.ARRANGER_SCHEMA_VERSION)
        project.arrangement?.let { arr ->
            root.put("arrangement", com.example.arranger.ArrangerCodec.encode(arr))
        }

        return root.toString()
    }

    fun decode(json: String?): StudioBundle {
        if (json.isNullOrBlank()) return StudioBundle()
        return try {
            val root = JSONObject(json)
            val bassParams = root.optJSONObject("bassParams")?.let(::decodeBassParams) ?: BassParams()
            val bassPattern = root.optJSONObject("bassPattern")?.let(::decodeBassPattern) ?: createStarterBassPattern()
            val synthParams = root.optJSONObject("synthParams")?.let(::decodeSynthParams) ?: SynthParams()
            val synthPattern = root.optJSONObject("synthPattern")?.let(::decodeSynthPattern) ?: createStarterSynthPattern()

            val mixer = root.optJSONArray("mixer")?.let { arr ->
                (0 until arr.length()).map { idx ->
                    val o = arr.getJSONObject(idx)
                    MixerChannel(
                        bus = MixerBus.fromId(o.optString("bus", "master")),
                        volume = o.optDouble("vol", 0.85).toFloat(),
                        pan = o.optDouble("pan", 0.0).toFloat(),
                        muted = o.optBoolean("m", false),
                        solo = o.optBoolean("s", false),
                        sendA = o.optDouble("sa", 0.1).toFloat(),
                        sendB = o.optDouble("sb", 0.1).toFloat(),
                    )
                }
            }?.takeIf { it.size == 4 } ?: defaultMixerChannels()

            val fxRack = root.optJSONObject("fx")?.let { fxObj ->
                buildMap {
                    MixerBus.entries.forEach { bus ->
                        val arr = fxObj.optJSONArray(bus.id)
                        if (arr != null) {
                            put(
                                bus,
                                (0 until arr.length()).map { idx ->
                                    val o = arr.getJSONObject(idx)
                                    val t = FxType.fromId(o.optString("type", "reverb"))
                                    FxSlot(
                                        id = o.optString("id", "fx_${bus.id}_$idx"),
                                        type = t,
                                        bypass = o.optBoolean("bp", true),
                                        mix = o.optDouble("mix", 0.4).toFloat(),
                                        p1 = o.optDouble("p1", t.defaultP1.toDouble()).toFloat(),
                                        p2 = o.optDouble("p2", t.defaultP2.toDouble()).toFloat(),
                                        presetIndex = o.optInt("pi", 0),
                                    )
                                },
                            )
                        }
                    }
                }
            }?.takeIf { it.isNotEmpty() } ?: defaultFxRack()

            val macros = root.optJSONArray("macros")?.let { arr ->
                (0 until arr.length()).map { idx ->
                    val o = arr.getJSONObject(idx)
                    MacroSlot(
                        index = o.optInt("i", idx),
                        label = o.optString("l", "Macro ${idx + 1}"),
                        targetParamId = o.optString("t", ""),
                        value = o.optDouble("v", 0.5).toFloat(),
                    )
                }
            }?.takeIf { it.size == 8 } ?: defaultMacros()

            val autos = root.optJSONArray("auto")?.let { arr ->
                (0 until arr.length()).map { idx ->
                    val o = arr.getJSONObject(idx)
                    AutomationPoint(
                        stepIndex = o.optInt("s", 0),
                        paramId = o.optString("p", ""),
                        value = o.optDouble("v", 0.5).toFloat(),
                    )
                }
            }.orEmpty()

            val scenes = root.optJSONArray("scenes")?.let { arr ->
                (0 until arr.length()).map { idx ->
                    val o = arr.getJSONObject(idx)
                    val mbArr = o.optJSONArray("mb") ?: JSONArray()
                    val muted = (0 until mbArr.length()).mapNotNull { mbArr.optString(it).takeIf { s -> s.isNotEmpty() } }.toSet()
                    val fxArr = o.optJSONArray("fx") ?: JSONArray()
                    val activeFx = (0 until fxArr.length()).mapNotNull { fxArr.optString(it).takeIf { s -> s.isNotEmpty() } }
                    val mvArr = o.optJSONArray("mv") ?: JSONArray()
                    val macVals = (0 until mvArr.length()).map { mvArr.optDouble(it, 0.5).toFloat() }
                    com.example.live.LiveScene(
                        index = o.optInt("i", idx),
                        name = o.optString("n", "Scène ${idx + 1}"),
                        patternId = o.optString("pid", ""),
                        bpm = o.optInt("bpm", 120),
                        swingPercent = o.optInt("sw", 50),
                        mutedBuses = muted,
                        activeFxMaster = activeFx,
                        macroValues = macVals,
                        populated = o.optBoolean("pop", false),
                    )
                }
            }?.takeIf { it.isNotEmpty() } ?: com.example.live.defaultLiveScenes()

            val padSamples = root.optJSONObject("padSamples")?.let { pObj ->
                val keys = pObj.keys()
                buildMap {
                    while (keys.hasNext()) {
                        val k = keys.next()
                        val padIdx = k.toIntOrNull()
                        val sampleId = pObj.optString(k).trim()
                        if (padIdx != null && sampleId.isNotEmpty()) {
                            put(padIdx, sampleId)
                        }
                    }
                }
            } ?: emptyMap()

            val songMutes = root.optJSONArray("songMutes")?.let { arr ->
                (0 until arr.length()).mapNotNull { idx ->
                    val o = arr.optJSONObject(idx) ?: return@mapNotNull null
                    SongSectionMuteState(
                        entryId = o.optString("id", ""),
                        orderIndex = o.optInt("i", idx),
                        muteDrums = o.optBoolean("d", false),
                        muteBass = o.optBoolean("b", false),
                        muteSynth = o.optBoolean("s", false),
                    )
                }
            }.orEmpty()

            val arrangement = com.example.arranger.ArrangerCodec.decode(root.optJSONObject("arrangement"))

            StudioBundle(bassParams, bassPattern, synthParams, synthPattern, mixer, fxRack, macros, autos, scenes, padSamples, songMutes, arrangement)
        } catch (err: Exception) {
            AppErrorLog.warn("StudioStateCodec", "État studio corrompu ou illisible, repli par défaut", err.message.orEmpty())
            StudioBundle()
        }
    }

    private fun encodeBassParams(p: BassParams) = JSONObject()
        .put("presetId", p.presetId)
        .put("wave", p.wave.id)
        .put("sub", p.subLevel.toDouble())
        .put("cut", p.cutoffHz.toDouble())
        .put("res", p.resonance.toDouble())
        .put("drv", p.drive.toDouble())
        .put("gld", p.glideMs.toDouble())
        .put("leg", p.legato)
        .put("aa", p.ampAttackMs.toDouble())
        .put("ad", p.ampDecayMs.toDouble())
        .put("as", p.ampSustain.toDouble())
        .put("ar", p.ampReleaseMs.toDouble())
        .put("fe", p.filterEnvAmount.toDouble())
        .put("fd", p.filterDecayMs.toDouble())
        .put("lr", p.lfoRateHz.toDouble())
        .put("la", p.lfoAmount.toDouble())
        .put("vol", p.volume.toDouble())
        .put("lock", p.scaleLock)
        .put("root", p.rootNote)
        .put("scale", p.scale.id)

    private fun decodeBassParams(o: JSONObject) = BassParams(
        presetId = o.optString("presetId", "acid"),
        wave = WaveType.fromId(o.optString("wave", "saw")),
        subLevel = o.optDouble("sub", 0.35).toFloat(),
        cutoffHz = o.optDouble("cut", 1400.0).toFloat(),
        resonance = o.optDouble("res", 0.42).toFloat(),
        drive = o.optDouble("drv", 0.25).toFloat(),
        glideMs = o.optDouble("gld", 45.0).toFloat(),
        legato = o.optBoolean("leg", true),
        ampAttackMs = o.optDouble("aa", 4.0).toFloat(),
        ampDecayMs = o.optDouble("ad", 260.0).toFloat(),
        ampSustain = o.optDouble("as", 0.45).toFloat(),
        ampReleaseMs = o.optDouble("ar", 80.0).toFloat(),
        filterEnvAmount = o.optDouble("fe", 0.65).toFloat(),
        filterDecayMs = o.optDouble("fd", 210.0).toFloat(),
        lfoRateHz = o.optDouble("lr", 2.0).toFloat(),
        lfoAmount = o.optDouble("la", 0.08).toFloat(),
        volume = o.optDouble("vol", 0.85).toFloat(),
        scaleLock = o.optBoolean("lock", true),
        rootNote = o.optInt("root", 0),
        scale = MusicalScale.fromId(o.optString("scale", "minor")),
    )

    private fun encodeBassPattern(pat: BassPattern): JSONObject {
        val steps = JSONArray()
        pat.steps.filter { it.active }.forEach { s ->
            steps.put(
                JSONObject()
                    .put("i", s.index)
                    .put("m", s.midiNote)
                    .put("c", s.centsOffset.toDouble())
                    .put("v", s.velocity.toDouble())
                    .put("a", s.accent)
                    .put("sl", s.slide)
                    .put("g", s.gateSteps.toDouble()),
            )
        }
        return JSONObject().put("len", pat.safeLength).put("steps", steps)
    }

    private fun decodeBassPattern(o: JSONObject): BassPattern {
        val len = o.optInt("len", 16)
        val steps = MutableList(MAX_STEPS) { BassStep(index = it) }
        val arr = o.optJSONArray("steps")
        if (arr != null) {
            for (k in 0 until arr.length()) {
                val s = arr.getJSONObject(k)
                val idx = s.optInt("i", -1)
                if (idx in 0 until MAX_STEPS) {
                    steps[idx] = BassStep(
                        index = idx,
                        active = true,
                        midiNote = s.optInt("m", 36),
                        centsOffset = s.optDouble("c", 0.0).toFloat(),
                        velocity = s.optDouble("v", 0.85).toFloat(),
                        accent = s.optBoolean("a", false),
                        slide = s.optBoolean("sl", false),
                        gateSteps = s.optDouble("g", 0.8).toFloat(),
                    )
                }
            }
        }
        return BassPattern(len, steps)
    }

    private fun encodeSynthParams(p: SynthParams): JSONObject {
        val mods = JSONArray()
        p.modSlots.forEach { m ->
            mods.put(JSONObject().put("s", m.source.id).put("d", m.dest.id).put("a", m.amount.toDouble()))
        }
        return JSONObject()
            .put("presetId", p.presetId)
            .put("o1", p.osc1Wave.id)
            .put("o2", p.osc2Wave.id)
            .put("mix", p.oscMix.toDouble())
            .put("o2s", p.osc2Semi)
            .put("sub", p.subLevel.toDouble())
            .put("nz", p.noiseLevel.toDouble())
            .put("uni", p.unisonVoices)
            .put("det", p.detuneCents.toDouble())
            .put("fm", p.filterMode.id)
            .put("cut", p.cutoffHz.toDouble())
            .put("res", p.resonance.toDouble())
            .put("e1a", p.env1AttackMs.toDouble())
            .put("e1d", p.env1DecayMs.toDouble())
            .put("e1s", p.env1Sustain.toDouble())
            .put("e1r", p.env1ReleaseMs.toDouble())
            .put("e2a", p.env2AttackMs.toDouble())
            .put("e2d", p.env2DecayMs.toDouble())
            .put("e2s", p.env2Sustain.toDouble())
            .put("e2r", p.env2ReleaseMs.toDouble())
            .put("e2f", p.env2FilterAmt.toDouble())
            .put("l1d", p.lfo1SyncDiv.toDouble())
            .put("l1a", p.lfo1Amount.toDouble())
            .put("l2d", p.lfo2SyncDiv.toDouble())
            .put("l2a", p.lfo2Amount.toDouble())
            .put("mods", mods)
            .put("arp", p.arpMode.id)
            .put("arpd", p.arpRateDiv)
            .put("hold", p.holdEnabled)
            .put("vol", p.volume.toDouble())
            .put("root", p.rootNote)
            .put("scale", p.scale.id)
    }

    private fun decodeSynthParams(o: JSONObject): SynthParams {
        val modsArr = o.optJSONArray("mods")
        val mods = if (modsArr != null && modsArr.length() == 3) {
            (0 until 3).map { i ->
                val m = modsArr.getJSONObject(i)
                ModSlot(
                    source = ModSource.fromId(m.optString("s", "none")),
                    dest = ModDest.fromId(m.optString("d", "none")),
                    amount = m.optDouble("a", 0.0).toFloat(),
                )
            }
        } else SynthParams().modSlots

        return SynthParams(
            presetId = o.optString("presetId", "lead"),
            osc1Wave = WaveType.fromId(o.optString("o1", "saw")),
            osc2Wave = WaveType.fromId(o.optString("o2", "square")),
            oscMix = o.optDouble("mix", 0.45).toFloat(),
            osc2Semi = o.optInt("o2s", 7),
            subLevel = o.optDouble("sub", 0.22).toFloat(),
            noiseLevel = o.optDouble("nz", 0.05).toFloat(),
            unisonVoices = o.optInt("uni", 2),
            detuneCents = o.optDouble("det", 14.0).toFloat(),
            filterMode = FilterMode.fromId(o.optString("fm", "lp")),
            cutoffHz = o.optDouble("cut", 3200.0).toFloat(),
            resonance = o.optDouble("res", 0.28).toFloat(),
            env1AttackMs = o.optDouble("e1a", 8.0).toFloat(),
            env1DecayMs = o.optDouble("e1d", 260.0).toFloat(),
            env1Sustain = o.optDouble("e1s", 0.65).toFloat(),
            env1ReleaseMs = o.optDouble("e1r", 280.0).toFloat(),
            env2AttackMs = o.optDouble("e2a", 12.0).toFloat(),
            env2DecayMs = o.optDouble("e2d", 300.0).toFloat(),
            env2Sustain = o.optDouble("e2s", 0.25).toFloat(),
            env2ReleaseMs = o.optDouble("e2r", 260.0).toFloat(),
            env2FilterAmt = o.optDouble("e2f", 0.45).toFloat(),
            lfo1SyncDiv = o.optDouble("l1d", 1.0).toFloat(),
            lfo1Amount = o.optDouble("l1a", 0.12).toFloat(),
            lfo2SyncDiv = o.optDouble("l2d", 0.5).toFloat(),
            lfo2Amount = o.optDouble("l2a", 0.08).toFloat(),
            modSlots = mods,
            arpMode = ArpMode.fromId(o.optString("arp", "off")),
            arpRateDiv = o.optInt("arpd", 2),
            holdEnabled = o.optBoolean("hold", false),
            volume = o.optDouble("vol", 0.78).toFloat(),
            rootNote = o.optInt("root", 0),
            scale = MusicalScale.fromId(o.optString("scale", "minor")),
        )
    }

    private fun encodeSynthPattern(pat: SynthPattern): JSONObject {
        val steps = JSONArray()
        pat.steps.filter { it.active }.forEach { s ->
            steps.put(
                JSONObject()
                    .put("i", s.index)
                    .put("d", s.chordDegree)
                    .put("c", s.isChord)
                    .put("v", s.velocity.toDouble())
                    .put("g", s.gateSteps.toDouble()),
            )
        }
        return JSONObject().put("len", pat.safeLength).put("steps", steps)
    }

    private fun decodeSynthPattern(o: JSONObject): SynthPattern {
        val len = o.optInt("len", 16)
        val steps = MutableList(MAX_STEPS) { SynthStep(index = it) }
        val arr = o.optJSONArray("steps")
        if (arr != null) {
            for (k in 0 until arr.length()) {
                val s = arr.getJSONObject(k)
                val idx = s.optInt("i", -1)
                if (idx in 0 until MAX_STEPS) {
                    steps[idx] = SynthStep(
                        index = idx,
                        active = true,
                        chordDegree = s.optInt("d", 0),
                        isChord = s.optBoolean("c", true),
                        velocity = s.optDouble("v", 0.78).toFloat(),
                        gateSteps = s.optDouble("g", 2.0).toFloat(),
                    )
                }
            }
        }
        return SynthPattern(len, steps)
    }
}
