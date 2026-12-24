package com.example.ai

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

enum class ModelSizeTier(val id: String, val label: String) {
    ALL("all", "Tous"),
    ULTRA_LIGHT("ultra", "≤ 1 Go"),
    BALANCED("balanced", "1 – 3 Go"),
    HEAVY("heavy", "> 3 Go"),
}

data class CatalogModelFile(
    val id: String,
    val repoId: String,
    val fileName: String,
    val displayName: String,
    val family: String,
    val parameterLabel: String,
    val sizeMb: Long,
    val sizeBytes: Long,
    val recommendedRamMb: Long,
    val backendsLabel: String,
    val format: String,
    val gated: Boolean,
    val isCurated: Boolean,
    val note: String,
) {
    val downloadUrl: String
        get() = "https://huggingface.co/$repoId/resolve/main/$fileName"

    val isNativeLiteRtLm: Boolean
        get() = format.equals("litertlm", ignoreCase = true)

    val sizeLabel: String
        get() = when {
            sizeMb >= 1024L -> String.format(java.util.Locale.FRANCE, "%.2f Go", sizeMb / 1024.0)
            sizeMb > 0L -> "$sizeMb Mo"
            else -> "Taille auto (HF)"
        }

    val tier: ModelSizeTier
        get() = when {
            sizeMb in 1..1024 -> ModelSizeTier.ULTRA_LIGHT
            sizeMb in 1025..3072 -> ModelSizeTier.BALANCED
            sizeMb > 3072 -> ModelSizeTier.HEAVY
            else -> ModelSizeTier.BALANCED
        }
}

data class HfRepoSummary(
    val repoId: String,
    val displayName: String,
    val downloads: Int,
    val gated: Boolean,
    val hasLiteRtLmTag: Boolean,
)

/**
 * Catalogue vérifié de modèles LiteRT-LM + navigateur temps réel Hugging Face (`litert-community`).
 * - Liste de départ basée exclusivement sur des dépôts et fichiers officiellement vérifiés.
 * - Exploration en direct de l'API publique Hugging Face Hub pour accéder à des dizaines de modèles
 *   `.litertlm` / `.task` avec leurs tailles exactes en octets.
 */
object LocalModelCatalog {

    private const val HF_API_BASE = "https://huggingface.co/api/models"
    private const val TIMEOUT_MS = 12_000

    /** Liste vérifiée prête au téléchargement direct (sans aucun fichier inventé). */
    val curatedStarterModels: List<CatalogModelFile> = listOf(
        CatalogModelFile(
            id = "litert-community/Qwen3-0.6B/Qwen3-0.6B_dynamic_wi4b32_afp32.litertlm",
            repoId = "litert-community/Qwen3-0.6B",
            fileName = "Qwen3-0.6B_dynamic_wi4b32_afp32.litertlm",
            displayName = "Qwen 3 0.6B (INT4 Ultra-léger)",
            family = "Qwen 3",
            parameterLabel = "0.6B",
            sizeMb = 328L,
            sizeBytes = 328L * 1024L * 1024L,
            recommendedRamMb = 2048L,
            backendsLabel = "CPU · GPU (0.19+ recom. GPU)",
            format = "litertlm",
            gated = false,
            isCurated = true,
            note = "Le plus léger et rapide : idéal pour petits téléphones, rythmiques et JSON courts.",
        ),
        CatalogModelFile(
            id = "litert-community/Qwen3-0.6B/Qwen3-0.6B.litertlm",
            repoId = "litert-community/Qwen3-0.6B",
            fileName = "Qwen3-0.6B.litertlm",
            displayName = "Qwen 3 0.6B (INT8 Standard)",
            family = "Qwen 3",
            parameterLabel = "0.6B",
            sizeMb = 586L,
            sizeBytes = 586L * 1024L * 1024L,
            recommendedRamMb = 3072L,
            backendsLabel = "CPU · GPU (LiteRT-LM 0.18+)",
            format = "litertlm",
            gated = false,
            isCurated = true,
            note = "Recommandé officiellement pour LiteRT-LM 0.18.0 : bon équilibre vitesse et qualité JSON.",
        ),
        CatalogModelFile(
            id = "litert-community/Qwen3-1.7B/Qwen3_1.7B.litertlm",
            repoId = "litert-community/Qwen3-1.7B",
            fileName = "Qwen3_1.7B.litertlm",
            displayName = "Qwen 3 1.7B",
            family = "Qwen 3",
            parameterLabel = "1.7B",
            sizeMb = 0L,
            sizeBytes = 0L,
            recommendedRamMb = 4096L,
            backendsLabel = "CPU · GPU",
            format = "litertlm",
            gated = false,
            isCurated = true,
            note = "Meilleure cohérence mélodique et harmonique pour générer des partitions de 16 à 32 pas.",
        ),
        CatalogModelFile(
            id = "litert-community/gemma-4-E2B-it-litert-lm/gemma-4-E2B-it.litertlm",
            repoId = "litert-community/gemma-4-E2B-it-litert-lm",
            fileName = "gemma-4-E2B-it.litertlm",
            displayName = "Gemma 4 E2B IT (Officiel)",
            family = "Gemma 4",
            parameterLabel = "E2B",
            sizeMb = 2642L,
            sizeBytes = 2580L * 1024L * 1024L,
            recommendedRamMb = 6144L,
            backendsLabel = "CPU · GPU (LiteRT-LM 0.18+)",
            format = "litertlm",
            gated = false,
            isCurated = true,
            note = "Modèle Google polyvalent : excellente compréhension du français et composition structurée.",
        ),
    )

    /** Dépôts additionnels connus sur `litert-community` à inspecter en un clic pour voir leurs fichiers exacts. */
    val knownCommunityRepos: List<HfRepoSummary> = listOf(
        HfRepoSummary("litert-community/Qwen3-0.6B", "Qwen 3 0.6B", 0, gated = false, hasLiteRtLmTag = true),
        HfRepoSummary("litert-community/Qwen3-1.7B", "Qwen 3 1.7B", 0, gated = false, hasLiteRtLmTag = true),
        HfRepoSummary("litert-community/Qwen2.5-1.5B-Instruct", "Qwen 2.5 1.5B Instruct", 0, gated = false, hasLiteRtLmTag = true),
        HfRepoSummary("litert-community/SmolLM2-1.7B-Instruct", "SmolLM2 1.7B Instruct", 0, gated = false, hasLiteRtLmTag = true),
        HfRepoSummary("litert-community/gemma-4-E2B-it-litert-lm", "Gemma 4 E2B IT", 0, gated = false, hasLiteRtLmTag = true),
        HfRepoSummary("litert-community/Gemma3-1B-IT", "Gemma 3 1B IT (token HF requis)", 0, gated = true, hasLiteRtLmTag = true),
        HfRepoSummary("litert-community/Llama-3.2-1B", "Llama 3.2 1B", 0, gated = true, hasLiteRtLmTag = true),
    )

    fun isCompatibleModelFileName(fileName: String): Boolean {
        val low = fileName.lowercase()
        if (!low.endsWith(".litertlm") && !low.endsWith(".task")) return false
        // Exclut les builds web/NPU mono-puce non exécutables par le runtime Android générique
        if (low.contains("-web.") || low.contains("_web.") || low.endsWith("-web.litertlm")) return false
        if (low.contains("mediatek") || low.contains("tensor_g") || low.contains("qnn") || low.contains("npu")) return false
        return true
    }

    fun inferFamily(repoId: String): String {
        val name = repoId.substringAfterLast('/').lowercase()
        return when {
            name.contains("gemma-4") || name.contains("gemma4") -> "Gemma 4"
            name.contains("gemma-3") || name.contains("gemma3") -> "Gemma 3"
            name.contains("gemma") -> "Gemma"
            name.contains("qwen3") -> "Qwen 3"
            name.contains("qwen2.5") || name.contains("qwen2") -> "Qwen 2.5"
            name.contains("qwen") -> "Qwen"
            name.contains("smollm") -> "SmolLM"
            name.contains("llama") -> "Llama"
            name.contains("phi") -> "Phi"
            name.contains("mistral") -> "Mistral"
            name.contains("deepseek") -> "DeepSeek"
            else -> "LiteRT-LM"
        }
    }

    fun inferRecommendedRamMb(sizeMb: Long): Long = when {
        sizeMb <= 0L -> 4096L
        sizeMb < 500L -> 2048L
        sizeMb < 1000L -> 3072L
        sizeMb < 1800L -> 4096L
        sizeMb < 3000L -> 6144L
        else -> 8192L
    }

    /** Interroge l'API publique Hugging Face Hub pour lister les dépôts `litert-community`. */
    suspend fun fetchCommunityRepos(
        searchQuery: String = "",
        hfToken: String? = null,
        limit: Int = 40,
    ): Result<List<HfRepoSummary>> = withContext(Dispatchers.IO) {
        runCatching {
            val encodedSearch = URLEncoder.encode(searchQuery.trim(), "UTF-8")
            val urlStr = buildString {
                append("$HF_API_BASE?author=litert-community&sort=downloads&direction=-1&limit=$limit")
                if (searchQuery.isNotBlank()) append("&search=$encodedSearch")
            }
            val body = getJson(urlStr, hfToken)
            val arr = JSONArray(body)
            val out = ArrayList<HfRepoSummary>(arr.length())
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val id = obj.optString("id").trim()
                if (id.isEmpty()) continue
                val gatedVal = obj.opt("gated")
                val gated = gatedVal == true || (gatedVal is String && gatedVal != "false" && gatedVal.isNotEmpty())
                val tags = obj.optJSONArray("tags")
                var isLm = id.contains("litert", ignoreCase = true) ||
                    id.contains("gemma", ignoreCase = true) ||
                    id.contains("qwen", ignoreCase = true) ||
                    id.contains("smol", ignoreCase = true) ||
                    id.contains("llama", ignoreCase = true) ||
                    id.contains("phi", ignoreCase = true)
                if (tags != null) {
                    for (t in 0 until tags.length()) {
                        val tag = tags.optString(t).lowercase()
                        if (tag.contains("litert-lm") || tag.contains("text-generation")) {
                            isLm = true
                            break
                        }
                    }
                }
                if (isLm) {
                    out.add(
                        HfRepoSummary(
                            repoId = id,
                            displayName = id.substringAfterLast('/'),
                            downloads = obj.optInt("downloads", 0),
                            gated = gated,
                            hasLiteRtLmTag = true,
                        ),
                    )
                }
            }
            out
        }
    }

    /** Liste les fichiers `.litertlm` / `.task` réels d'un dépôt Hugging Face avec leurs tailles exactes en octets. */
    suspend fun fetchRepoModelFiles(
        repoId: String,
        hfToken: String? = null,
    ): Result<List<CatalogModelFile>> = withContext(Dispatchers.IO) {
        runCatching {
            val body = getJson("$HF_API_BASE/$repoId?blobs=true", hfToken)
            val root = JSONObject(body)
            val gatedVal = root.opt("gated")
            val gated = gatedVal == true || (gatedVal is String && gatedVal != "false" && gatedVal.isNotEmpty())
            val siblings = root.optJSONArray("siblings") ?: JSONArray()
            val family = inferFamily(repoId)
            val out = mutableListOf<CatalogModelFile>()

            for (i in 0 until siblings.length()) {
                val obj = siblings.optJSONObject(i) ?: continue
                val fileName = obj.optString("rfilename").trim()
                if (!isCompatibleModelFileName(fileName)) continue
                val sizeBytes = obj.optLong("size", 0L).takeIf { it > 0L }
                    ?: obj.optJSONObject("lfs")?.optLong("size", 0L)
                    ?: 0L
                val sizeMb = if (sizeBytes > 0L) (sizeBytes / (1024L * 1024L)).coerceAtLeast(1L) else 0L
                val ext = fileName.substringAfterLast('.', "").lowercase()
                val paramMatch = Regex("(\\d+(?:\\.\\d+)?[bBmM]|E\\d+[bB])").find(repoId)
                out.add(
                    CatalogModelFile(
                        id = "$repoId/$fileName",
                        repoId = repoId,
                        fileName = fileName,
                        displayName = fileName.substringBeforeLast('.').replace('_', ' '),
                        family = family,
                        parameterLabel = paramMatch?.groupValues?.getOrNull(1)?.uppercase() ?: "Edge",
                        sizeMb = sizeMb,
                        sizeBytes = sizeBytes,
                        recommendedRamMb = inferRecommendedRamMb(sizeMb),
                        backendsLabel = if (ext == "litertlm") "LiteRT-LM CPU · GPU" else "Format .task",
                        format = ext,
                        gated = gated,
                        isCurated = false,
                        note = if (ext == "litertlm") "Téléchargeable et exécutable localement dans PulseForge." else "Format .task stockable localement.",
                    ),
                )
            }
            out.sortedBy { if (it.sizeBytes > 0L) it.sizeBytes else Long.MAX_VALUE }
        }
    }

    private fun getJson(urlStr: String, hfToken: String?): String {
        val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
            connectTimeout = TIMEOUT_MS
            readTimeout = TIMEOUT_MS
            requestMethod = "GET"
            instanceFollowRedirects = true
            setRequestProperty("Accept", "application/json")
            if (!hfToken.isNullOrBlank()) {
                setRequestProperty("Authorization", "Bearer ${hfToken.trim()}")
            }
        }
        return try {
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val text = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            if (code !in 200..299) {
                val hint = when (code) {
                    401, 403 -> "Accès refusé ($code). Ajoutez un jeton Hugging Face pour les dépôts restreints."
                    404 -> "Dépôt introuvable (404)."
                    429 -> "Limite de requêtes Hugging Face atteinte (429)."
                    else -> "Erreur Hugging Face HTTP $code."
                }
                error(hint)
            }
            text
        } finally {
            conn.disconnect()
        }
    }
}
