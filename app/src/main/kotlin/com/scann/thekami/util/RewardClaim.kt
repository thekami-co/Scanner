package com.scann.thekami.util

import com.scann.thekami.model.RewardResult
import java.util.concurrent.atomic.AtomicBoolean

/**
 * One rewarded-ad showing for one chosen plan. The SDK's "user earned reward" callback is the
 * only caller of [onUserEarnedReward]; dismissing, failing or closing early never calls it.
 * A claim applies its reward at most once, so one ad can never count twice.
 */
class RewardClaim(private val store: AdFreePassStore, private val days: Int) {
    private val claimed = AtomicBoolean(false)

    fun onUserEarnedReward(now: Long = System.currentTimeMillis()): RewardResult? {
        if (!claimed.compareAndSet(false, true)) return null
        return store.recordReward(days, now)
    }
}
