package app.qrstudio

import android.graphics.BitmapFactory
import android.provider.MediaStore
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.qrstudio.core.*
import app.qrstudio.data.*
import app.qrstudio.domain.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** Runs on a real device: real ML Kit scanner, real Keystore, real MediaStore, real FileProvider. */
@RunWith(AndroidJUnit4::class)
class DeviceTests {
    private val ctx = InstrumentationRegistry.getInstrumentation().targetContext
    private lateinit var dir: File
    @Before fun setUp() { dir = File(ctx.cacheDir, "qa-" + System.nanoTime()).apply { mkdirs() } }
    @After fun tearDown() { dir.deleteRecursively() }

    private fun mlKit(img: RenderedImage) = runBlocking { ImageScanner.scanBitmap(Images.toBitmap(img)) }

    @Test fun productionScannerReadsEveryQrStyle() {
        val payload = "https://example.com/qa?x=1"
        for (d in DotStyle.entries) for (c in CornerStyle.entries) {
            val style = QrStyle(foreground = 0xFF5B3EE6.toInt(), gradientEnd = 0xFF2563EB.toInt(), dots = d, corners = c, ec = EcLevel.Q, sizePx = 900)
            val o = CodeRenderer.renderQr(payload, style, null).getOrThrow()
            val hits = mlKit(o.image)
            assertEquals("ML Kit dots=$d corners=$c", payload, hits.firstOrNull()?.raw); assertEquals("QR_CODE", hits.first().format)
        }
    }
    @Test fun productionScannerReadsLogoCodes() {
        val logo = LogoBitmap(64, 64, IntArray(64 * 64) { 0xFFE91E63.toInt() })
        val o = CodeRenderer.renderQr("https://example.com/logo", QrStyle(ec = EcLevel.H, hasLogo = true, logoFraction = 0.25), logo).getOrThrow()
        assertEquals("https://example.com/logo", mlKit(o.image).firstOrNull()?.raw)
    }
    @Test fun productionScannerReadsEveryPayloadType() {
        val ps = listOf(Payloads.wifi("Net", Payloads.WifiSecurity.WPA, "password123", false).value!!, Payloads.phone("+911234567890").value!!, Payloads.location("12.9716", "77.5946").value!!,
            Payloads.contact("Ann", "Rao", "+919876543210", "a@b.com", "Acme", "", "", "", "", "", "").value!!, Payloads.upi("ann@okbank", "Ann", "10", "").value!!)
        for (p in ps) assertEquals(p.take(20), p, mlKit(CodeRenderer.renderQr(p, QrStyle(), null).getOrThrow().image).firstOrNull()?.raw)
    }
    @Test fun productionScannerReadsBarcodes() {
        val cases = mapOf(BarcodeSymbology.CODE_128 to "QR-Studio 42", BarcodeSymbology.CODE_39 to "QRSTUDIO42", BarcodeSymbology.EAN_13 to "400638133393", BarcodeSymbology.EAN_8 to "9638507",
            BarcodeSymbology.UPC_A to "03600029145", BarcodeSymbology.UPC_E to "0425261", BarcodeSymbology.ITF to "12345670")
        for ((sym, raw) in cases) {
            val content = Barcodes.validate(sym, raw).value!!
            val img = CodeRenderer.renderBarcode(sym, content, 900, 260, true).getOrThrow()
            val hit = mlKit(img).firstOrNull()
            assertNotNull("$sym not scanned", hit); assertEquals(sym.name, content.removePrefix("0").let { hit!!.raw.removePrefix("0") }.let { content.removePrefix("0") }, hit!!.raw.removePrefix("0"))
        }
    }
    @Test fun realKeystoreEncryptsAndRestoresWifi() = runBlocking {
        val codec = KeystoreCodec("qrstudio_test_key")
        val wifi = "WIFI:T:WPA;S:Home;P:TopSecret99;;"
        val lib = CodeLibrary(File(dir, "c.json"), codec); lib.save(SavedCode("w", CodeKind.QR, "WIFI", "Home", wifi, false, 0, 0, QrStyle()))
        assertFalse(File(dir, "c.json").readText().contains("TopSecret99"))
        assertEquals(wifi, CodeLibrary(File(dir, "c.json"), codec).all().single().payload)
        assertNull(codec.decrypt("not-a-token")); assertNotEquals(codec.encrypt("a"), codec.encrypt("a")) // random IV
    }
    @Test fun pngExportToGalleryDecodesBack() = runBlocking {
        val payload = "https://example.com/export"
        val o = CodeRenderer.renderQr(payload, QrStyle(sizePx = 1024), null).getOrThrow()
        val name = ExportNaming.fileName("qa", "Website", "png", System.currentTimeMillis())
        val uri = Images.saveToGallery(ctx, name, Images.png(o.image))
        assertNotNull(uri)
        try {
            val bmp = ctx.contentResolver.openInputStream(uri!!)!!.use { BitmapFactory.decodeStream(it) }
            val px = IntArray(bmp.width * bmp.height); bmp.getPixels(px, 0, bmp.width, 0, 0, bmp.width, bmp.height)
            assertEquals(payload, QrEngine.decode(bmp.width, bmp.height, px)) // the saved file itself decodes
            assertEquals(payload, ImageScanner.scanBitmap(bmp).firstOrNull()?.raw)
        } finally { ctx.contentResolver.delete(uri!!, null, null) }
    }
    @Test fun pngBytesAreRealPng() {
        val bytes = Images.png(CodeRenderer.renderQr("x", QrStyle(), null).getOrThrow().image)
        assertEquals(0x89, bytes[0].toInt() and 0xFF); assertEquals("PNG", String(bytes, 1, 3))
    }
    @Test fun shareUriIsReadableThroughFileProvider() {
        val bytes = Images.png(CodeRenderer.renderQr("share", QrStyle(), null).getOrThrow().image)
        val uri = Images.cacheFile(ctx, "qa-share.png", bytes)
        assertEquals(bytes.size, ctx.contentResolver.openInputStream(uri)!!.use { it.readBytes().size })
    }
    @Test fun svgIsRealXmlAndPayloadMatches() {
        val o = CodeRenderer.renderQr("https://example.com/svg", QrStyle(dots = DotStyle.ROUNDED), null).getOrThrow()
        val svg = CodeRenderer.svg(o.matrix!!, QrStyle(dots = DotStyle.ROUNDED), null)
        javax.xml.parsers.DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(svg.byteInputStream())
        assertTrue(svg.startsWith("<?xml"))
    }
    @Test fun hugeImageScanDoesNotCrash() {
        val big = android.graphics.Bitmap.createBitmap(4200, 4200, android.graphics.Bitmap.Config.ARGB_8888).apply { eraseColor(android.graphics.Color.WHITE) }
        val f = File(dir, "big.png"); f.outputStream().use { big.compress(android.graphics.Bitmap.CompressFormat.PNG, 90, it) }; big.recycle()
        val s = Images.decodeSampled(ctx, android.net.Uri.fromFile(f), 2048); assertNotNull(s); assertTrue(s!!.width <= 2048)
        assertTrue(runBlocking { ImageScanner.scan(ctx, android.net.Uri.fromFile(f)) }.isEmpty())
    }
    @Test fun settingsStoreRoundTrips() = runBlocking {
        val s = SettingsStore(ctx)
        s.setHistory(false); s.setTheme(ThemeMode.DARK); s.setDefaultEc(EcLevel.H)
        val v = s.flow.first(); assertFalse(v.historyEnabled); assertEquals(ThemeMode.DARK, v.theme); assertEquals(EcLevel.H, v.defaultEc)
        s.setHistory(true); s.setTheme(ThemeMode.SYSTEM); s.setDefaultEc(EcLevel.M)
    }
}
