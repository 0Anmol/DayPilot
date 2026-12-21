package com.daypilot.ui

import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.CancellationSignal
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Insights
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavController
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.daypilot.container
import com.daypilot.domain.DayTime
import com.daypilot.ui.alarms.AlarmsScreen
import com.daypilot.ui.editor.TaskEditorScreen
import com.daypilot.ui.focus.FocusFullScreen
import com.daypilot.ui.focus.FocusScreen
import com.daypilot.ui.habits.HabitDetailScreen
import com.daypilot.ui.habits.HabitsScreen
import com.daypilot.ui.home.HomeScreen
import com.daypilot.ui.insights.InsightsScreen
import com.daypilot.ui.insights.ReviewScreen
import com.daypilot.ui.morning.MorningScreen
import com.daypilot.ui.onboarding.OnboardingScreen
import com.daypilot.ui.planner.PlannerScreen
import com.daypilot.ui.search.SearchScreen
import com.daypilot.ui.settings.CategoriesScreen
import com.daypilot.ui.settings.ImportantDatesScreen
import com.daypilot.ui.settings.SettingsScreen
import com.daypilot.ui.settings.StatusScreen
import com.daypilot.ui.settings.TemplatesScreen
import com.daypilot.ui.theme.DayPilotTheme
import kotlinx.coroutines.flow.MutableStateFlow

class MainActivity : ComponentActivity() {

    companion object {
        const val EXTRA_DEST = "dest"
        fun intent(ctx: Context, dest: String): Intent =
            Intent(ctx, MainActivity::class.java)
                .setData(Uri.parse("daypilot://open/$dest"))
                .putExtra(EXTRA_DEST, dest)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        private const val RELOCK_AFTER_MS = 30_000L
    }

    private val dest = MutableStateFlow<String?>(null)
    private val unlocked = mutableStateOf(false)
    private var lastStop = 0L
    @Volatile private var ready = false

    private val credentialLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        if (r.resultCode == RESULT_OK) unlocked.value = true
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        val splash = installSplashScreen()
        super.onCreate(savedInstanceState)
        // Hold the splash only while settings load, and never longer than 800 ms.
        val splashStart = android.os.SystemClock.uptimeMillis()
        splash.setKeepOnScreenCondition { !ready && android.os.SystemClock.uptimeMillis() - splashStart < 800 }
        enableEdgeToEdge()
        dest.value = intent?.getStringExtra(EXTRA_DEST)
        lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onStart(owner: LifecycleOwner) {
                if (lastStop > 0 && System.currentTimeMillis() - lastStop > RELOCK_AFTER_MS) unlocked.value = false
            }
            override fun onStop(owner: LifecycleOwner) { lastStop = System.currentTimeMillis() }
        })
        val c = container
        setContent {
            val settings by c.settings.flow.collectAsStateWithLifecycle(initialValue = null)
            val s = settings ?: return@setContent
            ready = true
            DayPilotTheme(s) {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    when {
                        s.biometricLock && !unlocked.value -> LockScreen(::authenticate)
                        !s.onboarded -> OnboardingScreen(onDone = { dest.value = "planner:tomorrow" })
                        else -> AppRoot(dest)
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        intent.getStringExtra(EXTRA_DEST)?.let { dest.value = it }
    }

    private fun authenticate() {
        val km = getSystemService(KeyguardManager::class.java)
        if (!km.isDeviceSecure) { unlocked.value = true; return }
        // BiometricPrompt with a screen-lock fallback needs API 29; older phones use the system credential screen.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val b = android.hardware.biometrics.BiometricPrompt.Builder(this)
                .setTitle("Unlock DayPilot")
                .setSubtitle("Your plans stay private")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                b.setAllowedAuthenticators(
                    android.hardware.biometrics.BiometricManager.Authenticators.BIOMETRIC_WEAK or
                        android.hardware.biometrics.BiometricManager.Authenticators.DEVICE_CREDENTIAL
                )
            } else {
                @Suppress("DEPRECATION") b.setDeviceCredentialAllowed(true)
            }
            b.build().authenticate(CancellationSignal(), mainExecutor, object : android.hardware.biometrics.BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: android.hardware.biometrics.BiometricPrompt.AuthenticationResult?) {
                    unlocked.value = true
                }
            })
        } else {
            @Suppress("DEPRECATION")
            val i = km.createConfirmDeviceCredentialIntent("Unlock DayPilot", null)
            if (i == null) unlocked.value = true else credentialLauncher.launch(i)
        }
    }
}

@Composable
private fun LockScreen(onUnlock: () -> Unit) {
    LaunchedEffect(Unit) { onUnlock() }
    Column(Modifier.fillMaxSize().padding(32.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(Icons.Outlined.Lock, null, Modifier.padding(16.dp), tint = MaterialTheme.colorScheme.primary)
        Text("DayPilot is locked", style = MaterialTheme.typography.headlineSmall)
        Spacer(Modifier.height(16.dp))
        Button(onClick = onUnlock) { Text("Unlock") }
    }
}

private data class Tab(val route: String, val label: String, val icon: ImageVector)

private val tabs = listOf(
    Tab("home", "Home", Icons.Outlined.Home),
    Tab("planner", "Planner", Icons.Outlined.CalendarMonth),
    Tab("focus", "Focus", Icons.Outlined.Timer),
    Tab("insights", "Insights", Icons.Outlined.Insights),
    Tab("settings", "Settings", Icons.Outlined.Settings),
)

fun NavController.openTab(route: String) {
    val start = graph.findStartDestination()
    // Going home just pops back to it. Using save/restore here would restore the screens that
    // were saved under the start destination (e.g. the planner) right back on top of Home.
    if (route == start.route) {
        if (!popBackStack(start.id, inclusive = false)) navigate(route) { launchSingleTop = true }
        return
    }
    navigate(route) {
        popUpTo(start.id) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}

fun NavController.openDest(dest: String) {
    val today = DayTime.today()
    val parts = dest.split(":")
    when (parts[0]) {
        "home" -> openTab("home")
        "planner" -> {
            val day = when (parts.getOrNull(1)) { "tomorrow" -> today + 1; null, "today" -> today; else -> parts[1].toLongOrNull() ?: today }
            navigate("planner?day=$day") { launchSingleTop = true }
        }
        "review" -> navigate("review?day=${parts.getOrNull(1)?.toLongOrNull() ?: today}")
        "task" -> parts.getOrNull(1)?.toLongOrNull()?.let { navigate("editor?taskId=$it") }
        "reschedule" -> parts.getOrNull(1)?.toLongOrNull()?.let { navigate("editor?taskId=$it&reschedule=true") }
        "new" -> navigate("editor?day=${parts.getOrNull(1)?.toLongOrNull() ?: today}")
        "focus" -> openTab("focus")
        "morning", "alarms", "habits", "dates", "status", "search" -> navigate(parts[0]) { launchSingleTop = true }
        else -> openTab("home")
    }
}

@Composable
private fun AppRoot(dest: MutableStateFlow<String?>) {
    val nav = rememberNavController()
    val c = androidx.compose.ui.platform.LocalContext.current.container
    val pending by dest.collectAsStateWithLifecycle()
    val settings = com.daypilot.ui.theme.LocalSettings.current

    LaunchedEffect(pending) {
        pending?.let { runCatching { nav.openDest(it) }; dest.value = null }
    }
    // After a morning alarm is dismissed, show the morning dashboard once.
    LaunchedEffect(settings.pendingMorningDay) {
        if (settings.pendingMorningDay == DayTime.today()) {
            c.settings.update { it.copy(pendingMorningDay = -1) }
            nav.navigate("morning") { launchSingleTop = true }
        }
    }

    val entry by nav.currentBackStackEntryAsState()
    val route = entry?.destination?.route.orEmpty()
    val showBar = tabs.any { route.startsWith(it.route) } && route != "focusFull"

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        bottomBar = {
            if (showBar) NavigationBar {
                tabs.forEach { t ->
                    NavigationBarItem(
                        selected = route.startsWith(t.route),
                        onClick = { if (t.route == "planner") nav.navigate("planner?day=${DayTime.today()}") { popUpTo(nav.graph.findStartDestination().id) { saveState = false }; launchSingleTop = true } else nav.openTab(t.route) },
                        icon = { Icon(t.icon, null) },
                        label = { Text(t.label) },
                    )
                }
            }
        },
    ) { padding ->
        NavHost(nav, startDestination = "home", modifier = Modifier.padding(padding).consumeWindowInsets(padding)) {
            composable("home") { HomeScreen(nav) }
            composable(
                "planner?day={day}",
                arguments = listOf(navArgument("day") { type = NavType.LongType; defaultValue = -1L }),
            ) { e -> PlannerScreen(nav, e.arguments?.getLong("day")?.takeIf { it >= 0 } ?: DayTime.today()) }
            composable("focus") { FocusScreen(nav) }
            composable("focusFull") { FocusFullScreen(nav) }
            composable("insights") { InsightsScreen(nav) }
            composable("settings") { SettingsScreen(nav) }
            composable(
                "editor?taskId={taskId}&day={day}&start={start}&reschedule={reschedule}",
                arguments = listOf(
                    navArgument("taskId") { type = NavType.LongType; defaultValue = 0L },
                    navArgument("day") { type = NavType.LongType; defaultValue = -1L },
                    navArgument("start") { type = NavType.IntType; defaultValue = -1 },
                    navArgument("reschedule") { type = NavType.BoolType; defaultValue = false },
                ),
            ) { e ->
                val a = e.arguments!!
                TaskEditorScreen(nav, a.getLong("taskId"), a.getLong("day").takeIf { it >= 0 }, a.getInt("start").takeIf { it >= 0 }, a.getBoolean("reschedule"))
            }
            composable("morning") { MorningScreen(nav) }
            composable(
                "review?day={day}",
                arguments = listOf(navArgument("day") { type = NavType.LongType; defaultValue = -1L }),
            ) { e -> ReviewScreen(nav, e.arguments?.getLong("day")?.takeIf { it >= 0 } ?: DayTime.today()) }
            composable("habits") { HabitsScreen(nav) }
            composable("habit/{id}", arguments = listOf(navArgument("id") { type = NavType.LongType })) { e -> HabitDetailScreen(nav, e.arguments!!.getLong("id")) }
            composable("alarms") { AlarmsScreen(nav) }
            composable("status") { StatusScreen(nav) }
            composable("categories") { CategoriesScreen(nav) }
            composable("templates") { TemplatesScreen(nav) }
            composable("dates") { ImportantDatesScreen(nav) }
            composable("search") { SearchScreen(nav) }
        }
    }
}

/** Standard screen scaffold with top bar, optional back button, FAB and snackbar host. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DPScaffold(
    title: String,
    onBack: (() -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {},
    fab: @Composable () -> Unit = {},
    snackbar: SnackbarHostState? = null,
    content: @Composable (PaddingValues) -> Unit,
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(title) },
                navigationIcon = { if (onBack != null) IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Back") } },
                actions = actions,
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
        floatingActionButton = fab,
        snackbarHost = { snackbar?.let { SnackbarHost(it) } },
        containerColor = MaterialTheme.colorScheme.background,
    ) { p -> Box(Modifier.fillMaxSize()) { content(p) } }
}
