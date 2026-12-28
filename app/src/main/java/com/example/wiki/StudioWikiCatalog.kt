package com.example.wiki

import com.example.ui.StudioDestination

enum class WikiCategory(val id: String, val label: String) {
    DEMARRAGE("demarrage", "Démarrage"),
    AUDIO("audio", "Audio & Diag"),
    MODULES("modules", "12 Modules"),
    IA_MODES("ia", "IA (A / B)"),
    PROFIL_THEMES("profil", "Thèmes & Profil"),
}

data class WikiArticle(
    val id: String,
    val title: String,
    val category: WikiCategory,
    val summary: String,
    val steps: List<String>,
    val shortcuts: List<String> = emptyList(),
    val targetDestination: StudioDestination? = null,
    val targetLabel: String = "",
    val keywords: List<String> = emptyList(),
)

data class WikiAnswer(
    val text: String,
    val relatedArticles: List<WikiArticle>,
    val sourceLabel: String,
)

/**
 * Base de connaissances interactive complète de PulseForge (MFTH Studio).
 * Couvre les 12 modules, l'audio basse latence, les 2 modes IA, les thèmes et le profil portable.
 */
object StudioWikiCatalog {

    val articles: List<WikiArticle> = listOf(
        WikiArticle(
            id = "quick_start",
            title = "Créer un premier beat en 30 secondes",
            category = WikiCategory.DEMARRAGE,
            summary = "Démarrez avec un kit prêt à l'emploi sur Pads ou générez un groove complet via l'onglet Créer / IA.",
            steps = listOf(
                "Appuyez sur Lecture dans la barre de transport en haut.",
                "Sur Pads : tapez vers le haut pour jouer fort, vers le bas pour jouer doux.",
                "Appuyez longuement sur un pad pour ouvrir son éditeur (filtre, pitch, enveloppe, trim).",
                "Ouvrez le bouton flottant ⚡ en bas à droite pour lancer une action IA rapide contextuelle.",
            ),
            shortcuts = listOf("Double tap knob = reset", "Appui long pad = éditeur", "Bouton ⚡ = actions rapides"),
            targetDestination = StudioDestination.PADS,
            targetLabel = "Ouvrir Pads",
            keywords = listOf("début", "commencer", "beat", "pad", "vélocité", "kit", "premier"),
        ),
        WikiArticle(
            id = "audio_setup",
            title = "Son propre sans grésillement & Setup Auto",
            category = WikiCategory.AUDIO,
            summary = "Le moteur AudioTrack float stéréo s'adapte à la fréquence native et à la taille de bloc de votre téléphone.",
            steps = listOf(
                "Allez dans Diag (icône compteur) et lancez « Analyser & optimiser ce téléphone ».",
                "Laissez le mode sur « Stable (défaut) » en Bluetooth ou sur appareil entrée de gamme.",
                "Activez « Adaptation auto en continu » pour éviter les underruns lors du jeu en direct.",
                "Utilisez le bouton « Test sinus (440 Hz) » pour vérifier la propreté du chemin audio.",
            ),
            shortcuts = listOf("PANIC = coupe toutes les voix", "Éco batterie = réduit les effets visuels"),
            targetDestination = StudioDestination.DIAGNOSTIC,
            targetLabel = "Ouvrir Diag",
            keywords = listOf("son", "grésille", "latence", "underrun", "bluetooth", "tampon", "buffer", "crash", "cpu"),
        ),
        WikiArticle(
            id = "seq_create",
            title = "Séquenceur polyrythmique & Créer",
            category = WikiCategory.MODULES,
            summary = "Peignez jusqu'à 64 pas par piste avec micro-décalage, ratchet (roulements), probabilité et styles instantanés.",
            steps = listOf(
                "Dans Créer : choisissez un style (Trap, Techno, Lo-Fi, Maqâm marocain, Afrobeat…) et la durée cible.",
                "Dans Séq. : activez le mode « Peindre » pour dessiner vite ou « Détail pas » pour ajuster probabilité et ratchet.",
                "Changez la longueur individuelle d'une piste (3, 5, 7, 12 pas…) pour créer des polyrythmies.",
            ),
            targetDestination = StudioDestination.SEQUENCER,
            targetLabel = "Ouvrir Séquenceur",
            keywords = listOf("séquenceur", "pas", "polyrythmie", "ratchet", "probabilité", "créer", "style", "maqam"),
        ),
        WikiArticle(
            id = "bass_synth",
            title = "Basse acide/808 & Synthé polyphonique",
            category = WikiCategory.MODULES,
            summary = "Composez des lignes de basse avec Accent/Slide et des accords quantifiés automatiquement sur votre gamme.",
            steps = listOf(
                "Dans Basse : choisissez un preset (808 Sub, Acid, Reese, Deep House), activez Accent (A) ou Slide (S).",
                "Dans Synthé : sélectionnez une gamme ou un Maqâm (Hijaz, Bayati, Rast, Saba) pour verrouiller toutes les notes justes.",
                "Les degrés 1 à 7 génèrent des accords complets en 1 geste sans fausse note.",
            ),
            targetDestination = StudioDestination.BASS,
            targetLabel = "Ouvrir Basse",
            keywords = listOf("basse", "synthé", "accords", "gamme", "hijaz", "slide", "accent", "piano roll"),
        ),
        WikiArticle(
            id = "mixer_live",
            title = "Mixeur, 14 effets & Mode Live DJ",
            category = WikiCategory.MODULES,
            summary = "Chaînez jusqu'à 14 effets par bus (Drums, Basse, Synthé, Master) et déclenchez des scènes en direct.",
            steps = listOf(
                "Dans Mix/FX : ajustez le volume, les panoramiques, la compression, le sidechain et les envois Reverb/Delay.",
                "Dans Live : déclenchez les macros instantanées (Drop, Break, Tape Stop, Stutter, Balance).",
                "Les vumètres actifs ne tournent que lorsque le module est visible pour économiser batterie et DSP.",
            ),
            targetDestination = StudioDestination.MIXER_FX,
            targetLabel = "Ouvrir Mix/FX",
            keywords = listOf("mixeur", "fx", "effet", "reverb", "delay", "sidechain", "live", "dj", "drop", "break"),
        ),
        WikiArticle(
            id = "library_samples",
            title = "Bibliothèque 60+ sons, micro & import WAV/MP3",
            category = WikiCategory.MODULES,
            summary = "Pré-écoutez plus de 60 sons classés par catégorie, enregistrez au micro ou importez vos WAV/MP3.",
            steps = listOf(
                "Touchez un son dans Samples pour l'écouter immédiatement.",
                "Appuyez sur « Ajouter au Rack » pour l'assigner directement au pad sélectionné.",
                "Importez vos propres WAV/MP3 sans permission large grâce au sélecteur Android sécurisé.",
            ),
            targetDestination = StudioDestination.LIBRARY,
            targetLabel = "Ouvrir Samples",
            keywords = listOf("sample", "bibliothèque", "wav", "mp3", "micro", "enregistrer", "kick", "snare"),
        ),
        WikiArticle(
            id = "ai_modes",
            title = "IA Mode A (Local/Cloud) vs Mode B (Firebase)",
            category = WikiCategory.IA_MODES,
            summary = "Choisissez entre confidentialité 100% locale (LiteRT-LM / Ollama LAN), API OpenAI-compatible (avec profils & fallback infini) ou Gemini Firebase intégré.",
            steps = listOf(
                "Mode Manuel / Assisté / Automatique : choisissez le degré d'autonomie du studio dans IA ou la barre rapide.",
                "Onglet Modèle local : téléchargez un .litertlm (Qwen/Gemma) ou scannez les ports locaux 127.0.0.1.",
                "Onglet Cloud & LAN : enregistrez plusieurs profils API (OpenRouter :free, Groq, Cerebras, Custom), testez la découverte auto et configurez la stratégie de fallback.",
                "Note sécurité : vos clés API restent chiffrées dans Android Keystore et ne sont jamais exportées.",
            ),
            targetDestination = StudioDestination.AI,
            targetLabel = "Ouvrir IA",
            keywords = listOf("ia", "ai", "gemini", "openai", "ollama", "litert", "clé", "api", "profil", "fallback", "streaming"),
        ),
        WikiArticle(
            id = "projects_export",
            title = "Projets, Chaîne Song & Export Stems/MIDI",
            category = WikiCategory.MODULES,
            summary = "Enchaînez plusieurs patterns en morceau complet et exportez en WAV Master, Stems séparés, MIDI ou JSON.",
            steps = listOf(
                "Dans Projets : dupliquez vos patterns (jusqu'à 64) et ajoutez-les à la chaîne Song.",
                "Dans Export : exportez en WAV 16/24-bit, Stems multi-pistes, MIDI standard (.mid) ou JSON portable.",
            ),
            targetDestination = StudioDestination.EXPORT_MIDI,
            targetLabel = "Ouvrir Export",
            keywords = listOf("projet", "pattern", "song", "export", "wav", "stems", "midi", "json"),
        ),
        WikiArticle(
            id = "themes_profile",
            title = "Thèmes (dont Clair/OLED), Taille Texte & Profil Portable",
            category = WikiCategory.PROFIL_THEMES,
            summary = "Personnalisez l'apparence (5 thèmes dont Studio Clair et Noir OLED), la taille du texte et exportez votre profil portable sans secrets.",
            steps = listOf(
                "Changez de thème (Studio Néon, Noir OLED, Studio Clair, Zellige Or, Haut Contraste) dans Diag ou À propos.",
                "Ajustez l'échelle de texte (90% à 125%) et le mode Éco batterie.",
                "Dans Export → Profil Portable : sauvegardez ou restaurez un fichier .pulseforge-profile.json entre appareils (clés API exclues).",
            ),
            targetDestination = StudioDestination.DIAGNOSTIC,
            targetLabel = "Réglages & Thèmes",
            keywords = listOf("thème", "clair", "oled", "contraste", "texte", "profil", "portable", "sauvegarde", "batterie"),
        ),
    )

    fun search(query: String, category: WikiCategory? = null): List<WikiArticle> {
        val q = query.trim().lowercase()
        return articles.filter { article ->
            val catOk = category == null || article.category == category
            if (!catOk) return@filter false
            if (q.isEmpty()) return@filter true
            article.title.lowercase().contains(q) ||
                article.summary.lowercase().contains(q) ||
                article.steps.any { it.lowercase().contains(q) } ||
                article.keywords.any { it.lowercase().contains(q) }
        }
    }

    fun solveOfflineQuestion(query: String): WikiAnswer {
        val q = query.trim()
        if (q.isEmpty()) {
            return WikiAnswer(
                text = "Posez une question sur les pads, l'audio, les 12 modules, l'IA (Modes A/B), les thèmes ou le profil portable.",
                relatedArticles = articles.take(3),
                sourceLabel = "Wiki hors ligne",
            )
        }
        val tokens = q.lowercase().split(Regex("[\\s,.;:!?()']+")).filter { it.length >= 2 }
        val scored = articles.map { art ->
            val haystack = (art.title + " " + art.summary + " " + art.keywords.joinToString(" ") + " " + art.steps.joinToString(" ")).lowercase()
            val score = tokens.count { tok -> haystack.contains(tok) }
            art to score
        }.sortedByDescending { it.second }

        val top = scored.filter { it.second > 0 }.map { it.first }.ifEmpty { articles.take(2) }.take(3)
        val main = top.first()
        val text = buildString {
            appendLine(main.title)
            appendLine(main.summary)
            main.steps.forEachIndexed { idx, step ->
                appendLine("${idx + 1}. $step")
            }
        }.trim()

        return WikiAnswer(
            text = text,
            relatedArticles = top,
            sourceLabel = "Guide Wiki intégré",
        )
    }

    fun buildAiSystemContext(): String = buildString {
        appendLine("Tu es l'assistant Wiki intégré de MFTH Studio — PulseForge (application Android de création musicale).")
        appendLine("Réponds en français clair, concis et actionnable (max 6 lignes) à la question de l'utilisateur en t'appuyant uniquement sur les vraies fonctions de l'app :")
        articles.forEach { a ->
            appendLine("- ${a.title} [${a.category.label}]: ${a.summary}")
        }
    }
}
