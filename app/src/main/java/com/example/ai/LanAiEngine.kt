package com.example.ai

import com.example.core.params.ParameterRegistry
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL

/**
 * Client pour serveur LLM sur réseau local (Ollama, LM Studio, llama.cpp).
 * - Valide strictement les URL : n'autorise que les adresses privées RFC-1918 / locales / Tailscale
 *   ou HTTPS, pour ne jamais ouvrir de trafic non chiffré vers l'Internet public.
 * - Aucune clé cloud requise, aucun nom de modèle inventé (découverte réelle via /api/tags ou /v1/models).
 */
object LanAiEngine {
    private const val PROBE_TIMEOUT_MS = 4_000
    private const val CHAT_CONNECT_TIMEOUT_MS = 8_000
    private const val CHAT_READ_TIMEOUT_MS = 45_000

    /** Vérifie si un nom d'hôte est une cible réseau local (RFC-1918, loopback, mDNS ou Tailscale). */
    fun isLocalHost(host: String): Boolean {
        val h = host.lowercase().trim()
        if (h == "localhost" || h == "127.0.0.1" || h == "::1" || h.endsWith(".local") || h.endsWith(".ts.net")) {
            return true
        }
        val ipv4 = Regex("^(\\d{1,3})\\.(\\d{1,3})\\.(\\d{1,3})\\.(\\d{1,3})$").matchEntire(h) ?: return false
        val a = ipv4.groupValues[1].toIntOrNull() ?: return false
        val b = ipv4.groupValues[2].toIntOrNull() ?: return false
        val c = ipv4.groupValues[3].toIntOrNull() ?: return false
        val d = ipv4.groupValues[4].toIntOrNull() ?: return false
        if (a !in 0..255 || b !in 0..255 || c !in 0..255 || d !in 0..255) return false
        return when {
            a == 10 -> true
            a == 127 -> true
            a == 192 && b == 168 -> true
            a == 172 && b in 16..31 -> true
            else -> false
        }
    }

    /** Valide et normalise l'URL de base d'un serveur LAN (sans slash final). */
    fun validateLanBaseUrl(rawUrl: String): Result<String> = runCatching {
        val clean = rawUrl.trim().trimEnd('/')
        if (clean.isEmpty()) error("Saisissez l'adresse du serveur LAN (ex. https://pc-studio.local:11434).")
        val uri = URI(clean)
        val scheme = uri.scheme?.lowercase() ?: error("Protocole manquant (https:// ou http:// local).")
        val host = uri.host ?: error("Adresse d'hôte invalide.")
        when (scheme) {
            "https" -> { /* HTTPS autorisé sur réseau local et VPN privé */ }
            "http" -> {
                if (!isLocalHost(host)) {
                    error("HTTP non chiffré interdit hors réseau local (192.168.x.x, 10.x.x.x, 172.16–31.x.x, localhost ou .local).")
                }
            }
            else -> error("Protocole non supporté : $scheme")
        }
        clean
    }

    /** Sonde réelle du serveur LAN : mesure la latence (ms) et récupère la liste des modèles installés. */
    suspend fun probeServer(config: LanServerConfig): LanProbeResult = withContext(Dispatchers.IO) {
        val base = validateLanBaseUrl(config.baseUrl).getOrElse { err ->
            return@withContext LanProbeResult(reachable = false, errorMessage = err.message)
        }
        val modelsUrl = base + config.protocol.modelsPath
        val t0 = System.nanoTime()
        runCatching {
            val conn = (URL(modelsUrl).openConnection() as HttpURLConnection).apply {
                connectTimeout = PROBE_TIMEOUT_MS
                readTimeout = PROBE_TIMEOUT_MS
                requestMethod = "GET"
                instanceFollowRedirects = false
                setRequestProperty("Accept", "application/json")
            }
            try {
                val code = conn.responseCode
                val stream = if (code in 200..299) conn.inputStream else conn.errorStream
                val body = CloudModelDiscovery.readBoundedText(stream, maxChars = 524_288)
                if (code !in 200..299) {
                    error("Réponse HTTP $code sur ${config.protocol.modelsPath}")
                }
                val models = parseDiscoveredModels(config.protocol, body)
                val latencyMs = ((System.nanoTime() - t0) / 1_000_000L).coerceAtLeast(1L)
                LanProbeResult(
                    reachable = true,
                    latencyMs = latencyMs,
                    discoveredModels = models,
                )
            } finally {
                conn.disconnect()
            }
        }.getOrElse { err ->
            if (err is CancellationException) throw err
            val msg = err.message ?: "Serveur LAN inaccessible"
            val hint = if (msg.contains("CLEARTEXT", ignoreCase = true)) {
                "Android 9+ bloque HTTP en clair par défaut : utilisez HTTPS sur votre LAN (ex. Tailscale / proxy TLS)."
            } else msg
            LanProbeResult(reachable = false, errorMessage = hint)
        }
    }

    data class LocalPortHit(
        val port: Int,
        val baseUrl: String,
        val protocol: LocalServerProtocol,
        val models: List<String>,
        val latencyMs: Long,
    )

    /**
     * Scanne les ports locaux courants (Ollama 11434, LM Studio 1234, llama.cpp/vLLM 8080/8000/5000)
     * sur la boucle locale `127.0.0.1` avec délai court (650 ms) pour trouver automatiquement
     * un serveur LLM embarqué ou redirigé via ADB/Termux.
     */
    suspend fun scanLocalDevicePorts(): List<LocalPortHit> = withContext(Dispatchers.IO) {
        val targets = listOf(
            11434 to LocalServerProtocol.OLLAMA,
            1234 to LocalServerProtocol.OPENAI_COMPAT,
            8080 to LocalServerProtocol.OPENAI_COMPAT,
            8000 to LocalServerProtocol.OPENAI_COMPAT,
            5000 to LocalServerProtocol.OPENAI_COMPAT,
        )
        val hits = mutableListOf<LocalPortHit>()
        for ((port, proto) in targets) {
            val base = "http://127.0.0.1:$port"
            val t0 = System.nanoTime()
            runCatching {
                val conn = (URL(base + proto.modelsPath).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 650
                    readTimeout = 650
                    requestMethod = "GET"
                    instanceFollowRedirects = false
                    setRequestProperty("Accept", "application/json")
                }
                try {
                    val code = conn.responseCode
                    if (code in 200..299) {
                        val body = CloudModelDiscovery.readBoundedText(conn.inputStream, maxChars = 262_144)
                        val models = runCatching { parseDiscoveredModels(proto, body) }.getOrDefault(emptyList())
                        val latencyMs = ((System.nanoTime() - t0) / 1_000_000L).coerceAtLeast(1L)
                        hits.add(LocalPortHit(port, base, proto, models, latencyMs))
                    }
                } finally {
                    conn.disconnect()
                }
            }
        }
        hits
    }

    suspend fun askTextQuestion(
        question: String,
        systemContext: String,
        config: LanServerConfig,
    ): Result<String> = withContext(Dispatchers.IO) {
        val base = validateLanBaseUrl(config.baseUrl).getOrElse { return@withContext Result.failure(it) }
        val model = config.modelId.trim()
        if (model.isEmpty()) return@withContext Result.failure(IllegalStateException("Aucun modèle LAN sélectionné."))
        runCatching {
            val chatUrl = base + config.protocol.chatPath
            val payload = JSONObject().apply {
                put("model", model)
                if (config.protocol == LocalServerProtocol.OLLAMA) put("stream", false) else put("temperature", 0.35)
                put(
                    "messages",
                    JSONArray().apply {
                        put(JSONObject().put("role", "system").put("content", systemContext))
                        put(JSONObject().put("role", "user").put("content", question))
                    },
                )
            }.toString()
            val conn = (URL(chatUrl).openConnection() as HttpURLConnection).apply {
                connectTimeout = CHAT_CONNECT_TIMEOUT_MS
                readTimeout = CHAT_READ_TIMEOUT_MS
                requestMethod = "POST"
                doOutput = true
                instanceFollowRedirects = false
                setRequestProperty("Content-Type", "application/json; charset=utf-8")
            }
            try {
                OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use { it.write(payload) }
                val code = conn.responseCode
                val stream = if (code in 200..299) conn.inputStream else conn.errorStream
                val text = CloudModelDiscovery.readBoundedText(stream, maxChars = 262_144)
                if (code !in 200..299) error("Erreur HTTP $code du serveur LAN")
                val json = JSONObject(text)
                when (config.protocol) {
                    LocalServerProtocol.OLLAMA -> json.getJSONObject("message").getString("content")
                    LocalServerProtocol.OPENAI_COMPAT -> json.getJSONArray("choices").getJSONObject(0)
                        .getJSONObject("message").getString("content")
                }
            } finally {
                conn.disconnect()
            }
        }
    }

    /** Extrait les identifiants de modèles réels depuis Ollama (/api/tags) ou OpenAI (/v1/models). */
    fun parseDiscoveredModels(protocol: LocalServerProtocol, jsonText: String): List<String> {
        val root = JSONObject(jsonText)
        val out = mutableListOf<String>()
        when (protocol) {
            LocalServerProtocol.OLLAMA -> {
                val arr = root.optJSONArray("models") ?: JSONArray()
                for (i in 0 until arr.length()) {
                    val name = arr.optJSONObject(i)?.optString("name")?.trim().orEmpty()
                    if (name.isNotEmpty()) out.add(name)
                }
            }
            LocalServerProtocol.OPENAI_COMPAT -> {
                val arr = root.optJSONArray("data") ?: JSONArray()
                for (i in 0 until arr.length()) {
                    val id = arr.optJSONObject(i)?.optString("id")?.trim().orEmpty()
                    if (id.isNotEmpty()) out.add(id)
                }
            }
        }
        return out.distinct()
    }

    suspend fun generatePlan(
        prompt: String,
        context: StudioAiContext,
        config: LanServerConfig,
        autoFallback: Boolean,
    ): AiPlanResult = withContext(Dispatchers.IO) {
        val base = validateLanBaseUrl(config.baseUrl).getOrElse { err ->
            return@withContext fallbackOrError(prompt, context, autoFallback, err.message ?: "URL LAN invalide")
        }
        val model = config.modelId.trim()
        if (model.isEmpty()) {
            return@withContext fallbackOrError(
                prompt,
                context,
                autoFallback,
                "Aucun modèle LAN sélectionné. Lancez d'abord « Tester & lister ».",
            )
        }
        val chatUrl = base + config.protocol.chatPath
        val sys = buildCompactPrompt(context)

        val rawResult = runCatching {
            val payload = when (config.protocol) {
                LocalServerProtocol.OLLAMA -> JSONObject().apply {
                    put("model", model)
                    put("stream", false)
                    put("format", "json")
                    put(
                        "messages",
                        JSONArray().apply {
                            put(JSONObject().put("role", "system").put("content", sys))
                            put(JSONObject().put("role", "user").put("content", prompt))
                        },
                    )
                }.toString()
                LocalServerProtocol.OPENAI_COMPAT -> JSONObject().apply {
                    put("model", model)
                    put("temperature", 0.35)
                    put(
                        "messages",
                        JSONArray().apply {
                            put(JSONObject().put("role", "system").put("content", sys))
                            put(JSONObject().put("role", "user").put("content", prompt))
                        },
                    )
                }.toString()
            }

            val conn = (URL(chatUrl).openConnection() as HttpURLConnection).apply {
                connectTimeout = CHAT_CONNECT_TIMEOUT_MS
                readTimeout = CHAT_READ_TIMEOUT_MS
                requestMethod = "POST"
                doOutput = true
                instanceFollowRedirects = false
                setRequestProperty("Content-Type", "application/json; charset=utf-8")
            }
            try {
                OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use { it.write(payload) }
                val code = conn.responseCode
                val stream = if (code in 200..299) conn.inputStream else conn.errorStream
                val text = CloudModelDiscovery.readBoundedText(stream, maxChars = 524_288)
                if (code !in 200..299) error("Erreur HTTP $code du serveur LAN")
                val json = JSONObject(text)
                when (config.protocol) {
                    LocalServerProtocol.OLLAMA -> json.getJSONObject("message").getString("content")
                    LocalServerProtocol.OPENAI_COMPAT -> json.getJSONArray("choices")
                        .getJSONObject(0)
                        .getJSONObject("message")
                        .getString("content")
                }
            } finally {
                conn.disconnect()
            }
        }

        val rawContent = rawResult.getOrElse { err ->
            if (err is CancellationException) throw err
            val msg = err.message ?: "Serveur LAN inaccessible"
            val hint = if (msg.contains("CLEARTEXT", ignoreCase = true)) {
                "HTTP en clair bloqué par Android 9+ : utilisez HTTPS sur votre LAN."
            } else msg
            return@withContext fallbackOrError(prompt, context, autoFallback, hint)
        }

        val parsed = AiActionValidator.parseAndValidateJson(rawContent).getOrElse {
            return@withContext fallbackOrError(
                prompt,
                context,
                autoFallback,
                "Réponse du serveur LAN non conforme au JSON attendu.",
            )
        }

        if (parsed.actions.isEmpty()) {
            return@withContext fallbackOrError(
                prompt,
                context,
                autoFallback,
                "Le modèle LAN n'a retourné aucune action valide.",
            )
        }

        AiPlanResult(
            summary = parsed.summary,
            actions = parsed.actions,
            rejectedCount = parsed.rejectedCount,
            sourceLabel = "LAN ${config.protocol.label} ($model)",
            usedFallback = false,
            fallbackReason = null,
            scriptText = parsed.scriptText,
            suggestions = parsed.suggestions,
        )
    }

    private fun fallbackOrError(
        prompt: String,
        context: StudioAiContext,
        autoFallback: Boolean,
        reason: String,
    ): AiPlanResult {
        return if (autoFallback) {
            OfflineMusicalFallback.generatePlan(prompt, context, reason = reason)
        } else {
            AiPlanResult(
                summary = "Échec serveur LAN : $reason",
                actions = emptyList(),
                sourceLabel = "Serveur LAN",
                usedFallback = false,
                fallbackReason = reason,
            )
        }
    }

    private fun buildCompactPrompt(ctx: StudioAiContext): String =
        AiPromptBuilder.buildScoreSystemPrompt(ctx, compact = true)
}
