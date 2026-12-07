package com.example

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.data.preferences.AppSettings
import com.example.domain.model.DownloadStatus
import com.example.ui.browser.AdBlockSettingsScreen
import com.example.ui.browser.BrowserScreen
import com.example.ui.browser.BrowserSettingsScreen
import com.example.ui.browser.BrowserViewModel
import com.example.ui.browser.WebsiteExceptionsScreen
import com.example.ui.downloads.DownloadsScreen
import com.example.ui.downloads.DownloadsViewModel
import com.example.ui.files.FilesScreen
import com.example.ui.files.FilesViewModel
import com.example.ui.settings.SettingsScreen
import com.example.ui.theme.AmberContainer
import com.example.ui.theme.AmberPrimary
import com.example.ui.theme.EmbossedRaised
import com.example.ui.theme.OnAccent
import com.example.ui.theme.PrimaryBackground
import com.example.ui.theme.SecondaryBackground
import com.example.ui.theme.SubtleDivider
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.UdmTheme
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable

@Serializable data object BrowserRoute
@Serializable data object DownloadsRoute
@Serializable data object FilesRoute
@Serializable data object SettingsRoute
@Serializable data object BrowserSettingsRoute
@Serializable data object AdBlockSettingsRoute
@Serializable data object WebsiteExceptionsRoute

private data class TopDestination(
    val route: Any,
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String
)

class MainActivity : ComponentActivity() {

    private var pendingTab by mutableStateOf<String?>(null)
    private var pendingBrowserUrl by mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        consumeIntentExtras(intent)

        val container = (application as UniversalDownloaderApp).container

        setContent {
            val settings by container.preferencesRepository.settings.collectAsStateWithLifecycle(
                initialValue = AppSettings()
            )
            UdmTheme(
                themeMode = settings.themeMode,
                accentColor = settings.accentColor
            ) {
                RequestNotificationPermissionIfNeeded()
                UdmRoot(
                    container = container,
                    pendingTab = pendingTab,
                    pendingBrowserUrl = pendingBrowserUrl,
                    onConsumePendingTab = { pendingTab = null },
                    onConsumePendingBrowserUrl = { pendingBrowserUrl = null }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        consumeIntentExtras(intent)
    }

    private fun consumeIntentExtras(intent: Intent?) {
        pendingTab = intent?.getStringExtra(EXTRA_OPEN_TAB)
        pendingBrowserUrl = intent?.getStringExtra(EXTRA_BROWSER_URL)
    }

    companion object {
        const val EXTRA_OPEN_TAB = "extra_open_tab"
        const val EXTRA_BROWSER_URL = "extra_browser_url"
    }
}

@Composable
private fun RequestNotificationPermissionIfNeeded() {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
    val context = LocalContext.current
    val launcher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
        onResult = { }
    )
    LaunchedEffect(Unit) {
        val granted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.POST_NOTIFICATIONS
        ) == PackageManager.PERMISSION_GRANTED
        if (!granted) {
            launcher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }
}

@Composable
private fun UdmRoot(
    container: AppContainer,
    pendingTab: String?,
    pendingBrowserUrl: String?,
    onConsumePendingTab: () -> Unit,
    onConsumePendingBrowserUrl: () -> Unit
) {
    val context = LocalContext.current
    val navController = rememberNavController()
    val browserViewModel: BrowserViewModel = viewModel(factory = BrowserViewModel.Factory(container))
    val downloadsViewModel: DownloadsViewModel = viewModel(factory = DownloadsViewModel.Factory(container))
    val filesViewModel: FilesViewModel = viewModel(factory = FilesViewModel.Factory(container))

    val activeDownloadFlow = remember(container) {
        container.downloadEngine.observeTasks().map { list ->
            list.count {
                it.status == DownloadStatus.DOWNLOADING ||
                    it.status == DownloadStatus.QUEUED ||
                    it.status == DownloadStatus.PROCESSING ||
                    it.status == DownloadStatus.ANALYZING
            }
        }
    }
    val activeDownloadCount by activeDownloadFlow.collectAsStateWithLifecycle(initialValue = 0)

    val destinations = listOf(
        TopDestination(BrowserRoute, "Browser", Icons.Filled.Public, Icons.Outlined.Public, "nav_browser"),
        TopDestination(DownloadsRoute, "Downloads", Icons.Filled.Download, Icons.Outlined.Download, "nav_downloads"),
        TopDestination(FilesRoute, "Files", Icons.Filled.Folder, Icons.Outlined.Folder, "nav_files"),
        TopDestination(SettingsRoute, "Settings", Icons.Filled.Settings, Icons.Outlined.Settings, "nav_settings")
    )

    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = navBackStackEntry?.destination
    val showTopLevelNav = currentDestination?.let { dest ->
        dest.hasRoute(BrowserRoute::class) ||
            dest.hasRoute(DownloadsRoute::class) ||
            dest.hasRoute(FilesRoute::class) ||
            dest.hasRoute(SettingsRoute::class)
    } ?: true

    fun navigateTopLevel(route: Any) {
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }

    var showExitAppDialog by remember { mutableStateOf(false) }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, browserViewModel) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP && browserViewModel.settings.value.rememberTabsOnExit) {
                browserViewModel.saveTabSessionNow()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val isOnBrowser = currentDestination?.hasRoute(BrowserRoute::class) == true
    BackHandler(enabled = showTopLevelNav && !isOnBrowser && !showExitAppDialog && navController.previousBackStackEntry == null) {
        showExitAppDialog = true
    }

    LaunchedEffect(pendingTab) {
        when (pendingTab) {
            "downloads" -> {
                navigateTopLevel(DownloadsRoute)
                onConsumePendingTab()
            }
            "browser" -> {
                navigateTopLevel(BrowserRoute)
                onConsumePendingTab()
            }
        }
    }

    if (showExitAppDialog) {
        AlertDialog(
            onDismissRequest = { showExitAppDialog = false },
            containerColor = EmbossedRaised,
            titleContentColor = TextPrimary,
            textContentColor = TextSecondary,
            title = { Text("Exit UDM?") },
            text = {
                Text("Are you sure you want to exit Universal Download Manager? Active background downloads will continue running safely.")
            },
            confirmButton = {
                Button(
                    onClick = {
                        showExitAppDialog = false
                        (context as? Activity)?.finish()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = AmberPrimary, contentColor = OnAccent),
                    modifier = Modifier.testTag("confirm_exit_udm_button")
                ) {
                    Text("EXIT", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showExitAppDialog = false }) {
                    Text("CANCEL", color = TextSecondary)
                }
            }
        )
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(PrimaryBackground)
    ) {
        val useRail = maxWidth >= 700.dp

        Scaffold(
            containerColor = PrimaryBackground,
            contentWindowInsets = WindowInsets.safeDrawing,
            bottomBar = {
                if (showTopLevelNav && !useRail) {
                    Column {
                        HorizontalDivider(color = SubtleDivider)
                        NavigationBar(
                            containerColor = SecondaryBackground,
                            tonalElevation = 0.dp,
                            modifier = Modifier.navigationBarsPadding()
                        ) {
                            destinations.forEach { dest ->
                                val selected = currentDestination?.hasRoute(dest.route::class) == true
                                NavigationBarItem(
                                    selected = selected,
                                    onClick = { navigateTopLevel(dest.route) },
                                    icon = {
                                        val iconVector = if (selected) dest.selectedIcon else dest.unselectedIcon
                                        if (dest.route == DownloadsRoute && activeDownloadCount > 0) {
                                            BadgedBox(
                                                badge = {
                                                    Badge(containerColor = AmberPrimary, contentColor = OnAccent) {
                                                        Text(activeDownloadCount.toString())
                                                    }
                                                }
                                            ) {
                                                Icon(iconVector, contentDescription = dest.label)
                                            }
                                        } else {
                                            Icon(iconVector, contentDescription = dest.label)
                                        }
                                    },
                                    label = {
                                        Text(
                                            text = dest.label,
                                            style = MaterialTheme.typography.labelSmall
                                        )
                                    },
                                    colors = NavigationBarItemDefaults.colors(
                                        selectedIconColor = AmberPrimary,
                                        selectedTextColor = AmberPrimary,
                                        indicatorColor = AmberContainer,
                                        unselectedIconColor = TextSecondary,
                                        unselectedTextColor = TextSecondary
                                    ),
                                    modifier = Modifier.testTag(dest.testTag)
                                )
                            }
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (showTopLevelNav && useRail) {
                    NavigationRail(
                        containerColor = SecondaryBackground
                    ) {
                        destinations.forEach { dest ->
                            val selected = currentDestination?.hasRoute(dest.route::class) == true
                            NavigationRailItem(
                                selected = selected,
                                onClick = { navigateTopLevel(dest.route) },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                        contentDescription = dest.label
                                    )
                                },
                                label = { Text(dest.label) },
                                colors = NavigationRailItemDefaults.colors(
                                    selectedIconColor = AmberPrimary,
                                    selectedTextColor = AmberPrimary,
                                    indicatorColor = AmberContainer,
                                    unselectedIconColor = TextSecondary,
                                    unselectedTextColor = TextSecondary
                                )
                            )
                        }
                    }
                }

                NavHost(
                    navController = navController,
                    startDestination = BrowserRoute,
                    enterTransition = { fadeIn(tween(150)) },
                    exitTransition = { fadeOut(tween(120)) },
                    modifier = Modifier.weight(1f)
                ) {
                    composable<BrowserRoute> {
                        BrowserScreen(
                            viewModel = browserViewModel,
                            initialUrlToLoad = pendingBrowserUrl,
                            onInitialUrlConsumed = onConsumePendingBrowserUrl,
                            onNavigateToBrowserSettings = { navController.navigate(BrowserSettingsRoute) },
                            onNavigateToDownloads = { navigateTopLevel(DownloadsRoute) },
                            onExitBrowserApp = { (context as? Activity)?.moveTaskToBack(true) }
                        )
                    }

                    composable<DownloadsRoute> {
                        DownloadsScreen(
                            viewModel = downloadsViewModel,
                            onOpenFolder = { dirPath, isVault ->
                                container.pendingOpenFolderRequest.value = dirPath to isVault
                                navigateTopLevel(FilesRoute)
                            },
                            onRefreshInBrowser = { taskId, targetUrl ->
                                container.activeBrowserRefreshTaskId.value = taskId
                                if (targetUrl.isNotBlank()) {
                                    browserViewModel.openUrlInActiveOrNewTab(targetUrl)
                                }
                                navigateTopLevel(BrowserRoute)
                            }
                        )
                    }

                    composable<FilesRoute> {
                        FilesScreen(viewModel = filesViewModel)
                    }

                    composable<SettingsRoute> {
                        SettingsScreen(
                            container = container,
                            onOpenBrowserSettings = { navController.navigate(BrowserSettingsRoute) },
                            onOpenAdBlockSettings = { navController.navigate(AdBlockSettingsRoute) },
                            onOpenWebsiteExceptions = { navController.navigate(WebsiteExceptionsRoute) }
                        )
                    }

                    composable<BrowserSettingsRoute> {
                        BrowserSettingsScreen(
                            container = container,
                            browserViewModel = browserViewModel,
                            onBack = { navController.popBackStack() },
                            onOpenAdBlockSettings = { navController.navigate(AdBlockSettingsRoute) },
                            onOpenWebsiteExceptions = { navController.navigate(WebsiteExceptionsRoute) }
                        )
                    }

                    composable<AdBlockSettingsRoute> {
                        AdBlockSettingsScreen(
                            container = container,
                            onBack = { navController.popBackStack() }
                        )
                    }

                    composable<WebsiteExceptionsRoute> {
                        WebsiteExceptionsScreen(
                            browserViewModel = browserViewModel,
                            onBack = { navController.popBackStack() }
                        )
                    }
                }
            }
        }
    }
}
