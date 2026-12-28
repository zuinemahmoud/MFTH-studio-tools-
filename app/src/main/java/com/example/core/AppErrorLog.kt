package com.example.core

import android.os.Build
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class LogSeverity(val label: String) {
    INFO("INFO"),
    WARN("WARN"),
    ERROR("ERREUR"),
    CRASH("CRASH"),
}

data class AppLogEntry(
    val id: Long,
    val timestampMs: Long,
    val severity: LogSeverity,
    val source: String,
    val message: String,
    val detail: String = "",
)

/**
 * Journal interne sécurisé (tampon circulaire de 150 entrées).
 * - Aucun secret (clé API, Bearer token, jeton HuggingFace) n'est jamais écrit en clair.
 * - Capture également les exceptions non gérées avant de déléguer au handler système.
 */
object AppErrorLog {
    private const val MAX_ENTRIES = 150
    private val lock = Any()
    private val buffer = ArrayDeque<AppLogEntry>(MAX_ENTRIES)
    private var nextId = 1L

    @Volatile
    private var crashHandlerInstalled = false

    private val _entries = MutableStateFlow<List<AppLogEntry>>(emptyList())
    val entries: StateFlow<List<AppLogEntry>> = _entries.asStateFlow()

    private val secretPatterns = listOf(
        Regex("""(Bearer\s+)[A-Za-z0-9._\-+=/]{6,}""", RegexOption.IGNORE_CASE),
        Regex("""(sk-[A-Za-z0-9_\-]{6,})"""),
        Regex("""(hf_[A-Za-z0-9_\-]{6,})"""),
        Regex("""(AIza[A-Za-z0-9_\-]{6,})"""),
        Regex("""(gsk_[A-Za-z0-9_\-]{6,})"""),
        Regex("""("api_?key"\s*:\s*")[^"]+"""", RegexOption.IGNORE_CASE),
        Regex("""(x-api-key\s*[:=]\s*)[^\s,;]+""", RegexOption.IGNORE_CASE),
    )

    fun sanitize(raw: String?): String {
        if (raw.isNullOrBlank()) return ""
        var text = raw.trim()
        secretPatterns.forEachIndexed { index, regex ->
            text = when (index) {
                0, 5, 6 -> regex.replace(text) { mr -> "${mr.groupValues[1]}***" }
                else -> regex.replace(text, "***")
            }
        }
        return text.take(1200)
    }

    fun info(source: String, message: String, detail: String = "") {
        record(LogSeverity.INFO, source, message, detail)
    }

    fun warn(source: String, message: String, detail: String = "") {
        record(LogSeverity.WARN, source, message, detail)
    }

    fun error(source: String, message: String, throwable: Throwable? = null) {
        val detail = throwable?.let { "${it::class.simpleName}: ${it.message.orEmpty()}" }.orEmpty()
        record(LogSeverity.ERROR, source, message, detail)
    }

    fun record(
        severity: LogSeverity,
        source: String,
        message: String,
        detail: String = "",
    ) {
        val cleanSource = source.trim().ifBlank { "Studio" }.take(32)
        val cleanMessage = sanitize(message).ifBlank { "Événement sans message" }
        val cleanDetail = sanitize(detail)

        val entry: AppLogEntry
        val snapshot: List<AppLogEntry>
        synchronized(lock) {
            entry = AppLogEntry(
                id = nextId++,
                timestampMs = System.currentTimeMillis(),
                severity = severity,
                source = cleanSource,
                message = cleanMessage,
                detail = cleanDetail,
            )
            if (buffer.size >= MAX_ENTRIES) {
                buffer.removeFirst()
            }
            buffer.addLast(entry)
            snapshot = buffer.toList().asReversed()
        }
        _entries.value = snapshot
    }

    fun clear() {
        synchronized(lock) {
            buffer.clear()
        }
        _entries.value = emptyList()
    }

    fun installUncaughtExceptionHandler() {
        if (crashHandlerInstalled) return
        synchronized(lock) {
            if (crashHandlerInstalled) return
            val previous = Thread.getDefaultUncaughtExceptionHandler()
            Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
                runCatching {
                    val stack = throwable.stackTraceToString().take(900)
                    record(
                        severity = LogSeverity.CRASH,
                        source = "Thread:${thread.name}",
                        message = throwable.message ?: (throwable::class.simpleName ?: "Crash"),
                        detail = stack,
                    )
                }
                previous?.uncaughtException(thread, throwable)
            }
            crashHandlerInstalled = true
        }
    }

    fun exportReport(appVersion: String, themeId: String = ""): String {
        val fmt = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.FRANCE)
        val snapshot = _entries.value
        return buildString {
            appendLine("=== MFTH Studio — PulseForge | Journal de diagnostic ===")
            appendLine("Date export : ${fmt.format(Date())}")
            appendLine("Version     : $appVersion")
            if (themeId.isNotBlank()) appendLine("Thème       : $themeId")
            appendLine("Appareil    : ${Build.MANUFACTURER} ${Build.MODEL} (Android ${Build.VERSION.RELEASE} / SDK ${Build.VERSION.SDK_INT})")
            appendLine("Entrées     : ${snapshot.size}")
            appendLine("----------------------------------------------------------")
            if (snapshot.isEmpty()) {
                appendLine("Aucune erreur ni alerte enregistrée dans cette session.")
            } else {
                snapshot.forEach { e ->
                    val ts = fmt.format(Date(e.timestampMs))
                    appendLine("[$ts] [${e.severity.label}] [${e.source}] ${e.message}")
                    if (e.detail.isNotBlank()) {
                        appendLine("    -> ${e.detail}")
                    }
                }
            }
        }
    }
}
