package com.example.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        ProjectEntity::class,
        PadConfigEntity::class,
        PatternEntity::class,
        TrackEntity::class,
        StepEntity::class,
        SongEntryEntity::class,
        ProjectStudioStateEntity::class,
        SampleEntity::class,
        CreditEntity::class,
    ],
    version = 3,
    exportSchema = false,
)
abstract class PulseForgeDatabase : RoomDatabase() {
    abstract fun pulseForgeDao(): PulseForgeDao

    companion object {
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `project_studio_state` (
                        `projectId` TEXT NOT NULL,
                        `payloadJson` TEXT NOT NULL,
                        PRIMARY KEY(`projectId`),
                        FOREIGN KEY(`projectId`) REFERENCES `projects`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent(),
                )
            }
        }

        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `samples` (
                        `id` TEXT NOT NULL,
                        `name` TEXT NOT NULL,
                        `categoryId` TEXT NOT NULL,
                        `filePath` TEXT NOT NULL,
                        `durationMs` INTEGER NOT NULL,
                        `sampleRate` INTEGER NOT NULL,
                        `peakDb` REAL NOT NULL,
                        `bpm` INTEGER,
                        `musicalKey` TEXT,
                        `tags` TEXT NOT NULL,
                        `isFavorite` INTEGER NOT NULL,
                        `sourceId` TEXT NOT NULL,
                        `licenseId` TEXT NOT NULL,
                        `author` TEXT NOT NULL,
                        `sourceUrl` TEXT NOT NULL,
                        `createdAtMs` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent(),
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `credits` (
                        `id` TEXT NOT NULL,
                        `sampleId` TEXT NOT NULL,
                        `title` TEXT NOT NULL,
                        `author` TEXT NOT NULL,
                        `licenseId` TEXT NOT NULL,
                        `sourceUrl` TEXT NOT NULL,
                        `createdAtMs` INTEGER NOT NULL,
                        PRIMARY KEY(`id`),
                        FOREIGN KEY(`sampleId`) REFERENCES `samples`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent(),
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_credits_sampleId` ON `credits` (`sampleId`)")
            }
        }

        @Volatile
        private var instance: PulseForgeDatabase? = null

        fun getInstance(context: Context): PulseForgeDatabase =
            instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    PulseForgeDatabase::class.java,
                    "pulseforge.db",
                )
                    .addMigrations(MIGRATION_1_2, MIGRATION_2_3)
                    .build()
                    .also { instance = it }
            }
    }
}
