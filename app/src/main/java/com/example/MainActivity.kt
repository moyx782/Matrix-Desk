package com.example

import android.content.pm.ActivityInfo
import android.os.Build
import android.os.Bundle
import android.view.KeyEvent
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ui.grid.AdaptiveMatrixHost
import com.example.ui.grid.MatrixTileSurface
import com.example.ui.manager.ManagerDrawerOverlay
import com.example.ui.theme.MatrixDeskTheme
import com.example.ui.theme.ThemeTokenRegistry
import com.example.ui.tiles.CompactTileContent
import com.example.ui.tiles.ExpandedTileOverlay
import com.example.viewmodel.DashboardUiState
import com.example.viewmodel.DashboardViewModel
import com.example.viewmodel.ManagerTab

class MainActivity : ComponentActivity() {

    private val viewModel: DashboardViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        setContent {
            val uiState by viewModel.uiState.collectAsStateWithLifecycle()
            val tokens = ThemeTokenRegistry.resolve(
                themeId = uiState.settings.themeId,
                customAccentHex = uiState.settings.customAccentHex
            )

            // Sync Android Desktop Secondary-Display Shell capabilities
            LaunchedEffect(uiState.settings.immersiveFullscreen, tokens.isDark) {
                applySystemBarState(
                    immersive = uiState.settings.immersiveFullscreen,
                    darkIcons = !tokens.isDark
                )
            }

            LaunchedEffect(uiState.settings.wakelock) {
                if (uiState.settings.wakelock) {
                    window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                } else {
                    window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                }
            }

            LaunchedEffect(uiState.settings.landscapeLock) {
                requestedOrientation = if (uiState.settings.landscapeLock) {
                    ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                } else {
                    ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                }
            }

            LaunchedEffect(uiState.settings.ecoLowPowerMode, uiState.settings.brightnessCapPercent) {
                applyThermalAndDisplayPolicy(
                    ecoMode = uiState.settings.ecoLowPowerMode,
                    brightnessPercent = uiState.settings.brightnessCapPercent
                )
            }

            MatrixDeskTheme(tokens = tokens) {
                MatrixDeskRootScreen(
                    state = uiState,
                    viewModel = viewModel
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        viewModel.onAppResumed()
    }

    override fun onStop() {
        super.onStop()
        viewModel.onAppPaused()
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        val unicode = event?.unicodeChar ?: 0
        if (unicode == '?'.code || (keyCode == KeyEvent.KEYCODE_SLASH && event?.isShiftPressed == true)) {
            if (viewModel.uiState.value.managerOpen) {
                viewModel.closeManager()
            } else {
                viewModel.openManager()
            }
            return true
        }
        if (keyCode == KeyEvent.KEYCODE_ESCAPE) {
            val s = viewModel.uiState.value
            if (s.expandedSlotId != null) {
                viewModel.closeExpandedTile()
                return true
            }
            if (s.managerOpen) {
                viewModel.closeManager()
                return true
            }
        }
        return super.onKeyDown(keyCode, event)
    }

    private fun applySystemBarState(immersive: Boolean, darkIcons: Boolean) {
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        controller.isAppearanceLightStatusBars = darkIcons
        controller.isAppearanceLightNavigationBars = darkIcons
        controller.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        if (immersive) {
            controller.hide(WindowInsetsCompat.Type.systemBars())
        } else {
            controller.show(WindowInsetsCompat.Type.systemBars())
        }
    }

    private fun applyThermalAndDisplayPolicy(ecoMode: Boolean, brightnessPercent: Int) {
        val lp = window.attributes
        lp.screenBrightness = if (brightnessPercent in 5..100) {
            brightnessPercent / 100f
        } else {
            WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
        }
        lp.preferredRefreshRate = if (ecoMode) 60f else 0f

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            lp.preferredDisplayModeId = if (ecoMode) {
                runCatching {
                    val dm = getSystemService(android.hardware.display.DisplayManager::class.java)
                    val currentDisplay = window.decorView.display
                        ?: dm?.getDisplay(android.view.Display.DEFAULT_DISPLAY)
                    if (currentDisplay != null) {
                        val curMode = currentDisplay.mode
                        currentDisplay.supportedModes
                            .filter {
                                it.physicalWidth == curMode.physicalWidth &&
                                    it.physicalHeight == curMode.physicalHeight &&
                                    it.refreshRate in 48f..61f
                            }
                            .maxByOrNull { it.refreshRate }
                            ?.modeId ?: 0
                    } else {
                        0
                    }
                }.getOrDefault(0)
            } else {
                0
            }
        }
        window.attributes = lp
    }
}

@Composable
private fun MatrixDeskRootScreen(
    state: DashboardUiState,
    viewModel: DashboardViewModel
) {
    // Handle Android Back button cleanly for Expanded View and Manager Drawer
    BackHandler(enabled = state.expandedSlotId != null || state.managerOpen) {
        when {
            state.expandedSlotId != null -> viewModel.closeExpandedTile()
            state.managerOpen -> viewModel.closeManager()
        }
    }

    val tokens = com.example.ui.theme.LocalMatrixTokens.current
    val insetsModifier = if (state.settings.immersiveFullscreen) {
        Modifier
    } else {
        Modifier.windowInsetsPadding(WindowInsets.safeDrawing)
    }

    // 3-finger simultaneous touch detector to toggle Manager Drawer without blocking single-finger clicks
    val threeFingerModifier = Modifier.pointerInput(Unit) {
        var triggeredInGesture = false
        awaitPointerEventScope {
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                val pressedCount = event.changes.count { it.pressed }
                if (pressedCount >= 3 && !triggeredInGesture) {
                    triggeredInGesture = true
                    if (viewModel.uiState.value.managerOpen) {
                        viewModel.closeManager()
                    } else {
                        viewModel.openManager()
                    }
                } else if (pressedCount == 0) {
                    triggeredInGesture = false
                }
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(tokens.tileBg)
            .then(insetsModifier)
            .then(threeFingerModifier)
    ) {
        // Pure borderless N x M 1px hairline matrix
        AdaptiveMatrixHost(
            scene = state.activeScene,
            modifier = Modifier.fillMaxSize()
        ) { slot, isSysCornerSlot ->
            val runtime = state.runtimeData[slot.id]
            val effectiveAlert = runtime?.alertOverride ?: slot.alert

            MatrixTileSurface(
                slotId = slot.id,
                alertLevel = effectiveAlert,
                alertBorderEnabled = state.settings.alertBorderEnabled,
                pulseVersion = runtime?.pulseVersion ?: 0L,
                pixelShiftOffset = state.pixelShiftOffset,
                onClick = { viewModel.openExpandedTile(slot.id) }
            ) {
                CompactTileContent(
                    slot = slot,
                    runtimeData = runtime,
                    clockFlow = viewModel.clockFlow,
                    telemetry = state.telemetry,
                    mediaTelemetry = state.mediaTelemetry,
                    nowPlaying = state.nowPlaying,
                    lanServer = state.lanServer,
                    settings = state.settings,
                    isSysCornerSlot = isSysCornerSlot,
                    onOpenManager = { viewModel.openManager(ManagerTab.WIDGETS) },
                    onToggleFullscreen = { viewModel.toggleImmersiveFullscreen() },
                    onExpandTile = { viewModel.openExpandedTile(slot.id) },
                    onMediaTransportCommand = { sessionKey, cmd ->
                        viewModel.dispatchMediaTransportCommand(sessionKey, cmd)
                    }
                )
            }
        }

        // Custom Expandable View Overlay
        val expandedSlot = state.expandedSlotId?.let { id ->
            state.activeScene.slots.find { it.id == id }
        }
        AnimatedVisibility(
            visible = expandedSlot != null,
            enter = fadeIn(),
            exit = fadeOut()
        ) {
            if (expandedSlot != null) {
                ExpandedTileOverlay(
                    slot = expandedSlot,
                    runtimeData = state.runtimeData[expandedSlot.id],
                    clockFlow = viewModel.clockFlow,
                    telemetry = state.telemetry,
                    mediaTelemetry = state.mediaTelemetry,
                    nowPlaying = state.nowPlaying,
                    lanServer = state.lanServer,
                    settings = state.settings,
                    onClose = { viewModel.closeExpandedTile() },
                    onSwapTile = {
                        viewModel.openManager(
                            tab = ManagerTab.WIDGETS,
                            selectSlotId = expandedSlot.id
                        )
                    },
                    onRefreshTelemetry = { viewModel.refreshTelemetryNow() },
                    onClearData = { viewModel.clearTileRuntimeData(expandedSlot.id) },
                    onDispatchWebhook = { action ->
                        viewModel.dispatchTileWebhookAction(expandedSlot.id, action)
                    },
                    onPinNowPlayingSession = { key -> viewModel.pinNowPlayingSession(key) },
                    onMediaTransportCommand = { sessionKey, cmd ->
                        viewModel.dispatchMediaTransportCommand(sessionKey, cmd)
                    }
                )
            }
        }

        // Implicit Widget & Feature Manager Drawer / Fullscreen Page
        AnimatedVisibility(
            visible = state.managerOpen,
            enter = slideInHorizontally(initialOffsetX = { it / 2 }) + fadeIn(),
            exit = slideOutHorizontally(targetOffsetX = { it / 2 }) + fadeOut()
        ) {
            ManagerDrawerOverlay(
                state = state,
                onClose = { viewModel.closeManager() },
                onToggleFullscreen = { viewModel.toggleManagerFullscreen() },
                onSelectTab = { viewModel.setManagerTab(it) },
                onSelectSlot = { viewModel.selectSlot(it) },
                onSwapSlotType = { id, type -> viewModel.swapSlotType(id, type) },
                onUpdateSlot = { viewModel.updateSlot(it) },
                onAddSlot = { viewModel.addSlotInEmptySpace() },
                onDeleteSlot = { viewModel.deleteSlot(it) },
                onUpdateGridSize = { cols, rows -> viewModel.updateGridDimensions(cols, rows) },
                onUpdateSettings = { viewModel.updateSettings(it) },
                onRegenerateToken = { viewModel.regenerateLanToken() },
                onSwitchScene = { viewModel.switchScene(it) },
                onCreateNamedScene = { viewModel.createNamedScene(it) },
                onDeleteScene = { viewModel.deleteScene(it) },
                onResetDefaultScene = { viewModel.resetToDefaultScene() },
                onImportSceneJson = { viewModel.importSceneJson(it) },
                onFetchRemoteSceneUrl = { viewModel.fetchSceneFromUrl(it) },
                onDismissBanner = { viewModel.clearBanner() }
            )
        }
    }
}
