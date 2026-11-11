package app.qrstudio.core

import app.qrstudio.domain.*
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.EncodeHintType
import com.google.zxing.MultiFormatReader
import com.google.zxing.NotFoundException
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import com.google.zxing.qrcode.encoder.Encoder
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** The pure module grid of a QR symbol (no quiet zone). */
class QrMatrix(val size: Int, private val dark: BooleanArray, val version: Int) {
    fun isDark(x: Int, y: Int) = x in 0 until size && y in 0 until size && dark[y * size + x]
    fun darkCount() = dark.count { it }
    fun isFinder(x: Int, y: Int) = (x < 7 && y < 7) || (x >= size - 7 && y < 7) || (x < 7 && y >= size - 7)
}

class RenderedImage(val width: Int, val height: Int, val argb: IntArray)

object QrEngine {
    fun encode(payload: String, ec: EcLevel): Result<QrMatrix> = try {
        val level = when (ec) { EcLevel.L -> ErrorCorrectionLevel.L; EcLevel.M -> ErrorCorrectionLevel.M; EcLevel.Q -> ErrorCorrectionLevel.Q; EcLevel.H -> ErrorCorrectionLevel.H }
        val code = Encoder.encode(payload, level, mapOf(EncodeHintType.CHARACTER_SET to "UTF-8"))
        val m = code.matrix
        val n = m.width
        val bits = BooleanArray(n * n) { m.get(it % n, it / n).toInt() == 1 }
        Result.success(QrMatrix(n, bits, code.version.versionNumber))
    } catch (e: Exception) {
        Result.failure(IllegalArgumentException("Content is too long for a QR code at this error-correction level", e))
    }

    /** Number of logo modules (odd) for a given fraction, honouring the EC cap and keeping clear of finders. */
    fun logoModules(n: Int, ec: EcLevel, fraction: Double): Int {
        val f = min(fraction, ec.maxLogoFraction)
        if (f <= 0.0) return 0
        var lm = (f * n).roundToInt()
        if (lm % 2 == 0) lm -= 1
        lm = min(lm, n - 16)
        if (lm % 2 == 0) lm -= 1
        return max(lm, 0)
    }

    /** Fraction of data area hidden behind the logo plate. */
    fun obscuredFraction(n: Int, lm: Int) = if (n == 0) 0.0 else (lm * lm).toDouble() / (n * n)

    fun render(m: QrMatrix, style: QrStyle, logo: LogoBitmap?): RenderedImage {
        val q = style.quietZone.coerceIn(QrStyle.MIN_QUIET, QrStyle.MAX_QUIET)
        val total = m.size + 2 * q
        val cell = max(3, style.sizePx / total)
        val px = cell * total
        val out = IntArray(px * px) { style.background }
        val lm = if (logo != null && style.hasLogo) logoModules(m.size, style.ec, style.logoFraction) else 0
        val lo = (m.size - lm) / 2 // first plate module
        fun inPlate(x: Int, y: Int) = lm > 0 && x >= lo && x < lo + lm && y >= lo && y < lo + lm

        val c0 = style.foreground
        val c1 = style.gradientEnd
        fun colorAt(x: Int, y: Int): Int = if (c1 == null) c0 else lerp(c0, c1, ((x + y).toFloat() / (2f * (px - 1))).coerceIn(0f, 1f))

        fun blend(x: Int, y: Int, coverage: Float) {
            if (coverage <= 0f) return
            val idx = y * px + x
            out[idx] = if (coverage >= 0.999f) colorAt(x, y) else lerp(out[idx], colorAt(x, y), coverage)
        }
        // Generic shape painter: evaluates [inside] on a 3x3 supersample grid for anti-aliasing.
        fun paint(x0: Float, y0: Float, x1: Float, y1: Float, inside: (Float, Float) -> Boolean) {
            val ix0 = max(0, x0.toInt()); val iy0 = max(0, y0.toInt()); val ix1 = min(px - 1, ceil(x1).toInt()); val iy1 = min(px - 1, ceil(y1).toInt())
            for (y in iy0..iy1) for (x in ix0..ix1) {
                var hit = 0
                for (sy in 0 until 3) for (sx in 0 until 3) if (inside(x + (sx + 0.5f) / 3f, y + (sy + 0.5f) / 3f)) hit++
                blend(x, y, hit / 9f)
            }
        }

        // Data modules
        for (my in 0 until m.size) for (mx in 0 until m.size) {
            if (!m.isDark(mx, my) || m.isFinder(mx, my) || inPlate(mx, my)) continue
            val x0 = ((mx + q) * cell).toFloat(); val y0 = ((my + q) * cell).toFloat(); val c = cell.toFloat()
            when (style.dots) {
                DotStyle.SQUARE -> for (y in y0.toInt() until (y0 + c).toInt()) for (x in x0.toInt() until (x0 + c).toInt()) blend(x, y, 1f)
                DotStyle.ROUNDED -> { val r = c * 0.32f; paint(x0, y0, x0 + c, y0 + c) { x, y -> inRoundRect(x, y, x0, y0, x0 + c, y0 + c, r) } }
                DotStyle.CIRCLE -> { val cx = x0 + c / 2; val cy = y0 + c / 2; val r = c * 0.46f; paint(x0, y0, x0 + c, y0 + c) { x, y -> (x - cx) * (x - cx) + (y - cy) * (y - cy) <= r * r } }
            }
        }
        // Finder patterns ("eyes")
        val finders = listOf(0 to 0, m.size - 7 to 0, 0 to m.size - 7)
        for ((fx, fy) in finders) {
            val x0 = ((fx + q) * cell).toFloat(); val y0 = ((fy + q) * cell).toFloat(); val c = cell.toFloat()
            when (style.corners) {
                CornerStyle.SQUARE -> for (dy in 0 until 7) for (dx in 0 until 7) {
                    if (m.isDark(fx + dx, fy + dy)) for (y in ((fy + dy + q) * cell) until ((fy + dy + q + 1) * cell)) for (x in ((fx + dx + q) * cell) until ((fx + dx + q + 1) * cell)) blend(x, y, 1f)
                }
                CornerStyle.ROUNDED -> {
                    paint(x0, y0, x0 + 7 * c, y0 + 7 * c) { x, y ->
                        inRoundRect(x, y, x0, y0, x0 + 7 * c, y0 + 7 * c, 2f * c) && !inRoundRect(x, y, x0 + c, y0 + c, x0 + 6 * c, y0 + 6 * c, 1f * c) ||
                            inRoundRect(x, y, x0 + 2 * c, y0 + 2 * c, x0 + 5 * c, y0 + 5 * c, 0.9f * c)
                    }
                }
                CornerStyle.CIRCLE -> {
                    val cx = x0 + 3.5f * c; val cy = y0 + 3.5f * c
                    paint(x0, y0, x0 + 7 * c, y0 + 7 * c) { x, y ->
                        val d2 = (x - cx) * (x - cx) + (y - cy) * (y - cy)
                        (d2 <= (3.5f * c) * (3.5f * c) && d2 >= (2.5f * c) * (2.5f * c)) || d2 <= (1.5f * c) * (1.5f * c)
                    }
                }
            }
        }
        // Logo plate + logo
        if (lm > 0 && logo != null) {
            val plateX = (lo + q) * cell; val plateY = (lo + q) * cell; val plate = lm * cell
            for (y in plateY until plateY + plate) for (x in plateX until plateX + plate) out[y * px + x] = style.background
            val pad = cell / 2
            drawLogo(out, px, logo, plateX + pad, plateY + pad, plate - 2 * pad)
        }
        return RenderedImage(px, px, out)
    }

    private fun inRoundRect(x: Float, y: Float, x0: Float, y0: Float, x1: Float, y1: Float, r: Float): Boolean {
        if (x < x0 || x > x1 || y < y0 || y > y1) return false
        val rr = min(r, min((x1 - x0), (y1 - y0)) / 2f)
        val cx = if (x < x0 + rr) x0 + rr else if (x > x1 - rr) x1 - rr else x
        val cy = if (y < y0 + rr) y0 + rr else if (y > y1 - rr) y1 - rr else y
        return (x - cx) * (x - cx) + (y - cy) * (y - cy) <= rr * rr
    }

    private fun drawLogo(out: IntArray, px: Int, logo: LogoBitmap, bx: Int, by: Int, box: Int) {
        if (box <= 0) return
        val scale = min(box.toFloat() / logo.width, box.toFloat() / logo.height)
        val w = max(1, (logo.width * scale).toInt()); val h = max(1, (logo.height * scale).toInt())
        val ox = bx + (box - w) / 2; val oy = by + (box - h) / 2
        for (y in 0 until h) for (x in 0 until w) {
            val sx = min(logo.width - 1, (x / scale).toInt()); val sy = min(logo.height - 1, (y / scale).toInt())
            val s = logo.argb[sy * logo.width + sx]
            val a = (s ushr 24) / 255f
            if (a <= 0f) continue
            val idx = (oy + y) * px + (ox + x)
            out[idx] = lerp(out[idx], s or (0xFF shl 24), a)
        }
    }

    fun lerp(a: Int, b: Int, t: Float): Int {
        fun ch(shift: Int) = (((a ushr shift) and 0xFF) + ((((b ushr shift) and 0xFF) - ((a ushr shift) and 0xFF)) * t)).roundToInt().coerceIn(0, 255)
        return (0xFF shl 24) or (ch(16) shl 16) or (ch(8) shl 8) or ch(0)
    }

    // ---------- Contrast / design warnings ----------
    fun luminance(c: Int): Double {
        fun lin(v: Int): Double { val s = v / 255.0; return if (s <= 0.03928) s / 12.92 else Math.pow((s + 0.055) / 1.055, 2.4) }
        return 0.2126 * lin((c shr 16) and 0xFF) + 0.7152 * lin((c shr 8) and 0xFF) + 0.0722 * lin(c and 0xFF)
    }
    fun contrast(a: Int, b: Int): Double { val la = luminance(a); val lb = luminance(b); return (max(la, lb) + 0.05) / (min(la, lb) + 0.05) }

    /** Human-readable design problems. Empty = nothing suspicious. */
    fun designWarnings(style: QrStyle, matrixSize: Int?): List<String> {
        val w = mutableListOf<String>()
        val fgs = listOfNotNull(style.foreground, style.gradientEnd)
        val worst = fgs.minOf { contrast(it, style.background) }
        if (worst < 3.0) w += "Low contrast (%.1f:1). Many scanners need at least 3:1.".format(worst)
        if (fgs.all { luminance(it) > luminance(style.background) }) w += "Light code on a dark background is inverted; some scanners cannot read it."
        if (style.dots == DotStyle.CIRCLE && style.ec == EcLevel.L) w += "Dot style with low error correction is harder to scan."
        if (style.hasLogo) {
            if (style.ec == EcLevel.L) w += "A logo needs error correction of Medium or higher."
            else if (style.logoFraction > style.ec.maxLogoFraction) w += "Logo is larger than is safe for ${style.ec.label}; it will be reduced."
            if (matrixSize != null && matrixSize < 25) w += "This code is small; a logo may hide too much data. Shorten nothing, or use High error correction."
        }
        return w
    }

    // ---------- Decode verification ----------
    /** Decodes an ARGB image with ZXing (tries inverted too). Returns the payload or null. */
    fun decode(img: RenderedImage): String? = decode(img.width, img.height, img.argb)
    fun decode(w: Int, h: Int, argb: IntArray): String? {
        val hints = mapOf(DecodeHintType.TRY_HARDER to true, DecodeHintType.ALSO_INVERTED to true, DecodeHintType.CHARACTER_SET to "UTF-8")
        val reader = MultiFormatReader()
        return try { reader.decode(BinaryBitmap(HybridBinarizer(RGBLuminanceSource(w, h, argb))), hints).text } catch (e: NotFoundException) { null } catch (e: Exception) { null }
        finally { reader.reset() }
    }

    sealed interface Verification {
        data class Ok(val payload: String) : Verification
        data class Mismatch(val decoded: String) : Verification
        data object Unreadable : Verification
    }
    fun verify(img: RenderedImage, expected: String): Verification {
        val d = decode(img) ?: return Verification.Unreadable
        return if (d == expected) Verification.Ok(d) else Verification.Mismatch(d)
    }
}

/** 1-D barcode generation via ZXing, rendered to ARGB bars (human-readable text is added by the Android layer). */
object BarcodeEngine {
    private fun fmt(s: BarcodeSymbology) = when (s) {
        BarcodeSymbology.CODE_128 -> BarcodeFormat.CODE_128; BarcodeSymbology.CODE_39 -> BarcodeFormat.CODE_39
        BarcodeSymbology.EAN_13 -> BarcodeFormat.EAN_13; BarcodeSymbology.EAN_8 -> BarcodeFormat.EAN_8
        BarcodeSymbology.UPC_A -> BarcodeFormat.UPC_A; BarcodeSymbology.UPC_E -> BarcodeFormat.UPC_E; BarcodeSymbology.ITF -> BarcodeFormat.ITF
    }

    /** Bars only: integer-scaled so every module is a whole number of pixels. */
    fun render(sym: BarcodeSymbology, content: String, targetWidth: Int, barHeight: Int, fg: Int = 0xFF000000.toInt(), bg: Int = 0xFFFFFFFF.toInt()): Result<RenderedImage> = try {
        val base = com.google.zxing.MultiFormatWriter().encode(content, fmt(sym), 1, 1)
        // ZXing's own margin is asymmetric for some symbologies (UPC-E gets 4/5 modules, readers need 6+), so add a clear quiet zone.
        val pad = 8
        val modules = base.width + 2 * pad
        val scale = max(1, targetWidth / modules)
        val w = modules * scale
        val bars = IntArray(w * barHeight)
        for (y in 0 until barHeight) for (x in 0 until w) { val mx = x / scale - pad; bars[y * w + x] = if (mx in 0 until base.width && base.get(mx, 0)) fg else bg }
        Result.success(RenderedImage(w, barHeight, bars))
    } catch (e: Exception) { Result.failure(e) }

    fun decode(img: RenderedImage): Pair<BarcodeFormat, String>? {
        val hints = mapOf(DecodeHintType.TRY_HARDER to true, DecodeHintType.POSSIBLE_FORMATS to listOf(
            BarcodeFormat.CODE_128, BarcodeFormat.CODE_39, BarcodeFormat.EAN_13, BarcodeFormat.EAN_8, BarcodeFormat.UPC_A, BarcodeFormat.UPC_E, BarcodeFormat.ITF))
        val reader = MultiFormatReader()
        return try { val r = reader.decode(BinaryBitmap(HybridBinarizer(RGBLuminanceSource(img.width, img.height, img.argb))), hints); r.barcodeFormat to r.text } catch (e: Exception) { null } finally { reader.reset() }
    }
}
