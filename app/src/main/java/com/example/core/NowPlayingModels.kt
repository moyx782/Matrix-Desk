package com.example.core

import androidx.compose.runtime.Immutable
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

enum class MediaOsPlatform(val wire: String, val badge: String) {
    ANDROID("android", "ANDROID"),
    LINUX("linux", "LINUX · MPRIS"),
    WINDOWS("windows", "WINDOWS · SMTC"),
    OTHER("other", "REMOTE");

    companion object {
        fun fromWire(raw: String?): MediaOsPlatform = when (raw?.trim()?.lowercase(Locale.US)) {
            "android" -> ANDROID
            "linux", "mpris", "ubuntu", "arch", "debian", "fedora" -> LINUX
            "windows", "win", "win11", "win10", "smtc" -> WINDOWS
            else -> OTHER
        }
    }
}

enum class PlaybackStatus(val wire: String, val label: String) {
    PLAYING("playing", "PLAYING"),
    PAUSED("paused", "PAUSED"),
    STOPPED("stopped", "STOPPED"),
    IDLE("idle", "IDLE");

    companion object {
        fun fromWire(raw: String?): PlaybackStatus = when (raw?.trim()?.lowercase(Locale.US)) {
            "playing", "play", "4" -> PLAYING
            "paused", "pause", "3" -> PAUSED
            "stopped", "stop", "1", "2" -> STOPPED
            else -> IDLE
        }
    }
}

enum class MediaTransportCommand(val wire: String, val label: String) {
    PLAY_PAUSE("play_pause", "PLAY/PAUSE"),
    PLAY("play", "PLAY"),
    PAUSE("pause", "PAUSE"),
    NEXT("next", "NEXT"),
    PREVIOUS("previous", "PREV");

    companion object {
        fun fromWire(raw: String?): MediaTransportCommand? = when (raw?.trim()?.lowercase(Locale.US)) {
            "play_pause", "toggle", "playpause" -> PLAY_PAUSE
            "play" -> PLAY
            "pause" -> PAUSE
            "next", "skip_next" -> NEXT
            "previous", "prev", "skip_previous" -> PREVIOUS
            else -> null
        }
    }
}

@Immutable
data class NowPlayingSession(
    val sessionKey: String,
    val platform: MediaOsPlatform,
    val hostName: String,
    val playerApp: String,
    val title: String,
    val artist: String = "",
    val album: String = "",
    val status: PlaybackStatus = PlaybackStatus.IDLE,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val playbackSpeed: Float = 1.0f,
    val volumePercent: Int? = null,
    val artworkBase64: String? = null,
    val controlWebhookUrl: String = "",
    val updatedAtMillis: Long = System.currentTimeMillis()
) {
    fun livePositionMs(nowMillis: Long): Long {
        val base = positionMs.coerceAtLeast(0L)
        val interpolated = if (status == PlaybackStatus.PLAYING && nowMillis > updatedAtMillis) {
            val delta = ((nowMillis - updatedAtMillis) * playbackSpeed.coerceAtLeast(0f)).toLong()
            base + delta
        } else {
            base
        }
        return if (durationMs > 0L) interpolated.coerceIn(0L, durationMs) else interpolated
    }

    fun progressFraction(nowMillis: Long): Float {
        if (durationMs <= 0L) return if (status == PlaybackStatus.PLAYING) 1f else 0f
        return (livePositionMs(nowMillis).toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
    }

    fun subtitleLine(): String {
        val parts = listOf(artist.trim(), album.trim()).filter { it.isNotBlank() }
        return if (parts.isEmpty()) "${hostName.ifBlank { platform.badge }} · $playerApp" else parts.joinToString(" — ")
    }

    fun sourceBadgeLine(): String {
        val hostPart = hostName.trim().takeIf { it.isNotBlank() } ?: platform.badge
        val appPart = playerApp.trim().takeIf { it.isNotBlank() } ?: "PLAYER"
        return "$hostPart · $appPart"
    }

    fun toJson(nowMillis: Long = System.currentTimeMillis()): JSONObject = JSONObject().apply {
        put("sessionKey", sessionKey)
        put("platform", platform.wire)
        put("platformBadge", platform.badge)
        put("host", hostName)
        put("player", playerApp)
        put("title", title)
        put("artist", artist)
        put("album", album)
        put("status", status.wire)
        put("positionMs", livePositionMs(nowMillis))
        put("durationMs", durationMs)
        put("playbackSpeed", playbackSpeed.toDouble())
        if (volumePercent != null) put("volumePercent", volumePercent)
        put("hasArtwork", !artworkBase64.isNullOrBlank())
        if (controlWebhookUrl.isNotBlank()) put("controlUrl", controlWebhookUrl)
        put("updatedAtMillis", updatedAtMillis)
    }

    companion object {
        fun formatDurationMmSs(ms: Long): String {
            if (ms <= 0L) return "00:00"
            val totalSeconds = (ms / 1000L).coerceAtLeast(0L)
            val hours = totalSeconds / 3600L
            val minutes = (totalSeconds % 3600L) / 60L
            val seconds = totalSeconds % 60L
            return if (hours > 0L) {
                String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
            } else {
                String.format(Locale.US, "%02d:%02d", minutes, seconds)
            }
        }

        fun fromJson(obj: JSONObject, receivedAtMillis: Long = System.currentTimeMillis()): NowPlayingSession {
            val platform = MediaOsPlatform.fromWire(obj.optString("platform", "other"))
            val host = obj.optString("host", obj.optString("hostname", platform.badge)).trim().ifBlank { platform.badge }
            val player = obj.optString("player", obj.optString("app", "Media Player")).trim().ifBlank { "Media Player" }
            val explicitKey = obj.optString("sessionKey", "").trim()
            val sessionKey = explicitKey.ifBlank { "${platform.wire}:$host:$player" }
            val status = PlaybackStatus.fromWire(obj.optString("status", "idle"))
            val posMs = when {
                obj.has("positionMs") -> obj.optLong("positionMs", 0L)
                obj.has("positionSec") -> (obj.optDouble("positionSec", 0.0) * 1000.0).toLong()
                else -> 0L
            }.coerceAtLeast(0L)
            val durMs = when {
                obj.has("durationMs") -> obj.optLong("durationMs", 0L)
                obj.has("durationSec") -> (obj.optDouble("durationSec", 0.0) * 1000.0).toLong()
                else -> 0L
            }.coerceAtLeast(0L)
            val vol = if (obj.has("volumePercent") && !obj.isNull("volumePercent")) {
                obj.optInt("volumePercent", 0).coerceIn(0, 100)
            } else {
                null
            }
            return NowPlayingSession(
                sessionKey = sessionKey,
                platform = platform,
                hostName = host,
                playerApp = player,
                title = obj.optString("title", "").trim(),
                artist = obj.optString("artist", "").trim(),
                album = obj.optString("album", "").trim(),
                status = status,
                positionMs = posMs,
                durationMs = durMs,
                playbackSpeed = obj.optDouble("playbackSpeed", 1.0).toFloat().coerceIn(0f, 4f),
                volumePercent = vol,
                artworkBase64 = obj.optString("artworkBase64", "").trim().takeIf { it.isNotBlank() },
                controlWebhookUrl = obj.optString("controlUrl", obj.optString("webhookUrl", "")).trim(),
                updatedAtMillis = receivedAtMillis
            )
        }
    }
}

@Immutable
data class NowPlayingHubState(
    val androidNotificationAccessGranted: Boolean = false,
    val androidMusicActiveFallback: Boolean = false,
    val sessions: List<NowPlayingSession> = emptyList(),
    val pinnedSessionKey: String? = null
) {
    val activeSession: NowPlayingSession?
        get() {
            val nonEmpty = sessions.filter { it.title.isNotBlank() && it.status != PlaybackStatus.STOPPED && it.status != PlaybackStatus.IDLE }
            if (pinnedSessionKey != null) {
                sessions.find { it.sessionKey == pinnedSessionKey }?.let { return it }
            }
            return nonEmpty.firstOrNull { it.status == PlaybackStatus.PLAYING }
                ?: nonEmpty.firstOrNull()
        }

    fun toSummaryJson(nowMillis: Long = System.currentTimeMillis()): JSONObject = JSONObject().apply {
        put("androidSessionPermissionGranted", androidNotificationAccessGranted)
        put("sessionCount", sessions.size)
        val active = activeSession
        put("active", active?.toJson(nowMillis) ?: JSONObject.NULL)
    }

    fun toJson(nowMillis: Long = System.currentTimeMillis()): JSONObject = JSONObject().apply {
        put("androidNotificationAccessGranted", androidNotificationAccessGranted)
        put("androidMusicActiveFallback", androidMusicActiveFallback)
        put("pinnedSessionKey", pinnedSessionKey ?: JSONObject.NULL)
        put("activeSession", activeSession?.toJson(nowMillis) ?: JSONObject.NULL)
        put("sessions", JSONArray(sessions.map { it.toJson(nowMillis) }))
    }
}
