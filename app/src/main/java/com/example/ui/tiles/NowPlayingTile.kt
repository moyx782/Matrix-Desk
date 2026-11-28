package com.example.ui.tiles

import android.graphics.BitmapFactory
import android.util.Base64
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.ClockSnapshot
import com.example.core.DeviceTelemetry
import com.example.core.FeatureSettings
import com.example.core.MediaOsPlatform
import com.example.core.MediaTransportCommand
import com.example.core.NowPlayingHubState
import com.example.core.NowPlayingSession
import com.example.core.PlaybackStatus
import com.example.core.TileSlotConfig
import com.example.data.AndroidMediaSessionBridge
import com.example.data.CrossPlatformMediaScripts
import com.example.ui.theme.LocalMatrixTokens
import com.example.ui.theme.MatrixTextStyles
import kotlinx.coroutines.flow.StateFlow

/**
 * Compact 1px hairline tile displaying currently playing media across:
 * - Local Android (MediaSessionManager)
 * - Linux Desktop (MPRIS2 D-Bus bridge)
 * - Windows 10/11 Desktop (WinRT SMTC bridge)
 *
 * Strictly zero mock/fake songs: renders honest idle/permission state until real playback occurs.
 */
@Composable
fun NowPlayingCompactTile(
    slot: TileSlotConfig,
    nowPlaying: NowPlayingHubState,
    clockFlow: StateFlow<ClockSnapshot>,
    isSysCornerSlot: Boolean,
    onOpenManager: () -> Unit,
    onTransportCommand: (sessionKey: String?, command: MediaTransportCommand) -> Unit
) {
    val tokens = LocalMatrixTokens.current
    val context = LocalContext.current
    val active = nowPlaying.activeSession
    // Only observe 1s clock ticks when a track is actively PLAYING; zero recompositions when IDLE or PAUSED
    val nowMs = if (active?.status == PlaybackStatus.PLAYING) {
        val tick by clockFlow.collectAsStateWithLifecycle()
        tick.timestampMs.takeIf { it > 0L } ?: active.updatedAtMillis
    } else {
        active?.updatedAtMillis ?: 0L
    }

    val statusDotColor = when (active?.status) {
        PlaybackStatus.PLAYING -> tokens.emerald
        PlaybackStatus.PAUSED -> tokens.amber
        else -> if (nowPlaying.androidMusicActiveFallback) tokens.cyan else tokens.textMuted
    }
    val statusBadgeText = when {
        active != null -> "${active.platform.badge} · ${active.status.label}"
        nowPlaying.androidMusicActiveFallback -> "ANDROID AUDIO ACTIVE"
        else -> "IDLE · ANDROID/LINUX/WIN"
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .testTag("now_playing_compact_body")
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(bottom = 3.dp)
        ) {
            // Top hairline header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 11.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Box(modifier = Modifier.size(6.dp).background(statusDotColor))
                    Text(
                        text = active?.sourceBadgeLine() ?: slot.title,
                        style = MatrixTextStyles.tileEyebrow,
                        color = if (active != null) tokens.cyan else tokens.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = statusBadgeText,
                        style = MatrixTextStyles.monoCaption.copy(fontWeight = FontWeight.SemiBold),
                        color = statusDotColor,
                        maxLines = 1
                    )
                    if (isSysCornerSlot) {
                        SysManagerTriggerChip(onClick = onOpenManager)
                    }
                }
            }
            HorizontalDivider(thickness = 1.dp, color = tokens.rowLine)

            if (active != null) {
                val livePos = active.livePositionMs(nowMs)
                val timeText = if (active.durationMs > 0L) {
                    "${NowPlayingSession.formatDurationMmSs(livePos)} / ${NowPlayingSession.formatDurationMmSs(active.durationMs)}"
                } else {
                    NowPlayingSession.formatDurationMmSs(livePos)
                }

                Row(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(horizontal = 11.dp, vertical = 7.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        SquareArtworkThumb(
                            artworkBase64 = active.artworkBase64,
                            platform = active.platform,
                            isPlaying = active.status == PlaybackStatus.PLAYING,
                            sizeDp = 44
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = active.title,
                                style = MatrixTextStyles.sansTitle.copy(fontSize = 15.sp),
                                color = tokens.textPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = active.subtitleLine(),
                                style = MatrixTextStyles.monoCaption,
                                color = tokens.textSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = timeText,
                                style = MatrixTextStyles.monoCaption.copy(fontWeight = FontWeight.SemiBold),
                                color = tokens.cyan,
                                maxLines = 1
                            )
                        }
                    }

                    Spacer(modifier = Modifier.width(8.dp))

                    // Inline crisp 1px transport controls
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        CompactTransportButton(
                            label = "|<",
                            contentDesc = "上一曲",
                            accent = false,
                            tag = "np_compact_prev_${slot.id}",
                            onClick = { onTransportCommand(active.sessionKey, MediaTransportCommand.PREVIOUS) }
                        )
                        CompactTransportButton(
                            label = if (active.status == PlaybackStatus.PLAYING) "||" else ">",
                            contentDesc = if (active.status == PlaybackStatus.PLAYING) "暂停" else "播放",
                            accent = true,
                            tag = "np_compact_toggle_${slot.id}",
                            onClick = { onTransportCommand(active.sessionKey, MediaTransportCommand.PLAY_PAUSE) }
                        )
                        CompactTransportButton(
                            label = ">|",
                            contentDesc = "下一曲",
                            accent = false,
                            tag = "np_compact_next_${slot.id}",
                            onClick = { onTransportCommand(active.sessionKey, MediaTransportCommand.NEXT) }
                        )
                    }
                }
            } else {
                // Honest zero-mock-data ready / permission prompt state
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(horizontal = 11.dp, vertical = 7.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = when {
                                nowPlaying.androidMusicActiveFallback && !nowPlaying.androidNotificationAccessGranted ->
                                    "检测到本机正在播放音频 · 授权后可读取曲名与专辑"
                                !nowPlaying.androidNotificationAccessGranted ->
                                    "等待播放 · 支持本机 Android / Linux (MPRIS) / Windows (SMTC)"
                                else ->
                                    "STANDBY // 当前 Android · Linux · Windows 暂无活跃播放曲目"
                            },
                            style = MatrixTextStyles.monoBody,
                            color = if (nowPlaying.androidMusicActiveFallback) tokens.cyan else tokens.textSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(modifier = Modifier.height(3.dp))
                        Text(
                            text = if (!nowPlaying.androidNotificationAccessGranted) {
                                "点击块展开：一键开启本机媒体读取 或 复制 Linux/Win 桥接命令"
                            } else {
                                "本机播放自动捕获 · 电脑运行 /bridge/linux-mpris.sh 或 windows-smtc.ps1"
                            },
                            style = MatrixTextStyles.monoCaption,
                            color = tokens.textMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    Spacer(modifier = Modifier.width(8.dp))

                    if (!nowPlaying.androidNotificationAccessGranted) {
                        Box(
                            modifier = Modifier
                                .border(1.dp, tokens.cyan)
                                .background(tokens.tileActive)
                                .clickable { AndroidMediaSessionBridge.openNotificationListenerSettings(context) }
                                .padding(horizontal = 8.dp, vertical = 6.dp)
                                .testTag("np_grant_android_btn"),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "开启本机读取",
                                style = MatrixTextStyles.monoCaption.copy(fontWeight = FontWeight.Bold),
                                color = tokens.cyan
                            )
                        }
                    } else if (nowPlaying.androidMusicActiveFallback) {
                        CompactTransportButton(
                            label = "||/>",
                            contentDesc = "播放或暂停",
                            accent = true,
                            tag = "np_fallback_toggle_${slot.id}",
                            onClick = { onTransportCommand(null, MediaTransportCommand.PLAY_PAUSE) }
                        )
                    }
                }
            }
        }

        // Bottom 2dp live playback progress hairline bar
        val progress = active?.progressFraction(nowMs)
            ?: if (nowPlaying.androidMusicActiveFallback) 1f else 0f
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
                    .fillMaxWidth(progress)
                    .background(
                        when (active?.status) {
                            PlaybackStatus.PAUSED -> tokens.amber
                            PlaybackStatus.PLAYING -> tokens.cyan
                            else -> if (nowPlaying.androidMusicActiveFallback) tokens.cyan else Color.Transparent
                        }
                    )
            )
        }
    }
}

@Composable
private fun CompactTransportButton(
    label: String,
    contentDesc: String,
    accent: Boolean,
    tag: String,
    onClick: () -> Unit
) {
    val tokens = LocalMatrixTokens.current
    Box(
        modifier = Modifier
            .defaultMinSize(minWidth = 38.dp, minHeight = 36.dp)
            .border(1.dp, if (accent) tokens.cyan else tokens.gridLine)
            .background(if (accent) tokens.tileActive else tokens.tileHover)
            .clickable(onClickLabel = contentDesc, onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 6.dp)
            .testTag(tag),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            style = MatrixTextStyles.monoCaption.copy(fontWeight = FontWeight.Bold),
            color = if (accent) tokens.cyan else tokens.textPrimary
        )
    }
}

@Composable
private fun SquareArtworkThumb(
    artworkBase64: String?,
    platform: MediaOsPlatform,
    isPlaying: Boolean,
    sizeDp: Int
) {
    val tokens = LocalMatrixTokens.current
    val decodedBitmap = remember(artworkBase64) {
        if (artworkBase64.isNullOrBlank()) {
            null
        } else {
            try {
                val bytes = Base64.decode(artworkBase64, Base64.DEFAULT)
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
            } catch (_: Exception) {
                null
            }
        }
    }

    Box(
        modifier = Modifier
            .size(sizeDp.dp)
            .border(1.dp, if (isPlaying) tokens.cyan else tokens.gridLine)
            .background(tokens.tileHover),
        contentAlignment = Alignment.Center
    ) {
        if (decodedBitmap != null) {
            Image(
                bitmap = decodedBitmap,
                contentDescription = "专辑封面",
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            val shortTag = when (platform) {
                MediaOsPlatform.ANDROID -> "AND"
                MediaOsPlatform.LINUX -> "LNX"
                MediaOsPlatform.WINDOWS -> "WIN"
                MediaOsPlatform.OTHER -> "NET"
            }
            Text(
                text = shortTag,
                style = MatrixTextStyles.monoBody.copy(fontWeight = FontWeight.Bold),
                color = if (isPlaying) tokens.cyan else tokens.textMuted
            )
        }
    }
}

/**
 * Expanded Multi-Platform Now Playing Console & Setup Workspace (Android + Linux MPRIS + Windows SMTC).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun NowPlayingExpandedWorkspace(
    nowPlaying: NowPlayingHubState,
    clockFlow: StateFlow<ClockSnapshot>,
    telemetry: DeviceTelemetry,
    settings: FeatureSettings,
    onCopy: (String, String) -> Unit,
    onRefreshAndroidSessions: () -> Unit,
    onPinSession: (String?) -> Unit,
    onTransportCommand: (sessionKey: String?, command: MediaTransportCommand) -> Unit
) {
    val tokens = LocalMatrixTokens.current
    val context = LocalContext.current
    var subTab by remember { mutableIntStateOf(0) }
    val active = nowPlaying.activeSession
    val nowMs = if (active?.status == PlaybackStatus.PLAYING) {
        val tick by clockFlow.collectAsStateWithLifecycle()
        tick.timestampMs.takeIf { it > 0L } ?: active.updatedAtMillis
    } else {
        active?.updatedAtMillis ?: 0L
    }
    val baseUrl = "http://${telemetry.lanIp}:${settings.lanPushPort}"

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "NOW PLAYING HUB // 跨平台正在播放媒体总控 (ANDROID · LINUX · WINDOWS)",
                style = MatrixTextStyles.tileEyebrow,
                color = tokens.cyan
            )
            HairlineActionButton(
                text = "刷新会话",
                accent = true,
                onClick = onRefreshAndroidSessions,
                tag = "np_refresh_sessions_btn"
            )
        }

        // Session Source Selector Strip (Auto-follow + All connected Android/Linux/Windows sessions)
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            HairlineActionButton(
                text = "自动跟随活跃源 (${nowPlaying.sessions.size})",
                accent = nowPlaying.pinnedSessionKey == null,
                onClick = { onPinSession(null) },
                tag = "np_pin_auto"
            )
            nowPlaying.sessions.forEach { s ->
                HairlineActionButton(
                    text = "[${s.platform.wire.uppercase()}] ${s.playerApp} · ${s.status.label}",
                    accent = nowPlaying.pinnedSessionKey == s.sessionKey,
                    onClick = { onPinSession(s.sessionKey) }
                )
            }
        }

        // Main Active Playback Deck
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, if (active?.status == PlaybackStatus.PLAYING) tokens.cyan else tokens.gridLine)
                .background(tokens.tileHover)
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (active != null) {
                val livePos = active.livePositionMs(nowMs)
                val progress = active.progressFraction(nowMs)

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    SquareArtworkThumb(
                        artworkBase64 = active.artworkBase64,
                        platform = active.platform,
                        isPlaying = active.status == PlaybackStatus.PLAYING,
                        sizeDp = 72
                    )
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .background(tokens.tileActive)
                                    .border(1.dp, tokens.cyan)
                                    .padding(horizontal = 6.dp, vertical = 2.dp)
                            ) {
                                Text(
                                    text = active.platform.badge,
                                    style = MatrixTextStyles.monoCaption.copy(fontWeight = FontWeight.Bold),
                                    color = tokens.cyan
                                )
                            }
                            Text(
                                text = "${active.hostName} · ${active.playerApp}",
                                style = MatrixTextStyles.monoCaption,
                                color = tokens.textSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Text(
                            text = active.title,
                            style = MatrixTextStyles.sansTitle.copy(fontSize = 20.sp),
                            color = tokens.textPrimary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = active.subtitleLine(),
                            style = MatrixTextStyles.monoBody,
                            color = tokens.textSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                // Timeline + Progress Bar
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(4.dp)
                            .background(tokens.rowLine)
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxHeight()
                                .fillMaxWidth(progress)
                                .background(if (active.status == PlaybackStatus.PAUSED) tokens.amber else tokens.cyan)
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = NowPlayingSession.formatDurationMmSs(livePos),
                            style = MatrixTextStyles.monoCaption,
                            color = tokens.cyan
                        )
                        Text(
                            text = active.status.label + (active.volumePercent?.let { " · VOL $it%" } ?: ""),
                            style = MatrixTextStyles.monoCaption,
                            color = tokens.textMuted
                        )
                        Text(
                            text = if (active.durationMs > 0L) NowPlayingSession.formatDurationMmSs(active.durationMs) else "--:--",
                            style = MatrixTextStyles.monoCaption,
                            color = tokens.textSecondary
                        )
                    }
                }

                // Full 48dp+ Transport Controls (Works for Android MediaController AND bidirectional Linux/Windows!)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    ExpandedTransportBtn(
                        text = "|< 上一曲 (PREV)",
                        accent = false,
                        modifier = Modifier.weight(1f),
                        tag = "np_expanded_prev",
                        onClick = { onTransportCommand(active.sessionKey, MediaTransportCommand.PREVIOUS) }
                    )
                    ExpandedTransportBtn(
                        text = if (active.status == PlaybackStatus.PLAYING) "|| 暂停 (PAUSE)" else "> 播放 (PLAY)",
                        accent = true,
                        modifier = Modifier.weight(1.2f),
                        tag = "np_expanded_toggle",
                        onClick = { onTransportCommand(active.sessionKey, MediaTransportCommand.PLAY_PAUSE) }
                    )
                    ExpandedTransportBtn(
                        text = "下一曲 (NEXT) >|",
                        accent = false,
                        modifier = Modifier.weight(1f),
                        tag = "np_expanded_next",
                        onClick = { onTransportCommand(active.sessionKey, MediaTransportCommand.NEXT) }
                    )
                }
            } else {
                Text(
                    text = "// STANDBY — 当前暂无正在播放的媒体会话",
                    style = MatrixTextStyles.monoBody.copy(fontWeight = FontWeight.Bold),
                    color = tokens.textPrimary
                )
                Text(
                    text = "• 本机 Android：点击下方「1. Android 本机」开启通知使用权后，网易云/QQ音乐/Spotify/B站等播放会自动显示。\n• Linux 电脑：复制下方「2. Linux (MPRIS)」单行命令执行，实时同步桌面曲目并支持平板反向切歌。\n• Windows 电脑：复制下方「3. Windows (SMTC)」PowerShell 单行命令执行（免装任何依赖），实时同步并支持反向切歌。",
                    style = MatrixTextStyles.monoCaption.copy(lineHeight = 16.sp),
                    color = tokens.textSecondary
                )
                // Even without metadata permission, allow hardware media key dispatch on local Android
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ExpandedTransportBtn(
                        text = "本机 |<",
                        accent = false,
                        modifier = Modifier.weight(1f),
                        tag = "np_idle_prev",
                        onClick = { onTransportCommand(null, MediaTransportCommand.PREVIOUS) }
                    )
                    ExpandedTransportBtn(
                        text = "本机 播放/暂停",
                        accent = true,
                        modifier = Modifier.weight(1.4f),
                        tag = "np_idle_toggle",
                        onClick = { onTransportCommand(null, MediaTransportCommand.PLAY_PAUSE) }
                    )
                    ExpandedTransportBtn(
                        text = "本机 >|",
                        accent = false,
                        modifier = Modifier.weight(1f),
                        tag = "np_idle_next",
                        onClick = { onTransportCommand(null, MediaTransportCommand.NEXT) }
                    )
                }
            }
        }

        // 4 Platform Bridge & Setup Tabs
        val tabs = listOf(
            "1. Android 本机",
            "2. Linux (MPRIS)",
            "3. Windows (SMTC)",
            "4. 通用 API 契约"
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, tokens.gridLine)
                .background(tokens.gridLine),
            horizontalArrangement = Arrangement.spacedBy(1.dp)
        ) {
            tabs.forEachIndexed { idx, title ->
                val selected = subTab == idx
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .background(if (selected) tokens.tileActive else tokens.tileBg)
                        .clickable { subTab = idx }
                        .padding(vertical = 8.dp)
                        .testTag("np_platform_tab_$idx"),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = title,
                        style = MatrixTextStyles.monoCaption.copy(fontWeight = FontWeight.SemiBold),
                        color = if (selected) tokens.cyan else tokens.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        when (subTab) {
            0 -> {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, tokens.gridLine)
                        .background(tokens.tileHover)
                        .padding(12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "ANDROID MEDIA SESSION // 本机播放会话读取状态",
                            style = MatrixTextStyles.monoCaption,
                            color = tokens.textMuted
                        )
                        Spacer(modifier = Modifier.height(3.dp))
                        Text(
                            text = if (nowPlaying.androidNotificationAccessGranted) {
                                "已授权 (ACTIVE) — 自动监听本机所有音乐/视频 App 的 MediaSession"
                            } else {
                                "未授权 — Android 系统要求在「通知使用权」中勾选 Matrix Desk 以读取曲名、歌手与封面"
                            },
                            style = MatrixTextStyles.monoBody,
                            color = if (nowPlaying.androidNotificationAccessGranted) tokens.emerald else tokens.amber
                        )
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    HairlineActionButton(
                        text = if (nowPlaying.androidNotificationAccessGranted) "系统权限设置" else "前往开启权限",
                        accent = !nowPlaying.androidNotificationAccessGranted,
                        onClick = { AndroidMediaSessionBridge.openNotificationListenerSettings(context) },
                        tag = "np_open_listener_settings_btn"
                    )
                }
            }

            1 -> {
                val linuxOneLine = CrossPlatformMediaScripts.linuxOneLiner(
                    baseUrl = baseUrl,
                    authEnabled = settings.lanPushAuthEnabled,
                    token = settings.lanPushToken
                )
                val systemdCmd = CrossPlatformMediaScripts.linuxSystemdSnippet(
                    baseUrl = baseUrl,
                    authEnabled = settings.lanPushAuthEnabled,
                    token = settings.lanPushToken
                )
                BridgeSnippetBox(
                    title = "LINUX 一键实时推送与反向切歌 (MPRIS2 / playerctl)",
                    subtitle = "支持 Ubuntu / Arch / Debian / Fedora 上的 Spotify、Firefox、Chrome、VLC、MPV、网易云等：",
                    code = linuxOneLine,
                    onCopy = { onCopy("Linux MPRIS 一键命令", linuxOneLine) }
                )
                BridgeSnippetBox(
                    title = "LINUX 开机后台常驻服务 (systemd --user)",
                    subtitle = "写入用户级 systemd 服务，开机自动向平板副屏同步当前播放媒体：",
                    code = systemdCmd,
                    onCopy = { onCopy("Linux Systemd 配置", systemdCmd) }
                )
            }

            2 -> {
                val winOneLine = CrossPlatformMediaScripts.windowsOneLiner(
                    baseUrl = baseUrl,
                    authEnabled = settings.lanPushAuthEnabled,
                    token = settings.lanPushToken
                )
                val winBgCmd = "powershell -WindowStyle Hidden -ExecutionPolicy Bypass -Command \"$winOneLine\""
                BridgeSnippetBox(
                    title = "WINDOWS 10 / 11 一键实时推送与反向切歌 (原生 WinRT SMTC · 零依赖)",
                    subtitle = "无需安装 Python 或 Node，直接在 PowerShell 运行即可读取 Spotify / Edge / Chrome / QQ音乐 / 网易云 / Apple Music / PotPlayer：",
                    code = winOneLine,
                    onCopy = { onCopy("Windows PowerShell 命令", winOneLine) }
                )
                BridgeSnippetBox(
                    title = "WINDOWS 无窗口后台静默运行命令",
                    subtitle = "可在 Win+R 或开机启动脚本中静默常驻，无需在电脑防火墙开放任何入站端口：",
                    code = winBgCmd,
                    onCopy = { onCopy("Windows 后台静默命令", winBgCmd) }
                )
            }

            3 -> {
                val authLine = if (settings.lanPushAuthEnabled) " \\\n  -H \"Authorization: Bearer ${settings.lanPushToken}\"" else ""
                val customPush = "curl -X POST $baseUrl/api/v1/media/now-playing$authLine \\\n  -H \"Content-Type: application/json\" \\\n  -d '{\"platform\":\"linux\",\"host\":\"workstation\",\"player\":\"mpv\",\"title\":\"Track Title\",\"artist\":\"Artist\",\"album\":\"Album\",\"status\":\"playing\",\"positionMs\":42000,\"durationMs\":215000}'"
                val queryCmd = "# 查询当前汇总的 Android + Linux + Windows 播放状态\ncurl -s $baseUrl/api/v1/media/now-playing"
                BridgeSnippetBox(
                    title = "POST /api/v1/media/now-playing (自研脚本 / MPV / Foobar2000 接入)",
                    subtitle = "响应 JSON 中会自动携带 {\"pendingCommand\": \"play_pause\"|\"next\"|\"previous\"} 实现零防火墙反向控制：",
                    code = customPush,
                    onCopy = { onCopy("Now-Playing API Curl", customPush) }
                )
                BridgeSnippetBox(
                    title = "GET /api/v1/media/now-playing (外部查询当前跨平台播放状态)",
                    subtitle = "同一局域网其他设备或脚本可直接拉取当前活跃曲目 JSON：",
                    code = queryCmd,
                    onCopy = { onCopy("查询播放状态命令", queryCmd) }
                )
            }
        }
    }
}

@Composable
private fun ExpandedTransportBtn(
    text: String,
    accent: Boolean,
    modifier: Modifier = Modifier,
    tag: String,
    onClick: () -> Unit
) {
    val tokens = LocalMatrixTokens.current
    Box(
        modifier = modifier
            .defaultMinSize(minHeight = 48.dp)
            .border(1.dp, if (accent) tokens.cyan else tokens.gridLine)
            .background(if (accent) tokens.tileActive else tokens.tileBg)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp)
            .testTag(tag),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            style = MatrixTextStyles.monoBody.copy(fontWeight = FontWeight.Bold),
            color = if (accent) tokens.cyan else tokens.textPrimary,
            maxLines = 1
        )
    }
}

@Composable
private fun BridgeSnippetBox(
    title: String,
    subtitle: String,
    code: String,
    onCopy: () -> Unit
) {
    val tokens = LocalMatrixTokens.current
    Column(modifier = Modifier.fillMaxWidth().border(1.dp, tokens.gridLine)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(tokens.tileActive)
                .padding(horizontal = 10.dp, vertical = 7.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = title,
                style = MatrixTextStyles.monoCaption.copy(fontWeight = FontWeight.Bold),
                color = tokens.cyan,
                modifier = Modifier.weight(1f)
            )
            Spacer(modifier = Modifier.width(8.dp))
            HairlineActionButton(text = "复制命令", accent = true, onClick = onCopy)
        }
        HorizontalDivider(thickness = 1.dp, color = tokens.gridLine)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(tokens.tileHover)
                .padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(text = subtitle, style = MatrixTextStyles.monoCaption, color = tokens.textSecondary)
            Text(
                text = code,
                style = MatrixTextStyles.monoCaption.copy(lineHeight = 16.sp),
                color = tokens.textPrimary,
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, tokens.rowLine)
                    .background(tokens.tileBg)
                    .padding(8.dp)
            )
        }
    }
}
