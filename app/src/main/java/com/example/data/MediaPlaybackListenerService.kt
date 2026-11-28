package com.example.data

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.media.AudioManager
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Build
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.util.Base64
import android.view.KeyEvent
import com.example.core.MediaOsPlatform
import com.example.core.MediaTransportCommand
import com.example.core.NowPlayingSession
import com.example.core.PlaybackStatus
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.ByteArrayOutputStream

/**
 * Android system NotificationListenerService dedicated strictly to observing active
 * [MediaSessionManager] playback controllers (Title, Artist, Album, Progress, TransportControls).
 * Does not inspect or store personal notification text.
 */
class MediaPlaybackListenerService : NotificationListenerService() {

    private var sessionManager: MediaSessionManager? = null
    private val activeListener = MediaSessionManager.OnActiveSessionsChangedListener { controllers ->
        AndroidMediaSessionBridge.bindControllers(applicationContext, controllers.orEmpty())
    }

    override fun onListenerConnected() {
        super.onListenerConnected()
        registerSessionObserver()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        // Refresh media sessions when media players update their transport notification
        if (sbn != null) {
            AndroidMediaSessionBridge.refreshFromSystem(applicationContext)
        }
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?) {
        if (sbn != null) {
            AndroidMediaSessionBridge.refreshFromSystem(applicationContext)
        }
    }

    override fun onListenerDisconnected() {
        unregisterSessionObserver()
        AndroidMediaSessionBridge.clearControllers()
        super.onListenerDisconnected()
    }

    override fun onDestroy() {
        unregisterSessionObserver()
        super.onDestroy()
    }

    private fun registerSessionObserver() {
        try {
            val mgr = getSystemService(Context.MEDIA_SESSION_SERVICE) as? MediaSessionManager ?: return
            val comp = ComponentName(this, MediaPlaybackListenerService::class.java)
            sessionManager = mgr
            mgr.removeOnActiveSessionsChangedListener(activeListener)
            mgr.addOnActiveSessionsChangedListener(activeListener, comp)
            val initial = mgr.getActiveSessions(comp)
            AndroidMediaSessionBridge.bindControllers(applicationContext, initial)
        } catch (_: SecurityException) {
            AndroidMediaSessionBridge.clearControllers()
        } catch (_: Exception) {
        }
    }

    private fun unregisterSessionObserver() {
        try {
            sessionManager?.removeOnActiveSessionsChangedListener(activeListener)
        } catch (_: Exception) {
        }
        sessionManager = null
    }
}

/**
 * Process-wide bridge managing active Android [MediaController] instances, live metadata callbacks,
 * permission checks, and hardware media key fallback.
 */
object AndroidMediaSessionBridge {

    private val _localSessions = MutableStateFlow<List<NowPlayingSession>>(emptyList())
    val localSessions: StateFlow<List<NowPlayingSession>> = _localSessions.asStateFlow()

    private val controllerMap = LinkedHashMap<String, Pair<MediaController, MediaController.Callback>>()
    private val artworkCache = LinkedHashMap<String, Pair<String, String?>>() // key -> (title|album, base64)
    private val appLabelCache = HashMap<String, String>()

    fun isNotificationListenerEnabled(context: Context): Boolean {
        return try {
            val enabled = Settings.Secure.getString(
                context.contentResolver,
                "enabled_notification_listeners"
            ).orEmpty()
            val pkg = context.packageName
            enabled.split(':').any { entry ->
                entry.startsWith("$pkg/") || entry.contains(MediaPlaybackListenerService::class.java.name)
            }
        } catch (_: Exception) {
            false
        }
    }

    fun openNotificationListenerSettings(context: Context) {
        try {
            val intent = Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        } catch (_: Exception) {
            try {
                val fallback = Intent(Settings.ACTION_SETTINGS).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(fallback)
            } catch (_: Exception) {
            }
        }
    }

    @Synchronized
    fun refreshFromSystem(context: Context) {
        if (!isNotificationListenerEnabled(context)) {
            clearControllers()
            return
        }
        try {
            val mgr = context.getSystemService(Context.MEDIA_SESSION_SERVICE) as? MediaSessionManager ?: return
            val comp = ComponentName(context, MediaPlaybackListenerService::class.java)
            val controllers = mgr.getActiveSessions(comp)
            bindControllers(context.applicationContext, controllers)
        } catch (_: Exception) {
        }
    }

    @Synchronized
    fun bindControllers(context: Context, controllers: List<MediaController>) {
        val currentTokens = controllerMap.values.map { it.first.sessionToken }
        val incomingTokens = controllers.map { it.sessionToken }
        if (currentTokens == incomingTokens) {
            // Controllers unchanged: skip callback churn and just refresh snapshot if needed
            publishCurrentSnapshot(context)
            return
        }

        // Unregister old callbacks only when active session list actually changed
        controllerMap.values.forEach { (ctrl, cb) ->
            try {
                ctrl.unregisterCallback(cb)
            } catch (_: Exception) {
            }
        }
        controllerMap.clear()

        controllers.forEachIndexed { idx, ctrl ->
            val sessionKey = "android:${ctrl.packageName}:$idx"
            val callback = object : MediaController.Callback() {
                override fun onPlaybackStateChanged(state: PlaybackState?) {
                    publishCurrentSnapshot(context)
                }

                override fun onMetadataChanged(metadata: MediaMetadata?) {
                    publishCurrentSnapshot(context)
                }

                override fun onSessionDestroyed() {
                    refreshFromSystem(context)
                }
            }
            try {
                ctrl.registerCallback(callback)
            } catch (_: Exception) {
            }
            controllerMap[sessionKey] = ctrl to callback
        }
        publishCurrentSnapshot(context)
    }

    @Synchronized
    fun clearControllers() {
        controllerMap.values.forEach { (ctrl, cb) ->
            try {
                ctrl.unregisterCallback(cb)
            } catch (_: Exception) {
            }
        }
        controllerMap.clear()
        _localSessions.value = emptyList()
    }

    @Synchronized
    private fun publishCurrentSnapshot(context: Context) {
        val now = System.currentTimeMillis()
        val hostLabel = Build.MODEL?.takeIf { it.isNotBlank() } ?: "Android Tablet"
        val pm = context.packageManager

        val list = controllerMap.entries.mapNotNull { (key, pair) ->
            val ctrl = pair.first
            val meta = ctrl.metadata
            val pb = ctrl.playbackState

            val title = meta?.getString(MediaMetadata.METADATA_KEY_TITLE)
                ?: meta?.getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE)
                ?: ""
            val artist = meta?.getString(MediaMetadata.METADATA_KEY_ARTIST)
                ?: meta?.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST)
                ?: meta?.getString(MediaMetadata.METADATA_KEY_AUTHOR)
                ?: meta?.getString(MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE)
                ?: ""
            val album = meta?.getString(MediaMetadata.METADATA_KEY_ALBUM)
                ?: meta?.getString(MediaMetadata.METADATA_KEY_DISPLAY_DESCRIPTION)
                ?: ""
            val duration = (meta?.getLong(MediaMetadata.METADATA_KEY_DURATION) ?: 0L).coerceAtLeast(0L)

            val status = mapPlaybackState(pb?.state)
            if (title.isBlank() && status != PlaybackStatus.PLAYING) {
                return@mapNotNull null
            }

            val appName = appLabelCache.getOrPut(ctrl.packageName) {
                try {
                    val appInfo = pm.getApplicationInfo(ctrl.packageName, 0)
                    pm.getApplicationLabel(appInfo).toString().ifBlank { ctrl.packageName }
                } catch (_: Exception) {
                    ctrl.packageName.substringAfterLast('.')
                }
            }

            val pos = (pb?.position ?: 0L).coerceAtLeast(0L)
            val speed = (pb?.playbackSpeed ?: 1.0f).let { if (it <= 0f && status == PlaybackStatus.PLAYING) 1.0f else it }
            val artBase64 = extractThumbnailBase64(key, "$title|$album", meta)

            NowPlayingSession(
                sessionKey = key,
                platform = MediaOsPlatform.ANDROID,
                hostName = hostLabel,
                playerApp = appName,
                title = title.ifBlank { "正在播放 ($appName)" },
                artist = artist,
                album = album,
                status = status,
                positionMs = pos,
                durationMs = duration,
                playbackSpeed = speed,
                artworkBase64 = artBase64,
                updatedAtMillis = now
            )
        }.sortedWith(
            compareByDescending<NowPlayingSession> { it.status == PlaybackStatus.PLAYING }
                .thenByDescending { it.updatedAtMillis }
        )

        _localSessions.value = list
    }

    @Synchronized
    fun dispatchLocalCommand(context: Context, sessionKey: String?, command: MediaTransportCommand): Boolean {
        val targetController = if (sessionKey != null) {
            controllerMap[sessionKey]?.first
        } else {
            controllerMap.values.firstOrNull {
                mapPlaybackState(it.first.playbackState?.state) == PlaybackStatus.PLAYING
            }?.first ?: controllerMap.values.firstOrNull()?.first
        }

        if (targetController != null) {
            try {
                val tc = targetController.transportControls
                val currentStatus = mapPlaybackState(targetController.playbackState?.state)
                when (command) {
                    MediaTransportCommand.PLAY_PAUSE -> {
                        if (currentStatus == PlaybackStatus.PLAYING) tc.pause() else tc.play()
                    }
                    MediaTransportCommand.PLAY -> tc.play()
                    MediaTransportCommand.PAUSE -> tc.pause()
                    MediaTransportCommand.NEXT -> tc.skipToNext()
                    MediaTransportCommand.PREVIOUS -> tc.skipToPrevious()
                }
                return true
            } catch (_: Exception) {
            }
        }

        // Fallback: dispatch system-wide media key event via AudioManager (works even without Notification Access!)
        return try {
            val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return false
            val keyCode = when (command) {
                MediaTransportCommand.PLAY_PAUSE -> KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE
                MediaTransportCommand.PLAY -> KeyEvent.KEYCODE_MEDIA_PLAY
                MediaTransportCommand.PAUSE -> KeyEvent.KEYCODE_MEDIA_PAUSE
                MediaTransportCommand.NEXT -> KeyEvent.KEYCODE_MEDIA_NEXT
                MediaTransportCommand.PREVIOUS -> KeyEvent.KEYCODE_MEDIA_PREVIOUS
            }
            am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, keyCode))
            am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, keyCode))
            true
        } catch (_: Exception) {
            false
        }
    }

    private fun mapPlaybackState(state: Int?): PlaybackStatus = when (state) {
        PlaybackState.STATE_PLAYING,
        PlaybackState.STATE_FAST_FORWARDING,
        PlaybackState.STATE_REWINDING,
        PlaybackState.STATE_BUFFERING -> PlaybackStatus.PLAYING
        PlaybackState.STATE_PAUSED -> PlaybackStatus.PAUSED
        PlaybackState.STATE_STOPPED,
        PlaybackState.STATE_ERROR -> PlaybackStatus.STOPPED
        else -> PlaybackStatus.IDLE
    }

    private fun extractThumbnailBase64(key: String, cacheSig: String, meta: MediaMetadata?): String? {
        if (meta == null) return null
        val cached = artworkCache[key]
        if (cached != null && cached.first == cacheSig) return cached.second

        val bmp: Bitmap? = try {
            meta.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART)
                ?: meta.getBitmap(MediaMetadata.METADATA_KEY_ART)
                ?: meta.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON)
        } catch (_: Exception) {
            null
        }

        val encoded = if (bmp != null && bmp.width > 0 && bmp.height > 0) {
            try {
                val targetSize = 72
                val scaled = Bitmap.createScaledBitmap(bmp, targetSize, targetSize, true)
                val out = ByteArrayOutputStream()
                scaled.compress(Bitmap.CompressFormat.JPEG, 78, out)
                Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
            } catch (_: Exception) {
                null
            }
        } else {
            null
        }
        if (artworkCache.size > 16) artworkCache.clear()
        artworkCache[key] = cacheSig to encoded
        return encoded
    }
}
