package com.example.core

import androidx.compose.runtime.Immutable

/**
 * Tile Plugin Metadata registered in [TileRegistry].
 * Secondary developers can register additional custom tile plugins at app startup
 * and they will automatically appear in the Widget Manager catalog.
 */
@Immutable
data class TilePluginMeta(
    val type: String,
    val name: String,
    val category: String,
    val needsSource: Boolean,
    val expandLabel: String,
    val description: String,
    val defaultExpandMode: ExpandMode,
    val standbyHint: String,
    val samplePayloadJson: String
)

object TileRegistry {
    private val plugins = linkedMapOf<String, TilePluginMeta>()

    init {
        registerBuiltIns()
    }

    fun register(meta: TilePluginMeta) {
        plugins[meta.type] = meta
    }

    fun get(type: String): TilePluginMeta? = plugins[type]

    fun all(): List<TilePluginMeta> = plugins.values.toList()

    private fun registerBuiltIns() {
        register(
            TilePluginMeta(
                type = "clock",
                name = "实时时钟与锚点",
                category = "本机真实源",
                needsSource = false,
                expandLabel = "大屏时钟 + 局域网端点",
                description = "读取设备真实系统时钟、日期/星期/ISO周数及局域网直推服务监听状态。",
                defaultExpandMode = ExpandMode.FULLSCREEN,
                standbyHint = "local://clock",
                samplePayloadJson = "{}"
            )
        )
        register(
            TilePluginMeta(
                type = "device_info",
                name = "当前设备信息",
                category = "本机真实源",
                needsSource = false,
                expandLabel = "完整硬件与网络诊断",
                description = "实时采集机型/OS、分辨率/DPR、电量与充电态、网络与局域网 IP、媒体摘要及常驻状态。",
                defaultExpandMode = ExpandMode.MODAL,
                standbyHint = "local://device",
                samplePayloadJson = "{}"
            )
        )
        register(
            TilePluginMeta(
                type = "now_playing",
                name = "正在播放媒体 (Android/Linux/Win)",
                category = "跨平台媒体",
                needsSource = false,
                expandLabel = "跨平台播放总控 · 切歌与三端接入面板",
                description = "实时展示并控制当前正在播放的曲目、歌手、专辑与进度：原生读取本机 Android MediaSession，内置 Linux (MPRIS2) 与 Windows (SMTC) 一键桥接。",
                defaultExpandMode = ExpandMode.MODAL,
                standbyHint = "local://now-playing + POST /api/v1/media/now-playing",
                samplePayloadJson = """{"platform":"linux","host":"workstation","player":"Spotify","title":"Midnight City","artist":"M83","album":"Hurry Up","status":"playing","positionMs":64000,"durationMs":243000}"""
            )
        )
        register(
            TilePluginMeta(
                type = "media_info",
                name = "设备媒体组件",
                category = "本机真实源",
                needsSource = false,
                expandLabel = "音频路由 · HDR · 编解码器控制台",
                description = "实时读取本机音频活跃态与音量、输出/输入外设路由、原生采样率、屏幕 HDR/高刷、摄像头传感器及硬/软 MediaCodec 清单。",
                defaultExpandMode = ExpandMode.MODAL,
                standbyHint = "local://media",
                samplePayloadJson = "{}"
            )
        )
        register(
            TilePluginMeta(
                type = "guide",
                name = "操作指南与开发文档",
                category = "内置指南",
                needsSource = false,
                expandLabel = "接口契约 · 开发文档获取与二次开发速查",
                description = "内置手势说明、局域网接口示例、二次开发文档获取指南及 AI 辅助开发工作流；熟悉后可随时替换。",
                defaultExpandMode = ExpandMode.MODAL,
                standbyHint = "builtin://guide",
                samplePayloadJson = "{}"
            )
        )
        register(
            TilePluginMeta(
                type = "focus",
                name = "焦点摘要块",
                category = "通用展示",
                needsSource = true,
                expandLabel = "焦点详情与动作面板",
                description = "醒目标题、编号徽标、状态标签、副信息与底部 2px 细进度条，可承载任务焦点或 Agent 当前 Step。",
                defaultExpandMode = ExpandMode.MODAL,
                standbyHint = "POST /api/v1/tiles/{id}/data { code, title, tag, progress }",
                samplePayloadJson = """{"code":"AGT-04","title":"核心焦点任务标题","subtitle":"STEP 3/5 · STREAM","tag":"RUNNING","rightMetric":"03:42","rightLabel":"ELAPSED","progress":64}"""
            )
        )
        register(
            TilePluginMeta(
                type = "metric",
                name = "关键指标与进度",
                category = "通用展示",
                needsSource = true,
                expandLabel = "指标明细与阈值状态",
                description = "大字号主数值/分母、完成率百分比、次级统计项与极细进度条。",
                defaultExpandMode = ExpandMode.MODAL,
                standbyHint = "接收 { value, total, percent, meta1, meta2 } 实时渲染核心指标",
                samplePayloadJson = """{"value":"18","total":"24","percent":75,"meta1":"ACTIVE: 4","meta2":"QUEUE: 2"}"""
            )
        )
        register(
            TilePluginMeta(
                type = "status_grid",
                name = "多节点状态灯阵",
                category = "通用展示",
                needsSource = true,
                expandLabel = "节点清单与异常过滤视图",
                description = "内部 2×2 1px 极细线子网格，展示多服务、多设备或多 Agent 实时状态灯与指标。",
                defaultExpandMode = ExpandMode.MODAL,
                standbyHint = "接收 { nodes: [{ name, metric, label, state }] } 渲染子网格灯阵",
                samplePayloadJson = """{"nodes":[{"name":"API-GW","metric":"11ms RTT","label":"HEALTHY","state":"ok"},{"name":"RUNNER","metric":"STEP 2/4","label":"BUILDING","state":"warn"}]}"""
            )
        )
        register(
            TilePluginMeta(
                type = "sparkline",
                name = "实时趋势微图",
                category = "数据展示",
                needsSource = true,
                expandLabel = "高精度曲线与极值统计",
                description = "悬浮实时主数值 + 变化量 + 底部贴边折线面积微图，适合负载、延迟、Token 速率。",
                defaultExpandMode = ExpandMode.MODAL,
                standbyHint = "接收 { current, delta, sub, series: [...] } 渲染趋势面积图",
                samplePayloadJson = """{"current":"41.2%","delta":"-1.4%","sub":"CPU / 15m","series":[34,38,36,42,45,41.2]}"""
            )
        )
        register(
            TilePluginMeta(
                type = "event_stream",
                name = "实时事件/日志流",
                category = "通用展示",
                needsSource = true,
                expandLabel = "可搜索/按标签过滤日志台",
                description = "底部无缝推入时间戳 + 语义标签 + 单行日志，顶部渐隐遮罩，适合 Agent 流式日志。",
                defaultExpandMode = ExpandMode.FULLSCREEN,
                standbyHint = "POST /api/v1/tiles/{id}/events 底部实时推入事件",
                samplePayloadJson = """{"events":[{"ts":"12:00:01","tag":"SYNC","level":"ok","msg":"stream connected"}]}"""
            )
        )
        register(
            TilePluginMeta(
                type = "semantic_list",
                name = "语义列表/队列",
                category = "通用展示",
                needsSource = true,
                expandLabel = "完整可筛选队列工作区",
                description = "左侧 2px 优先级/状态色条 + 等宽编号 + 标题 + 状态标签，可承接任务或 Agent 审批队列。",
                defaultExpandMode = ExpandMode.SIDE_PANEL,
                standbyHint = "接收 { items: [{ code, title, badge, level }] } 渲染语义队列",
                samplePayloadJson = """{"items":[{"code":"TSK-01","title":"审批发布变更","badge":"WAIT","level":"warn"}]}"""
            )
        )
        register(
            TilePluginMeta(
                type = "kv_card",
                name = "通用键值/原始块",
                category = "通用兜底",
                needsSource = true,
                expandLabel = "结构化 JSON 查看器",
                description = "兜底万用块，自动将推送的任意平坦或嵌套 JSON 键值渲染为工整等宽表格。",
                defaultExpandMode = ExpandMode.MODAL,
                standbyHint = "接收任意 JSON 对象自动渲染等宽键值表",
                samplePayloadJson = """{"service":"gateway","region":"ap-east","status":"NOMINAL"}"""
            )
        )
    }
}

/**
 * Software Feature Module Descriptor registered in [FeatureModuleRegistry].
 */
@Immutable
data class FeatureModuleMeta(
    val id: String,
    val name: String,
    val subtitle: String,
    val description: String
)

object FeatureModuleRegistry {
    private val modules = linkedMapOf<String, FeatureModuleMeta>()

    init {
        register(
            FeatureModuleMeta(
                id = "theme",
                name = "显示主题引擎",
                subtitle = "Theme Module",
                description = "在 OLED 深邃黑 (#09090B) 与高对比墨水屏浅色 (#FAFAFA) 之间切换，支持自定义强调色 Hex 令牌。"
            )
        )
        register(
            FeatureModuleMeta(
                id = "immersive_fullscreen",
                name = "沉浸全屏模式",
                subtitle = "Immersive Shell",
                description = "隐藏 Android 状态栏与导航栏，实现零边距无边框副屏常驻；亦可双击时钟块快速切换。"
            )
        )
        register(
            FeatureModuleMeta(
                id = "eco_thermal_guard",
                name = "副屏低温节能引擎",
                subtitle = "Eco Thermal Guard",
                description = "限制高刷屏至 ≤60Hz、隔离时钟局部重绘、后台自动休眠轮询，并支持限制常亮背光亮度以显著降低平板发热。"
            )
        )
        register(
            FeatureModuleMeta(
                id = "wakelock",
                name = "屏幕常亮锁定",
                subtitle = "Wakelock Module",
                description = "面向桌面副屏长期常驻场景，保持屏幕常亮不自动熄屏。"
            )
        )
        register(
            FeatureModuleMeta(
                id = "oled_pixel_shift",
                name = "OLED ±1px 防烧屏保护",
                subtitle = "Burn-in Guard",
                description = "周期性对主矩阵内文字内容施加无感 ±1px 循环微偏移，保护长期常亮的 OLED 面板。"
            )
        )
        register(
            FeatureModuleMeta(
                id = "lan_push_server",
                name = "局域网 HTTP 推送服务",
                subtitle = "LAN Push Server",
                description = "在设备本地监听 HTTP 端口，外部电脑/脚本可直接向任意瓦片推入实时 JSON 或热下发场景布局。"
            )
        )
        register(
            FeatureModuleMeta(
                id = "lan_push_auth",
                name = "局域网推送 Bearer Token 鉴权",
                subtitle = "Push Security",
                description = "开启后要求外部 POST/PUT 请求携带 Authorization: Bearer <TOKEN> 头，防止局域网误推。"
            )
        )
        register(
            FeatureModuleMeta(
                id = "alert_border",
                name = "分级告警 1px 内描边高亮",
                subtitle = "Alert Hairline",
                description = "当瓦片收到 warning / critical 状态时，以 1px 琥珀/绯红内描边静默高亮，不破坏网格几何。"
            )
        )
        register(
            FeatureModuleMeta(
                id = "landscape_lock",
                name = "横屏桌面副屏锁定",
                subtitle = "Orientation Lock",
                description = "开启后锁定横屏方向，严格呈现 12×8 大屏全满网格矩阵。"
            )
        )
    }

    fun register(meta: FeatureModuleMeta) {
        modules[meta.id] = meta
    }

    fun all(): List<FeatureModuleMeta> = modules.values.toList()
}

@Immutable
data class DataSourceAdapterMeta(
    val type: DataSourceType,
    val protocolLabel: String,
    val description: String
)

object DataSourceRegistry {
    private val adapters = linkedMapOf(
        DataSourceType.LAN_PUSH to DataSourceAdapterMeta(
            DataSourceType.LAN_PUSH,
            "HTTP PUSH",
            "通过本机内置局域网端口 POST /api/v1/tiles/{id}/data 主动推送"
        ),
        DataSourceType.WEBSOCKET to DataSourceAdapterMeta(
            DataSourceType.WEBSOCKET,
            "WSS / WS",
            "长连接实时订阅，支持心跳 RTT 统计与指数退避重连"
        ),
        DataSourceType.SSE to DataSourceAdapterMeta(
            DataSourceType.SSE,
            "SSE STREAM",
            "轻量化单向服务端推送，适合对接 AI Agent 流式输出或构建日志"
        ),
        DataSourceType.HTTP_POLL to DataSourceAdapterMeta(
            DataSourceType.HTTP_POLL,
            "HTTP POLL",
            "定时 GET 拉取外部 REST JSON 接口，支持自定义 Header 与字段路径提取"
        ),
        DataSourceType.LOCAL to DataSourceAdapterMeta(
            DataSourceType.LOCAL,
            "LOCAL HOST",
            "本机系统时钟、硬件遥测与内置模块"
        )
    )

    fun all(): List<DataSourceAdapterMeta> = adapters.values.toList()
}
