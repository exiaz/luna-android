package com.luna.android.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [DownloadEntity::class, DownloadSegmentEntity::class, DownloadHistoryEntity::class],
    version = 4,
    exportSchema = false,
)
abstract class LunaDatabase : RoomDatabase() {
    abstract fun downloadDao(): DownloadDao

    companion object {
        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE downloads ADD COLUMN publishedFolder TEXT")
            }
        }

        private val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE downloads ADD COLUMN contentUri TEXT")
            }
        }

        private val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE downloads ADD COLUMN source_postUrl TEXT")
                db.execSQL("ALTER TABLE downloads ADD COLUMN source_videoWidth INTEGER")
                db.execSQL("ALTER TABLE downloads ADD COLUMN source_videoHeight INTEGER")
                db.execSQL("ALTER TABLE downloads ADD COLUMN source_isVideo INTEGER")
            }
        }

        @Volatile
        private var instance: LunaDatabase? = null

        fun getInstance(context: Context): LunaDatabase = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(
                context.applicationContext,
                LunaDatabase::class.java,
                "luna.db",
            ).addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4).build().also { instance = it }
        }
    }
}
