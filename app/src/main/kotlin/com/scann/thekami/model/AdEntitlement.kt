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
