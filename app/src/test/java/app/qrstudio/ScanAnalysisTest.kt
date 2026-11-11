package app.qrstudio

import app.qrstudio.domain.*
import org.junit.Assert.*
import org.junit.Test

class ScanAnalysisTest {
    private fun url(s: String) = ScanAnalysis.classify(s)
    private fun risks(s: String) = ScanAnalysis.warnings(ScanAnalysis.classify(s))

    @Test fun classifiesEveryType() {
        assertTrue(url("https://example.com/a") is Scanned.Url)
        assertTrue(url("www.example.com") is Scanned.Url)
        assertTrue(url("hello there") is Scanned.Text)
        assertEquals("Home", (url("WIFI:T:WPA;S:Home;P:pw123456;;") as Scanned.Wifi).ssid)
        assertEquals("+911234567890", (url("tel:+911234567890") as Scanned.Phone).number)
        assertEquals("a@b.com", (url("mailto:a@b.com?subject=Hi%20there&body=Yo") as Scanned.Email).to)
        assertEquals("Hi there", (url("mailto:a@b.com?subject=Hi%20there") as Scanned.Email).subject)
        assertEquals(12.5, (url("geo:12.5,77.5") as Scanned.Geo).lat, 0.0)
        assertTrue(url("geo:999,0") is Scanned.Text)
        assertEquals("Ann Rao", (url("BEGIN:VCARD\r\nVERSION:3.0\r\nFN:Ann Rao\r\nTEL:123\r\nEND:VCARD") as Scanned.Contact).name)
        assertEquals("Launch", (url("BEGIN:VCALENDAR\r\nBEGIN:VEVENT\r\nSUMMARY:Launch\r\nEND:VEVENT\r\nEND:VCALENDAR") as Scanned.Event).title)
        val upi = url("upi://pay?pa=ann@okbank&pn=Ann%20Rao&am=10.00") as Scanned.Upi
        assertEquals("ann@okbank", upi.vpa); assertEquals("Ann Rao", upi.payee); assertEquals("10.00", upi.amount)
        assertEquals("555", (url("smsto:555:hello") as Scanned.Sms).number)
    }
    @Test fun wifiParsingHandlesEscapesAndQuotes() {
        val w = url("WIFI:T:WPA;S:a\\;b\\:c;P:\"1234\";H:true;;") as Scanned.Wifi
        assertEquals("a;b:c", w.ssid); assertEquals("1234", w.password); assertTrue(w.hidden)
    }
    @Test fun generatedPayloadsParseBack() {
        val w = Payloads.wifi("My;Net", Payloads.WifiSecurity.WPA, "p:ass,w;rd1", false).value!!
        val parsed = url(w) as Scanned.Wifi; assertEquals("My;Net", parsed.ssid); assertEquals("p:ass,w;rd1", parsed.password)
        val u = Payloads.upi("ab@bank", "X Y", "5", "hi there").value!!
        val up = url(u) as Scanned.Upi; assertEquals("X Y", up.payee); assertEquals("hi there", up.note)
        val v = Payloads.contact("Ann", "Rao", "+919876543210", "a@b.com", "Acme", "", "", "", "", "", "").value!!
        assertEquals("Ann Rao", (url(v) as Scanned.Contact).name)
    }
    @Test fun dangerousSchemesAreNeverOpenable() {
        for (bad in listOf("javascript:alert(1)", "data:text/html;base64,AAAA", "intent://x#Intent;scheme=http;end", "file:///sdcard/x", "ftp://x.com/f", "market://details?id=a", "custom-app://do/thing")) {
            val s = url(bad); assertTrue("$bad -> $s", s is Scanned.Url && !s.openable)
            assertTrue(risks(bad).any { it.risk == Risk.DANGER })
        }
    }
    @Test fun httpsIsOpenableAndCleanLinksHaveNoWarnings() {
        val s = url("https://example.com/path") as Scanned.Url; assertTrue(s.openable); assertTrue(risks("https://example.com/path").isEmpty())
        assertFalse((url("https://exa mple.com") as Scanned.Url).openable)
    }
    @Test fun suspiciousLinksAreFlagged() {
        assertTrue(risks("http://example.com").any { it.message.contains("encrypted") })
        assertTrue(risks("https://xn--pple-43d.com").any { it.message.contains("look-alike") })
        assertTrue(risks("https://192.168.0.1/login").any { it.message.contains("IP") })
        assertTrue(risks("https://bit.ly/abc").any { it.message.contains("Shortened") })
        assertTrue(risks("https://paypal.com@evil.example/login").any { it.risk == Risk.DANGER })
        assertTrue(risks("https://a.b.c.d.e.example.com").any { it.message.contains("subdomains") })
        assertTrue(risks("https://example.zip/x").any { it.message.contains("scams") })
    }
    @Test fun paymentsAndWifiAndSmsCarryWarnings() {
        assertTrue(risks("upi://pay?pa=a@b&pn=X").any { it.risk == Risk.DANGER && it.message.contains("PAY") })
        assertTrue(risks("WIFI:T:WPA;S:x;P:pppppppp;;").isNotEmpty()); assertTrue(risks("smsto:123:hi").isNotEmpty()); assertTrue(risks("tel:123").any { it.message.contains("dialer") })
    }
    @Test fun untrustedGarbageDoesNotCrash() {
        val nasty = listOf("", " ", "\u0000\u0001", "WIFI:", "WIFI:;;", "geo:", "geo:a,b", "upi:", "upi://pay", "mailto:", "BEGIN:VCARD", "smsto:", "tel:", "http://", "https://[::1", "%" .repeat(5000), "A".repeat(100_000), "WIFI:S:" + "\\".repeat(1000))
        for (n in nasty) { val s = ScanAnalysis.classify(n); ScanAnalysis.warnings(s); ScanAnalysis.title(s) }
    }
}
