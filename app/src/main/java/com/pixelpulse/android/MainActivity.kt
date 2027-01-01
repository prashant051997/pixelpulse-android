package com.pixelpulse.android

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Science
import androidx.compose.material.icons.rounded.Security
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
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.pixelpulse.android.core.theme.PixelPulseColors
import com.pixelpulse.android.core.theme.PixelPulseTheme
import com.pixelpulse.android.settings.SettingsScreen
import com.pixelpulse.android.settings.SettingsUiState
import com.pixelpulse.android.ui.CloudConsentPreviewDialog
import com.pixelpulse.android.ui.DashboardScreen
import com.pixelpulse.android.ui.PermissionsScreen
import com.pixelpulse.android.ui.TestLabScreen
import dagger.hilt.android.AndroidEntryPoint

private enum class PulseDestination(
    val route: String,
    val label: String,
    val icon: ImageVector
) {
    DASHBOARD("dashboard", "Home", Icons.Rounded.Home),
    TEST_LAB("test_lab", "Test Lab", Icons.Rounded.Science),
    PERMISSIONS("permissions", "Safety", Icons.Rounded.Security),
    SETTINGS("settings", "Settings", Icons.Rounded.Settings)
}

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    private val viewModel: PixelPulseViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.BLACK),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.BLACK)
        )

        setContent {
            PixelPulseTheme {
                val state by viewModel.uiState.collectAsStateWithLifecycle()
                val navController = rememberNavController()
                val snackbarHostState = remember { SnackbarHostState() }
                val navBackStackEntry by navController.currentBackStackEntryAsState()
                val currentRoute = navBackStackEntry?.destination?.route

                LaunchedEffect(state.statusBannerMessage) {
                    val message = state.statusBannerMessage ?: return@LaunchedEffect
                    snackbarHostState.showSnackbar(message)
                    viewModel.clearBanner()
                }

                Scaffold(
                    containerColor = PixelPulseColors.AmoledBlack,
                    snackbarHost = { SnackbarHost(snackbarHostState) },
                    bottomBar = {
                        NavigationBar(containerColor = PixelPulseColors.SurfaceContainerLowest) {
                            PulseDestination.entries.forEach { destination ->
                                NavigationBarItem(
                                    selected = currentRoute == destination.route,
                                    onClick = {
                                        navController.navigate(destination.route) {
                                            popUpTo(navController.graph.findStartDestination().id) {
                                                saveState = true
                                            }
                                            launchSingleTop = true
                                            restoreState = true
                                        }
                                    },
                                    icon = {
                                        Icon(
                                            imageVector = destination.icon,
                                            contentDescription = destination.label
                                        )
                                    },
                                    label = { Text(destination.label) }
                                )
                            }
                        }
                    }
                ) { innerPadding ->
                    NavHost(
                        navController = navController,
                        startDestination = PulseDestination.DASHBOARD.route,
                        modifier = Modifier.padding(innerPadding)
                    ) {
                        composable(PulseDestination.DASHBOARD.route) {
                            DashboardScreen(
                                state = state,
                                onToggleIslandExpanded = viewModel::toggleIslandExpanded,
                                onDismissEvent = viewModel::dismissEvent,
                                onToggleOverlayMaster = viewModel::setOverlayMasterSwitch,
                                onNavigateToTestLab = {
                                    navController.navigate(PulseDestination.TEST_LAB.route) {
                                        launchSingleTop = true
                                    }
                                },
                                onNavigateToPermissions = {
                                    navController.navigate(PulseDestination.PERMISSIONS.route) {
                                        launchSingleTop = true
                                    }
                                },
                                onNavigateToSettings = {
                                    navController.navigate(PulseDestination.SETTINGS.route) {
                                        launchSingleTop = true
                                    }
                                }
                            )
                        }
                        composable(PulseDestination.TEST_LAB.route) {
                            TestLabScreen(
                                state = state,
                                onToggleIslandExpanded = viewModel::toggleIslandExpanded,
                                onDismissEvent = viewModel::dismissEvent,
                                onClearAllEvents = viewModel::clearAllEvents,
                                onSimulateCharging = viewModel::simulateCharging,
                                onSimulateNotification = viewModel::simulateNotification,
                                onSimulateMedia = viewModel::simulateMedia,
                                onSimulateTimer = viewModel::simulateTimer,
                                onApproveProposal = viewModel::approveProposal,
                                onDismissProposal = viewModel::dismissProposal
                            )
                        }
                        composable(PulseDestination.PERMISSIONS.route) {
                            PermissionsScreen(
                                state = state,
                                onOpenOverlayPermission = viewModel::openOverlayPermissionSettings,
                                onToggleOverlayMaster = viewModel::setOverlayMasterSwitch
                            )
                        }
                        composable(PulseDestination.SETTINGS.route) {
                            SettingsScreen(
                                state = SettingsUiState(
                                    overlayState = state.overlayState,
                                    localAiStatus = state.localAiStatus,
                                    cloudConsentState = state.cloudConsentState,
                                    hasStoredApiKey = state.hasStoredApiKey,
                                    featureFlags = state.featureFlags,
                                    isCheckingLocalAi = state.isCheckingLocalAi
                                ),
                                onToggleOverlayMaster = viewModel::setOverlayMasterSwitch,
                                onOpenOverlayPermission = viewModel::openOverlayPermissionSettings,
                                onCheckLocalAi = viewModel::checkLocalAiAvailability,
                                onToggleCloudAi = viewModel::setCloudAiEnabled,
                                onSaveApiKey = viewModel::saveApiKey,
                                onClearApiKey = viewModel::clearApiKey,
                                onTriggerConsentPreviewDemo = viewModel::triggerConsentPreviewDemo,
                                onToggleFeatureFlag = viewModel::toggleFeatureFlag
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
    }
}
