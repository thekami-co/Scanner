package com.scann.thekami.util

import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.MultiFormatReader
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.BitMatrix
import com.google.zxing.common.HybridBinarizer
import com.scann.thekami.model.BarcodeCategory
import com.scann.thekami.model.BarcodeSymbology
import com.scann.thekami.model.PayloadValidation
import com.scann.thekami.model.QrContentEncoder
import org.junit.Assert.*
import org.junit.Test

class BarcodeEncodingTest {
    private val samples = mapOf(
        BarcodeSymbology.QR to ("Scann" to "Scann"),
        BarcodeSymbology.DATA_MATRIX to ("Scann 123" to "Scann 123"),
        BarcodeSymbology.PDF417 to ("Scann 123" to "Scann 123"),
        BarcodeSymbology.AZTEC to ("Scann 123" to "Scann 123"),
        BarcodeSymbology.EAN13 to ("400638133393" to "4006381333931"),
        BarcodeSymbology.EAN8 to ("9638507" to "96385074"),
        BarcodeSymbology.UPCA to ("03600029145" to "036000291452"),
        BarcodeSymbology.UPCE to ("0425261" to "04252614"),
        BarcodeSymbology.CODE128 to ("Scann_123!?" to "Scann_123!?"),
        BarcodeSymbology.CODE39 to ("SCAN-39" to "SCAN-39"),
        BarcodeSymbology.CODE93 to ("SCAN-93/+%" to "SCAN-93/+%"),
        BarcodeSymbology.CODABAR to ("12:/+" to "12:/+"),
        BarcodeSymbology.ITF to ("01234567890123" to "01234567890123")
    )

    @Test fun everyCreationFormatRoundTripsWithExactSymbologyAndPayload() {
        assertEquals(BarcodeSymbology.entries.toSet(), samples.keys)
        samples.forEach { (format, sample) ->
            val result = checkedDecode(format, sample.first)
            assertEquals(format.label, format.format, result.barcodeFormat)
            assertEquals(format.label, sample.second, result.text)
        }
    }

    @Test fun quietZonesAreUncroppedAndDimensionsUseWholeModules() {
        samples.forEach { (format, sample) ->
            val text = (format.input.validate(sample.first) as PayloadValidation.Valid).encodedText
            val modules = BarcodeEncoder.encode(format, text)
            val image = BarcodeRaster.render(format, modules)
            val linear = format.category == BarcodeCategory.LINEAR
            val side = if (linear) 12 else 4
            val vertical = if (linear) 8 else 4
            val scale = image.width / (modules.width + side * 2)
            val box = image.enclosingRectangle!!
            assertTrue(format.label, scale >= 3 && image.width >= 640)
            assertEquals(format.label, 0, image.width % (modules.width + side * 2))
            assertTrue(format.label, box[0] >= side * scale)
            assertTrue(format.label, box[1] >= vertical * scale)
            assertTrue(format.label, image.width - box[0] - box[2] >= side * scale)
            assertTrue(format.label, image.height - box[1] - box[3] >= vertical * scale)
            if (!linear) assertEquals(format.label, (modules.height + 2 * vertical) * scale, image.height)
        }
        val pdf = raster(BarcodeSymbology.PDF417, "PDF417 rectangular sample")
        assertTrue(pdf.width > pdf.height)
    }

    @Test fun allMatrixWritersRoundTripNonLatinText() {
        val payload = "Café — 日本語"
        BarcodeSymbology.entries.filter { it.category != BarcodeCategory.LINEAR }.forEach {
            assertEquals(it.label, payload, checkedDecode(it, payload).text)
        }
        val supplementary = "$payload 🙂"
        assertEquals(supplementary, checkedDecode(BarcodeSymbology.QR, supplementary).text)
        assertEquals(supplementary, checkedDecode(BarcodeSymbology.AZTEC, supplementary).text)
    }

    @Test fun allExistingQrPayloadTypesStayIntact() {
        listOf(
            QrContentEncoder.encodeText("Plain text"), QrContentEncoder.encodeUrl("example.com"),
            QrContentEncoder.encodeWifi("Guest;Network", "abc,12345678", "WPA/WPA2", true),
            QrContentEncoder.encodeContact("Test, User", "+12345", "me@example.com", "Example"),
            QrContentEncoder.encodePhone("+12345"), QrContentEncoder.encodeEmail("me@example.com", "Hello world", "Body"),
            QrContentEncoder.encodeSms("+12345", "Message here")
        ).forEach { assertEquals(it, decode(BarcodeSymbology.QR, raster(BarcodeSymbology.QR, it)).text) }
    }

    @Test fun rejectsIncorrectCheckDigitsAndAcceptsCorrectFullNumbers() {
        listOf(BarcodeSymbology.EAN13, BarcodeSymbology.EAN8, BarcodeSymbology.UPCA, BarcodeSymbology.UPCE).forEach {
            val full = samples.getValue(it).second
            assertEquals(PayloadValidation.Valid(full), it.input.validate(full))
            val wrong = full.dropLast(1) + if (full.last() == '9') '0' else '9'
            assertTrue((it.input.validate(wrong) as PayloadValidation.Invalid).message.contains("check digit"))
        }
    }

    @Test fun rejectsFormatSpecificInvalidInputs() {
        val invalid = listOf(
            BarcodeSymbology.QR to "  ", BarcodeSymbology.QR to "\uD800", BarcodeSymbology.EAN8 to "１２３４５６７",
            BarcodeSymbology.DATA_MATRIX to "🙂", BarcodeSymbology.PDF417 to "🙂",
            BarcodeSymbology.EAN13 to "1234", BarcodeSymbology.UPCA to " 03600029145",
            BarcodeSymbology.UPCE to "2425261", BarcodeSymbology.UPCE to "0122343",
            BarcodeSymbology.CODE128 to "😃", BarcodeSymbology.CODE128 to "A".repeat(81),
            BarcodeSymbology.CODE39 to "lowercase", BarcodeSymbology.CODE93 to "SCAN*93",
            BarcodeSymbology.CODABAR to "A123", BarcodeSymbology.CODABAR to "A1B",
            BarcodeSymbology.ITF to "1234567", BarcodeSymbology.ITF to "12a456"
        )
        invalid.forEach { (format, text) -> assertTrue(format.label, format.input.validate(text) is PayloadValidation.Invalid) }
    }

    @Test fun fallbackDoesNotReturnBlankDamagedOrStandardQrImages() {
        assertNull(GalleryBarcodeDecoder.decode(IntArray(80 * 80) { -1 }, 80, 80))
        assertNull(GalleryBarcodeDecoder.decode(IntArray(80 * 80) { if (it in 3230..3240) BLACK else -1 }, 80, 80))
        val qr = raster(BarcodeSymbology.QR, "Not a supplemental symbol")
        assertNull(GalleryBarcodeDecoder.decode(qr.pixels(), qr.width, qr.height))
    }

    private fun raster(format: BarcodeSymbology, input: String): BitMatrix {
        val validated = format.input.validate(input) as PayloadValidation.Valid
        return BarcodeRaster.render(format, BarcodeEncoder.encode(format, validated.encodedText))
    }

    private fun decode(format: BarcodeSymbology, matrix: BitMatrix) = MultiFormatReader().decode(
        BinaryBitmap(HybridBinarizer(RGBLuminanceSource(matrix.width, matrix.height, matrix.pixels()))),
        mapOf(DecodeHintType.POSSIBLE_FORMATS to listOf<BarcodeFormat>(format.format))
    )

    private fun checkedDecode(format: BarcodeSymbology, text: String) = try {
        decode(format, raster(format, text))
    } catch (e: Exception) {
        throw AssertionError("${format.label} failed to round-trip", e)
    }

    private fun BitMatrix.pixels() = IntArray(width * height) { i -> if (get(i % width, i / width)) BLACK else -1 }

    private companion object { const val BLACK = -0x1000000 }
}
