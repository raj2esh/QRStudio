package app.qrstudio.domain

/** One-dimensional barcode symbologies QR Studio can generate. */
enum class BarcodeSymbology(val label: String, val hint: String) {
    CODE_128("Code 128", "Printable ASCII, 1–80 characters"),
    CODE_39("Code 39", "A–Z, 0–9, space and - . $ / + %, up to 80 characters"),
    EAN_13("EAN-13", "12 digits (check digit added) or 13 digits"),
    EAN_8("EAN-8", "7 digits (check digit added) or 8 digits"),
    UPC_A("UPC-A", "11 digits (check digit added) or 12 digits"),
    UPC_E("UPC-E", "7 digits starting with 0 or 1 (check digit added) or 8 digits"),
    ITF("ITF (Interleaved 2 of 5)", "An even number of digits, up to 80")
}

object Barcodes {
    /** GS1 mod-10 check digit for [body] (the digits WITHOUT the check digit). */
    fun checkDigit(body: String): Int {
        var sum = 0
        for ((i, c) in body.reversed().withIndex()) sum += (c - '0') * if (i % 2 == 0) 3 else 1
        return (10 - sum % 10) % 10
    }

    /** Expands 6 UPC-E digits (without number system / check) plus number system into the 11-digit UPC-A body. */
    fun upcEToUpcABody(numberSystem: Char, d: String): String {
        require(d.length == 6)
        val last = d[5]
        val mid = when (last) {
            '0', '1', '2' -> "${d.substring(0, 2)}${last}0000${d.substring(2, 5)}"
            '3' -> "${d.substring(0, 3)}00000${d.substring(3, 5)}"
            '4' -> "${d.substring(0, 4)}00000${d[4]}"
            else -> "${d.substring(0, 5)}0000$last"
        }
        return "$numberSystem$mid"
    }

    /**
     * Validates [raw] for [sym] and returns the exact content to encode (check digit appended when
     * the user supplied the body only). Wrong check digits are rejected, never silently fixed.
     */
    fun validate(sym: BarcodeSymbology, raw: String): Validated<String> {
        val f = "value"
        fun digitsOnly() = raw.isNotEmpty() && raw.all { it in '0'..'9' }
        fun fixedDigits(bodyLen: Int): Validated<String> {
            if (!digitsOnly()) return Validated.fail(f, "${sym.label} accepts digits only")
            return when (raw.length) {
                bodyLen -> Validated.ok(raw + checkDigit(raw))
                bodyLen + 1 -> {
                    val expected = checkDigit(raw.dropLast(1))
                    if (raw.last() - '0' != expected) Validated.fail(f, "Check digit is wrong: it should be $expected") else Validated.ok(raw)
                }
                else -> Validated.fail(f, "${sym.label} needs $bodyLen digits (or ${bodyLen + 1} with a check digit); you entered ${raw.length}")
            }
        }
        return when (sym) {
            BarcodeSymbology.EAN_13 -> fixedDigits(12)
            BarcodeSymbology.EAN_8 -> fixedDigits(7)
            BarcodeSymbology.UPC_A -> fixedDigits(11)
            BarcodeSymbology.UPC_E -> {
                if (!digitsOnly()) return Validated.fail(f, "UPC-E accepts digits only")
                if (raw.length != 7 && raw.length != 8) return Validated.fail(f, "UPC-E needs 7 digits (or 8 with a check digit); you entered ${raw.length}")
                if (raw[0] != '0' && raw[0] != '1') return Validated.fail(f, "UPC-E must start with 0 or 1")
                val check = checkDigit(upcEToUpcABody(raw[0], raw.substring(1, 7)))
                if (raw.length == 7) Validated.ok(raw + check)
                else if (raw[7] - '0' != check) Validated.fail(f, "Check digit is wrong: it should be $check") else Validated.ok(raw)
            }
            BarcodeSymbology.ITF -> {
                if (!digitsOnly()) return Validated.fail(f, "ITF accepts digits only")
                if (raw.length % 2 != 0) return Validated.fail(f, "ITF needs an even number of digits")
                if (raw.length > 80) return Validated.fail(f, "ITF supports at most 80 digits")
                Validated.ok(raw)
            }
            BarcodeSymbology.CODE_39 -> {
                if (raw.isEmpty()) return Validated.fail(f, "Enter a value")
                val up = raw.uppercase()
                val bad = up.firstOrNull { it !in CODE39 }
                if (bad != null) return Validated.fail(f, "Code 39 cannot encode '$bad'")
                if (up.length > 80) return Validated.fail(f, "Code 39 supports at most 80 characters")
                Validated.ok(up)
            }
            BarcodeSymbology.CODE_128 -> {
                if (raw.isEmpty()) return Validated.fail(f, "Enter a value")
                val bad = raw.firstOrNull { it.code !in 32..126 }
                if (bad != null) return Validated.fail(f, "Code 128 here supports printable ASCII only")
                if (raw.length > 80) return Validated.fail(f, "Code 128 supports at most 80 characters")
                Validated.ok(raw)
            }
        }
    }

    private const val CODE39 = "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZ-. \$/+%"
}
