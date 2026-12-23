package com.scann.thekami.ui.screens

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.net.Uri
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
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
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.scann.thekami.R
import com.scann.thekami.model.AdFreePass
import com.scann.thekami.model.PremiumPlan
import com.scann.thekami.ui.components.LocalAnimationsEnabled
import com.scann.thekami.util.AppPreferences
import com.scann.thekami.util.SubscriptionManager
import com.scann.thekami.util.SubscriptionState
import kotlinx.coroutines.delay
import java.text.DateFormat
import java.util.Date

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
            delay(60_000L)
        }
    }

    val entitlement = subscription.entitlement
    val suggestMonthly = subscription.showWeeklySuggestion(now)
    val wantsOffers = (!entitlement.subscribed && !entitlement.pending) || suggestMonthly
    LaunchedEffect(subscription.initialCheckComplete, wantsOffers) {
        if (!subscription.initialCheckComplete) {
            SubscriptionManager.refreshPurchases()
        } else if (wantsOffers) {
            SubscriptionManager.loadOffers()
        }
    }

    RemoveAdsScreen(
        state = subscription,
        now = now,
        passRemaining = if (pass.isActive(now)) AdFreePass.formatRemainingForDisplay(pass.remainingMillis(now)) else null,
        launchError = launchError,
        onBack = onBack,
        onRetry = {
            launchError = null
            SubscriptionManager.refreshPurchases()
            if (wantsOffers) SubscriptionManager.loadOffers()
        },
        onBuy = { plan ->
            launchError = null
            val activity = context.findActivity()
            if (activity == null) launchError = "Couldn't open Google Play. Try again."
            else SubscriptionManager.buy(activity, plan)
        },
        onSwitch = {
            launchError = null
            val activity = context.findActivity()
            if (activity == null) launchError = "Couldn't open Google Play. Try again."
            else SubscriptionManager.switchWeeklyToMonthly(activity)
        },
        onDismissSuggestion = SubscriptionManager::dismissWeeklySuggestion,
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
    now: Long,
    passRemaining: String?,
    launchError: String?,
    onBack: () -> Unit,
    onRetry: () -> Unit,
    onBuy: (PremiumPlan) -> Unit,
    onSwitch: () -> Unit,
    onDismissSuggestion: () -> Unit,
    onManage: () -> Unit
) {
    var selectedPlan by rememberSaveable { mutableStateOf(PremiumPlan.MONTHLY) }
    val entitlement = state.entitlement
    val busy = state.checkingOwnership || state.loadingOffers || state.checkoutInProgress
    val showOffers = !entitlement.subscribed && !entitlement.pending
    val price = state.prices[selectedPlan]
    val safeToBuy = state.initialCheckComplete && !busy && !state.ownershipError
    val error = launchError ?: when {
        state.ownershipError -> "Couldn't check your purchases. Try again when Google Play is available."
        state.acknowledgementError -> "Google Play hasn't confirmed acknowledgement. Try again."
        state.checkoutError != null -> state.checkoutError
        state.offersError && (showOffers || state.showWeeklySuggestion(now)) -> "Plans are unavailable in Google Play right now."
        else -> null
    }

    Scaffold(topBar = {
        TopAppBar(
            title = { Text("Scann Premium", style = MaterialTheme.typography.titleLarge) },
            navigationIcon = {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                }
            }
        )
    }, bottomBar = {
        if (showOffers) {
            PremiumCheckout(
                label = if (price == null) "Continue in Google Play" else "Get ${selectedPlan.label} for $price",
                terms = when {
                    price == null -> "Pricing is provided by Google Play."
                    selectedPlan.autoRenewing -> "Renews automatically. Cancel anytime in Google Play."
                    else -> "Pay once. Does not renew automatically."
                },
                enabled = safeToBuy && price != null,
                onBuy = { onBuy(selectedPlan) }
            )
        }
    }) { padding ->
        Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.TopCenter) {
            Column(
                Modifier.widthIn(max = 496.dp).fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                if (entitlement.subscribed) {
                    PremiumStatus(state, now, onManage, onSwitch, onDismissSuggestion)
                } else if (entitlement.pending) {
                    Text("Payment pending", style = MaterialTheme.typography.headlineSmall)
                    Text("Google Play is processing your payment. The subscription starts after Play confirms the purchase.")
                    OutlinedButton(onClick = onRetry, enabled = !busy, modifier = Modifier.heightIn(min = 48.dp)) {
                        Text("Check payment status")
                    }
                } else {
                    Text("Scan and create without ads.", style = MaterialTheme.typography.bodyLarge)
                    PremiumBenefits()
                    Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        PremiumPlan.offers.forEach { plan ->
                            val planPrice = state.prices[plan]
                            PlanCard(
                                plan = plan,
                                priceLabel = planPrice,
                                loading = state.loadingOffers || !state.initialCheckComplete,
                                selected = selectedPlan == plan,
                                enabled = planPrice != null && !state.checkoutInProgress,
                                onSelect = { selectedPlan = plan }
                            )
                        }
                    }
                    if (!busy && error == null && state.prices.size in 1 until PremiumPlan.offers.size) {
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
                    }, style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                }
                if (error != null) {
                    Text(error, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                    TextButton(onClick = onRetry, enabled = !busy) { Text("Retry") }
                }
            }
        }
    }
}

@Composable
private fun PremiumBenefits() {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(
            R.drawable.hgi_check_circle to "No ads on app open",
            R.drawable.hgi_scan to "No ads after scanning",
            R.drawable.hgi_qr_create to "No ads after creating a code"
        ).forEach { (icon, text) ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(painterResource(icon), contentDescription = null, modifier = Modifier.size(16.dp),
                    tint = MaterialTheme.colorScheme.primary)
                Text(text, style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

@Composable
private fun PremiumCheckout(label: String, terms: String, enabled: Boolean, onBuy: () -> Unit) {
    Surface(color = MaterialTheme.colorScheme.surface) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding(), horizontalAlignment = Alignment.CenterHorizontally) {
            HorizontalDivider()
            Column(Modifier.widthIn(max = 496.dp).fillMaxWidth().padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Button(onClick = onBuy, enabled = enabled, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                    Text(label, textAlign = TextAlign.Center)
                }
                Text(terms, style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun PremiumStatus(state: SubscriptionState, now: Long, onManage: () -> Unit,
                          onSwitch: () -> Unit, onDismiss: () -> Unit) {
    val purchase = state.purchase
    Text("Premium is active", style = MaterialTheme.typography.headlineSmall)
    if (state.ownershipError) Text("Showing your last confirmed Google Play status.")
    Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surfaceContainer) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            val plan = purchase?.plan
            Text(when {
                plan == null -> "Plan details unavailable"
                plan.autoRenewing -> "${plan.label} · Subscription"
                else -> "${plan.label} · Prepaid"
            }, style = MaterialTheme.typography.titleMedium)
            val dateFormat = remember { DateFormat.getDateInstance(DateFormat.MEDIUM) }
            purchase?.purchasedAt?.let { Text("Purchased ${dateFormat.format(Date(it))}") }
            purchase?.futureBoundary(now)?.let {
                val label = if (purchase.willRenew) "Estimated renewal" else "Estimated end"
                Text("$label: ${dateFormat.format(Date(it))}")
            }
        }
    }
    if (state.entitlement.pending) Text("Google Play is processing a payment. Your current access stays active.")
    OutlinedButton(onClick = onManage, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
        Text("Manage in Google Play")
    }
    val monthlyPrice = state.prices[PremiumPlan.MONTHLY]
    if (state.showWeeklySuggestion(now) && monthlyPrice != null) {
        Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surfaceContainer) {
            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Switch to monthly", style = MaterialTheme.typography.titleMedium)
                Text("$monthlyPrice every month. Renews automatically. Cancel anytime in Google Play. Play shows when billing starts.",
                    style = MaterialTheme.typography.bodyMedium)
                TextButton(onClick = onSwitch, enabled = !state.checkoutInProgress && !state.checkingOwnership,
                    modifier = Modifier.heightIn(min = 48.dp)) { Text("Review monthly plan") }
                TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = 48.dp)) { Text("Dismiss suggestion") }
            }
        }
    }
}

@Composable
private fun PlanCard(plan: PremiumPlan, priceLabel: String?, loading: Boolean, selected: Boolean,
                     enabled: Boolean, onSelect: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val motion = LocalAnimationsEnabled.current
    val cornerProgress by animateFloatAsState(if (selected) 1f else 0f,
        animationSpec = if (motion) tween(180) else snap(), label = "Plan viewfinder")
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = colors.surfaceContainer
    ) {
        Column(
            Modifier.selectable(selected = selected, enabled = enabled, role = Role.RadioButton, onClick = onSelect)
                .heightIn(min = 48.dp)
                .drawWithContent {
                    drawContent()
                    val progress = cornerProgress
                    if (progress <= 0f) return@drawWithContent
                    val inset = (4 + 4 * (1 - progress)).dp.toPx()
                    val length = (8 + 8 * progress).dp.toPx()
                    val tint = colors.primary.copy(alpha = progress)
                    val stroke = 2.dp.toPx()
                    repeat(4) { index ->
                        val left = index % 2 == 0
                        val top = index < 2
                        val x = if (left) inset else size.width - inset
                        val y = if (top) inset else size.height - inset
                        drawLine(tint, Offset(x, y), Offset(x + if (left) length else -length, y), stroke, StrokeCap.Round)
                        drawLine(tint, Offset(x, y), Offset(x, y + if (top) length else -length), stroke, StrokeCap.Round)
                    }
                }
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(0.58f)) {
                    Text(plan.label, style = MaterialTheme.typography.titleMedium)
                    if (plan == PremiumPlan.MONTHLY) Text("Recommended", style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant)
                }
                Text(priceLabel ?: if (loading) "Loading…" else "Unavailable", Modifier.weight(0.42f),
                    style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.End)
            }
            if (selected && priceLabel != null) {
                val cadence = if (plan == PremiumPlan.MONTHLY) "month" else "year"
                val terms = if (plan.autoRenewing) "$priceLabel every $cadence. Renews automatically. Cancel anytime in Google Play."
                    else "$priceLabel once for 7 days. Does not renew automatically."
                Text(terms, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
            }
        }
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
