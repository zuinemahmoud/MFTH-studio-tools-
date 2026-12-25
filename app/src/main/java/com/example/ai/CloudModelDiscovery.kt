package com.example.ai

import com.example.library.SampleDownloader
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.InputStream
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale

data class CloudEndpointPreset(
    val id: String,
    val label: String,
    val provider: AiProviderType,
    val endpoint: String,
    val defaultModel: String,
    val freeFriendly: Boolean,
    val hint: String,
    val noCardRequired: Boolean = false,
    val authType: AiAuthType = AiAuthType.BEARER,
)

data class CloudDiscoveryResult(
    val models: List<DiscoveredCloudModel>,
    val modelsUrlUsed: String,
    val latencyMs: Long,
    val errorMessage: String? = null,
)

/**
 * Découverte automatique de modèles via endpoint personnalisé / OpenAI-compatible / Gemini
 * avec répertoire extensif de sites gratuits, en-têtes personnalisés et test de connexion.
 */
object CloudModelDiscovery {

    val presets: List<CloudEndpointPreset> = listOf(
        CloudEndpointPreset(
            id = "openrouter_free",
            label = "OpenRouter (:free)",
            provider = AiProviderType.OPENAI_COMPAT,
            endpoint = "https://openrouter.ai/api/v1/chat/completions",
            defaultModel = "google/gemma-3-27b-it:free",
            freeFriendly = true,
            noCardRequired = true,
            hint = "Dizaines de modèles :free à 0 $ (découverte sans clé requise)",
        ),
        CloudEndpointPreset(
            id = "groq_free",
            label = "Groq (Gratuit)",
            provider = AiProviderType.OPENAI_COMPAT,
            endpoint = "https://api.groq.com/openai/v1/chat/completions",
            defaultModel = "llama-3.3-70b-versatile",
            freeFriendly = true,
            noCardRequired = true,
            hint = "Tier gratuit ultra-rapide (Llama 3.3, Qwen, Gemma)",
        ),
        CloudEndpointPreset(
            id = "cerebras_free",
            label = "Cerebras (Gratuit)",
            provider = AiProviderType.OPENAI_COMPAT,
            endpoint = "https://api.cerebras.ai/v1/chat/completions",
            defaultModel = "llama-3.3-70b",
            freeFriendly = true,
            noCardRequired = true,
            hint = "Quota gratuit quotidien très haut débit sans carte",
        ),
        CloudEndpointPreset(
            id = "gemini_free",
            label = "Gemini API (Gratuit)",
            provider = AiProviderType.GEMINI_COMPAT,
            endpoint = "https://generativelanguage.googleapis.com/v1beta/models/gemini-2.5-flash:generateContent",
            defaultModel = "gemini-2.5-flash",
            freeFriendly = true,
            noCardRequired = true,
            hint = "Google AI Studio gratuit (Flash / Flash-Lite, sans carte)",
        ),
        CloudEndpointPreset(
            id = "gemini_openai_free",
            label = "Gemini (OpenAI-Compat)",
            provider = AiProviderType.OPENAI_COMPAT,
            endpoint = "https://generativelanguage.googleapis.com/v1beta/openai/chat/completions",
            defaultModel = "gemini-2.5-flash",
            freeFriendly = true,
            noCardRequired = true,
            hint = "Passerelle OpenAI officielle de Google AI Studio (quota gratuit)",
        ),
        CloudEndpointPreset(
            id = "sambanova_free",
            label = "SambaNova (Gratuit)",
            provider = AiProviderType.OPENAI_COMPAT,
            endpoint = "https://api.sambanova.ai/v1/chat/completions",
            defaultModel = "Meta-Llama-3.3-70B-Instruct",
            freeFriendly = true,
            noCardRequired = true,
            hint = "Inférence Llama / DeepSeek / Qwen gratuite sans carte",
        ),
        CloudEndpointPreset(
            id = "github_models",
            label = "GitHub Models (Gratuit)",
            provider = AiProviderType.OPENAI_COMPAT,
            endpoint = "https://models.inference.ai.azure.com/chat/completions",
            defaultModel = "gpt-4o-mini",
            freeFriendly = true,
            noCardRequired = true,
            hint = "Quota gratuit avec simple jeton GitHub PAT",
        ),
        CloudEndpointPreset(
            id = "nvidia_nim",
            label = "NVIDIA NIM (Gratuit)",
            provider = AiProviderType.OPENAI_COMPAT,
            endpoint = "https://integrate.api.nvidia.com/v1/chat/completions",
            defaultModel = "meta/llama-3.3-70b-instruct",
            freeFriendly = true,
            noCardRequired = true,
            hint = "Crédits gratuits développeur NVIDIA (Llama, Mistral, Qwen)",
        ),
        CloudEndpointPreset(
            id = "mistral",
            label = "Mistral AI (Experiment)",
            provider = AiProviderType.OPENAI_COMPAT,
            endpoint = "https://api.mistral.ai/v1/chat/completions",
            defaultModel = "mistral-small-latest",
            freeFriendly = true,
            noCardRequired = true,
            hint = "Plan Experiment gratuit sans carte (téléphone vérifié)",
        ),
        CloudEndpointPreset(
            id = "huggingface_router",
            label = "Hugging Face Router",
            provider = AiProviderType.OPENAI_COMPAT,
            endpoint = "https://router.huggingface.co/v1/chat/completions",
            defaultModel = "Qwen/Qwen2.5-72B-Instruct",
            freeFriendly = true,
            noCardRequired = true,
            hint = "Quota mensuel gratuit avec jeton HF en lecture seule",
        ),
        CloudEndpointPreset(
            id = "pollinations_free",
            label = "Pollinations (Sans Clé)",
            provider = AiProviderType.OPENAI_COMPAT,
            endpoint = "https://text.pollinations.ai/openai/chat/completions",
            defaultModel = "openai",
            freeFriendly = true,
            noCardRequired = true,
            authType = AiAuthType.NONE,
            hint = "Accès gratuit communautaire sans aucune clé API",
        ),
        CloudEndpointPreset(
            id = "siliconflow_free",
            label = "SiliconFlow (Gratuit)",
            provider = AiProviderType.OPENAI_COMPAT,
            endpoint = "https://api.siliconflow.cn/v1/chat/completions",
            defaultModel = "Qwen/Qwen2.5-7B-Instruct",
            freeFriendly = true,
            noCardRequired = true,
            hint = "Modèles Qwen/GLM/DeepSeek 7B-9B à quota gratuit permanent",
        ),
        CloudEndpointPreset(
            id = "chutes_free",
            label = "Chutes AI (Gratuit)",
            provider = AiProviderType.OPENAI_COMPAT,
            endpoint = "https://llm.chutes.ai/v1/chat/completions",
            defaultModel = "deepseek-ai/DeepSeek-V3-0324",
            freeFriendly = true,
            noCardRequired = true,
            hint = "Modèles open-weights compatibles OpenAI avec quota gratuit",
        ),
        CloudEndpointPreset(
            id = "together_free",
            label = "Together AI (Free)",
            provider = AiProviderType.OPENAI_COMPAT,
            endpoint = "https://api.together.xyz/v1/chat/completions",
            defaultModel = "meta-llama/Llama-3.3-70B-Instruct-Turbo-Free",
            freeFriendly = true,
            noCardRequired = true,
            hint = "Modèles -Free + crédits d'essai offerts à l'inscription",
        ),
        CloudEndpointPreset(
            id = "cohere_compat",
            label = "Cohere (Trial Gratuit)",
            provider = AiProviderType.OPENAI_COMPAT,
            endpoint = "https://api.cohere.ai/compatibility/v1/chat/completions",
            defaultModel = "command-r-08-2024",
            freeFriendly = true,
            noCardRequired = true,
            hint = "Clé Trial gratuite sans carte (usage personnel/dev)",
        ),
        CloudEndpointPreset(
            id = "fireworks_ai",
            label = "Fireworks AI",
            provider = AiProviderType.OPENAI_COMPAT,
            endpoint = "https://api.fireworks.ai/inference/v1/chat/completions",
            defaultModel = "accounts/fireworks/models/llama-v3p3-70b-instruct",
            freeFriendly = true,
            noCardRequired = false,
            hint = "Crédits de démarrage gratuits à l'ouverture de compte",
        ),
        CloudEndpointPreset(
            id = "deepinfra_ai",
            label = "DeepInfra (OpenAI)",
            provider = AiProviderType.OPENAI_COMPAT,
            endpoint = "https://api.deepinfra.com/v1/openai/chat/completions",
            defaultModel = "meta-llama/Llama-3.3-70B-Instruct",
            freeFriendly = true,
            noCardRequired = false,
            hint = "Grand catalogue open-source compatible OpenAI",
        ),
        CloudEndpointPreset(
            id = "custom_openai_blank",
            label = "Custom OpenAI Libre",
            provider = AiProviderType.OPENAI_COMPAT,
            endpoint = "https://votre-proxy.exemple.com/v1/chat/completions",
            defaultModel = "gpt-4o-mini",
            freeFriendly = true,
            noCardRequired = true,
            hint = "LiteLLM, vLLM, OneAPI, NewAPI, Azure ou tunnel HTTPS personnel",
        ),
        CloudEndpointPreset(
            id = "openai",
            label = "OpenAI Officiel",
            provider = AiProviderType.OPENAI_COMPAT,
            endpoint = "https://api.openai.com/v1/chat/completions",
            defaultModel = "gpt-4o-mini",
            freeFriendly = false,
            noCardRequired = false,
            hint = "API OpenAI officielle (facturation à l'usage)",
        ),
    )

    fun parseCustomHeaders(raw: String): Map<String, String> {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return emptyMap()
        val out = linkedMapOf<String, String>()
        if (trimmed.startsWith("{")) {
            runCatching {
                val obj = JSONObject(trimmed)
                val keys = obj.keys()
                while (keys.hasNext()) {
                    val k = keys.next().replace("\r", "").replace("\n", "").trim()
                    val v = obj.optString(k).replace("\r", "").replace("\n", "").trim()
                    if (isAllowedCustomHeader(k) && v.isNotEmpty()) {
                        out[k] = v
                    }
                }
            }
            if (out.isNotEmpty()) return out
        }
        trimmed.lines().forEach { line ->
            val idx = line.indexOf(':')
            if (idx > 0) {
                val k = line.substring(0, idx).replace("\r", "").replace("\n", "").trim()
                val v = line.substring(idx + 1).replace("\r", "").replace("\n", "").trim()
                if (isAllowedCustomHeader(k) && v.isNotEmpty()) {
                    out[k] = v
                }
            }
        }
        return out
    }

    private fun isAllowedCustomHeader(name: String): Boolean {
        if (name.isBlank() || name.length > 64) return false
        val lower = name.lowercase(Locale.ROOT)
        return lower != "host" && lower != "content-length" && lower != "connection" && lower != "transfer-encoding"
    }

    fun buildAuthAndCustomHeaders(
        provider: AiProviderType,
        apiKey: String?,
        authType: AiAuthType = AiAuthType.BEARER,
        customHeadersRaw: String = "",
    ): Map<String, String> {
        val headers = linkedMapOf<String, String>()
        headers.putAll(parseCustomHeaders(customHeadersRaw))
        val key = apiKey?.trim().orEmpty()
        if (key.isNotEmpty()) {
            when {
                provider == AiProviderType.GEMINI_COMPAT -> headers["x-goog-api-key"] = key
                authType == AiAuthType.BEARER -> headers["Authorization"] = "Bearer $key"
                authType == AiAuthType.X_API_KEY -> headers["x-api-key"] = key
                authType == AiAuthType.API_KEY -> headers["api-key"] = key
                authType == AiAuthType.NONE -> Unit
            }
        }
        return headers
    }

    fun deriveModelsUrl(rawEndpoint: String, provider: AiProviderType): Result<String> {
        val trimmed = rawEndpoint.trim()
        val check = SampleDownloader.validateHttpsUrl(trimmed)
        if (check.isFailure) {
            return Result.failure(check.exceptionOrNull() ?: IllegalArgumentException("URL HTTPS invalide"))
        }
        val queryIdx = trimmed.indexOf('?')
        val pathPart = (if (queryIdx >= 0) trimmed.substring(0, queryIdx) else trimmed).trimEnd('/')
        val querySuffix = if (queryIdx >= 0) trimmed.substring(queryIdx) else ""

        if (provider == AiProviderType.GEMINI_COMPAT || pathPart.contains("generativelanguage.googleapis.com/v1beta/models", ignoreCase = true)) {
            val base = pathPart.substringBefore("/models")
            return Result.success("$base/models$querySuffix")
        }
        val resolvedPath = when {
            pathPart.endsWith("/models") -> pathPart
            pathPart.endsWith("/chat/completions") -> pathPart.removeSuffix("/chat/completions") + "/models"
            pathPart.endsWith("/completions") -> pathPart.removeSuffix("/completions") + "/models"
            pathPart.endsWith("/responses") -> pathPart.removeSuffix("/responses") + "/models"
            else -> "$pathPart/models"
        }
        return Result.success(resolvedPath + querySuffix)
    }

    fun normalizeChatEndpoint(rawEndpoint: String, provider: AiProviderType, modelId: String = ""): String {
        val trimmed = rawEndpoint.trim()
        if (trimmed.isBlank()) return ""
        val queryIdx = trimmed.indexOf('?')
        val pathPart = (if (queryIdx >= 0) trimmed.substring(0, queryIdx) else trimmed).trimEnd('/')
        val querySuffix = if (queryIdx >= 0) trimmed.substring(queryIdx) else ""

        if (provider == AiProviderType.GEMINI_COMPAT) {
            return if (pathPart.contains(":generateContent") || pathPart.contains(":streamGenerateContent")) {
                pathPart + querySuffix
            } else {
                val base = pathPart.substringBefore("/models")
                val chosen = modelId.trim().removePrefix("models/").ifBlank { "gemini-2.5-flash" }
                "$base/models/$chosen:generateContent$querySuffix"
            }
        }
        val resolvedPath = when {
            pathPart.endsWith("/chat/completions") -> pathPart
            pathPart.endsWith("/models") -> pathPart.removeSuffix("/models") + "/chat/completions"
            pathPart.endsWith("/completions") || pathPart.endsWith("/responses") -> pathPart
            else -> "$pathPart/chat/completions"
        }
        return resolvedPath + querySuffix
    }

    suspend fun discoverModels(
        rawEndpoint: String,
        provider: AiProviderType,
        apiKey: String?,
        authType: AiAuthType = AiAuthType.BEARER,
        customHeadersRaw: String = "",
    ): CloudDiscoveryResult = withContext(Dispatchers.IO) {
        val urlRes = deriveModelsUrl(rawEndpoint, provider)
        if (urlRes.isFailure) {
            return@withContext CloudDiscoveryResult(
                models = emptyList(),
                modelsUrlUsed = rawEndpoint,
                latencyMs = 0L,
                errorMessage = urlRes.exceptionOrNull()?.message ?: "URL HTTPS invalide.",
            )
        }
        val modelsUrl = urlRes.getOrThrow()
        val host = runCatching { URL(modelsUrl).host.lowercase(Locale.ROOT) }.getOrDefault("")
        val headers = buildAuthAndCustomHeaders(provider, apiKey, authType, customHeadersRaw)
        val t0 = System.nanoTime()

        val response = runCatching {
            val conn = (URL(modelsUrl).openConnection() as HttpURLConnection).apply {
                connectTimeout = 10_000
                readTimeout = 15_000
                requestMethod = "GET"
                instanceFollowRedirects = false
                setRequestProperty("Accept", "application/json")
                headers.forEach { (k, v) -> setRequestProperty(k, v) }
            }
            try {
                val code = conn.responseCode
                val stream = if (code in 200..299) conn.inputStream else conn.errorStream
                val body = readBoundedText(stream, maxChars = 1_572_864)
                if (code !in 200..299) {
                    val hint = when (code) {
                        401, 403 -> "Clé API ou en-tête refusé ($code) pour lister les modèles."
                        404 -> "Endpoint /models introuvable sur ce serveur (404)."
                        429 -> "Limite de requêtes atteinte (429)."
                        else -> "Erreur HTTP $code lors de la découverte."
                    }
                    error(hint)
                }
                body
            } finally {
                conn.disconnect()
            }
        }

        val latency = ((System.nanoTime() - t0) / 1_000_000L).coerceAtLeast(1L)
        val body = response.getOrElse { err ->
            if (err is CancellationException) throw err
            return@withContext CloudDiscoveryResult(
                models = emptyList(),
                modelsUrlUsed = modelsUrl,
                latencyMs = latency,
                errorMessage = err.message ?: "Impossible de contacter l'endpoint.",
            )
        }

        val parsed = runCatching {
            parseModelsJson(body = body, host = host, provider = provider)
        }.getOrElse {
            return@withContext CloudDiscoveryResult(
                models = emptyList(),
                modelsUrlUsed = modelsUrl,
                latencyMs = latency,
                errorMessage = "Réponse /models illisible (JSON attendu).",
            )
        }

        CloudDiscoveryResult(
            models = parsed,
            modelsUrlUsed = modelsUrl,
            latencyMs = latency,
            errorMessage = if (parsed.isEmpty()) "Aucun modèle retourné par cet endpoint." else null,
        )
    }

    suspend fun testConnection(
        rawEndpoint: String,
        provider: AiProviderType,
        modelId: String,
        apiKey: String?,
        authType: AiAuthType = AiAuthType.BEARER,
        customHeadersRaw: String = "",
    ): CloudConnectionTestResult = withContext(Dispatchers.IO) {
        val urlCheck = SampleDownloader.validateHttpsUrl(rawEndpoint)
        if (urlCheck.isFailure) {
            return@withContext CloudConnectionTestResult(
                ok = false,
                message = urlCheck.exceptionOrNull()?.message ?: "URL HTTPS invalide.",
            )
        }
        val cleanModel = modelId.trim()
        if (cleanModel.isBlank()) {
            return@withContext CloudConnectionTestResult(
                ok = false,
                message = "Saisissez ou sélectionnez d'abord un identifiant de modèle.",
            )
        }
        val endpoint = normalizeChatEndpoint(rawEndpoint, provider, cleanModel)
        val headers = buildAuthAndCustomHeaders(provider, apiKey, authType, customHeadersRaw)
        val payload = if (provider == AiProviderType.GEMINI_COMPAT) {
            JSONObject().apply {
                put(
                    "contents",
                    JSONArray().put(
                        JSONObject().put("parts", JSONArray().put(JSONObject().put("text", "Reply with OK"))),
                    ),
                )
                put("generationConfig", JSONObject().put("maxOutputTokens", 12))
            }.toString()
        } else {
            JSONObject().apply {
                put("model", cleanModel)
                put("temperature", 0.0)
                put("max_tokens", 16)
                put(
                    "messages",
                    JSONArray().put(JSONObject().put("role", "user").put("content", "Reply with OK")),
                )
            }.toString()
        }

        val t0 = System.nanoTime()
        val outcome = runCatching {
            val conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
                connectTimeout = 10_000
                readTimeout = 15_000
                requestMethod = "POST"
                doOutput = true
                instanceFollowRedirects = false
                setRequestProperty("Content-Type", "application/json; charset=utf-8")
                setRequestProperty("Accept", "application/json")
                headers.forEach { (k, v) -> setRequestProperty(k, v) }
            }
            try {
                OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use { it.write(payload) }
                val code = conn.responseCode
                val stream = if (code in 200..299) conn.inputStream else conn.errorStream
                val text = readBoundedText(stream, maxChars = 64_000)
                code to text
            } finally {
                conn.disconnect()
            }
        }
        val latency = ((System.nanoTime() - t0) / 1_000_000L).coerceAtLeast(1L)
        outcome.fold(
            onSuccess = { (code, text) ->
                if (code in 200..299) {
                    val snippet = text.replace('\n', ' ').take(100)
                    CloudConnectionTestResult(
                        ok = true,
                        statusCode = code,
                        latencyMs = latency,
                        message = "Connexion réussie (HTTP $code en ${latency} ms).",
                        sampleSnippet = snippet,
                    )
                } else {
                    val hint = when (code) {
                        401, 403 -> "Authentification refusée ($code) — vérifiez clé API et type d'en-tête."
                        404 -> "Modèle ou endpoint introuvable (404)."
                        429 -> "Quota ou limite de requêtes dépassé (429)."
                        else -> "Erreur serveur HTTP $code."
                    }
                    CloudConnectionTestResult(
                        ok = false,
                        statusCode = code,
                        latencyMs = latency,
                        message = hint,
                        sampleSnippet = text.take(120),
                    )
                }
            },
            onFailure = { err ->
                if (err is CancellationException) throw err
                CloudConnectionTestResult(
                    ok = false,
                    latencyMs = latency,
                    message = err.message?.take(140) ?: "Échec de connexion HTTPS.",
                )
            },
        )
    }

    internal fun readBoundedText(stream: InputStream?, maxChars: Int = 524_288): String {
        if (stream == null) return ""
        return stream.bufferedReader(Charsets.UTF_8).use { reader ->
            val sb = StringBuilder()
            val buf = CharArray(8192)
            var remaining = maxChars
            while (remaining > 0) {
                val read = reader.read(buf, 0, minOf(buf.size, remaining))
                if (read < 0) break
                sb.append(buf, 0, read)
                remaining -= read
            }
            sb.toString()
        }
    }

    fun parseModelsJson(
        body: String,
        host: String,
        provider: AiProviderType,
    ): List<DiscoveredCloudModel> {
        val trimmed = body.trim()
        if (trimmed.isEmpty()) return emptyList()

        val list = mutableListOf<DiscoveredCloudModel>()
        if (trimmed.startsWith("[")) {
            val arr = JSONArray(trimmed)
            for (i in 0 until arr.length()) {
                val item = arr.opt(i)
                when (item) {
                    is JSONObject -> parseModelObject(item, host, provider)?.let { list.add(it) }
                    is String -> if (item.isNotBlank()) {
                        list.add(buildModelFromId(item, item, host, provider, isExplicitFree = null, pricingHint = "", ctxLen = null))
                    }
                }
            }
        } else {
            val root = JSONObject(trimmed)
            val arr = root.optJSONArray("data")
                ?: root.optJSONArray("models")
                ?: root.optJSONArray("results")
                ?: JSONArray()
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                parseModelObject(obj, host, provider)?.let { list.add(it) }
            }
        }

        return list
            .distinctBy { it.id }
            .sortedWith(
                compareByDescending<DiscoveredCloudModel> { it.isFree }
                    .thenBy { it.displayName.lowercase(Locale.ROOT) },
            )
    }

    private fun parseModelObject(
        obj: JSONObject,
        host: String,
        provider: AiProviderType,
    ): DiscoveredCloudModel? {
        val rawId = obj.optString("id")
            .ifBlank { obj.optString("name") }
            .ifBlank { obj.optString("model") }
            .trim()
        if (rawId.isBlank()) return null

        val cleanId = if (provider == AiProviderType.GEMINI_COMPAT) {
            rawId.removePrefix("models/")
        } else rawId

        // Filtre les modèles Gemini non texte/génération (ex. embedding)
        if (provider == AiProviderType.GEMINI_COMPAT) {
            val methods = obj.optJSONArray("supportedGenerationMethods")
            if (methods != null && methods.length() > 0) {
                var supportsGenerate = false
                for (i in 0 until methods.length()) {
                    if (methods.optString(i) == "generateContent") supportsGenerate = true
                }
                if (!supportsGenerate) return null
            }
        }

        val display = obj.optString("name")
            .ifBlank { obj.optString("displayName") }
            .ifBlank { cleanId }
            .trim()

        val ctxLen = when {
            obj.has("context_length") -> obj.optInt("context_length", 0).takeIf { it > 0 }
            obj.has("inputTokenLimit") -> obj.optInt("inputTokenLimit", 0).takeIf { it > 0 }
            else -> null
        }

        val pricingObj = obj.optJSONObject("pricing")
        var pricingHint = ""
        var explicitFree: Boolean? = null

        if (pricingObj != null) {
            val promptCost = pricingObj.optString("prompt").toDoubleOrNull()
                ?: if (pricingObj.has("prompt")) pricingObj.optDouble("prompt", -1.0).takeIf { it >= 0.0 } else null
            val completionCost = pricingObj.optString("completion").toDoubleOrNull()
                ?: if (pricingObj.has("completion")) pricingObj.optDouble("completion", -1.0).takeIf { it >= 0.0 } else null
            if (promptCost != null && completionCost != null) {
                if (promptCost == 0.0 && completionCost == 0.0) {
                    explicitFree = true
                    pricingHint = "0 $ / token (Gratuit)"
                } else {
                    explicitFree = false
                    val perM = (promptCost * 1_000_000.0)
                    pricingHint = String.format(Locale.US, "~%.2f $/1M tok", perM)
                }
            }
        }

        if (obj.has("is_free")) {
            explicitFree = obj.optBoolean("is_free", false)
        } else if (obj.has("free")) {
            explicitFree = obj.optBoolean("free", false)
        }

        return buildModelFromId(cleanId, display, host, provider, explicitFree, pricingHint, ctxLen)
    }

    private fun buildModelFromId(
        id: String,
        displayName: String,
        host: String,
        provider: AiProviderType,
        isExplicitFree: Boolean?,
        pricingHint: String,
        ctxLen: Int?,
    ): DiscoveredCloudModel {
        val lowerId = id.lowercase(Locale.ROOT)
        val lowerName = displayName.lowercase(Locale.ROOT)
        val hostIsFreeTier = host.contains("groq.com") ||
            host.contains("cerebras.ai") ||
            host.contains("nvidia.com") ||
            host.contains("inference.ai.azure.com") ||
            host.contains("sambanova.ai") ||
            host.contains("pollinations.ai") ||
            host.contains("router.huggingface.co") ||
            host.contains("llm.chutes.ai") ||
            host.contains("siliconflow.cn") ||
            host.contains("mistral.ai") ||
            host.contains("cohere.ai") ||
            host.contains("localhost") ||
            host.contains("127.0.0.1")

        val isFree = when {
            isExplicitFree != null -> isExplicitFree
            lowerId.endsWith(":free") || lowerId.contains(":free") || lowerId.endsWith("-free") || lowerName.contains("(free)") -> true
            provider == AiProviderType.GEMINI_COMPAT && (lowerId.contains("flash") || lowerId.contains("gemma")) -> true
            host.contains("generativelanguage.googleapis.com") && (lowerId.contains("flash") || lowerId.contains("gemma")) -> true
            hostIsFreeTier -> true
            else -> false
        }

        val hint = pricingHint.ifBlank {
            when {
                lowerId.endsWith(":free") || lowerId.endsWith("-free") -> "Gratuit (0 $)"
                isFree -> "Quota gratuit / tier sans coût"
                else -> "Standard / selon fournisseur"
            }
        }

        return DiscoveredCloudModel(
            id = id,
            displayName = displayName,
            isFree = isFree,
            pricingHint = hint,
            contextLength = ctxLen,
        )
    }
}
