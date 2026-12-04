package com.scann.thekami.model

/** One ad-free pass: watch [requiredAds] rewarded ads to earn [days] days. */
data class PassPlan(val days: Int, val requiredAds: Int) {
    val durationMillis: Long get() = days * AdFreePass.DAY_MILLIS
}

/** Saved pass data. [progress] maps plan days to rewarded ads completed so far. */
data class AdFreePassState(
    val expiryMillis: Long = 0L,
    val progress: Map<Int, Int> = emptyMap()
) {
    fun progressFor(days: Int): Int = progress[days] ?: 0
    fun isActive(now: Long): Boolean = expiryMillis > now
    fun remainingMillis(now: Long): Long = (expiryMillis - now).coerceAtLeast(0L)
}

data class RewardResult(val state: AdFreePassState, val passActivated: Boolean)

/** Pure pass rules. No Android, no clock, no storage, so everything here is unit-testable. */
object AdFreePass {
    const val DAY_MILLIS = 24L * 60 * 60 * 1000
    private const val MINUTE_MILLIS = 60L * 1000

    val plans: List<PassPlan> = listOf(
        PassPlan(days = 3, requiredAds = 3),
        PassPlan(days = 7, requiredAds = 7),
        PassPlan(days = 14, requiredAds = 12)
    )

    fun planFor(days: Int): PassPlan? = plans.firstOrNull { it.days == days }

    /** Makes any state safe: known plans only, progress within 0..required, expiry not negative. */
    fun sanitize(state: AdFreePassState): AdFreePassState = AdFreePassState(
        expiryMillis = state.expiryMillis.coerceAtLeast(0L),
        progress = plans.associate { plan ->
            plan.days to state.progressFor(plan.days).coerceIn(0, plan.requiredAds)
        }
    )

    /**
     * Records ONE successful rewarded ad for the plan of [days] days. Call it only after a
     * confirmed reward. When the plan's progress reaches its requirement the pass is activated:
     * expiry is counted from [now], or added to the current expiry if a pass is still active.
     */
    fun recordReward(state: AdFreePassState, days: Int, now: Long): RewardResult {
        val clean = sanitize(state)
        val plan = planFor(days) ?: return RewardResult(clean, passActivated = false)

        val watched = clean.progressFor(days) + 1
        if (watched < plan.requiredAds) {
            return RewardResult(clean.copy(progress = clean.progress + (days to watched)), false)
        }

        val base = if (clean.expiryMillis > now) clean.expiryMillis else now
        val expiry = saturatedAdd(base, plan.durationMillis)
        return RewardResult(AdFreePassState(expiry, clean.progress + (days to 0)), true)
    }

    /** Human readable time left, for example "6 days 4 hours" or "35 minutes". */
    fun formatRemaining(millis: Long): String {
        val totalMinutes = millis.coerceAtLeast(0L) / MINUTE_MILLIS
        val days = totalMinutes / (24 * 60)
        val hours = (totalMinutes % (24 * 60)) / 60
        val minutes = totalMinutes % 60
        return when {
            days > 0 -> if (hours > 0) "${unit(days, "day")} ${unit(hours, "hour")}" else unit(days, "day")
            hours > 0 -> if (minutes > 0) "${unit(hours, "hour")} ${unit(minutes, "minute")}" else unit(hours, "hour")
            minutes > 0 -> unit(minutes, "minute")
            else -> "less than a minute"
        }
    }

    /**
     * Display form of [formatRemaining] that rounds up to the next minute. A freshly earned
     * pass is a few milliseconds short of its full duration, so flooring would show a 3-day
     * pass as "2 days 23 hours".
     */
    fun formatRemainingForDisplay(millis: Long): String = formatRemaining(roundUpToMinute(millis))

    private fun roundUpToMinute(millis: Long): Long {
        if (millis <= 0L) return 0L
        val remainder = millis % MINUTE_MILLIS
        if (remainder == 0L) return millis
        val add = MINUTE_MILLIS - remainder
        return if (millis > Long.MAX_VALUE - add) Long.MAX_VALUE else millis + add
    }

    private fun unit(count: Long, name: String): String = if (count == 1L) "$count $name" else "$count ${name}s"

    private fun saturatedAdd(a: Long, b: Long): Long = if (a > Long.MAX_VALUE - b) Long.MAX_VALUE else a + b
}
