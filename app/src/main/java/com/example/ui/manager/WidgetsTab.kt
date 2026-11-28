package com.example.ui.manager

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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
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
import com.example.core.AlertLevel
import com.example.core.DataSourceType
import com.example.core.ExpandMode
import com.example.core.SceneConfig
import com.example.core.TileRegistry
import com.example.core.TileSlotConfig
import com.example.ui.grid.MatrixGridLayout
import com.example.ui.grid.matrixSlot
import com.example.ui.theme.LocalMatrixTokens
import com.example.ui.theme.MatrixTextStyles
import com.example.ui.tiles.HairlineActionButton

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun WidgetsManagerTab(
    scene: SceneConfig,
    selectedSlotId: String,
    onSelectSlot: (String) -> Unit,
    onSwapSlotType: (slotId: String, newType: String) -> Unit,
    onUpdateSlot: (TileSlotConfig) -> Unit,
    onAddSlot: () -> Unit,
    onDeleteSlot: (String) -> Unit,
    onUpdateGridSize: (cols: Int, rows: Int) -> Unit
) {
    val tokens = LocalMatrixTokens.current
    val selectedSlot = scene.slots.find { it.id == selectedSlotId } ?: scene.slots.firstOrNull()

    // Compute overlapping slots and empty cell count
    val gridAnalysis = remember(scene) {
        val counts = Array(scene.rows + 1) { IntArray(scene.cols + 1) }
        scene.slots.forEach { s ->
            for (r in s.row until (s.row + s.rowSpan).coerceAtMost(scene.rows + 1)) {
                for (c in s.col until (s.col + s.colSpan).coerceAtMost(scene.cols + 1)) {
                    counts[r][c]++
                }
            }
        }
        val overlappingIds = mutableSetOf<String>()
        scene.slots.forEach { s ->
            outer@ for (r in s.row until (s.row + s.rowSpan).coerceAtMost(scene.rows + 1)) {
                for (c in s.col until (s.col + s.colSpan).coerceAtMost(scene.cols + 1)) {
                    if (counts[r][c] > 1) {
                        overlappingIds.add(s.id)
                        break@outer
                    }
                }
            }
        }
        var emptyCells = 0
        for (r in 1..scene.rows) {
            for (c in 1..scene.cols) {
                if (counts[r][c] == 0) emptyCells++
            }
        }
        overlappingIds to emptyCells
    }

    val overlappingIds = gridAnalysis.first
    val emptyCells = gridAnalysis.second

    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        // 1. Thumbnail Matrix & Grid controls
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "交互式 ${scene.cols}×${scene.rows} 槽位矩阵（点击选中）",
                    style = MatrixTextStyles.monoBody,
                    color = tokens.textSecondary
                )
                Text(
                    text = buildString {
                        append("槽位: ${scene.slots.size} · 空洞格: $emptyCells")
                        if (overlappingIds.isNotEmpty()) append(" · 冲突槽位: ${overlappingIds.size}")
                    },
                    style = MatrixTextStyles.monoCaption,
                    color = if (overlappingIds.isNotEmpty()) tokens.amber else tokens.textMuted
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                HairlineActionButton(
                    text = "+ 新增槽位",
                    accent = true,
                    onClick = onAddSlot,
                    tag = "add_slot_button"
                )
                if (selectedSlot != null) {
                    HairlineActionButton(
                        text = "删除槽位",
                        accent = false,
                        onClick = { onDeleteSlot(selectedSlot.id) },
                        tag = "delete_slot_button"
                    )
                }
            }
        }

        // Interactive proportional grid preview
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(164.dp)
                .border(1.dp, tokens.gridLine)
        ) {
            MatrixGridLayout(
                cols = scene.cols,
                rows = scene.rows,
                gapPx = 1,
                modifier = Modifier.fillMaxSize()
            ) {
                scene.slots.forEach { slot ->
                    val isSelected = slot.id == selectedSlot?.id
                    val isConflict = slot.id in overlappingIds
                    val borderColor = when {
                        isSelected -> tokens.cyan
                        isConflict -> tokens.amber
                        else -> Color.Transparent
                    }
                    Column(
                        modifier = Modifier
                            .matrixSlot(slot)
                            .fillMaxSize()
                            .background(if (isSelected) tokens.tileActive else tokens.tileBg)
                            .then(if (borderColor != Color.Transparent) Modifier.border(1.dp, borderColor) else Modifier)
                            .clickable { onSelectSlot(slot.id) }
                            .padding(4.dp)
                            .testTag("thumb_slot_${slot.id}"),
                        verticalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = slot.type,
                            style = MatrixTextStyles.monoCaption.copy(fontSize = 9.sp, fontWeight = FontWeight.Bold),
                            color = if (isSelected) tokens.cyan else if (isConflict) tokens.amber else tokens.textSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "${slot.colSpan}×${slot.rowSpan}",
                            style = MatrixTextStyles.monoCaption.copy(fontSize = 8.sp),
                            color = tokens.textMuted,
                            maxLines = 1
                        )
                    }
                }
            }
        }

        // Grid Dimensions Row
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, tokens.gridLine)
                .padding(10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("网格矩阵行列 (GRID)", style = MatrixTextStyles.monoCaption, color = tokens.textSecondary)
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                NumericStepper("列", scene.cols, 4, 24) { onUpdateGridSize(it, scene.rows) }
                NumericStepper("行", scene.rows, 4, 16) { onUpdateGridSize(scene.cols, it) }
            }
        }

        // 2. Selected Slot Attribute & Data Source Editor
        if (selectedSlot != null) {
            var sourceExpanded by remember(selectedSlot.id) { mutableStateOf(false) }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, tokens.gridLine)
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "当前选中槽位: ${selectedSlot.id}",
                        style = MatrixTextStyles.monoBody.copy(fontWeight = FontWeight.Bold),
                        color = tokens.cyan
                    )
                    Text(
                        text = "(${selectedSlot.col},${selectedSlot.row}) · ${selectedSlot.colSpan}×${selectedSlot.rowSpan}",
                        style = MatrixTextStyles.monoCaption,
                        color = tokens.textMuted
                    )
                }

                // Title input
                HairlineLabeledInput(
                    label = "槽位标题 (TITLE)",
                    value = selectedSlot.title,
                    placeholder = "输入块标题...",
                    onValueChange = { onUpdateSlot(selectedSlot.copy(title = it)) }
                )

                // Geometry steppers
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    NumericStepper("X 列", selectedSlot.col, 1, scene.cols) {
                        onUpdateSlot(selectedSlot.copy(col = it))
                    }
                    NumericStepper("Y 行", selectedSlot.row, 1, scene.rows) {
                        onUpdateSlot(selectedSlot.copy(row = it))
                    }
                    NumericStepper("宽 W", selectedSlot.colSpan, 1, scene.cols - selectedSlot.col + 1) {
                        onUpdateSlot(selectedSlot.copy(colSpan = it))
                    }
                    NumericStepper("高 H", selectedSlot.rowSpan, 1, scene.rows - selectedSlot.row + 1) {
                        onUpdateSlot(selectedSlot.copy(rowSpan = it))
                    }
                }

                // Alert Border & Expand Mode
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("边线告警态", style = MatrixTextStyles.monoCaption, color = tokens.textMuted)
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            AlertLevel.entries.forEach { lvl ->
                                HairlineActionButton(
                                    text = lvl.name.take(4),
                                    accent = selectedSlot.alert == lvl,
                                    onClick = { onUpdateSlot(selectedSlot.copy(alert = lvl)) },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("自定义展开形态", style = MatrixTextStyles.monoCaption, color = tokens.textMuted)
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            ExpandMode.entries.forEach { mode ->
                                val short = when (mode) {
                                    ExpandMode.MODAL -> "大屏窗"
                                    ExpandMode.FULLSCREEN -> "全屏"
                                    ExpandMode.SIDE_PANEL -> "侧滑"
                                }
                                HairlineActionButton(
                                    text = short,
                                    accent = selectedSlot.expandMode == mode,
                                    onClick = { onUpdateSlot(selectedSlot.copy(expandMode = mode)) },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                }

                HorizontalDivider(thickness = 1.dp, color = tokens.rowLine)

                // Collapsible Real Data Source Binding section
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { sourceExpanded = !sourceExpanded }
                        .padding(vertical = 2.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "实时数据源绑定: ${selectedSlot.source.type.label}",
                        style = MatrixTextStyles.monoCaption.copy(fontWeight = FontWeight.SemiBold),
                        color = tokens.textSecondary
                    )
                    Text(
                        text = if (sourceExpanded) "收起 [-]" else "展开配置 [+]",
                        style = MatrixTextStyles.monoCaption,
                        color = tokens.cyan
                    )
                }

                if (sourceExpanded) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        DataSourceType.entries.forEach { dsType ->
                            HairlineActionButton(
                                text = dsType.label,
                                accent = selectedSlot.source.type == dsType,
                                onClick = {
                                    onUpdateSlot(
                                        selectedSlot.copy(source = selectedSlot.source.copy(type = dsType))
                                    )
                                }
                            )
                        }
                    }

                    if (selectedSlot.source.type != DataSourceType.LOCAL &&
                        selectedSlot.source.type != DataSourceType.LAN_PUSH
                    ) {
                        HairlineLabeledInput(
                            label = "接入地址 (WS / SSE / HTTP URL)",
                            value = selectedSlot.source.endpoint,
                            placeholder = "ws://192.168.1.10:9000/stream 或 https://...",
                            onValueChange = {
                                onUpdateSlot(selectedSlot.copy(source = selectedSlot.source.copy(endpoint = it)))
                            }
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Box(modifier = Modifier.weight(1f)) {
                                HairlineLabeledInput(
                                    label = "JSON 路径提取 (可选)",
                                    value = selectedSlot.source.jsonPath,
                                    placeholder = "例如 data.metrics",
                                    onValueChange = {
                                        onUpdateSlot(selectedSlot.copy(source = selectedSlot.source.copy(jsonPath = it)))
                                    }
                                )
                            }
                            if (selectedSlot.source.type == DataSourceType.HTTP_POLL) {
                                NumericStepper(
                                    label = "轮询(秒)",
                                    value = selectedSlot.source.pollIntervalSec,
                                    min = 2,
                                    max = 300
                                ) { sec ->
                                    onUpdateSlot(selectedSlot.copy(source = selectedSlot.source.copy(pollIntervalSec = sec)))
                                }
                            }
                        }
                        HairlineLabeledInput(
                            label = "Authorization Header (可选)",
                            value = selectedSlot.source.authHeader,
                            placeholder = "Bearer <token>",
                            onValueChange = {
                                onUpdateSlot(selectedSlot.copy(source = selectedSlot.source.copy(authHeader = it)))
                            }
                        )
                    }

                    HairlineLabeledInput(
                        label = "动作回传 Webhook URL (可选)",
                        value = selectedSlot.source.webhookActionUrl,
                        placeholder = "http://192.168.1.10:8080/webhook/tile-action",
                        onValueChange = {
                            onUpdateSlot(selectedSlot.copy(source = selectedSlot.source.copy(webhookActionUrl = it)))
                        }
                    )
                }
            }

            // 3. Registered Tile Catalog (1-tap swap)
            Text(
                text = "已注册瓦片目录（点击直接替换槽位 ${selectedSlot.id}）：",
                style = MatrixTextStyles.monoBody,
                color = tokens.textSecondary
            )

            val catalog = remember { TileRegistry.all() }
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                catalog.chunked(2).forEach { pair ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        pair.forEach { plugin ->
                            val active = selectedSlot.type == plugin.type
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .border(1.dp, if (active) tokens.cyan else tokens.gridLine)
                                    .background(if (active) tokens.tileActive else Color.Transparent)
                                    .clickable { onSwapSlotType(selectedSlot.id, plugin.type) }
                                    .padding(10.dp)
                                    .testTag("catalog_tile_${plugin.type}"),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = plugin.name,
                                        style = MatrixTextStyles.sansBody.copy(fontWeight = FontWeight.SemiBold),
                                        color = if (active) tokens.cyan else tokens.textPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Box(
                                        modifier = Modifier
                                            .border(1.dp, tokens.gridLine)
                                            .padding(horizontal = 4.dp, vertical = 1.dp)
                                    ) {
                                        Text(
                                            text = plugin.category,
                                            style = MatrixTextStyles.monoCaption.copy(fontSize = 9.sp),
                                            color = tokens.textMuted
                                        )
                                    }
                                }
                                Text(
                                    text = plugin.description,
                                    style = MatrixTextStyles.monoCaption,
                                    color = tokens.textSecondary,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        if (pair.size == 1) {
                            Spacer(modifier = Modifier.weight(1f))
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun NumericStepper(
    label: String,
    value: Int,
    min: Int,
    max: Int,
    onChange: (Int) -> Unit
) {
    val tokens = LocalMatrixTokens.current
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Text(text = label, style = MatrixTextStyles.monoCaption, color = tokens.textMuted)
        Box(
            modifier = Modifier
                .border(1.dp, tokens.gridLine)
                .clickable(enabled = value > min) { onChange((value - 1).coerceAtLeast(min)) }
                .padding(horizontal = 7.dp, vertical = 4.dp)
        ) {
            Text("-", style = MatrixTextStyles.monoBody, color = if (value > min) tokens.textPrimary else tokens.textMuted)
        }
        Text(
            text = value.toString(),
            style = MatrixTextStyles.monoBody.copy(fontWeight = FontWeight.Bold),
            color = tokens.textPrimary,
            modifier = Modifier.padding(horizontal = 4.dp)
        )
        Box(
            modifier = Modifier
                .border(1.dp, tokens.gridLine)
                .clickable(enabled = value < max) { onChange((value + 1).coerceAtMost(max)) }
                .padding(horizontal = 7.dp, vertical = 4.dp)
        ) {
            Text("+", style = MatrixTextStyles.monoBody, color = if (value < max) tokens.textPrimary else tokens.textMuted)
        }
    }
}

@Composable
fun HairlineLabeledInput(
    label: String,
    value: String,
    placeholder: String,
    onValueChange: (String) -> Unit,
    singleLine: Boolean = true,
    minHeightDp: Int = 34
) {
    val tokens = LocalMatrixTokens.current
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(text = label, style = MatrixTextStyles.monoCaption, color = tokens.textMuted)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, tokens.gridLine)
                .background(tokens.tileHover)
                .padding(horizontal = 8.dp, vertical = 7.dp)
        ) {
            if (value.isEmpty()) {
                Text(
                    text = placeholder,
                    style = MatrixTextStyles.monoCaption,
                    color = tokens.textMuted
                )
            }
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                textStyle = MatrixTextStyles.monoBody.copy(color = tokens.textPrimary),
                cursorBrush = SolidColor(tokens.cyan),
                singleLine = singleLine,
                modifier = Modifier
                    .fillMaxWidth()
                    .then(if (!singleLine) Modifier.height(minHeightDp.dp) else Modifier)
            )
        }
    }
}
