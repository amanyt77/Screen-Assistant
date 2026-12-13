package com.screenassistant.gemini

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color as AndroidColor
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.rounded.History
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.screenassistant.gemini.ai.configureAppCheck
import com.screenassistant.gemini.service.AssistantForegroundService
import com.screenassistant.gemini.ui.about.AboutScreen
import com.screenassistant.gemini.ui.history.ConversationDetailScreen
import com.screenassistant.gemini.ui.history.HistoryScreen
import com.screenassistant.gemini.ui.history.HistoryViewModel
import com.screenassistant.gemini.ui.home.HomeScreen
import com.screenassistant.gemini.ui.home.HomeViewModel
import com.screenassistant.gemini.ui.settings.SettingsScreen
import com.screenassistant.gemini.ui.settings.SettingsViewModel
import com.screenassistant.gemini.ui.theme.DeepCharcoal
import com.screenassistant.gemini.ui.theme.DeepCyanContainer
import com.screenassistant.gemini.ui.theme.ElectricCyan
import com.screenassistant.gemini.ui.theme.ElevatedSurface
import com.screenassistant.gemini.ui.theme.FrostWhite
import com.screenassistant.gemini.ui.theme.GeminiAssistantTheme
import com.screenassistant.gemini.ui.theme.MutedSlate
import com.screenassistant.gemini.ui.theme.ObsidianBlack

private enum class TopDestination(
    val route: String,
    val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
) {
    HOME("home", R.string.nav_home, Icons.Filled.Home, Icons.Outlined.Home),
    HISTORY("history", R.string.nav_history, Icons.Rounded.History, Icons.Outlined.History),
    SETTINGS("settings", R.string.nav_settings, Icons.Filled.Settings, Icons.Outlined.Settings),
    ABOUT("about", R.string.nav_about, Icons.Filled.Info, Icons.Outlined.Info)
}

private const val ROUTE_HISTORY_DETAIL = "history_detail/{conversationId}"

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Configure Firebase App Check with launch intent before any UI or Firebase calls
        configureAppCheck(this, intent)

        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT)
        )

        val appContainer = application as GeminiAssistantApplication

        setContent {
            GeminiAssistantTheme {
                GeminiScreenAssistantApp(app = appContainer)
            }
        }
    }
}

@Composable
private fun GeminiScreenAssistantApp(
    app: GeminiAssistantApplication
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val navController = rememberNavController()

    val homeViewModel: HomeViewModel = viewModel(factory = HomeViewModel.Factory(app))
    val historyViewModel: HistoryViewModel = viewModel(factory = HistoryViewModel.Factory(app))
    val settingsViewModel: SettingsViewModel = viewModel(factory = SettingsViewModel.Factory(app))

    val homeState by homeViewModel.uiState.collectAsStateWithLifecycle()
    val historyConversations by historyViewModel.conversations.collectAsStateWithLifecycle()
    val historySearch by historyViewModel.searchQuery.collectAsStateWithLifecycle()
    val settingsState by settingsViewModel.uiState.collectAsStateWithLifecycle()

    var pendingStartAfterPermissions by remember { mutableStateOf(false) }
    var showOverlayRationale by remember { mutableStateOf(false) }
    var showMicRationale by remember { mutableStateOf(false) }

    val refreshAllPermissionStates = {
        homeViewModel.refreshPermissions()
        settingsViewModel.refreshPermissions()
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) {
        refreshAllPermissionStates()
        if (pendingStartAfterPermissions && Settings.canDrawOverlays(context)) {
            pendingStartAfterPermissions = false
            AssistantForegroundService.startAssistant(context)
        }
    }

    val micPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        refreshAllPermissionStates()
        if (pendingStartAfterPermissions && granted && Settings.canDrawOverlays(context)) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
                PackageManager.PERMISSION_GRANTED
            ) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            } else {
                pendingStartAfterPermissions = false
                AssistantForegroundService.startAssistant(context)
            }
        }
    }

    val overlaySettingsLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) {
        refreshAllPermissionStates()
        if (pendingStartAfterPermissions && Settings.canDrawOverlays(context)) {
            val hasMic = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.RECORD_AUDIO
            ) == PackageManager.PERMISSION_GRANTED
            if (!hasMic) {
                showMicRationale = true
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
                PackageManager.PERMISSION_GRANTED
            ) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            } else {
                pendingStartAfterPermissions = false
                AssistantForegroundService.startAssistant(context)
            }
        }
    }

    // Re-check permissions whenever returning to foreground
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                refreshAllPermissionStates()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val launchOverlaySettings: () -> Unit = {
        val intent = Intent(
            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
            Uri.parse("package:${context.packageName}")
        )
        overlaySettingsLauncher.launch(intent)
    }

    val handleStartAssistantFlow: () -> Unit = {
        val hasOverlay = Settings.canDrawOverlays(context)
        val hasMic = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED

        when {
            !hasOverlay -> {
                pendingStartAfterPermissions = true
                showOverlayRationale = true
            }
            !hasMic -> {
                pendingStartAfterPermissions = true
                showMicRationale = true
            }
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
                PackageManager.PERMISSION_GRANTED -> {
                pendingStartAfterPermissions = true
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
            else -> {
                AssistantForegroundService.startAssistant(context)
            }
        }
    }

    if (showOverlayRationale) {
        AlertDialog(
            onDismissRequest = {
                showOverlayRationale = false
                pendingStartAfterPermissions = false
            },
            containerColor = ElevatedSurface,
            title = { Text("Enable Floating Overlay", color = FrostWhite) },
            text = {
                Text(
                    "Gemini Screen Assistant needs the 'Display over other apps' permission to show the draggable AI bubble and floating voice panel on top of other apps. Screen capture is never started automatically without your consent.",
                    color = MutedSlate
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showOverlayRationale = false
                        launchOverlaySettings()
                    }
                ) {
                    Text("Open Settings", color = ElectricCyan)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        showOverlayRationale = false
                        pendingStartAfterPermissions = false
                    }
                ) {
                    Text("Cancel", color = FrostWhite)
                }
            }
        )
    }

    if (showMicRationale) {
        AlertDialog(
            onDismissRequest = {
                showMicRationale = false
                pendingStartAfterPermissions = false
            },
            containerColor = ElevatedSurface,
            title = { Text("Allow Microphone Access", color = FrostWhite) },
            text = {
                Text(
                    "Microphone permission enables continuous Hindi and English voice conversations while the floating voice panel is open. You can mute the microphone anytime to immediately stop recording.",
                    color = MutedSlate
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showMicRationale = false
                        micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                    }
                ) {
                    Text("Continue", color = ElectricCyan)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        showMicRationale = false
                        pendingStartAfterPermissions = false
                    }
                ) {
                    Text("Cancel", color = FrostWhite)
                }
            }
        )
    }

    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStackEntry?.destination?.route
    val showTopLevelNav = TopDestination.entries.any { it.route == currentRoute }

    val navigateToTopDestination: (String) -> Unit = { route ->
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianBlack)
    ) {
        val useNavigationRail = maxWidth >= 600.dp

        Scaffold(
            containerColor = ObsidianBlack,
            contentWindowInsets = WindowInsets.safeDrawing,
            bottomBar = {
                if (showTopLevelNav && !useNavigationRail) {
                    NavigationBar(
                        containerColor = DeepCharcoal,
                        tonalElevation = 0.dp
                    ) {
                        TopDestination.entries.forEach { dest ->
                            val selected = currentRoute == dest.route
                            val label = stringResource(dest.labelRes)
                            NavigationBarItem(
                                selected = selected,
                                onClick = { navigateToTopDestination(dest.route) },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                        contentDescription = label
                                    )
                                },
                                label = { Text(label) },
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = ElectricCyan,
                                    selectedTextColor = ElectricCyan,
                                    indicatorColor = DeepCyanContainer,
                                    unselectedIconColor = MutedSlate,
                                    unselectedTextColor = MutedSlate
                                ),
                                modifier = Modifier.testTag("nav_bar_${dest.route}")
                            )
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
                if (showTopLevelNav && useNavigationRail) {
                    NavigationRail(
                        containerColor = DeepCharcoal
                    ) {
                        TopDestination.entries.forEach { dest ->
                            val selected = currentRoute == dest.route
                            val label = stringResource(dest.labelRes)
                            NavigationRailItem(
                                selected = selected,
                                onClick = { navigateToTopDestination(dest.route) },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                        contentDescription = label
                                    )
                                },
                                label = { Text(label) },
                                colors = NavigationRailItemDefaults.colors(
                                    selectedIconColor = ElectricCyan,
                                    selectedTextColor = ElectricCyan,
                                    indicatorColor = DeepCyanContainer,
                                    unselectedIconColor = MutedSlate,
                                    unselectedTextColor = MutedSlate
                                ),
                                modifier = Modifier.testTag("nav_rail_${dest.route}")
                            )
                        }
                    }
                }

                Box(modifier = Modifier.weight(1f)) {
                    NavHost(
                        navController = navController,
                        startDestination = TopDestination.HOME.route
                    ) {
                        composable(TopDestination.HOME.route) {
                            HomeScreen(
                                state = homeState,
                                onStartAssistant = handleStartAssistantFlow,
                                onStopAssistant = { AssistantForegroundService.stopAssistant(context) },
                                onOpenVoicePanel = { AssistantForegroundService.openVoicePanel(context) },
                                onSubmitQuickAsk = homeViewModel::submitQuickAsk,
                                onClearQuickAsk = homeViewModel::clearQuickAsk,
                                onRequestOverlayPermission = { showOverlayRationale = true },
                                onRequestMicPermission = { showMicRationale = true },
                                onNavigateToHistory = { navigateToTopDestination(TopDestination.HISTORY.route) },
                                onNavigateToSettings = { navigateToTopDestination(TopDestination.SETTINGS.route) },
                                onNavigateToAbout = { navigateToTopDestination(TopDestination.ABOUT.route) },
                                onOpenConversation = { id ->
                                    navController.navigate("history_detail/$id")
                                }
                            )
                        }

                        composable(TopDestination.HISTORY.route) {
                            HistoryScreen(
                                conversations = historyConversations,
                                searchQuery = historySearch,
                                onSearchQueryChange = historyViewModel::updateSearchQuery,
                                onOpenConversation = { id ->
                                    navController.navigate("history_detail/$id")
                                },
                                onDeleteConversation = historyViewModel::deleteConversation,
                                onClearAll = historyViewModel::clearAllHistory
                            )
                        }

                        composable(
                            route = ROUTE_HISTORY_DETAIL,
                            arguments = listOf(navArgument("conversationId") { type = NavType.LongType })
                        ) { entry ->
                            val conversationId = entry.arguments?.getLong("conversationId") ?: -1L
                            val conversation by remember(conversationId) {
                                historyViewModel.observeConversation(conversationId)
                            }.collectAsStateWithLifecycle(initialValue = null)
                            val messages by remember(conversationId) {
                                historyViewModel.observeMessages(conversationId)
                            }.collectAsStateWithLifecycle(initialValue = emptyList())

                            ConversationDetailScreen(
                                conversation = conversation,
                                messages = messages,
                                onBack = { navController.popBackStack() },
                                onDelete = {
                                    historyViewModel.deleteConversation(conversationId)
                                    navController.popBackStack()
                                }
                            )
                        }

                        composable(TopDestination.SETTINGS.route) {
                            SettingsScreen(
                                state = settingsState,
                                onSaveApiKey = settingsViewModel::saveApiKey,
                                onRemoveApiKey = settingsViewModel::removeApiKey,
                                onTestApiConnection = settingsViewModel::testApiConnection,
                                onSelectRestModel = settingsViewModel::selectRestModel,
                                onSelectLiveModel = settingsViewModel::selectLiveModel,
                                onSetPreferLiveApi = settingsViewModel::setPreferLiveApi,
                                onSetLanguage = settingsViewModel::setLanguage,
                                onSetVoiceResponseEnabled = settingsViewModel::setVoiceResponseEnabled,
                                onSetVoiceOutputVolume = settingsViewModel::setVoiceOutputVolume,
                                onSetSpeechSpeed = settingsViewModel::setSpeechSpeed,
                                onSetDefaultMicMuted = settingsViewModel::setDefaultMicMuted,
                                onSetDefaultSpeakerMuted = settingsViewModel::setDefaultSpeakerMuted,
                                onSetAutoCaptureOnOpen = settingsViewModel::setAutoCaptureOnOpen,
                                onRequestOverlayPermission = { showOverlayRationale = true },
                                onRequestMicPermission = { showMicRationale = true },
                                onClearHistory = settingsViewModel::clearAllHistory
                            )
                        }

                        composable(TopDestination.ABOUT.route) {
                            AboutScreen()
                        }
                    }
                }
            }
        }
    }
}
