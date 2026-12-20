package com.scann.thekami.util

import android.graphics.Bitmap
import android.graphics.Color
import com.google.zxing.WriterException
import com.scann.thekami.model.BarcodeSymbology
import com.scann.thekami.model.PayloadValidation

internal data class CreatedBarcode(val symbology: BarcodeSymbology, val content: String, val bitmap: Bitmap)

internal sealed interface GenerationResult {
    data class Success(val barcode: CreatedBarcode) : GenerationResult
    data class Failure(val message: String) : GenerationResult
}

/** CPU work. Calls must be made off the main thread. */
internal object BarcodeGenerator {
    fun generate(symbology: BarcodeSymbology, input: String): GenerationResult {
        val payload = when (val validation = symbology.input.validate(input)) {
            is PayloadValidation.Invalid -> return GenerationResult.Failure(validation.message)
            is PayloadValidation.Valid -> validation.encodedText
        }
        val raster = try {
            BarcodeRaster.render(symbology, BarcodeEncoder.encode(symbology, payload))
        } catch (_: WriterException) {
            return GenerationResult.Failure("This content does not fit in ${symbology.label}. Try shortening it.")
        } catch (_: IllegalArgumentException) {
            return GenerationResult.Failure("${symbology.label} could not encode this content. Try shorter or simpler input.")
        } catch (_: IllegalStateException) {
            return GenerationResult.Failure("${symbology.label} could not encode this content. Try shorter or simpler input.")
        }
        val pixels = IntArray(raster.width * raster.height)
        for (y in 0 until raster.height) {
            for (x in 0 until raster.width) {
                pixels[y * raster.width + x] = if (raster[x, y]) Color.BLACK else Color.WHITE
            }
        }
        val bitmap = Bitmap.createBitmap(pixels, raster.width, raster.height, Bitmap.Config.ARGB_8888)
        return GenerationResult.Success(CreatedBarcode(symbology, payload, bitmap))
    }
}
