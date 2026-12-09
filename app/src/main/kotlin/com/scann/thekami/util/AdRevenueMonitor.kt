package com.scann.thekami.util

import android.content.Context
import android.util.Log
import com.google.android.gms.ads.AdValue
import com.scann.thekami.BuildConfig

/**
 * Internal, app-private diagnostics for impression-level paid events.
 *
 * - Never displayed in the UI and never sent anywhere.
 * - Stored only in the app's private SharedPreferences, capped to the last few
 *   events. Debug builds also print a debug log line.
 * - A paid event is not proof of revenue: Google reports it on a best-effort
 *   basis. It is never used to grant rewards or to drive app logic.
 */
internal object AdRevenueMonitor {
    private const val TAG = "AdRevenueMonitor"
    private const val PREFS = "scann_ad_diagnostics"
    private const val KEY_EVENTS = "paid_events"
    private const val MAX_EVENTS = 20

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun record(context: Context, format: String, adUnitId: String, value: AdValue) {
        val entry = listOf(
            System.currentTimeMillis().toString(),
            format,
            value.precisionType.toString(),
            value.valueMicros.toString(),
            value.currencyCode,
            adUnitId
        ).joinToString("|")

        if (BuildConfig.DEBUG) Log.d(TAG, "paid event: $entry")

        val stored = prefs(context)
        val previous = stored.getString(KEY_EVENTS, "").orEmpty()
        val events = buildList {
            if (previous.isNotBlank()) addAll(previous.split('\n'))
            add(entry)
        }
        stored.edit()
            .putString(KEY_EVENTS, events.takeLast(MAX_EVENTS).joinToString("\n"))
            .apply()
    }
}
