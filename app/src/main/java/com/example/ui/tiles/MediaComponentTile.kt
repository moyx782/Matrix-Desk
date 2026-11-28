package com.example.ui.tiles

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.core.DeviceTelemetry
import com.example.core.FeatureSettings
import com.example.core.MediaComponentTelemetry
import com.example.core.TileSlotConfig
import com.example.ui.theme.LocalMatrixTokens
import com.example.ui.theme.MatrixTextStyles

/**
 * Compact 1px hairline tile for real-time Android Media Subsystem & Hardware Codec inspection.
 */
@Composable
fun MediaInfoCompactTile(
    slot: TileSlotConfig,
    media: MediaComponentTelemetry
) {
    val tokens = LocalMatrixTokens.current
    val statusText = if (media.musicActive) "PLAYING" else "IDLE"
    val statusColor = if (media.musicActive) tokens.cyan else tokens.emerald

    val rows = listOf(
        Triple(
            "AUDIO",
            "${if (media.musicMuted) "MUTE" else "VOL ${media.musicVolumePercent}%"} · ${media.ringerMode}",
            if (media.musicMuted) tokens.amber else tokens.textPrimary
        ),
        Triple(
            "ROUTE",
            "${media.primaryOutputLabel} (${media.outputDevices.size}O/${media.inputDevices.size}I)",
            tokens.cyan
        ),
        Triple(
            "ENGINE",
            "${media.nativeSampleRateHz} · ${if (media.lowLatencyAudio) "LOW-LAT" else media.audioMode}",
            tokens.textSecondary
        ),
        Triple(
            "HDR/FPS",
            "${media.displayRefreshHz} · ${media.hdrCapabilities}",
            if (media.hdrCapabilities != "SDR ONLY") tokens.emerald else tokens.textPrimary
        ),
        Triple(
            "CODECS",
            "${media.hardwareCodecs} HW / ${media.totalCodecs} TOTAL",
            tokens.textPrimary
        ),
        Triple(
            "VIDEO HW",
            media.videoHwFormats,
            tokens.cyan
        ),
        Triple(
            "CAMERAS",
            media.cameraSummary,
            tokens.textSecondary
        )
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .testTag("media_compact_body")
    ) {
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
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Box(modifier = Modifier.size(6.dp).background(statusColor))
                Text(
                    text = statusText,
                    style = MatrixTextStyles.monoCaption.copy(fontWeight = FontWeight.Bold),
                    color = statusColor
                )
            }
        }
        HorizontalDivider(thickness = 1.dp, color = tokens.rowLine)

        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 11.dp, vertical = 3.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            rows.forEachIndexed { idx, (label, value, color) ->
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
                        color = color,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (idx < rows.lastIndex) {
                    HorizontalDivider(thickness = 1.dp, color = tokens.rowLine)
                }
            }
        }

        // Bottom 2dp media volume hairline bar
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(2.dp)
                .background(tokens.rowLine)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .fillMaxWidth((media.musicVolumePercent.coerceIn(0, 100)) / 100f)
                    .background(if (media.musicMuted) tokens.amber else tokens.cyan)
            )
        }
    }
}

/**
 * Full Expanded Workspace for Device Media Component Inspection:
 * - Tab 0: Audio Engine, Volume Streams & Connected Audio Sinks/Sources (AudioDeviceInfo)
 * - Tab 1: Display Refresh / HDR / Wide Color Gamut & Camera Sensors
 * - Tab 2: Searchable & Filterable MediaCodec Hardware/Software Inventory
 * - Tab 3: Live Structured JSON & LAN /api/v1/media Query Endpoint
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MediaInfoExpandedWorkspace(
    media: MediaComponentTelemetry,
    telemetry: DeviceTelemetry,
    settings: FeatureSettings,
    onCopy: (String, String) -> Unit,
    onRefreshMedia: () -> Unit
) {
    val tokens = LocalMatrixTokens.current
    var subTab by remember { mutableIntStateOf(0) }
    var codecFilter by remember { mutableStateOf("HW") } // ALL | HW | VIDEO | AUDIO
    var codecQuery by remember { mutableStateOf("") }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "MEDIA SUBSYSTEM DIAGNOSTICS // 本机媒体组件完整诊断",
                style = MatrixTextStyles.tileEyebrow,
                color = tokens.cyan
            )
            HairlineActionButton(
                text = "重扫媒体硬件",
                accent = true,
                onClick = onRefreshMedia,
                tag = "refresh_media_btn"
            )
        }

        // Top 4-metric summary strip
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(tokens.gridLine),
            horizontalArrangement = Arrangement.spacedBy(1.dp)
        ) {
            MediaMetricCell(
                label = "AUDIO STATE",
                value = if (media.musicActive) "PLAYING" else "IDLE",
                sub = "VOL ${media.musicVolumePercent}% (${media.musicVolumeSteps})",
                color = if (media.musicActive) tokens.cyan else tokens.emerald,
                modifier = Modifier.weight(1f)
            )
            MediaMetricCell(
                label = "PRIMARY ROUTE",
                value = media.primaryOutputLabel,
                sub = "${media.outputDevices.size} OUT · ${media.inputDevices.size} IN",
                color = tokens.textPrimary,
                modifier = Modifier.weight(1f)
            )
            MediaMetricCell(
                label = "HW CODECS",
                value = "${media.hardwareCodecs} / ${media.totalCodecs}",
                sub = media.videoHwFormats,
                color = tokens.cyan,
                modifier = Modifier.weight(1f)
            )
            MediaMetricCell(
                label = "DISPLAY MEDIA",
                value = media.displayRefreshHz,
                sub = media.hdrCapabilities,
                color = if (media.hdrCapabilities != "SDR ONLY") tokens.emerald else tokens.textSecondary,
                modifier = Modifier.weight(1f)
            )
        }

        // Sub-tab selector
        val tabTitles = listOf(
            "1. 音频与外设路由",
            "2. 编解码器 (${media.totalCodecs})",
            "3. 显示HDR与镜头",
            "4. JSON / LAN API"
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, tokens.gridLine)
                .background(tokens.gridLine),
            horizontalArrangement = Arrangement.spacedBy(1.dp)
        ) {
            tabTitles.forEachIndexed { index, label ->
                val active = subTab == index
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .background(if (active) tokens.tileActive else tokens.tileBg)
                        .clickable { subTab = index }
                        .padding(vertical = 8.dp)
                        .testTag("media_subtab_$index"),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = label,
                        style = MatrixTextStyles.monoCaption.copy(fontWeight = FontWeight.SemiBold),
                        color = if (active) tokens.cyan else tokens.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        when (subTab) {
            0 -> {
                val audioPairs = listOf(
                    "MUSIC STREAM" to "${media.musicVolumePercent}% (${media.musicVolumeSteps})${if (media.musicMuted) " · MUTED" else ""}",
                    "NOTIFY / ALARM" to "NOTIFY ${media.notificationVolumeSteps} · ALARM ${media.alarmVolumeSteps}",
                    "AUDIO / RINGER MODE" to "MODE: ${media.audioMode} · RINGER: ${media.ringerMode}",
                    "NATIVE SAMPLE RATE" to "${media.nativeSampleRateHz} · BUFFER ${media.framesPerBuffer}",
                    "AUDIO FEATURES" to "LOW-LATENCY:${if (media.lowLatencyAudio) "YES" else "NO"} · PRO:${if (media.proAudio) "YES" else "NO"} · MIDI:${if (media.midiSupported) "YES" else "NO"}"
                )
                MediaKvBox(audioPairs)

                Text(
                    text = "OUTPUT SINKS // 音频输出端点 (${media.outputDevices.size})",
                    style = MatrixTextStyles.monoCaption.copy(fontWeight = FontWeight.Bold),
                    color = tokens.cyan
                )
                AudioEndpointList(media.outputDevices)

                Text(
                    text = "INPUT SOURCES // 音频输入端点 (${media.inputDevices.size})",
                    style = MatrixTextStyles.monoCaption.copy(fontWeight = FontWeight.Bold),
                    color = tokens.textSecondary
                )
                AudioEndpointList(media.inputDevices)
            }

            1 -> {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        listOf(
                            "HW" to "硬件加速 (${media.hardwareCodecs})",
                            "ALL" to "全部 (${media.totalCodecs})",
                            "VIDEO" to "视频",
                            "AUDIO" to "音频"
                        ).forEach { (key, title) ->
                            HairlineActionButton(
                                text = title,
                                accent = codecFilter == key,
                                onClick = { codecFilter = key }
                            )
                        }
                    }
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .border(1.dp, tokens.gridLine)
                            .background(tokens.tileHover)
                            .padding(horizontal = 8.dp, vertical = 6.dp)
                    ) {
                        if (codecQuery.isEmpty()) {
                            Text("搜索 hevc / av01 / opus / c2...", style = MatrixTextStyles.monoCaption, color = tokens.textMuted)
                        }
                        BasicTextField(
                            value = codecQuery,
                            onValueChange = { codecQuery = it },
                            textStyle = MatrixTextStyles.monoCaption.copy(color = tokens.textPrimary),
                            cursorBrush = SolidColor(tokens.cyan),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }

                val filtered = remember(media.codecs, codecFilter, codecQuery) {
                    media.codecs.filter { c ->
                        val matchCat = when (codecFilter) {
                            "HW" -> c.isHardwareAccelerated
                            "VIDEO" -> c.isVideo
                            "AUDIO" -> c.isAudio
                            else -> true
                        }
                        val matchQuery = codecQuery.isBlank() ||
                            c.name.contains(codecQuery, ignoreCase = true) ||
                            c.mimeTypes.any { it.contains(codecQuery, ignoreCase = true) }
                        matchCat && matchQuery
                    }
                }

                if (filtered.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, tokens.gridLine)
                            .padding(12.dp)
                    ) {
                        Text("当前筛选条件下无匹配编解码器组件", style = MatrixTextStyles.monoCaption, color = tokens.textMuted)
                    }
                } else {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, tokens.gridLine)
                    ) {
                        filtered.take(60).forEachIndexed { idx, codec ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 10.dp, vertical = 7.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .border(
                                                    1.dp,
                                                    if (codec.isHardwareAccelerated) tokens.emerald else tokens.gridLine
                                                )
                                                .padding(horizontal = 4.dp, vertical = 1.dp)
                                        ) {
                                            Text(
                                                text = if (codec.isHardwareAccelerated) "HW" else "SW",
                                                style = MatrixTextStyles.monoCaption.copy(fontSize = 9.sp, fontWeight = FontWeight.Bold),
                                                color = if (codec.isHardwareAccelerated) tokens.emerald else tokens.textMuted
                                            )
                                        }
                                        Text(
                                            text = if (codec.isEncoder) "ENC" else "DEC",
                                            style = MatrixTextStyles.monoCaption.copy(fontSize = 9.sp),
                                            color = tokens.cyan
                                        )
                                        Text(
                                            text = codec.name,
                                            style = MatrixTextStyles.monoBody.copy(fontWeight = FontWeight.SemiBold),
                                            color = tokens.textPrimary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    Text(
                                        text = codec.mimeTypes.joinToString(", "),
                                        style = MatrixTextStyles.monoCaption,
                                        color = tokens.textSecondary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                if (codec.maxResolution.isNotBlank()) {
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = codec.maxResolution,
                                        style = MatrixTextStyles.monoCaption,
                                        color = tokens.cyan
                                    )
                                }
                            }
                            if (idx < filtered.take(60).lastIndex) {
                                HorizontalDivider(thickness = 1.dp, color = tokens.rowLine)
                            }
                        }
                    }
                }
            }

            2 -> {
                MediaKvBox(
                    listOf(
                        "REFRESH RATE" to media.displayRefreshHz,
                        "HDR FORMATS" to media.hdrCapabilities,
                        "WIDE COLOR GAMUT" to if (media.wideColorGamut) "SUPPORTED (WCG)" else "STANDARD sRGB",
                        "VIDEO HW DECODERS" to media.videoHwFormats,
                        "CAMERA INVENTORY" to media.cameraSummary
                    )
                )
                if (media.cameraDetails.isNotEmpty()) {
                    Text(
                        text = "CAMERA SENSORS // 摄像头传感器静态参数 (零权限读取)",
                        style = MatrixTextStyles.monoCaption.copy(fontWeight = FontWeight.Bold),
                        color = tokens.cyan
                    )
                    Column(modifier = Modifier.fillMaxWidth().border(1.dp, tokens.gridLine)) {
                        media.cameraDetails.forEachIndexed { idx, line ->
                            Text(
                                text = line,
                                style = MatrixTextStyles.monoBody,
                                color = tokens.textPrimary,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)
                            )
                            if (idx < media.cameraDetails.lastIndex) {
                                HorizontalDivider(thickness = 1.dp, color = tokens.rowLine)
                            }
                        }
                    }
                }
            }

            3 -> {
                val apiEndpoint = "http://${telemetry.lanIp}:${settings.lanPushPort}/api/v1/media"
                val curlMedia = "curl -s $apiEndpoint"
                val jsonSnapshot = remember(media) { media.toJson().toString(2) }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, tokens.gridLine)
                        .background(tokens.tileHover)
                        .padding(10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("局域网实时拉取本机媒体组件接口 (GET /api/v1/media)", style = MatrixTextStyles.monoCaption, color = tokens.cyan)
                        Text(curlMedia, style = MatrixTextStyles.monoBody, color = tokens.textPrimary)
                    }
                    HairlineActionButton(
                        text = "复制命令",
                        accent = true,
                        onClick = { onCopy("Media API Curl", curlMedia) }
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("结构化媒体遥测 JSON", style = MatrixTextStyles.monoCaption, color = tokens.textSecondary)
                    HairlineActionButton(
                        text = "复制全量 JSON",
                        accent = false,
                        onClick = { onCopy("Media JSON", jsonSnapshot) }
                    )
                }
                Text(
                    text = jsonSnapshot,
                    style = MatrixTextStyles.monoCaption.copy(lineHeight = 15.sp),
                    color = tokens.textPrimary,
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, tokens.gridLine)
                        .background(tokens.tileHover)
                        .padding(10.dp)
                )
            }
        }
    }
}

@Composable
private fun MediaMetricCell(
    label: String,
    value: String,
    sub: String,
    color: Color,
    modifier: Modifier = Modifier
) {
    val tokens = LocalMatrixTokens.current
    Column(
        modifier = modifier
            .background(tokens.tileBg)
            .padding(horizontal = 10.dp, vertical = 8.dp)
    ) {
        Text(label, style = MatrixTextStyles.monoCaption, color = tokens.textMuted, maxLines = 1)
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = value,
            style = MatrixTextStyles.monoBody.copy(fontSize = 14.sp, fontWeight = FontWeight.Bold),
            color = color,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = sub,
            style = MatrixTextStyles.monoCaption.copy(fontSize = 9.sp),
            color = tokens.textSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun MediaKvBox(rows: List<Pair<String, String>>) {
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
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = v,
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
private fun AudioEndpointList(devices: List<com.example.core.AudioDeviceEndpoint>) {
    val tokens = LocalMatrixTokens.current
    if (devices.isEmpty()) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, tokens.gridLine)
                .padding(10.dp)
        ) {
            Text("未检测到物理音频端点", style = MatrixTextStyles.monoCaption, color = tokens.textMuted)
        }
        return
    }
    Column(modifier = Modifier.fillMaxWidth().border(1.dp, tokens.gridLine)) {
        devices.forEachIndexed { idx, d ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 7.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    Box(
                        modifier = Modifier
                            .border(1.dp, tokens.cyan)
                            .padding(horizontal = 5.dp, vertical = 1.dp)
                    ) {
                        Text(d.typeLabel, style = MatrixTextStyles.monoCaption.copy(fontSize = 9.sp), color = tokens.cyan)
                    }
                    Text(
                        text = d.productName,
                        style = MatrixTextStyles.monoBody,
                        color = tokens.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Text(
                    text = "${d.channelsSummary} · ${d.sampleRatesSummary}",
                    style = MatrixTextStyles.monoCaption,
                    color = tokens.textSecondary
                )
            }
            if (idx < devices.lastIndex) {
                HorizontalDivider(thickness = 1.dp, color = tokens.rowLine)
            }
        }
    }
}
