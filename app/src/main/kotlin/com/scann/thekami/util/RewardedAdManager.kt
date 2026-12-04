package com.scann.thekami.util

import android.app.Activity
import android.content.Context
import android.os.SystemClock
import android.util.Log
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

/**
 * Rewarded ads for the ad-free pass. Separate from [AdManager], which keeps all normal ads.
 * Progress changes only inside the SDK's reward callback, through [RewardClaim].
 */
object RewardedAdManager {
    enum class Status { Idle, Loading, Ready, Showing, Failed }

    private const val TAG = "RewardedAdManager"
    private const val AD_TTL_MS = 50L * 60 * 1000

    /** Observed by the Remove Ads screen. Written on the main thread only. */
    var status by mutableStateOf(Status.Idle)
        private set

    private var rewardedAd: RewardedAd? = null
    private var loadedAt = 0L

    /** Starts a load unless one is running or an ad is ready. Also serves as "retry". */
    fun load(context: Context) {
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
                }

                override fun onAdFailedToLoad(error: LoadAdError) {
                    Log.w(TAG, "Rewarded load failed: ${error.code} ${error.message}")
                    rewardedAd = null
                    status = Status.Failed
                }
            }
        )
    }

    /** Shows the loaded ad for the plan of [days] days. Ignored unless an ad is ready. */
    fun show(activity: Activity, days: Int) {
        if (status != Status.Ready || activity.isFinishing) return
        val ad = rewardedAd
        if (ad == null || SystemClock.elapsedRealtime() - loadedAt > AD_TTL_MS) {
            rewardedAd = null
            status = Status.Idle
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
    }
}
