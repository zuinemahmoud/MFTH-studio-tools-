package com.example.ai

/**
 * Catégories d'actions IA par défaut accessibles partout dans PulseForge.
 */
enum class AiActionCategory(val id: String, val label: String) {
    ALL("all", "Tout"),
    RHYTHM("rhythm", "Rythme"),
    BASS("bass", "Basse"),
    MELODY("melody", "Mélodie"),
    MIX_FX("mix_fx", "Mix & FX"),
    LIVE("live", "Live"),
}

/**
 * Action IA rapide prête à l'emploi (1 clic).
 */
data class AiQuickAction(
    val id: String,
    val label: String,
    val subtitle: String,
    val prompt: String,
    val category: AiActionCategory,
    val recommendedMode: MicroScoreMode = MicroScoreMode.COMPACT_SCORE,
)

/**
 * Macros instantanées 100% locales (0 latence) pour la scène Live et le confort studio.
 */
enum class InstantLiveMacro(val id: String, val label: String, val description: String) {
    DROP("drop", "Drop +", "Boost énergie batterie/basse et filtre ouvert"),
    BREAK("break", "Break", "Coupe la basse/batterie et ouvre le wash"),
    BALANCE("balance", "Auto-Mix", "Équilibre les niveaux des 4 bus"),
    RESET_MACROS("reset_macros", "Reset Macros", "Ramène les 4 macros live à 50%"),
}

/**
 * Catalogue riche d'actions IA par défaut et contextuelles.
 */
object AiQuickActionsCatalog {

    val defaultActions: List<AiQuickAction> = listOf(
        // Rythme
        AiQuickAction(
            id = "rhythm_dense",
            label = "Groove + dense",
            subtitle = "Ajoute des ghost notes et hi-hats",
            prompt = "Enrichis la batterie actuelle avec des hi-hats syncopés, des ghost notes de caisse claire et un kick plus entraînant",
            category = AiActionCategory.RHYTHM,
            recommendedMode = MicroScoreMode.GROOVE_FAST,
        ),
        AiQuickAction(
            id = "rhythm_minimal",
            label = "Épure minimal",
            subtitle = "Allège pour laisser respirer",
            prompt = "Simplifie la rythmique en version minimaliste et hypnotique avec un kick propre et peu d'éléments",
            category = AiActionCategory.RHYTHM,
            recommendedMode = MicroScoreMode.GROOVE_FAST,
        ),
        AiQuickAction(
            id = "rhythm_trap_rolls",
            label = "Trap & Rolls",
            subtitle = "140 BPM · 808 et hi-hats serrés",
            prompt = "Compose un beat Trap 140 bpm avec roulements de hi-hats, grosse 808 et sidechain",
            category = AiActionCategory.RHYTHM,
            recommendedMode = MicroScoreMode.COMPACT_SCORE,
        ),
        AiQuickAction(
            id = "rhythm_moroccan",
            label = "Groove Marocain",
            subtitle = "Percussions organiques & swing",
            prompt = "Compose un groove marocain entraînant au kit moroccan avec swing 58% et gamme hijaz",
            category = AiActionCategory.RHYTHM,
            recommendedMode = MicroScoreMode.COMPACT_SCORE,
        ),

        // Basse
        AiQuickAction(
            id = "bass_punchy",
            label = "Basse + punchy",
            subtitle = "Drive léger & groove syncopé",
            prompt = "Rends la ligne de basse plus agressive et syncopée avec plus de drive et des accents forts",
            category = AiActionCategory.BASS,
            recommendedMode = MicroScoreMode.MELODY_CHORDS,
        ),
        AiQuickAction(
            id = "bass_deep",
            label = "Sub Deep House",
            subtitle = "Ronde, chaude & profonde",
            prompt = "Écris une ligne de basse deep house ronde et hypnotique bien calée sur le kick",
            category = AiActionCategory.BASS,
            recommendedMode = MicroScoreMode.MELODY_CHORDS,
        ),
        AiQuickAction(
            id = "bass_acid",
            label = "Acid 303",
            subtitle = "Slides, accents & résonance",
            prompt = "Génère une séquence acid bass 303 nerveuse avec slides, accents et résonance prononcée",
            category = AiActionCategory.BASS,
            recommendedMode = MicroScoreMode.MELODY_CHORDS,
        ),

        // Mélodie
        AiQuickAction(
            id = "melody_hijaz",
            label = "Mélodie Hijaz",
            subtitle = "Atmosphère envoûtante orientale",
            prompt = "Compose une mélodie Hijaz hypnotique au synthé pluck avec des silences musicaux",
            category = AiActionCategory.MELODY,
            recommendedMode = MicroScoreMode.MELODY_CHORDS,
        ),
        AiQuickAction(
            id = "melody_chords",
            label = "Accords House",
            subtitle = "Nappe & accords riches",
            prompt = "Crée une progression d'accords deep house chaleureuse et aérienne sur 16 pas",
            category = AiActionCategory.MELODY,
            recommendedMode = MicroScoreMode.COMPACT_SCORE,
        ),
        AiQuickAction(
            id = "melody_lofi",
            label = "Lo-Fi Chill",
            subtitle = "88 BPM · Doux & nostalgique",
            prompt = "Compose une ambiance lo-fi chill 88 bpm avec accords feutrés, swing doux et batterie légère",
            category = AiActionCategory.MELODY,
            recommendedMode = MicroScoreMode.COMPACT_SCORE,
        ),
        AiQuickAction(
            id = "melody_arpeggio",
            label = "Arpège Techno",
            subtitle = "Séquence tendue & évolutive",
            prompt = "Crée un arpège synthé techno tendu et hypnotique qui monte en tension sur la boucle",
            category = AiActionCategory.MELODY,
            recommendedMode = MicroScoreMode.MELODY_CHORDS,
        ),

        // Mix & FX
        AiQuickAction(
            id = "mix_auto_balance",
            label = "Mix équilibré",
            subtitle = "Volumes propres & sidechain",
            prompt = "Équilibre le mix global : kick et basse puissants avec sidechain, synthé clair et réverb maîtrisée",
            category = AiActionCategory.MIX_FX,
            recommendedMode = MicroScoreMode.COMPACT_SCORE,
        ),
        AiQuickAction(
            id = "mix_dry_tight",
            label = "Son sec & net",
            subtitle = "Réduit les réverbs & delays",
            prompt = "Coupe la réverb synthé et resserre les effets pour un son club sec et précis",
            category = AiActionCategory.MIX_FX,
            recommendedMode = MicroScoreMode.COMPACT_SCORE,
        ),
        AiQuickAction(
            id = "mix_space",
            label = "Espace & Wash",
            subtitle = "Delay et réverb atmosphériques",
            prompt = "Ajoute de la profondeur spatiale avec réverb ample et écho subtil sur le synthé",
            category = AiActionCategory.MIX_FX,
            recommendedMode = MicroScoreMode.COMPACT_SCORE,
        ),

        // Live
        AiQuickAction(
            id = "live_drop",
            label = "Préparer un Drop",
            subtitle = "Énergie maximale immédiate",
            prompt = "Transforme ce pattern en drop explosif avec batterie puissante, basse présente et compresseur",
            category = AiActionCategory.LIVE,
            recommendedMode = MicroScoreMode.COMPACT_SCORE,
        ),
        AiQuickAction(
            id = "live_break",
            label = "Break dramatique",
            subtitle = "Tension avant la reprise",
            prompt = "Transforme ce pattern en break dramatique sans gros kick, avec nappe synthé et filtre ouvert",
            category = AiActionCategory.LIVE,
            recommendedMode = MicroScoreMode.COMPACT_SCORE,
        ),
        AiQuickAction(
            id = "live_remix",
            label = "Remix surprise",
            subtitle = "Réinvente le groove actuel",
            prompt = "Remixe entièrement ce morceau tout en gardant un groove cohérent et dansant",
            category = AiActionCategory.LIVE,
            recommendedMode = MicroScoreMode.COMPACT_SCORE,
        ),
        AiQuickAction(
            id = "rhythm_pad_fill",
            label = "Fill & Rolls pads",
            subtitle = "Transitions & vélocités vivantes",
            prompt = "Ajoute des fills de percussions, des roulements expressifs et des accents dynamiques sur les 4 derniers pas",
            category = AiActionCategory.RHYTHM,
            recommendedMode = MicroScoreMode.GROOVE_FAST,
        ),
        AiQuickAction(
            id = "melody_scale_lock",
            label = "Accords en gamme",
            subtitle = "Harmonie verrouillée & fluide",
            prompt = "Compose une progression d'accords riche et cohérente strictement verrouillée sur la gamme active",
            category = AiActionCategory.MELODY,
            recommendedMode = MicroScoreMode.MELODY_CHORDS,
        ),
        AiQuickAction(
            id = "mix_sidechain_pump",
            label = "Sidechain expressif",
            subtitle = "Pompe club & ouverture de filtre",
            prompt = "Renforce le sidechain basse/synthé calé sur le kick avec un filtre plus ouvert et un mix Master équilibré",
            category = AiActionCategory.MIX_FX,
            recommendedMode = MicroScoreMode.COMPACT_SCORE,
        ),
        AiQuickAction(
            id = "rhythm_32_progress",
            label = "Groove 32 pas évolutif",
            subtitle = "2 mesures avec fill en fin de boucle",
            prompt = "Passe en 32 pas et compose un groove évolutif avec fills sur les 4 derniers pas et hi-hats variés",
            category = AiActionCategory.RHYTHM,
            recommendedMode = MicroScoreMode.COMPACT_SCORE,
        ),
        AiQuickAction(
            id = "bass_amapiano",
            label = "Log Drum Amapiano",
            subtitle = "112 BPM · Groove afro rebondissant",
            prompt = "Compose un groove amapiano afrobeat 112 bpm avec log drum rebondissant sur 32 pas et percussions organiques",
            category = AiActionCategory.BASS,
            recommendedMode = MicroScoreMode.COMPACT_SCORE,
        ),
        AiQuickAction(
            id = "melody_afro_rhodes",
            label = "Rhodes Afro-Chill",
            subtitle = "Accords chauds & mélodie soyeuse",
            prompt = "Crée une progression d'accords warm Rhodes afrobeat sur 32 pas avec swing 58% et réverb douce",
            category = AiActionCategory.MELODY,
            recommendedMode = MicroScoreMode.COMPACT_SCORE,
        ),
        AiQuickAction(
            id = "live_64_epic",
            label = "Arrangement 64 pas",
            subtitle = "4 mesures complètes prêtes pour Live",
            prompt = "Passe le morceau en 64 pas complets avec intro, montée progressive, fills batterie et mastering club punchy",
            category = AiActionCategory.LIVE,
            recommendedMode = MicroScoreMode.COMPACT_SCORE,
        ),
        AiQuickAction(
            id = "rhythm_dnb_fast",
            label = "Breakbeat DnB 174",
            subtitle = "174 BPM · Amen Break rapide",
            prompt = "Passe à 174 BPM au kit DnB avec roulements de caisse claire rapides et charley syncopé",
            category = AiActionCategory.RHYTHM,
            recommendedMode = MicroScoreMode.GROOVE_FAST,
        ),
        AiQuickAction(
            id = "rhythm_reggaeton_dembow",
            label = "Dembow Latino",
            subtitle = "96 BPM · Timbales & syncopes",
            prompt = "Compose une rythmique dembow reggaeton 96 BPM avec percussions timbales et kick lourd",
            category = AiActionCategory.RHYTHM,
            recommendedMode = MicroScoreMode.COMPACT_SCORE,
        ),
        AiQuickAction(
            id = "bass_drill_sliding",
            label = "Drill 808 Glides",
            subtitle = "Basse 808 avec glissandi rapides",
            prompt = "Crée une ligne de basse drill percutante avec de longs slides et des montées d'octave",
            category = AiActionCategory.BASS,
            recommendedMode = MicroScoreMode.MELODY_CHORDS,
        ),
        AiQuickAction(
            id = "melody_synthwave_neon",
            label = "Synthwave 80s",
            subtitle = "Arpège rétro & accords néon",
            prompt = "Compose une mélodie rétro synthwave 106 BPM avec nappe analogique et arpège trance",
            category = AiActionCategory.MELODY,
            recommendedMode = MicroScoreMode.COMPACT_SCORE,
        ),
        AiQuickAction(
            id = "melody_oriental_flute",
            label = "Flûte Maqâm Bayati",
            subtitle = "Mélodie envoûtante et microtonale",
            prompt = "Compose une mélodie orientale au son de flûte dans le maqâm bayati avec ornements",
            category = AiActionCategory.MELODY,
            recommendedMode = MicroScoreMode.MELODY_CHORDS,
        ),
        AiQuickAction(
            id = "mix_french_touch",
            label = "Mix French Touch",
            subtitle = "Sidechain profond & chorus large",
            prompt = "Applique un sidechain French Touch intense sur le synthé et la basse avec un chorus brillant",
            category = AiActionCategory.MIX_FX,
            recommendedMode = MicroScoreMode.COMPACT_SCORE,
        ),
    )

    fun filterByCategory(category: AiActionCategory): List<AiQuickAction> =
        if (category == AiActionCategory.ALL) defaultActions
        else defaultActions.filter { it.category == category }

    fun findById(id: String): AiQuickAction? = defaultActions.firstOrNull { it.id == id }

    /** Retourne la catégorie IA la plus pertinente pour un écran donné du studio. */
    fun recommendedCategoryFor(destinationId: String): AiActionCategory = when (destinationId) {
        "pads", "sequencer", "create" -> AiActionCategory.RHYTHM
        "bass" -> AiActionCategory.BASS
        "synth" -> AiActionCategory.MELODY
        "mixer_fx", "export_midi", "diagnostic" -> AiActionCategory.MIX_FX
        "live", "patterns" -> AiActionCategory.LIVE
        else -> AiActionCategory.ALL
    }

    /** Retourne les actions IA rapides prioritaires adaptées à l'écran actif. */
    fun contextualActionsFor(destinationId: String, limit: Int = 4): List<AiQuickAction> {
        val cat = recommendedCategoryFor(destinationId)
        val primary = if (cat == AiActionCategory.ALL) defaultActions else filterByCategory(cat)
        if (primary.size >= limit) return primary.take(limit)
        val extras = defaultActions.filter { it !in primary }
        return (primary + extras).take(limit)
    }

    /**
     * Enrichit un prompt court avec le contexte live courant (écran actif, tempo, gamme, kit)
     * pour aider Gemini et les micro-LLM à rester cohérents avec la session.
     */
    fun buildContextualPrompt(basePrompt: String, context: StudioAiContext): String {
        val clean = basePrompt.trim()
        if (clean.isEmpty()) return clean
        return buildString {
            append(clean)
            append(" [Contexte session: ")
            append("${context.bpm} BPM, swing ${context.swingPercent}%, ")
            append("kit ${context.kitId}, gamme ${context.scaleId}, ")
            append("pattern ${context.patternLengthSteps} pas]")
        }
    }
}
