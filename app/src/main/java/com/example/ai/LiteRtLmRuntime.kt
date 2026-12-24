package com.example.ai

import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.Contents
import com.google.ai.edge.litertlm.Conversation
import com.google.ai.edge.litertlm.ConversationConfig
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import com.google.ai.edge.litertlm.SamplerConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.Executors

enum class LocalBackendChoice(val id: String, val label: String) {
    AUTO("auto", "Auto (GPU → CPU)"),
    CPU("cpu", "CPU"),
    GPU("gpu", "GPU");

    companion object {
        fun fromId(id: String): LocalBackendChoice = entries.firstOrNull { it.id == id } ?: AUTO
    }
}

data class LocalRuntimeState(
    val loadedModelId: String? = null,
    val loadedModelName: String? = null,
    val loadedModelPath: String? = null,
    val activeBackend: String? = null,
    val isLoading: Boolean = false,
    val isGenerating: Boolean = false,
    val streamingPreview: String = "",
    val lastError: String? = null,
) {
    val isReady: Boolean get() = loadedModelPath != null && !isLoading
}

/**
 * Interface remplaçable pour l'inférence LLM embarquée sur l'appareil.
 */
interface LocalLlmEngine {
    val runtimeState: StateFlow<LocalRuntimeState>
    suspend fun loadModel(
        modelId: String,
        modelName: String,
        absolutePath: String,
        backendChoice: LocalBackendChoice = LocalBackendChoice.AUTO,
    ): Result<String>
    suspend fun unloadModel()
    suspend fun generateRawJson(
        systemPrompt: String,
        userPrompt: String,
        onToken: (String) -> Unit = {},
    ): Result<String>
    fun cancelGeneration()
    fun releaseAll()
}

/**
 * Implémentation réelle du moteur Google LiteRT-LM (com.google.ai.edge.litertlm:litertlm-android:0.18.0).
 * Respecte strictement le contrat officiel :
 * - Un seul thread dédié possède Engine et Conversation (init, streaming, cancel, close).
 * - Aucun chargement sur le thread principal.
 * - Fermeture unique de Conversation puis Engine après arrêt du streaming.
 * - Fichier .litertlm lu uniquement depuis un chemin absolu dans filesDir (jamais assets/).
 */
class LiteRtLmRuntime(
    private val cacheDirPath: String,
) : LocalLlmEngine {

    private val executor = Executors.newSingleThreadExecutor { r ->
        Thread(r, "PulseForge-LiteRT-LM").apply { isDaemon = true }
    }
    private val dispatcher = executor.asCoroutineDispatcher()
    private val scope = CoroutineScope(SupervisorJob() + dispatcher)
    private val mutex = Mutex()

    private var engine: Engine? = null
    private var conversation: Conversation? = null

    private val _runtimeState = MutableStateFlow(LocalRuntimeState())
    override val runtimeState: StateFlow<LocalRuntimeState> = _runtimeState.asStateFlow()

    override suspend fun loadModel(
        modelId: String,
        modelName: String,
        absolutePath: String,
        backendChoice: LocalBackendChoice,
    ): Result<String> = withContext(dispatcher) {
        mutex.withLock {
            val file = File(absolutePath)
            if (!file.exists() || !file.isFile || file.length() <= 0L) {
                val msg = "Fichier modèle introuvable : ${file.name}"
                _runtimeState.update { it.copy(isLoading = false, lastError = msg) }
                return@withLock Result.failure(IllegalArgumentException(msg))
            }
            if (!file.name.lowercase().endsWith(".litertlm")) {
                val msg = "Format non natif pour LiteRT-LM 0.18.0 (${file.extension.uppercase()}). Utilisez un fichier .litertlm (les .gguf fonctionnent via Serveur LAN llama.cpp / Ollama)."
                _runtimeState.update { it.copy(isLoading = false, lastError = msg) }
                return@withLock Result.failure(UnsupportedOperationException(msg))
            }
            if (_runtimeState.value.loadedModelPath == absolutePath && engine != null) {
                return@withLock Result.success(_runtimeState.value.activeBackend ?: "CPU")
            }

            releaseLocked()
            _runtimeState.update { it.copy(isLoading = true, lastError = null, streamingPreview = "") }

            val candidates = when (backendChoice) {
                LocalBackendChoice.AUTO -> listOf("GPU" to Backend.GPU(), "CPU" to Backend.CPU())
                LocalBackendChoice.GPU -> listOf("GPU" to Backend.GPU())
                LocalBackendChoice.CPU -> listOf("CPU" to Backend.CPU())
            }

            var lastErr: Throwable? = null
            for ((label, backend) in candidates) {
                var candidateEngine: Engine? = null
                try {
                    val config = EngineConfig(
                        modelPath = absolutePath,
                        backend = backend,
                        cacheDir = cacheDirPath,
                    )
                    candidateEngine = Engine(config).also { it.initialize() }
                    engine = candidateEngine
                    _runtimeState.value = LocalRuntimeState(
                        loadedModelId = modelId,
                        loadedModelName = modelName,
                        loadedModelPath = absolutePath,
                        activeBackend = label,
                        isLoading = false,
                    )
                    return@withLock Result.success(label)
                } catch (e: CancellationException) {
                    throw e
                } catch (t: Throwable) {
                    // Ne jamais appeler close() sur un engine dont initialize() a échoué
                    candidateEngine = null
                    engine = null
                    lastErr = t
                }
            }

            val errMsg = lastErr?.message?.take(220) ?: "Impossible d'initialiser LiteRT-LM sur cet appareil."
            _runtimeState.update { it.copy(isLoading = false, lastError = errMsg) }
            Result.failure(RuntimeException(errMsg, lastErr))
        }
    }

    override suspend fun unloadModel() = withContext(dispatcher) {
        mutex.withLock {
            releaseLocked()
        }
    }

    override suspend fun generateRawJson(
        systemPrompt: String,
        userPrompt: String,
        onToken: (String) -> Unit,
    ): Result<String> = withContext(dispatcher) {
        mutex.withLock {
            val activeEngine = engine
                ?: return@withLock Result.failure(IllegalStateException("Aucun modèle local .litertlm chargé."))
            if (_runtimeState.value.isGenerating) {
                return@withLock Result.failure(IllegalStateException("Une génération locale est déjà en cours."))
            }

            _runtimeState.update { it.copy(isGenerating = true, streamingPreview = "", lastError = null) }
            var activeConv: Conversation? = null
            try {
                // Conversation fraîche par génération pour éviter la saturation du contexte sur petits LLM
                activeConv = activeEngine.createConversation(
                    ConversationConfig(
                        systemInstruction = Contents.of(systemPrompt),
                        samplerConfig = SamplerConfig(
                            topK = 12,
                            topP = 0.85,
                            temperature = 0.30,
                        ),
                    ),
                )
                conversation = activeConv

                val buffer = StringBuilder(512)
                activeConv.sendMessageAsync(userPrompt).collect { chunk ->
                    val piece = chunk.toString()
                    if (piece.isNotEmpty()) {
                        buffer.append(piece)
                        val preview = if (buffer.length > 600) "…" + buffer.takeLast(599) else buffer.toString()
                        _runtimeState.update { it.copy(streamingPreview = preview) }
                        onToken(piece)
                    }
                }

                Result.success(buffer.toString())
            } catch (e: CancellationException) {
                activeConv?.cancelProcess()
                throw e
            } catch (t: Throwable) {
                val msg = t.message?.take(220) ?: "Erreur d'inférence LiteRT-LM"
                _runtimeState.update { it.copy(lastError = msg) }
                Result.failure(RuntimeException(msg, t))
            } finally {
                try {
                    conversation?.close()
                } catch (_: Throwable) {
                } finally {
                    conversation = null
                    _runtimeState.update { it.copy(isGenerating = false) }
                }
            }
        }
    }

    override fun cancelGeneration() {
        try {
            conversation?.cancelProcess()
        } catch (_: Throwable) {
        }
    }

    private suspend fun releaseLocked() {
        _runtimeState.update { it.copy(loadedModelPath = null, loadedModelId = null, loadedModelName = null, activeBackend = null, isLoading = false) }
        while (_runtimeState.value.isGenerating) {
            try {
                conversation?.cancelProcess()
            } catch (_: Throwable) {
            }
            delay(80)
        }
        try {
            conversation?.close()
        } catch (_: Throwable) {
        } finally {
            conversation = null
        }
        try {
            engine?.close()
        } catch (_: Throwable) {
        } finally {
            engine = null
        }
        _runtimeState.value = LocalRuntimeState()
    }

    override fun releaseAll() {
        executor.execute {
            try {
                conversation?.cancelProcess()
            } catch (_: Throwable) {
            }
            try {
                conversation?.close()
            } catch (_: Throwable) {
            } finally {
                conversation = null
            }
            try {
                engine?.close()
            } catch (_: Throwable) {
            } finally {
                engine = null
            }
            _runtimeState.value = LocalRuntimeState()
        }
        scope.cancel()
        executor.shutdown()
    }
}
