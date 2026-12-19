package com.gbastudio.android.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface GameDao {
    @Query("SELECT * FROM games WHERE pendingDelete = 0 ORDER BY isFavorite DESC, lastPlayedAt DESC, importedAt DESC")
    fun observeLibrary(): Flow<List<GameEntity>>

    @Query("SELECT * FROM games WHERE pendingDelete = 0 AND lastPlayedAt IS NOT NULL ORDER BY lastPlayedAt DESC LIMIT 1")
    fun observeMostRecent(): Flow<GameEntity?>

    @Query("SELECT * FROM games WHERE pendingDelete = 0")
    suspend fun observeLibraryOnce(): List<GameEntity>

    @Query("SELECT * FROM games WHERE romSha256 = :sha")
    suspend fun find(sha: String): GameEntity?

    @Query("SELECT * FROM games WHERE pendingDelete = 1")
    suspend fun pendingDeletes(): List<GameEntity>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(game: GameEntity): Long

    @Query("UPDATE games SET lastPlayedAt = :at WHERE romSha256 = :sha")
    suspend fun markPlayed(sha: String, at: Long)

    @Query("UPDATE games SET isFavorite = :favorite WHERE romSha256 = :sha")
    suspend fun setFavorite(sha: String, favorite: Boolean)

    @Query("UPDATE games SET displayName = :displayName WHERE romSha256 = :sha")
    suspend fun rename(sha: String, displayName: String)

    @Query("UPDATE games SET pendingDelete = :pending WHERE romSha256 = :sha")
    suspend fun setPendingDelete(sha: String, pending: Boolean)

    @Query("DELETE FROM games WHERE romSha256 = :sha")
    suspend fun delete(sha: String)
}
