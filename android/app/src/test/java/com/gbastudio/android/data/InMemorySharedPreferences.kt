package com.gbastudio.android.data

import android.content.SharedPreferences

/**
 * Pure JVM in-memory [SharedPreferences] fake so repository and sync unit tests
 * run without Robolectric or Android framework mocks.
 */
internal class InMemorySharedPreferences : SharedPreferences {
    private val values = LinkedHashMap<String, Any?>()
    private val listeners = LinkedHashSet<SharedPreferences.OnSharedPreferenceChangeListener>()

    override fun getAll(): MutableMap<String, *> = LinkedHashMap(values)

    override fun getString(key: String?, defValue: String?): String? =
        if (key != null && values.containsKey(key)) values[key] as? String ?: defValue else defValue

    @Suppress("UNCHECKED_CAST")
    override fun getStringSet(key: String?, defValues: MutableSet<String>?): MutableSet<String>? {
        if (key == null || !values.containsKey(key)) return defValues
        val stored = values[key] as? Set<String> ?: return defValues
        return LinkedHashSet(stored)
    }

    override fun getInt(key: String?, defValue: Int): Int =
        if (key != null && values.containsKey(key)) (values[key] as? Int) ?: defValue else defValue

    override fun getLong(key: String?, defValue: Long): Long =
        if (key != null && values.containsKey(key)) (values[key] as? Long) ?: defValue else defValue

    override fun getFloat(key: String?, defValue: Float): Float =
        if (key != null && values.containsKey(key)) (values[key] as? Float) ?: defValue else defValue

    override fun getBoolean(key: String?, defValue: Boolean): Boolean =
        if (key != null && values.containsKey(key)) (values[key] as? Boolean) ?: defValue else defValue

    override fun contains(key: String?): Boolean = key != null && values.containsKey(key)

    override fun edit(): SharedPreferences.Editor = Editor()

    override fun registerOnSharedPreferenceChangeListener(
        listener: SharedPreferences.OnSharedPreferenceChangeListener?,
    ) {
        if (listener != null) listeners.add(listener)
    }

    override fun unregisterOnSharedPreferenceChangeListener(
        listener: SharedPreferences.OnSharedPreferenceChangeListener?,
    ) {
        if (listener != null) listeners.remove(listener)
    }

    private inner class Editor : SharedPreferences.Editor {
        private val pending = LinkedHashMap<String, Any?>()
        private val removals = LinkedHashSet<String>()
        private var clearRequested = false

        override fun putString(key: String?, value: String?): SharedPreferences.Editor = apply {
            if (key != null) {
                removals.remove(key)
                pending[key] = value
            }
        }

        override fun putStringSet(key: String?, values: MutableSet<String>?): SharedPreferences.Editor = apply {
            if (key != null) {
                removals.remove(key)
                pending[key] = values?.let { LinkedHashSet(it) }
            }
        }

        override fun putInt(key: String?, value: Int): SharedPreferences.Editor = apply {
            if (key != null) {
                removals.remove(key)
                pending[key] = value
            }
        }

        override fun putLong(key: String?, value: Long): SharedPreferences.Editor = apply {
            if (key != null) {
                removals.remove(key)
                pending[key] = value
            }
        }

        override fun putFloat(key: String?, value: Float): SharedPreferences.Editor = apply {
            if (key != null) {
                removals.remove(key)
                pending[key] = value
            }
        }

        override fun putBoolean(key: String?, value: Boolean): SharedPreferences.Editor = apply {
            if (key != null) {
                removals.remove(key)
                pending[key] = value
            }
        }

        override fun remove(key: String?): SharedPreferences.Editor = apply {
            if (key != null) {
                pending.remove(key)
                removals.add(key)
            }
        }

        override fun clear(): SharedPreferences.Editor = apply {
            clearRequested = true
            pending.clear()
            removals.clear()
        }

        override fun commit(): Boolean {
            apply()
            return true
        }

        override fun apply() {
            val changedKeys = LinkedHashSet<String>()
            if (clearRequested) {
                changedKeys.addAll(values.keys)
                values.clear()
            }
            for (key in removals) {
                if (values.remove(key) != null) changedKeys.add(key)
            }
            for ((key, value) in pending) {
                if (value == null) {
                    if (values.remove(key) != null) changedKeys.add(key)
                } else {
                    values[key] = value
                    changedKeys.add(key)
                }
            }
            val snapshot = listeners.toList()
            for (key in changedKeys) {
                for (listener in snapshot) {
                    listener.onSharedPreferenceChanged(this@InMemorySharedPreferences, key)
                }
            }
        }
    }
}
