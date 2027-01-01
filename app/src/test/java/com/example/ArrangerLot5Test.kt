package com.example

import com.example.arranger.ArrangementState
import com.example.arranger.ArrangerAutomationTarget
import com.example.arranger.ArrangerBlock
import com.example.arranger.ArrangerBlockContent
import com.example.arranger.ArrangerClock
import com.example.arranger.ArrangerCommand
import com.example.arranger.ArrangerCommandExecutor
import com.example.arranger.ArrangerRuntimeSnapshot
import com.example.arranger.ArrangerSection
import com.example.arranger.ArrangerSectionType
import com.example.arranger.ArrangerTrackType
import com.example.arranger.ArrangerTransportClock
import com.example.arranger.AutomationPoint
import com.example.arranger.CreateVersionCommand
import com.example.arranger.DeleteVersionCommand
import com.example.arranger.DuplicateBlockCommand
import com.example.arranger.DuplicateSectionWithContentCommand
import com.example.arranger.InsertBarsCommand
import com.example.arranger.LoopToSongPlanner
import com.example.arranger.RenameVersionCommand
import com.example.arranger.ResetArrangerMixerCommand
import com.example.arranger.SetAutomationPointsCommand
import com.example.arranger.SetSectionLengthBarsCommand
import com.example.arranger.SwitchVersionCommand
import com.example.arranger.ToggleSectionTrackMuteCommand
import com.example.arranger.ToggleTrackSoloCommand
import com.example.arranger.UpdateTrackMixCommand
import com.example.arranger.effectiveArrangement
import com.example.export.ArrangerExportStem
import com.example.export.ExportScope
import com.example.export.ExportStem
import com.example.export.FlacEncoder
import com.example.export.MidiFileCodec
import com.example.export.ProjectJsonCodec
import com.example.export.WavBitDepth
import com.example.export.WavEncoder
import com.example.sequencer.PatternData
import com.example.sequencer.ProjectState
import com.example.sequencer.StepData
import com.example.sequencer.TOTAL_PADS
import com.example.sequencer.TimeSignature
import com.example.sequencer.TrackData
import com.example.sequencer.UndoRedoManager
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.ZipInputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class ArrangerLot5Test {

    private fun buildFourBarDrumLoopPattern(
        id: String = "pat_loop_4m",
        name: String = "Boucle 4m",
        orderIndex: Int = 0,
    ): PatternData {
        val lenSteps = 64 // 4 mesures en 4/4 (16 pas / mesure)
        val tracks = List(TOTAL_PADS) { padIdx ->
            val steps = List(64) { stepIdx ->
                val isKick = padIdx == 0 && (stepIdx % 4 == 0)
                val isSnare = padIdx == 1 && (stepIdx % 8 == 4)
                val isHat = padIdx == 2 && (stepIdx % 2 == 1)
                StepData(
                    index = stepIdx,
                    active = isKick || isSnare || isHat,
                    velocity = if (isKick) 0.95f else if (isSnare) 0.85f else 0.65f,
                )
            }
            TrackData(padIndex = padIdx, lengthSteps = lenSteps, steps = steps)
        }
        return PatternData(
            id = id,
            name = name,
            orderIndex = orderIndex,
            lengthSteps = lenSteps,
            timeSignature = TimeSignature(4, 4, false),
            tracks = tracks,
        )
    }

    private fun createBaseProject(bpm: Int = 128): ProjectState {
        val drumLoop = buildFourBarDrumLoopPattern()
        val proj = ProjectState(
            id = "proj_lot5_test",
            name = "Morceau Lot 5",
            bpm = bpm,
            patterns = listOf(drumLoop),
            activePatternId = drumLoop.id,
            songMode = true,
        )
        return proj.copy(arrangement = proj.effectiveArrangement())
    }

    @Test
    fun mixerAndSectionMute_compilesSnapshotWithEffectsAndUndo() {
        var proj = createBaseProject(bpm = 124)
        val undo = UndoRedoManager(maxHistory = 100)

        // Mix par piste (Volume, Pan, Filtre, Aux A/B) sur Drums
        proj = ArrangerCommandExecutor.execute(
            proj,
            UpdateTrackMixCommand(ArrangementState.TRACK_ID_DRUMS, "Mix Drums") {
                it.copy(volume = 0.72f, pan = -0.35f, sendA = 0.45f, sendB = 0.25f, filterCutoff = 0.62f)
            },
            undo,
        )
        // Ajout automation FX_SEND sur Drums
        val arr0 = proj.effectiveArrangement()
        val totalAutoSteps = arr0.totalBars(minimumBars = 1) * arr0.stepsPerBar
        proj = ArrangerCommandExecutor.execute(
            proj,
            SetAutomationPointsCommand(
                trackId = ArrangementState.TRACK_ID_DRUMS,
                target = ArrangerAutomationTarget.FX_SEND,
                points = listOf(
                    AutomationPoint(0, 0.1f),
                    AutomationPoint((totalAutoSteps - 1).coerceAtLeast(1), 0.9f),
                ),
                laneId = "auto_fx_drums",
            ),
            undo,
        )

        // Toggle section track mute sur la section 0 pour VOCAL et BASS
        val firstSection = proj.effectiveArrangement().sections.first()
        proj = ArrangerCommandExecutor.execute(
            proj,
            ToggleSectionTrackMuteCommand(firstSection.id, ArrangementState.TRACK_ID_VOCAL_AUDIO),
            undo,
        )
        proj = ArrangerCommandExecutor.execute(
            proj,
            ToggleSectionTrackMuteCommand(firstSection.id, ArrangementState.TRACK_ID_BASS),
            undo,
        )

        val snap = ArrangerRuntimeSnapshot.compile(proj, sampleRate = 48000)
        assertEquals(0.72f / 0.90f, snap.drumsTrackGain, 0.01f)
        assertEquals(-0.35f, snap.drumsTrackPan, 0.01f)
        assertEquals(0.45f, snap.drumsTrackSendA, 0.01f)
        assertEquals(0.25f, snap.drumsTrackSendB, 0.01f)
        assertEquals(0.62f, snap.drumsTrackFilterCutoff, 0.01f)
        assertTrue(snap.barMuteVocal[0])
        assertTrue(snap.barMuteBass[0])
        assertTrue(snap.getDrumsFxSendAtStep(0) < snap.getDrumsFxSendAtStep((totalAutoSteps - 1).coerceAtLeast(1)))

        // Solo sur Synth coupe Drums, Bass, Vocal, FX
        proj = ArrangerCommandExecutor.execute(
            proj,
            ToggleTrackSoloCommand(ArrangementState.TRACK_ID_SYNTH),
            undo,
        )
        val soloSnap = ArrangerRuntimeSnapshot.compile(proj, sampleRate = 48000)
        assertTrue(soloSnap.barMuteDrums[0])
        assertTrue(soloSnap.barMuteBass[0])
        assertFalse(soloSnap.barMuteSynth[0])

        // Undo du solo rétablit Drums actif
        proj = undo.undo(proj)!!.first
        val unsoloSnap = ArrangerRuntimeSnapshot.compile(proj, sampleRate = 48000)
        assertFalse(unsoloSnap.barMuteDrums[0])

        // Reset mixer remet le pan/sends/filterCutoff aux valeurs neutres
        proj = ArrangerCommandExecutor.execute(proj, ResetArrangerMixerCommand(), undo)
        val resetDrums = proj.effectiveArrangement().trackByType(ArrangerTrackType.DRUMS)!!
        assertEquals(0f, resetDrums.pan, 0.001f)
        assertEquals(0f, resetDrums.sendA, 0.001f)
        assertEquals(1f, resetDrums.filterCutoff, 0.001f)
    }

    @Test
    fun versionsAandB_compareSwitchRenameDeleteAndJsonRoundtrip() {
        var proj = createBaseProject(bpm = 128)
        val undo = UndoRedoManager(maxHistory = 100)

        // Crée Version B (clone de A) puis modifie son mix & ajoute une section
        proj = ArrangerCommandExecutor.execute(
            proj,
            CreateVersionCommand(customLabel = null, cloneCurrent = true),
            undo,
        )
        val arrB0 = proj.effectiveArrangement()
        assertEquals(2, arrB0.versionSnapshots.size)
        val verAId = arrB0.versionSnapshots[0].id
        val verBId = arrB0.versionSnapshots[1].id
        assertEquals(verBId, arrB0.activeVersionId)

        proj = ArrangerCommandExecutor.execute(
            proj,
            UpdateTrackMixCommand(ArrangementState.TRACK_ID_BASS, "Basse Version B") {
                it.copy(volume = 0.25f, pan = 0.55f)
            },
            undo,
        )
        proj = ArrangerCommandExecutor.execute(
            proj,
            InsertBarsCommand(atBar = 0, countBars = 4),
            undo,
        )
        val barsInB = proj.effectiveArrangement().totalBars(minimumBars = 1)
        assertTrue(barsInB >= 8)

        // Basculer sur Version A : retrouve ses réglages et sa longueur d'origine
        proj = ArrangerCommandExecutor.execute(proj, SwitchVersionCommand(verAId), undo)
        val arrBackToA = proj.effectiveArrangement()
        assertEquals(verAId, arrBackToA.activeVersionId)
        assertEquals(0f, arrBackToA.trackByType(ArrangerTrackType.BASS)!!.pan, 0.001f)
        assertEquals(4, arrBackToA.totalBars(minimumBars = 1))

        // Basculer à nouveau sur B : retrouve le pan 0.55 et les mesures ajoutées
        proj = ArrangerCommandExecutor.execute(proj, SwitchVersionCommand(verBId), undo)
        val arrBackToB = proj.effectiveArrangement()
        assertEquals(verBId, arrBackToB.activeVersionId)
        assertEquals(0.55f, arrBackToB.trackByType(ArrangerTrackType.BASS)!!.pan, 0.001f)
        assertEquals(barsInB, arrBackToB.totalBars(minimumBars = 1))

        // Renommer & round-trip JSON
        proj = ArrangerCommandExecutor.execute(proj, RenameVersionCommand(verBId, "Version Club Mix"), undo)
        val json = ProjectJsonCodec.encode(proj)
        val restored = ProjectJsonCodec.decode(json).getOrThrow()
        val restoredArr = restored.effectiveArrangement()
        assertEquals(verBId, restoredArr.activeVersionId)
        assertEquals("Version Club Mix", restoredArr.versionSnapshots.first { it.id == verBId }.label)
        assertEquals(0.55f, restoredArr.trackByType(ArrangerTrackType.BASS)!!.pan, 0.001f)

        // Supprimer la version B puis Annuler la suppression
        proj = ArrangerCommandExecutor.execute(proj, DeleteVersionCommand(verBId), undo)
        assertEquals(1, proj.effectiveArrangement().versionSnapshots.size)
        proj = undo.undo(proj)!!.first
        assertEquals(2, proj.effectiveArrangement().versionSnapshots.size)
    }

    @Test
    fun unifiedExport_sixStemsZipFlacAndFullMidiAreValid() {
        var proj = createBaseProject(bpm = 128)
        val arr = proj.effectiveArrangement()
        // Ajoute un bloc audio synthétique sur VOCAL_AUDIO pour vérifier les 6 pistes + audio clip
        val vocalClipPcm = FloatArray(24000) { i -> kotlin.math.sin(2.0 * kotlin.math.PI * 440.0 * i / 48000.0).toFloat() * 0.4f }
        val audioBlock = ArrangerBlock(
            id = "blk_vocal_1",
            trackId = ArrangementState.TRACK_ID_VOCAL_AUDIO,
            startStep = 0,
            lengthSteps = 32,
            content = ArrangerBlockContent.AudioBlock(
                sampleId = "smp_vocal_test",
                trimStart = 0f,
                trimEnd = 1f,
                sourceBpm = 128,
                durationMs = 500L,
            ),
        )
        proj = proj.copy(
            arrangement = arr.copy(blocks = arr.blocks + audioBlock),
        )
        val pcmMap = mapOf("smp_vocal_test" to vocalClipPcm)

        // 1. Export ZIP 6 pistes séparées
        val zipOut = ByteArrayOutputStream()
        val (zipBytes, zipDurationSec) = WavEncoder.renderArrangerStemsZip(
            project = proj,
            output = zipOut,
            baseName = "TestLot5",
            sampleRate = 48000,
            bitDepth = WavBitDepth.PCM_16,
            includeTail = false,
            audioPcmBySampleId = pcmMap,
        )
        assertTrue(zipBytes > 4096L)
        assertTrue(zipDurationSec > 1.0f)

        val entries = mutableListOf<String>()
        ZipInputStream(ByteArrayInputStream(zipOut.toByteArray())).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                entries += entry.name
                entry = zis.nextEntry
            }
        }
        assertEquals(ArrangerExportStem.entries.size, entries.size)
        assertTrue(entries.any { it.contains("vocal_audio") })
        assertTrue(entries.any { it.contains("fx") })

        // 2. Export FLAC sans perte (RFC-9639 header "fLaC")
        val (pcm16, _) = WavEncoder.renderArrangementPcm16(
            project = proj,
            sampleRate = 48000,
            stem = ArrangerExportStem.MASTER,
            includeTail = false,
            audioPcmBySampleId = pcmMap,
        )
        val flacOut = ByteArrayOutputStream()
        val flacBytesCount = FlacEncoder.encodePcm16Stereo(pcm16, sampleRate = 48000, output = flacOut)
        val flacBytes = flacOut.toByteArray()
        assertEquals(flacBytesCount, flacBytes.size.toLong())
        assertEquals("fLaC", String(flacBytes, 0, 4, Charsets.US_ASCII))
        assertTrue(flacBytes.size > 128)

        // 3. Export MIDI complet de l'arrangement (SMF Format 1 + marqueurs de sections)
        val midiBytes = MidiFileCodec.encodeArrangement(proj)
        assertEquals("MThd", String(midiBytes, 0, 4, Charsets.US_ASCII))
        val midiStr = String(midiBytes, Charsets.ISO_8859_1)
        assertTrue("Doit contenir des pistes MTrk", midiStr.contains("MTrk"))
        // Vérifie la présence d'un Meta Event Marker (FF 06) pour les sections
        var hasSectionMarker = false
        for (i in 0 until midiBytes.size - 2) {
            if (midiBytes[i] == 0xFF.toByte() && midiBytes[i + 1] == 0x06.toByte()) {
                hasSectionMarker = true
                break
            }
        }
        assertTrue("Doit contenir au moins un marqueur de section FF 06", hasSectionMarker)
    }

    /**
     * Scénario complet « Terminé seulement si » + preuve automatique 0 dérive jusqu'à la fin :
     * 1. Partir d'une boucle de batterie de 4 mesures et construire un morceau d'environ 3 minutes
     *    (Intro, Couplet, Refrain, Pont, Outro).
     * 2. Allonger l'intro de 8 mesures et dupliquer le refrain.
     * 3. Modifier un pattern du refrain « partout » : tous les refrains changent ; « annuler » les remet.
     * 4. Fermer et rouvrir l'application (JSON round-trip complet) : rien n'est perdu.
     * 5. Exporter en WAV (durée exacte sans queue) et vérifier que chaque début de mesure
     *    tombe à l'échantillon exact sans dérive sur tout le morceau (~3 minutes).
     */
    @Test
    fun endToEndScenario_fourBarLoopToThreeMinutes_extendDuplicateLinkedEditPersistWavExactAndZeroDrift() {
        val bpm = 128
        val sampleRate = 48000
        val undo = UndoRedoManager(maxHistory = 100)

        // 1. Partir d'une boucle de batterie de 4 mesures
        var proj = createBaseProject(bpm = bpm)
        assertEquals(64, proj.activePattern!!.safeLength)

        // Planifier « Boucle -> Morceau » puis compléter pour atteindre ~3 minutes (~96 mesures à 128 BPM = 180s)
        val proposal = LoopToSongPlanner.planFromCurrentLoop(proj)
        assertTrue(proposal.estimatedDurationSeconds > 120f)
        proj = ArrangerCommandExecutor.execute(proj, proposal.command, undo)

        // Construisons explicitement un refrain dédié lié sur Refrain 1 & Refrain 2 pour garantir les sections
        // Intro (8m) + Couplet 1 (16m) + Refrain 1 (16m) + Couplet 2 (16m) + Refrain 2 (16m) + Pont (8m) + Outro (8m) = 88 mesures (~2m45)
        // puis après étape 2 (+8m Intro et duplication Refrain +16m) -> 112 mesures (~3m30).
        val patChorus = buildFourBarDrumLoopPattern(id = "pat_chorus", name = "Refrain Groove", orderIndex = 1)
        val patVerse = buildFourBarDrumLoopPattern(id = "pat_verse", name = "Couplet Groove", orderIndex = 2)
        proj = proj.copy(patterns = proj.patterns + patVerse + patChorus)

        val structureCmd = object : ArrangerCommand {
            override val label: String = "Structure 3 minutes"
            override fun apply(project: ProjectState): ProjectState {
                val baseArr = project.effectiveArrangement()
                val sections = listOf(
                    ArrangerSection("sec_intro", "Intro", ArrangerSectionType.INTRO, startBar = 0, lengthBars = 8, mutedTrackIds = setOf(ArrangementState.TRACK_ID_BASS)),
                    ArrangerSection("sec_v1", "Couplet 1", ArrangerSectionType.VERSE, startBar = 8, lengthBars = 16),
                    ArrangerSection("sec_c1", "Refrain 1", ArrangerSectionType.CHORUS, startBar = 24, lengthBars = 16),
                    ArrangerSection("sec_v2", "Couplet 2", ArrangerSectionType.VERSE, startBar = 40, lengthBars = 16),
                    ArrangerSection("sec_c2", "Refrain 2", ArrangerSectionType.CHORUS, startBar = 56, lengthBars = 16),
                    ArrangerSection("sec_bridge", "Pont", ArrangerSectionType.BRIDGE, startBar = 72, lengthBars = 8),
                    ArrangerSection("sec_outro", "Outro", ArrangerSectionType.OUTRO, startBar = 80, lengthBars = 8),
                )
                val spb = 16
                val chorusLink = "link_chorus_shared"
                val blocks = listOf(
                    ArrangerBlock("blk_intro", ArrangementState.TRACK_ID_DRUMS, 0 * spb, 8 * spb, content = ArrangerBlockContent.PatternBlock("pat_loop_4m")),
                    ArrangerBlock("blk_v1", ArrangementState.TRACK_ID_DRUMS, 8 * spb, 16 * spb, content = ArrangerBlockContent.PatternBlock("pat_verse")),
                    ArrangerBlock("blk_c1", ArrangementState.TRACK_ID_DRUMS, 24 * spb, 16 * spb, content = ArrangerBlockContent.PatternBlock("pat_chorus", linkGroupId = chorusLink)),
                    ArrangerBlock("blk_v2", ArrangementState.TRACK_ID_DRUMS, 40 * spb, 16 * spb, content = ArrangerBlockContent.PatternBlock("pat_verse")),
                    ArrangerBlock("blk_c2", ArrangementState.TRACK_ID_DRUMS, 56 * spb, 16 * spb, content = ArrangerBlockContent.PatternBlock("pat_chorus", linkGroupId = chorusLink)),
                    ArrangerBlock("blk_br", ArrangementState.TRACK_ID_DRUMS, 72 * spb, 8 * spb, content = ArrangerBlockContent.PatternBlock("pat_loop_4m")),
                    ArrangerBlock("blk_out", ArrangementState.TRACK_ID_DRUMS, 80 * spb, 8 * spb, content = ArrangerBlockContent.PatternBlock("pat_loop_4m")),
                )
                return project.copy(arrangement = baseArr.copy(sections = sections, blocks = blocks))
            }
        }
        proj = ArrangerCommandExecutor.execute(proj, structureCmd, undo)
        assertEquals(88, proj.effectiveArrangement().totalBars())

        // 2. Allonger l'intro de 8 mesures (total 16m -> 96m) et dupliquer le Refrain (+16m -> 112m, ~3m30)
        proj = ArrangerCommandExecutor.execute(proj, SetSectionLengthBarsCommand("sec_intro", 16), undo)
        assertEquals(16, proj.effectiveArrangement().sections.first { it.id == "sec_intro" }.lengthBars)
        assertEquals(96, proj.effectiveArrangement().totalBars())

        proj = ArrangerCommandExecutor.execute(proj, DuplicateSectionWithContentCommand("sec_c1"), undo)
        val afterDupArr = proj.effectiveArrangement()
        assertEquals(112, afterDupArr.totalBars())
        val durMinutes = ArrangerClock.durationSeconds(afterDupArr.totalBars(), bpm, afterDupArr.timeSignature)
        assertTrue("Le morceau doit durer ~3 minutes ($durMinutes s)", durMinutes >= 180f)

        val chorusBlocks = afterDupArr.blocks.filter {
            (it.content as? ArrangerBlockContent.PatternBlock)?.patternId == "pat_chorus"
        }
        assertEquals("Il doit y avoir 3 blocs Refrain liés (Refrain 1, copie dupliquée, Refrain 2)", 3, chorusBlocks.size)

        // 3. Modifier le pattern du refrain « partout » : tous les refrains changent ; « annuler » les remet.
        val testStep = 3
        val testPad = 5
        val originalStepActive = proj.patterns.first { it.id == "pat_chorus" }.track(testPad).stepAt(testStep).active
        assertFalse(originalStepActive)

        val editChorusEverywhereCmd = object : ArrangerCommand {
            override val label: String = "Éditer pattern Refrain partout"
            override fun apply(project: ProjectState): ProjectState {
                val updatedPatterns = project.patterns.map { pat ->
                    if (pat.id != "pat_chorus") pat else {
                        val updatedTracks = pat.tracks.map { trk ->
                            if (trk.padIndex != testPad) trk else {
                                val nextSteps = trk.steps.map { st ->
                                    if (st.index == testStep) st.copy(active = true, velocity = 0.99f) else st
                                }
                                trk.copy(steps = nextSteps)
                            }
                        }
                        pat.copy(tracks = updatedTracks)
                    }
                }
                return project.copy(patterns = updatedPatterns)
            }
        }
        proj = ArrangerCommandExecutor.execute(proj, editChorusEverywhereCmd, undo)

        val editedSnapshot = ArrangerRuntimeSnapshot.compile(proj, sampleRate = sampleRate)
        chorusBlocks.forEach { blk ->
            val startBar = blk.startStep / 16
            val patIdx = editedSnapshot.barPatternIndex[startBar]
            assertTrue(patIdx >= 0)
            assertTrue(
                "Tous les refrains (mesure $startBar) doivent refléter l'édition du pad $testPad",
                editedSnapshot.patterns[patIdx].active[testPad * 64 + testStep],
            )
        }

        // « Annuler » rétablit l'état précédent sur tous les refrains
        proj = undo.undo(proj)!!.first
        val undoneSnapshot = ArrangerRuntimeSnapshot.compile(proj, sampleRate = sampleRate)
        chorusBlocks.forEach { blk ->
            val startBar = blk.startStep / 16
            val patIdx = undoneSnapshot.barPatternIndex[startBar]
            assertFalse(
                "Undo doit remettre tous les refrains à l'état d'origine",
                undoneSnapshot.patterns[patIdx].active[testPad * 64 + testStep],
            )
        }
        // Rétablir pour conserver la version finale avant sauvegarde
        proj = undo.redo(proj)!!.first

        // 4. Fermer et rouvrir l'application (sauvegarde JSON versionnée complète -> restauration)
        val savedJson = ProjectJsonCodec.encode(proj)
        val reopenedProj = ProjectJsonCodec.decode(savedJson).getOrThrow()
        assertEquals(proj.effectiveArrangement().totalBars(), reopenedProj.effectiveArrangement().totalBars())
        assertEquals(proj.effectiveArrangement().sections.size, reopenedProj.effectiveArrangement().sections.size)
        assertEquals(proj.effectiveArrangement().blocks.size, reopenedProj.effectiveArrangement().blocks.size)
        assertTrue(reopenedProj.patterns.first { it.id == "pat_chorus" }.track(testPad).stepAt(testStep).active)

        // 5. Export en WAV exact (sans queue) : durée exacte et audibilité réelle
        val wavOut = ByteArrayOutputStream()
        val exportResult = WavEncoder.renderProjectToWav(
            project = reopenedProj,
            output = wavOut,
            sampleRate = sampleRate,
            bitDepth = WavBitDepth.PCM_16,
            stem = ExportStem.MASTER,
            scope = ExportScope.FULL_SONG,
            includeTail = false,
        )
        val totalBars = reopenedProj.effectiveArrangement().totalBars()
        val timeSig = reopenedProj.effectiveArrangement().timeSignature
        val expectedFrames = ArrangerClock.totalSongSamples(totalBars, sampleRate, bpm, timeSig)
        assertEquals(expectedFrames, exportResult.totalFrames)
        assertEquals(44L + expectedFrames * 4L, exportResult.bytesWritten)
        assertTrue("Le signal exporté doit être audible", exportResult.peakLevel > 0.05f)

        val wavBytes = wavOut.toByteArray()
        assertEquals("RIFF", String(wavBytes, 0, 4, Charsets.US_ASCII))
        assertEquals("WAVE", String(wavBytes, 8, 4, Charsets.US_ASCII))
        val dataChunkLen = ByteBuffer.wrap(wavBytes, 40, 4).order(ByteOrder.LITTLE_ENDIAN).int.toLong()
        assertEquals(expectedFrames * 4L, dataChunkLen)

        // 6. Test automatique explicite de DÉRIVE ZÉRO :
        // Vérifie échantillon par échantillon sur tout le morceau (~3m30 = >10 millions d'échantillons)
        // que CHAQUE début de mesure tombe exactement au bon échantillon sans dérive jusqu'à la fin.
        val clock = ArrangerTransportClock()
        clock.configure(
            sampleRate = sampleRate,
            bpm = bpm,
            timeSignature = timeSig,
            totalBars = totalBars,
            loopEnabled = false,
            loopStartBar = 0,
            loopEndBar = totalBars,
        )
        val recordedBarStartFrames = LongArray(totalBars) { -1L }
        for (sampleFrame in 0L until expectedFrames) {
            val flags = clock.processCurrentSampleAndAdvance()
            if ((flags and ArrangerTransportClock.FLAG_BAR_START) != 0) {
                val bar = clock.currentBarIndex
                assertTrue("Index de mesure valide ($bar)", bar in 0 until totalBars)
                assertEquals("Doublon sur mesure $bar", -1L, recordedBarStartFrames[bar])
                recordedBarStartFrames[bar] = sampleFrame
            }
        }
        val endFlag = clock.processCurrentSampleAndAdvance()
        assertNotEquals(0, endFlag and ArrangerTransportClock.FLAG_SONG_ENDED)

        for (bar in 0 until totalBars) {
            val expectedBarFrame = ArrangerClock.sampleIndexForBar(bar.toLong(), sampleRate, bpm, timeSig)
            assertEquals(
                "Dérive détectée à la mesure $bar / $totalBars",
                expectedBarFrame,
                recordedBarStartFrames[bar],
            )
        }
    }
}
