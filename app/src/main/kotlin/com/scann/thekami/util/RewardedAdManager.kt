package com.scann.thekami.util

import android.app.Activity
import android.content.Context
import android.os.SystemClock
import android.util.Log
import java.lang.ref.WeakReference
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.google.android.gms.ads.AdError
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.FullScreenContentCallback
import com.google.android.gms.ads.LoadAdError
import com.google.android.gms.ads.rewarded.RewardedAd
import com.google.android.gms.ads.rewarded.RewardedAdLoadCallback
import com.scann.thekami.BuildConfig

/** Cached rewarded ads older than this are discarded and reloaded on tap. */
internal const val REWARDED_AD_TTL_MS = 50L * 60 * 1000

/** True when an ad loaded at [loadedAt] is too old to show at [nowElapsed]. */
internal fun isRewardedAdExpired(loadedAt: Long, nowElapsed: Long): Boolean =
    nowElapsed - loadedAt > REWARDED_AD_TTL_MS

/**
 * Rewarded ads for the ad-free pass. Separate from [AdManager], which keeps all normal ads.
 * Progress changes only inside the SDK's reward callback, through [RewardClaim].
 */
object RewardedAdManager {
    enum class Status { Idle, Loading, Ready, Showing, Failed }

    private const val TAG = "RewardedAdManager"

    /** Observed by the Remove Ads screen. Written on the main thread only. */
    var status by mutableStateOf(Status.Idle)
        private set

    private var rewardedAd: RewardedAd? = null
    private var loadedAt = 0L
    private var pendingShow: PendingShow? = null

    private data class PendingShow(val activity: WeakReference<Activity>, val days: Int)

    /** Starts a load unless one is running or an ad is ready. Also serves as "retry". */
    fun load(context: Context) {
        applicationContext = context.applicationContext
        if (status == Status.Loading || status == Status.Ready || status == Status.Showing) return
        if (!AdManager.adsReady) {
            status = Status.Failed
            return
        }
        status = Status.Loading
        RewardedAd.load(
            context.applicationContext,
            BuildConfig.ADMOB_REWARDED_ID,
            AdRequest.Builder().build(),
            object : RewardedAdLoadCallback() {
                override fun onAdLoaded(ad: RewardedAd) {
                    rewardedAd = ad
                    loadedAt = SystemClock.elapsedRealtime()
                    status = Status.Ready
                    val pending = pendingShow
                    pendingShow = null
                    pending?.let { request ->
                        request.activity.get()?.takeUnless { it.isFinishing }
                            ?.let { show(it, request.days) }
                    }
                }

                override fun onAdFailedToLoad(error: LoadAdError) {
                    Log.w(TAG, "Rewarded load failed: ${error.code} ${error.message}")
                    rewardedAd = null
                    pendingShow = null
                    status = Status.Failed
                }
            }
        )
    }

    /** Shows the ad for [days], reloading a stale cache and honoring that tap. */
    fun show(activity: Activity, days: Int) {
        if (status != Status.Ready || activity.isFinishing) return
        val ad = rewardedAd
        if (ad == null || isRewardedAdExpired(loadedAt, SystemClock.elapsedRealtime())) {
            rewardedAd = null
            pendingShow = PendingShow(WeakReference(activity), days)
            status = Status.Idle
            // Keep this tap pending while the UI shows Loading; load completion shows it.
            load(activity.applicationContext)
            return
        }

        val claim = RewardClaim(AppPreferences.adFreePassStore(activity.applicationContext), days)
        ad.fullScreenContentCallback = object : FullScreenContentCallback() {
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
        ad.show(activity) { claim.onUserEarnedReward() }
    }

    private fun finished() {
        rewardedAd = null
        status = Status.Idle
        val app = applicationContext ?: return
        if (!AppPreferences.adFreePassStore(app).isAdFree()) load(app)
    }

    private var applicationContext: Context? = null

    fun cancelPendingShow() {
        pendingShow = null
    }
}
