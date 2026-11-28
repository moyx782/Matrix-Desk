package com.example

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import com.example.core.AlertLevel
import com.example.core.DefaultScenes
import com.example.core.DeviceTelemetry
import com.example.core.FeatureSettings
import com.example.core.SceneConfig
import com.example.data.LanPushHttpServer
import com.example.data.MediaComponentMonitor
import com.example.data.PersistedWorkspace
import com.example.data.SceneRepository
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
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.net.ServerSocket
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

/**
 * Tablet Landscape (1280x800dp) Robolectric UI & Backend Integration Test Suite.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w1280dp-h800dp-land-xhdpi")
class MatrixDeskTabletTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun tabletLandscapeRendersFull12x8HairlineMatrixWithZeroFakeData() {
        composeRule.waitForIdle()

        // Verify strict 12x8 landscape matrix is active (NOT portrait fallback)
        composeRule.onNodeWithTag("matrix_grid_root").assertIsDisplayed()

        val expectedSlots = listOf(
            "tile_clock-anchor",
            "tile_focus-main",
            "tile_metric-top",
            "tile_device-info",
            "tile_guide-panel",
            "tile_queue-main",
            "tile_status-nodes",
            "tile_trend-spark",
            "tile_event-bus"
        )
        expectedSlots.forEach { tag ->
            composeRule.onNodeWithTag(tag).assertIsDisplayed()
        }

        // Verify exact 12x8 tablet proportions on 1280x800dp landscape viewport
        val clockBounds = composeRule.onNodeWithTag("tile_clock-anchor").getUnclippedBoundsInRoot()
        val focusBounds = composeRule.onNodeWithTag("tile_focus-main").getUnclippedBoundsInRoot()
        val metricBounds = composeRule.onNodeWithTag("tile_metric-top").getUnclippedBoundsInRoot()

        val clockW = (clockBounds.right - clockBounds.left).value
        val focusW = (focusBounds.right - focusBounds.left).value
        val metricW = (metricBounds.right - metricBounds.left).value

        // Focus is 6 cols, Clock is 3 cols, Metric is 3 cols -> Focus should be ~2x Clock width
        assertTrue("Focus tile ($focusW dp) should be ~2x Clock tile ($clockW dp)", focusW > clockW * 1.85f)
        assertTrue("Clock ($clockW dp) and Metric ($metricW dp) should match ~3 cols", kotlin.math.abs(clockW - metricW) < 4f)
        // Focus sits immediately to the right of Clock with 1px hairline gap
        assertTrue("Focus left should align right of Clock", focusBounds.left >= clockBounds.right)
    }

    @Test
    fun tabletTileExpandAndCloseJourney() {
        composeRule.waitForIdle()

        // Tap focus tile -> expands custom workspace overlay
        composeRule.onNodeWithTag("tile_focus-main").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("expanded_tile_overlay").assertIsDisplayed()

        // Close expanded overlay
        composeRule.onNodeWithTag("expanded_close_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("expanded_tile_overlay").assertDoesNotExist()
    }

    @Test
    fun tabletWidgetManagerSwapTileAndSwitchTabs() {
        composeRule.waitForIdle()

        // Open Manager via bottom-right SYS [?] trigger
        composeRule.onNodeWithTag("sys_manager_trigger").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("manager_drawer_overlay").assertIsDisplayed()

        // Tablet wide viewport shows fullscreen manager toggle
        composeRule.onNodeWithTag("manager_fullscreen_toggle").assertIsDisplayed()

        // Select guide slot thumbnail and replace it with kv_card
        composeRule.onNodeWithTag("thumb_slot_guide-panel").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("catalog_tile_kv_card").performScrollTo().performClick()
        composeRule.waitForIdle()

        // Switch to Features tab and toggle theme + eco clock seconds + OLED shift
        composeRule.onNodeWithTag("manager_tab_features").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("feature_toggle_theme").performScrollTo().assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("feature_toggle_eco").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("feature_toggle_clock_seconds").performScrollTo().assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("feature_toggle_shift").performScrollTo().assertIsDisplayed().performClick()
        composeRule.waitForIdle()

        // Switch to Scenes tab and verify live exported JSON section is visible
        composeRule.onNodeWithTag("manager_tab_scenes").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("copy_scene_json_btn").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("scene_json_preview", useUnmergedTree = true).assertExists()

        // Close manager
        composeRule.onNodeWithTag("manager_close_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("manager_drawer_overlay").assertDoesNotExist()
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
            }
        )

        try {
            server.start(port = freePort, authEnabled = true, token = token)
            assertTrue("LAN HTTP server should bind within 3s", serverStartedLatch.await(3, TimeUnit.SECONDS))

            val client = OkHttpClient()
            val baseUrl = "http://127.0.0.1:$freePort"
            val jsonMedia = "application/json; charset=utf-8".toMediaType()

            // 1. GET /api/v1/health (open discovery)
            client.newCall(Request.Builder().url("$baseUrl/api/v1/health").get().build()).execute().use { resp ->
                assertEquals(200, resp.code)
                val obj = JSONObject(resp.body!!.string())
                assertEquals("ok", obj.getString("status"))
                assertEquals("default-desk-ready", obj.getJSONObject("scene").getString("id"))
            }

            // 2. POST /api/v1/tiles/focus-main/data without Bearer token -> 401
            val payload = """{"code":"AGT-01","title":"Tablet Live Push","progress":72,"alert":"warning"}"""
            client.newCall(
                Request.Builder()
                    .url("$baseUrl/api/v1/tiles/focus-main/data")
                    .post(payload.toRequestBody(jsonMedia))
                    .build()
            ).execute().use { resp ->
                assertEquals(401, resp.code)
            }

            // 3. POST /api/v1/tiles/focus-main/data with valid Bearer token -> 200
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

            // 4. POST /api/v1/tiles/event-bus/events with valid Bearer token -> 200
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

    @Test
    fun sceneRepositoryPersistsMultipleNamedScenesAndSettingsLocally() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val repo = SceneRepository(context)
        val sceneA = DefaultScenes.createFirstLaunchDefaultScene()
        val sceneB = sceneA.copy(id = "tablet-night", name = "平板夜间模式")
        val customSettings = FeatureSettings(
            themeId = "eink",
            lanPushPort = 9090,
            oledPixelShift = true,
            landscapeLock = true
        )

        repo.save(
            PersistedWorkspace(
                scenes = listOf(sceneA, sceneB),
                activeSceneId = "tablet-night",
                settings = customSettings
            )
        )

        val reloaded = repo.load()
        assertEquals(2, reloaded.scenes.size)
        assertEquals("tablet-night", reloaded.activeSceneId)
        assertEquals("eink", reloaded.settings.themeId)
        assertEquals(9090, reloaded.settings.lanPushPort)
        assertTrue(reloaded.settings.oledPixelShift)
        assertTrue(reloaded.settings.landscapeLock)
    }

    @Test
    fun tabletMediaComponentMonitorAndMediaTileWorkspace() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val monitor = MediaComponentMonitor(context)
        val snapshot = monitor.collectSnapshot(forceRescanCodecs = true)
        assertTrue(snapshot.musicVolumePercent in 0..100)
        val json = snapshot.toJson()
        assertTrue(json.has("audio"))
        assertTrue(json.has("codecs"))
        assertTrue(json.has("displayMedia"))

        composeRule.waitForIdle()

        // Swap focus-main slot to media_info tile via Widget Manager
        composeRule.onNodeWithTag("sys_manager_trigger").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("thumb_slot_focus-main").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("catalog_tile_media_info").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("manager_close_button").performClick()
        composeRule.waitForIdle()

        // Verify media compact tile renders and expands into 4-tab diagnostics workspace
        composeRule.onNodeWithTag("media_compact_body", useUnmergedTree = true).assertExists()
        composeRule.onNodeWithTag("tile_focus-main").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("expanded_tile_overlay").assertIsDisplayed()
        composeRule.onNodeWithTag("media_subtab_1").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("media_subtab_3").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("expanded_close_button").performClick()
        composeRule.waitForIdle()
    }

    @Test
    fun tabletCrossPlatformNowPlayingTileAndPresetJourney() {
        composeRule.waitForIdle()

        // Open Manager -> Scenes tab -> 1-click load Cross-Platform Media Desk preset
        composeRule.onNodeWithTag("sys_manager_trigger").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("manager_tab_scenes").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("apply_media_preset_btn").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("manager_close_button").performClick()
        composeRule.waitForIdle()

        // Verify NowPlayingCompactTile is active in focus-main
        composeRule.onNodeWithTag("now_playing_compact_body", useUnmergedTree = true).assertExists()

        // Tap focus-main -> opens NowPlayingExpandedWorkspace with Android / Linux MPRIS / Windows SMTC tabs
        composeRule.onNodeWithTag("tile_focus-main").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("expanded_tile_overlay").assertIsDisplayed()
        composeRule.onNodeWithTag("np_platform_tab_1").performClick() // Linux MPRIS
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("np_platform_tab_2").performClick() // Windows SMTC
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("expanded_close_button").performClick()
        composeRule.waitForIdle()
    }
}
