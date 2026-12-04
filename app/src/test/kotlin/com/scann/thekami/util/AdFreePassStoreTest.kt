package com.scann.thekami.util

import android.content.SharedPreferences
import com.scann.thekami.model.AdFreePass
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AdFreePassStoreTest {
    private val day = AdFreePass.DAY_MILLIS
    private val now = 1_700_000_000_000L

    private fun AdFreePassStore.reward(days: Int, times: Int) {
        repeat(times) { recordReward(days, now) }
    }

    @Test
    fun emptyStorageGivesEmptyState() {
        val state = AdFreePassStore(FakePrefs()).load()
        assertEquals(0L, state.expiryMillis)
        assertEquals(0, state.progressFor(3))
        assertFalse(state.isActive(now))
    }

    @Test
    fun progressSurvivesNewStoreInstance() {
        val prefs = FakePrefs()
        AdFreePassStore(prefs).reward(7, 2)
        assertEquals(2, AdFreePassStore(prefs).load().progressFor(7))
    }

    @Test
    fun activationIsPersistedAndProgressReset() {
        val prefs = FakePrefs()
        AdFreePassStore(prefs).reward(3, 3)
        val state = AdFreePassStore(prefs).load()
        assertEquals(now + 3 * day, state.expiryMillis)
        assertEquals(0, state.progressFor(3))
    }

    @Test
    fun secondPassExtendsPersistedExpiry() {
        val store = AdFreePassStore(FakePrefs())
        store.reward(3, 3)
        store.reward(7, 7)
        assertEquals(now + 10 * day, store.load().expiryMillis)
    }

    @Test
    fun wrongTypeValuesFallBackToDefaults() {
        val prefs = FakePrefs()
        prefs.putRaw("adfree_expiry_millis", "oops")
        prefs.putRaw("adfree_progress_3", "x")
        val state = AdFreePassStore(prefs).load()
        assertEquals(0L, state.expiryMillis)
        assertEquals(0, state.progressFor(3))
    }

    @Test
    fun outOfRangeValuesAreClamped() {
        val prefs = FakePrefs()
        prefs.putRaw("adfree_expiry_millis", -9L)
        prefs.putRaw("adfree_progress_3", 50)
        prefs.putRaw("adfree_progress_7", -2)
        val state = AdFreePassStore(prefs).load()
        assertEquals(0L, state.expiryMillis)
        assertEquals(3, state.progressFor(3))
        assertEquals(0, state.progressFor(7))
    }

    @Test
    fun concurrentRewardsAreNeverLostOrDuplicated() {
        val store = AdFreePassStore(FakePrefs())
        val threads = List(2) { Thread { store.reward(3, 3) } }
        threads.forEach { it.start() }
        threads.forEach { it.join() }
        val state = store.load()
        assertEquals(now + 6 * day, state.expiryMillis)
        assertEquals(0, state.progressFor(3))
    }

    @Test
    fun observerHearsChangesUntilStopped() {
        val store = AdFreePassStore(FakePrefs())
        var calls = 0
        val stop = store.observe { calls++ }
        store.recordReward(3, now)
        assertTrue(calls > 0)

        val seen = calls
        stop()
        store.recordReward(3, now)
        assertEquals(seen, calls)
    }
}

/** Minimal in-memory SharedPreferences, so storage can be tested without Android. */
internal class FakePrefs : SharedPreferences {
    private val values = HashMap<String, Any?>()
    private val listeners = mutableListOf<SharedPreferences.OnSharedPreferenceChangeListener>()

    fun putRaw(key: String, value: Any?) {
        values[key] = value
    }

    private inline fun <reified T> read(key: String?, default: T): T {
        val k = key ?: return default
        return if (values.containsKey(k)) values[k] as T else default
    }

    override fun getAll(): MutableMap<String, *> = HashMap(values)
    override fun getString(key: String?, defValue: String?): String? = read(key, defValue)
    override fun getStringSet(key: String?, defValues: MutableSet<String>?): MutableSet<String>? = read(key, defValues)
    override fun getInt(key: String?, defValue: Int): Int = read(key, defValue)
    override fun getLong(key: String?, defValue: Long): Long = read(key, defValue)
    override fun getFloat(key: String?, defValue: Float): Float = read(key, defValue)
    override fun getBoolean(key: String?, defValue: Boolean): Boolean = read(key, defValue)
    override fun contains(key: String?): Boolean = key != null && values.containsKey(key)
    override fun edit(): SharedPreferences.Editor = FakeEditor()

    override fun registerOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) {
        if (listener != null) listeners.add(listener)
    }

    override fun unregisterOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) {
        if (listener != null) listeners.remove(listener)
    }

    private inner class FakeEditor : SharedPreferences.Editor {
        private val pending = HashMap<String, Any?>()
        private val removed = mutableSetOf<String>()
        private var clearAll = false

        private fun put(key: String?, value: Any?): SharedPreferences.Editor {
            if (key != null) {
                pending[key] = value
                removed.remove(key)
            }
            return this
        }

        override fun putString(key: String?, value: String?) = put(key, value)
        override fun putStringSet(key: String?, newValues: MutableSet<String>?) = put(key, newValues)
        override fun putInt(key: String?, value: Int) = put(key, value)
        override fun putLong(key: String?, value: Long) = put(key, value)
        override fun putFloat(key: String?, value: Float) = put(key, value)
        override fun putBoolean(key: String?, value: Boolean) = put(key, value)

        override fun remove(key: String?): SharedPreferences.Editor {
            if (key != null) {
                pending.remove(key)
                removed.add(key)
            }
            return this
        }

        override fun clear(): SharedPreferences.Editor {
            clearAll = true
            return this
        }

        override fun commit(): Boolean {
            applyChanges()
            return true
        }

        override fun apply() {
            applyChanges()
        }

        private fun applyChanges() {
            val changed = mutableSetOf<String>()
            if (clearAll) {
                changed.addAll(values.keys)
                values.clear()
            }
            removed.forEach { values.remove(it); changed.add(it) }
            pending.forEach { (key, value) -> values[key] = value; changed.add(key) }
            changed.forEach { key ->
                listeners.toList().forEach { it.onSharedPreferenceChanged(this@FakePrefs, key) }
            }
        }
    }
}
