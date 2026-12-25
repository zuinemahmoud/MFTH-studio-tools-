package com.example.ai

import com.example.core.params.ParameterRegistry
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
 * Moteur IA cloud multi-fournisseurs (BYOK chiffré via Android Keystore) avec fallback automatique.
 * - N'invente jamais de nom de modèle, de quota ni d'endpoint.
 * - Envoie les clés uniquement en en-tête HTTPS (jamais en query string ni dans les journaux).
 * - Valide strictement le JSON retourné via [AiActionValidator].
 */
class CloudAiEngine(
    private val keyVault: ApiKeyVault,
    private val localRuntime: LocalLlmEngine? = null,
    private val firebaseGemini: FirebaseGeminiAiEngine? = null,
) : AiEngine {

    override suspend fun generatePlan(
        prompt: String,
        context: StudioAiContext,
        config: AiProviderConfig,
    ): AiPlanResult = withContext(Dispatchers.IO) {
        when (config.provider) {
            AiProviderType.FIREBASE_GEMINI -> {
                val engine = firebaseGemini ?: return@withContext AiPlanResult(
                    summary = "Moteur Gemini (Firebase AI Logic) indisponible.",
                    actions = emptyList(),
                    sourceLabel = config.provider.label,
                    usedFallback = false,
                    errorMessage = "Le moteur Firebase AI Logic n'est pas initialisé.",
                )
                return@withContext engine.generatePlan(prompt, context, config.microScoreMode)
            }
            AiProviderType.OFFLINE_ONLY -> {
                return@withContext OfflineMusicalFallback.generatePlan(prompt, context, reason = null)
            }
            AiProviderType.LAN_SERVER -> {
                return@withContext LanAiEngine.generatePlan(prompt, context, config.lanConfig, config.autoFallback)
            }
            AiProviderType.LOCAL_RUNTIME -> {
                val rt = localRuntime
                val rtState = rt?.runtimeState?.value
                if (rt == null || rtState == null || !rtState.isReady) {
                    return@withContext fallbackOrError(
                        prompt,
                        context,
                        config,
                        "Aucun modèle .litertlm chargé. Ouvrez l'onglet Modèles pour télécharger ou importer un modèle.",
                    )
                }
                val sysPrompt = AiPromptBuilder.buildMicroCompactPrompt(context, config.microScoreMode)
                val optimizedPrompt = MicroLlmComposer.optimizeUserPromptForModel(
                    userPrompt = prompt,
                    modelName = rtState.loadedModelName,
                    mode = config.microScoreMode,
                )
                val t0 = System.nanoTime()
                val rawRes = rt.generateRawJson(sysPrompt, optimizedPrompt)
                val latencyMs = ((System.nanoTime() - t0) / 1_000_000L).coerceAtLeast(1L)
                val rawText = rawRes.getOrElse { err ->
                    return@withContext fallbackOrError(
                        prompt,
                        context,
                        config,
                        "Erreur LiteRT-LM : ${err.message?.take(120) ?: "échec inférence"}",
                    )
                }
                val parsed = AiActionValidator.parseAndValidateJson(rawText).getOrElse {
                    return@withContext fallbackOrError(
                        prompt,
                        context,
                        config,
                        "Le modèle local a répondu dans un format JSON non exploitable — bascule vers le compositeur local.",
                    )
                }
                if (parsed.actions.isEmpty()) {
                    return@withContext fallbackOrError(
                        prompt,
                        context,
                        config,
                        "Aucune action musicale retournée par le modèle local.",
                    )
                }
                val basePlan = AiPlanResult(
                    summary = parsed.summary,
                    actions = parsed.actions,
                    rejectedCount = parsed.rejectedCount,
                    sourceLabel = "LiteRT-LM ${rtState.activeBackend ?: "CPU"} · ${rtState.loadedModelName ?: "local"}",
                    usedFallback = false,
                    fallbackReason = null,
                    inferenceLatencyMs = latencyMs,
                    scriptText = parsed.scriptText,
                    suggestions = parsed.suggestions,
                )
                return@withContext MicroLlmComposer.enrichIfPartial(prompt, context, basePlan)
            }
            AiProviderType.GEMINI_COMPAT, AiProviderType.OPENAI_COMPAT -> Unit
        }

        val rawEndpoint = config.endpointUrl.trim()
        val urlCheck = SampleDownloader.validateHttpsUrl(rawEndpoint)
        if (urlCheck.isFailure) {
            return@withContext fallbackOrError(
                prompt,
                context,
                config,
                urlCheck.exceptionOrNull()?.message ?: "URL HTTPS de l'endpoint invalide.",
            )
        }
        val endpoint = CloudModelDiscovery.normalizeChatEndpoint(rawEndpoint, config.provider, config.modelId)

        val apiKey = keyVault.loadKey(config.provider.id)?.trim().orEmpty()
        if (apiKey.isBlank() && endpointRequiresKey(endpoint, config.provider)) {
            return@withContext fallbackOrError(
                prompt,
                context,
                config,
                "Aucune clé API chiffrée enregistrée pour ${config.provider.label}.",
            )
        }

        if (config.modelId.isBlank()) {
            return@withContext fallbackOrError(
                prompt,
                context,
                config,
                "Identifiant de modèle requis dans les réglages IA.",
            )
        }

        val systemInstruction = buildSystemInstruction(context)

        val responseTextResult = runCatching {
            when (config.provider) {
                AiProviderType.OPENAI_COMPAT -> callOpenAiCompat(endpoint, config.modelId.trim(), apiKey, systemInstruction, prompt)
                AiProviderType.GEMINI_COMPAT -> callGeminiCompat(endpoint, apiKey, systemInstruction, prompt)
            }
        }

        val rawText = responseTextResult.getOrElse { err ->
            if (err is CancellationException) throw err
            return@withContext fallbackOrError(
                prompt,
                context,
                config,
                sanitizeErrorMessage(err.message ?: "Erreur réseau cloud"),
            )
        }

        val parsed = AiActionValidator.parseAndValidateJson(rawText).getOrElse {
            return@withContext fallbackOrError(
                prompt,
                context,
                config,
                "Réponse cloud non conforme au format JSON attendu.",
            )
        }

        if (parsed.actions.isEmpty()) {
            return@withContext fallbackOrError(
                prompt,
                context,
                config,
                "Aucune action exploitable retournée par le fournisseur cloud.",
            )
        }

        return@withContext AiPlanResult(
            summary = parsed.summary,
            actions = parsed.actions,
            rejectedCount = parsed.rejectedCount,
            sourceLabel = "${config.provider.label} (${config.modelId.trim()})",
            usedFallback = false,
            fallbackReason = null,
            scriptText = parsed.scriptText,
            suggestions = parsed.suggestions,
        )
    }

    private suspend fun fallbackOrError(
        prompt: String,
        context: StudioAiContext,
        config: AiProviderConfig,
        reason: String,
    ): AiPlanResult {
        if (!config.autoFallback) {
            return AiPlanResult(
                summary = "Échec cloud (fallback désactivé) : $reason",
                actions = emptyList(),
                sourceLabel = config.provider.label,
                usedFallback = false,
                fallbackReason = reason,
            )
        }
        // Chaîne de fallback intelligente : si un modèle local LiteRT-LM est chargé, tente d'abord l'appareil
        val rt = localRuntime
        val rtState = rt?.runtimeState?.value
        if (config.provider != AiProviderType.LOCAL_RUNTIME && rt != null && rtState != null && rtState.isReady) {
            val sysPrompt = AiPromptBuilder.buildMicroCompactPrompt(context, config.microScoreMode)
            val optPrompt = MicroLlmComposer.optimizeUserPromptForModel(prompt, rtState.loadedModelName, config.microScoreMode)
            val raw = rt.generateRawJson(sysPrompt, optPrompt).getOrNull()
            val parsed = raw?.let { AiActionValidator.parseAndValidateJson(it).getOrNull() }
            if (parsed != null && parsed.actions.isNotEmpty()) {
                val localPlan = AiPlanResult(
                    summary = parsed.summary,
                    actions = parsed.actions,
                    rejectedCount = parsed.rejectedCount,
                    sourceLabel = "Fallback LiteRT-LM · ${rtState.loadedModelName ?: "local"}",
                    usedFallback = true,
                    fallbackReason = reason,
                    scriptText = parsed.scriptText,
                    suggestions = parsed.suggestions,
                )
                return MicroLlmComposer.enrichIfPartial(prompt, context, localPlan)
            }
        }
        return OfflineMusicalFallback.generatePlan(prompt, context, reason = reason)
    }

    private fun callOpenAiCompat(
        endpoint: String,
        modelId: String,
        apiKey: String,
        systemInstruction: String,
        userPrompt: String,
    ): String {
        val body = JSONObject().apply {
            put("model", modelId)
            put("temperature", 0.4)
            put(
                "messages",
                JSONArray().apply {
                    put(JSONObject().put("role", "system").put("content", systemInstruction))
                    put(JSONObject().put("role", "user").put("content", userPrompt))
                },
            )
        }.toString()

        val headers = if (apiKey.isNotBlank()) mapOf("Authorization" to "Bearer $apiKey") else emptyMap()
        val raw = postJson(
            endpoint = endpoint,
            body = body,
            headers = headers,
        )
        return extractOpenAiAssistantText(JSONObject(raw))
    }

    private fun endpointRequiresKey(endpoint: String, provider: AiProviderType): Boolean {
        if (provider == AiProviderType.GEMINI_COMPAT) return true
        val host = runCatching { URL(endpoint).host.lowercase() }.getOrDefault("")
        val knownKeyHosts = listOf(
            "api.openai.com",
            "openrouter.ai",
            "api.groq.com",
            "api.cerebras.ai",
            "api.mistral.ai",
            "integrate.api.nvidia.com",
            "models.inference.ai.azure.com",
        )
        return knownKeyHosts.any { host == it || host.endsWith(".$it") }
    }

    private fun extractOpenAiAssistantText(json: JSONObject): String {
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
        apiKey: String,
        systemInstruction: String,
        userPrompt: String,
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
            put("generationConfig", JSONObject().put("responseMimeType", "application/json"))
        }.toString()

        val raw = postJson(
            endpoint = endpoint,
            body = body,
            headers = mapOf("x-goog-api-key" to apiKey),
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
        val conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
            connectTimeout = 15_000
            readTimeout = 25_000
            requestMethod = "POST"
            doOutput = true
            instanceFollowRedirects = false
            setRequestProperty("Content-Type", "application/json; charset=utf-8")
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
                error(hint)
            }
            text
        } finally {
            conn.disconnect()
        }
    }

    private fun sanitizeErrorMessage(msg: String): String {
        // Retire tout jeton accidentel long des messages d'erreur
        return msg.replace(Regex("[A-Za-z0-9_-]{24,}"), "[masqué]").take(160)
    }

    private fun buildSystemInstruction(ctx: StudioAiContext): String =
        AiPromptBuilder.buildScoreSystemPrompt(ctx, compact = false)
}
