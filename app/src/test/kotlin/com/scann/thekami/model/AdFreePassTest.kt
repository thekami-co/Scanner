package com.scann.thekami.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AdFreePassTest {
    private val day = AdFreePass.DAY_MILLIS
    private val now = 1_700_000_000_000L

    private fun reward(start: AdFreePassState, days: Int, times: Int): RewardResult {
        var result = RewardResult(start, false)
        repeat(times) { result = AdFreePass.recordReward(result.state, days, now) }
        return result
    }

    @Test
    fun plansAreCentralized() {
        assertEquals(
            listOf(3 to 3, 7 to 7, 14 to 12),
            AdFreePass.plans.map { it.days to it.requiredAds }
        )
    }

    @Test
    fun rewardIncrementsOnlyTheChosenPlan() {
        val result = AdFreePass.recordReward(AdFreePassState(), 7, now)
        assertEquals(1, result.state.progressFor(7))
        assertEquals(0, result.state.progressFor(3))
        assertEquals(0, result.state.progressFor(14))
        assertFalse(result.passActivated)
        assertFalse(result.state.isActive(now))
    }

    @Test
    fun progressNeverExceedsRequiredCount() {
        var state = AdFreePassState()
        repeat(11) {
            state = AdFreePass.recordReward(state, 14, now).state
            assertTrue(state.progressFor(14) <= 12)
        }
        assertEquals(11, state.progressFor(14))
        assertFalse(state.isActive(now))
    }

    @Test
    fun sanitizeClampsProgressToValidRange() {
        val dirty = AdFreePassState(progress = mapOf(3 to 99, 7 to -4, 14 to 12, 5 to 2))
        val clean = AdFreePass.sanitize(dirty)
        assertEquals(3, clean.progressFor(3))
        assertEquals(0, clean.progressFor(7))
        assertEquals(12, clean.progressFor(14))
        assertEquals(setOf(3, 7, 14), clean.progress.keys)
    }

    @Test
    fun sanitizeFixesNegativeExpiry() {
        assertEquals(0L, AdFreePass.sanitize(AdFreePassState(expiryMillis = -5L)).expiryMillis)
    }

    @Test
    fun reachingRequiredAdsActivatesPassAndResetsProgress() {
        val before = reward(AdFreePassState(), 3, 2)
        assertFalse(before.passActivated)
        assertEquals(2, before.state.progressFor(3))

        val after = AdFreePass.recordReward(before.state, 3, now)
        assertTrue(after.passActivated)
        assertEquals(now + 3 * day, after.state.expiryMillis)
        assertEquals(0, after.state.progressFor(3))
        assertTrue(after.state.isActive(now))
    }

    @Test
    fun fourteenDayPlanNeedsTwelveAds() {
        assertFalse(reward(AdFreePassState(), 14, 11).passActivated)
        val done = reward(AdFreePassState(), 14, 12)
        assertTrue(done.passActivated)
        assertEquals(now + 14 * day, done.state.expiryMillis)
    }

    @Test
    fun activationKeepsProgressOfOtherPlans() {
        val start = AdFreePassState(progress = mapOf(7 to 4))
        val done = reward(start, 3, 3)
        assertEquals(4, done.state.progressFor(7))
        assertEquals(0, done.state.progressFor(3))
    }

    @Test
    fun activePassIsExtendedNotReplaced() {
        val active = AdFreePassState(expiryMillis = now + 5 * day)
        val done = reward(active, 7, 7)
        assertTrue(done.passActivated)
        assertEquals(now + 12 * day, done.state.expiryMillis)
    }

    @Test
    fun shorterPassNeverShrinksLongerExpiry() {
        val active = AdFreePassState(expiryMillis = now + 30 * day)
        val done = reward(active, 3, 3)
        assertEquals(now + 33 * day, done.state.expiryMillis)
        assertTrue(done.state.expiryMillis > active.expiryMillis)
    }

    @Test
    fun expiredPassIsInactiveAndRestartsFromNow() {
        val expired = AdFreePassState(expiryMillis = now - day)
        assertFalse(expired.isActive(now))
        assertEquals(0L, expired.remainingMillis(now))

        val done = reward(expired, 3, 3)
        assertEquals(now + 3 * day, done.state.expiryMillis)
    }

    @Test
    fun passEndingExactlyNowIsNotActive() {
        assertFalse(AdFreePassState(expiryMillis = now).isActive(now))
        assertTrue(AdFreePassState(expiryMillis = now + 1).isActive(now))
    }

    @Test
    fun unknownPlanIsIgnored() {
        val start = AdFreePassState(expiryMillis = now + day, progress = mapOf(3 to 1))
        val result = AdFreePass.recordReward(start, 5, now)
        assertFalse(result.passActivated)
        assertEquals(now + day, result.state.expiryMillis)
        assertEquals(1, result.state.progressFor(3))
    }

    @Test
    fun hugeExpiryDoesNotOverflow() {
        val active = AdFreePassState(expiryMillis = Long.MAX_VALUE - 10)
        assertEquals(Long.MAX_VALUE, reward(active, 3, 3).state.expiryMillis)
    }

    @Test
    fun formatRemainingReadsNaturally() {
        val hour = 60L * 60 * 1000
        val minute = 60L * 1000
        assertEquals("less than a minute", AdFreePass.formatRemaining(0L))
        assertEquals("less than a minute", AdFreePass.formatRemaining(minute - 1))
        assertEquals("1 minute", AdFreePass.formatRemaining(minute))
        assertEquals("35 minutes", AdFreePass.formatRemaining(35 * minute))
        assertEquals("2 hours", AdFreePass.formatRemaining(2 * hour))
        assertEquals("1 hour 30 minutes", AdFreePass.formatRemaining(90 * minute))
        assertEquals("1 day", AdFreePass.formatRemaining(day))
        assertEquals("5 days 4 hours", AdFreePass.formatRemaining(5 * day + 4 * hour + 20 * minute))
    }

    @Test
    fun displayRoundsUpSoAFreshPassIsNotShort() {
        val hour = 60L * 60 * 1000
        val minute = 60L * 1000
        assertEquals("3 days", AdFreePass.formatRemainingForDisplay(3 * day - 1))
        assertEquals("3 days", AdFreePass.formatRemainingForDisplay(3 * day))
        assertEquals("1 minute", AdFreePass.formatRemainingForDisplay(minute - 1))
        assertEquals("35 minutes", AdFreePass.formatRemainingForDisplay(35 * minute))
        assertEquals("1 hour 30 minutes", AdFreePass.formatRemainingForDisplay(90 * minute - 1))
        assertEquals(
            "5 days 4 hours",
            AdFreePass.formatRemainingForDisplay(5 * day + 4 * hour + 20 * minute - 1)
        )
    }

    @Test
    fun displayUsesTheExtendedExpiryAfterExtension() {
        val active = AdFreePassState(expiryMillis = now + 5 * day)
        val done = reward(active, 7, 7)
        assertEquals(now + 12 * day, done.state.expiryMillis)
        assertEquals("12 days", AdFreePass.formatRemainingForDisplay(done.state.remainingMillis(now)))
    }
}
