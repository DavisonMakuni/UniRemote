package com.purpleblues.uniremote.ui

import android.app.Activity
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.view.SoundEffectConstants
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.purpleblues.uniremote.model.TvKey
import com.purpleblues.uniremote.ui.components.ConfirmationModalOverlay
import com.purpleblues.uniremote.ui.components.FeedbackPill
import com.purpleblues.uniremote.ui.components.PairingCodeDialog
import com.purpleblues.uniremote.ui.components.UniRemoteBottomBar
import com.purpleblues.uniremote.ui.navigation.BottomTab
import com.purpleblues.uniremote.ui.navigation.Routes
import com.purpleblues.uniremote.ui.screens.AddDeviceScreen
import com.purpleblues.uniremote.ui.screens.DeviceDetailsScreen
import com.purpleblues.uniremote.ui.screens.DevicesScreen
import com.purpleblues.uniremote.ui.screens.KeyboardScreen
import com.purpleblues.uniremote.ui.screens.RemoteScreen
import com.purpleblues.uniremote.ui.screens.SettingsScreen
import com.purpleblues.uniremote.ui.screens.SourceSelectionScreen
import com.purpleblues.uniremote.ui.screens.TouchpadScreen
import com.purpleblues.uniremote.ui.theme.BgMain
import com.purpleblues.uniremote.viewmodel.UniRemoteViewModel

// Android 17 (API 37) blocks connections to devices on the home network until the user allows this.
private const val LOCAL_NETWORK_PERMISSION = "android.permission.ACCESS_LOCAL_NETWORK"

private fun hasLocalNetworkPermission(context: Context): Boolean =
    Build.VERSION.SDK_INT < 37 ||
        ContextCompat.checkSelfPermission(context, LOCAL_NETWORK_PERMISSION) ==
        PackageManager.PERMISSION_GRANTED

@Composable
fun UniRemoteApp(
    viewModel: UniRemoteViewModel = viewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route ?: Routes.REMOTE

    val context = LocalContext.current
    val view = LocalView.current
    val haptics = LocalHapticFeedback.current

    val currentTab = BottomTab.entries.firstOrNull { it.route == currentRoute }
    val showBottomBar = currentTab != null

    val navigateToTab: (BottomTab) -> Unit = { tab ->
        navController.navigate(tab.route) {
            popUpTo(navController.graph.findStartDestination().id) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }

    // LOCAL NETWORK PERMISSION: asked the first time the app needs to reach a TV

    var pendingNetworkAction by remember { mutableStateOf<(() -> Unit)?>(null) }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        val action = pendingNetworkAction
        pendingNetworkAction = null
        if (granted) {
            action?.invoke()
        } else {
            viewModel.showMessage(
                "Local network access is needed to reach your TV. Allow it in the app's permissions."
            )
        }
    }

    val withNetworkPermission: (() -> Unit) -> Unit = { action ->
        if (hasLocalNetworkPermission(context)) {
            action()
        } else {
            pendingNetworkAction = action
            permissionLauncher.launch(LOCAL_NETWORK_PERMISSION)
        }
    }

    // LIFECYCLE: reconnect to the last TV when the app opens, close the connection when it leaves

    LifecycleEventEffect(Lifecycle.Event.ON_START) {
        if (hasLocalNetworkPermission(context)) viewModel.onAppStarted()
    }

    LifecycleEventEffect(Lifecycle.Event.ON_STOP) {
        viewModel.onAppStopped((context as? Activity)?.isChangingConfigurations == true)
    }

    // Look for TVs only while the Add Device screen is open
    LaunchedEffect(currentRoute) {
        if (currentRoute == Routes.ADD_DEVICE) {
            withNetworkPermission { viewModel.startDiscovery() }
        } else {
            viewModel.stopDiscovery()
            if (viewModel.uiState.value.isPairing) viewModel.cancelPairing()
        }
    }

    BackHandler(enabled = uiState.confirmationModal != null) {
        viewModel.dismissConfirmationModal()
    }

    // BUTTON FEEDBACK: the two switches in Settings

    val buttonFeedback: () -> Unit = {
        if (uiState.preferences.hapticFeedbackEnabled) {
            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
        }
        if (uiState.preferences.buttonSoundsEnabled) {
            view.playSoundEffect(SoundEffectConstants.CLICK)
        }
    }

    val sendKey: (TvKey) -> Unit = { key ->
        buttonFeedback()
        viewModel.sendKey(key)
    }

    val connect: (String) -> Unit = { id -> withNetworkPermission { viewModel.connectTo(id) } }
    val select: (String) -> Unit = { id -> withNetworkPermission { viewModel.selectDevice(id) } }

    val goToRemoteAfterPairing: () -> Unit = {
        if (navController.currentDestination?.route == Routes.ADD_DEVICE) {
            navController.navigate(Routes.REMOTE) {
                popUpTo(Routes.REMOTE) { inclusive = false }
                launchSingleTop = true
            }
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Scaffold(
            containerColor = BgMain,
            contentWindowInsets = WindowInsets.safeDrawing,
            bottomBar = {
                if (showBottomBar && currentTab != null) {
                    UniRemoteBottomBar(
                        currentTab = currentTab,
                        onTabSelected = navigateToTab
                    )
                }
            }
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                NavHost(
                    navController = navController,
                    startDestination = Routes.REMOTE,
                    enterTransition = { androidx.compose.animation.fadeIn() },
                    exitTransition = { androidx.compose.animation.fadeOut() },
                    popEnterTransition = { androidx.compose.animation.fadeIn() },
                    popExitTransition = { androidx.compose.animation.fadeOut() }
                ) {
                    composable(Routes.REMOTE) {
                        RemoteScreen(
                            uiState = uiState,
                            onSettingsClick = { navController.navigate(Routes.SETTINGS) },
                            onSelectDevice = select,
                            onManageDevices = { navigateToTab(BottomTab.DEVICES) },
                            onTogglePower = {
                                buttonFeedback()
                                viewModel.togglePower()
                            },
                            onSourceClick = {
                                viewModel.prepareSourceSelection()
                                navController.navigate(Routes.SOURCE_SELECTION)
                            },
                            onCommand = sendKey,
                            onPlayPause = {
                                buttonFeedback()
                                viewModel.togglePlayPause()
                            }
                        )
                    }

                    composable(Routes.TOUCHPAD) {
                        TouchpadScreen(
                            uiState = uiState,
                            onSettingsClick = { navController.navigate(Routes.SETTINGS) },
                            onSelectDevice = select,
                            onManageDevices = { navigateToTab(BottomTab.DEVICES) },
                            onCommand = sendKey
                        )
                    }

                    composable(Routes.KEYBOARD) {
                        KeyboardScreen(
                            uiState = uiState,
                            onSettingsClick = { navController.navigate(Routes.SETTINGS) },
                            onSelectDevice = select,
                            onManageDevices = { navigateToTab(BottomTab.DEVICES) },
                            onTextChange = viewModel::updateKeyboardText,
                            onKeyPress = {
                                buttonFeedback()
                                viewModel.appendKeyboardInput(it)
                            },
                            onBackspace = {
                                buttonFeedback()
                                viewModel.backspaceKeyboardInput()
                            },
                            onSendToTv = viewModel::sendTextToTv
                        )
                    }

                    composable(Routes.DEVICES) {
                        DevicesScreen(
                            uiState = uiState,
                            onSettingsClick = { navController.navigate(Routes.SETTINGS) },
                            onAddDeviceClick = { brand ->
                                viewModel.setDiscoveryBrand(brand)
                                navController.navigate(Routes.ADD_DEVICE)
                            },
                            onSelectDevice = select,
                            onOpenDeviceDetails = { deviceId ->
                                viewModel.prepareDeviceDetails(deviceId)
                                navController.navigate(Routes.DEVICE_DETAILS)
                            },
                            onConnectDevice = connect,
                            onDisconnectDevice = viewModel::disconnect,
                            onRemoveDevice = viewModel::removeDevice
                        )
                    }

                    composable(Routes.SOURCE_SELECTION) {
                        SourceSelectionScreen(
                            uiState = uiState,
                            onBackClick = { navController.popBackStack() },
                            onSelectDevice = select,
                            onManageDevices = { navigateToTab(BottomTab.DEVICES) },
                            onSelectInput = viewModel::selectPendingSource,
                            onUseInputClick = {
                                buttonFeedback()
                                viewModel.applySelectedSource {
                                    navController.popBackStack()
                                }
                            }
                        )
                    }

                    composable(Routes.ADD_DEVICE) {
                        AddDeviceScreen(
                            uiState = uiState,
                            onBackClick = { navController.popBackStack() },
                            onSelectBrand = viewModel::setDiscoveryBrand,
                            onRescan = { withNetworkPermission { viewModel.startDiscovery() } },
                            onPairDiscovered = { tv, room ->
                                withNetworkPermission {
                                    viewModel.pairDiscovered(tv, room) { success ->
                                        if (success) goToRemoteAfterPairing()
                                    }
                                }
                            },
                            onPairIp = { ip, room ->
                                withNetworkPermission {
                                    viewModel.pairNewDevice(ip, room) { success ->
                                        if (success) goToRemoteAfterPairing()
                                    }
                                }
                            },
                            onCancelPairing = viewModel::cancelPairing
                        )
                    }

                    composable(Routes.DEVICE_DETAILS) {
                        DeviceDetailsScreen(
                            uiState = uiState,
                            onBackClick = { navController.popBackStack() },
                            onSelectDevice = { id ->
                                select(id)
                                viewModel.prepareDeviceDetails(id)
                            },
                            onOpenRemoteClick = { id ->
                                select(id)
                                navigateToTab(BottomTab.REMOTE)
                            },
                            onReconnectClick = connect,
                            onDisconnectClick = viewModel::disconnect,
                            onAddAnotherTvClick = {
                                viewModel.setDiscoveryBrand(null)
                                navController.navigate(Routes.ADD_DEVICE)
                            },
                            onRenameRoom = { id, room ->
                                val clean = room.trim()
                                if (clean.isNotEmpty()) viewModel.setRoom(id, clean)
                            },
                            onRemoveDevice = { id ->
                                viewModel.removeDevice(id)
                                navController.popBackStack()
                            }
                        )
                    }

                    composable(Routes.SETTINGS) {
                        SettingsScreen(
                            uiState = uiState,
                            onBackClick = { navController.popBackStack() },
                            onToggleHaptic = viewModel::toggleHapticFeedback,
                            onToggleSounds = viewModel::toggleButtonSounds,
                            onManageDevicesClick = {
                                navigateToTab(BottomTab.DEVICES)
                            }
                        )
                    }
                }

                FeedbackPill(
                    message = uiState.banner,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 12.dp)
                )
            }
        }

        if (uiState.pairingCodeRequested) {
            PairingCodeDialog(
                onSubmit = viewModel::submitPairingCode,
                onCancel = viewModel::cancelPairingCode
            )
        }

        ConfirmationModalOverlay(
            modalData = uiState.confirmationModal,
            onDismiss = viewModel::dismissConfirmationModal
        )
    }
}
