package app.qrstudio

import app.qrstudio.core.*
import app.qrstudio.domain.*
import org.junit.Assert.*
import org.junit.Test

class QrEngineTest {
    private val sample = "https://example.com/path?x=1&y=ü"

    private fun render(payload: String, style: QrStyle, logo: LogoBitmap? = null): RenderedImage {
        val m = QrEngine.encode(payload, style.ec).getOrThrow(); return QrEngine.render(m, style, logo)
    }
    private fun solidLogo(size: Int = 64, color: Int = 0xFFE91E63.toInt()) = LogoBitmap(size, size, IntArray(size * size) { color })

    @Test fun plainRoundTripAllEcLevels() {
        for (ec in EcLevel.entries) {
            val img = render(sample, QrStyle(ec = ec)); assertEquals("ec $ec", QrEngine.Verification.Ok(sample), QrEngine.verify(img, sample))
        }
    }
    @Test fun everyPayloadTypeRoundTrips() {
        val payloads = listOf(
            Payloads.website("example.com").value!!, Payloads.text("Hello\nWorld ✓ नमस्ते").value!!,
            Payloads.wifi("My;Net", Payloads.WifiSecurity.WPA, "p:ass,w;rd1", true).value!!,
            Payloads.contact("Ann", "Rao", "+919876543210", "a@b.com", "Acme", "acme.com", "1 St", "Pune", "MH", "411001", "India").value!!,
            Payloads.phone("+1 555 123 4567").value!!, Payloads.email("a@b.com", "Hi there", "Body & more").value!!,
            Payloads.location("12.9716", "77.5946").value!!,
            Payloads.event("Launch", java.time.LocalDateTime.of(2026, 12, 1, 10, 0), java.time.LocalDateTime.of(2026, 12, 1, 11, 0), false, "HQ", "Desc").value!!,
            Payloads.upi("ann@okbank", "Ann Rao", "99.50", "Thanks").value!!
        )
        for (p in payloads) assertEquals(p.take(30), QrEngine.Verification.Ok(p), QrEngine.verify(render(p, QrStyle(sizePx = 1024)), p))
    }
    @Test fun everyStyleCombinationDecodes() {
        for (d in DotStyle.entries) for (c in CornerStyle.entries) for (grad in listOf(null, 0xFF2563EB.toInt())) {
            val style = QrStyle(foreground = 0xFF5B3EE6.toInt(), background = 0xFFFFFFFF.toInt(), gradientEnd = grad, dots = d, corners = c, ec = EcLevel.Q, sizePx = 900)
            val v = QrEngine.verify(render(sample, style), sample)
            assertEquals("dots=$d corners=$c grad=$grad", QrEngine.Verification.Ok(sample), v)
        }
    }
    @Test fun customColoursDecode() {
        val style = QrStyle(foreground = 0xFF14532D.toInt(), background = 0xFFF0FDF4.toInt(), sizePx = 800)
        assertEquals(QrEngine.Verification.Ok(sample), QrEngine.verify(render(sample, style), sample))
    }
    @Test fun logoDecodesAndIsSizeCapped() {
        for (ec in listOf(EcLevel.M, EcLevel.Q, EcLevel.H)) {
            val style = QrStyle(ec = ec, hasLogo = true, logoFraction = 0.5, sizePx = 1024) // request far above the cap
            val m = QrEngine.encode(sample, ec).getOrThrow()
            val lm = QrEngine.logoModules(m.size, ec, style.logoFraction)
            assertTrue("cap for $ec", lm <= (m.size * ec.maxLogoFraction).toInt() + 1)
            assertTrue("never more than the recovery capacity: ${QrEngine.obscuredFraction(m.size, lm)}", QrEngine.obscuredFraction(m.size, lm) < ec.recovery)
            assertEquals("logo ec $ec", QrEngine.Verification.Ok(sample), QrEngine.verify(QrEngine.render(m, style, solidLogo()), sample))
        }
    }
    @Test fun logoNotAllowedAtLowEc() {
        val m = QrEngine.encode(sample, EcLevel.L).getOrThrow()
        assertEquals(0, QrEngine.logoModules(m.size, EcLevel.L, 0.2))
        assertTrue(QrEngine.designWarnings(QrStyle(ec = EcLevel.L, hasLogo = true), m.size).any { it.contains("error correction") })
    }
    @Test fun logoStaysClearOfFinders() {
        val m = QrEngine.encode("x", EcLevel.H).getOrThrow() // version 1, 21 modules
        val lm = QrEngine.logoModules(m.size, EcLevel.H, 0.28)
        assertTrue(lm <= m.size - 16)
    }
    @Test fun quietZoneIsClampedToSafeMinimum() {
        val m = QrEngine.encode(sample, EcLevel.M).getOrThrow()
        val tiny = QrEngine.render(m, QrStyle(quietZone = 0, sizePx = 600), null)
        val normal = QrEngine.render(m, QrStyle(quietZone = 4, sizePx = 600), null)
        assertEquals(normal.width, tiny.width)
        assertEquals(QrEngine.Verification.Ok(sample), QrEngine.verify(tiny, sample))
        // The outer ring of pixels is background (quiet zone present).
        val bg = QrStyle().background
        for (i in 0 until tiny.width) assertEquals(bg, tiny.argb[i])
    }
    @Test fun imageSizeCloseToRequested() {
        val img = render(sample, QrStyle(sizePx = 1024))
        assertTrue(img.width in 900..1100); assertEquals(img.width, img.height)
    }
    @Test fun tooMuchDataFailsCleanly() {
        val r = QrEngine.encode("x".repeat(4000), EcLevel.H); assertTrue(r.isFailure)
    }
    @Test fun lowContrastAndInversionWarnings() {
        assertTrue(QrEngine.designWarnings(QrStyle(foreground = 0xFFCCCCCC.toInt(), background = 0xFFFFFFFF.toInt()), 25).any { it.contains("contrast", true) })
        assertTrue(QrEngine.designWarnings(QrStyle(foreground = 0xFFFFFFFF.toInt(), background = 0xFF000000.toInt()), 25).any { it.contains("inverted", true) })
        assertTrue(QrEngine.designWarnings(QrStyle(), 25).isEmpty())
    }
    @Test fun verifyDetectsBrokenImages() {
        val good = render(sample, QrStyle())
        val blank = RenderedImage(good.width, good.height, IntArray(good.argb.size) { 0xFFFFFFFF.toInt() })
        assertEquals(QrEngine.Verification.Unreadable, QrEngine.verify(blank, sample))
        assertTrue(QrEngine.verify(good, "different") is QrEngine.Verification.Mismatch)
        // Same colour on same background: unreadable, and warned about.
        val invisible = QrStyle(foreground = 0xFFFFFFFF.toInt(), background = 0xFFFFFFFF.toInt())
        assertEquals(QrEngine.Verification.Unreadable, QrEngine.verify(render(sample, invisible), sample))
        assertTrue(QrEngine.designWarnings(invisible, 25).isNotEmpty())
    }
    @Test fun renderIsDeterministic() {
        val a = render(sample, QrStyle(dots = DotStyle.CIRCLE, corners = CornerStyle.ROUNDED, sizePx = 600)); val b = render(sample, QrStyle(dots = DotStyle.CIRCLE, corners = CornerStyle.ROUNDED, sizePx = 600))
        assertArrayEquals(a.argb, b.argb)
    }
}
