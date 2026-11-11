package app.qrstudio.data

import app.qrstudio.domain.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.Locale
import java.util.UUID

/** Encrypts secret payload text at rest. Production impl uses the Android Keystore. */
interface SecretCodec {
    fun encrypt(plain: String): String
    /** Returns null when the value cannot be decrypted (e.g. the key was reset). */
    fun decrypt(token: String): String?
}

object Sensitive {
    fun isSensitive(payload: String) = payload.trim().startsWith("WIFI:", ignoreCase = true)
}

/** Writes [text] atomically (temp file + rename) so a crash never leaves a half-written manifest. */
internal fun atomicWrite(file: File, text: String) {
    file.parentFile?.mkdirs()
    val tmp = File(file.parentFile, file.name + ".tmp")
    tmp.writeText(text, Charsets.UTF_8)
    if (!tmp.renameTo(file)) { file.delete(); if (!tmp.renameTo(file)) throw java.io.IOException("Could not replace ${file.name}") }
}

data class LoadReport(val skippedEntries: Int = 0, val resetCorruptFile: Boolean = false)

/** "My Codes": one JSON manifest, no database. Image output is regenerated from payload + style, so there are no image files to go missing. */
class CodeLibrary(private val file: File, private val codec: SecretCodec, private val clock: () -> Long = System::currentTimeMillis) {
    private val mutex = Mutex()
    @Volatile var lastReport = LoadReport()
        private set

    suspend fun all(): List<SavedCode> = mutex.withLock { load().sortedByDescending { it.updatedAt } }

    /** Saves a code. An identical existing entry (same kind, subtype, payload and look) is updated instead of duplicated. */
    suspend fun save(item: SavedCode): SavedCode = mutex.withLock {
        val list = load().toMutableList()
        val dup = list.firstOrNull { it.kind == item.kind && it.subtype == item.subtype && it.payload == item.payload && it.style == item.style && it.id != item.id && !it.unreadable && !item.style.hasLogo }
        val now = clock()
        val existing = list.indexOfFirst { it.id == item.id }
        val result = when {
            dup != null -> dup.copy(name = item.name.ifBlank { dup.name }, updatedAt = now).also { list[list.indexOfFirst { x -> x.id == dup.id }] = it }
            existing >= 0 -> item.copy(updatedAt = now).also { list[existing] = it }
            else -> item.copy(createdAt = now, updatedAt = now).also { list.add(it) }
        }
        persist(list); result
    }
    suspend fun rename(id: String, name: String) = mutate(id) { it.copy(name = name.trim().ifEmpty { it.name }, updatedAt = clock()) }
    suspend fun setFavorite(id: String, fav: Boolean) = mutate(id) { it.copy(favorite = fav) }
    suspend fun delete(id: String) = mutex.withLock { val l = load().filter { it.id != id }; persist(l) }
    suspend fun clear() = mutex.withLock { persist(emptyList()) }

    private suspend fun mutate(id: String, f: (SavedCode) -> SavedCode): Unit = mutex.withLock {
        val l = load().toMutableList(); val i = l.indexOfFirst { it.id == id }
        if (i >= 0) { l[i] = f(l[i]); persist(l) }
    }

    // ---- serialisation ----
    private fun persist(list: List<SavedCode>) {
        // Entries we could not decrypt are kept verbatim so that a recovered key does not lose them.
        val arr = JSONArray(); list.forEach { arr.put(toJson(it)) }
        atomicWrite(file, JSONObject().put("version", 1).put("items", arr).toString())
    }

    private fun load(): List<SavedCode> {
        if (!file.exists()) { lastReport = LoadReport(); return emptyList() }
        val text = try { file.readText(Charsets.UTF_8) } catch (e: Exception) { lastReport = LoadReport(resetCorruptFile = true); return emptyList() }
        val root = try { JSONObject(text) } catch (e: Exception) {
            file.renameTo(File(file.parentFile, file.name + ".corrupt-" + clock())); lastReport = LoadReport(resetCorruptFile = true); return emptyList()
        }
        val arr = root.optJSONArray("items") ?: JSONArray()
        val out = mutableListOf<SavedCode>(); var skipped = 0
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i)
            val item = o?.let { runCatching { fromJson(it) }.getOrNull() }
            if (item == null) skipped++ else out += item
        }
        lastReport = LoadReport(skipped)
        return out
    }

    private fun toJson(c: SavedCode): JSONObject {
        val enc = Sensitive.isSensitive(c.payload) && !c.unreadable
        val o = JSONObject().put("id", c.id).put("kind", c.kind.name).put("subtype", c.subtype).put("name", c.name)
            .put("favorite", c.favorite).put("created", c.createdAt).put("updated", c.updatedAt)
            .put("showText", c.showText).put("bw", c.barcodeWidth).put("bh", c.barcodeHeight)
            .put("style", styleToJson(c.style))
        if (c.unreadable) o.put("enc", true).put("payload", c.payload) // c.payload holds the original token
        else if (enc) o.put("enc", true).put("payload", codec.encrypt(c.payload))
        else o.put("enc", false).put("payload", c.payload)
        return o
    }
    private fun fromJson(o: JSONObject): SavedCode {
        val enc = o.optBoolean("enc", false)
        val raw = o.getString("payload")
        val plain = if (enc) codec.decrypt(raw) else raw
        val kind = CodeKind.valueOf(o.getString("kind"))
        val subtype = o.getString("subtype")
        // Validate subtype so a hand-edited file cannot produce an unknown type later.
        if (kind == CodeKind.QR) CodeType.valueOf(subtype) else BarcodeSymbology.valueOf(subtype)
        return SavedCode(o.getString("id"), kind, subtype, o.optString("name", "Untitled"), plain ?: raw, o.optBoolean("favorite"),
            o.optLong("created"), o.optLong("updated"), styleFromJson(o.optJSONObject("style")), o.optBoolean("showText", true),
            o.optInt("bw", 600), o.optInt("bh", 200), unreadable = plain == null)
    }

    companion object {
        fun styleToJson(s: QrStyle) = JSONObject().put("fg", s.foreground).put("bg", s.background).put("dots", s.dots.name).put("corners", s.corners.name)
            .put("ec", s.ec.name).put("quiet", s.quietZone).put("size", s.sizePx).put("logo", s.hasLogo).put("logoFrac", s.logoFraction)
            .also { if (s.gradientEnd != null) it.put("grad", s.gradientEnd) }
        fun styleFromJson(o: JSONObject?): QrStyle {
            if (o == null) return QrStyle()
            fun <E : Enum<E>> en(name: String, f: (String) -> E, d: E) = runCatching { f(o.getString(name)) }.getOrDefault(d)
            return QrStyle(o.optInt("fg", QrStyle().foreground), o.optInt("bg", QrStyle().background), if (o.has("grad")) o.getInt("grad") else null,
                en("dots", { DotStyle.valueOf(it) }, DotStyle.SQUARE), en("corners", { CornerStyle.valueOf(it) }, CornerStyle.SQUARE), en("ec", { EcLevel.valueOf(it) }, EcLevel.M),
                o.optInt("quiet", 4).coerceIn(QrStyle.MIN_QUIET, QrStyle.MAX_QUIET), o.optInt("size", 1024).coerceIn(256, 4096), o.optBoolean("logo"), o.optDouble("logoFrac", 0.2))
        }
        fun newId() = UUID.randomUUID().toString()
    }
}

/** Optional scan history, same JSON-file approach. */
class HistoryStore(private val file: File, private val codec: SecretCodec, private val clock: () -> Long = System::currentTimeMillis, private val max: Int = 500) {
    private val mutex = Mutex()

    suspend fun all(): List<ScanRecord> = mutex.withLock { load().sortedByDescending { it.timestamp } }

    /** Adds a scan. Repeating the most recent identical scan within [dedupeMs] only refreshes its time. */
    suspend fun add(payload: String, format: String, dedupeMs: Long = 60_000): ScanRecord = mutex.withLock {
        val l = load().sortedByDescending { it.timestamp }.toMutableList(); val now = clock()
        val top = l.firstOrNull()
        val rec: ScanRecord
        if (top != null && !top.unreadable && top.payload == payload && top.format == format && now - top.timestamp <= dedupeMs) {
            rec = top.copy(timestamp = now); l[0] = rec
        } else { rec = ScanRecord(UUID.randomUUID().toString(), payload, format, now); l.add(0, rec) }
        persist(l.take(max)); rec
    }
    suspend fun delete(id: String) = mutex.withLock { persist(load().filter { it.id != id }) }
    suspend fun clear() = mutex.withLock { persist(emptyList()) }

    private fun persist(l: List<ScanRecord>) {
        val arr = JSONArray()
        for (r in l) {
            val enc = Sensitive.isSensitive(r.payload) && !r.unreadable
            arr.put(JSONObject().put("id", r.id).put("format", r.format).put("t", r.timestamp)
                .put("enc", enc || r.unreadable).put("payload", if (enc) codec.encrypt(r.payload) else r.payload))
        }
        atomicWrite(file, JSONObject().put("version", 1).put("items", arr).toString())
    }
    private fun load(): List<ScanRecord> {
        if (!file.exists()) return emptyList()
        val root = try { JSONObject(file.readText(Charsets.UTF_8)) } catch (e: Exception) { file.renameTo(File(file.parentFile, file.name + ".corrupt-" + clock())); return emptyList() }
        val arr = root.optJSONArray("items") ?: return emptyList()
        val out = mutableListOf<ScanRecord>()
        for (i in 0 until arr.length()) runCatching {
            val o = arr.getJSONObject(i); val raw = o.getString("payload"); val plain = if (o.optBoolean("enc")) codec.decrypt(raw) else raw
            out += ScanRecord(o.getString("id"), plain ?: raw, o.optString("format", "UNKNOWN"), o.getLong("t"), unreadable = plain == null)
        }
        return out
    }
}

object ExportNaming {
    /** e.g. QRStudio_Website_My-site_20261110_093045.png. Free text is reduced to safe filename characters. */
    fun fileName(label: String, kindLabel: String, ext: String, millis: Long, zone: java.time.ZoneId = java.time.ZoneId.systemDefault()): String {
        fun clean(s: String) = s.trim().replace(Regex("[^A-Za-z0-9_-]+"), "-").trim('-').take(32)
        val ts = java.time.format.DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss", Locale.ROOT).format(java.time.Instant.ofEpochMilli(millis).atZone(zone))
        val parts = listOf("QRStudio", clean(kindLabel), clean(label), ts).filter { it.isNotEmpty() }
        return parts.joinToString("_") + "." + ext.lowercase(Locale.ROOT).trimStart('.')
    }
}
