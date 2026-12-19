package com.gbastudio.android.data

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * One imported ROM. The primary key is the lowercase hex SHA-256 of the exact
 * ROM bytes, so re-importing the same file merges into the existing row even
 * when the display name differs.
 */
@Entity(tableName = "games")
data class GameEntity(
    @PrimaryKey
    @ColumnInfo(name = "romSha256")
    val romSha256: String,
    @ColumnInfo(name = "displayName")
    val displayName: String,
    @ColumnInfo(name = "platform")
    val platform: String,
    @ColumnInfo(name = "extension")
    val extension: String,
    @ColumnInfo(name = "sizeBytes")
    val sizeBytes: Long,
    @ColumnInfo(name = "importedAt")
    val importedAt: Long,
    @ColumnInfo(name = "lastPlayedAt")
    val lastPlayedAt: Long? = null,
    @ColumnInfo(name = "pendingDelete")
    val pendingDelete: Boolean = false,
    @ColumnInfo(name = "isFavorite", defaultValue = "0")
    val isFavorite: Boolean = false,
)
