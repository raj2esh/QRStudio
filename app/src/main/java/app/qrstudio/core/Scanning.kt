package app.qrstudio.core

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import androidx.camera.core.ExperimentalGetImage
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import app.qrstudio.data.Images
import com.google.mlkit.vision.barcode.BarcodeScannerOptions
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.common.InputImage
import kotlinx.coroutines.suspendCancellableCoroutine
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.resume

data class ScanHit(val raw: String, val format: String)

object ScanFormats {
    fun name(f: Int) = when (f) {
        Barcode.FORMAT_QR_CODE -> "QR_CODE"; Barcode.FORMAT_CODE_128 -> "CODE_128"; Barcode.FORMAT_CODE_39 -> "CODE_39"; Barcode.FORMAT_CODE_93 -> "CODE_93"
        Barcode.FORMAT_CODABAR -> "CODABAR"; Barcode.FORMAT_EAN_13 -> "EAN_13"; Barcode.FORMAT_EAN_8 -> "EAN_8"; Barcode.FORMAT_ITF -> "ITF"
        Barcode.FORMAT_UPC_A -> "UPC_A"; Barcode.FORMAT_UPC_E -> "UPC_E"; Barcode.FORMAT_DATA_MATRIX -> "DATA_MATRIX"; Barcode.FORMAT_PDF417 -> "PDF_417"
        Barcode.FORMAT_AZTEC -> "AZTEC"; else -> "UNKNOWN"
    }
    fun pretty(n: String) = n.replace('_', ' ').lowercase().replaceFirstChar { it.uppercase() }.replace("Qr code", "QR code").replace("Upc ", "UPC-").replace("Ean ", "EAN-")
}

private val options = BarcodeScannerOptions.Builder().setBarcodeFormats(Barcode.FORMAT_ALL_FORMATS).build()

private fun Barcode.toHit(): ScanHit? { val v = rawValue ?: displayValue ?: return null; return if (v.isEmpty()) null else ScanHit(v, ScanFormats.name(format)) }

/** CameraX analyzer: ML Kit bundled model, fully on device. [paused] stops processing while a result is shown. */
class BarcodeAnalyzer(private val paused: AtomicBoolean, private val onHit: (ScanHit) -> Unit) : ImageAnalysis.Analyzer {
    private val scanner = BarcodeScanning.getClient(options)
    private val busy = AtomicBoolean(false)
    @androidx.annotation.OptIn(ExperimentalGetImage::class)
    override fun analyze(proxy: ImageProxy) {
        val media = proxy.image
        if (paused.get() || media == null || !busy.compareAndSet(false, true)) { proxy.close(); return }
        val input = InputImage.fromMediaImage(media, proxy.imageInfo.rotationDegrees)
        scanner.process(input)
            .addOnSuccessListener { list -> list.firstNotNullOfOrNull { it.toHit() }?.let { if (!paused.get()) onHit(it) } }
            .addOnCompleteListener { busy.set(false); proxy.close() }
    }
    fun close() = scanner.close()
}

object ImageScanner {
    /** Scans a picked image. ML Kit first, ZXing as a second opinion when ML Kit finds nothing. */
    suspend fun scan(context: Context, uri: Uri): List<ScanHit> {
        val bmp = Images.decodeSampled(context, uri, 2048) ?: return emptyList()
        val hits = scanBitmap(bmp)
        if (hits.isNotEmpty()) return hits
        val px = IntArray(bmp.width * bmp.height); bmp.getPixels(px, 0, bmp.width, 0, 0, bmp.width, bmp.height)
        val z = QrEngine.decode(bmp.width, bmp.height, px)
        return if (z != null) listOf(ScanHit(z, "QR_CODE")) else emptyList()
    }

    suspend fun scanBitmap(bmp: Bitmap): List<ScanHit> = suspendCancellableCoroutine { cont ->
        val client = BarcodeScanning.getClient(options)
        client.process(InputImage.fromBitmap(bmp, 0))
            .addOnSuccessListener { l -> client.close(); if (cont.isActive) cont.resume(l.mapNotNull { it.toHit() }.distinct()) }
            .addOnFailureListener { client.close(); if (cont.isActive) cont.resume(emptyList()) }
        cont.invokeOnCancellation { client.close() }
    }
}
