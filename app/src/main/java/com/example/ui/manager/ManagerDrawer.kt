package com.example.ui.manager

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.core.FeatureSettings
import com.example.core.TileSlotConfig
import com.example.ui.theme.LocalMatrixTokens
import com.example.ui.theme.MatrixTextStyles
import com.example.ui.tiles.HairlineActionButton
import com.example.viewmodel.DashboardUiState
import com.example.viewmodel.ManagerTab

/**
 * Implicit translucent hairline Widget & Feature Manager Drawer,
 * supporting 1-tap expansion to Fullscreen Manager Page.
 */
@Composable
fun ManagerDrawerOverlay(
    state: DashboardUiState,
    onClose: () -> Unit,
    onToggleFullscreen: () -> Unit,
    onSelectTab: (ManagerTab) -> Unit,
    onSelectSlot: (String) -> Unit,
    onSwapSlotType: (String, String) -> Unit,
    onUpdateSlot: (TileSlotConfig) -> Unit,
    onAddSlot: () -> Unit,
    onDeleteSlot: (String) -> Unit,
    onUpdateGridSize: (Int, Int) -> Unit,
    onUpdateSettings: ((FeatureSettings) -> FeatureSettings) -> Unit,
    onRegenerateToken: () -> Unit,
    onSwitchScene: (String) -> Unit,
    onCreateNamedScene: (String) -> Unit,
    onDeleteScene: (String) -> Unit,
    onResetDefaultScene: () -> Unit,
    onImportSceneJson: (String) -> Boolean,
    onFetchRemoteSceneUrl: (String) -> Unit,
    onDismissBanner: () -> Unit
) {
    val tokens = LocalMatrixTokens.current

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(tokens.scrimBg)
            .clickable(onClick = onClose)
            .testTag("manager_drawer_overlay"),
        contentAlignment = Alignment.CenterEnd
    ) {
        val isWideDrawer = maxWidth >= 620.dp
        val drawerModifier = if (state.managerFullscreen || !isWideDrawer) {
            Modifier.fillMaxSize()
        } else {
            Modifier
                .fillMaxHeight()
                .fillMaxWidth(0.68f)
                .widthIn(max = 780.dp)
        }

        Column(
            modifier = drawerModifier
                .background(tokens.drawerBg)
                .border(1.dp, tokens.gridLine)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {}
                )
        ) {
            // Top bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.manager_title),
                        style = MatrixTextStyles.tileEyebrow.copy(fontWeight = FontWeight.Bold),
                        color = tokens.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = stringResource(R.string.manager_subtitle),
                        style = MatrixTextStyles.monoCaption,
                        color = tokens.textMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (isWideDrawer) {
                        HairlineActionButton(
                            text = if (state.managerFullscreen) "抽屉" else "全屏页",
                            accent = false,
                            onClick = onToggleFullscreen,
                            tag = "manager_fullscreen_toggle"
                        )
                    }
                    HairlineActionButton(
                        text = stringResource(R.string.close_esc_label),
                        accent = false,
                        onClick = onClose,
                        tag = "manager_close_button"
                    )
                }
            }
            HorizontalDivider(thickness = 1.dp, color = tokens.gridLine)

            // 3-section hairline tab bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(tokens.gridLine),
                horizontalArrangement = Arrangement.spacedBy(1.dp)
            ) {
                val tabs = listOf(
                    ManagerTab.WIDGETS to stringResource(R.string.tab_widgets),
                    ManagerTab.FEATURES to stringResource(R.string.tab_features),
                    ManagerTab.SCENES to stringResource(R.string.tab_scenes)
                )
                tabs.forEach { (tab, label) ->
                    val active = state.managerTab == tab
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .background(if (active) tokens.tileActive else tokens.tileBg)
                            .clickable { onSelectTab(tab) }
                            .padding(vertical = 11.dp)
                            .testTag("manager_tab_${tab.name.lowercase()}"),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = label,
                            style = MatrixTextStyles.monoBody.copy(fontWeight = FontWeight.SemiBold),
                            color = if (active) tokens.cyan else tokens.textSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
            HorizontalDivider(thickness = 1.dp, color = tokens.gridLine)

            // Status banner inside manager
            if (state.statusBanner != null) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(tokens.tileActive)
                        .padding(horizontal = 16.dp, vertical = 7.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = state.statusBanner,
                        style = MatrixTextStyles.monoCaption,
                        color = tokens.cyan,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        text = "×",
                        style = MatrixTextStyles.monoBody,
                        color = tokens.textMuted,
                        modifier = Modifier
                            .clickable(onClick = onDismissBanner)
                            .padding(start = 10.dp)
                    )
                }
                HorizontalDivider(thickness = 1.dp, color = tokens.gridLine)
            }

            // Tab Body
            val tabScrollState = rememberScrollState()
            LaunchedEffect(state.managerTab) {
                tabScrollState.scrollTo(0)
            }
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(tabScrollState)
                    .padding(16.dp)
            ) {
                when (state.managerTab) {
                    ManagerTab.WIDGETS -> WidgetsManagerTab(
                        scene = state.activeScene,
                        selectedSlotId = state.selectedSlotId,
                        onSelectSlot = onSelectSlot,
                        onSwapSlotType = onSwapSlotType,
                        onUpdateSlot = onUpdateSlot,
                        onAddSlot = onAddSlot,
                        onDeleteSlot = onDeleteSlot,
                        onUpdateGridSize = onUpdateGridSize
                    )

                    ManagerTab.FEATURES -> FeaturesManagerTab(
                        settings = state.settings,
                        telemetry = state.telemetry,
                        lanServer = state.lanServer,
                        onUpdateSettings = onUpdateSettings,
                        onRegenerateToken = onRegenerateToken
                    )

                    ManagerTab.SCENES -> ScenesManagerTab(
                        scenes = state.scenes,
                        activeScene = state.activeScene,
                        telemetry = state.telemetry,
                        settings = state.settings,
                        onSwitchScene = onSwitchScene,
                        onCreateNamedScene = onCreateNamedScene,
                        onDeleteScene = onDeleteScene,
                        onResetDefault = onResetDefaultScene,
                        onImportJson = onImportSceneJson,
                        onFetchRemoteUrl = onFetchRemoteSceneUrl
                    )
                }
            }
        }
    }
}
