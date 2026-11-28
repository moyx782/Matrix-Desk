package com.example.ui.manager

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.core.DefaultScenes
import com.example.core.DeviceTelemetry
import com.example.core.FeatureSettings
import com.example.core.SceneConfig
import com.example.ui.theme.LocalMatrixTokens
import com.example.ui.theme.MatrixTextStyles
import com.example.ui.tiles.HairlineActionButton

@Composable
fun ScenesManagerTab(
    scenes: List<SceneConfig>,
    activeScene: SceneConfig,
    telemetry: DeviceTelemetry,
    settings: FeatureSettings,
    onSwitchScene: (String) -> Unit,
    onCreateNamedScene: (String) -> Unit,
    onDeleteScene: (String) -> Unit,
    onResetDefault: () -> Unit,
    onImportJson: (String) -> Boolean,
    onFetchRemoteUrl: (String) -> Unit
) {
    val tokens = LocalMatrixTokens.current
    val context = LocalContext.current
    var newSceneName by remember { mutableStateOf("") }
    var importDraft by remember { mutableStateOf("") }
    var remoteUrlDraft by remember { mutableStateOf("") }
    var localMsg by remember { mutableStateOf<String?>(null) }

    val exportedJson = remember(activeScene) { activeScene.toPrettyJsonString() }

    fun copyToClipboard(label: String, text: String) {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        cm?.setPrimaryClip(ClipData.newPlainText(label, text))
        localMsg = "已复制到剪贴板: $label"
    }

    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        if (localMsg != null) {
            Text(
                text = localMsg!!,
                style = MatrixTextStyles.monoCaption,
                color = tokens.emerald,
                modifier = Modifier
                    .fillMaxWidth()
                    .background(tokens.tileActive)
                    .border(1.dp, tokens.gridLine)
                    .padding(horizontal = 10.dp, vertical = 6.dp)
            )
        }

        // 1. Named Scenes List (local persistence)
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
                Text("本机持久化场景库 (${scenes.size})", style = MatrixTextStyles.monoBody.copy(fontWeight = FontWeight.Bold), color = tokens.textPrimary)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    HairlineActionButton(
                        text = "装载跨平台媒体副屏预设",
                        accent = true,
                        onClick = {
                            onImportJson(DefaultScenes.createMediaDeskPresetScene().toPrettyJsonString())
                        },
                        tag = "apply_media_preset_btn"
                    )
                    HairlineActionButton(
                        text = "恢复默认 12×8",
                        accent = false,
                        onClick = onResetDefault,
                        tag = "reset_default_scene_btn"
                    )
                }
            }

            scenes.forEach { scene ->
                val isCurrent = scene.id == activeScene.id
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, if (isCurrent) tokens.cyan else tokens.rowLine)
                        .background(if (isCurrent) tokens.tileActive else tokens.tileHover)
                        .clickable { onSwitchScene(scene.id) }
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = scene.name,
                            style = MatrixTextStyles.sansBody.copy(fontWeight = FontWeight.SemiBold),
                            color = if (isCurrent) tokens.cyan else tokens.textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "${scene.id} · ${scene.cols}×${scene.rows} · ${scene.slots.size} 槽位",
                            style = MatrixTextStyles.monoCaption,
                            color = tokens.textMuted
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (isCurrent) {
                            Text("ACTIVE", style = MatrixTextStyles.monoCaption.copy(fontWeight = FontWeight.Bold), color = tokens.emerald)
                        } else {
                            HairlineActionButton(text = "切换", accent = true, onClick = { onSwitchScene(scene.id) })
                        }
                        if (scenes.size > 1) {
                            HairlineActionButton(text = "删", accent = false, onClick = { onDeleteScene(scene.id) })
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.Bottom
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    HairlineLabeledInput(
                        label = "另存为新命名场景",
                        value = newSceneName,
                        placeholder = "例如：Agent 监控台 / 夜间精简看板",
                        onValueChange = { newSceneName = it }
                    )
                }
                HairlineActionButton(
                    text = "+ 新建场景",
                    accent = true,
                    onClick = {
                        onCreateNamedScene(newSceneName)
                        newSceneName = ""
                    },
                    tag = "create_scene_btn"
                )
            }
        }

        // 2. Remote URL Pull & LAN Hot-Reload
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, tokens.gridLine)
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text("远程拉取 & 局域网热更新 (HOT-RELOAD)", style = MatrixTextStyles.monoBody.copy(fontWeight = FontWeight.Bold), color = tokens.cyan)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.Bottom
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    HairlineLabeledInput(
                        label = "远程场景 JSON URL",
                        value = remoteUrlDraft,
                        placeholder = "http://192.168.x.x:8000/desk-scene.json",
                        onValueChange = { remoteUrlDraft = it }
                    )
                }
                HairlineActionButton(
                    text = "拉取应用",
                    accent = true,
                    onClick = { onFetchRemoteUrl(remoteUrlDraft) },
                    tag = "fetch_remote_scene_btn"
                )
            }

            val hotReloadUrl = "http://${telemetry.lanIp}:${settings.lanPushPort}/api/v1/scene"
            val authLine = if (settings.lanPushAuthEnabled) " -H \"Authorization: Bearer ${settings.lanPushToken}\"" else ""
            val curlHot = "curl -X PUT $hotReloadUrl$authLine -H \"Content-Type: application/json\" --data-binary @scene.json"
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(tokens.tileHover)
                    .border(1.dp, tokens.rowLine)
                    .padding(8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = curlHot,
                    style = MatrixTextStyles.monoCaption,
                    color = tokens.textSecondary,
                    modifier = Modifier.weight(1f)
                )
                Spacer(modifier = Modifier.width(8.dp))
                HairlineActionButton(text = "复制", accent = false, onClick = { copyToClipboard("热更新命令", curlHot) })
            }
        }

        // 3. Paste & Import JSON
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, tokens.gridLine)
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            HairlineLabeledInput(
                label = "粘贴导入场景 JSON (PASTE & IMPORT)",
                value = importDraft,
                placeholder = """{"id":"custom","name":"自定义","grid":{"cols":12,"rows":8},"slots":[...]}""",
                onValueChange = { importDraft = it },
                singleLine = false,
                minHeightDp = 96
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                HairlineActionButton(
                    text = "校验并导入场景 JSON",
                    accent = true,
                    onClick = {
                        if (onImportJson(importDraft)) {
                            importDraft = ""
                        }
                    },
                    tag = "import_json_btn"
                )
                HairlineActionButton(
                    text = "填入当前 JSON 编辑",
                    accent = false,
                    onClick = { importDraft = exportedJson }
                )
            }
        }

        // 4. Live Exported JSON Preview
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, tokens.gridLine)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(tokens.tileActive)
                    .padding(horizontal = 10.dp, vertical = 7.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("当前生效场景 JSON (实时导出)", style = MatrixTextStyles.monoCaption.copy(fontWeight = FontWeight.Bold), color = tokens.textSecondary)
                HairlineActionButton(
                    text = "复制 JSON",
                    accent = true,
                    onClick = { copyToClipboard("Scene JSON", exportedJson) },
                    tag = "copy_scene_json_btn"
                )
            }
            HorizontalDivider(thickness = 1.dp, color = tokens.gridLine)
            Text(
                text = exportedJson,
                style = MatrixTextStyles.monoCaption,
                color = tokens.textPrimary,
                modifier = Modifier
                    .fillMaxWidth()
                    .background(tokens.tileHover)
                    .padding(10.dp)
                    .testTag("scene_json_preview")
            )
        }
    }
}
