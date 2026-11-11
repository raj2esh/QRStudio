package app.qrstudio.domain

import java.net.URI
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Result of validating form input. [value] is non-null only when [errors] is empty. */
data class Validated<T>(val value: T?, val errors: Map<String, String> = emptyMap()) {
    val ok: Boolean get() = value != null && errors.isEmpty()
    companion object {
        fun <T> ok(v: T) = Validated(v)
        fun <T> fail(errors: Map<String, String>) = Validated<T>(null, errors)
        fun <T> fail(field: String, msg: String) = Validated<T>(null, mapOf(field to msg))
    }
}

enum class CodeType(val label: String, val sensitive: Boolean = false) {
    WEBSITE("Website"), TEXT("Text"), WIFI("Wi-Fi", sensitive = true), CONTACT("Contact"),
    PHONE("Phone"), EMAIL("Email"), LOCATION("Location"), EVENT("Event"), PAYMENT("Payment (UPI)")
}

/** Percent-encoding per RFC 3986 (unreserved kept, everything else as UTF-8 %XX). */
internal fun percentEncode(s: String): String {
    val sb = StringBuilder()
    for (b in s.toByteArray(Charsets.UTF_8)) {
        val c = b.toInt() and 0xFF
        val ch = c.toChar()
        if (ch in 'A'..'Z' || ch in 'a'..'z' || ch in '0'..'9' || ch == '-' || ch == '_' || ch == '.' || ch == '~') sb.append(ch)
        else sb.append('%').append("0123456789ABCDEF"[c shr 4]).append("0123456789ABCDEF"[c and 15])
    }
    return sb.toString()
}

object Payloads {
    const val MAX_TEXT = 2000

    // ---------- Website ----------
    /** Accepts http(s) only. Adds https:// when the user typed a bare host. */
    fun website(raw: String): Validated<String> {
        val t = raw.trim()
        if (t.isEmpty()) return Validated.fail("url", "Enter a web address")
        if (t.any { it.isWhitespace() || it.isISOControl() }) return Validated.fail("url", "Web address cannot contain spaces")
        val withScheme = if (Regex("^[A-Za-z][A-Za-z0-9+.-]*:").containsMatchIn(t) && !Regex("^[^/]+:\\d+(/|$)").containsMatchIn(t)) t else "https://$t"
        val uri = try { URI(withScheme) } catch (e: Exception) { return Validated.fail("url", "Not a valid web address") }
        val scheme = uri.scheme?.lowercase(Locale.ROOT)
        if (scheme != "http" && scheme != "https") return Validated.fail("url", "Only http and https links are supported")
        val host = uri.host ?: return Validated.fail("url", "Web address needs a host name")
        if (!host.contains('.') && host != "localhost" && !host.contains(':')) return Validated.fail("url", "Web address needs a domain like example.com")
        if (withScheme.length > 2000) return Validated.fail("url", "Web address is too long")
        return Validated.ok(withScheme)
    }

    // ---------- Text ----------
    fun text(raw: String): Validated<String> {
        if (raw.isBlank()) return Validated.fail("text", "Enter some text")
        if (raw.length > MAX_TEXT) return Validated.fail("text", "Text is too long (max $MAX_TEXT characters)")
        return Validated.ok(raw)
    }

    // ---------- Wi-Fi ----------
    enum class WifiSecurity(val label: String, val token: String) { WPA("WPA / WPA2 / WPA3", "WPA"), WEP("WEP", "WEP"), NONE("None (open)", "nopass") }

    private fun wifiEscape(s: String): String {
        val sb = StringBuilder()
        for (c in s) { if (c == '\\' || c == ';' || c == ',' || c == ':' || c == '"') sb.append('\\'); sb.append(c) }
        return sb.toString()
    }
    // Values are written unquoted: quoting hex-looking names ("Cafe", "1234") is part of one spec but several readers
    // would then show the quotes as part of the name, so the widely compatible form is used.
    private fun wifiValue(s: String): String = wifiEscape(s)

    fun wifi(ssid: String, security: WifiSecurity, password: String, hidden: Boolean): Validated<String> {
        val errors = linkedMapOf<String, String>()
        if (ssid.isEmpty()) errors["ssid"] = "Enter the network name"
        else if (ssid.toByteArray(Charsets.UTF_8).size > 32) errors["ssid"] = "Network name is at most 32 bytes"
        when (security) {
            WifiSecurity.WPA -> if (password.length !in 8..63 && !(password.length == 64 && password.all { it.isHexDigit() })) errors["password"] = "WPA password must be 8–63 characters"
            WifiSecurity.WEP -> if (password.length !in listOf(5, 13, 10, 26)) errors["password"] = "WEP key must be 5 or 13 characters (or 10/26 hex digits)"
            WifiSecurity.NONE -> {}
        }
        if (errors.isNotEmpty()) return Validated.fail(errors)
        val sb = StringBuilder("WIFI:T:").append(security.token).append(";S:").append(wifiValue(ssid)).append(';')
        if (security != WifiSecurity.NONE) sb.append("P:").append(wifiValue(password)).append(';')
        if (hidden) sb.append("H:true;")
        sb.append(';')
        return Validated.ok(sb.toString())
    }
    private fun Char.isHexDigit() = this in '0'..'9' || this in 'a'..'f' || this in 'A'..'F'

    // ---------- Contact (vCard 3.0) ----------
    internal fun vEscape(s: String): String {
        val sb = StringBuilder()
        for (c in s) when (c) {
            '\\' -> sb.append("\\\\"); ';' -> sb.append("\\;"); ',' -> sb.append("\\,")
            '\n' -> sb.append("\\n"); '\r' -> {}
            else -> sb.append(c)
        }
        return sb.toString()
    }
    /** RFC 6350/2426 line folding at 75 octets, continuation lines start with one space. */
    internal fun fold(line: String): String {
        val bytes = line.toByteArray(Charsets.UTF_8)
        if (bytes.size <= 75) return line
        val out = StringBuilder(); var count = 0
        for (cp in line.codePoints().toArray()) {
            val s = String(Character.toChars(cp)); val n = s.toByteArray(Charsets.UTF_8).size
            if (count + n > 75) { out.append("\r\n "); count = 1 }
            out.append(s); count += n
        }
        return out.toString()
    }
    fun contact(first: String, last: String, phone: String, email: String, org: String, website: String, street: String, city: String, region: String, postal: String, country: String): Validated<String> {
        val errors = linkedMapOf<String, String>()
        if (first.isBlank() && last.isBlank() && org.isBlank()) errors["first"] = "Enter a name or organization"
        val p = phone.trim()
        if (p.isNotEmpty() && phoneDigits(p) == null) errors["phone"] = "Not a valid phone number"
        val e = email.trim()
        if (e.isNotEmpty() && !isEmail(e)) errors["email"] = "Not a valid email address"
        var site = website.trim()
        if (site.isNotEmpty()) { val w = website(site); if (!w.ok) errors["website"] = w.errors.values.first() else site = w.value!! }
        if (errors.isNotEmpty()) return Validated.fail(errors)
        val full = listOf(first.trim(), last.trim()).filter { it.isNotEmpty() }.joinToString(" ").ifEmpty { org.trim() }
        val lines = mutableListOf("BEGIN:VCARD", "VERSION:3.0",
            "N:${vEscape(last.trim())};${vEscape(first.trim())};;;", "FN:${vEscape(full)}")
        if (org.isNotBlank()) lines += "ORG:${vEscape(org.trim())}"
        if (p.isNotEmpty()) lines += "TEL;TYPE=CELL:${phoneDigits(p)}"
        if (e.isNotEmpty()) lines += "EMAIL:${vEscape(e)}"
        if (site.isNotEmpty()) lines += "URL:${vEscape(site)}"
        if (listOf(street, city, region, postal, country).any { it.isNotBlank() })
            lines += "ADR;TYPE=WORK:;;${vEscape(street.trim())};${vEscape(city.trim())};${vEscape(region.trim())};${vEscape(postal.trim())};${vEscape(country.trim())}"
        lines += "END:VCARD"
        return Validated.ok(lines.joinToString("\r\n") { fold(it) })
    }

    // ---------- Phone ----------
    /** Normalised phone string (optional leading +, 3..15 digits) or null. */
    fun phoneDigits(raw: String): String? {
        val t = raw.trim()
        val plus = t.startsWith("+")
        val body = if (plus) t.substring(1) else t
        if (!body.all { it.isDigit() || it == ' ' || it == '-' || it == '(' || it == ')' || it == '.' }) return null
        val digits = body.filter { it.isDigit() }
        if (digits.length !in 3..15) return null
        return (if (plus) "+" else "") + digits
    }
    fun phone(raw: String): Validated<String> {
        val d = phoneDigits(raw) ?: return Validated.fail("phone", "Enter a valid phone number (3–15 digits, optional +)")
        return Validated.ok("tel:$d")
    }

    // ---------- Email ----------
    private val EMAIL = Regex("^[A-Za-z0-9._%+\\-]+@[A-Za-z0-9](?:[A-Za-z0-9\\-]*[A-Za-z0-9])?(?:\\.[A-Za-z0-9](?:[A-Za-z0-9\\-]*[A-Za-z0-9])?)+$")
    fun isEmail(s: String) = s.length <= 254 && EMAIL.matches(s)
    fun email(to: String, subject: String, body: String): Validated<String> {
        val t = to.trim()
        if (!isEmail(t)) return Validated.fail("to", "Enter a valid email address")
        val q = mutableListOf<String>()
        if (subject.isNotBlank()) q += "subject=${percentEncode(subject)}"
        if (body.isNotBlank()) q += "body=${percentEncode(body)}"
        return Validated.ok("mailto:$t" + if (q.isEmpty()) "" else "?" + q.joinToString("&"))
    }

    // ---------- Location ----------
    fun location(latRaw: String, lonRaw: String): Validated<String> {
        val errors = linkedMapOf<String, String>()
        val lat = latRaw.trim().replace(',', '.').toDoubleOrNull()
        val lon = lonRaw.trim().replace(',', '.').toDoubleOrNull()
        if (lat == null || lat.isNaN() || lat.isInfinite()) errors["lat"] = "Enter a latitude" else if (lat < -90 || lat > 90) errors["lat"] = "Latitude must be between -90 and 90"
        if (lon == null || lon.isNaN() || lon.isInfinite()) errors["lon"] = "Enter a longitude" else if (lon < -180 || lon > 180) errors["lon"] = "Longitude must be between -180 and 180"
        if (errors.isNotEmpty()) return Validated.fail(errors)
        return Validated.ok("geo:${coord(lat!!)},${coord(lon!!)}")
    }

    private fun coord(d: Double): String =
        java.math.BigDecimal(d).setScale(6, java.math.RoundingMode.HALF_UP).stripTrailingZeros().toPlainString()

    // ---------- Event (iCalendar) ----------
    internal fun icsEscape(s: String): String = vEscape(s)
    private val ICS_DT = DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss", Locale.ROOT)
    private val ICS_D = DateTimeFormatter.ofPattern("yyyyMMdd", Locale.ROOT)
    fun event(title: String, start: LocalDateTime?, end: LocalDateTime?, allDay: Boolean, location: String, description: String,
              uid: String = java.util.UUID.randomUUID().toString() + "@qrstudio.app",
              stamp: LocalDateTime = LocalDateTime.now(ZoneOffset.UTC)): Validated<String> {
        val errors = linkedMapOf<String, String>()
        if (title.isBlank()) errors["title"] = "Enter an event title"
        if (start == null) errors["start"] = "Choose a start"
        if (end == null) errors["end"] = "Choose an end" else if (start != null) {
            val bad = if (allDay) end.toLocalDate().isBefore(start.toLocalDate()) else !end.isAfter(start)
            if (bad) errors["end"] = if (allDay) "End date cannot be before start" else "End must be after start"
        }
        if (errors.isNotEmpty()) return Validated.fail(errors)
        val lines = mutableListOf("BEGIN:VCALENDAR", "VERSION:2.0", "PRODID:-//QR Studio//EN", "BEGIN:VEVENT", "UID:$uid", "DTSTAMP:${stamp.format(ICS_DT)}Z")
        if (allDay) {
            // DTEND for all-day events is exclusive.
            lines += "DTSTART;VALUE=DATE:${start!!.toLocalDate().format(ICS_D)}"
            lines += "DTEND;VALUE=DATE:${end!!.toLocalDate().plusDays(1).format(ICS_D)}"
        } else { lines += "DTSTART:${start!!.format(ICS_DT)}"; lines += "DTEND:${end!!.format(ICS_DT)}" }
        lines += "SUMMARY:${icsEscape(title.trim())}"
        if (location.isNotBlank()) lines += "LOCATION:${icsEscape(location.trim())}"
        if (description.isNotBlank()) lines += "DESCRIPTION:${icsEscape(description.trim())}"
        lines += "END:VEVENT"; lines += "END:VCALENDAR"
        return Validated.ok(lines.joinToString("\r\n") { fold(it) })
    }

    // ---------- Payment (UPI) ----------
    private val VPA = Regex("^[A-Za-z0-9.\\-_]{2,256}@[A-Za-z][A-Za-z0-9]{1,63}$")
    private val AMOUNT = Regex("^\\d{1,9}(\\.\\d{1,2})?$")
    fun upi(vpa: String, payee: String, amount: String, note: String): Validated<String> {
        val errors = linkedMapOf<String, String>()
        val v = vpa.trim()
        if (!VPA.matches(v)) errors["vpa"] = "Enter a valid UPI ID like name@bank"
        if (payee.isBlank()) errors["payee"] = "Enter the payee name" else if (payee.length > 99) errors["payee"] = "Payee name is too long"
        val a = amount.trim()
        if (a.isNotEmpty()) { if (!AMOUNT.matches(a) || a.toBigDecimal().signum() <= 0) errors["amount"] = "Enter a positive amount with at most 2 decimals" }
        if (note.length > 50) errors["note"] = "Note is at most 50 characters"
        if (errors.isNotEmpty()) return Validated.fail(errors)
        val q = mutableListOf("pa=${percentEncode(v).replace("%40", "@")}", "pn=${percentEncode(payee.trim())}")
        if (a.isNotEmpty()) { q += "am=${a.toBigDecimal().setScale(2).toPlainString()}"; q += "cu=INR" }
        if (note.isNotBlank()) q += "tn=${percentEncode(note.trim())}"
        return Validated.ok("upi://pay?" + q.joinToString("&"))
    }
}
