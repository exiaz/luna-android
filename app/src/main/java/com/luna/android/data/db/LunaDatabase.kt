package com.luna.android.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [DownloadEntity::class, DownloadSegmentEntity::class, DownloadHistoryEntity::class],
    version = 1,
    exportSchema = false,
)
abstract class LunaDatabase : RoomDatabase() {
    abstract fun downloadDao(): DownloadDao

    companion object {
        @Volatile
        private var instance: LunaDatabase? = null

        fun getInstance(context: Context): LunaDatabase = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(
                context.applicationContext,
                LunaDatabase::class.java,
                "luna.db",
            ).build().also { instance = it }
        }
    }
}
