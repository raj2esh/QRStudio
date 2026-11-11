package app.qrstudio

import android.app.Application
import android.content.Context
import app.qrstudio.data.*
import java.io.File

/** Manual dependency graph: everything is local files and DataStore. No database, no network. */
class AppContainer(context: Context) {
    val codec: SecretCodec = KeystoreCodec()
    val settings = SettingsStore(context)
    val library = CodeLibrary(File(context.filesDir, "codes.json"), codec)
    val history = HistoryStore(File(context.filesDir, "history.json"), codec)
    val logos = LogoStore(File(context.filesDir, "logos"))
}

class QrStudioApp : Application() {
    lateinit var container: AppContainer
    override fun onCreate() { super.onCreate(); container = AppContainer(this) }
}
