package com.scann.thekami.util

/**
 * Frequency rules shared by normal ads. Rewarded ads are user-initiated and are
 * never blocked by these gaps, but they record their impression time so an
 * unrelated App Open or Interstitial does not follow immediately.
 *
 * Pure and clock-free so the rules are unit-testable.
 */
internal object AdGapPolicy {

    /** True when [last] is a real timestamp within [gap] milliseconds of [now]. */
    fun within(last: Long, now: Long, gap: Long): Boolean =
        last in 1..now && now - last < gap

    /**
     * True when a scan/QR interstitial must wait: either another ad was shown
     * within [anyGapMs], or an App Open ad was shown within [appOpenGapMs].
     */
    fun normalAdBlocked(
        lastAnyShownAt: Long,
        lastAppOpenShownAt: Long,
        now: Long,
        anyGapMs: Long,
        appOpenGapMs: Long
    ): Boolean =
        within(lastAnyShownAt, now, anyGapMs) || within(lastAppOpenShownAt, now, appOpenGapMs)

    /** True when a cold-start App Open ad must wait for the global gap. */
    fun appOpenBlocked(lastAnyShownAt: Long, now: Long, anyGapMs: Long): Boolean =
        within(lastAnyShownAt, now, anyGapMs)
}
