package com.example.core

import androidx.compose.runtime.Immutable
import org.json.JSONArray
import org.json.JSONObject
import java.security.SecureRandom

enum class AlertLevel(val wire: String) {
    NORMAL("normal"),
    WARNING("warning"),
    CRITICAL("critical");

    companion object {
        fun fromWire(value: String?): AlertLevel = when (value?.lowercase()) {
            "warning", "warn" -> WARNING
            "critical", "crit", "error" -> CRITICAL
            else -> NORMAL
        }
    }
}

enum class ExpandMode(val wire: String, val label: String) {
    MODAL("modal", "居中大面板"),
    FULLSCREEN("fullscreen", "全屏聚焦浮层"),
    SIDE_PANEL("side_panel", "侧滑工作区");

    companion object {
        fun fromWire(value: String?): ExpandMode = when (value?.lowercase()) {
            "fullscreen" -> FULLSCREEN
            "side_panel" -> SIDE_PANEL
            else -> MODAL
        }
    }
}

enum class DataSourceType(val wire: String, val label: String) {
    LOCAL("local", "本机真实源"),
    LAN_PUSH("lan_push", "局域网直推"),
    WEBSOCKET("websocket", "WebSocket 订阅"),
    SSE("sse", "SSE 流式推送"),
    HTTP_POLL("http_poll", "HTTP 定时轮询");

    companion object {
        fun fromWire(value: String?): DataSourceType = when (value?.lowercase()) {
            "local" -> LOCAL
            "websocket", "ws" -> WEBSOCKET
            "sse" -> SSE
            "http_poll", "http" -> HTTP_POLL
            else -> LAN_PUSH
        }
    }
}

@Immutable
data class DataSourceBinding(
    val type: DataSourceType = DataSourceType.LAN_PUSH,
    val endpoint: String = "",
    val pollIntervalSec: Int = 10,
    val jsonPath: String = "",
    val authHeader: String = "",
    val webhookActionUrl: String = ""
) {
    fun displayUri(slotId: String): String = when (type) {
        DataSourceType.LOCAL -> endpoint.ifBlank { "local://$slotId" }
        DataSourceType.LAN_PUSH -> endpoint.ifBlank { "push://$slotId" }
        DataSourceType.WEBSOCKET -> endpoint.ifBlank { "ws://未配置" }
        DataSourceType.SSE -> endpoint.ifBlank { "sse://未配置" }
        DataSourceType.HTTP_POLL -> endpoint.ifBlank { "http://未配置" }
    }

    fun toJson(): JSONObject = JSONObject().apply {
        put("type", type.wire)
        put("endpoint", endpoint)
        put("pollIntervalSec", pollIntervalSec)
        put("jsonPath", jsonPath)
        put("authHeader", authHeader)
        put("webhookActionUrl", webhookActionUrl)
    }

    companion object {
        fun fromJson(obj: JSONObject?, fallbackSlotId: String): DataSourceBinding {
            if (obj == null) return DataSourceBinding(DataSourceType.LAN_PUSH, "push://$fallbackSlotId")
            return DataSourceBinding(
                type = DataSourceType.fromWire(obj.optString("type")),
                endpoint = obj.optString("endpoint", ""),
                pollIntervalSec = obj.optInt("pollIntervalSec", 10).coerceIn(2, 3600),
                jsonPath = obj.optString("jsonPath", ""),
                authHeader = obj.optString("authHeader", ""),
                webhookActionUrl = obj.optString("webhookActionUrl", "")
            )
        }
    }
}

@Immutable
data class TileSlotConfig(
    val id: String,
    val type: String,
    val title: String,
    val col: Int,       // 1-indexed
    val row: Int,       // 1-indexed
    val colSpan: Int,
    val rowSpan: Int,
    val source: DataSourceBinding = DataSourceBinding(),
    val alert: AlertLevel = AlertLevel.NORMAL,
    val expandMode: ExpandMode = ExpandMode.MODAL
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("type", type)
        put("title", title)
        put("x", col)
        put("y", row)
        put("w", colSpan)
        put("h", rowSpan)
        put("alert", alert.wire)
        put("expandMode", expandMode.wire)
        put("source", source.toJson())
    }

    companion object {
        fun fromJson(obj: JSONObject, maxCols: Int, maxRows: Int): TileSlotConfig {
            val id = obj.optString("id", "slot-${System.currentTimeMillis() % 10000}").trim().ifBlank { "slot" }
            val type = obj.optString("type", "kv_card").trim().ifBlank { "kv_card" }
            val title = obj.optString("title", type.uppercase())
            val col = (if (obj.has("x")) obj.optInt("x", 1) else obj.optInt("col", 1)).coerceIn(1, maxCols)
            val row = (if (obj.has("y")) obj.optInt("y", 1) else obj.optInt("row", 1)).coerceIn(1, maxRows)
            val colSpan = (if (obj.has("w")) obj.optInt("w", 3) else obj.optInt("colSpan", 3))
                .coerceIn(1, (maxCols - col + 1).coerceAtLeast(1))
            val rowSpan = (if (obj.has("h")) obj.optInt("h", 2) else obj.optInt("rowSpan", 2))
                .coerceIn(1, (maxRows - row + 1).coerceAtLeast(1))

            val sourceObj = obj.optJSONObject("source")
            val source = if (sourceObj != null) {
                DataSourceBinding.fromJson(sourceObj, id)
            } else {
                val rawSrc = obj.optString("source", "")
                when {
                    rawSrc.startsWith("local://") || rawSrc.startsWith("builtin://") ->
                        DataSourceBinding(DataSourceType.LOCAL, rawSrc)
                    rawSrc.startsWith("ws://") || rawSrc.startsWith("wss://") ->
                        DataSourceBinding(DataSourceType.WEBSOCKET, rawSrc)
                    rawSrc.startsWith("http://") || rawSrc.startsWith("https://") ->
                        DataSourceBinding(DataSourceType.HTTP_POLL, rawSrc)
                    else -> DataSourceBinding(DataSourceType.LAN_PUSH, rawSrc.ifBlank { "push://$id" })
                }
            }

            return TileSlotConfig(
                id = id,
                type = type,
                title = title,
                col = col,
                row = row,
                colSpan = colSpan,
                rowSpan = rowSpan,
                source = source,
                alert = AlertLevel.fromWire(obj.optString("alert")),
                expandMode = ExpandMode.fromWire(obj.optString("expandMode"))
            )
        }
    }
}

@Immutable
data class SceneConfig(
    val id: String,
    val name: String,
    val cols: Int = 12,
    val rows: Int = 8,
    val gapPx: Int = 1,
    val slots: List<TileSlotConfig>
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("name", name)
        put("grid", JSONObject().apply {
            put("cols", cols)
            put("rows", rows)
            put("gapPx", gapPx)
        })
        put("slots", JSONArray().apply {
            slots.forEach { put(it.toJson()) }
        })
    }

    fun toPrettyJsonString(): String = toJson().toString(2)

    companion object {
        fun fromJson(obj: JSONObject): SceneConfig {
            val grid = obj.optJSONObject("grid")
            val cols = (grid?.optInt("cols", 12) ?: obj.optInt("cols", 12)).coerceIn(4, 24)
            val rows = (grid?.optInt("rows", 8) ?: obj.optInt("rows", 8)).coerceIn(4, 16)
            val gapPx = (grid?.optInt("gapPx", 1) ?: obj.optInt("gapPx", 1)).coerceIn(1, 4)
            val id = obj.optString("id", "scene-${System.currentTimeMillis() % 10000}").ifBlank { "scene-custom" }
            val name = obj.optString("name", "自定义场景").ifBlank { "自定义场景" }

            val slotsArray = obj.optJSONArray("slots") ?: JSONArray()
            val parsedSlots = buildList {
                for (i in 0 until slotsArray.length()) {
                    val slotJson = slotsArray.optJSONObject(i) ?: continue
                    add(TileSlotConfig.fromJson(slotJson, cols, rows))
                }
            }
            return SceneConfig(
                id = id,
                name = name,
                cols = cols,
                rows = rows,
                gapPx = gapPx,
                slots = parsedSlots
            )
        }
    }
}

@Immutable
data class FeatureSettings(
    val themeId: String = "oled",
    val customAccentHex: String = "",
    val immersiveFullscreen: Boolean = true,
    val wakelock: Boolean = true,
    val ecoLowPowerMode: Boolean = true,
    val showClockSeconds: Boolean = true,
    val brightnessCapPercent: Int = -1, // -1 = follow system, 10..100 = window brightness override
    val oledPixelShift: Boolean = false,
    val lanPushEnabled: Boolean = true,
    val lanPushPort: Int = 8765,
    val lanPushAuthEnabled: Boolean = true,
    val lanPushToken: String = generateSecureToken(),
    val alertBorderEnabled: Boolean = true,
    val landscapeLock: Boolean = true
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("themeId", themeId)
        put("customAccentHex", customAccentHex)
        put("immersiveFullscreen", immersiveFullscreen)
        put("wakelock", wakelock)
        put("ecoLowPowerMode", ecoLowPowerMode)
        put("showClockSeconds", showClockSeconds)
        put("brightnessCapPercent", brightnessCapPercent)
        put("oledPixelShift", oledPixelShift)
        put("lanPushEnabled", lanPushEnabled)
        put("lanPushPort", lanPushPort)
        put("lanPushAuthEnabled", lanPushAuthEnabled)
        put("lanPushToken", lanPushToken)
        put("alertBorderEnabled", alertBorderEnabled)
        put("landscapeLock", landscapeLock)
    }

    companion object {
        fun generateSecureToken(): String {
            val chars = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789abcdefghijkmnopqrstuvwxyz"
            val rnd = SecureRandom()
            return buildString(16) {
                repeat(16) { append(chars[rnd.nextInt(chars.length)]) }
            }
        }

        fun fromJson(obj: JSONObject): FeatureSettings = FeatureSettings(
            themeId = obj.optString("themeId", "oled"),
            customAccentHex = obj.optString("customAccentHex", ""),
            immersiveFullscreen = obj.optBoolean("immersiveFullscreen", true),
            wakelock = obj.optBoolean("wakelock", true),
            ecoLowPowerMode = obj.optBoolean("ecoLowPowerMode", true),
            showClockSeconds = obj.optBoolean("showClockSeconds", true),
            brightnessCapPercent = obj.optInt("brightnessCapPercent", -1).let { if (it < 5) -1 else it.coerceIn(5, 100) },
            oledPixelShift = obj.optBoolean("oledPixelShift", false),
            lanPushEnabled = obj.optBoolean("lanPushEnabled", true),
            lanPushPort = obj.optInt("lanPushPort", 8765).coerceIn(1024, 65535),
            lanPushAuthEnabled = obj.optBoolean("lanPushAuthEnabled", true),
            lanPushToken = obj.optString("lanPushToken", "").ifBlank { generateSecureToken() },
            alertBorderEnabled = obj.optBoolean("alertBorderEnabled", true),
            landscapeLock = obj.optBoolean("landscapeLock", true)
        )
    }
}

@Immutable
data class TileRuntimeData(
    val rawJson: String,
    val alertOverride: AlertLevel? = null,
    val updatedAtMillis: Long = System.currentTimeMillis(),
    val pulseVersion: Long = 0L,
    val connectionLabel: String = "LIVE",
    val rttMs: Long? = null
) {
    fun asJsonObject(): JSONObject? = try {
        JSONObject(rawJson)
    } catch (_: Exception) {
        null
    }
}

@Immutable
data class ClockSnapshot(
    val hourMinute: String = "--:--",
    val seconds: String = ":--",
    val dateLine: String = "----/--/--",
    val timestampMs: Long = 0L
)

@Immutable
data class DeviceTelemetry(
    val model: String = "Android Device",
    val osVersion: String = "Android",
    val resolutionDpr: String = "--",
    val batteryText: String = "--",
    val batteryCharging: Boolean = false,
    val batteryLevel: Int = -1,
    val networkStatus: String = "CHECKING",
    val networkOnline: Boolean = false,
    val lanIp: String = "127.0.0.1",
    val cpuCores: Int = 0,
    val memorySummary: String = "--",
    val uptimeSummary: String = "--",
    val timezone: String = "UTC"
)

@Immutable
data class LanServerStatus(
    val running: Boolean = false,
    val port: Int = 8765,
    val requestCount: Int = 0,
    val lastEventSummary: String = "AWAITING REQUESTS",
    val errorMessage: String? = null
)

object DefaultScenes {
    /**
     * First-launch real ready state:
     * Zero fake business metrics — only real Clock, real Device Info, built-in Guide,
     * and honest STANDBY universal business slots.
     */
    fun createFirstLaunchDefaultScene(): SceneConfig = SceneConfig(
        id = "default-desk-ready",
        name = "默认大屏就绪矩阵 (12×8)",
        cols = 12,
        rows = 8,
        gapPx = 1,
        slots = listOf(
            TileSlotConfig(
                id = "clock-anchor",
                type = "clock",
                title = "SYSTEM CLOCK",
                col = 1, row = 1, colSpan = 3, rowSpan = 3,
                source = DataSourceBinding(DataSourceType.LOCAL, "local://clock"),
                expandMode = ExpandMode.FULLSCREEN
            ),
            TileSlotConfig(
                id = "focus-main",
                type = "focus",
                title = "FOCUS // 焦点槽位",
                col = 4, row = 1, colSpan = 6, rowSpan = 2,
                source = DataSourceBinding(DataSourceType.LAN_PUSH, "push://focus-main"),
                expandMode = ExpandMode.MODAL
            ),
            TileSlotConfig(
                id = "metric-top",
                type = "metric",
                title = "METRIC // 关键指标",
                col = 10, row = 1, colSpan = 3, rowSpan = 2,
                source = DataSourceBinding(DataSourceType.LAN_PUSH, "push://metric-top"),
                expandMode = ExpandMode.MODAL
            ),
            TileSlotConfig(
                id = "device-info",
                type = "device_info",
                title = "DEVICE // 本机信息",
                col = 1, row = 4, colSpan = 3, rowSpan = 5,
                source = DataSourceBinding(DataSourceType.LOCAL, "local://device"),
                expandMode = ExpandMode.MODAL
            ),
            TileSlotConfig(
                id = "guide-panel",
                type = "guide",
                title = "GUIDE // 操作指南",
                col = 4, row = 3, colSpan = 3, rowSpan = 6,
                source = DataSourceBinding(DataSourceType.LOCAL, "builtin://guide"),
                expandMode = ExpandMode.MODAL
            ),
            TileSlotConfig(
                id = "queue-main",
                type = "semantic_list",
                title = "QUEUE // 列表槽位",
                col = 7, row = 3, colSpan = 3, rowSpan = 6,
                source = DataSourceBinding(DataSourceType.LAN_PUSH, "push://queue-main"),
                expandMode = ExpandMode.SIDE_PANEL
            ),
            TileSlotConfig(
                id = "status-nodes",
                type = "status_grid",
                title = "NODES // 状态灯阵",
                col = 10, row = 3, colSpan = 3, rowSpan = 2,
                source = DataSourceBinding(DataSourceType.LAN_PUSH, "push://status-nodes"),
                expandMode = ExpandMode.MODAL
            ),
            TileSlotConfig(
                id = "trend-spark",
                type = "sparkline",
                title = "TREND // 趋势微图",
                col = 10, row = 5, colSpan = 3, rowSpan = 2,
                source = DataSourceBinding(DataSourceType.LAN_PUSH, "push://trend-spark"),
                expandMode = ExpandMode.MODAL
            ),
            TileSlotConfig(
                id = "event-bus",
                type = "event_stream",
                title = "STREAM // 事件总线",
                col = 10, row = 7, colSpan = 3, rowSpan = 2,
                source = DataSourceBinding(DataSourceType.LAN_PUSH, "push://event-bus"),
                expandMode = ExpandMode.FULLSCREEN
            )
        )
    )

    /**
     * Cross-platform Media Secondary-Display Preset (12x8):
     * Places the Android / Linux / Windows Now Playing controller right in the 6x2 top-center focus slot.
     */
    fun createMediaDeskPresetScene(): SceneConfig {
        val base = createFirstLaunchDefaultScene()
        return base.copy(
            id = "preset-cross-platform-media",
            name = "跨平台媒体副屏看板 (Android/Linux/Win)",
            slots = base.slots.map { slot ->
                when (slot.id) {
                    "focus-main" -> slot.copy(
                        type = "now_playing",
                        title = "NOW PLAYING // 正在播放媒体",
                        source = DataSourceBinding(DataSourceType.LOCAL, "local://now-playing"),
                        expandMode = ExpandMode.MODAL
                    )
                    "metric-top" -> slot.copy(
                        type = "media_info",
                        title = "AUDIO & CODECS // 音频路由",
                        source = DataSourceBinding(DataSourceType.LOCAL, "local://media"),
                        expandMode = ExpandMode.MODAL
                    )
                    else -> slot
                }
            }
        )
    }
}
