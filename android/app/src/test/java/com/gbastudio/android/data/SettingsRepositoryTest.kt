package com.gbastudio.android.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsRepositoryTest {

    @Test
    fun `empty preferences yield expected pocket studio defaults`() {
        val repo = SettingsRepository(InMemorySharedPreferences())
        val settings = repo.settings.value

        assertEquals("system", settings.themeMode)
        assertEquals("system", settings.language)
        assertTrue(settings.vibrationEnabled)
        assertEquals(0.72f, settings.defaultControlOpacity, 1e-5f)
        assertEquals(0.35f, settings.fastForwardVolume, 1e-5f)
        assertTrue(settings.muteAtHighSpeed)
        assertEquals(VideoFilter.PIXELATED, settings.videoFilter)
        assertEquals(DeckFinish.DARK_PINE, settings.deckFinish)
        assertTrue(settings.abComboEnabled)
        assertTrue(settings.autoHideControlsOnGamepad)
        assertTrue(settings.checkUpdatesOnStartup)
        assertEquals(null, settings.dismissedUpdateVersion)
    }

    @Test
    fun `reads existing legacy SharedPreferences keys seamlessly`() {
        val prefs = InMemorySharedPreferences()
        prefs.edit()
            .putString("theme_mode", "dark")
            .putString("language", "zh")
            .putBoolean("button_vibration", false)
            .putFloat("control_opacity", 0.60f)
            .putFloat("fast_forward_volume", 0.50f)
            .putBoolean("mute_high_speed", false)
            .apply()

        val repo = SettingsRepository(prefs)
        val settings = repo.settings.value

        assertEquals("dark", settings.themeMode)
        assertEquals("zh", settings.language)
        assertFalse(settings.vibrationEnabled)
        assertEquals(0.60f, settings.defaultControlOpacity, 1e-5f)
        assertEquals(0.50f, settings.fastForwardVolume, 1e-5f)
        assertFalse(settings.muteAtHighSpeed)
        assertEquals(VideoFilter.PIXELATED, settings.videoFilter)
        assertEquals(DeckFinish.DARK_PINE, settings.deckFinish)
        assertTrue(settings.checkUpdatesOnStartup)
        assertEquals(null, settings.dismissedUpdateVersion)
    }

    @Test
    fun `setters persist values and update StateFlow across repository restarts`() {
        val prefs = InMemorySharedPreferences()
        val repo = SettingsRepository(prefs)

        repo.setThemeMode("light")
        repo.setLanguage("en")
        repo.setVibrationEnabled(false)
        repo.setDefaultControlOpacity(0.85f)
        repo.setFastForwardVolume(0.20f)
        repo.setMuteAtHighSpeed(false)
        repo.setVideoFilter(VideoFilter.LCD_GRID)
        repo.setDeckFinish(DeckFinish.WARM_CREAM)
        repo.setAbComboEnabled(false)
        repo.setAutoHideControlsOnGamepad(false)
        repo.setCheckUpdatesOnStartup(false)
        repo.setDismissedUpdateVersion("1.2.0")

        val updated = repo.settings.value
        assertEquals("light", updated.themeMode)
        assertEquals("en", updated.language)
        assertFalse(updated.vibrationEnabled)
        assertEquals(0.85f, updated.defaultControlOpacity, 1e-5f)
        assertEquals(0.20f, updated.fastForwardVolume, 1e-5f)
        assertFalse(updated.muteAtHighSpeed)
        assertEquals(VideoFilter.LCD_GRID, updated.videoFilter)
        assertEquals(DeckFinish.WARM_CREAM, updated.deckFinish)
        assertFalse(updated.abComboEnabled)
        assertFalse(updated.autoHideControlsOnGamepad)
        assertFalse(updated.checkUpdatesOnStartup)
        assertEquals("1.2.0", updated.dismissedUpdateVersion)

        // Fresh repository reading the same SharedPreferences must match identically.
        val reloaded = SettingsRepository(prefs).settings.value
        assertEquals(updated, reloaded)

        // Clearing dismissed version removes the preference cleanly.
        repo.setDismissedUpdateVersion("   ")
        assertEquals(null, repo.settings.value.dismissedUpdateVersion)
        assertFalse(prefs.contains(SettingsRepository.KEY_DISMISSED_UPDATE_VERSION))
    }

    @Test
    fun `invalid stored values and out-of-range floats fall back safely`() {
        val prefs = InMemorySharedPreferences()
        prefs.edit()
            .putString("theme_mode", "neon")
            .putString("language", "fr")
            .putFloat("control_opacity", Float.NaN)
            .putFloat("fast_forward_volume", 2.5f)
            .putString("video_filter", "crt_unknown")
            .putString("deck_finish", "chrome")
            .apply()

        val repo = SettingsRepository(prefs)
        val settings = repo.settings.value

        assertEquals("system", settings.themeMode)
        assertEquals("system", settings.language)
        assertEquals(AppSettings.DEFAULT_CONTROL_OPACITY, settings.defaultControlOpacity, 1e-5f)
        assertEquals(1.0f, settings.fastForwardVolume, 1e-5f)
        assertEquals(VideoFilter.PIXELATED, settings.videoFilter)
        assertEquals(DeckFinish.DARK_PINE, settings.deckFinish)

        repo.setDefaultControlOpacity(0.05f)
        assertEquals(AppSettings.MIN_CONTROL_OPACITY, repo.settings.value.defaultControlOpacity, 1e-5f)

        repo.setFastForwardVolume(-1.0f)
        assertEquals(0.0f, repo.settings.value.fastForwardVolume, 1e-5f)
    }

    @Test
    fun `enum helpers round trip and fall back to defaults`() {
        for (filter in VideoFilter.entries) {
            assertEquals(filter, VideoFilter.fromPrefKey(filter.prefKey))
            assertEquals(filter, VideoFilter.fromNativeId(filter.nativeId))
        }
        assertEquals(VideoFilter.PIXELATED, VideoFilter.fromPrefKey(null))
        assertEquals(VideoFilter.PIXELATED, VideoFilter.fromPrefKey("unknown"))
        assertEquals(VideoFilter.PIXELATED, VideoFilter.fromNativeId(-1))
        assertEquals(VideoFilter.PIXELATED, VideoFilter.fromNativeId(99))

        for (finish in DeckFinish.entries) {
            assertEquals(finish, DeckFinish.fromPrefKey(finish.prefKey))
        }
        assertEquals(DeckFinish.DARK_PINE, DeckFinish.fromPrefKey(null))
        assertEquals(DeckFinish.DARK_PINE, DeckFinish.fromPrefKey("unknown"))
    }
}
