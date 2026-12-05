package com.gbastudio.android.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(entities = [GameEntity::class], version = 1, exportSchema = false)
abstract class AppDatabase : RoomDatabase() {
    abstract fun gameDao(): GameDao

    companion object {
        @Volatile
        private var instance: AppDatabase? = null

        fun get(context: Context): AppDatabase =
            instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "gba-studio.db",
                )
                    // The library is a cache of what is on disk; a schema bump
                    // during development should re-scan rather than crash on
                    // launch with "Room cannot verify the data integrity".
                    .fallbackToDestructiveMigration()
                    .build().also { instance = it }
            }
    }
}
