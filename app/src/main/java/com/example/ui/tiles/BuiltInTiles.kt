package com.example.ui.tiles

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.core.ClockSnapshot
import com.example.core.DeviceTelemetry
import com.example.core.FeatureSettings
import com.example.core.LanServerStatus
import com.example.core.MediaComponentTelemetry
import com.example.core.MediaTransportCommand
import com.example.core.NowPlayingHubState
import com.example.core.PlaybackStatus
import com.example.core.TileRegistry
import com.example.core.TileRuntimeData
import com.example.core.TileSlotConfig
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ui.theme.LocalMatrixTokens
import com.example.ui.theme.MatrixTextStyles
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray
import org.json.JSONObject

/**
 * Dispatcher for all registered compact tile renderers.
 * Renders real local data for local tiles, real incoming JSON for bound tiles,
 * and honest STANDBY state whenever no external payload has arrived yet.
 */
@Composable
fun CompactTileContent(
    slot: TileSlotConfig,
    runtimeData: TileRuntimeData?,
    clockFlow: StateFlow<ClockSnapshot>,
    telemetry: DeviceTelemetry,
    mediaTelemetry: MediaComponentTelemetry,
    nowPlaying: NowPlayingHubState,
    lanServer: LanServerStatus,
    settings: FeatureSettings,
    isSysCornerSlot: Boolean,
    onOpenManager: () -> Unit,
    onToggleFullscreen: () -> Unit,
    onExpandTile: () -> Unit,
    onMediaTransportCommand: (sessionKey: String?, command: MediaTransportCommand) -> Unit
) {
    when (slot.type) {
        "clock" -> ClockCompactTile(
            clockFlow = clockFlow,
            telemetry = telemetry,
            lanServer = lanServer,
            settings = settings,
            onSecretTriggerManager = onOpenManager,
            onDoubleTapFullscreen = onToggleFullscreen,
            onSingleTapExpand = onExpandTile
        )
        "device_info" -> DeviceInfoCompactTile(
            slot = slot,
            telemetry = telemetry,
            mediaTelemetry = mediaTelemetry,
            nowPlaying = nowPlaying,
            lanServer = lanServer,
            settings = settings
        )
        "now_playing" -> NowPlayingCompactTile(
            slot = slot,
            nowPlaying = nowPlaying,
            clockFlow = clockFlow,
            isSysCornerSlot = isSysCornerSlot,
            onOpenManager = onOpenManager,
            onTransportCommand = onMediaTransportCommand
        )
        "media_info" -> MediaInfoCompactTile(
            slot = slot,
            media = mediaTelemetry
        )
        "guide" -> GuideCompactTile(
            slot = slot,
            telemetry = telemetry,
            settings = settings
        )
        else -> {
            val payload = runtimeData?.asJsonObject()
            if (payload == null) {
                StandbyTileBody(
                    slot = slot,
                    isSysCornerSlot = isSysCornerSlot,
                    onOpenManager = onOpenManager
                )
            } else {
                when (slot.type) {
                    "focus" -> FocusCompactTile(slot, payload, runtimeData.connectionLabel)
                    "metric" -> MetricCompactTile(slot, payload)
                    "status_grid" -> StatusGridCompactTile(payload)
                    "sparkline" -> SparklineCompactTile(slot, payload)
                    "event_stream" -> EventStreamCompactTile(
                        slot = slot,
                        payload = payload,
                        isSysCornerSlot = isSysCornerSlot,
                        onOpenManager = onOpenManager
                    )
                    "semantic_list" -> SemanticListCompactTile(slot, payload)
                    else -> KvCardCompactTile(slot, payload)
                }
            }
        }
    }
}

@Composable
fun StandbyTileBody(
    slot: TileSlotConfig,
    isSysCornerSlot: Boolean,
    onOpenManager: () -> Unit
) {
    val tokens = LocalMatrixTokens.current
    val meta = TileRegistry.get(slot.type)
    val hint = meta?.standbyHint?.replace("{id}", slot.id)
        ?: "POST /api/v1/tiles/${slot.id}/data"

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 11.dp, vertical = 9.dp),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = slot.title,
                style = MatrixTextStyles.tileEyebrow,
                color = tokens.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            if (isSysCornerSlot) {
                SysManagerTriggerChip(onClick = onOpenManager)
            }
        }

        Column(modifier = Modifier.padding(vertical = 2.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .background(tokens.textMuted)
                )
                Text(
                    text = stringResource(R.string.standby_banner),
                    style = MatrixTextStyles.monoBody,
                    color = tokens.textMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(modifier = Modifier.height(3.dp))
            Text(
                text = hint,
                style = MatrixTextStyles.monoCaption,
                color = tokens.textMuted,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "SLOT: ${slot.id}",
                style = MatrixTextStyles.monoCaption,
                color = tokens.textMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = slot.source.displayUri(slot.id),
                style = MatrixTextStyles.monoCaption,
                color = tokens.textMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
fun SysManagerTriggerChip(onClick: () -> Unit) {
    val tokens = LocalMatrixTokens.current
    Box(
        modifier = Modifier
            .border(1.dp, tokens.gridLine)
            .background(tokens.tileHover)
            .clickable(onClick = onClick)
            .padding(horizontal = 6.dp, vertical = 3.dp)
            .testTag("sys_manager_trigger")
    ) {
        Text(
            text = stringResource(R.string.sys_trigger_label),
            style = MatrixTextStyles.monoCaption.copy(fontWeight = FontWeight.SemiBold),
            color = tokens.cyan
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ClockCompactTile(
    clockFlow: StateFlow<ClockSnapshot>,
    telemetry: DeviceTelemetry,
    lanServer: LanServerStatus,
    settings: FeatureSettings,
    onSecretTriggerManager: () -> Unit,
    onDoubleTapFullscreen: () -> Unit,
    onSingleTapExpand: () -> Unit
) {
    val tokens = LocalMatrixTokens.current
    var secretTapCount by remember { mutableIntStateOf(0) }
    var lastTapMs by remember { mutableLongStateOf(0L) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .combinedClickable(
                onClick = onSingleTapExpand,
                onDoubleClick = onDoubleTapFullscreen
            )
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.weight(1f)
            ) {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .background(if (lanServer.running) tokens.emerald else tokens.textMuted)
                )
                Text(
                    text = if (lanServer.running) "LAN PUSH READY" else "LOCAL CLOCK",
                    style = MatrixTextStyles.monoCaption.copy(fontWeight = FontWeight.SemiBold),
                    color = tokens.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Box(
                modifier = Modifier
                    .clickable {
                        val now = System.currentTimeMillis()
                        secretTapCount = if (now - lastTapMs <= 1200L) secretTapCount + 1 else 1
                        lastTapMs = now
                        if (secretTapCount >= 5) {
                            secretTapCount = 0
                            onSecretTriggerManager()
                        }
                    }
                    .padding(horizontal = 4.dp, vertical = 2.dp)
                    .testTag("secret_host_trigger")
            ) {
                Text(
                    text = "HOST-01",
                    style = MatrixTextStyles.monoCaption,
                    color = tokens.textMuted
                )
            }
        }

        ClockDigitsDisplay(clockFlow = clockFlow)

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = if (lanServer.running) "http://${telemetry.lanIp}:${lanServer.port}" else "SHIFT: ${if (settings.oledPixelShift) "ON" else "OFF"}",
                style = MatrixTextStyles.monoCaption,
                color = if (lanServer.running) tokens.cyan else tokens.textMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Spacer(modifier = Modifier.width(4.dp))
            Text(
                text = if (settings.immersiveFullscreen) "FS:ON" else "FS:OFF",
                style = MatrixTextStyles.monoCaption,
                color = tokens.textMuted
            )
        }
    }
}

@Composable
private fun ClockDigitsDisplay(clockFlow: StateFlow<ClockSnapshot>) {
    val tokens = LocalMatrixTokens.current
    val clock by clockFlow.collectAsStateWithLifecycle()
    Column(modifier = Modifier.padding(vertical = 2.dp)) {
        Row(verticalAlignment = Alignment.Bottom) {
            Text(
                text = clock.hourMinute,
                style = MatrixTextStyles.clockDigits.copy(fontSize = 36.sp, lineHeight = 38.sp),
                color = tokens.textPrimary,
                maxLines = 1
            )
            if (clock.seconds.isNotEmpty()) {
                Text(
                    text = clock.seconds,
                    style = MatrixTextStyles.clockDigits.copy(
                        fontSize = 18.sp,
                        lineHeight = 22.sp,
                        fontWeight = FontWeight.Medium
                    ),
                    color = tokens.cyan,
                    modifier = Modifier.padding(start = 3.dp, bottom = 3.dp),
                    maxLines = 1
                )
            }
        }
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = clock.dateLine,
            style = MatrixTextStyles.monoBody,
            color = tokens.textSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun DeviceInfoCompactTile(
    slot: TileSlotConfig,
    telemetry: DeviceTelemetry,
    mediaTelemetry: MediaComponentTelemetry,
    nowPlaying: NowPlayingHubState,
    lanServer: LanServerStatus,
    settings: FeatureSettings
) {
    val tokens = LocalMatrixTokens.current
    val activeTrack = nowPlaying.activeSession
    val trackSummary = if (activeTrack != null) {
        "[${activeTrack.platform.wire.uppercase()}] ${activeTrack.title}"
    } else if (mediaTelemetry.musicActive) {
        "PLAYING · VOL ${mediaTelemetry.musicVolumePercent}%"
    } else {
        "IDLE · VOL ${mediaTelemetry.musicVolumePercent}%"
    }
    val trackColor = when (activeTrack?.status) {
        PlaybackStatus.PLAYING -> tokens.cyan
        PlaybackStatus.PAUSED -> tokens.amber
        else -> if (mediaTelemetry.musicActive) tokens.cyan else tokens.textPrimary
    }

    val rows = listOf(
        Triple("DEVICE", telemetry.model, tokens.textPrimary),
        Triple("OS", telemetry.osVersion, tokens.textSecondary),
        Triple("SCREEN", telemetry.resolutionDpr, tokens.textPrimary),
        Triple("BATTERY", telemetry.batteryText, if (telemetry.batteryCharging) tokens.emerald else tokens.textPrimary),
        Triple("PLAYING", trackSummary, trackColor),
        Triple("AUDIO", "${mediaTelemetry.primaryOutputLabel} · ${mediaTelemetry.shortCodecSummary()}", tokens.cyan),
        Triple("NETWORK", telemetry.networkStatus, if (telemetry.networkOnline) tokens.emerald else tokens.red),
        Triple("LAN IP", telemetry.lanIp, tokens.cyan),
        Triple(
            "PUSH API",
            if (lanServer.running) ":${lanServer.port} ${if (settings.lanPushAuthEnabled) "TOKEN" else "OPEN"}" else "STOPPED",
            if (lanServer.running) tokens.cyan else tokens.textMuted
        ),
        Triple(
            "SHELL",
            "WL:${if (settings.wakelock) "ON" else "OFF"} · SH:${if (settings.oledPixelShift) "±1" else "OFF"}",
            if (settings.wakelock) tokens.emerald else tokens.textMuted
        )
    )

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 11.dp, vertical = 7.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = slot.title,
                style = MatrixTextStyles.tileEyebrow,
                color = tokens.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = "LIVE",
                style = MatrixTextStyles.monoCaption.copy(fontWeight = FontWeight.SemiBold),
                color = tokens.emerald
            )
        }
        HorizontalDivider(thickness = 1.dp, color = tokens.rowLine)

        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 11.dp, vertical = 3.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            rows.forEachIndexed { idx, (label, value, valueColor) ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = label,
                        style = MatrixTextStyles.monoCaption,
                        color = tokens.textMuted
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = value,
                        style = MatrixTextStyles.monoBody,
                        color = valueColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (idx < rows.lastIndex) {
                    HorizontalDivider(thickness = 1.dp, color = tokens.rowLine)
                }
            }
        }
    }
}

@Composable
private fun GuideCompactTile(
    slot: TileSlotConfig,
    telemetry: DeviceTelemetry,
    settings: FeatureSettings
) {
    val tokens = LocalMatrixTokens.current
    val steps = listOf(
        "01" to ("呼出 Widget 与功能管理页" to "三指轻触屏幕 / 点击右下 SYS [?] / 左上 HOST-01 连击5次 / 键盘 ?"),
        "02" to ("跨平台正在播放媒体 (三端同步)" to "管理页替换或切至「跨平台媒体副屏预设」，同步并控制 Android / Linux (MPRIS) / Windows (SMTC) 播放"),
        "03" to ("点击任意块自定义展开" to "点击瓦片进入专属展开态（跨平台切歌台、三端一键桥接脚本、日志台、曲线极值）"),
        "04" to ("Linux & Windows 一键桥接" to "展开本指南或正在播放块，一键复制 Linux bash / Windows PowerShell 免装依赖桥接命令"),
        "05" to ("场景配置 JSON 热更新" to "PUT /api/v1/scene 下发新矩阵 JSON，无需重装 APK 即刻生效"),
        "06" to ("获取开发文档辅助二次开发" to "点击本指南展开查看完整文档渠道；导出源码见根目录 DEVELOPER_GUIDE.md 或 GET /api/v1/docs")
    )

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 11.dp, vertical = 7.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = slot.title,
                style = MatrixTextStyles.tileEyebrow,
                color = tokens.cyan,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = "可随时替换",
                style = MatrixTextStyles.monoCaption,
                color = tokens.textMuted
            )
        }
        HorizontalDivider(thickness = 1.dp, color = tokens.rowLine)

        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
        ) {
            steps.forEachIndexed { idx, (num, pair) ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 11.dp, vertical = 7.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    Text(
                        text = num,
                        style = MatrixTextStyles.monoBody.copy(fontWeight = FontWeight.Bold),
                        color = tokens.cyan
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = pair.first,
                            style = MatrixTextStyles.sansBody.copy(fontWeight = FontWeight.SemiBold),
                            color = tokens.textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = pair.second,
                            style = MatrixTextStyles.monoCaption,
                            color = tokens.textSecondary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                if (idx < steps.lastIndex) {
                    HorizontalDivider(thickness = 1.dp, color = tokens.rowLine)
                }
            }
        }
    }
}

@Composable
private fun FocusCompactTile(
    slot: TileSlotConfig,
    data: JSONObject,
    connectionLabel: String
) {
    val tokens = LocalMatrixTokens.current
    val code = data.optString("code", "ACT")
    val title = data.optString("title", slot.title)
    val subtitle = data.optString("subtitle", "")
    val tag = data.optString("tag", "ACTIVE")
    val rightMetric = data.optString("rightMetric", "")
    val rightLabel = data.optString("rightLabel", "")
    val progress = data.optDouble("progress", 0.0).toFloat().coerceIn(0f, 100f)

    Box(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 12.dp, vertical = 9.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Box(modifier = Modifier.size(width = 4.dp, height = 11.dp).background(tokens.cyan))
                    Text(
                        text = slot.title,
                        style = MatrixTextStyles.tileEyebrow,
                        color = tokens.cyan,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Box(
                        modifier = Modifier
                            .border(1.dp, tokens.gridLine)
                            .padding(horizontal = 5.dp, vertical = 1.dp)
                    ) {
                        Text(
                            text = tag,
                            style = MatrixTextStyles.monoCaption,
                            color = tokens.textSecondary,
                            maxLines = 1
                        )
                    }
                }
                Text(
                    text = connectionLabel,
                    style = MatrixTextStyles.monoCaption,
                    color = tokens.textMuted
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .background(tokens.tileActive)
                                .border(1.dp, tokens.gridLine)
                                .padding(horizontal = 6.dp, vertical = 2.dp)
                        ) {
                            Text(
                                text = code,
                                style = MatrixTextStyles.monoBody.copy(fontWeight = FontWeight.Bold),
                                color = tokens.cyan
                            )
                        }
                        Text(
                            text = title,
                            style = MatrixTextStyles.sansTitle.copy(fontSize = 16.sp),
                            color = tokens.textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (subtitle.isNotBlank()) {
                        Spacer(modifier = Modifier.height(3.dp))
                        Text(
                            text = subtitle,
                            style = MatrixTextStyles.monoCaption,
                            color = tokens.textSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                if (rightMetric.isNotBlank()) {
                    Spacer(modifier = Modifier.width(10.dp))
                    Column(
                        modifier = Modifier
                            .background(tokens.tileHover)
                            .border(1.dp, tokens.gridLine)
                            .padding(horizontal = 10.dp, vertical = 5.dp),
                        horizontalAlignment = Alignment.End
                    ) {
                        Text(
                            text = rightMetric,
                            style = MatrixTextStyles.clockDigits.copy(fontSize = 20.sp, lineHeight = 22.sp),
                            color = tokens.cyan
                        )
                        if (rightLabel.isNotBlank()) {
                            Text(
                                text = rightLabel,
                                style = MatrixTextStyles.monoCaption,
                                color = tokens.textMuted
                            )
                        }
                    }
                }
            }
            Spacer(modifier = Modifier.height(2.dp))
        }

        // Bottom 2dp edge-flush progress bar
        Box(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .height(2.dp)
                .background(tokens.rowLine)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .fillMaxWidth(progress / 100f)
                    .background(tokens.cyan)
            )
        }
    }
}

@Composable
private fun MetricCompactTile(
    slot: TileSlotConfig,
    data: JSONObject
) {
    val tokens = LocalMatrixTokens.current
    val value = data.optString("value", "--")
    val total = data.optString("total", "")
    val percent = data.optDouble("percent", 0.0).toFloat().coerceIn(0f, 100f)
    val meta1 = data.optString("meta1", "")
    val meta2 = data.optString("meta2", "")

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 11.dp, vertical = 9.dp),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = slot.title,
                style = MatrixTextStyles.tileEyebrow,
                color = tokens.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Text(
                text = "${percent.toInt()}%",
                style = MatrixTextStyles.monoBody.copy(fontWeight = FontWeight.Bold),
                color = tokens.emerald
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Bottom
        ) {
            Row(verticalAlignment = Alignment.Bottom) {
                Text(
                    text = value,
                    style = MatrixTextStyles.clockDigits.copy(fontSize = 30.sp, lineHeight = 32.sp),
                    color = tokens.textPrimary
                )
                if (total.isNotBlank()) {
                    Text(
                        text = "/$total",
                        style = MatrixTextStyles.monoBody.copy(fontSize = 14.sp),
                        color = tokens.textSecondary,
                        modifier = Modifier.padding(start = 3.dp, bottom = 3.dp)
                    )
                }
            }
            Column(horizontalAlignment = Alignment.End) {
                if (meta1.isNotBlank()) {
                    Text(text = meta1, style = MatrixTextStyles.monoCaption, color = tokens.textMuted)
                }
                if (meta2.isNotBlank()) {
                    Text(text = meta2, style = MatrixTextStyles.monoCaption, color = tokens.textMuted)
                }
            }
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(3.dp)
                .background(tokens.rowLine)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .fillMaxWidth(percent / 100f)
                    .background(tokens.emerald)
            )
        }
    }
}

@Composable
private fun StatusGridCompactTile(data: JSONObject) {
    val tokens = LocalMatrixTokens.current
    val nodesArr = data.optJSONArray("nodes") ?: JSONArray()
    val nodes = buildList {
        for (i in 0 until nodesArr.length().coerceAtMost(4)) {
            nodesArr.optJSONObject(i)?.let { add(it) }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(tokens.rowLine),
        verticalArrangement = Arrangement.spacedBy(1.dp)
    ) {
        for (r in 0..1) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(1.dp)
            ) {
                for (c in 0..1) {
                    val node = nodes.getOrNull(r * 2 + c)
                    val state = node?.optString("state", "ok")?.lowercase() ?: "empty"
                    val dotColor = when (state) {
                        "warn", "warning", "building" -> tokens.amber
                        "crit", "critical", "error" -> tokens.red
                        "ok", "healthy", "online" -> tokens.emerald
                        else -> tokens.textMuted
                    }
                    val cellBg = when (state) {
                        "warn", "warning", "building" -> tokens.warnBg
                        "crit", "critical", "error" -> tokens.critBg
                        else -> tokens.tileBg
                    }
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .background(tokens.tileBg)
                            .background(cellBg)
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                        verticalArrangement = Arrangement.SpaceBetween
                    ) {
                        if (node != null) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = node.optString("name", "NODE"),
                                    style = MatrixTextStyles.monoBody.copy(fontWeight = FontWeight.Bold),
                                    color = tokens.textPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                Box(modifier = Modifier.size(6.dp).background(dotColor))
                            }
                            Column {
                                Text(
                                    text = node.optString("metric", ""),
                                    style = MatrixTextStyles.monoCaption,
                                    color = if (state == "ok") tokens.textSecondary else dotColor,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = node.optString("label", ""),
                                    style = MatrixTextStyles.monoCaption.copy(fontSize = 9.sp),
                                    color = tokens.textMuted,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        } else {
                            Text(
                                text = "--",
                                style = MatrixTextStyles.monoCaption,
                                color = tokens.textMuted
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SparklineCompactTile(
    slot: TileSlotConfig,
    data: JSONObject
) {
    val tokens = LocalMatrixTokens.current
    val current = data.optString("current", "--")
    val delta = data.optString("delta", "")
    val sub = data.optString("sub", "")
    val seriesArr = data.optJSONArray("series") ?: JSONArray()
    val series = buildList {
        for (i in 0 until seriesArr.length()) {
            add(seriesArr.optDouble(i, 0.0).toFloat())
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        // Edge-to-edge Canvas sparkline in bottom 58%
        if (series.size >= 2) {
            Canvas(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .fillMaxHeight(0.56f)
            ) {
                val minVal = series.minOrNull() ?: 0f
                val maxVal = series.maxOrNull() ?: 1f
                val span = (maxVal - minVal).coerceAtLeast(1f)
                val linePath = Path()
                val fillPath = Path()
                series.forEachIndexed { idx, v ->
                    val x = (idx.toFloat() / (series.size - 1)) * size.width
                    val norm = (v - minVal) / span
                    val y = size.height - (norm * size.height * 0.82f) - (size.height * 0.08f)
                    if (idx == 0) {
                        linePath.moveTo(x, y)
                        fillPath.moveTo(0f, size.height)
                        fillPath.lineTo(x, y)
                    } else {
                        linePath.lineTo(x, y)
                        fillPath.lineTo(x, y)
                    }
                }
                fillPath.lineTo(size.width, size.height)
                fillPath.close()

                drawPath(
                    path = fillPath,
                    brush = Brush.verticalGradient(
                        colors = listOf(tokens.cyan.copy(alpha = 0.28f), Color.Transparent)
                    )
                )
                drawPath(
                    path = linePath,
                    color = tokens.cyan,
                    style = Stroke(width = 2.5f)
                )
            }
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 11.dp, vertical = 9.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = slot.title,
                    style = MatrixTextStyles.tileEyebrow,
                    color = tokens.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                if (sub.isNotBlank()) {
                    Text(
                        text = sub,
                        style = MatrixTextStyles.monoCaption,
                        color = tokens.cyan
                    )
                }
            }
            Spacer(modifier = Modifier.height(4.dp))
            Row(
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = current,
                    style = MatrixTextStyles.clockDigits.copy(fontSize = 24.sp, lineHeight = 26.sp),
                    color = tokens.textPrimary
                )
                if (delta.isNotBlank()) {
                    Text(
                        text = delta,
                        style = MatrixTextStyles.monoBody,
                        color = if (delta.startsWith("+")) tokens.amber else tokens.emerald,
                        modifier = Modifier.padding(bottom = 2.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun EventStreamCompactTile(
    slot: TileSlotConfig,
    payload: JSONObject,
    isSysCornerSlot: Boolean,
    onOpenManager: () -> Unit
) {
    val tokens = LocalMatrixTokens.current
    val arr = payload.optJSONArray("events") ?: JSONArray()
    val events = buildList {
        val start = (arr.length() - 6).coerceAtLeast(0)
        for (i in start until arr.length()) {
            arr.optJSONObject(i)?.let { add(it) }
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 11.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = slot.title,
                style = MatrixTextStyles.tileEyebrow,
                color = tokens.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            if (isSysCornerSlot) {
                SysManagerTriggerChip(onClick = onOpenManager)
            }
        }
        HorizontalDivider(thickness = 1.dp, color = tokens.rowLine)

        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 11.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.Bottom
            ) {
                events.forEach { ev ->
                    val ts = ev.optString("ts", "--:--:--")
                    val tag = ev.optString("tag", "LOG")
                    val level = ev.optString("level", "info").lowercase()
                    val msg = ev.optString("msg", ev.optString("message", ""))
                    val tagColor = when (level) {
                        "warn", "warning" -> tokens.amber
                        "crit", "error" -> tokens.red
                        "ok", "success" -> tokens.emerald
                        else -> tokens.cyan
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 1.5.dp),
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(text = ts, style = MatrixTextStyles.monoCaption, color = tokens.textMuted)
                        Text(
                            text = "[$tag]",
                            style = MatrixTextStyles.monoCaption.copy(fontWeight = FontWeight.Bold),
                            color = tagColor
                        )
                        Text(
                            text = msg,
                            style = MatrixTextStyles.monoCaption,
                            color = tokens.textSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }

            // Top fade mask
            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .height(14.dp)
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(tokens.tileBg, Color.Transparent)
                        )
                    )
            )
        }
    }
}

@Composable
private fun SemanticListCompactTile(
    slot: TileSlotConfig,
    payload: JSONObject
) {
    val tokens = LocalMatrixTokens.current
    val arr = payload.optJSONArray("items") ?: JSONArray()
    val items = buildList {
        for (i in 0 until arr.length()) {
            arr.optJSONObject(i)?.let { add(it) }
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 11.dp, vertical = 7.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = slot.title,
                style = MatrixTextStyles.tileEyebrow,
                color = tokens.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Box(
                modifier = Modifier
                    .background(tokens.tileHover)
                    .padding(horizontal = 6.dp, vertical = 1.dp)
            ) {
                Text(
                    text = items.size.toString(),
                    style = MatrixTextStyles.monoCaption,
                    color = tokens.textSecondary
                )
            }
        }
        HorizontalDivider(thickness = 1.dp, color = tokens.rowLine)

        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
        ) {
            items.forEach { item ->
                val level = item.optString("level", "normal").lowercase()
                val barColor = when (level) {
                    "crit", "urgent", "error" -> tokens.red
                    "warn", "high" -> tokens.amber
                    "active", "progress" -> tokens.cyan
                    "blocked" -> tokens.rose
                    "ok", "done" -> tokens.emerald
                    else -> Color.Transparent
                }
                val code = item.optString("code", "---")
                val title = item.optString("title", "")
                val badge = item.optString("badge", "")

                Box(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 10.dp, end = 10.dp, top = 7.dp, bottom = 7.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = code,
                            style = MatrixTextStyles.monoBody.copy(fontWeight = FontWeight.SemiBold),
                            color = tokens.textSecondary,
                            modifier = Modifier.width(52.dp),
                            maxLines = 1
                        )
                        Text(
                            text = title,
                            style = MatrixTextStyles.sansBody,
                            color = tokens.textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        if (badge.isNotBlank()) {
                            Box(
                                modifier = Modifier
                                    .border(1.dp, tokens.gridLine)
                                    .padding(horizontal = 5.dp, vertical = 1.dp)
                            ) {
                                Text(
                                    text = badge,
                                    style = MatrixTextStyles.monoCaption,
                                    color = if (barColor == Color.Transparent) tokens.textMuted else barColor
                                )
                            }
                        }
                    }
                    // Left 2dp semantic strip
                    if (barColor != Color.Transparent) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.CenterStart)
                                .width(2.dp)
                                .height(32.dp)
                                .background(barColor)
                        )
                    }
                }
                HorizontalDivider(thickness = 1.dp, color = tokens.rowLine)
            }
        }
    }
}

@Composable
private fun KvCardCompactTile(
    slot: TileSlotConfig,
    payload: JSONObject
) {
    val tokens = LocalMatrixTokens.current
    val entries = remember(payload.toString()) {
        buildList {
            val keys = payload.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                val v = payload.opt(k)?.toString() ?: ""
                add(k to v)
            }
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 11.dp, vertical = 7.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = slot.title,
                style = MatrixTextStyles.tileEyebrow,
                color = tokens.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(text = "KV", style = MatrixTextStyles.monoCaption, color = tokens.cyan)
        }
        HorizontalDivider(thickness = 1.dp, color = tokens.rowLine)

        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 11.dp, vertical = 3.dp)
        ) {
            entries.forEachIndexed { idx, (k, v) ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(text = k, style = MatrixTextStyles.monoCaption, color = tokens.textMuted)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = v,
                        style = MatrixTextStyles.monoBody,
                        color = tokens.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (idx < entries.lastIndex) {
                    HorizontalDivider(thickness = 1.dp, color = tokens.rowLine)
                }
            }
        }
    }
}
