package app.qrstudio

import app.qrstudio.data.*
import app.qrstudio.domain.*
import kotlinx.coroutines.test.runTest
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/** Reversible fake cipher so tests can see what reached the disk. */
class FakeCodec(var broken: Boolean = false) : SecretCodec {
    override fun encrypt(plain: String) = "ENC[" + plain.reversed() + "]"
    override fun decrypt(token: String): String? = if (broken || !token.startsWith("ENC[")) null else token.removePrefix("ENC[").removeSuffix("]").reversed()
}

class StoresTest {
    @get:Rule val tmp = TemporaryFolder()
    private var now = 1_000L
    private fun lib(codec: SecretCodec = FakeCodec()) = CodeLibrary(File(tmp.root, "codes.json"), codec) { now++ }
    private fun code(id: String = "a", payload: String = "https://x.com", sub: String = "WEBSITE", style: QrStyle = QrStyle()) = SavedCode(id, CodeKind.QR, sub, "Name $id", payload, false, 0, 0, style)

    @Test fun saveListRenameFavoriteDelete() = runTest {
        val l = lib(); l.save(code("a")); l.save(code("b", "https://y.com"))
        assertEquals(setOf("a", "b"), l.all().map { it.id }.toSet())
        l.rename("a", "  Shop  "); l.setFavorite("a", true)
        val a = l.all().first { it.id == "a" }; assertEquals("Shop", a.name); assertTrue(a.favorite)
        l.rename("a", "   "); assertEquals("Shop", l.all().first { it.id == "a" }.name) // blank rename ignored
        l.delete("a"); assertEquals(listOf("b"), l.all().map { it.id })
    }
    @Test fun survivesRestartAndKeepsStyle() = runTest {
        val style = QrStyle(foreground = 0xFF112233.toInt(), gradientEnd = 0xFF445566.toInt(), dots = DotStyle.CIRCLE, corners = CornerStyle.ROUNDED, ec = EcLevel.H, quietZone = 6, sizePx = 1536, hasLogo = true, logoFraction = 0.15)
        lib().save(code("a", style = style))
        assertEquals(style, lib().all().single().style)
    }
    @Test fun duplicateIsMergedNotRepeated() = runTest {
        val l = lib(); val first = l.save(code("a")); val second = l.save(code("b"))
        assertEquals(first.id, second.id); assertEquals(1, l.all().size)
        l.save(code("c", style = QrStyle(foreground = 0xFF000001.toInt()))); assertEquals(2, l.all().size) // different look = different entry
    }
    @Test fun wifiPayloadIsEncryptedOnDisk() = runTest {
        val l = lib(); val wifi = "WIFI:T:WPA;S:Home;P:TopSecret99;;"
        l.save(code("w", wifi, "WIFI"))
        val disk = File(tmp.root, "codes.json").readText()
        assertFalse("password must not be on disk in plaintext", disk.contains("TopSecret99")); assertFalse(disk.contains(wifi))
        assertEquals(wifi, lib().all().single().payload)
        // non-secret payloads stay readable
        l.save(code("u", "https://plain.example")); assertTrue(File(tmp.root, "codes.json").readText().contains("https://plain.example"))
    }
    @Test fun undecryptableEntryIsFlaggedAndPreserved() = runTest {
        val wifi = "WIFI:T:WPA;S:Home;P:TopSecret99;;"
        lib(FakeCodec()).save(code("w", wifi, "WIFI"))
        val broken = lib(FakeCodec(broken = true)); val item = broken.all().single()
        assertTrue(item.unreadable)
        broken.setFavorite("w", true) // rewriting the manifest must not destroy the ciphertext
        assertEquals(wifi, lib(FakeCodec()).all().single().payload)
    }
    @Test fun corruptEntriesAreSkippedAndCounted() = runTest {
        val good = JSONObject().put("id", "g").put("kind", "QR").put("subtype", "TEXT").put("name", "ok").put("payload", "hi").put("enc", false).put("created", 1).put("updated", 1)
        val badType = JSONObject(good.toString()).put("id", "x").put("subtype", "NOPE")
        val missing = JSONObject().put("id", "m")
        File(tmp.root, "codes.json").writeText("""{"version":1,"items":[$good,$badType,$missing,"junk",null]}""")
        val l = lib(); assertEquals(listOf("g"), l.all().map { it.id }); assertEquals(4, l.lastReport.skippedEntries)
    }
    @Test fun corruptFileIsResetAndBackedUp() = runTest {
        File(tmp.root, "codes.json").writeText("{ not json")
        val l = lib(); assertTrue(l.all().isEmpty()); assertTrue(l.lastReport.resetCorruptFile)
        assertTrue(tmp.root.listFiles()!!.any { it.name.startsWith("codes.json.corrupt-") })
        l.save(code("a")); assertEquals(1, l.all().size)
    }
    @Test fun styleParsingIsDefensive() {
        val s = CodeLibrary.styleFromJson(JSONObject("""{"dots":"WAT","ec":"Z","quiet":99,"size":5}"""))
        assertEquals(DotStyle.SQUARE, s.dots); assertEquals(EcLevel.M, s.ec); assertEquals(QrStyle.MAX_QUIET, s.quietZone); assertEquals(256, s.sizePx)
        assertEquals(QrStyle(), CodeLibrary.styleFromJson(null))
    }
    @Test fun barcodesRoundTrip() = runTest {
        val l = lib(); l.save(SavedCode("b", CodeKind.BARCODE, BarcodeSymbology.EAN_13.name, "Milk", "4006381333931", false, 0, 0, QrStyle(), false, 700, 240))
        val b = l.all().single(); assertEquals(CodeKind.BARCODE, b.kind); assertEquals(700, b.barcodeWidth); assertFalse(b.showText)
    }

    // ---- history ----
    private fun hist(codec: SecretCodec = FakeCodec(), max: Int = 500) = HistoryStore(File(tmp.root, "history.json"), codec, { now++ }, max)
    @Test fun historyAddsDedupesDeletesClears() = runTest {
        val h = hist(); val a = h.add("one", "QR_CODE"); val again = h.add("one", "QR_CODE")
        assertEquals(a.id, again.id); assertEquals(1, h.all().size)
        h.add("two", "EAN_13"); h.add("one", "QR_CODE") // not the most recent any more -> new row
        assertEquals(3, h.all().size); assertEquals("one", h.all().first().payload)
        h.delete(h.all().first().id); assertEquals(2, h.all().size); h.clear(); assertTrue(h.all().isEmpty())
    }
    @Test fun historyIsCappedAndNewestFirst() = runTest {
        val h = hist(max = 5); for (i in 1..9) h.add("v$i", "QR_CODE", dedupeMs = 0)
        val l = h.all(); assertEquals(5, l.size); assertEquals("v9", l.first().payload); assertEquals("v5", l.last().payload)
    }
    @Test fun historyEncryptsWifi() = runTest {
        val h = hist(); h.add("WIFI:T:WPA;S:Cafe;P:LatteLatte1;;", "QR_CODE")
        assertFalse(File(tmp.root, "history.json").readText().contains("LatteLatte1"))
        assertEquals("WIFI:T:WPA;S:Cafe;P:LatteLatte1;;", hist().all().single().payload)
        assertTrue(hist(FakeCodec(broken = true)).all().single().unreadable)
    }
    @Test fun historySurvivesCorruption() = runTest {
        File(tmp.root, "history.json").writeText("garbage"); val h = hist(); assertTrue(h.all().isEmpty()); h.add("x", "QR_CODE"); assertEquals(1, h.all().size)
    }

    // ---- export naming ----
    @Test fun exportNames() {
        val utc = java.time.ZoneOffset.UTC
        assertEquals("QRStudio_Website_My-site_20261110_093045.png", ExportNaming.fileName("My site", "Website", "png", java.time.LocalDateTime.of(2026, 11, 10, 9, 30, 45).toInstant(utc).toEpochMilli(), utc))
        val n = ExportNaming.fileName("../../etc/passwd:*?\"<>|", "Wi-Fi", ".SVG", 0, utc)
        assertTrue(n, Regex("^[A-Za-z0-9_.-]+$").matches(n)); assertTrue(n.endsWith(".svg")); assertFalse(n.contains(".."+"/"))
        assertTrue(ExportNaming.fileName("x".repeat(500), "T", "png", 0, utc).length < 100)
        assertTrue(ExportNaming.fileName("", "Text", "png", 0, utc).startsWith("QRStudio_Text_"))
    }
}
