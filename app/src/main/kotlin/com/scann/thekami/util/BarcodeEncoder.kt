package com.scann.thekami.util

import com.google.zxing.EncodeHintType
import com.google.zxing.MultiFormatWriter
import com.google.zxing.common.BitMatrix
import com.google.zxing.datamatrix.encoder.SymbolShapeHint
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import com.scann.thekami.model.BarcodeCategory
import com.scann.thekami.model.BarcodeSymbology

/** Symbol configuration is independent of preview size and image export. */
internal object BarcodeEncoder {
    fun encode(symbology: BarcodeSymbology, text: String): BitMatrix {
        val hints = mutableMapOf<EncodeHintType, Any>(EncodeHintType.MARGIN to 0)
        when (symbology) {
            BarcodeSymbology.QR -> {
                hints[EncodeHintType.ERROR_CORRECTION] = ErrorCorrectionLevel.M
                if (text.any { it.code > 127 }) hints[EncodeHintType.CHARACTER_SET] = "UTF-8"
            }
            BarcodeSymbology.DATA_MATRIX -> {
                // The legacy Data Matrix encoder ignores CHARACTER_SET. Compact mode supports ECI.
                hints[EncodeHintType.DATA_MATRIX_COMPACT] = true
                hints[EncodeHintType.CHARACTER_SET] = "UTF-8"
                // Use square ECC 200; the reader failed to localize some small rectangular
                // symbols produced by the compact encoder in round-trip tests.
                hints[EncodeHintType.DATA_MATRIX_SHAPE] = SymbolShapeHint.FORCE_SQUARE
            }
            BarcodeSymbology.PDF417, BarcodeSymbology.AZTEC ->
                hints[EncodeHintType.CHARACTER_SET] = "UTF-8"
            else -> Unit
        }
        // Ask the writer for its natural raster; take one row for a linear symbol.
        val inputHeight = if (symbology.category == BarcodeCategory.LINEAR) 1 else 0
        return MultiFormatWriter().encode(text, symbology.format, 0, inputHeight, hints)
    }
}

internal object BarcodeRaster {
    fun render(symbology: BarcodeSymbology, modules: BitMatrix): BitMatrix {
        val linear = symbology.category == BarcodeCategory.LINEAR
        // Four modules on all sides covers QR and is conservative for the other matrix formats.
        // Twelve narrow modules per side exceeds the minimum quiet zone of these linear writers.
        val side = if (linear) 12 else 4
        val vertical = if (linear) 8 else side
        val scale = maxOf(3, (640 + modules.width + 2 * side - 1) / (modules.width + 2 * side))
        val barHeight = if (linear) maxOf(72, modules.width / 5) else modules.height
        val result = BitMatrix((modules.width + side * 2) * scale, (barHeight + vertical * 2) * scale)
        for (y in 0 until modules.height) {
            for (x in 0 until modules.width) {
                if (modules[x, y]) {
                    result.setRegion((x + side) * scale, (y + vertical) * scale, scale,
                        if (linear) barHeight * scale else scale)
                }
            }
        }
        return result
    }
}
