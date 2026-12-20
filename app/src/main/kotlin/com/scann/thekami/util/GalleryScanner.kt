package com.scann.thekami.util

import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.common.InputImage
import com.scann.thekami.model.BarcodeParser
import com.scann.thekami.model.ScanResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.resume

object GalleryScanner {
    private const val FALLBACK_MAX_SIDE = 1_600

    suspend fun scanImage(context: Context, uri: Uri): ScanResult? = try {
        val inputImage = withContext(Dispatchers.IO) {
            InputImage.fromFilePath(context, uri)
        }
        val primary = suspendCancellableCoroutine<ScanResult?> { continuation ->
            val scanner = BarcodeScanning.getClient()
            val closed = AtomicBoolean(false)
            fun closeScanner() {
                if (closed.compareAndSet(false, true)) scanner.close()
            }
            continuation.invokeOnCancellation { closeScanner() }
            try {
                scanner.process(inputImage).addOnCompleteListener { task ->
                    try {
                        val result = if (task.isSuccessful) {
                            task.result.firstOrNull { !it.rawValue.isNullOrBlank() }
                                ?.let { BarcodeParser.parse(it) }
                        } else {
                            null
                        }
                        if (continuation.isActive) continuation.resume(result)
                    } catch (e: Exception) {
                        if (continuation.isActive) continuation.resume(null)
                    } finally {
                        closeScanner()
                    }
                }
            } catch (e: Exception) {
                closeScanner()
                if (continuation.isActive) continuation.resume(null)
            }
        }
        primary ?: decodeStillImage(context, uri)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        null
    }

    private suspend fun decodeStillImage(context: Context, uri: Uri): ScanResult? {
        val bitmap = withContext(Dispatchers.IO) {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@withContext null
            var sample = 1
            while (maxOf(bounds.outWidth, bounds.outHeight) / sample > FALLBACK_MAX_SIDE) sample *= 2
            val options = BitmapFactory.Options().apply { inSampleSize = sample }
            context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }
        } ?: return null
        return withContext(Dispatchers.Default) {
            val pixels = IntArray(bitmap.width * bitmap.height)
            bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
            GalleryBarcodeDecoder.decode(pixels, bitmap.width, bitmap.height)
        }
    }
}
