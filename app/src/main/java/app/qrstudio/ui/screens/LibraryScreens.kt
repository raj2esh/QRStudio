@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package app.qrstudio.ui.screens

import android.util.LruCache
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.unit.dp
import app.qrstudio.core.QrEngine
import app.qrstudio.core.RenderedImage
import app.qrstudio.core.ScanFormats
import app.qrstudio.data.CodeRenderer
import app.qrstudio.data.Sensitive
import app.qrstudio.data.Images
import app.qrstudio.domain.*
import app.qrstudio.ui.LibraryViewModel
import app.qrstudio.ui.components.*
import app.qrstudio.ui.theme.Palette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.DateFormat
import java.util.Date

private val thumbCache = LruCache<String, RenderedImage>(64)

/** Renders a saved code from its spec. [full] = export size. Returns image + QR verification (QR only). */
suspend fun renderSaved(vm: LibraryViewModel, code: SavedCode, full: Boolean): CodeRenderer.Output? = withContext(Dispatchers.Default) {
    if (code.unreadable) return@withContext null
    if (code.kind == CodeKind.QR) {
        val logo = vm.logoFor(code)
        val style = if (full) code.style else code.style.copy(sizePx = 384)
        CodeRenderer.renderQr(code.payload, style, logo).getOrNull()
    } else {
        val sym = runCatching { BarcodeSymbology.valueOf(code.subtype) }.getOrNull() ?: return@withContext null
        CodeRenderer.renderBarcode(sym, code.payload, code.barcodeWidth, code.barcodeHeight, code.showText).getOrNull()?.let {
            CodeRenderer.Output(it, null, code.payload, null)
        }
    }
}

@Composable
private fun Thumb(vm: LibraryViewModel, code: SavedCode) {
    val key = "${code.id}:${code.updatedAt}"
    val img by produceState(thumbCache.get(key), key) { if (value == null) { value = renderSaved(vm, code, false)?.image?.also { thumbCache.put(key, it) } } }
    Box(Modifier.size(64.dp).clip(RoundedCornerShape(12.dp)).background(Color.White), contentAlignment = Alignment.Center) {
        val b = remember(img) { img?.let { Images.toBitmap(it).asImageBitmap() } }
        if (b != null) androidx.compose.foundation.Image(b, null, Modifier.fillMaxSize().padding(4.dp), filterQuality = FilterQuality.None)
        else if (code.unreadable) Icon(Icons.Filled.LockReset, "Unavailable", tint = Palette.Danger) else CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
    }
}

@Composable
fun CodesScreen(vm: LibraryViewModel, onOpen: (String) -> Unit, onOpenScan: (ScanRecord) -> Unit) {
    var tab by remember { mutableIntStateOf(0) }
    val codes by vm.visibleCodes.collectAsState(); val hist by vm.visibleHistory.collectAsState()
    val query by vm.query.collectAsState(); val favOnly by vm.favoritesOnly.collectAsState(); val report by vm.report.collectAsState()
    val settings by vm.settings.collectAsState()
    var confirmClear by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { vm.refresh() }
    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        Text("My Codes", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(start = 20.dp, top = 12.dp, bottom = 8.dp))
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
            listOf("Saved codes", "Scan history").forEachIndexed { i, l -> SegmentedButton(tab == i, { tab = i }, SegmentedButtonDefaults.itemShape(i, 2)) { Text(l) } }
        }
        OutlinedTextField(query, { vm.query.value = it }, Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), singleLine = true, placeholder = { Text("Search") },
            leadingIcon = { Icon(Icons.Filled.Search, null) }, shape = RoundedCornerShape(14.dp))
        if (report.resetCorruptFile) WarningBox(Risk.CAUTION, "The saved-codes file was damaged and had to be reset.")
        else if (report.skippedEntries > 0) WarningBox(Risk.CAUTION, "${report.skippedEntries} damaged entr${if (report.skippedEntries == 1) "y was" else "ies were"} skipped.")
        if (tab == 0) {
            Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) { Chip("Favourites only", favOnly) { vm.favoritesOnly.value = !favOnly } }
            if (codes.isEmpty()) EmptyState(Icons.Filled.QrCode2, if (query.isBlank() && !favOnly) "No saved codes yet" else "No matches", "Codes you save from Create appear here.")
            LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items(codes, key = { it.id }) { c ->
                    GlassCard(Modifier.fillMaxWidth(), onClick = { onOpen(c.id) }, contentPadding = PaddingValues(10.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Thumb(vm, c); Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(c.name, style = MaterialTheme.typography.titleMedium, maxLines = 1)
                                Text(if (c.kind == CodeKind.QR) "QR · " + (runCatching { CodeType.valueOf(c.subtype).label }.getOrDefault(c.subtype)) else "Barcode · " + (runCatching { BarcodeSymbology.valueOf(c.subtype).label }.getOrDefault(c.subtype)), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                if (c.unreadable) Text("Unavailable: secure storage was reset", style = MaterialTheme.typography.bodySmall, color = Palette.Danger)
                            }
                            IconButton({ vm.favorite(c.id, !c.favorite) }) { Icon(if (c.favorite) Icons.Filled.Star else Icons.Outlined.StarBorder, if (c.favorite) "Remove favourite" else "Add favourite", tint = if (c.favorite) Palette.Caution else MaterialTheme.colorScheme.onSurfaceVariant) }
                        }
                    }
                }
            }
        } else {
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(if (settings.historyEnabled) "History is on" else "History is off (change in Settings)", Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (hist.isNotEmpty()) TextButton({ confirmClear = true }) { Text("Clear all") }
            }
            if (hist.isEmpty()) EmptyState(Icons.Filled.History, "No scans yet", "Scanned codes appear here while history is on.")
            LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items(hist, key = { it.id }) { r ->
                    GlassCard(Modifier.fillMaxWidth(), onClick = { onOpenScan(r) }, contentPadding = PaddingValues(12.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                val label = if (r.unreadable) "Unavailable (secure storage reset)" else if (Sensitive.isSensitive(r.payload)) "Wi-Fi network " + ((ScanAnalysis.classify(r.payload) as? Scanned.Wifi)?.ssid ?: "") else r.payload
                                Text(label, maxLines = 2, style = MaterialTheme.typography.bodyLarge)
                                Text("${ScanFormats.pretty(r.format)} · ${DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(r.timestamp))}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            IconButton({ vm.deleteHistory(r.id) }) { Icon(Icons.Filled.Delete, "Delete entry") }
                        }
                    }
                }
            }
        }
    }
    if (confirmClear) AlertDialog(onDismissRequest = { confirmClear = false }, title = { Text("Clear scan history?") }, text = { Text("This removes every scan from this phone.") },
        confirmButton = { TextButton({ vm.clearHistory(); confirmClear = false }) { Text("Clear") } }, dismissButton = { TextButton({ confirmClear = false }) { Text("Cancel") } })
}

@Composable
fun CodeDetailScreen(vm: LibraryViewModel, id: String, onBack: () -> Unit, onEdit: (SavedCode) -> Unit, say: (String) -> Unit) {
    val all by vm.codes.collectAsState()
    val code = all.firstOrNull { it.id == id }
    var out by remember { mutableStateOf<CodeRenderer.Output?>(null) }
    var rename by remember { mutableStateOf(false) }; var del by remember { mutableStateOf(false) }
    LaunchedEffect(code) { out = code?.let { renderSaved(vm, it, false) } }
    if (code == null) { ScreenColumn("Code", onBack = onBack) { EmptyState(Icons.Filled.ErrorOutline, "This code no longer exists", "It may have been deleted.") }; return }
    ScreenColumn(code.name, onBack = onBack, actions = {
        IconButton({ vm.favorite(code.id, !code.favorite) }) { Icon(if (code.favorite) Icons.Filled.Star else Icons.Outlined.StarBorder, "Favourite") }
        IconButton({ rename = true }) { Icon(Icons.Filled.Edit, "Rename") }
        IconButton({ del = true }) { Icon(Icons.Filled.Delete, "Delete") }
    }) {
        Spacer(Modifier.height(8.dp))
        if (code.unreadable) WarningBox(Risk.DANGER, "This code's content was stored encrypted and cannot be read because the secure key was reset. Delete it and create it again.")
        else {
            CodeImage(out?.image, Modifier.fillMaxWidth().padding(horizontal = if (code.kind == CodeKind.QR) 24.dp else 0.dp).then(if (code.kind == CodeKind.QR) Modifier.aspectRatio(1f) else Modifier))
            Spacer(Modifier.height(8.dp))
            Text(if (Sensitive.isSensitive(code.payload)) "Wi-Fi content hidden. Use Copy content as text to copy it." else code.payload, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(12.dp))
            if (code.kind == CodeKind.QR) GradientButton("Edit design / recreate", { onEdit(code) }, Modifier.fillMaxWidth(), Icons.Filled.Brush)
            Spacer(Modifier.height(12.dp))
            ExportPanel(code.name, if (code.kind == CodeKind.QR) CodeType.valueOf(code.subtype).label else "Barcode", say) {
                val o = renderSaved(vm, code, true) ?: return@ExportPanel null
                val ok = o.verification?.let { it is QrEngine.Verification.Ok } ?: (code.kind == CodeKind.BARCODE)
                ExportBundle(Images.png(o.image), o.matrix?.let { m -> CodeRenderer.svg(m, code.style, vm.logoFor(code)) }, ok, code.payload)
            }
        }
        Spacer(Modifier.height(32.dp))
    }
    if (rename) { var t by remember { mutableStateOf(code.name) }
        AlertDialog(onDismissRequest = { rename = false }, title = { Text("Rename") }, text = { OutlinedTextField(t, { t = it }, singleLine = true) },
            confirmButton = { TextButton({ vm.rename(code.id, t); rename = false }) { Text("Save") } }, dismissButton = { TextButton({ rename = false }) { Text("Cancel") } }) }
    if (del) AlertDialog(onDismissRequest = { del = false }, title = { Text("Delete this code?") }, text = { Text("It will be removed from My Codes. Images you already exported are not affected.") },
        confirmButton = { TextButton({ vm.delete(code.id); del = false; onBack() }) { Text("Delete") } }, dismissButton = { TextButton({ del = false }) { Text("Cancel") } })
}
