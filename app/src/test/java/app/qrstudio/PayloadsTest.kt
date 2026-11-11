package app.qrstudio

import app.qrstudio.domain.*
import app.qrstudio.domain.Payloads.WifiSecurity
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDateTime

class PayloadsTest {
    // ---- URL ----
    @Test fun urlAddsHttpsAndAcceptsHttp() {
        assertEquals("https://example.com", Payloads.website("example.com").value)
        assertEquals("http://example.com/a?b=1", Payloads.website("http://example.com/a?b=1").value)
        assertEquals("https://example.com:8080/x", Payloads.website("example.com:8080/x").value)
        assertEquals("https://localhost:3000", Payloads.website("localhost:3000").value)
    }
    @Test fun urlRejectsDangerousOrInvalid() {
        for (bad in listOf("", "  ", "javascript:alert(1)", "file:///etc/passwd", "ftp://x.com", "data:text/html;base64,AAAA", "http://", "exa mple.com", "https://nodots", "mailto:a@b.com"))
            assertFalse("should reject '$bad'", Payloads.website(bad).ok)
    }
    // ---- Text ----
    @Test fun textLimits() {
        assertTrue(Payloads.text("hello").ok); assertFalse(Payloads.text("   ").ok); assertFalse(Payloads.text("x".repeat(2001)).ok)
        assertEquals("a\nb", Payloads.text("a\nb").value)
    }
    // ---- Wi-Fi ----
    @Test fun wifiBasic() {
        assertEquals("WIFI:T:WPA;S:Home;P:secret123;;", Payloads.wifi("Home", WifiSecurity.WPA, "secret123", false).value)
        assertEquals("WIFI:T:WPA;S:Home;P:secret123;H:true;;", Payloads.wifi("Home", WifiSecurity.WPA, "secret123", true).value)
        assertEquals("WIFI:T:nopass;S:Cafe;;", Payloads.wifi("Cafe", WifiSecurity.NONE, "ignored", false).value)
        assertEquals("WIFI:T:WEP;S:Old;P:abcde;;", Payloads.wifi("Old", WifiSecurity.WEP, "abcde", false).value)
    }
    @Test fun wifiEscapesSpecialCharacters() {
        assertEquals("WIFI:T:WPA;S:a\\;b\\:c\\,d\\\\e\\\"f;P:pass\\;word1;;", Payloads.wifi("a;b:c,d\\e\"f", WifiSecurity.WPA, "pass;word1", false).value)
    }
    @Test fun wifiHexLookingValuesStayUnquoted() {
        assertEquals("WIFI:T:WPA;S:1234;P:abcdef12;;", Payloads.wifi("1234", WifiSecurity.WPA, "abcdef12", false).value)
        assertEquals("WIFI:T:nopass;S:Cafe;;", Payloads.wifi("Cafe", WifiSecurity.NONE, "", false).value)
    }
    @Test fun wifiValidation() {
        assertFalse(Payloads.wifi("", WifiSecurity.NONE, "", false).ok)
        assertFalse(Payloads.wifi("x".repeat(33), WifiSecurity.NONE, "", false).ok)
        assertFalse(Payloads.wifi("Home", WifiSecurity.WPA, "short", false).ok)
        assertFalse(Payloads.wifi("Home", WifiSecurity.WPA, "x".repeat(64) + "g", false).ok)
        assertTrue(Payloads.wifi("Home", WifiSecurity.WPA, "x".repeat(63), false).ok)
        assertFalse(Payloads.wifi("Home", WifiSecurity.WEP, "abc", false).ok)
    }
    // ---- vCard ----
    @Test fun vcardStructureAndEscaping() {
        val v = Payloads.contact("Ann", "O;Brien", "+91 98765-43210", "ann@x.com", "Acme, Inc", "acme.com", "1 Main St", "Pune", "MH", "411001", "India").value!!
        val lines = v.split("\r\n")
        assertEquals("BEGIN:VCARD", lines.first()); assertEquals("END:VCARD", lines.last()); assertTrue("VERSION:3.0" in lines)
        assertTrue("N:O\\;Brien;Ann;;;" in lines); assertTrue("FN:Ann O\\;Brien" in lines)
        assertTrue("ORG:Acme\\, Inc" in lines); assertTrue("TEL;TYPE=CELL:+919876543210" in lines)
        assertTrue("URL:https://acme.com" in lines); assertTrue("ADR;TYPE=WORK:;;1 Main St;Pune;MH;411001;India" in lines)
    }
    @Test fun vcardValidationAndFolding() {
        assertFalse(Payloads.contact("", "", "", "", "", "", "", "", "", "", "").ok)
        assertFalse(Payloads.contact("A", "", "12", "", "", "", "", "", "", "", "").ok)
        assertFalse(Payloads.contact("A", "", "", "not-an-email", "", "", "", "", "", "", "").ok)
        val long = Payloads.contact("A", "", "", "", "", "", "x".repeat(200), "", "", "", "").value!!
        long.split("\r\n").forEach { assertTrue(it.toByteArray().size <= 75) }
        // unfolding restores the original street
        assertTrue(long.replace("\r\n ", "").contains("x".repeat(200)))
    }
    // ---- phone / email ----
    @Test fun phoneAndEmail() {
        assertEquals("tel:+919876543210", Payloads.phone("+91 (98765) 43-210").value)
        assertFalse(Payloads.phone("12").ok); assertFalse(Payloads.phone("abc123").ok); assertFalse(Payloads.phone("1".repeat(16)).ok)
        assertEquals("mailto:a@b.com", Payloads.email("a@b.com", "", "").value)
        assertEquals("mailto:a@b.com?subject=Hi%20there%20%26%20you&body=Line1%0ALine2", Payloads.email("a@b.com", "Hi there & you", "Line1\nLine2").value)
        assertFalse(Payloads.email("nope", "", "").ok); assertFalse(Payloads.email("a@b", "", "").ok)
    }
    // ---- location ----
    @Test fun locationRanges() {
        assertEquals("geo:12.9716,77.5946", Payloads.location("12.9716", "77.5946").value)
        assertEquals("geo:-33.8688,151.2093", Payloads.location("-33.8688", "151.2093").value)
        assertEquals("geo:0,0", Payloads.location("0", "0").value)
        assertEquals("geo:90,180", Payloads.location("90", "180").value)
        assertEquals("geo:12.5,77.5", Payloads.location("12,5", "77.5").value)
        for ((a, b) in listOf("90.1" to "0", "-90.1" to "0", "0" to "180.1", "0" to "-181", "x" to "0", "0" to "", "NaN" to "0", "Infinity" to "0")) assertFalse("$a,$b", Payloads.location(a, b).ok)
    }
    // ---- event ----
    private val t0 = LocalDateTime.of(2026, 11, 10, 9, 30)
    private val stamp = LocalDateTime.of(2026, 11, 1, 0, 0)
    @Test fun eventTimed() {
        val p = Payloads.event("Team; sync, now", t0, t0.plusHours(1), false, "Room 1", "Line1\nLine2", "uid-1@x", stamp).value!!
        val l = p.split("\r\n")
        assertEquals("BEGIN:VCALENDAR", l.first()); assertEquals("END:VCALENDAR", l.last())
        assertTrue("DTSTART:20261110T093000" in l); assertTrue("DTEND:20261110T103000" in l); assertTrue("DTSTAMP:20261101T000000Z" in l)
        assertTrue("SUMMARY:Team\\; sync\\, now" in l); assertTrue("DESCRIPTION:Line1\\nLine2" in l); assertTrue("UID:uid-1@x" in l)
    }
    @Test fun eventAllDayEndIsExclusive() {
        val l = Payloads.event("Holiday", t0, t0.plusDays(1), true, "", "", "u", stamp).value!!.split("\r\n")
        assertTrue("DTSTART;VALUE=DATE:20261110" in l); assertTrue("DTEND;VALUE=DATE:20261112" in l)
    }
    @Test fun eventValidation() {
        assertFalse(Payloads.event("", t0, t0.plusHours(1), false, "", "").ok)
        assertFalse(Payloads.event("x", null, t0, false, "", "").ok)
        assertFalse(Payloads.event("x", t0, t0, false, "", "").ok)
        assertFalse(Payloads.event("x", t0, t0.minusHours(1), false, "", "").ok)
        assertTrue(Payloads.event("x", t0, t0.plusMinutes(1), false, "", "").ok)
        assertTrue(Payloads.event("x", t0, t0, true, "", "").ok)
    }
    // ---- UPI ----
    @Test fun upi() {
        assertEquals("upi://pay?pa=ann@okbank&pn=Ann%20Rao&am=250.50&cu=INR&tn=Lunch%20%26%20tea", Payloads.upi("ann@okbank", "Ann Rao", "250.5", "Lunch & tea").value)
        assertEquals("upi://pay?pa=shop.1@ybl&pn=Shop", Payloads.upi("shop.1@ybl", "Shop", "", "").value)
        assertEquals("upi://pay?pa=a.b@upi&pn=X&am=10.00&cu=INR", Payloads.upi("a.b@upi", "X", "10", "").value)
    }
    @Test fun upiValidation() {
        assertFalse(Payloads.upi("noat", "X", "", "").ok); assertFalse(Payloads.upi("a@", "X", "", "").ok); assertFalse(Payloads.upi("a b@c", "X", "", "").ok)
        assertFalse(Payloads.upi("a@bank", " ", "", "").ok)
        for (bad in listOf("0", "-5", "1.234", "abc", "1e5", "1,5")) assertFalse("amount $bad", Payloads.upi("a@bank", "X", bad, "").ok)
        assertFalse(Payloads.upi("a@bank", "X", "", "n".repeat(51)).ok)
    }
}
