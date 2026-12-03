package com.scann.thekami.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.scann.thekami.R

private data class PassOption(val days: Int, val requiredAds: Int)

private val PassOptions = listOf(
    PassOption(days = 3, requiredAds = 3),
    PassOption(days = 7, requiredAds = 7),
    PassOption(days = 14, requiredAds = 12)
)

/**
 * Phase 1: UI only. [activeRemaining] being non-null switches to the active state
 * (for example "6 days 4 hours"). [progressFor] and [onPassSelected] are placeholders
 * for the reward logic, and [actionsEnabled] keeps the buttons disabled until then.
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

            PassOptions.forEach { option ->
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
    option: PassOption,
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
