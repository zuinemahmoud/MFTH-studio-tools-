package com.example.library

import android.content.Context
import com.example.data.CreditEntity
import com.example.data.PulseForgeDao
import com.example.data.SampleEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

/**
 * Implémentation locale (Room + stockage privé filesDir/samples/) de [SampleLibraryEngine].
 */
class RoomSampleLibrary(
    context: Context,
    private val dao: PulseForgeDao,
) : SampleLibraryEngine {

    private val samplesDir = File(context.applicationContext.filesDir, "samples").apply { mkdirs() }

    override val samples: Flow<List<SampleItem>> = dao.observeSamples().map { list ->
        list.map { it.toDomain() }
    }

    override val credits: Flow<List<CreditItem>> = dao.observeCredits().map { list ->
        list.map { it.toDomain() }
    }

    override suspend fun saveSamplePcm(
        name: String,
        pcm: FloatArray,
        sampleRate: Int,
        category: SampleCategory,
        source: SampleSource,
        license: SampleLicense,
        author: String,
        sourceUrl: String,
        bpm: Int?,
        musicalKey: String?,
        tags: String,
    ): SampleItem = withContext(Dispatchers.IO) {
        val safePcm = AudioSampleProcessor.clampDuration(pcm, sampleRate)
        if (safePcm.isEmpty()) error("Échantillon audio vide.")
        val id = UUID.randomUUID().toString()
        val safeName = AudioSampleProcessor.sanitizeFileName(name)
        val outFile = File(samplesDir, "${safeName}_${id.take(8)}.wav")
        val wavBytes = AudioSampleProcessor.encodeWav16(safePcm, sampleRate)
        outFile.writeBytes(wavBytes)

        val durationMs = ((safePcm.size.toDouble() / sampleRate) * 1000.0).toLong().coerceAtLeast(1L)
        val peakDb = AudioSampleProcessor.computePeakDb(safePcm)
        val now = System.currentTimeMillis()
        val entity = SampleEntity(
            id = id,
            name = name.trim().ifBlank { safeName }.take(80),
            categoryId = category.id,
            filePath = outFile.absolutePath,
            durationMs = durationMs,
            sampleRate = sampleRate,
            peakDb = peakDb,
            bpm = bpm,
            musicalKey = musicalKey,
            tags = tags.trim().take(120),
            isFavorite = false,
            sourceId = source.id,
            licenseId = license.id,
            author = author.trim().take(80),
            sourceUrl = sourceUrl.trim().take(300),
            createdAtMs = now,
        )
        dao.upsertSample(entity)

        if (source == SampleSource.ONLINE_DOWNLOAD || author.isNotBlank() || license != SampleLicense.USER_OWNED) {
            dao.upsertCredit(
                CreditEntity(
                    id = UUID.randomUUID().toString(),
                    sampleId = id,
                    title = entity.name,
                    author = entity.author,
                    licenseId = license.id,
                    sourceUrl = entity.sourceUrl,
                    createdAtMs = now,
                ),
            )
        }
        entity.toDomain()
    }

    override suspend fun saveSamplesBatch(entries: List<SampleSeedEntry>): List<SampleItem> =
        withContext(Dispatchers.IO) {
            if (entries.isEmpty()) return@withContext emptyList()
            val sampleEntities = ArrayList<SampleEntity>(entries.size)
            val creditEntities = ArrayList<CreditEntity>(entries.size)
            val baseNow = System.currentTimeMillis()
            entries.forEachIndexed { idx, entry ->
                val safePcm = AudioSampleProcessor.clampDuration(entry.pcm, entry.sampleRate)
                if (safePcm.isEmpty()) return@forEachIndexed
                val id = UUID.randomUUID().toString()
                val safeName = AudioSampleProcessor.sanitizeFileName(entry.name)
                val outFile = File(samplesDir, "${safeName}_${id.take(8)}.wav")
                val wavBytes = AudioSampleProcessor.encodeWav16(safePcm, entry.sampleRate)
                outFile.writeBytes(wavBytes)

                val durationMs = ((safePcm.size.toDouble() / entry.sampleRate) * 1000.0).toLong().coerceAtLeast(1L)
                val peakDb = AudioSampleProcessor.computePeakDb(safePcm)
                val created = baseNow + idx
                val entity = SampleEntity(
                    id = id,
                    name = entry.name.trim().ifBlank { safeName }.take(80),
                    categoryId = entry.category.id,
                    filePath = outFile.absolutePath,
                    durationMs = durationMs,
                    sampleRate = entry.sampleRate,
                    peakDb = peakDb,
                    bpm = entry.bpm,
                    musicalKey = entry.musicalKey,
                    tags = entry.tags.trim().take(120),
                    isFavorite = false,
                    sourceId = entry.source.id,
                    licenseId = entry.license.id,
                    author = entry.author.trim().take(80),
                    sourceUrl = entry.sourceUrl.trim().take(300),
                    createdAtMs = created,
                )
                sampleEntities.add(entity)
                if (entry.source == SampleSource.ONLINE_DOWNLOAD ||
                    entry.author.isNotBlank() ||
                    entry.license != SampleLicense.USER_OWNED
                ) {
                    creditEntities.add(
                        CreditEntity(
                            id = UUID.randomUUID().toString(),
                            sampleId = id,
                            title = entity.name,
                            author = entity.author,
                            licenseId = entry.license.id,
                            sourceUrl = entity.sourceUrl,
                            createdAtMs = created,
                        ),
                    )
                }
            }
            dao.upsertSampleBatch(sampleEntities, creditEntities)
            sampleEntities.map { it.toDomain() }
        }

    override suspend fun loadSamplePcm(item: SampleItem, targetSampleRate: Int): FloatArray = withContext(Dispatchers.IO) {
        val file = File(item.filePath)
        // Garde sécurité : garantit que le fichier est bien dans filesDir/samples
        if (!file.canonicalPath.startsWith(samplesDir.canonicalPath)) {
            error("Chemin de sample invalide.")
        }
        if (!file.exists()) error("Fichier audio introuvable sur l'appareil.")
        val decoded = AndroidAudioDecoder.decodeBytes(file.readBytes(), targetSampleRate)
        decoded.pcmMono
    }

    override suspend fun updateSample(item: SampleItem) = withContext(Dispatchers.IO) {
        dao.upsertSample(item.toEntity())
    }

    override suspend fun toggleFavorite(sampleId: String) = withContext(Dispatchers.IO) {
        dao.toggleSampleFavorite(sampleId)
    }

    override suspend fun deleteSample(item: SampleItem) = withContext(Dispatchers.IO) {
        dao.deleteSampleById(item.id)
        try {
            val file = File(item.filePath)
            if (file.canonicalPath.startsWith(samplesDir.canonicalPath) && file.exists()) {
                file.delete()
            }
        } catch (_: Throwable) {
        }
    }

    private fun SampleEntity.toDomain() = SampleItem(
        id = id,
        name = name,
        category = SampleCategory.fromId(categoryId),
        filePath = filePath,
        durationMs = durationMs,
        sampleRate = sampleRate,
        peakDb = peakDb,
        bpm = bpm,
        musicalKey = musicalKey,
        tags = tags,
        isFavorite = isFavorite,
        source = SampleSource.fromId(sourceId),
        license = SampleLicense.fromId(licenseId),
        author = author,
        sourceUrl = sourceUrl,
        createdAtMs = createdAtMs,
    )

    private fun SampleItem.toEntity() = SampleEntity(
        id = id,
        name = name,
        categoryId = category.id,
        filePath = filePath,
        durationMs = durationMs,
        sampleRate = sampleRate,
        peakDb = peakDb,
        bpm = bpm,
        musicalKey = musicalKey,
        tags = tags,
        isFavorite = isFavorite,
        sourceId = source.id,
        licenseId = license.id,
        author = author,
        sourceUrl = sourceUrl,
        createdAtMs = createdAtMs,
    )

    private fun CreditEntity.toDomain() = CreditItem(
        id = id,
        sampleId = sampleId,
        title = title,
        author = author,
        license = SampleLicense.fromId(licenseId),
        sourceUrl = sourceUrl,
        createdAtMs = createdAtMs,
    )
}
