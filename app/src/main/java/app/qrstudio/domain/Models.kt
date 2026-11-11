package app.qrstudio.domain

enum class EcLevel(val label: String, val recovery: Double, val maxLogoFraction: Double) {
    L("Low (7%)", 0.07, 0.0), M("Medium (15%)", 0.15, 0.18), Q("Quartile (25%)", 0.25, 0.22), H("High (30%)", 0.30, 0.28)
}
enum class DotStyle(val label: String) { SQUARE("Square"), ROUNDED("Rounded"), CIRCLE("Dots") }
enum class CornerStyle(val label: String) { SQUARE("Square"), ROUNDED("Rounded"), CIRCLE("Circle") }

/** Logo pixels (ARGB, row-major). Kept out of [QrStyle] equality because arrays are large. */
class LogoBitmap(val width: Int, val height: Int, val argb: IntArray)

data class QrStyle(
    val foreground: Int = 0xFF0B1026.toInt(),
    val background: Int = 0xFFFFFFFF.toInt(),
    /** Optional second colour: diagonal gradient from [foreground] to this. */
    val gradientEnd: Int? = null,
    val dots: DotStyle = DotStyle.SQUARE,
    val corners: CornerStyle = CornerStyle.SQUARE,
    val ec: EcLevel = EcLevel.M,
    val quietZone: Int = 4,
    val sizePx: Int = 1024,
    val hasLogo: Boolean = false,
    val logoFraction: Double = 0.2
) {
    companion object {
        const val MIN_QUIET = 4
        const val MAX_QUIET = 10
        val SIZES = listOf(512, 768, 1024, 1536, 2048)
    }
}

/** A designed code or barcode persisted in My Codes. */
enum class CodeKind { QR, BARCODE }

data class SavedCode(
    val id: String,
    val kind: CodeKind,
    /** CodeType.name for QR, BarcodeSymbology.name for barcodes. */
    val subtype: String,
    val name: String,
    /** Exact content encoded. For Wi-Fi this is the secret-bearing string; it is encrypted at rest. */
    val payload: String,
    val favorite: Boolean = false,
    val createdAt: Long,
    val updatedAt: Long,
    val style: QrStyle = QrStyle(),
    /** Barcode only. */
    val showText: Boolean = true,
    val barcodeWidth: Int = 600,
    val barcodeHeight: Int = 200,
    /** True when the stored payload could not be decrypted (e.g. the Keystore key was reset). */
    val unreadable: Boolean = false
)

data class ScanRecord(
    val id: String,
    val payload: String,
    val format: String,
    val timestamp: Long,
    val unreadable: Boolean = false
)
