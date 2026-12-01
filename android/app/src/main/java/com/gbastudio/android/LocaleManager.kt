package com.gbastudio.android

import android.content.Context
import android.content.res.Configuration
import android.os.LocaleList
import java.util.Locale

/**
 * In-app language.
 *
 * Android picks resources from the system locale alone, so a phone set to English
 * would keep showing English even though the Chinese strings ship inside the APK.
 * The choice is stored here and applied by wrapping the base context, which works
 * on every API level this app supports (minSdk 29) without pulling in AppCompat.
 */
object LocaleManager {
    const val SYSTEM = "system"
    const val CHINESE = "zh"
    const val ENGLISH = "en"

    private const val PREFS = "settings"
    private const val KEY = "language"

    fun current(context: Context): String =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, SYSTEM) ?: SYSTEM

    fun set(context: Context, tag: String) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY, tag)
            .apply()
    }

    /** Returns [base] wrapped in the chosen locale, or [base] itself when following the system. */
    fun wrap(base: Context): Context {
        val tag = current(base)
        if (tag == SYSTEM) return base
        val locale = Locale.forLanguageTag(if (tag == CHINESE) "zh-CN" else "en")
        // Date and number formats follow this too, so the whole screen changes language.
        Locale.setDefault(locale)
        val config = Configuration(base.resources.configuration)
        config.setLocales(LocaleList(locale))
        return base.createConfigurationContext(config)
    }
}
