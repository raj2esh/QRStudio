package app.qrstudio.data

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.core.content.FileProvider
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import app.qrstudio.core.BarcodeEngine
import app.qrstudio.core.QrEngine
import app.qrstudio.core.QrMatrix
import app.qrstudio.core.QrSvg
import app.qrstudio.core.RenderedImage
import app.qrstudio.domain.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** AES-256-GCM with a non-exportable Android Keystore key. */
class KeystoreCodec(private val alias: String = "qrstudio_secret_v1") : SecretCodec {
    private fun key(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(alias, null) as? SecretKey)?.let { return it }
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        gen.init(KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).setKeySize(256).build())
        return gen.generateKey()
    }
    override fun encrypt(plain: String): String {
        val c = Cipher.getInstance("AES/GCM/NoPadding"); c.init(Cipher.ENCRYPT_MODE, key())
        return Base64.encodeToString(c.iv + c.doFinal(plain.toByteArray(Charsets.UTF_8)), Base64.NO_WRAP)
    }
    override fun decrypt(token: String): String? = try {
        val all = Base64.decode(token, Base64.NO_WRAP)
        val c = Cipher.getInstance("AES/GCM/NoPadding"); c.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, all, 0, 12))
        String(c.doFinal(all, 12, all.size - 12), Charsets.UTF_8)
    } catch (e: Exception) { null }
}

enum class ThemeMode { SYSTEM, LIGHT, DARK }
data class AppSettings(val theme: ThemeMode = ThemeMode.SYSTEM, val historyEnabled: Boolean = true, val onboardingDone: Boolean = false, val vibrate: Boolean = true, val defaultEc: EcLevel = EcLevel.M)

private val Context.dataStore by preferencesDataStore("qrstudio_settings")

class SettingsStore(private val context: Context) {
    private val kTheme = stringPreferencesKey("theme"); private val kHist = booleanPreferencesKey("history")
    private val kOnb = booleanPreferencesKey("onboarding"); private val kVib = booleanPreferencesKey("vibrate"); private val kEc = stringPreferencesKey("ec")
    val flow: Flow<AppSettings> = context.dataStore.data.map { p ->
        AppSettings(runCatching { ThemeMode.valueOf(p[kTheme] ?: "SYSTEM") }.getOrDefault(ThemeMode.SYSTEM), p[kHist] ?: true, p[kOnb] ?: false, p[kVib] ?: true,
            runCatching { EcLevel.valueOf(p[kEc] ?: "M") }.getOrDefault(EcLevel.M))
    }
    suspend fun setTheme(t: ThemeMode) { context.dataStore.edit { it[kTheme] = t.name } }
    suspend fun setHistory(b: Boolean) { context.dataStore.edit { it[kHist] = b } }
    suspend fun setOnboardingDone() { context.dataStore.edit { it[kOnb] = true } }
    suspend fun setVibrate(b: Boolean) { context.dataStore.edit { it[kVib] = b } }
    suspend fun setDefaultEc(e: EcLevel) { context.dataStore.edit { it[kEc] = e.name } }
}

/** Bitmap helpers, export and sharing. All blocking work runs on Dispatchers.Default / IO. */
object Images {
    fun toBitmap(img: RenderedImage): Bitmap = Bitmap.createBitmap(img.argb, img.width, img.height, Bitmap.Config.ARGB_8888)

    fun png(img: RenderedImage): ByteArray = ByteArrayOutputStream().also { toBitmap(img).compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()

    /** Decodes a (possibly huge) image from [uri] sampled down to at most [maxSide] px. */
    fun decodeSampled(context: Context, uri: Uri, maxSide: Int = 2048): Bitmap? = try {
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
        var sample = 1
        while (opts.outWidth / sample > maxSide || opts.outHeight / sample > maxSide) sample *= 2
        val o2 = BitmapFactory.Options().apply { inSampleSize = sample }
        context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, o2) }
    } catch (e: Exception) { null } catch (e: OutOfMemoryError) { null }

    fun logoFromUri(context: Context, uri: Uri): LogoBitmap? {
        val b = decodeSampled(context, uri, 512) ?: return null
        val scale = minOf(1f, 256f / maxOf(b.width, b.height))
        val s = if (scale < 1f) Bitmap.createScaledBitmap(b, (b.width * scale).toInt().coerceAtLeast(1), (b.height * scale).toInt().coerceAtLeast(1), true) else b
        val px = IntArray(s.width * s.height); s.getPixels(px, 0, s.width, 0, 0, s.width, s.height)
        return LogoBitmap(s.width, s.height, px)
    }
    fun logoPngBase64(logo: LogoBitmap): String {
        val bmp = Bitmap.createBitmap(logo.argb, logo.width, logo.height, Bitmap.Config.ARGB_8888)
        val bos = ByteArrayOutputStream(); bmp.compress(Bitmap.CompressFormat.PNG, 100, bos)
        return Base64.encodeToString(bos.toByteArray(), Base64.NO_WRAP)
    }

    /** Barcode image: bars plus optional human-readable text beneath, on the background colour. */
    fun barcodeImage(bars: RenderedImage, text: String?): RenderedImage {
        if (text == null) return bars
        val textH = (bars.height * 0.28f).toInt().coerceIn(24, 120)
        val h = bars.height + textH
        val bmp = Bitmap.createBitmap(bars.width, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp); c.drawColor(Color.WHITE)
        c.drawBitmap(toBitmap(bars), 0f, 0f, null)
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK; typeface = Typeface.MONOSPACE; textAlign = Paint.Align.CENTER; textSize = textH * 0.7f }
        while (p.measureText(text) > bars.width * 0.94f && p.textSize > 8f) p.textSize -= 1f
        c.drawText(text, bars.width / 2f, bars.height + textH * 0.75f, p)
        val px = IntArray(bars.width * h); bmp.getPixels(px, 0, bars.width, 0, 0, bars.width, h)
        return RenderedImage(bars.width, h, px)
    }

    // ---- sharing / saving ----
    fun cacheFile(context: Context, name: String, bytes: ByteArray): Uri {
        val dir = File(context.cacheDir, "shared").apply { mkdirs() }
        dir.listFiles()?.filter { System.currentTimeMillis() - it.lastModified() > 3_600_000 }?.forEach { it.delete() }
        val f = File(dir, name); f.writeBytes(bytes)
        return FileProvider.getUriForFile(context, "${context.packageName}.files", f)
    }
    fun shareIntent(context: Context, name: String, bytes: ByteArray, mime: String): Intent {
        val uri = cacheFile(context, name, bytes)
        return Intent.createChooser(Intent(Intent.ACTION_SEND).apply { type = mime; putExtra(Intent.EXTRA_STREAM, uri); addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION) }, "Share")
    }
    fun shareText(text: String): Intent = Intent.createChooser(Intent(Intent.ACTION_SEND).apply { type = "text/plain"; putExtra(Intent.EXTRA_TEXT, text) }, "Share")

    /** Saves a PNG into Pictures/QR Studio. Needs no permission on Android 10+. Returns null on API < 29 (caller should use the document picker). */
    suspend fun saveToGallery(context: Context, name: String, png: ByteArray): Uri? = withContext(Dispatchers.IO) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return@withContext null
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, name); put(MediaStore.Images.Media.MIME_TYPE, "image/png")
            put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/QR Studio"); put(MediaStore.Images.Media.IS_PENDING, 1)
        }
        val r = context.contentResolver
        val uri = r.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: return@withContext null
        try {
            r.openOutputStream(uri)?.use { it.write(png) } ?: throw java.io.IOException("no stream")
            r.update(uri, ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }, null, null); uri
        } catch (e: Exception) { r.delete(uri, null, null); null }
    }
    suspend fun writeTo(context: Context, uri: Uri, bytes: ByteArray): Boolean = withContext(Dispatchers.IO) {
        try { context.contentResolver.openOutputStream(uri, "wt")?.use { it.write(bytes) } != null } catch (e: Exception) { false }
    }
}

/** Builds final files for a code (QR or barcode) from its saved spec. */
object CodeRenderer {
    data class Output(val image: RenderedImage, val verification: QrEngine.Verification?, val payload: String, val matrix: QrMatrix?)

    fun renderQr(payload: String, style: QrStyle, logo: LogoBitmap?): Result<Output> {
        val effective = if (style.hasLogo && logo != null && style.ec == EcLevel.L) style.copy(ec = EcLevel.M) else style
        val m = QrEngine.encode(payload, effective.ec).getOrElse { return Result.failure(it) }
        val img = QrEngine.render(m, effective, logo)
        return Result.success(Output(img, QrEngine.verify(img, payload), payload, m))
    }

    fun renderBarcode(sym: BarcodeSymbology, content: String, width: Int, height: Int, showText: Boolean): Result<RenderedImage> =
        BarcodeEngine.render(sym, content, width, height).map { Images.barcodeImage(it, if (showText) content else null) }

    fun svg(m: QrMatrix, style: QrStyle, logo: LogoBitmap?): String = QrSvg.build(m, style, logo?.let { Images.logoPngBase64(it) })
}

/** Logo images for saved codes live as PNG files next to the manifest. A missing file simply means "no logo". */
class LogoStore(private val dir: File) {
    suspend fun save(id: String, logo: LogoBitmap) = withContext(Dispatchers.IO) {
        dir.mkdirs()
        val bmp = Bitmap.createBitmap(logo.argb, logo.width, logo.height, Bitmap.Config.ARGB_8888)
        File(dir, "$id.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
    suspend fun load(id: String): LogoBitmap? = withContext(Dispatchers.IO) {
        val f = File(dir, "$id.png"); if (!f.exists()) return@withContext null
        val b = BitmapFactory.decodeFile(f.path) ?: return@withContext null
        val px = IntArray(b.width * b.height); b.getPixels(px, 0, b.width, 0, 0, b.width, b.height); LogoBitmap(b.width, b.height, px)
    }
    suspend fun delete(id: String) = withContext(Dispatchers.IO) { File(dir, "$id.png").delete(); Unit }
}
