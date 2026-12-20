package com.scann.thekami.ui.screens

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.scann.thekami.model.BarcodeCategory
import com.scann.thekami.model.BarcodeSymbology
import com.scann.thekami.model.PayloadValidation
import com.scann.thekami.model.QrContentType
import com.scann.thekami.ui.components.bottomNavClearance
import com.scann.thekami.util.AdManager
import com.scann.thekami.util.BarcodeGenerator
import com.scann.thekami.util.CreatedBarcode
import com.scann.thekami.util.GenerationResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private enum class CreateStep { HOME, FORMATS, QR_TYPES, INPUT }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GeneratorScreen(isActive: Boolean) {
    val activity = LocalContext.current.generationActivity()
    val focus = LocalFocusManager.current
    val scope = rememberCoroutineScope()
    val drafts = rememberSaveableStateHolder()
    var step by rememberSaveable { mutableStateOf(CreateStep.HOME) }
    var category by rememberSaveable { mutableStateOf(BarcodeCategory.QR) }
    var symbology by rememberSaveable { mutableStateOf(BarcodeSymbology.QR) }
    var qrType by rememberSaveable { mutableStateOf(QrContentType.TEXT) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var created by remember { mutableStateOf<CreatedBarcode?>(null) }
    var adPending by remember { mutableStateOf(false) }

    fun back() {
        if (busy) return
        focus.clearFocus()
        error = null
        if (created != null) {
            created = null
            return
        }
        step = when (step) {
            CreateStep.HOME, CreateStep.FORMATS -> CreateStep.HOME
            CreateStep.QR_TYPES -> CreateStep.FORMATS
            CreateStep.INPUT -> if (symbology == BarcodeSymbology.QR) CreateStep.QR_TYPES else CreateStep.FORMATS
        }
    }

    fun generate(payload: String) {
        if (busy || !isActive) return
        focus.clearFocus()
        error = null
        busy = true
        val format = symbology
        scope.launch {
            try {
                when (val output = withContext(Dispatchers.Default) { BarcodeGenerator.generate(format, payload) }) {
                    is GenerationResult.Success -> {
                        created = output.barcode
                        adPending = true
                    }
                    is GenerationResult.Failure -> error = output.message
                }
            } finally {
                busy = false
            }
        }
    }

    BackHandler(enabled = isActive && (step != CreateStep.HOME || created != null), onBack = ::back)
    val result = created
    if (result != null) {
        // A hidden tab is retained by ScannApp. Wait until its result is visible before requesting
        // the existing interstitial, and consume the event before calling into the SDK.
        LaunchedEffect(result, isActive) {
            if (isActive && adPending) {
                adPending = false
                activity?.let(AdManager::onQrGenerated)
            }
        }
        BarcodeResultScreen(
            result, hideContent = symbology == BarcodeSymbology.QR && qrType == QrContentType.WIFI,
            onEdit = ::back,
            onAnother = {
                created = null
                step = CreateStep.HOME
            }
        )
        return
    }

    Scaffold(topBar = {
        TopAppBar(
            title = { Text("Create") },
            navigationIcon = {
                if (step != CreateStep.HOME) {
                    IconButton(onClick = ::back, enabled = !busy) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                }
            }
        )
    }) { padding ->
        Box(
            Modifier.padding(padding).consumeWindowInsets(padding).imePadding().fillMaxSize(),
            contentAlignment = Alignment.TopCenter
        ) {
            key(step, symbology, qrType) {
                Column(
                    Modifier.widthIn(max = 760.dp).fillMaxWidth().verticalScroll(rememberScrollState())
                        .padding(horizontal = 20.dp).padding(top = 12.dp, bottom = bottomNavClearance()),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    when (step) {
                        CreateStep.HOME -> {
                            Text("Choose a format", style = MaterialTheme.typography.headlineSmall,
                                modifier = Modifier.semantics { heading() })
                            Text("Make a code to save or share.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                            CreateGrid(BarcodeCategory.entries) { item ->
                                SelectionCard(item.label, item.description, item.icon()) {
                                    category = item
                                    step = CreateStep.FORMATS
                                }
                            }
                        }
                        CreateStep.FORMATS -> {
                            CreateHeading(category.label, "Choose a symbology")
                            CreateGrid(BarcodeSymbology.entries.filter { it.category == category }) { item ->
                                SelectionCard(item.label) {
                                    symbology = item
                                    step = if (item == BarcodeSymbology.QR) CreateStep.QR_TYPES else CreateStep.INPUT
                                }
                            }
                        }
                        CreateStep.QR_TYPES -> {
                            CreateHeading("${category.label} / ${symbology.label}", "Choose what to encode")
                            CreateGrid(QrContentType.entries, compact = true) { item ->
                                SelectionCard(item.label, icon = item.icon()) {
                                    qrType = item
                                    step = CreateStep.INPUT
                                }
                            }
                        }
                        CreateStep.INPUT -> {
                            CreateHeading(
                                "${category.label} / ${symbology.label}",
                                if (symbology == BarcodeSymbology.QR) qrType.label else "Enter content"
                            )
                            if (symbology == BarcodeSymbology.QR) {
                                // One shared QR draft; switching content types retains all seven forms.
                                drafts.SaveableStateProvider("qr-content") {
                                    QrInputForm(qrType, busy, error, { error = null }, ::generate)
                                }
                            } else {
                                drafts.SaveableStateProvider(symbology.name) {
                                    BarcodeInputForm(symbology, busy, error, { error = null }, ::generate)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CreateHeading(path: String, title: String) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(path, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
        Text(title, style = MaterialTheme.typography.headlineSmall, modifier = Modifier.semantics { heading() })
    }
}

@Composable
private fun <T> CreateGrid(items: List<T>, compact: Boolean = false, itemContent: @Composable (T) -> Unit) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val columns = when {
            maxWidth >= 620.dp -> 3
            maxWidth >= 400.dp || compact && maxWidth >= 300.dp -> 2
            else -> 1
        }
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items.chunked(columns).forEach { row ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    row.forEach { item -> Box(Modifier.weight(1f)) { itemContent(item) } }
                    repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}

@Composable
private fun SelectionCard(label: String, description: String? = null, icon: ImageVector? = null, onClick: () -> Unit) {
    Card(onClick = onClick, modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
        Row(Modifier.fillMaxWidth().heightIn(min = if (description == null) 56.dp else 80.dp).padding(12.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (icon != null) Icon(icon, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(22.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(label, style = MaterialTheme.typography.titleSmall)
                if (description != null) Text(description, style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (description != null || icon == null) Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null,
                modifier = Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun BarcodeInputForm(symbology: BarcodeSymbology, busy: Boolean, error: String?,
                             onInputChanged: () -> Unit, onGenerate: (String) -> Unit) {
    var value by rememberSaveable { mutableStateOf("") }
    var edited by rememberSaveable { mutableStateOf(false) }
    val input = symbology.input
    val validation = remember(input, value) { input.validate(value) }
    val message = (validation as? PayloadValidation.Invalid)?.message?.takeIf { edited }
    OutlinedTextField(
        value = value,
        onValueChange = { value = it; edited = true; onInputChanged() },
        enabled = !busy,
        label = { Text(input.label) },
        supportingText = { Text(message ?: input.instructions) },
        isError = message != null,
        singleLine = !input.multiline,
        minLines = if (input.multiline) 3 else 1,
        maxLines = if (input.multiline) 7 else 1,
        keyboardOptions = KeyboardOptions(keyboardType = if (input.numeric) KeyboardType.Number else KeyboardType.Text,
            imeAction = if (input.multiline) ImeAction.Default else ImeAction.Done),
        modifier = Modifier.fillMaxWidth()
    )
    GenerateButton(busy, validation is PayloadValidation.Valid, error) { onGenerate(value) }
}

@Composable
internal fun GenerateButton(busy: Boolean, valid: Boolean, error: String?, onClick: () -> Unit) {
    if (error != null) {
        Text(error, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
    }
    Button(onClick, enabled = !busy && valid, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
        if (busy) {
            CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp,
                color = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.width(8.dp))
        }
        Text(if (busy) "Generating…" else "Generate")
    }
}

private fun BarcodeCategory.icon(): ImageVector = when (this) {
    BarcodeCategory.QR -> Icons.Filled.QrCode2
    BarcodeCategory.MATRIX -> Icons.Filled.GridOn
    BarcodeCategory.LINEAR -> Icons.Filled.ViewWeek
}

private fun QrContentType.icon(): ImageVector = when (this) {
    QrContentType.TEXT -> Icons.Filled.TextFields
    QrContentType.URL -> Icons.Filled.Link
    QrContentType.WIFI -> Icons.Filled.Wifi
    QrContentType.CONTACT -> Icons.Filled.Person
    QrContentType.PHONE -> Icons.Filled.Call
    QrContentType.EMAIL -> Icons.Filled.Email
    QrContentType.SMS -> Icons.Filled.Sms
}

private tailrec fun Context.generationActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.generationActivity()
    else -> null
}
