@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package app.qrstudio.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.qrstudio.core.QrEngine
import app.qrstudio.data.CodeRenderer
import app.qrstudio.domain.*
import app.qrstudio.ui.CreateViewModel
import app.qrstudio.ui.components.*
import app.qrstudio.ui.theme.Palette

private data class Preset(val name: String, val fg: Int, val bg: Int, val grad: Int? = null)
private val PRESETS = listOf(
    Preset("Classic", 0xFF000000.toInt(), 0xFFFFFFFF.toInt()),
    Preset("Midnight", 0xFF0B1026.toInt(), 0xFFFFFFFF.toInt()),
    Preset("Violet", 0xFF5B3EE6.toInt(), 0xFFFFFFFF.toInt(), 0xFF2563EB.toInt()),
    Preset("Ocean", 0xFF0E4D92.toInt(), 0xFFEAF6FF.toInt(), 0xFF0891B2.toInt()),
    Preset("Forest", 0xFF14532D.toInt(), 0xFFF0FDF4.toInt()),
    Preset("Sunset", 0xFFB91C1C.toInt(), 0xFFFFF7ED.toInt(), 0xFF7C3AED.toInt()),
    Preset("Mono mint", 0xFF134E4A.toInt(), 0xFFCCFBF1.toInt())
)
private val SWATCHES = listOf(0xFF000000, 0xFF0B1026, 0xFF1E293B, 0xFF5B3EE6, 0xFF2563EB, 0xFF0891B2, 0xFF047857, 0xFFB91C1C, 0xFFC2410C, 0xFF7C3AED, 0xFFBE185D, 0xFFFFFFFF, 0xFFF1F5F9, 0xFFFFF7ED, 0xFFF0FDF4, 0xFFEAF6FF).map { it.toInt() }

private fun parseHex(s: String): Int? {
    val t = s.trim().removePrefix("#"); if (t.length != 6 || !t.all { it.isDigit() || it.lowercaseChar() in 'a'..'f' }) return null
    return (0xFF000000 or t.toLong(16)).toInt()
}
private fun hex(c: Int) = "#%06X".format(c and 0xFFFFFF)

@Composable
private fun ColorRow(label: String, value: Int, onPick: (Int) -> Unit) {
    var text by remember(value) { mutableStateOf(hex(value)) }
    Text(label, style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(top = 8.dp, bottom = 4.dp))
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(34.dp).clip(CircleShape).background(Color(value)).border(1.dp, MaterialTheme.colorScheme.outline, CircleShape))
        Spacer(Modifier.width(10.dp))
        OutlinedTextField(text, { text = it; parseHex(it)?.let(onPick) }, Modifier.width(130.dp), singleLine = true, isError = parseHex(text) == null, label = { Text("Hex") })
    }
    FlowRowSwatches(value, onPick)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FlowRowSwatches(selected: Int, onPick: (Int) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
        SWATCHES.forEach { c ->
            Box(Modifier.size(32.dp).clip(CircleShape).background(Color(c)).border(if (c == selected) 3.dp else 1.dp, if (c == selected) Palette.Cyan else MaterialTheme.colorScheme.outline, CircleShape)
                .clickable { onPick(c) }.semantics { contentDescription = "Colour ${hex(c)}" })
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DesignScreen(vm: CreateViewModel, onBack: () -> Unit, onSaved: () -> Unit, say: (String) -> Unit) {
    val st by vm.state.collectAsState()
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { vm.setLogo(it) }
    var showPayload by remember { mutableStateOf(false) }
    var maskWifi by remember { mutableStateOf(true) }
    LaunchedEffect(st.message) { st.message?.let { say(it); vm.consumeMessage() } }

    ScreenColumn("Design your QR", onBack = onBack) {
        Spacer(Modifier.height(4.dp))
        CodeImage(st.preview, Modifier.fillMaxWidth().padding(horizontal = 24.dp).aspectRatio(1f), "QR code preview")
        Spacer(Modifier.height(10.dp))
        when {
            st.error != null -> WarningBox(Risk.DANGER, st.error!!)
            st.verification is QrEngine.Verification.Ok -> WarningBox(Risk.INFO, "Verified: decoding this image gives back exactly the content you entered.")
            st.verification is QrEngine.Verification.Mismatch -> WarningBox(Risk.DANGER, "Decoding this design gives different content. Do not use it; change the design.")
            st.verification is QrEngine.Verification.Unreadable -> WarningBox(Risk.DANGER, "This design could not be decoded by our check, so it may not scan. Increase contrast, error correction, or simplify the style.")
        }
        st.warnings.forEach { WarningBox(Risk.CAUTION, it) }
        if (st.logoMissing) WarningBox(Risk.CAUTION, "The saved logo file is missing, so the code is shown without it. Pick the logo again.")

        AppField("Name (for My Codes)", st.name, vm::setName)

        GlassCard(Modifier.fillMaxWidth(), onClick = { showPayload = !showPayload }) {
            Row(verticalAlignment = Alignment.CenterVertically) { Text("What this code contains", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium); Icon(if (showPayload) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore, null) }
            if (showPayload) {
                val shown = if (st.type == CodeType.WIFI && maskWifi) st.payload.replace(Regex("(P:)[^;]*"), "$1••••") else st.payload
                Spacer(Modifier.height(8.dp)); Text(shown, style = MaterialTheme.typography.bodySmall)
                if (st.type == CodeType.WIFI) TextButton({ maskWifi = !maskWifi }) { Text(if (maskWifi) "Show password" else "Hide password") }
            }
        }

        SectionTitle("Colours")
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PRESETS.forEach { p -> Chip(p.name, st.style.foreground == p.fg && st.style.background == p.bg && st.style.gradientEnd == p.grad) { vm.setStyle { it.copy(foreground = p.fg, background = p.bg, gradientEnd = p.grad) } } }
        }
        ColorRow("Foreground", st.style.foreground) { c -> vm.setStyle { it.copy(foreground = c) } }
        ColorRow("Background", st.style.background) { c -> vm.setStyle { it.copy(background = c) } }
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 8.dp)) {
            Switch(st.style.gradientEnd != null, { on -> vm.setStyle { it.copy(gradientEnd = if (on) 0xFF2563EB.toInt() else null) } }); Spacer(Modifier.width(10.dp)); Text("Gradient foreground")
        }
        st.style.gradientEnd?.let { g -> ColorRow("Gradient end colour", g) { c -> vm.setStyle { it.copy(gradientEnd = c) } } }

        SectionTitle("Shape")
        Text("Dots", style = MaterialTheme.typography.labelMedium)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { DotStyle.entries.forEach { d -> Chip(d.label, st.style.dots == d) { vm.setStyle { it.copy(dots = d) } } } }
        Text("Corner eyes", style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(top = 8.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { CornerStyle.entries.forEach { c -> Chip(c.label, st.style.corners == c) { vm.setStyle { it.copy(corners = c) } } } }

        SectionTitle("Reliability")
        Text("Error correction", style = MaterialTheme.typography.labelMedium)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { EcLevel.entries.forEach { e -> Chip(e.label, st.style.ec == e) { vm.setStyle { it.copy(ec = e) } } } }
        Text("Quiet zone: ${st.style.quietZone} modules (minimum ${QrStyle.MIN_QUIET})", style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(top = 12.dp))
        Slider(st.style.quietZone.toFloat(), { v -> vm.setStyle { it.copy(quietZone = v.toInt().coerceIn(QrStyle.MIN_QUIET, QrStyle.MAX_QUIET)) } }, valueRange = QrStyle.MIN_QUIET.toFloat()..QrStyle.MAX_QUIET.toFloat(), steps = QrStyle.MAX_QUIET - QrStyle.MIN_QUIET - 1)
        Text("Export size", style = MaterialTheme.typography.labelMedium)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { QrStyle.SIZES.forEach { s -> Chip("$s px", st.style.sizePx == s) { vm.setStyle { it.copy(sizePx = s) } } } }

        SectionTitle("Centre logo")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton({ pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }) { Icon(Icons.Filled.Image, null); Spacer(Modifier.width(6.dp)); Text(if (st.logo != null) "Change logo" else "Add logo") }
            if (st.style.hasLogo || st.logo != null) TextButton({ vm.setLogo(null) }) { Text("Remove") }
        }
        if (st.style.hasLogo && st.style.ec != EcLevel.L) {
            val maxF = st.style.ec.maxLogoFraction
            Text("Logo size: ${(minOf(st.style.logoFraction, maxF) * 100).toInt()}% of width (max ${(maxF * 100).toInt()}% for ${st.style.ec.label})", style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(top = 8.dp))
            Slider(minOf(st.style.logoFraction, maxF).toFloat(), { v -> vm.setStyle { it.copy(logoFraction = v.toDouble()) } }, valueRange = 0.08f..maxF.toFloat())
            st.matrix?.let { m -> val lm = QrEngine.logoModules(m.size, st.style.ec, st.style.logoFraction); Text("Hides ${"%.1f".format(QrEngine.obscuredFraction(m.size, lm) * 100)}% of the symbol; correction can recover up to ${(st.style.ec.recovery * 100).toInt()}%.", style = MaterialTheme.typography.bodySmall) }
        }
        TextButton({ vm.reset() }, Modifier.padding(top = 8.dp)) { Icon(Icons.Filled.RestartAlt, null); Spacer(Modifier.width(6.dp)); Text("Reset design") }

        SectionTitle("Save and export")
        GradientButton("Save to My Codes", { vm.save() }, Modifier.fillMaxWidth(), Icons.Filled.Bookmark, enabled = st.error == null && st.preview != null)
        Spacer(Modifier.height(10.dp))
        ExportPanel(st.name.ifBlank { st.type.label }, st.type.label, say) {
            val r = vm.exportRender().getOrNull() ?: return@ExportPanel null
            ExportBundle(app.qrstudio.data.Images.png(r.image), r.matrix?.let { m -> CodeRenderer.svg(m, st.style, st.logo) }, r.verification is QrEngine.Verification.Ok, r.payload)
        }
        Spacer(Modifier.height(32.dp))
    }
}

