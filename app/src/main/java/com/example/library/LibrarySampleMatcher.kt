package com.example.library

import java.util.Locale

/**
 * Pont intelligent Bibliothèque <-> Pads :
 * - [buildAutoKitMapping] remplit jusqu'à 16 pads d'une banque (A ou B) avec les meilleurs
 *   samples disponibles (priorité aux favoris et correspondance au kit/style demandé).
 * - [scoreSample] permet aussi à l'IA et aux actions rapides de classer les samples par pertinence.
 */
object LibrarySampleMatcher {

    /** Rôles standard des 16 pads d'une banque PulseForge. */
    private data class PadSlotSpec(
        val slotOffset: Int,
        val primaryCategory: SampleCategory,
        val fallbackCategories: List<SampleCategory>,
        val keywords: List<String>,
    )

    private val padSlotSpecs = listOf(
        PadSlotSpec(0, SampleCategory.KICK, listOf(SampleCategory.PERC), listOf("kick", "808", "sub")),
        PadSlotSpec(1, SampleCategory.SNARE, listOf(SampleCategory.CLAP), listOf("snare", "rim")),
        PadSlotSpec(2, SampleCategory.HIHAT, emptyList(), listOf("closed", "hat", "tick")),
        PadSlotSpec(3, SampleCategory.HIHAT, listOf(SampleCategory.PERC), listOf("open", "hat", "ride")),
        PadSlotSpec(4, SampleCategory.CLAP, listOf(SampleCategory.SNARE), listOf("clap", "snap")),
        PadSlotSpec(5, SampleCategory.PERC, listOf(SampleCategory.MOROCCAN), listOf("tom", "low", "bendir")),
        PadSlotSpec(6, SampleCategory.PERC, listOf(SampleCategory.MOROCCAN), listOf("conga", "darbouka", "taarija")),
        PadSlotSpec(7, SampleCategory.PERC, listOf(SampleCategory.MOROCCAN), listOf("shaker", "shekere", "agogo", "cowbell")),
        PadSlotSpec(8, SampleCategory.FX, emptyList(), listOf("riser", "impact", "drop", "tape")),
        PadSlotSpec(9, SampleCategory.HIHAT, listOf(SampleCategory.PERC), listOf("shaker", "ride", "qraqeb")),
        PadSlotSpec(10, SampleCategory.PERC, listOf(SampleCategory.SNARE), listOf("rim", "stick", "wood")),
        PadSlotSpec(11, SampleCategory.BASS, listOf(SampleCategory.MOROCCAN), listOf("808", "log", "guembri", "reese")),
        PadSlotSpec(12, SampleCategory.VOCAL, listOf(SampleCategory.FX), listOf("vocal", "hey", "chop", "breath")),
        PadSlotSpec(13, SampleCategory.SYNTH, listOf(SampleCategory.MOROCCAN), listOf("chord", "rhodes", "oud", "pad")),
        PadSlotSpec(14, SampleCategory.MOROCCAN, listOf(SampleCategory.SYNTH), listOf("oud", "darbouka", "qraqeb", "kalimba")),
        PadSlotSpec(15, SampleCategory.FX, listOf(SampleCategory.VOCAL), listOf("glitch", "laser", "talkbox", "drop")),
    )

    /**
     * Retourne une liste ordonnée `(padIndex -> SampleItem)` pour remplir une banque (0 ou 1)
     * à partir de [samples], en privilégiant le thème [styleHint] (ex: "trap", "lofi", "maroc", "afro", "all")
     * et les favoris de l'utilisateur.
     */
    fun buildAutoKitMapping(
        samples: List<SampleItem>,
        styleHint: String = "all",
        bankIndex: Int = 0,
    ): List<Pair<Int, SampleItem>> {
        if (samples.isEmpty()) return emptyList()
        val safeBank = bankIndex.coerceIn(0, 1)
        val basePad = safeBank * 16
        val styleTerms = styleKeywordsFor(styleHint)
        val usedIds = HashSet<String>()
        val result = mutableListOf<Pair<Int, SampleItem>>()

        padSlotSpecs.forEach { slot ->
            val pool = samples.filter { it.id !in usedIds }
            if (pool.isEmpty()) return@forEach
            val chosen = pool.maxByOrNull { item ->
                scoreSampleForSlot(item, slot, styleTerms)
            } ?: return@forEach
            usedIds.add(chosen.id)
            result.add((basePad + slot.slotOffset) to chosen)
        }
        return result
    }

    /** Score un sample vis-à-vis d'une requête texte / IA et d'une catégorie préférée. */
    fun scoreSample(
        item: SampleItem,
        queryTerms: List<String>,
        preferredCategory: SampleCategory? = null,
    ): Int {
        var score = 0
        if (item.isFavorite) score += 25
        if (preferredCategory != null && item.category == preferredCategory) score += 45
        val hay = "${item.name} ${item.tags} ${item.category.id} ${item.musicalKey.orEmpty()}".lowercase(Locale.ROOT)
        queryTerms.forEach { term ->
            val t = term.trim().lowercase(Locale.ROOT)
            if (t.length >= 2 && hay.contains(t)) {
                score += 18
            }
        }
        return score
    }

    private fun scoreSampleForSlot(
        item: SampleItem,
        slot: PadSlotSpec,
        styleTerms: List<String>,
    ): Int {
        var score = 0
        if (item.category == slot.primaryCategory) score += 100
        else if (item.category in slot.fallbackCategories) score += 40

        if (item.isFavorite) score += 30

        val hay = "${item.name} ${item.tags} ${item.category.id}".lowercase(Locale.ROOT)
        slot.keywords.forEach { kw ->
            if (hay.contains(kw)) score += 16
        }
        styleTerms.forEach { kw ->
            if (hay.contains(kw)) score += 22
        }
        if (item.source != SampleSource.FACTORY) {
            // Léger bonus aux imports / enregistrements personnels de l'utilisateur
            score += 8
        }
        return score
    }

    private fun styleKeywordsFor(hint: String): List<String> {
        val h = hint.lowercase(Locale.ROOT)
        return when {
            h.contains("maroc") || h.contains("gnawa") || h.contains("chaabi") || h.contains("moroc") ->
                listOf("maroc", "bendir", "darbouka", "qraqeb", "oud", "guembri", "taarija")
            h.contains("afro") || h.contains("amapiano") ->
                listOf("afro", "amapiano", "log", "shekere", "agogo", "kalimba", "conga")
            h.contains("phonk") || h.contains("drift") ->
                listOf("phonk", "cowbell", "dirty", "808", "distorted", "tape")
            h.contains("drill") ->
                listOf("drill", "reese", "slide", "counter", "808", "vocal")
            h.contains("lofi") || h.contains("chill") ->
                listOf("lofi", "soft", "warm", "tape", "rhodes", "dusty", "shaker")
            h.contains("techno") || h.contains("house") || h.contains("club") ->
                listOf("909", "techno", "house", "club", "stab", "open")
            h.contains("reggaeton") || h.contains("dembow") || h.contains("latin") ->
                listOf("reggaeton", "dembow", "latin", "timbal", "clave", "bongo", "conga")
            h.contains("dnb") || h.contains("drum and bass") || h.contains("break") ->
                listOf("dnb", "break", "amen", "reese", "fast", "roller", "sub")
            h.contains("synthwave") || h.contains("80s") || h.contains("retro") ->
                listOf("synthwave", "80s", "gated", "analog", "laser", "arcade", "retro")
            h.contains("hardstyle") || h.contains("donk") || h.contains("raw") ->
                listOf("hardstyle", "donk", "raw", "distorted", "heavy", "punch")
            h.contains("funk") || h.contains("gfunk") ->
                listOf("funk", "slap", "vintage", "whistle", "rhodes", "organ")
            h.contains("trap") || h.contains("808") ->
                listOf("trap", "808", "tight", "clap", "tick", "vocal", "hey")
            else -> emptyList()
        }
    }
}
