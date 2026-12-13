package com.kienhoang.dualsubreplay.ui

import android.content.SharedPreferences
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Hide sound descriptions is on by default (owner request 2026-12-11). A choice the user saved is kept;
 * an install that never touched the switch, and Reset all settings, get the default.
 */
class HideSoundCuesDefaultTest {
    @Test fun newInstallHidesSoundDescriptions() {
        assertTrue(DualSubUiState().hideSoundCues)
        assertTrue(load(MemoryPreferences()).hideSoundCues)
    }

    @Test fun savedChoiceIsKept() {
        assertFalse(load(MemoryPreferences(mapOf(HIDE_SOUND_CUES_PREFERENCE to false))).hideSoundCues)
        assertTrue(load(MemoryPreferences(mapOf(HIDE_SOUND_CUES_PREFERENCE to true))).hideSoundCues)
    }

    @Test fun resetTurnsItBackOn() {
        val store = AppSettingsStore(MemoryPreferences())
        assertTrue(store.resetStateDefaults(DualSubUiState(hideSoundCues = false)).hideSoundCues)
    }

    private fun load(preferences: SharedPreferences): DualSubUiState =
        AppSettingsStore(preferences).loadInitialState("https://m.youtube.com/", BrowserTabs())
}

/** A plain in-memory [SharedPreferences] for reading settings in unit tests. */
internal class MemoryPreferences(
    initial: Map<String, Any?> = emptyMap(),
) : SharedPreferences {
    private val values = initial.toMutableMap()

    override fun getAll(): MutableMap<String, *> = values.toMutableMap()

    override fun getString(
        key: String,
        defValue: String?,
    ): String? = values[key] as? String ?: defValue

    @Suppress("UNCHECKED_CAST")
    override fun getStringSet(
        key: String,
        defValues: MutableSet<String>?,
    ): MutableSet<String>? = values[key] as? MutableSet<String> ?: defValues

    override fun getInt(
        key: String,
        defValue: Int,
    ): Int = values[key] as? Int ?: defValue

    override fun getLong(
        key: String,
        defValue: Long,
    ): Long = values[key] as? Long ?: defValue

    override fun getFloat(
        key: String,
        defValue: Float,
    ): Float = values[key] as? Float ?: defValue

    override fun getBoolean(
        key: String,
        defValue: Boolean,
    ): Boolean = values[key] as? Boolean ?: defValue

    override fun contains(key: String): Boolean = key in values

    override fun edit(): SharedPreferences.Editor = MemoryEditor()

    override fun registerOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener) = Unit

    override fun unregisterOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener) = Unit

    private inner class MemoryEditor : SharedPreferences.Editor {
        private val changes = mutableMapOf<String, Any?>()
        private val removed = mutableSetOf<String>()
        private var clear = false

        private fun put(
            key: String,
            value: Any?,
        ): SharedPreferences.Editor {
            changes[key] = value
            return this
        }

        override fun putString(
            key: String,
            value: String?,
        ) = put(key, value)

        override fun putStringSet(
            key: String,
            values: MutableSet<String>?,
        ) = put(key, values)

        override fun putInt(
            key: String,
            value: Int,
        ) = put(key, value)

        override fun putLong(
            key: String,
            value: Long,
        ) = put(key, value)

        override fun putFloat(
            key: String,
            value: Float,
        ) = put(key, value)

        override fun putBoolean(
            key: String,
            value: Boolean,
        ) = put(key, value)

        override fun remove(key: String): SharedPreferences.Editor {
            removed += key
            return this
        }

        override fun clear(): SharedPreferences.Editor {
            clear = true
            return this
        }

        override fun commit(): Boolean {
            apply()
            return true
        }

        override fun apply() {
            if (clear) values.clear()
            removed.forEach(values::remove)
            values.putAll(changes)
        }
    }
}
