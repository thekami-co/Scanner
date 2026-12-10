package com.scann.thekami.ui.screens

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.scann.thekami.R
import com.scann.thekami.model.AdFreePass
import com.scann.thekami.model.PassPlan
import com.scann.thekami.ui.adaptive.AdaptiveContentBox
import com.scann.thekami.util.AppPreferences
import com.scann.thekami.util.RewardedAdManager
import com.scann.thekami.util.RewardedAdManager.Status as AdStatus
import kotlinx.coroutines.delay

/**
 * After this long without a ready ad the screen offers Retry. The load itself
 * keeps running in the background; nothing is cancelled or faked.
 */
private const val AD_AVAILABILITY_TIMEOUT_MS = 9_000L

/**
 * Remove Ads screen. A non-null [activeRemaining] (for example "6 days 4 hours") shows the
 * active state; [progressFor] supplies the saved progress of each plan. [adStatus] drives the
 * buttons: they open an ad only when one is ready, and offer a retry when loading failed.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RemoveAdsScreen(
    onBack: () -> Unit,
    activeRemaining: String? = null,
    progressFor: (days: Int) -> Int = { 0 },
    adStatus: AdStatus = AdStatus.Idle,
    onWatchAd: (days: Int) -> Unit = {},
    onRetry: () -> Unit = {}
) {
    val isActive = activeRemaining != null

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Remove Ads") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            Icons.Filled.ArrowBack,
                            contentDescription = "Back",
                            modifier = Modifier.size(24.dp)
                        )
                    }
                }
            )
        }
    ) { padding ->
        AdaptiveContentBox(modifier = Modifier.padding(padding)) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp)
            ) {
                Spacer(modifier = Modifier.height(16.dp))
                StatusHeader(activeRemaining)
                Spacer(modifier = Modifier.height(24.dp))

                Text(
                    text = if (isActive) "Add more time" else "Choose a pass",
                    style = MaterialTheme.typography.titleMedium
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = if (isActive) {
                        "Earn another pass to extend your current expiry. The new time is added to what you have left."
                    } else {
                        "Watch rewarded ads to earn temporary ad-free access. Finish all the ads for a pass and Scann stays free of ads until it expires."
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (adStatus == AdStatus.Failed) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "No ad is available right now. Check your connection and try again.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error
                    )
                }
                Spacer(modifier = Modifier.height(16.dp))

                AdFreePass.plans.forEach { option ->
                    PassOptionCard(
                        option = option,
                        isActive = isActive,
                        watchedAds = progressFor(option.days),
                        adStatus = adStatus,
                        onWatchAd = { onWatchAd(option.days) },
                        onRetry = onRetry
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                }
                Spacer(modifier = Modifier.height(12.dp))
            }
        }
    }
}

@Composable
private fun StatusHeader(activeRemaining: String?) {
    val isActive = activeRemaining != null
    Row(verticalAlignment = Alignment.CenterVertically) {
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = MaterialTheme.colorScheme.primaryContainer,
            modifier = Modifier.size(60.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    painter = painterResource(id = R.drawable.hgi_check_circle),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.size(28.dp)
                )
            }
        }
        Spacer(modifier = Modifier.width(16.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = if (isActive) "Ad-free pass active" else "Temporary ad-free pass",
                style = MaterialTheme.typography.titleLarge
            )
            Text(
                text = if (isActive) "$activeRemaining remaining" else "Earn ad-free time by watching rewarded ads",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun PassOptionCard(
    option: PassPlan,
    isActive: Boolean,
    watchedAds: Int,
    adStatus: AdStatus,
    onWatchAd: () -> Unit,
    onRetry: () -> Unit
) {
    val watched = watchedAds.coerceIn(0, option.requiredAds)
    val label = when (adStatus) {
        AdStatus.Ready -> if (isActive) "Add ${option.days} Days" else "Watch ad for ${option.days} Days"
        AdStatus.Failed -> "Retry"
        AdStatus.Showing -> "Opening ad…"
        AdStatus.Idle, AdStatus.Loading -> "Loading ad…"
    }
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("${option.days} Days", style = MaterialTheme.typography.titleMedium)
                    Text(
                        text = "Watch ${option.requiredAds} ads",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Text(
                    text = "$watched/${option.requiredAds}",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            Spacer(modifier = Modifier.height(12.dp))
            LinearProgressIndicator(
                progress = { watched.toFloat() / option.requiredAds },
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(modifier = Modifier.height(14.dp))
            Button(
                onClick = if (adStatus == AdStatus.Failed) onRetry else onWatchAd,
                enabled = adStatus == AdStatus.Ready || adStatus == AdStatus.Failed,
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                if (adStatus == AdStatus.Idle || adStatus == AdStatus.Loading) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                        color = LocalContentColor.current
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                }
                Text(label)
            }
        }
    }
}

/** Connects [RemoveAdsScreen] to the saved pass state and the rewarded ad; stays live. */
@Composable
fun RemoveAdsRoute(onBack: () -> Unit) {
    val context = LocalContext.current
    val store = remember { AppPreferences.adFreePassStore(context) }
    var state by remember { mutableStateOf(store.load()) }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    val adStatus = RewardedAdManager.status
    var loadTimedOut by remember { mutableStateOf(false) }
    var retryNonce by remember { mutableIntStateOf(0) }

    DisposableEffect(store) {
        val stop = store.observe { state = store.load() }
        state = store.load()
        onDispose(stop)
    }

    // Re-key on the expiry so activation or extension refreshes "now" immediately.
    LaunchedEffect(state.expiryMillis) {
        while (true) {
            now = System.currentTimeMillis()
            val remaining = state.remainingMillis(now)
            delay(if (remaining > 0) remaining.coerceIn(1_000L, 30_000L) else 60_000L)
        }
    }

    // Load on entry (this also retries after an earlier failure) and whenever
    // the manager becomes idle after a dismissal or cache expiry.
    LaunchedEffect(Unit) { RewardedAdManager.load(context) }
    LaunchedEffect(adStatus, retryNonce) {
        loadTimedOut = false
        when (adStatus) {
            AdStatus.Idle -> RewardedAdManager.load(context)
            AdStatus.Loading -> {
                // Keep the background request running; only surface the timeout.
                delay(AD_AVAILABILITY_TIMEOUT_MS)
                if (RewardedAdManager.status == AdStatus.Loading) loadTimedOut = true
            }
            else -> Unit
        }
    }

    // A timed-out load is displayed with the existing unavailable state; the
    // real status stays Loading so a late success still enables the button.
    val displayStatus =
        if (loadTimedOut && adStatus == AdStatus.Loading) AdStatus.Failed else adStatus

    RemoveAdsScreen(
        onBack = onBack,
        activeRemaining = if (state.isActive(now)) {
            AdFreePass.formatRemainingForDisplay(state.remainingMillis(now))
        } else {
            null
        },
        progressFor = { days -> state.progressFor(days) },
        adStatus = displayStatus,
        onWatchAd = { days -> context.findActivity()?.let { RewardedAdManager.show(it, days) } },
        onRetry = {
            loadTimedOut = false
            retryNonce++
            RewardedAdManager.retry(context)
        }
    )
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
