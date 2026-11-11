package app.qrstudio

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.*
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.lifecycleScope
import app.qrstudio.data.AppSettings
import app.qrstudio.ui.AppRoot
import app.qrstudio.ui.theme.QrStudioTheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        val splash = installSplashScreen()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val container = (application as QrStudioApp).container
        var ready = false
        splash.setKeepOnScreenCondition { !ready }
        // Released from a plain coroutine (not from composition): the splash blocks drawing, so composition-driven release can deadlock.
        lifecycleScope.launch { withTimeoutOrNull(1500) { container.settings.flow.first() }; ready = true }
        setContent {
            val loaded by container.settings.flow.collectAsState(initial = null)
            val s: AppSettings? = loaded
            if (s != null) QrStudioTheme(s.theme) { AppRoot(s) { lifecycleScope.launch { container.settings.setOnboardingDone() } } }
        }
    }
}
