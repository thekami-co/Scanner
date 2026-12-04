package com.scann.thekami.util

import android.content.SharedPreferences
import com.scann.thekami.model.AdFreePass
import com.scann.thekami.model.AdFreePassState
import com.scann.thekami.model.RewardResult

/**
 * Persists the ad-free pass in the app's existing SharedPreferences file. Every read-modify-write
 * runs under one process-wide lock, so two rewards can never overwrite each other.
 */
class AdFreePassStore(private val prefs: SharedPreferences) {

    fun load(): AdFreePassState = synchronized(Lock) { read() }

    /** True while an ad-free pass is active. Existing ads use this to stay silent. */
    fun isAdFree(now: Long = System.currentTimeMillis()): Boolean = load().isActive(now)

    /** Call only after a confirmed rewarded-ad reward. Saves the new state before returning. */
    fun recordReward(days: Int, now: Long = System.currentTimeMillis()): RewardResult =
        synchronized(Lock) {
            val result = AdFreePass.recordReward(read(), days, now)
            write(result.state)
            result
        }

    /** Calls [onChange] whenever pass data is written. Invoke the returned function to stop. */
    fun observe(onChange: () -> Unit): () -> Unit {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == KEY_EXPIRY || key?.startsWith(KEY_PROGRESS_PREFIX) == true) onChange()
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        return { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }

    private fun read(): AdFreePassState {
        val progress = AdFreePass.plans.associate { plan -> plan.days to readInt(progressKey(plan.days)) }
        return AdFreePass.sanitize(AdFreePassState(readLong(KEY_EXPIRY), progress))
    }

    private fun write(state: AdFreePassState) {
        val editor = prefs.edit().putLong(KEY_EXPIRY, state.expiryMillis)
        AdFreePass.plans.forEach { plan ->
            editor.putInt(progressKey(plan.days), state.progressFor(plan.days))
        }
        editor.apply()
    }

    private fun readInt(key: String): Int =
        try { prefs.getInt(key, 0) } catch (e: ClassCastException) { 0 }

    private fun readLong(key: String): Long =
        try { prefs.getLong(key, 0L) } catch (e: ClassCastException) { 0L }

    private companion object {
        val Lock = Any()
        const val KEY_EXPIRY = "adfree_expiry_millis"
        const val KEY_PROGRESS_PREFIX = "adfree_progress_"

        fun progressKey(days: Int) = "$KEY_PROGRESS_PREFIX$days"
    }
}
