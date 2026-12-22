package com.scann.thekami.ui.screens

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.scann.thekami.model.AdFreePass
import com.scann.thekami.model.PrepaidPlan
import com.scann.thekami.util.AppPreferences
import com.scann.thekami.util.SubscriptionManager
import com.scann.thekami.util.SubscriptionState
import kotlinx.coroutines.delay

@Composable
fun RemoveAdsRoute(onBack: () -> Unit) {
    val context = LocalContext.current
    val subscription by SubscriptionManager.state.collectAsState()
    val store = remember(context) { AppPreferences.adFreePassStore(context) }
    var pass by remember(store) { mutableStateOf(store.load()) }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var launchError by remember { mutableStateOf<String?>(null) }

    DisposableEffect(store) {
        val stop = store.observe { pass = store.load() }
        pass = store.load()
        onDispose(stop)
    }
    LaunchedEffect(pass.expiryMillis) {
        while (true) {
            now = System.currentTimeMillis()
            val remaining = pass.remainingMillis(now)
            if (remaining == 0L) break
            delay(remaining.coerceAtMost(60_000L))
        }
    }

    val entitlement = subscription.entitlement
    LaunchedEffect(subscription.initialCheckComplete, entitlement.subscribed, entitlement.pending) {
        if (!subscription.initialCheckComplete) {
            SubscriptionManager.refreshPurchases()
        } else if (!entitlement.subscribed && !entitlement.pending) {
            SubscriptionManager.loadOffers()
        }
    }

    RemoveAdsScreen(
        state = subscription,
        passRemaining = if (pass.isActive(now)) AdFreePass.formatRemainingForDisplay(pass.remainingMillis(now)) else null,
        launchError = launchError,
        onBack = onBack,
        onRetry = {
            launchError = null
            SubscriptionManager.refreshPurchases()
            if (!entitlement.subscribed && !entitlement.pending) SubscriptionManager.loadOffers()
        },
        onBuy = { plan ->
            launchError = null
            val activity = context.findActivity()
            if (activity == null) launchError = "Couldn't open Google Play. Try again."
            else SubscriptionManager.buy(activity, plan)
        },
        onManage = {
            launchError = null
            val uri = Uri.parse("https://play.google.com/store/account/subscriptions").buildUpon()
                .appendQueryParameter("sku", SubscriptionManager.PRODUCT_ID)
                .appendQueryParameter("package", context.packageName)
                .build()
            try {
                context.startActivity(Intent(Intent.ACTION_VIEW, uri))
            } catch (_: ActivityNotFoundException) {
                launchError = "Couldn't open Google Play subscriptions."
            }
        }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun RemoveAdsScreen(
    state: SubscriptionState,
    passRemaining: String?,
    launchError: String?,
    onBack: () -> Unit,
    onRetry: () -> Unit,
    onBuy: (PrepaidPlan) -> Unit,
    onManage: () -> Unit
) {
    var selectedPlan by rememberSaveable { mutableStateOf(PrepaidPlan.MONTHLY) }
    val entitlement = state.entitlement
    val busy = state.checkingOwnership || state.loadingOffers || state.checkoutInProgress
    val error = launchError ?: when {
        state.ownershipError -> "Couldn't check your purchases. Try again when Google Play is available."
        state.acknowledgementError -> "Google Play hasn't confirmed acknowledgement. Try again."
        state.checkoutError != null -> state.checkoutError
        state.offersError && !entitlement.pending && !entitlement.subscribed -> "No prepaid plans are available from Google Play right now."
        else -> null
    }

    Scaffold(topBar = {
        TopAppBar(
            title = { Text("Remove Ads") },
            navigationIcon = {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                }
            }
        )
    }) { padding ->
        Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.TopCenter) {
            Column(
                Modifier.widthIn(max = 500.dp).fillMaxWidth().verticalScroll(rememberScrollState()).padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                if (entitlement.subscribed) {
                    Text("Ad-free subscription active", style = MaterialTheme.typography.headlineSmall)
                    Text(if (state.ownershipError) "Showing your last confirmed Google Play status."
                    else "Scann is ad-free while your prepaid plan is active.")
                    if (entitlement.pending) Text("You also have a pending payment in Google Play.")
                    Button(onClick = onManage, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                        Text("Manage subscription")
                    }
                } else if (entitlement.pending) {
                    Text("Payment pending", style = MaterialTheme.typography.headlineSmall)
                    Text("Google Play is processing your payment. The subscription starts after Play confirms the purchase.")
                    OutlinedButton(onClick = onRetry, enabled = !busy) { Text("Check payment status") }
                } else {
                    Text("Choose an ad-free plan", style = MaterialTheme.typography.headlineSmall)
                    Text("Pay once in advance for the time you choose. Prepaid plans do not auto-renew.")
                    Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        PrepaidPlan.entries.forEach { plan ->
                            val price = state.prices[plan]
                            PlanCard(
                                plan = plan,
                                priceLabel = price ?: if (state.loadingOffers || !state.initialCheckComplete) "Loading price…" else "Unavailable",
                                selected = selectedPlan == plan,
                                enabled = price != null && !state.checkoutInProgress,
                                onSelect = { selectedPlan = plan }
                            )
                        }
                    }
                    Button(
                        onClick = { onBuy(selectedPlan) },
                        enabled = state.initialCheckComplete && !busy && !state.ownershipError && selectedPlan in state.prices,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)
                    ) { Text("Continue with Google Play") }
                    if (!busy && error == null && state.prices.size in 1 until PrepaidPlan.entries.size) {
                        TextButton(onClick = onRetry) { Text("Refresh available plans") }
                    }
                }
                if (passRemaining != null) {
                    Text("Existing ad-free pass: $passRemaining remaining.",
                        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (busy || !state.initialCheckComplete) {
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                    Text(when {
                        state.checkoutInProgress -> "Waiting for Google Play…"
                        state.checkingOwnership || !state.initialCheckComplete -> "Checking purchases…"
                        else -> "Loading plans…"
                    }, style = MaterialTheme.typography.bodySmall)
                }
                if (error != null) {
                    Text(error, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
                    TextButton(onClick = onRetry, enabled = !busy) { Text("Retry") }
                }
            }
        }
    }
}

@Composable
private fun PlanCard(plan: PrepaidPlan, priceLabel: String, selected: Boolean, enabled: Boolean, onSelect: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val recommended = plan == PrepaidPlan.MONTHLY
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = if (recommended) colors.primaryContainer else colors.surfaceContainer,
        contentColor = if (recommended) colors.onPrimaryContainer else colors.onSurface,
        border = BorderStroke(if (selected) 2.dp else 1.dp, if (selected) colors.primary else colors.outlineVariant)
    ) {
        Column(
            Modifier.selectable(selected = selected, enabled = enabled, role = Role.RadioButton, onClick = onSelect)
                .heightIn(min = if (recommended) 100.dp else 68.dp)
                .padding(horizontal = 16.dp, vertical = if (recommended) 16.dp else 12.dp),
            verticalArrangement = Arrangement.Center
        ) {
            if (recommended) Text("Recommended", style = MaterialTheme.typography.labelLarge)
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                RadioButton(selected = selected, onClick = null, enabled = enabled)
                Spacer(Modifier.width(12.dp))
                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(plan.label, style = MaterialTheme.typography.titleMedium)
                    Text(priceLabel, style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
