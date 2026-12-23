package com.scann.thekami.model

import org.junit.Assert.*
import org.junit.Test
import java.util.GregorianCalendar
import java.util.TimeZone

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

    @Test fun visiblePlansExcludeBothLegacyBasePlans() {
        assertEquals(listOf("weekly", "monthly-auto", "yearly-auto"), PremiumPlan.offers.map { it.basePlanId })
        assertFalse(PremiumPlan.WEEKLY.autoRenewing)
        assertTrue(PremiumPlan.MONTHLY.autoRenewing)
        assertTrue(PremiumPlan.YEARLY.autoRenewing)
        assertEquals(PremiumPlan.LEGACY_MONTHLY, PremiumPlan.fromBasePlanId("monthly"))
        assertEquals(PremiumPlan.LEGACY_YEARLY, PremiumPlan.fromBasePlanId("yearly"))
        assertNull(PremiumPlan.fromBasePlanId("unknown"))
        assertTrue(PremiumPlan.WEEKLY.matchesPeriod("P1W"))
        assertTrue(PremiumPlan.WEEKLY.matchesPeriod("P7D"))
        assertTrue(PremiumPlan.MONTHLY.matchesPeriod("P1M"))
        assertTrue(PremiumPlan.YEARLY.matchesPeriod("P1Y"))
        assertFalse(PremiumPlan.MONTHLY.matchesPeriod("P4W"))
        assertFalse(PremiumPlan.YEARLY.matchesPeriod("P1M"))
    }

    @Test fun estimateUsesCalendarMonthsAndDoesNotProjectPastKnownBoundary() {
        val utc = TimeZone.getTimeZone("UTC")
        fun date(year: Int, month: Int, day: Int) = GregorianCalendar(utc).apply {
            clear()
            set(year, month - 1, day)
        }.timeInMillis
        val purchased = date(2028, 1, 31)
        val estimate = PremiumPlan.MONTHLY.estimateFirstBoundary(purchased, utc)
        assertEquals(date(2028, 2, 29), estimate)
        val active = PremiumPurchase("reference", PremiumPlan.MONTHLY, purchased, estimate)
        assertEquals(estimate, active.futureBoundary(purchased))
        assertNull(active.futureBoundary(date(2028, 2, 29)))
        assertNull(PremiumPlan.MONTHLY.estimateFirstBoundary(0L, utc))
    }

    @Test fun suggestionRequiresKnownWeeklyPlanInsideLastTwoDays() {
        val day = AdFreePass.DAY_MILLIS
        val weekly = PremiumPurchase("reference", PremiumPlan.WEEKLY, day, 8 * day)
        assertFalse(weekly.inWeeklyUpgradeWindow(6 * day - 1))
        assertTrue(weekly.inWeeklyUpgradeWindow(6 * day))
        assertTrue(weekly.inWeeklyUpgradeWindow(8 * day - 1))
        assertFalse(weekly.inWeeklyUpgradeWindow(8 * day))
        assertFalse(weekly.copy(plan = null).inWeeklyUpgradeWindow(7 * day))
        assertFalse(weekly.copy(estimatedBoundary = null).inWeeklyUpgradeWindow(7 * day))
    }
}
