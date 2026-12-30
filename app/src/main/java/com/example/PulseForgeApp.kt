package com.example

import android.app.Application
import com.example.ai.AiEngine
import com.example.ai.AndroidKeyStoreVault
import com.example.ai.ApiKeyVault
import com.example.ai.CloudAiEngine
import com.example.ai.FirebaseGeminiAiEngine
import com.example.ai.LiteRtLmRuntime
import com.example.ai.LocalLlmEngine
import com.example.ai.LocalModelStore
import com.example.audio.AudioEngine
import com.example.audio.AudioTrackEngine
import com.example.core.AppErrorLog
import com.example.data.ProjectRepository
import com.example.data.PulseForgeDatabase
import com.example.data.RoomProjectRepository
import com.example.data.SettingsStore
import com.example.library.RoomSampleLibrary
import com.example.library.SampleLibraryEngine

/**
 * Conteneur léger d'application maintenant le moteur audio et le runtime LiteRT-LM vivants
 * lors des rotations d'écran.
 */
class PulseForgeApp : Application() {
    lateinit var database: PulseForgeDatabase
        private set
    lateinit var repository: ProjectRepository
        private set
    lateinit var sampleLibrary: SampleLibraryEngine
        private set
    lateinit var apiKeyVault: ApiKeyVault
        private set
    lateinit var localModelStore: LocalModelStore
        private set
    lateinit var localLlmEngine: LocalLlmEngine
        private set
    lateinit var firebaseGeminiEngine: FirebaseGeminiAiEngine
        private set
    lateinit var aiEngine: AiEngine
        private set
    lateinit var settingsStore: SettingsStore
        private set
    lateinit var audioEngine: AudioEngine
        private set

    override fun onCreate() {
        super.onCreate()
        AppErrorLog.installUncaughtExceptionHandler()
        AppErrorLog.info("App", "Démarrage MFTH Studio — PulseForge")
        database = PulseForgeDatabase.getInstance(this)
        repository = RoomProjectRepository(database.pulseForgeDao())
        sampleLibrary = RoomSampleLibrary(this, database.pulseForgeDao())
        apiKeyVault = AndroidKeyStoreVault(this)
        localModelStore = LocalModelStore(this)
        localLlmEngine = LiteRtLmRuntime(cacheDir.absolutePath)
        firebaseGeminiEngine = FirebaseGeminiAiEngine()
        aiEngine = CloudAiEngine(apiKeyVault, localLlmEngine, firebaseGeminiEngine)
        settingsStore = SettingsStore(this)
        audioEngine = AudioTrackEngine(this)
        runCatching { audioEngine.start() }
            .onFailure { err -> AppErrorLog.error("Audio", "Échec démarrage moteur audio", err) }
    }

    @Suppress("DEPRECATION")
    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        when {
            level >= TRIM_MEMORY_MODERATE || level == TRIM_MEMORY_BACKGROUND -> {
                // En arrière-plan sous pression mémoire : libère les buffers du runtime IA local
                runCatching { localLlmEngine.cancelGeneration() }
                runCatching { localLlmEngine.releaseAll() }
            }
            level >= TRIM_MEMORY_RUNNING_LOW -> {
                // Pression mémoire active (ex: téléphone 2–4 Go RAM) : interrompt toute génération IA en cours
                runCatching { localLlmEngine.cancelGeneration() }
            }
        }
    }

    override fun onTerminate() {
        runCatching { localLlmEngine.releaseAll() }
        runCatching { audioEngine.release() }
        super.onTerminate()
    }
}
