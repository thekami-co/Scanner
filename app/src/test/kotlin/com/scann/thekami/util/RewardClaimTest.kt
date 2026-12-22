package com.scann.thekami.util

import com.scann.thekami.model.AdFreePass
import com.scann.thekami.model.AdEntitlement
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RewardClaimTest {
    private val day = AdFreePass.DAY_MILLIS
    private val now = 1_700_000_000_000L

    private fun newStore() = AdFreePassStore(FakePrefs())

    private fun earn(store: AdFreePassStore, days: Int, times: Int) {
        repeat(times) { RewardClaim(store, days).onUserEarnedReward(now) }
    }

    @Test
    fun rewardIncrementsOnlyTheSelectedPlan() {
        val store = newStore()
        RewardClaim(store, 7).onUserEarnedReward(now)
        val state = store.load()
        assertEquals(1, state.progressFor(7))
        assertEquals(0, state.progressFor(3))
        assertEquals(0, state.progressFor(14))
    }

    @Test
    fun oneAdCanOnlyBeClaimedOnce() {
        val store = newStore()
        val claim = RewardClaim(store, 3)
        assertEquals(false, claim.onUserEarnedReward(now)?.passActivated)
        assertNull(claim.onUserEarnedReward(now))
        assertEquals(1, store.load().progressFor(3))
    }

    @Test
    fun adClosedFailedOrNeverRewardedChangesNothing() {
        val store = newStore()
        // A claim exists for every shown ad. Dismiss, load failure and show failure never call
        // onUserEarnedReward, so nothing is saved.
        RewardClaim(store, 3)
        RewardClaim(store, 14)
        val state = store.load()
        assertEquals(0, state.progressFor(3))
        assertEquals(0, state.progressFor(14))
        assertEquals(0L, state.expiryMillis)
    }

    @Test
    fun completingAPlanActivatesTheCorrectPass() {
        val store = newStore()
        earn(store, 3, 2)
        assertFalse(store.isAdFree(now))
        val last = RewardClaim(store, 3).onUserEarnedReward(now)
        assertTrue(last!!.passActivated)
        assertEquals(now + 3 * day, store.load().expiryMillis)
        assertEquals(0, store.load().progressFor(3))
    }

    @Test
    fun anotherPassExtendsTheActiveOne() {
        val store = newStore()
        earn(store, 3, 3)
        earn(store, 7, 7)
        assertEquals(now + 10 * day, store.load().expiryMillis)
    }

    @Test
    fun noPassMeansAdsAreAllowed() {
        assertFalse(newStore().isAdFree(now))
    }

    @Test
    fun partialProgressDoesNotSuppressAds() {
        val store = newStore()
        earn(store, 14, 11)
        assertFalse(store.isAdFree(now))
    }

    @Test
    fun activePassSuppressesAdsImmediately() {
        val store = newStore()
        assertFalse(store.isAdFree(now))
        earn(store, 3, 3)
        assertTrue(store.isAdFree(now))
        assertTrue(store.isAdFree(now + 3 * day - 1))
    }

    @Test
    fun expiredPassRestoresAds() {
        val store = newStore()
        earn(store, 3, 3)
        assertFalse(store.isAdFree(now + 3 * day))
        assertFalse(store.isAdFree(now + 4 * day))
    }

    @Test
    fun existingPassAndSubscriptionRemainIndependent() {
        val store = newStore()
        earn(store, 3, 3)
        val subscription = AdEntitlement(subscribed = true)
        assertTrue(subscription.reconcile(AdEntitlement()).blocksAds(store.isAdFree(now)))
        assertTrue(subscription.blocksAds(store.isAdFree(now + 3 * day)))
        assertFalse(subscription.reconcile(AdEntitlement()).blocksAds(store.isAdFree(now + 3 * day)))
    }
}
