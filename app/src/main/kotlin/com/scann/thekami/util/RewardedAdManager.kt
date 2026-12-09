package com.scann.thekami.util

import android.app.Activity
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.google.android.gms.ads.AdError
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.FullScreenContentCallback
import com.google.android.gms.ads.LoadAdError
import com.google.android.gms.ads.OnPaidEventListener
import com.google.android.gms.ads.rewarded.RewardedAd
import com.google.android.gms.ads.rewarded.RewardedAdLoadCallback
import com.scann.thekami.BuildConfig

/** Cached rewarded ads older than this are discarded and reloaded on demand. */
internal const val REWARDED_AD_TTL_MS = 50L * 60 * 1000

/** True when an ad loaded at [loadedAt] is too old to show at [nowElapsed]. */
internal fun isRewardedAdExpired(loadedAt: Long, nowElapsed: Long): Boolean =
    nowElapsed - loadedAt > REWARDED_AD_TTL_MS

/**
 * One safely managed rewarded ad for the ad-free pass.
 *
 * The ad is preloaded once the Mobile Ads SDK is initialized (see
 * [AdManager.initAds]), kept fresh with a TTL, and replaced immediately after it
 * is dismissed or fails to show. Requests are single-flight; a generation token
 * ignores callbacks from superseded requests, so a timed-out retry cannot be
 * completed twice.
 *
 * Progress changes only inside the SDK's reward callback, through [RewardClaim].
 */
object RewardedAdManager {
    enum class Status { Idle, Loading, Ready, Showing, Failed }

    private const val TAG = "RewardedAdManager"

    /** Observed by the Remove Ads screen. Written on the main thread only. */
    var status by mutableStateOf(Status.Idle)
        private set

    private val mainHandler = Handler(Looper.getMainLooper())

    private var rewardedAd: RewardedAd? = null
    private var loadedAt = 0L
    private var appContext: Context? = null

    /** Incremented for every request; stale callbacks are ignored. */
    private var requestGeneration = 0
    private var expiryTask: Runnable? = null

    /** Starts preloading after SDK initialization and consent are complete. */
    fun preload(context: Context) = request(context, force = false)

    /** Screen entry: loads only when no request is running and no ad is ready. */
    fun load(context: Context) = request(context, force = false)

    /** User-initiated retry: supersedes a request that appears stuck. */
    fun retry(context: Context) = request(context, force = status != Status.Ready)

    private fun request(context: Context, force: Boolean) {
        val app = context.applicationContext
        appContext = app

        if (status == Status.Showing) return
        if (!force && (status == Status.Loading || status == Status.Ready)) return
        if (!AdManager.adsReady) {
            status = Status.Failed
            return
        }

        cancelExpiry()
        rewardedAd = null
        status = Status.Loading
        val generation = ++requestGeneration

        RewardedAd.load(
            app,
            BuildConfig.ADMOB_REWARDED_ID,
            AdRequest.Builder().build(),
            object : RewardedAdLoadCallback() {
                override fun onAdLoaded(ad: RewardedAd) {
                    if (generation != requestGeneration) return
                    rewardedAd = ad
                    loadedAt = SystemClock.elapsedRealtime()
                    ad.onPaidEventListener = OnPaidEventListener { value ->
                        AdRevenueMonitor.record(
                            app,
                            "rewarded",
                            BuildConfig.ADMOB_REWARDED_ID,
                            value
                        )
                    }
                    status = Status.Ready
                    scheduleExpiry()
                }

                override fun onAdFailedToLoad(error: LoadAdError) {
                    if (generation != requestGeneration) return
                    Log.w(TAG, "Rewarded load failed: ${error.code} ${error.message}")
                    rewardedAd = null
                    status = Status.Failed
                }
            }
        )
    }

    /**
     * Shows the loaded ad for the plan of [days] days. Never pretends an ad is
     * ready: an unexpected tap starts a visible reload instead of a no-op.
     */
    fun show(activity: Activity, days: Int) {
        if (activity.isFinishing || activity.isDestroyed) return
        if (status == Status.Showing || status == Status.Loading) return
        if (status != Status.Ready) {
            request(activity.applicationContext, force = true)
            return
        }

        val ad = rewardedAd
        if (ad == null || isRewardedAdExpired(loadedAt, SystemClock.elapsedRealtime())) {
            rewardedAd = null
            status = Status.Idle
            request(activity.applicationContext, force = true)
            return
        }

        cancelExpiry()
        val app = activity.applicationContext
        val claim = RewardClaim(AppPreferences.adFreePassStore(app), days)
        ad.fullScreenContentCallback = object : FullScreenContentCallback() {
            override fun onAdShowedFullScreenContent() {
                // Rewarded impressions participate in the normal-ad gap so an
                // unrelated App Open or Interstitial does not follow immediately.
                AdManager.noteRewardedAdShown(app)
            }

            override fun onAdDismissedFullScreenContent() {
                finished()
            }

            override fun onAdFailedToShowFullScreenContent(error: AdError) {
                Log.w(TAG, "Rewarded show failed: ${error.code} ${error.message}")
                finished()
            }
        }
        rewardedAd = null
        status = Status.Showing
        try {
            ad.show(activity) { claim.onUserEarnedReward() }
        } catch (error: RuntimeException) {
            // A synchronous SDK failure must not leave the manager in Showing
            // forever, which would block every later load.
            Log.w(TAG, "Rewarded show threw: ${error.message}")
            ad.fullScreenContentCallback = null
            finished()
        }
    }

    /** Drops the cached ad when its TTL passes; the screen reloads if visible. */
    private fun scheduleExpiry() {
        cancelExpiry()
        val task = Runnable {
            if (status == Status.Ready) {
                rewardedAd = null
                status = Status.Idle
            }
        }
        expiryTask = task
        mainHandler.postDelayed(task, REWARDED_AD_TTL_MS)
    }

    private fun cancelExpiry() {
        expiryTask?.let { mainHandler.removeCallbacks(it) }
        expiryTask = null
    }

    private fun finished() {
        cancelExpiry()
        rewardedAd = null
        status = Status.Idle
        // Prepare the next ad as soon as the current one is consumed.
        appContext?.let { request(it, force = false) }
    }
}
