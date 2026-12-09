package com.scann.thekami.util

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AdGapPolicyTest {
    private val anyGap = 3L * 60 * 1000
    private val appOpenGap = 2L * 60 * 1000
    private val now = 1_700_000_000_000L

    @Test
    fun noHistoryIsNeverBlocked() {
        assertFalse(AdGapPolicy.within(0L, now, anyGap))
        assertFalse(
            AdGapPolicy.normalAdBlocked(
                lastAnyShownAt = 0L,
                lastAppOpenShownAt = 0L,
                now = now,
                anyGapMs = anyGap,
                appOpenGapMs = appOpenGap
            )
        )
        assertFalse(AdGapPolicy.appOpenBlocked(0L, now, anyGap))
    }

    @Test
    fun insideTheGapIsBlockedAndTheBoundaryIsNot() {
        assertTrue(AdGapPolicy.within(now - 1L, now, anyGap))
        assertTrue(AdGapPolicy.within(now - anyGap + 1L, now, anyGap))
        assertFalse(AdGapPolicy.within(now - anyGap, now, anyGap))
        assertFalse(AdGapPolicy.within(now - anyGap - 1L, now, anyGap))
    }

    @Test
    fun invalidFutureTimestampIsNotBlocked() {
        assertFalse(AdGapPolicy.within(now + 1_000L, now, anyGap))
    }

    @Test
    fun recentAnyAdBlocksTheNextScanAd() {
        assertTrue(
            AdGapPolicy.normalAdBlocked(
                lastAnyShownAt = now - 60_000L,
                lastAppOpenShownAt = 0L,
                now = now,
                anyGapMs = anyGap,
                appOpenGapMs = appOpenGap
            )
        )
    }

    @Test
    fun recentAppOpenBlocksAScanAdEvenWhenNoOtherAdRan() {
        assertTrue(
            AdGapPolicy.normalAdBlocked(
                lastAnyShownAt = 0L,
                lastAppOpenShownAt = now - 60_000L,
                now = now,
                anyGapMs = anyGap,
                appOpenGapMs = appOpenGap
            )
        )
    }

    @Test
    fun gapsThatHaveElapsedDoNotBlock() {
        assertFalse(
            AdGapPolicy.normalAdBlocked(
                lastAnyShownAt = now - anyGap,
                lastAppOpenShownAt = now - appOpenGap,
                now = now,
                anyGapMs = anyGap,
                appOpenGapMs = appOpenGap
            )
        )
    }

    @Test
    fun appOpenUsesOnlyTheGlobalGap() {
        assertTrue(AdGapPolicy.appOpenBlocked(now - 1_000L, now, anyGap))
        assertFalse(AdGapPolicy.appOpenBlocked(now - anyGap, now, anyGap))
    }
}
