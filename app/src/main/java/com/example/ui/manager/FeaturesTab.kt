package com.example.ui.manager

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.core.DeviceTelemetry
import com.example.core.FeatureModuleRegistry
import com.example.core.FeatureSettings
import com.example.core.LanServerStatus
import com.example.ui.theme.LocalMatrixTokens
import com.example.ui.theme.MatrixTextStyles
import com.example.ui.tiles.HairlineActionButton

@Composable
fun FeaturesManagerTab(
    settings: FeatureSettings,
    telemetry: DeviceTelemetry,
    lanServer: LanServerStatus,
    onUpdateSettings: ((FeatureSettings) -> FeatureSettings) -> Unit,
    onRegenerateToken: () -> Unit
) {
    val tokens = LocalMatrixTokens.current
    val context = LocalContext.current
    val modules = remember { FeatureModuleRegistry.all() }
    var portDraft by remember(settings.lanPushPort) { mutableStateOf(settings.lanPushPort.toString()) }
    var accentDraft by remember(settings.customAccentHex) { mutableStateOf(settings.customAccentHex) }
    var feedback by remember { mutableStateOf<String?>(null) }

    fun copyText(label: String, value: String) {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        cm?.setPrimaryClip(ClipData.newPlainText(label, value))
        feedback = "已复制 $label"
    }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
            text = "所有软件级功能均通过 FeatureModuleRegistry 模块化注册，二次开发可自由扩展自定义全局模块：",
            style = MatrixTextStyles.monoCaption,
            color = tokens.textSecondary
        )

        if (feedback != null) {
            Text(
                text = feedback!!,
                style = MatrixTextStyles.monoCaption,
                color = tokens.emerald,
                modifier = Modifier
                    .fillMaxWidth()
                    .background(tokens.tileActive)
                    .border(1.dp, tokens.gridLine)
                    .padding(horizontal = 10.dp, vertical = 6.dp)
            )
        }

        modules.forEach { mod ->
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, tokens.gridLine)
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "${mod.name} (${mod.subtitle})",
                            style = MatrixTextStyles.sansBody.copy(fontWeight = FontWeight.SemiBold),
                            color = tokens.textPrimary
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = mod.description,
                            style = MatrixTextStyles.monoCaption,
                            color = tokens.textSecondary
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))

                    when (mod.id) {
                        "theme" -> HairlineActionButton(
                            text = if (settings.themeId == "oled") "OLED 深邃黑" else "墨水屏浅色",
                            accent = true,
                            onClick = {
                                onUpdateSettings {
                                    it.copy(themeId = if (it.themeId == "oled") "eink" else "oled")
                                }
                            },
                            tag = "feature_toggle_theme"
                        )
                        "immersive_fullscreen" -> HairlineActionButton(
                            text = if (settings.immersiveFullscreen) "全屏常驻中" else "显示系统栏",
                            accent = settings.immersiveFullscreen,
                            onClick = { onUpdateSettings { it.copy(immersiveFullscreen = !it.immersiveFullscreen) } },
                            tag = "feature_toggle_fullscreen"
                        )
                        "eco_thermal_guard" -> HairlineActionButton(
                            text = if (settings.ecoLowPowerMode) "低温节能 (≤60Hz)" else "高刷全速",
                            accent = settings.ecoLowPowerMode,
                            onClick = { onUpdateSettings { it.copy(ecoLowPowerMode = !it.ecoLowPowerMode) } },
                            tag = "feature_toggle_eco"
                        )
                        "wakelock" -> HairlineActionButton(
                            text = if (settings.wakelock) "常亮已启用" else "跟随系统",
                            accent = settings.wakelock,
                            onClick = { onUpdateSettings { it.copy(wakelock = !it.wakelock) } },
                            tag = "feature_toggle_wakelock"
                        )
                        "oled_pixel_shift" -> HairlineActionButton(
                            text = if (settings.oledPixelShift) "运行中 (±1px)" else "已关闭",
                            accent = settings.oledPixelShift,
                            onClick = { onUpdateSettings { it.copy(oledPixelShift = !it.oledPixelShift) } },
                            tag = "feature_toggle_shift"
                        )
                        "lan_push_server" -> HairlineActionButton(
                            text = if (settings.lanPushEnabled) "运行中 :${lanServer.port}" else "已停用",
                            accent = settings.lanPushEnabled && lanServer.running,
                            onClick = { onUpdateSettings { it.copy(lanPushEnabled = !it.lanPushEnabled) } },
                            tag = "feature_toggle_lan"
                        )
                        "lan_push_auth" -> HairlineActionButton(
                            text = if (settings.lanPushAuthEnabled) "Bearer 鉴权" else "免鉴权开放",
                            accent = settings.lanPushAuthEnabled,
                            onClick = { onUpdateSettings { it.copy(lanPushAuthEnabled = !it.lanPushAuthEnabled) } },
                            tag = "feature_toggle_auth"
                        )
                        "alert_border" -> HairlineActionButton(
                            text = if (settings.alertBorderEnabled) "已启用" else "已静音",
                            accent = settings.alertBorderEnabled,
                            onClick = { onUpdateSettings { it.copy(alertBorderEnabled = !it.alertBorderEnabled) } },
                            tag = "feature_toggle_alert"
                        )
                        "landscape_lock" -> HairlineActionButton(
                            text = if (settings.landscapeLock) "已锁定横屏" else "跟随传感器",
                            accent = settings.landscapeLock,
                            onClick = { onUpdateSettings { it.copy(landscapeLock = !it.landscapeLock) } },
                            tag = "feature_toggle_landscape"
                        )
                    }
                }

                // Inline sub-controls for Theme custom token, LAN server port & endpoint, and Bearer Token
                when (mod.id) {
                    "theme" -> {
                        HorizontalDivider(thickness = 1.dp, color = tokens.rowLine)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.Bottom
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                HairlineLabeledInput(
                                    label = "自定义强调色令牌 Hex (留空使用默认青蓝)",
                                    value = accentDraft,
                                    placeholder = "#06B6D4 / #10B981 / #F59E0B",
                                    onValueChange = { accentDraft = it }
                                )
                            }
                            HairlineActionButton(
                                text = "应用令牌",
                                accent = true,
                                onClick = {
                                    onUpdateSettings { it.copy(customAccentHex = accentDraft.trim()) }
                                    feedback = if (accentDraft.isBlank()) "已恢复默认青蓝强调色" else "已应用自定义令牌 ${accentDraft.trim()}"
                                }
                            )
                        }
                    }

                    "eco_thermal_guard" -> {
                        HorizontalDivider(thickness = 1.dp, color = tokens.rowLine)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("时钟秒针频率 (关闭秒针可降至每分钟仅重绘1次)", style = MatrixTextStyles.monoCaption, color = tokens.textSecondary)
                            HairlineActionButton(
                                text = if (settings.showClockSeconds) "每秒跳动 (:ss)" else "每分刷新 (极致低温)",
                                accent = !settings.showClockSeconds,
                                onClick = { onUpdateSettings { it.copy(showClockSeconds = !it.showClockSeconds) } },
                                tag = "feature_toggle_clock_seconds"
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("常亮背光上限 (高亮度背光是平板发热主因)", style = MatrixTextStyles.monoCaption, color = tokens.textSecondary)
                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                listOf(
                                    -1 to "跟随系统",
                                    40 to "40% 低温",
                                    20 to "20% 夜间"
                                ).forEach { (pct, label) ->
                                    HairlineActionButton(
                                        text = label,
                                        accent = settings.brightnessCapPercent == pct,
                                        onClick = { onUpdateSettings { it.copy(brightnessCapPercent = pct) } }
                                    )
                                }
                            }
                        }
                    }

                    "lan_push_server" -> {
                        HorizontalDivider(thickness = 1.dp, color = tokens.rowLine)
                        val endpointUrl = "http://${telemetry.lanIp}:${settings.lanPushPort}"
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "本机推送地址: $endpointUrl",
                                    style = MatrixTextStyles.monoBody,
                                    color = tokens.cyan
                                )
                                Text(
                                    text = lanServer.errorMessage ?: "状态: ${lanServer.lastEventSummary} · 累计请求 ${lanServer.requestCount}",
                                    style = MatrixTextStyles.monoCaption,
                                    color = if (lanServer.errorMessage != null) tokens.red else tokens.textMuted
                                )
                            }
                            HairlineActionButton(
                                text = "复制地址",
                                accent = true,
                                onClick = { copyText("局域网推送地址", endpointUrl) }
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.Bottom
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                HairlineLabeledInput(
                                    label = "监听端口 (1024-65535)",
                                    value = portDraft,
                                    placeholder = "8765",
                                    onValueChange = { portDraft = it.filter(Char::isDigit).take(5) }
                                )
                            }
                            HairlineActionButton(
                                text = "应用端口",
                                accent = false,
                                onClick = {
                                    val p = portDraft.toIntOrNull()
                                    if (p != null && p in 1024..65535) {
                                        onUpdateSettings { it.copy(lanPushPort = p) }
                                        feedback = "已切换监听端口至 :$p"
                                    } else {
                                        feedback = "端口范围须为 1024 - 65535"
                                    }
                                }
                            )
                        }
                    }

                    "lan_push_auth" -> {
                        HorizontalDivider(thickness = 1.dp, color = tokens.rowLine)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "TOKEN: ${settings.lanPushToken}",
                                style = MatrixTextStyles.monoBody,
                                color = tokens.textPrimary,
                                modifier = Modifier.weight(1f)
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                HairlineActionButton(
                                    text = "复制",
                                    accent = true,
                                    onClick = { copyText("Bearer Token", settings.lanPushToken) }
                                )
                                HairlineActionButton(
                                    text = "重置",
                                    accent = false,
                                    onClick = onRegenerateToken
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
