package com.scann.thekami.model

import org.junit.Assert.*
import org.junit.Test

class AdEntitlementTest {
    @Test fun activeSubscriptionOrRewardedPassBlocksAds() {
        assertTrue(AdEntitlement(subscribed = true).blocksAds(rewardedPassActive = false))
        assertTrue(AdEntitlement().blocksAds(rewardedPassActive = true))
        assertFalse(AdEntitlement().blocksAds(rewardedPassActive = false))
    }

    @Test fun pendingPurchaseDoesNotGrantAdFreeAccess() {
        val pending = AdEntitlement().mergeUpdate(AdEntitlement(pending = true))
        assertTrue(pending.pending)
        assertFalse(pending.blocksAds(rewardedPassActive = false))
        assertTrue(pending.blocksAds(rewardedPassActive = true))
    }

    @Test fun failedRefreshKeepsCachedOwnershipAndDoesNotGrantNewOwnership() {
        val cached = AdEntitlement(subscribed = true)
        assertEquals(cached, cached.reconcile(playSnapshot = null))
        assertEquals(AdEntitlement(), AdEntitlement().reconcile(playSnapshot = null))
    }

    @Test fun successfulRefreshRestoresOrRevokesOwnership() {
        val purchased = AdEntitlement(subscribed = true)
        assertEquals(purchased, AdEntitlement().reconcile(purchased))
        assertEquals(AdEntitlement(), purchased.reconcile(AdEntitlement()))
        assertEquals(AdEntitlement(pending = true), purchased.reconcile(AdEntitlement(pending = true)))
        assertTrue(purchased.reconcile(AdEntitlement()).blocksAds(rewardedPassActive = true))
    }

    @Test fun partialUpdatesGrantButNeverRevokeAndFullQueryClearsPending() {
        val pending = AdEntitlement(pending = true)
        val purchased = AdEntitlement(subscribed = true)
        val update = pending.mergeUpdate(purchased)
        assertTrue(update.subscribed)
        assertTrue(update.pending)
        assertEquals(update, update.mergeUpdate(AdEntitlement()))
        assertEquals(purchased, update.reconcile(purchased))
    }

    @Test fun planOrderAndPeriodsMatchThePrepaidCatalog() {
        assertEquals(listOf("weekly", "monthly", "yearly"), PrepaidPlan.entries.map { it.basePlanId })
        assertTrue(PrepaidPlan.WEEKLY.matchesPeriod("P1W"))
        assertTrue(PrepaidPlan.WEEKLY.matchesPeriod("P7D"))
        assertTrue(PrepaidPlan.MONTHLY.matchesPeriod("P1M"))
        assertTrue(PrepaidPlan.YEARLY.matchesPeriod("P1Y"))
        assertFalse(PrepaidPlan.MONTHLY.matchesPeriod("P4W"))
        assertFalse(PrepaidPlan.YEARLY.matchesPeriod("P1M"))
    }
}
