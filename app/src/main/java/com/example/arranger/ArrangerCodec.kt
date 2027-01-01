package com.example.arranger

import com.example.music.MusicalScale
import com.example.sequencer.TimeSignature
import org.json.JSONArray
import org.json.JSONObject

/**
 * Codec JSON versionné (`schemaVersion = 2`) pour [ArrangementState].
 * Conçu pour rester rétrocompatible avec les projets v1 (aucune perte de données)
 * et pour persister le mixage par piste, les mutes de section et les versions A/B.
 */
object ArrangerCodec {

    fun encode(state: ArrangementState): JSONObject {
        val root = encodeTimelineSnapshot(state.toTimelineSnapshot())
        root.put("schemaVersion", state.schemaVersion)
        root.put("id", state.id)
        root.put("name", state.name)
        root.put("updatedAtMs", state.updatedAtMs)
        root.put("activeVersionId", state.activeVersionId)

        val versArr = JSONArray()
        state.versions.forEach { v ->
            versArr.put(
                JSONObject()
                    .put("id", v.id)
                    .put("label", v.label)
                    .put("ts", v.createdAtMs),
            )
        }
        root.put("versions", versArr)

        val snapsArr = JSONArray()
        state.versionSnapshots.forEach { vs ->
            snapsArr.put(
                JSONObject()
                    .put("id", vs.id)
                    .put("label", vs.label)
                    .put("ts", vs.createdAtMs)
                    .put("snap", encodeTimelineSnapshot(vs.snapshot)),
            )
        }
        root.put("versionSnapshots", snapsArr)
        return root
    }

    private fun encodeTimelineSnapshot(snap: ArrangerTimelineSnapshot): JSONObject {
        val root = JSONObject()
        root.put(
            "key",
            JSONObject()
                .put("root", snap.key.safeRootNote)
                .put("scale", snap.key.scale.id),
        )
        root.put(
            "timeSig",
            JSONObject()
                .put("num", snap.timeSignature.safeNumerator)
                .put("den", snap.timeSignature.safeDenominator)
                .put("triplets", snap.timeSignature.triplets),
        )
        root.put(
            "loop",
            JSONObject()
                .put("en", snap.loopRegion.enabled)
                .put("s", snap.loopRegion.startBar)
                .put("e", snap.loopRegion.endBar),
        )

        val tracksArr = JSONArray()
        snap.tracks.forEach { t ->
            tracksArr.put(
                JSONObject()
                    .put("id", t.id)
                    .put("type", t.type.id)
                    .put("name", t.name)
                    .put("vol", t.volume.toDouble())
                    .put("pan", t.pan.toDouble())
                    .put("m", t.muted)
                    .put("s", t.solo)
                    .put("ord", t.orderIndex)
                    .put("sa", t.sendA.toDouble())
                    .put("sb", t.sendB.toDouble())
                    .put("fc", t.filterCutoff.toDouble()),
            )
        }
        root.put("tracks", tracksArr)

        val blocksArr = JSONArray()
        snap.blocks.forEach { b ->
            val obj = JSONObject()
                .put("id", b.id)
                .put("tid", b.trackId)
                .put("st", b.startStep)
                .put("len", b.lengthSteps)
                .put("off", b.offsetSteps)
                .put("g", b.gainDb.toDouble())
                .put("fi", b.fadeInMs.toDouble())
                .put("fo", b.fadeOutMs.toDouble())
                .put("m", b.muted)
            when (val c = b.content) {
                is ArrangerBlockContent.PatternBlock -> {
                    obj.put("kind", "pattern")
                    obj.put("pid", c.patternId)
                    c.linkGroupId?.let { obj.put("lg", it) }
                }
                is ArrangerBlockContent.MidiBlock -> {
                    obj.put("kind", "midi")
                    obj.put("tt", c.targetTrackType.id)
                    val notesArr = JSONArray()
                    c.notes.forEach { n ->
                        notesArr.put(
                            JSONObject()
                                .put("p", n.pitch)
                                .put("s", n.startStep)
                                .put("d", n.durationSteps)
                                .put("v", n.velocity.toDouble())
                                .put("c", n.centsOffset.toDouble()),
                        )
                    }
                    obj.put("notes", notesArr)
                }
                is ArrangerBlockContent.AudioBlock -> {
                    obj.put("kind", "audio")
                    obj.put("sid", c.sampleId)
                    obj.put("ts", c.trimStart.toDouble())
                    obj.put("te", c.trimEnd.toDouble())
                    c.sourceBpm?.let { obj.put("bpm", it) }
                    obj.put("dur", c.durationMs)
                }
            }
            blocksArr.put(obj)
        }
        root.put("blocks", blocksArr)

        val sectionsArr = JSONArray()
        snap.sections.forEach { sec ->
            val mutedArr = JSONArray()
            sec.mutedTrackIds.forEach { mutedArr.put(it) }
            sectionsArr.put(
                JSONObject()
                    .put("id", sec.id)
                    .put("name", sec.name)
                    .put("type", sec.type.id)
                    .put("sb", sec.startBar)
                    .put("lb", sec.lengthBars)
                    .put("mt", mutedArr),
            )
        }
        root.put("sections", sectionsArr)

        val autoArr = JSONArray()
        snap.automationLanes.forEach { lane ->
            val ptsArr = JSONArray()
            lane.points.forEach { pt ->
                ptsArr.put(JSONObject().put("s", pt.step).put("v", pt.value.toDouble()))
            }
            autoArr.put(
                JSONObject()
                    .put("id", lane.id)
                    .put("tid", lane.trackId)
                    .put("tgt", lane.target.id)
                    .put("en", lane.enabled)
                    .put("pts", ptsArr),
            )
        }
        root.put("automation", autoArr)
        return root
    }

    fun decode(obj: JSONObject?): ArrangementState? {
        if (obj == null) return null
        return runCatching {
            val schemaVersion = obj.optInt("schemaVersion", 1)
            val snap = decodeTimelineSnapshot(obj)
            val versions = obj.optJSONArray("versions")?.let { arr ->
                (0 until arr.length()).mapNotNull { idx ->
                    val o = arr.optJSONObject(idx) ?: return@mapNotNull null
                    ArrangerVersionMeta(
                        id = o.optString("id", "v_$idx"),
                        label = o.optString("label", "Version ${idx + 1}"),
                        createdAtMs = o.optLong("ts", 0L),
                    )
                }
            }.orEmpty()

            val versionSnapshots = obj.optJSONArray("versionSnapshots")?.let { arr ->
                (0 until arr.length()).mapNotNull { idx ->
                    val o = arr.optJSONObject(idx) ?: return@mapNotNull null
                    val snapObj = o.optJSONObject("snap") ?: return@mapNotNull null
                    ArrangerVersionSnapshot(
                        id = o.optString("id", "ver_$idx"),
                        label = o.optString("label", "Version ${idx + 1}"),
                        createdAtMs = o.optLong("ts", 0L),
                        snapshot = decodeTimelineSnapshot(snapObj),
                    )
                }
            }.orEmpty()

            ArrangementState(
                schemaVersion = maxOf(schemaVersion, ARRANGER_SCHEMA_VERSION),
                id = obj.optString("id", "arr_default"),
                name = obj.optString("name", "Arrangement"),
                key = snap.key,
                timeSignature = snap.timeSignature,
                tracks = snap.tracks,
                blocks = snap.blocks,
                sections = snap.sections,
                loopRegion = snap.loopRegion,
                versions = versions,
                activeVersionId = obj.optString("activeVersionId", "ver_a").ifBlank { "ver_a" },
                versionSnapshots = versionSnapshots,
                automationLanes = snap.automationLanes,
                updatedAtMs = obj.optLong("updatedAtMs", System.currentTimeMillis()),
            )
        }.getOrNull()
    }

    private fun decodeTimelineSnapshot(obj: JSONObject): ArrangerTimelineSnapshot {
        val keyObj = obj.optJSONObject("key")
        val key = MusicalKey(
            rootNote = keyObj?.optInt("root", 0) ?: 0,
            scale = MusicalScale.fromId(keyObj?.optString("scale", "minor") ?: "minor"),
        )
        val tsObj = obj.optJSONObject("timeSig")
        val timeSig = TimeSignature(
            numerator = tsObj?.optInt("num", 4) ?: 4,
            denominator = tsObj?.optInt("den", 4) ?: 4,
            triplets = tsObj?.optBoolean("triplets", false) ?: false,
        )
        val loopObj = obj.optJSONObject("loop")
        val loop = ArrangerLoopRegion(
            enabled = loopObj?.optBoolean("en", false) ?: false,
            startBar = loopObj?.optInt("s", 0) ?: 0,
            endBar = loopObj?.optInt("e", 4) ?: 4,
        )

        val tracks = obj.optJSONArray("tracks")?.let { arr ->
            (0 until arr.length()).mapNotNull { idx ->
                val o = arr.optJSONObject(idx) ?: return@mapNotNull null
                ArrangerTrack(
                    id = o.optString("id", "trk_$idx"),
                    type = ArrangerTrackType.fromId(o.optString("type", "drums")),
                    name = o.optString("name", "Piste ${idx + 1}"),
                    volume = o.optDouble("vol", 0.85).toFloat().coerceIn(0f, 1.5f),
                    pan = o.optDouble("pan", 0.0).toFloat().coerceIn(-1f, 1f),
                    muted = o.optBoolean("m", false),
                    solo = o.optBoolean("s", false),
                    orderIndex = o.optInt("ord", idx),
                    sendA = o.optDouble("sa", 0.0).toFloat().coerceIn(0f, 1f),
                    sendB = o.optDouble("sb", 0.0).toFloat().coerceIn(0f, 1f),
                    filterCutoff = o.optDouble("fc", 1.0).toFloat().coerceIn(0.05f, 1f),
                )
            }
        }?.takeIf { it.isNotEmpty() } ?: ArrangementState.defaultTracks()

        val blocks = obj.optJSONArray("blocks")?.let { arr ->
            (0 until arr.length()).mapNotNull { idx ->
                val o = arr.optJSONObject(idx) ?: return@mapNotNull null
                val content: ArrangerBlockContent = when (o.optString("kind", "pattern")) {
                    "midi" -> {
                        val notesArr = o.optJSONArray("notes") ?: JSONArray()
                        val notes = (0 until notesArr.length()).mapNotNull { ni ->
                            val no = notesArr.optJSONObject(ni) ?: return@mapNotNull null
                            ArrangerMidiNote(
                                pitch = no.optInt("p", 60),
                                startStep = no.optInt("s", 0),
                                durationSteps = no.optInt("d", 1),
                                velocity = no.optDouble("v", 0.85).toFloat(),
                                centsOffset = no.optDouble("c", 0.0).toFloat(),
                            )
                        }
                        ArrangerBlockContent.MidiBlock(
                            notes = notes,
                            targetTrackType = ArrangerTrackType.fromId(o.optString("tt", "synth")),
                        )
                    }
                    "audio" -> ArrangerBlockContent.AudioBlock(
                        sampleId = o.optString("sid", ""),
                        trimStart = o.optDouble("ts", 0.0).toFloat(),
                        trimEnd = o.optDouble("te", 1.0).toFloat(),
                        sourceBpm = if (o.has("bpm")) o.optInt("bpm") else null,
                        durationMs = o.optLong("dur", 0L),
                    )
                    else -> ArrangerBlockContent.PatternBlock(
                        patternId = o.optString("pid", ""),
                        linkGroupId = o.optString("lg").takeIf { it.isNotEmpty() },
                    )
                }
                ArrangerBlock(
                    id = o.optString("id", "blk_$idx"),
                    trackId = o.optString("tid", ArrangementState.TRACK_ID_DRUMS),
                    startStep = o.optInt("st", 0).coerceAtLeast(0),
                    lengthSteps = o.optInt("len", 16).coerceAtLeast(1),
                    content = content,
                    offsetSteps = o.optInt("off", 0).coerceAtLeast(0),
                    gainDb = o.optDouble("g", 0.0).toFloat(),
                    fadeInMs = o.optDouble("fi", 0.0).toFloat(),
                    fadeOutMs = o.optDouble("fo", 0.0).toFloat(),
                    muted = o.optBoolean("m", false),
                )
            }
        }.orEmpty()

        val sections = obj.optJSONArray("sections")?.let { arr ->
            (0 until arr.length()).mapNotNull { idx ->
                val o = arr.optJSONObject(idx) ?: return@mapNotNull null
                val mtArr = o.optJSONArray("mt") ?: JSONArray()
                val mutedIds = (0 until mtArr.length())
                    .mapNotNull { mtArr.optString(it).takeIf { s -> s.isNotEmpty() } }
                    .toSet()
                ArrangerSection(
                    id = o.optString("id", "sec_$idx"),
                    name = o.optString("name", "Section ${idx + 1}"),
                    type = ArrangerSectionType.fromId(o.optString("type", "verse")),
                    startBar = o.optInt("sb", 0).coerceAtLeast(0),
                    lengthBars = o.optInt("lb", 4).coerceAtLeast(1),
                    mutedTrackIds = mutedIds,
                )
            }
        }.orEmpty()

        val automationLanes = obj.optJSONArray("automation")?.let { arr ->
            (0 until arr.length()).mapNotNull { idx ->
                val o = arr.optJSONObject(idx) ?: return@mapNotNull null
                val pts = o.optJSONArray("pts")?.let { pArr ->
                    (0 until pArr.length()).mapNotNull { pIdx ->
                        val po = pArr.optJSONObject(pIdx) ?: return@mapNotNull null
                        AutomationPoint(
                            step = po.optInt("s", 0),
                            value = po.optDouble("v", 0.0).toFloat(),
                        )
                    }
                }.orEmpty()
                ArrangerAutomationLane(
                    id = o.optString("id", "lane_$idx"),
                    trackId = o.optString("tid", ArrangementState.TRACK_ID_DRUMS),
                    target = ArrangerAutomationTarget.fromId(o.optString("tgt", "volume")),
                    points = pts.sortedBy { it.step },
                    enabled = o.optBoolean("en", true),
                )
            }
        }.orEmpty()

        return ArrangerTimelineSnapshot(
            key = key,
            timeSignature = timeSig,
            tracks = tracks,
            blocks = blocks,
            sections = sections,
            loopRegion = loop,
            automationLanes = automationLanes,
        )
    }
}
