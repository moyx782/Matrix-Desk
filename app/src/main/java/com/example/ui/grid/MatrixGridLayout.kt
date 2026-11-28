package com.example.ui.grid

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.ParentDataModifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.example.core.AlertLevel
import com.example.core.SceneConfig
import com.example.core.TileSlotConfig
import com.example.ui.theme.LocalMatrixTokens

private data class MatrixSlotParentData(
    val col: Int,
    val row: Int,
    val colSpan: Int,
    val rowSpan: Int
)

private class MatrixSlotDataModifier(
    private val data: MatrixSlotParentData
) : ParentDataModifier {
    override fun Density.modifyParentData(parentData: Any?): Any = data
}

fun Modifier.matrixSlot(slot: TileSlotConfig): Modifier = this.then(
    MatrixSlotDataModifier(
        MatrixSlotParentData(
            col = slot.col,
            row = slot.row,
            colSpan = slot.colSpan,
            rowSpan = slot.rowSpan
        )
    )
)

/**
 * Physical-pixel-aligned N x M zero-gap hairline grid engine.
 * Root background paints [gridLine]; exact integer pixel boundaries guarantee crisp 1px lines
 * with zero DPI sub-pixel rounding seams across all tablet displays.
 */
@Composable
fun MatrixGridLayout(
    cols: Int,
    rows: Int,
    gapPx: Int = 1,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    val tokens = LocalMatrixTokens.current
    val safeCols = cols.coerceAtLeast(1)
    val safeRows = rows.coerceAtLeast(1)
    val safeGap = gapPx.coerceAtLeast(1)

    Layout(
        content = content,
        modifier = modifier.background(tokens.gridLine)
    ) { measurables, constraints ->
        val totalW = constraints.maxWidth
        val totalH = constraints.maxHeight

        val placeables = measurables.map { measurable ->
            val data = measurable.parentData as? MatrixSlotParentData
                ?: MatrixSlotParentData(1, 1, 1, 1)

            val cStart = (data.col - 1).coerceIn(0, safeCols - 1)
            val cEnd = (cStart + data.colSpan).coerceIn(cStart + 1, safeCols)
            val rStart = (data.row - 1).coerceIn(0, safeRows - 1)
            val rEnd = (rStart + data.rowSpan).coerceIn(rStart + 1, safeRows)

            val x0 = (cStart * (totalW + safeGap)) / safeCols
            val x1 = ((cEnd * (totalW + safeGap)) / safeCols - safeGap).coerceAtLeast(x0 + 1)
            val y0 = (rStart * (totalH + safeGap)) / safeRows
            val y1 = ((rEnd * (totalH + safeGap)) / safeRows - safeGap).coerceAtLeast(y0 + 1)

            val w = (x1 - x0).coerceAtLeast(0)
            val h = (y1 - y0).coerceAtLeast(0)

            val placeable = measurable.measure(Constraints.fixed(w, h))
            Triple(placeable, x0, y0)
        }

        layout(totalW, totalH) {
            placeables.forEach { (placeable, x, y) ->
                placeable.place(x, y)
            }
        }
    }
}

/**
 * Adaptive matrix host:
 * - Landscape / Tablet / Medium+ widths: strict full-bleed N x M zero-scroll physical-pixel matrix.
 * - Narrow Portrait phones: clean scrollable hairline matrix preserving all tiles and zero-radius style.
 */
@Composable
fun AdaptiveMatrixHost(
    scene: SceneConfig,
    modifier: Modifier = Modifier,
    slotContent: @Composable (slot: TileSlotConfig, isSysCornerSlot: Boolean) -> Unit
) {
    val tokens = LocalMatrixTokens.current
    val sysCornerId = remember(scene.slots) {
        scene.slots.find { it.id == "event-bus" }?.id
            ?: scene.slots.maxByOrNull { (it.row + it.rowSpan) * 100 + (it.col + it.colSpan) }?.id
    }

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val isCompactPortrait = maxWidth < 600.dp && maxHeight > maxWidth

        if (!isCompactPortrait) {
            MatrixGridLayout(
                cols = scene.cols,
                rows = scene.rows,
                gapPx = scene.gapPx,
                modifier = Modifier
                    .fillMaxSize()
                    .testTag("matrix_grid_root")
            ) {
                scene.slots.forEach { slot ->
                    Box(modifier = Modifier.matrixSlot(slot)) {
                        slotContent(slot, slot.id == sysCornerId)
                    }
                }
            }
        } else {
            // Portrait compact fallback: maintain 1dp hairline gaps, zero radius, full usability
            val scrollState = rememberScrollState()
            val sortedSlots = remember(scene.slots) {
                scene.slots.sortedWith(compareBy<TileSlotConfig> { it.row }.thenBy { it.col })
            }
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .background(tokens.gridLine)
                    .verticalScroll(scrollState)
                    .testTag("matrix_grid_portrait"),
                verticalArrangement = Arrangement.spacedBy(1.dp)
            ) {
                val wideTypes = setOf("clock", "focus", "now_playing", "device_info", "media_info", "guide", "semantic_list")
                var i = 0
                while (i < sortedSlots.size) {
                    val slot = sortedSlots[i]
                    val next = sortedSlots.getOrNull(i + 1)
                    if (slot.type !in wideTypes && next != null && next.type !in wideTypes) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(156.dp),
                            horizontalArrangement = Arrangement.spacedBy(1.dp)
                        ) {
                            Box(modifier = Modifier.weight(1f).fillMaxSize()) {
                                slotContent(slot, slot.id == sysCornerId)
                            }
                            Box(modifier = Modifier.weight(1f).fillMaxSize()) {
                                slotContent(next, next.id == sysCornerId)
                            }
                        }
                        i += 2
                    } else {
                        val targetHeight = when (slot.type) {
                            "clock" -> 168.dp
                            "focus", "now_playing" -> 148.dp
                            "device_info", "media_info" -> 270.dp
                            "guide" -> 290.dp
                            "semantic_list" -> 230.dp
                            else -> 160.dp
                        }
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(targetHeight)
                        ) {
                            slotContent(slot, slot.id == sysCornerId)
                        }
                        i += 1
                    }
                }
            }
        }
    }
}

/**
 * Common hairline tile frame:
 * - Zero radius, opaque tileBg
 * - Real-time update pulse flash
 * - 1px physical-pixel inner-stroke warning/critical alert highlight (never shifts geometry)
 * - OLED ±1px burn-in protection micro-offset
 */
@Composable
fun MatrixTileSurface(
    slotId: String,
    alertLevel: AlertLevel,
    alertBorderEnabled: Boolean,
    pulseVersion: Long,
    pixelShiftOffset: IntOffset,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    val tokens = LocalMatrixTokens.current
    val pulseProgress = remember(slotId) { Animatable(0f) }

    LaunchedEffect(pulseVersion) {
        if (pulseVersion > 0L) {
            pulseProgress.snapTo(1f)
            pulseProgress.animateTo(
                targetValue = 0f,
                animationSpec = tween(durationMillis = 420, easing = FastOutSlowInEasing)
            )
        }
    }

    val effectiveAlert = if (alertBorderEnabled) alertLevel else AlertLevel.NORMAL
    val baseBg = when (effectiveAlert) {
        AlertLevel.CRITICAL -> lerp(tokens.tileBg, tokens.red, 0.08f)
        AlertLevel.WARNING -> tokens.tileBg
        AlertLevel.NORMAL -> tokens.tileBg
    }
    val animatedBg = lerp(baseBg, tokens.pulseBg, pulseProgress.value)
    val alertStrokeColor: Color? = when (effectiveAlert) {
        AlertLevel.WARNING -> tokens.amber
        AlertLevel.CRITICAL -> tokens.red
        AlertLevel.NORMAL -> null
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(animatedBg)
            .clipToBounds()
            .drawWithContent {
                drawContent()
                if (alertStrokeColor != null) {
                    // Exact 1 physical pixel inner hairline border
                    drawRect(
                        color = alertStrokeColor,
                        topLeft = Offset(0.5f, 0.5f),
                        size = Size(
                            (size.width - 1f).coerceAtLeast(0f),
                            (size.height - 1f).coerceAtLeast(0f)
                        ),
                        style = Stroke(width = 1f)
                    )
                }
            }
            .clickable(onClick = onClick)
            .testTag("tile_$slotId")
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .then(
                    if (pixelShiftOffset != IntOffset.Zero) {
                        Modifier.graphicsLayer {
                            translationX = pixelShiftOffset.x.toFloat()
                            translationY = pixelShiftOffset.y.toFloat()
                        }
                    } else {
                        Modifier
                    }
                )
        ) {
            content()
        }
    }
}
