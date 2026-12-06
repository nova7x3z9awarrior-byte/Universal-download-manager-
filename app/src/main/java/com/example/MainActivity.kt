package com.example

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.ui.browser.AdBlockSettingsScreen
import com.example.ui.browser.BrowserScreen
import com.example.ui.browser.BrowserSettingsScreen
import com.example.ui.browser.BrowserViewModel
import com.example.ui.browser.WebsiteExceptionsScreen
import com.example.ui.downloads.DownloadsScreen
import com.example.ui.downloads.DownloadsViewModel
import com.example.ui.files.FilesScreen
import com.example.ui.files.FilesViewModel
import com.example.ui.home.HomeScreen
import com.example.ui.home.HomeViewModel
import com.example.ui.settings.SettingsScreen
import com.example.ui.theme.AmberContainer
import com.example.ui.theme.AmberPrimary
import com.example.ui.theme.AmoledBlack
import com.example.ui.theme.CharcoalDark
import com.example.ui.theme.SubtleDivider
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.UniversalDownloaderTheme
import kotlinx.serialization.Serializable

@Serializable data object HomeRoute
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
            UniversalDownloaderTheme {
                RequestNotificationPermissionIfNeeded()
                UniversalDownloaderRoot(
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
private fun UniversalDownloaderRoot(
    container: AppContainer,
    pendingTab: String?,
    pendingBrowserUrl: String?,
    onConsumePendingTab: () -> Unit,
    onConsumePendingBrowserUrl: () -> Unit
) {
    val navController = rememberNavController()
    val homeViewModel: HomeViewModel = viewModel(factory = HomeViewModel.Factory(container))
    val browserViewModel: BrowserViewModel = viewModel(factory = BrowserViewModel.Factory(container))
    val downloadsViewModel: DownloadsViewModel = viewModel(factory = DownloadsViewModel.Factory(container))
    val filesViewModel: FilesViewModel = viewModel(factory = FilesViewModel.Factory(container))

    val activeDownloadCount by homeViewModel.activeDownloadCount.collectAsStateWithLifecycle()

    val destinations = listOf(
        TopDestination(HomeRoute, "Home", Icons.Filled.Home, Icons.Outlined.Home, "nav_home"),
        TopDestination(BrowserRoute, "Browser", Icons.Filled.Public, Icons.Outlined.Public, "nav_browser"),
        TopDestination(DownloadsRoute, "Downloads", Icons.Filled.Download, Icons.Outlined.Download, "nav_downloads"),
        TopDestination(FilesRoute, "Files", Icons.Filled.Folder, Icons.Outlined.Folder, "nav_files"),
        TopDestination(SettingsRoute, "Settings", Icons.Filled.Settings, Icons.Outlined.Settings, "nav_settings")
    )

    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = navBackStackEntry?.destination
    val showTopLevelNav = currentDestination?.let { dest ->
        dest.hasRoute(HomeRoute::class) ||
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

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(AmoledBlack)
    ) {
        val useRail = maxWidth >= 700.dp

        Scaffold(
            containerColor = AmoledBlack,
            contentWindowInsets = WindowInsets.safeDrawing,
            bottomBar = {
                if (showTopLevelNav && !useRail) {
                    androidx.compose.foundation.layout.Column {
                        HorizontalDivider(color = SubtleDivider)
                        NavigationBar(
                            containerColor = CharcoalDark,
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
                                                    Badge(containerColor = AmberPrimary, contentColor = AmoledBlack) {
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
                        containerColor = CharcoalDark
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
                    startDestination = HomeRoute,
                    enterTransition = { fadeIn(tween(160)) },
                    exitTransition = { fadeOut(tween(140)) },
                    modifier = Modifier.weight(1f)
                ) {
                    composable<HomeRoute> {
                        HomeScreen(
                            viewModel = homeViewModel,
                            onNavigateToBrowser = { url ->
                                if (!url.isNullOrBlank()) {
                                    browserViewModel.openUrlInActiveOrNewTab(url)
                                }
                                navigateTopLevel(BrowserRoute)
                            },
                            onNavigateToDownloads = { navigateTopLevel(DownloadsRoute) },
                            onNavigateToSettings = { navigateTopLevel(SettingsRoute) }
                        )
                    }

                    composable<BrowserRoute> {
                        BrowserScreen(
                            viewModel = browserViewModel,
                            initialUrlToLoad = pendingBrowserUrl,
                            onInitialUrlConsumed = onConsumePendingBrowserUrl,
                            onNavigateToBrowserSettings = { navController.navigate(BrowserSettingsRoute) },
                            onNavigateToDownloads = { navigateTopLevel(DownloadsRoute) }
                        )
                    }

                    composable<DownloadsRoute> {
                        DownloadsScreen(viewModel = downloadsViewModel)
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
