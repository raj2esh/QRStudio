package app.qrstudio.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.compose.*
import app.qrstudio.core.ScanHit
import app.qrstudio.data.AppSettings
import app.qrstudio.domain.*
import app.qrstudio.ui.components.AppBackground
import app.qrstudio.ui.screens.*
import kotlinx.coroutines.launch

private data class Tab(val route: String, val label: String, val icon: ImageVector)
private val TABS = listOf(Tab("home", "Home", Icons.Filled.Home), Tab("create", "Create", Icons.Filled.AddBox), Tab("scan", "Scan", Icons.Filled.QrCodeScanner), Tab("codes", "My Codes", Icons.Filled.Bookmarks), Tab("settings", "Settings", Icons.Filled.Settings))

@Composable
fun AppRoot(settings: AppSettings, onOnboardingDone: () -> Unit) {
    val nav = rememberNavController()
    val create: CreateViewModel = viewModel(); val barcode: BarcodeViewModel = viewModel(); val scan: ScanViewModel = viewModel(); val lib: LibraryViewModel = viewModel()
    val snack = remember { SnackbarHostState() }; val scope = rememberCoroutineScope()
    val say: (String) -> Unit = { m -> scope.launch { snack.showSnackbar(m) } }
    val entry by nav.currentBackStackEntryAsState()
    val route = entry?.destination?.route
    val showBar = route in TABS.map { it.route }
    var historyView by remember { mutableStateOf<ScanRecord?>(null) }

    fun tab(r: String) = nav.navigate(r) { popUpTo(nav.graph.findStartDestination().id) { saveState = true }; launchSingleTop = true; restoreState = true }

    AppBackground {
        Scaffold(containerColor = androidx.compose.ui.graphics.Color.Transparent, snackbarHost = { SnackbarHost(snack) }, bottomBar = {
            if (showBar) NavigationBar(containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.96f)) {
                TABS.forEach { t -> NavigationBarItem(route == t.route, { tab(t.route) }, { Icon(t.icon, null) }, label = { Text(t.label, maxLines = 1) }) }
            }
        }) { pad ->
            NavHost(nav, startDestination = if (settings.onboardingDone) "home" else "onboarding", modifier = Modifier.padding(bottom = if (showBar) pad.calculateBottomPadding() else 0.dp)) {
                composable("onboarding") { OnboardingScreen { onOnboardingDone(); nav.navigate("home") { popUpTo("onboarding") { inclusive = true } } } }
                composable("home") { HomeScreen(lib, { tab("scan") }, { tab("create") }, { t -> nav.navigate("form/${t.name}") }, { nav.navigate("barcode") }, { nav.navigate("code/$it") }, { tab("codes") }) }
                composable("create") { CreateHubScreen({ t -> nav.navigate("form/${t.name}") }, { nav.navigate("barcode") }) }
                composable("form/{type}") { b ->
                    val t = runCatching { CodeType.valueOf(b.arguments?.getString("type") ?: "") }.getOrDefault(CodeType.TEXT)
                    FormScreen(t, { nav.popBackStack() }) { type, payload, name -> create.start(type, payload, name); nav.navigate("design") }
                }
                composable("design") { DesignScreen(create, { nav.popBackStack() }, { nav.popBackStack() }, say) }
                composable("barcode") { BarcodeScreen(barcode, { nav.popBackStack() }, say) }
                composable("scan") { ScanScreen(scan, settings.vibrate, { r -> val (t, p) = scan.asCreateDraft(r); create.start(t, p, ""); nav.navigate("design") }, say) }
                composable("codes") { CodesScreen(lib, { nav.navigate("code/$it") }, { historyView = it }) }
                composable("code/{id}") { b -> CodeDetailScreen(lib, b.arguments?.getString("id") ?: "", { nav.popBackStack(); lib.refresh() }, { c -> create.startFrom(c); nav.navigate("design") }, say) }
                composable("settings") { SettingsScreen(lib, { nav.navigate("privacy") }, say) }
                composable("privacy") { PrivacyScreen { nav.popBackStack() } }
            }
        }
    }
    historyView?.let { r ->
        val s = remember(r) { ScanAnalysis.classify(r.payload) }
        if (!r.unreadable) ResultSheetContent(r.payload, r.format, r.timestamp, s, ScanAnalysis.warnings(s), { historyView = null }, {
            val (t, p) = ScanViewModel.draftFor(s, r.payload); create.start(t, p, ""); historyView = null; nav.navigate("design")
        }, say) else { historyView = null; say("That entry can no longer be read") }
    }
}
