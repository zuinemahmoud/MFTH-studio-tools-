package com.example.ai

import com.example.library.SampleDownloader
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL

/**
 * Moteur IA cloud multi-fournisseurs (BYOK chiffré via Android Keystore) avec
 * chaîne de fallback ordonnée illimitée, en-têtes/auth OpenAI custom et mode JSON adaptatif.
 */
class CloudAiEngine(
    private val keyVault: ApiKeyVault,
    private val localRuntime: LocalLlmEngine? = null,
    private val firebaseGemini: FirebaseGeminiAiEngine? = null,
    private val postOverride: ((endpoint: String, body: String, headers: Map<String, String>) -> String)? = null,
) : AiEngine {

    private class HttpStatusException(val statusCode: Int, message: String) : IllegalStateException(message)

    override suspend fun generatePlan(
        prompt: String,
        context: StudioAiContext,
        config: AiProviderConfig,
    ): AiPlanResult = withContext(Dispatchers.IO) {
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
            keyLookupIds = listOf(config.provider.id),
            sourceLabel = "${config.provider.label}${config.modelId.trim().takeIf { it.isNotEmpty() }?.let { " ($it)" }.orEmpty()}",
            isPrimary = true,
        )

        if (attempt.isSuccess) {
            return@withContext attempt.getOrThrow()
        }

        val primaryReason = attempt.exceptionOrNull()?.message ?: "Échec fournisseur principal"
        if (!config.autoFallback) {
            return@withContext AiPlanResult(
                summary = "Échec IA (fallback désactivé) : $primaryReason",
                actions = emptyList(),
                sourceLabel = config.provider.label,
                usedFallback = false,
                fallbackReason = primaryReason,
                errorMessage = primaryReason,
            )
        }

        return@withContext executeFallbackChain(
            prompt = prompt,
            context = context,
            config = config,
            primaryReason = primaryReason,
        )
    }

    private suspend fun executeFallbackChain(
        prompt: String,
        context: StudioAiContext,
        config: AiProviderConfig,
        primaryReason: String,
    ): AiPlanResult {
        val traces = mutableListOf(primaryReason)
        var triedLocalRuntime = config.provider == AiProviderType.LOCAL_RUNTIME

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
                val res = engine.generatePlan(prompt, context, microScoreMode)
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

    private fun runCloudHttpNode(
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

        val sysPrompt = buildSystemInstruction(context)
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
                )
                AiProviderType.GEMINI_COMPAT -> callGeminiCompat(
                    endpoint = endpoint,
                    headers = headers,
                    systemInstruction = sysPrompt,
                    userPrompt = prompt,
                    temperature = temperature,
                    maxTokens = maxTokens,
                )
                else -> error("Fournisseur non HTTP")
            }
        }
        val latencyMs = ((System.nanoTime() - t0) / 1_000_000L).coerceAtLeast(1L)

        val rawText = textResult.getOrElse { err ->
            if (err is CancellationException) throw err
            return Result.failure(IllegalStateException(sanitizeErrorMessage(err.message ?: "Erreur réseau cloud")))
        }

        val parsed = AiActionValidator.parseAndValidateJson(rawText).getOrElse {
            return Result.failure(IllegalStateException("JSON cloud invalide"))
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

    private fun callOpenAiCompat(
        endpoint: String,
        modelId: String,
        headers: Map<String, String>,
        systemInstruction: String,
        userPrompt: String,
        temperature: Float,
        maxTokens: Int,
        useJsonResponseFormat: Boolean,
    ): String {
        val isResponsesApi = endpoint.substringBefore('?').trimEnd('/').endsWith("/responses")

        fun buildPayload(withJsonFormat: Boolean): String = JSONObject().apply {
            put("model", modelId)
            put("temperature", temperature.coerceIn(0f, 1.5f).toDouble())
            if (isResponsesApi) {
                put("max_output_tokens", maxTokens.coerceIn(128, 8192))
                put("instructions", systemInstruction)
                put("input", userPrompt)
            } else {
                put("max_tokens", maxTokens.coerceIn(128, 8192))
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
            postJson(endpoint, buildPayload(useJsonResponseFormat), headers)
        } catch (httpErr: HttpStatusException) {
            // Certains endpoints gratuits / modèles ouverts refusent `response_format: json_object` (400/422) : on retente sans !
            if (useJsonResponseFormat && !isResponsesApi && (httpErr.statusCode == 400 || httpErr.statusCode == 422)) {
                postJson(endpoint, buildPayload(false), headers)
            } else {
                throw httpErr
            }
        }
        return extractOpenAiAssistantText(JSONObject(raw))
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

    private fun callGeminiCompat(
        endpoint: String,
        headers: Map<String, String>,
        systemInstruction: String,
        userPrompt: String,
        temperature: Float,
        maxTokens: Int,
    ): String {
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
            put(
                "generationConfig",
                JSONObject()
                    .put("responseMimeType", "application/json")
                    .put("temperature", temperature.coerceIn(0f, 1.5f).toDouble())
                    .put("maxOutputTokens", maxTokens.coerceIn(128, 8192)),
            )
        }.toString()

        val raw = postJson(
            endpoint = endpoint,
            body = body,
            headers = headers,
        )
        val json = JSONObject(raw)
        return json.getJSONArray("candidates")
            .getJSONObject(0)
            .getJSONObject("content")
            .getJSONArray("parts")
            .getJSONObject(0)
            .getString("text")
    }

    private fun postJson(endpoint: String, body: String, headers: Map<String, String>): String {
        postOverride?.let { return it(endpoint, body, headers) }
        val conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
            connectTimeout = 15_000
            readTimeout = 28_000
            requestMethod = "POST"
            doOutput = true
            instanceFollowRedirects = false
            setRequestProperty("Content-Type", "application/json; charset=utf-8")
            setRequestProperty("Accept", "application/json")
            headers.forEach { (k, v) -> setRequestProperty(k, v) }
        }
        return try {
            OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use { it.write(body) }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val text = CloudModelDiscovery.readBoundedText(stream, maxChars = 524_288)
            if (code !in 200..299) {
                val hint = when (code) {
                    401, 403 -> "clé API refusée ($code)"
                    429 -> "quota ou limite de requêtes dépassé (429)"
                    else -> "erreur HTTP $code"
                }
                throw HttpStatusException(code, hint)
            }
            text
        } finally {
            conn.disconnect()
        }
    }

    private fun sanitizeErrorMessage(msg: String): String {
        return msg.replace(Regex("[A-Za-z0-9_-]{24,}"), "[masqué]").take(160)
    }

    private fun buildSystemInstruction(ctx: StudioAiContext): String =
        AiPromptBuilder.buildScoreSystemPrompt(ctx, compact = false)
}
