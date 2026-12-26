package com.gbastudio.android.data

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

enum class VideoFilter(val nativeId: Int, val prefKey: String) {
    PIXELATED(0, "pixelated"),
    LCD_GRID(1, "lcd_grid"),
    SMOOTH(2, "smooth");

    companion object {
        fun fromPrefKey(key: String?): VideoFilter =
            entries.firstOrNull { it.prefKey == key } ?: PIXELATED

        fun fromNativeId(id: Int): VideoFilter =
            entries.firstOrNull { it.nativeId == id } ?: PIXELATED
    }
}

enum class DeckFinish(val prefKey: String) {
    DARK_PINE("dark_pine"),
    WARM_CREAM("warm_cream");

    companion object {
        fun fromPrefKey(key: String?): DeckFinish =
            entries.firstOrNull { it.prefKey == key } ?: DARK_PINE
    }
}

data class AppSettings(
    val themeMode: String = "system",
    val language: String = "system",
    val vibrationEnabled: Boolean = true,
    val defaultControlOpacity: Float = DEFAULT_CONTROL_OPACITY,
    val fastForwardVolume: Float = DEFAULT_FAST_FORWARD_VOLUME,
    val muteAtHighSpeed: Boolean = true,
    val videoFilter: VideoFilter = VideoFilter.PIXELATED,
    val deckFinish: DeckFinish = DeckFinish.DARK_PINE,
    val abComboEnabled: Boolean = true,
    val autoHideControlsOnGamepad: Boolean = true,
    val checkUpdatesOnStartup: Boolean = true,
    val dismissedUpdateVersion: String? = null,
) {
    companion object {
        const val MIN_CONTROL_OPACITY = 0.25f
        const val MAX_CONTROL_OPACITY = 1.0f
        const val DEFAULT_CONTROL_OPACITY = 0.72f
        const val DEFAULT_FAST_FORWARD_VOLUME = 0.35f
    }
}

/**
 * Single source of truth for persisted user preferences, backed by the
 * `"settings"` [SharedPreferences] file so existing installations migrate
 * seamlessly.
 */
class SettingsRepository(private val prefs: SharedPreferences) {

    constructor(context: Context) : this(
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE),
    )

    private val _settings = MutableStateFlow(read())
    val settings: StateFlow<AppSettings> = _settings.asStateFlow()

    fun reload() {
        _settings.value = read()
    }

    fun setThemeMode(mode: String) {
        val normalized = normalizeThemeMode(mode)
        prefs.edit().putString(KEY_THEME_MODE, normalized).apply()
        _settings.update { it.copy(themeMode = normalized) }
    }

    fun setLanguage(language: String) {
        val normalized = normalizeLanguage(language)
        prefs.edit().putString(KEY_LANGUAGE, normalized).apply()
        _settings.update { it.copy(language = normalized) }
    }

    fun setVibrationEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_VIBRATION_ENABLED, enabled).apply()
        _settings.update { it.copy(vibrationEnabled = enabled) }
    }

    fun setDefaultControlOpacity(opacity: Float) {
        val clamped = clampOpacity(opacity)
        prefs.edit().putFloat(KEY_DEFAULT_CONTROL_OPACITY, clamped).apply()
        _settings.update { it.copy(defaultControlOpacity = clamped) }
    }

    fun setFastForwardVolume(volume: Float) {
        val clamped = clampVolume(volume)
        prefs.edit().putFloat(KEY_FAST_FORWARD_VOLUME, clamped).apply()
        _settings.update { it.copy(fastForwardVolume = clamped) }
    }

    fun setMuteAtHighSpeed(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_MUTE_AT_HIGH_SPEED, enabled).apply()
        _settings.update { it.copy(muteAtHighSpeed = enabled) }
    }

    fun setVideoFilter(filter: VideoFilter) {
        prefs.edit().putString(KEY_VIDEO_FILTER, filter.prefKey).apply()
        _settings.update { it.copy(videoFilter = filter) }
    }

    fun setDeckFinish(finish: DeckFinish) {
        prefs.edit().putString(KEY_DECK_FINISH, finish.prefKey).apply()
        _settings.update { it.copy(deckFinish = finish) }
    }

    fun setAbComboEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_AB_COMBO_ENABLED, enabled).apply()
        _settings.update { it.copy(abComboEnabled = enabled) }
    }

    fun setAutoHideControlsOnGamepad(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_AUTO_HIDE_CONTROLS_ON_GAMEPAD, enabled).apply()
        _settings.update { it.copy(autoHideControlsOnGamepad = enabled) }
    }

    fun setCheckUpdatesOnStartup(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_CHECK_UPDATES_ON_STARTUP, enabled).apply()
        _settings.update { it.copy(checkUpdatesOnStartup = enabled) }
    }

    fun setDismissedUpdateVersion(version: String?) {
        val normalized = version?.trim()?.takeIf { it.isNotEmpty() }
        prefs.edit().apply {
            if (normalized == null) remove(KEY_DISMISSED_UPDATE_VERSION)
            else putString(KEY_DISMISSED_UPDATE_VERSION, normalized)
        }.apply()
        _settings.update { it.copy(dismissedUpdateVersion = normalized) }
    }

    private fun read(): AppSettings = AppSettings(
        themeMode = normalizeThemeMode(prefs.getString(KEY_THEME_MODE, "system")),
        language = normalizeLanguage(prefs.getString(KEY_LANGUAGE, "system")),
        vibrationEnabled = prefs.getBoolean(KEY_VIBRATION_ENABLED, true),
        defaultControlOpacity = clampOpacity(
            prefs.getFloat(KEY_DEFAULT_CONTROL_OPACITY, AppSettings.DEFAULT_CONTROL_OPACITY),
        ),
        fastForwardVolume = clampVolume(
            prefs.getFloat(KEY_FAST_FORWARD_VOLUME, AppSettings.DEFAULT_FAST_FORWARD_VOLUME),
        ),
        muteAtHighSpeed = prefs.getBoolean(KEY_MUTE_AT_HIGH_SPEED, true),
        videoFilter = VideoFilter.fromPrefKey(prefs.getString(KEY_VIDEO_FILTER, null)),
        deckFinish = DeckFinish.fromPrefKey(prefs.getString(KEY_DECK_FINISH, null)),
        abComboEnabled = prefs.getBoolean(KEY_AB_COMBO_ENABLED, true),
        autoHideControlsOnGamepad = prefs.getBoolean(KEY_AUTO_HIDE_CONTROLS_ON_GAMEPAD, true),
        checkUpdatesOnStartup = prefs.getBoolean(KEY_CHECK_UPDATES_ON_STARTUP, true),
        dismissedUpdateVersion = prefs.getString(KEY_DISMISSED_UPDATE_VERSION, null)
            ?.trim()
            ?.takeIf { it.isNotEmpty() },
    )

    companion object {
        const val PREFS_NAME = "settings"

        // Existing preference keys preserved for seamless migration from MainActivity & LocaleManager.
        const val KEY_THEME_MODE = "theme_mode"
        const val KEY_LANGUAGE = "language"
        const val KEY_VIBRATION_ENABLED = "button_vibration"
        const val KEY_DEFAULT_CONTROL_OPACITY = "control_opacity"
        const val KEY_FAST_FORWARD_VOLUME = "fast_forward_volume"
        const val KEY_MUTE_AT_HIGH_SPEED = "mute_high_speed"

        // Pocket Studio Deck preference keys.
        const val KEY_VIDEO_FILTER = "video_filter"
        const val KEY_DECK_FINISH = "deck_finish"
        const val KEY_AB_COMBO_ENABLED = "ab_combo_enabled"
        const val KEY_AUTO_HIDE_CONTROLS_ON_GAMEPAD = "auto_hide_controls_on_gamepad"
        const val KEY_CHECK_UPDATES_ON_STARTUP = "check_updates_on_startup"
        const val KEY_DISMISSED_UPDATE_VERSION = "dismissed_update_version"

        private val VALID_THEME_MODES = setOf("system", "light", "dark")
        private val VALID_LANGUAGES = setOf("system", "zh", "en")

        private fun normalizeThemeMode(raw: String?): String =
            if (raw != null && raw in VALID_THEME_MODES) raw else "system"

        private fun normalizeLanguage(raw: String?): String =
            if (raw != null && raw in VALID_LANGUAGES) raw else "system"

        private fun clampOpacity(value: Float): Float =
            if (value.isFinite()) {
                value.coerceIn(AppSettings.MIN_CONTROL_OPACITY, AppSettings.MAX_CONTROL_OPACITY)
            } else {
                AppSettings.DEFAULT_CONTROL_OPACITY
            }

        private fun clampVolume(value: Float): Float =
            if (value.isFinite()) {
                value.coerceIn(0f, 1f)
            } else {
                AppSettings.DEFAULT_FAST_FORWARD_VOLUME
            }
    }
}
