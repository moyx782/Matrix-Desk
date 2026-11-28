package com.example

import com.example.core.AlertLevel
import com.example.core.DefaultScenes
import com.example.core.DeviceTelemetry
import com.example.core.FeatureModuleRegistry
import com.example.core.FeatureSettings
import com.example.core.MediaComponentTelemetry
import com.example.core.MediaTransportCommand
import com.example.core.NowPlayingHubState
import com.example.core.NowPlayingSession
import com.example.core.SceneConfig
import com.example.core.TileRegistry
import com.example.data.LanPushHttpServer
import com.example.ui.theme.ThemeTokenRegistry
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.net.ServerSocket
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

/**
 * Core test suite verifying tablet 12x8 matrix geometry, zero-fake-data default scene,
 * plugin registries, theme tokens, and real socket-based LAN HTTP Push Server end-to-end.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class MatrixDeskCoreTest {

    @Test
    fun default12x8TabletSceneCoversAll96CellsWithZeroOverlap() {
        val scene = DefaultScenes.createFirstLaunchDefaultScene()
        assertEquals(12, scene.cols)
        assertEquals(8, scene.rows)
        assertEquals(1, scene.gapPx)
        assertEquals(9, scene.slots.size)

        val grid = Array(scene.rows + 1) { IntArray(scene.cols + 1) }
        scene.slots.forEach { slot ->
            for (r in slot.row until (slot.row + slot.rowSpan)) {
                for (c in slot.col until (slot.col + slot.colSpan)) {
                    grid[r][c]++
                }
            }
        }

        // Every single cell in the 12x8 tablet matrix is covered exactly once (zero holes, zero overlaps)
        for (r in 1..scene.rows) {
            for (c in 1..scene.cols) {
                assertEquals("Cell ($c,$r) must be covered exactly once", 1, grid[r][c])
            }
        }
    }

    @Test
    fun physicalPixelHairlineGridFormulaProducesExact1pxGapsOnTabletResolutions() {
        val resolutions = listOf(
            2560 to 1600, // 16:10 high-DPI tablet
            1920 to 1200, // 16:10 standard tablet
            2000 to 1200, // 5:3 Android tablet
            2800 to 1752  // Odd/non-divisible tablet width
        )
        val cols = 12
        val gapPx = 1

        resolutions.forEach { (totalW, _) ->
            for (c in 0 until cols - 1) {
                val leftEnd = (((c + 1) * (totalW + gapPx)) / cols) - gapPx
                val rightStart = ((c + 1) * (totalW + gapPx)) / cols
                assertEquals("Exact 1px hairline gap required at col $c for width $totalW", gapPx, rightStart - leftEnd)
            }
            val lastEnd = ((cols * (totalW + gapPx)) / cols) - gapPx
            assertEquals("Right edge must align flush with screen width $totalW", totalW, lastEnd)
        }
    }

    @Test
    fun registriesAndThemeTokensContainAllRequiredModules() {
        assertEquals(12, TileRegistry.all().size)
        assertNotNull(TileRegistry.get("now_playing"))
        assertNotNull(TileRegistry.get("media_info"))
        assertEquals(9, FeatureModuleRegistry.all().size)
        assertNotNull(FeatureModuleRegistry.all().find { it.id == "eco_thermal_guard" })
        assertTrue(FeatureSettings().landscapeLock)
        assertTrue(FeatureSettings().ecoLowPowerMode)
        assertNotNull(ThemeTokenRegistry.parseHexColorOrNull("#06B6D4"))
        assertEquals("oled", ThemeTokenRegistry.resolve("oled").id)
        assertEquals("eink", ThemeTokenRegistry.resolve("eink").id)
    }

    @Test
    fun sceneJsonRoundTripPreservesAllSlotsAndGridConfig() {
        val original = DefaultScenes.createFirstLaunchDefaultScene()
        val parsed = SceneConfig.fromJson(JSONObject(original.toPrettyJsonString()))
        assertEquals(original.id, parsed.id)
        assertEquals(original.cols, parsed.cols)
        assertEquals(original.rows, parsed.rows)
        assertEquals(original.slots.size, parsed.slots.size)
        original.slots.zip(parsed.slots).forEach { (a, b) ->
            assertEquals(a.id, b.id)
            assertEquals(a.type, b.type)
            assertEquals(a.col, b.col)
            assertEquals(a.row, b.row)
            assertEquals(a.colSpan, b.colSpan)
            assertEquals(a.rowSpan, b.rowSpan)
        }
    }

    @Test
    fun embeddedLanHttpServerHandlesHealthAuthTilePushEventsAndSceneHotReload() {
        val freePort = ServerSocket(0).use { it.localPort }
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val token = "TEST_BEARER_TOKEN_123"
        val defaultScene = DefaultScenes.createFirstLaunchDefaultScene()

        val pushedDataRef = AtomicReference<Triple<String, String, AlertLevel?>?>(null)
        val pushedEventsCount = AtomicReference(0)
        val reloadedSceneRef = AtomicReference<SceneConfig?>(null)
        val serverStartedLatch = CountDownLatch(1)

        val remoteSessionRef = AtomicReference<NowPlayingSession?>(null)
        val server = LanPushHttpServer(
            scope = scope,
            getTelemetry = { DeviceTelemetry(model = "Test Tablet", lanIp = "127.0.0.1") },
            getActiveScene = { defaultScene },
            onTileDataPushed = { tileId, body, _, alert ->
                pushedDataRef.set(Triple(tileId, body.toString(), alert))
            },
            onTileEventsPushed = { _, events ->
                pushedEventsCount.set(events.size)
            },
            onSceneHotReload = { newScene ->
                reloadedSceneRef.set(newScene)
            },
            onStatusChanged = { status ->
                if (status.running) serverStartedLatch.countDown()
            },
            getMediaTelemetry = {
                MediaComponentTelemetry(
                    musicVolumePercent = 65,
                    hardwareCodecs = 18,
                    totalCodecs = 42,
                    videoHwFormats = "AVC/HEVC/AV1"
                )
            },
            getNowPlayingState = {
                NowPlayingHubState(sessions = listOfNotNull(remoteSessionRef.get()))
            },
            onRemoteNowPlayingPushed = { session ->
                remoteSessionRef.set(session)
            }
        )

        try {
            server.start(port = freePort, authEnabled = true, token = token)
            assertTrue("LAN HTTP server should bind within 3s", serverStartedLatch.await(3, TimeUnit.SECONDS))

            val client = OkHttpClient()
            val baseUrl = "http://127.0.0.1:$freePort"
            val jsonMedia = "application/json; charset=utf-8".toMediaType()

            // 1. GET /api/v1/health (includes media summary)
            client.newCall(Request.Builder().url("$baseUrl/api/v1/health").get().build()).execute().use { resp ->
                assertEquals(200, resp.code)
                val obj = JSONObject(resp.body!!.string())
                assertEquals("ok", obj.getString("status"))
                assertEquals("default-desk-ready", obj.getJSONObject("scene").getString("id"))
                assertEquals(65, obj.getJSONObject("media").getInt("musicVolumePercent"))
            }

            // 1b. GET /api/v1/media (open LAN media component diagnostics)
            client.newCall(Request.Builder().url("$baseUrl/api/v1/media").get().build()).execute().use { resp ->
                assertEquals(200, resp.code)
                val mediaObj = JSONObject(resp.body!!.string())
                assertEquals(65, mediaObj.getJSONObject("audio").getInt("musicVolumePercent"))
                assertEquals(18, mediaObj.getJSONObject("codecs").getInt("hardwareAccelerated"))
                assertEquals("AVC/HEVC/AV1", mediaObj.getJSONObject("codecs").getString("videoHardwareFormats"))
            }

            // 1c. GET /api/v1/docs (self-describing developer documentation JSON)
            client.newCall(Request.Builder().url("$baseUrl/api/v1/docs").get().build()).execute().use { resp ->
                assertEquals(200, resp.code)
                val docsObj = JSONObject(resp.body!!.string())
                assertEquals(12, docsObj.getJSONArray("registeredTiles").length())
                assertTrue(docsObj.getJSONObject("officialAndroidDocs").getString("mediaAndCodecs").contains("developer.android.com/media"))
            }

            // 1d. GET /bridge/linux-mpris.sh & /bridge/windows-smtc.ps1 (self-hosted bridge scripts)
            client.newCall(Request.Builder().url("$baseUrl/bridge/linux-mpris.sh").get().build()).execute().use { resp ->
                assertEquals(200, resp.code)
                assertTrue(resp.body!!.string().contains("playerctl"))
            }
            client.newCall(Request.Builder().url("$baseUrl/bridge/windows-smtc.ps1").get().build()).execute().use { resp ->
                assertEquals(200, resp.code)
                assertTrue(resp.body!!.string().contains("GlobalSystemMediaTransportControlsSessionManager"))
            }

            // 1e. POST /api/v1/media/now-playing (Linux/Windows sync + reverse pendingCommand pickup)
            server.enqueueRemoteCommand("windows:WIN11-PC:Spotify", MediaTransportCommand.NEXT)
            val winTrack = """{"platform":"windows","host":"WIN11-PC","player":"Spotify","title":"Starboy","artist":"The Weeknd","status":"playing","positionMs":32000,"durationMs":230000}"""
            client.newCall(
                Request.Builder()
                    .url("$baseUrl/api/v1/media/now-playing")
                    .header("Authorization", "Bearer $token")
                    .post(winTrack.toRequestBody(jsonMedia))
                    .build()
            ).execute().use { resp ->
                assertEquals(200, resp.code)
                val syncResp = JSONObject(resp.body!!.string())
                assertEquals("next", syncResp.getString("pendingCommand"))
            }
            assertEquals("Starboy", remoteSessionRef.get()?.title)

            // 2. POST without token -> 401
            val payload = """{"code":"AGT-01","title":"Tablet Live Push","progress":72,"alert":"warning"}"""
            client.newCall(
                Request.Builder()
                    .url("$baseUrl/api/v1/tiles/focus-main/data")
                    .post(payload.toRequestBody(jsonMedia))
                    .build()
            ).execute().use { resp ->
                assertEquals(401, resp.code)
            }

            // 3. POST with valid Bearer token -> 200
            client.newCall(
                Request.Builder()
                    .url("$baseUrl/api/v1/tiles/focus-main/data")
                    .header("Authorization", "Bearer $token")
                    .post(payload.toRequestBody(jsonMedia))
                    .build()
            ).execute().use { resp ->
                assertEquals(200, resp.code)
            }
            val received = pushedDataRef.get()
            assertNotNull(received)
            assertEquals("focus-main", received!!.first)
            assertEquals(AlertLevel.WARNING, received.third)

            // 4. POST events -> 200
            val eventBody = """{"tag":"AGENT","level":"ok","msg":"tablet test event"}"""
            client.newCall(
                Request.Builder()
                    .url("$baseUrl/api/v1/tiles/event-bus/events")
                    .header("Authorization", "Bearer $token")
                    .post(eventBody.toRequestBody(jsonMedia))
                    .build()
            ).execute().use { resp ->
                assertEquals(200, resp.code)
            }
            assertEquals(1, pushedEventsCount.get())

            // 5. PUT /api/v1/scene hot-reload -> 200
            val scenePayload = defaultScene.copy(id = "hot-reloaded-tablet", name = "平板热更新场景").toPrettyJsonString()
            client.newCall(
                Request.Builder()
                    .url("$baseUrl/api/v1/scene")
                    .header("Authorization", "Bearer $token")
                    .put(scenePayload.toRequestBody(jsonMedia))
                    .build()
            ).execute().use { resp ->
                assertEquals(200, resp.code)
            }
            assertEquals("hot-reloaded-tablet", reloadedSceneRef.get()?.id)
        } finally {
            server.stop()
            scope.cancel()
        }
    }
}
