package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PlaylistAdd
import androidx.compose.material.icons.filled.VolumeOff
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.ProjectSummary
import com.example.sequencer.ArrangementPreset
import com.example.sequencer.DrumKitType
import com.example.sequencer.PatternData
import com.example.sequencer.ProjectState
import com.example.sequencer.SongEntry
import com.example.sequencer.SongSectionType
import com.example.sequencer.SongStem
import com.example.sequencer.SongTimelinePlanner
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.offset
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.unit.IntOffset
import com.example.arranger.ArrangerSectionType
import com.example.arranger.ArrangerSnapMode
import com.example.arranger.AudioBpmWarning
import com.example.library.SampleItem
import com.example.arranger.ArrangerTrack
import com.example.export.ArrangerExportStem
import com.example.export.WavBitDepth
import com.example.ui.components.arranger.ArrangerAiCommandDialog
import com.example.ui.components.arranger.ArrangerAudioBpmWarningBanner
import com.example.ui.components.arranger.ArrangerAutomationControlsBar
import com.example.ui.components.arranger.ArrangerBlockContextMenuDialog
import com.example.ui.components.arranger.ArrangerBuildFastToolbar
import com.example.ui.components.arranger.ArrangerExportDialog
import com.example.ui.components.arranger.ArrangerLibraryDragState
import com.example.ui.components.arranger.ArrangerLinkedCopyChoiceDialog
import com.example.ui.components.arranger.ArrangerLoopToSongPreviewDialog
import com.example.ui.components.arranger.ArrangerMixerAndSectionMutePanel
import com.example.ui.components.arranger.ArrangerProjectLibraryCard
import com.example.ui.components.arranger.ArrangerSectionsAndExtendBar
import com.example.ui.components.arranger.ArrangerSelectedBlockActionBar
import com.example.ui.components.arranger.ArrangerTemplatePickerDialog
import com.example.ui.components.arranger.ArrangerTimelineView
import com.example.ui.components.arranger.ArrangerTransitionsSheet
import com.example.ui.components.arranger.ArrangerVersionsBar
import com.example.ui.theme.PulseForgeTheme
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.flow.StateFlow
import kotlin.math.roundToInt

@Composable
fun PatternsScreen(
    project: ProjectState,
    projects: List<ProjectSummary>,
    activeSongIndex: Int,
    onSelectPattern: (String) -> Unit,
    onCreatePattern: () -> Unit,
    onDuplicatePattern: (String) -> Unit,
    onRenamePattern: (patternId: String, newName: String) -> Unit,
    onDeletePattern: (String) -> Unit,
    onAddPatternToSong: (String) -> Unit,
    onRemoveSongEntry: (String) -> Unit,
    onCycleSongRepeats: (String) -> Unit,
    onClearSongChain: () -> Unit,
    onCreateProject: (name: String, kit: DrumKitType) -> Unit,
    onLoadProject: (String) -> Unit,
    onRenameCurrentProject: (String) -> Unit,
    onDeleteProject: (String) -> Unit,
    onMoveSongEntry: (Int, Int) -> Unit = { _, _ -> },
    onDuplicateSongEntry: (String) -> Unit = {},
    onApplyArrangementPreset: (ArrangementPreset) -> Unit = {},
    onToggleSongMode: () -> Unit = {},
    onToggleSongEntryStemMute: (entryId: String, stem: SongStem) -> Unit = { _, _ -> },
    onJumpToSongEntry: (Int) -> Unit = {},
    onSetPatternLength: (patternId: String, length: Int) -> Unit = { _, _ -> },
    onSyncAllModulesLength: (Int) -> Unit = {},
    currentSongBar: Int = 0,
    metronomeEnabled: Boolean = false,
    isAutoSaving: Boolean = false,
    lastAutoSaveMs: Long = 0L,
    recoveryCandidate: com.example.arranger.RecoveryCheckpoint? = null,
    onToggleMetronome: () -> Unit = {},
    onSeekToBar: (Int) -> Unit = {},
    onToggleLoopRegion: () -> Unit = {},
    onSetLoopRegionBars: (startBar: Int, endBar: Int) -> Unit = { _, _ -> },
    onRestoreRecovery: () -> Unit = {},
    onDismissRecovery: () -> Unit = {},
    statsFlow: StateFlow<com.example.audio.AudioEngineStats>? = null,
    onToggleTrackMute: (trackId: String, muted: Boolean) -> Unit = { _, _ -> },
    librarySamples: List<SampleItem> = emptyList(),
    snapMode: ArrangerSnapMode = ArrangerSnapMode.BAR,
    selectedBlockId: String? = null,
    copiedBlock: com.example.arranger.ArrangerBlock? = null,
    audioBpmWarnings: List<AudioBpmWarning> = emptyList(),
    pendingLinkedBlockChoiceId: String? = null,
    canUndo: Boolean = false,
    canRedo: Boolean = false,
    onUndo: () -> Unit = {},
    onRedo: () -> Unit = {},
    onCycleSnapMode: () -> Unit = {},
    onDismissAudioBpmWarnings: () -> Unit = {},
    onSelectBlock: (String?) -> Unit = {},
    onTapBlock: (String) -> Unit = {},
    onOpenBlockInStudio: (blockId: String, editAllCopies: Boolean) -> Unit = { _, _ -> },
    onDismissLinkedBlockChoice: () -> Unit = {},
    onDropPatternOnTimeline: (patternId: String, trackId: String?, rawStep: Float?) -> Unit = { _, _, _ -> },
    onDropSampleOnTimeline: (sample: SampleItem, trackId: String?, rawStep: Float?) -> Unit = { _, _, _ -> },
    onImportMediaToArranger: (android.net.Uri) -> Unit = {},
    onMoveBlock: (blockId: String, targetTrackId: String, rawStep: Float) -> Unit = { _, _, _ -> },
    onResizeBlock: (blockId: String, rawLengthSteps: Float) -> Unit = { _, _ -> },
    onCopyBlock: (String) -> Unit = {},
    onPasteBlock: (trackId: String?, rawStep: Float?) -> Unit = { _, _ -> },
    onDuplicateBlock: (blockId: String, linked: Boolean) -> Unit = { _, _ -> },
    onSplitBlock: (String) -> Unit = {},
    onToggleBlockMute: (String) -> Unit = {},
    onDeleteBlock: (String) -> Unit = {},
    onAddSection: (name: String, type: ArrangerSectionType, lengthBars: Int) -> Unit = { _, _, _ -> },
    onRenameSection: (sectionId: String, name: String, type: ArrangerSectionType) -> Unit = { _, _, _ -> },
    onDuplicateSection: (String) -> Unit = {},
    onDeleteSection: (String) -> Unit = {},
    onMoveSection: (String, Int) -> Unit = { _, _ -> },
    onInsertBars: (atBar: Int, countBars: Int) -> Unit = { _, _ -> },
    onDoubleSection: (String) -> Unit = {},
    onSetSectionLengthBars: (String, Int) -> Unit = { _, _ -> },
    arrangerStructureTemplates: List<com.example.arranger.SongStructureTemplate> = com.example.arranger.ArrangerStructureTemplates.ALL_TEMPLATES,
    onApplyTemplate: (com.example.arranger.SongStructureTemplateId, Boolean) -> Unit = { _, _ -> },
    pendingLoopToSongProposal: com.example.arranger.LoopToSongProposal? = null,
    onRequestLoopToSong: () -> Unit = {},
    onConfirmLoopToSong: () -> Unit = {},
    onDismissLoopToSong: () -> Unit = {},
    arrangerTransitions: List<com.example.arranger.ArrangerTransitionSuggestion> = emptyList(),
    showArrangerTransitionsPanel: Boolean = false,
    onToggleTransitionsPanel: () -> Unit = {},
    onApplyTransition: (String) -> Unit = {},
    onApplyAllTransitions: () -> Unit = {},
    arrangerAutomationMode: Boolean = false,
    onToggleAutomationMode: () -> Unit = {},
    arrangerActiveAutomationTarget: com.example.arranger.ArrangerAutomationTarget = com.example.arranger.ArrangerAutomationTarget.VOLUME,
    arrangerActiveAutomationTrackId: String? = null,
    onSelectAutomationTarget: (com.example.arranger.ArrangerAutomationTarget) -> Unit = {},
    onSelectAutomationTrack: (String?) -> Unit = {},
    onCommitAutomation: (trackId: String, target: com.example.arranger.ArrangerAutomationTarget, points: List<com.example.arranger.AutomationPoint>) -> Unit = { _, _, _ -> },
    onClearAutomation: () -> Unit = {},
    showAiArrangementDialog: Boolean = false,
    aiArrangementQueryText: String = "",
    pendingAiArrangementProposal: com.example.arranger.AiArrangementProposal? = null,
    onOpenAiArrangementDialog: () -> Unit = {},
    onDismissAiArrangementDialog: () -> Unit = {},
    onSetAiArrangementQuery: (String) -> Unit = {},
    onPlanAiArrangementCommand: (String?) -> Unit = {},
    onConfirmAiArrangementProposal: () -> Unit = {},
    showArrangerMixerPanel: Boolean = false,
    onToggleMixerPanel: () -> Unit = {},
    showArrangerExportDialog: Boolean = false,
    onOpenExportDialog: () -> Unit = {},
    onDismissExportDialog: () -> Unit = {},
    isExporting: Boolean = false,
    exportProgress: Float = 0f,
    lastExportSummary: String? = null,
    onUpdateTrackMix: (trackId: String, label: String, (ArrangerTrack) -> ArrangerTrack) -> Unit = { _, _, _ -> },
    onToggleTrackSolo: (trackId: String) -> Unit = {},
    onToggleSectionTrackMute: (sectionId: String, trackId: String) -> Unit = { _, _ -> },
    onResetArrangerMixer: () -> Unit = {},
    onCreateVersion: (customLabel: String?, cloneCurrent: Boolean) -> Unit = { _, _ -> },
    onSwitchVersion: (versionId: String) -> Unit = {},
    onRenameVersion: (versionId: String, newLabel: String) -> Unit = { _, _ -> },
    onDeleteVersion: (versionId: String) -> Unit = {},
    onExportArrangerAudio: (uri: android.net.Uri, formatId: String, stem: ArrangerExportStem, bitDepth: WavBitDepth, exactDuration: Boolean) -> Unit = { _, _, _, _, _ -> },
    onExportArrangerStemsZip: (uri: android.net.Uri, bitDepth: WavBitDepth, exactDuration: Boolean) -> Unit = { _, _, _ -> },
    onExportArrangerMidi: (uri: android.net.Uri) -> Unit = {},
    onOpenMasterMixer: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val tokens = PulseForgeTheme.tokens
    var renamingPattern by remember { mutableStateOf<PatternData?>(null) }
    var showNewProjectDialog by remember { mutableStateOf(false) }
    var showRenameProjectDialog by remember { mutableStateOf(false) }
    var showTemplatesDialog by remember { mutableStateOf(false) }
    var contextMenuBlockId by remember { mutableStateOf<String?>(null) }
    var libraryDrag by remember { mutableStateOf<ArrangerLibraryDragState?>(null) }
    var dropTargetSlot by remember { mutableStateOf<Pair<String, Float>?>(null) }
    var rootWindowOrigin by remember { mutableStateOf(Offset.Zero) }
    val mediaImportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) onImportMediaToArranger(uri)
    }

    val sortedChain = remember(project.songChain) { project.songChain.sortedBy { it.orderIndex } }
    val totalBars = remember(sortedChain, project.patterns) {
        SongTimelinePlanner.totalBars(sortedChain, project.patterns)
    }
    val totalSteps = remember(sortedChain, project.patterns) {
        SongTimelinePlanner.totalSteps(sortedChain, project.patterns)
    }
    val estSeconds = remember(sortedChain, project.patterns, project.bpm) {
        SongTimelinePlanner.estimateDurationSeconds(sortedChain, project.patterns, project.bpm)
    }
    val estLabel = remember(estSeconds) {
        val secs = estSeconds.toInt().coerceAtLeast(0)
        val m = secs / 60
        val s = secs % 60
        String.format(java.util.Locale.FRANCE, "%d:%02d", m, s)
    }

    val effectiveArrangement = remember(project.arrangement, project.songChain, project.patterns, project.bassParams, project.updatedAtMs) {
        project.arrangement ?: com.example.arranger.ArrangementState.fromLegacyProject(project)
    }
    val arrTotalBars = remember(effectiveArrangement) {
        effectiveArrangement.totalBars(minimumBars = 1)
    }
    val normLoop = remember(effectiveArrangement, arrTotalBars) {
        effectiveArrangement.loopRegion.normalized(arrTotalBars)
    }
    val autoSaveTimeLabel = remember(lastAutoSaveMs) {
        if (lastAutoSaveMs <= 0L) "" else {
            val fmt = java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.FRANCE)
            fmt.format(java.util.Date(lastAutoSaveMs))
        }
    }
    val liveStatsState = statsFlow?.collectAsStateWithLifecycle()
    val liveStats = liveStatsState?.value
    val liveSongSample = liveStats?.currentSongSample ?: 0L
    val liveSongBar = if (project.songMode && liveStats != null) liveStats.currentSongBar else currentSongBar
    val liveIsPlaying = liveStats?.isPlaying ?: false
    val liveSampleRate = liveStats?.sampleRate ?: 48000

    val selectedBlock = remember(effectiveArrangement.blocks, selectedBlockId) {
        effectiveArrangement.blocks.firstOrNull { it.id == selectedBlockId }
    }
    val contextMenuBlock = remember(effectiveArrangement.blocks, contextMenuBlockId) {
        effectiveArrangement.blocks.firstOrNull { it.id == contextMenuBlockId }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .onGloballyPositioned { rootWindowOrigin = it.positionInWindow() },
    ) {
        LazyColumn(
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 12.dp, vertical = 10.dp),
        ) {
        if (recoveryCandidate != null) {
            item(key = "arranger_recovery_banner") {
                Surface(
                    color = tokens.accentWarning.copy(alpha = 0.16f),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, tokens.accentWarning, RoundedCornerShape(12.dp))
                        .testTag("arranger_recovery_banner"),
                ) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.padding(12.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.arranger_recovery_title),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = tokens.accentWarning,
                        )
                        Text(
                            text = stringResource(R.string.arranger_recovery_body, recoveryCandidate.projectName),
                            style = MaterialTheme.typography.bodySmall,
                            color = tokens.textPrimary,
                        )
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Button(
                                onClick = onRestoreRecovery,
                                colors = ButtonDefaults.buttonColors(containerColor = tokens.accentWarning),
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("arranger_recovery_restore_button"),
                            ) {
                                Text(stringResource(R.string.arranger_recovery_restore))
                            }
                            TextButton(
                                onClick = onDismissRecovery,
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("arranger_recovery_dismiss_button"),
                            ) {
                                Text(stringResource(R.string.arranger_recovery_dismiss), color = tokens.textSecondary)
                            }
                        }
                    }
                }
            }
        }

        // Section 1 : Arrangeur Multi-Pistes (Timeline 16 / 32 / 64 pas)
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.patterns_song_title),
                            style = MaterialTheme.typography.titleMedium,
                            color = tokens.accentSuccess,
                        )
                        if (sortedChain.isNotEmpty()) {
                            Text(
                                text = "$totalSteps pas · $totalBars mes. · ≈ $estLabel (${project.bpm} BPM)",
                                style = MaterialTheme.typography.labelSmall,
                                color = tokens.textSecondary,
                            )
                        }
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        FilterChip(
                            selected = project.songMode,
                            onClick = onToggleSongMode,
                            label = {
                                Text(
                                    text = if (project.songMode) "Morceau ON" else "Morceau OFF",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                )
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = tokens.accentSuccess.copy(alpha = 0.25f),
                                selectedLabelColor = tokens.accentSuccess,
                            ),
                            modifier = Modifier.testTag("arranger_song_mode_toggle"),
                        )
                        if (sortedChain.isNotEmpty()) {
                            TextButton(onClick = onClearSongChain) {
                                Text(stringResource(R.string.patterns_song_clear), color = tokens.accentDanger)
                            }
                        }
                    }
                }

                // Barre moteur LOT 1 : Position / Seek, Boucle de zone, Métronome, Sauvegarde auto
                Surface(
                    color = tokens.surface,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, tokens.border, RoundedCornerShape(12.dp))
                        .testTag("arranger_lot1_transport_card"),
                ) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.padding(10.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                text = stringResource(
                                    R.string.arranger_bar_counter,
                                    (currentSongBar.coerceIn(0, (arrTotalBars - 1).coerceAtLeast(0)) + 1),
                                    arrTotalBars,
                                ),
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = tokens.accentPrimary,
                            )
                            Text(
                                text = if (isAutoSaving) {
                                    stringResource(R.string.arranger_autosave_pending)
                                } else if (autoSaveTimeLabel.isNotEmpty()) {
                                    stringResource(R.string.arranger_autosave_saved, autoSaveTimeLabel)
                                } else {
                                    stringResource(R.string.patterns_saved_auto)
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = if (isAutoSaving) tokens.accentWarning else tokens.accentSuccess,
                            )
                        }

                        androidx.compose.material3.Slider(
                            value = currentSongBar.coerceIn(0, (arrTotalBars - 1).coerceAtLeast(0)).toFloat(),
                            onValueChange = { onSeekToBar(it.toInt()) },
                            valueRange = 0f..(arrTotalBars - 1).coerceAtLeast(1).toFloat(),
                            steps = (arrTotalBars - 2).coerceAtLeast(0),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("arranger_bar_seek_slider"),
                        )

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                        ) {
                            FilterChip(
                                selected = normLoop.enabled,
                                onClick = onToggleLoopRegion,
                                label = {
                                    Text(
                                        text = if (normLoop.enabled) {
                                            stringResource(R.string.arranger_loop_on)
                                        } else {
                                            stringResource(R.string.arranger_loop_off)
                                        },
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                    )
                                },
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("arranger_loop_toggle"),
                            )
                            FilterChip(
                                selected = metronomeEnabled,
                                onClick = onToggleMetronome,
                                label = {
                                    Text(
                                        text = stringResource(R.string.arranger_metronome),
                                        style = MaterialTheme.typography.labelSmall,
                                    )
                                },
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("arranger_metronome_toggle"),
                            )
                            Text(
                                text = stringResource(R.string.arranger_loop_range, normLoop.startBar + 1, normLoop.endBar),
                                style = MaterialTheme.typography.labelSmall,
                                color = tokens.textSecondary,
                            )
                            TextButton(
                                onClick = {
                                    val nextStart = (normLoop.startBar - 1).coerceAtLeast(0)
                                    onSetLoopRegionBars(nextStart, normLoop.endBar)
                                },
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("arranger_loop_start_minus"),
                            ) {
                                Text("D-")
                            }
                            TextButton(
                                onClick = {
                                    val nextStart = (normLoop.startBar + 1).coerceAtMost((normLoop.endBar - 1).coerceAtLeast(0))
                                    onSetLoopRegionBars(nextStart, normLoop.endBar)
                                },
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("arranger_loop_start_plus"),
                            ) {
                                Text("D+")
                            }
                            TextButton(
                                onClick = {
                                    val nextEnd = (normLoop.endBar - 1).coerceAtLeast(normLoop.startBar + 1)
                                    onSetLoopRegionBars(normLoop.startBar, nextEnd)
                                },
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("arranger_loop_end_minus"),
                            ) {
                                Text("F-")
                            }
                            TextButton(
                                onClick = {
                                    val nextEnd = (normLoop.endBar + 1).coerceAtMost(arrTotalBars)
                                    onSetLoopRegionBars(normLoop.startBar, nextEnd)
                                },
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("arranger_loop_end_plus"),
                            ) {
                                Text("F+")
                            }
                        }
                    }
                }

                // Avertissement BPM pour les prises audio non étirables (LOT 3)
                ArrangerAudioBpmWarningBanner(
                    warnings = audioBpmWarnings,
                    projectBpm = project.bpm,
                    samples = librarySamples,
                    onDismiss = onDismissAudioBpmWarnings,
                )

                // Barre LOT 5 : Versions (A/B...), Mixeur piste/section, Export & lien direct Master FX
                ArrangerVersionsBar(
                    arrangement = effectiveArrangement,
                    showMixerPanel = showArrangerMixerPanel,
                    onCreateVersion = onCreateVersion,
                    onSwitchVersion = onSwitchVersion,
                    onRenameVersion = onRenameVersion,
                    onDeleteVersion = onDeleteVersion,
                    onToggleMixerPanel = onToggleMixerPanel,
                    onOpenExportDialog = onOpenExportDialog,
                    onOpenMasterMixer = onOpenMasterMixer,
                )

                // Barre d'outils Construire vite (LOT 4 : Modèles, Boucle -> Morceau, Transitions, Automation, IA)
                ArrangerBuildFastToolbar(
                    transitionsCount = arrangerTransitions.count { !it.isApplied },
                    automationMode = arrangerAutomationMode,
                    onOpenTemplates = { showTemplatesDialog = true },
                    onRequestLoopToSong = onRequestLoopToSong,
                    onOpenTransitions = onToggleTransitionsPanel,
                    onToggleAutomationMode = onToggleAutomationMode,
                    onOpenAiPlanner = onOpenAiArrangementDialog,
                )

                if (showArrangerMixerPanel) {
                    ArrangerMixerAndSectionMutePanel(
                        arrangement = effectiveArrangement,
                        currentSongBar = liveSongBar,
                        onUpdateTrackMix = onUpdateTrackMix,
                        onToggleTrackSolo = onToggleTrackSolo,
                        onToggleSectionTrackMute = onToggleSectionTrackMute,
                        onResetMixer = onResetArrangerMixer,
                        onOpenMasterMixer = onOpenMasterMixer,
                        onClose = onToggleMixerPanel,
                    )
                }

                if (arrangerAutomationMode) {
                    ArrangerAutomationControlsBar(
                        activeTarget = arrangerActiveAutomationTarget,
                        activeTrackId = arrangerActiveAutomationTrackId,
                        tracks = effectiveArrangement.tracks,
                        onSelectTarget = onSelectAutomationTarget,
                        onSelectTrack = onSelectAutomationTrack,
                        onClearCurrentCurve = onClearAutomation,
                    )
                }

                // Vue Timeline Complète LOT 2 + LOT 3 + LOT 4 (zoom pincé, déplacement, étirement bord, aimant, glisser-déposer, automation dessinée)
                ArrangerTimelineView(
                    arrangement = effectiveArrangement,
                    patterns = project.patterns,
                    bpm = project.bpm,
                    sampleRate = liveSampleRate,
                    currentSongSample = liveSongSample,
                    currentSongBar = liveSongBar,
                    isPlaying = liveIsPlaying,
                    songMode = project.songMode,
                    onSeekToBar = onSeekToBar,
                    onToggleTrackMute = onToggleTrackMute,
                    snapMode = snapMode,
                    selectedBlockId = selectedBlockId,
                    canUndo = canUndo,
                    canRedo = canRedo,
                    onUndo = onUndo,
                    onRedo = onRedo,
                    onCycleSnapMode = onCycleSnapMode,
                    onSelectBlock = onSelectBlock,
                    onTapBlock = onTapBlock,
                    onLongPressBlock = { blkId -> contextMenuBlockId = blkId },
                    onLongPressEmptyLane = { trackId, rawStep ->
                        if (copiedBlock != null) {
                            onPasteBlock(trackId, rawStep)
                        } else {
                            val stepsPerBar = effectiveArrangement.stepsPerBar.coerceAtLeast(1)
                            onSeekToBar((rawStep / stepsPerBar).toInt().coerceAtLeast(0))
                        }
                    },
                    onMoveBlock = onMoveBlock,
                    onResizeBlock = onResizeBlock,
                    externalDragWindowPos = libraryDrag?.windowOffset,
                    externalDragLengthSteps = libraryDrag?.lengthSteps ?: effectiveArrangement.stepsPerBar,
                    onDropTargetUpdated = { dropTargetSlot = it },
                    automationMode = arrangerAutomationMode,
                    activeAutomationTarget = arrangerActiveAutomationTarget,
                    activeAutomationTrackId = arrangerActiveAutomationTrackId,
                    onCommitAutomation = onCommitAutomation,
                )

                // Barre d'actions rapides sur le bloc sélectionné / presse-papiers
                ArrangerSelectedBlockActionBar(
                    selectedBlock = selectedBlock,
                    hasCopiedBlock = copiedBlock != null,
                    stepsPerBar = effectiveArrangement.stepsPerBar,
                    onOpenStudio = onTapBlock,
                    onCopyBlock = onCopyBlock,
                    onPasteAtPlayhead = { onPasteBlock(null, null) },
                    onDuplicateLinked = { onDuplicateBlock(it, true) },
                    onDuplicateFree = { onDuplicateBlock(it, false) },
                    onSplitBlock = onSplitBlock,
                    onResizeByBars = { blkId, newLenSteps -> onResizeBlock(blkId, newLenSteps.toFloat()) },
                    onToggleMute = onToggleBlockMute,
                    onDeleteBlock = onDeleteBlock,
                )

                // Bibliothèque du projet (patterns, boucles & prises + import WAV/MP3/MIDI calé tempo)
                ArrangerProjectLibraryCard(
                    patterns = project.patterns,
                    samples = librarySamples,
                    onQuickTapPattern = { pat -> onDropPatternOnTimeline(pat.id, null, null) },
                    onQuickTapSample = { sample -> onDropSampleOnTimeline(sample, null, null) },
                    onImportMediaClick = {
                        mediaImportLauncher.launch(
                            arrayOf("audio/*", "audio/midi", "audio/x-midi", "application/x-midi", "*/*"),
                        )
                    },
                    onDragStart = { state -> libraryDrag = state },
                    onDragMove = { pos -> libraryDrag = libraryDrag?.copy(windowOffset = pos) },
                    onDragEnd = {
                        val drag = libraryDrag
                        val target = dropTargetSlot
                        if (drag != null) {
                            when {
                                drag.patternId != null -> onDropPatternOnTimeline(drag.patternId, target?.first, target?.second)
                                drag.sample != null -> onDropSampleOnTimeline(drag.sample, target?.first, target?.second)
                            }
                        }
                        libraryDrag = null
                        dropTargetSlot = null
                    },
                    onDragCancel = {
                        libraryDrag = null
                        dropTargetSlot = null
                    },
                )

                // Sections & Allonger (ajouter, renommer, dupliquer, supprimer, déplacer, insérer mesures, ×2, 8/16/32m)
                ArrangerSectionsAndExtendBar(
                    arrangement = effectiveArrangement,
                    currentSongBar = liveSongBar,
                    onSeekToBar = onSeekToBar,
                    onAddSection = onAddSection,
                    onRenameSection = onRenameSection,
                    onDuplicateSection = onDuplicateSection,
                    onDeleteSection = onDeleteSection,
                    onMoveSection = onMoveSection,
                    onInsertBars = onInsertBars,
                    onDoubleSection = onDoubleSection,
                    onSetSectionLengthBars = onSetSectionLengthBars,
                )

                // Structures prêtes à l'emploi (incl. Progressif 32/64) + Alignement global des pas
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                ) {
                    val activeLen = project.activePattern?.safeLength ?: 16
                    listOf(16, 32, 64).forEach { len ->
                        FilterChip(
                            selected = activeLen == len &&
                                project.bassPattern.safeLength == len &&
                                project.synthPattern.safeLength == len,
                            onClick = { onSyncAllModulesLength(len) },
                            label = {
                                Text(
                                    "Tout ${len}p",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                )
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = tokens.accentPrimary.copy(alpha = 0.24f),
                                selectedLabelColor = tokens.accentPrimary,
                            ),
                            modifier = Modifier.testTag("patterns_sync_len_$len"),
                        )
                    }
                    ArrangementPreset.entries.forEach { preset ->
                        val shortTitle = when (preset) {
                            ArrangementPreset.RADIO_STRUCTURE -> "Structure Radio"
                            ArrangementPreset.CLUB_DROP -> "Club Drop"
                            ArrangementPreset.MINIMAL_LIVE -> "Live compact"
                            ArrangementPreset.PROGRESSIVE_64 -> "Progressif 32/64"
                            ArrangementPreset.AMAPIANO_JOURNEY -> "Amapiano 64"
                            ArrangementPreset.PHONK_DRIFT -> "Phonk Drift"
                            ArrangementPreset.DRILL_WAR_STORY -> "Drill Story"
                            ArrangementPreset.TECHNO_HYPNOSIS -> "Techno Hypnose"
                        }
                        FilterChip(
                            selected = false,
                            onClick = { onApplyArrangementPreset(preset) },
                            label = { Text(shortTitle, style = MaterialTheme.typography.labelSmall) },
                            modifier = Modifier.testTag("arrangement_preset_${preset.id}"),
                        )
                    }
                }

                if (sortedChain.isEmpty()) {
                    Surface(
                        color = tokens.surface,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, tokens.border, RoundedCornerShape(12.dp)),
                    ) {
                        Text(
                            text = stringResource(R.string.patterns_song_empty),
                            style = MaterialTheme.typography.bodySmall,
                            color = tokens.textMuted,
                            modifier = Modifier.padding(14.dp),
                        )
                    }
                } else {
                    MultiTrackArrangerTimeline(
                        chain = sortedChain,
                        patterns = project.patterns,
                        songMode = project.songMode,
                        activeSongIndex = activeSongIndex,
                        onJumpToSection = onJumpToSongEntry,
                        onToggleStemMute = onToggleSongEntryStemMute,
                    )

                    // Cartes de contrôle par section (répétitions, ordre, duplication, suppression)
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                    ) {
                        sortedChain.forEachIndexed { idx, entry ->
                            val pat = project.patterns.firstOrNull { it.id == entry.patternId }
                            val patName = pat?.name ?: "?"
                            val secType = SongSectionType.inferFromPatternName(patName)
                            val isPlayingEntry = project.songMode && idx == activeSongIndex
                            val blockColor = sectionAccentColor(secType)
                            val entrySteps = SongTimelinePlanner.entrySteps(entry, project.patterns)

                            Surface(
                                color = if (isPlayingEntry) blockColor.copy(alpha = 0.22f) else tokens.surfaceElevated,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.border(
                                    width = if (isPlayingEntry) 1.5.dp else 1.dp,
                                    color = if (isPlayingEntry) blockColor else tokens.borderBright,
                                    shape = RoundedCornerShape(12.dp),
                                ),
                            ) {
                                Column(
                                    verticalArrangement = Arrangement.spacedBy(2.dp),
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        Text(
                                            text = "${idx + 1}. $patName (${entrySteps}p)",
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = FontWeight.Bold,
                                            color = if (isPlayingEntry) blockColor else tokens.textPrimary,
                                            maxLines = 1,
                                        )
                                        Surface(
                                            color = blockColor.copy(alpha = 0.2f),
                                            shape = RoundedCornerShape(6.dp),
                                            modifier = Modifier
                                                .minimumInteractiveComponentSize()
                                                .clip(RoundedCornerShape(6.dp))
                                                .clickable { onCycleSongRepeats(entry.id) }
                                                .testTag("song_repeat_chip_$idx"),
                                        ) {
                                            Text(
                                                text = "×${entry.repeats}",
                                                style = MaterialTheme.typography.labelSmall,
                                                fontWeight = FontWeight.Bold,
                                                color = blockColor,
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                            )
                                        }
                                    }
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        IconButton(
                                            onClick = { onJumpToSongEntry(idx) },
                                        ) {
                                            Icon(
                                                Icons.Filled.PlayArrow,
                                                contentDescription = "Lire section ${idx + 1}",
                                                tint = if (isPlayingEntry) blockColor else tokens.accentSuccess,
                                            )
                                        }
                                        IconButton(
                                            onClick = { onMoveSongEntry(idx, idx - 1) },
                                            enabled = idx > 0,
                                        ) {
                                            Icon(
                                                Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                                                contentDescription = "Déplacer avant",
                                                tint = if (idx > 0) tokens.textPrimary else tokens.textMuted,
                                            )
                                        }
                                        IconButton(
                                            onClick = { onMoveSongEntry(idx, idx + 1) },
                                            enabled = idx < sortedChain.lastIndex,
                                        ) {
                                            Icon(
                                                Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                                contentDescription = "Déplacer après",
                                                tint = if (idx < sortedChain.lastIndex) tokens.textPrimary else tokens.textMuted,
                                            )
                                        }
                                        IconButton(onClick = { onDuplicateSongEntry(entry.id) }) {
                                            Icon(
                                                Icons.Filled.ContentCopy,
                                                contentDescription = "Dupliquer section",
                                                tint = tokens.accentPrimary,
                                                modifier = Modifier.size(18.dp),
                                            )
                                        }
                                        IconButton(onClick = { onRemoveSongEntry(entry.id) }) {
                                            Icon(
                                                Icons.Filled.Close,
                                                contentDescription = stringResource(R.string.action_delete),
                                                tint = tokens.textMuted,
                                                modifier = Modifier.size(18.dp),
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Section 2 : Patterns (avec redimensionnement rapide 16p / 32p / 64p)
        item {
            Spacer(modifier = Modifier.height(4.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = stringResource(R.string.patterns_section_title, project.patterns.size),
                    style = MaterialTheme.typography.titleMedium,
                    color = tokens.accentPrimary,
                )
                Button(
                    onClick = onCreatePattern,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = tokens.accentPrimary,
                        contentColor = tokens.background,
                    ),
                    modifier = Modifier.testTag("create_pattern_button"),
                ) {
                    Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(stringResource(R.string.action_new))
                }
            }
        }

        items(project.patterns, key = { it.id }) { pat ->
            val isActive = pat.id == project.activePatternId
            val activeStepsCount = pat.tracks.sumOf { trk ->
                trk.steps.take(trk.safeLength).count { it.active }
            }
            Surface(
                color = if (isActive) tokens.surfaceHighest else tokens.surfaceElevated,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(
                        width = if (isActive) 1.5.dp else 1.dp,
                        color = if (isActive) tokens.accentPrimary else tokens.border,
                        shape = RoundedCornerShape(12.dp),
                    )
                    .clip(RoundedCornerShape(12.dp))
                    .clickable { onSelectPattern(pat.id) }
                    .testTag("pattern_card_${pat.orderIndex}"),
            ) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = pat.name,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = if (isActive) tokens.accentPrimary else tokens.textPrimary,
                            )
                            Text(
                                text = "${pat.timeSignature.displayLabel()} · ${pat.safeLength} pas · $activeStepsCount notes",
                                style = MaterialTheme.typography.labelSmall,
                                color = tokens.textSecondary,
                            )
                        }
                        IconButton(onClick = { onAddPatternToSong(pat.id) }) {
                            Icon(
                                Icons.Filled.PlaylistAdd,
                                contentDescription = stringResource(R.string.patterns_add_to_song),
                                tint = tokens.accentSuccess,
                            )
                        }
                        IconButton(onClick = { renamingPattern = pat }) {
                            Icon(
                                Icons.Filled.Edit,
                                contentDescription = stringResource(R.string.action_rename),
                                tint = tokens.textSecondary,
                            )
                        }
                        IconButton(onClick = { onDuplicatePattern(pat.id) }) {
                            Icon(
                                Icons.Filled.ContentCopy,
                                contentDescription = stringResource(R.string.action_duplicate),
                                tint = tokens.textSecondary,
                            )
                        }
                        IconButton(
                            onClick = { onDeletePattern(pat.id) },
                            enabled = project.patterns.size > 1,
                        ) {
                            Icon(
                                Icons.Filled.Delete,
                                contentDescription = stringResource(R.string.action_delete),
                                tint = if (project.patterns.size > 1) tokens.accentDanger else tokens.textMuted,
                            )
                        }
                    }

                    // Sélecteur rapide de longueur 16 / 32 / 64 pas par pattern
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = "Longueur :",
                            style = MaterialTheme.typography.labelSmall,
                            color = tokens.textMuted,
                        )
                        listOf(16, 32, 64).forEach { lenPreset ->
                            val selected = pat.safeLength == lenPreset
                            Surface(
                                color = if (selected) tokens.accentPrimary.copy(alpha = 0.22f) else tokens.surface,
                                shape = RoundedCornerShape(6.dp),
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .border(
                                        1.dp,
                                        if (selected) tokens.accentPrimary else tokens.border,
                                        RoundedCornerShape(6.dp),
                                    )
                                    .clip(RoundedCornerShape(6.dp))
                                    .clickable { onSetPatternLength(pat.id, lenPreset) }
                                    .testTag("pattern_len_${pat.orderIndex}_$lenPreset"),
                            ) {
                                Text(
                                    text = "${lenPreset}p",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                    color = if (selected) tokens.accentPrimary else tokens.textSecondary,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                )
                            }
                        }
                    }
                }
            }
        }

        // Section 3 : Projets locaux Room
        item {
            Spacer(modifier = Modifier.height(6.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column {
                    Text(
                        text = stringResource(R.string.patterns_projects_title),
                        style = MaterialTheme.typography.titleMedium,
                        color = tokens.accentSecondary,
                    )
                    Text(
                        text = stringResource(R.string.patterns_saved_auto),
                        style = MaterialTheme.typography.labelSmall,
                        color = tokens.accentSuccess,
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    IconButton(onClick = { showRenameProjectDialog = true }) {
                        Icon(Icons.Filled.Edit, contentDescription = stringResource(R.string.action_rename), tint = tokens.textSecondary)
                    }
                    Button(
                        onClick = { showNewProjectDialog = true },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = tokens.accentSecondary,
                            contentColor = tokens.textPrimary,
                        ),
                        modifier = Modifier.testTag("new_project_button"),
                    ) {
                        Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(stringResource(R.string.action_new))
                    }
                }
            }
        }

        items(projects, key = { it.id }) { summary ->
            val isCurrent = summary.id == project.id
            Surface(
                color = if (isCurrent) tokens.surfaceHighest else tokens.surfaceElevated,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(
                        width = if (isCurrent) 1.5.dp else 1.dp,
                        color = if (isCurrent) tokens.accentSecondary else tokens.border,
                        shape = RoundedCornerShape(12.dp),
                    )
                    .clip(RoundedCornerShape(12.dp))
                    .clickable { if (!isCurrent) onLoadProject(summary.id) },
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                ) {
                    Icon(
                        Icons.Filled.FolderOpen,
                        contentDescription = null,
                        tint = if (isCurrent) tokens.accentSecondary else tokens.textMuted,
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = summary.name,
                            style = MaterialTheme.typography.titleSmall,
                            color = if (isCurrent) tokens.accentSecondary else tokens.textPrimary,
                        )
                        Text(
                            text = "${summary.bpm} BPM · ${stringResource(summary.kitType.labelRes)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = tokens.textSecondary,
                        )
                    }
                    IconButton(
                        onClick = { onDeleteProject(summary.id) },
                        enabled = projects.size > 1,
                    ) {
                        Icon(
                            Icons.Filled.Delete,
                            contentDescription = stringResource(R.string.action_delete),
                            tint = if (projects.size > 1) tokens.accentDanger else tokens.textMuted,
                        )
                    }
                }
            }
        }

        item { Spacer(modifier = Modifier.height(12.dp)) }
    }

    renamingPattern?.let { pat ->
        var text by remember(pat.id) { mutableStateOf(pat.name) }
        val focusManager = LocalFocusManager.current
        val keyboardController = LocalSoftwareKeyboardController.current
        val dismiss: () -> Unit = {
            focusManager.clearFocus(force = true)
            keyboardController?.hide()
            renamingPattern = null
        }
        DisposableEffect(pat.id) { onDispose { keyboardController?.hide() } }
        AlertDialog(
            onDismissRequest = dismiss,
            containerColor = tokens.surfaceElevated,
            title = { Text(stringResource(R.string.action_rename)) },
            text = {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    label = { Text(stringResource(R.string.patterns_pattern_name_hint)) },
                    singleLine = true,
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onRenamePattern(pat.id, text)
                        dismiss()
                    },
                ) { Text(stringResource(R.string.action_save)) }
            },
            dismissButton = {
                TextButton(onClick = dismiss) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        )
    }

    if (showRenameProjectDialog) {
        var text by remember(project.id) { mutableStateOf(project.name) }
        val focusManager = LocalFocusManager.current
        val keyboardController = LocalSoftwareKeyboardController.current
        val dismiss: () -> Unit = {
            focusManager.clearFocus(force = true)
            keyboardController?.hide()
            showRenameProjectDialog = false
        }
        DisposableEffect(Unit) { onDispose { keyboardController?.hide() } }
        AlertDialog(
            onDismissRequest = dismiss,
            containerColor = tokens.surfaceElevated,
            title = { Text(stringResource(R.string.action_rename)) },
            text = {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    label = { Text(stringResource(R.string.patterns_project_name_hint)) },
                    singleLine = true,
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onRenameCurrentProject(text)
                        dismiss()
                    },
                ) { Text(stringResource(R.string.action_save)) }
            },
            dismissButton = {
                TextButton(onClick = dismiss) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        )
    }

    if (showNewProjectDialog) {
        var name by remember { mutableStateOf("Session ${projects.size + 1}") }
        var kit by remember { mutableStateOf(DrumKitType.TR_808) }
        val focusManager = LocalFocusManager.current
        val keyboardController = LocalSoftwareKeyboardController.current
        val dismiss: () -> Unit = {
            focusManager.clearFocus(force = true)
            keyboardController?.hide()
            showNewProjectDialog = false
        }
        DisposableEffect(Unit) { onDispose { keyboardController?.hide() } }
        AlertDialog(
            onDismissRequest = dismiss,
            containerColor = tokens.surfaceElevated,
            title = { Text(stringResource(R.string.patterns_new_project)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text(stringResource(R.string.patterns_project_name_hint)) },
                        singleLine = true,
                    )
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                    ) {
                        DrumKitType.entries.forEach { k ->
                            FilterChip(
                                selected = kit == k,
                                onClick = { kit = k },
                                label = { Text(stringResource(k.labelRes), style = MaterialTheme.typography.labelSmall) },
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onCreateProject(name, kit)
                        dismiss()
                    },
                ) { Text(stringResource(R.string.action_new)) }
            },
            dismissButton = {
                TextButton(onClick = dismiss) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        )
    }

    contextMenuBlock?.let { blk ->
        ArrangerBlockContextMenuDialog(
            block = blk,
            stepsPerBar = effectiveArrangement.stepsPerBar,
            hasClipboard = copiedBlock != null,
            onDismiss = { contextMenuBlockId = null },
            onOpenStudio = { onTapBlock(blk.id) },
            onCopy = { onCopyBlock(blk.id) },
            onPasteHere = { onPasteBlock(blk.trackId, (blk.endStep).toFloat()) },
            onDuplicateLinked = { onDuplicateBlock(blk.id, true) },
            onDuplicateFree = { onDuplicateBlock(blk.id, false) },
            onSplit = { onSplitBlock(blk.id) },
            onStretchBars = { newLenSteps -> onResizeBlock(blk.id, newLenSteps.toFloat()) },
            onToggleMute = { onToggleBlockMute(blk.id) },
            onDelete = { onDeleteBlock(blk.id) },
        )
    }

    pendingLinkedBlockChoiceId?.let { blkId ->
        ArrangerLinkedCopyChoiceDialog(
            arrangement = effectiveArrangement,
            blockId = blkId,
            onEditAllCopies = { onOpenBlockInStudio(blkId, true) },
            onEditOnlyHere = { onOpenBlockInStudio(blkId, false) },
            onOpenContextMenu = {
                onDismissLinkedBlockChoice()
                contextMenuBlockId = blkId
            },
            onDismiss = onDismissLinkedBlockChoice,
        )
    }

    libraryDrag?.let { drag ->
        val localPos = drag.windowOffset - rootWindowOrigin
        Surface(
            color = tokens.accentSuccess,
            shape = RoundedCornerShape(10.dp),
            shadowElevation = 6.dp,
            modifier = Modifier.offset {
                IntOffset(
                    x = (localPos.x - 40f).roundToInt(),
                    y = (localPos.y - 44f).roundToInt(),
                )
            },
        ) {
            Text(
                text = drag.label,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                color = tokens.background,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            )
        }
    }

    if (showTemplatesDialog) {
        ArrangerTemplatePickerDialog(
            templates = arrangerStructureTemplates,
            onSelectTemplate = onApplyTemplate,
            onDismiss = { showTemplatesDialog = false },
        )
    }

    pendingLoopToSongProposal?.let { proposal ->
        ArrangerLoopToSongPreviewDialog(
            proposal = proposal,
            onConfirm = onConfirmLoopToSong,
            onDismiss = onDismissLoopToSong,
        )
    }

    if (showArrangerTransitionsPanel) {
        ArrangerTransitionsSheet(
            suggestions = arrangerTransitions,
            onApplySuggestion = onApplyTransition,
            onApplyAll = onApplyAllTransitions,
            onDismiss = onToggleTransitionsPanel,
        )
    }

    if (showAiArrangementDialog) {
        ArrangerAiCommandDialog(
            queryText = aiArrangementQueryText,
            onQueryChanged = onSetAiArrangementQuery,
            proposal = pendingAiArrangementProposal,
            onPlanCommand = { onPlanAiArrangementCommand(it) },
            onConfirmProposal = onConfirmAiArrangementProposal,
            onDismiss = onDismissAiArrangementDialog,
        )
    }

    if (showArrangerExportDialog) {
        ArrangerExportDialog(
            projectName = project.name,
            isExporting = isExporting,
            exportProgress = exportProgress,
            lastExportSummary = lastExportSummary,
            onExportAudio = onExportArrangerAudio,
            onExportStemsZip = onExportArrangerStemsZip,
            onExportMidi = onExportArrangerMidi,
            onOpenMasterMixer = onOpenMasterMixer,
            onDismiss = onDismissExportDialog,
        )
    }
    }
}

@Composable
private fun MultiTrackArrangerTimeline(
    chain: List<SongEntry>,
    patterns: List<PatternData>,
    songMode: Boolean,
    activeSongIndex: Int,
    onJumpToSection: (Int) -> Unit,
    onToggleStemMute: (entryId: String, stem: SongStem) -> Unit,
) {
    val tokens = PulseForgeTheme.tokens

    Surface(
        color = tokens.surface,
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, tokens.border, RoundedCornerShape(12.dp))
            .testTag("song_timeline_ribbon"),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(8.dp),
        ) {
            // Colonne fixe des 3 pistes musicales
            Column(
                verticalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.width(66.dp),
            ) {
                Box(
                    contentAlignment = Alignment.CenterStart,
                    modifier = Modifier.height(48.dp),
                ) {
                    Text(
                        text = "Sections",
                        style = MaterialTheme.typography.labelSmall,
                        color = tokens.textMuted,
                    )
                }
                ArrangerLaneLabel(label = SongStem.DRUMS.label, accent = tokens.accentPrimary)
                ArrangerLaneLabel(label = SongStem.BASS.label, accent = tokens.accentWarning)
                ArrangerLaneLabel(label = SongStem.SYNTH.label, accent = tokens.accentSecondary)
            }

            Spacer(modifier = Modifier.width(6.dp))

            // Grille horizontale défilable proportionnelle aux longueurs 16/32/64 pas × répétitions
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier
                    .weight(1f)
                    .horizontalScroll(rememberScrollState()),
            ) {
                chain.forEachIndexed { idx, entry ->
                    val pat = patterns.firstOrNull { it.id == entry.patternId }
                    val patName = pat?.name ?: "?"
                    val patLen = pat?.safeLength ?: 16
                    val secType = SongSectionType.inferFromPatternName(patName)
                    val isPlayingEntry = songMode && idx == activeSongIndex
                    val sectionColor = sectionAccentColor(secType)
                    val entryBars = SongTimelinePlanner.entryBars(entry, patterns)
                    val columnWidth = (88 + (entryBars.coerceIn(1, 16) * 14)).dp

                    Column(
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.width(columnWidth),
                    ) {
                        // En-tête de section cliquable pour sauter directement à cette section
                        Surface(
                            color = if (isPlayingEntry) sectionColor.copy(alpha = 0.9f) else sectionColor.copy(alpha = 0.18f),
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .border(
                                    width = if (isPlayingEntry) 1.5.dp else 1.dp,
                                    color = sectionColor,
                                    shape = RoundedCornerShape(8.dp),
                                )
                                .clip(RoundedCornerShape(8.dp))
                                .clickable { onJumpToSection(idx) }
                                .testTag("arranger_section_header_$idx"),
                        ) {
                            Column(
                                verticalArrangement = Arrangement.Center,
                                modifier = Modifier.padding(horizontal = 8.dp),
                            ) {
                                Text(
                                    text = "${idx + 1}. $patName",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = if (isPlayingEntry) tokens.background else tokens.textPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = "${patLen}p · ×${entry.repeats}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (isPlayingEntry) tokens.background.copy(alpha = 0.85f) else sectionColor,
                                    maxLines = 1,
                                )
                            }
                        }

                        // Pistes 1..3 : Batterie / Basse / Synthé (clic = Mute/Active dans cette section)
                        ArrangerStemBlock(
                            muted = entry.muteDrums,
                            isPlayingSection = isPlayingEntry,
                            accent = tokens.accentPrimary,
                            label = "BAT",
                            testTag = "arranger_cell_${idx}_drums",
                            onClick = { onToggleStemMute(entry.id, SongStem.DRUMS) },
                        )
                        ArrangerStemBlock(
                            muted = entry.muteBass,
                            isPlayingSection = isPlayingEntry,
                            accent = tokens.accentWarning,
                            label = "BAS",
                            testTag = "arranger_cell_${idx}_bass",
                            onClick = { onToggleStemMute(entry.id, SongStem.BASS) },
                        )
                        ArrangerStemBlock(
                            muted = entry.muteSynth,
                            isPlayingSection = isPlayingEntry,
                            accent = tokens.accentSecondary,
                            label = "SYN",
                            testTag = "arranger_cell_${idx}_synth",
                            onClick = { onToggleStemMute(entry.id, SongStem.SYNTH) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ArrangerLaneLabel(
    label: String,
    accent: Color,
) {
    val tokens = PulseForgeTheme.tokens
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        modifier = Modifier
            .fillMaxWidth()
            .height(48.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(tokens.surfaceElevated)
            .padding(horizontal = 6.dp),
    ) {
        Box(
            modifier = Modifier
                .width(4.dp)
                .height(22.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(accent),
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            color = tokens.textPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun ArrangerStemBlock(
    muted: Boolean,
    isPlayingSection: Boolean,
    accent: Color,
    label: String,
    testTag: String,
    onClick: () -> Unit,
) {
    val tokens = PulseForgeTheme.tokens
    val bg = when {
        muted -> tokens.surfaceElevated.copy(alpha = 0.45f)
        isPlayingSection -> accent.copy(alpha = 0.42f)
        else -> accent.copy(alpha = 0.22f)
    }
    val borderColor = when {
        muted -> tokens.border
        isPlayingSection -> tokens.textPrimary
        else -> accent.copy(alpha = 0.7f)
    }
    Surface(
        color = bg,
        shape = RoundedCornerShape(8.dp),
        modifier = Modifier
            .fillMaxWidth()
            .height(48.dp)
            .border(1.dp, borderColor, RoundedCornerShape(8.dp))
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .testTag(testTag),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
            modifier = Modifier.padding(horizontal = 6.dp),
        ) {
            Icon(
                imageVector = if (muted) Icons.Filled.VolumeOff else Icons.Filled.VolumeUp,
                contentDescription = if (muted) "$label muet" else "$label actif",
                tint = if (muted) tokens.textMuted else accent,
                modifier = Modifier.size(14.dp),
            )
            Spacer(modifier = Modifier.width(4.dp))
            Text(
                text = if (muted) "OFF" else label,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                color = if (muted) tokens.textMuted else tokens.textPrimary,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun sectionAccentColor(secType: SongSectionType): Color {
    val tokens = PulseForgeTheme.tokens
    return when (secType) {
        SongSectionType.INTRO -> tokens.accentPrimary
        SongSectionType.VERSE -> tokens.accentSecondary
        SongSectionType.CHORUS -> tokens.accentSuccess
        SongSectionType.BREAK -> tokens.accentWarning
        SongSectionType.DROP -> tokens.accentDanger
        SongSectionType.OUTRO -> tokens.textMuted
    }
}
