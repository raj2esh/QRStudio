package app.qrstudio.ui.components

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.PersistableBundle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import app.qrstudio.data.ExportNaming
import app.qrstudio.data.Images
import kotlinx.coroutines.launch

class ExportBundle(val png: ByteArray, val svg: String?, val verified: Boolean, val payload: String)

class Exporter(private val context: Context, private val say: (String) -> Unit, private val createPng: (String) -> Unit, private val createSvg: (String) -> Unit) {
    var pending: ByteArray? = null
    fun copy(text: String, label: String = "QR Studio", sensitive: Boolean = false) {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val clip = ClipData.newPlainText(label, text)
        if (sensitive && Build.VERSION.SDK_INT >= 33) clip.description.extras = PersistableBundle().apply { putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true) }
        cm.setPrimaryClip(clip); say("Copied")
    }
    fun share(name: String, bytes: ByteArray, mime: String) = context.startActivity(Images.shareIntent(context, name, bytes, mime))
    suspend fun gallery(name: String, png: ByteArray) {
        if (Build.VERSION.SDK_INT < 29) { pending = png; createPng(name); return }
        if (Images.saveToGallery(context, name, png) != null) say("Saved to Pictures/QR Studio") else say("Could not save the image")
    }
    fun saveAsPng(name: String, png: ByteArray) { pending = png; createPng(name) }
    fun saveAsSvg(name: String, svg: String) { pending = svg.toByteArray(Charsets.UTF_8); createSvg(name) }
    suspend fun written(uri: Uri?) {
        val b = pending; pending = null
        if (uri == null || b == null) return
        say(if (Images.writeTo(context, uri, b)) "Saved" else "Could not save the file")
    }
}

@Composable
fun rememberExporter(say: (String) -> Unit): Exporter {
    val ctx = LocalContext.current; val scope = rememberCoroutineScope()
    lateinit var ex: Exporter
    val png = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("image/png")) { u -> scope.launch { ex.written(u) } }
    val svg = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("image/svg+xml")) { u -> scope.launch { ex.written(u) } }
    ex = remember { Exporter(ctx, say, { png.launch(it) }, { svg.launch(it) }) }
    return ex
}

/** Export buttons shared by the design studio and the saved-code screen. Warns before exporting an image that failed decode verification. */
@Composable
fun ExportPanel(baseName: String, kindLabel: String, say: (String) -> Unit, provider: suspend () -> ExportBundle?) {
    val scope = rememberCoroutineScope()
    val ex = rememberExporter(say)
    var confirm by remember { mutableStateOf<(suspend () -> Unit)?>(null) }
    var busy by remember { mutableStateOf(false) }
    fun run(op: suspend (ExportBundle) -> Unit) {
        scope.launch {
            busy = true; val b = provider(); busy = false
            if (b == null) { say("Could not generate the image"); return@launch }
            if (!b.verified) confirm = { op(b) } else op(b)
        }
    }
    fun png() = ExportNaming.fileName(baseName, kindLabel, "png", System.currentTimeMillis())
    fun svg() = ExportNaming.fileName(baseName, kindLabel, "svg", System.currentTimeMillis())
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilledTonalButton({ run { ex.share(png(), it.png, "image/png") } }, Modifier.weight(1f), enabled = !busy) { Icon(Icons.Filled.Share, null); Spacer(Modifier.width(6.dp)); Text("Share") }
            FilledTonalButton({ run { ex.gallery(png(), it.png) } }, Modifier.weight(1f), enabled = !busy) { Icon(Icons.Filled.Download, null); Spacer(Modifier.width(6.dp)); Text("Gallery") }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton({ run { ex.saveAsPng(png(), it.png) } }, Modifier.weight(1f), enabled = !busy) { Text("Save PNG…") }
            OutlinedButton({ run { b -> if (b.svg != null) ex.saveAsSvg(svg(), b.svg) else say("SVG is only available for QR codes") } }, Modifier.weight(1f), enabled = !busy) { Text("Save SVG…") }
        }
        OutlinedButton({ scope.launch { provider()?.let { ex.copy(it.payload, sensitive = app.qrstudio.data.Sensitive.isSensitive(it.payload)) } } }, Modifier.fillMaxWidth()) { Icon(Icons.Filled.ContentCopy, null); Spacer(Modifier.width(6.dp)); Text("Copy content as text") }
    }
    confirm?.let { op ->
        AlertDialog(onDismissRequest = { confirm = null }, title = { Text("This image may not scan") },
            text = { Text("Decoding the exported image did not return the original content. Change the colours, error correction or logo, or export anyway.") },
            confirmButton = { TextButton({ confirm = null; scope.launch { op() } }) { Text("Export anyway") } },
            dismissButton = { TextButton({ confirm = null }) { Text("Cancel") } })
    }
}
