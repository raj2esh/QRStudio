package app.qrstudio.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import app.qrstudio.data.Images
import app.qrstudio.domain.*
import app.qrstudio.ui.BarcodeViewModel
import app.qrstudio.ui.components.*

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BarcodeScreen(vm: BarcodeViewModel, onBack: () -> Unit, say: (String) -> Unit) {
    val st by vm.state.collectAsState()
    LaunchedEffect(st.message) { st.message?.let { say(it); vm.consumeMessage() } }
    ScreenColumn("Barcode generator", onBack = onBack) {
        Spacer(Modifier.height(8.dp))
        Text("Symbology", style = MaterialTheme.typography.labelMedium)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { BarcodeSymbology.entries.forEach { s -> Chip(s.label.substringBefore(" ("), st.sym == s) { vm.update { it.copy(sym = s) } } } }
        Text(st.sym.hint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(vertical = 6.dp))
        val numeric = st.sym != BarcodeSymbology.CODE_128 && st.sym != BarcodeSymbology.CODE_39
        AppField("Value", st.input, { v -> vm.update { it.copy(input = v) } }, error = st.error, keyboard = if (numeric) KeyboardType.Number else KeyboardType.Text)

        Text("Width: ${st.width} px", style = MaterialTheme.typography.labelMedium)
        Slider(st.width.toFloat(), { v -> vm.update { it.copy(width = (v / 50).toInt() * 50) } }, valueRange = 300f..2000f)
        Text("Bar height: ${st.height} px", style = MaterialTheme.typography.labelMedium)
        Slider(st.height.toFloat(), { v -> vm.update { it.copy(height = (v / 10).toInt() * 10) } }, valueRange = 80f..800f)
        Row(verticalAlignment = Alignment.CenterVertically) { Switch(st.showText, { b -> vm.update { it.copy(showText = b) } }); Spacer(Modifier.width(10.dp)); Text("Show human-readable text") }

        Spacer(Modifier.height(12.dp))
        if (st.image != null) {
            CodeImage(st.image, Modifier.fillMaxWidth(), "Barcode preview")
            Text("${st.image!!.width} × ${st.image!!.height} px (width rounded to whole bar widths so every bar is sharp)", style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 6.dp))
            if (st.content != st.input) WarningBox(Risk.INFO, "Check digit added: encoded value is ${st.content}")
            when (st.decodeOk) {
                true -> WarningBox(Risk.INFO, "Verified: decoding the generated bars returns the same value.")
                else -> WarningBox(Risk.DANGER, "Decode check failed for this size. Increase the width or height before using it.")
            }
            Spacer(Modifier.height(12.dp))
            GradientButton("Save to My Codes", { vm.save() }, Modifier.fillMaxWidth(), Icons.Filled.Bookmark)
            Spacer(Modifier.height(10.dp))
            val img = st.image!!; val content = st.content!!
            ExportPanel(content, st.sym.label.substringBefore(" ("), say) { ExportBundle(Images.png(img), null, st.decodeOk == true, content) }
        } else if (st.input.isEmpty()) EmptyState(androidx.compose.material.icons.Icons.Filled.Bookmark, "Enter a value", "The barcode appears here as you type.")
        Spacer(Modifier.height(32.dp))
    }
}
