package com.example.ai

import android.app.ActivityManager
import android.content.Context
import android.net.Uri
import android.os.StatFs
import android.provider.OpenableColumns
import java.security.MessageDigest

/**
 * Inspecteur matériel réel pour l'IA sur l'appareil (LiteRT-LM / modèles quantifiés)
 * et vérificateur d'intégrité SHA-256 pour fichiers modèles locaux (données uniquement, zéro DCL).
 */
object DeviceCapabilityInspector {

    fun inspect(context: Context): DeviceAiCapability {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val mi = ActivityManager.MemoryInfo()
        am.getMemoryInfo(mi)
        val totalRamMb = mi.totalMem / (1024L * 1024L)
        val availRamMb = mi.availMem / (1024L * 1024L)
        val cores = Runtime.getRuntime().availableProcessors()
        val stat = StatFs(context.filesDir.absolutePath)
        val freeStorageMb = (stat.availableBlocksLong * stat.blockSizeLong) / (1024L * 1024L)

        val (title, detail, suitable) = when {
            totalRamMb >= 7500 && freeStorageMb >= 4096 -> Triple(
                "Matériel apte (modèle léger 1–3B Q4)",
                "RAM confortable (${totalRamMb / 1024} Go). Moteur natif LiteRT-LM non embarqué dans cette build : utilisez le serveur LAN ou le fallback musical local.",
                true,
            )
            totalRamMb >= 4500 && freeStorageMb >= 2048 -> Triple(
                "Capacité limitée (modèle très léger < 1B)",
                "Pour préserver la latence audio temps réel, privilégiez un serveur LAN (Ollama / LM Studio) sur votre PC.",
                false,
            )
            else -> Triple(
                "Serveur LAN ou fallback local recommandé",
                "RAM disponible modeste (${availRamMb} Mo). Le moteur musical hors ligne intégré reste instantané et sans impact audio.",
                false,
            )
        }
        return DeviceAiCapability(
            totalRamMb = totalRamMb,
            availableRamMb = availRamMb,
            cpuCores = cores,
            freeStorageMb = freeStorageMb,
            verdictTitle = title,
            verdictDetail = detail,
            suitableForSmallModel = suitable,
        )
    }

    /** Lit les métadonnées + empreinte SHA-256 (lecture seule, aucune exécution dynamique). */
    fun registerModelMetadata(context: Context, uri: Uri): Result<RegisteredLocalModel> = runCatching {
        var displayName = "modele_local"
        var declaredSize = 0L
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { c ->
            if (c.moveToFirst()) {
                displayName = c.getString(0) ?: displayName
                if (!c.isNull(1)) declaredSize = c.getLong(1)
            }
        }
        val ext = displayName.substringAfterLast('.', "").lowercase()
        val formatLabel = when (ext) {
            "litertlm", "task" -> "LiteRT-LM / MediaPipe"
            "gguf" -> "GGUF (llama.cpp)"
            "bin" -> "Binaire modèle"
            else -> "Fichier modèle (${ext.ifBlank { "inconnu" }})"
        }

        // Empreinte partielle rapide sur les premiers 2 Mo pour éviter de saturer la RAM
        val md = MessageDigest.getInstance("SHA-256")
        var totalRead = 0L
        context.contentResolver.openInputStream(uri)?.use { input ->
            val buf = ByteArray(16 * 1024)
            while (totalRead < 2L * 1024L * 1024L) {
                val n = input.read(buf)
                if (n < 0) break
                md.update(buf, 0, n)
                totalRead += n
            }
        } ?: error("Impossible de lire le fichier modèle sélectionné.")

        val digestHex = md.digest().joinToString("") { "%02x".format(it) }.take(12)
        val sizeMb = ((if (declaredSize > 0L) declaredSize else totalRead) / (1024L * 1024L)).coerceAtLeast(1L)
        RegisteredLocalModel(
            name = displayName.take(80),
            sizeMb = sizeMb,
            sha256Short = digestHex,
            formatLabel = formatLabel,
        )
    }
}
