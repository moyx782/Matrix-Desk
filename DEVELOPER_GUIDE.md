# Matrix Desk — 二次开发手册与开发文档获取指南 (DEVELOPER GUIDE)

> **定位**：面向 Android 横屏平板 / 桌面副屏常驻场景的**零圆角、1px 物理像素极细线、零假数据**通用实时看板宿主应用。

---

## 1. 如何获取开发文档辅助继续开发

无论您是在 **Google AI Studio** 继续迭代，还是导出 ZIP / GitHub 源码后在 **Android Studio / Cursor / Claude Code** 中二次开发，都可以通过以下四类渠道获取精准开发文档：

### 1.1 本项目专属架构与运行时自描述文档
1. **源码离线文档**：本文件（工程根目录 `/DEVELOPER_GUIDE.md`）随源码包一并导出，涵盖分层架构、扩展注册点、新增瓦片步骤与全部局域网接口契约。
2. **平板运行时自描述接口 (`GET /api/v1/docs`)**：当平板运行 Matrix Desk 时，在同一局域网电脑终端或浏览器直接访问：
   ```bash
   curl -s http://<平板局域网IP>:8765/api/v1/docs
   ```
   将返回当前应用已注册的**全部瓦片类型、JSON 载荷示例、已注册功能模块及 REST 端点清单**。
3. **应用内速查**：点击主矩阵中的 `GUIDE // 操作指南` 块展开，即可查看并一键复制当前设备的真实 IP 推送命令与文档链接。

### 1.2 Android 官方权威开发文档渠道
二次开发涉及 Android 原生 UI、平板大屏适配或系统硬件/媒体能力时，优先查阅以下官方一手文档：

| 开发领域 | 官方文档入口 | 核心参考 API / 指南 |
| :--- | :--- | :--- |
| **Jetpack Compose UI** | https://developer.android.com/develop/ui/compose | 自定义 `Layout`、`Canvas`、`Modifier.drawWithContent`、状态管理 |
| **平板与大屏自适应** | https://developer.android.com/develop/ui/views/layout/large-screens | 横屏多窗格规范、`WindowInsetsControllerCompat` 沉浸模式 |
| **Android 媒体与硬件编解码** | https://developer.android.com/media | `AudioManager`、`AudioDeviceInfo`、`MediaCodecList`、`Media3 / ExoPlayer` |
| **Android Kotlin API 索引** | https://developer.android.com/reference/kotlin/packages | 全量 Android SDK 类、常量与版本兼容注解（`@RequiresApi`） |
| **Kotlin 协程与数据流** | https://kotlinlang.org/docs/coroutines-guide.html | `StateFlow`、`viewModelScope`、长连接重连与并发调度 |

### 1.3 结合 AI 编程工具高效辅助开发（推荐工作流）
- **方式 A：在 Google AI Studio 中直接继续对话开发**
  - 当前云端构建环境内置了 **官方 Android Knowledge Base (`android docs` CLI 检索工具)**。您只需直接描述需要新增的 Android 硬件能力（如 Media3 播放器控制、BLE 传感器、USB 串口、CameraX 等），AI 会自动检索最新官方指南并完成编译验证。
- **方式 B：导出到 Android Studio 本地开发**
  1. 在右上角菜单导出 **ZIP** 或推送至 **GitHub**，用 Android Studio 打开项目。
  2. 将光标放在任意 Android SDK 类（如 `MediaCodecInfo`、`AudioDeviceInfo`）上，按 **`Ctrl + Q`**（Windows/Linux）或 **`F1`**（macOS）直接查阅官方 KDoc 源码注释与 API 级别要求。
  3. 使用 Android Studio 内置 **Gemini** 时，在输入框通过 `@DEVELOPER_GUIDE.md` 引用本文档，AI 即可自动对齐 1px 极细线视觉令牌与插件注册规范。
- **方式 C：使用 Cursor / Claude Code / Windsurf 等 AI IDE**
  1. 将根目录 `DEVELOPER_GUIDE.md` 加入对话上下文或拷贝为项目规则提示词。
  2. 建议在 AI IDE 中配置 **Context7 MCP** 或 `@Docs` 索引 `https://developer.android.com/develop/ui/compose` 与 `https://developer.android.com/media`，确保生成的代码使用最新 Android SDK 语法而非过时废弃接口。

---

## 2. 代码目录与五大解耦层架构

```text
app/src/main/java/com/example/
├── core/
│   ├── Models.kt                # 场景 SceneConfig、槽位 TileSlotConfig、全局设置与预设场景
│   ├── NowPlayingModels.kt      # 跨平台正在播放媒体模型 (Android / Linux MPRIS / Windows SMTC)
│   ├── MediaModels.kt           # 设备媒体硬件组件模型 (音频路由、音量、HDR、摄像头、MediaCodec 清单)
│   └── Registries.kt            # 三大扩展注册表：TileRegistry / FeatureModuleRegistry / DataSourceRegistry
├── data/
│   ├── DeviceTelemetryMonitor.kt # 本机硬件、电量、内存、网络与局域网 IPv4 实时采集
│   ├── MediaPlaybackListenerService.kt # 本机 Android MediaSessionManager 实时播放捕获与切歌控制
│   ├── CrossPlatformMediaScripts.kt    # Linux (MPRIS2) 与 Windows 10/11 (WinRT SMTC) 自托管桥接脚本
│   ├── MediaComponentMonitor.kt  # 本机 AudioManager、AudioDeviceInfo、Display HDR、MediaCodec 采集器
│   ├── LanPushHttpServer.kt      # 内置轻量局域网 HTTP/1.1 服务 (:8765，含双向切歌队列与脚本托管)
│   ├── RealtimeDataHub.kt        # WebSocket / SSE / HTTP 轮询统一数据总线与 Webhook 动作回传
│   └── SceneRepository.kt        # 多套命名场景与功能开关本机原子 JSON 持久化
├── viewmodel/
│   └── DashboardViewModel.kt     # 统一状态编排、独立局部时钟流 (clockFlow)、低温节流轮询与 OLED ±1px 微偏移
├── ui/
│   ├── theme/                   # Color.kt (OLED黑/墨水屏浅色令牌)、Type.kt (JetBrains Mono 等宽数字)、Theme.kt
│   ├── grid/MatrixGridLayout.kt # 物理像素整除对齐 N×M 1px 极细线网格引擎 + GPU RenderNode 微偏移
│   ├── tiles/
│   │   ├── BuiltInTiles.kt      # 内置通用瓦片紧凑态渲染器 + 局部秒表重绘 + 诚实 STANDBY 待机骨架
│   │   ├── NowPlayingTile.kt    # 「正在播放媒体 (Android/Linux/Win)」紧凑态与四栏展开总控台
│   │   ├── MediaComponentTile.kt# 「设备媒体组件」紧凑态与多标签展开诊断控制台
│   │   └── ExpandedTileOverlay.kt# 自定义展开态宿主容器 (支持居中大面板 / 全屏浮层 / 侧滑工作区)
│   └── manager/                 # 隐式呼出的「瓦片管理 / 软件功能 / 场景 JSON」管理抽屉与全屏管理页
└── MainActivity.kt              # 沉浸全屏、≤60Hz 刷新率与常亮亮度封顶控制、横屏锁定与手势宿主
```

---

## 3. 二次开发实战：如何新增自定义瓦片或本机组件

您可以直接参考 `MediaComponentTile.kt` + `MediaComponentMonitor.kt` 的标准实现模式，分 3 步挂载任意新瓦片：

1. **注册瓦片元数据 (`core/Registries.kt`)**：
   在 `TileRegistry` 中调用 `register(TilePluginMeta(...))` 声明唯一 `type`（如 `"agent_monitor"`）、名称、分类、`needsSource`（外部推送填 `true`，本机采集填 `false`）及示例 JSON。注册后该瓦片会**自动出现在「瓦片管理」目录**供随时点击替换。
2. **编写网格紧凑态渲染 (`ui/tiles/BuiltInTiles.kt` -> `CompactTileContent`)**：
   在 `when (slot.type)` 分支中添加紧凑态 Composable。严格遵守视觉规范：使用 `LocalMatrixTokens.current` 色彩令牌、`MatrixTextStyles` 等宽字体、零圆角（`0.dp`）与 `1.dp` 分割线；当外部源尚未推入数据时统一走 `StandbyTileBody` 展示诚实待机态，**严禁硬编码假数据**。
3. **编写自定义展开态工作区 (`ui/tiles/ExpandedTileOverlay.kt` -> `ExpandedPrimaryWorkspace`)**：
   在 `when (slot.type)` 中挂载展开后的专属交互界面（如历史图表、筛选列表或调用 `onDispatchWebhook` 回传审批动作）。

---

## 4. 局域网 HTTP 服务接口契约速查 (默认端口 `:8765`)

> 若开启了 **Bearer Token 鉴权**，请在 `POST` / `PUT` / `GET /api/v1/scene` 请求中携带头：
> `-H "Authorization: Bearer <管理页软件功能中显示的TOKEN>"`

| 方法 | 路径 | 鉴权 | 用途说明 |
| :--- | :--- | :--- | :--- |
| `GET` | `/api/v1/health` | 免鉴权 | 健康检查，返回本机型号、电量、IP、正在播放摘要、媒体硬件摘要及场景槽位列表 |
| `GET` | `/api/v1/media/now-playing` | 免鉴权 | 查询当前聚合的 Android / Linux / Windows 正在播放曲目、进度与状态 |
| `POST` | `/api/v1/media/now-playing` | 按开关 | 接收 Linux (MPRIS) / Windows (SMTC) 实时播放状态，并在响应 `pendingCommand` 中返回待执行的平板反向切歌指令 |
| `POST` | `/api/v1/media/now-playing/command` | 按开关 | 触发指定会话或活跃会话的 `play_pause` / `next` / `previous` 控制动作 |
| `GET` | `/bridge/linux-mpris.sh` | 免鉴权 | 下载即运行的 Linux MPRIS2 (`playerctl`) 实时同步与反向切歌脚本 |
| `GET` | `/bridge/windows-smtc.ps1` | 免鉴权 | 下载即运行的 Windows 10/11 原生 WinRT SMTC PowerShell 零依赖同步与反向切歌脚本 |
| `GET` | `/api/v1/media` | 免鉴权 | 获取平板当前实时音频状态、音量、输出/输入外设路由、屏幕高刷/HDR、摄像头及硬/软 `MediaCodec` 清单 |
| `GET` | `/api/v1/docs` | 免鉴权 | 获取当前宿主在线开发文档、全部已注册瓦片 Schema 与官方参考链接 |
| `POST` | `/api/v1/tiles/{tileId}/data` | 按开关 | 更新指定槽位实时数据（支持 `"mode": "merge"` 增量合并与 `"alert": "warning" \| "critical"` 边线告警） |
| `POST` | `/api/v1/tiles/{tileId}/events` | 按开关 | 向 `event_stream` 槽位追加单条或数组实时事件日志 |
| `GET` | `/api/v1/scene` | 按开关 | 导出当前生效的整屏场景配置 JSON |
| `PUT` | `/api/v1/scene` | 按开关 | 热更新下发整套 `N×M` 场景布局 JSON（免重新打包安装 APK） |

---

## 5. 本地构建与平板横屏自动化测试命令

导出工程到本地后，可使用 Gradle 执行构建与测试：

```bash
# 编译 Debug APK (产物位于 app/build/outputs/apk/debug/app-debug.apk)
./gradlew :app:assembleDebug

# 运行全套单元测试与 1280×800dp 横屏平板 Robolectric UI / 局域网服务集成测试
./gradlew :app:testDebugUnitTest
```
