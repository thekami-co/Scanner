package com.scann.thekami.util

import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.MultiFormatReader
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.ReaderException
import com.google.zxing.common.HybridBinarizer
import com.scann.thekami.model.ScanResult
import com.scann.thekami.model.ScanResultType

/** Supplemental still-image decoder. ML Kit remains first choice and is the only live decoder. */
internal object GalleryBarcodeDecoder {
    private val labels = mapOf(
        BarcodeFormat.RSS_14 to "GS1 DataBar Omnidirectional",
        BarcodeFormat.RSS_EXPANDED to "GS1 DataBar Expanded",
        BarcodeFormat.MAXICODE to "MaxiCode"
    )
    private val hints = mapOf(DecodeHintType.POSSIBLE_FORMATS to labels.keys.toList())

    fun decode(pixels: IntArray, width: Int, height: Int): ScanResult? {
        read(pixels, width, height)?.let { return it }
        // The RGB source doesn't rotate. Try vertical linear codes once on a rotated copy.
        val rotated = IntArray(pixels.size)
        for (y in 0 until height) {
            for (x in 0 until width) rotated[x * height + (height - y - 1)] = pixels[y * width + x]
        }
        return read(rotated, height, width)
    }

    private fun read(pixels: IntArray, width: Int, height: Int): ScanResult? {
        val bitmap = BinaryBitmap(HybridBinarizer(RGBLuminanceSource(width, height, pixels)))
        val result = try {
            MultiFormatReader().decode(bitmap, hints)
        } catch (_: ReaderException) {
            return null
        }
        val format = labels[result.barcodeFormat] ?: return null
        val text = result.text?.takeIf(String::isNotBlank) ?: return null
        // Do not infer a URL, phone number, etc. from an uninterpreted payload.
        return ScanResult(ScanResultType.PlainText(text), text, format)
    }
}
