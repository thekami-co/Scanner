package com.scann.thekami.ui.screens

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
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.scann.thekami.R
import com.scann.thekami.model.AdFreePass
import com.scann.thekami.model.PassPlan
import com.scann.thekami.util.AppPreferences
import kotlinx.coroutines.delay

/**
 * Remove Ads screen. A non-null [activeRemaining] (for example "6 days 4 hours") shows the
 * active state; [progressFor] supplies the saved progress of each plan. [actionsEnabled]
 * stays false until rewarded ads are connected (Phase 3).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RemoveAdsScreen(
    onBack: () -> Unit,
    activeRemaining: String? = null,
    progressFor: (days: Int) -> Int = { 0 },
    actionsEnabled: Boolean = false,
    onPassSelected: (days: Int) -> Unit = {}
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
        Column(
            modifier = Modifier
                .padding(padding)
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
            Spacer(modifier = Modifier.height(16.dp))

            AdFreePass.plans.forEach { option ->
                PassOptionCard(
                    option = option,
                    isActive = isActive,
                    watchedAds = progressFor(option.days),
                    enabled = actionsEnabled,
                    onClick = { onPassSelected(option.days) }
                )
                Spacer(modifier = Modifier.height(12.dp))
            }
            Spacer(modifier = Modifier.height(12.dp))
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
    enabled: Boolean,
    onClick: () -> Unit
) {
    val watched = watchedAds.coerceIn(0, option.requiredAds)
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
                onClick = onClick,
                enabled = enabled,
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(if (isActive) "Add ${option.days} Days" else "Watch ads")
            }
        }
    }
}

/** Connects [RemoveAdsScreen] to the saved pass state; refreshes whenever storage changes. */
@Composable
fun RemoveAdsRoute(onBack: () -> Unit) {
    val context = LocalContext.current
    val store = remember { AppPreferences.adFreePassStore(context) }
    var state by remember { mutableStateOf(store.load()) }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }

    DisposableEffect(store) {
        val stop = store.observe { state = store.load() }
        state = store.load()
        onDispose(stop)
    }

    LaunchedEffect(Unit) {
        while (true) {
            now = System.currentTimeMillis()
            val remaining = state.remainingMillis(now)
            delay(if (remaining > 0) remaining.coerceIn(1_000L, 30_000L) else 60_000L)
        }
    }

    RemoveAdsScreen(
        onBack = onBack,
        activeRemaining = if (state.isActive(now)) {
            AdFreePass.formatRemaining(state.remainingMillis(now))
        } else {
            null
        },
        progressFor = { days -> state.progressFor(days) }
    )
}
