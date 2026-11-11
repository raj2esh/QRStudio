@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.foundation.ExperimentalFoundationApi::class)

package app.qrstudio.ui.screens

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.background
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.qrstudio.data.AppSettings
import app.qrstudio.data.ThemeMode
import app.qrstudio.domain.*
import app.qrstudio.ui.LibraryViewModel
import app.qrstudio.ui.components.*
import app.qrstudio.ui.theme.*
import kotlinx.coroutines.launch

@Composable
fun HomeScreen(vm: LibraryViewModel, onScan: () -> Unit, onCreate: () -> Unit, onType: (CodeType) -> Unit, onBarcode: () -> Unit, onOpen: (String) -> Unit, onSeeAll: () -> Unit) {
    val codes by vm.codes.collectAsState()
    LaunchedEffect(Unit) { vm.refresh() }
    ScreenColumn {
        Spacer(Modifier.height(16.dp))
        Text("QR Studio", style = MaterialTheme.typography.displaySmall)
        Text("Create, scan and keep QR codes and barcodes. Everything stays on your phone.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(18.dp))
        GlassCard(Modifier.fillMaxWidth(), onClick = onScan, contentPadding = PaddingValues(22.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconBadge(Icons.Filled.QrCodeScanner, ScanBrush, 56); Spacer(Modifier.width(16.dp))
                Column(Modifier.weight(1f)) { Text("Scan QR / barcode", style = MaterialTheme.typography.titleLarge); Text("Live camera or an image", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                Icon(Icons.Filled.ChevronRight, null)
            }
        }
        Spacer(Modifier.height(10.dp))
        GlassCard(Modifier.fillMaxWidth(), onClick = onCreate, contentPadding = PaddingValues(22.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconBadge(Icons.Filled.AddBox, BrandBrush, 56); Spacer(Modifier.width(16.dp))
                Column(Modifier.weight(1f)) { Text("Create QR code", style = MaterialTheme.typography.titleLarge); Text("Nine content types, custom design", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                Icon(Icons.Filled.ChevronRight, null)
            }
        }
        SectionTitle("Quick actions")
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            listOf(CodeType.WEBSITE to "Link", CodeType.WIFI to "Wi-Fi", CodeType.CONTACT to "Contact", CodeType.PAYMENT to "UPI").forEach { (t, l) ->
                GlassCard(Modifier.weight(1f), onClick = { onType(t) }, contentPadding = PaddingValues(vertical = 14.dp, horizontal = 4.dp)) {
                    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) { Icon(iconFor(t), null, tint = MaterialTheme.colorScheme.primary); Spacer(Modifier.height(6.dp)); Text(l, style = MaterialTheme.typography.labelMedium) }
                }
            }
        }
        SectionTitle("Barcode tools")
        GlassCard(Modifier.fillMaxWidth(), onClick = onBarcode) {
            Row(verticalAlignment = Alignment.CenterVertically) { IconBadge(Icons.Filled.ViewWeek, ScanBrush); Spacer(Modifier.width(14.dp)); Column { Text("Barcode generator", style = MaterialTheme.typography.titleMedium); Text("Code 128 · Code 39 · EAN · UPC · ITF", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) } }
        }
        val favs = codes.filter { it.favorite }
        if (favs.isNotEmpty()) { SectionTitle("Favourites"); favs.take(3).forEach { c -> CodeRow(c, onOpen) } }
        SectionTitle("Recent codes")
        if (codes.isEmpty()) GlassCard(Modifier.fillMaxWidth()) { Text("Nothing saved yet. Codes you save appear here.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        else { codes.take(3).forEach { c -> CodeRow(c, onOpen) }; TextButton(onSeeAll) { Text("See all in My Codes") } }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun CodeRow(c: SavedCode, onOpen: (String) -> Unit) {
    GlassCard(Modifier.fillMaxWidth().padding(vertical = 4.dp), onClick = { onOpen(c.id) }, contentPadding = PaddingValues(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(if (c.kind == CodeKind.QR) Icons.Filled.QrCode2 else Icons.Filled.ViewWeek, null, tint = MaterialTheme.colorScheme.primary); Spacer(Modifier.width(12.dp))
            Text(c.name, Modifier.weight(1f), maxLines = 1, style = MaterialTheme.typography.titleMedium)
            if (c.favorite) Icon(Icons.Filled.Star, "Favourite", tint = Palette.Caution)
        }
    }
}

@Composable
fun SettingsScreen(vm: LibraryViewModel, onPrivacy: () -> Unit, say: (String) -> Unit) {
    val s by vm.settings.collectAsState()
    var confirm by remember { mutableStateOf<String?>(null) }
    ScreenColumn("Settings") {
        SectionTitle("Appearance")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { ThemeMode.entries.forEach { m -> Chip(m.name.lowercase().replaceFirstChar { it.uppercase() }, s.theme == m) { vm.setTheme(m) } } }
        SectionTitle("Creating")
        Text("Default error correction", style = MaterialTheme.typography.labelMedium)
        androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { EcLevel.entries.forEach { e -> Chip(e.label, s.defaultEc == e) { vm.setDefaultEc(e) } } }
        SectionTitle("Scanning and privacy")
        SwitchRow("Keep scan history", "Stores scanned results on this phone only. Wi-Fi passwords are encrypted.", s.historyEnabled) { vm.setHistory(it) }
        SwitchRow("Haptic feedback on scan", null, s.vibrate) { vm.setVibrate(it) }
        OutlinedButton({ confirm = "history" }, Modifier.fillMaxWidth().padding(top = 8.dp)) { Text("Clear scan history") }
        OutlinedButton({ confirm = "codes" }, Modifier.fillMaxWidth().padding(top = 8.dp)) { Text("Delete all saved codes") }
        TextButton(onPrivacy) { Icon(Icons.Filled.PrivacyTip, null); Spacer(Modifier.width(8.dp)); Text("Privacy policy") }
        SectionTitle("About")
        Text("QR Studio ${app.qrstudio.BuildConfig.VERSION_NAME}", style = MaterialTheme.typography.bodyMedium)
        Text("Works fully offline. No account, no tracking, no network access.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(32.dp))
    }
    confirm?.let { what ->
        AlertDialog(onDismissRequest = { confirm = null }, title = { Text(if (what == "history") "Clear scan history?" else "Delete all saved codes?") }, text = { Text("This cannot be undone.") },
            confirmButton = { TextButton({ if (what == "history") vm.clearHistory() else vm.clearAllCodes(); confirm = null; say("Done") }) { Text("Delete") } },
            dismissButton = { TextButton({ confirm = null }) { Text("Cancel") } })
    }
}

@Composable
private fun SwitchRow(title: String, body: String?, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) { Text(title, style = MaterialTheme.typography.bodyLarge); if (body != null) Text(body, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        Switch(checked, onChange)
    }
}

const val PRIVACY_TEXT = """QR Studio does not collect, upload or share any data.

• Everything you create, scan or save stays on your phone.
• The app has no internet permission, so it cannot send anything anywhere.
• There is no account, no analytics, no advertising and no tracking.
• The camera is used only while the Scan screen is open, to read codes on the device. Frames are never stored.
• Photos are read only when you choose them with the system picker, for scanning or as a logo.
• Saved codes and scan history are small files inside the app's private storage. Wi-Fi passwords in them are encrypted with a key held in the Android Keystore.
• Scanned links, phone numbers, emails, payments and Wi-Fi networks are never opened, dialled, sent, paid or joined automatically. You always confirm.
• Exported images go only where you save or share them.
• Deleting the app deletes all of its data. You can also clear history and saved codes in Settings.

Contact: see the Play Store listing."""

@Composable
fun PrivacyScreen(onBack: () -> Unit) = ScreenColumn("Privacy policy", onBack = onBack) { Spacer(Modifier.height(8.dp)); Text(PRIVACY_TEXT, style = MaterialTheme.typography.bodyLarge); Spacer(Modifier.height(32.dp)) }

private data class OnbPage(val icon: androidx.compose.ui.graphics.vector.ImageVector, val title: String, val body: String)

@Composable
fun OnboardingScreen(onDone: () -> Unit) {
    val pages = listOf(
        OnbPage(Icons.Filled.QrCode2, "Create any QR code", "Links, Wi-Fi, contacts, events, locations, UPI and more, with colours, shapes and a centre logo."),
        OnbPage(Icons.Filled.QrCodeScanner, "Scan safely", "Read QR codes and barcodes with the camera or from an image. Links and payments are never opened without your OK."),
        OnbPage(Icons.Filled.Lock, "Private by design", "No account, no tracking, no internet permission. Your codes live only on this phone.")
    )
    val state = rememberPagerState { pages.size }; val scope = rememberCoroutineScope()
    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(24.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) { TextButton(onDone) { Text("Skip") } }
        HorizontalPager(state, Modifier.weight(1f)) { i ->
            Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                IconBadge(pages[i].icon, if (i == 1) ScanBrush else BrandBrush, 112); Spacer(Modifier.height(32.dp))
                Text(pages[i].title, style = MaterialTheme.typography.headlineMedium, textAlign = TextAlign.Center); Spacer(Modifier.height(12.dp))
                Text(pages[i].body, style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Row(Modifier.fillMaxWidth().padding(vertical = 16.dp), horizontalArrangement = Arrangement.Center) {
            repeat(pages.size) { i -> Box(Modifier.padding(4.dp).size(if (i == state.currentPage) 24.dp else 8.dp, 8.dp).clip(CircleShape).background(if (i == state.currentPage) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline)) }
        }
        GradientButton(if (state.currentPage == pages.lastIndex) "Get started" else "Next", { if (state.currentPage == pages.lastIndex) onDone() else scope.launch { state.animateScrollToPage(state.currentPage + 1) } }, Modifier.fillMaxWidth())
    }
}
