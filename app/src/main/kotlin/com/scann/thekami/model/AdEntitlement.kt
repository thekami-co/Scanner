package com.scann.thekami.model

internal data class AdEntitlement(val subscribed: Boolean = false, val pending: Boolean = false) {
    fun blocksAds(rewardedPassActive: Boolean): Boolean = subscribed || rewardedPassActive

    /** Only a successful full ownership query can revoke the cached grant. */
    fun reconcile(playSnapshot: AdEntitlement?): AdEntitlement = playSnapshot ?: this

    /** Purchase callbacks can report only a subset of purchases. Never revoke from one. */
    fun mergeUpdate(update: AdEntitlement): AdEntitlement = AdEntitlement(
        subscribed = subscribed || update.subscribed,
        pending = pending || update.pending
    )
}

internal enum class PrepaidPlan(val basePlanId: String, val label: String, private val period: String) {
    WEEKLY("weekly", "7 days", "P1W"),
    MONTHLY("monthly", "1 month", "P1M"),
    YEARLY("yearly", "1 year", "P1Y");

    fun matchesPeriod(value: String): Boolean = value == period || this == WEEKLY && value == "P7D"
}
