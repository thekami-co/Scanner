package com.scann.thekami.model

import java.util.Calendar
import java.util.TimeZone

internal enum class PremiumPlan(
    val basePlanId: String,
    val label: String,
    private val period: String,
    val autoRenewing: Boolean,
    val offered: Boolean = true
) {
    WEEKLY("weekly", "7 days", "P1W", autoRenewing = false),
    MONTHLY("monthly-auto", "1 month", "P1M", autoRenewing = true),
    YEARLY("yearly-auto", "1 year", "P1Y", autoRenewing = true),
    LEGACY_MONTHLY("monthly", "1 month", "P1M", autoRenewing = false, offered = false),
    LEGACY_YEARLY("yearly", "1 year", "P1Y", autoRenewing = false, offered = false);

    fun matchesPeriod(value: String): Boolean = value == period || this == WEEKLY && value == "P7D"

    fun estimateFirstBoundary(purchasedAt: Long, zone: TimeZone = TimeZone.getDefault()): Long? {
        if (purchasedAt <= 0L) return null
        return Calendar.getInstance(zone).apply {
            timeInMillis = purchasedAt
            when (this@PremiumPlan) {
                WEEKLY -> add(Calendar.DAY_OF_MONTH, 7)
                MONTHLY, LEGACY_MONTHLY -> add(Calendar.MONTH, 1)
                YEARLY, LEGACY_YEARLY -> add(Calendar.YEAR, 1)
            }
        }.timeInMillis
    }

    companion object {
        val offers = entries.filter { it.offered }
        fun fromBasePlanId(id: String?): PremiumPlan? = entries.firstOrNull { it.basePlanId == id }
    }
}

/** Play owns entitlement. These details are only for display and the optional plan switch. */
internal data class PremiumPurchase(
    val reference: String,
    val plan: PremiumPlan?,
    val purchasedAt: Long?,
    val estimatedBoundary: Long?,
    val willRenew: Boolean = false
) {
    fun futureBoundary(now: Long): Long? = estimatedBoundary?.takeIf { plan != null && it > now }

    fun inWeeklyUpgradeWindow(now: Long): Boolean =
        plan == PremiumPlan.WEEKLY && futureBoundary(now)?.let { it - now <= 2 * AdFreePass.DAY_MILLIS } == true
}

internal data class PendingPremiumPlan(val reference: String, val plan: PremiumPlan, val replacement: Boolean)
