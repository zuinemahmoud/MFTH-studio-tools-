package com.example.library

import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.URI
import java.net.URL

/**
 * Téléchargeur HTTPS sécurisé pour samples libres de droits (URL directe WAV/FLAC/OGG/MP3/M4A).
 * - Refuse strictement HTTP en clair, file://, content:// et toute adresse IP privée/locale (anti-SSRF).
 * - Limite la taille à 25 Mo et impose des timeouts de connexion/lecture.
 */
object SampleDownloader {
    private const val MAX_DOWNLOAD_BYTES = 25 * 1024 * 1024
    private const val CONNECT_TIMEOUT_MS = 12_000
    private const val READ_TIMEOUT_MS = 15_000
    private const val MAX_REDIRECTS = 3

    fun validateHttpsUrl(rawUrl: String): Result<URI> = runCatching {
        val trimmed = rawUrl.trim()
        val uri = URI(trimmed)
        if (!uri.scheme.equals("https", ignoreCase = true)) {
            error("Seules les URL HTTPS sécurisées sont autorisées.")
        }
        val host = uri.host?.lowercase()?.trim() ?: error("Nom d'hôte manquant dans l'URL.")
        if (host == "localhost" || host.endsWith(".local") || host.endsWith(".internal")) {
            error("Hôte local interdit.")
        }
        uri
    }

    private fun checkResolvedHostSafe(host: String) {
        val addrs = InetAddress.getAllByName(host)
        for (addr in addrs) {
            if (addr.isAnyLocalAddress || addr.isLoopbackAddress || addr.isLinkLocalAddress ||
                addr.isSiteLocalAddress || addr.isMulticastAddress
            ) {
                error("Adresse réseau privée ou locale refusée par sécurité.")
            }
        }
    }

    fun downloadBytes(rawUrl: String): Result<ByteArray> = runCatching {
        var currentUri = validateHttpsUrl(rawUrl).getOrThrow()
        var redirects = 0
        while (true) {
            val host = currentUri.host ?: error("URL invalide.")
            checkResolvedHostSafe(host)
            val conn = (URL(currentUri.toString()).openConnection() as HttpURLConnection).apply {
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                instanceFollowRedirects = false
                requestMethod = "GET"
                setRequestProperty("User-Agent", "PulseForge-Android/1.0")
            }
            try {
                val code = conn.responseCode
                if (code in 300..399) {
                    if (++redirects > MAX_REDIRECTS) error("Trop de redirections HTTPS.")
                    val loc = conn.getHeaderField("Location") ?: error("Redirection invalide.")
                    val nextUri = currentUri.resolve(loc)
                    currentUri = validateHttpsUrl(nextUri.toString()).getOrThrow()
                    continue
                }
                if (code !in 200..299) {
                    error("Erreur serveur HTTP $code.")
                }
                val declared = conn.contentLengthLong
                if (declared > MAX_DOWNLOAD_BYTES) {
                    error("Fichier trop volumineux (max 25 Mo).")
                }
                val out = ByteArrayOutputStream()
                val buf = ByteArray(16 * 1024)
                var total = 0
                conn.inputStream.use { input ->
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        total += n
                        if (total > MAX_DOWNLOAD_BYTES) error("Téléchargement arrêté : taille max 25 Mo dépassée.")
                        out.write(buf, 0, n)
                    }
                }
                return@runCatching out.toByteArray()
            } finally {
                conn.disconnect()
            }
        }
        @Suppress("UNREACHABLE_CODE")
        ByteArray(0)
    }

    /** Formate l'attribution complète des samples pour export ou partage texte. */
    fun formatCreditsText(credits: List<CreditItem>): String {
        if (credits.isEmpty()) return "Aucun crédit externe enregistré."
        return buildString {
            appendLine("Crédits audio — PulseForge")
            appendLine("---------------------------")
            credits.forEach { c ->
                val authorPart = c.author.ifBlank { "Auteur non précisé" }
                append("• ${c.title} — $authorPart (${c.license.label})")
                if (c.sourceUrl.isNotBlank()) append(" — ${c.sourceUrl}")
                appendLine()
            }
        }
    }
}
