package com.example.ui.tiles

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.core.ClockSnapshot
import com.example.core.DeviceTelemetry
import com.example.core.ExpandMode
import com.example.core.FeatureSettings
import com.example.core.LanServerStatus
import com.example.core.MediaComponentTelemetry
import com.example.core.MediaTransportCommand
import com.example.core.NowPlayingHubState
import com.example.core.TileRegistry
import com.example.core.TileRuntimeData
import com.example.core.TileSlotConfig
import com.example.data.CrossPlatformMediaScripts
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ui.theme.LocalMatrixTokens
import com.example.ui.theme.MatrixTextStyles
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

/**
 * Custom Expandable View Host.
 * Renders each tile's specialized expanded workspace (modal / fullscreen / side panel),
 * metadata inspector, copyable LAN push curl snippet, and optional webhook action dispatch.
 */
@Composable
fun ExpandedTileOverlay(
    slot: TileSlotConfig,
    runtimeData: TileRuntimeData?,
    clockFlow: StateFlow<ClockSnapshot>,
    telemetry: DeviceTelemetry,
    mediaTelemetry: MediaComponentTelemetry,
    nowPlaying: NowPlayingHubState,
    lanServer: LanServerStatus,
    settings: FeatureSettings,
    onClose: () -> Unit,
    onSwapTile: () -> Unit,
    onRefreshTelemetry: () -> Unit,
    onClearData: () -> Unit,
    onDispatchWebhook: (actionName: String) -> Unit,
    onPinNowPlayingSession: (String?) -> Unit,
    onMediaTransportCommand: (sessionKey: String?, command: MediaTransportCommand) -> Unit
) {
    val tokens = LocalMatrixTokens.current
    val context = LocalContext.current
    val meta = TileRegistry.get(slot.type)
    var copiedNotice by remember { mutableStateOf<String?>(null) }

    fun copyToClipboard(label: String, text: String) {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        cm?.setPrimaryClip(ClipData.newPlainText(label, text))
        copiedNotice = "已复制: $label"
    }

    val panelAlignment = when (slot.expandMode) {
        ExpandMode.SIDE_PANEL -> Alignment.CenterEnd
        else -> Alignment.Center
    }

    val panelPadding = when (slot.expandMode) {
        ExpandMode.FULLSCREEN -> 0.dp
        ExpandMode.SIDE_PANEL -> 0.dp
        ExpandMode.MODAL -> 20.dp
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(tokens.scrimBg)
            .clickable(onClick = onClose)
            .padding(panelPadding)
            .testTag("expanded_tile_overlay"),
        contentAlignment = panelAlignment
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .then(
                    when (slot.expandMode) {
                        ExpandMode.FULLSCREEN -> Modifier.fillMaxSize()
                        ExpandMode.SIDE_PANEL -> Modifier.fillMaxHeight().fillMaxWidth(0.72f)
                        ExpandMode.MODAL -> Modifier.fillMaxSize()
                    }
                )
                .background(tokens.tileBg)
                .border(1.dp, tokens.cyan)
                .clickable(
                    interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                    indication = null,
                    onClick = {}
                )
        ) {
            val isWide = maxWidth >= 680.dp

            Column(modifier = Modifier.fillMaxSize()) {
                // Header Bar
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Box(
                            modifier = Modifier
                                .background(tokens.cyan)
                                .padding(horizontal = 6.dp, vertical = 3.dp)
                        ) {
                            Text(
                                text = stringResource(R.string.expand_badge),
                                style = MatrixTextStyles.monoCaption.copy(fontWeight = FontWeight.Bold),
                                color = tokens.tileBg
                            )
                        }
                        Text(
                            text = slot.title,
                            style = MatrixTextStyles.sansTitle,
                            color = tokens.textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (isWide) {
                            Text(
                                text = "TYPE: ${slot.type} · ${meta?.expandLabel ?: ""}",
                                style = MatrixTextStyles.monoCaption,
                                color = tokens.textMuted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        HairlineActionButton(
                            text = stringResource(R.string.swap_tile_action),
                            accent = true,
                            onClick = onSwapTile,
                            tag = "expanded_swap_button"
                        )
                        HairlineActionButton(
                            text = stringResource(R.string.close_esc_label),
                            accent = false,
                            onClick = onClose,
                            tag = "expanded_close_button"
                        )
                    }
                }
                HorizontalDivider(thickness = 1.dp, color = tokens.gridLine)

                if (copiedNotice != null) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(tokens.tileActive)
                            .padding(horizontal = 16.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(text = copiedNotice!!, style = MatrixTextStyles.monoCaption, color = tokens.emerald)
                        Text(
                            text = "OK",
                            style = MatrixTextStyles.monoCaption,
                            color = tokens.textMuted,
                            modifier = Modifier.clickable { copiedNotice = null }
                        )
                    }
                    HorizontalDivider(thickness = 1.dp, color = tokens.gridLine)
                }

                // Body: 2-pane on tablet landscape, stacked scrollable on narrow screens
                if (isWide) {
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .background(tokens.gridLine),
                        horizontalArrangement = Arrangement.spacedBy(1.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .weight(7f)
                                .fillMaxHeight()
                                .background(tokens.tileBg)
                        ) {
                            ExpandedPrimaryWorkspace(
                                slot = slot,
                                runtimeData = runtimeData,
                                clockFlow = clockFlow,
                                telemetry = telemetry,
                                mediaTelemetry = mediaTelemetry,
                                nowPlaying = nowPlaying,
                                lanServer = lanServer,
                                settings = settings,
                                onCopy = ::copyToClipboard,
                                onRefreshTelemetry = onRefreshTelemetry,
                                onClearData = onClearData,
                                onDispatchWebhook = onDispatchWebhook,
                                onPinNowPlayingSession = onPinNowPlayingSession,
                                onMediaTransportCommand = onMediaTransportCommand
                            )
                        }
                        Box(
                            modifier = Modifier
                                .weight(5f)
                                .fillMaxHeight()
                                .background(tokens.tileBg)
                        ) {
                            ExpandedSlotMetaPane(
                                slot = slot,
                                runtimeData = runtimeData,
                                telemetry = telemetry,
                                settings = settings,
                                onCopy = ::copyToClipboard
                            )
                        }
                    }
                } else {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState())
                    ) {
                        ExpandedPrimaryWorkspace(
                            slot = slot,
                            runtimeData = runtimeData,
                            clockFlow = clockFlow,
                            telemetry = telemetry,
                            mediaTelemetry = mediaTelemetry,
                            nowPlaying = nowPlaying,
                            lanServer = lanServer,
                            settings = settings,
                            onCopy = ::copyToClipboard,
                            onRefreshTelemetry = onRefreshTelemetry,
                            onClearData = onClearData,
                            onDispatchWebhook = onDispatchWebhook,
                            onPinNowPlayingSession = onPinNowPlayingSession,
                            onMediaTransportCommand = onMediaTransportCommand,
                            nestedInScroll = true
                        )
                        HorizontalDivider(thickness = 1.dp, color = tokens.gridLine)
                        ExpandedSlotMetaPane(
                            slot = slot,
                            runtimeData = runtimeData,
                            telemetry = telemetry,
                            settings = settings,
                            onCopy = ::copyToClipboard,
                            nestedInScroll = true
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ExpandedPrimaryWorkspace(
    slot: TileSlotConfig,
    runtimeData: TileRuntimeData?,
    clockFlow: StateFlow<ClockSnapshot>,
    telemetry: DeviceTelemetry,
    mediaTelemetry: MediaComponentTelemetry,
    nowPlaying: NowPlayingHubState,
    lanServer: LanServerStatus,
    settings: FeatureSettings,
    onCopy: (String, String) -> Unit,
    onRefreshTelemetry: () -> Unit,
    onClearData: () -> Unit,
    onDispatchWebhook: (String) -> Unit,
    onPinNowPlayingSession: (String?) -> Unit,
    onMediaTransportCommand: (String?, MediaTransportCommand) -> Unit,
    nestedInScroll: Boolean = false
) {
    val tokens = LocalMatrixTokens.current
    val baseMod = if (nestedInScroll) {
        Modifier.fillMaxWidth().padding(18.dp)
    } else {
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(18.dp)
    }
    val payload = runtimeData?.asJsonObject()

    Column(modifier = baseMod, verticalArrangement = Arrangement.spacedBy(14.dp)) {
        when (slot.type) {
            "clock" -> {
                val clock by clockFlow.collectAsStateWithLifecycle()
                Text("CLOCK FOCUS // 大屏精准时钟与局域网锚点", style = MatrixTextStyles.tileEyebrow, color = tokens.cyan)
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(
                        text = clock.hourMinute,
                        style = MatrixTextStyles.clockDigits.copy(fontSize = 68.sp, lineHeight = 72.sp),
                        color = tokens.textPrimary
                    )
                    if (clock.seconds.isNotEmpty()) {
                        Text(
                            text = clock.seconds,
                            style = MatrixTextStyles.clockDigits.copy(fontSize = 32.sp, lineHeight = 36.sp),
                            color = tokens.cyan,
                            modifier = Modifier.padding(start = 6.dp, bottom = 6.dp)
                        )
                    }
                }
                Text(text = clock.dateLine, style = MatrixTextStyles.monoBody.copy(fontSize = 15.sp), color = tokens.textSecondary)

                val baseUrl = "http://${telemetry.lanIp}:${settings.lanPushPort}"
                CodeSnippetCard(
                    title = "LAN PUSH ENDPOINT // 本机推送与诊断服务地址",
                    content = "Health:  GET  $baseUrl/api/v1/health\nMedia:   GET  $baseUrl/api/v1/media\nDocs:    GET  $baseUrl/api/v1/docs\nPush:    POST $baseUrl/api/v1/tiles/{tileId}/data\nEvents:  POST $baseUrl/api/v1/tiles/{tileId}/events\nScene:   PUT  $baseUrl/api/v1/scene\nStatus:  ${if (lanServer.running) "RUNNING (${lanServer.requestCount} reqs)" else "STOPPED"}",
                    onCopy = { onCopy("LAN Endpoint", baseUrl) }
                )
            }

            "device_info" -> {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("DEVICE DIAGNOSTICS // 完整本机与媒体实时遥测", style = MatrixTextStyles.tileEyebrow, color = tokens.cyan)
                    HairlineActionButton(text = "刷新采集", accent = true, onClick = onRefreshTelemetry, tag = "refresh_telemetry_btn")
                }
                val items = listOf(
                    "MODEL" to telemetry.model,
                    "OS" to telemetry.osVersion,
                    "DISPLAY" to "${telemetry.resolutionDpr} · ${mediaTelemetry.displayRefreshHz}",
                    "HDR / WCG" to "${mediaTelemetry.hdrCapabilities} · WCG:${if (mediaTelemetry.wideColorGamut) "YES" else "NO"}",
                    "AUDIO STATE" to mediaTelemetry.shortAudioSummary(),
                    "MEDIA CODECS" to "${mediaTelemetry.hardwareCodecs} HW / ${mediaTelemetry.totalCodecs} TOTAL (${mediaTelemetry.videoHwFormats})",
                    "CAMERAS" to mediaTelemetry.cameraSummary,
                    "BATTERY" to telemetry.batteryText,
                    "NETWORK" to telemetry.networkStatus,
                    "LAN IPv4" to telemetry.lanIp,
                    "CPU CORES" to "${telemetry.cpuCores} CORES",
                    "MEMORY" to telemetry.memorySummary,
                    "UPTIME" to telemetry.uptimeSummary,
                    "TIMEZONE" to telemetry.timezone,
                    "WAKELOCK" to if (settings.wakelock) "ACTIVE" else "OFF",
                    "OLED SHIFT" to if (settings.oledPixelShift) "ACTIVE (±1px)" else "OFF"
                )
                KeyValueTable(items)
            }

            "now_playing" -> {
                NowPlayingExpandedWorkspace(
                    nowPlaying = nowPlaying,
                    clockFlow = clockFlow,
                    telemetry = telemetry,
                    settings = settings,
                    onCopy = onCopy,
                    onRefreshAndroidSessions = onRefreshTelemetry,
                    onPinSession = onPinNowPlayingSession,
                    onTransportCommand = onMediaTransportCommand
                )
            }

            "media_info" -> {
                MediaInfoExpandedWorkspace(
                    media = mediaTelemetry,
                    telemetry = telemetry,
                    settings = settings,
                    onCopy = onCopy,
                    onRefreshMedia = onRefreshTelemetry
                )
            }

            "guide" -> {
                Text("API CONTRACT & DEVELOPER DOCS // 跨平台媒体接入与开发文档指南", style = MatrixTextStyles.tileEyebrow, color = tokens.cyan)
                val baseUrl = "http://${telemetry.lanIp}:${settings.lanPushPort}"
                val linuxBridge = CrossPlatformMediaScripts.linuxOneLiner(baseUrl, settings.lanPushAuthEnabled, settings.lanPushToken)
                val winBridge = CrossPlatformMediaScripts.windowsOneLiner(baseUrl, settings.lanPushAuthEnabled, settings.lanPushToken)
                val crossPlatformMediaCmds = "# Linux (MPRIS2 实时同步与平板反向切歌)\n$linuxBridge\n\n# Windows 10/11 PowerShell (原生 WinRT SMTC · 零依赖)\n$winBridge\n\n# 本机 Android：在「瓦片管理」装入「正在播放媒体」块并开启通知使用权即可自动捕获"
                CodeSnippetCard(
                    title = "0. 同步 Android · Linux · Windows 正在播放媒体 (NOW PLAYING)",
                    content = crossPlatformMediaCmds,
                    onCopy = { onCopy("三端媒体桥接命令", crossPlatformMediaCmds) }
                )
                val authLine = if (settings.lanPushAuthEnabled) " \\\n  -H \"Authorization: Bearer ${settings.lanPushToken}\"" else ""
                val pushCmd = "curl -X POST $baseUrl/api/v1/tiles/focus-main/data$authLine \\\n  -H \"Content-Type: application/json\" \\\n  -d '{\"code\":\"AGT-04\",\"title\":\"执行自动化测试流水线\",\"tag\":\"RUNNING\",\"rightMetric\":\"02:18\",\"progress\":68}'"
                CodeSnippetCard(
                    title = "1. 推送单个瓦片实时数据 (POST /api/v1/tiles/{id}/data)",
                    content = pushCmd,
                    onCopy = { onCopy("Push Curl", pushCmd) }
                )
                val mediaAndDocsCmd = "# 拉取当前 Android/Linux/Windows 正在播放曲目\ncurl -s $baseUrl/api/v1/media/now-playing\n\n# 拉取本机实时音频路由/HDR/MediaCodec 清单\ncurl -s $baseUrl/api/v1/media\n\n# 拉取当前宿主自描述开发文档与瓦片 JSON Schema\ncurl -s $baseUrl/api/v1/docs"
                CodeSnippetCard(
                    title = "2. 查询正在播放、媒体硬件与在线开发文档",
                    content = mediaAndDocsCmd,
                    onCopy = { onCopy("Media & Docs Curl", mediaAndDocsCmd) }
                )
                CodeSnippetCard(
                    title = "3. 二次开发三大注册扩展点",
                    content = "• TileRegistry.register(TilePluginMeta) — 注册自定义瓦片（如 now_playing / media_info），自动出现在管理页目录\n• RealtimeDataHub / DataSourceRegistry — 扩展 MQTT / gRPC / 本地硬件传感器源\n• FeatureModuleRegistry.register(FeatureModuleMeta) — 注册自定义全局软件功能模块",
                    onCopy = null
                )
                val devDocsGuide = buildString {
                    appendLine("【一、获取本项目专属二次开发文档】")
                    appendLine("• 离线完整手册：右上角导出源码 ZIP / GitHub 后，打开工程根目录 DEVELOPER_GUIDE.md")
                    appendLine("• 运行时自描述文档：浏览器或终端访问 $baseUrl/api/v1/docs 实时导出全部接口与插件 Schema")
                    appendLine()
                    appendLine("【二、获取 Android 官方权威开发文档】")
                    appendLine("• Jetpack Compose 开发指南：https://developer.android.com/develop/ui/compose")
                    appendLine("• 平板与大屏自适应规范：https://developer.android.com/develop/ui/views/layout/large-screens")
                    appendLine("• Android 媒体与编解码器 (AudioManager/MediaCodec/Media3)：https://developer.android.com/media")
                    appendLine("• Android Kotlin API 索引：https://developer.android.com/reference/kotlin/packages")
                    appendLine()
                    appendLine("【三、结合 AI 编程工具高效继续开发】")
                    appendLine("• 在 Google AI Studio 继续开发：直接在对话提需求，环境内置官方 Android Knowledge Base (android docs) 实时检索最新 API")
                    appendLine("• 在 Android Studio 继续开发：按 Ctrl+Q (macOS 按 F1) 查阅 SDK 源码 KDoc；在 Studio Gemini 中输入 @DEVELOPER_GUIDE.md 注入项目架构上下文")
                    append("• 在 Cursor / Claude Code 开发：将 DEVELOPER_GUIDE.md 加入上下文并配置 Context7 MCP 检索 developer.android.com 最新文档")
                }
                CodeSnippetCard(
                    title = "4. 如何获取开发文档辅助继续开发 (DEVELOPER DOCS & AI WORKFLOW)",
                    content = devDocsGuide,
                    onCopy = { onCopy("开发文档指南", devDocsGuide) }
                )
            }

            "sparkline" -> {
                Text("TREND ANALYTICS // 高精度曲线与历史极值统计", style = MatrixTextStyles.tileEyebrow, color = tokens.cyan)
                val arr = payload?.optJSONArray("series") ?: JSONArray()
                val pts = buildList { for (i in 0 until arr.length()) add(arr.optDouble(i, 0.0).toFloat()) }
                if (pts.size >= 2) {
                    val min = pts.minOrNull() ?: 0f
                    val max = pts.maxOrNull() ?: 0f
                    val avg = pts.average().toFloat()
                    val latest = pts.last()
                    Row(
                        modifier = Modifier.fillMaxWidth().background(tokens.gridLine),
                        horizontalArrangement = Arrangement.spacedBy(1.dp)
                    ) {
                        StatCell("LATEST", String.format(Locale.US, "%.1f", latest), tokens.cyan, Modifier.weight(1f))
                        StatCell("MIN", String.format(Locale.US, "%.1f", min), tokens.emerald, Modifier.weight(1f))
                        StatCell("AVG", String.format(Locale.US, "%.1f", avg), tokens.textPrimary, Modifier.weight(1f))
                        StatCell("MAX", String.format(Locale.US, "%.1f", max), tokens.amber, Modifier.weight(1f))
                    }
                    Canvas(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(190.dp)
                            .border(1.dp, tokens.gridLine)
                            .background(tokens.tileHover)
                            .padding(12.dp)
                    ) {
                        val span = (max - min).coerceAtLeast(1f)
                        for (g in 0..3) {
                            val y = size.height * (g / 3f)
                            drawLine(tokens.rowLine, Offset(0f, y), Offset(size.width, y), strokeWidth = 1f)
                        }
                        val linePath = Path()
                        val areaPath = Path()
                        pts.forEachIndexed { i, v ->
                            val x = (i.toFloat() / (pts.size - 1)) * size.width
                            val y = size.height - ((v - min) / span) * size.height * 0.85f - size.height * 0.07f
                            if (i == 0) {
                                linePath.moveTo(x, y)
                                areaPath.moveTo(0f, size.height)
                                areaPath.lineTo(x, y)
                            } else {
                                linePath.lineTo(x, y)
                                areaPath.lineTo(x, y)
                            }
                        }
                        areaPath.lineTo(size.width, size.height)
                        areaPath.close()
                        drawPath(areaPath, Brush.verticalGradient(listOf(tokens.cyan.copy(alpha = 0.25f), Color.Transparent)))
                        drawPath(linePath, tokens.cyan, style = Stroke(width = 3f))
                    }
                } else {
                    StandbyExpandedNotice(slot)
                }
            }

            "event_stream" -> {
                var query by remember { mutableStateOf("") }
                var levelFilter by remember { mutableStateOf("ALL") }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("EVENT CONSOLE // 可搜索/过滤日志控制台", style = MatrixTextStyles.tileEyebrow, color = tokens.cyan)
                    HairlineActionButton(text = "清空缓冲", accent = false, onClick = onClearData, tag = "clear_events_btn")
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    listOf("ALL", "OK", "WARN", "CRIT").forEach { lvl ->
                        HairlineActionButton(
                            text = lvl,
                            accent = levelFilter == lvl,
                            onClick = { levelFilter = lvl }
                        )
                    }
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .border(1.dp, tokens.gridLine)
                            .padding(horizontal = 8.dp, vertical = 6.dp)
                    ) {
                        if (query.isEmpty()) {
                            Text("过滤关键词...", style = MatrixTextStyles.monoCaption, color = tokens.textMuted)
                        }
                        BasicTextField(
                            value = query,
                            onValueChange = { query = it },
                            textStyle = MatrixTextStyles.monoCaption.copy(color = tokens.textPrimary),
                            cursorBrush = SolidColor(tokens.cyan),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
                val arr = payload?.optJSONArray("events") ?: JSONArray()
                val filtered = buildList {
                    for (i in 0 until arr.length()) {
                        val ev = arr.optJSONObject(i) ?: continue
                        val lvl = ev.optString("level", "info").uppercase(Locale.US)
                        val msg = ev.optString("msg", ev.optString("message", ""))
                        val tag = ev.optString("tag", "")
                        val matchLvl = levelFilter == "ALL" || lvl.contains(levelFilter)
                        val matchQ = query.isBlank() || msg.contains(query, ignoreCase = true) || tag.contains(query, ignoreCase = true)
                        if (matchLvl && matchQ) add(ev)
                    }
                }.reversed()

                if (filtered.isEmpty()) {
                    StandbyExpandedNotice(slot)
                } else {
                    Column(modifier = Modifier.fillMaxWidth().border(1.dp, tokens.gridLine)) {
                        filtered.forEach { ev ->
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(ev.optString("ts", "--:--:--"), style = MatrixTextStyles.monoCaption, color = tokens.textMuted)
                                Text("[${ev.optString("tag", "LOG")}]", style = MatrixTextStyles.monoCaption.copy(fontWeight = FontWeight.Bold), color = tokens.cyan)
                                Text(ev.optString("msg", ev.optString("message", "")), style = MatrixTextStyles.monoCaption, color = tokens.textPrimary)
                            }
                            HorizontalDivider(thickness = 1.dp, color = tokens.rowLine)
                        }
                    }
                }
            }

            "status_grid" -> {
                var filter by remember { mutableStateOf("ALL") }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("NODE HEALTH // 节点状态清单", style = MatrixTextStyles.tileEyebrow, color = tokens.cyan)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("ALL", "OK", "WARN", "CRIT").forEach { f ->
                            HairlineActionButton(text = f, accent = filter == f, onClick = { filter = f })
                        }
                    }
                }
                val arr = payload?.optJSONArray("nodes") ?: JSONArray()
                val nodes = buildList {
                    for (i in 0 until arr.length()) {
                        val n = arr.optJSONObject(i) ?: continue
                        val st = n.optString("state", "ok").uppercase(Locale.US)
                        if (filter == "ALL" || st.startsWith(filter)) add(n)
                    }
                }
                if (nodes.isEmpty()) {
                    StandbyExpandedNotice(slot)
                } else {
                    Column(modifier = Modifier.fillMaxWidth().border(1.dp, tokens.gridLine)) {
                        nodes.forEach { n ->
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(n.optString("name", "NODE"), style = MatrixTextStyles.monoBody.copy(fontWeight = FontWeight.Bold), color = tokens.textPrimary)
                                Text(n.optString("metric", ""), style = MatrixTextStyles.monoBody, color = tokens.cyan)
                                Text(n.optString("label", n.optString("state", "")), style = MatrixTextStyles.monoCaption, color = tokens.textSecondary)
                            }
                            HorizontalDivider(thickness = 1.dp, color = tokens.rowLine)
                        }
                    }
                }
            }

            else -> {
                val meta = TileRegistry.get(slot.type)
                Text("CUSTOM EXPANDABLE WORKSPACE // ${meta?.expandLabel ?: "详情视图"}", style = MatrixTextStyles.tileEyebrow, color = tokens.cyan)
                if (meta != null) {
                    Text(meta.description, style = MatrixTextStyles.sansBody, color = tokens.textSecondary)
                }
                if (payload != null) {
                    CodeSnippetCard(
                        title = "LIVE PAYLOAD SNAPSHOT // 当前实时数据快照",
                        content = payload.toString(2),
                        onCopy = { onCopy("Payload JSON", payload.toString(2)) }
                    )
                } else {
                    StandbyExpandedNotice(slot)
                }

                if (slot.source.webhookActionUrl.isNotBlank()) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        HairlineActionButton(
                            text = "触发 Webhook: ACK",
                            accent = true,
                            onClick = { onDispatchWebhook("ack") }
                        )
                        HairlineActionButton(
                            text = "触发 Webhook: REFRESH",
                            accent = false,
                            onClick = { onDispatchWebhook("refresh") }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ExpandedSlotMetaPane(
    slot: TileSlotConfig,
    runtimeData: TileRuntimeData?,
    telemetry: DeviceTelemetry,
    settings: FeatureSettings,
    onCopy: (String, String) -> Unit,
    nestedInScroll: Boolean = false
) {
    val tokens = LocalMatrixTokens.current
    val meta = TileRegistry.get(slot.type)
    val baseMod = if (nestedInScroll) {
        Modifier.fillMaxWidth().padding(18.dp)
    } else {
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(18.dp)
    }

    Column(modifier = baseMod, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("SLOT METADATA // 槽位配置", style = MatrixTextStyles.tileEyebrow, color = tokens.textSecondary)
        KeyValueTable(
            listOf(
                "SLOT ID" to slot.id,
                "TILE TYPE" to slot.type,
                "GRID POS" to "(${slot.col}, ${slot.row}) · ${slot.colSpan}×${slot.rowSpan}",
                "EXPAND MODE" to slot.expandMode.label,
                "SOURCE TYPE" to slot.source.type.label,
                "ENDPOINT" to slot.source.displayUri(slot.id),
                "ALERT STATE" to (runtimeData?.alertOverride ?: slot.alert).name
            )
        )

        if (meta?.needsSource == true) {
            val baseUrl = "http://${telemetry.lanIp}:${settings.lanPushPort}"
            val authLine = if (settings.lanPushAuthEnabled) " \\\n  -H \"Authorization: Bearer ${settings.lanPushToken}\"" else ""
            val endpoint = if (slot.type == "event_stream") {
                "$baseUrl/api/v1/tiles/${slot.id}/events"
            } else {
                "$baseUrl/api/v1/tiles/${slot.id}/data"
            }
            val curlCmd = "curl -X POST $endpoint$authLine \\\n  -H \"Content-Type: application/json\" \\\n  -d '${meta.samplePayloadJson}'"

            CodeSnippetCard(
                title = "LAN PUSH EXAMPLE // 外部直推命令",
                content = curlCmd,
                onCopy = { onCopy("Curl 命令", curlCmd) }
            )
        }
    }
}

@Composable
private fun StandbyExpandedNotice(slot: TileSlotConfig) {
    val tokens = LocalMatrixTokens.current
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, tokens.gridLine)
            .background(tokens.tileHover)
            .padding(14.dp)
    ) {
        Text(
            text = "// STANDBY — 槽位 ${slot.id} 尚未收到外部真实数据源载荷。\n请通过右侧 LAN Push 命令推送真实 JSON，或在管理页绑定 WebSocket / SSE / HTTP 轮询源。",
            style = MatrixTextStyles.monoCaption,
            color = tokens.textSecondary
        )
    }
}

@Composable
private fun StatCell(label: String, value: String, color: Color, modifier: Modifier) {
    val tokens = LocalMatrixTokens.current
    Column(
        modifier = modifier
            .background(tokens.tileBg)
            .padding(10.dp)
    ) {
        Text(label, style = MatrixTextStyles.monoCaption, color = tokens.textMuted)
        Spacer(modifier = Modifier.height(2.dp))
        Text(value, style = MatrixTextStyles.clockDigits.copy(fontSize = 18.sp), color = color)
    }
}

@Composable
private fun KeyValueTable(rows: List<Pair<String, String>>) {
    val tokens = LocalMatrixTokens.current
    Column(modifier = Modifier.fillMaxWidth().border(1.dp, tokens.gridLine)) {
        rows.forEachIndexed { idx, (k, v) ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 7.dp),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(k, style = MatrixTextStyles.monoCaption, color = tokens.textMuted)
                Spacer(modifier = Modifier.width(12.dp))
                Text(
                    v,
                    style = MatrixTextStyles.monoBody,
                    color = tokens.textPrimary,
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

@Composable
private fun CodeSnippetCard(
    title: String,
    content: String,
    onCopy: (() -> Unit)?
) {
    val tokens = LocalMatrixTokens.current
    Column(modifier = Modifier.fillMaxWidth().border(1.dp, tokens.gridLine)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(tokens.tileActive)
                .padding(horizontal = 10.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(title, style = MatrixTextStyles.monoCaption.copy(fontWeight = FontWeight.SemiBold), color = tokens.textSecondary)
            if (onCopy != null) {
                Text(
                    text = "[${stringResource(R.string.copy_action)}]",
                    style = MatrixTextStyles.monoCaption.copy(fontWeight = FontWeight.Bold),
                    color = tokens.cyan,
                    modifier = Modifier.clickable(onClick = onCopy)
                )
            }
        }
        HorizontalDivider(thickness = 1.dp, color = tokens.gridLine)
        Text(
            text = content,
            style = MatrixTextStyles.monoCaption.copy(lineHeight = 16.sp),
            color = tokens.textPrimary,
            modifier = Modifier
                .fillMaxWidth()
                .background(tokens.tileHover)
                .padding(10.dp)
        )
    }
}

@Composable
fun HairlineActionButton(
    text: String,
    accent: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tag: String? = null
) {
    val tokens = LocalMatrixTokens.current
    Box(
        modifier = modifier
            .border(1.dp, if (accent) tokens.cyan else tokens.gridLine)
            .background(if (accent) tokens.tileActive else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp)
            .then(if (tag != null) Modifier.testTag(tag) else Modifier),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            style = MatrixTextStyles.monoCaption.copy(fontWeight = FontWeight.SemiBold),
            color = if (accent) tokens.cyan else tokens.textSecondary,
            maxLines = 1
        )
    }
}
