@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package app.qrstudio.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import app.qrstudio.domain.*
import app.qrstudio.ui.components.*
import app.qrstudio.ui.theme.Palette
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneOffset

fun iconFor(t: CodeType): ImageVector = when (t) {
    CodeType.WEBSITE -> Icons.Filled.Language; CodeType.TEXT -> Icons.Filled.TextFields; CodeType.WIFI -> Icons.Filled.Wifi
    CodeType.CONTACT -> Icons.Filled.Contacts; CodeType.PHONE -> Icons.Filled.Call; CodeType.EMAIL -> Icons.Filled.Email
    CodeType.LOCATION -> Icons.Filled.LocationOn; CodeType.EVENT -> Icons.Filled.Event; CodeType.PAYMENT -> Icons.Filled.CurrencyRupee
}
private fun blurb(t: CodeType) = when (t) {
    CodeType.WEBSITE -> "Link to any site"; CodeType.TEXT -> "Plain text or notes"; CodeType.WIFI -> "Share Wi-Fi access"
    CodeType.CONTACT -> "vCard business card"; CodeType.PHONE -> "Tap to call"; CodeType.EMAIL -> "Pre-filled email"
    CodeType.LOCATION -> "Map coordinates"; CodeType.EVENT -> "Calendar entry"; CodeType.PAYMENT -> "UPI payment request"
}

@Composable
fun CreateHubScreen(onType: (CodeType) -> Unit, onBarcode: () -> Unit) {
    var tab by remember { mutableIntStateOf(0) }
    ScreenColumn("Create") {
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
            listOf("QR code", "Barcode").forEachIndexed { i, l -> SegmentedButton(tab == i, { tab = i }, SegmentedButtonDefaults.itemShape(i, 2)) { Text(l) } }
        }
        if (tab == 0) {
            Text("What should the code contain?", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(bottom = 8.dp))
            val types = CodeType.entries
            types.chunked(2).forEach { row ->
                Row(Modifier.fillMaxWidth().padding(vertical = 5.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    row.forEach { t ->
                        GlassCard(Modifier.weight(1f), onClick = { onType(t) }) {
                            IconBadge(iconFor(t)); Spacer(Modifier.height(10.dp))
                            Text(t.label, style = MaterialTheme.typography.titleMedium); Text(blurb(t), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    if (row.size == 1) Spacer(Modifier.weight(1f))
                }
            }
        } else {
            GlassCard(Modifier.fillMaxWidth(), onClick = onBarcode) {
                IconBadge(Icons.Filled.ViewWeek); Spacer(Modifier.height(10.dp))
                Text("Barcode generator", style = MaterialTheme.typography.titleMedium)
                Text("Code 128, Code 39, EAN-13, EAN-8, UPC-A, UPC-E and ITF with check-digit validation.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Spacer(Modifier.height(24.dp))
    }
}

private class BuilderHolder { var f: () -> Validated<String> = { Validated.fail("x", "") } }

/** One screen, one form per type; "Continue" validates and hands the payload to the design studio. */
@Composable
fun FormScreen(type: CodeType, onBack: () -> Unit, onContinue: (CodeType, String, String) -> Unit) {
    var errors by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    val builder = remember { BuilderHolder() }
    var label by remember { mutableStateOf("") }
    ScreenColumn(type.label + " QR", onBack = onBack) {
        Spacer(Modifier.height(8.dp))
        when (type) {
            CodeType.WEBSITE -> { var u by remember { mutableStateOf("") }; var t by remember { mutableStateOf("") }
                AppField("Web address", u, { u = it }, error = errors["url"], keyboard = KeyboardType.Uri, placeholder = "example.com")
                AppField("Title (optional, for My Codes)", t, { t = it })
                builder.f = { label = t.ifBlank { u }; Payloads.website(u) } }
            CodeType.TEXT -> { var t by remember { mutableStateOf("") }; var d by remember { mutableStateOf("") }
                AppField("Text", t, { t = it }, error = errors["text"], singleLine = false, minLines = 4)
                Text("${t.length}/${Payloads.MAX_TEXT}", style = MaterialTheme.typography.bodySmall)
                AppField("Description (optional, for My Codes)", d, { d = it })
                builder.f = { label = d.ifBlank { t.take(30) }; Payloads.text(t) } }
            CodeType.WIFI -> { var s by remember { mutableStateOf("") }; var p by remember { mutableStateOf("") }; var sec by remember { mutableStateOf(Payloads.WifiSecurity.WPA) }; var h by remember { mutableStateOf(false) }
                AppField("Network name (SSID)", s, { s = it }, error = errors["ssid"])
                Text("Security", style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(top = 8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { Payloads.WifiSecurity.entries.forEach { Chip(if (it == Payloads.WifiSecurity.WPA) "WPA/WPA2/3" else if (it == Payloads.WifiSecurity.WEP) "WEP" else "Open", sec == it) { sec = it } } }
                if (sec != Payloads.WifiSecurity.NONE) AppField("Password", p, { p = it }, error = errors["password"], secret = true)
                Row(verticalAlignment = Alignment.CenterVertically) { Switch(h, { h = it }); Spacer(Modifier.width(10.dp)); Text("Hidden network") }
                Spacer(Modifier.height(8.dp))
                WarningBox(Risk.CAUTION, "Anyone who scans this code can join the network and see the password. Share it only with people you trust. Nothing is sent anywhere; it stays on this phone, and a saved copy is encrypted.")
                builder.f = { label = s; Payloads.wifi(s, sec, p, h) } }
            CodeType.CONTACT -> { var f by remember { mutableStateOf("") }; var l by remember { mutableStateOf("") }; var ph by remember { mutableStateOf("") }; var em by remember { mutableStateOf("") }
                var o by remember { mutableStateOf("") }; var w by remember { mutableStateOf("") }; var st by remember { mutableStateOf("") }; var ci by remember { mutableStateOf("") }
                var rg by remember { mutableStateOf("") }; var pc by remember { mutableStateOf("") }; var co by remember { mutableStateOf("") }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { AppField("First name", f, { f = it }, Modifier.weight(1f), errors["first"]); AppField("Last name", l, { l = it }, Modifier.weight(1f)) }
                AppField("Phone", ph, { ph = it }, error = errors["phone"], keyboard = KeyboardType.Phone)
                AppField("Email", em, { em = it }, error = errors["email"], keyboard = KeyboardType.Email)
                AppField("Organization", o, { o = it }); AppField("Website", w, { w = it }, error = errors["website"], keyboard = KeyboardType.Uri)
                SectionTitle("Address (optional)")
                AppField("Street", st, { st = it }); Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { AppField("City", ci, { ci = it }, Modifier.weight(1f)); AppField("State / region", rg, { rg = it }, Modifier.weight(1f)) }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { AppField("Postal code", pc, { pc = it }, Modifier.weight(1f)); AppField("Country", co, { co = it }, Modifier.weight(1f)) }
                builder.f = { label = listOf(f, l).filter { it.isNotBlank() }.joinToString(" ").ifBlank { o }; Payloads.contact(f, l, ph, em, o, w, st, ci, rg, pc, co) } }
            CodeType.PHONE -> { var p by remember { mutableStateOf("") }
                AppField("Phone number", p, { p = it }, error = errors["phone"], keyboard = KeyboardType.Phone, placeholder = "+91 98765 43210")
                builder.f = { label = p; Payloads.phone(p) } }
            CodeType.EMAIL -> { var t by remember { mutableStateOf("") }; var s by remember { mutableStateOf("") }; var b by remember { mutableStateOf("") }
                AppField("To", t, { t = it }, error = errors["to"], keyboard = KeyboardType.Email)
                AppField("Subject (optional)", s, { s = it }); AppField("Message (optional)", b, { b = it }, singleLine = false, minLines = 3)
                builder.f = { label = t; Payloads.email(t, s, b) } }
            CodeType.LOCATION -> { var la by remember { mutableStateOf("") }; var lo by remember { mutableStateOf("") }
                AppField("Latitude", la, { v -> if (v.contains(',') && lo.isEmpty()) { val p = v.split(','); la = p[0].trim(); lo = p.getOrElse(1) { "" }.trim() } else la = v }, error = errors["lat"], keyboard = KeyboardType.Decimal, placeholder = "12.9716")
                AppField("Longitude", lo, { lo = it }, error = errors["lon"], keyboard = KeyboardType.Decimal, placeholder = "77.5946")
                Text("Tip: paste \"lat, lon\" from a map into Latitude and it splits automatically.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                builder.f = { label = "$la, $lo"; Payloads.location(la, lo) } }
            CodeType.EVENT -> { var t by remember { mutableStateOf("") }; var loc by remember { mutableStateOf("") }; var d by remember { mutableStateOf("") }; var all by remember { mutableStateOf(false) }
                var s by remember { mutableStateOf<LocalDateTime?>(null) }; var e by remember { mutableStateOf<LocalDateTime?>(null) }
                AppField("Title", t, { t = it }, error = errors["title"])
                Row(verticalAlignment = Alignment.CenterVertically) { Switch(all, { all = it }); Spacer(Modifier.width(10.dp)); Text("All day") }
                DateTimeField("Starts", s, all, errors["start"]) { s = it; if (e == null) e = it?.plusHours(1) }
                DateTimeField("Ends", e, all, errors["end"]) { e = it }
                AppField("Location (optional)", loc, { loc = it }); AppField("Description (optional)", d, { d = it }, singleLine = false, minLines = 3)
                builder.f = { label = t; Payloads.event(t, s, e, all, loc, d) } }
            CodeType.PAYMENT -> { var v by remember { mutableStateOf("") }; var p by remember { mutableStateOf("") }; var a by remember { mutableStateOf("") }; var n by remember { mutableStateOf("") }
                AppField("UPI ID", v, { v = it }, error = errors["vpa"], placeholder = "name@bank", keyboard = KeyboardType.Email)
                AppField("Payee name", p, { p = it }, error = errors["payee"])
                AppField("Amount in INR (optional)", a, { a = it }, error = errors["amount"], keyboard = KeyboardType.Decimal)
                AppField("Note (optional)", n, { n = it }, error = errors["note"])
                WarningBox(Risk.INFO, "This only creates a payment request code. QR Studio never starts or confirms a payment; the payer's UPI app does.")
                builder.f = { label = p; Payloads.upi(v, p, a, n) } }
        }
        Spacer(Modifier.height(16.dp))
        GradientButton("Continue to design", {
            val r = builder.f(); errors = r.errors
            if (r.ok) onContinue(type, r.value!!, label.trim())
        }, Modifier.fillMaxWidth(), Icons.Filled.Brush)
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun DateTimeField(label: String, value: LocalDateTime?, allDay: Boolean, error: String?, onChange: (LocalDateTime?) -> Unit) {
    var showDate by remember { mutableStateOf(false) }; var showTime by remember { mutableStateOf(false) }
    var pendingDate by remember { mutableStateOf<LocalDate?>(null) }
    val fmt = remember(allDay) { java.time.format.DateTimeFormatter.ofPattern(if (allDay) "EEE, d MMM yyyy" else "EEE, d MMM yyyy  HH:mm") }
    OutlinedButton(onClick = { showDate = true }, Modifier.fillMaxWidth().padding(vertical = 4.dp), shape = androidx.compose.foundation.shape.RoundedCornerShape(14.dp)) {
        Text("$label: " + (value?.format(fmt) ?: "choose…"), Modifier.weight(1f))
    }
    if (error != null) Text(error, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
    if (showDate) {
        val st = rememberDatePickerState(initialSelectedDateMillis = (value?.toLocalDate() ?: LocalDate.now()).atStartOfDay().toInstant(ZoneOffset.UTC).toEpochMilli())
        DatePickerDialog(onDismissRequest = { showDate = false }, confirmButton = {
            TextButton(onClick = {
                showDate = false
                val d = st.selectedDateMillis?.let { Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate() }
                if (d != null) { if (allDay) onChange(d.atStartOfDay()) else { pendingDate = d; showTime = true } }
            }) { Text("OK") }
        }, dismissButton = { TextButton(onClick = { showDate = false }) { Text("Cancel") } }) { DatePicker(st) }
    }
    if (showTime) {
        val t = rememberTimePickerState(value?.hour ?: 9, value?.minute ?: 0, is24Hour = true)
        AlertDialog(onDismissRequest = { showTime = false }, title = { Text("Time") }, text = { TimePicker(t) },
            confirmButton = { TextButton(onClick = { showTime = false; pendingDate?.let { onChange(it.atTime(LocalTime.of(t.hour, t.minute))) } }) { Text("OK") } },
            dismissButton = { TextButton(onClick = { showTime = false }) { Text("Cancel") } })
    }
}
