@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package app.qrstudio.ui.screens

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.CalendarContract
import android.provider.ContactsContract
import android.provider.Settings
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import app.qrstudio.core.ScanFormats
import app.qrstudio.data.Images
import app.qrstudio.data.Sensitive
import app.qrstudio.domain.*
import app.qrstudio.ui.ScanViewModel
import app.qrstudio.ui.components.*
import java.text.DateFormat
import java.util.Date

private fun launch(ctx: Context, intent: Intent, say: (String) -> Unit) {
    try { ctx.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (e: ActivityNotFoundException) { say("No app on this phone can handle that") } catch (e: SecurityException) { say("Not allowed") }
}

@Composable
private fun Detail(label: String, value: String?) {
    if (value.isNullOrBlank()) return
    Column(Modifier.padding(vertical = 4.dp)) { Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant); Text(value, style = MaterialTheme.typography.bodyLarge) }
}

/** Shows a scan result. Nothing here acts without a tap, and anything that leaves the app asks for confirmation first. */
@Composable
fun ResultSheet(r: ScanViewModel.Result, onDismiss: () -> Unit, onCreate: () -> Unit, say: (String) -> Unit) = ResultSheetContent(r.hit.raw, r.hit.format, System.currentTimeMillis(), r.scanned, r.warnings, onDismiss, onCreate, say)

@Composable
fun ResultSheetContent(raw: String, format: String, time: Long, scanned: Scanned, warnings: List<Warning>, onDismiss: () -> Unit, onCreate: (() -> Unit)?, say: (String) -> Unit) {
    val ctx = LocalContext.current
    val ex = rememberExporter(say)
    var confirm by remember { mutableStateOf<Pair<String, () -> Unit>?>(null) }
    var showRaw by remember { mutableStateOf(false) }
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 28.dp)) {
            Text(ScanAnalysis.title(scanned), style = MaterialTheme.typography.headlineSmall)
            Text("${ScanFormats.pretty(format)} · ${DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(time))}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(10.dp))
            warnings.forEach { WarningBox(it.risk, it.message) }
            Spacer(Modifier.height(6.dp))
            GlassCard(Modifier.fillMaxWidth()) {
                when (scanned) {
                    is Scanned.Url -> { Detail("Destination", scanned.raw); Detail("Site", scanned.host) }
                    is Scanned.Wifi -> { Detail("Network", scanned.ssid); Detail("Security", scanned.security); Detail("Password", scanned.password?.let { "•".repeat(minOf(it.length, 12)) + " (hidden; use Copy password)" }); Detail("Hidden", if (scanned.hidden) "Yes" else null) }
                    is Scanned.Phone -> Detail("Number", scanned.number)
                    is Scanned.Sms -> { Detail("To", scanned.number); Detail("Message", scanned.body) }
                    is Scanned.Email -> { Detail("To", scanned.to); Detail("Subject", scanned.subject); Detail("Message", scanned.body) }
                    is Scanned.Geo -> Detail("Coordinates", "${scanned.lat}, ${scanned.lon}")
                    is Scanned.Contact -> { Detail("Name", scanned.name); Detail("Phone", scanned.phone); Detail("Email", scanned.email); Detail("Organization", scanned.org) }
                    is Scanned.Event -> { Detail("Title", scanned.title); Detail("Starts", scanned.start); Detail("Ends", scanned.end); Detail("Location", scanned.location) }
                    is Scanned.Upi -> { Detail("Pay to (UPI ID)", scanned.vpa); Detail("Payee name", scanned.payee); Detail("Amount", scanned.amount?.let { "₹$it" }); Detail("Note", scanned.note) }
                    is Scanned.Text -> Text(raw.take(4000), style = MaterialTheme.typography.bodyLarge)
                }
            }
            TextButton({ showRaw = !showRaw }) { Text(if (showRaw) "Hide raw content" else "Show raw content") }
            if (showRaw) Text(raw.take(4000), style = MaterialTheme.typography.bodySmall)

            SectionTitle("Actions")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilledTonalButton({ ex.copy(raw, sensitive = Sensitive.isSensitive(raw)) }, Modifier.weight(1f)) { Icon(Icons.Filled.ContentCopy, null); Spacer(Modifier.width(6.dp)); Text("Copy") }
                FilledTonalButton({ ctx.startActivity(Images.shareText(if (Sensitive.isSensitive(raw)) "Wi-Fi network: " + ((scanned as? Scanned.Wifi)?.ssid ?: "") else raw)) }, Modifier.weight(1f)) { Icon(Icons.Filled.Share, null); Spacer(Modifier.width(6.dp)); Text("Share") }
            }
            Spacer(Modifier.height(8.dp))
            when (scanned) {
                is Scanned.Url -> if (scanned.openable) GradientButton("Open link…", { confirm = "Open this address in your browser?\n\n${scanned.raw}" to { launch(ctx, Intent(Intent.ACTION_VIEW, Uri.parse(scanned.raw)), say) } }, Modifier.fillMaxWidth(), Icons.Filled.OpenInBrowser)
                is Scanned.Wifi -> { scanned.password?.let { p -> OutlinedButton({ ex.copy(p, "Wi-Fi password", sensitive = true) }, Modifier.fillMaxWidth()) { Text("Copy password") } }
                    OutlinedButton({ launch(ctx, Intent(Settings.ACTION_WIFI_SETTINGS), say) }, Modifier.fillMaxWidth()) { Text("Open Wi-Fi settings (you connect manually)") } }
                is Scanned.Phone -> OutlinedButton({ launch(ctx, Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + Uri.encode(scanned.number))), say) }, Modifier.fillMaxWidth()) { Text("Open dialer (does not call)") }
                is Scanned.Sms -> OutlinedButton({ launch(ctx, Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:" + Uri.encode(scanned.number))).putExtra("sms_body", scanned.body ?: ""), say) }, Modifier.fillMaxWidth()) { Text("Open message draft (does not send)") }
                is Scanned.Email -> OutlinedButton({ launch(ctx, Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:" + Uri.encode(scanned.to, "@"))).putExtra(Intent.EXTRA_SUBJECT, scanned.subject ?: "").putExtra(Intent.EXTRA_TEXT, scanned.body ?: ""), say) }, Modifier.fillMaxWidth()) { Text("Open email draft (does not send)") }
                is Scanned.Geo -> OutlinedButton({ launch(ctx, Intent(Intent.ACTION_VIEW, Uri.parse("geo:${scanned.lat},${scanned.lon}?q=${scanned.lat},${scanned.lon}")), say) }, Modifier.fillMaxWidth()) { Text("View on map") }
                is Scanned.Contact -> OutlinedButton({ launch(ctx, Intent(ContactsContract.Intents.Insert.ACTION).setDataAndType(ContactsContract.Contacts.CONTENT_URI, ContactsContract.Contacts.CONTENT_TYPE)
                    .putExtra(ContactsContract.Intents.Insert.NAME, scanned.name ?: "").putExtra(ContactsContract.Intents.Insert.PHONE, scanned.phone ?: "").putExtra(ContactsContract.Intents.Insert.EMAIL, scanned.email ?: "").putExtra(ContactsContract.Intents.Insert.COMPANY, scanned.org ?: ""), say) }, Modifier.fillMaxWidth()) { Text("Review and add contact") }
                is Scanned.Event -> OutlinedButton({ launch(ctx, Intent(Intent.ACTION_INSERT, CalendarContract.Events.CONTENT_URI).putExtra(CalendarContract.Events.TITLE, scanned.title ?: "").putExtra(CalendarContract.Events.EVENT_LOCATION, scanned.location ?: ""), say) }, Modifier.fillMaxWidth()) { Text("Review and add to calendar") }
                is Scanned.Upi -> OutlinedButton({ confirm = "Open a payment app with this request?\n\nPay to: ${scanned.vpa}\nAmount: ${scanned.amount ?: "(you enter it)"}\n\nNo money moves until you approve it inside that app." to { launch(ctx, Intent(Intent.ACTION_VIEW, Uri.parse(scanned.raw)), say) } }, Modifier.fillMaxWidth()) { Text("Open in a payment app…") }
                is Scanned.Text -> {}
            }
            if (onCreate != null) { Spacer(Modifier.height(8.dp)); OutlinedButton(onCreate, Modifier.fillMaxWidth()) { Icon(Icons.Filled.QrCode2, null); Spacer(Modifier.width(6.dp)); Text("Save as a QR code") } }
        }
    }
    confirm?.let { (msg, go) ->
        AlertDialog(onDismissRequest = { confirm = null }, title = { Text("Please confirm") }, text = { Text(msg) },
            confirmButton = { TextButton({ confirm = null; go() }) { Text("Continue") } }, dismissButton = { TextButton({ confirm = null }) { Text("Cancel") } })
    }
}
