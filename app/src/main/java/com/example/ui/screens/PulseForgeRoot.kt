package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.Piano
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.ViewTimeline
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.AutoFixHigh
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.FileDownload
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material.icons.outlined.LibraryMusic
import androidx.compose.material.icons.outlined.Piano
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.ViewTimeline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.arranger.effectiveArrangement
import com.example.ai.AiQuickActionsCatalog
import com.example.ai.InstantLiveMacro
import com.example.ai.SmartActionType
import com.example.ai.SmartFloatingAdvisor
import com.example.ui.StudioDestination
import com.example.ui.StudioHub
import com.example.ui.StudioViewModel
import com.example.ui.components.AboutStudioDialog
import com.example.ui.components.AiQuickSheet
import com.example.ui.components.FirstBeatGuideDialog
import com.example.ui.components.FloatingMiniPlayer
import com.example.ui.components.MfthSplashOverlay
import com.example.ui.components.PadEditorSheet
import com.example.ui.components.StepDetailSheet
import com.example.ui.components.StudioSpeedDialOverlay
import com.example.ui.components.TransportBar
import com.example.ui.theme.PulseForgeTheme

private data class NavItem(
    val dest: StudioDestination,
    val labelRes: Int,
    val activeIcon: ImageVector,
    val inactiveIcon: ImageVector,
    val testTag: String,
)

private data class HubNavItem(
    val hub: StudioHub,
    val labelRes: Int,
    val activeIcon: ImageVector,
    val inactiveIcon: ImageVector,
    val testTag: String,
)

private val studioHubItems = listOf(
    HubNavItem(StudioHub.PLAY, R.string.hub_play, Icons.Filled.GridView, Icons.Outlined.GridView, "hub_play"),
    HubNavItem(StudioHub.SEQUENCE, R.string.hub_sequence, Icons.Filled.ViewTimeline, Icons.Outlined.ViewTimeline, "hub_seq"),
    HubNavItem(StudioHub.SYNTHS, R.string.hub_synths, Icons.Filled.Piano, Icons.Outlined.Piano, "hub_synths"),
    HubNavItem(StudioHub.MIX, R.string.hub_mix, Icons.Filled.Tune, Icons.Outlined.Tune, "hub_mix"),
    HubNavItem(StudioHub.STUDIO, R.string.hub_studio, Icons.Filled.AutoAwesome, Icons.Outlined.AutoAwesome, "hub_studio"),
)

private val studioNavItems = listOf(
    NavItem(StudioDestination.PADS, R.string.nav_pads, Icons.Filled.GridView, Icons.Outlined.GridView, "nav_pads"),
    NavItem(StudioDestination.CREATE, R.string.nav_create, Icons.Filled.AutoFixHigh, Icons.Outlined.AutoFixHigh, "nav_create"),
    NavItem(StudioDestination.SEQUENCER, R.string.nav_sequencer, Icons.Filled.ViewTimeline, Icons.Outlined.ViewTimeline, "nav_sequencer"),
    NavItem(StudioDestination.BASS, R.string.nav_bass, Icons.Filled.GraphicEq, Icons.Outlined.GraphicEq, "nav_bass"),
    NavItem(StudioDestination.SYNTH, R.string.nav_synth, Icons.Filled.Piano, Icons.Outlined.Piano, "nav_synth"),
    NavItem(StudioDestination.MIXER_FX, R.string.nav_mixer_fx, Icons.Filled.Tune, Icons.Outlined.Tune, "nav_mixer_fx"),
    NavItem(StudioDestination.LIVE, R.string.nav_live, Icons.Filled.Bolt, Icons.Outlined.Bolt, "nav_live"),
    NavItem(StudioDestination.LIBRARY, R.string.nav_library, Icons.Filled.LibraryMusic, Icons.Outlined.LibraryMusic, "nav_library"),
    NavItem(StudioDestination.AI, R.string.nav_ai, Icons.Filled.AutoAwesome, Icons.Outlined.AutoAwesome, "nav_ai"),
    NavItem(StudioDestination.PATTERNS, R.string.nav_patterns, Icons.Filled.Layers, Icons.Outlined.Layers, "nav_patterns"),
    NavItem(StudioDestination.EXPORT_MIDI, R.string.nav_export, Icons.Filled.FileDownload, Icons.Outlined.FileDownload, "nav_export"),
    NavItem(StudioDestination.DIAGNOSTIC, R.string.nav_diagnostic, Icons.Filled.Speed, Icons.Outlined.Speed, "nav_diagnostic"),
)

private val studioNavByDest = studioNavItems.associateBy { it.dest }

@Composable
fun PulseForgeRoot(viewModel: StudioViewModel) {
    val tokens = PulseForgeTheme.tokens
    val ui by viewModel.uiState.collectAsStateWithLifecycle()
    val isPlaying by viewModel.isPlayingFlow.collectAsStateWithLifecycle()
    val audioHealth by viewModel.audioHealthSnapshot.collectAsStateWithLifecycle()
    val localRuntimeState by viewModel.localRuntimeState.collectAsStateWithLifecycle()
    val geminiStreamingPreview by viewModel.geminiStreamingPreview.collectAsStateWithLifecycle()
    val cloudStreamingPreview by viewModel.cloudStreamingPreview.collectAsStateWithLifecycle()
    val appLogs by viewModel.appLogs.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current

    LaunchedEffect(ui.destination) {
        focusManager.clearFocus(force = true)
        keyboardController?.hide()
    }

    LaunchedEffect(Unit) {
        viewModel.messages.collect { msg ->
            snackbarHostState.showSnackbar(msg)
        }
    }

    BackHandler(
        enabled = ui.showSplashOverlay ||
            ui.showAboutDialog ||
            ui.showWikiSheet ||
            ui.speedDialOpen ||
            ui.showAiQuickSheet ||
            ui.floatingPlayerExpanded ||
            ui.destination != StudioDestination.PADS,
    ) {
        when {
            ui.showSplashOverlay -> viewModel.dismissSplashOverlay()
            ui.showAboutDialog -> viewModel.setShowAboutDialog(false)
            ui.showWikiSheet -> viewModel.setShowWikiSheet(false)
            ui.speedDialOpen -> viewModel.setSpeedDialOpen(false)
            ui.showAiQuickSheet -> viewModel.setShowAiQuickSheet(false)
            ui.floatingPlayerExpanded -> viewModel.setFloatingPlayerExpanded(false)
            else -> viewModel.navigate(StudioDestination.PADS)
        }
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(tokens.background, tokens.surface),
                ),
            ),
    ) {
        val useRail = maxWidth >= 640.dp

        Scaffold(
            containerColor = tokens.background,
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = { SnackbarHost(snackbarHostState) },
            bottomBar = {
                if (!useRail) {
                    val activeHub = StudioHub.hubFor(ui.destination)
                    NavigationBar(
                        containerColor = tokens.surface,
                        windowInsets = WindowInsets.navigationBars,
                        modifier = Modifier.border(1.dp, tokens.border),
                    ) {
                        studioHubItems.forEach { hubItem ->
                            val selected = activeHub == hubItem.hub
                            NavigationBarItem(
                                selected = selected,
                                onClick = { viewModel.selectHub(hubItem.hub) },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) hubItem.activeIcon else hubItem.inactiveIcon,
                                        contentDescription = stringResource(hubItem.labelRes),
                                    )
                                },
                                label = {
                                    Text(
                                        text = stringResource(hubItem.labelRes),
                                        style = MaterialTheme.typography.labelSmall,
                                        maxLines = 1,
                                    )
                                },
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = tokens.accentPrimary,
                                    selectedTextColor = tokens.accentPrimary,
                                    indicatorColor = tokens.accentPrimary.copy(alpha = 0.18f),
                                    unselectedIconColor = tokens.textMuted,
                                    unselectedTextColor = tokens.textMuted,
                                ),
                                modifier = Modifier.testTag(hubItem.testTag),
                            )
                        }
                    }
                }
            },
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
            ) {
                if (useRail) {
                    val activeHub = StudioHub.hubFor(ui.destination)
                    NavigationRail(
                        containerColor = tokens.surface,
                        modifier = Modifier
                            .fillMaxHeight()
                            .border(1.dp, tokens.border),
                    ) {
                        studioHubItems.forEach { hubItem ->
                            val selected = activeHub == hubItem.hub
                            NavigationRailItem(
                                selected = selected,
                                onClick = { viewModel.selectHub(hubItem.hub) },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) hubItem.activeIcon else hubItem.inactiveIcon,
                                        contentDescription = stringResource(hubItem.labelRes),
                                    )
                                },
                                label = { Text(stringResource(hubItem.labelRes), style = MaterialTheme.typography.labelSmall) },
                                colors = NavigationRailItemDefaults.colors(
                                    selectedIconColor = tokens.accentPrimary,
                                    selectedTextColor = tokens.accentPrimary,
                                    indicatorColor = tokens.accentPrimary.copy(alpha = 0.16f),
                                    unselectedIconColor = tokens.textMuted,
                                    unselectedTextColor = tokens.textMuted,
                                ),
                                modifier = Modifier.testTag(hubItem.testTag),
                            )
                        }
                    }
                }

                Column(modifier = Modifier.weight(1f).fillMaxHeight()) {
                    TransportBarHost(
                        statsFlow = viewModel.audioStats,
                        projectName = ui.project.name,
                        bpm = ui.project.bpm,
                        swingPercent = ui.project.swingPercent,
                        songMode = ui.project.songMode,
                        isRecording = ui.isRecording,
                        metronomeEnabled = ui.metronomeEnabled,
                        countInEnabled = ui.countInEnabled,
                        canUndo = ui.canUndo,
                        canRedo = ui.canRedo,
                        onTogglePlay = viewModel::togglePlay,
                        onStop = viewModel::stopTransport,
                        onToggleRec = viewModel::toggleRecord,
                        onBpmChange = viewModel::setBpm,
                        onTapTempo = viewModel::tapTempo,
                        onSwingChange = viewModel::setSwing,
                        onToggleMetronome = viewModel::toggleMetronome,
                        onToggleCountIn = viewModel::toggleCountIn,
                        onToggleSongMode = viewModel::toggleSongMode,
                        onUndo = viewModel::undo,
                        onRedo = viewModel::redo,
                        onClearClip = viewModel::clearClip,
                        onOpenGuide = { viewModel.setShowGuide(true) },
                        floatingPlayerVisible = ui.floatingPlayerVisible,
                        onOpenAiQuickSheet = { viewModel.setShowAiQuickSheet(true) },
                        onToggleFloatingPlayer = { viewModel.setFloatingPlayerVisible(!ui.floatingPlayerVisible) },
                        onVariation = viewModel::applyStyleVariation,
                        onHumanize = viewModel::humanizeActivePattern,
                        onRandomStyle = viewModel::applyRandomStyle,
                        onDuplicatePattern = viewModel::duplicateActivePatternAndSwitch,
                        onCaptureScene = viewModel::quickCaptureNextEmptyScene,
                        onUnmuteAll = viewModel::unmuteAll,
                        onPanic = viewModel::panic,
                        onOpenExport = { viewModel.navigate(StudioDestination.EXPORT_MIDI) },
                        onOpenDiagnostic = { viewModel.navigate(StudioDestination.DIAGNOSTIC) },
                        onStabilizeAudio = viewModel::stabilizeAudioHealth,
                        onOpenWiki = { viewModel.setShowWikiSheet(true) },
                        onOpenAbout = { viewModel.setShowAboutDialog(true) },
                    )

                    StudioSubTabRow(
                        activeDestination = ui.destination,
                        onSelectDestination = viewModel::navigate,
                    )

                    AnimatedVisibility(visible = !ui.isLoading && !ui.settings.onboardingDismissed) {
                        Surface(
                            color = tokens.accentPrimary.copy(alpha = 0.12f),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 10.dp, vertical = 4.dp)
                                .border(1.dp, tokens.accentPrimary.copy(alpha = 0.35f), RoundedCornerShape(10.dp)),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = stringResource(R.string.guide_banner_title),
                                        style = MaterialTheme.typography.labelLarge,
                                        color = tokens.accentPrimary,
                                    )
                                    Text(
                                        text = stringResource(R.string.guide_banner_sub),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = tokens.textSecondary,
                                    )
                                }
                                TextButton(onClick = { viewModel.setShowGuide(true) }) {
                                    Text(stringResource(R.string.action_help))
                                }
                                IconButton(onClick = viewModel::dismissOnboardingBanner) {
                                    Icon(
                                        Icons.Filled.Close,
                                        contentDescription = stringResource(R.string.action_close),
                                        tint = tokens.textMuted,
                                    )
                                }
                            }
                        }
                    }

                    if (ui.isLoading) {
                        Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                            CircularProgressIndicator(color = tokens.accentPrimary)
                        }
                    } else {
                        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(bottom = if (ui.floatingPlayerVisible) 68.dp else 0.dp),
                            ) {
                                StudioDestinationContent(
                                    viewModel = viewModel,
                                    ui = ui,
                                    isPlaying = isPlaying,
                                )
                            }

                            // Lecteur flottant persistant et dépliable (ne collecte stats que s'il est visible)
                            val showFab = !ui.floatingPlayerExpanded
                            val miniEndPadding = if (showFab) 80.dp else 10.dp
                            if (ui.floatingPlayerVisible) {
                                FloatingMiniPlayerHost(
                                    statsFlow = viewModel.audioStats,
                                    visible = true,
                                    expanded = ui.floatingPlayerExpanded,
                                    patternName = ui.project.activePattern?.name ?: ui.project.name,
                                    bpm = ui.project.bpm,
                                    masterGain = ui.project.masterGain,
                                    isRecording = ui.isRecording,
                                    canUndo = ui.canUndo,
                                    canRedo = ui.canRedo,
                                    mixerChannels = ui.project.mixerChannels,
                                    onToggleExpanded = { viewModel.setFloatingPlayerExpanded(!ui.floatingPlayerExpanded) },
                                    onTogglePlay = viewModel::togglePlay,
                                    onStop = viewModel::stopTransport,
                                    onToggleRec = viewModel::toggleRecord,
                                    onUndo = viewModel::undo,
                                    onRedo = viewModel::redo,
                                    onTapTempo = viewModel::tapTempo,
                                    onNudgeBpm = viewModel::nudgeBpm,
                                    onMasterGainChange = viewModel::setMasterGain,
                                    onToggleBusMute = viewModel::toggleBusMute,
                                    onOpenAiQuickSheet = { viewModel.setShowAiQuickSheet(true) },
                                    modifier = Modifier
                                        .align(Alignment.BottomCenter)
                                        .padding(start = 10.dp, end = miniEndPadding, bottom = 10.dp),
                                )
                            }

                            // Bouton flottant intelligent déplaçable (dérivé d'un snapshot grossier, pas 20 Hz)
                            if (showFab) {
                                val hasMutedBuses = ui.project.mixerChannels.any { it.muted }
                                val smartRec = remember(
                                    ui.destination,
                                    audioHealth,
                                    ui.isRecording,
                                    ui.isAiBusy,
                                    hasMutedBuses,
                                    ui.activePerformanceFxId,
                                    ui.pendingAiPlan,
                                    ui.aiControlMode,
                                ) {
                                    SmartFloatingAdvisor.advise(
                                        destination = ui.destination,
                                        isPlaying = audioHealth.isPlaying,
                                        isRecording = ui.isRecording,
                                        isAiBusy = ui.isAiBusy,
                                        isClipping = audioHealth.isClipping,
                                        underrunCount = audioHealth.underrunCount,
                                        cpuLoadPercent = audioHealth.cpuLoadBucket,
                                        hasMutedBuses = hasMutedBuses,
                                        hasActivePerfFx = ui.activePerformanceFxId != null,
                                        hasPendingAiPlan = ui.pendingAiPlan != null && ui.pendingAiPlan?.errorMessage == null,
                                        controlMode = ui.aiControlMode,
                                    )
                                }
                                val activeNavItem = studioNavItems.firstOrNull { it.dest == ui.destination }
                                val activeDestLabel = activeNavItem?.let { stringResource(it.labelRes) } ?: "Pads"
                                val activeDestId = ui.destination.name.lowercase()
                                val audioStatusLabel = when {
                                    audioHealth.isClipping -> "Saturation détectée"
                                    audioHealth.underrunCount > 0 -> "${audioHealth.underrunCount} xruns"
                                    audioHealth.highCpu -> "Charge DSP (${audioHealth.cpuLoadBucket}%)"
                                    else -> "Audio stable"
                                }
                                StudioSpeedDialOverlay(
                                    open = ui.speedDialOpen,
                                    onToggleOpen = { viewModel.setSpeedDialOpen(!ui.speedDialOpen) },
                                    onClose = { viewModel.setSpeedDialOpen(false) },
                                    onOpenAiQuickSheet = { viewModel.setShowAiQuickSheet(true) },
                                    onVariation = viewModel::applyStyleVariation,
                                    onHumanize = viewModel::humanizeActivePattern,
                                    onCaptureScene = viewModel::quickCaptureNextEmptyScene,
                                    onDuplicatePattern = viewModel::duplicateActivePatternAndSwitch,
                                    onUnmuteAll = viewModel::unmuteAll,
                                    onOpenExport = { viewModel.navigate(StudioDestination.EXPORT_MIDI) },
                                    smartRecommendation = smartRec,
                                    isAiBusy = ui.isAiBusy,
                                    isRecording = ui.isRecording,
                                    isPlaying = isPlaying,
                                    canUndo = ui.canUndo,
                                    canRedo = ui.canRedo,
                                    controlMode = ui.aiControlMode,
                                    activeDestinationId = activeDestId,
                                    activeDestinationLabel = activeDestLabel,
                                    floatingPlayerVisible = ui.floatingPlayerVisible,
                                    audioStatusText = audioStatusLabel,
                                    onExecuteSmartAction = { rec ->
                                        when (rec.actionType) {
                                            SmartActionType.STABILIZE_AUDIO -> viewModel.stabilizeAudioHealth()
                                            SmartActionType.UNMUTE_ALL -> viewModel.unmuteAll()
                                            SmartActionType.CLEAR_PERF_FX -> viewModel.clearLivePerformanceFx()
                                            SmartActionType.OPEN_AI_SHEET -> viewModel.setShowAiQuickSheet(true)
                                            SmartActionType.HUMANIZE -> viewModel.humanizeActivePattern()
                                            SmartActionType.VARIATION -> viewModel.applyStyleVariation()
                                            SmartActionType.CAPTURE_SCENE -> viewModel.quickCaptureNextEmptyScene()
                                            SmartActionType.BASS_FOLLOW_DRUMS -> viewModel.bassFollowDrums()
                                            SmartActionType.AUTO_MIX -> viewModel.applyInstantLiveMacro(InstantLiveMacro.BALANCE)
                                            SmartActionType.LIVE_DROP -> viewModel.applyInstantLiveMacro(InstantLiveMacro.DROP)
                                            SmartActionType.RANDOM_STYLE -> viewModel.applyRandomStyle()
                                            SmartActionType.EXPORT_STUDIO -> viewModel.navigate(StudioDestination.EXPORT_MIDI)
                                            SmartActionType.OPEN_DIAGNOSTIC -> viewModel.navigate(StudioDestination.DIAGNOSTIC)
                                            SmartActionType.AUTO_KIT_LIBRARY -> viewModel.autoPopulatePadsFromLibrary()
                                            SmartActionType.SYNC_ALL_32 -> viewModel.syncAllModuleLengths(32)
                                            SmartActionType.QUICK_AI_ACTION -> {
                                                val qa = rec.quickActionId?.let { AiQuickActionsCatalog.findById(it) }
                                                if (qa != null) {
                                                    viewModel.triggerQuickAiAction(qa)
                                                    viewModel.setShowAiQuickSheet(true)
                                                } else {
                                                    viewModel.setShowAiQuickSheet(true)
                                                }
                                            }
                                        }
                                    },
                                    onAutoMix = { viewModel.applyInstantLiveMacro(InstantLiveMacro.BALANCE) },
                                    onStabilizeAudio = viewModel::stabilizeAudioHealth,
                                    onSelectControlMode = viewModel::setAiControlMode,
                                    onSendQuickPrompt = { prompt ->
                                        viewModel.sendAiPrompt(
                                            prompt = prompt,
                                            autoApplyWhenReady = ui.aiAutoApplyQuickActions,
                                            enrichWithContext = true,
                                        )
                                        viewModel.setShowAiQuickSheet(true)
                                    },
                                    onTriggerQuickAiAction = { qa ->
                                        viewModel.triggerQuickAiAction(qa)
                                        viewModel.setShowAiQuickSheet(true)
                                    },
                                    onRequestAiIdeas = {
                                        viewModel.requestAiPropositions()
                                        viewModel.setShowAiQuickSheet(true)
                                    },
                                    onOfflineRescue = {
                                        viewModel.generateOfflineRescuePlan()
                                        viewModel.setShowAiQuickSheet(true)
                                    },
                                    onTogglePlay = viewModel::togglePlay,
                                    onStop = viewModel::stopTransport,
                                    onToggleRec = viewModel::toggleRecord,
                                    onUndo = viewModel::undo,
                                    onRedo = viewModel::redo,
                                    onRandomStyle = viewModel::applyRandomStyle,
                                    onPanic = viewModel::panic,
                                    onToggleFloatingPlayer = { viewModel.setFloatingPlayerVisible(!ui.floatingPlayerVisible) },
                                    onOpenDiagnostic = { viewModel.navigate(StudioDestination.DIAGNOSTIC) },
                                    onOpenLibrary = { viewModel.navigate(StudioDestination.LIBRARY) },
                                    onOpenWiki = { viewModel.setShowWikiSheet(true) },
                                    onApplyStyleTemplate = { style -> viewModel.applyStyleTemplate(style, autoPlay = true) },
                                    onCancelAiGeneration = viewModel::cancelAiGeneration,
                                    modifier = Modifier.fillMaxSize(),
                                )
                            }
                        }
                    }
                }
            }
        }

        MfthSplashOverlay(
            visible = ui.showSplashOverlay,
            lowPowerMode = ui.lowPowerMode,
            onFinished = viewModel::dismissSplashOverlay,
        )
    }

    ui.editingPadIndex?.let { padIdx ->
        val pad = ui.project.pads.getOrNull(padIdx) ?: return@let
        val trkLen = ui.project.activePattern?.track(padIdx)?.safeLength ?: 16
        val accent = tokens.padColors.getOrElse(padIdx) { tokens.accentPrimary }
        PadEditorSheet(
            pad = pad,
            trackLength = trkLen,
            accentColor = accent,
            onParamChange = { key, value -> viewModel.updatePadParam(padIdx, key, value, recordUndo = false) },
            onTrackLengthChange = { len -> viewModel.setTrackLength(padIdx, len) },
            onPreview = { viewModel.hitPad(padIdx, 0.9f) },
            onClearCustomSample = { viewModel.clearPadCustomSample(padIdx) },
            onDismiss = viewModel::closePadEditor,
        )
    }

    ui.editingStep?.let { (padIdx, stepIdx) ->
        val pat = ui.project.activePattern ?: return@let
        val step = pat.track(padIdx).stepAt(stepIdx)
        val padName = ui.project.pads.getOrNull(padIdx)?.name ?: "Pad ${padIdx + 1}"
        val accent = tokens.padColors.getOrElse(padIdx) { tokens.accentPrimary }
        StepDetailSheet(
            padName = padName,
            step = step,
            accentColor = accent,
            onUpdate = { updated -> viewModel.updateStepDetail(padIdx, stepIdx, updated) },
            onDismiss = viewModel::closeStepDetail,
        )
    }

    if (ui.showGuideDialog) {
        FirstBeatGuideDialog(
            isPlaying = isPlaying,
            onApplyStarterStyle = viewModel::applyStarterStyleById,
            onTogglePlay = viewModel::togglePlay,
            onOpenSlicerLibrary = { viewModel.navigate(StudioDestination.LIBRARY) },
            onOpenAutomationMixer = { viewModel.navigate(StudioDestination.MIXER_FX) },
            onFinish = {
                viewModel.setShowGuide(false)
                viewModel.dismissOnboardingBanner()
            },
            onDismiss = { viewModel.setShowGuide(false) },
        )
    }

    if (ui.showAiQuickSheet) {
        val destLabel = studioNavItems.firstOrNull { it.dest == ui.destination }?.let { stringResource(it.labelRes) }
        val recCategory = AiQuickActionsCatalog.recommendedCategoryFor(ui.destination.name.lowercase())
        AiQuickSheet(
            config = viewModel.currentAiConfig(),
            controlMode = ui.aiControlMode,
            isBusy = ui.isAiBusy,
            autoApply = ui.aiAutoApplyQuickActions,
            canUndo = ui.canUndo,
            streamingPreview = cloudStreamingPreview
                .ifBlank { geminiStreamingPreview }
                .ifBlank { localRuntimeState.streamingPreview },
            pendingPlan = ui.pendingAiPlan,
            lastAppliedPlan = ui.lastAppliedAiPlan,
            onSelectControlMode = viewModel::setAiControlMode,
            onToggleAutoApply = viewModel::setAiAutoApplyQuickActions,
            onSendPrompt = { p ->
                viewModel.sendAiPrompt(
                    prompt = p,
                    autoApplyWhenReady = ui.aiAutoApplyQuickActions,
                    enrichWithContext = true,
                )
            },
            onRequestPropositions = viewModel::requestAiPropositions,
            onTriggerQuickAction = { action -> viewModel.triggerQuickAiAction(action) },
            onCancelGeneration = viewModel::cancelAiGeneration,
            onApplyPendingPlan = viewModel::applyPendingAiPlan,
            onDismissPendingPlan = viewModel::dismissPendingAiPlan,
            onUndo = viewModel::undo,
            onOpenFullAiStudio = { viewModel.navigate(StudioDestination.AI) },
            onDismiss = { viewModel.setShowAiQuickSheet(false) },
            onOfflineRescue = { viewModel.generateOfflineRescuePlan() },
            activeDestinationLabel = destLabel,
            initialCategory = recCategory,
        )
    }

    if (ui.showWikiSheet) {
        WikiHelpSheet(
            isWikiAiBusy = ui.isWikiAiBusy,
            wikiAnswer = ui.wikiAnswer,
            aiProviderLabel = viewModel.currentAiConfig().provider.label,
            onAskQuestion = viewModel::askWikiQuestion,
            onNavigateTo = { dest ->
                viewModel.setShowWikiSheet(false)
                viewModel.navigate(dest)
            },
            onDismiss = { viewModel.setShowWikiSheet(false) },
        )
    }

    if (ui.showAboutDialog) {
        AboutStudioDialog(
            themeId = ui.themeId,
            textScaleFactor = ui.textScaleFactor,
            lowPowerMode = ui.lowPowerMode,
            logs = appLogs,
            onSelectTheme = viewModel::setThemeId,
            onTextScaleChange = viewModel::setTextScaleFactor,
            onLowPowerChange = viewModel::setLowPowerMode,
            onExportLogs = viewModel::exportErrorLogReport,
            onClearLogs = viewModel::clearErrorLog,
            onOpenWiki = {
                viewModel.setShowAboutDialog(false)
                viewModel.setShowWikiSheet(true)
            },
            onDismiss = { viewModel.setShowAboutDialog(false) },
        )
    }
}

@Composable
private fun TransportBarHost(
    statsFlow: kotlinx.coroutines.flow.StateFlow<com.example.audio.AudioEngineStats>,
    projectName: String,
    bpm: Int,
    swingPercent: Int,
    songMode: Boolean,
    isRecording: Boolean,
    metronomeEnabled: Boolean,
    countInEnabled: Boolean,
    canUndo: Boolean,
    canRedo: Boolean,
    onTogglePlay: () -> Unit,
    onStop: () -> Unit,
    onToggleRec: () -> Unit,
    onBpmChange: (Int) -> Unit,
    onTapTempo: () -> Unit,
    onSwingChange: (Int) -> Unit,
    onToggleMetronome: () -> Unit,
    onToggleCountIn: () -> Unit,
    onToggleSongMode: () -> Unit,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    onClearClip: () -> Unit,
    onOpenGuide: () -> Unit,
    floatingPlayerVisible: Boolean,
    onOpenAiQuickSheet: () -> Unit,
    onToggleFloatingPlayer: () -> Unit,
    onVariation: () -> Unit,
    onHumanize: () -> Unit,
    onRandomStyle: () -> Unit,
    onDuplicatePattern: () -> Unit,
    onCaptureScene: () -> Unit,
    onUnmuteAll: () -> Unit,
    onPanic: () -> Unit,
    onOpenExport: () -> Unit,
    onOpenDiagnostic: () -> Unit,
    onStabilizeAudio: () -> Unit,
    onOpenWiki: () -> Unit,
    onOpenAbout: () -> Unit,
) {
    val stats by statsFlow.collectAsStateWithLifecycle()
    TransportBar(
        projectName = projectName,
        bpm = bpm,
        swingPercent = swingPercent,
        songMode = songMode,
        isRecording = isRecording,
        metronomeEnabled = metronomeEnabled,
        countInEnabled = countInEnabled,
        canUndo = canUndo,
        canRedo = canRedo,
        stats = stats,
        onTogglePlay = onTogglePlay,
        onStop = onStop,
        onToggleRec = onToggleRec,
        onBpmChange = onBpmChange,
        onTapTempo = onTapTempo,
        onSwingChange = onSwingChange,
        onToggleMetronome = onToggleMetronome,
        onToggleCountIn = onToggleCountIn,
        onToggleSongMode = onToggleSongMode,
        onUndo = onUndo,
        onRedo = onRedo,
        onClearClip = onClearClip,
        onOpenGuide = onOpenGuide,
        floatingPlayerVisible = floatingPlayerVisible,
        onOpenAiQuickSheet = onOpenAiQuickSheet,
        onToggleFloatingPlayer = onToggleFloatingPlayer,
        onVariation = onVariation,
        onHumanize = onHumanize,
        onRandomStyle = onRandomStyle,
        onDuplicatePattern = onDuplicatePattern,
        onCaptureScene = onCaptureScene,
        onUnmuteAll = onUnmuteAll,
        onPanic = onPanic,
        onOpenExport = onOpenExport,
        onOpenDiagnostic = onOpenDiagnostic,
        onStabilizeAudio = onStabilizeAudio,
        onOpenWiki = onOpenWiki,
        onOpenAbout = onOpenAbout,
    )
}

@Composable
private fun FloatingMiniPlayerHost(
    statsFlow: kotlinx.coroutines.flow.StateFlow<com.example.audio.AudioEngineStats>,
    visible: Boolean,
    expanded: Boolean,
    patternName: String,
    bpm: Int,
    masterGain: Float,
    isRecording: Boolean,
    canUndo: Boolean,
    canRedo: Boolean,
    mixerChannels: List<com.example.fx.MixerChannel>,
    onToggleExpanded: () -> Unit,
    onTogglePlay: () -> Unit,
    onStop: () -> Unit,
    onToggleRec: () -> Unit,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    onTapTempo: () -> Unit,
    onNudgeBpm: (Int) -> Unit,
    onMasterGainChange: (Float) -> Unit,
    onToggleBusMute: (com.example.fx.MixerBus) -> Unit,
    onOpenAiQuickSheet: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val stats by statsFlow.collectAsStateWithLifecycle()
    FloatingMiniPlayer(
        visible = visible,
        expanded = expanded,
        patternName = patternName,
        bpm = bpm,
        masterGain = masterGain,
        isRecording = isRecording,
        canUndo = canUndo,
        canRedo = canRedo,
        mixerChannels = mixerChannels,
        stats = stats,
        onToggleExpanded = onToggleExpanded,
        onTogglePlay = onTogglePlay,
        onStop = onStop,
        onToggleRec = onToggleRec,
        onUndo = onUndo,
        onRedo = onRedo,
        onTapTempo = onTapTempo,
        onNudgeBpm = onNudgeBpm,
        onMasterGainChange = onMasterGainChange,
        onToggleBusMute = onToggleBusMute,
        onOpenAiQuickSheet = onOpenAiQuickSheet,
        modifier = modifier,
    )
}

@Composable
private fun StudioDestinationContent(
    viewModel: StudioViewModel,
    ui: com.example.ui.StudioUiState,
    isPlaying: Boolean,
) {
    when (ui.destination) {
        StudioDestination.PADS -> PadsScreen(
            pads = ui.project.pads,
            activeBank = ui.activeBank,
            selectedPadIndex = ui.selectedPadIndex,
            kitType = ui.project.kitType,
            isRecording = ui.isRecording,
            quantizePercent = ui.settings.quantizePercent,
            hapticsEnabled = ui.settings.hapticsEnabled,
            padHitCounters = ui.padHitCounters,
            onSelectBank = viewModel::setBank,
            onHitPad = viewModel::hitPad,
            onSelectKit = viewModel::selectKit,
            onSelectQuantize = viewModel::setQuantizePercent,
            onToggleMute = viewModel::togglePadMute,
            onToggleSolo = viewModel::togglePadSolo,
            onEditPad = viewModel::openPadEditor,
            isAiLocked = com.example.ai.TrackAiLock.DRUMS in ui.aiLockedTracks,
            quickAiActions = AiQuickActionsCatalog.contextualActionsFor("pads", 2),
            onToggleAiLock = viewModel::toggleTrackAiLock,
            onTriggerQuickAiAction = viewModel::triggerQuickAiAction,
            onOpenAiQuickSheet = { viewModel.setShowAiQuickSheet(true) },
            onAutoPopulateFromLibrary = { viewModel.autoPopulatePadsFromLibrary() },
            modifier = Modifier.fillMaxSize(),
        )
        StudioDestination.CREATE -> CreateScreen(
            activeStyleId = ui.activeStyleId,
            currentBpm = ui.project.bpm,
            onApplyStyle = viewModel::applyStyleTemplate,
            onVariation = viewModel::applyStyleVariation,
            onOpenAiStudio = { viewModel.navigate(StudioDestination.AI) },
            modifier = Modifier.fillMaxSize(),
        )
        StudioDestination.SEQUENCER -> ui.project.activePattern?.let { pat ->
            SequencerScreen(
                pattern = pat,
                pads = ui.project.pads,
                activeBank = ui.activeBank,
                selectedPadIndex = ui.selectedPadIndex,
                currentStep = -1,
                hasCopiedTrack = ui.copiedTrack != null,
                onSelectBank = viewModel::setBank,
                onSelectPad = viewModel::selectPad,
                onToggleStep = viewModel::toggleStep,
                onSetStepActive = viewModel::setStepActive,
                onOpenStepDetail = viewModel::openStepDetail,
                onSetPatternLength = viewModel::setPatternLength,
                onSetTrackLength = viewModel::setTrackLength,
                onSetTimeSignature = viewModel::setTimeSignature,
                onCopyTrack = viewModel::copyTrack,
                onPasteTrack = viewModel::pasteTrack,
                onDuplicateTrack = viewModel::duplicateTrack,
                onShiftTrack = viewModel::shiftTrack,
                onReverseTrack = viewModel::reverseTrack,
                onClearTrack = viewModel::clearTrack,
                onClearPattern = viewModel::clearPattern,
                onEditPad = viewModel::openPadEditor,
                isPlaying = isPlaying,
                exactStepProvider = viewModel::exactStepPosition,
                isAiLocked = com.example.ai.TrackAiLock.DRUMS in ui.aiLockedTracks,
                isAiBusy = ui.isAiBusy,
                quickAiActions = AiQuickActionsCatalog.contextualActionsFor("sequencer", 2),
                onToggleAiLock = viewModel::toggleTrackAiLock,
                onTriggerQuickAiAction = viewModel::triggerQuickAiAction,
                onOpenAiQuickSheet = { viewModel.setShowAiQuickSheet(true) },
                onGenerateAiVariation = viewModel::generateSequencerAiVariation,
                onGenerateInstantVariation = viewModel::generateSequencerInstantVariation,
                onCancelAiGeneration = viewModel::cancelAiGeneration,
                onSyncAllModulesLength = viewModel::syncAllModuleLengths,
                modifier = Modifier.fillMaxSize(),
            )
        }
        StudioDestination.BASS -> BassScreen(
            params = ui.project.bassParams,
            pattern = ui.project.bassPattern,
            currentStep = -1,
            onSelectPreset = viewModel::selectBassPreset,
            onUpdateParams = { fn -> viewModel.updateBassParams(recordUndo = false, transform = fn) },
            onToggleStep = viewModel::toggleBassStep,
            onUpdateStep = viewModel::updateBassStep,
            onNoteOn = viewModel::bassNoteOn,
            onNoteOff = viewModel::bassNoteOff,
            onFollowDrums = viewModel::bassFollowDrums,
            onFollowChords = viewModel::bassFollowChords,
            isPlaying = isPlaying,
            exactStepProvider = viewModel::exactStepPosition,
            isAiLocked = com.example.ai.TrackAiLock.BASS in ui.aiLockedTracks,
            quickAiActions = AiQuickActionsCatalog.contextualActionsFor("bass", 2),
            onToggleAiLock = viewModel::toggleTrackAiLock,
            onTriggerQuickAiAction = viewModel::triggerQuickAiAction,
            onOpenAiQuickSheet = { viewModel.setShowAiQuickSheet(true) },
            onSetPatternLength = viewModel::setBassPatternLength,
            onSyncToSynth = { viewModel.syncHarmony(fromBass = true) },
            modifier = Modifier.fillMaxSize(),
        )
        StudioDestination.SYNTH -> SynthScreen(
            params = ui.project.synthParams,
            pattern = ui.project.synthPattern,
            currentStep = -1,
            onSelectPreset = viewModel::selectSynthPreset,
            onUpdateParams = { fn -> viewModel.updateSynthParams(recordUndo = false, transform = fn) },
            onUpdateModSlot = viewModel::updateSynthModSlot,
            onToggleStep = viewModel::toggleSynthStep,
            onSetStepDegree = viewModel::setSynthStepDegree,
            onNoteOn = viewModel::synthNoteOn,
            onNoteOff = viewModel::synthNoteOff,
            onPlayChord = { deg -> viewModel.synthPlayChord(deg, false) },
            onReleaseChord = { deg -> viewModel.synthReleaseChord(deg, false) },
            onReleaseAll = viewModel::synthReleaseAll,
            isPlaying = isPlaying,
            exactStepProvider = viewModel::exactStepPosition,
            isAiLocked = com.example.ai.TrackAiLock.SYNTH in ui.aiLockedTracks,
            quickAiActions = AiQuickActionsCatalog.contextualActionsFor("synth", 2),
            onToggleAiLock = viewModel::toggleTrackAiLock,
            onTriggerQuickAiAction = viewModel::triggerQuickAiAction,
            onOpenAiQuickSheet = { viewModel.setShowAiQuickSheet(true) },
            onApplyChordProgression = viewModel::applySynthChordProgression,
            onSetPatternLength = viewModel::setSynthPatternLength,
            onSyncToBass = { viewModel.syncHarmony(fromBass = false) },
            modifier = Modifier.fillMaxSize(),
        )
        StudioDestination.MIXER_FX -> MixerFxScreen(
            channels = ui.project.mixerChannels,
            fxRack = ui.project.fxRack,
            macros = ui.project.macros,
            automationPoints = ui.project.automationPoints,
            isAutomationRecording = ui.isAutomationRecording,
            stats = viewModel.audioStats.value,
            onUpdateChannel = viewModel::updateMixerChannel,
            onUpdateFxSlot = viewModel::updateFxSlot,
            onChangeFxType = viewModel::changeFxType,
            onMoveFxSlot = viewModel::moveFxSlot,
            onToggleAutoRec = viewModel::toggleAutomationRecording,
            onSetMacroTarget = viewModel::setMacroTarget,
            onSetMacroValue = viewModel::setMacroValue,
            onClearAutomation = viewModel::clearAutomation,
            onSetAutomationPoint = viewModel::setAutomationPoint,
            onApplyAutomationCurve = viewModel::applyAutomationCurve,
            onClearAutomationForParam = viewModel::clearAutomationForParam,
            patternLength = ui.project.activePattern?.safeLength ?: 16,
            statsFlow = viewModel.audioStats,
            isMixAiLocked = com.example.ai.TrackAiLock.MIXER in ui.aiLockedTracks,
            quickAiActions = AiQuickActionsCatalog.contextualActionsFor("mixer_fx", 2),
            onToggleMixAiLock = viewModel::toggleTrackAiLock,
            onTriggerQuickAiAction = viewModel::triggerQuickAiAction,
            onOpenAiQuickSheet = { viewModel.setShowAiQuickSheet(true) },
            onAutoMix = { viewModel.applyInstantLiveMacro(com.example.ai.InstantLiveMacro.BALANCE) },
            modifier = Modifier.fillMaxSize(),
        )
        StudioDestination.LIVE -> LiveScreen(
            scenes = ui.project.liveScenes,
            patterns = ui.project.patterns,
            activeSceneIndex = ui.activeLiveSceneIndex,
            activePerformanceFxId = ui.activePerformanceFxId,
            bpm = ui.project.bpm,
            swingPercent = ui.project.swingPercent,
            mixerChannels = ui.project.mixerChannels,
            macros = ui.project.macros,
            onTriggerScene = viewModel::triggerLiveScene,
            onCaptureScene = viewModel::captureLiveScene,
            onTogglePerformanceFx = viewModel::togglePerformanceFx,
            onToggleBusMute = viewModel::toggleBusMute,
            onSetMacroValue = viewModel::setMacroValue,
            onVariation = viewModel::applyStyleVariation,
            onPanic = viewModel::panic,
            onUnmuteAll = viewModel::unmuteAll,
            onHumanize = viewModel::humanizeActivePattern,
            onRandomStyle = viewModel::applyRandomStyle,
            onCaptureNextScene = viewModel::quickCaptureNextEmptyScene,
            onClearPerfFx = viewModel::clearLivePerformanceFx,
            onApplyInstantMacro = viewModel::applyInstantLiveMacro,
            onOpenAiQuickSheet = { viewModel.setShowAiQuickSheet(true) },
            modifier = Modifier.fillMaxSize(),
        )
        StudioDestination.LIBRARY -> {
            val isMicRecording by viewModel.isMicRecording.collectAsStateWithLifecycle()
            val micPeak by viewModel.micPeakLevel.collectAsStateWithLifecycle()
            val micDurationSec by viewModel.micDurationSec.collectAsStateWithLifecycle()
            LibraryScreen(
                samples = ui.librarySamples,
                credits = ui.libraryCredits,
                pads = ui.project.pads,
                isMicRecording = isMicRecording,
                micPeak = micPeak,
                micDurationSec = micDurationSec,
                isBusy = ui.isLibraryBusy,
                onImportUris = viewModel::importSamplesFromUris,
                onStartMic = viewModel::startMicRecording,
                onStopMic = viewModel::stopMicRecording,
                onDownloadHttps = viewModel::downloadSampleHttps,
                onPreviewSample = viewModel::previewLibrarySample,
                onToggleFavorite = viewModel::toggleLibraryFavorite,
                onAssignToPad = viewModel::assignSampleToPad,
                onProcessAndSave = viewModel::processAndSaveSampleCopy,
                onSliceToPads = viewModel::sliceSampleToPads,
                onDeleteSample = viewModel::deleteLibrarySample,
                onShowMessage = viewModel::showToastMessage,
                waveformPreviews = ui.waveformPreviews,
                onRequestWaveform = viewModel::loadWaveformPreview,
                onUpdateMetadata = viewModel::updateLibrarySampleMetadata,
                onPreviewTrimmed = viewModel::previewTrimmedSample,
                selectedPadIndex = ui.selectedPadIndex,
                onAutoPopulatePads = { viewModel.autoPopulatePadsFromLibrary() },
                onDetectTransients = viewModel::detectSampleTransients,
                onPreviewSlice = viewModel::previewSampleSlice,
                onSliceWithMarkers = viewModel::sliceSampleWithMarkers,
                modifier = Modifier.fillMaxSize(),
            )
        }
        StudioDestination.AI -> {
            val localRuntimeState by viewModel.localRuntimeState.collectAsStateWithLifecycle()
            val geminiStreamingPreview by viewModel.geminiStreamingPreview.collectAsStateWithLifecycle()
            val cloudStreamingPreview by viewModel.cloudStreamingPreview.collectAsStateWithLifecycle()
            AiScreen(
                config = viewModel.currentAiConfig(),
                maskedKey = ui.aiMaskedKey,
                hfTokenMasked = ui.hfTokenMasked,
                isBusy = ui.isAiBusy,
                pendingPlan = ui.pendingAiPlan,
                lastAppliedPlan = ui.lastAppliedAiPlan,
                history = ui.aiHistory,
                canUndo = ui.canUndo,
                deviceCapability = ui.deviceAiCapability,
                runtimeState = localRuntimeState,
                geminiStreamingPreview = geminiStreamingPreview,
                localBackendChoice = com.example.ai.LocalBackendChoice.fromId(ui.settings.localBackendId),
                installedModels = ui.installedLocalModels,
                localModelsDiskMb = ui.localModelsDiskMb,
                catalogFiles = ui.catalogFiles,
                hfRepos = ui.hfRepos,
                selectedRepoId = ui.selectedRepoId,
                isLoadingCatalog = ui.isLoadingCatalog,
                catalogError = ui.catalogError,
                modelTransfer = ui.modelTransfer,
                recommendedModelId = ui.recommendedModelId,
                lastDownloadError = ui.lastDownloadError,
                hasRetryableDownload = ui.lastFailedCatalogItem != null,
                microScoreMode = ui.microScoreMode,
                lanProbeResult = ui.lanProbeResult,
                isProbingLan = ui.isProbingLan,
                onSendPrompt = viewModel::sendAiPrompt,
                onCancelGeneration = viewModel::cancelAiGeneration,
                onSelectMicroScoreMode = viewModel::setMicroScoreMode,
                onApplyPendingPlan = viewModel::applyPendingAiPlan,
                onDismissPendingPlan = viewModel::dismissPendingAiPlan,
                onSaveConfig = viewModel::saveAiConfig,
                onSaveApiKey = viewModel::saveAiApiKey,
                onDeleteApiKey = viewModel::deleteAiApiKey,
                onSaveHfToken = viewModel::saveHfToken,
                onDeleteHfToken = viewModel::deleteHfToken,
                onProbeLan = viewModel::probeLanServer,
                onSaveLanConfig = viewModel::saveLanConfig,
                onSelectBackend = viewModel::setLocalBackendChoice,
                onLoadInstalledModel = viewModel::loadInstalledModel,
                onUnloadLocalModel = viewModel::unloadLocalModel,
                onBenchmarkModel = viewModel::runMicroModelBenchmark,
                onDeleteInstalledModel = viewModel::deleteInstalledModel,
                onDownloadCatalogModel = viewModel::downloadCatalogModel,
                onRetryDownload = viewModel::retryLastFailedDownload,
                onCancelTransfer = viewModel::cancelModelTransfer,
                onImportLocalModel = viewModel::registerLocalModelUri,
                onSearchHf = viewModel::searchHfCommunity,
                onInspectRepo = viewModel::inspectHfRepo,
                onAutoRefreshCatalog = viewModel::autoRefreshCatalogIfNeeded,
                onUndo = viewModel::undo,
                autoApplyQuickActions = ui.aiAutoApplyQuickActions,
                onToggleAutoApplyQuickActions = viewModel::setAiAutoApplyQuickActions,
                onTriggerQuickAction = viewModel::triggerQuickAiAction,
                onOfflineRescue = { viewModel.generateOfflineRescuePlan() },
                controlMode = ui.aiControlMode,
                onSelectControlMode = viewModel::setAiControlMode,
                onRequestPropositions = viewModel::requestAiPropositions,
                librarySampleCount = ui.librarySamples.size,
                discoveredCloudModels = ui.discoveredCloudModels,
                isDiscoveringCloudModels = ui.isDiscoveringCloudModels,
                cloudDiscoveryInfo = ui.cloudDiscoveryInfo,
                cloudDiscoveryError = ui.cloudDiscoveryError,
                freeCloudModelsOnly = ui.freeCloudModelsOnly,
                onToggleFreeCloudModelsOnly = viewModel::setFreeCloudModelsOnly,
                onDiscoverCloudModels = viewModel::discoverCloudModels,
                fallbackChain = ui.fallbackChain,
                isTestingCloudEndpoint = ui.isTestingCloudEndpoint,
                lastCloudTestResult = ui.lastCloudTestResult,
                onTestCloudEndpoint = viewModel::testCloudEndpoint,
                onSaveAdvancedOptions = viewModel::updateAdvancedAiOptions,
                onAddFallbackNode = viewModel::addFallbackNode,
                onUpdateFallbackNode = viewModel::updateFallbackNode,
                onRemoveFallbackNode = viewModel::removeFallbackNode,
                onMoveFallbackNode = viewModel::moveFallbackNode,
                onToggleFallbackNodeEnabled = viewModel::toggleFallbackNodeEnabled,
                onSaveFallbackNodeApiKey = viewModel::saveFallbackNodeApiKey,
                onDeleteFallbackNodeApiKey = viewModel::deleteFallbackNodeApiKey,
                onAddPresetToFallbackChain = viewModel::addPresetToFallbackChain,
                cloudStreamingPreview = cloudStreamingPreview,
                onClearHistory = viewModel::clearAiHistory,
                aiApiProfiles = ui.aiApiProfiles,
                activeAiProfileId = ui.activeAiProfileId,
                localPortHits = ui.localPortHits,
                isScanningLocalPorts = ui.isScanningLocalPorts,
                onSaveApiProfile = viewModel::saveAiApiProfile,
                onApplyApiProfile = viewModel::applyAiApiProfile,
                onDeleteApiProfile = viewModel::deleteAiApiProfile,
                onSaveSystemPromptOverride = viewModel::setAiSystemPromptOverride,
                onToggleStreamingEnabled = viewModel::setAiStreamingEnabled,
                onSelectFallbackStrategy = viewModel::setAiFallbackStrategy,
                onScanLocalPorts = viewModel::scanLocalDevicePorts,
                modifier = Modifier.fillMaxSize(),
            )
        }
        StudioDestination.PATTERNS -> ArrangerDestinationPane(
            viewModel = viewModel,
            ui = ui,
            modifier = Modifier.fillMaxSize(),
        )
        StudioDestination.EXPORT_MIDI -> {
            val midiState by viewModel.midiState.collectAsStateWithLifecycle()
            ExportMidiScreen(
                projectName = ui.project.name,
                isExporting = ui.isExporting,
                exportProgress = ui.exportProgress,
                lastExportSummary = ui.lastExportSummary,
                midiState = midiState,
                onExportWav = viewModel::exportProjectToWav,
                onExportMidi = viewModel::exportProjectToMidi,
                onImportMidi = viewModel::importMidiFromUri,
                onExportJson = viewModel::exportProjectToJson,
                onImportJson = viewModel::importProjectFromJson,
                onRefreshMidi = viewModel::refreshMidiDevices,
                onConnectMidi = viewModel::connectMidiDevice,
                onDisconnectMidi = viewModel::disconnectMidiDevice,
                onSelectMidiTarget = viewModel::setMidiTarget,
                onExportPortableProfile = viewModel::exportPortableProfile,
                onImportPortableProfile = viewModel::importPortableProfile,
                onExportStemsZip = viewModel::exportAllStemsZip,
                onExportArrangerAudio = viewModel::exportArrangerAudio,
                onExportArrangerStemsZip = viewModel::exportArrangerStemsZip,
                onExportArrangerMidi = viewModel::exportArrangerMidi,
                onOpenMasterMixer = { viewModel.navigate(StudioDestination.MIXER_FX) },
                modifier = Modifier.fillMaxSize(),
            )
        }
        StudioDestination.DIAGNOSTIC -> DiagnosticScreen(
            stats = viewModel.audioStats.value,
            settings = ui.settings,
            masterGain = ui.project.masterGain,
            historyEntries = ui.historyEntries,
            onMasterGainChange = viewModel::setMasterGain,
            onBufferFramesChange = viewModel::setBufferFrames,
            onLowLatencyChange = viewModel::setLowLatencyMode,
            onHapticsChange = viewModel::setHapticsEnabled,
            onVelocityCurveChange = viewModel::setVelocityCurve,
            onCalibrationMsChange = viewModel::setCalibrationMs,
            onResetUnderruns = viewModel::resetUnderruns,
            onPanic = viewModel::panic,
            onToggleTestSine = viewModel::setTestSineEnabled,
            statsFlow = viewModel.audioStats,
            recommendedProfile = ui.recommendedAudioProfile,
            isAnalyzingAudio = ui.isAnalyzingAudio,
            onRunAutoDetect = { viewModel.runAutoAudioDetection(applyResult = true) },
            onAutoAudioAdaptChange = viewModel::setAutoAudioAdapt,
            onSelectTheme = viewModel::setThemeId,
            onTextScaleChange = viewModel::setTextScaleFactor,
            onLowPowerChange = viewModel::setLowPowerMode,
            onOpenWiki = { viewModel.setShowWikiSheet(true) },
            onOpenAbout = { viewModel.setShowAboutDialog(true) },
            onClearClip = viewModel::clearClip,
            onAudioTierPrefChange = viewModel::setAudioTierPref,
            onAudioFormatPrefChange = viewModel::setAudioFormatPref,
            onBuildDebugReport = viewModel::buildAudioDebugReport,
            modifier = Modifier.fillMaxSize(),
        )
    }
}

@Composable
private fun StudioSubTabRow(
    activeDestination: StudioDestination,
    onSelectDestination: (StudioDestination) -> Unit,
) {
    val tokens = PulseForgeTheme.tokens
    val activeHub = StudioHub.hubFor(activeDestination)
    val subItems = remember(activeHub) {
        activeHub.destinations.mapNotNull { studioNavByDest[it] }
    }
    if (subItems.isEmpty()) return

    Surface(
        color = tokens.surfaceElevated,
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, tokens.border),
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 4.dp),
        ) {
            subItems.forEach { item ->
                val selected = activeDestination == item.dest
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                    modifier = Modifier
                        .weight(1f)
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(10.dp))
                        .background(
                            if (selected) tokens.accentPrimary.copy(alpha = 0.2f) else tokens.surface,
                        )
                        .border(
                            width = 1.dp,
                            color = if (selected) tokens.accentPrimary else tokens.border,
                            shape = RoundedCornerShape(10.dp),
                        )
                        .clickable { onSelectDestination(item.dest) }
                        .padding(horizontal = 8.dp, vertical = 8.dp)
                        .testTag(item.testTag),
                ) {
                    Icon(
                        imageVector = if (selected) item.activeIcon else item.inactiveIcon,
                        contentDescription = null,
                        tint = if (selected) tokens.accentPrimary else tokens.textMuted,
                        modifier = Modifier.size(16.dp),
                    )
                    androidx.compose.foundation.layout.Spacer(modifier = Modifier.size(6.dp))
                    Text(
                        text = stringResource(item.labelRes),
                        style = MaterialTheme.typography.labelMedium,
                        color = if (selected) tokens.accentPrimary else tokens.textSecondary,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

@Composable
private fun ArrangerDestinationPane(
    viewModel: StudioViewModel,
    ui: com.example.ui.StudioUiState,
    modifier: Modifier = Modifier,
) {
    PatternsScreen(
        project = ui.project,
        projects = ui.projects,
        activeSongIndex = ui.lastSongIndex,
        onSelectPattern = viewModel::selectPattern,
        onCreatePattern = viewModel::createPattern,
        onDuplicatePattern = viewModel::duplicatePattern,
        onRenamePattern = viewModel::renamePattern,
        onDeletePattern = viewModel::deletePattern,
        onAddPatternToSong = viewModel::addPatternToSong,
        onRemoveSongEntry = viewModel::removeSongEntry,
        onCycleSongRepeats = viewModel::cycleSongEntryRepeats,
        onClearSongChain = viewModel::clearSongChain,
        onCreateProject = viewModel::createNewProject,
        onLoadProject = viewModel::loadProject,
        onRenameCurrentProject = viewModel::renameCurrentProject,
        onDeleteProject = viewModel::deleteProject,
        onMoveSongEntry = viewModel::moveSongEntry,
        onDuplicateSongEntry = viewModel::duplicateSongEntry,
        onApplyArrangementPreset = viewModel::applyArrangementPreset,
        onToggleSongMode = viewModel::toggleSongMode,
        onToggleSongEntryStemMute = viewModel::toggleSongEntryStemMute,
        onJumpToSongEntry = viewModel::jumpToSongEntry,
        onSetPatternLength = viewModel::setPatternLengthForId,
        onSyncAllModulesLength = viewModel::syncAllModuleLengths,
        currentSongBar = ui.currentSongBar,
        metronomeEnabled = ui.metronomeEnabled,
        isAutoSaving = ui.isAutoSaving,
        lastAutoSaveMs = ui.lastAutoSaveMs,
        recoveryCandidate = ui.recoveryCandidate,
        onToggleMetronome = viewModel::toggleMetronome,
        onSeekToBar = viewModel::seekToSongBar,
        onToggleLoopRegion = viewModel::toggleArrangerLoopRegion,
        onSetLoopRegionBars = viewModel::setArrangerLoopRegion,
        onRestoreRecovery = viewModel::restoreRecoveryCheckpoint,
        onDismissRecovery = viewModel::dismissRecoveryCheckpoint,
        statsFlow = viewModel.audioStats,
        onToggleTrackMute = viewModel::toggleArrangerTrackMute,
        librarySamples = ui.librarySamples,
        snapMode = ui.arrangerSnapMode,
        selectedBlockId = ui.arrangerSelectedBlockId,
        copiedBlock = ui.arrangerCopiedBlock,
        audioBpmWarnings = ui.audioBpmWarnings,
        pendingLinkedBlockChoiceId = ui.pendingLinkedBlockChoiceId,
        canUndo = ui.canUndo,
        canRedo = ui.canRedo,
        onUndo = viewModel::undo,
        onRedo = viewModel::redo,
        onCycleSnapMode = viewModel::cycleArrangerSnapMode,
        onDismissAudioBpmWarnings = viewModel::dismissAudioBpmWarnings,
        onSelectBlock = viewModel::selectArrangerBlock,
        onTapBlock = viewModel::onTapArrangerBlock,
        onOpenBlockInStudio = viewModel::openArrangerBlockInStudio,
        onDismissLinkedBlockChoice = viewModel::dismissLinkedBlockChoice,
        onDropPatternOnTimeline = viewModel::dropPatternOnTimeline,
        onDropSampleOnTimeline = viewModel::dropSampleOnTimeline,
        onImportMediaToArranger = viewModel::importAudioOrMidiToArranger,
        onMoveBlock = viewModel::moveArrangerBlock,
        onResizeBlock = viewModel::resizeArrangerBlock,
        onCopyBlock = viewModel::copyArrangerBlock,
        onPasteBlock = viewModel::pasteArrangerBlock,
        onDuplicateBlock = viewModel::duplicateArrangerBlock,
        onSplitBlock = viewModel::splitArrangerBlock,
        onToggleBlockMute = viewModel::toggleArrangerBlockMute,
        onDeleteBlock = viewModel::deleteArrangerBlock,
        onAddSection = viewModel::addArrangerSection,
        onRenameSection = viewModel::renameArrangerSection,
        onDuplicateSection = viewModel::duplicateArrangerSection,
        onDeleteSection = viewModel::deleteArrangerSection,
        onMoveSection = viewModel::moveArrangerSection,
        onInsertBars = viewModel::insertArrangerBars,
        onDoubleSection = viewModel::doubleArrangerSection,
        onSetSectionLengthBars = viewModel::setArrangerSectionLengthBars,
        arrangerStructureTemplates = ui.arrangerStructureTemplates,
        onApplyTemplate = viewModel::applyArrangerTemplate,
        pendingLoopToSongProposal = ui.pendingLoopToSongProposal,
        onRequestLoopToSong = viewModel::requestLoopToSongPlan,
        onConfirmLoopToSong = viewModel::confirmLoopToSongPlan,
        onDismissLoopToSong = viewModel::dismissLoopToSongPlan,
        arrangerTransitions = ui.arrangerTransitions,
        showArrangerTransitionsPanel = ui.showArrangerTransitionsPanel,
        onToggleTransitionsPanel = viewModel::toggleArrangerTransitionsPanel,
        onApplyTransition = viewModel::applyArrangerTransition,
        onApplyAllTransitions = viewModel::applyAllArrangerTransitions,
        arrangerAutomationMode = ui.arrangerAutomationMode,
        onToggleAutomationMode = viewModel::toggleArrangerAutomationMode,
        arrangerActiveAutomationTarget = ui.arrangerActiveAutomationTarget,
        arrangerActiveAutomationTrackId = ui.arrangerActiveAutomationTrackId,
        onSelectAutomationTarget = viewModel::setArrangerActiveAutomationTarget,
        onSelectAutomationTrack = viewModel::setArrangerActiveAutomationTrackId,
        onCommitAutomation = viewModel::commitArrangerAutomationStroke,
        onClearAutomation = {
            val lane = ui.project.effectiveArrangement().automationLanes.firstOrNull {
                it.target == ui.arrangerActiveAutomationTarget &&
                    (ui.arrangerActiveAutomationTrackId == null || it.trackId == ui.arrangerActiveAutomationTrackId)
            }
            if (lane != null) viewModel.clearArrangerAutomationLane(lane.id)
        },
        showAiArrangementDialog = ui.showAiArrangementDialog,
        aiArrangementQueryText = ui.aiArrangementQueryText,
        pendingAiArrangementProposal = ui.pendingAiArrangementProposal,
        onOpenAiArrangementDialog = viewModel::openAiArrangementDialog,
        onDismissAiArrangementDialog = viewModel::dismissAiArrangementDialog,
        onSetAiArrangementQuery = viewModel::setAiArrangementQueryText,
        onPlanAiArrangementCommand = { viewModel.planAiArrangementCommand(it) },
        onConfirmAiArrangementProposal = viewModel::confirmAiArrangementProposal,
        showArrangerMixerPanel = ui.showArrangerMixerPanel,
        onToggleMixerPanel = viewModel::toggleArrangerMixerPanel,
        showArrangerExportDialog = ui.showArrangerExportDialog,
        onOpenExportDialog = viewModel::openArrangerExportDialog,
        onDismissExportDialog = viewModel::dismissArrangerExportDialog,
        isExporting = ui.isExporting,
        exportProgress = ui.exportProgress,
        lastExportSummary = ui.lastExportSummary,
        onUpdateTrackMix = viewModel::updateArrangerTrackMix,
        onToggleTrackSolo = viewModel::toggleArrangerTrackSolo,
        onToggleSectionTrackMute = viewModel::toggleArrangerSectionTrackMute,
        onResetArrangerMixer = viewModel::resetArrangerMixer,
        onCreateVersion = viewModel::createArrangerVersion,
        onSwitchVersion = viewModel::switchArrangerVersion,
        onRenameVersion = viewModel::renameArrangerVersion,
        onDeleteVersion = viewModel::deleteArrangerVersion,
        onExportArrangerAudio = viewModel::exportArrangerAudio,
        onExportArrangerStemsZip = viewModel::exportArrangerStemsZip,
        onExportArrangerMidi = viewModel::exportArrangerMidi,
        onOpenMasterMixer = { viewModel.navigate(StudioDestination.MIXER_FX) },
        modifier = modifier,
    )
}



