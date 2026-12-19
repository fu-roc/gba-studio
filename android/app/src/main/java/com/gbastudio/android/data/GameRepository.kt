package com.gbastudio.android.data

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

data class Game(
    val sha256: String,
    val displayName: String,
    val platform: String,
    val sizeBytes: Long,
    val lastPlayedAt: Long?,
    val isFavorite: Boolean = false,
)

class GameRepository(
    private val dao: GameDao,
    private val storage: StoragePaths,
) {
    fun observeLibrary(): Flow<List<Game>> =
        dao.observeLibrary().map { rows -> rows.map { it.toGame() } }

    fun observeMostRecent(): Flow<Game?> =
        dao.observeMostRecent().map { it?.toGame() }

    suspend fun find(sha: String): Game? = dao.find(sha)?.toGame()

    suspend fun markPlayed(sha: String) {
        dao.markPlayed(sha, System.currentTimeMillis())
    }

    suspend fun setFavorite(sha: String, favorite: Boolean) {
        dao.setFavorite(sha, favorite)
    }

    suspend fun rename(sha: String, newName: String) {
        val trimmed = newName.trim()
        if (trimmed.isNotEmpty()) {
            dao.rename(sha, trimmed)
        }
    }

    /**
     * Two-phase delete: the row is hidden first so the UI updates immediately,
     * then files are removed, then the row disappears for good. A crash between
     * the phases leaves a pendingDelete row that [recoverPendingDeletes] cleans
     * up on the next start.
     */
    suspend fun delete(sha: String) {
        dao.setPendingDelete(sha, true)
        storage.romFile(sha).delete()
        storage.saveDir(sha).deleteRecursively()
        dao.delete(sha)
    }

    suspend fun recoverPendingDeletes() {
        dao.pendingDeletes().forEach { row ->
            storage.romFile(row.romSha256).delete()
            storage.saveDir(row.romSha256).deleteRecursively()
            dao.delete(row.romSha256)
        }
    }

    /** A row whose ROM file vanished is unusable; drop it. */
    suspend fun pruneMissingRoms() {
        dao.observeLibraryOnce().forEach { row ->
            if (!storage.romFile(row.romSha256).exists()) dao.delete(row.romSha256)
        }
    }

    private fun GameEntity.toGame() = Game(
        sha256 = romSha256,
        displayName = displayName,
        platform = platform,
        sizeBytes = sizeBytes,
        lastPlayedAt = lastPlayedAt,
        isFavorite = isFavorite,
    )
}
