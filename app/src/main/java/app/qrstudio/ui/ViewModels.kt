package app.qrstudio.ui

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import app.qrstudio.QrStudioApp
import app.qrstudio.core.*
import app.qrstudio.data.*
import app.qrstudio.domain.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

abstract class BaseVm(app: Application) : AndroidViewModel(app) {
    protected val c get() = (getApplication<QrStudioApp>()).container
    protected val ctx get() = getApplication<QrStudioApp>()
}

/** Holds the code being designed: content from a form, look from the studio, and the verified render. */
class CreateViewModel(app: Application) : BaseVm(app) {
    data class State(
        val type: CodeType = CodeType.TEXT, val payload: String = "", val name: String = "",
        val style: QrStyle = QrStyle(), val logo: LogoBitmap? = null, val logoMissing: Boolean = false,
        val preview: RenderedImage? = null, val matrix: QrMatrix? = null,
        val verification: QrEngine.Verification? = null, val error: String? = null, val warnings: List<String> = emptyList(),
        val busy: Boolean = false, val savedId: String? = null, val message: String? = null
    )
    private val _s = MutableStateFlow(State()); val state = _s.asStateFlow()
    private var job: Job? = null
    private var editingId: String? = null

    fun start(type: CodeType, payload: String, name: String) {
        editingId = null
        _s.value = State(type = type, payload = payload, name = name, style = QrStyle(ec = EcLevel.M))
        viewModelScope.launch { _s.update { it.copy(style = it.style.copy(ec = c.settings.flow.first().defaultEc)) }; rerender() }
    }
    /** Re-open a saved code in the studio. */
    fun startFrom(saved: SavedCode) {
        editingId = saved.id
        _s.value = State(type = runCatching { CodeType.valueOf(saved.subtype) }.getOrDefault(CodeType.TEXT), payload = saved.payload, name = saved.name, style = saved.style, savedId = saved.id)
        viewModelScope.launch {
            val logo = if (saved.style.hasLogo) c.logos.load(saved.id) else null
            _s.update { it.copy(logo = logo, logoMissing = saved.style.hasLogo && logo == null) }
            rerender()
        }
    }
    fun setName(n: String) = _s.update { it.copy(name = n) }
    fun setStyle(f: (QrStyle) -> QrStyle) { _s.update { it.copy(style = f(it.style), message = null) }; rerender() }
    fun reset() = setStyle { QrStyle(ec = it.ec, hasLogo = false).copy(sizePx = it.sizePx) }.also { _s.update { s -> s.copy(logo = null, logoMissing = false) } }
    fun setLogo(uri: Uri?) {
        if (uri == null) { _s.update { it.copy(logo = null, logoMissing = false) }; setStyle { it.copy(hasLogo = false) }; return }
        viewModelScope.launch {
            val l = withContext(Dispatchers.IO) { Images.logoFromUri(ctx, uri) }
            if (l == null) { _s.update { it.copy(message = "Could not read that image") }; return@launch }
            _s.update { it.copy(logo = l, logoMissing = false) }
            setStyle { it.copy(hasLogo = true, ec = if (it.ec == EcLevel.L || it.ec == EcLevel.M) EcLevel.Q else it.ec, logoFraction = minOf(it.logoFraction, 0.22)) }
        }
    }

    private fun rerender() {
        job?.cancel()
        job = viewModelScope.launch {
            delay(120) // coalesce slider drags
            val st = _s.value
            _s.update { it.copy(busy = true) }
            val r = withContext(Dispatchers.Default) {
                val preview = st.style.copy(sizePx = minOf(st.style.sizePx, 768))
                CodeRenderer.renderQr(st.payload, preview, st.logo)
            }
            r.onSuccess { o ->
                _s.update { it.copy(preview = o.image, matrix = o.matrix, verification = o.verification, error = null, busy = false,
                    warnings = QrEngine.designWarnings(it.style, o.matrix?.size)) }
            }.onFailure { e -> _s.update { it.copy(preview = null, matrix = null, verification = null, error = e.message, busy = false) } }
        }
    }

    /** Full-resolution render used for export; verified again at the exported size. */
    suspend fun exportRender(): Result<CodeRenderer.Output> {
        val st = _s.value
        return withContext(Dispatchers.Default) { CodeRenderer.renderQr(st.payload, st.style, st.logo) }
    }
    fun save() {
        val st = _s.value
        viewModelScope.launch {
            val id = editingId ?: CodeLibrary.newId()
            val saved = c.library.save(SavedCode(id, CodeKind.QR, st.type.name, st.name.ifBlank { st.type.label }, st.payload, false, 0, 0, st.style))
            if (st.style.hasLogo && st.logo != null) c.logos.save(saved.id, st.logo)
            editingId = saved.id
            _s.update { it.copy(savedId = saved.id, message = "Saved to My Codes") }
        }
    }
    fun consumeMessage() = _s.update { it.copy(message = null) }
}

class BarcodeViewModel(app: Application) : BaseVm(app) {
    data class State(
        val sym: BarcodeSymbology = BarcodeSymbology.CODE_128, val input: String = "", val width: Int = 800, val height: Int = 260,
        val showText: Boolean = true, val image: RenderedImage? = null, val content: String? = null, val error: String? = null,
        val decodeOk: Boolean? = null, val message: String? = null
    )
    private val _s = MutableStateFlow(State()); val state = _s.asStateFlow()
    fun update(f: (State) -> State) { _s.update(f); regenerate() }
    private fun regenerate() {
        val st = _s.value
        if (st.input.isEmpty()) { _s.update { it.copy(image = null, content = null, error = null, decodeOk = null) }; return }
        val v = Barcodes.validate(st.sym, st.input)
        if (!v.ok) { _s.update { it.copy(image = null, content = null, error = v.errors.values.first(), decodeOk = null) }; return }
        val content = v.value!!
        CodeRenderer.renderBarcode(st.sym, content, st.width, st.height, st.showText)
            .onSuccess { img ->
                // Verify by decoding the bars (the text strip is ignored by the 1-D decoder).
                val barsOnly = RenderedImage(img.width, st.height, img.argb.copyOf(img.width * st.height))
                val dec = BarcodeEngine.decode(barsOnly)
                _s.update { it.copy(image = img, content = content, error = null, decodeOk = dec?.second == content) }
            }
            .onFailure { e -> _s.update { it.copy(image = null, content = null, error = e.message ?: "Cannot encode this value", decodeOk = null) } }
    }
    fun save() {
        val st = _s.value; val content = st.content ?: return
        viewModelScope.launch {
            c.library.save(SavedCode(CodeLibrary.newId(), CodeKind.BARCODE, st.sym.name, "${st.sym.label} $content", content, false, 0, 0, QrStyle(), st.showText, st.width, st.height))
            _s.update { it.copy(message = "Saved to My Codes") }
        }
    }
    fun consumeMessage() = _s.update { it.copy(message = null) }
}

class ScanViewModel(app: Application) : BaseVm(app) {
    data class Result(val hit: ScanHit, val scanned: Scanned, val warnings: List<Warning>, val savedToHistory: Boolean)
    private val _result = MutableStateFlow<Result?>(null); val result = _result.asStateFlow()
    private val _note = MutableStateFlow<String?>(null); val note = _note.asStateFlow()
    private var lastRaw: String? = null; private var lastAt = 0L

    fun onHit(h: ScanHit) {
        val now = System.currentTimeMillis()
        if (h.raw == lastRaw && now - lastAt < 3000) return // duplicate frame
        lastRaw = h.raw; lastAt = now
        show(h)
    }
    fun show(h: ScanHit) {
        viewModelScope.launch {
            val s = ScanAnalysis.classify(h.raw)
            val histOn = c.settings.flow.first().historyEnabled
            if (histOn) c.history.add(h.raw, h.format)
            _result.value = Result(h, s, ScanAnalysis.warnings(s), histOn)
        }
    }
    fun dismiss() { _result.value = null; lastRaw = null }
    fun scanImage(uri: Uri) {
        viewModelScope.launch {
            val hits = ImageScanner.scan(ctx, uri)
            if (hits.isEmpty()) _note.value = "No QR code or barcode found in that image" else show(hits.first())
        }
    }
    fun clearNote() { _note.value = null }
    /** Saves a scanned text/URL as a new QR code design. */
    fun asCreateDraft(r: Result): Pair<CodeType, String> = draftFor(r.scanned, r.hit.raw)
    companion object {
      fun draftFor(scanned: Scanned, raw: String): Pair<CodeType, String> {
        val t = when (scanned) {
            is Scanned.Url -> CodeType.WEBSITE; is Scanned.Wifi -> CodeType.WIFI; is Scanned.Phone -> CodeType.PHONE; is Scanned.Email -> CodeType.EMAIL
            is Scanned.Geo -> CodeType.LOCATION; is Scanned.Contact -> CodeType.CONTACT; is Scanned.Event -> CodeType.EVENT; is Scanned.Upi -> CodeType.PAYMENT; else -> CodeType.TEXT
        }
        return t to raw
      }
    }
}

class LibraryViewModel(app: Application) : BaseVm(app) {
    private val _codes = MutableStateFlow<List<SavedCode>>(emptyList()); val codes = _codes.asStateFlow()
    private val _history = MutableStateFlow<List<ScanRecord>>(emptyList()); val history = _history.asStateFlow()
    val query = MutableStateFlow(""); val favoritesOnly = MutableStateFlow(false)
    private val _report = MutableStateFlow(LoadReport()); val report = _report.asStateFlow()
    val settings = c.settings.flow.stateIn(viewModelScope, SharingStarted.Eagerly, AppSettings())

    val visibleCodes = combine(_codes, query, favoritesOnly) { l, q, f ->
        l.filter { (!f || it.favorite) && (q.isBlank() || it.name.contains(q, true) || (!Sensitive.isSensitive(it.payload) && it.payload.contains(q, true)) || it.subtype.contains(q, true)) }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val visibleHistory = combine(_history, query) { l, q -> l.filter { q.isBlank() || (!Sensitive.isSensitive(it.payload) && it.payload.contains(q, true)) || it.format.contains(q, true) } }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    init { refresh() }
    fun refresh() = viewModelScope.launch { _codes.value = c.library.all(); _report.value = c.library.lastReport; _history.value = c.history.all() }
    fun rename(id: String, n: String) = viewModelScope.launch { c.library.rename(id, n); refresh() }
    fun favorite(id: String, f: Boolean) = viewModelScope.launch { c.library.setFavorite(id, f); refresh() }
    fun delete(id: String) = viewModelScope.launch { c.library.delete(id); c.logos.delete(id); refresh() }
    fun deleteHistory(id: String) = viewModelScope.launch { c.history.delete(id); refresh() }
    fun clearHistory() = viewModelScope.launch { c.history.clear(); refresh() }
    fun clearAllCodes() = viewModelScope.launch { _codes.value.forEach { c.logos.delete(it.id) }; c.library.clear(); refresh() }
    fun setTheme(t: ThemeMode) = viewModelScope.launch { c.settings.setTheme(t) }
    fun setHistory(b: Boolean) = viewModelScope.launch { c.settings.setHistory(b) }
    fun setVibrate(b: Boolean) = viewModelScope.launch { c.settings.setVibrate(b) }
    fun setDefaultEc(e: EcLevel) = viewModelScope.launch { c.settings.setDefaultEc(e) }
    fun finishOnboarding() = viewModelScope.launch { c.settings.setOnboardingDone() }
    suspend fun logoFor(code: SavedCode) = if (code.style.hasLogo) c.logos.load(code.id) else null
}
