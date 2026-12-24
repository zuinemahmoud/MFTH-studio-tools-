package com.example.data

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "projects")
data class ProjectEntity(
    @PrimaryKey val id: String,
    val name: String,
    val bpm: Int,
    val swingPercent: Int,
    val masterGain: Float,
    val kitId: String,
    val activePatternId: String,
    val songMode: Boolean,
    val updatedAtMs: Long,
)

@Entity(
    tableName = "pad_configs",
    primaryKeys = ["projectId", "padIndex"],
    foreignKeys = [
        ForeignKey(
            entity = ProjectEntity::class,
            parentColumns = ["id"],
            childColumns = ["projectId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("projectId")],
)
data class PadConfigEntity(
    val projectId: String,
    val padIndex: Int,
    val name: String,
    val shortName: String,
    val volume: Float,
    val pan: Float,
    val pitchSemitones: Float,
    val pitchCents: Float,
    val trimStart: Float,
    val trimEnd: Float,
    val attackMs: Float,
    val holdMs: Float,
    val decayMs: Float,
    val filterCutoffHz: Float,
    val filterResonance: Float,
    val drive: Float,
    val reverse: Boolean,
    val loop: Boolean,
    val chokeGroup: Int,
    val sendA: Float,
    val sendB: Float,
    val muted: Boolean,
    val solo: Boolean,
)

@Entity(
    tableName = "patterns",
    foreignKeys = [
        ForeignKey(
            entity = ProjectEntity::class,
            parentColumns = ["id"],
            childColumns = ["projectId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("projectId")],
)
data class PatternEntity(
    @PrimaryKey val id: String,
    val projectId: String,
    val name: String,
    val orderIndex: Int,
    val lengthSteps: Int,
    val sigNumerator: Int,
    val sigDenominator: Int,
    val triplets: Boolean,
)

@Entity(
    tableName = "tracks",
    primaryKeys = ["patternId", "padIndex"],
    foreignKeys = [
        ForeignKey(
            entity = PatternEntity::class,
            parentColumns = ["id"],
            childColumns = ["patternId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("patternId")],
)
data class TrackEntity(
    val patternId: String,
    val padIndex: Int,
    val lengthSteps: Int,
)

@Entity(
    tableName = "steps",
    primaryKeys = ["patternId", "padIndex", "stepIndex"],
    foreignKeys = [
        ForeignKey(
            entity = PatternEntity::class,
            parentColumns = ["id"],
            childColumns = ["patternId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("patternId")],
)
data class StepEntity(
    val patternId: String,
    val padIndex: Int,
    val stepIndex: Int,
    val active: Boolean,
    val velocity: Float,
    val probability: Float,
    val ratchet: Int,
    val microOffset: Float,
    val pitchCents: Float,
)

@Entity(
    tableName = "song_entries",
    foreignKeys = [
        ForeignKey(
            entity = ProjectEntity::class,
            parentColumns = ["id"],
            childColumns = ["projectId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("projectId")],
)
data class SongEntryEntity(
    @PrimaryKey val id: String,
    val projectId: String,
    val patternId: String,
    val orderIndex: Int,
    val repeats: Int,
)

@Entity(
    tableName = "project_studio_state",
    foreignKeys = [
        ForeignKey(
            entity = ProjectEntity::class,
            parentColumns = ["id"],
            childColumns = ["projectId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
)
data class ProjectStudioStateEntity(
    @PrimaryKey val projectId: String,
    val payloadJson: String,
)

@Entity(tableName = "samples")
data class SampleEntity(
    @PrimaryKey val id: String,
    val name: String,
    val categoryId: String,
    val filePath: String,
    val durationMs: Long,
    val sampleRate: Int,
    val peakDb: Float,
    val bpm: Int?,
    val musicalKey: String?,
    val tags: String,
    val isFavorite: Boolean,
    val sourceId: String,
    val licenseId: String,
    val author: String,
    val sourceUrl: String,
    val createdAtMs: Long,
)

@Entity(
    tableName = "credits",
    foreignKeys = [
        ForeignKey(
            entity = SampleEntity::class,
            parentColumns = ["id"],
            childColumns = ["sampleId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("sampleId")],
)
data class CreditEntity(
    @PrimaryKey val id: String,
    val sampleId: String,
    val title: String,
    val author: String,
    val licenseId: String,
    val sourceUrl: String,
    val createdAtMs: Long,
)


