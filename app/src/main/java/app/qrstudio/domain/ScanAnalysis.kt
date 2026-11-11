package app.qrstudio.domain

import java.net.URI
import java.net.URLDecoder
import java.util.Locale

enum class Risk { INFO, CAUTION, DANGER }
data class Warning(val risk: Risk, val message: String)

/** What a scanned payload turned out to be. Everything is parsed defensively: payloads are untrusted input. */
sealed interface Scanned {
    val raw: String
    data class Url(override val raw: String, val scheme: String, val host: String?, val displayHost: String, val openable: Boolean) : Scanned
    data class Wifi(override val raw: String, val ssid: String, val security: String, val password: String?, val hidden: Boolean) : Scanned
    data class Phone(override val raw: String, val number: String) : Scanned
    data class Sms(override val raw: String, val number: String, val body: String?) : Scanned
    data class Email(override val raw: String, val to: String, val subject: String?, val body: String?) : Scanned
    data class Geo(override val raw: String, val lat: Double, val lon: Double) : Scanned
    data class Contact(override val raw: String, val name: String?, val phone: String?, val email: String?, val org: String?) : Scanned
    data class Event(override val raw: String, val title: String?, val start: String?, val end: String?, val location: String?) : Scanned
    data class Upi(override val raw: String, val vpa: String, val payee: String?, val amount: String?, val note: String?) : Scanned
    data class Text(override val raw: String) : Scanned
}

object ScanAnalysis {
    private val SHORTENERS = setOf("bit.ly", "tinyurl.com", "t.co", "goo.gl", "ow.ly", "is.gd", "buff.ly", "rebrand.ly", "cutt.ly", "shorturl.at", "tiny.cc", "rb.gy")
    private val RISKY_TLDS = setOf("zip", "mov", "tk", "ml", "ga", "cf", "gq")
    private val SAFE_OPEN = setOf("http", "https")

    fun classify(raw: String): Scanned {
        val t = raw.trim()
        val lower = t.lowercase(Locale.ROOT)
        return when {
            lower.startsWith("wifi:") -> parseWifi(t) ?: Scanned.Text(raw)
            lower.startsWith("tel:") -> Scanned.Phone(raw, t.substring(4))
            lower.startsWith("smsto:") || lower.startsWith("sms:") -> parseSms(t)
            lower.startsWith("mailto:") -> parseMailto(t)
            lower.startsWith("matmsg:") -> parseMatmsg(t)
            lower.startsWith("geo:") -> parseGeo(t) ?: Scanned.Text(raw)
            lower.startsWith("begin:vcard") -> parseVCard(t)
            lower.startsWith("begin:vcalendar") || lower.startsWith("begin:vevent") -> parseEvent(t)
            lower.startsWith("upi:") -> parseUpi(t) ?: Scanned.Text(raw)
            Regex("^[a-z][a-z0-9+.-]*://", RegexOption.IGNORE_CASE).containsMatchIn(t) || lower.startsWith("javascript:") || lower.startsWith("data:") || lower.startsWith("intent:") ->
                parseUrl(t)
            Regex("^(www\\.)[^\\s/]+\\.[a-z]{2,}(/\\S*)?$", RegexOption.IGNORE_CASE).matches(t) -> parseUrl("https://$t")
            else -> Scanned.Text(raw)
        }
    }

    private fun parseUrl(t: String): Scanned {
        val scheme = Regex("^([a-zA-Z][a-zA-Z0-9+.-]*):").find(t)?.groupValues?.get(1)?.lowercase(Locale.ROOT) ?: ""
        val host = try { URI(t).host } catch (e: Exception) { null }
        return Scanned.Url(t, scheme, host, host ?: t.take(80), scheme in SAFE_OPEN && host != null && t.none { it.isWhitespace() || it.isISOControl() })
    }

    private fun splitEsc(s: String): List<Pair<String, String>> {
        // Parses "K:v;K:v;;" with backslash escapes (Wi-Fi).
        val out = mutableListOf<Pair<String, String>>()
        val cur = StringBuilder(); val parts = mutableListOf<String>()
        var i = 0
        while (i < s.length) {
            val c = s[i]
            if (c == '\\' && i + 1 < s.length) { cur.append('\u0000').append(s[i + 1]); i += 2; continue }
            if (c == ';') { parts += cur.toString(); cur.setLength(0) } else cur.append(c)
            i++
        }
        if (cur.isNotEmpty()) parts += cur.toString()
        for (p in parts) {
            val k = p.indexOf(':'); if (k <= 0) continue
            out += p.substring(0, k).replace("\u0000", "") to p.substring(k + 1).replace("\u0000", "")
        }
        return out
    }
    private fun unquote(v: String) = if (v.length >= 2 && v.startsWith("\"") && v.endsWith("\"")) v.substring(1, v.length - 1) else v

    private fun parseWifi(t: String): Scanned.Wifi? {
        val kv = splitEsc(t.substring(5)).toMap()
        val ssid = kv["S"]?.let(::unquote) ?: return null
        return Scanned.Wifi(t, ssid, (kv["T"] ?: "nopass").uppercase(Locale.ROOT), kv["P"]?.let(::unquote)?.ifEmpty { null }, kv["H"].equals("true", true))
    }
    private fun query(q: String?): Map<String, String> = q?.split('&')?.mapNotNull { p -> val k = p.indexOf('='); if (k < 0) null else p.substring(0, k) to dec(p.substring(k + 1)) }?.toMap() ?: emptyMap()
    private fun dec(s: String) = try { URLDecoder.decode(s.replace("+", "%2B"), "UTF-8") } catch (e: Exception) { s }
    private fun parseMailto(t: String): Scanned.Email {
        val rest = t.substring(7); val qi = rest.indexOf('?')
        val to = dec(if (qi >= 0) rest.substring(0, qi) else rest)
        val q = query(if (qi >= 0) rest.substring(qi + 1) else null)
        return Scanned.Email(t, to, q["subject"], q["body"])
    }
    private fun parseMatmsg(t: String): Scanned.Email {
        val kv = t.substring(7).split(';').mapNotNull { p -> val k = p.indexOf(':'); if (k <= 0) null else p.substring(0, k).uppercase(Locale.ROOT) to p.substring(k + 1) }.toMap()
        return Scanned.Email(t, kv["TO"] ?: "", kv["SUB"], kv["BODY"])
    }
    private fun parseSms(t: String): Scanned.Sms {
        val rest = t.substring(t.indexOf(':') + 1)
        val ci = rest.indexOf(':'); val qi = rest.indexOf('?')
        return if (qi >= 0 && (ci < 0 || qi < ci)) Scanned.Sms(t, rest.substring(0, qi), query(rest.substring(qi + 1))["body"])
        else Scanned.Sms(t, if (ci >= 0) rest.substring(0, ci) else rest, if (ci >= 0) rest.substring(ci + 1) else null)
    }
    private fun parseGeo(t: String): Scanned.Geo? {
        val body = t.substring(4).substringBefore('?').substringBefore(';')
        val p = body.split(',')
        val lat = p.getOrNull(0)?.toDoubleOrNull() ?: return null
        val lon = p.getOrNull(1)?.toDoubleOrNull() ?: return null
        if (lat !in -90.0..90.0 || lon !in -180.0..180.0) return null
        return Scanned.Geo(t, lat, lon)
    }
    private fun unfold(t: String) = t.replace("\r\n ", "").replace("\n ", "").replace("\r\n\t", "")
    private fun field(lines: List<String>, name: String): String? =
        lines.firstOrNull { it.uppercase(Locale.ROOT).let { u -> u.startsWith("$name:") || u.startsWith("$name;") } }?.substringAfter(':')?.replace("\\n", "\n")?.replace("\\,", ",")?.replace("\\;", ";")?.replace("\\\\", "\\")
    private fun parseVCard(t: String): Scanned.Contact {
        val l = unfold(t).lines().map { it.trim() }
        val name = field(l, "FN") ?: field(l, "N")?.split(';')?.filter { it.isNotBlank() }?.reversed()?.joinToString(" ")
        return Scanned.Contact(t, name, field(l, "TEL"), field(l, "EMAIL"), field(l, "ORG"))
    }
    private fun parseEvent(t: String): Scanned.Event {
        val l = unfold(t).lines().map { it.trim() }
        return Scanned.Event(t, field(l, "SUMMARY"), field(l, "DTSTART"), field(l, "DTEND"), field(l, "LOCATION"))
    }
    private fun parseUpi(t: String): Scanned.Upi? {
        val q = query(t.substringAfter('?', ""))
        val vpa = q["pa"] ?: return null
        return Scanned.Upi(t, vpa, q["pn"], q["am"], q["tn"])
    }

    // ---------- Risk assessment ----------
    fun warnings(s: Scanned): List<Warning> {
        val w = mutableListOf<Warning>()
        when (s) {
            is Scanned.Url -> {
                if (s.scheme !in SAFE_OPEN) w += Warning(Risk.DANGER, "This is a \"${s.scheme.ifEmpty { "unknown" }}:\" link, not a normal web address. QR Studio will not open it.")
                else {
                    if (s.scheme == "http") w += Warning(Risk.CAUTION, "Not encrypted (http). Anything you type on that page could be read by others.")
                    val host = s.host ?: ""
                    if (host.contains("xn--")) w += Warning(Risk.CAUTION, "The address uses look-alike (international) characters. Check it carefully.")
                    if (Regex("^\\d{1,3}(\\.\\d{1,3}){3}$").matches(host)) w += Warning(Risk.CAUTION, "The address is a raw IP number, not a named website.")
                    if (SHORTENERS.any { host.equals(it, true) }) w += Warning(Risk.CAUTION, "Shortened link: the real destination is hidden until opened.")
                    if (host.substringAfterLast('.').lowercase(Locale.ROOT) in RISKY_TLDS) w += Warning(Risk.CAUTION, "This domain ending is often used for scams.")
                    if (s.raw.substringAfter("://").substringBefore('/').contains('@')) w += Warning(Risk.DANGER, "The link contains a hidden user part (before @). The real site is different from what it looks like.")
                    if (s.raw.length > 300) w += Warning(Risk.CAUTION, "Very long link.")
                    if (host.count { it == '.' } >= 4) w += Warning(Risk.CAUTION, "Unusually many subdomains.")
                }
            }
            is Scanned.Wifi -> w += Warning(Risk.CAUTION, "Joining a network lets its owner see unencrypted traffic. Only join networks you trust. QR Studio never connects automatically.")
            is Scanned.Upi -> w += Warning(Risk.DANGER, "This is a payment request. Check the payee and amount. Scams often use QR codes to ask you to PAY, not to receive money.")
            is Scanned.Sms -> w += Warning(Risk.CAUTION, "Opens a message draft only; nothing is sent until you press send.")
            is Scanned.Phone -> w += Warning(Risk.INFO, "Opens the dialer only; the call is not placed until you press call.")
            else -> {}
        }
        return w
    }

    fun title(s: Scanned): String = when (s) {
        is Scanned.Url -> "Website"; is Scanned.Wifi -> "Wi-Fi network"; is Scanned.Phone -> "Phone number"; is Scanned.Sms -> "Text message"
        is Scanned.Email -> "Email"; is Scanned.Geo -> "Location"; is Scanned.Contact -> "Contact"; is Scanned.Event -> "Calendar event"
        is Scanned.Upi -> "Payment request"; is Scanned.Text -> "Text"
    }
}
