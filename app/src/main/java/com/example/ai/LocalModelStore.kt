package com.example.ai

import android.content.Context
import android.net.Uri
import android.os.StatFs
import android.provider.OpenableColumns
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import kotlin.coroutines.coroutineContext

data class InstalledLocalModel(
    val id: String,
    val name: String,
    val fileName: String,
    val absolutePath: String,
    val sizeBytes: Long,
    val sha256Short: String,
    val format: String,
    val source: String, // "huggingface" | "import"
    val addedAtMs: Long,
) {
    val sizeMb: Long get() = (sizeBytes / (1024L * 1024L)).coerceAtLeast(if (sizeBytes > 0L) 1L else 0L)
    val isNativeLiteRtLm: Boolean get() = format.equals("litertlm", ignoreCase = true)
    val sizeLabel: String
        get() = if (sizeMb >= 1024L) String.format(java.util.Locale.FRANCE, "%.2f Go", sizeMb / 1024.0) else "$sizeMb Mo"
}

data class ModelTransferProgress(
    val modelId: String,
    val modelName: String,
    val downloadedBytes: Long,
    val totalBytes: Long,
    val speedMbPerSec: Float,
    val isImport: Boolean = false,
) {
    val fraction: Float
        get() = if (totalBytes > 0L) (downloadedBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f) else 0f
    val percent: Int get() = (fraction * 100f).toInt()
}

/**
 * Gestionnaire de stockage des modèles LLM locaux dans l'espace privé `filesDir/models/`.
 * - Téléchargement HTTPS en flux avec suivi des redirections sécurisées (HTTPS uniquement,
 *   suppression de l'en-tête Authorization lors des redirections cross-origin), reprise HTTP Range,
 *   vérification d'espace disque et empreinte SHA-256.
 * - Import depuis le téléphone via SAF (copie vers `filesDir/models/` pour obtenir un chemin absolu
 *   compatible LiteRT-LM, zéro permission de stockage large).
 */
class LocalModelStore(private val context: Context) {

    private val indexLock = Any()

    private val modelsDir: File
        get() = File(context.applicationContext.filesDir, "models").apply { mkdirs() }

    private val indexFile: File
        get() = File(modelsDir, "index.json")

    fun listInstalledModels(): List<InstalledLocalModel> {
        val loaded = synchronized(indexLock) { readIndex() }.filter { item ->
            val f = File(item.absolutePath)
            f.exists() && f.isFile && f.length() > 0L
        }
        return loaded.sortedByDescending { it.addedAtMs }
    }

    fun totalDiskUsageMb(): Long {
        val bytes = listInstalledModels().sumOf { it.sizeBytes }
        return bytes / (1024L * 1024L)
    }

    fun freeStorageMb(): Long {
        return try {
            val st = StatFs(modelsDir.path)
            st.availableBytes / (1024L * 1024L)
        } catch (_: Throwable) {
            0L
        }
    }

    fun deleteModel(modelId: String): Boolean = synchronized(indexLock) {
        val list = readIndex().toMutableList()
        val target = list.firstOrNull { it.id == modelId } ?: return@synchronized false
        runCatching { File(target.absolutePath).delete() }
        list.removeAll { it.id == modelId }
        writeIndex(list)
        true
    }

    suspend fun downloadModel(
        item: CatalogModelFile,
        hfToken: String?,
        onProgress: (ModelTransferProgress) -> Unit,
    ): Result<InstalledLocalModel> = withContext(Dispatchers.IO) {
        val cleanName = sanitizeFileName(item.fileName)
        val destFile = File(modelsDir, cleanName)
        val partFile = File(modelsDir, "$cleanName.part")

        if (item.sizeBytes > 0L) {
            val neededMb = (item.sizeBytes / (1024L * 1024L)) + 128L
            val freeMb = freeStorageMb()
            if (freeMb in 1 until neededMb) {
                return@withContext Result.failure(
                    IllegalStateException("Espace insuffisant : $freeMb Mo libres, ~$neededMb Mo nécessaires."),
                )
            }
        }

        var existingBytes = if (partFile.exists()) partFile.length() else 0L
        if (item.sizeBytes > 0L && existingBytes > item.sizeBytes) {
            partFile.delete()
            existingBytes = 0L
        }

        val downloadRes = runCatching {
            val (conn, finalStatus) = openHttpsWithRedirects(
                startUrl = item.downloadUrl,
                hfToken = hfToken,
                rangeStart = existingBytes,
            )
            try {
                if (finalStatus == 401 || finalStatus == 403) {
                    error("Accès refusé ($finalStatus). Ce modèle nécessite d'accepter sa licence et d'ajouter un jeton Hugging Face dans « Cloud & LAN ».")
                }
                if (finalStatus == 416) {
                    partFile.delete()
                    error("Reprise HTTP invalide (416) — fichier partiel réinitialisé, réessayez.")
                }
                if (finalStatus !in listOf(200, 206)) {
                    error("Téléchargement refusé (HTTP $finalStatus).")
                }

                val isResumed = finalStatus == 206 && existingBytes > 0L
                val contentLength = conn.contentLengthLong
                val totalBytes = when {
                    isResumed && contentLength > 0L -> existingBytes + contentLength
                    contentLength > 0L -> contentLength
                    item.sizeBytes > 0L -> item.sizeBytes
                    else -> 0L
                }
                var written = if (isResumed) existingBytes else 0L
                val startTimeNs = System.nanoTime()

                conn.inputStream.use { input ->
                    FileOutputStream(partFile, isResumed).use { output ->
                        val buffer = ByteArray(64 * 1024)
                        var lastReportMs = 0L
                        while (true) {
                            coroutineContext.ensureActive()
                            val n = input.read(buffer)
                            if (n < 0) break
                            output.write(buffer, 0, n)
                            written += n

                            val nowMs = System.currentTimeMillis()
                            if (nowMs - lastReportMs >= 160L || (totalBytes > 0L && written >= totalBytes)) {
                                lastReportMs = nowMs
                                val elapsedSec = ((System.nanoTime() - startTimeNs) / 1_000_000_000.0).coerceAtLeast(0.1)
                                val deltaBytes = written - (if (isResumed) existingBytes else 0L)
                                val speed = (deltaBytes / (1024.0 * 1024.0) / elapsedSec).toFloat()
                                onProgress(
                                    ModelTransferProgress(
                                        modelId = item.id,
                                        modelName = item.displayName,
                                        downloadedBytes = written,
                                        totalBytes = totalBytes,
                                        speedMbPerSec = speed,
                                    ),
                                )
                            }
                        }
                    }
                }

                if (partFile.length() < 1024L * 1024L) {
                    partFile.delete()
                    error("Fichier téléchargé invalide ou incomplet (< 1 Mo).")
                }
                if (contentLength > 0L && totalBytes > 0L && partFile.length() < totalBytes * 9L / 10L) {
                    error("Téléchargement interrompu (${partFile.length() / (1024 * 1024)} Mo / ${totalBytes / (1024 * 1024)} Mo).")
                }

                if (destFile.exists()) destFile.delete()
                if (!partFile.renameTo(destFile)) {
                    partFile.copyTo(destFile, overwrite = true)
                    partFile.delete()
                }

                val hash = computePartialSha256(destFile)
                val ext = cleanName.substringAfterLast('.', "litertlm").lowercase()
                val installed = InstalledLocalModel(
                    id = item.id,
                    name = item.displayName,
                    fileName = cleanName,
                    absolutePath = destFile.absolutePath,
                    sizeBytes = destFile.length(),
                    sha256Short = hash,
                    format = ext,
                    source = "huggingface",
                    addedAtMs = System.currentTimeMillis(),
                )
                upsertIndex(installed)
                installed
            } finally {
                conn.disconnect()
            }
        }
        downloadRes
    }

    /**
     * Importe un fichier modèle depuis le téléphone (SAF `OpenDocument`) en le copiant vers `filesDir/models/`.
     * Nécessaire pour passer un chemin absolu réel au moteur LiteRT-LM sans aucune permission de stockage large.
     */
    suspend fun importFromUri(
        uri: Uri,
        onProgress: (ModelTransferProgress) -> Unit,
    ): Result<InstalledLocalModel> = withContext(Dispatchers.IO) {
        runCatching {
            val resolver = context.contentResolver
            var displayName = "modele_local.litertlm"
            var totalBytes = 0L
            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    val nameIdx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    val sizeIdx = c.getColumnIndex(OpenableColumns.SIZE)
                    if (nameIdx >= 0) c.getString(nameIdx)?.let { displayName = it }
                    if (sizeIdx >= 0 && !c.isNull(sizeIdx)) totalBytes = c.getLong(sizeIdx)
                }
            }

            val ext = displayName.substringAfterLast('.', "").lowercase()
            if (ext !in setOf("litertlm", "task", "gguf")) {
                error("Extension non reconnue (.$ext). Sélectionnez un fichier .litertlm, .task ou .gguf.")
            }

            val freeMb = freeStorageMb()
            if (totalBytes > 0L) {
                val neededMb = (totalBytes / (1024L * 1024L)) + 64L
                if (freeMb in 1 until neededMb) {
                    error("Espace libre insuffisant pour copier ce modèle ($freeMb Mo libres, ~$neededMb Mo requis).")
                }
            }

            val safeName = sanitizeFileName(displayName)
            val destFile = File(modelsDir, safeName)
            val partFile = File(modelsDir, "$safeName.part")
            val digest = MessageDigest.getInstance("SHA-256")
            var hashedBytes = 0L
            val maxHashBytes = 2L * 1024L * 1024L
            var copied = 0L
            val startNs = System.nanoTime()

            val input = resolver.openInputStream(uri) ?: error("Impossible d'ouvrir le fichier sélectionné.")
            input.use { src ->
                FileOutputStream(partFile, false).use { dst ->
                    val buffer = ByteArray(64 * 1024)
                    var lastReportMs = 0L
                    while (true) {
                        coroutineContext.ensureActive()
                        val n = src.read(buffer)
                        if (n < 0) break
                        dst.write(buffer, 0, n)
                        copied += n
                        if (hashedBytes < maxHashBytes) {
                            val slice = minOf(n.toLong(), maxHashBytes - hashedBytes).toInt()
                            digest.update(buffer, 0, slice)
                            hashedBytes += slice
                        }
                        val nowMs = System.currentTimeMillis()
                        if (nowMs - lastReportMs >= 160L) {
                            lastReportMs = nowMs
                            val elapsedSec = ((System.nanoTime() - startNs) / 1_000_000_000.0).coerceAtLeast(0.1)
                            val speed = (copied / (1024.0 * 1024.0) / elapsedSec).toFloat()
                            onProgress(
                                ModelTransferProgress(
                                    modelId = "import:$safeName",
                                    modelName = displayName,
                                    downloadedBytes = copied,
                                    totalBytes = totalBytes,
                                    speedMbPerSec = speed,
                                    isImport = true,
                                ),
                            )
                        }
                    }
                }
            }

            if (copied <= 0L) {
                partFile.delete()
                error("Fichier modèle vide.")
            }

            if (destFile.exists()) destFile.delete()
            if (!partFile.renameTo(destFile)) {
                partFile.copyTo(destFile, overwrite = true)
                partFile.delete()
            }

            val shaShort = digest.digest().joinToString("") { "%02x".format(it) }.take(12)
            val installed = InstalledLocalModel(
                id = "import:$safeName",
                name = displayName.substringBeforeLast('.'),
                fileName = safeName,
                absolutePath = destFile.absolutePath,
                sizeBytes = destFile.length(),
                sha256Short = shaShort,
                format = ext,
                source = "import",
                addedAtMs = System.currentTimeMillis(),
            )
            upsertIndex(installed)
            installed
        }
    }

    private fun openHttpsWithRedirects(
        startUrl: String,
        hfToken: String?,
        rangeStart: Long,
    ): Pair<HttpURLConnection, Int> {
        var currentUrl = startUrl
        val originHost = URL(startUrl).host
        repeat(6) {
            val parsed = URL(currentUrl)
            if (!parsed.protocol.equals("https", ignoreCase = true)) {
                error("Redirection non HTTPS refusée par sécurité.")
            }
            val conn = (parsed.openConnection() as HttpURLConnection).apply {
                connectTimeout = 15_000
                readTimeout = 60_000
                requestMethod = "GET"
                instanceFollowRedirects = false
                if (!hfToken.isNullOrBlank() && parsed.host.equals(originHost, ignoreCase = true)) {
                    setRequestProperty("Authorization", "Bearer ${hfToken.trim()}")
                }
                if (rangeStart > 0L) {
                    setRequestProperty("Range", "bytes=$rangeStart-")
                }
            }
            val code = conn.responseCode
            if (code in listOf(301, 302, 303, 307, 308)) {
                val next = conn.getHeaderField("Location")
                conn.disconnect()
                if (next.isNullOrBlank()) error("Redirection sans cible.")
                currentUrl = URL(parsed, next).toString()
            } else {
                return conn to code
            }
        }
        error("Trop de redirections HTTPS.")
    }

    private fun computePartialSha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val maxBytes = 2L * 1024L * 1024L
        var readTotal = 0L
        file.inputStream().use { input ->
            val buf = ByteArray(64 * 1024)
            while (readTotal < maxBytes) {
                val toRead = minOf(buf.size.toLong(), maxBytes - readTotal).toInt()
                val n = input.read(buf, 0, toRead)
                if (n < 0) break
                digest.update(buf, 0, n)
                readTotal += n
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }.take(12)
    }

    private fun sanitizeFileName(raw: String): String {
        val cleaned = raw.replace(Regex("[^A-Za-z0-9._-]"), "_").take(100)
        return cleaned.ifBlank { "model_${System.currentTimeMillis()}.litertlm" }
    }

    private fun upsertIndex(entry: InstalledLocalModel) = synchronized(indexLock) {
        val list = readIndex().filterNot { it.id == entry.id || it.fileName == entry.fileName }.toMutableList()
        list.add(0, entry)
        writeIndex(list)
    }

    private fun readIndex(): List<InstalledLocalModel> {
        if (!indexFile.exists()) return emptyList()
        return runCatching {
            val arr = JSONArray(indexFile.readText(Charsets.UTF_8))
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    add(
                        InstalledLocalModel(
                            id = o.optString("id"),
                            name = o.optString("name"),
                            fileName = o.optString("fileName"),
                            absolutePath = o.optString("absolutePath"),
                            sizeBytes = o.optLong("sizeBytes"),
                            sha256Short = o.optString("sha256Short"),
                            format = o.optString("format"),
                            source = o.optString("source"),
                            addedAtMs = o.optLong("addedAtMs"),
                        ),
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun writeIndex(items: List<InstalledLocalModel>) {
        val arr = JSONArray()
        items.forEach { item ->
            arr.put(
                JSONObject().apply {
                    put("id", item.id)
                    put("name", item.name)
                    put("fileName", item.fileName)
                    put("absolutePath", item.absolutePath)
                    put("sizeBytes", item.sizeBytes)
                    put("sha256Short", item.sha256Short)
                    put("format", item.format)
                    put("source", item.source)
                    put("addedAtMs", item.addedAtMs)
                },
            )
        }
        indexFile.writeText(arr.toString(), Charsets.UTF_8)
    }
}
