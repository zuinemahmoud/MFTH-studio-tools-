package com.example.library

import kotlinx.coroutines.flow.Flow

enum class SampleCategory(val id: String, val label: String) {
    ALL("all", "Tous"),
    KICK("kick", "Kick"),
    SNARE("snare", "Snare"),
    HIHAT("hihat", "Hi-Hat"),
    CLAP("clap", "Clap"),
    PERC("perc", "Perc"),
    BASS("bass", "Basse"),
    SYNTH("synth", "Synthé"),
    FX("fx", "FX"),
    VOCAL("vocal", "Voix"),
    MOROCCAN("moroccan", "Maroc"),
    OTHER("other", "Autre");

    companion object {
        fun fromId(id: String): SampleCategory = entries.firstOrNull { it.id == id } ?: OTHER
        val selectableCategories: List<SampleCategory> get() = entries.filter { it != ALL }
    }
}

enum class SampleSource(val id: String, val label: String) {
    FACTORY("factory", "Usine"),
    LOCAL_IMPORT("import", "Import"),
    MIC_RECORDING("mic", "Micro"),
    ONLINE_DOWNLOAD("online", "Web HTTPS"),
    CHOPPED_SLICE("slice", "Slice");

    companion object {
        fun fromId(id: String): SampleSource = entries.firstOrNull { it.id == id } ?: LOCAL_IMPORT
    }
}

enum class SampleLicense(val id: String, val label: String, val commercialSafe: Boolean) {
    USER_OWNED("user", "Personnel", true),
    CC0("cc0", "CC0 (Domaine public)", true),
    ROYALTY_FREE("rf", "Libre de droits", true),
    CC_BY("cc_by", "CC BY (Attribution)", true),
    CC_BY_NC("cc_by_nc", "CC BY-NC (Non commercial)", false);

    companion object {
        fun fromId(id: String): SampleLicense = entries.firstOrNull { it.id == id } ?: USER_OWNED
    }
}

data class SampleItem(
    val id: String,
    val name: String,
    val category: SampleCategory,
    val filePath: String,
    val durationMs: Long,
    val sampleRate: Int,
    val peakDb: Float,
    val bpm: Int? = null,
    val musicalKey: String? = null,
    val tags: String = "",
    val isFavorite: Boolean = false,
    val source: SampleSource = SampleSource.LOCAL_IMPORT,
    val license: SampleLicense = SampleLicense.USER_OWNED,
    val author: String = "",
    val sourceUrl: String = "",
    val createdAtMs: Long = System.currentTimeMillis(),
)

data class CreditItem(
    val id: String,
    val sampleId: String,
    val title: String,
    val author: String,
    val license: SampleLicense,
    val sourceUrl: String,
    val createdAtMs: Long = System.currentTimeMillis(),
)

data class SampleSeedEntry(
    val name: String,
    val pcm: FloatArray,
    val sampleRate: Int,
    val category: SampleCategory,
    val source: SampleSource = SampleSource.FACTORY,
    val license: SampleLicense = SampleLicense.CC0,
    val author: String = "",
    val sourceUrl: String = "",
    val bpm: Int? = null,
    val musicalKey: String? = null,
    val tags: String = "",
)

/**
 * Interface de la bibliothèque de samples (remplaçable/testable).
 */
interface SampleLibraryEngine {
    val samples: Flow<List<SampleItem>>
    val credits: Flow<List<CreditItem>>

    suspend fun saveSamplePcm(
        name: String,
        pcm: FloatArray,
        sampleRate: Int,
        category: SampleCategory,
        source: SampleSource,
        license: SampleLicense = SampleLicense.USER_OWNED,
        author: String = "",
        sourceUrl: String = "",
        bpm: Int? = null,
        musicalKey: String? = null,
        tags: String = "",
    ): SampleItem

    suspend fun saveSamplesBatch(entries: List<SampleSeedEntry>): List<SampleItem> =
        entries.map { entry ->
            saveSamplePcm(
                name = entry.name,
                pcm = entry.pcm,
                sampleRate = entry.sampleRate,
                category = entry.category,
                source = entry.source,
                license = entry.license,
                author = entry.author,
                sourceUrl = entry.sourceUrl,
                bpm = entry.bpm,
                musicalKey = entry.musicalKey,
                tags = entry.tags,
            )
        }

    suspend fun loadSamplePcm(item: SampleItem, targetSampleRate: Int): FloatArray
    suspend fun updateSample(item: SampleItem)
    suspend fun toggleFavorite(sampleId: String)
    suspend fun deleteSample(item: SampleItem)
}
