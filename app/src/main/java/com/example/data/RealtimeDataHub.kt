package com.example.data

import com.example.core.AlertLevel
import com.example.core.DataSourceBinding
import com.example.core.DataSourceType
import com.example.core.TileSlotConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/**
 * Unified Real-Time Data Hub supporting WebSocket, SSE, HTTP Polling,
 * Remote Scene Fetching, and Tile Webhook Action Dispatch.
 */
class RealtimeDataHub(
    private val scope: CoroutineScope,
    private val onPayloadReceived: (
        slotId: String,
        payload: JSONObject,
        alert: AlertLevel?,
        statusLabel: String,
        rttMs: Long?
    ) -> Unit
) {
    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(0, TimeUnit.MILLISECONDS) // Allow long-lived SSE / WS streams
        .pingInterval(20, TimeUnit.SECONDS)
        .build()

    private val shortClient = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(12, TimeUnit.SECONDS)
        .build()

    private val activeJobs = ConcurrentHashMap<String, Job>()
    private val activeSockets = ConcurrentHashMap<String, WebSocket>()
    private val activeBindings = ConcurrentHashMap<String, DataSourceBinding>()

    fun syncSubscriptions(slots: List<TileSlotConfig>) {
        val wantedIds = slots.map { it.id }.toSet()

        // Cancel removed slots
        activeJobs.keys.filter { it !in wantedIds }.forEach { cancelSlot(it) }

        // Start or restart modified slots
        for (slot in slots) {
            val binding = slot.source
            val previous = activeBindings[slot.id]
            if (previous == binding && activeJobs.containsKey(slot.id)) continue

            cancelSlot(slot.id)
            activeBindings[slot.id] = binding

            val url = binding.endpoint.trim()
            if (url.isBlank()) continue

            when (binding.type) {
                DataSourceType.WEBSOCKET -> {
                    if (url.startsWith("ws://") || url.startsWith("wss://")) {
                        startWebSocket(slot.id, binding)
                    }
                }
                DataSourceType.SSE -> {
                    if (url.startsWith("http://") || url.startsWith("https://")) {
                        startSse(slot.id, binding)
                    }
                }
                DataSourceType.HTTP_POLL -> {
                    if (url.startsWith("http://") || url.startsWith("https://")) {
                        startHttpPolling(slot.id, binding)
                    }
                }
                DataSourceType.LOCAL, DataSourceType.LAN_PUSH -> Unit
            }
        }
    }

    fun cancelAll() {
        activeJobs.keys.toList().forEach { cancelSlot(it) }
    }

    private fun cancelSlot(slotId: String) {
        activeJobs.remove(slotId)?.cancel()
        activeSockets.remove(slotId)?.close(1000, "Resync")
        activeBindings.remove(slotId)
    }

    private fun startWebSocket(slotId: String, binding: DataSourceBinding) {
        val job = scope.launch(Dispatchers.IO) {
            var backoffMs = 2000L
            while (isActive) {
                val connectedAt = System.currentTimeMillis()
                val reqBuilder = Request.Builder().url(binding.endpoint.trim())
                if (binding.authHeader.isNotBlank()) {
                    reqBuilder.header("Authorization", binding.authHeader.trim())
                }

                var closed = false
                val ws = httpClient.newWebSocket(reqBuilder.build(), object : WebSocketListener() {
                    override fun onOpen(webSocket: WebSocket, response: Response) {
                        backoffMs = 2000L
                    }

                    override fun onMessage(webSocket: WebSocket, text: String) {
                        val rtt = (System.currentTimeMillis() - connectedAt).coerceAtMost(999L)
                        parseAndEmit(slotId, text, binding.jsonPath, "WS LIVE", rtt)
                    }

                    override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                        closed = true
                    }

                    override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                        closed = true
                    }
                })
                activeSockets[slotId] = ws

                while (isActive && !closed) {
                    delay(1000L)
                }
                activeSockets.remove(slotId)
                if (isActive) {
                    delay(backoffMs)
                    backoffMs = (backoffMs * 2).coerceAtMost(30_000L)
                }
            }
        }
        activeJobs[slotId] = job
    }

    private fun startSse(slotId: String, binding: DataSourceBinding) {
        val job = scope.launch(Dispatchers.IO) {
            var backoffMs = 2000L
            while (isActive) {
                try {
                    val reqBuilder = Request.Builder()
                        .url(binding.endpoint.trim())
                        .header("Accept", "text/event-stream")
                    if (binding.authHeader.isNotBlank()) {
                        reqBuilder.header("Authorization", binding.authHeader.trim())
                    }
                    httpClient.newCall(reqBuilder.build()).execute().use { response ->
                        if (response.isSuccessful) {
                            backoffMs = 2000L
                            val reader = BufferedReader(InputStreamReader(response.body!!.byteStream()))
                            val dataBuffer = StringBuilder()
                            while (isActive) {
                                val line = reader.readLine() ?: break
                                if (line.startsWith("data:")) {
                                    dataBuffer.append(line.removePrefix("data:").trim())
                                } else if (line.isBlank() && dataBuffer.isNotEmpty()) {
                                    parseAndEmit(slotId, dataBuffer.toString(), binding.jsonPath, "SSE LIVE", null)
                                    dataBuffer.setLength(0)
                                }
                            }
                        }
                    }
                } catch (_: Exception) {
                    // Retry with exponential backoff
                }
                if (isActive) {
                    delay(backoffMs)
                    backoffMs = (backoffMs * 2).coerceAtMost(30_000L)
                }
            }
        }
        activeJobs[slotId] = job
    }

    private fun startHttpPolling(slotId: String, binding: DataSourceBinding) {
        val intervalMs = (binding.pollIntervalSec.coerceIn(2, 3600)) * 1000L
        val job = scope.launch(Dispatchers.IO) {
            while (isActive) {
                try {
                    val t0 = System.currentTimeMillis()
                    val reqBuilder = Request.Builder().url(binding.endpoint.trim()).get()
                    if (binding.authHeader.isNotBlank()) {
                        reqBuilder.header("Authorization", binding.authHeader.trim())
                    }
                    shortClient.newCall(reqBuilder.build()).execute().use { response ->
                        val rtt = System.currentTimeMillis() - t0
                        val bodyStr = response.body?.string().orEmpty()
                        if (response.isSuccessful && bodyStr.isNotBlank()) {
                            parseAndEmit(slotId, bodyStr, binding.jsonPath, "POLL ${rtt}ms", rtt)
                        }
                    }
                } catch (_: Exception) {
                    // Keep polling on next tick
                }
                delay(intervalMs)
            }
        }
        activeJobs[slotId] = job
    }

    private fun parseAndEmit(
        slotId: String,
        rawText: String,
        jsonPath: String,
        statusLabel: String,
        rttMs: Long?
    ) {
        try {
            val root = JSONObject(rawText.trim())
            val extracted = extractJsonPath(root, jsonPath) ?: root
            val alert = if (root.has("alert")) AlertLevel.fromWire(root.optString("alert")) else null
            val targetId = root.optString("tileId").ifBlank { slotId }
            onPayloadReceived(targetId, extracted, alert, statusLabel, rttMs)
        } catch (_: Exception) {
            // Ignore non-JSON heartbeat frames
        }
    }

    private fun extractJsonPath(root: JSONObject, path: String): JSONObject? {
        val trimmed = path.trim()
        if (trimmed.isBlank()) return root
        var current: Any? = root
        for (segment in trimmed.split('.')) {
            if (current is JSONObject && current.has(segment)) {
                current = current.opt(segment)
            } else {
                return null
            }
        }
        return when (current) {
            is JSONObject -> current
            null -> null
            else -> JSONObject().put("value", current.toString())
        }
    }

    suspend fun fetchRemoteSceneJson(url: String): Result<String> = withContext(Dispatchers.IO) {
        try {
            val req = Request.Builder().url(url.trim()).get().build()
            shortClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    return@withContext Result.failure(IllegalStateException("HTTP ${resp.code}"))
                }
                val body = resp.body?.string().orEmpty()
                if (body.isBlank()) {
                    return@withContext Result.failure(IllegalStateException("Empty response body"))
                }
                Result.success(body)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun dispatchWebhookAction(
        webhookUrl: String,
        slotId: String,
        action: String,
        payload: JSONObject = JSONObject()
    ): Result<String> = withContext(Dispatchers.IO) {
        try {
            val bodyJson = JSONObject().apply {
                put("slotId", slotId)
                put("action", action)
                put("timestamp", System.currentTimeMillis())
                put("payload", payload)
            }
            val reqBody = bodyJson.toString().toRequestBody("application/json; charset=utf-8".toMediaType())
            val req = Request.Builder().url(webhookUrl.trim()).post(reqBody).build()
            shortClient.newCall(req).execute().use { resp ->
                if (resp.isSuccessful) {
                    Result.success("HTTP ${resp.code}")
                } else {
                    Result.failure(IllegalStateException("HTTP ${resp.code}"))
                }
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}
