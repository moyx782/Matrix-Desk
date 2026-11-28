package com.example.data

import com.example.core.AlertLevel
import com.example.core.DeviceTelemetry
import com.example.core.FeatureModuleRegistry
import com.example.core.LanServerStatus
import com.example.core.MediaComponentTelemetry
import com.example.core.MediaTransportCommand
import com.example.core.NowPlayingHubState
import com.example.core.NowPlayingSession
import com.example.core.SceneConfig
import com.example.core.TileRegistry
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.URLDecoder
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

/**
 * Lightweight embedded LAN HTTP/1.1 Server for real-time tile data pushing, cross-platform
 * Now Playing media sync (Android / Linux MPRIS / Windows SMTC), media hardware inspection,
 * developer docs discovery, and scene hot-reload.
 */
class LanPushHttpServer(
    private val scope: CoroutineScope,
    private val getTelemetry: () -> DeviceTelemetry,
    private val getActiveScene: () -> SceneConfig,
    private val onTileDataPushed: (tileId: String, body: JSONObject, mode: String, alert: AlertLevel?) -> Unit,
    private val onTileEventsPushed: (tileId: String, events: List<JSONObject>) -> Unit,
    private val onSceneHotReload: (SceneConfig) -> Unit,
    private val onStatusChanged: (LanServerStatus) -> Unit,
    private val getMediaTelemetry: () -> MediaComponentTelemetry = { MediaComponentTelemetry() },
    private val getNowPlayingState: () -> NowPlayingHubState = { NowPlayingHubState() },
    private val onRemoteNowPlayingPushed: (NowPlayingSession) -> Unit = {},
    private val onMediaCommandRequested: (sessionKey: String?, command: MediaTransportCommand) -> Boolean = { _, _ -> false }
) {
    private var serverSocket: ServerSocket? = null
    private var acceptJob: Job? = null
    private val requestCounter = AtomicInteger(0)
    private val pendingRemoteCommands = ConcurrentHashMap<String, MediaTransportCommand>()

    fun enqueueRemoteCommand(sessionKey: String, command: MediaTransportCommand) {
        pendingRemoteCommands[sessionKey] = command
        val platformPrefix = sessionKey.substringBefore(':')
        if (platformPrefix.isNotBlank()) {
            pendingRemoteCommands["platform:$platformPrefix"] = command
        }
    }

    private fun pollPendingCommand(sessionKey: String, platformWire: String): MediaTransportCommand? {
        return pendingRemoteCommands.remove(sessionKey)
            ?: pendingRemoteCommands.remove("platform:$platformWire")
    }

    @Volatile
    private var currentPort: Int = 8765

    @Volatile
    private var authEnabled: Boolean = true

    @Volatile
    private var expectedToken: String = ""

    fun updateAuth(enabled: Boolean, token: String) {
        authEnabled = enabled
        expectedToken = token
    }

    fun start(port: Int, authEnabled: Boolean, token: String) {
        stop()
        this.currentPort = port
        this.authEnabled = authEnabled
        this.expectedToken = token

        acceptJob = scope.launch(Dispatchers.IO) {
            try {
                val socket = ServerSocket().apply {
                    reuseAddress = true
                    bind(InetSocketAddress("0.0.0.0", port))
                }
                serverSocket = socket
                onStatusChanged(
                    LanServerStatus(
                        running = true,
                        port = port,
                        requestCount = requestCounter.get(),
                        lastEventSummary = "LISTENING :$port",
                        errorMessage = null
                    )
                )

                while (isActive && !socket.isClosed) {
                    val client = try {
                        socket.accept()
                    } catch (_: Exception) {
                        break
                    }
                    launch(Dispatchers.IO) {
                        handleClient(client)
                    }
                }
            } catch (e: Exception) {
                onStatusChanged(
                    LanServerStatus(
                        running = false,
                        port = port,
                        requestCount = requestCounter.get(),
                        lastEventSummary = "BIND FAILED",
                        errorMessage = e.message ?: "Unable to bind port $port"
                    )
                )
            }
        }
    }

    fun stop() {
        acceptJob?.cancel()
        acceptJob = null
        try {
            serverSocket?.close()
        } catch (_: Exception) {
        }
        serverSocket = null
        onStatusChanged(
            LanServerStatus(
                running = false,
                port = currentPort,
                requestCount = requestCounter.get(),
                lastEventSummary = "STOPPED",
                errorMessage = null
            )
        )
    }

    private fun handleClient(client: Socket) {
        client.use { sock ->
            sock.soTimeout = 6000
            val input = BufferedInputStream(sock.getInputStream())
            val output = sock.getOutputStream()

            val request = parseHttpRequest(input) ?: return
            if (request.method == "OPTIONS") {
                writeResponse(output, 204, "No Content", "")
                return
            }

            val pathOnly = request.path.substringBefore('?')
            val count = requestCounter.incrementAndGet()

            // Health, Media Component Diagnostics, and Self-Describing Developer Docs are readable on LAN
            if (request.method == "GET" && pathOnly == "/api/v1/health") {
                val t = getTelemetry()
                val m = getMediaTelemetry()
                val np = getNowPlayingState()
                val scene = getActiveScene()
                val health = JSONObject().apply {
                    put("status", "ok")
                    put("service", "matrix-desk-lan-push")
                    put("device", JSONObject().apply {
                        put("model", t.model)
                        put("os", t.osVersion)
                        put("resolution", t.resolutionDpr)
                        put("battery", t.batteryText)
                        put("lanIp", t.lanIp)
                        put("uptime", t.uptimeSummary)
                    })
                    put("media", m.toSummaryJson())
                    put("nowPlaying", np.toSummaryJson())
                    put("server", JSONObject().apply {
                        put("port", currentPort)
                        put("authRequired", authEnabled)
                        put("requests", count)
                        put("docsEndpoint", "/api/v1/docs")
                        put("mediaEndpoint", "/api/v1/media")
                        put("nowPlayingEndpoint", "/api/v1/media/now-playing")
                        put("linuxBridgeScript", "/bridge/linux-mpris.sh")
                        put("windowsBridgeScript", "/bridge/windows-smtc.ps1")
                    })
                    put("scene", JSONObject().apply {
                        put("id", scene.id)
                        put("name", scene.name)
                        put("cols", scene.cols)
                        put("rows", scene.rows)
                        put("slotIds", JSONArray(scene.slots.map { it.id }))
                    })
                }
                writeResponse(output, 200, "OK", health.toString())
                publishActivity("GET /api/v1/health (200)")
                return
            }

            if (request.method == "GET" && pathOnly == "/api/v1/media") {
                val mediaJson = getMediaTelemetry().toJson().toString(2)
                writeResponse(output, 200, "OK", mediaJson)
                publishActivity("GET /api/v1/media (200)")
                return
            }

            if (request.method == "GET" && pathOnly == "/api/v1/media/now-playing") {
                val npJson = getNowPlayingState().toJson().toString(2)
                writeResponse(output, 200, "OK", npJson)
                publishActivity("GET /api/v1/media/now-playing (200)")
                return
            }

            if (request.method == "GET" && pathOnly == "/bridge/linux-mpris.sh") {
                val t = getTelemetry()
                val script = CrossPlatformMediaScripts.buildLinuxMprisScript("http://${t.lanIp}:$currentPort")
                writeResponse(output, 200, "OK", script, contentType = "text/plain; charset=utf-8")
                publishActivity("GET /bridge/linux-mpris.sh (200)")
                return
            }

            if (request.method == "GET" && pathOnly == "/bridge/windows-smtc.ps1") {
                val t = getTelemetry()
                val script = CrossPlatformMediaScripts.buildWindowsSmtcScript("http://${t.lanIp}:$currentPort")
                writeResponse(output, 200, "OK", script, contentType = "text/plain; charset=utf-8")
                publishActivity("GET /bridge/windows-smtc.ps1 (200)")
                return
            }

            if (request.method == "GET" && pathOnly == "/api/v1/docs") {
                val t = getTelemetry()
                val baseUrl = "http://${t.lanIp}:$currentPort"
                val docs = JSONObject().apply {
                    put("project", "Matrix Desk Host APK")
                    put("localGuideFile", "/DEVELOPER_GUIDE.md (exported in project root ZIP / GitHub)")
                    put("endpoints", JSONArray().apply {
                        put(JSONObject().put("method", "GET").put("path", "/api/v1/health").put("desc", "Device, media summary, nowPlaying summary & active scene status"))
                        put(JSONObject().put("method", "GET").put("path", "/api/v1/media/now-playing").put("desc", "Unified currently playing track state across Android, Linux (MPRIS) & Windows (SMTC)"))
                        put(JSONObject().put("method", "POST").put("path", "/api/v1/media/now-playing").put("desc", "Push Linux/Windows/external Now Playing track state & receive queued reverse transport command"))
                        put(JSONObject().put("method", "POST").put("path", "/api/v1/media/now-playing/command").put("desc", "Dispatch play_pause / next / previous to Android or remote Linux/Windows session"))
                        put(JSONObject().put("method", "GET").put("path", "/bridge/linux-mpris.sh").put("desc", "Ready-to-run Linux MPRIS2 Now-Playing shell bridge script"))
                        put(JSONObject().put("method", "GET").put("path", "/bridge/windows-smtc.ps1").put("desc", "Ready-to-run Windows 10/11 WinRT SMTC PowerShell Now-Playing bridge script"))
                        put(JSONObject().put("method", "GET").put("path", "/api/v1/media").put("desc", "Full Android AudioManager, AudioDeviceInfo, HDR & MediaCodec inventory"))
                        put(JSONObject().put("method", "GET").put("path", "/api/v1/docs").put("desc", "Live developer API & registered plugin schema reference"))
                        put(JSONObject().put("method", "GET").put("path", "/api/v1/scene").put("desc", "Export active scene JSON (requires Bearer token if auth enabled)"))
                        put(JSONObject().put("method", "PUT").put("path", "/api/v1/scene").put("desc", "Hot-reload entire N x M matrix layout JSON"))
                        put(JSONObject().put("method", "POST").put("path", "/api/v1/tiles/{tileId}/data").put("desc", "Push or merge real-time JSON payload & alert state to a slot"))
                        put(JSONObject().put("method", "POST").put("path", "/api/v1/tiles/{tileId}/events").put("desc", "Append real-time log/event entries to an event_stream slot"))
                    })
                    put("registeredTiles", JSONArray().apply {
                        TileRegistry.all().forEach { plugin ->
                            put(JSONObject().apply {
                                put("type", plugin.type)
                                put("name", plugin.name)
                                put("category", plugin.category)
                                put("needsExternalSource", plugin.needsSource)
                                put("samplePayload", plugin.samplePayloadJson)
                            })
                        }
                    })
                    put("registeredFeatures", JSONArray(FeatureModuleRegistry.all().map { it.id }))
                    put("officialAndroidDocs", JSONObject().apply {
                        put("jetpackCompose", "https://developer.android.com/develop/ui/compose")
                        put("tabletAndLargeScreens", "https://developer.android.com/develop/ui/views/layout/large-screens")
                        put("mediaAndCodecs", "https://developer.android.com/media")
                        put("kotlinApiReference", "https://developer.android.com/reference/kotlin/packages")
                        put("baseUrl", baseUrl)
                    })
                }
                writeResponse(output, 200, "OK", docs.toString(2))
                publishActivity("GET /api/v1/docs (200)")
                return
            }

            // Enforce Bearer token auth on mutating or scene endpoints when enabled
            if (authEnabled && expectedToken.isNotBlank()) {
                val authHeader = request.headers["authorization"].orEmpty().trim()
                val provided = if (authHeader.startsWith("Bearer ", ignoreCase = true)) {
                    authHeader.substring(7).trim()
                } else {
                    ""
                }
                val valid = MessageDigest.isEqual(
                    provided.toByteArray(Charsets.UTF_8),
                    expectedToken.toByteArray(Charsets.UTF_8)
                )
                if (!valid) {
                    writeResponse(
                        output,
                        401,
                        "Unauthorized",
                        JSONObject().put("error", "Missing or invalid Bearer token").toString()
                    )
                    publishActivity("${request.method} $pathOnly (401 UNAUTH)")
                    return
                }
            }

            when {
                request.method == "POST" && pathOnly == "/api/v1/media/now-playing" -> {
                    try {
                        val json = JSONObject(request.body.ifBlank { "{}" })
                        val session = NowPlayingSession.fromJson(json)
                        onRemoteNowPlayingPushed(session)
                        val pending = pollPendingCommand(session.sessionKey, session.platform.wire)
                        val resp = JSONObject().apply {
                            put("status", "ok")
                            put("sessionKey", session.sessionKey)
                            put("pendingCommand", pending?.wire ?: JSONObject.NULL)
                        }
                        writeResponse(output, 200, "OK", resp.toString())
                        publishActivity("MEDIA SYNC ${session.platform.wire.uppercase()} (200)")
                    } catch (e: Exception) {
                        writeResponse(
                            output,
                            400,
                            "Bad Request",
                            JSONObject().put("error", "Invalid NowPlaying JSON: ${e.message}").toString()
                        )
                    }
                }

                request.method == "POST" && pathOnly == "/api/v1/media/now-playing/command" -> {
                    try {
                        val json = JSONObject(request.body.ifBlank { "{}" })
                        val cmd = MediaTransportCommand.fromWire(json.optString("command", "play_pause"))
                        if (cmd == null) {
                            writeResponse(output, 400, "Bad Request", """{"error":"Unsupported command"}""")
                            return
                        }
                        val targetKey = json.optString("sessionKey", "").trim().takeIf { it.isNotBlank() }
                        val dispatched = onMediaCommandRequested(targetKey, cmd)
                        writeResponse(
                            output,
                            200,
                            "OK",
                            JSONObject().put("status", "dispatched").put("handled", dispatched).put("command", cmd.wire).toString()
                        )
                        publishActivity("MEDIA CMD ${cmd.wire.uppercase()}")
                    } catch (e: Exception) {
                        writeResponse(output, 400, "Bad Request", JSONObject().put("error", e.message).toString())
                    }
                }

                request.method == "GET" && pathOnly == "/api/v1/scene" -> {
                    val sceneJson = getActiveScene().toPrettyJsonString()
                    writeResponse(output, 200, "OK", sceneJson)
                    publishActivity("GET /api/v1/scene (200)")
                }

                request.method == "PUT" && pathOnly == "/api/v1/scene" -> {
                    try {
                        val parsed = SceneConfig.fromJson(JSONObject(request.body))
                        if (parsed.slots.isEmpty()) {
                            writeResponse(output, 400, "Bad Request", """{"error":"Scene must contain at least 1 slot"}""")
                            return
                        }
                        onSceneHotReload(parsed)
                        writeResponse(
                            output,
                            200,
                            "OK",
                            JSONObject().put("status", "reloaded").put("sceneId", parsed.id).toString()
                        )
                        publishActivity("PUT /api/v1/scene -> ${parsed.id}")
                    } catch (e: Exception) {
                        writeResponse(
                            output,
                            400,
                            "Bad Request",
                            JSONObject().put("error", "Invalid scene JSON: ${e.message}").toString()
                        )
                    }
                }

                request.method == "POST" && pathOnly.startsWith("/api/v1/tiles/") && pathOnly.endsWith("/data") -> {
                    val rawId = pathOnly.removePrefix("/api/v1/tiles/").removeSuffix("/data")
                    val tileId = URLDecoder.decode(rawId, "UTF-8")
                    try {
                        val json = JSONObject(request.body.ifBlank { "{}" })
                        val mode = json.optString("mode", "replace").lowercase()
                        val alert = if (json.has("alert")) AlertLevel.fromWire(json.optString("alert")) else null
                        val payloadObj = json.optJSONObject("data") ?: json
                        onTileDataPushed(tileId, payloadObj, mode, alert)
                        writeResponse(
                            output,
                            200,
                            "OK",
                            JSONObject().put("status", "updated").put("tileId", tileId).toString()
                        )
                        publishActivity("PUSH $tileId (200)")
                    } catch (e: Exception) {
                        writeResponse(
                            output,
                            400,
                            "Bad Request",
                            JSONObject().put("error", "Invalid JSON payload: ${e.message}").toString()
                        )
                    }
                }

                request.method == "POST" && pathOnly.startsWith("/api/v1/tiles/") && pathOnly.endsWith("/events") -> {
                    val rawId = pathOnly.removePrefix("/api/v1/tiles/").removeSuffix("/events")
                    val tileId = URLDecoder.decode(rawId, "UTF-8")
                    try {
                        val trimmed = request.body.trim()
                        val nowTs = SimpleDateFormat("HH:mm:ss", Locale.US).format(Date())
                        val eventList = mutableListOf<JSONObject>()
                        if (trimmed.startsWith("[")) {
                            val arr = JSONArray(trimmed)
                            for (i in 0 until arr.length()) {
                                arr.optJSONObject(i)?.let { ev ->
                                    if (!ev.has("ts")) ev.put("ts", nowTs)
                                    eventList.add(ev)
                                }
                            }
                        } else {
                            val obj = JSONObject(trimmed.ifBlank { "{}" })
                            val arr = obj.optJSONArray("events")
                            if (arr != null) {
                                for (i in 0 until arr.length()) {
                                    arr.optJSONObject(i)?.let { ev ->
                                        if (!ev.has("ts")) ev.put("ts", nowTs)
                                        eventList.add(ev)
                                    }
                                }
                            } else {
                                if (!obj.has("ts")) obj.put("ts", nowTs)
                                eventList.add(obj)
                            }
                        }
                        onTileEventsPushed(tileId, eventList)
                        writeResponse(
                            output,
                            200,
                            "OK",
                            JSONObject().put("status", "appended").put("count", eventList.size).toString()
                        )
                        publishActivity("EVENTS $tileId (+${eventList.size})")
                    } catch (e: Exception) {
                        writeResponse(
                            output,
                            400,
                            "Bad Request",
                            JSONObject().put("error", "Invalid events JSON: ${e.message}").toString()
                        )
                    }
                }

                else -> {
                    writeResponse(
                        output,
                        404,
                        "Not Found",
                        JSONObject().put("error", "Endpoint not found: $pathOnly").toString()
                    )
                }
            }
        }
    }

    private fun publishActivity(summary: String) {
        onStatusChanged(
            LanServerStatus(
                running = serverSocket?.isClosed == false,
                port = currentPort,
                requestCount = requestCounter.get(),
                lastEventSummary = summary,
                errorMessage = null
            )
        )
    }

    private data class ParsedRequest(
        val method: String,
        val path: String,
        val headers: Map<String, String>,
        val body: String
    )

    private fun parseHttpRequest(input: BufferedInputStream): ParsedRequest? {
        val headerBytes = ByteArrayOutputStream()
        var prev1 = 0
        var prev2 = 0
        var prev3 = 0
        var total = 0
        while (total < 32_768) {
            val b = input.read()
            if (b == -1) return null
            headerBytes.write(b)
            total++
            if (prev3 == '\r'.code && prev2 == '\n'.code && prev1 == '\r'.code && b == '\n'.code) {
                break
            }
            prev3 = prev2
            prev2 = prev1
            prev1 = b
        }
        val headerText = headerBytes.toString(Charsets.UTF_8.name())
        val lines = headerText.split("\r\n").filter { it.isNotEmpty() }
        if (lines.isEmpty()) return null

        val parts = lines.first().split(" ")
        if (parts.size < 2) return null
        val method = parts[0].uppercase(Locale.US)
        val path = parts[1]

        val headers = mutableMapOf<String, String>()
        for (i in 1 until lines.size) {
            val colon = lines[i].indexOf(':')
            if (colon > 0) {
                val k = lines[i].substring(0, colon).trim().lowercase(Locale.US)
                val v = lines[i].substring(colon + 1).trim()
                headers[k] = v
            }
        }

        val contentLength = (headers["content-length"]?.toIntOrNull() ?: 0).coerceIn(0, 1_048_576)
        val body = if (contentLength > 0) {
            val buf = ByteArray(contentLength)
            var readSoFar = 0
            while (readSoFar < contentLength) {
                val n = input.read(buf, readSoFar, contentLength - readSoFar)
                if (n <= 0) break
                readSoFar += n
            }
            String(buf, 0, readSoFar, Charsets.UTF_8)
        } else {
            ""
        }

        return ParsedRequest(method, path, headers, body)
    }

    private fun writeResponse(
        output: OutputStream,
        statusCode: Int,
        statusText: String,
        body: String,
        contentType: String = "application/json; charset=utf-8"
    ) {
        val bodyBytes = body.toByteArray(Charsets.UTF_8)
        val header = buildString {
            append("HTTP/1.1 $statusCode $statusText\r\n")
            append("Content-Type: $contentType\r\n")
            append("Content-Length: ${bodyBytes.size}\r\n")
            append("Access-Control-Allow-Origin: *\r\n")
            append("Access-Control-Allow-Methods: GET, POST, PUT, OPTIONS\r\n")
            append("Access-Control-Allow-Headers: Content-Type, Authorization\r\n")
            append("Connection: close\r\n\r\n")
        }
        output.write(header.toByteArray(Charsets.UTF_8))
        if (bodyBytes.isNotEmpty()) output.write(bodyBytes)
        output.flush()
    }
}
