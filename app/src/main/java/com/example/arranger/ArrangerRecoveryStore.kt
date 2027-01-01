package com.example.arranger

import org.json.JSONObject
import java.io.File

data class RecoveryCheckpoint(
    val projectId: String,
    val projectName: String,
    val projectJson: String,
    val savedAtMs: Long,
    val schemaVersion: Int,
)

/**
 * Stockage local atomique de récupération après crash (`.tmp` -> rename).
 * Écrit un instantané local lorsqu'une modification non sauvegardée est en cours,
 * et supprime le drapeau « dirty » uniquement lorsque la sauvegarde Room réussit.
 */
class ArrangerRecoveryStore(private val baseDir: File) {

    private val checkpointFile: File get() = File(baseDir, "recovery_checkpoint.json")
    private val tempFile: File get() = File(baseDir, "recovery_checkpoint.tmp")
    private val dirtyFlagFile: File get() = File(baseDir, "recovery_dirty.flag")

    private val lock = Any()

    fun saveCheckpoint(
        projectId: String,
        projectName: String,
        projectJson: String,
        savedAtMs: Long = System.currentTimeMillis(),
        markDirty: Boolean = true,
    ): Boolean = synchronized(lock) {
        runCatching {
            if (!baseDir.exists()) baseDir.mkdirs()
            val payload = JSONObject()
                .put("schemaVersion", ARRANGER_SCHEMA_VERSION)
                .put("projectId", projectId)
                .put("projectName", projectName)
                .put("savedAtMs", savedAtMs)
                .put("projectJson", projectJson)
                .toString()

            tempFile.writeText(payload, Charsets.UTF_8)
            if (checkpointFile.exists()) {
                checkpointFile.delete()
            }
            val renamed = tempFile.renameTo(checkpointFile)
            if (!renamed) {
                checkpointFile.writeText(payload, Charsets.UTF_8)
                tempFile.delete()
            }
            if (markDirty) {
                dirtyFlagFile.writeText(savedAtMs.toString(), Charsets.UTF_8)
            }
            true
        }.getOrDefault(false)
    }

    fun hasPendingRecovery(): Boolean = synchronized(lock) {
        dirtyFlagFile.exists() && checkpointFile.exists() && checkpointFile.length() > 0L
    }

    fun loadPendingCheckpoint(): RecoveryCheckpoint? = synchronized(lock) {
        if (!hasPendingRecovery()) return@synchronized null
        return runCatching {
            val raw = checkpointFile.readText(Charsets.UTF_8)
            val obj = JSONObject(raw)
            val projectJson = obj.optString("projectJson", "")
            if (projectJson.isBlank()) return@runCatching null
            RecoveryCheckpoint(
                projectId = obj.optString("projectId", ""),
                projectName = obj.optString("projectName", "Projet"),
                projectJson = projectJson,
                savedAtMs = obj.optLong("savedAtMs", 0L),
                schemaVersion = obj.optInt("schemaVersion", 1),
            )
        }.getOrNull()
    }

    fun markClean() = synchronized(lock) {
        runCatching {
            if (dirtyFlagFile.exists()) dirtyFlagFile.delete()
        }
        Unit
    }

    fun clearCheckpoint() = synchronized(lock) {
        runCatching {
            if (dirtyFlagFile.exists()) dirtyFlagFile.delete()
            if (checkpointFile.exists()) checkpointFile.delete()
            if (tempFile.exists()) tempFile.delete()
        }
        Unit
    }
}
