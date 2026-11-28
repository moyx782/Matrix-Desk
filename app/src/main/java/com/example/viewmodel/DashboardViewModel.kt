package com.example.viewmodel

import android.app.Application
import androidx.compose.runtime.Immutable
import androidx.compose.ui.unit.IntOffset
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.core.AlertLevel
import com.example.core.ClockSnapshot
import com.example.core.DataSourceBinding
import com.example.core.DataSourceType
import com.example.core.DefaultScenes
import com.example.core.DeviceTelemetry
import com.example.core.ExpandMode
import com.example.core.FeatureSettings
import com.example.core.LanServerStatus
import com.example.core.MediaComponentTelemetry
import com.example.core.MediaOsPlatform
import com.example.core.MediaTransportCommand
import com.example.core.NowPlayingHubState
import com.example.core.NowPlayingSession
import com.example.core.PlaybackStatus
import com.example.core.SceneConfig
import com.example.core.TileRegistry
import com.example.core.TileRuntimeData
import com.example.core.TileSlotConfig
import com.example.data.AndroidMediaSessionBridge
import com.example.data.DeviceTelemetryMonitor
import com.example.data.LanPushHttpServer
import com.example.data.MediaComponentMonitor
import com.example.data.PersistedWorkspace
import com.example.data.RealtimeDataHub
import com.example.data.SceneRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

enum class ManagerTab { WIDGETS, FEATURES, SCENES }

@Immutable
data class DashboardUiState(
    val scenes: List<SceneConfig> = listOf(DefaultScenes.createFirstLaunchDefaultScene()),
    val activeSceneId: String = "default-desk-ready",
    val settings: FeatureSettings = FeatureSettings(),
    val telemetry: DeviceTelemetry = DeviceTelemetry(),
    val mediaTelemetry: MediaComponentTelemetry = MediaComponentTelemetry(),
    val nowPlaying: NowPlayingHubState = NowPlayingHubState(),
    val lanServer: LanServerStatus = LanServerStatus(),
    val runtimeData: Map<String, TileRuntimeData> = emptyMap(),
    val pixelShiftOffset: IntOffset = IntOffset.Zero,
    val expandedSlotId: String? = null,
    val managerOpen: Boolean = false,
    val managerFullscreen: Boolean = false,
    val managerTab: ManagerTab = ManagerTab.WIDGETS,
    val selectedSlotId: String = "focus-main",
    val statusBanner: String? = null
) {
    val activeScene: SceneConfig
        get() = scenes.find { it.id == activeSceneId } ?: scenes.first()
}

class DashboardViewModel(application: Application) : AndroidViewModel(application) {
    private val repository = SceneRepository(application)
    private val telemetryMonitor = DeviceTelemetryMonitor(application)
    private val mediaMonitor = MediaComponentMonitor(application)

    private val _uiState = MutableStateFlow(DashboardUiState())
    val uiState: StateFlow<DashboardUiState> = _uiState.asStateFlow()

    // Dedicated isolated clock flow: prevents full 12x8 grid recomposition every second
    private val _clockFlow = MutableStateFlow(buildClockSnapshot(showSeconds = true))
    val clockFlow: StateFlow<ClockSnapshot> = _clockFlow.asStateFlow()

    @Volatile
    private var isAppInForeground: Boolean = true

    private val dataHub = RealtimeDataHub(
        scope = viewModelScope,
        onPayloadReceived = { slotId, payload, alert, statusLabel, rtt ->
            applyIncomingTileData(slotId, payload, mode = "replace", alert = alert, statusLabel = statusLabel, rtt = rtt)
        }
    )

    private val lanServer = LanPushHttpServer(
        scope = viewModelScope,
        getTelemetry = { _uiState.value.telemetry },
        getActiveScene = { _uiState.value.activeScene },
        onTileDataPushed = { tileId, body, mode, alert ->
            applyIncomingTileData(tileId, body, mode = mode, alert = alert, statusLabel = "LAN PUSH", rtt = null)
        },
        onTileEventsPushed = { tileId, events ->
            appendTileEvents(tileId, events)
        },
        onSceneHotReload = { newScene ->
            hotReloadScene(newScene, banner = "已通过局域网接口热更新场景: ${newScene.name}")
        },
        onStatusChanged = { status ->
            _uiState.update { it.copy(lanServer = status) }
        },
        getMediaTelemetry = { _uiState.value.mediaTelemetry },
        getNowPlayingState = { _uiState.value.nowPlaying },
        onRemoteNowPlayingPushed = { session ->
            ingestRemoteNowPlaying(session)
        },
        onMediaCommandRequested = { sessionKey, command ->
            dispatchMediaTransportCommand(sessionKey, command)
        }
    )

    private val remoteMediaSessions = MutableStateFlow<Map<String, NowPlayingSession>>(emptyMap())

    private val shiftCycle = listOf(
        IntOffset(1, 0),
        IntOffset(1, 1),
        IntOffset(0, 1),
        IntOffset(-1, 0),
        IntOffset(0, 0)
    )
    private var shiftStep = 0

    init {
        val loaded = repository.load()
        val firstSlotId = loaded.scenes.find { it.id == loaded.activeSceneId }
            ?.slots?.firstOrNull()?.id ?: "focus-main"
        val initialTelemetry = telemetryMonitor.collectSnapshot()
        val initialMedia = mediaMonitor.collectSnapshot(forceRescanCodecs = true)
        AndroidMediaSessionBridge.refreshFromSystem(application)
        val listenerGranted = AndroidMediaSessionBridge.isNotificationListenerEnabled(application)

        _clockFlow.value = buildClockSnapshot(loaded.settings.showClockSeconds)
        _uiState.value = DashboardUiState(
            scenes = loaded.scenes,
            activeSceneId = loaded.activeSceneId,
            settings = loaded.settings,
            telemetry = initialTelemetry,
            mediaTelemetry = initialMedia,
            nowPlaying = NowPlayingHubState(
                androidNotificationAccessGranted = listenerGranted,
                androidMusicActiveFallback = initialMedia.musicActive,
                sessions = AndroidMediaSessionBridge.localSessions.value
            ),
            selectedSlotId = firstSlotId
        )

        syncLanServer(loaded.settings)
        dataHub.syncSubscriptions(_uiState.value.activeScene.slots)
        observeMediaSessions()
        startClockLoop()
        startTelemetryLoop()
        startPixelShiftLoop()
    }

    private fun observeMediaSessions() {
        viewModelScope.launch {
            AndroidMediaSessionBridge.localSessions.collect {
                rebuildNowPlayingHub()
            }
        }
        viewModelScope.launch {
            remoteMediaSessions.collect {
                rebuildNowPlayingHub()
            }
        }
    }

    private fun rebuildNowPlayingHub() {
        val app = getApplication<Application>()
        val now = System.currentTimeMillis()
        val granted = AndroidMediaSessionBridge.isNotificationListenerEnabled(app)
        val localList = AndroidMediaSessionBridge.localSessions.value

        // Prune stopped or expired (>5 min silent) remote sessions; downgrade >45s silent PLAYING to PAUSED
        val remoteList = remoteMediaSessions.value.values.mapNotNull { s ->
            val ageMs = now - s.updatedAtMillis
            if (s.status == PlaybackStatus.STOPPED || s.status == PlaybackStatus.IDLE || s.title.isBlank() || ageMs > 300_000L) {
                null
            } else if (s.status == PlaybackStatus.PLAYING && ageMs > 45_000L) {
                s.copy(status = PlaybackStatus.PAUSED, positionMs = s.livePositionMs(s.updatedAtMillis + 45_000L))
            } else {
                s
            }
        }

        val combined = (localList + remoteList).sortedWith(
            compareByDescending<NowPlayingSession> { it.status == PlaybackStatus.PLAYING }
                .thenByDescending { it.updatedAtMillis }
        )

        _uiState.update { state ->
            val validPinned = state.nowPlaying.pinnedSessionKey?.takeIf { key ->
                combined.any { it.sessionKey == key }
            }
            state.copy(
                nowPlaying = state.nowPlaying.copy(
                    androidNotificationAccessGranted = granted,
                    androidMusicActiveFallback = state.mediaTelemetry.musicActive,
                    sessions = combined,
                    pinnedSessionKey = validPinned
                )
            )
        }
    }

    private fun ingestRemoteNowPlaying(session: NowPlayingSession) {
        remoteMediaSessions.update { current ->
            if (session.status == PlaybackStatus.STOPPED || session.status == PlaybackStatus.IDLE || session.title.isBlank()) {
                current - session.sessionKey
            } else {
                current + (session.sessionKey to session)
            }
        }
    }

    fun onAppResumed() {
        isAppInForeground = true
        _clockFlow.value = buildClockSnapshot(_uiState.value.settings.showClockSeconds)
        viewModelScope.launch(Dispatchers.IO) {
            AndroidMediaSessionBridge.refreshFromSystem(getApplication())
            val freshMedia = mediaMonitor.collectSnapshot(forceRescanCodecs = false)
            _uiState.update { it.copy(mediaTelemetry = freshMedia) }
            rebuildNowPlayingHub()
        }
    }

    fun onAppPaused() {
        isAppInForeground = false
    }

    fun pinNowPlayingSession(sessionKey: String?) {
        _uiState.update { state ->
            state.copy(nowPlaying = state.nowPlaying.copy(pinnedSessionKey = sessionKey))
        }
    }

    fun dispatchMediaTransportCommand(sessionKey: String?, command: MediaTransportCommand): Boolean {
        val currentHub = _uiState.value.nowPlaying
        val target = if (sessionKey != null) {
            currentHub.sessions.find { it.sessionKey == sessionKey }
        } else {
            currentHub.activeSession
        }

        return if (target == null || target.platform == MediaOsPlatform.ANDROID) {
            val ok = AndroidMediaSessionBridge.dispatchLocalCommand(getApplication(), target?.sessionKey, command)
            viewModelScope.launch {
                delay(280L)
                AndroidMediaSessionBridge.refreshFromSystem(getApplication())
                val freshMedia = mediaMonitor.collectSnapshot(forceRescanCodecs = false)
                _uiState.update { it.copy(mediaTelemetry = freshMedia) }
                rebuildNowPlayingHub()
            }
            ok
        } else {
            // Enqueue reverse command for Linux MPRIS / Windows SMTC bridge
            lanServer.enqueueRemoteCommand(target.sessionKey, command)

            // Optimistic UI toggle for Play/Pause while awaiting next 1s PC sync
            if (command == MediaTransportCommand.PLAY_PAUSE || command == MediaTransportCommand.PLAY || command == MediaTransportCommand.PAUSE) {
                val now = System.currentTimeMillis()
                val nextStatus = when (command) {
                    MediaTransportCommand.PLAY -> PlaybackStatus.PLAYING
                    MediaTransportCommand.PAUSE -> PlaybackStatus.PAUSED
                    else -> if (target.status == PlaybackStatus.PLAYING) PlaybackStatus.PAUSED else PlaybackStatus.PLAYING
                }
                remoteMediaSessions.update { map ->
                    val existing = map[target.sessionKey] ?: return@update map
                    map + (target.sessionKey to existing.copy(
                        status = nextStatus,
                        positionMs = existing.livePositionMs(now),
                        updatedAtMillis = now
                    ))
                }
            }

            if (target.controlWebhookUrl.isNotBlank()) {
                viewModelScope.launch {
                    dataHub.dispatchWebhookAction(target.controlWebhookUrl, target.sessionKey, command.wire)
                }
            }
            true
        }
    }

    private fun startClockLoop() {
        viewModelScope.launch(Dispatchers.Default) {
            while (isActive) {
                if (!isAppInForeground) {
                    delay(2500L)
                    continue
                }
                val s = _uiState.value.settings
                val anyMediaPlaying = _uiState.value.nowPlaying.activeSession?.status == PlaybackStatus.PLAYING
                val snap = buildClockSnapshot(s.showClockSeconds)
                _clockFlow.value = snap

                val now = System.currentTimeMillis()
                val sleepMs = if (s.showClockSeconds || anyMediaPlaying) {
                    (1000L - (now % 1000L)).coerceIn(200L, 1000L)
                } else {
                    // Minute-only Eco clock: zero UI wakeups for up to 60s when no track progress is ticking
                    (60_000L - (now % 60_000L)).coerceIn(1000L, 60_000L)
                }
                delay(sleepMs)
            }
        }
    }

    private fun startTelemetryLoop() {
        viewModelScope.launch(Dispatchers.IO) {
            while (isActive) {
                val eco = _uiState.value.settings.ecoLowPowerMode
                delay(if (eco) 30_000L else 15_000L)
                if (!isAppInForeground) continue

                AndroidMediaSessionBridge.refreshFromSystem(getApplication())
                val freshTelemetry = telemetryMonitor.collectSnapshot()
                val freshMedia = mediaMonitor.collectSnapshot(forceRescanCodecs = false)
                _uiState.update {
                    it.copy(
                        telemetry = freshTelemetry,
                        mediaTelemetry = freshMedia
                    )
                }
                rebuildNowPlayingHub()
            }
        }
    }

    private fun startPixelShiftLoop() {
        viewModelScope.launch(Dispatchers.Default) {
            while (isActive) {
                delay(90_000L) // Shift once every 90s (standard OLED burn-in cadence, zero 8s churn)
                if (!isAppInForeground) continue
                val enabled = _uiState.value.settings.oledPixelShift
                val nextOffset = if (enabled) {
                    shiftCycle[shiftStep++ % shiftCycle.size]
                } else {
                    IntOffset.Zero
                }
                if (_uiState.value.pixelShiftOffset != nextOffset) {
                    _uiState.update { it.copy(pixelShiftOffset = nextOffset) }
                }
            }
        }
    }

    private fun buildClockSnapshot(showSeconds: Boolean): ClockSnapshot {
        val nowMs = System.currentTimeMillis()
        val cal = Calendar.getInstance().apply {
            firstDayOfWeek = Calendar.MONDAY
            minimalDaysInFirstWeek = 4
            timeInMillis = nowMs
        }
        val hour = cal.get(Calendar.HOUR_OF_DAY)
        val minute = cal.get(Calendar.MINUTE)
        val second = cal.get(Calendar.SECOND)
        val year = cal.get(Calendar.YEAR)
        val month = cal.get(Calendar.MONTH) + 1
        val day = cal.get(Calendar.DAY_OF_MONTH)

        val hm = String.format(Locale.US, "%02d:%02d", hour, minute)
        val sec = if (showSeconds) String.format(Locale.US, ":%02d", second) else ""
        val ymd = String.format(Locale.US, "%04d-%02d-%02d", year, month, day)
        val weekNames = arrayOf("星期日", "星期一", "星期二", "星期三", "星期四", "星期五", "星期六")
        val dayName = weekNames[(cal.get(Calendar.DAY_OF_WEEK) - 1).coerceIn(0, 6)]
        val isoWeek = String.format(Locale.US, "W%02d", cal.get(Calendar.WEEK_OF_YEAR))
        return ClockSnapshot(
            hourMinute = hm,
            seconds = sec,
            dateLine = "$ymd · $dayName · $isoWeek",
            timestampMs = nowMs
        )
    }

    fun refreshTelemetryNow() {
        viewModelScope.launch(Dispatchers.IO) {
            AndroidMediaSessionBridge.refreshFromSystem(getApplication())
            val freshTelemetry = telemetryMonitor.collectSnapshot(forceIpRescan = true)
            val freshMedia = mediaMonitor.collectSnapshot(forceRescanCodecs = true)
            withContext(Dispatchers.Main) {
                _uiState.update {
                    it.copy(
                        telemetry = freshTelemetry,
                        mediaTelemetry = freshMedia
                    )
                }
                rebuildNowPlayingHub()
            }
        }
    }

    private fun syncLanServer(settings: FeatureSettings) {
        if (settings.lanPushEnabled) {
            lanServer.start(settings.lanPushPort, settings.lanPushAuthEnabled, settings.lanPushToken)
        } else {
            lanServer.stop()
        }
    }

    private fun persistCurrentState() {
        val s = _uiState.value
        repository.save(
            PersistedWorkspace(
                scenes = s.scenes,
                activeSceneId = s.activeSceneId,
                settings = s.settings
            )
        )
    }

    // =========================================================================
    // Real-time Data Ingestion
    // =========================================================================
    private fun applyIncomingTileData(
        tileId: String,
        payload: JSONObject,
        mode: String,
        alert: AlertLevel?,
        statusLabel: String,
        rtt: Long?
    ) {
        _uiState.update { state ->
            val existing = state.runtimeData[tileId]
            val mergedObj = if (mode == "merge" && existing != null) {
                val base = existing.asJsonObject() ?: JSONObject()
                val keys = payload.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    base.put(k, payload.get(k))
                }
                base
            } else {
                payload
            }

            val updatedEntry = TileRuntimeData(
                rawJson = mergedObj.toString(),
                alertOverride = alert ?: existing?.alertOverride,
                updatedAtMillis = System.currentTimeMillis(),
                pulseVersion = (existing?.pulseVersion ?: 0L) + 1L,
                connectionLabel = statusLabel,
                rttMs = rtt
            )
            state.copy(runtimeData = state.runtimeData + (tileId to updatedEntry))
        }
    }

    private fun appendTileEvents(tileId: String, newEvents: List<JSONObject>) {
        if (newEvents.isEmpty()) return
        _uiState.update { state ->
            val existing = state.runtimeData[tileId]
            val baseObj = existing?.asJsonObject() ?: JSONObject()
            val arr = baseObj.optJSONArray("events") ?: JSONArray()
            val combined = mutableListOf<JSONObject>()
            for (i in 0 until arr.length()) {
                arr.optJSONObject(i)?.let { combined.add(it) }
            }
            combined.addAll(newEvents)
            val trimmed = if (combined.size > 120) combined.takeLast(120) else combined
            baseObj.put("events", JSONArray(trimmed))

            val updatedEntry = TileRuntimeData(
                rawJson = baseObj.toString(),
                alertOverride = existing?.alertOverride,
                updatedAtMillis = System.currentTimeMillis(),
                pulseVersion = (existing?.pulseVersion ?: 0L) + 1L,
                connectionLabel = "LAN EVENTS"
            )
            state.copy(runtimeData = state.runtimeData + (tileId to updatedEntry))
        }
    }

    fun clearTileRuntimeData(slotId: String) {
        _uiState.update { state ->
            state.copy(runtimeData = state.runtimeData - slotId)
        }
    }

    fun dispatchTileWebhookAction(slotId: String, actionName: String, extra: JSONObject = JSONObject()) {
        val slot = _uiState.value.activeScene.slots.find { it.id == slotId } ?: return
        val url = slot.source.webhookActionUrl.trim()
        if (url.isBlank()) {
            showBanner("未配置该瓦片的 Webhook 回传地址")
            return
        }
        viewModelScope.launch {
            val result = dataHub.dispatchWebhookAction(url, slotId, actionName, extra)
            result.fold(
                onSuccess = { showBanner("动作已回传 ($actionName · $it)") },
                onFailure = { showBanner("动作回传失败: ${it.message}") }
            )
        }
    }

    // =========================================================================
    // Expanded View & Manager Controls
    // =========================================================================
    fun openExpandedTile(slotId: String) {
        _uiState.update { it.copy(expandedSlotId = slotId) }
    }

    fun closeExpandedTile() {
        _uiState.update { it.copy(expandedSlotId = null) }
    }

    fun openManager(tab: ManagerTab? = null, selectSlotId: String? = null) {
        _uiState.update { state ->
            state.copy(
                managerOpen = true,
                expandedSlotId = null,
                managerTab = tab ?: state.managerTab,
                selectedSlotId = selectSlotId ?: state.selectedSlotId
            )
        }
    }

    fun closeManager() {
        _uiState.update { it.copy(managerOpen = false) }
    }

    fun toggleManagerFullscreen() {
        _uiState.update { it.copy(managerFullscreen = !it.managerFullscreen) }
    }

    fun setManagerTab(tab: ManagerTab) {
        _uiState.update { it.copy(managerTab = tab) }
    }

    fun selectSlot(slotId: String) {
        _uiState.update { it.copy(selectedSlotId = slotId) }
    }

    fun clearBanner() {
        _uiState.update { it.copy(statusBanner = null) }
    }

    private fun showBanner(message: String) {
        _uiState.update { it.copy(statusBanner = message) }
    }

    // =========================================================================
    // Slot Editing, Swapping, Adding & Deleting
    // =========================================================================
    private fun mutateActiveScene(transform: (SceneConfig) -> SceneConfig) {
        _uiState.update { state ->
            val current = state.activeScene
            val updated = transform(current)
            val updatedList = state.scenes.map { if (it.id == current.id) updated else it }
            val nextSelected = if (updated.slots.any { it.id == state.selectedSlotId }) {
                state.selectedSlotId
            } else {
                updated.slots.firstOrNull()?.id ?: ""
            }
            state.copy(scenes = updatedList, selectedSlotId = nextSelected)
        }
        persistCurrentState()
        dataHub.syncSubscriptions(_uiState.value.activeScene.slots)
    }

    fun swapSlotType(slotId: String, newType: String) {
        val meta = TileRegistry.get(newType) ?: return
        mutateActiveScene { scene ->
            scene.copy(
                slots = scene.slots.map { slot ->
                    if (slot.id != slotId) {
                        slot
                    } else {
                        val nextBinding = if (meta.needsSource) {
                            DataSourceBinding(DataSourceType.LAN_PUSH, "push://${slot.id}")
                        } else {
                            DataSourceBinding(DataSourceType.LOCAL, meta.standbyHint)
                        }
                        slot.copy(
                            type = meta.type,
                            title = "${meta.type.uppercase(Locale.US)} // ${meta.name}",
                            source = nextBinding,
                            expandMode = meta.defaultExpandMode
                        )
                    }
                }
            )
        }
        clearTileRuntimeData(slotId)
    }

    fun updateSlot(updatedSlot: TileSlotConfig) {
        mutateActiveScene { scene ->
            val clampedCol = updatedSlot.col.coerceIn(1, scene.cols)
            val clampedRow = updatedSlot.row.coerceIn(1, scene.rows)
            val clampedW = updatedSlot.colSpan.coerceIn(1, (scene.cols - clampedCol + 1).coerceAtLeast(1))
            val clampedH = updatedSlot.rowSpan.coerceIn(1, (scene.rows - clampedRow + 1).coerceAtLeast(1))
            val clean = updatedSlot.copy(
                col = clampedCol,
                row = clampedRow,
                colSpan = clampedW,
                rowSpan = clampedH
            )
            scene.copy(slots = scene.slots.map { if (it.id == clean.id) clean else it })
        }
    }

    fun addSlotInEmptySpace() {
        val scene = _uiState.value.activeScene
        val occupied = Array(scene.rows + 1) { BooleanArray(scene.cols + 1) }
        scene.slots.forEach { s ->
            for (r in s.row until (s.row + s.rowSpan).coerceAtMost(scene.rows + 1)) {
                for (c in s.col until (s.col + s.colSpan).coerceAtMost(scene.cols + 1)) {
                    occupied[r][c] = true
                }
            }
        }

        var targetCol = 1
        var targetRow = 1
        var found = false
        outer@ for (r in 1..scene.rows) {
            for (c in 1..scene.cols) {
                if (!occupied[r][c]) {
                    targetCol = c
                    targetRow = r
                    found = true
                    break@outer
                }
            }
        }

        val maxW = (scene.cols - targetCol + 1).coerceAtMost(3).coerceAtLeast(1)
        val maxH = (scene.rows - targetRow + 1).coerceAtMost(2).coerceAtLeast(1)
        val existingIds = scene.slots.map { it.id }.toSet()
        var idx = scene.slots.size + 1
        while ("tile-slot-$idx" in existingIds) idx++
        val newId = "tile-slot-$idx"

        val newSlot = TileSlotConfig(
            id = newId,
            type = "kv_card",
            title = "SLOT $idx // 通用键值块",
            col = targetCol,
            row = targetRow,
            colSpan = maxW,
            rowSpan = maxH,
            source = DataSourceBinding(DataSourceType.LAN_PUSH, "push://$newId"),
            expandMode = ExpandMode.MODAL
        )

        mutateActiveScene { it.copy(slots = it.slots + newSlot) }
        _uiState.update { it.copy(selectedSlotId = newId) }
        showBanner(if (found) "已在空白区域新建槽位 $newId" else "网格已满，已叠加新建槽位 $newId（可调整坐标）")
    }

    fun deleteSlot(slotId: String) {
        if (_uiState.value.activeScene.slots.size <= 1) {
            showBanner("至少保留一个矩阵槽位")
            return
        }
        mutateActiveScene { scene ->
            scene.copy(slots = scene.slots.filterNot { it.id == slotId })
        }
        clearTileRuntimeData(slotId)
        showBanner("已移除槽位 $slotId")
    }

    fun updateGridDimensions(cols: Int, rows: Int) {
        val safeCols = cols.coerceIn(4, 24)
        val safeRows = rows.coerceIn(4, 16)
        mutateActiveScene { scene ->
            scene.copy(
                cols = safeCols,
                rows = safeRows,
                slots = scene.slots.map { s ->
                    val c = s.col.coerceIn(1, safeCols)
                    val r = s.row.coerceIn(1, safeRows)
                    s.copy(
                        col = c,
                        row = r,
                        colSpan = s.colSpan.coerceIn(1, (safeCols - c + 1).coerceAtLeast(1)),
                        rowSpan = s.rowSpan.coerceIn(1, (safeRows - r + 1).coerceAtLeast(1))
                    )
                }
            )
        }
    }

    // =========================================================================
    // Feature Module Mutations
    // =========================================================================
    fun updateSettings(transform: (FeatureSettings) -> FeatureSettings) {
        val previous = _uiState.value.settings
        val updated = transform(previous)
        _uiState.update {
            it.copy(
                settings = updated,
                pixelShiftOffset = if (updated.oledPixelShift) it.pixelShiftOffset else IntOffset.Zero
            )
        }
        persistCurrentState()

        if (previous.showClockSeconds != updated.showClockSeconds) {
            _clockFlow.value = buildClockSnapshot(updated.showClockSeconds)
        }
        val serverNeedsRestart = previous.lanPushEnabled != updated.lanPushEnabled ||
            previous.lanPushPort != updated.lanPushPort
        if (serverNeedsRestart) {
            syncLanServer(updated)
        } else if (previous.lanPushAuthEnabled != updated.lanPushAuthEnabled ||
            previous.lanPushToken != updated.lanPushToken
        ) {
            lanServer.updateAuth(updated.lanPushAuthEnabled, updated.lanPushToken)
        }
    }

    fun toggleImmersiveFullscreen() {
        updateSettings { it.copy(immersiveFullscreen = !it.immersiveFullscreen) }
    }

    fun toggleTheme() {
        updateSettings {
            it.copy(themeId = if (it.themeId == "oled") "eink" else "oled")
        }
    }

    fun regenerateLanToken() {
        updateSettings { it.copy(lanPushToken = FeatureSettings.generateSecureToken()) }
        showBanner("已重新生成局域网推送 Bearer Token")
    }

    // =========================================================================
    // Scenes Management & Hot-Reload
    // =========================================================================
    fun switchScene(sceneId: String) {
        val target = _uiState.value.scenes.find { it.id == sceneId } ?: return
        _uiState.update {
            it.copy(
                activeSceneId = target.id,
                selectedSlotId = target.slots.firstOrNull()?.id ?: "",
                expandedSlotId = null
            )
        }
        persistCurrentState()
        dataHub.syncSubscriptions(target.slots)
        showBanner("已切换至场景: ${target.name}")
    }

    fun createNamedScene(name: String) {
        val cleanName = name.trim().ifBlank { "新建场景 ${_uiState.value.scenes.size + 1}" }
        val base = _uiState.value.activeScene
        val newId = "scene-${System.currentTimeMillis() % 100000}"
        val cloned = base.copy(id = newId, name = cleanName)
        _uiState.update {
            it.copy(
                scenes = it.scenes + cloned,
                activeSceneId = newId,
                selectedSlotId = cloned.slots.firstOrNull()?.id ?: ""
            )
        }
        persistCurrentState()
        dataHub.syncSubscriptions(cloned.slots)
        showBanner("已创建并切换到场景: $cleanName")
    }

    fun deleteScene(sceneId: String) {
        val currentScenes = _uiState.value.scenes
        if (currentScenes.size <= 1) {
            showBanner("至少保留一套场景配置")
            return
        }
        val remaining = currentScenes.filterNot { it.id == sceneId }
        val nextActive = if (_uiState.value.activeSceneId == sceneId) remaining.first() else _uiState.value.activeScene
        _uiState.update {
            it.copy(
                scenes = remaining,
                activeSceneId = nextActive.id,
                selectedSlotId = nextActive.slots.firstOrNull()?.id ?: ""
            )
        }
        persistCurrentState()
        dataHub.syncSubscriptions(nextActive.slots)
        showBanner("已删除场景")
    }

    fun resetToDefaultScene() {
        val fresh = DefaultScenes.createFirstLaunchDefaultScene()
        hotReloadScene(fresh, banner = "已恢复默认 12×8 零假数据就绪矩阵")
        _uiState.update { it.copy(runtimeData = emptyMap()) }
    }

    fun importSceneJson(rawJson: String): Boolean {
        return try {
            val parsed = SceneConfig.fromJson(JSONObject(rawJson.trim()))
            if (parsed.slots.isEmpty()) {
                showBanner("导入失败：slots 不能为空")
                return false
            }
            hotReloadScene(parsed, banner = "已导入并应用 JSON 场景: ${parsed.name}")
            true
        } catch (e: Exception) {
            showBanner("JSON 解析失败: ${e.message}")
            false
        }
    }

    fun fetchSceneFromUrl(url: String) {
        val clean = url.trim()
        if (!clean.startsWith("http://") && !clean.startsWith("https://")) {
            showBanner("请输入合法的 http:// 或 https:// 配置地址")
            return
        }
        showBanner("正在拉取远程场景配置...")
        viewModelScope.launch {
            dataHub.fetchRemoteSceneJson(clean).fold(
                onSuccess = { jsonText -> importSceneJson(jsonText) },
                onFailure = { err -> showBanner("拉取失败: ${err.message}") }
            )
        }
    }

    private fun hotReloadScene(scene: SceneConfig, banner: String) {
        _uiState.update { state ->
            val exists = state.scenes.any { it.id == scene.id }
            val nextList = if (exists) {
                state.scenes.map { if (it.id == scene.id) scene else it }
            } else {
                state.scenes + scene
            }
            state.copy(
                scenes = nextList,
                activeSceneId = scene.id,
                selectedSlotId = scene.slots.firstOrNull()?.id ?: "",
                statusBanner = banner
            )
        }
        persistCurrentState()
        dataHub.syncSubscriptions(scene.slots)
    }

    override fun onCleared() {
        super.onCleared()
        lanServer.stop()
        dataHub.cancelAll()
    }
}
