package com.example.data

import android.content.Context
import android.content.pm.PackageManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.hardware.display.DisplayManager
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.os.Build
import android.view.Display
import com.example.core.AudioDeviceEndpoint
import com.example.core.CodecComponentSummary
import com.example.core.MediaComponentTelemetry
import java.util.Locale

/**
 * Collects real Android media subsystem components without requiring any invasive runtime permissions:
 * - AudioManager: active playback state, stream volumes, native sample rate/buffer, AudioDeviceInfo outputs/inputs
 * - DisplayManager: refresh rate, HDR capabilities (Dolby Vision / HDR10 / HDR10+ / HLG), Wide Color Gamut
 * - MediaCodecList: hardware-accelerated vs software encoders/decoders and max video resolution
 * - CameraManager: static camera sensor inventory (front/back/external count & pixel array dimensions)
 */
class MediaComponentMonitor(private val context: Context) {

    private data class CachedStaticCapabilities(
        val codecs: List<CodecComponentSummary>,
        val totalCodecs: Int,
        val hwCodecs: Int,
        val swCodecs: Int,
        val videoHwFormats: String,
        val cameraSummary: String,
        val cameraDetails: List<String>,
        val lowLatencyAudio: Boolean,
        val proAudio: Boolean,
        val midiSupported: Boolean
    )

    @Volatile
    private var cachedStatic: CachedStaticCapabilities? = null

    fun collectSnapshot(forceRescanCodecs: Boolean = false): MediaComponentTelemetry {
        val staticCaps = if (forceRescanCodecs || cachedStatic == null) {
            scanStaticCapabilities().also { cachedStatic = it }
        } else {
            cachedStatic!!
        }

        val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        val musicActive = try {
            audioManager?.isMusicActive ?: false
        } catch (_: Exception) {
            false
        }

        val audioMode = when (audioManager?.mode) {
            AudioManager.MODE_RINGTONE -> "RINGTONE"
            AudioManager.MODE_IN_CALL -> "IN_CALL"
            AudioManager.MODE_IN_COMMUNICATION -> "IN_COMM"
            AudioManager.MODE_CALL_SCREENING -> "SCREENING"
            else -> "NORMAL"
        }

        val ringerMode = when (audioManager?.ringerMode) {
            AudioManager.RINGER_MODE_SILENT -> "SILENT"
            AudioManager.RINGER_MODE_VIBRATE -> "VIBRATE"
            else -> "NORMAL"
        }

        val (musicCur, musicMax, musicPct) = readStreamVolume(audioManager, AudioManager.STREAM_MUSIC)
        val (notifCur, notifMax, _) = readStreamVolume(audioManager, AudioManager.STREAM_NOTIFICATION)
        val (alarmCur, alarmMax, _) = readStreamVolume(audioManager, AudioManager.STREAM_ALARM)

        val musicMuted = try {
            audioManager?.isStreamMute(AudioManager.STREAM_MUSIC) ?: false
        } catch (_: Exception) {
            false
        }

        val sampleRate = audioManager?.getProperty(AudioManager.PROPERTY_OUTPUT_SAMPLE_RATE)
            ?.takeIf { it.isNotBlank() }?.let { "$it Hz" } ?: "--"
        val framesPerBuf = audioManager?.getProperty(AudioManager.PROPERTY_OUTPUT_FRAMES_PER_BUFFER)
            ?.takeIf { it.isNotBlank() }?.let { "$it fpb" } ?: "--"

        val outputs = readAudioDevices(audioManager, AudioManager.GET_DEVICES_OUTPUTS, isOutput = true)
        val inputs = readAudioDevices(audioManager, AudioManager.GET_DEVICES_INPUTS, isOutput = false)
        val primaryOutput = pickPrimaryOutputLabel(outputs)

        val (refreshHz, hdrCaps, wcg) = readDisplayMediaCapabilities()

        return MediaComponentTelemetry(
            musicActive = musicActive,
            audioMode = audioMode,
            ringerMode = ringerMode,
            musicVolumePercent = musicPct,
            musicVolumeSteps = "$musicCur/$musicMax",
            musicMuted = musicMuted,
            notificationVolumeSteps = "$notifCur/$notifMax",
            alarmVolumeSteps = "$alarmCur/$alarmMax",
            nativeSampleRateHz = sampleRate,
            framesPerBuffer = framesPerBuf,
            lowLatencyAudio = staticCaps.lowLatencyAudio,
            proAudio = staticCaps.proAudio,
            midiSupported = staticCaps.midiSupported,
            primaryOutputLabel = primaryOutput,
            outputDevices = outputs,
            inputDevices = inputs,
            displayRefreshHz = refreshHz,
            hdrCapabilities = hdrCaps,
            wideColorGamut = wcg,
            cameraSummary = staticCaps.cameraSummary,
            cameraDetails = staticCaps.cameraDetails,
            totalCodecs = staticCaps.totalCodecs,
            hardwareCodecs = staticCaps.hwCodecs,
            softwareCodecs = staticCaps.swCodecs,
            videoHwFormats = staticCaps.videoHwFormats,
            codecs = staticCaps.codecs
        )
    }

    private fun readStreamVolume(am: AudioManager?, streamType: Int): Triple<Int, Int, Int> {
        if (am == null) return Triple(0, 0, 0)
        return try {
            val cur = am.getStreamVolume(streamType).coerceAtLeast(0)
            val max = am.getStreamMaxVolume(streamType).coerceAtLeast(1)
            val pct = ((cur * 100f) / max).toInt().coerceIn(0, 100)
            Triple(cur, max, pct)
        } catch (_: Exception) {
            Triple(0, 0, 0)
        }
    }

    private fun readAudioDevices(
        am: AudioManager?,
        flag: Int,
        isOutput: Boolean
    ): List<AudioDeviceEndpoint> {
        if (am == null) return emptyList()
        return try {
            am.getDevices(flag)
                .filter { if (isOutput) it.isSink else it.isSource }
                .map { dev ->
                    val typeLabel = mapAudioDeviceType(dev.type)
                    val rawProduct = dev.productName?.toString()?.trim().orEmpty()
                    val cleanName = if (rawProduct.isBlank() || rawProduct.equals(Build.MODEL, ignoreCase = true)) {
                        typeLabel
                    } else {
                        rawProduct
                    }
                    val channels = dev.channelCounts.takeIf { it.isNotEmpty() }
                        ?.joinToString("/") { "${it}ch" } ?: "AUTO"
                    val rates = dev.sampleRates.takeIf { it.isNotEmpty() }
                        ?.sorted()
                        ?.let { list ->
                            if (list.size <= 2) list.joinToString("/") { "${it / 1000}k" }
                            else "${list.first() / 1000}k-${list.last() / 1000}kHz"
                        } ?: "ADAPTIVE"

                    AudioDeviceEndpoint(
                        id = dev.id,
                        productName = cleanName,
                        typeLabel = typeLabel,
                        isOutput = isOutput,
                        channelsSummary = channels,
                        sampleRatesSummary = rates
                    )
                }
                .distinctBy { "${it.typeLabel}|${it.productName}" }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun pickPrimaryOutputLabel(outputs: List<AudioDeviceEndpoint>): String {
        if (outputs.isEmpty()) return "SYSTEM DEFAULT"
        // Prioritize external media routes (Bluetooth, USB, Wired, HDMI) over built-in speaker
        val externalPriority = listOf("BT A2DP", "BLE AUDIO", "USB AUDIO", "USB HEADSET", "WIRED HEADSET", "WIRED HEADPHONES", "HDMI")
        for (prio in externalPriority) {
            val match = outputs.firstOrNull { it.typeLabel == prio }
            if (match != null) {
                return if (match.productName != match.typeLabel) {
                    "${match.typeLabel} (${match.productName})"
                } else {
                    match.typeLabel
                }
            }
        }
        return outputs.firstOrNull { it.typeLabel == "SPEAKER" }?.typeLabel ?: outputs.first().typeLabel
    }

    private fun mapAudioDeviceType(type: Int): String = when (type) {
        AudioDeviceInfo.TYPE_BUILTIN_SPEAKER -> "SPEAKER"
        AudioDeviceInfo.TYPE_BUILTIN_EARPIECE -> "EARPIECE"
        AudioDeviceInfo.TYPE_BUILTIN_MIC -> "BUILTIN MIC"
        AudioDeviceInfo.TYPE_WIRED_HEADSET -> "WIRED HEADSET"
        AudioDeviceInfo.TYPE_WIRED_HEADPHONES -> "WIRED HEADPHONES"
        AudioDeviceInfo.TYPE_BLUETOOTH_A2DP -> "BT A2DP"
        AudioDeviceInfo.TYPE_BLUETOOTH_SCO -> "BT SCO"
        AudioDeviceInfo.TYPE_HDMI -> "HDMI"
        AudioDeviceInfo.TYPE_HDMI_ARC -> "HDMI ARC"
        AudioDeviceInfo.TYPE_HDMI_EARC -> "HDMI eARC"
        AudioDeviceInfo.TYPE_USB_DEVICE -> "USB AUDIO"
        AudioDeviceInfo.TYPE_USB_HEADSET -> "USB HEADSET"
        AudioDeviceInfo.TYPE_USB_ACCESSORY -> "USB ACCESSORY"
        AudioDeviceInfo.TYPE_LINE_ANALOG -> "LINE ANALOG"
        AudioDeviceInfo.TYPE_LINE_DIGITAL -> "SPDIF"
        AudioDeviceInfo.TYPE_AUX_LINE -> "AUX"
        AudioDeviceInfo.TYPE_REMOTE_SUBMIX -> "REMOTE SUBMIX"
        AudioDeviceInfo.TYPE_BLE_HEADSET,
        AudioDeviceInfo.TYPE_BLE_SPEAKER,
        AudioDeviceInfo.TYPE_BLE_BROADCAST -> "BLE AUDIO"
        else -> "DEV#$type"
    }

    @Suppress("DEPRECATION")
    private fun readDisplayMediaCapabilities(): Triple<String, String, Boolean> {
        return try {
            val dm = context.getSystemService(Context.DISPLAY_SERVICE) as? DisplayManager
            val display = dm?.getDisplay(Display.DEFAULT_DISPLAY) ?: return Triple("--", "SDR ONLY", false)
            val hz = String.format(Locale.US, "%.0fHz", display.refreshRate)
            val wcg = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                display.isWideColorGamut
            } else {
                false
            }
            val hdrTypes = display.hdrCapabilities?.supportedHdrTypes ?: IntArray(0)
            val labels = hdrTypes.toList().mapNotNull { t ->
                when (t) {
                    Display.HdrCapabilities.HDR_TYPE_DOLBY_VISION -> "DV"
                    Display.HdrCapabilities.HDR_TYPE_HDR10 -> "HDR10"
                    Display.HdrCapabilities.HDR_TYPE_HLG -> "HLG"
                    Display.HdrCapabilities.HDR_TYPE_HDR10_PLUS -> "HDR10+"
                    else -> null
                }
            }.distinct()
            val hdrStr = if (labels.isEmpty()) "SDR ONLY" else labels.joinToString(" · ")
            Triple(hz, hdrStr, wcg)
        } catch (_: Exception) {
            Triple("--", "SDR ONLY", false)
        }
    }

    private fun scanStaticCapabilities(): CachedStaticCapabilities {
        val pm = context.packageManager
        val lowLatency = pm.hasSystemFeature(PackageManager.FEATURE_AUDIO_LOW_LATENCY)
        val proAudio = pm.hasSystemFeature(PackageManager.FEATURE_AUDIO_PRO)
        val midi = pm.hasSystemFeature(PackageManager.FEATURE_MIDI)

        val codecSummaries = mutableListOf<CodecComponentSummary>()
        var hwCount = 0
        var swCount = 0
        val hwVideoFormatSet = linkedSetOf<String>()

        try {
            val infos = MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos
            for (info in infos) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && info.isAlias) continue
                val isHw = isCodecHardwareAccelerated(info)
                val isSw = isCodecSoftwareOnly(info, isHw)
                if (isHw) hwCount++ else if (isSw) swCount++

                val types = info.supportedTypes.map { it.lowercase(Locale.US) }
                var maxRes = ""
                for (mime in info.supportedTypes) {
                    val lower = mime.lowercase(Locale.US)
                    if (!info.isEncoder && isHw) {
                        when {
                            lower.contains("avc") -> hwVideoFormatSet.add("AVC")
                            lower.contains("hevc") -> hwVideoFormatSet.add("HEVC")
                            lower.contains("av01") || lower.contains("av1") -> hwVideoFormatSet.add("AV1")
                            lower.contains("vp9") || lower.contains("x-vnd.on2.vp9") -> hwVideoFormatSet.add("VP9")
                            lower.contains("dolby-vision") -> hwVideoFormatSet.add("DV")
                        }
                    }
                    if (maxRes.isBlank() && lower.startsWith("video/")) {
                        maxRes = readMaxVideoResolution(info, mime)
                    }
                }

                codecSummaries.add(
                    CodecComponentSummary(
                        name = info.name,
                        isEncoder = info.isEncoder,
                        isHardwareAccelerated = isHw,
                        isSoftwareOnly = isSw,
                        mimeTypes = types,
                        maxResolution = maxRes
                    )
                )
            }
        } catch (_: Exception) {
            // Safe fallback on restricted JVM test sandboxes
        }

        val sortedCodecs = codecSummaries.sortedWith(
            compareByDescending<CodecComponentSummary> { it.isHardwareAccelerated }
                .thenBy { it.isEncoder }
                .thenBy { it.name }
        )

        val videoHwStr = if (hwVideoFormatSet.isEmpty()) {
            if (codecSummaries.isEmpty()) "NONE" else "SW DECODERS"
        } else {
            hwVideoFormatSet.joinToString(" · ")
        }

        val (camSummary, camDetails) = scanCameras()

        return CachedStaticCapabilities(
            codecs = sortedCodecs,
            totalCodecs = sortedCodecs.size,
            hwCodecs = hwCount,
            swCodecs = swCount,
            videoHwFormats = videoHwStr,
            cameraSummary = camSummary,
            cameraDetails = camDetails,
            lowLatencyAudio = lowLatency,
            proAudio = proAudio,
            midiSupported = midi
        )
    }

    private fun isCodecHardwareAccelerated(info: MediaCodecInfo): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            info.isHardwareAccelerated
        } else {
            val n = info.name.lowercase(Locale.US)
            !n.startsWith("omx.google.") && !n.startsWith("c2.android.") && !n.contains(".sw.")
        }
    }

    private fun isCodecSoftwareOnly(info: MediaCodecInfo, isHw: Boolean): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            info.isSoftwareOnly
        } else {
            !isHw
        }
    }

    private fun readMaxVideoResolution(info: MediaCodecInfo, mime: String): String {
        return try {
            val vCaps = info.getCapabilitiesForType(mime)?.videoCapabilities ?: return ""
            val maxW = vCaps.supportedWidths.upper
            val maxH = vCaps.supportedHeights.upper
            if (maxW > 0 && maxH > 0) "${maxW}×${maxH}" else ""
        } catch (_: Exception) {
            ""
        }
    }

    private fun scanCameras(): Pair<String, List<String>> {
        return try {
            val cm = context.getSystemService(Context.CAMERA_SERVICE) as? CameraManager
                ?: return "NONE" to emptyList()
            val ids = cm.cameraIdList
            if (ids.isEmpty()) return "0 LENSES" to emptyList()

            var front = 0
            var back = 0
            var ext = 0
            val details = mutableListOf<String>()
            for (id in ids) {
                val chars = cm.getCameraCharacteristics(id)
                val facing = when (chars.get(CameraCharacteristics.LENS_FACING)) {
                    CameraCharacteristics.LENS_FACING_FRONT -> {
                        front++; "FRONT"
                    }
                    CameraCharacteristics.LENS_FACING_BACK -> {
                        back++; "BACK"
                    }
                    else -> {
                        ext++; "EXTERNAL"
                    }
                }
                val pixelSize = chars.get(CameraCharacteristics.SENSOR_INFO_PIXEL_ARRAY_SIZE)
                val resText = if (pixelSize != null) "${pixelSize.width}×${pixelSize.height}" else "SENSOR"
                details.add("CAM#$id · $facing · $resText")
            }
            val parts = mutableListOf<String>()
            if (back > 0) parts.add("${back}B")
            if (front > 0) parts.add("${front}F")
            if (ext > 0) parts.add("${ext}EXT")
            "${ids.size} LENSES (${parts.joinToString("/")})" to details
        } catch (_: Exception) {
            "UNAVAILABLE" to emptyList()
        }
    }
}
