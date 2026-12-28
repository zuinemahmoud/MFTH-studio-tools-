package com.example.ai

import android.util.Log
import com.example.fx.FxType
import com.example.fx.MixerBus
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withTimeout
import org.json.JSONObject

private const val TAG = "FirebaseGeminiAi"
private const val PRIMARY_MODEL = "gemini-4-hydrogen"
private const val FALLBACK_MODEL = "gemini-3.5-flash-lite"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L

private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded",
)

/**
 * Moteur Gemini natif via Firebase AI Logic (`Firebase.ai`) protégé par App Check.
 * - Zéro clé API embarquée.
 * - Modèle principal : `gemini-4-hydrogen` (`ThinkingLevel.LOW`).
 * - Bascule automatique uniquement sur erreurs transitoires/timeout vers `gemini-3.5-flash-lite` (`ThinkingLevel.MINIMAL`).
 * - Streaming JSON structuré via `Schema.obj(...)` pour des partitions PulseForge fiables et rapides.
 * - Propagation transparente des vraies erreurs (App Check, réseau, quota, timeout).
 */
class FirebaseGeminiAiEngine {

    private val _streamingPreview = MutableStateFlow("")
    val streamingPreview: StateFlow<String> = _streamingPreview.asStateFlow()

    private val scoreSchema: Schema by lazy {
        Schema.obj(
            properties = mapOf(
                "s" to Schema.string(description = "Court résumé musical en français"),
                "bpm" to Schema.integer(description = "Tempo entre 40 et 240"),
                "sw" to Schema.integer(description = "Swing entre 50 et 75"),
                "kit" to Schema.enumeration(
                    values = listOf("808", "909", "lofi", "trap", "techno", "moroccan"),
                    description = "Kit batterie PulseForge",
                ),
                "sc" to Schema.enumeration(
                    values = listOf(
                        "minor", "major", "dorian", "phrygian",
                        "penta_min", "penta_maj",
                        "hijaz", "bayati", "rast", "saba",
                    ),
                    description = "Gamme ou maqam",
                ),
                "r" to Schema.integer(description = "Note tonique 0=C à 11=B"),
                "bp" to Schema.enumeration(
                    values = listOf("808_sub", "acid", "reese", "funk", "deep_house", "pluck"),
                    description = "Preset de basse",
                ),
                "sp" to Schema.enumeration(
                    values = listOf("lead", "pad", "keys", "pluck", "brass", "ambiance"),
                    description = "Preset de synthé",
                ),
                "d" to Schema.obj(
                    properties = mapOf(
                        "0" to Schema.string(description = "Kick : 16 chars parmi X, x, g, ."),
                        "1" to Schema.string(description = "Snare/Clap : 16 chars parmi X, x, g, ."),
                        "2" to Schema.string(description = "Hi-Hat fermé : 16 chars parmi X, x, g, ."),
                        "3" to Schema.string(description = "Hi-Hat ouvert : 16 chars parmi X, x, g, ."),
                        "4" to Schema.string(description = "Percussion : 16 chars parmi X, x, g, ."),
                    ),
                    optionalProperties = listOf("3", "4"),
                ),
                "b" to Schema.string(description = "Notes basse compactes ex: 0:36a,6:39s,10:43"),
                "y" to Schema.string(description = "Accords/mélodie synthé ex: 0:0C,4:3C,8:4C,12:5"),
                "fx" to Schema.array(
                    items = Schema.obj(
                        properties = mapOf(
                            "bus" to Schema.enumeration(listOf("drums", "bass", "synth", "master")),
                            "type" to Schema.enumeration(FxType.entries.map { it.id }),
                            "bypass" to Schema.boolean(),
                        ),
                    ),
                    description = "Effets optionnels à activer ou couper",
                ),
            ),
            optionalProperties = listOf("sw", "bp", "sp", "b", "y", "fx"),
        )
    }

    private fun buildModel(modelName: String, level: ThinkingLevel): GenerativeModel =
        Firebase.ai.generativeModel(
            modelName = modelName,
            systemInstruction = content {
                text(
                    "Tu es le compositeur musical temps réel de PulseForge. " +
                        "Compose des grooves expressifs, musicaux et immédiatement jouables. " +
                        "Dans 'd', utilise exactement 16 caractères parmi X (fort), x (moyen), g (ghost), . (silence). " +
                        "Dans 'b', format step:midi[a|s] séparés par des virgules (step 0..15, midi 28..56, a=accent, s=slide). " +
                        "Dans 'y', format step:deg[C] séparés par des virgules (step 0..15, deg 0..6, C=accord). " +
                        "Respecte les styles demandés (ex. Trap, Techno, House, Deep House, Acid, Lo-Fi, Drill, Afrobeat, DnB, Reggaeton, Maqâm marocain Hijaz/Bayati/Rast/Saba).",
                )
            },
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = scoreSchema
                maxOutputTokens = 4096
                thinkingConfig = thinkingConfig {
                    thinkingLevel = level
                }
            },
        )

    private val primaryModel by lazy {
        // gemini-4-hydrogen rejette MINIMAL avec HTTP 400 : LOW garantit latence réduite sans erreur.
        buildModel(PRIMARY_MODEL, ThinkingLevel.LOW)
    }

    private val fallbackModel by lazy {
        buildModel(FALLBACK_MODEL, ThinkingLevel.MINIMAL)
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) {
            return true
        }
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase()
            if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { phrase -> phrase in message }
        }
        return false
    }

    private suspend fun <T> runWithFallback(
        block: suspend (GenerativeModel, String) -> T,
    ): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primaryModel, PRIMARY_MODEL) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model $PRIMARY_MODEL timed out after ${PRIMARY_TIMEOUT_MS}ms; falling back", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) {
                throw e
            }
            Log.w(TAG, "Primary model $PRIMARY_MODEL hit transient error; falling back to $FALLBACK_MODEL", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallbackModel, FALLBACK_MODEL) }
    }

    suspend fun generatePlan(
        prompt: String,
        context: StudioAiContext,
        mode: MicroScoreMode,
    ): AiPlanResult {
        _streamingPreview.value = ""
        val t0 = System.nanoTime()
        val userPrompt = buildString {
            append("Demande : ").append(prompt).append('\n')
            append("Mode : ").append(mode.label).append(" (Contrôle : ").append(context.controlMode.label).append(")\n")
            append("Contexte studio : BPM=").append(context.bpm)
            append(", Swing=").append(context.swingPercent).append('%')
            append(", Kit=").append(context.kitId)
            append(", Tonique=").append(context.rootNote)
            append(", Gamme=").append(context.scaleId)
            append(", Basse=").append(context.bassPresetId)
            append(", Synthé=").append(context.synthPresetId)
            append(", Longueur=").append(context.patternLengthSteps).append(" pas.")
            if (context.librarySamplesSummary.isNotEmpty()) {
                append("\nBibliothèque utilisateur : ").append(context.librarySamplesSummary.joinToString(", "))
            }
        }

        return try {
            val (jsonString, usedModel) = runWithFallback { model, modelName ->
                val buffer = StringBuilder()
                model.generateContentStream(userPrompt).collect { chunk ->
                    val delta = chunk.text
                    if (!delta.isNullOrEmpty()) {
                        buffer.append(delta)
                        _streamingPreview.value = buffer.toString()
                    }
                }
                buffer.toString() to modelName
            }
            val latencyMs = ((System.nanoTime() - t0) / 1_000_000L).coerceAtLeast(1L)
            _streamingPreview.value = ""

            if (jsonString.isBlank()) {
                return AiPlanResult(
                    summary = "Gemini n'a retourné aucune partition.",
                    actions = emptyList(),
                    sourceLabel = "Gemini ($usedModel)",
                    usedFallback = false,
                    errorMessage = "Le modèle a retourné une réponse vide.",
                    inferenceLatencyMs = latencyMs,
                )
            }

            // Parsing JSON direct garanti par responseSchema (sans regex ni stripping markdown)
            val root = JSONObject(jsonString)
            val parsed = MicroLlmComposer.parseCompactObject(root)
            val extraFxActions = parseFxArray(root)
            val allActions = parsed.actions + extraFxActions

            if (allActions.isEmpty()) {
                return AiPlanResult(
                    summary = parsed.summary,
                    actions = emptyList(),
                    sourceLabel = "Gemini ($usedModel)",
                    usedFallback = false,
                    errorMessage = "Aucune action musicale valide dans la réponse Gemini.",
                    inferenceLatencyMs = latencyMs,
                )
            }

            val basePlan = AiPlanResult(
                summary = parsed.summary,
                actions = allActions,
                rejectedCount = parsed.rejectedCount,
                sourceLabel = "Gemini · $usedModel",
                usedFallback = false,
                inferenceLatencyMs = latencyMs,
                scriptText = parsed.scriptText,
                suggestions = parsed.suggestions,
            )
            MicroLlmComposer.enrichIfPartial(prompt, context, basePlan)
        } catch (e: TimeoutCancellationException) {
            _streamingPreview.value = ""
            Log.e(TAG, "Gemini generation timed out after fallback attempt", e)
            AiPlanResult(
                summary = "Délai dépassé lors de la génération Gemini.",
                actions = emptyList(),
                sourceLabel = "Gemini (Firebase IA)",
                usedFallback = false,
                errorMessage = "Délai dépassé après bascule automatique. Réessayez ou utilisez le secours local.",
            )
        } catch (e: CancellationException) {
            _streamingPreview.value = ""
            throw e
        } catch (e: IllegalStateException) {
            _streamingPreview.value = ""
            Log.e(TAG, "FirebaseApp non initialisée ou configuration absente", e)
            val raw = e.localizedMessage.orEmpty()
            val msg = if (raw.contains("FirebaseApp", ignoreCase = true)) {
                "Firebase non configuré dans cet APK (google-services.json absent). Utilisez le secours local ou un modèle téléchargé."
            } else {
                raw.take(220).ifBlank { "État Firebase invalide." }
            }
            AiPlanResult(
                summary = "Gemini Firebase indisponible.",
                actions = emptyList(),
                sourceLabel = "Gemini (Firebase IA)",
                usedFallback = false,
                errorMessage = msg,
            )
        } catch (e: Exception) {
            _streamingPreview.value = ""
            Log.e(TAG, "Firebase AI Logic generation failed", e)
            val msg = e.localizedMessage?.take(220) ?: "Erreur Firebase AI Logic."
            AiPlanResult(
                summary = "Échec de la requête Gemini.",
                actions = emptyList(),
                sourceLabel = "Gemini (Firebase IA)",
                usedFallback = false,
                errorMessage = msg,
            )
        }
    }

    suspend fun askTextQuestion(
        question: String,
        systemContext: String,
    ): Result<String> {
        return try {
            val textModel = Firebase.ai.generativeModel(
                modelName = PRIMARY_MODEL,
                systemInstruction = content { text(systemContext) },
                generationConfig = generationConfig {
                    maxOutputTokens = 600
                    thinkingConfig = thinkingConfig { thinkingLevel = ThinkingLevel.LOW }
                },
            )
            val response = withTimeout(PRIMARY_TIMEOUT_MS) {
                textModel.generateContent(question)
            }
            val answer = response.text?.trim().orEmpty()
            if (answer.isBlank()) {
                Result.failure(IllegalStateException("Réponse vide de Gemini."))
            } else {
                Result.success(answer)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(IllegalStateException(e.localizedMessage?.take(180) ?: "Gemini Firebase indisponible."))
        }
    }

    private fun parseFxArray(root: JSONObject): List<AiAction> {
        val arr = root.optJSONArray("fx") ?: return emptyList()
        val out = mutableListOf<AiAction>()
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val bus = MixerBus.entries.firstOrNull { it.id == obj.optString("bus").lowercase() } ?: continue
            val fx = FxType.entries.firstOrNull { it.id == obj.optString("type").lowercase() } ?: continue
            out.add(AiAction.SetFxBypass(bus, fx, obj.optBoolean("bypass", false)))
        }
        return out
    }
}
