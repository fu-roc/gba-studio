package com.gbastudio.android.ui.library

import com.gbastudio.android.data.Game
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LibraryFilterSortTest {

    private val emerald = Game(
        sha256 = "sha-emerald",
        displayName = "Pokemon Emerald.gba",
        platform = "GBA",
        sizeBytes = 16_777_216L,
        lastPlayedAt = 3_000L,
        isFavorite = false,
    )

    private val minish = Game(
        sha256 = "sha-minish",
        displayName = "Minish Cap.gba",
        platform = "GBA",
        sizeBytes = 16_777_216L,
        lastPlayedAt = 1_000L,
        isFavorite = true,
    )

    private val crystal = Game(
        sha256 = "sha-crystal",
        displayName = "Pokemon Crystal.gbc",
        platform = "GBC",
        sizeBytes = 2_097_152L,
        lastPlayedAt = 2_000L,
        isFavorite = true,
    )

    private val tetris = Game(
        sha256 = "sha-tetris",
        displayName = "Tetris.gb",
        platform = "GB",
        sizeBytes = 32_768L,
        lastPlayedAt = null,
        isFavorite = false,
    )

    private val sampleLibrary = listOf(emerald, minish, crystal, tetris)

    @Test
    fun cleanGameTitleStripsKnownRomExtensionsOnly() {
        assertEquals("Pokemon Emerald", cleanGameTitle("Pokemon Emerald.gba"))
        assertEquals("Tetris", cleanGameTitle("Tetris.GB"))
        assertEquals("Crystal", cleanGameTitle("Crystal.GbC"))
        assertEquals("Homebrew v1.2", cleanGameTitle("Homebrew v1.2"))
        assertEquals(".gba", cleanGameTitle(".gba"))
    }

    @Test
    fun filterAllRecentFavoritesAndPlatforms() {
        assertEquals(4, filterAndSortGames(sampleLibrary, "", LibraryFilter.ALL, LibrarySort.NAME).size)

        val recent = filterAndSortGames(sampleLibrary, "", LibraryFilter.RECENT, LibrarySort.RECENT)
        assertEquals(listOf("sha-emerald", "sha-crystal", "sha-minish"), recent.map { it.sha256 })

        val favorites = filterAndSortGames(sampleLibrary, "", LibraryFilter.FAVORITES, LibrarySort.NAME)
        assertEquals(listOf("sha-minish", "sha-crystal"), favorites.map { it.sha256 })

        assertEquals(
            listOf("sha-minish", "sha-emerald"),
            filterAndSortGames(sampleLibrary, "", LibraryFilter.GBA, LibrarySort.NAME).map { it.sha256 },
        )
        assertEquals(
            listOf("sha-crystal"),
            filterAndSortGames(sampleLibrary, "", LibraryFilter.GBC, LibrarySort.NAME).map { it.sha256 },
        )
        assertEquals(
            listOf("sha-tetris"),
            filterAndSortGames(sampleLibrary, "", LibraryFilter.GB, LibrarySort.NAME).map { it.sha256 },
        )
    }

    @Test
    fun sortModesOrderByRecentFavoriteAndName() {
        val byRecent = filterAndSortGames(sampleLibrary, "", LibraryFilter.ALL, LibrarySort.RECENT)
        assertEquals(
            listOf("sha-emerald", "sha-crystal", "sha-minish", "sha-tetris"),
            byRecent.map { it.sha256 },
        )

        val byFavorite = filterAndSortGames(sampleLibrary, "", LibraryFilter.ALL, LibrarySort.FAVORITE)
        assertEquals(
            listOf("sha-crystal", "sha-minish", "sha-emerald", "sha-tetris"),
            byFavorite.map { it.sha256 },
        )

        val byName = filterAndSortGames(sampleLibrary, "", LibraryFilter.ALL, LibrarySort.NAME)
        assertEquals(
            listOf("sha-minish", "sha-crystal", "sha-emerald", "sha-tetris"),
            byName.map { it.sha256 },
        )
    }

    @Test
    fun searchMatchesCleanedTitleAndPlatformCaseInsensitively() {
        val byTitle = filterAndSortGames(sampleLibrary, "  pokemon ", LibraryFilter.ALL, LibrarySort.NAME)
        assertEquals(listOf("sha-crystal", "sha-emerald"), byTitle.map { it.sha256 })

        val byPlatform = filterAndSortGames(sampleLibrary, "gbc", LibraryFilter.ALL, LibrarySort.NAME)
        assertEquals(listOf("sha-crystal"), byPlatform.map { it.sha256 })

        val combined = filterAndSortGames(sampleLibrary, "pokemon", LibraryFilter.FAVORITES, LibrarySort.NAME)
        assertEquals(listOf("sha-crystal"), combined.map { it.sha256 })
    }

    @Test
    fun selectHeroPrefersMostRecentThenLatestPlayedThenFavoriteThenFirst() {
        assertNull(selectHeroGame(emptyList(), null))

        // Explicit mostRecent present in library wins.
        assertEquals("sha-minish", selectHeroGame(sampleLibrary, minish)?.sha256)

        // Stale mostRecent not in library falls back to highest lastPlayedAt.
        val deleted = emerald.copy(sha256 = "sha-deleted")
        assertEquals("sha-emerald", selectHeroGame(sampleLibrary, deleted)?.sha256)

        // Never-played library falls back to favorite first.
        val unplayedA = tetris.copy(sha256 = "sha-a", displayName = "Alpha.gb", isFavorite = false)
        val unplayedFav = tetris.copy(sha256 = "sha-b", displayName = "Beta.gb", isFavorite = true)
        assertEquals("sha-b", selectHeroGame(listOf(unplayedA, unplayedFav), null)?.sha256)

        // Never-played without favorites falls back to first item.
        assertEquals("sha-a", selectHeroGame(listOf(unplayedA), null)?.sha256)
    }

    @Test
    fun titleMonogramHandlesLatinCjkAndSingleWord() {
        assertEquals("PE", titleMonogram("Pokemon Emerald.gba"))
        assertEquals("MC", titleMonogram("Minish_Cap.gba"))
        assertEquals("TE", titleMonogram("Tetris.gb"))
        assertEquals("绿", titleMonogram("绿宝石.gba"))
        assertNull(titleMonogram("   "))
    }
}
