package com.scann.thekami.ui.screens

import android.Manifest
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.os.Build
import android.os.Environment
import android.media.MediaScannerConnection
import android.provider.MediaStore
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import com.scann.thekami.ui.components.bottomNavClearance
import com.scann.thekami.ui.components.bottomNavHeight
import com.scann.thekami.util.CreatedBarcode
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.UUID

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun BarcodeResultScreen(
    result: CreatedBarcode,
    hideContent: Boolean,
    onEdit: () -> Unit,
    onAnother: () -> Unit
) {
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }
    val coroutineScope = rememberCoroutineScope()
    val bitmap = result.bitmap
    val imageBitmap = remember(bitmap) { bitmap.asImageBitmap() }
    var exporting by remember { mutableStateOf(false) }

    fun showMessage(message: String) {
        coroutineScope.launch { snackbarHostState.showSnackbar(message) }
    }

    fun export(failure: String, action: suspend () -> Unit) {
        if (exporting) return
        exporting = true
        coroutineScope.launch {
            try {
                action()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                showMessage(failure)
            } finally {
                exporting = false
            }
        }
    }

    fun saveToGallery() = export("Couldn't save barcode. Check available storage and try again.") {
        withContext(Dispatchers.IO) { saveBarcodePng(context, bitmap) }
        showMessage("Saved to Pictures/Scann")
    }

    // Android 9 and below need WRITE_EXTERNAL_STORAGE to save into Pictures
    val storagePermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) saveToGallery() else showMessage("Storage permission is needed to save")
    }

    fun onSaveClick() {
        val needsPermission = Build.VERSION.SDK_INT < Build.VERSION_CODES.Q &&
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.WRITE_EXTERNAL_STORAGE
            ) != PackageManager.PERMISSION_GRANTED

        if (needsPermission) {
            storagePermissionLauncher.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
        } else {
            saveToGallery()
        }
    }

    fun shareBarcode() = export("Couldn't share barcode.") {
        val intent = withContext(Dispatchers.IO) {
            val file = prepareSharePng(context, bitmap)
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            Intent(Intent.ACTION_SEND).apply {
                type = "image/png"
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        }
        context.startActivity(Intent.createChooser(intent, "Share barcode"))
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Your barcode") },
                navigationIcon = {
                    IconButton(onClick = onEdit) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back",
                            modifier = Modifier.size(24.dp)
                        )
                    }
                }
            )
        },
        // The bottom nav bar overlays this screen, so lift the snackbar above it
        snackbarHost = {
            SnackbarHost(snackbarHostState, modifier = Modifier.padding(bottom = bottomNavHeight()))
        }
    ) { padding ->
        Box(Modifier.padding(padding).fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            Column(
                modifier = Modifier.widthIn(max = 640.dp).fillMaxWidth().verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp).padding(top = 12.dp, bottom = bottomNavClearance()),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(result.symbology.category.label, style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary)
                    Text(result.symbology.label, style = MaterialTheme.typography.headlineSmall)
                }
                // Keep the entire white quiet zone visible, even when a rectangular symbol is wide.
                Surface(shape = RoundedCornerShape(16.dp), color = Color.White,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    BoxWithConstraints(Modifier.padding(12.dp), contentAlignment = Alignment.Center) {
                        val aspect = bitmap.width.toFloat() / bitmap.height
                        val width = minOf(maxWidth, 320.dp * aspect)
                        Image(bitmap = imageBitmap, filterQuality = FilterQuality.None,
                            contentDescription = "Generated ${result.symbology.label}",
                            modifier = Modifier.width(width).aspectRatio(aspect))
                    }
                }
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Encoded content", style = MaterialTheme.typography.labelLarge)
                    val preview = if (hideContent) "Wi-Fi configuration (credentials hidden)"
                    else result.content.take(300) + if (result.content.length > 300) "…" else ""
                    Text(preview, maxLines = 3, overflow = TextOverflow.Ellipsis,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (exporting) LinearProgressIndicator(Modifier.fillMaxWidth())
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(::onSaveClick, enabled = !exporting, modifier = Modifier.weight(1f).heightIn(min = 48.dp)) {
                        Icon(Icons.Filled.Download, null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Save")
                    }
                    Button(::shareBarcode, enabled = !exporting, modifier = Modifier.weight(1f).heightIn(min = 48.dp)) {
                        Icon(Icons.Filled.Share, null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Share")
                    }
                }
                Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                    TextButton(onEdit, enabled = !exporting) { Text("Edit content") }
                    TextButton(onAnother, enabled = !exporting) { Text("Create another") }
                }
            }
        }
    }
}

private fun saveBarcodePng(context: Context, bitmap: Bitmap) {
    val filename = "Scann_${UUID.randomUUID()}.png"
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, filename)
            put(MediaStore.Images.Media.MIME_TYPE, "image/png")
            put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/Scann")
            put(MediaStore.Images.Media.IS_PENDING, 1)
        }
        val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
            ?: throw IOException("No MediaStore entry")
        var saved = false
        try {
            val output = resolver.openOutputStream(uri) ?: throw IOException("No output stream")
            output.use { if (!bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) throw IOException("PNG write failed") }
            val published = ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }
            if (resolver.update(uri, published, null, null) != 1) throw IOException("Could not publish image")
            saved = true
        } finally {
            if (!saved) resolver.delete(uri, null, null)
        }
    } else {
        @Suppress("DEPRECATION")
        val dir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES), "Scann")
        dir.mkdirs()
        val file = File(dir, filename)
        writePng(bitmap, file)
        MediaScannerConnection.scanFile(context, arrayOf(file.absolutePath), arrayOf("image/png"), null)
    }
}

private fun prepareSharePng(context: Context, bitmap: Bitmap): File {
    val dir = File(context.cacheDir, "qr_share").apply { mkdirs() }
    val expiry = System.currentTimeMillis() - 60L * 60 * 1000
    dir.listFiles()?.filter { it.isFile && it.lastModified() < expiry }?.forEach { it.delete() }
    return File(dir, "scann_${UUID.randomUUID()}.png").also { writePng(bitmap, it) }
}

private fun writePng(bitmap: Bitmap, file: File) {
    var saved = false
    try {
        FileOutputStream(file).use {
            if (!bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) throw IOException("PNG write failed")
        }
        saved = true
    } finally {
        if (!saved) file.delete()
    }
}
