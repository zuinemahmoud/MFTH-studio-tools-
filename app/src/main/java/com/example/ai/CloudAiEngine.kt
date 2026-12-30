package com.example.ai

import com.example.core.AppErrorLog
import com.example.library.SampleDownloader
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStream
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.ConnectException
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.net.UnknownHostException
import javax.net.ssl.SSLHandshakeException

/**
 * Moteur IA cloud multi-fournisseurs (BYOK chiffré via Android Keystore) avec :
 * - Chaîne de fallback ordonnée illimitée + stratégie bidirectionnelle (Local d'abord / Cloud d'abord)
 * - Streaming SSE temps réel (OpenAI-compat) avec aperçu live
 * - Tentatives automatiques sur erreurs transitoires (429/502/503/504, timeout) et messages en français
 * - Directive système personnalisable + Q&R texte pour le Wiki interactif
 */
class CloudAiEngine(
    private val keyVault: ApiKeyVault,
    private val localRuntime: LocalLlmEngine? = null,
    private val firebaseGemini: FirebaseGeminiAiEngine? = null,
    private val postOverride: ((endpoint: String, body: String, headers: Map<String, String>) -> String)? = null,
) : AiEngine {

    private class HttpStatusException(val statusCode: Int, message: String) : IllegalStateException(message)

    private val _streamingPreview = MutableStateFlow("")
    val streamingPreview: StateFlow<String> = _streamingPreview.asStateFlow()

    override suspend fun generatePlan(
        prompt: String,
        context: StudioAiContext,
        config: AiProviderConfig,
    ): AiPlanResult = withContext(Dispatchers.IO) {
        _streamingPreview.value = ""
        val traces = mutableListOf<String>()

        // Stratégie LOCAL_FIRST : tente d'abord LiteRT-LM puis LAN si configuré avant d'appeler le cloud
        if (config.fallbackStrategy == AiFallbackStrategy.LOCAL_FIRST &&
            config.provider != AiProviderType.LOCAL_RUNTIME &&
            config.provider != AiProviderType.OFFLINE_ONLY
        ) {
            val localRt = runLocalRuntimeNode(prompt, context, config.microScoreMode, "Local prioritaire · LiteRT-LM")
            if (localRt.isSuccess) {
                return@withContext localRt.getOrThrow().copy(usedFallback = false)
            }
            localRt.exceptionOrNull()?.message?.let { traces.add("LiteRT-LM: $it") }

            if (config.lanConfig.baseUrl.isNotBlank() && config.lanConfig.modelId.isNotBlank() &&
                config.provider != AiProviderType.LAN_SERVER
            ) {
                val lanRes = LanAiEngine.generatePlan(prompt, context, config.lanConfig, autoFallback = false)
                if (lanRes.errorMessage == null && lanRes.actions.isNotEmpty()) {
                    return@withContext lanRes.copy(usedFallback = false)
                }
                lanRes.errorMessage?.let { traces.add("LAN: $it") }
            }
        }

        val attempt = runSingleNode(
            prompt = prompt,
            context = context,
            provider = config.provider,
            endpointUrl = config.endpointUrl,
            modelId = config.modelId,
            authType = config.authType,
            customHeadersJson = config.customHeadersJson,
            lanConfig = config.lanConfig,
            temperature = config.temperature,
            maxTokens = config.maxTokens,
            useJsonResponseFormat = config.useJsonResponseFormat,
            microScoreMode = config.microScoreMode,
            systemPromptOverride = config.systemPromptOverride,
            streamingEnabled = config.streamingEnabled,
            keyLookupIds = listOf(config.provider.id),
            sourceLabel = "${config.provider.label}${config.modelId.trim().takeIf { it.isNotEmpty() }?.let { " ($it)" }.orEmpty()}",
            isPrimary = true,
        )

        if (attempt.isSuccess) {
            _streamingPreview.value = ""
            return@withContext attempt.getOrThrow()
        }

        val primaryReason = attempt.exceptionOrNull()?.message ?: "Échec fournisseur principal"
        traces.add(primaryReason)
        AppErrorLog.warn("IA", "Fournisseur principal en échec (${config.provider.id})", primaryReason)

        if (!config.autoFallback) {
            _streamingPreview.value = ""
            return@withContext AiPlanResult(
                summary = "Échec IA (fallback désactivé) : $primaryReason",
                actions = emptyList(),
                sourceLabel = config.provider.label,
                usedFallback = false,
                fallbackReason = primaryReason,
                errorMessage = primaryReason,
            )
        }

        val result = executeFallbackChain(
            prompt = prompt,
            context = context,
            config = config,
            initialTraces = traces,
        )
        _streamingPreview.value = ""
        result
    }

    /**
     * Répond à une question libre (ex. Wiki interactif) via le fournisseur configuré (Mode A ou B).
     * Retourne `Pair(réponseTexte, labelSource)` ou un échec clair pour bascule hors ligne.
     */
    suspend fun askTextQuestion(
        question: String,
        systemContext: String,
        config: AiProviderConfig,
    ): Result<Pair<String, String>> = withContext(Dispatchers.IO) {
        when (config.provider) {
            AiProviderType.OFFLINE_ONLY -> {
                Result.failure(IllegalStateException("Mode hors ligne actif."))
            }
            AiProviderType.FIREBASE_GEMINI -> {
                val engine = firebaseGemini
                    ?: return@withContext Result.failure(IllegalStateException("Firebase AI Logic non initialisé."))
                engine.askTextQuestion(question, systemContext).map { it to "Gemini (Firebase IA)" }
            }
            AiProviderType.LAN_SERVER -> {
                LanAiEngine.askTextQuestion(question, systemContext, config.lanConfig)
                    .map { it to "LAN (${config.lanConfig.modelId})" }
            }
            AiProviderType.LOCAL_RUNTIME -> {
                val rt = localRuntime
                val st = rt?.runtimeState?.value
                if (rt == null || st == null || !st.isReady) {
                    Result.failure(IllegalStateException("Aucun modèle .litertlm chargé."))
                } else {
                    rt.generateRawJson(systemContext, question).map { it to "LiteRT-LM (${st.loadedModelName ?: "local"})" }
                }
            }
            AiProviderType.OPENAI_COMPAT, AiProviderType.GEMINI_COMPAT -> {
                val trimmedEndpoint = config.endpointUrl.trim()
                val urlCheck = SampleDownloader.validateHttpsUrl(trimmedEndpoint)
                if (urlCheck.isFailure) {
                    return@withContext Result.failure(IllegalStateException(urlCheck.exceptionOrNull()?.message ?: "URL HTTPS invalide."))
                }
                if (config.modelId.isBlank()) {
                    return@withContext Result.failure(IllegalStateException("Aucun modèle configuré."))
                }
                val endpoint = CloudModelDiscovery.normalizeChatEndpoint(trimmedEndpoint, config.provider, config.modelId)
                val apiKey = runCatching { keyVault.loadKey(config.provider.id)?.trim() }.getOrNull().orEmpty()
                if (apiKey.isBlank() && config.authType != AiAuthType.NONE && endpointRequiresKey(endpoint, config.provider)) {
                    return@withContext Result.failure(IllegalStateException("Clé API manquante dans le coffre."))
                }
                val headers = CloudModelDiscovery.buildAuthAndCustomHeaders(
                    config.provider,
                    apiKey,
                    config.authType,
                    config.customHeadersJson,
                )
                runCatching {
                    val text = when (config.provider) {
                        AiProviderType.OPENAI_COMPAT -> callOpenAiCompat(
                            endpoint = endpoint,
                            modelId = config.modelId.trim(),
                            headers = headers,
                            systemInstruction = systemContext,
                            userPrompt = question,
                            temperature = 0.35f,
                            maxTokens = 700,
                            useJsonResponseFormat = false,
                            streamingEnabled = false,
                        )
                        else -> callGeminiCompat(
                            endpoint = endpoint,
                            headers = headers,
                            systemInstruction = systemContext,
                            userPrompt = question,
                            temperature = 0.35f,
                            maxTokens = 700,
                            forceJsonMime = false,
                        )
                    }
                    text to "${config.provider.label} (${config.modelId.trim()})"
                }
            }
        }
    }

    private suspend fun executeFallbackChain(
        prompt: String,
        context: StudioAiContext,
        config: AiProviderConfig,
        initialTraces: List<String>,
    ): AiPlanResult {
        val traces = initialTraces.toMutableList()
        var triedLocalRuntime = config.provider == AiProviderType.LOCAL_RUNTIME ||
            config.fallbackStrategy == AiFallbackStrategy.LOCAL_FIRST

        val enabledNodes = config.fallbackChain.filter { it.enabled }
        enabledNodes.forEachIndexed { idx, node ->
            if (node.provider == AiProviderType.LOCAL_RUNTIME) {
                triedLocalRuntime = true
            }
            if (node.provider == AiProviderType.OFFLINE_ONLY) {
                return OfflineMusicalFallback.generatePlan(
                    prompt = prompt,
                    context = context,
                    reason = traces.joinToString(" → "),
                )
            }
            val nodeRes = runSingleNode(
                prompt = prompt,
                context = context,
                provider = node.provider,
                endpointUrl = node.endpointUrl,
                modelId = node.modelId,
                authType = node.authType,
                customHeadersJson = node.customHeadersJson,
                lanConfig = LanServerConfig(
                    protocol = node.lanProtocol,
                    baseUrl = node.endpointUrl,
                    modelId = node.modelId,
                ),
                temperature = node.temperature,
                maxTokens = node.maxTokens,
                useJsonResponseFormat = node.useJsonResponseFormat,
                microScoreMode = config.microScoreMode,
                systemPromptOverride = config.systemPromptOverride,
                streamingEnabled = false,
                keyLookupIds = listOf(node.computedApiKeyAlias(), node.provider.id),
                sourceLabel = "Fallback #${idx + 1} · ${node.label.ifBlank { node.provider.label }}",
                isPrimary = false,
            )
            if (nodeRes.isSuccess) {
                val plan = nodeRes.getOrThrow()
                return plan.copy(
                    usedFallback = true,
                    fallbackReason = traces.joinToString(" → "),
                )
            }
            val err = nodeRes.exceptionOrNull()?.message ?: "échec"
            traces.add("${node.label.ifBlank { node.provider.label }}: $err")
        }

        // Secours croisé Firebase Gemini si configuré en stratégie CLOUD_FIRST et pas encore tenté
        if (config.fallbackStrategy == AiFallbackStrategy.CLOUD_FIRST &&
            config.provider != AiProviderType.FIREBASE_GEMINI &&
            firebaseGemini != null
        ) {
            val fbRes = runSingleNode(
                prompt = prompt,
                context = context,
                provider = AiProviderType.FIREBASE_GEMINI,
                endpointUrl = "",
                modelId = "",
                authType = AiAuthType.NONE,
                customHeadersJson = "",
                lanConfig = config.lanConfig,
                temperature = config.temperature,
                maxTokens = config.maxTokens,
                useJsonResponseFormat = true,
                microScoreMode = config.microScoreMode,
                systemPromptOverride = config.systemPromptOverride,
                streamingEnabled = false,
                keyLookupIds = emptyList(),
                sourceLabel = "Fallback · Gemini Firebase",
                isPrimary = false,
            )
            if (fbRes.isSuccess) {
                return fbRes.getOrThrow().copy(
                    usedFallback = true,
                    fallbackReason = traces.joinToString(" → "),
                )
            }
        }

        // Secours final sur le runtime LiteRT-LM local si pas encore tenté
        if (!triedLocalRuntime) {
            val rtRes = runLocalRuntimeNode(prompt, context, config.microScoreMode, "Fallback LiteRT-LM")
            if (rtRes.isSuccess) {
                return rtRes.getOrThrow().copy(
                    usedFallback = true,
                    fallbackReason = traces.joinToString(" → "),
                )
            }
        }

        return OfflineMusicalFallback.generatePlan(
            prompt = prompt,
            context = context,
            reason = traces.joinToString(" → "),
        )
    }

    private suspend fun runSingleNode(
        prompt: String,
        context: StudioAiContext,
        provider: AiProviderType,
        endpointUrl: String,
        modelId: String,
        authType: AiAuthType,
        customHeadersJson: String,
        lanConfig: LanServerConfig,
        temperature: Float,
        maxTokens: Int,
        useJsonResponseFormat: Boolean,
        microScoreMode: MicroScoreMode,
        systemPromptOverride: String,
        streamingEnabled: Boolean,
        keyLookupIds: List<String>,
        sourceLabel: String,
        isPrimary: Boolean,
    ): Result<AiPlanResult> {
        return when (provider) {
            AiProviderType.OFFLINE_ONLY -> {
                Result.success(OfflineMusicalFallback.generatePlan(prompt, context, reason = null))
            }
            AiProviderType.FIREBASE_GEMINI -> {
                val engine = firebaseGemini
                    ?: return Result.failure(IllegalStateException("Firebase AI Logic non initialisé"))
                val effectivePrompt = systemPromptOverride.trim()
                    .takeIf { it.isNotEmpty() }
                    ?.let { "Consigne style : $it\n$prompt" }
                    ?: prompt
                val res = engine.generatePlan(effectivePrompt, context, microScoreMode)
                if (res.errorMessage != null || res.actions.isEmpty()) {
                    Result.failure(IllegalStateException(res.errorMessage ?: "Aucune action Gemini"))
                } else {
                    Result.success(
                        res.copy(
                            sourceLabel = if (isPrimary) res.sourceLabel else sourceLabel,
                        ),
                    )
                }
            }
            AiProviderType.LAN_SERVER -> {
                val res = LanAiEngine.generatePlan(prompt, context, lanConfig, autoFallback = false)
                if (res.errorMessage != null || res.actions.isEmpty()) {
                    Result.failure(IllegalStateException(res.errorMessage ?: "Serveur LAN inaccessible"))
                } else {
                    Result.success(res.copy(sourceLabel = if (isPrimary) res.sourceLabel else sourceLabel))
                }
            }
            AiProviderType.LOCAL_RUNTIME -> {
                runLocalRuntimeNode(prompt, context, microScoreMode, if (isPrimary) null else sourceLabel)
            }
            AiProviderType.OPENAI_COMPAT, AiProviderType.GEMINI_COMPAT -> {
                runCloudHttpNode(
                    prompt = prompt,
                    context = context,
                    provider = provider,
                    rawEndpoint = endpointUrl,
                    modelId = modelId,
                    authType = authType,
                    customHeadersJson = customHeadersJson,
                    temperature = temperature,
                    maxTokens = maxTokens,
                    useJsonResponseFormat = useJsonResponseFormat,
                    systemPromptOverride = systemPromptOverride,
                    streamingEnabled = streamingEnabled && isPrimary,
                    keyLookupIds = keyLookupIds,
                    sourceLabel = sourceLabel,
                )
            }
        }
    }

    private suspend fun runLocalRuntimeNode(
        prompt: String,
        context: StudioAiContext,
        microScoreMode: MicroScoreMode,
        customSourceLabel: String?,
    ): Result<AiPlanResult> {
        val rt = localRuntime
        val rtState = rt?.runtimeState?.value
        if (rt == null || rtState == null || !rtState.isReady) {
            return Result.failure(IllegalStateException("Aucun modèle .litertlm chargé"))
        }
        val sysPrompt = AiPromptBuilder.buildMicroCompactPrompt(context, microScoreMode)
        val optPrompt = MicroLlmComposer.optimizeUserPromptForModel(prompt, rtState.loadedModelName, microScoreMode)
        val t0 = System.nanoTime()
        val rawRes = rt.generateRawJson(sysPrompt, optPrompt)
        val latencyMs = ((System.nanoTime() - t0) / 1_000_000L).coerceAtLeast(1L)
        val rawText = rawRes.getOrElse { err ->
            return Result.failure(IllegalStateException(err.message?.take(120) ?: "échec LiteRT-LM"))
        }
        val parsed = AiActionValidator.parseAndValidateJson(rawText).getOrElse {
            return Result.failure(IllegalStateException("JSON local invalide"))
        }
        if (parsed.actions.isEmpty()) {
            return Result.failure(IllegalStateException("Aucune action musicale locale"))
        }
        val label = customSourceLabel ?: "LiteRT-LM ${rtState.activeBackend ?: "CPU"} · ${rtState.loadedModelName ?: "local"}"
        val plan = AiPlanResult(
            summary = parsed.summary,
            actions = parsed.actions,
            rejectedCount = parsed.rejectedCount,
            sourceLabel = label,
            usedFallback = false,
            fallbackReason = null,
            inferenceLatencyMs = latencyMs,
            scriptText = parsed.scriptText,
            suggestions = parsed.suggestions,
        )
        return Result.success(MicroLlmComposer.enrichIfPartial(prompt, context, plan))
    }

    private suspend fun runCloudHttpNode(
        prompt: String,
        context: StudioAiContext,
        provider: AiProviderType,
        rawEndpoint: String,
        modelId: String,
        authType: AiAuthType,
        customHeadersJson: String,
        temperature: Float,
        maxTokens: Int,
        useJsonResponseFormat: Boolean,
        systemPromptOverride: String,
        streamingEnabled: Boolean,
        keyLookupIds: List<String>,
        sourceLabel: String,
    ): Result<AiPlanResult> {
        val trimmedEndpoint = rawEndpoint.trim()
        val urlCheck = SampleDownloader.validateHttpsUrl(trimmedEndpoint)
        if (urlCheck.isFailure) {
            return Result.failure(IllegalStateException(urlCheck.exceptionOrNull()?.message ?: "URL HTTPS invalide"))
        }
        val endpoint = CloudModelDiscovery.normalizeChatEndpoint(trimmedEndpoint, provider, modelId)
        val apiKey = keyLookupIds.firstNotNullOfOrNull { alias ->
            runCatching { keyVault.loadKey(alias)?.trim() }.getOrNull()?.takeIf { it.isNotEmpty() }
        }.orEmpty()

        if (apiKey.isBlank() && authType != AiAuthType.NONE && endpointRequiresKey(endpoint, provider)) {
            return Result.failure(IllegalStateException("Clé API manquante"))
        }
        if (modelId.isBlank()) {
            return Result.failure(IllegalStateException("ID de modèle requis"))
        }

        val sysPrompt = buildSystemInstruction(context, systemPromptOverride)
        val headers = CloudModelDiscovery.buildAuthAndCustomHeaders(provider, apiKey, authType, customHeadersJson)
        val t0 = System.nanoTime()

        val textResult = runCatching {
            when (provider) {
                AiProviderType.OPENAI_COMPAT -> callOpenAiCompat(
                    endpoint = endpoint,
                    modelId = modelId.trim(),
                    headers = headers,
                    systemInstruction = sysPrompt,
                    userPrompt = prompt,
                    temperature = temperature,
                    maxTokens = maxTokens,
                    useJsonResponseFormat = useJsonResponseFormat,
                    streamingEnabled = streamingEnabled,
                )
                AiProviderType.GEMINI_COMPAT -> callGeminiCompat(
                    endpoint = endpoint,
                    headers = headers,
                    systemInstruction = sysPrompt,
                    userPrompt = prompt,
                    temperature = temperature,
                    maxTokens = maxTokens,
                    forceJsonMime = true,
                )
                else -> error("Fournisseur non HTTP")
            }
        }
        val latencyMs = ((System.nanoTime() - t0) / 1_000_000L).coerceAtLeast(1L)

        val rawText = textResult.getOrElse { err ->
            if (err is CancellationException) throw err
            val frMsg = translateNetworkError(err)
            AppErrorLog.warn("IA-HTTP", "Échec requête vers ${sourceLabel}", frMsg)
            return Result.failure(IllegalStateException(frMsg))
        }

        val parsed = AiActionValidator.parseAndValidateJson(rawText).getOrElse {
            return Result.failure(IllegalStateException("JSON cloud invalide ou tronqué"))
        }
        if (parsed.actions.isEmpty()) {
            return Result.failure(IllegalStateException("Aucune action musicale retournée"))
        }

        return Result.success(
            AiPlanResult(
                summary = parsed.summary,
                actions = parsed.actions,
                rejectedCount = parsed.rejectedCount,
                sourceLabel = sourceLabel,
                usedFallback = false,
                fallbackReason = null,
                inferenceLatencyMs = latencyMs,
                scriptText = parsed.scriptText,
                suggestions = parsed.suggestions,
            ),
        )
    }

    private suspend fun callOpenAiCompat(
        endpoint: String,
        modelId: String,
        headers: Map<String, String>,
        systemInstruction: String,
        userPrompt: String,
        temperature: Float,
        maxTokens: Int,
        useJsonResponseFormat: Boolean,
        streamingEnabled: Boolean,
    ): String {
        val isResponsesApi = endpoint.substringBefore('?').trimEnd('/').endsWith("/responses")
        val wantStream = streamingEnabled && postOverride == null && !isResponsesApi

        fun buildPayload(withJsonFormat: Boolean, withStream: Boolean): String = JSONObject().apply {
            put("model", modelId)
            put("temperature", temperature.coerceIn(0f, 1.5f).toDouble())
            if (isResponsesApi) {
                put("max_output_tokens", maxTokens.coerceIn(128, 8192))
                put("instructions", systemInstruction)
                put("input", userPrompt)
            } else {
                put("max_tokens", maxTokens.coerceIn(128, 8192))
                if (withStream) {
                    put("stream", true)
                }
                if (withJsonFormat) {
                    put("response_format", JSONObject().put("type", "json_object"))
                }
                put(
                    "messages",
                    JSONArray().apply {
                        put(JSONObject().put("role", "system").put("content", systemInstruction))
                        put(JSONObject().put("role", "user").put("content", userPrompt))
                    },
                )
            }
        }.toString()

        val raw = try {
            postWithRetries(
                endpoint = endpoint,
                body = buildPayload(useJsonResponseFormat, wantStream),
                headers = headers,
                allowSseStream = wantStream,
            )
        } catch (httpErr: HttpStatusException) {
            // Certains endpoints gratuits / modèles ouverts refusent `response_format: json_object` ou `stream` (400/422) : on retente sans !
            if ((useJsonResponseFormat || wantStream) && !isResponsesApi && (httpErr.statusCode == 400 || httpErr.statusCode == 422)) {
                postWithRetries(
                    endpoint = endpoint,
                    body = buildPayload(withJsonFormat = false, withStream = false),
                    headers = headers,
                    allowSseStream = false,
                )
            } else {
                throw httpErr
            }
        }
        val trimmed = raw.trim()
        // Si le flux SSE a déjà assemblé le texte brut de l'assistant (ou JSON sans enveloppe OpenAI)
        if (!trimmed.startsWith("{")) return trimmed
        val obj = JSONObject(trimmed)
        if (obj.has("choices") || obj.has("output") || obj.has("output_text")) {
            return extractOpenAiAssistantText(obj)
        }
        return trimmed
    }

    private fun endpointRequiresKey(endpoint: String, provider: AiProviderType): Boolean {
        if (provider == AiProviderType.GEMINI_COMPAT) return true
        val host = runCatching { URL(endpoint).host.lowercase() }.getOrDefault("")
        if (host.contains("pollinations.ai") || host == "localhost" || host == "127.0.0.1") {
            return false
        }
        val knownKeyHosts = listOf(
            "api.openai.com",
            "openrouter.ai",
            "api.groq.com",
            "api.cerebras.ai",
            "api.mistral.ai",
            "integrate.api.nvidia.com",
            "models.inference.ai.azure.com",
            "api.sambanova.ai",
            "router.huggingface.co",
            "api.together.xyz",
            "api.fireworks.ai",
            "api.deepinfra.com",
            "api.cohere.ai",
            "api.siliconflow.cn",
        )
        return knownKeyHosts.any { host == it || host.endsWith(".$it") }
    }

    private fun extractOpenAiAssistantText(json: JSONObject): String {
        val outputText = json.optString("output_text")
        if (outputText.isNotBlank()) return outputText

        val outputArr = json.optJSONArray("output")
        if (outputArr != null && outputArr.length() > 0) {
            val collected = buildString {
                for (i in 0 until outputArr.length()) {
                    val item = outputArr.optJSONObject(i) ?: continue
                    val contentArr = item.optJSONArray("content") ?: continue
                    for (j in 0 until contentArr.length()) {
                        val part = contentArr.optJSONObject(j) ?: continue
                        val txt = part.optString("text")
                        if (txt.isNotBlank()) append(txt)
                    }
                }
            }
            if (collected.isNotBlank()) return collected
        }

        val choice = json.optJSONArray("choices")?.optJSONObject(0)
            ?: error("Réponse cloud sans champ choices.")
        val msg = choice.optJSONObject("message")
        if (msg != null) {
            val contentVal = msg.opt("content")
            when (contentVal) {
                is String -> if (contentVal.isNotBlank()) return contentVal
                is JSONArray -> {
                    val joined = buildString {
                        for (i in 0 until contentVal.length()) {
                            val part = contentVal.optJSONObject(i)
                            val txt = part?.optString("text")?.ifBlank { part.optString("content") }.orEmpty()
                            if (txt.isNotEmpty()) append(txt)
                        }
                    }
                    if (joined.isNotBlank()) return joined
                }
            }
            val reasoning = msg.optString("reasoning_content")
            if (reasoning.isNotBlank()) return reasoning
        }
        return choice.optString("text").ifBlank { error("Contenu vide retourné par le modèle.") }
    }

    private suspend fun callGeminiCompat(
        endpoint: String,
        headers: Map<String, String>,
        systemInstruction: String,
        userPrompt: String,
        temperature: Float,
        maxTokens: Int,
        forceJsonMime: Boolean,
    ): String {
        val genCfg = JSONObject()
            .put("temperature", temperature.coerceIn(0f, 1.5f).toDouble())
            .put("maxOutputTokens", maxTokens.coerceIn(128, 8192))
        if (forceJsonMime) {
            genCfg.put("responseMimeType", "application/json")
        }
        val body = JSONObject().apply {
            put(
                "systemInstruction",
                JSONObject().put(
                    "parts",
                    JSONArray().put(JSONObject().put("text", systemInstruction)),
                ),
            )
            put(
                "contents",
                JSONArray().put(
                    JSONObject().put(
                        "parts",
                        JSONArray().put(JSONObject().put("text", userPrompt)),
                    ),
                ),
            )
            put("generationConfig", genCfg)
        }.toString()

        val raw = postWithRetries(
            endpoint = endpoint,
            body = body,
            headers = headers,
            allowSseStream = false,
        )
        val json = JSONObject(raw)
        return json.getJSONArray("candidates")
            .getJSONObject(0)
            .getJSONObject("content")
            .getJSONArray("parts")
            .getJSONObject(0)
            .getString("text")
    }

    private suspend fun postWithRetries(
        endpoint: String,
        body: String,
        headers: Map<String, String>,
        allowSseStream: Boolean,
    ): String {
        val retryDelaysMs = longArrayOf(350L, 850L)
        var lastError: Throwable? = null
        for (attempt in 0..retryDelaysMs.size) {
            try {
                return postJsonSingle(endpoint, body, headers, allowSseStream)
            } catch (e: CancellationException) {
                throw e
            } catch (e: HttpStatusException) {
                lastError = e
                val retryable = e.statusCode in setOf(429, 502, 503, 504)
                if (!retryable || attempt >= retryDelaysMs.size) throw e
                delay(retryDelaysMs[attempt])
            } catch (e: SocketTimeoutException) {
                lastError = e
                if (attempt >= retryDelaysMs.size) throw e
                delay(retryDelaysMs[attempt])
            } catch (e: ConnectException) {
                lastError = e
                if (attempt >= retryDelaysMs.size) throw e
                delay(retryDelaysMs[attempt])
            }
        }
        throw lastError ?: IllegalStateException("Échec réseau")
    }

    private fun postJsonSingle(
        endpoint: String,
        body: String,
        headers: Map<String, String>,
        allowSseStream: Boolean,
    ): String {
        postOverride?.let { return it(endpoint, body, headers) }
        val conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
            connectTimeout = 15_000
            readTimeout = 30_000
            requestMethod = "POST"
            doOutput = true
            instanceFollowRedirects = false
            setRequestProperty("Content-Type", "application/json; charset=utf-8")
            setRequestProperty("Accept", if (allowSseStream) "text/event-stream, application/json" else "application/json")
            headers.forEach { (k, v) -> setRequestProperty(k, v) }
        }
        return try {
            OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use { it.write(body) }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            if (code !in 200..299) {
                // Lit le flux d'erreur sans l'exposer directement avec des secrets
                CloudModelDiscovery.readBoundedText(stream, maxChars = 4_096)
                val hint = when (code) {
                    400, 422 -> "requête rejetée par le modèle ($code)"
                    401, 403 -> "clé API refusée ou expirée ($code)"
                    404 -> "endpoint ou modèle introuvable (404)"
                    429 -> "quota ou limite de requêtes dépassé (429)"
                    in 500..599 -> "serveur distant surchargé ou indisponible ($code)"
                    else -> "erreur HTTP $code"
                }
                throw HttpStatusException(code, hint)
            }
            val contentType = conn.contentType.orEmpty().lowercase()
            if (allowSseStream && contentType.contains("text/event-stream")) {
                readOpenAiSseStream(stream)
            } else {
                CloudModelDiscovery.readBoundedText(stream, maxChars = 524_288)
            }
        } finally {
            conn.disconnect()
        }
    }

    private fun readOpenAiSseStream(stream: InputStream): String {
        val maxChars = 524_288
        val assembled = StringBuilder(4_096)
        var lastPreviewNs = 0L
        BufferedReader(InputStreamReader(stream, Charsets.UTF_8)).use { reader ->
            var lines = 0
            while (lines < 8_000 && assembled.length < maxChars && !Thread.currentThread().isInterrupted) {
                val line = reader.readLine() ?: break
                lines++
                val trimmed = line.trim()
                if (!trimmed.startsWith("data:")) continue
                val payload = trimmed.removePrefix("data:").trim()
                if (payload == "[DONE]" || payload.isEmpty()) break
                runCatching {
                    val obj = JSONObject(payload)
                    val delta = obj.optJSONArray("choices")
                        ?.optJSONObject(0)
                        ?.optJSONObject("delta")
                    val content = delta?.optString("content").orEmpty()
                    if (content.isNotEmpty()) {
                        val remaining = maxChars - assembled.length
                        if (remaining > 0) {
                            assembled.append(if (content.length <= remaining) content else content.substring(0, remaining))
                            val nowNs = System.nanoTime()
                            if (nowNs - lastPreviewNs >= 40_000_000L) {
                                lastPreviewNs = nowNs
                                _streamingPreview.value = slicePreviewTail(assembled, 320)
                            }
                        }
                    }
                }
            }
        }
        if (assembled.isNotEmpty()) {
            _streamingPreview.value = slicePreviewTail(assembled, 320)
        }
        val result = assembled.toString()
        if (result.isBlank()) {
            error("Flux SSE vide retourné par le serveur.")
        }
        return result
    }

    internal fun slicePreviewTail(buffer: StringBuilder, maxChars: Int = 320): String {
        if (maxChars <= 0 || buffer.isEmpty()) return ""
        val start = (buffer.length - maxChars).coerceAtLeast(0)
        return buffer.substring(start, buffer.length)
    }

    private fun translateNetworkError(err: Throwable): String {
        return when (err) {
            is HttpStatusException -> err.message ?: "Erreur HTTP ${err.statusCode}"
            is UnknownHostException -> "Serveur introuvable : vérifiez Internet ou l'adresse du fournisseur."
            is SocketTimeoutException -> "Délai dépassé (serveur lent ou injoignable)."
            is ConnectException -> "Connexion refusée par le serveur."
            is SSLHandshakeException -> "Certificat HTTPS invalide ou connexion bloquée."
            else -> {
                val raw = err.message ?: "Erreur réseau cloud"
                if (raw.contains("CLEARTEXT", ignoreCase = true)) {
                    "HTTP non chiffré interdit : utilisez HTTPS."
                } else {
                    AppErrorLog.sanitize(raw).take(160)
                }
            }
        }
    }

    private fun buildSystemInstruction(ctx: StudioAiContext, systemPromptOverride: String): String =
        AiPromptBuilder.buildScoreSystemPrompt(
            ctx = ctx,
            compact = false,
            systemPromptOverride = systemPromptOverride,
        )
}
