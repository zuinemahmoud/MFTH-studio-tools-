package com.example.ui

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.PulseForgeApp
import com.example.arranger.effectiveArrangement
import com.example.ai.AiActionValidator
import com.example.ai.AiApiProfile
import com.example.ai.AiApiProfileCodec
import com.example.ai.AiControlMode
import com.example.ai.AiEngine
import com.example.ai.AiAuthType
import com.example.ai.AiFallbackNode
import com.example.ai.AiFallbackStrategy
import com.example.ai.AiHistoryItem
import com.example.ai.AiPlanResult
import com.example.ai.AiProviderConfig
import com.example.ai.AiProviderType
import com.example.ai.AiQuickAction
import com.example.ai.AiQuickActionsCatalog
import com.example.ai.ApiKeyVault
import com.example.ai.CatalogModelFile
import com.example.ai.CloudAiEngine
import com.example.ai.CloudConnectionTestResult
import com.example.ai.CloudEndpointPreset
import com.example.ai.CloudModelDiscovery
import com.example.ai.DeviceAiCapability
import com.example.ai.DeviceCapabilityInspector
import com.example.ai.DiscoveredCloudModel
import com.example.ai.FallbackChainCodec
import com.example.ai.HfRepoSummary
import com.example.ai.InstantLiveMacro
import com.example.ai.InstalledLocalModel
import com.example.ai.LanAiEngine
import com.example.ai.LanProbeResult
import com.example.ai.LanServerConfig
import com.example.ai.LocalBackendChoice
import com.example.ai.LocalLlmEngine
import com.example.ai.LocalModelCatalog
import com.example.ai.LocalModelStore
import com.example.ai.LocalRuntimeState
import com.example.ai.LocalServerProtocol
import com.example.ai.MicroLlmComposer
import com.example.ai.MicroScoreMode
import com.example.ai.ModelTransferProgress
import com.example.ai.StudioAiContext
import com.example.ai.TrackAiLock
import com.example.audio.AudioEngine
import com.example.audio.AudioEngineStats
import com.example.audio.DeviceAudioProfiler
import com.example.audio.RecommendedAudioProfile
import com.example.composer.StyleTemplate
import com.example.composer.StyleTemplates
import com.example.core.AppErrorLog
import com.example.core.AppLogEntry
import com.example.core.params.ParameterRegistry
import com.example.data.PortableProfileCodec
import com.example.data.ProjectRepository
import com.example.data.ProjectSummary
import com.example.data.SettingsStore
import com.example.data.StudioSettings
import com.example.ui.theme.ThemeCatalog
import com.example.wiki.StudioWikiCatalog
import com.example.wiki.WikiAnswer
import com.example.export.ExportScope
import com.example.export.ExportStem
import com.example.export.MidiFileCodec
import com.example.export.ProjectJsonCodec
import com.example.export.WavBitDepth
import com.example.export.WavEncoder
import com.example.live.LivePerformanceFx
import com.example.live.LiveScene
import com.example.live.LiveSceneController
import com.example.live.StudioQuickTransforms
import com.example.midi.AndroidMidiController
import com.example.midi.MidiControllerState
import com.example.midi.MidiTargetInstrument
import com.example.midi.ParsedMidiEvent
import com.example.library.AndroidAudioDecoder
import com.example.library.AudioSampleProcessor
import com.example.library.CreditItem
import com.example.library.FactorySamplePack
import com.example.library.LibrarySampleMatcher
import com.example.library.MicRecorder
import com.example.library.SampleCategory
import com.example.library.SampleDownloader
import com.example.library.SampleItem
import com.example.library.SampleLibraryEngine
import com.example.library.SampleLicense
import com.example.library.SampleSeedEntry
import com.example.library.SampleSource
import com.example.library.WaveformSlicerEngine
import com.example.fx.AutomationPoint
import com.example.fx.FxSlot
import com.example.fx.FxType
import com.example.fx.MacroSlot
import com.example.fx.MixerBus
import com.example.fx.MixerChannel
import com.example.instruments.BassParams
import com.example.instruments.BassPattern
import com.example.instruments.BassPreset
import com.example.instruments.BassStep
import com.example.instruments.ModSlot
import com.example.instruments.SynthParams
import com.example.instruments.SynthPattern
import com.example.instruments.SynthPreset
import com.example.instruments.SynthStep
import com.example.instruments.resizedWithTile
import com.example.music.MusicTheory
import com.example.sequencer.DrumKitType
import com.example.sequencer.MAX_PATTERNS_PER_PROJECT
import com.example.sequencer.MAX_STEPS
import com.example.sequencer.MIN_BPM
import com.example.sequencer.MAX_BPM
import com.example.sequencer.MIN_STEPS
import com.example.sequencer.PADS_PER_BANK
import com.example.sequencer.PadParams
import com.example.sequencer.PatternData
import com.example.sequencer.ProjectState
import com.example.sequencer.QuantizeAmount
import com.example.sequencer.SequencerMath
import com.example.sequencer.ArrangementPreset
import com.example.sequencer.SongEntry
import com.example.sequencer.SongStem
import com.example.sequencer.SongTimelinePlanner
import com.example.sequencer.StepData
import com.example.sequencer.TimeSignature
import com.example.sequencer.TrackData
import com.example.sequencer.UndoRedoManager
import com.example.sequencer.VelocityCurve
import com.example.sequencer.defaultPadsForKit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.Collections
import java.util.UUID

enum class StudioDestination {
    PADS,
    CREATE,
    SEQUENCER,
    BASS,
    SYNTH,
    MIXER_FX,
    LIVE,
    LIBRARY,
    AI,
    PATTERNS,
    EXPORT_MIDI,
    DIAGNOSTIC,
}

enum class StudioHub(val id: String, val destinations: List<StudioDestination>) {
    PLAY("play", listOf(StudioDestination.PADS, StudioDestination.LIVE, StudioDestination.CREATE)),
    SEQUENCE("seq", listOf(StudioDestination.SEQUENCER, StudioDestination.PATTERNS)),
    SYNTHS("synths", listOf(StudioDestination.BASS, StudioDestination.SYNTH)),
    MIX("mix", listOf(StudioDestination.MIXER_FX, StudioDestination.LIBRARY)),
    STUDIO("studio", listOf(StudioDestination.AI, StudioDestination.EXPORT_MIDI, StudioDestination.DIAGNOSTIC));

    val defaultDestination: StudioDestination get() = destinations.first()

    companion object {
        fun hubFor(destination: StudioDestination): StudioHub =
            entries.firstOrNull { destination in it.destinations } ?: PLAY
    }
}

data class AudioHealthSnapshot(
    val isPlaying: Boolean = false,
    val isClipping: Boolean = false,
    val underrunCount: Int = 0,
    val highCpu: Boolean = false,
    val cpuLoadBucket: Int = 0,
)

data class StudioUiState(
    val isLoading: Boolean = true,
    val destination: StudioDestination = StudioDestination.PADS,
    val lastDestPerHub: Map<StudioHub, StudioDestination> = StudioHub.entries.associateWith { it.defaultDestination },
    val project: ProjectState = ProjectState(id = "init", name = "PulseForge"),
    val projects: List<ProjectSummary> = emptyList(),
    val settings: StudioSettings = StudioSettings(),
    val activeBank: Int = 0, // 0 = A, 1 = B
    val selectedPadIndex: Int = 0,
    val isRecording: Boolean = false,
    val isAutomationRecording: Boolean = false,
    val metronomeEnabled: Boolean = false,
    val countInEnabled: Boolean = false,
    val canUndo: Boolean = false,
    val canRedo: Boolean = false,
    val undoLabel: String? = null,
    val redoLabel: String? = null,
    val historyEntries: List<String> = emptyList(),
    val copiedTrack: TrackData? = null,
    val editingPadIndex: Int? = null,
    val editingStep: Pair<Int, Int>? = null, // (padIndex, stepIndex)
    val showGuideDialog: Boolean = false,
    val lastSongIndex: Int = 0,
    val padHitCounters: Map<Int, Long> = emptyMap(),
    val librarySamples: List<SampleItem> = emptyList(),
    val libraryCredits: List<CreditItem> = emptyList(),
    val isLibraryBusy: Boolean = false,
    val aiMaskedKey: String? = null,
    val isAiBusy: Boolean = false,
    val pendingAiPlan: AiPlanResult? = null,
    val pendingAiPrompt: String = "",
    val aiHistory: List<AiHistoryItem> = emptyList(),
    val lanProbeResult: LanProbeResult? = null,
    val isProbingLan: Boolean = false,
    val deviceAiCapability: DeviceAiCapability? = null,
    val installedLocalModels: List<InstalledLocalModel> = emptyList(),
    val localModelsDiskMb: Long = 0L,
    val catalogFiles: List<CatalogModelFile> = LocalModelCatalog.curatedStarterModels,
    val hfRepos: List<HfRepoSummary> = LocalModelCatalog.knownCommunityRepos,
    val isLoadingCatalog: Boolean = false,
    val selectedRepoId: String? = null,
    val catalogError: String? = null,
    val modelTransfer: ModelTransferProgress? = null,
    val hfTokenMasked: String? = null,
    val microScoreMode: MicroScoreMode = MicroScoreMode.COMPACT_SCORE,
    val recommendedModelId: String = "litert-community/Qwen3-0.6B/Qwen3-0.6B_dynamic_wi4b32_afp32.litertlm",
    val lastDownloadError: String? = null,
    val lastFailedCatalogItem: CatalogModelFile? = null,
    val autoCatalogRefreshed: Boolean = false,
    val activeStyleId: String? = null,
    val activeLiveSceneIndex: Int? = null,
    val activePerformanceFxId: String? = null,
    val isExporting: Boolean = false,
    val exportProgress: Float = 0f,
    val lastExportSummary: String? = null,
    val showAiQuickSheet: Boolean = false,
    val aiAutoApplyQuickActions: Boolean = false,
    val floatingPlayerVisible: Boolean = true,
    val floatingPlayerExpanded: Boolean = false,
    val speedDialOpen: Boolean = false,
    val aiControlMode: AiControlMode = AiControlMode.ASSISTED,
    val lastAppliedAiPlan: AiPlanResult? = null,
    val discoveredCloudModels: List<DiscoveredCloudModel> = emptyList(),
    val isDiscoveringCloudModels: Boolean = false,
    val cloudDiscoveryInfo: String? = null,
    val cloudDiscoveryError: String? = null,
    val freeCloudModelsOnly: Boolean = true,
    val isTestingCloudEndpoint: Boolean = false,
    val lastCloudTestResult: CloudConnectionTestResult? = null,
    val fallbackChain: List<AiFallbackNode> = emptyList(),
    val waveformPreviews: Map<String, List<Float>> = emptyMap(),
    val recommendedAudioProfile: RecommendedAudioProfile? = null,
    val isAnalyzingAudio: Boolean = false,
    val themeId: String = "studio_neon",
    val textScaleFactor: Float = 1.0f,
    val lowPowerMode: Boolean = false,
    val aiApiProfiles: List<AiApiProfile> = emptyList(),
    val activeAiProfileId: String = "",
    val localPortHits: List<LanAiEngine.LocalPortHit> = emptyList(),
    val isScanningLocalPorts: Boolean = false,
    val showWikiSheet: Boolean = false,
    val showAboutDialog: Boolean = false,
    val isWikiAiBusy: Boolean = false,
    val wikiAnswer: WikiAnswer? = null,
    val showSplashOverlay: Boolean = true,
    val aiLockedTracks: Set<TrackAiLock> = emptySet(),
    val currentSongBar: Int = 0,
    val lastAutoSaveMs: Long = 0L,
    val isAutoSaving: Boolean = false,
    val recoveryCandidate: com.example.arranger.RecoveryCheckpoint? = null,
    val arrangerSnapMode: com.example.arranger.ArrangerSnapMode = com.example.arranger.ArrangerSnapMode.BAR,
    val arrangerSelectedBlockId: String? = null,
    val arrangerCopiedBlock: com.example.arranger.ArrangerBlock? = null,
    val audioBpmWarnings: List<com.example.arranger.AudioBpmWarning> = emptyList(),
    val pendingLinkedBlockChoiceId: String? = null,
    val arrangerStructureTemplates: List<com.example.arranger.SongStructureTemplate> = com.example.arranger.ArrangerStructureTemplates.ALL_TEMPLATES,
    val pendingLoopToSongProposal: com.example.arranger.LoopToSongProposal? = null,
    val arrangerTransitions: List<com.example.arranger.ArrangerTransitionSuggestion> = emptyList(),
    val showArrangerTransitionsPanel: Boolean = false,
    val arrangerAutomationMode: Boolean = false,
    val arrangerActiveAutomationTarget: com.example.arranger.ArrangerAutomationTarget = com.example.arranger.ArrangerAutomationTarget.VOLUME,
    val arrangerActiveAutomationTrackId: String? = null,
    val pendingAiArrangementProposal: com.example.arranger.AiArrangementProposal? = null,
    val aiArrangementQueryText: String = "",
    val showAiArrangementDialog: Boolean = false,
    val showArrangerMixerPanel: Boolean = false,
    val showArrangerExportDialog: Boolean = false,
)

class StudioViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as PulseForgeApp
    private val audioEngine: AudioEngine = app.audioEngine
    private val repository: ProjectRepository = app.repository
    private val sampleLibrary: SampleLibraryEngine = app.sampleLibrary
    private val apiKeyVault: ApiKeyVault = app.apiKeyVault
    private val localModelStore: LocalModelStore = app.localModelStore
    private val localLlmEngine: LocalLlmEngine = app.localLlmEngine
    private val firebaseGeminiEngine = app.firebaseGeminiEngine
    private val aiEngine: AiEngine = app.aiEngine
    private val settingsStore: SettingsStore = app.settingsStore
    private val micRecorder = MicRecorder(audioEngine.currentSampleRate)
    private val undoRedo = UndoRedoManager()
    private val projectLock = Any()
    private val recoveryStore = com.example.arranger.ArrangerRecoveryStore(
        java.io.File(application.filesDir, "arranger_recovery"),
    )
    private val midiController = AndroidMidiController(application) { event, target ->
        handleIncomingMidiEvent(event, target)
    }

    val isMicRecording: StateFlow<Boolean> = micRecorder.isRecording
    val micPeakLevel: StateFlow<Float> = micRecorder.peakLevel
    val micDurationSec: StateFlow<Float> = micRecorder.durationSec
    val localRuntimeState: StateFlow<LocalRuntimeState> = localLlmEngine.runtimeState
    val geminiStreamingPreview: StateFlow<String> = firebaseGeminiEngine.streamingPreview
    val cloudStreamingPreview: StateFlow<String> =
        (aiEngine as? CloudAiEngine)?.streamingPreview ?: MutableStateFlow("")
    val appLogs: StateFlow<List<AppLogEntry>> = AppErrorLog.entries
    val midiState: StateFlow<MidiControllerState> = midiController.state

    private val _uiState = MutableStateFlow(StudioUiState())
    val uiState: StateFlow<StudioUiState> = _uiState.asStateFlow()

    val audioStats: StateFlow<AudioEngineStats> = audioEngine.stats

    private val _isPlayingFlow = MutableStateFlow(false)
    val isPlayingFlow: StateFlow<Boolean> = _isPlayingFlow.asStateFlow()

    private val _audioHealthSnapshot = MutableStateFlow(AudioHealthSnapshot())
    val audioHealthSnapshot: StateFlow<AudioHealthSnapshot> = _audioHealthSnapshot.asStateFlow()

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val messages: SharedFlow<String> = _messages.asSharedFlow()

    private val tapTimestamps = mutableListOf<Long>()
    private var autoSaveJob: Job? = null
    private var transferJob: Job? = null
    private var aiGenerationJob: Job? = null
    private var lastAdvanceSeen = 0L
    private var lastAutoStepSeen = -1
    private var songRepeatCounter = 0
    private var savedPerfMasterSlot: Pair<Int, FxSlot>? = null
    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    private val waveformDispatcher = Dispatchers.IO.limitedParallelism(2)
    private val inFlightWaveforms: MutableSet<String> = Collections.synchronizedSet(HashSet())
    private val arrangerSamplePcmCache = java.util.concurrent.ConcurrentHashMap<String, FloatArray>()

    init {
        observeProjectsAndSettings()
        observeSongAdvancement()
        bootstrapSession()
        refreshDeviceAiCapability()
        refreshInstalledLocalModels()
    }

    private fun observeProjectsAndSettings() {
        viewModelScope.launch {
            repository.projects
                .catch { _messages.tryEmit("Avertissement : lecture des projets interrompue.") }
                .collect { list ->
                    _uiState.update { it.copy(projects = list) }
                }
        }
        viewModelScope.launch {
            settingsStore.settings
                .catch { /* Conserve les paramètres par défaut en cas d'erreur DataStore */ }
                .collect { s ->
                    val provider = AiProviderType.fromId(s.aiProviderId)
                    val mask = if (provider in setOf(AiProviderType.GEMINI_COMPAT, AiProviderType.OPENAI_COMPAT)) {
                        runCatching { apiKeyVault.maskedPreview(provider.id) }.getOrNull()
                    } else null
                    val hfMask = runCatching { apiKeyVault.maskedPreview(HF_TOKEN_KEY) }.getOrNull()
                    val mode = AiControlMode.fromId(s.aiControlModeId)
                    val chain = FallbackChainCodec.decode(s.aiFallbackChainJson)
                    val profiles = AiApiProfileCodec.decode(s.aiApiProfilesJson)
                    _uiState.update {
                        it.copy(
                            settings = s,
                            aiMaskedKey = mask,
                            hfTokenMasked = hfMask,
                            aiControlMode = mode,
                            aiAutoApplyQuickActions = mode == AiControlMode.AUTOMATIC,
                            fallbackChain = chain,
                            themeId = ThemeCatalog.byId(s.themeId).id,
                            textScaleFactor = s.textScaleFactor,
                            lowPowerMode = s.lowPowerMode,
                            aiApiProfiles = profiles,
                            activeAiProfileId = s.activeAiProfileId,
                            aiLockedTracks = TrackAiLock.parseSet(s.aiLockedTracks),
                        )
                    }
                }
        }
        viewModelScope.launch {
            sampleLibrary.samples
                .catch { /* Garde la liste actuelle */ }
                .collect { list ->
                    _uiState.update { it.copy(librarySamples = list) }
                }
        }
        viewModelScope.launch {
            sampleLibrary.credits
                .catch { /* Garde les crédits actuels */ }
                .collect { list ->
                    _uiState.update { it.copy(libraryCredits = list) }
                }
        }
    }

    private fun observeSongAdvancement() {
        viewModelScope.launch {
            audioEngine.stats.collect { st ->
                if (_isPlayingFlow.value != st.isPlaying) {
                    _isPlayingFlow.value = st.isPlaying
                }
                val highCpu = st.cpuLoadPercent >= 65f
                val cpuBucket = (((st.cpuLoadPercent.toInt().coerceIn(0, 100)) + 2) / 5) * 5
                val prev = _audioHealthSnapshot.value
                if (prev.isPlaying != st.isPlaying ||
                    prev.isClipping != st.isClipping ||
                    prev.underrunCount != st.underrunCount ||
                    prev.highCpu != highCpu ||
                    prev.cpuLoadBucket != cpuBucket
                ) {
                    _audioHealthSnapshot.value = AudioHealthSnapshot(
                        isPlaying = st.isPlaying,
                        isClipping = st.isClipping,
                        underrunCount = st.underrunCount,
                        highCpu = highCpu,
                        cpuLoadBucket = cpuBucket,
                    )
                }
                val count = st.patternAdvanceCount
                if (count > lastAdvanceSeen) {
                    lastAdvanceSeen = count
                    if (!_uiState.value.project.songMode) {
                        handleBarCompleted()
                    }
                }
                if (_uiState.value.project.songMode && st.currentSongBar != _uiState.value.currentSongBar) {
                    val sectionIdx = if (st.currentSongSectionIndex >= 0) st.currentSongSectionIndex else _uiState.value.lastSongIndex
                    _uiState.update {
                        it.copy(
                            currentSongBar = st.currentSongBar,
                            lastSongIndex = sectionIdx,
                        )
                    }
                }
                if (st.isPlaying && st.currentStep != lastAutoStepSeen && st.currentStep >= 0) {
                    lastAutoStepSeen = st.currentStep
                    applyAutomationForStep(st.currentStep)
                }
            }
        }
    }

    private fun applyAutomationForStep(step: Int) {
        val state = _uiState.value
        if (state.isAutomationRecording) return
        val pts = state.project.automationPoints.filter { it.stepIndex == step }
        if (pts.isEmpty()) return
        var updated = state.project
        pts.forEach { pt ->
            updated = ParameterRegistry.applyNormalizedToProject(updated, pt.paramId, pt.value)
        }
        if (updated != state.project) {
            _uiState.update { it.copy(project = updated) }
            applyProjectToEngine(updated, reloadKit = false)
        }
    }

    private fun bootstrapSession() {
        viewModelScope.launch {
            try {
                val s = runCatching { settingsStore.settings.first() }.getOrDefault(StudioSettings())
                audioEngine.setAutoAdaptEnabled(s.autoAudioAdapt)
                var activeSettings = s
                var initialProfile: RecommendedAudioProfile? = null

                if (s.audioTierPref != "auto") {
                    audioEngine.setPerformanceTierPref(s.audioTierPref)
                }
                if (s.audioFormatPref != "auto") {
                    audioEngine.setAudioFormatPref(s.audioFormatPref)
                }
                if (!s.autoSetupApplied) {
                    val detected = withContext(Dispatchers.Default) {
                        runCatching { DeviceAudioProfiler.detectAndRecommend(app, withBenchmark = true) }.getOrNull()
                    }
                    if (detected != null) {
                        initialProfile = detected
                        val targetCal = if (s.calibrationMs == 0 && detected.recommendedCalibrationMs > 0) {
                            detected.recommendedCalibrationMs
                        } else {
                            s.calibrationMs
                        }
                        runCatching {
                            settingsStore.saveAutoSetupProfile(
                                bufferFrames = detected.bufferFrames,
                                lowLatencyMode = detected.lowLatencyMode,
                                burstMultiplier = detected.burstMultiplier,
                                profileLabel = detected.tier.label,
                            )
                            if (targetCal != s.calibrationMs) {
                                settingsStore.setCalibrationMs(targetCal)
                            }
                        }
                        if (s.audioTierPref == "auto") {
                            audioEngine.setPerformanceTierPref(detected.performanceTier.id)
                        }
                        audioEngine.applyAudioProfile(
                            bufferFrames = detected.bufferFrames,
                            lowLatency = detected.lowLatencyMode,
                            burstMultiplier = detected.burstMultiplier,
                        )
                        activeSettings = s.copy(
                            bufferFrames = detected.bufferFrames,
                            lowLatencyMode = detected.lowLatencyMode,
                            audioBurstMultiplier = detected.burstMultiplier,
                            autoSetupApplied = true,
                            autoSetupProfileLabel = detected.tier.label,
                            calibrationMs = targetCal,
                        )
                        _messages.tryEmit("Setup audio adapté : ${detected.performanceTier.label} · ${detected.tier.label} (${detected.bufferFrames} fr).")
                    } else {
                        audioEngine.applyAudioProfile(s.bufferFrames, s.lowLatencyMode, s.audioBurstMultiplier)
                    }
                } else {
                    audioEngine.applyAudioProfile(s.bufferFrames, s.lowLatencyMode, s.audioBurstMultiplier)
                }

                val existingId = activeSettings.lastProjectId
                val loaded = if (existingId != null) runCatching { repository.loadProject(existingId) }.getOrNull() else null
                val firstFromDb = loaded ?: runCatching {
                    repository.projects.first().firstOrNull()?.let { repository.loadProject(it.id) }
                }.getOrNull()
                val project = firstFromDb ?: repository.ensureStarterProject()

                val pendingRecovery = withContext(Dispatchers.IO) {
                    recoveryStore.loadPendingCheckpoint()
                }
                runCatching { settingsStore.setLastProjectId(project.id) }
                preloadArrangerAudioSamples(project)
                applyProjectToEngine(project, reloadKit = true)
                restoreCustomPadSamplesFromLibrary(project.pads)
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        project = project,
                        settings = activeSettings,
                        recommendedAudioProfile = initialProfile ?: it.recommendedAudioProfile,
                        lastAutoSaveMs = project.updatedAtMs,
                        recoveryCandidate = pendingRecovery,
                    )
                }
                if (initialProfile == null) {
                    viewModelScope.launch(Dispatchers.Default) {
                        val quickProfile = runCatching {
                            DeviceAudioProfiler.detectAndRecommend(app, withBenchmark = false)
                        }.getOrNull()
                        if (quickProfile != null) {
                            _uiState.update { it.copy(recommendedAudioProfile = quickProfile) }
                        }
                    }
                }
                seedFactorySamplePackIfNeeded()
            } catch (t: Throwable) {
                val fallback = runCatching { repository.ensureStarterProject() }.getOrDefault(
                    ProjectState(id = "fallback", name = "PulseForge"),
                )
                applyProjectToEngine(fallback, reloadKit = true)
                _uiState.update { it.copy(isLoading = false, project = fallback) }
                _messages.tryEmit("Session restaurée en mode sans échec.")
                seedFactorySamplePackIfNeeded()
            }
        }
    }

    private fun seedFactorySamplePackIfNeeded() {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val existing = sampleLibrary.samples.first()
                val existingTags = existing.map { it.tags }
                val existingNames = existing.map { it.name.lowercase() }.toSet()
                val targetSr = audioEngine.currentSampleRate
                val missing = FactorySamplePack.generateMissingSpecs(existingTags, existingNames, targetSr)
                if (missing.isEmpty()) return@launch
                val entries = missing.map { sample ->
                    val spec = sample.spec
                    SampleSeedEntry(
                        name = spec.name,
                        pcm = sample.pcm,
                        sampleRate = sample.sampleRate,
                        category = spec.category,
                        source = SampleSource.FACTORY,
                        license = SampleLicense.CC0,
                        author = FactorySamplePack.AUTHOR,
                        sourceUrl = "",
                        bpm = spec.bpm,
                        musicalKey = spec.musicalKey,
                        tags = "${spec.tags} ${FactorySamplePack.packTagFor(spec.id)}",
                    )
                }
                val saved = sampleLibrary.saveSamplesBatch(entries)
                if (saved.isNotEmpty()) {
                    val label = if (existing.isEmpty()) "prête (${saved.size} sons WAV)" else "enrichie (+${saved.size} nouveaux sons)"
                    _messages.tryEmit("Bibliothèque d'usine $label.")
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (err: Throwable) {
                // Ne bloque jamais l'application en cas d'erreur de génération disque
                AppErrorLog.error("Library", "Échec de génération du pack d'usine WAV", err)
            }
        }
    }

    private fun applyProjectToEngine(project: ProjectState, reloadKit: Boolean) {
        if (reloadKit) {
            viewModelScope.launch(Dispatchers.Default) {
                audioEngine.loadKit(project.kitType)
            }
        }
        audioEngine.setTempo(project.bpm)
        audioEngine.setSwing(project.swingPercent)
        audioEngine.setMasterGain(project.masterGain)
        audioEngine.updatePads(project.pads)
        audioEngine.updateBass(project.bassParams, project.bassPattern)
        audioEngine.updateSynth(project.synthParams, project.synthPattern)
        audioEngine.updateMixer(project.mixerChannels)
        audioEngine.updateFxRack(project.fxRack)
        project.activePattern?.let { audioEngine.updatePattern(it) }
        val arrangerSnap = if (project.songMode || project.arrangement != null || project.songChain.isNotEmpty()) {
            com.example.arranger.ArrangerRuntimeSnapshot.compile(
                project = project,
                audioPcmBySampleId = arrangerSamplePcmCache,
                sampleRate = audioEngine.currentSampleRate,
            )
        } else {
            null
        }
        audioEngine.updateArrangement(arrangerSnap)
        audioEngine.setSongPlaybackMode(project.songMode)
        if (!project.songMode) {
            syncArrangementMutesToEngine(project, _uiState.value.lastSongIndex)
        }
    }

    private fun preloadArrangerAudioSamples(project: ProjectState) {
        val arr = project.arrangement ?: return
        val missingIds = arr.blocks
            .mapNotNull { (it.content as? com.example.arranger.ArrangerBlockContent.AudioBlock)?.sampleId }
            .distinct()
            .filter { !arrangerSamplePcmCache.containsKey(it) }
        if (missingIds.isEmpty()) return
        viewModelScope.launch(Dispatchers.IO) {
            val allSamples = runCatching { sampleLibrary.samples.first() }.getOrDefault(emptyList())
            val sr = audioEngine.currentSampleRate
            var loadedAny = false
            missingIds.forEach { sampleId ->
                val item = allSamples.firstOrNull { it.id == sampleId } ?: return@forEach
                runCatching { sampleLibrary.loadSamplePcm(item, sr) }.getOrNull()?.let { pcm ->
                    if (pcm.isNotEmpty()) {
                        arrangerSamplePcmCache[sampleId] = pcm
                        loadedAny = true
                    }
                }
            }
            if (loadedAny) {
                val latest = _uiState.value.project
                val snap = com.example.arranger.ArrangerRuntimeSnapshot.compile(
                    project = latest,
                    audioPcmBySampleId = arrangerSamplePcmCache,
                    sampleRate = sr,
                )
                audioEngine.updateArrangement(snap)
            }
        }
    }

    private fun syncArrangementMutesToEngine(project: ProjectState, songIndex: Int) {
        if (!project.songMode || project.songChain.isEmpty()) {
            audioEngine.setArrangementStemMutes(false, false, false)
            return
        }
        val sorted = project.songChain.sortedBy { it.orderIndex }
        val entry = sorted.getOrNull(songIndex.coerceIn(0, sorted.lastIndex))
        if (entry != null) {
            audioEngine.setArrangementStemMutes(entry.muteDrums, entry.muteBass, entry.muteSynth)
        } else {
            audioEngine.setArrangementStemMutes(false, false, false)
        }
    }

    private fun restoreCustomPadSamplesFromLibrary(pads: List<PadParams>) {
        val customized = pads.filter { it.customSampleId != null }
        if (customized.isEmpty()) return
        viewModelScope.launch(Dispatchers.IO) {
            val samples = sampleLibrary.samples.first()
            customized.forEach { pad ->
                val sampleId = pad.customSampleId ?: return@forEach
                val item = samples.firstOrNull { it.id == sampleId }
                if (item != null) {
                    runCatching {
                        val pcm = sampleLibrary.loadSamplePcm(item, audioEngine.currentSampleRate)
                        audioEngine.setCustomPadSample(pad.padIndex, pcm)
                    }
                }
            }
        }
    }

    private fun commitProjectChange(
        description: String,
        recordUndo: Boolean = true,
        reloadKit: Boolean = false,
        transform: (ProjectState) -> ProjectState,
    ) {
        val updated = synchronized(projectLock) {
            val current = _uiState.value.project
            val next = transform(current).copy(updatedAtMs = System.currentTimeMillis())
            if (next == current) return
            if (recordUndo) {
                undoRedo.push(current, description)
            }
            syncUndoStateLocked(next)
            next
        }
        applyProjectToEngine(updated, reloadKit = reloadKit)
        scheduleAutoSave(updated)
    }

    private fun syncUndoState(project: ProjectState) {
        synchronized(projectLock) {
            syncUndoStateLocked(project)
        }
    }

    private fun syncUndoStateLocked(project: ProjectState) {
        _uiState.update {
            it.copy(
                project = project,
                canUndo = undoRedo.canUndo,
                canRedo = undoRedo.canRedo,
                undoLabel = undoRedo.undoLabel,
                redoLabel = undoRedo.redoLabel,
                historyEntries = undoRedo.historyEntries(),
            )
        }
    }

    private fun scheduleAutoSave(project: ProjectState) {
        autoSaveJob?.cancel()
        _uiState.update { it.copy(isAutoSaving = true) }
        autoSaveJob = viewModelScope.launch(Dispatchers.IO) {
            // Instantané atomique de récupération avant l'écriture Room
            runCatching {
                val json = ProjectJsonCodec.encode(project)
                recoveryStore.saveCheckpoint(
                    projectId = project.id,
                    projectName = project.name,
                    projectJson = json,
                    savedAtMs = project.updatedAtMs,
                    markDirty = true,
                )
            }
            delay(350L)
            repository.saveProject(project)
            recoveryStore.markClean()
            _uiState.update {
                it.copy(
                    isAutoSaving = false,
                    lastAutoSaveMs = System.currentTimeMillis(),
                )
            }
        }
    }

    fun navigate(destination: StudioDestination) {
        val hub = StudioHub.hubFor(destination)
        _uiState.update {
            it.copy(
                destination = destination,
                lastDestPerHub = it.lastDestPerHub + (hub to destination),
            )
        }
    }

    fun selectHub(hub: StudioHub) {
        val currentState = _uiState.value
        val currentHub = StudioHub.hubFor(currentState.destination)
        val target = if (currentHub == hub) {
            // Un second appui sur le hub actif reste sur l'écran courant ou bascule vers le sous-onglet suivant si voulu ; on garde la destination mémorisée pour stabilité
            currentState.destination
        } else {
            currentState.lastDestPerHub[hub] ?: hub.defaultDestination
        }
        navigate(target)
    }

    fun setBank(bank: Int) {
        val safe = bank.coerceIn(0, 1)
        _uiState.update {
            val offset = safe * PADS_PER_BANK
            val newSelected = if (it.selectedPadIndex in offset until offset + PADS_PER_BANK) {
                it.selectedPadIndex
            } else {
                offset
            }
            it.copy(activeBank = safe, selectedPadIndex = newSelected)
        }
    }

    fun selectPad(padIndex: Int) {
        _uiState.update { it.copy(selectedPadIndex = padIndex.coerceIn(0, 31)) }
    }

    // ---- Transport ----

    fun togglePlay() {
        val playing = audioStats.value.isPlaying
        if (playing) {
            audioEngine.setPlaying(false)
            _uiState.update { it.copy(isRecording = false) }
        } else {
            val wantCountIn = _uiState.value.countInEnabled
            audioEngine.setPlaying(true, withCountIn = wantCountIn)
        }
    }

    fun stopTransport() {
        audioEngine.stopAndReset()
        songRepeatCounter = 0
        _uiState.update { it.copy(isRecording = false, lastSongIndex = 0) }
        syncArrangementMutesToEngine(_uiState.value.project, 0)
    }

    fun toggleRecord() {
        val nowRec = !_uiState.value.isRecording
        _uiState.update { it.copy(isRecording = nowRec) }
        if (nowRec && !audioStats.value.isPlaying) {
            audioEngine.setPlaying(true, withCountIn = _uiState.value.countInEnabled)
        }
    }

    fun panic() {
        restorePerfMasterSlotIfNeeded()
        audioEngine.panic()
        _uiState.update { it.copy(isRecording = false, activePerformanceFxId = null) }
    }

    fun clearClip() {
        audioEngine.clearClipIndicator()
    }

    fun setBpm(bpm: Int) {
        val safe = bpm.coerceIn(MIN_BPM, MAX_BPM)
        commitProjectChange("Tempo : $safe BPM") { it.copy(bpm = safe) }
        val warnings = com.example.arranger.ArrangerEditor.analyzeAudioBpmWarnings(_uiState.value.project, safe)
        _uiState.update { it.copy(audioBpmWarnings = warnings) }
        if (warnings.isNotEmpty()) {
            _messages.tryEmit(
                "Tempo $safe BPM : ${warnings.size} prise(s) audio non étirable(s) automatiquement.",
            )
        }
    }

    fun tapTempo() {
        val now = System.currentTimeMillis()
        if (tapTimestamps.isNotEmpty() && now - tapTimestamps.last() > 2200L) {
            tapTimestamps.clear()
        }
        tapTimestamps.add(now)
        if (tapTimestamps.size > 6) tapTimestamps.removeAt(0)
        SequencerMath.computeTapBpm(tapTimestamps)?.let { setBpm(it) }
    }

    fun setSwing(swing: Int) {
        val safe = swing.coerceIn(50, 75)
        commitProjectChange("Swing : $safe%") { it.copy(swingPercent = safe) }
    }

    fun setMasterGain(gain: Float) {
        val safe = gain.coerceIn(0f, 1.2f)
        commitProjectChange("Master : ${(safe * 100).toInt()}%", recordUndo = false) {
            it.copy(masterGain = safe)
        }
    }

    fun toggleMetronome() {
        val next = !_uiState.value.metronomeEnabled
        audioEngine.setMetronomeEnabled(next)
        _uiState.update { it.copy(metronomeEnabled = next) }
    }

    fun toggleCountIn() {
        val next = !_uiState.value.countInEnabled
        audioEngine.setCountInEnabled(next)
        _uiState.update { it.copy(countInEnabled = next) }
    }

    fun toggleSongMode() {
        val proj = _uiState.value.project
        val effArr = com.example.arranger.ArrangementState.fromLegacyProject(proj)
        val hasContent = proj.songChain.isNotEmpty() || effArr.sections.isNotEmpty()
        if (!proj.songMode && !hasContent) {
            _messages.tryEmit("Ajoutez d'abord des patterns à la chaîne Morceau.")
            return
        }
        songRepeatCounter = 0
        commitProjectChange("Mode Morceau", recordUndo = false) { p ->
            val nextMode = !p.songMode
            val sorted = p.songChain.sortedBy { it.orderIndex }
            val firstPatId = if (nextMode) {
                sorted.firstOrNull()?.patternId?.takeIf { id -> p.patterns.any { it.id == id } } ?: p.activePatternId
            } else {
                p.activePatternId
            }
            val syncedArr = p.arrangement ?: com.example.arranger.ArrangementState.fromLegacyProject(p)
            p.copy(songMode = nextMode, activePatternId = firstPatId, arrangement = syncedArr)
        }
    }

    private fun handleBarCompleted() {
        val state = _uiState.value
        val project = state.project
        if (!project.songMode || project.songChain.isEmpty()) return
        val sortedChain = project.songChain.sortedBy { it.orderIndex }
        val curIdx = state.lastSongIndex.coerceIn(0, sortedChain.lastIndex)
        val entry = sortedChain[curIdx]
        songRepeatCounter++
        if (songRepeatCounter >= entry.repeats.coerceAtLeast(1)) {
            songRepeatCounter = 0
            val nextIdx = (curIdx + 1) % sortedChain.size
            val nextEntry = sortedChain[nextIdx]
            val nextPatternId = nextEntry.patternId
            if (project.patterns.any { it.id == nextPatternId }) {
                val updated = project.copy(activePatternId = nextPatternId)
                updated.activePattern?.let { audioEngine.updatePattern(it) }
                _uiState.update { it.copy(project = updated, lastSongIndex = nextIdx) }
                syncArrangementMutesToEngine(updated, nextIdx)
            }
        }
    }

    // ---- Undo / Redo ----

    fun undo() {
        val res = synchronized(projectLock) {
            val current = _uiState.value.project
            val popped = undoRedo.undo(current) ?: return
            syncUndoStateLocked(popped.first)
            Triple(popped.first, popped.second, popped.first.kitType != current.kitType)
        }
        val (prev, desc, kitChanged) = res
        applyProjectToEngine(prev, reloadKit = kitChanged)
        scheduleAutoSave(prev)
        _messages.tryEmit("Annulé : $desc")
    }

    fun redo() {
        val res = synchronized(projectLock) {
            val current = _uiState.value.project
            val popped = undoRedo.redo(current) ?: return
            syncUndoStateLocked(popped.first)
            Triple(popped.first, popped.second, popped.first.kitType != current.kitType)
        }
        val (next, desc, kitChanged) = res
        applyProjectToEngine(next, reloadKit = kitChanged)
        scheduleAutoSave(next)
        _messages.tryEmit("Rétabli : $desc")
    }

    // ---- Pads ----

    fun hitPad(padIndex: Int, rawVelocity: Float) {
        val curved = _uiState.value.settings.velocityCurve.apply(rawVelocity)
        audioEngine.triggerPad(padIndex, curved)
        val hitTime = System.nanoTime()
        _uiState.update {
            val map = it.padHitCounters.toMutableMap()
            map[padIndex] = hitTime
            it.copy(selectedPadIndex = padIndex, padHitCounters = map)
        }

        // Enregistrement en direct si REC + lecture active (hors décompte)
        val stats = audioStats.value
        if (_uiState.value.isRecording && stats.isPlaying && !stats.isCountingIn) {
            val project = _uiState.value.project
            val pat = project.activePattern ?: return
            val track = pat.track(padIndex)
            val quantize = QuantizeAmount.fromPercent(_uiState.value.settings.quantizePercent)
            val calibrationSteps = (_uiState.value.settings.calibrationMs / 1000.0) *
                (project.bpm * pat.timeSignature.stepsPerBeat / 60.0)
            val adjustedStep = audioEngine.exactStepPosition() - calibrationSteps
            val (stepIdx, micro) = SequencerMath.quantizeHit(adjustedStep, track.safeLength, quantize)
            val padName = project.pads.getOrNull(padIndex)?.shortName ?: "Pad ${padIndex + 1}"
            updateActivePattern("Enregistrement live : $padName", recordUndo = true) { p ->
                val trk = p.track(padIndex)
                val updatedSteps = trk.steps.map { st ->
                    if (st.index == stepIdx) {
                        st.copy(active = true, velocity = curved, microOffset = micro)
                    } else {
                        st
                    }
                }
                replaceTrack(p, trk.copy(steps = updatedSteps))
            }
        }
    }

    fun selectKit(kit: DrumKitType) {
        val currentPads = _uiState.value.project.pads
        val defaults = defaultPadsForKit(kit)
        val updatedPads = defaults.mapIndexed { idx, def ->
            val prev = currentPads.getOrNull(idx)
            if (prev != null) {
                if (prev.customSampleId != null) {
                    prev
                } else {
                    prev.copy(name = def.name, shortName = def.shortName)
                }
            } else {
                def
            }
        }
        commitProjectChange("Kit : ${kit.id.uppercase()}", reloadKit = true) {
            it.copy(kitType = kit, pads = updatedPads)
        }
    }

    fun openPadEditor(padIndex: Int) {
        _uiState.update { it.copy(editingPadIndex = padIndex, selectedPadIndex = padIndex) }
    }

    fun closePadEditor() {
        _uiState.update { it.copy(editingPadIndex = null) }
    }

    fun updatePadParam(padIndex: Int, key: String, value: Float, recordUndo: Boolean = false) {
        val padName = _uiState.value.project.pads.getOrNull(padIndex)?.shortName ?: "P$padIndex"
        commitProjectChange("Réglage $padName", recordUndo = recordUndo) { proj ->
            val pads = proj.pads.mapIndexed { i, p ->
                if (i == padIndex) ParameterRegistry.applyToPad(p, key, value) else p
            }
            proj.copy(pads = pads)
        }
    }

    fun togglePadMute(padIndex: Int) {
        val cur = _uiState.value.project.pads.getOrNull(padIndex)?.muted ?: false
        updatePadParam(padIndex, "muted", if (cur) 0f else 1f, recordUndo = false)
    }

    fun togglePadSolo(padIndex: Int) {
        val cur = _uiState.value.project.pads.getOrNull(padIndex)?.solo ?: false
        updatePadParam(padIndex, "solo", if (cur) 0f else 1f, recordUndo = false)
    }

    // ---- Séquenceur ----

    private fun updateActivePattern(
        description: String,
        recordUndo: Boolean = true,
        transform: (PatternData) -> PatternData,
    ) {
        commitProjectChange(description, recordUndo = recordUndo) { proj ->
            val active = proj.activePattern ?: return@commitProjectChange proj
            val updatedPat = transform(active)
            proj.copy(
                patterns = proj.patterns.map { if (it.id == active.id) updatedPat else it },
            )
        }
    }

    private fun replaceTrack(pattern: PatternData, updated: TrackData): PatternData =
        pattern.copy(
            tracks = pattern.tracks.map { if (it.padIndex == updated.padIndex) updated else it },
        )

    fun setStepActive(padIndex: Int, stepIndex: Int, active: Boolean) {
        val pat = _uiState.value.project.activePattern ?: return
        if (pat.track(padIndex).stepAt(stepIndex).active == active) return
        val name = _uiState.value.project.pads.getOrNull(padIndex)?.shortName ?: "P$padIndex"
        val verb = if (active) "ajouté" else "retiré"
        updateActivePattern("$name : pas ${stepIndex + 1} $verb") { p ->
            val trk = p.track(padIndex)
            val steps = trk.steps.map { st ->
                if (st.index == stepIndex) st.copy(active = active) else st
            }
            replaceTrack(p, trk.copy(steps = steps))
        }
    }

    fun toggleStep(padIndex: Int, stepIndex: Int) {
        val pat = _uiState.value.project.activePattern ?: return
        val cur = pat.track(padIndex).stepAt(stepIndex).active
        setStepActive(padIndex, stepIndex, !cur)
    }

    fun openStepDetail(padIndex: Int, stepIndex: Int) {
        _uiState.update { it.copy(editingStep = padIndex to stepIndex, selectedPadIndex = padIndex) }
    }

    fun closeStepDetail() {
        _uiState.update { it.copy(editingStep = null) }
    }

    fun updateStepDetail(padIndex: Int, stepIndex: Int, step: StepData) {
        val name = _uiState.value.project.pads.getOrNull(padIndex)?.shortName ?: "P$padIndex"
        updateActivePattern("$name : pas ${stepIndex + 1} modifié") { p ->
            val trk = p.track(padIndex)
            val steps = trk.steps.map { st -> if (st.index == stepIndex) step else st }
            replaceTrack(p, trk.copy(steps = steps))
        }
    }

    fun setPatternLength(length: Int) {
        val safe = length.coerceIn(MIN_STEPS, MAX_STEPS)
        updateActivePattern("Longueur pattern : $safe pas") { p ->
            SongTimelinePlanner.resizePatternWithTile(p, safe)
        }
    }

    fun setPatternLengthForId(patternId: String, length: Int) {
        val safe = length.coerceIn(MIN_STEPS, MAX_STEPS)
        val patName = _uiState.value.project.patterns.firstOrNull { it.id == patternId }?.name ?: "Pattern"
        commitProjectChange("$patName : $safe pas") { proj ->
            proj.copy(
                patterns = proj.patterns.map { p ->
                    if (p.id == patternId) SongTimelinePlanner.resizePatternWithTile(p, safe) else p
                },
            )
        }
    }

    fun setTrackLength(padIndex: Int, length: Int) {
        val safe = length.coerceIn(MIN_STEPS, MAX_STEPS)
        val name = _uiState.value.project.pads.getOrNull(padIndex)?.shortName ?: "P$padIndex"
        updateActivePattern("Longueur $name : $safe pas") { p ->
            replaceTrack(p, p.track(padIndex).copy(lengthSteps = safe))
        }
    }

    fun setTimeSignature(sig: TimeSignature) {
        updateActivePattern("Signature : ${sig.displayLabel()}") { p ->
            val newLen = sig.defaultBarSteps
            p.copy(timeSignature = sig, lengthSteps = newLen)
        }
    }

    fun copyTrack(padIndex: Int) {
        val pat = _uiState.value.project.activePattern ?: return
        val trk = pat.track(padIndex)
        _uiState.update { it.copy(copiedTrack = trk) }
        _messages.tryEmit("Piste copiée")
    }

    fun pasteTrack(padIndex: Int) {
        val copied = _uiState.value.copiedTrack ?: return
        val name = _uiState.value.project.pads.getOrNull(padIndex)?.shortName ?: "P$padIndex"
        updateActivePattern("Piste $name collée") { p ->
            replaceTrack(p, copied.copy(padIndex = padIndex))
        }
        _messages.tryEmit("Piste collée")
    }

    fun duplicateTrack(padIndex: Int) {
        val name = _uiState.value.project.pads.getOrNull(padIndex)?.shortName ?: "P$padIndex"
        updateActivePattern("Piste $name dupliquée") { p ->
            replaceTrack(p, SequencerMath.duplicateTrackHalf(p.track(padIndex)))
        }
    }

    fun shiftTrack(padIndex: Int, delta: Int) {
        val name = _uiState.value.project.pads.getOrNull(padIndex)?.shortName ?: "P$padIndex"
        updateActivePattern("Piste $name décalée") { p ->
            replaceTrack(p, SequencerMath.shiftTrack(p.track(padIndex), delta))
        }
    }

    fun reverseTrack(padIndex: Int) {
        val name = _uiState.value.project.pads.getOrNull(padIndex)?.shortName ?: "P$padIndex"
        updateActivePattern("Piste $name inversée") { p ->
            replaceTrack(p, SequencerMath.reverseTrack(p.track(padIndex)))
        }
    }

    fun clearTrack(padIndex: Int) {
        val name = _uiState.value.project.pads.getOrNull(padIndex)?.shortName ?: "P$padIndex"
        updateActivePattern("Piste $name vidée") { p ->
            replaceTrack(p, SequencerMath.clearTrack(p.track(padIndex)))
        }
    }

    fun clearPattern() {
        updateActivePattern("Pattern vidé") { p ->
            p.copy(tracks = p.tracks.map { SequencerMath.clearTrack(it) })
        }
    }

    // ---- Patterns & Song Mode ----

    fun selectPattern(patternId: String) {
        val proj = _uiState.value.project
        val target = proj.patterns.firstOrNull { it.id == patternId } ?: return
        val updated = proj.copy(activePatternId = target.id)
        audioEngine.updatePattern(target)
        _uiState.update { it.copy(project = updated) }
        scheduleAutoSave(updated)
    }

    fun createPattern() {
        val proj = _uiState.value.project
        if (proj.patterns.size >= MAX_PATTERNS_PER_PROJECT) {
            _messages.tryEmit("Limite de 64 patterns atteinte.")
            return
        }
        val num = proj.patterns.size + 1
        val newPat = PatternData(
            id = UUID.randomUUID().toString(),
            name = "Pattern $num",
            orderIndex = proj.patterns.size,
            lengthSteps = proj.activePattern?.lengthSteps ?: 16,
            timeSignature = proj.activePattern?.timeSignature ?: TimeSignature(),
        )
        commitProjectChange("Nouveau pattern $num") {
            it.copy(patterns = it.patterns + newPat, activePatternId = newPat.id)
        }
    }

    fun duplicatePattern(patternId: String) {
        val proj = _uiState.value.project
        if (proj.patterns.size >= MAX_PATTERNS_PER_PROJECT) return
        val src = proj.patterns.firstOrNull { it.id == patternId } ?: return
        val copy = src.copy(
            id = UUID.randomUUID().toString(),
            name = "${src.name} (copie)",
            orderIndex = proj.patterns.size,
        )
        commitProjectChange("Dupliquer ${src.name}") {
            it.copy(patterns = it.patterns + copy, activePatternId = copy.id)
        }
    }

    fun renamePattern(patternId: String, newName: String) {
        val trimmed = newName.trim().ifEmpty { return }
        commitProjectChange("Renommer pattern") { p ->
            p.copy(patterns = p.patterns.map { if (it.id == patternId) it.copy(name = trimmed) else it })
        }
    }

    fun deletePattern(patternId: String) {
        val proj = _uiState.value.project
        if (proj.patterns.size <= 1) {
            _messages.tryEmit("Au moins un pattern doit rester dans le projet.")
            return
        }
        commitProjectChange("Supprimer pattern") { p ->
            val remaining = p.patterns.filterNot { it.id == patternId }
            val newActive = if (p.activePatternId == patternId) remaining.first().id else p.activePatternId
            val cleanedChain = p.songChain.filterNot { it.patternId == patternId }
            p.copy(patterns = remaining, activePatternId = newActive, songChain = cleanedChain)
        }
    }

    fun addPatternToSong(patternId: String) {
        commitProjectChange("Ajout à la chaîne Morceau") { p ->
            val entry = SongEntry(
                id = UUID.randomUUID().toString(),
                patternId = patternId,
                orderIndex = p.songChain.size,
                repeats = 1,
            )
            withLegacyChainSynced(p.copy(songChain = p.songChain + entry))
        }
    }

    fun removeSongEntry(entryId: String) {
        commitProjectChange("Retrait de la chaîne Morceau") { p ->
            val cleaned = p.songChain.filterNot { it.id == entryId }
            withLegacyChainSynced(p.copy(songChain = cleaned, songMode = if (cleaned.isEmpty()) false else p.songMode))
        }
    }

    fun cycleSongEntryRepeats(entryId: String) {
        commitProjectChange("Répétitions morceau") { p ->
            withLegacyChainSynced(
                p.copy(
                    songChain = p.songChain.map {
                        if (it.id == entryId) it.copy(repeats = SongTimelinePlanner.cycleRepeats(it.repeats)) else it
                    },
                ),
            )
        }
    }

    fun moveSongEntry(fromIndex: Int, toIndex: Int) {
        commitProjectChange("Réorganiser arrangement") { p ->
            val moved = SongTimelinePlanner.moveEntry(p.songChain, fromIndex, toIndex)
            withLegacyChainSynced(p.copy(songChain = moved))
        }
    }

    fun duplicateSongEntry(entryId: String) {
        commitProjectChange("Dupliquer section") { p ->
            val duplicated = SongTimelinePlanner.duplicateEntry(p.songChain, entryId)
            withLegacyChainSynced(p.copy(songChain = duplicated))
        }
    }

    fun applyArrangementPreset(preset: ArrangementPreset) {
        val current = _uiState.value.project
        if (current.patterns.isEmpty()) return
        val generated = SongTimelinePlanner.buildPresetArrangement(
            preset = preset,
            patterns = current.patterns,
            activePatternId = current.activePatternId,
        )
        if (generated.isEmpty()) return
        songRepeatCounter = 0
        _uiState.update { it.copy(lastSongIndex = 0, currentSongBar = 0) }
        commitProjectChange("Structure : ${preset.label}") { p ->
            withLegacyChainSynced(p.copy(songChain = generated, songMode = true))
        }
        val bars = SongTimelinePlanner.totalBars(generated, current.patterns)
        val steps = SongTimelinePlanner.totalSteps(generated, current.patterns)
        _messages.tryEmit("Structure appliquée ($steps pas · $bars mes.) — Mode Morceau activé.")
    }

    fun toggleSongEntryStemMute(entryId: String, stem: SongStem) {
        commitProjectChange("Piste ${stem.label} section") { p ->
            withLegacyChainSynced(p.copy(songChain = SongTimelinePlanner.toggleStemMute(p.songChain, entryId, stem)))
        }
    }

    private fun withLegacyChainSynced(project: ProjectState): ProjectState {
        val prevArr = project.arrangement
        val migrated = com.example.arranger.ArrangementState.fromLegacyProject(project)
        val preserved = if (prevArr != null) {
            migrated.copy(
                key = prevArr.key,
                loopRegion = prevArr.loopRegion.normalized(migrated.totalBars(minimumBars = 1)),
                versions = prevArr.versions,
                activeVersionId = prevArr.activeVersionId,
                versionSnapshots = prevArr.versionSnapshots,
            )
        } else {
            migrated
        }
        return project.copy(arrangement = preserved)
    }

    fun executeArrangerCommand(
        command: com.example.arranger.ArrangerCommand,
        recordUndo: Boolean = true,
    ) {
        val updated = synchronized(projectLock) {
            val current = _uiState.value.project
            val next = com.example.arranger.ArrangerCommandExecutor.execute(
                currentProject = current,
                command = command,
                undoRedo = undoRedo,
                recordUndo = recordUndo,
            )
            if (next == current) return
            syncUndoStateLocked(next)
            next
        }
        applyProjectToEngine(updated, reloadKit = false)
        scheduleAutoSave(updated)
    }

    fun seekToSongBar(barIndex: Int) {
        val proj = _uiState.value.project
        val arr = proj.arrangement ?: com.example.arranger.ArrangementState.fromLegacyProject(proj)
        val totalBars = arr.totalBars(minimumBars = 1)
        val safeBar = barIndex.coerceIn(0, totalBars - 1)
        val targetSample = com.example.arranger.ArrangerClock.sampleIndexForBar(
            barIndex = safeBar.toLong(),
            sampleRate = audioEngine.currentSampleRate,
            bpm = proj.bpm,
            timeSignature = arr.timeSignature,
        )
        val sectionIdx = arr.sections.sortedBy { it.startBar }
            .indexOfFirst { safeBar >= it.startBar && safeBar < it.endBar }
            .coerceAtLeast(0)
        _uiState.update { it.copy(currentSongBar = safeBar, lastSongIndex = sectionIdx) }
        if (!proj.songMode) {
            commitProjectChange("Mode Morceau", recordUndo = false) { p ->
                p.copy(songMode = true, arrangement = arr)
            }
        }
        audioEngine.seekToSongSample(targetSample)
    }

    fun toggleArrangerLoopRegion() {
        val proj = _uiState.value.project
        val arr = proj.arrangement ?: com.example.arranger.ArrangementState.fromLegacyProject(proj)
        val next = arr.loopRegion.copy(enabled = !arr.loopRegion.enabled)
            .normalized(arr.totalBars(minimumBars = 1))
        executeArrangerCommand(com.example.arranger.SetLoopRegionCommand(next))
        audioEngine.setSongLoopRegion(next.enabled, next.startBar, next.endBar)
    }

    fun setArrangerLoopRegion(startBar: Int, endBar: Int) {
        val proj = _uiState.value.project
        val arr = proj.arrangement ?: com.example.arranger.ArrangementState.fromLegacyProject(proj)
        val next = com.example.arranger.ArrangerLoopRegion(
            enabled = arr.loopRegion.enabled,
            startBar = startBar,
            endBar = endBar,
        ).normalized(arr.totalBars(minimumBars = 1))
        executeArrangerCommand(com.example.arranger.SetLoopRegionCommand(next), recordUndo = false)
        audioEngine.setSongLoopRegion(next.enabled, next.startBar, next.endBar)
    }

    fun toggleArrangerTrackMute(trackId: String, muted: Boolean) {
        executeArrangerCommand(com.example.arranger.SetTrackMuteCommand(trackId, muted))
    }

    // ---- LOT 3 : Édition timeline, Bibliothèque -> Arrangeur, Import WAV/MP3/MIDI, Sections & Allonger ----

    fun dismissAudioBpmWarnings() {
        _uiState.update { it.copy(audioBpmWarnings = emptyList()) }
    }

    fun cycleArrangerSnapMode() {
        _uiState.update { it.copy(arrangerSnapMode = it.arrangerSnapMode.next()) }
    }

    fun selectArrangerBlock(blockId: String?) {
        _uiState.update { it.copy(arrangerSelectedBlockId = blockId) }
    }

    fun dismissLinkedBlockChoice() {
        _uiState.update { it.copy(pendingLinkedBlockChoiceId = null) }
    }

    private fun executeArrangerWithLegacySync(
        command: com.example.arranger.ArrangerCommand,
        recordUndo: Boolean = true,
    ) {
        val updated = synchronized(projectLock) {
            val current = _uiState.value.project
            val nextRaw = com.example.arranger.ArrangerCommandExecutor.execute(
                currentProject = current,
                command = command,
                undoRedo = undoRedo,
                recordUndo = recordUndo,
            )
            if (nextRaw == current) return
            val syncedChain = nextRaw.arrangement?.toLegacySongChain() ?: nextRaw.songChain
            val next = nextRaw.copy(songChain = syncedChain)
            syncUndoStateLocked(next)
            next
        }
        applyProjectToEngine(updated, reloadKit = false)
        scheduleAutoSave(updated)
    }

    fun dropPatternOnTimeline(
        patternId: String,
        trackId: String? = null,
        rawStep: Float? = null,
    ) {
        val ui = _uiState.value
        val pat = ui.project.patterns.firstOrNull { it.id == patternId } ?: return
        val arr = ui.project.arrangement ?: com.example.arranger.ArrangementState.fromLegacyProject(ui.project)
        val resolvedTrackId = trackId?.takeIf { id -> arr.tracks.any { it.id == id } }
            ?: com.example.arranger.ArrangerEditor.targetTrackIdForDrop(arr, com.example.arranger.ArrangerTrackType.DRUMS)
        val stepsPerBar = arr.stepsPerBar.coerceAtLeast(1)
        val stepsPerBeat = arr.timeSignature.stepsPerBeat.coerceAtLeast(1)
        val fallbackStep = (ui.currentSongBar.coerceAtLeast(0) * stepsPerBar).toFloat()
        val snappedStart = com.example.arranger.ArrangerEditor.snapStep(
            rawStep = rawStep ?: fallbackStep,
            stepsPerBar = stepsPerBar,
            stepsPerBeat = stepsPerBeat,
            snapMode = ui.arrangerSnapMode,
        )
        val blockId = UUID.randomUUID().toString()
        val block = com.example.arranger.ArrangerBlock(
            id = blockId,
            trackId = resolvedTrackId,
            startStep = snappedStart,
            lengthSteps = pat.safeLength.coerceAtLeast(stepsPerBeat),
            content = com.example.arranger.ArrangerBlockContent.PatternBlock(
                patternId = pat.id,
                linkGroupId = pat.id,
            ),
        )
        executeArrangerWithLegacySync(com.example.arranger.AddBlockCommand(block, "Déposer pattern : ${pat.name}"))
        _uiState.update { it.copy(arrangerSelectedBlockId = blockId) }
        _messages.tryEmit("Pattern « ${pat.name} » déposé mes. ${(snappedStart / stepsPerBar) + 1}.")
    }

    fun dropSampleOnTimeline(
        sample: SampleItem,
        trackId: String? = null,
        rawStep: Float? = null,
    ) {
        val ui = _uiState.value
        val arr = ui.project.arrangement ?: com.example.arranger.ArrangementState.fromLegacyProject(ui.project)
        val resolvedTrackId = trackId?.takeIf { id -> arr.tracks.any { it.id == id } }
            ?: com.example.arranger.ArrangerEditor.targetTrackIdForDrop(arr, com.example.arranger.ArrangerTrackType.VOCAL_AUDIO)
        val stepsPerBar = arr.stepsPerBar.coerceAtLeast(1)
        val stepsPerBeat = arr.timeSignature.stepsPerBeat.coerceAtLeast(1)
        val fallbackStep = (ui.currentSongBar.coerceAtLeast(0) * stepsPerBar).toFloat()
        val snappedStart = com.example.arranger.ArrangerEditor.snapStep(
            rawStep = rawStep ?: fallbackStep,
            stepsPerBar = stepsPerBar,
            stepsPerBeat = stepsPerBeat,
            snapMode = ui.arrangerSnapMode,
        )
        val lenSteps = com.example.arranger.ArrangerImporter.computeSyncedAudioLengthSteps(
            durationMs = sample.durationMs,
            projectBpm = ui.project.bpm,
            stepsPerBar = stepsPerBar,
            stepsPerBeat = stepsPerBeat,
        )
        val blockId = UUID.randomUUID().toString()
        val block = com.example.arranger.ArrangerBlock(
            id = blockId,
            trackId = resolvedTrackId,
            startStep = snappedStart,
            lengthSteps = lenSteps,
            content = com.example.arranger.ArrangerBlockContent.AudioBlock(
                sampleId = sample.id,
                sourceBpm = sample.bpm,
                durationMs = sample.durationMs,
            ),
        )
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                if (!arrangerSamplePcmCache.containsKey(sample.id)) {
                    val pcm = sampleLibrary.loadSamplePcm(sample, audioEngine.currentSampleRate)
                    if (pcm.isNotEmpty()) arrangerSamplePcmCache[sample.id] = pcm
                }
            }
            withContext(Dispatchers.Main) {
                executeArrangerWithLegacySync(
                    com.example.arranger.AddBlockCommand(block, "Déposer prise audio : ${sample.name}"),
                )
                _uiState.update { it.copy(arrangerSelectedBlockId = blockId) }
                _messages.tryEmit("Prise « ${sample.name} » placée (${lenSteps} pas).")
            }
        }
    }

    fun importAudioOrMidiToArranger(uri: Uri) {
        val sr = audioEngine.currentSampleRate
        viewModelScope.launch(Dispatchers.IO) {
            val bytes = runCatching {
                app.contentResolver.openInputStream(uri)?.use { it.readBytes() }
            }.getOrNull()
            if (bytes == null || bytes.isEmpty()) {
                _messages.tryEmit("Impossible de lire le fichier sélectionné.")
                return@launch
            }
            val displayName = AndroidAudioDecoder.queryDisplayName(app, uri)
            val isMidi = displayName.endsWith(".mid", ignoreCase = true) ||
                displayName.endsWith(".midi", ignoreCase = true) ||
                (bytes.size >= 4 && String(bytes, 0, 4, Charsets.US_ASCII) == "MThd")

            if (isMidi) {
                val snap = _uiState.value
                val arr = snap.project.arrangement ?: com.example.arranger.ArrangementState.fromLegacyProject(snap.project)
                val stepsPerBar = arr.stepsPerBar.coerceAtLeast(1)
                val stepsPerBeat = arr.timeSignature.stepsPerBeat.coerceAtLeast(1)
                val startStep = (snap.currentSongBar.coerceAtLeast(0) * stepsPerBar)
                val cleanTitle = displayName.substringBeforeLast('.').ifBlank { "Import MIDI" }

                com.example.arranger.ArrangerImporter.parseMidiForArranger(
                    data = bytes,
                    patternName = cleanTitle,
                    stepsPerBar = stepsPerBar,
                    stepsPerBeat = stepsPerBeat,
                ).onSuccess { parsed ->
                    withContext(Dispatchers.Main) {
                        val addedBlocks = mutableListOf<com.example.arranger.ArrangerBlock>()
                        val newPattern = parsed.drumPattern
                        if (newPattern != null) {
                            addedBlocks.add(
                                com.example.arranger.ArrangerBlock(
                                    id = UUID.randomUUID().toString(),
                                    trackId = com.example.arranger.ArrangerEditor.targetTrackIdForDrop(arr, com.example.arranger.ArrangerTrackType.DRUMS),
                                    startStep = startStep,
                                    lengthSteps = parsed.totalSteps.coerceAtLeast(stepsPerBar),
                                    content = com.example.arranger.ArrangerBlockContent.PatternBlock(
                                        patternId = newPattern.id,
                                        linkGroupId = newPattern.id,
                                    ),
                                ),
                            )
                        }
                        if (parsed.bassNotes.isNotEmpty()) {
                            addedBlocks.add(
                                com.example.arranger.ArrangerBlock(
                                    id = UUID.randomUUID().toString(),
                                    trackId = com.example.arranger.ArrangerEditor.targetTrackIdForDrop(arr, com.example.arranger.ArrangerTrackType.BASS),
                                    startStep = startStep,
                                    lengthSteps = parsed.totalSteps.coerceAtLeast(stepsPerBar),
                                    content = com.example.arranger.ArrangerBlockContent.MidiBlock(
                                        notes = parsed.bassNotes,
                                        targetTrackType = com.example.arranger.ArrangerTrackType.BASS,
                                    ),
                                ),
                            )
                        }
                        if (parsed.synthNotes.isNotEmpty()) {
                            addedBlocks.add(
                                com.example.arranger.ArrangerBlock(
                                    id = UUID.randomUUID().toString(),
                                    trackId = com.example.arranger.ArrangerEditor.targetTrackIdForDrop(arr, com.example.arranger.ArrangerTrackType.SYNTH),
                                    startStep = startStep,
                                    lengthSteps = parsed.totalSteps.coerceAtLeast(stepsPerBar),
                                    content = com.example.arranger.ArrangerBlockContent.MidiBlock(
                                        notes = parsed.synthNotes,
                                        targetTrackType = com.example.arranger.ArrangerTrackType.SYNTH,
                                    ),
                                ),
                            )
                        }
                        if (addedBlocks.isEmpty()) {
                            _messages.tryEmit("Fichier MIDI valide mais aucune note détectée.")
                            return@withContext
                        }
                        val cmd = object : com.example.arranger.ArrangerCommand {
                            override val label: String = "Importer MIDI : $cleanTitle"
                            override fun apply(project: ProjectState): ProjectState {
                                val baseArr = project.arrangement ?: com.example.arranger.ArrangementState.fromLegacyProject(project)
                                val nextPatterns = if (newPattern != null) {
                                    project.patterns + newPattern.copy(orderIndex = project.patterns.size)
                                } else project.patterns
                                return project.copy(
                                    patterns = nextPatterns,
                                    arrangement = baseArr.copy(
                                        blocks = baseArr.blocks + addedBlocks,
                                        updatedAtMs = System.currentTimeMillis(),
                                    ),
                                )
                            }
                        }
                        executeArrangerWithLegacySync(cmd)
                        _uiState.update { it.copy(arrangerSelectedBlockId = addedBlocks.first().id) }
                        _messages.tryEmit(
                            "MIDI « $cleanTitle » importé (${addedBlocks.size} bloc(s), calé sur ${snap.project.bpm} BPM).",
                        )
                    }
                }.onFailure { err ->
                    _messages.tryEmit("Import MIDI impossible : ${err.localizedMessage ?: "format invalide"}")
                }
            } else {
                _uiState.update { it.copy(isLibraryBusy = true) }
                runCatching {
                    val decoded = AndroidAudioDecoder.decodeFromUri(app, uri, sr)
                    val cat = AudioSampleProcessor.guessCategory(decoded.name)
                    val guessedBpm = com.example.arranger.ArrangerImporter.inferBpmFromName(decoded.name)
                    val savedItem = sampleLibrary.saveSamplePcm(
                        name = decoded.name,
                        pcm = decoded.pcmMono,
                        sampleRate = decoded.sampleRate,
                        category = cat,
                        source = SampleSource.LOCAL_IMPORT,
                        license = SampleLicense.USER_OWNED,
                        bpm = guessedBpm,
                    )
                    arrangerSamplePcmCache[savedItem.id] = decoded.pcmMono
                    savedItem
                }.onSuccess { savedItem ->
                    _uiState.update { it.copy(isLibraryBusy = false) }
                    withContext(Dispatchers.Main) {
                        dropSampleOnTimeline(savedItem)
                    }
                }.onFailure { err ->
                    _uiState.update { it.copy(isLibraryBusy = false) }
                    _messages.tryEmit("Import audio impossible : ${err.localizedMessage ?: "WAV/MP3 requis"}")
                }
            }
        }
    }

    fun moveArrangerBlock(blockId: String, targetTrackId: String, rawStep: Float) {
        val ui = _uiState.value
        val arr = ui.project.arrangement ?: com.example.arranger.ArrangementState.fromLegacyProject(ui.project)
        val stepsPerBar = arr.stepsPerBar.coerceAtLeast(1)
        val stepsPerBeat = arr.timeSignature.stepsPerBeat.coerceAtLeast(1)
        val snappedStart = com.example.arranger.ArrangerEditor.snapStep(
            rawStep = rawStep,
            stepsPerBar = stepsPerBar,
            stepsPerBeat = stepsPerBeat,
            snapMode = ui.arrangerSnapMode,
        )
        executeArrangerWithLegacySync(
            com.example.arranger.MoveBlockCommand(blockId, targetTrackId, snappedStart),
        )
        _uiState.update { it.copy(arrangerSelectedBlockId = blockId) }
    }

    fun resizeArrangerBlock(blockId: String, rawLengthSteps: Float) {
        val ui = _uiState.value
        val arr = ui.project.arrangement ?: com.example.arranger.ArrangementState.fromLegacyProject(ui.project)
        val stepsPerBar = arr.stepsPerBar.coerceAtLeast(1)
        val stepsPerBeat = arr.timeSignature.stepsPerBeat.coerceAtLeast(1)
        val snappedLen = com.example.arranger.ArrangerEditor.snapLength(
            rawLength = rawLengthSteps,
            stepsPerBar = stepsPerBar,
            stepsPerBeat = stepsPerBeat,
            snapMode = ui.arrangerSnapMode,
        )
        executeArrangerWithLegacySync(
            com.example.arranger.ResizeBlockCommand(blockId, snappedLen),
        )
    }

    fun copyArrangerBlock(blockId: String) {
        val arr = _uiState.value.project.arrangement
            ?: com.example.arranger.ArrangementState.fromLegacyProject(_uiState.value.project)
        val blk = arr.blocks.firstOrNull { it.id == blockId } ?: return
        _uiState.update { it.copy(arrangerCopiedBlock = blk, arrangerSelectedBlockId = blockId) }
        _messages.tryEmit("Bloc copié dans le presse-papiers de l'Arrangeur.")
    }

    fun pasteArrangerBlock(trackId: String? = null, rawStep: Float? = null) {
        val ui = _uiState.value
        val src = ui.arrangerCopiedBlock ?: return
        val arr = ui.project.arrangement ?: com.example.arranger.ArrangementState.fromLegacyProject(ui.project)
        val stepsPerBar = arr.stepsPerBar.coerceAtLeast(1)
        val stepsPerBeat = arr.timeSignature.stepsPerBeat.coerceAtLeast(1)
        val targetStart = com.example.arranger.ArrangerEditor.snapStep(
            rawStep = rawStep ?: (ui.currentSongBar.coerceAtLeast(0) * stepsPerBar).toFloat(),
            stepsPerBar = stepsPerBar,
            stepsPerBeat = stepsPerBeat,
            snapMode = ui.arrangerSnapMode,
        )
        val newId = UUID.randomUUID().toString()
        executeArrangerWithLegacySync(
            com.example.arranger.PasteBlockCommand(
                sourceBlock = src,
                targetTrackId = trackId ?: src.trackId,
                targetStartStep = targetStart,
                linked = true,
                newBlockId = newId,
            ),
        )
        _uiState.update { it.copy(arrangerSelectedBlockId = newId) }
    }

    fun duplicateArrangerBlock(blockId: String, linked: Boolean = true) {
        val newId = UUID.randomUUID().toString()
        executeArrangerWithLegacySync(
            com.example.arranger.DuplicateBlockCommand(
                blockId = blockId,
                linked = linked,
                newBlockId = newId,
            ),
        )
        _uiState.update { it.copy(arrangerSelectedBlockId = newId) }
    }

    fun splitArrangerBlock(blockId: String, explicitSplitStep: Int? = null) {
        val ui = _uiState.value
        val arr = ui.project.arrangement ?: com.example.arranger.ArrangementState.fromLegacyProject(ui.project)
        val blk = arr.blocks.firstOrNull { it.id == blockId } ?: return
        val stepsPerBar = arr.stepsPerBar.coerceAtLeast(1)
        val playheadStep = ui.currentSongBar.coerceAtLeast(0) * stepsPerBar
        val candidate = explicitSplitStep ?: if (playheadStep > blk.startStep && playheadStep < blk.endStep) {
            playheadStep
        } else {
            blk.startStep + (blk.lengthSteps / 2)
        }
        if (candidate <= blk.startStep || candidate >= blk.endStep) {
            _messages.tryEmit("Bloc trop court pour être coupé.")
            return
        }
        val rightId = UUID.randomUUID().toString()
        executeArrangerWithLegacySync(
            com.example.arranger.SplitBlockCommand(blockId, candidate, rightId),
        )
        _uiState.update { it.copy(arrangerSelectedBlockId = rightId) }
    }

    fun toggleArrangerBlockMute(blockId: String) {
        executeArrangerWithLegacySync(com.example.arranger.ToggleBlockMuteCommand(blockId))
    }

    fun deleteArrangerBlock(blockId: String) {
        executeArrangerWithLegacySync(com.example.arranger.DeleteBlockCommand(blockId))
        _uiState.update {
            if (it.arrangerSelectedBlockId == blockId) it.copy(arrangerSelectedBlockId = null) else it
        }
    }

    fun addArrangerSection(
        name: String,
        type: com.example.arranger.ArrangerSectionType,
        lengthBars: Int = type.defaultBars,
    ) {
        val arr = _uiState.value.project.arrangement
            ?: com.example.arranger.ArrangementState.fromLegacyProject(_uiState.value.project)
        val endBar = arr.sections.maxOfOrNull { it.endBar } ?: 0
        val cleanName = name.trim().ifBlank { type.label }
        val section = com.example.arranger.ArrangerSection(
            id = UUID.randomUUID().toString(),
            name = cleanName,
            type = type,
            startBar = endBar,
            lengthBars = lengthBars.coerceIn(1, 64),
        )
        executeArrangerWithLegacySync(com.example.arranger.AddSectionCommand(section))
    }

    fun renameArrangerSection(
        sectionId: String,
        newName: String,
        newType: com.example.arranger.ArrangerSectionType,
    ) {
        executeArrangerWithLegacySync(com.example.arranger.RenameSectionCommand(sectionId, newName, newType))
    }

    fun duplicateArrangerSection(sectionId: String) {
        executeArrangerWithLegacySync(com.example.arranger.DuplicateSectionWithContentCommand(sectionId))
    }

    fun deleteArrangerSection(sectionId: String) {
        val arr = _uiState.value.project.arrangement
            ?: com.example.arranger.ArrangementState.fromLegacyProject(_uiState.value.project)
        if (arr.sections.size <= 1) {
            _messages.tryEmit("Au moins une section doit rester dans l'arrangement.")
            return
        }
        executeArrangerWithLegacySync(com.example.arranger.DeleteSectionWithContentCommand(sectionId))
    }

    fun moveArrangerSection(sectionId: String, targetIndex: Int) {
        executeArrangerWithLegacySync(com.example.arranger.MoveSectionWithContentCommand(sectionId, targetIndex))
    }

    fun insertArrangerBars(atBar: Int, countBars: Int) {
        if (countBars <= 0) return
        executeArrangerWithLegacySync(com.example.arranger.InsertBarsCommand(atBar.coerceAtLeast(0), countBars))
        _messages.tryEmit("$countBars mesure(s) insérée(s) à la mesure ${atBar + 1}.")
    }

    fun doubleArrangerSection(sectionId: String) {
        executeArrangerWithLegacySync(com.example.arranger.DoubleSectionCommand(sectionId))
    }

    fun setArrangerSectionLengthBars(sectionId: String, targetBars: Int) {
        executeArrangerWithLegacySync(com.example.arranger.SetSectionLengthBarsCommand(sectionId, targetBars))
    }

    fun onTapArrangerBlock(blockId: String) {
        val arr = _uiState.value.project.arrangement
            ?: com.example.arranger.ArrangementState.fromLegacyProject(_uiState.value.project)
        _uiState.update { it.copy(arrangerSelectedBlockId = blockId) }
        val blk = arr.blocks.firstOrNull { it.id == blockId } ?: return
        if (blk.content is com.example.arranger.ArrangerBlockContent.PatternBlock &&
            com.example.arranger.ArrangerEditor.isLinkedCopy(arr, blockId)
        ) {
            _uiState.update { it.copy(pendingLinkedBlockChoiceId = blockId) }
        } else {
            openArrangerBlockInStudio(blockId, editAllCopies = true)
        }
    }

    fun openArrangerBlockInStudio(blockId: String, editAllCopies: Boolean) {
        _uiState.update { it.copy(pendingLinkedBlockChoiceId = null, arrangerSelectedBlockId = blockId) }
        val proj = _uiState.value.project
        val arr = proj.arrangement ?: com.example.arranger.ArrangementState.fromLegacyProject(proj)
        val blk = arr.blocks.firstOrNull { it.id == blockId } ?: return
        val trkType = arr.tracks.firstOrNull { it.id == blk.trackId }?.type
            ?: com.example.arranger.ArrangerTrackType.DRUMS

        if (!editAllCopies && blk.content is com.example.arranger.ArrangerBlockContent.PatternBlock) {
            executeArrangerWithLegacySync(com.example.arranger.MakeBlockUniqueCommand(blockId))
            _messages.tryEmit("Copie rendue unique — les autres occurrences restent inchangées.")
        } else if (blk.content is com.example.arranger.ArrangerBlockContent.PatternBlock) {
            val patId = blk.content.patternId
            if (proj.patterns.any { it.id == patId } && proj.activePatternId != patId) {
                selectPattern(patId)
            }
        }

        val targetDest = when {
            blk.content is com.example.arranger.ArrangerBlockContent.AudioBlock -> StudioDestination.LIBRARY
            trkType == com.example.arranger.ArrangerTrackType.DRUMS -> StudioDestination.SEQUENCER
            trkType == com.example.arranger.ArrangerTrackType.BASS -> StudioDestination.BASS
            trkType == com.example.arranger.ArrangerTrackType.SYNTH -> StudioDestination.SYNTH
            trkType == com.example.arranger.ArrangerTrackType.FX -> StudioDestination.MIXER_FX
            else -> StudioDestination.LIBRARY
        }
        navigate(targetDest)
    }

    // ---- LOT 4 : Construire vite (Templates, Boucle -> Morceau, Transitions, Automation, IA) ----

    fun applyArrangerTemplate(templateId: com.example.arranger.SongStructureTemplateId, updateBpm: Boolean = false) {
        val template = com.example.arranger.ArrangerStructureTemplates.getTemplate(templateId)
        executeArrangerWithLegacySync(com.example.arranger.ApplyStructureTemplateCommand(template, updateBpm))
        refreshArrangerTransitions()
        _messages.tryEmit("Structure « ${template.id.label} » appliquée.")
    }

    fun requestLoopToSongPlan() {
        val proposal = com.example.arranger.LoopToSongPlanner.planFromCurrentLoop(_uiState.value.project)
        _uiState.update { it.copy(pendingLoopToSongProposal = proposal) }
    }

    fun confirmLoopToSongPlan() {
        val proposal = _uiState.value.pendingLoopToSongProposal ?: return
        executeArrangerWithLegacySync(proposal.command)
        _uiState.update { it.copy(pendingLoopToSongProposal = null) }
        refreshArrangerTransitions()
        _messages.tryEmit("Morceau complet généré avec succès !")
    }

    fun dismissLoopToSongPlan() {
        _uiState.update { it.copy(pendingLoopToSongProposal = null) }
    }

    fun refreshArrangerTransitions() {
        val suggestions = com.example.arranger.ArrangerTransitions.analyzeSuggestions(_uiState.value.project)
        _uiState.update { it.copy(arrangerTransitions = suggestions) }
    }

    fun toggleArrangerTransitionsPanel() {
        val next = !_uiState.value.showArrangerTransitionsPanel
        if (next) refreshArrangerTransitions()
        _uiState.update { it.copy(showArrangerTransitionsPanel = next) }
    }

    fun applyArrangerTransition(suggestionId: String) {
        val suggestion = _uiState.value.arrangerTransitions.firstOrNull { it.id == suggestionId } ?: return
        executeArrangerWithLegacySync(suggestion.command)
        refreshArrangerTransitions()
        _messages.tryEmit("Transition « ${suggestion.title} » ajoutée.")
    }

    fun applyAllArrangerTransitions() {
        val unapplied = _uiState.value.arrangerTransitions.filterNot { it.isApplied }
        if (unapplied.isEmpty()) return
        unapplied.forEach { executeArrangerWithLegacySync(it.command) }
        refreshArrangerTransitions()
        _messages.tryEmit("${unapplied.size} transition(s) ajoutée(s).")
    }

    fun toggleArrangerAutomationMode() {
        _uiState.update { it.copy(arrangerAutomationMode = !it.arrangerAutomationMode) }
    }

    fun setArrangerActiveAutomationTarget(target: com.example.arranger.ArrangerAutomationTarget) {
        _uiState.update { it.copy(arrangerActiveAutomationTarget = target) }
    }

    fun setArrangerActiveAutomationTrackId(trackId: String?) {
        _uiState.update { it.copy(arrangerActiveAutomationTrackId = trackId) }
    }

    fun commitArrangerAutomationStroke(
        trackId: String,
        target: com.example.arranger.ArrangerAutomationTarget,
        rawPoints: List<com.example.arranger.AutomationPoint>,
    ) {
        if (rawPoints.isEmpty()) return
        val downsampled = com.example.arranger.ArrangerAutomation.downsamplePoints(rawPoints, minStepDistance = 1)
        executeArrangerWithLegacySync(
            com.example.arranger.SetAutomationPointsCommand(trackId, target, downsampled),
        )
    }

    fun clearArrangerAutomationLane(laneId: String) {
        executeArrangerWithLegacySync(com.example.arranger.ClearAutomationLaneCommand(laneId))
    }

    fun setAiArrangementQueryText(text: String) {
        _uiState.update { it.copy(aiArrangementQueryText = text) }
    }

    fun openAiArrangementDialog() {
        _uiState.update { it.copy(showAiArrangementDialog = true, pendingAiArrangementProposal = null) }
    }

    fun dismissAiArrangementDialog() {
        _uiState.update { it.copy(showAiArrangementDialog = false, pendingAiArrangementProposal = null) }
    }

    fun planAiArrangementCommand(queryText: String? = null) {
        val q = queryText ?: _uiState.value.aiArrangementQueryText
        if (q.isBlank()) return
        val proposal = com.example.arranger.ArrangerAiPlanner.planCommand(_uiState.value.project, q)
        _uiState.update { it.copy(pendingAiArrangementProposal = proposal) }
    }

    fun confirmAiArrangementProposal() {
        val proposal = _uiState.value.pendingAiArrangementProposal ?: return
        executeArrangerWithLegacySync(proposal.command)
        _uiState.update { it.copy(pendingAiArrangementProposal = null, showAiArrangementDialog = false, aiArrangementQueryText = "") }
        refreshArrangerTransitions()
        _messages.tryEmit("Commande IA appliquée : ${proposal.summary}")
    }

    // ---- LOT 5 : Mixer par piste, mute par section, versions (A/B) & export unifié ----

    fun toggleArrangerMixerPanel() {
        _uiState.update { it.copy(showArrangerMixerPanel = !it.showArrangerMixerPanel) }
    }

    fun openArrangerExportDialog() {
        _uiState.update { it.copy(showArrangerExportDialog = true) }
    }

    fun dismissArrangerExportDialog() {
        _uiState.update { it.copy(showArrangerExportDialog = false) }
    }

    fun updateArrangerTrackMix(
        trackId: String,
        label: String = "Mix piste",
        transform: (com.example.arranger.ArrangerTrack) -> com.example.arranger.ArrangerTrack,
    ) {
        executeArrangerWithLegacySync(
            com.example.arranger.UpdateTrackMixCommand(trackId, label, transform),
        )
    }

    fun toggleArrangerTrackSolo(trackId: String) {
        executeArrangerWithLegacySync(com.example.arranger.ToggleTrackSoloCommand(trackId))
    }

    fun toggleArrangerSectionTrackMute(sectionId: String, trackId: String) {
        executeArrangerWithLegacySync(
            com.example.arranger.ToggleSectionTrackMuteCommand(sectionId, trackId),
        )
    }

    fun resetArrangerMixer() {
        executeArrangerWithLegacySync(com.example.arranger.ResetArrangerMixerCommand())
        _messages.tryEmit("Mixeur de l'Arrangeur réinitialisé.")
    }

    fun createArrangerVersion(customLabel: String? = null, cloneCurrent: Boolean = true) {
        executeArrangerWithLegacySync(
            com.example.arranger.CreateVersionCommand(customLabel = customLabel, cloneCurrent = cloneCurrent),
        )
        val arr = _uiState.value.project.effectiveArrangement()
        val activeLabel = arr.versionSnapshots.firstOrNull { it.id == arr.activeVersionId }?.label ?: "Nouvelle version"
        _messages.tryEmit("« $activeLabel » créée pour comparaison.")
    }

    fun switchArrangerVersion(versionId: String) {
        executeArrangerWithLegacySync(com.example.arranger.SwitchVersionCommand(versionId))
        val arr = _uiState.value.project.effectiveArrangement()
        val activeLabel = arr.versionSnapshots.firstOrNull { it.id == arr.activeVersionId }?.label ?: "Version"
        _messages.tryEmit("Version active : $activeLabel")
    }

    fun renameArrangerVersion(versionId: String, newLabel: String) {
        executeArrangerWithLegacySync(com.example.arranger.RenameVersionCommand(versionId, newLabel))
    }

    fun deleteArrangerVersion(versionId: String) {
        val arr = _uiState.value.project.effectiveArrangement()
        if (arr.versionSnapshots.size <= 1) {
            _messages.tryEmit("Au moins une version doit rester active.")
            return
        }
        executeArrangerWithLegacySync(com.example.arranger.DeleteVersionCommand(versionId))
    }

    fun restoreRecoveryCheckpoint() {
        val candidate = _uiState.value.recoveryCandidate ?: return
        viewModelScope.launch {
            val decoded = ProjectJsonCodec.decode(candidate.projectJson).getOrNull()
            if (decoded == null) {
                withContext(Dispatchers.IO) { recoveryStore.clearCheckpoint() }
                _uiState.update { it.copy(recoveryCandidate = null) }
                _messages.tryEmit("Instantané de récupération illisible.")
                return@launch
            }
            val restored = if (candidate.projectId.isNotBlank()) decoded.copy(id = candidate.projectId) else decoded
            synchronized(projectLock) {
                undoRedo.clear()
                syncUndoStateLocked(restored)
            }
            applyProjectToEngine(restored, reloadKit = true)
            restoreCustomPadSamplesFromLibrary(restored.pads)
            withContext(Dispatchers.IO) {
                repository.saveProject(restored)
                recoveryStore.clearCheckpoint()
            }
            _uiState.update {
                it.copy(
                    recoveryCandidate = null,
                    lastAutoSaveMs = System.currentTimeMillis(),
                )
            }
            _messages.tryEmit("Session « ${restored.name} » restaurée après arrêt.")
        }
    }

    fun dismissRecoveryCheckpoint() {
        viewModelScope.launch(Dispatchers.IO) {
            recoveryStore.clearCheckpoint()
        }
        _uiState.update { it.copy(recoveryCandidate = null) }
    }

    fun jumpToSongEntry(index: Int) {
        val proj = _uiState.value.project
        val sorted = proj.songChain.sortedBy { it.orderIndex }
        if (sorted.isEmpty()) return
        val safeIdx = index.coerceIn(0, sorted.lastIndex)
        val entry = sorted[safeIdx]
        val arr = proj.arrangement ?: com.example.arranger.ArrangementState.fromLegacyProject(proj)
        val targetBar = arr.sections.sortedBy { it.startBar }.getOrNull(safeIdx)?.startBar ?: 0
        songRepeatCounter = 0
        _uiState.update { it.copy(lastSongIndex = safeIdx, currentSongBar = targetBar) }
        val targetPatId = if (proj.patterns.any { it.id == entry.patternId }) entry.patternId else proj.activePatternId
        commitProjectChange("Section ${safeIdx + 1}", recordUndo = false) { p ->
            p.copy(songMode = true, activePatternId = targetPatId, arrangement = arr)
        }
        val targetSample = com.example.arranger.ArrangerClock.sampleIndexForBar(
            barIndex = targetBar.toLong(),
            sampleRate = audioEngine.currentSampleRate,
            bpm = proj.bpm,
            timeSignature = arr.timeSignature,
        )
        audioEngine.seekToSongSample(targetSample)
        if (!audioStats.value.isPlaying) {
            audioEngine.setPlaying(true, withCountIn = false)
        }
    }

    fun clearSongChain() {
        songRepeatCounter = 0
        _uiState.update { it.copy(lastSongIndex = 0, currentSongBar = 0) }
        commitProjectChange("Chaîne Morceau vidée") { p ->
            withLegacyChainSynced(p.copy(songChain = emptyList(), songMode = false))
        }
    }

    fun toggleTrackAiLock(lock: TrackAiLock) {
        val current = _uiState.value.aiLockedTracks
        val next = if (lock in current) current - lock else current + lock
        _uiState.update { it.copy(aiLockedTracks = next) }
        viewModelScope.launch {
            settingsStore.setAiLockedTracks(TrackAiLock.encodeSet(next))
        }
        val stateLabel = if (lock in next) "verrouillée en Manuel (protégée de l'IA)" else "déverrouillée en Auto"
        _messages.tryEmit("${lock.label} $stateLabel.")
    }

    // ---- Projets ----

    fun createNewProject(name: String, kit: DrumKitType) {
        viewModelScope.launch {
            val blank = repository.createBlankProject(name, kit)
            repository.saveProject(blank)
            settingsStore.setLastProjectId(blank.id)
            audioEngine.clearAllCustomPadSamples()
            synchronized(projectLock) {
                undoRedo.clear()
                syncUndoStateLocked(blank)
            }
            _uiState.update { it.copy(pendingAiPlan = null, lastAppliedAiPlan = null, activeStyleId = null) }
            applyProjectToEngine(blank, reloadKit = true)
            _messages.tryEmit("Projet « ${blank.name} » créé")
        }
    }

    fun loadProject(projectId: String) {
        viewModelScope.launch {
            val loaded = repository.loadProject(projectId) ?: return@launch
            settingsStore.setLastProjectId(loaded.id)
            audioEngine.clearAllCustomPadSamples()
            synchronized(projectLock) {
                undoRedo.clear()
                syncUndoStateLocked(loaded)
            }
            _uiState.update { it.copy(pendingAiPlan = null, lastAppliedAiPlan = null, audioBpmWarnings = emptyList(), arrangerSelectedBlockId = null) }
            preloadArrangerAudioSamples(loaded)
            applyProjectToEngine(loaded, reloadKit = true)
            restoreCustomPadSamplesFromLibrary(loaded.pads)
            _messages.tryEmit("Projet « ${loaded.name} » chargé")
        }
    }

    fun renameCurrentProject(newName: String) {
        val trimmed = newName.trim().ifEmpty { return }
        commitProjectChange("Projet renommé", recordUndo = false) { it.copy(name = trimmed) }
    }

    fun deleteProject(projectId: String) {
        viewModelScope.launch {
            if (_uiState.value.projects.size <= 1) {
                _messages.tryEmit("Au moins un projet local doit rester.")
                return@launch
            }
            repository.deleteProject(projectId)
            if (_uiState.value.project.id == projectId) {
                val fallback = _uiState.value.projects.firstOrNull { it.id != projectId }
                if (fallback != null) loadProject(fallback.id)
            }
        }
    }

    // ---- Réglages Phase 1 / Diagnostic ----

    fun setBufferFrames(frames: Int) {
        val snapped = com.example.audio.AudioTrackEngine.snapBufferFrames(frames)
        if (_uiState.value.settings.bufferFrames == snapped) return
        _uiState.update { it.copy(settings = it.settings.copy(bufferFrames = snapped)) }
        audioEngine.setBufferFrames(snapped)
        viewModelScope.launch {
            settingsStore.setBufferFrames(snapped)
        }
    }

    fun setLowLatencyMode(enabled: Boolean) {
        viewModelScope.launch {
            settingsStore.setLowLatency(enabled)
            audioEngine.setLowLatencyMode(enabled)
        }
    }

    fun setAutoAudioAdapt(enabled: Boolean) {
        viewModelScope.launch {
            settingsStore.setAutoAudioAdapt(enabled)
            audioEngine.setAutoAdaptEnabled(enabled)
            _messages.tryEmit(
                if (enabled) "Adaptation audio automatique activée."
                else "Adaptation audio automatique désactivée.",
            )
        }
    }

    fun setAudioTierPref(tierId: String) {
        viewModelScope.launch {
            settingsStore.setAudioTierPref(tierId)
            audioEngine.setPerformanceTierPref(tierId)
            _uiState.update { it.copy(settings = it.settings.copy(audioTierPref = tierId)) }
            val label = when (tierId) {
                "eco_2gb" -> "Éco 2 Go (16 voix, PCM 16 sûr)"
                "balanced" -> "Équilibré (24 voix)"
                "high" -> "Haute perf (32 voix)"
                else -> "Auto (détection appareil)"
            }
            _messages.tryEmit("Profil moteur : $label")
        }
    }

    fun setAudioFormatPref(formatId: String) {
        viewModelScope.launch {
            settingsStore.setAudioFormatPref(formatId)
            audioEngine.setAudioFormatPref(formatId)
            _uiState.update { it.copy(settings = it.settings.copy(audioFormatPref = formatId)) }
            val label = when (formatId) {
                "pcm16" -> "PCM 16 bits ditherisé (recommandé 2 Go)"
                "float32" -> "PCM Float 32"
                else -> "Auto"
            }
            _messages.tryEmit("Format audio : $label")
        }
    }

    fun buildAudioDebugReport(): String {
        val st = audioStats.value
        val s = _uiState.value.settings
        return buildString {
            appendLine("=== PulseForge Audio Diagnostic ===")
            appendLine("Tier actif : ${st.performanceTierLabel} (pref=${s.audioTierPref}, eco=${st.isEcoMode})")
            appendLine("Format : ${st.activeFormatLabel} (pref=${s.audioFormatPref})")
            appendLine("Route : ${st.outputRouteLabel}")
            appendLine("SR / Buffer / Burst : ${st.sampleRate} Hz / ${st.bufferFrames} fr / ${st.nativeBurstFrames} fr (${st.activeBurstMultiplier}x)")
            appendLine("Latence est. : ${"%.1f".format(st.estimatedLatencyMs)} ms")
            appendLine("Charge DSP : ${"%.1f".format(st.cpuLoadPercent)}%")
            appendLine("Voix : ${st.activeVoices} / ${st.maxVoices}")
            appendLine("Underruns : ${st.underrunCount} (autoGrow=${st.autoBufferGrowCount}, autoAdapt=${st.autoAdaptationCount})")
            appendLine("CLIP : ${st.isClipping} · Focus : ${st.hasAudioFocus}")
            appendLine("RAM App : ${st.usedMemoryMb} / ${st.maxMemoryMb} Mo · FX RAM : ${st.fxBufferKb} Ko")
            if (st.lastAdaptationReason.isNotBlank()) {
                appendLine("Dernière adaptation : ${st.lastAdaptationReason}")
            }
        }
    }

    fun runAutoAudioDetection(applyResult: Boolean = true) {
        if (_uiState.value.isAnalyzingAudio) return
        _uiState.update { it.copy(isAnalyzingAudio = true) }
        viewModelScope.launch {
            try {
                val profile = withContext(Dispatchers.Default) {
                    DeviceAudioProfiler.detectAndRecommend(app, withBenchmark = true)
                }
                if (applyResult) {
                    val curCal = _uiState.value.settings.calibrationMs
                    val targetCal = if (profile.recommendedCalibrationMs > 0) profile.recommendedCalibrationMs else curCal
                    runCatching {
                        settingsStore.saveAutoSetupProfile(
                            bufferFrames = profile.bufferFrames,
                            lowLatencyMode = profile.lowLatencyMode,
                            burstMultiplier = profile.burstMultiplier,
                            profileLabel = profile.tier.label,
                        )
                        if (targetCal != curCal) {
                            settingsStore.setCalibrationMs(targetCal)
                        }
                    }
                    audioEngine.clearClipIndicator()
                    audioEngine.resetUnderrunCounter()
                    audioEngine.setPerformanceTierPref(profile.performanceTier.id)
                    if (profile.preferPcm16Fallback) {
                        audioEngine.setAudioFormatPref("pcm16")
                    }
                    audioEngine.applyAudioProfile(
                        bufferFrames = profile.bufferFrames,
                        lowLatency = profile.lowLatencyMode,
                        burstMultiplier = profile.burstMultiplier,
                    )
                    _uiState.update {
                        it.copy(
                            isAnalyzingAudio = false,
                            recommendedAudioProfile = profile,
                            settings = it.settings.copy(
                                bufferFrames = profile.bufferFrames,
                                lowLatencyMode = profile.lowLatencyMode,
                                audioBurstMultiplier = profile.burstMultiplier,
                                autoSetupApplied = true,
                                autoSetupProfileLabel = profile.tier.label,
                                calibrationMs = targetCal,
                                audioTierPref = profile.performanceTier.id,
                                audioFormatPref = if (profile.preferPcm16Fallback) "pcm16" else it.settings.audioFormatPref,
                            ),
                        )
                    }
                    _messages.tryEmit("Optimisé pour ce téléphone : ${profile.tier.label} (${profile.bufferFrames} fr, ${profile.burstMultiplier}× bloc).")
                } else {
                    _uiState.update {
                        it.copy(
                            isAnalyzingAudio = false,
                            recommendedAudioProfile = profile,
                        )
                    }
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (err: Throwable) {
                AppErrorLog.error("Audio", "Échec de l'analyse audio automatique", err)
                _uiState.update { it.copy(isAnalyzingAudio = false) }
                _messages.tryEmit("Impossible de terminer l'analyse audio sur cet appareil.")
            }
        }
    }

    fun setHapticsEnabled(enabled: Boolean) {
        viewModelScope.launch { settingsStore.setHaptics(enabled) }
    }

    fun setVelocityCurve(curve: VelocityCurve) {
        viewModelScope.launch { settingsStore.setVelocityCurve(curve) }
    }

    fun setCalibrationMs(ms: Int) {
        viewModelScope.launch { settingsStore.setCalibrationMs(ms) }
    }

    fun setQuantizePercent(pct: Int) {
        viewModelScope.launch { settingsStore.setQuantizePercent(pct) }
    }

    fun resetUnderruns() {
        audioEngine.resetUnderrunCounter()
    }

    fun exactStepPosition(): Double = audioEngine.exactStepPosition()

    fun setTestSineEnabled(enabled: Boolean) {
        audioEngine.setTestSineEnabled(enabled)
    }

    fun setShowGuide(show: Boolean) {
        _uiState.update { it.copy(showGuideDialog = show) }
    }

    fun dismissOnboardingBanner() {
        viewModelScope.launch { settingsStore.setOnboardingDismissed(true) }
    }

    fun onAppForeground() {
        runCatching { audioEngine.resumeForLifecycle() }
    }

    fun onAppBackground() {
        // Sauvegarde immédiate lors du passage en arrière-plan
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { repository.saveProject(_uiState.value.project) }
                .onFailure { AppErrorLog.warn("Persistance", "Échec sauvegarde arrière-plan", it.message.orEmpty()) }
        }
    }

    fun onAppStop(isChangingConfigurations: Boolean) {
        onAppBackground()
        if (!isChangingConfigurations) {
            if (micRecorder.isRecording.value) {
                runCatching { micRecorder.stopAndGetPcm() }
                _messages.tryEmit("Enregistrement micro arrêté suite à la mise en arrière-plan.")
            }
            if (_isPlayingFlow.value) {
                _isPlayingFlow.value = false
            }
            runCatching { audioEngine.pauseForLifecycle() }
                .onFailure { AppErrorLog.warn("Audio", "Pause cycle de vie", it.message.orEmpty()) }
        }
    }

    // ---- Phase 2 : Basse monophonique ----

    fun selectBassPreset(preset: BassPreset) {
        val bp = _uiState.value.project.bassParams
        val next = preset.params(bp.rootNote, bp.scale)
        commitProjectChange("Preset basse : ${preset.label}") { it.copy(bassParams = next) }
    }

    fun updateBassParams(recordUndo: Boolean = false, transform: (BassParams) -> BassParams) {
        commitProjectChange("Réglage basse", recordUndo = recordUndo) {
            it.copy(bassParams = transform(it.bassParams))
        }
    }

    fun setBassPatternLength(length: Int) {
        val safe = length.coerceIn(MIN_STEPS, MAX_STEPS)
        commitProjectChange("Basse : $safe pas") { proj ->
            proj.copy(bassPattern = proj.bassPattern.resizedWithTile(safe))
        }
    }

    fun toggleBassStep(stepIndex: Int) {
        commitProjectChange("Basse : pas ${stepIndex + 1}") { proj ->
            val bp = proj.bassPattern
            val steps = bp.steps.map { s ->
                if (s.index == stepIndex) s.copy(active = !s.active) else s
            }
            proj.copy(bassPattern = bp.copy(steps = steps))
        }
    }

    fun updateBassStep(step: BassStep) {
        commitProjectChange("Basse : note pas ${step.index + 1}") { proj ->
            val bp = proj.bassPattern
            val steps = bp.steps.map { s -> if (s.index == step.index) step else s }
            proj.copy(bassPattern = bp.copy(steps = steps))
        }
    }

    fun bassNoteOn(midiNote: Int, centsOffset: Float = 0f, accent: Boolean = false, slide: Boolean = false) {
        val params = _uiState.value.project.bassParams
        val (m, c) = if (params.scaleLock) {
            MusicTheory.quantizeMidiToScale(midiNote, params.rootNote, params.scale)
        } else {
            midiNote to centsOffset
        }
        audioEngine.bassNoteOn(m, c, if (accent) 1f else 0.85f, accent, slide)
    }

    fun bassNoteOff() {
        audioEngine.bassNoteOff()
    }

    fun bassFollowDrums() {
        val proj = _uiState.value.project
        val drumPat = proj.activePattern ?: return
        val kickTrack = drumPat.track(0)
        val bp = proj.bassParams
        val rootMidi = 36 + bp.rootNote
        val (fifthMidi, fifthCents) = MusicTheory.scaleDegreeToMidiCents(bp.rootNote, bp.scale, 2, 4)
        val (thirdMidi, thirdCents) = MusicTheory.scaleDegreeToMidiCents(bp.rootNote, bp.scale, 2, 2)
        val newSteps = MutableList(MAX_STEPS) { idx ->
            val kickOn = idx < kickTrack.safeLength && kickTrack.stepAt(idx).active
            if (kickOn) {
                val (m, c) = when (idx % 16) {
                    0, 8 -> rootMidi to 0f
                    6, 14 -> fifthMidi to fifthCents
                    else -> thirdMidi to thirdCents
                }
                BassStep(
                    index = idx,
                    active = true,
                    midiNote = m,
                    centsOffset = c,
                    velocity = if (idx % 8 == 0) 0.96f else 0.80f,
                    accent = idx % 8 == 0,
                    slide = idx % 6 == 0 && idx > 0,
                    gateSteps = 0.9f,
                )
            } else {
                BassStep(index = idx)
            }
        }
        commitProjectChange("Basse : suit la batterie") {
            it.copy(bassPattern = BassPattern(drumPat.safeLength, newSteps))
        }
        _messages.tryEmit("Ligne de basse calée sur le Kick")
    }

    fun bassFollowChords() {
        val proj = _uiState.value.project
        val sPat = proj.synthPattern
        val bp = proj.bassParams
        val newSteps = MutableList(MAX_STEPS) { idx ->
            val ss = sPat.stepAt(idx)
            if (ss.active) {
                val (m, c) = MusicTheory.scaleDegreeToMidiCents(bp.rootNote, bp.scale, 2, ss.chordDegree)
                BassStep(
                    index = idx,
                    active = true,
                    midiNote = m,
                    centsOffset = c,
                    velocity = 0.9f,
                    accent = true,
                    slide = false,
                    gateSteps = ss.gateSteps.coerceIn(0.8f, 4f),
                )
            } else {
                BassStep(index = idx)
            }
        }
        commitProjectChange("Basse : suit les accords") {
            it.copy(bassPattern = BassPattern(sPat.safeLength, newSteps))
        }
        _messages.tryEmit("Ligne de basse alignée sur les accords du synthé")
    }

    // ---- Phase 2 : Synthé polyphonique 8 voix ----

    fun selectSynthPreset(preset: SynthPreset) {
        val sp = _uiState.value.project.synthParams
        val next = preset.params(sp.rootNote, sp.scale)
        commitProjectChange("Preset synthé : ${preset.label}") { it.copy(synthParams = next) }
    }

    fun updateSynthParams(recordUndo: Boolean = false, transform: (SynthParams) -> SynthParams) {
        commitProjectChange("Réglage synthé", recordUndo = recordUndo) {
            it.copy(synthParams = transform(it.synthParams))
        }
    }

    fun updateSynthModSlot(index: Int, slot: ModSlot) {
        updateSynthParams(recordUndo = true) { sp ->
            val updated = sp.modSlots.toMutableList()
            while (updated.size < 3) updated.add(ModSlot())
            updated[index] = slot
            sp.copy(modSlots = updated)
        }
    }

    fun setSynthPatternLength(length: Int) {
        val safe = length.coerceIn(MIN_STEPS, MAX_STEPS)
        commitProjectChange("Synthé : $safe pas") { proj ->
            proj.copy(synthPattern = proj.synthPattern.resizedWithTile(safe))
        }
    }

    fun toggleSynthStep(stepIndex: Int) {
        commitProjectChange("Synthé : pas ${stepIndex + 1}") { proj ->
            val sp = proj.synthPattern
            val steps = sp.steps.map { s ->
                if (s.index == stepIndex) s.copy(active = !s.active) else s
            }
            proj.copy(synthPattern = sp.copy(steps = steps))
        }
    }

    fun setSynthStepDegree(stepIndex: Int, degree: Int) {
        commitProjectChange("Synthé : accord pas ${stepIndex + 1}") { proj ->
            val sp = proj.synthPattern
            val steps = sp.steps.map { s ->
                if (s.index == stepIndex) s.copy(active = true, chordDegree = degree) else s
            }
            proj.copy(synthPattern = sp.copy(steps = steps))
        }
    }

    fun applySynthChordProgression(progression: com.example.instruments.SynthChordProgression) {
        commitProjectChange("Synthé : progression ${progression.label}") { proj ->
            val updated = progression.toPattern(proj.synthPattern.safeLength)
            proj.copy(synthPattern = updated)
        }
        val sp = _uiState.value.project.synthParams
        val rootName = MusicTheory.ROOT_NAMES[Math.floorMod(sp.rootNote, 12)]
        _messages.tryEmit("Progression ${progression.label} (${progression.romanSummary}) · $rootName ${sp.scale.label}")
    }

    fun synthNoteOn(midiNote: Int, centsOffset: Float = 0f, velocity: Float = 0.8f) {
        audioEngine.synthNoteOn(midiNote, centsOffset, velocity)
    }

    fun synthNoteOff(midiNote: Int) {
        audioEngine.synthNoteOff(midiNote)
    }

    fun synthPlayChord(degree: Int, includeSeventh: Boolean = false) {
        val sp = _uiState.value.project.synthParams
        val chord = MusicTheory.buildChord(sp.rootNote, sp.scale, 3, degree, includeSeventh)
        chord.forEach { (m, c) -> audioEngine.synthNoteOn(m, c, 0.78f) }
    }

    fun synthReleaseChord(degree: Int, includeSeventh: Boolean = false) {
        val sp = _uiState.value.project.synthParams
        val chord = MusicTheory.buildChord(sp.rootNote, sp.scale, 3, degree, includeSeventh)
        chord.forEach { (m, _) -> audioEngine.synthNoteOff(m) }
    }

    fun synthReleaseAll() {
        audioEngine.synthReleaseAll()
    }

    // ---- Phase 2 : Mixeur, 14 Effets, 8 Macros & Automation ----

    fun updateMixerChannel(bus: MixerBus, transform: (MixerChannel) -> MixerChannel) {
        commitProjectChange("Mixeur : ${bus.label}", recordUndo = false) { proj ->
            val updated = proj.mixerChannels.map { if (it.bus == bus) transform(it) else it }
            val masterVol = updated.firstOrNull { it.bus == MixerBus.MASTER }?.volume ?: proj.masterGain
            proj.copy(mixerChannels = updated, masterGain = masterVol)
        }
    }

    fun updateFxSlot(bus: MixerBus, slotIndex: Int, transform: (FxSlot) -> FxSlot) {
        commitProjectChange("FX ${bus.label}", recordUndo = false) { proj ->
            val currentList = proj.fxRack[bus].orEmpty()
            val updatedList = currentList.mapIndexed { i, sl -> if (i == slotIndex) transform(sl) else sl }
            val newRack = proj.fxRack.toMutableMap()
            newRack[bus] = updatedList
            proj.copy(fxRack = newRack)
        }
    }

    fun changeFxType(bus: MixerBus, slotIndex: Int, type: FxType) {
        updateFxSlot(bus, slotIndex) {
            it.copy(
                type = type,
                p1 = type.defaultP1,
                p2 = type.defaultP2,
                presetIndex = 0,
                bypass = false,
            )
        }
    }

    fun moveFxSlot(bus: MixerBus, slotIndex: Int, delta: Int) {
        val currentList = _uiState.value.project.fxRack[bus].orEmpty()
        val target = slotIndex + delta
        if (target !in currentList.indices) return
        commitProjectChange("Ordre FX ${bus.label}") { proj ->
            val list = proj.fxRack[bus].orEmpty().toMutableList()
            val item = list.removeAt(slotIndex)
            list.add(target, item)
            val newRack = proj.fxRack.toMutableMap()
            newRack[bus] = list
            proj.copy(fxRack = newRack)
        }
    }

    fun toggleAutomationRecording() {
        val next = !_uiState.value.isAutomationRecording
        _uiState.update { it.copy(isAutomationRecording = next) }
        if (next) _messages.tryEmit("Enregistrement automation actif : tournez une macro en lecture.")
    }

    fun setMacroTarget(index: Int, paramId: String, label: String) {
        commitProjectChange("Assignation Macro ${index + 1}") { proj ->
            proj.copy(
                macros = proj.macros.map { m ->
                    if (m.index == index) m.copy(targetParamId = paramId, label = label) else m
                },
            )
        }
    }

    fun setMacroValue(index: Int, normValue: Float) {
        val safe = normValue.coerceIn(0f, 1f)
        val state = _uiState.value
        val macro = state.project.macros.firstOrNull { it.index == index } ?: return
        val targetId = macro.targetParamId
        val statsNow = audioStats.value

        commitProjectChange("Macro ${macro.label}", recordUndo = false) { proj ->
            val withMacro = proj.copy(
                macros = proj.macros.map { m -> if (m.index == index) m.copy(value = safe) else m },
            )
            val withTarget = if (targetId.isNotBlank()) {
                ParameterRegistry.applyNormalizedToProject(withMacro, targetId, safe)
            } else {
                withMacro
            }
            if (state.isAutomationRecording && statsNow.isPlaying && statsNow.currentStep >= 0 && targetId.isNotBlank()) {
                val filtered = withTarget.automationPoints.filterNot {
                    it.stepIndex == statsNow.currentStep && it.paramId == targetId
                }
                withTarget.copy(
                    automationPoints = filtered + AutomationPoint(statsNow.currentStep, targetId, safe),
                )
            } else {
                withTarget
            }
        }
    }

    fun clearAutomation() {
        commitProjectChange("Automation effacée") { it.copy(automationPoints = emptyList()) }
        _messages.tryEmit("Points d'automation effacés")
    }

    fun setAutomationPoint(stepIndex: Int, paramId: String, normValue: Float) {
        if (paramId.isBlank()) return
        val safeVal = normValue.coerceIn(0f, 1f)
        val safeStep = stepIndex.coerceIn(0, MAX_STEPS - 1)
        commitProjectChange("Automation $paramId", recordUndo = false) { proj ->
            val filtered = proj.automationPoints.filterNot { it.stepIndex == safeStep && it.paramId == paramId }
            proj.copy(automationPoints = filtered + AutomationPoint(safeStep, paramId, safeVal))
        }
    }

    fun applyAutomationCurve(paramId: String, values: List<Float>) {
        if (paramId.isBlank() || values.isEmpty()) return
        val maxLen = values.size.coerceAtMost(MAX_STEPS)
        commitProjectChange("Courbe automation $paramId") { proj ->
            val filtered = proj.automationPoints.filterNot { it.paramId == paramId && it.stepIndex in 0 until maxLen }
            val added = (0 until maxLen).map { step ->
                AutomationPoint(step, paramId, values[step].coerceIn(0f, 1f))
            }
            proj.copy(automationPoints = filtered + added)
        }
        _messages.tryEmit("Courbe appliquée ($maxLen pas).")
    }

    fun clearAutomationForParam(paramId: String) {
        if (paramId.isBlank()) return
        commitProjectChange("Piste automation effacée") { proj ->
            proj.copy(automationPoints = proj.automationPoints.filterNot { it.paramId == paramId })
        }
        _messages.tryEmit("Piste d'automation effacée.")
    }

    // --- Phase 3 : Bibliothèque de samples, import, micro & HTTPS ---

    fun importSamplesFromUris(uris: List<Uri>) {
        if (uris.isEmpty()) return
        _uiState.update { it.copy(isLibraryBusy = true) }
        viewModelScope.launch(Dispatchers.IO) {
            var imported = 0
            var failed = 0
            val sr = audioEngine.currentSampleRate
            for (uri in uris) {
                try {
                    val res = AndroidAudioDecoder.decodeFromUri(app, uri, sr)
                    val cat = AudioSampleProcessor.guessCategory(res.name)
                    sampleLibrary.saveSamplePcm(
                        name = res.name,
                        pcm = res.pcmMono,
                        sampleRate = res.sampleRate,
                        category = cat,
                        source = SampleSource.LOCAL_IMPORT,
                        license = SampleLicense.USER_OWNED,
                    )
                    imported++
                } catch (ce: CancellationException) {
                    throw ce
                } catch (err: Throwable) {
                    AppErrorLog.warn("Import", "Échec d'import d'un sample audio", err.message.orEmpty())
                    failed++
                }
            }
            _uiState.update { it.copy(isLibraryBusy = false) }
            val msg = when {
                imported > 0 && failed == 0 -> "$imported sample(s) importé(s)."
                imported > 0 && failed > 0 -> "$imported importé(s), $failed refusé(s) (format non supporté)."
                else -> "Échec de l'import audio (WAV/FLAC/OGG/MP3/M4A requis)."
            }
            _messages.tryEmit(msg)
        }
    }

    fun startMicRecording() {
        val result = micRecorder.start()
        result.onFailure { err ->
            _messages.tryEmit(err.message ?: "Impossible de démarrer le micro.")
        }
    }

    fun stopMicRecording(name: String, autoTrim: Boolean, normalize: Boolean) {
        val rawPcm = micRecorder.stopAndGetPcm()
        if (name.isBlank() || rawPcm.size < 256) {
            if (name.isNotBlank()) _messages.tryEmit("Enregistrement trop court.")
            return
        }
        _uiState.update { it.copy(isLibraryBusy = true) }
        viewModelScope.launch(Dispatchers.IO) {
            try {
                var processed = if (autoTrim) AudioSampleProcessor.trimSilence(rawPcm) else rawPcm
                if (normalize) processed = AudioSampleProcessor.normalizePeak(processed)
                sampleLibrary.saveSamplePcm(
                    name = name,
                    pcm = processed,
                    sampleRate = audioEngine.currentSampleRate,
                    category = SampleCategory.VOCAL,
                    source = SampleSource.MIC_RECORDING,
                    license = SampleLicense.USER_OWNED,
                )
                audioEngine.previewSample(processed)
                _messages.tryEmit("Prise « $name » sauvegardée.")
            } catch (e: Throwable) {
                _messages.tryEmit(e.message ?: "Erreur lors de la sauvegarde micro.")
            } finally {
                _uiState.update { it.copy(isLibraryBusy = false) }
            }
        }
    }

    fun downloadSampleHttps(
        url: String,
        title: String,
        author: String,
        license: SampleLicense,
        category: SampleCategory,
    ) {
        _uiState.update { it.copy(isLibraryBusy = true) }
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val bytes = SampleDownloader.downloadBytes(url).getOrThrow()
                val decoded = AndroidAudioDecoder.decodeBytes(bytes, audioEngine.currentSampleRate)
                val finalName = title.ifBlank {
                    url.substringAfterLast('/').substringBefore('?').substringBeforeLast('.').ifBlank { "Sample web" }
                }
                val resolvedCat = if (category == SampleCategory.OTHER) {
                    AudioSampleProcessor.guessCategory(finalName)
                } else category
                sampleLibrary.saveSamplePcm(
                    name = finalName,
                    pcm = decoded.pcmMono,
                    sampleRate = decoded.sampleRate,
                    category = resolvedCat,
                    source = SampleSource.ONLINE_DOWNLOAD,
                    license = license,
                    author = author,
                    sourceUrl = url,
                )
                _messages.tryEmit("Téléchargé : « $finalName » (crédit enregistré).")
            } catch (e: Throwable) {
                _messages.tryEmit(e.message ?: "Échec du téléchargement HTTPS.")
            } finally {
                _uiState.update { it.copy(isLibraryBusy = false) }
            }
        }
    }

    fun previewLibrarySample(item: SampleItem) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val pcm = sampleLibrary.loadSamplePcm(item, audioEngine.currentSampleRate)
                audioEngine.previewSample(pcm)
            } catch (e: Throwable) {
                _messages.tryEmit(e.message ?: "Impossible de lire ce sample.")
            }
        }
    }

    fun toggleLibraryFavorite(sampleId: String) {
        viewModelScope.launch(Dispatchers.IO) {
            sampleLibrary.toggleFavorite(sampleId)
        }
    }

    fun assignSampleToPad(item: SampleItem, padIndex: Int) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val pcm = sampleLibrary.loadSamplePcm(item, audioEngine.currentSampleRate)
                audioEngine.setCustomPadSample(padIndex, pcm)
                val shortName = item.name.uppercase().replace(Regex("[^A-Z0-9]"), "").take(6).ifBlank { "SMP" }
                commitProjectChange("Sample ${item.name} -> Pad ${padIndex + 1}") { proj ->
                    proj.copy(
                        pads = proj.pads.map { p ->
                            if (p.padIndex == padIndex) {
                                p.copy(
                                    name = item.name.take(18),
                                    shortName = shortName,
                                    customSampleId = item.id,
                                )
                            } else p
                        },
                    )
                }
                audioEngine.triggerPad(padIndex, 0.9f)
                _messages.tryEmit("« ${item.name} » assigné au pad ${padIndex + 1}.")
            } catch (e: Throwable) {
                _messages.tryEmit(e.message ?: "Assignation impossible.")
            }
        }
    }

    fun autoPopulatePadsFromLibrary(styleHint: String? = null) {
        val state = _uiState.value
        val samples = state.librarySamples
        if (samples.isEmpty()) {
            _messages.tryEmit("La bibliothèque est encore vide.")
            return
        }
        val activeBank = state.activeBank.coerceIn(0, 1)
        val hint = styleHint ?: state.project.kitType.id
        val mapping = LibrarySampleMatcher.buildAutoKitMapping(samples, hint, activeBank)
        if (mapping.isEmpty()) {
            _messages.tryEmit("Aucun sample compatible trouvé dans la bibliothèque.")
            return
        }
        viewModelScope.launch(Dispatchers.IO) {
            val assignedMap = mutableMapOf<Int, SampleItem>()
            mapping.forEach { (padIdx, item) ->
                runCatching {
                    val pcm = sampleLibrary.loadSamplePcm(item, audioEngine.currentSampleRate)
                    audioEngine.setCustomPadSample(padIdx, pcm)
                    assignedMap[padIdx] = item
                }
            }
            if (assignedMap.isEmpty()) {
                _messages.tryEmit("Impossible de charger les samples de l'Auto-Kit.")
                return@launch
            }
            commitProjectChange("Auto-Kit ${assignedMap.size} pads (Banque ${if (activeBank == 0) "A" else "B"})") { proj ->
                proj.copy(
                    pads = proj.pads.map { p ->
                        val item = assignedMap[p.padIndex]
                        if (item != null) {
                            val shortName = item.name.uppercase().replace(Regex("[^A-Z0-9]"), "").take(6).ifBlank { "SMP" }
                            p.copy(
                                name = item.name.take(18),
                                shortName = shortName,
                                customSampleId = item.id,
                            )
                        } else {
                            p
                        }
                    },
                )
            }
            _messages.tryEmit("Auto-Kit prêt : ${assignedMap.size} pads chargés (Banque ${if (activeBank == 0) "A" else "B"}). ")
        }
    }

    fun syncHarmony(fromBass: Boolean) {
        val label = if (fromBass) "Harmonie Basse → Synthé" else "Harmonie Synthé → Basse"
        commitProjectChange(label) { proj ->
            StudioQuickTransforms.syncHarmony(proj, fromBass = fromBass)
        }
        val proj = _uiState.value.project
        val rootName = MusicTheory.ROOT_NAMES.getOrElse(proj.bassParams.rootNote) { "C" }
        _messages.tryEmit("$label : $rootName ${proj.bassParams.scale.label}.")
    }

    fun syncAllModuleLengths(targetLength: Int) {
        val safeLen = when {
            targetLength >= 48 -> 64
            targetLength >= 24 -> 32
            else -> 16
        }
        commitProjectChange("Tous modules → $safeLen pas") { proj ->
            StudioQuickTransforms.syncAllModuleLengths(proj, safeLen)
        }
        _messages.tryEmit("Batterie, Basse et Synthé alignés sur $safeLen pas.")
    }

    fun processAndSaveSampleCopy(
        item: SampleItem,
        startFrac: Float,
        endFrac: Float,
        autoTrim: Boolean,
        normalize: Boolean,
    ) {
        _uiState.update { it.copy(isLibraryBusy = true) }
        viewModelScope.launch(Dispatchers.IO) {
            try {
                var pcm = sampleLibrary.loadSamplePcm(item, audioEngine.currentSampleRate)
                pcm = AudioSampleProcessor.trimNormalized(pcm, startFrac, endFrac)
                if (autoTrim) pcm = AudioSampleProcessor.trimSilence(pcm)
                if (normalize) pcm = AudioSampleProcessor.normalizePeak(pcm)
                val newName = "${item.name} (édité)"
                sampleLibrary.saveSamplePcm(
                    name = newName,
                    pcm = pcm,
                    sampleRate = audioEngine.currentSampleRate,
                    category = item.category,
                    source = item.source,
                    license = item.license,
                    author = item.author,
                    sourceUrl = item.sourceUrl,
                )
                audioEngine.previewSample(pcm)
                _messages.tryEmit("Copie sauvegardée : « $newName ».")
            } catch (e: Throwable) {
                _messages.tryEmit(e.message ?: "Erreur d'édition audio.")
            } finally {
                _uiState.update { it.copy(isLibraryBusy = false) }
            }
        }
    }

    fun sliceSampleToPads(item: SampleItem, startPadIndex: Int, sliceCount: Int) {
        _uiState.update { it.copy(isLibraryBusy = true) }
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val pcm = sampleLibrary.loadSamplePcm(item, audioEngine.currentSampleRate)
                val slices = AudioSampleProcessor.sliceEqual(pcm, sliceCount)
                val endIdx = (startPadIndex + slices.size).coerceAtMost(32)
                var assigned = 0
                slices.forEachIndexed { i, slicePcm ->
                    val padIdx = startPadIndex + i
                    if (padIdx in 0 until endIdx) {
                        audioEngine.setCustomPadSample(padIdx, slicePcm)
                        assigned++
                    }
                }
                commitProjectChange("Découpe ${item.name} ($assigned slices)") { proj ->
                    proj.copy(
                        pads = proj.pads.map { p ->
                            val rel = p.padIndex - startPadIndex
                            if (rel in 0 until assigned) {
                                p.copy(
                                    name = "${item.name.take(10)} #${rel + 1}",
                                    shortName = "SL${rel + 1}",
                                    customSampleId = item.id,
                                )
                            } else p
                        },
                    )
                }
                _messages.tryEmit("$assigned slices assignés à partir du pad ${startPadIndex + 1}.")
            } catch (e: Throwable) {
                _messages.tryEmit(e.message ?: "Découpe impossible.")
            } finally {
                _uiState.update { it.copy(isLibraryBusy = false) }
            }
        }
    }

    suspend fun detectSampleTransients(item: SampleItem, sensitivity: Float): List<Float> =
        withContext(Dispatchers.IO) {
            runCatching {
                val pcm = sampleLibrary.loadSamplePcm(item, audioEngine.currentSampleRate)
                WaveformSlicerEngine.detectTransientMarkers(pcm, audioEngine.currentSampleRate, sensitivity)
            }.getOrElse { WaveformSlicerEngine.computeEqualMarkers(4) }
        }

    fun previewSampleSlice(item: SampleItem, startFrac: Float, endFrac: Float, snapZeroCrossing: Boolean = true) {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                val pcm = sampleLibrary.loadSamplePcm(item, audioEngine.currentSampleRate)
                val slice = WaveformSlicerEngine.extractSlice(
                    pcm = pcm,
                    startFrac = startFrac,
                    endFrac = endFrac,
                    sampleRate = audioEngine.currentSampleRate,
                    snapZeroCrossing = snapZeroCrossing,
                )
                if (slice.isNotEmpty()) audioEngine.previewSample(slice)
            }
        }
    }

    fun sliceSampleWithMarkers(
        item: SampleItem,
        markers: List<Float>,
        startPadIndex: Int,
        snapZeroCrossing: Boolean,
        fillSequencerSteps: Boolean,
    ) {
        _uiState.update { it.copy(isLibraryBusy = true) }
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val sr = audioEngine.currentSampleRate
                val pcm = sampleLibrary.loadSamplePcm(item, sr)
                val slices = WaveformSlicerEngine.sliceByMarkers(
                    pcm = pcm,
                    markers = markers,
                    sampleRate = sr,
                    snapZeroCrossing = snapZeroCrossing,
                )
                val safeStart = startPadIndex.coerceIn(0, 31)
                val endIdx = (safeStart + slices.size).coerceAtMost(32)
                var assigned = 0
                slices.forEachIndexed { i, slicePcm ->
                    val padIdx = safeStart + i
                    if (padIdx in 0 until endIdx && slicePcm.isNotEmpty()) {
                        audioEngine.setCustomPadSample(padIdx, slicePcm)
                        assigned++
                    }
                }
                commitProjectChange("Slicer ${item.name} ($assigned slices)") { proj ->
                    val nextPads = proj.pads.map { p ->
                        val rel = p.padIndex - safeStart
                        if (rel in 0 until assigned) {
                            p.copy(
                                name = "${item.name.take(10)} #${rel + 1}",
                                shortName = "SL${rel + 1}",
                                customSampleId = item.id,
                            )
                        } else p
                    }
                    val nextPatterns = if (fillSequencerSteps && assigned > 0) {
                        proj.patterns.map { pat ->
                            if (pat.id == proj.activePatternId) {
                                val stepSpan = (pat.safeLength / assigned).coerceAtLeast(1)
                                pat.copy(
                                    tracks = pat.tracks.map { trk ->
                                        val rel = trk.padIndex - safeStart
                                        if (rel in 0 until assigned) {
                                            val hitStep = (rel * stepSpan).coerceIn(0, pat.safeLength - 1)
                                            trk.copy(
                                                steps = trk.steps.map { s ->
                                                    if (s.index == hitStep) s.copy(active = true, velocity = 0.88f)
                                                    else s.copy(active = false)
                                                },
                                            )
                                        } else trk
                                    },
                                )
                            } else pat
                        }
                    } else proj.patterns
                    proj.copy(pads = nextPads, patterns = nextPatterns)
                }
                if (assigned > 0) audioEngine.triggerPad(safeStart, 0.9f)
                val seqNote = if (fillSequencerSteps) " et séquencés" else ""
                _messages.tryEmit("$assigned slices découpés vers pads ${safeStart + 1}–${safeStart + assigned}$seqNote.")
            } catch (e: Throwable) {
                _messages.tryEmit(e.message ?: "Découpe Slicer impossible.")
            } finally {
                _uiState.update { it.copy(isLibraryBusy = false) }
            }
        }
    }

    fun deleteLibrarySample(item: SampleItem) {
        viewModelScope.launch(Dispatchers.IO) {
            sampleLibrary.deleteSample(item)
            val proj = _uiState.value.project
            val affectedPads = proj.pads.filter { it.customSampleId == item.id }
            if (affectedPads.isNotEmpty()) {
                val kitType = proj.kitType
                val defs = defaultPadsForKit(kitType)
                affectedPads.forEach { audioEngine.clearCustomPadSample(it.padIndex) }
                withContext(Dispatchers.Main) {
                    commitProjectChange("Reset pads (${affectedPads.size}) après suppression", recordUndo = false) { p ->
                        p.copy(
                            pads = p.pads.map { pad ->
                                if (pad.customSampleId == item.id) {
                                    val d = defs.getOrNull(pad.padIndex)
                                    pad.copy(
                                        name = d?.name ?: "Pad ${pad.padIndex + 1}",
                                        shortName = d?.shortName ?: "P${pad.padIndex + 1}",
                                        customSampleId = null,
                                    )
                                } else pad
                            },
                        )
                    }
                }
            }
            _messages.tryEmit("Sample « ${item.name} » supprimé.")
        }
    }

    fun clearPadCustomSample(padIndex: Int) {
        if (padIndex !in 0 until com.example.sequencer.TOTAL_PADS) return
        audioEngine.clearCustomPadSample(padIndex)
        val kitType = _uiState.value.project.kitType
        val defaultPads = defaultPadsForKit(kitType)
        val def = defaultPads.getOrNull(padIndex)
        commitProjectChange("Réinitialiser pad ${padIndex + 1}") { proj ->
            proj.copy(
                pads = proj.pads.map { p ->
                    if (p.padIndex == padIndex) {
                        p.copy(
                            name = def?.name ?: "Pad ${padIndex + 1}",
                            shortName = def?.shortName ?: "P${padIndex + 1}",
                            customSampleId = null,
                        )
                    } else p
                },
            )
        }
        _messages.tryEmit("Pad ${padIndex + 1} réinitialisé au son du kit.")
    }

    fun showToastMessage(msg: String) {
        _messages.tryEmit(msg)
    }

    // --- Phase 4 : IA cloud (BYOK chiffré Keystore) + fallback local ---

    fun currentAiConfig(): AiProviderConfig {
        val s = _uiState.value.settings
        val chain = FallbackChainCodec.decode(s.aiFallbackChainJson)
        return AiProviderConfig(
            provider = AiProviderType.fromId(s.aiProviderId),
            endpointUrl = s.aiEndpointUrl,
            modelId = s.aiModelId,
            autoFallback = s.aiAutoFallback,
            lanConfig = LanServerConfig(
                protocol = LocalServerProtocol.fromId(s.lanProtocolId),
                baseUrl = s.lanBaseUrl,
                modelId = s.lanModelId,
            ),
            microScoreMode = _uiState.value.microScoreMode,
            controlMode = _uiState.value.aiControlMode,
            authType = AiAuthType.fromId(s.aiAuthTypeId),
            customHeadersJson = s.aiCustomHeadersJson,
            temperature = s.aiTemperature,
            maxTokens = s.aiMaxTokens,
            useJsonResponseFormat = s.aiUseJsonFormat,
            fallbackChain = chain,
            systemPromptOverride = s.aiSystemPromptOverride,
            streamingEnabled = s.aiStreamingEnabled,
            fallbackStrategy = AiFallbackStrategy.fromId(s.aiFallbackStrategyId),
        )
    }

    fun setMicroScoreMode(mode: MicroScoreMode) {
        _uiState.update { it.copy(microScoreMode = mode) }
    }

    fun setAiControlMode(mode: AiControlMode) {
        viewModelScope.launch {
            settingsStore.setAiControlMode(mode.id)
        }
        _uiState.update {
            it.copy(
                aiControlMode = mode,
                aiAutoApplyQuickActions = mode == AiControlMode.AUTOMATIC,
            )
        }
        _messages.tryEmit("Mode ${mode.label} : ${mode.description}")
    }

    fun setFreeCloudModelsOnly(freeOnly: Boolean) {
        _uiState.update { it.copy(freeCloudModelsOnly = freeOnly) }
    }

    fun discoverCloudModels(
        provider: AiProviderType,
        endpointUrl: String,
        draftApiKey: String,
    ) {
        if (_uiState.value.isDiscoveringCloudModels) return
        val effectiveKey = draftApiKey.trim().ifBlank {
            runCatching { apiKeyVault.loadKey(provider.id) }.getOrNull().orEmpty()
        }
        _uiState.update {
            it.copy(
                isDiscoveringCloudModels = true,
                cloudDiscoveryError = null,
                cloudDiscoveryInfo = null,
            )
        }
        viewModelScope.launch {
            val res = CloudModelDiscovery.discoverModels(
                rawEndpoint = endpointUrl,
                provider = provider,
                apiKey = effectiveKey.ifBlank { null },
            )
            val freeCount = res.models.count { it.isFree }
            val info = if (res.models.isNotEmpty()) {
                "$freeCount gratuit(s) / ${res.models.size} modèle(s) trouvé(s) (${res.latencyMs} ms)"
            } else null
            _uiState.update {
                it.copy(
                    isDiscoveringCloudModels = false,
                    discoveredCloudModels = res.models,
                    cloudDiscoveryInfo = info,
                    cloudDiscoveryError = res.errorMessage,
                )
            }
            if (res.errorMessage == null && res.models.isNotEmpty()) {
                _messages.tryEmit("Découverte API : ${res.models.size} modèle(s) dont $freeCount gratuit(s).")
            }
        }
    }

    fun refreshDeviceAiCapability() {
        viewModelScope.launch(Dispatchers.IO) {
            val cap = DeviceCapabilityInspector.inspect(app)
            val recId = MicroLlmComposer.recommendModelIdForRam(cap.totalRamMb)
            _uiState.update { it.copy(deviceAiCapability = cap, recommendedModelId = recId) }
        }
    }

    /** Charge automatiquement la liste Hugging Face et met à jour les tailles réelles des modèles recommandés. */
    fun autoRefreshCatalogIfNeeded() {
        if (_uiState.value.autoCatalogRefreshed || _uiState.value.isLoadingCatalog) return
        _uiState.update { it.copy(autoCatalogRefreshed = true) }
        searchHfCommunity("")
        viewModelScope.launch {
            val token = apiKeyVault.loadKey(HF_TOKEN_KEY)
            val reposToCheck = listOf("litert-community/Qwen3-0.6B", "litert-community/Qwen3-1.7B", "litert-community/gemma-4-E2B-it-litert-lm")
            for (repoId in reposToCheck) {
                val res = LocalModelCatalog.fetchRepoModelFiles(repoId, token)
                res.onSuccess { liveFiles ->
                    _uiState.update { st ->
                        val updated = st.catalogFiles.map { existing ->
                            val live = liveFiles.firstOrNull { it.id == existing.id }
                            if (live != null && live.sizeBytes > 0L) {
                                existing.copy(sizeBytes = live.sizeBytes, sizeMb = live.sizeMb, recommendedRamMb = live.recommendedRamMb)
                            } else existing
                        }
                        val extras = liveFiles.filterNot { live -> updated.any { it.id == live.id } }
                        st.copy(catalogFiles = updated + extras)
                    }
                }
            }
        }
    }

    fun retryLastFailedDownload() {
        val item = _uiState.value.lastFailedCatalogItem ?: return
        downloadCatalogModel(item)
    }

    fun runMicroModelBenchmark() {
        if (!localRuntimeState.value.isReady) {
            _messages.tryEmit("Chargez d'abord un modèle .litertlm.")
            return
        }
        sendAiPrompt("Groove trap 140 bpm")
    }

    fun probeLanServer(protocol: LocalServerProtocol, baseUrl: String) {
        _uiState.update { it.copy(isProbingLan = true, lanProbeResult = null) }
        viewModelScope.launch {
            val result = LanAiEngine.probeServer(LanServerConfig(protocol = protocol, baseUrl = baseUrl))
            _uiState.update { it.copy(isProbingLan = false, lanProbeResult = result) }
            if (result.reachable) {
                _messages.tryEmit("Serveur LAN joint (${result.latencyMs} ms) — ${result.discoveredModels.size} modèle(s) trouvé(s).")
            } else {
                _messages.tryEmit(result.errorMessage ?: "Serveur LAN inaccessible.")
            }
        }
    }

    fun saveLanConfig(protocol: LocalServerProtocol, baseUrl: String, modelId: String, activateLan: Boolean) {
        viewModelScope.launch {
            settingsStore.setLanConfig(protocol.id, baseUrl, modelId)
            if (activateLan) {
                val s = _uiState.value.settings
                settingsStore.setAiConfig(AiProviderType.LAN_SERVER.id, s.aiEndpointUrl, s.aiModelId, s.aiAutoFallback)
            }
            _messages.tryEmit("Configuration serveur LAN enregistrée.")
        }
    }

    fun refreshInstalledLocalModels() {
        viewModelScope.launch(Dispatchers.IO) {
            val list = localModelStore.listInstalledModels()
            val diskMb = localModelStore.totalDiskUsageMb()
            _uiState.update { it.copy(installedLocalModels = list, localModelsDiskMb = diskMb) }
        }
    }

    fun setLocalBackendChoice(choice: LocalBackendChoice) {
        viewModelScope.launch {
            settingsStore.setLocalBackend(choice.id)
            _messages.tryEmit("Accélération locale : ${choice.label}")
        }
    }

    fun loadInstalledModel(model: InstalledLocalModel) {
        if (!model.isNativeLiteRtLm) {
            _messages.tryEmit("Ce fichier (.${model.format}) est stocké localement, mais LiteRT-LM 0.18.0 exécute nativement les fichiers .litertlm.")
            return
        }
        val backend = LocalBackendChoice.fromId(_uiState.value.settings.localBackendId)
        viewModelScope.launch {
            _messages.tryEmit("Chargement de ${model.name} (${backend.label})…")
            val res = localLlmEngine.loadModel(model.id, model.name, model.absolutePath, backend)
            res.onSuccess { usedBackend ->
                settingsStore.setActiveLocalModelId(model.id)
                settingsStore.setLocalModelInfo(model.name, model.sizeMb, model.sha256Short)
                val s = _uiState.value.settings
                settingsStore.setAiConfig(AiProviderType.LOCAL_RUNTIME.id, s.aiEndpointUrl, s.aiModelId, s.aiAutoFallback)
                _messages.tryEmit("Modèle local prêt ($usedBackend) : ${model.name}")
            }.onFailure { err ->
                _messages.tryEmit(err.message ?: "Échec du chargement LiteRT-LM.")
            }
        }
    }

    fun unloadLocalModel() {
        viewModelScope.launch {
            localLlmEngine.unloadModel()
            _messages.tryEmit("Modèle local déchargé de la mémoire.")
        }
    }

    fun deleteInstalledModel(model: InstalledLocalModel) {
        viewModelScope.launch {
            if (localRuntimeState.value.loadedModelId == model.id) {
                localLlmEngine.unloadModel()
            }
            withContext(Dispatchers.IO) { localModelStore.deleteModel(model.id) }
            refreshInstalledLocalModels()
            refreshDeviceAiCapability()
            _messages.tryEmit("Modèle supprimé : ${model.name}")
        }
    }

    fun searchHfCommunity(query: String) {
        _uiState.update { it.copy(isLoadingCatalog = true, catalogError = null) }
        viewModelScope.launch {
            val token = apiKeyVault.loadKey(HF_TOKEN_KEY)
            val res = LocalModelCatalog.fetchCommunityRepos(searchQuery = query, hfToken = token)
            res.onSuccess { repos ->
                _uiState.update {
                    it.copy(
                        isLoadingCatalog = false,
                        hfRepos = if (repos.isNotEmpty()) repos else LocalModelCatalog.knownCommunityRepos,
                        catalogError = if (repos.isEmpty()) "Aucun dépôt trouvé pour « $query »." else null,
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        isLoadingCatalog = false,
                        catalogError = err.message ?: "Catalogue Hugging Face inaccessible (hors ligne ?).",
                    )
                }
            }
        }
    }

    fun inspectHfRepo(repoId: String) {
        _uiState.update { it.copy(isLoadingCatalog = true, selectedRepoId = repoId, catalogError = null) }
        viewModelScope.launch {
            val token = apiKeyVault.loadKey(HF_TOKEN_KEY)
            val res = LocalModelCatalog.fetchRepoModelFiles(repoId, token)
            res.onSuccess { files ->
                _uiState.update { state ->
                    val merged = (files + state.catalogFiles.filterNot { existing -> files.any { it.id == existing.id } })
                    state.copy(
                        isLoadingCatalog = false,
                        catalogFiles = merged,
                        catalogError = if (files.isEmpty()) "Aucun fichier .litertlm / .task compatible Android trouvé dans $repoId." else null,
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        isLoadingCatalog = false,
                        catalogError = err.message ?: "Impossible d'inspecter $repoId.",
                    )
                }
            }
        }
    }

    fun downloadCatalogModel(item: CatalogModelFile) {
        if (transferJob?.isActive == true) {
            _messages.tryEmit("Un transfert est déjà en cours.")
            return
        }
        transferJob = viewModelScope.launch {
            val token = apiKeyVault.loadKey(HF_TOKEN_KEY)
            _uiState.update {
                it.copy(
                    lastDownloadError = null,
                    lastFailedCatalogItem = null,
                    modelTransfer = ModelTransferProgress(
                        modelId = item.id,
                        modelName = item.displayName,
                        downloadedBytes = 0L,
                        totalBytes = item.sizeBytes,
                        speedMbPerSec = 0f,
                    ),
                )
            }
            val res = localModelStore.downloadModel(item, token) { prog ->
                _uiState.update { it.copy(modelTransfer = prog) }
            }
            _uiState.update { it.copy(modelTransfer = null) }
            res.onSuccess { installed ->
                _uiState.update { it.copy(lastDownloadError = null, lastFailedCatalogItem = null) }
                refreshInstalledLocalModels()
                refreshDeviceAiCapability()
                _messages.tryEmit("Modèle téléchargé : ${installed.name} (${installed.sizeLabel}).")
                if (installed.isNativeLiteRtLm) {
                    loadInstalledModel(installed)
                }
            }.onFailure { err ->
                if (err is kotlinx.coroutines.CancellationException) {
                    _uiState.update { it.copy(lastDownloadError = "Téléchargement mis en pause (reprise possible).", lastFailedCatalogItem = item) }
                    _messages.tryEmit("Téléchargement annulé (reprise possible).")
                } else {
                    val msg = err.message ?: "Échec du téléchargement."
                    _uiState.update { it.copy(lastDownloadError = msg, lastFailedCatalogItem = item) }
                    _messages.tryEmit(msg)
                }
            }
        }
    }

    fun cancelModelTransfer() {
        transferJob?.cancel()
        transferJob = null
        _uiState.update { it.copy(modelTransfer = null) }
    }

    fun registerLocalModelUri(uri: Uri) {
        if (transferJob?.isActive == true) {
            _messages.tryEmit("Un transfert est déjà en cours.")
            return
        }
        transferJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    modelTransfer = ModelTransferProgress(
                        modelId = "import",
                        modelName = "Import depuis le téléphone…",
                        downloadedBytes = 0L,
                        totalBytes = 0L,
                        speedMbPerSec = 0f,
                        isImport = true,
                    ),
                )
            }
            val res = localModelStore.importFromUri(uri) { prog ->
                _uiState.update { it.copy(modelTransfer = prog) }
            }
            _uiState.update { it.copy(modelTransfer = null) }
            res.onSuccess { installed ->
                settingsStore.setLocalModelInfo(installed.name, installed.sizeMb, installed.sha256Short)
                refreshInstalledLocalModels()
                refreshDeviceAiCapability()
                _messages.tryEmit("Modèle importé : ${installed.name} (${installed.sizeLabel}).")
                if (installed.isNativeLiteRtLm) {
                    loadInstalledModel(installed)
                }
            }.onFailure { err ->
                _messages.tryEmit(err.message ?: "Impossible d'importer le fichier modèle.")
            }
        }
    }

    fun saveHfToken(rawToken: String) {
        try {
            apiKeyVault.saveKey(HF_TOKEN_KEY, rawToken)
            _uiState.update { it.copy(hfTokenMasked = apiKeyVault.maskedPreview(HF_TOKEN_KEY)) }
            _messages.tryEmit("Jeton Hugging Face chiffré dans Android Keystore.")
        } catch (err: Throwable) {
            AppErrorLog.error("Keystore", "Échec sauvegarde jeton Hugging Face", err)
            _messages.tryEmit("Erreur Keystore lors de la sauvegarde du jeton HF.")
        }
    }

    fun deleteHfToken() {
        apiKeyVault.deleteKey(HF_TOKEN_KEY)
        _uiState.update { it.copy(hfTokenMasked = null) }
        _messages.tryEmit("Jeton Hugging Face supprimé.")
    }

    fun cancelAiGeneration() {
        aiGenerationJob?.cancel()
        aiGenerationJob = null
        localLlmEngine.cancelGeneration()
        _uiState.update { it.copy(isAiBusy = false) }
    }

    fun sendAiPrompt(
        prompt: String,
        autoApplyWhenReady: Boolean = false,
        enrichWithContext: Boolean = false,
        overrideMode: MicroScoreMode? = null,
        forcePreviewOnly: Boolean = false,
    ) {
        val clean = prompt.trim()
        if (clean.isEmpty()) return
        val stSnapshot = _uiState.value
        val proj = stSnapshot.project
        val libSummary = buildLibrarySummaryForAi(stSnapshot.librarySamples)
        val ctx = StudioAiContext(
            bpm = proj.bpm,
            swingPercent = proj.swingPercent,
            kitId = proj.kitType.id,
            rootNote = proj.bassParams.rootNote,
            scaleId = proj.bassParams.scale.id,
            bassPresetId = proj.bassParams.presetId,
            synthPresetId = proj.synthParams.presetId,
            patternLengthSteps = proj.activePattern?.safeLength ?: 16,
            librarySamplesSummary = libSummary,
            controlMode = stSnapshot.aiControlMode,
        )
        val effectivePrompt = if (enrichWithContext) {
            AiQuickActionsCatalog.buildContextualPrompt(clean, ctx)
        } else {
            clean
        }
        val baseCfg = currentAiConfig()
        val cfg = if (overrideMode != null) baseCfg.copy(microScoreMode = overrideMode) else baseCfg
        val shouldAutoApply = !forcePreviewOnly && (autoApplyWhenReady || stSnapshot.aiControlMode == AiControlMode.AUTOMATIC)
        aiGenerationJob?.cancel()
        _uiState.update { it.copy(isAiBusy = true, pendingAiPlan = null) }
        aiGenerationJob = viewModelScope.launch {
            try {
                val result = aiEngine.generatePlan(effectivePrompt, ctx, cfg)
                _uiState.update {
                    it.copy(
                        isAiBusy = false,
                        pendingAiPlan = result,
                        pendingAiPrompt = clean,
                    )
                }
                if (shouldAutoApply && result.errorMessage == null && result.actions.isNotEmpty()) {
                    applyPendingAiPlan()
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                _uiState.update { it.copy(isAiBusy = false) }
                throw e
            } catch (t: Throwable) {
                val errPlan = AiPlanResult(
                    summary = "Erreur inattendue lors de la génération IA.",
                    actions = emptyList(),
                    sourceLabel = cfg.provider.label,
                    usedFallback = false,
                    errorMessage = t.localizedMessage?.take(180) ?: "Erreur réseau ou moteur IA.",
                )
                _uiState.update {
                    it.copy(
                        isAiBusy = false,
                        pendingAiPlan = errPlan,
                        pendingAiPrompt = clean,
                    )
                }
            }
        }
    }

    /**
     * Analyse le morceau en cours et demande à l'IA des idées concrètes, améliorations et propositions de suite
     * (affichées pour validation sans écraser silencieusement le morceau, même en mode Automatique).
     */
    fun requestAiPropositions() {
        val proj = _uiState.value.project
        val hasMuted = proj.mixerChannels.any { it.muted }
        val libCount = _uiState.value.librarySamples.size
        val prompt = buildString {
            append("Analyse ce morceau (${proj.bpm} BPM, kit ${proj.kitType.id}, gamme ${proj.bassParams.scale.label}, ")
            append("$libCount samples en bibliothèque")
            if (hasMuted) append(", bus mutés actifs")
            append(") et propose des améliorations créatives, un script d'arrangement, un profil mastering et 3 propositions de suite.")
        }
        sendAiPrompt(prompt = prompt, autoApplyWhenReady = false, enrichWithContext = true, forcePreviewOnly = true)
    }

    /**
     * Génère immédiatement un plan musical 100% local (hors-ligne) à partir du dernier prompt
     * ou d'une intention par défaut — utile comme secours instantané sans réseau.
     */
    fun generateOfflineRescuePlan(promptOverride: String? = null) {
        val raw = promptOverride ?: _uiState.value.pendingAiPrompt.ifBlank { "Compose un groove équilibré et entraînant" }
        val stSnapshot = _uiState.value
        val proj = stSnapshot.project
        val ctx = StudioAiContext(
            bpm = proj.bpm,
            swingPercent = proj.swingPercent,
            kitId = proj.kitType.id,
            rootNote = proj.bassParams.rootNote,
            scaleId = proj.bassParams.scale.id,
            bassPresetId = proj.bassParams.presetId,
            synthPresetId = proj.synthParams.presetId,
            patternLengthSteps = proj.activePattern?.safeLength ?: 16,
            librarySamplesSummary = buildLibrarySummaryForAi(stSnapshot.librarySamples),
            controlMode = stSnapshot.aiControlMode,
        )
        val offlinePlan = com.example.ai.OfflineMusicalFallback.generatePlan(
            prompt = raw,
            context = ctx,
            reason = "Génération hors-ligne instantanée",
        )
        _uiState.update {
            it.copy(
                isAiBusy = false,
                pendingAiPlan = offlinePlan,
                pendingAiPrompt = raw,
            )
        }
        if (stSnapshot.aiControlMode == AiControlMode.AUTOMATIC && offlinePlan.actions.isNotEmpty()) {
            applyPendingAiPlan()
        }
    }

    /**
     * Stabilise la santé audio en 1 clic (efface le clip, réinitialise les xruns et augmente le buffer si saturé).
     */
    fun stabilizeAudioHealth() {
        val currentStats = audioStats.value
        audioEngine.clearClipIndicator()
        audioEngine.resetUnderrunCounter()
        val master = _uiState.value.project.masterGain
        if (currentStats.isClipping && master > 0.82f) {
            setMasterGain(0.82f)
        }
        val curSettings = _uiState.value.settings
        val curBuf = curSettings.bufferFrames
        val curMult = curSettings.audioBurstMultiplier
        val needsProtection = currentStats.underrunCount >= 2 || currentStats.cpuLoadPercent >= 80f
        if (needsProtection && (curSettings.lowLatencyMode || curBuf < 1024 || curMult < 10 || !currentStats.isEcoMode)) {
            val safeBuf = maxOf(curBuf, 1024).coerceAtMost(2048)
            val safeMult = maxOf(curMult, 10).coerceAtMost(12)
            audioEngine.setPerformanceTierPref("eco_2gb")
            audioEngine.setAudioFormatPref("pcm16")
            audioEngine.applyAudioProfile(bufferFrames = safeBuf, lowLatency = false, burstMultiplier = safeMult)
            viewModelScope.launch {
                runCatching {
                    settingsStore.setAudioTierPref("eco_2gb")
                    settingsStore.setAudioFormatPref("pcm16")
                    settingsStore.saveAutoSetupProfile(
                        bufferFrames = safeBuf,
                        lowLatencyMode = false,
                        burstMultiplier = safeMult,
                        profileLabel = "Stabilisé 2 Go",
                    )
                }
            }
            _uiState.update {
                it.copy(
                    settings = it.settings.copy(
                        bufferFrames = safeBuf,
                        lowLatencyMode = false,
                        audioBurstMultiplier = safeMult,
                        audioTierPref = "eco_2gb",
                        audioFormatPref = "pcm16",
                        autoSetupApplied = true,
                        autoSetupProfileLabel = "Stabilisé",
                    ),
                )
            }
            _messages.tryEmit("Audio stabilisé : mode Stable, buffer $safeBuf fr (${safeMult}× bloc natif).")
        } else {
            _messages.tryEmit("Santé audio optimisée (clip et compteurs xruns réinitialisés).")
        }
    }

    fun triggerQuickAiAction(action: AiQuickAction, autoApply: Boolean = _uiState.value.aiAutoApplyQuickActions) {
        sendAiPrompt(
            prompt = action.prompt,
            autoApplyWhenReady = autoApply,
            enrichWithContext = true,
            overrideMode = action.recommendedMode,
        )
    }

    /**
     * Génère une variation ou un fill IA en direct ciblé uniquement sur les pistes actives
     * (ou la piste sélectionnée), avec secours musical local si l'IA distante ne renvoie pas
     * de pas exploitables. Respecte le verrou Manuel de la batterie.
     */
    fun generateSequencerAiVariation(
        mode: com.example.ai.SeqAiMode,
        scope: com.example.ai.SeqAiScope,
        intensity: com.example.ai.SeqAiIntensity,
    ) {
        val state = _uiState.value
        if (com.example.ai.TrackAiLock.DRUMS in state.aiLockedTracks) {
            _messages.tryEmit("Batterie verrouillée en Manuel : déverrouille-la pour générer.")
            return
        }
        val proj = state.project
        val pat = proj.activePattern ?: return
        val targetPads = com.example.ai.SequencerAiGenerator.resolveTargetPads(
            pattern = pat,
            pads = proj.pads,
            scope = scope,
            selectedPadIndex = state.selectedPadIndex,
        )
        val prompt = com.example.ai.SequencerAiGenerator.buildPrompt(
            pattern = pat,
            pads = proj.pads,
            targetPadIndices = targetPads,
            mode = mode,
            intensity = intensity,
            bpm = proj.bpm,
            swingPercent = proj.swingPercent,
            kitType = proj.kitType,
        )
        val ctx = StudioAiContext(
            bpm = proj.bpm,
            swingPercent = proj.swingPercent,
            kitId = proj.kitType.id,
            rootNote = proj.bassParams.rootNote,
            scaleId = proj.bassParams.scale.id,
            bassPresetId = proj.bassParams.presetId,
            synthPresetId = proj.synthParams.presetId,
            patternLengthSteps = pat.safeLength,
            librarySamplesSummary = emptyList(),
            controlMode = state.aiControlMode,
        )
        val cfg = currentAiConfig().copy(microScoreMode = MicroScoreMode.GROOVE_FAST)
        val targetSet = targetPads.toSet()

        aiGenerationJob?.cancel()
        _uiState.update { it.copy(isAiBusy = true) }
        aiGenerationJob = viewModelScope.launch {
            try {
                val result = aiEngine.generatePlan(prompt, ctx, cfg)
                val latestProj = _uiState.value.project
                val scoped = if (result.errorMessage == null && !result.usedFallback) {
                    com.example.ai.SequencerAiGenerator.applyScopedAiActions(
                        project = latestProj,
                        actions = result.actions,
                        targetPadIndices = targetSet,
                        allowClearTrack = mode == com.example.ai.SeqAiMode.REBUILD,
                    )
                } else {
                    com.example.ai.ScopedApplyResult(latestProj, 0)
                }

                if (scoped.appliedChanges > 0) {
                    commitProjectChange("IA ${mode.label} (${targetPads.size} pistes)") {
                        scoped.project
                    }
                    val item = AiHistoryItem(
                        id = UUID.randomUUID().toString(),
                        prompt = "Séquenceur · ${mode.label} (${scope.label}, ${intensity.label})",
                        summary = "${scoped.appliedChanges} pas mis à jour sur ${targetPads.size} piste(s).",
                        actionCount = scoped.appliedChanges,
                        sourceLabel = result.sourceLabel,
                        usedFallback = false,
                        applied = true,
                    )
                    _uiState.update {
                        it.copy(
                            isAiBusy = false,
                            aiHistory = listOf(item) + it.aiHistory.take(29),
                        )
                    }
                    _messages.tryEmit("IA (${result.sourceLabel}) : ${mode.label} appliqué (${scoped.appliedChanges} pas).")
                } else {
                    val fallback = com.example.ai.SequencerAiGenerator.applyLocalFallbackVariation(
                        project = latestProj,
                        targetPadIndices = targetPads,
                        mode = mode,
                        intensity = intensity,
                    )
                    if (fallback.appliedChanges > 0) {
                        commitProjectChange("${mode.label} local (${targetPads.size} pistes)") {
                            fallback.project
                        }
                    }
                    val item = AiHistoryItem(
                        id = UUID.randomUUID().toString(),
                        prompt = "Séquenceur · ${mode.label} (${scope.label}, ${intensity.label})",
                        summary = "${fallback.appliedChanges} pas modifiés (secours local).",
                        actionCount = fallback.appliedChanges,
                        sourceLabel = "Secours local",
                        usedFallback = true,
                        applied = fallback.appliedChanges > 0,
                    )
                    _uiState.update {
                        it.copy(
                            isAiBusy = false,
                            aiHistory = listOf(item) + it.aiHistory.take(29),
                        )
                    }
                    _messages.tryEmit("${mode.label} appliqué en local (${fallback.appliedChanges} pas, Undo disponible).")
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                _uiState.update { it.copy(isAiBusy = false) }
                throw e
            } catch (t: Throwable) {
                AppErrorLog.warn("SequencerAI", "Fallback local après erreur IA : ${t.message}")
                val fallback = com.example.ai.SequencerAiGenerator.applyLocalFallbackVariation(
                    project = _uiState.value.project,
                    targetPadIndices = targetPads,
                    mode = mode,
                    intensity = intensity,
                )
                if (fallback.appliedChanges > 0) {
                    commitProjectChange("${mode.label} local (${targetPads.size} pistes)") {
                        fallback.project
                    }
                }
                _uiState.update { it.copy(isAiBusy = false) }
                _messages.tryEmit("${mode.label} appliqué en mode local (${fallback.appliedChanges} pas).")
            }
        }
    }

    /** Variation ou fill 100 % local à latence nulle pour le jeu live. */
    fun generateSequencerInstantVariation(
        mode: com.example.ai.SeqAiMode,
        scope: com.example.ai.SeqAiScope,
        intensity: com.example.ai.SeqAiIntensity,
    ) {
        val state = _uiState.value
        if (com.example.ai.TrackAiLock.DRUMS in state.aiLockedTracks) {
            _messages.tryEmit("Batterie verrouillée en Manuel : déverrouille-la pour générer.")
            return
        }
        val proj = state.project
        val pat = proj.activePattern ?: return
        val targetPads = com.example.ai.SequencerAiGenerator.resolveTargetPads(
            pattern = pat,
            pads = proj.pads,
            scope = scope,
            selectedPadIndex = state.selectedPadIndex,
        )
        val result = com.example.ai.SequencerAiGenerator.applyLocalFallbackVariation(
            project = proj,
            targetPadIndices = targetPads,
            mode = mode,
            intensity = intensity,
        )
        if (result.appliedChanges > 0) {
            commitProjectChange("${mode.label} express (${targetPads.size} pistes)") {
                result.project
            }
            _messages.tryEmit("${mode.label} express : ${result.appliedChanges} pas sur ${targetPads.size} piste(s).")
        } else {
            _messages.tryEmit("Aucune modification appliquée sur les pistes sélectionnées.")
        }
    }

    fun setShowAiQuickSheet(show: Boolean) {
        _uiState.update { it.copy(showAiQuickSheet = show, speedDialOpen = false) }
    }

    fun setAiAutoApplyQuickActions(enabled: Boolean) {
        _uiState.update { it.copy(aiAutoApplyQuickActions = enabled) }
    }

    fun setFloatingPlayerVisible(visible: Boolean) {
        _uiState.update { it.copy(floatingPlayerVisible = visible) }
    }

    fun setFloatingPlayerExpanded(expanded: Boolean) {
        _uiState.update { it.copy(floatingPlayerExpanded = expanded) }
    }

    fun setSpeedDialOpen(open: Boolean) {
        _uiState.update { it.copy(speedDialOpen = open) }
    }

    fun nudgeBpm(delta: Int) {
        setBpm(_uiState.value.project.bpm + delta)
    }

    fun unmuteAll() {
        restorePerfMasterSlotIfNeeded()
        commitProjectChange("Tout démuter") { proj ->
            StudioQuickTransforms.unmuteAll(proj)
        }
        _uiState.update { it.copy(activePerformanceFxId = null) }
        _messages.tryEmit("Tous les bus et pads sont réactivés.")
    }

    fun humanizeActivePattern() {
        commitProjectChange("Humaniser le groove") { proj ->
            StudioQuickTransforms.humanizeActivePattern(proj)
        }
        _messages.tryEmit("Groove humanisé (vélocités et micro-décalages).")
    }

    fun duplicateActivePatternAndSwitch() {
        val currentId = _uiState.value.project.activePatternId
        duplicatePattern(currentId)
        _messages.tryEmit("Pattern actif dupliqué.")
    }

    fun quickCaptureNextEmptyScene() {
        val state = _uiState.value
        val nextIdx = StudioQuickTransforms.findNextCaptureSceneIndex(
            scenes = state.project.liveScenes,
            activeSceneIndex = state.activeLiveSceneIndex,
        )
        captureLiveScene(nextIdx)
    }

    fun clearLivePerformanceFx() {
        restorePerfMasterSlotIfNeeded()
        _uiState.update { it.copy(activePerformanceFxId = null) }
        _messages.tryEmit("FX de performance désactivés.")
    }

    fun applyRandomStyle() {
        val currentId = _uiState.value.activeStyleId
        val candidates = StyleTemplates.allStyles.filter { it.id != currentId }.ifEmpty { StyleTemplates.allStyles }
        val chosen = candidates.random()
        applyStyleTemplate(chosen, autoPlay = audioStats.value.isPlaying)
    }

    fun applyInstantLiveMacro(macro: InstantLiveMacro) {
        if (macro == InstantLiveMacro.DROP || macro == InstantLiveMacro.BALANCE) {
            restorePerfMasterSlotIfNeeded()
        }
        commitProjectChange("Macro : ${macro.label}") { proj ->
            StudioQuickTransforms.applyInstantMacro(proj, macro)
        }
        if (macro == InstantLiveMacro.DROP || macro == InstantLiveMacro.BALANCE) {
            _uiState.update { it.copy(activePerformanceFxId = null) }
        }
        _messages.tryEmit("${macro.label} : ${macro.description}")
    }

    fun applyPendingAiPlan() {
        val state = _uiState.value
        val plan = state.pendingAiPlan ?: return
        if (plan.actions.isEmpty()) {
            dismissPendingAiPlan()
            return
        }
        val promptLabel = state.pendingAiPrompt
        val (allowedActions, skippedCount) = AiActionValidator.filterByLockedTracks(plan.actions, state.aiLockedTracks)
        if (allowedActions.isEmpty()) {
            val item = AiHistoryItem(
                id = UUID.randomUUID().toString(),
                prompt = promptLabel,
                summary = "Aucune action appliquée : piste(s) verrouillée(s) en Manuel.",
                actionCount = 0,
                sourceLabel = plan.sourceLabel,
                usedFallback = plan.usedFallback,
                applied = false,
            )
            _uiState.update {
                it.copy(
                    pendingAiPlan = null,
                    pendingAiPrompt = "",
                    aiHistory = listOf(item) + it.aiHistory.take(29),
                )
            }
            _messages.tryEmit("Toutes les actions ($skippedCount) concernent une piste verrouillée en Manuel.")
            return
        }

        val hadKitChange = allowedActions.any { it is com.example.ai.AiAction.SetKit }
        val newKit = allowedActions.filterIsInstance<com.example.ai.AiAction.SetKit>().lastOrNull()?.kit
        val libraryAssignments = allowedActions.filterIsInstance<com.example.ai.AiAction.AssignLibrarySample>()

        commitProjectChange("IA : ${promptLabel.take(28)}") { proj ->
            AiActionValidator.applyActions(proj, allowedActions)
        }
        if (hadKitChange && newKit != null) {
            viewModelScope.launch(Dispatchers.Default) {
                audioEngine.loadKit(newKit)
            }
        }
        if (libraryAssignments.isNotEmpty()) {
            val samplesSnapshot = state.librarySamples
            viewModelScope.launch(Dispatchers.IO) {
                var failedCount = 0
                libraryAssignments.forEach { assign ->
                    val item = samplesSnapshot.firstOrNull {
                        it.id == assign.sampleId || it.name.equals(assign.sampleName, ignoreCase = true)
                    }
                    if (item != null) {
                        val decoded = runCatching {
                            val pcm = sampleLibrary.loadSamplePcm(item, audioEngine.currentSampleRate)
                            audioEngine.setCustomPadSample(assign.padIndex, pcm)
                        }
                        if (decoded.isFailure) failedCount++
                    }
                }
                if (failedCount > 0) {
                    _messages.tryEmit("$failedCount sample(s) de bibliothèque non décodable(s) ; son générique conservé.")
                }
            }
        }
        val item = AiHistoryItem(
            id = UUID.randomUUID().toString(),
            prompt = promptLabel,
            summary = if (skippedCount > 0) "${plan.summary} ($skippedCount ignorée(s) · Manuel)" else plan.summary,
            actionCount = allowedActions.size,
            sourceLabel = plan.sourceLabel,
            usedFallback = plan.usedFallback,
            applied = true,
        )
        _uiState.update {
            it.copy(
                pendingAiPlan = null,
                pendingAiPrompt = "",
                lastAppliedAiPlan = plan.copy(actions = allowedActions),
                aiHistory = listOf(item) + it.aiHistory.take(29),
            )
        }
        val lockNote = if (skippedCount > 0) " · $skippedCount ignorée(s) (verrou Manuel)" else ""
        _messages.tryEmit("${allowedActions.size} action(s) IA appliquée(s)$lockNote (Annuler disponible).")
    }

    fun dismissPendingAiPlan() {
        val state = _uiState.value
        val plan = state.pendingAiPlan ?: return
        val item = AiHistoryItem(
            id = UUID.randomUUID().toString(),
            prompt = state.pendingAiPrompt,
            summary = plan.summary,
            actionCount = plan.actions.size,
            sourceLabel = plan.sourceLabel,
            usedFallback = plan.usedFallback,
            applied = false,
        )
        _uiState.update {
            it.copy(
                pendingAiPlan = null,
                pendingAiPrompt = "",
                aiHistory = listOf(item) + it.aiHistory.take(29),
            )
        }
    }

    fun saveAiConfig(
        provider: AiProviderType,
        endpointUrl: String,
        modelId: String,
        autoFallback: Boolean,
    ) {
        viewModelScope.launch {
            settingsStore.setAiConfig(provider.id, endpointUrl, modelId, autoFallback)
            val mask = if (provider == AiProviderType.GEMINI_COMPAT || provider == AiProviderType.OPENAI_COMPAT) {
                apiKeyVault.maskedPreview(provider.id)
            } else null
            _uiState.update { it.copy(aiMaskedKey = mask) }
            _messages.tryEmit("Configuration IA enregistrée.")
        }
    }

    fun saveAiApiKey(provider: AiProviderType, rawKey: String) {
        if (provider == AiProviderType.OFFLINE_ONLY) return
        try {
            apiKeyVault.saveKey(provider.id, rawKey)
            _uiState.update { it.copy(aiMaskedKey = apiKeyVault.maskedPreview(provider.id)) }
            _messages.tryEmit("Clé API chiffrée dans Android Keystore.")
        } catch (err: Throwable) {
            AppErrorLog.error("Keystore", "Échec chiffrement clé API (${provider.id})", err)
            _messages.tryEmit("Erreur lors du chiffrement Keystore.")
        }
    }

    fun deleteAiApiKey(provider: AiProviderType) {
        apiKeyVault.deleteKey(provider.id)
        _uiState.update { it.copy(aiMaskedKey = null) }
        _messages.tryEmit("Clé API supprimée du Keystore.")
    }

    fun testCloudEndpoint(
        provider: AiProviderType,
        endpointUrl: String,
        modelId: String,
        draftApiKey: String,
        authType: AiAuthType,
        customHeadersJson: String,
    ) {
        if (_uiState.value.isTestingCloudEndpoint) return
        val effectiveKey = draftApiKey.trim().ifBlank {
            runCatching { apiKeyVault.loadKey(provider.id) }.getOrNull().orEmpty()
        }
        _uiState.update { it.copy(isTestingCloudEndpoint = true, lastCloudTestResult = null) }
        viewModelScope.launch {
            val res = CloudModelDiscovery.testConnection(
                rawEndpoint = endpointUrl,
                provider = provider,
                modelId = modelId.ifBlank { "default" },
                apiKey = effectiveKey.ifBlank { null },
                authType = authType,
                customHeadersRaw = customHeadersJson,
            )
            _uiState.update { it.copy(isTestingCloudEndpoint = false, lastCloudTestResult = res) }
            val toast = if (res.ok) {
                "Test HTTPS réussi (${res.statusCode}) — Latence ${res.latencyMs} ms"
            } else {
                "Échec test (${res.statusCode}) : ${res.message.take(100)}"
            }
            _messages.tryEmit(toast)
        }
    }

    fun updateAdvancedAiOptions(
        authType: AiAuthType,
        customHeadersJson: String,
        temperature: Float,
        maxTokens: Int,
        useJsonFormat: Boolean,
    ) {
        viewModelScope.launch {
            settingsStore.setAiAdvancedOptions(
                authTypeId = authType.id,
                customHeadersJson = customHeadersJson,
                temperature = temperature,
                maxTokens = maxTokens,
                useJsonFormat = useJsonFormat,
            )
            _messages.tryEmit("Options avancées IA enregistrées (${authType.label}, T=$temperature).")
        }
    }

    fun addFallbackNode(node: AiFallbackNode) {
        val current = _uiState.value.fallbackChain
        val updated = current + node
        saveFallbackChainInternal(updated, "Étape « ${node.label} » ajoutée à la chaîne de secours.")
    }

    fun updateFallbackNode(node: AiFallbackNode) {
        val current = _uiState.value.fallbackChain
        val updated = current.map { if (it.id == node.id) node else it }
        saveFallbackChainInternal(updated, "Étape « ${node.label} » mise à jour.")
    }

    fun removeFallbackNode(nodeId: String) {
        val current = _uiState.value.fallbackChain
        val target = current.firstOrNull { it.id == nodeId }
        val updated = current.filterNot { it.id == nodeId }
        apiKeyVault.deleteKey("fallback_node_$nodeId")
        saveFallbackChainInternal(updated, "Étape « ${target?.label ?: nodeId} » retirée.")
    }

    fun moveFallbackNode(nodeId: String, moveUp: Boolean) {
        val list = _uiState.value.fallbackChain.toMutableList()
        val idx = list.indexOfFirst { it.id == nodeId }
        if (idx < 0) return
        val targetIdx = if (moveUp) idx - 1 else idx + 1
        if (targetIdx !in list.indices) return
        val item = list.removeAt(idx)
        list.add(targetIdx, item)
        saveFallbackChainInternal(list, "Ordre du fallback mis à jour.")
    }

    fun toggleFallbackNodeEnabled(nodeId: String) {
        val current = _uiState.value.fallbackChain
        val updated = current.map { if (it.id == nodeId) it.copy(enabled = !it.enabled) else it }
        saveFallbackChainInternal(updated, null)
    }

    fun saveFallbackNodeApiKey(nodeId: String, rawKey: String) {
        try {
            val vaultKey = "fallback_node_$nodeId"
            apiKeyVault.saveKey(vaultKey, rawKey)
            val current = _uiState.value.fallbackChain
            val updated = current.map { if (it.id == nodeId) it.copy(apiKeyAlias = vaultKey) else it }
            saveFallbackChainInternal(updated, "Clé de l'étape chiffrée dans Android Keystore.")
        } catch (err: Throwable) {
            AppErrorLog.error("Keystore", "Échec sauvegarde clé nœud de repli ($nodeId)", err)
            _messages.tryEmit("Erreur Keystore lors de la sauvegarde de la clé du nœud.")
        }
    }

    fun deleteFallbackNodeApiKey(nodeId: String) {
        val vaultKey = "fallback_node_$nodeId"
        apiKeyVault.deleteKey(vaultKey)
        val current = _uiState.value.fallbackChain
        val updated = current.map { if (it.id == nodeId) it.copy(apiKeyAlias = null) else it }
        saveFallbackChainInternal(updated, "Clé de l'étape supprimée du Keystore.")
    }

    fun addPresetToFallbackChain(preset: CloudEndpointPreset) {
        val newNode = AiFallbackNode(
            id = UUID.randomUUID().toString(),
            label = preset.label,
            provider = preset.provider,
            endpointUrl = preset.endpoint,
            modelId = preset.defaultModel,
            enabled = true,
            authType = preset.authType,
        )
        addFallbackNode(newNode)
    }

    private fun saveFallbackChainInternal(list: List<AiFallbackNode>, toast: String?) {
        viewModelScope.launch {
            settingsStore.setAiFallbackChain(list)
            _uiState.update { it.copy(fallbackChain = list) }
            if (toast != null) _messages.tryEmit(toast)
        }
    }

    fun updateLibrarySampleMetadata(
        item: SampleItem,
        newName: String,
        newCategory: SampleCategory,
        newTags: List<String>,
    ) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val updated = item.copy(
                    name = newName.trim().ifBlank { item.name }.take(80),
                    category = newCategory,
                    tags = newTags.joinToString(", ").take(120),
                )
                sampleLibrary.updateSample(updated)
                _messages.tryEmit("Métadonnées de « ${updated.name} » mises à jour.")
            } catch (e: Throwable) {
                _messages.tryEmit(e.message ?: "Erreur lors de la mise à jour.")
            }
        }
    }

    fun previewTrimmedSample(
        item: SampleItem,
        startFrac: Float,
        endFrac: Float,
        normalize: Boolean,
    ) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                var pcm = sampleLibrary.loadSamplePcm(item, audioEngine.currentSampleRate)
                pcm = AudioSampleProcessor.trimNormalized(pcm, startFrac, endFrac)
                if (normalize) pcm = AudioSampleProcessor.normalizePeak(pcm)
                audioEngine.previewSample(pcm)
            } catch (e: Throwable) {
                _messages.tryEmit(e.message ?: "Impossible de pré-écouter la découpe.")
            }
        }
    }

    private fun buildLibrarySummaryForAi(samples: List<SampleItem>, limit: Int = 36): List<String> {
        if (samples.isEmpty()) return emptyList()
        val ranked = samples.sortedWith(
            compareByDescending<SampleItem> { it.isFavorite }
                .thenByDescending { it.source != SampleSource.FACTORY }
                .thenBy { it.category.ordinal },
        )
        // Assure une diversité de catégories avant de compléter jusqu'à [limit]
        val picked = LinkedHashMap<String, SampleItem>()
        SampleCategory.selectableCategories.forEach { cat ->
            if (picked.size >= limit) return@forEach
            ranked.firstOrNull { it.category == cat && it.id !in picked }?.let { picked[it.id] = it }
        }
        ranked.forEach { item ->
            if (picked.size >= limit) return@forEach
            picked.putIfAbsent(item.id, item)
        }
        return picked.values.map { item ->
            val favFlag = if (item.isFavorite) "1" else "0"
            val cleanTags = item.tags.replace("|", " ").take(48)
            "${item.id}|${item.name.replace("|", " ")}|${item.category.id}|$cleanTags|$favFlag"
        }
    }

    fun loadWaveformPreview(item: SampleItem) {
        if (_uiState.value.waveformPreviews.containsKey(item.id)) return
        if (!inFlightWaveforms.add(item.id)) return
        viewModelScope.launch(waveformDispatcher) {
            try {
                val pcm = sampleLibrary.loadSamplePcm(item, audioEngine.currentSampleRate)
                val waveform = AudioSampleProcessor.computeWaveformPreview(pcm, bins = 48)
                _uiState.update { st ->
                    val base = if (st.waveformPreviews.size >= 128) {
                        st.waveformPreviews.entries.drop(1).associate { it.key to it.value }
                    } else {
                        st.waveformPreviews
                    }
                    st.copy(waveformPreviews = base + (item.id to waveform))
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (err: Throwable) {
                AppErrorLog.warn("Library", "Impossible de calculer la forme d'onde (${item.id})", err.message.orEmpty())
            } finally {
                inFlightWaveforms.remove(item.id)
            }
        }
    }

    // ---- Phase 6 : Créer (12 styles), Variation & Scène Live ----

    fun applyStyleTemplate(style: StyleTemplate, autoPlay: Boolean) {
        restorePerfMasterSlotIfNeeded()
        commitProjectChange("Style : ${style.name}", reloadKit = true) { proj ->
            StyleTemplates.applyStyle(proj, style)
        }
        _uiState.update {
            it.copy(
                activeStyleId = style.id,
                activePerformanceFxId = null,
            )
        }
        if (autoPlay && !audioStats.value.isPlaying) {
            audioEngine.setPlaying(true, withCountIn = false)
        }
        _messages.tryEmit("Style « ${style.name} » prêt (${style.bpm} BPM).")
    }

    fun applyStarterStyleById(styleId: String) {
        val style = StyleTemplates.allStyles.firstOrNull { it.id.contains(styleId, ignoreCase = true) }
            ?: StyleTemplates.allStyles.firstOrNull()
            ?: return
        applyStyleTemplate(style, autoPlay = true)
    }

    fun applyStyleVariation() {
        commitProjectChange("Variation rythmique & mélodique") { proj ->
            StyleTemplates.createVariation(proj)
        }
        _messages.tryEmit("Variation générée sur le pattern actif.")
    }

    fun captureLiveScene(index: Int) {
        val current = _uiState.value.project
        val target = current.liveScenes.firstOrNull { it.index == index } ?: return
        val captured = LiveSceneController.capture(current, index, target.name)
        commitProjectChange("Scène sauvegardée : ${target.name}") { proj ->
            proj.copy(liveScenes = proj.liveScenes.map { if (it.index == index) captured else it })
        }
        _uiState.update { it.copy(activeLiveSceneIndex = index) }
        _messages.tryEmit("Scène « ${target.name} » capturée (${captured.bpm} BPM).")
    }

    fun triggerLiveScene(index: Int) {
        val current = _uiState.value.project
        val scene = current.liveScenes.firstOrNull { it.index == index } ?: return
        if (!scene.populated) {
            captureLiveScene(index)
            return
        }
        restorePerfMasterSlotIfNeeded()
        commitProjectChange("Scène : ${scene.name}", recordUndo = false) { proj ->
            LiveSceneController.apply(proj, scene)
        }
        _uiState.update {
            it.copy(
                activeLiveSceneIndex = index,
                activePerformanceFxId = null,
            )
        }
    }

    fun toggleBusMute(bus: MixerBus) {
        updateMixerChannel(bus) { ch -> ch.copy(muted = !ch.muted) }
    }

    fun togglePerformanceFx(fx: LivePerformanceFx) {
        val currentlyActive = _uiState.value.activePerformanceFxId
        if (currentlyActive == fx.id) {
            restorePerfMasterSlotIfNeeded()
            _uiState.update { it.copy(activePerformanceFxId = null) }
            return
        }
        // Restaure d'abord un éventuel autre FX de performance temporaire
        restorePerfMasterSlotIfNeeded()

        commitProjectChange("FX Live : ${fx.label}", recordUndo = false) { proj ->
            val currentList = proj.fxRack[fx.bus].orEmpty().toMutableList()
            if (currentList.isEmpty()) return@commitProjectChange proj
            val targetIdx = currentList.indexOfFirst { it.type == fx.fxType }
                .takeIf { it >= 0 }
                ?: currentList.lastIndex
            savedPerfMasterSlot = targetIdx to currentList[targetIdx]
            currentList[targetIdx] = currentList[targetIdx].copy(
                type = fx.fxType,
                bypass = false,
                p1 = fx.p1,
                p2 = fx.p2,
                mix = fx.mix,
            )
            val newRack = proj.fxRack.toMutableMap()
            newRack[fx.bus] = currentList
            proj.copy(fxRack = newRack)
        }
        _uiState.update { it.copy(activePerformanceFxId = fx.id) }
    }

    private fun restorePerfMasterSlotIfNeeded() {
        val saved = savedPerfMasterSlot ?: return
        savedPerfMasterSlot = null
        val (idx, origSlot) = saved
        commitProjectChange("Fin FX Live", recordUndo = false) { proj ->
            val list = proj.fxRack[MixerBus.MASTER].orEmpty().toMutableList()
            if (idx !in list.indices) return@commitProjectChange proj
            list[idx] = origSlot
            val newRack = proj.fxRack.toMutableMap()
            newRack[MixerBus.MASTER] = list
            proj.copy(fxRack = newRack)
        }
    }

    // ---- Phase 7 : Exports Audio WAV, MIDI (.mid), Projet JSON & MIDI temps réel ----

    private fun handleIncomingMidiEvent(event: ParsedMidiEvent, target: MidiTargetInstrument) {
        when (event) {
            is ParsedMidiEvent.NoteOn -> {
                val vel = (event.velocity / 127f).coerceIn(0.1f, 1f)
                when {
                    event.channel == 9 || target == MidiTargetInstrument.DRUMS -> {
                        val gmIdx = MidiFileCodec.GM_DRUM_MAP.indexOf(event.note)
                        val padIdx = if (gmIdx >= 0) gmIdx else (event.note % 16)
                        audioEngine.triggerPad(padIdx, vel)
                    }
                    target == MidiTargetInstrument.BASS -> {
                        audioEngine.bassNoteOn(event.note.coerceIn(24, 64), 0f, vel, vel > 0.85f, false)
                    }
                    target == MidiTargetInstrument.SYNTH -> {
                        audioEngine.synthNoteOn(event.note.coerceIn(24, 96), 0f, vel)
                    }
                }
            }
            is ParsedMidiEvent.NoteOff -> {
                when (target) {
                    MidiTargetInstrument.BASS -> audioEngine.bassNoteOff()
                    MidiTargetInstrument.SYNTH -> audioEngine.synthNoteOff(event.note.coerceIn(24, 96))
                    MidiTargetInstrument.DRUMS -> Unit
                }
            }
            is ParsedMidiEvent.ControlChange -> {
                val norm = (event.value / 127f).coerceIn(0f, 1f)
                when (event.controller) {
                    1 -> setMacroValue(2, norm)  // Mod wheel → Filtre Synth
                    74 -> setMacroValue(0, norm) // Cutoff CC74 → Filtre Basse
                    71 -> setMacroValue(1, norm) // CC71 → Drive Basse
                }
            }
            ParsedMidiEvent.TransportStart -> audioEngine.setPlaying(true, withCountIn = false)
            ParsedMidiEvent.TransportStop -> audioEngine.stopAndReset()
        }
    }

    fun refreshMidiDevices() = midiController.refreshDevices()
    fun connectMidiDevice(deviceId: Int) = midiController.connect(deviceId)
    fun disconnectMidiDevice() = midiController.disconnect()
    fun setMidiTarget(target: MidiTargetInstrument) = midiController.setTarget(target)

    fun exportProjectToWav(
        uri: Uri,
        bitDepth: WavBitDepth,
        stem: ExportStem,
        scope: ExportScope,
        repeatCount: Int,
        includeTail: Boolean = true,
    ) {
        val snapshot = _uiState.value.project
        val clipCache = arrangerSamplePcmCache.toMap()
        _uiState.update { it.copy(isExporting = true, exportProgress = 0f, lastExportSummary = null) }
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                val customPadSamples = audioEngine.getCustomPadSamplesSnapshot()
                app.contentResolver.openOutputStream(uri)?.use { out ->
                    WavEncoder.renderProjectToWav(
                        project = snapshot,
                        output = out,
                        sampleRate = audioEngine.currentSampleRate,
                        bitDepth = bitDepth,
                        stem = stem,
                        scope = scope,
                        repeatCount = repeatCount,
                        customPadSamples = customPadSamples,
                        includeTail = includeTail,
                        audioPcmBySampleId = clipCache,
                        onProgress = { p -> _uiState.update { st -> st.copy(exportProgress = p) } },
                    )
                } ?: error("Impossible d'ouvrir le fichier de destination.")
            }.onSuccess { res ->
                val kb = (res.bytesWritten / 1024L).coerceAtLeast(1L)
                val durStr = String.format(java.util.Locale.FRANCE, "%.1f s", res.durationSec)
                val summary = "WAV exporté (${stem.label} · ${bitDepth.bits}-bit) : $durStr, $kb Ko."
                _uiState.update { it.copy(isExporting = false, exportProgress = 1f, lastExportSummary = summary) }
                _messages.tryEmit(summary)
            }.onFailure { err ->
                val msg = "Échec export WAV : ${err.localizedMessage ?: "erreur d'écriture"}"
                _uiState.update { it.copy(isExporting = false, lastExportSummary = msg) }
                _messages.tryEmit(msg)
            }
        }
    }

    fun exportAllStemsZip(
        uri: Uri,
        bitDepth: WavBitDepth,
        scope: ExportScope,
        repeatCount: Int,
        includeTail: Boolean = true,
    ) {
        val snapshot = _uiState.value.project
        val clipCache = arrangerSamplePcmCache.toMap()
        _uiState.update { it.copy(isExporting = true, exportProgress = 0f, lastExportSummary = null) }
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                val customPadSamples = audioEngine.getCustomPadSamplesSnapshot()
                app.contentResolver.openOutputStream(uri)?.use { out ->
                    WavEncoder.renderStemsZip(
                        project = snapshot,
                        output = out,
                        baseName = snapshot.name,
                        sampleRate = audioEngine.currentSampleRate,
                        bitDepth = bitDepth,
                        scope = scope,
                        repeatCount = repeatCount,
                        customPadSamples = customPadSamples,
                        includeTail = includeTail,
                        audioPcmBySampleId = clipCache,
                        onProgress = { p -> _uiState.update { st -> st.copy(exportProgress = p) } },
                    )
                } ?: error("Impossible d'ouvrir l'archive ZIP de destination.")
            }.onSuccess { (bytesTotal, durationSec) ->
                val kb = (bytesTotal / 1024L).coerceAtLeast(1L)
                val durStr = String.format(java.util.Locale.FRANCE, "%.1f s", durationSec)
                val summary = "4 stems WAV exportés en ZIP (${bitDepth.bits}-bit) : $durStr, $kb Ko non compressé."
                _uiState.update { it.copy(isExporting = false, exportProgress = 1f, lastExportSummary = summary) }
                _messages.tryEmit(summary)
            }.onFailure { err ->
                val msg = "Échec export stems ZIP : ${err.localizedMessage ?: "erreur d'écriture"}"
                AppErrorLog.error("export", msg, err)
                _uiState.update { it.copy(isExporting = false, lastExportSummary = msg) }
                _messages.tryEmit(msg)
            }
        }
    }

    fun exportArrangerAudio(
        uri: Uri,
        formatId: String,
        stem: com.example.export.ArrangerExportStem,
        bitDepth: WavBitDepth = WavBitDepth.PCM_16,
        exactDuration: Boolean = true,
    ) {
        val snapshot = _uiState.value.project
        val clipCache = arrangerSamplePcmCache.toMap()
        val sr = audioEngine.currentSampleRate
        _uiState.update { it.copy(isExporting = true, exportProgress = 0f, lastExportSummary = null) }
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                val customPadSamples = audioEngine.getCustomPadSamplesSnapshot()
                when (formatId.lowercase()) {
                    "flac" -> {
                        val (pcm16, renderRes) = WavEncoder.renderArrangementPcm16(
                            project = snapshot,
                            sampleRate = sr,
                            stem = stem,
                            scope = ExportScope.FULL_SONG,
                            customPadSamples = customPadSamples,
                            includeTail = !exactDuration,
                            audioPcmBySampleId = clipCache,
                            onProgress = { p -> _uiState.update { st -> st.copy(exportProgress = p * 0.7f) } },
                        )
                        val flacBytes = app.contentResolver.openOutputStream(uri)?.use { out ->
                            com.example.export.FlacEncoder.encodePcm16Stereo(
                                interleavedPcm = pcm16,
                                sampleRate = sr,
                                output = out,
                                onProgress = { p -> _uiState.update { st -> st.copy(exportProgress = 0.7f + p * 0.3f) } },
                            )
                        } ?: error("Impossible d'ouvrir le fichier FLAC.")
                        Triple(flacBytes, renderRes.durationSec, "FLAC (${stem.label})")
                    }
                    "aac" -> {
                        val (pcm16, renderRes) = WavEncoder.renderArrangementPcm16(
                            project = snapshot,
                            sampleRate = sr,
                            stem = stem,
                            scope = ExportScope.FULL_SONG,
                            customPadSamples = customPadSamples,
                            includeTail = !exactDuration,
                            audioPcmBySampleId = clipCache,
                            onProgress = { p -> _uiState.update { st -> st.copy(exportProgress = p * 0.7f) } },
                        )
                        val aacBytes = app.contentResolver.openOutputStream(uri)?.use { out ->
                            com.example.export.AndroidAacEncoder.encodePcm16StereoToM4a(
                                context = app,
                                interleavedPcm = pcm16,
                                sampleRate = sr,
                                output = out,
                                onProgress = { p -> _uiState.update { st -> st.copy(exportProgress = 0.7f + p * 0.3f) } },
                            )
                        } ?: error("Impossible d'ouvrir le fichier AAC (.m4a).")
                        Triple(aacBytes, renderRes.durationSec, "AAC .m4a (${stem.label})")
                    }
                    else -> {
                        val res = app.contentResolver.openOutputStream(uri)?.use { out ->
                            WavEncoder.renderProjectToWav(
                                project = snapshot,
                                output = out,
                                sampleRate = sr,
                                bitDepth = bitDepth,
                                stem = ExportStem.MASTER,
                                scope = ExportScope.FULL_SONG,
                                customPadSamples = customPadSamples,
                                includeTail = !exactDuration,
                                audioPcmBySampleId = clipCache,
                                arrangerStem = stem,
                                onProgress = { p -> _uiState.update { st -> st.copy(exportProgress = p) } },
                            )
                        } ?: error("Impossible d'ouvrir le fichier WAV.")
                        Triple(res.bytesWritten, res.durationSec, "WAV ${bitDepth.bits}-bit (${stem.label})")
                    }
                }
            }.onSuccess { (bytes, durSec, label) ->
                val kb = (bytes / 1024L).coerceAtLeast(1L)
                val durStr = String.format(java.util.Locale.FRANCE, "%.1f s", durSec)
                val summary = "$label exporté : $durStr, $kb Ko."
                _uiState.update { it.copy(isExporting = false, exportProgress = 1f, lastExportSummary = summary) }
                _messages.tryEmit(summary)
            }.onFailure { err ->
                val msg = "Échec export audio : ${err.localizedMessage ?: "erreur"}"
                AppErrorLog.error("export", msg, err)
                _uiState.update { it.copy(isExporting = false, lastExportSummary = msg) }
                _messages.tryEmit(msg)
            }
        }
    }

    fun exportArrangerStemsZip(
        uri: Uri,
        bitDepth: WavBitDepth = WavBitDepth.PCM_16,
        exactDuration: Boolean = true,
    ) {
        val snapshot = _uiState.value.project
        val clipCache = arrangerSamplePcmCache.toMap()
        _uiState.update { it.copy(isExporting = true, exportProgress = 0f, lastExportSummary = null) }
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                val customPadSamples = audioEngine.getCustomPadSamplesSnapshot()
                app.contentResolver.openOutputStream(uri)?.use { out ->
                    WavEncoder.renderArrangerStemsZip(
                        project = snapshot,
                        output = out,
                        baseName = snapshot.name,
                        sampleRate = audioEngine.currentSampleRate,
                        bitDepth = bitDepth,
                        customPadSamples = customPadSamples,
                        includeTail = !exactDuration,
                        audioPcmBySampleId = clipCache,
                        onProgress = { p -> _uiState.update { st -> st.copy(exportProgress = p) } },
                    )
                } ?: error("Impossible d'ouvrir l'archive ZIP de destination.")
            }.onSuccess { (bytesTotal, durationSec) ->
                val kb = (bytesTotal / 1024L).coerceAtLeast(1L)
                val durStr = String.format(java.util.Locale.FRANCE, "%.1f s", durationSec)
                val summary = "Toutes les pistes (${com.example.export.ArrangerExportStem.entries.size} WAV) exportées en ZIP : $durStr, $kb Ko."
                _uiState.update { it.copy(isExporting = false, exportProgress = 1f, lastExportSummary = summary) }
                _messages.tryEmit(summary)
            }.onFailure { err ->
                val msg = "Échec export pistes séparées : ${err.localizedMessage ?: "erreur"}"
                AppErrorLog.error("export", msg, err)
                _uiState.update { it.copy(isExporting = false, lastExportSummary = msg) }
                _messages.tryEmit(msg)
            }
        }
    }

    fun exportArrangerMidi(uri: Uri) {
        val snapshot = _uiState.value.project
        _uiState.update { it.copy(isExporting = true, exportProgress = 0.2f) }
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                val bytes = MidiFileCodec.encodeArrangement(snapshot)
                require(bytes.isNotEmpty()) { "Aucun événement MIDI à exporter." }
                app.contentResolver.openOutputStream(uri)?.use { it.write(bytes) }
                    ?: error("Impossible d'ouvrir le fichier MIDI.")
                bytes.size
            }.onSuccess { size ->
                val summary = "MIDI arrangement complet exporté (${size} octets, marqueurs de sections + toutes pistes)."
                _uiState.update { it.copy(isExporting = false, exportProgress = 1f, lastExportSummary = summary) }
                _messages.tryEmit(summary)
            }.onFailure { err ->
                val msg = "Échec export MIDI arrangement : ${err.localizedMessage ?: "erreur"}"
                _uiState.update { it.copy(isExporting = false, lastExportSummary = msg) }
                _messages.tryEmit(msg)
            }
        }
    }

    fun exportProjectToMidi(uri: Uri) {
        val snapshot = _uiState.value.project
        _uiState.update { it.copy(isExporting = true, exportProgress = 0.2f) }
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                val bytes = MidiFileCodec.encodeProject(snapshot)
                require(bytes.isNotEmpty()) { "Aucun pattern actif à exporter." }
                app.contentResolver.openOutputStream(uri)?.use { it.write(bytes) }
                    ?: error("Impossible d'ouvrir le fichier MIDI.")
                bytes.size
            }.onSuccess { size ->
                val summary = "MIDI exporté (${size} octets, 4 pistes : Meta, Batterie, Basse, Synthé)."
                _uiState.update { it.copy(isExporting = false, exportProgress = 1f, lastExportSummary = summary) }
                _messages.tryEmit(summary)
            }.onFailure { err ->
                val msg = "Échec export MIDI : ${err.localizedMessage ?: "erreur"}"
                _uiState.update { it.copy(isExporting = false, lastExportSummary = msg) }
                _messages.tryEmit(msg)
            }
        }
    }

    fun importMidiFromUri(uri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                val bytes = app.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                    ?: error("Impossible de lire le fichier MIDI.")
                MidiFileCodec.parseMidi(bytes, _uiState.value.project.bassParams.rootNote).getOrThrow()
            }.onSuccess { score ->
                withContext(Dispatchers.Main) {
                    commitProjectChange("Import MIDI (${score.totalEvents} notes)") { proj ->
                        val pat = proj.activePattern ?: return@commitProjectChange proj
                        val tracks = pat.tracks.toMutableList()
                        if (score.drumHits.isNotEmpty()) {
                            score.drumHits.forEach { (padIdx, stepIdx, vel) ->
                                if (padIdx in tracks.indices && stepIdx in 0 until tracks[padIdx].steps.size) {
                                    val steps = tracks[padIdx].steps.toMutableList()
                                    steps[stepIdx] = steps[stepIdx].copy(active = true, velocity = vel)
                                    tracks[padIdx] = tracks[padIdx].copy(steps = steps)
                                }
                            }
                        }
                        val updatedPat = pat.copy(tracks = tracks)
                        val newBass = if (score.bassHits.isNotEmpty()) {
                            val bSteps = proj.bassPattern.steps.toMutableList()
                            score.bassHits.forEach { b -> if (b.index in bSteps.indices) bSteps[b.index] = b }
                            proj.bassPattern.copy(steps = bSteps)
                        } else proj.bassPattern
                        val newSynth = if (score.synthHits.isNotEmpty()) {
                            val sSteps = proj.synthPattern.steps.toMutableList()
                            score.synthHits.forEach { s -> if (s.index in sSteps.indices) sSteps[s.index] = s }
                            proj.synthPattern.copy(steps = sSteps)
                        } else proj.synthPattern
                        proj.copy(
                            bpm = score.bpm ?: proj.bpm,
                            patterns = proj.patterns.map { if (it.id == updatedPat.id) updatedPat else it },
                            bassPattern = newBass,
                            synthPattern = newSynth,
                        )
                    }
                    val summary = "MIDI importé : ${score.totalEvents} note(s)" + (score.bpm?.let { " · $it BPM" } ?: "") + "."
                    _uiState.update { it.copy(lastExportSummary = summary) }
                    _messages.tryEmit(summary)
                }
            }.onFailure { err ->
                _messages.tryEmit("Échec import MIDI : ${err.localizedMessage ?: "fichier invalide"}")
            }
        }
    }

    fun exportProjectToJson(uri: Uri) {
        val snapshot = _uiState.value.project
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                val json = ProjectJsonCodec.encode(snapshot)
                app.contentResolver.openOutputStream(uri)?.use { it.write(json.toByteArray(Charsets.UTF_8)) }
                    ?: error("Impossible d'ouvrir le fichier JSON.")
                json.length
            }.onSuccess { len ->
                val summary = "Projet JSON sauvegardé (${(len / 1024).coerceAtLeast(1)} Ko, sans aucune clé API)."
                _uiState.update { it.copy(lastExportSummary = summary) }
                _messages.tryEmit(summary)
            }.onFailure { err ->
                _messages.tryEmit("Échec export JSON : ${err.localizedMessage ?: "erreur"}")
            }
        }
    }

    fun importProjectFromJson(uri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                val text = app.contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
                    ?: error("Impossible de lire le fichier JSON.")
                ProjectJsonCodec.decode(text).getOrThrow()
            }.onSuccess { imported ->
                repository.saveProject(imported)
                settingsStore.setLastProjectId(imported.id)
                audioEngine.clearAllCustomPadSamples()
                withContext(Dispatchers.Main) {
                    synchronized(projectLock) {
                        undoRedo.clear()
                        syncUndoStateLocked(imported)
                    }
                    applyProjectToEngine(imported, reloadKit = true)
                    restoreCustomPadSamplesFromLibrary(imported.pads)
                    val summary = "Projet « ${imported.name} » importé (${imported.bpm} BPM, ${imported.patterns.size} pattern(s))."
                    _uiState.update {
                        it.copy(
                            lastExportSummary = summary,
                            pendingAiPlan = null,
                            lastAppliedAiPlan = null,
                        )
                    }
                    _messages.tryEmit(summary)
                }
            }.onFailure { err ->
                _messages.tryEmit("Échec import JSON : ${err.localizedMessage ?: "fichier invalide"}")
            }
        }
    }

    // ---- Consolidation Phase 3, 6 & 7 : Thèmes, Profils IA, Scan Local, Profil Portable, Journal & Wiki ----

    fun dismissSplashOverlay() {
        _uiState.update { it.copy(showSplashOverlay = false) }
    }

    fun setShowWikiSheet(show: Boolean) {
        _uiState.update { it.copy(showWikiSheet = show, speedDialOpen = false) }
    }

    fun setShowAboutDialog(show: Boolean) {
        _uiState.update { it.copy(showAboutDialog = show, speedDialOpen = false) }
    }

    fun setThemeId(themeId: String) {
        val valid = ThemeCatalog.byId(themeId)
        viewModelScope.launch { settingsStore.setThemeId(valid.id) }
        _uiState.update { it.copy(themeId = valid.id) }
        _messages.tryEmit("Thème actif : ${valid.displayName}")
    }

    fun setTextScaleFactor(scale: Float) {
        val clamped = scale.coerceIn(0.9f, 1.25f)
        viewModelScope.launch { settingsStore.setTextScaleFactor(clamped) }
        _uiState.update { it.copy(textScaleFactor = clamped) }
    }

    fun setLowPowerMode(enabled: Boolean) {
        viewModelScope.launch { settingsStore.setLowPowerMode(enabled) }
        _uiState.update { it.copy(lowPowerMode = enabled) }
        _messages.tryEmit(if (enabled) "Mode Éco batterie activé (effets réduits)." else "Mode visuel complet activé.")
    }

    fun setAiSystemPromptOverride(prompt: String) {
        viewModelScope.launch { settingsStore.setAiSystemPromptOverride(prompt) }
        _messages.tryEmit("Instructions IA personnalisées enregistrées.")
    }

    fun setAiStreamingEnabled(enabled: Boolean) {
        viewModelScope.launch { settingsStore.setAiStreamingEnabled(enabled) }
    }

    fun setAiFallbackStrategy(strategy: AiFallbackStrategy) {
        viewModelScope.launch { settingsStore.setAiFallbackStrategy(strategy) }
        _messages.tryEmit("Stratégie fallback : ${strategy.label}")
    }

    fun clearAiHistory() {
        _uiState.update { it.copy(aiHistory = emptyList(), lastAppliedAiPlan = null) }
        _messages.tryEmit("Historique IA effacé.")
    }

    fun saveAiApiProfile(
        name: String,
        provider: AiProviderType,
        endpointUrl: String,
        modelId: String,
        authType: AiAuthType,
        customHeadersJson: String,
        temperature: Float,
        maxTokens: Int,
        useJsonFormat: Boolean,
    ) {
        val cleanName = name.trim().ifBlank { modelId.ifBlank { provider.label }.take(28) }
        val profile = AiApiProfile(
            id = UUID.randomUUID().toString(),
            name = cleanName,
            provider = provider,
            endpointUrl = endpointUrl.trim(),
            modelId = modelId.trim(),
            authType = authType,
            customHeadersJson = customHeadersJson.trim(),
            temperature = temperature.coerceIn(0f, 1.5f),
            maxTokens = maxTokens.coerceIn(128, 8192),
            useJsonResponseFormat = useJsonFormat,
            updatedAtMs = System.currentTimeMillis(),
        )
        val updated = listOf(profile) + _uiState.value.aiApiProfiles.filterNot {
            it.name.equals(cleanName, ignoreCase = true)
        }.take(19)
        viewModelScope.launch {
            settingsStore.setAiApiProfiles(updated, activeProfileId = profile.id)
        }
        _uiState.update { it.copy(aiApiProfiles = updated, activeAiProfileId = profile.id) }
        _messages.tryEmit("Profil API « $cleanName » sauvegardé.")
    }

    fun applyAiApiProfile(profile: AiApiProfile) {
        viewModelScope.launch {
            val s = _uiState.value.settings
            settingsStore.setAiConfig(profile.provider.id, profile.endpointUrl, profile.modelId, s.aiAutoFallback)
            settingsStore.setAiAdvancedOptions(
                authTypeId = profile.authType.id,
                customHeadersJson = profile.customHeadersJson,
                temperature = profile.temperature,
                maxTokens = profile.maxTokens,
                useJsonFormat = profile.useJsonResponseFormat,
            )
            settingsStore.setActiveAiProfileId(profile.id)
        }
        _uiState.update { it.copy(activeAiProfileId = profile.id) }
        _messages.tryEmit("Profil « ${profile.name} » activé.")
    }

    fun deleteAiApiProfile(profileId: String) {
        val updated = _uiState.value.aiApiProfiles.filterNot { it.id == profileId }
        val nextActive = if (_uiState.value.activeAiProfileId == profileId) "" else _uiState.value.activeAiProfileId
        viewModelScope.launch {
            settingsStore.setAiApiProfiles(updated, activeProfileId = nextActive)
        }
        _uiState.update { it.copy(aiApiProfiles = updated, activeAiProfileId = nextActive) }
        _messages.tryEmit("Profil API supprimé.")
    }

    fun scanLocalDevicePorts() {
        if (_uiState.value.isScanningLocalPorts) return
        _uiState.update { it.copy(isScanningLocalPorts = true) }
        viewModelScope.launch {
            val hits = LanAiEngine.scanLocalDevicePorts()
            _uiState.update { it.copy(isScanningLocalPorts = false, localPortHits = hits) }
            if (hits.isEmpty()) {
                _messages.tryEmit("Aucun serveur LLM détecté sur 127.0.0.1 (ports 11434, 1234, 8080, 8000, 5000).")
            } else {
                val first = hits.first()
                _messages.tryEmit("${hits.size} port(s) local(aux) détecté(s), ex. :${first.port} (${first.protocol.label}).")
            }
        }
    }

    fun askWikiQuestion(question: String, useAi: Boolean = true) {
        val clean = question.trim()
        if (clean.isEmpty()) {
            _uiState.update { it.copy(wikiAnswer = StudioWikiCatalog.solveOfflineQuestion("")) }
            return
        }
        val cfg = currentAiConfig()
        val offlinePreview = StudioWikiCatalog.solveOfflineQuestion(clean)
        if (!useAi || cfg.provider == AiProviderType.OFFLINE_ONLY) {
            _uiState.update { it.copy(isWikiAiBusy = false, wikiAnswer = offlinePreview) }
            return
        }
        val cloud = aiEngine as? CloudAiEngine
        if (cloud == null) {
            _uiState.update { it.copy(isWikiAiBusy = false, wikiAnswer = offlinePreview) }
            return
        }
        _uiState.update { it.copy(isWikiAiBusy = true) }
        viewModelScope.launch {
            val res = cloud.askTextQuestion(
                question = clean,
                systemContext = StudioWikiCatalog.buildAiSystemContext(),
                config = cfg,
            )
            res.onSuccess { (answerText, srcLabel) ->
                _uiState.update {
                    it.copy(
                        isWikiAiBusy = false,
                        wikiAnswer = WikiAnswer(
                            text = answerText,
                            relatedArticles = offlinePreview.relatedArticles,
                            sourceLabel = "IA · $srcLabel",
                        ),
                    )
                }
            }.onFailure { err ->
                AppErrorLog.warn("Wiki-IA", "Bascule vers Wiki hors ligne", err.message.orEmpty())
                _uiState.update {
                    it.copy(
                        isWikiAiBusy = false,
                        wikiAnswer = offlinePreview.copy(
                            sourceLabel = "Wiki hors ligne (IA indisponible)",
                        ),
                    )
                }
            }
        }
    }

    fun exportPortableProfile(uri: Uri) {
        val s = _uiState.value.settings
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                val profile = com.example.data.PortableProfile.fromSettings(s)
                val json = PortableProfileCodec.encode(profile)
                app.contentResolver.openOutputStream(uri)?.use { it.write(json.toByteArray(Charsets.UTF_8)) }
                    ?: error("Impossible d'écrire le fichier de profil.")
                json.length
            }.onSuccess { len ->
                val msg = "Profil portable MFTH Studio exporté (${(len / 1024).coerceAtLeast(1)} Ko, sans aucune clé API)."
                _uiState.update { it.copy(lastExportSummary = msg) }
                _messages.tryEmit(msg)
            }.onFailure { err ->
                AppErrorLog.error("Profil", "Échec export profil portable", err)
                _messages.tryEmit("Échec export profil : ${err.localizedMessage ?: "erreur"}")
            }
        }
    }

    fun importPortableProfile(uri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                val raw = app.contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
                    ?: error("Impossible de lire le fichier de profil.")
                PortableProfileCodec.decode(raw).getOrThrow()
            }.onSuccess { profile ->
                settingsStore.applyPortableProfile(profile)
                audioEngine.applyAudioProfile(
                    bufferFrames = profile.bufferFrames,
                    lowLatency = profile.lowLatencyMode,
                    burstMultiplier = profile.audioBurstMultiplier,
                )
                audioEngine.setAutoAdaptEnabled(profile.autoAudioAdapt)
                val msg = "Profil portable importé (thème ${ThemeCatalog.byId(profile.themeId).displayName}, ${profile.aiProfiles.size} profil(s) IA)."
                _uiState.update { it.copy(lastExportSummary = msg) }
                _messages.tryEmit(msg)
            }.onFailure { err ->
                AppErrorLog.warn("Profil", "Échec import profil portable", err.message.orEmpty())
                _messages.tryEmit("Échec import profil : ${err.localizedMessage ?: "format invalide"}")
            }
        }
    }

    fun exportErrorLogReport(uri: Uri, appVersion: String) {
        val themeId = _uiState.value.themeId
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                val report = AppErrorLog.exportReport(appVersion = appVersion, themeId = themeId)
                app.contentResolver.openOutputStream(uri)?.use { it.write(report.toByteArray(Charsets.UTF_8)) }
                    ?: error("Impossible d'écrire le journal.")
            }.onSuccess {
                _messages.tryEmit("Journal de diagnostic exporté (clés masquées).")
            }.onFailure { err ->
                _messages.tryEmit("Échec export journal : ${err.localizedMessage ?: "erreur"}")
            }
        }
    }

    fun clearErrorLog() {
        AppErrorLog.clear()
        _messages.tryEmit("Journal interne vidé.")
    }

    override fun onCleared() {
        aiGenerationJob?.cancel()
        transferJob?.cancel()
        midiController.release()
        micRecorder.release()
        super.onCleared()
    }

    companion object {
        const val HF_TOKEN_KEY = "huggingface_token"
    }
}
