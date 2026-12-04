package com.scann.thekami.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RewardedAdManagerTest {
    private val ttl = REWARDED_AD_TTL_MS

    @Test
    fun freshAdIsNotExpired() {
        assertFalse(isRewardedAdExpired(loadedAt = 1_000L, nowElapsed = 1_000L))
        assertFalse(isRewardedAdExpired(loadedAt = 1_000L, nowElapsed = 1_000L + ttl))
    }

    @Test
    fun adOlderThanTtlIsExpired() {
        assertTrue(isRewardedAdExpired(loadedAt = 1_000L, nowElapsed = 1_000L + ttl + 1))
    }

    @Test
    fun ttlIsStillFiftyMinutes() {
        assertEquals(50L * 60 * 1000, ttl)
    }
}
