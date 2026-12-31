package com.example.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
interface PulseForgeDao {
    @Query("SELECT * FROM projects ORDER BY updatedAtMs DESC")
    fun observeProjects(): Flow<List<ProjectEntity>>

    @Query("SELECT * FROM projects WHERE id = :projectId")
    suspend fun getProject(projectId: String): ProjectEntity?

    @Query("SELECT * FROM pad_configs WHERE projectId = :projectId ORDER BY padIndex ASC")
    suspend fun getPads(projectId: String): List<PadConfigEntity>

    @Query("SELECT * FROM patterns WHERE projectId = :projectId ORDER BY orderIndex ASC")
    suspend fun getPatterns(projectId: String): List<PatternEntity>

    @Query("SELECT * FROM tracks WHERE patternId = :patternId ORDER BY padIndex ASC")
    suspend fun getTracks(patternId: String): List<TrackEntity>

    @Query("SELECT * FROM steps WHERE patternId = :patternId")
    suspend fun getSteps(patternId: String): List<StepEntity>

    @Query("SELECT * FROM song_entries WHERE projectId = :projectId ORDER BY orderIndex ASC")
    suspend fun getSongEntries(projectId: String): List<SongEntryEntity>

    @Query("SELECT * FROM project_studio_state WHERE projectId = :projectId")
    suspend fun getStudioState(projectId: String): ProjectStudioStateEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertProject(project: ProjectEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertStudioState(state: ProjectStudioStateEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertPads(pads: List<PadConfigEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertPatterns(patterns: List<PatternEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertTracks(tracks: List<TrackEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSteps(steps: List<StepEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSongEntries(entries: List<SongEntryEntity>)

    @Query("DELETE FROM projects WHERE id = :projectId")
    suspend fun deleteProjectById(projectId: String)

    @Query("DELETE FROM patterns WHERE projectId = :projectId")
    suspend fun deletePatternsForProject(projectId: String)

    @Query("DELETE FROM song_entries WHERE projectId = :projectId")
    suspend fun deleteSongEntriesForProject(projectId: String)

    @Query("DELETE FROM pad_configs WHERE projectId = :projectId")
    suspend fun deletePadsForProject(projectId: String)

    @Transaction
    suspend fun saveFullProject(
        project: ProjectEntity,
        pads: List<PadConfigEntity>,
        patterns: List<PatternEntity>,
        tracks: List<TrackEntity>,
        steps: List<StepEntity>,
        songEntries: List<SongEntryEntity>,
        studioState: ProjectStudioStateEntity,
    ) {
        upsertProject(project)
        upsertStudioState(studioState)
        deletePadsForProject(project.id)
        upsertPads(pads)
        deletePatternsForProject(project.id)
        upsertPatterns(patterns)
        if (tracks.isNotEmpty()) upsertTracks(tracks)
        if (steps.isNotEmpty()) upsertSteps(steps)
        deleteSongEntriesForProject(project.id)
        if (songEntries.isNotEmpty()) upsertSongEntries(songEntries)
    }

    // --- Bibliothèque de samples & crédits (Phase 3) ---
    @Query("SELECT * FROM samples ORDER BY createdAtMs DESC")
    fun observeSamples(): Flow<List<SampleEntity>>

    @Query("SELECT * FROM credits ORDER BY createdAtMs DESC")
    fun observeCredits(): Flow<List<CreditEntity>>

    @Query("SELECT * FROM samples WHERE id = :sampleId")
    suspend fun getSampleById(sampleId: String): SampleEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSample(sample: SampleEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSamples(samples: List<SampleEntity>)

    @Query("UPDATE samples SET isFavorite = NOT isFavorite WHERE id = :sampleId")
    suspend fun toggleSampleFavorite(sampleId: String)

    @Query("DELETE FROM samples WHERE id = :sampleId")
    suspend fun deleteSampleById(sampleId: String)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertCredit(credit: CreditEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertCredits(credits: List<CreditEntity>)

    @Transaction
    suspend fun upsertSampleBatch(samples: List<SampleEntity>, credits: List<CreditEntity>) {
        if (samples.isNotEmpty()) upsertSamples(samples)
        if (credits.isNotEmpty()) upsertCredits(credits)
    }
}
