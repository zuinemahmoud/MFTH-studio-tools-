package com.example.ai

import com.example.library.SampleDownloader
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.InputStream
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
)

data class CloudDiscoveryResult(
    val models: List<DiscoveredCloudModel>,
    val modelsUrlUsed: String,
    val latencyMs: Long,
    val errorMessage: String? = null,
)

/**
 * Découverte automatique de modèles via endpoint personnalisé / OpenAI-compatible / Gemini
 * avec détection et filtrage des modèles gratuits (OpenRouter `:free`, Groq, Cerebras, NVIDIA, Gemini Free…).
 */
object CloudModelDiscovery {

    val presets: List<CloudEndpointPreset> = listOf(
        CloudEndpointPreset(
            id = "openrouter_free",
            label = "OpenRouter (Gratuit)",
            provider = AiProviderType.OPENAI_COMPAT,
            endpoint = "https://openrouter.ai/api/v1/chat/completions",
            defaultModel = "google/gemma-3-27b-it:free",
            freeFriendly = true,
            hint = "Modèles :free à 0 $ (découverte sans clé requise)",
        ),
        CloudEndpointPreset(
            id = "groq_free",
            label = "Groq (Gratuit)",
            provider = AiProviderType.OPENAI_COMPAT,
            endpoint = "https://api.groq.com/openai/v1/chat/completions",
            defaultModel = "llama-3.3-70b-versatile",
            freeFriendly = true,
            hint = "Offre gratuite rapide avec Llama 3.3 / Qwen / Gemma",
        ),
        CloudEndpointPreset(
            id = "cerebras_free",
            label = "Cerebras (Gratuit)",
            provider = AiProviderType.OPENAI_COMPAT,
            endpoint = "https://api.cerebras.ai/v1/chat/completions",
            defaultModel = "llama-3.3-70b",
            freeFriendly = true,
            hint = "Tier gratuit ultra-rapide",
        ),
        CloudEndpointPreset(
            id = "gemini_free",
            label = "Gemini API (Gratuit)",
            provider = AiProviderType.GEMINI_COMPAT,
            endpoint = "https://generativelanguage.googleapis.com/v1beta/models/gemini-2.5-flash:generateContent",
            defaultModel = "gemini-2.5-flash",
            freeFriendly = true,
            hint = "Google AI Studio gratuit (Flash / Flash-Lite)",
        ),
        CloudEndpointPreset(
            id = "github_models",
            label = "GitHub Models (Gratuit)",
            provider = AiProviderType.OPENAI_COMPAT,
            endpoint = "https://models.inference.ai.azure.com/chat/completions",
            defaultModel = "gpt-4o-mini",
            freeFriendly = true,
            hint = "Quota gratuit avec jeton GitHub PAT",
        ),
        CloudEndpointPreset(
            id = "nvidia_nim",
            label = "NVIDIA NIM (Gratuit)",
            provider = AiProviderType.OPENAI_COMPAT,
            endpoint = "https://integrate.api.nvidia.com/v1/chat/completions",
            defaultModel = "meta/llama-3.3-70b-instruct",
            freeFriendly = true,
            hint = "Crédits gratuits développeur NVIDIA",
        ),
        CloudEndpointPreset(
            id = "mistral",
            label = "Mistral AI",
            provider = AiProviderType.OPENAI_COMPAT,
            endpoint = "https://api.mistral.ai/v1/chat/completions",
            defaultModel = "mistral-small-latest",
            freeFriendly = true,
            hint = "Plan Experiment gratuit disponible",
        ),
        CloudEndpointPreset(
            id = "openai",
            label = "OpenAI",
            provider = AiProviderType.OPENAI_COMPAT,
            endpoint = "https://api.openai.com/v1/chat/completions",
            defaultModel = "gpt-4o-mini",
            freeFriendly = false,
            hint = "API OpenAI officielle",
        ),
    )

    fun deriveModelsUrl(rawEndpoint: String, provider: AiProviderType): Result<String> {
        val trimmed = rawEndpoint.trim()
        val check = SampleDownloader.validateHttpsUrl(trimmed)
        if (check.isFailure) {
            return Result.failure(check.exceptionOrNull() ?: IllegalArgumentException("URL HTTPS invalide"))
        }
        val clean = trimmed.trimEnd('/')
        if (provider == AiProviderType.GEMINI_COMPAT || clean.contains("generativelanguage.googleapis.com", ignoreCase = true)) {
            val base = clean.substringBefore("/models")
            return Result.success("$base/models")
        }
        val resolved = when {
            clean.endsWith("/models") -> clean
            clean.endsWith("/chat/completions") -> clean.removeSuffix("/chat/completions") + "/models"
            clean.endsWith("/completions") -> clean.removeSuffix("/completions") + "/models"
            clean.endsWith("/responses") -> clean.removeSuffix("/responses") + "/models"
            clean.matches(Regex(".*/v\\d+(?:beta\\d*)?")) -> "$clean/models"
            else -> "$clean/models"
        }
        return Result.success(resolved)
    }

    fun normalizeChatEndpoint(rawEndpoint: String, provider: AiProviderType, modelId: String = ""): String {
        val clean = rawEndpoint.trim().trimEnd('/')
        if (clean.isBlank()) return ""
        if (provider == AiProviderType.GEMINI_COMPAT) {
            return if (clean.contains(":generateContent") || clean.contains(":streamGenerateContent")) {
                clean
            } else {
                val base = clean.substringBefore("/models")
                val chosen = modelId.trim().removePrefix("models/").ifBlank { "gemini-2.5-flash" }
                "$base/models/$chosen:generateContent"
            }
        }
        return when {
            clean.endsWith("/chat/completions") -> clean
            clean.endsWith("/models") -> clean.removeSuffix("/models") + "/chat/completions"
            clean.endsWith("/completions") || clean.endsWith("/responses") -> clean
            else -> "$clean/chat/completions"
        }
    }

    suspend fun discoverModels(
        rawEndpoint: String,
        provider: AiProviderType,
        apiKey: String?,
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
        val t0 = System.nanoTime()

        val response = runCatching {
            val conn = (URL(modelsUrl).openConnection() as HttpURLConnection).apply {
                connectTimeout = 10_000
                readTimeout = 15_000
                requestMethod = "GET"
                instanceFollowRedirects = false
                setRequestProperty("Accept", "application/json")
                if (!apiKey.isNullOrBlank()) {
                    if (provider == AiProviderType.GEMINI_COMPAT) {
                        setRequestProperty("x-goog-api-key", apiKey.trim())
                    } else {
                        setRequestProperty("Authorization", "Bearer ${apiKey.trim()}")
                    }
                }
            }
            try {
                val code = conn.responseCode
                val stream = if (code in 200..299) conn.inputStream else conn.errorStream
                val body = readBoundedText(stream, maxChars = 1_048_576)
                if (code !in 200..299) {
                    val hint = when (code) {
                        401, 403 -> "Clé API requise ou refusée ($code) pour lister les modèles."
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
            host.contains("localhost") ||
            host.contains("127.0.0.1")

        val isFree = when {
            isExplicitFree != null -> isExplicitFree
            lowerId.endsWith(":free") || lowerId.contains(":free") || lowerName.contains("(free)") -> true
            provider == AiProviderType.GEMINI_COMPAT && (lowerId.contains("flash") || lowerId.contains("gemma")) -> true
            hostIsFreeTier -> true
            else -> false
        }

        val hint = pricingHint.ifBlank {
            when {
                lowerId.endsWith(":free") -> "Gratuit (:free)"
                isFree -> "Tier gratuit / sans coût"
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
