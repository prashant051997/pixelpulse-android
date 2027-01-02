package com.pixelpulse.android

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.DisposableEffect
import com.pixelpulse.android.core.appearance.IslandAnimationStyle
import com.pixelpulse.android.core.theme.PixelPulseTheme
import com.pixelpulse.android.core.theme.resolveIsDarkTheme
import com.pixelpulse.android.settings.SettingsScreen
import com.pixelpulse.android.settings.SettingsUiState
import com.pixelpulse.android.ui.AboutScreen
import com.pixelpulse.android.ui.AdvancedSettingsScreen
import com.pixelpulse.android.ui.AiPreferencesScreen
import com.pixelpulse.android.ui.AppearanceScreen
import com.pixelpulse.android.ui.CloudConsentPreviewDialog
import com.pixelpulse.android.ui.DeveloperToolsScreen
import com.pixelpulse.android.ui.FeaturesScreen
import com.pixelpulse.android.ui.HomeScreen
import com.pixelpulse.android.ui.IslandPreviewPreset
import com.pixelpulse.android.ui.IslandStudioScreen
import com.pixelpulse.android.ui.PermissionsScreen
import com.pixelpulse.android.ui.PrivacyScreen
import dagger.hilt.android.AndroidEntryPoint

private enum class PulseTab(
    val route: String,
    val label: String,
    val icon: ImageVector
) {
    HOME("home", "Home", Icons.Rounded.Home),
    ISLAND("island", "Island", Icons.Rounded.Layers),
    FEATURES("features", "Features", Icons.Rounded.GridView),
    SETTINGS("settings", "Settings", Icons.Rounded.Settings)
}

private object PulseRoutes {
    const val APPEARANCE = "appearance"
    const val PERMISSIONS = "permissions"
    const val PRIVACY = "privacy"
    const val AI_PREFERENCES = "ai_preferences"
    const val ABOUT = "about"
    const val ADVANCED = "advanced"
    const val DEVELOPER_TOOLS = "developer_tools"
}

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    private val viewModel: PixelPulseViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        setContent {
            val state by viewModel.uiState.collectAsStateWithLifecycle()
            val isDark = resolveIsDarkTheme(state.appearance.themeMode, isSystemInDarkTheme())

            DisposableEffect(isDark) {
                val barStyle = if (isDark) {
                    SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
                } else {
                    SystemBarStyle.light(
                        android.graphics.Color.TRANSPARENT,
                        android.graphics.Color.TRANSPARENT
                    )
                }
                enableEdgeToEdge(
                    statusBarStyle = barStyle,
                    navigationBarStyle = barStyle
                )
                onDispose {}
            }

            PixelPulseTheme(
                themeMode = state.appearance.themeMode,
                dynamicColors = state.appearance.dynamicColors
            ) {
                val navController = rememberNavController()
                val snackbarHostState = remember { SnackbarHostState() }
                val navBackStackEntry by navController.currentBackStackEntryAsState()
                val currentRoute = navBackStackEntry?.destination?.route
                val showBottomBar = PulseTab.entries.any { it.route == currentRoute }
                var selectedIslandPreset by remember { mutableStateOf(IslandPreviewPreset.MUSIC) }

                LaunchedEffect(state.statusBannerMessage) {
                    val message = state.statusBannerMessage ?: return@LaunchedEffect
                    snackbarHostState.showSnackbar(message)
                    viewModel.clearBanner()
                }

                LaunchedEffect(currentRoute) {
                    if (currentRoute == PulseTab.HOME.route) {
                        viewModel.refreshLocalAiIfStale()
                    }
                }

                val transitionDuration = when (state.appearance.animationStyle) {
                    IslandAnimationStyle.MINIMAL -> 0
                    IslandAnimationStyle.SNAPPY -> 140
                    IslandAnimationStyle.GENTLE -> 220
                }

                Scaffold(
                    snackbarHost = { SnackbarHost(snackbarHostState) },
                    bottomBar = {
                        if (showBottomBar) {
                            NavigationBar {
                                PulseTab.entries.forEach { tab ->
                                    NavigationBarItem(
                                        selected = currentRoute == tab.route,
                                        onClick = {
                                            navController.navigate(tab.route) {
                                                popUpTo(navController.graph.findStartDestination().id) {
                                                    saveState = true
                                                }
                                                launchSingleTop = true
                                                restoreState = true
                                            }
                                        },
                                        icon = {
                                            Icon(
                                                imageVector = tab.icon,
                                                contentDescription = tab.label
                                            )
                                        },
                                        label = { Text(tab.label) }
                                    )
                                }
                            }
                        }
                    }
                ) { innerPadding ->
                    NavHost(
                        navController = navController,
                        startDestination = PulseTab.HOME.route,
                        modifier = Modifier.padding(innerPadding),
                        enterTransition = {
                            if (transitionDuration == 0) EnterTransition.None
                            else fadeIn(tween(transitionDuration))
                        },
                        exitTransition = {
                            if (transitionDuration == 0) ExitTransition.None
                            else fadeOut(tween(transitionDuration))
                        }
                    ) {
                        composable(PulseTab.HOME.route) {
                            HomeScreen(
                                state = state,
                                onPrimarySetupAction = {
                                    if (!state.overlayState.hasPermission) {
                                        navController.navigate(PulseRoutes.PERMISSIONS) { launchSingleTop = true }
                                    } else {
                                        viewModel.setOverlayMasterSwitch(true)
                                    }
                                },
                                onTurnOffOverlay = { viewModel.setOverlayMasterSwitch(false) },
                                onToggleIslandExpanded = viewModel::toggleIslandExpanded,
                                onDismissEvent = viewModel::dismissEvent,
                                onOpenNotification = { key ->
                                    viewModel.openOriginalNotification(
                                        conversationKey = key,
                                        source = com.pixelpulse.android.core.notifications.NotificationOpenSource.HOME_EXPANDED_ISLAND,
                                        activityContext = this@MainActivity
                                    )
                                },
                                onOpenMediaApp = { viewModel.openActiveMediaApp(this@MainActivity) },
                                onMediaControl = viewModel::sendMediaControl,
                                onCheckLocalAi = { viewModel.checkLocalAiAvailability(force = true) },
                                onOpenIsland = {
                                    navController.navigate(PulseTab.ISLAND.route) { launchSingleTop = true }
                                },
                                onOpenFeatures = {
                                    navController.navigate(PulseTab.FEATURES.route) { launchSingleTop = true }
                                },
                                onOpenAppearance = {
                                    navController.navigate(PulseRoutes.APPEARANCE) { launchSingleTop = true }
                                }
                            )
                        }

                        composable(PulseTab.ISLAND.route) {
                            IslandStudioScreen(
                                state = state,
                                initialPreset = selectedIslandPreset,
                                onOpenAppearance = {
                                    navController.navigate(PulseRoutes.APPEARANCE) { launchSingleTop = true }
                                }
                            )
                        }

                        composable(PulseTab.FEATURES.route) {
                            FeaturesScreen(
                                state = state,
                                onToggleFeature = viewModel::toggleFeatureFlag,
                                onToggleNotificationIntelligence = viewModel::setNotificationIntelligenceEnabled,
                                onToggleSummaries = { enabled ->
                                    viewModel.updateNotificationPreferences { it.copy(summarizationEnabled = enabled) }
                                },
                                onToggleHideSilent = { hide ->
                                    viewModel.updateNotificationPreferences { it.copy(hideSilentNotifications = hide) }
                                },
                                onTogglePackageExclusion = viewModel::togglePackageExclusion,
                                onOpenOriginalNotification = { key, source ->
                                    viewModel.openOriginalNotification(
                                        conversationKey = key,
                                        source = source,
                                        activityContext = this@MainActivity
                                    )
                                },
                                onDismissNotificationGroup = viewModel::dismissNotificationGroup,
                                onOpenNotificationAccess = viewModel::openNotificationAccessSettings,
                                onOpenIslandPreset = { preset ->
                                    selectedIslandPreset = preset
                                    navController.navigate(PulseTab.ISLAND.route) { launchSingleTop = true }
                                },
                                onOpenAiPreferences = {
                                    navController.navigate(PulseRoutes.AI_PREFERENCES) { launchSingleTop = true }
                                }
                            )
                        }

                        composable(PulseTab.SETTINGS.route) {
                            SettingsScreen(
                                state = SettingsUiState(
                                    overlayState = state.overlayState,
                                    localAiStatus = state.localAiStatus,
                                    cloudConsentState = state.cloudConsentState,
                                    hasStoredApiKey = state.hasStoredApiKey,
                                    isCheckingLocalAi = state.isCheckingLocalAi
                                ),
                                onOpenAppearance = {
                                    navController.navigate(PulseRoutes.APPEARANCE) { launchSingleTop = true }
                                },
                                onOpenPermissions = {
                                    navController.navigate(PulseRoutes.PERMISSIONS) { launchSingleTop = true }
                                },
                                onOpenPrivacy = {
                                    navController.navigate(PulseRoutes.PRIVACY) { launchSingleTop = true }
                                },
                                onOpenAiPreferences = {
                                    navController.navigate(PulseRoutes.AI_PREFERENCES) { launchSingleTop = true }
                                },
                                onOpenAbout = {
                                    navController.navigate(PulseRoutes.ABOUT) { launchSingleTop = true }
                                },
                                onOpenAdvanced = {
                                    navController.navigate(PulseRoutes.ADVANCED) { launchSingleTop = true }
                                }
                            )
                        }

                        composable(PulseRoutes.APPEARANCE) {
                            AppearanceScreen(
                                appearance = state.appearance,
                                onUpdateAppearance = viewModel::updateAppearance,
                                onResetAppearance = viewModel::resetAppearance,
                                onBack = { navController.popBackStack() }
                            )
                        }

                        composable(PulseRoutes.PERMISSIONS) {
                            PermissionsScreen(
                                state = state,
                                onOpenOverlayPermission = viewModel::openOverlayPermissionSettings,
                                onToggleOverlayMaster = { enabled ->
                                    viewModel.setOverlayMasterSwitch(enabled)
                                },
                                onOpenNotificationAccess = viewModel::openNotificationAccessSettings,
                                onToggleNotificationIntelligence = viewModel::setNotificationIntelligenceEnabled,
                                onBack = { navController.popBackStack() }
                            )
                        }

                        composable(PulseRoutes.PRIVACY) {
                            PrivacyScreen(onBack = { navController.popBackStack() })
                        }

                        composable(PulseRoutes.AI_PREFERENCES) {
                            AiPreferencesScreen(
                                state = state,
                                onCheckLocalAi = { viewModel.checkLocalAiAvailability(force = true) },
                                onDownloadNanoModel = viewModel::downloadNanoModel,
                                onToggleLocalAiFlag = { enabled ->
                                    viewModel.toggleFeatureFlag(
                                        com.pixelpulse.android.core.registry.FeatureId.INTELLIGENCE,
                                        enabled
                                    )
                                },
                                onOpenAdvanced = {
                                    navController.navigate(PulseRoutes.ADVANCED) { launchSingleTop = true }
                                },
                                onBack = { navController.popBackStack() }
                            )
                        }

                        composable(PulseRoutes.ABOUT) {
                            AboutScreen(onBack = { navController.popBackStack() })
                        }

                        composable(PulseRoutes.ADVANCED) {
                            AdvancedSettingsScreen(
                                state = state,
                                onCheckLocalAi = { viewModel.checkLocalAiAvailability(force = true) },
                                onSaveApiKey = viewModel::saveApiKey,
                                onClearApiKey = viewModel::clearApiKey,
                                onTriggerConsentPreviewDemo = viewModel::triggerConsentPreviewDemo,
                                onOpenDeveloperTools = {
                                    navController.navigate(PulseRoutes.DEVELOPER_TOOLS) { launchSingleTop = true }
                                },
                                onBack = { navController.popBackStack() }
                            )
                        }

                        composable(PulseRoutes.DEVELOPER_TOOLS) {
                            DeveloperToolsScreen(
                                state = state,
                                onToggleIslandExpanded = viewModel::toggleIslandExpanded,
                                onDismissEvent = viewModel::dismissEvent,
                                onClearAllEvents = viewModel::clearAllEvents,
                                onSimulateCharging = viewModel::simulateCharging,
                                onSimulateNotification = viewModel::simulateNotification,
                                onSimulateMedia = viewModel::simulateMedia,
                                onSimulateTimer = viewModel::simulateTimer,
                                onApproveProposal = viewModel::approveProposal,
                                onDismissProposal = viewModel::dismissProposal,
                                onToggleFeatureFlag = viewModel::toggleFeatureFlag,
                                onCopyCameraDiagnostics = { viewModel.copyCameraDiagnostics() },
                                onRefreshCameraDiagnostics = viewModel::refreshCameraDiagnostics,
                                onCopyNotificationDiagnostics = { viewModel.copyNotificationLaunchDiagnostics() },
                                onCopyTapDiagnostics = { viewModel.copyIslandTapDiagnostics() },
                                onCopyMediaDiagnostics = { viewModel.copyMediaDiagnostics() },
                                onCopyGeminiDiagnostics = { viewModel.copyGeminiDiagnostics() },
                                onBack = { navController.popBackStack() }
                            )
                        }
                    }

                    state.cloudConsentState.pendingPreview?.let { preview ->
                        CloudConsentPreviewDialog(
                            preview = preview,
                            cloudAiEnabled = state.cloudConsentState.cloudAiEnabled,
                            onApprove = { confirmed ->
                                viewModel.approvePendingCloudPreview(preview, confirmed)
                            },
                            onDeny = { viewModel.denyPendingCloudPreview(preview) }
                        )
                    }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        viewModel.refreshOverlayPermissionAndGeometry()
        viewModel.refreshLocalAiIfStale()
    }
}
