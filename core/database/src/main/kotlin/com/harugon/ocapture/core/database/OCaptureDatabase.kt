package com.harugon.ocapture.core.database

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        PresetEntity::class, ReferenceImageEntity::class, CalibrationEntity::class, MarkerBoardEntity::class,
        DeviceProfileEntity::class, ProjectEntity::class, SessionEntity::class, TaskEntity::class, CaptureEntity::class,
        KitImportEntity::class,
    ],
    version = 2,
    exportSchema = true,
)
abstract class OCaptureDatabase : RoomDatabase() {
    abstract fun presets(): PresetDao
    abstract fun referenceImages(): ReferenceImageDao
    abstract fun calibrations(): CalibrationDao
    abstract fun markerBoards(): MarkerBoardDao
    abstract fun deviceProfiles(): DeviceProfileDao
    abstract fun projects(): ProjectDao
    abstract fun sessions(): SessionDao
    abstract fun tasks(): TaskDao
    abstract fun captures(): CaptureDao
    abstract fun kitImports(): KitImportDao

    companion object {
        fun create(context: Context): OCaptureDatabase =
            Room.databaseBuilder(context, OCaptureDatabase::class.java, "ocapture.db")
                .addMigrations(MIGRATION_1_2)
                .build()

        /** タスクに基準画像の結び付けを、別の表にまとめ読み込みの控えを足す。既存の行はそのまま残る。 */
        internal val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE tasks ADD COLUMN referenceImageId TEXT")
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `kit_imports` (`id` TEXT NOT NULL, `name` TEXT NOT NULL, " +
                        "`importedAt` INTEGER NOT NULL, `json` TEXT NOT NULL, PRIMARY KEY(`id`))",
                )
            }
        }
    }
}
