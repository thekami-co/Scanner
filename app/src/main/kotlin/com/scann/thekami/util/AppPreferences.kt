package com.scann.thekami.util

import android.content.Context
import android.os.Build
import com.scann.thekami.model.PendingPremiumPlan
import com.scann.thekami.model.PremiumPlan
import com.scann.thekami.model.PremiumPurchase
import com.scann.thekami.ui.theme.AppTheme
import org.json.JSONObject

data class AppSettings(
    val floatingNav: Boolean = false,
    val dynamicColor: Boolean = true,
    val animations: Boolean = true,
    val theme: AppTheme = AppTheme.DEFAULT
)

object AppPreferences {
    private const val PREFS_NAME = "scann_prefs"
    private const val KEY_FLOATING_NAV = "floating_nav"
    private const val KEY_DYNAMIC_COLOR = "dynamic_color"
    private const val KEY_ANIMATIONS = "animations"
    private const val KEY_THEME = "theme"
    private const val KEY_LAST_KNOWN_SUBSCRIBED = "last_known_remove_ads_subscription"
    private const val KEY_PREMIUM_PURCHASE = "premium_purchase_details"
    private const val KEY_PREMIUM_PENDING_PLAN = "premium_pending_plan"
    private const val KEY_PREMIUM_DISMISSED = "premium_weekly_suggestion_dismissed"

    private const val KEY_FIRST_OPEN = "rating_first_open"
    private const val KEY_SCAN_COUNT = "rating_scan_count"
    private const val KEY_PROMPT_COUNT = "rating_prompt_count"
    private const val KEY_LAST_PROMPT = "rating_last_prompt"
    private const val KEY_PROMPT_DONE = "rating_prompt_done"

    private const val MIN_SCANS = 5
    private const val MIN_DAYS_SINCE_FIRST_OPEN = 3
    private const val DAYS_BETWEEN_PROMPTS = 7
    private const val MAX_PROMPTS = 3
    private const val DAY_MILLIS = 24L * 60 * 60 * 1000

    val dynamicColorSupported: Boolean
        get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun adFreePassStore(context: Context) = AdFreePassStore(prefs(context))

    internal fun lastKnownSubscribed(context: Context): Boolean =
        prefs(context).getBoolean(KEY_LAST_KNOWN_SUBSCRIBED, false)

    internal fun loadPremiumPurchase(context: Context): PremiumPurchase? = readPremiumJson(context, KEY_PREMIUM_PURCHASE)?.let {
        val reference = it.optString("reference").takeIf(String::isNotBlank) ?: return@let null
        PremiumPurchase(reference, PremiumPlan.fromBasePlanId(it.optString("plan")),
            it.optLong("purchasedAt").takeIf { date -> date > 0L },
            it.optLong("estimate").takeIf { date -> date > 0L }, it.optBoolean("willRenew"))
    }

    internal fun savePremiumEntitlement(context: Context, subscribed: Boolean, purchase: PremiumPurchase?) {
        val details = purchase?.let {
            JSONObject().put("reference", it.reference).put("plan", it.plan?.basePlanId)
                .put("purchasedAt", it.purchasedAt ?: 0L).put("estimate", it.estimatedBoundary ?: 0L)
                .put("willRenew", it.willRenew).toString()
        }
        prefs(context).edit().putBoolean(KEY_LAST_KNOWN_SUBSCRIBED, subscribed)
            .putString(KEY_PREMIUM_PURCHASE, details).apply()
    }

    internal fun loadPendingPremiumPlan(context: Context): PendingPremiumPlan? = readPremiumJson(context, KEY_PREMIUM_PENDING_PLAN)?.let {
        val reference = it.optString("reference").takeIf(String::isNotBlank) ?: return@let null
        val plan = PremiumPlan.fromBasePlanId(it.optString("plan")) ?: return@let null
        PendingPremiumPlan(reference, plan, it.optBoolean("replacement"))
    }

    internal fun savePendingPremiumPlan(context: Context, pending: PendingPremiumPlan?) {
        val details = pending?.let {
            JSONObject().put("reference", it.reference).put("plan", it.plan.basePlanId)
                .put("replacement", it.replacement).toString()
        }
        prefs(context).edit().putString(KEY_PREMIUM_PENDING_PLAN, details).apply()
    }

    internal fun dismissedPremiumSuggestion(context: Context): String? =
        prefs(context).getString(KEY_PREMIUM_DISMISSED, null)

    internal fun dismissPremiumSuggestion(context: Context, reference: String) {
        prefs(context).edit().putString(KEY_PREMIUM_DISMISSED, reference).apply()
    }

    private fun readPremiumJson(context: Context, key: String): JSONObject? =
        prefs(context).getString(key, null)?.let { runCatching { JSONObject(it) }.getOrNull() }

    fun load(context: Context): AppSettings {
        val prefs = prefs(context)
        val defaults = AppSettings()
        return AppSettings(
            floatingNav = prefs.getBoolean(KEY_FLOATING_NAV, defaults.floatingNav),
            dynamicColor = prefs.getBoolean(KEY_DYNAMIC_COLOR, defaults.dynamicColor),
            animations = prefs.getBoolean(KEY_ANIMATIONS, defaults.animations),
            theme = prefs.getString(KEY_THEME, null)
                ?.let { name -> AppTheme.entries.firstOrNull { it.name == name } }
                ?: defaults.theme
        )
    }

    fun save(context: Context, settings: AppSettings) {
        prefs(context)
            .edit()
            .putBoolean(KEY_FLOATING_NAV, settings.floatingNav)
            .putBoolean(KEY_DYNAMIC_COLOR, settings.dynamicColor)
            .putBoolean(KEY_ANIMATIONS, settings.animations)
            .putString(KEY_THEME, settings.theme.name)
            .apply()
    }

    // ---- Rating prompt tracking ----

    /** Call once on app start. Remembers when the app was first opened with this feature. */
    fun recordAppOpen(context: Context) {
        val prefs = prefs(context)
        if (!prefs.contains(KEY_FIRST_OPEN)) {
            prefs.edit().putLong(KEY_FIRST_OPEN, System.currentTimeMillis()).apply()
        }
    }

    fun recordSuccessfulScan(context: Context) {
        val prefs = prefs(context)
        prefs.edit().putInt(KEY_SCAN_COUNT, prefs.getInt(KEY_SCAN_COUNT, 0) + 1).apply()
    }

    fun shouldShowRatingPrompt(context: Context, now: Long = System.currentTimeMillis()): Boolean {
        val prefs = prefs(context)
        if (prefs.getBoolean(KEY_PROMPT_DONE, false)) return false
        if (prefs.getInt(KEY_PROMPT_COUNT, 0) >= MAX_PROMPTS) return false
        if (prefs.getInt(KEY_SCAN_COUNT, 0) < MIN_SCANS) return false

        val firstOpen = prefs.getLong(KEY_FIRST_OPEN, 0L)
        if (firstOpen == 0L || now - firstOpen < MIN_DAYS_SINCE_FIRST_OPEN * DAY_MILLIS) return false

        val lastPrompt = prefs.getLong(KEY_LAST_PROMPT, 0L)
        if (lastPrompt != 0L && now - lastPrompt < DAYS_BETWEEN_PROMPTS * DAY_MILLIS) return false

        return true
    }

    /** User saw the prompt and chose "Not now" (or dismissed it). It will come back later, up to a limit. */
    fun onRatingPromptPostponed(context: Context) {
        val prefs = prefs(context)
        prefs.edit()
            .putInt(KEY_PROMPT_COUNT, prefs.getInt(KEY_PROMPT_COUNT, 0) + 1)
            .putLong(KEY_LAST_PROMPT, System.currentTimeMillis())
            .apply()
    }

    /** User rated or chose "Don't ask again". Never show the prompt again. */
    fun onRatingPromptFinished(context: Context) {
        prefs(context).edit().putBoolean(KEY_PROMPT_DONE, true).apply()
    }
}
