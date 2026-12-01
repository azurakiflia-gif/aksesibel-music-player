package com.kiffly.music.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import com.kiffly.music.data.local.dao.HistoryDao
import com.kiffly.music.data.local.dao.PlaylistDao
import com.kiffly.music.data.local.dao.SongDao
import com.kiffly.music.data.local.entities.DownloadedSongEntity
import com.kiffly.music.data.local.entities.HistoryEntity
import com.kiffly.music.data.local.entities.PlaylistEntity
import com.kiffly.music.data.local.entities.PlaylistSongCrossRef

@Database(
    entities = [
        DownloadedSongEntity::class,
        PlaylistEntity::class,
        PlaylistSongCrossRef::class,
        HistoryEntity::class
    ],
    version = 1,
    exportSchema = false
)
abstract class KifflyDatabase : RoomDatabase() {
    abstract fun songDao(): SongDao
    abstract fun playlistDao(): PlaylistDao
    abstract fun historyDao(): HistoryDao

    companion object {
        @Volatile
        private var INSTANCE: KifflyDatabase? = null

        fun getInstance(context: Context): KifflyDatabase {
            return INSTANCE ?: synchronized(this) {
                val instance = Room.databaseBuilder(
                    context.applicationContext,
                    KifflyDatabase::class.java,
                    "kiffly_music.db"
                ).fallbackToDestructiveMigration().build()
                INSTANCE = instance
                instance
            }
        }
    }
}
