package com.scann.thekami.model

import com.google.zxing.BarcodeFormat
import com.google.zxing.oned.UPCEReader

enum class BarcodeCategory(val label: String, val description: String) {
    QR("QR Codes", "Links, Wi-Fi, contacts and more"),
    MATRIX("2D Barcodes", "Compact symbols for text and data"),
    LINEAR("1D Barcodes", "Product numbers, labels and IDs")
}

enum class BarcodeSymbology(
    val label: String,
    val category: BarcodeCategory,
    val format: BarcodeFormat,
    val input: BarcodeInput
) {
    QR("Standard QR Code", BarcodeCategory.QR, BarcodeFormat.QR_CODE, BarcodeInput.Text),
    DATA_MATRIX("Data Matrix", BarcodeCategory.MATRIX, BarcodeFormat.DATA_MATRIX, BarcodeInput.MatrixText(bmpOnly = true)),
    PDF417("PDF417", BarcodeCategory.MATRIX, BarcodeFormat.PDF_417, BarcodeInput.MatrixText(bmpOnly = true)),
    AZTEC("Aztec", BarcodeCategory.MATRIX, BarcodeFormat.AZTEC, BarcodeInput.MatrixText()),
    EAN13("EAN-13", BarcodeCategory.LINEAR, BarcodeFormat.EAN_13, BarcodeInput.Retail(12)),
    EAN8("EAN-8", BarcodeCategory.LINEAR, BarcodeFormat.EAN_8, BarcodeInput.Retail(7)),
    UPCA("UPC-A", BarcodeCategory.LINEAR, BarcodeFormat.UPC_A, BarcodeInput.Retail(11)),
    UPCE("UPC-E", BarcodeCategory.LINEAR, BarcodeFormat.UPC_E, BarcodeInput.Retail(7, compressed = true)),
    CODE128("Code 128", BarcodeCategory.LINEAR, BarcodeFormat.CODE_128, BarcodeInput.Code128),
    CODE39("Code 39", BarcodeCategory.LINEAR, BarcodeFormat.CODE_39, BarcodeInput.BasicCode),
    CODE93("Code 93", BarcodeCategory.LINEAR, BarcodeFormat.CODE_93, BarcodeInput.BasicCode),
    CODABAR("Codabar", BarcodeCategory.LINEAR, BarcodeFormat.CODABAR, BarcodeInput.Codabar),
    ITF("ITF", BarcodeCategory.LINEAR, BarcodeFormat.ITF, BarcodeInput.Itf)
}

sealed interface PayloadValidation {
    data class Valid(val encodedText: String) : PayloadValidation
    data class Invalid(val message: String) : PayloadValidation
}

sealed class BarcodeInput(
    val label: String,
    val instructions: String,
    val numeric: Boolean = false,
    val multiline: Boolean = false
) {
    fun validate(value: String): PayloadValidation = if (value.isBlank()) {
        invalid("Enter $label to continue.")
    } else {
        validateNonBlank(value)
    }

    protected abstract fun validateNonBlank(value: String): PayloadValidation

    data object Text : BarcodeInput("Text", "Enter the text to store in the symbol.", multiline = true) {
        override fun validateNonBlank(value: String): PayloadValidation = validateText(value)
    }

    class MatrixText(private val bmpOnly: Boolean = false) : BarcodeInput(
        "Text",
        if (bmpOnly) "Enter text. Some characters, such as many emoji, aren’t supported." else "Enter the text to store in the symbol.",
        multiline = true
    ) {
        override fun validateNonBlank(value: String): PayloadValidation {
            val validated = validateText(value)
            if (validated is PayloadValidation.Valid && bmpOnly && value.any { it.isSurrogate() }) {
                return invalid("This format can’t encode some characters, such as many emoji. Remove them or use QR Code.")
            }
            return validated
        }
    }

    protected fun validateText(value: String): PayloadValidation = when {
        value.length > 7_089 -> invalid("This text is too long for a single barcode.")
        !Charsets.UTF_8.newEncoder().canEncode(value) -> invalid("This text contains an invalid character.")
        else -> valid(value)
    }

    class Retail(private val dataDigits: Int, private val compressed: Boolean = false) : BarcodeInput(
        "Product number",
        "Enter $dataDigits digits to calculate the check digit, or ${dataDigits + 1} to verify it." +
            if (compressed) " Start with number system 0 or 1." else "",
        numeric = true
    ) {
        override fun validateNonBlank(value: String): PayloadValidation {
            if (value.any { it !in '0'..'9' }) return invalid("Use digits 0–9 only.")
            if (value.length !in dataDigits..dataDigits + 1) {
                return invalid("Enter $dataDigits or ${dataDigits + 1} digits.")
            }
            val data = value.take(dataDigits)
            if (compressed && data.first() !in '0'..'1') return invalid("UPC-E must start with 0 or 1.")
            if (compressed && !isCanonicalUpce(data)) {
                return invalid("This number does not use the standard UPC-E compression rules.")
            }
            val expected = checkDigit(if (compressed) UPCEReader.convertUPCEtoUPCA(data) else data)
            if (value.length > dataDigits && value.last() != expected) {
                return invalid("The check digit should be $expected.")
            }
            return valid(data + expected)
        }

        private fun isCanonicalUpce(data: String): Boolean = when (data.last()) {
            '0', '1', '2' -> true
            '3' -> data[3] in '3'..'9'
            '4' -> data[4] != '0'
            else -> data[5] != '0'
        }

        private fun checkDigit(data: String): Char {
            val sum = data.reversed().mapIndexed { i, digit ->
                digit.digitToInt() * if (i % 2 == 0) 3 else 1
            }.sum()
            return ('0'.code + (10 - sum % 10) % 10).toChar()
        }
    }

    data object Code128 : BarcodeInput("Text or ID", "Use up to 80 printable ASCII characters (no accents or emoji).") {
        override fun validateNonBlank(value: String): PayloadValidation = when {
            value.length > 80 -> invalid("Use at most 80 characters.")
            value.any { it !in ' '..'~' } -> invalid("Use printable ASCII characters only.")
            else -> valid(value)
        }
    }

    // Use the standard alphabet, not extended shift sequences with varying reader support.
    data object BasicCode : BarcodeInput("Text or ID", "Use up to 80 uppercase letters, digits, spaces or - . $ / + %.") {
        override fun validateNonBlank(value: String): PayloadValidation = when {
            value.length > 80 -> invalid("Use at most 80 characters.")
            value.any { it !in 'A'..'Z' && it !in '0'..'9' && it !in " -.\$/+%" } ->
                invalid("Use uppercase A–Z, digits, spaces or - . $ / + % only.")
            else -> valid(value)
        }
    }

    data object Codabar : BarcodeInput("Code", "Use 2–40 digits or - $ : / . +. Start/end guards (A–D) are optional.") {
        override fun validateNonBlank(value: String): PayloadValidation {
            val start = value.firstOrNull() in listOf('A', 'B', 'C', 'D')
            val end = value.lastOrNull() in listOf('A', 'B', 'C', 'D')
            if (start != end || (start && value.length < 2)) return invalid("Use guards at both ends, or omit both.")
            val data = if (start) value.substring(1, value.length - 1) else value
            if (data.length !in 2..40) return invalid("Use 2–40 data characters, not counting guards.")
            if (data.any { it !in '0'..'9' && it !in "-\$:/.+" }) {
                return invalid("Use digits or - $ : / . + inside the guards.")
            }
            return valid(if (start) value else "A${value}A")
        }
    }

    // Restrict to lengths recognized by ZXing's default ITF reader, not the wider writer limit.
    data object Itf : BarcodeInput("Number", "Enter 6, 8, 10, 12 or 14 digits. No check digit is added.", numeric = true) {
        override fun validateNonBlank(value: String): PayloadValidation = when {
            value.any { it !in '0'..'9' } -> invalid("Use digits 0–9 only.")
            value.length !in setOf(6, 8, 10, 12, 14) -> invalid("Enter 6, 8, 10, 12 or 14 digits.")
            else -> valid(value)
        }
    }

    protected fun valid(value: String) = PayloadValidation.Valid(value)
    protected fun invalid(message: String) = PayloadValidation.Invalid(message)
}
