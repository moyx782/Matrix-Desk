package com.example.core

import androidx.compose.runtime.Immutable
import org.json.JSONArray
import org.json.JSONObject

@Immutable
data class AudioDeviceEndpoint(
    val id: Int,
    val productName: String,
    val typeLabel: String,
    val isOutput: Boolean,
    val channelsSummary: String,
    val sampleRatesSummary: String
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("productName", productName)
        put("type", typeLabel)
        put("direction", if (isOutput) "OUTPUT" else "INPUT")
        put("channels", channelsSummary)
        put("sampleRates", sampleRatesSummary)
    }
}

@Immutable
data class CodecComponentSummary(
    val name: String,
    val isEncoder: Boolean,
    val isHardwareAccelerated: Boolean,
    val isSoftwareOnly: Boolean,
    val mimeTypes: List<String>,
    val maxResolution: String
) {
    val isVideo: Boolean
        get() = mimeTypes.any { it.startsWith("video/", ignoreCase = true) }

    val isAudio: Boolean
        get() = mimeTypes.any { it.startsWith("audio/", ignoreCase = true) }

    fun toJson(): JSONObject = JSONObject().apply {
        put("name", name)
        put("role", if (isEncoder) "ENCODER" else "DECODER")
        put("hardwareAccelerated", isHardwareAccelerated)
        put("softwareOnly", isSoftwareOnly)
        put("mimeTypes", JSONArray(mimeTypes))
        if (maxResolution.isNotBlank()) {
            put("maxResolution", maxResolution)
        }
    }
}

@Immutable
data class MediaComponentTelemetry(
    val musicActive: Boolean = false,
    val audioMode: String = "NORMAL",
    val ringerMode: String = "NORMAL",
    val musicVolumePercent: Int = 0,
    val musicVolumeSteps: String = "0/0",
    val musicMuted: Boolean = false,
    val notificationVolumeSteps: String = "0/0",
    val alarmVolumeSteps: String = "0/0",
    val nativeSampleRateHz: String = "--",
    val framesPerBuffer: String = "--",
    val lowLatencyAudio: Boolean = false,
    val proAudio: Boolean = false,
    val midiSupported: Boolean = false,
    val primaryOutputLabel: String = "SPEAKER",
    val outputDevices: List<AudioDeviceEndpoint> = emptyList(),
    val inputDevices: List<AudioDeviceEndpoint> = emptyList(),
    val displayRefreshHz: String = "--",
    val hdrCapabilities: String = "SDR ONLY",
    val wideColorGamut: Boolean = false,
    val cameraSummary: String = "NONE",
    val cameraDetails: List<String> = emptyList(),
    val totalCodecs: Int = 0,
    val hardwareCodecs: Int = 0,
    val softwareCodecs: Int = 0,
    val videoHwFormats: String = "--",
    val codecs: List<CodecComponentSummary> = emptyList()
) {
    fun shortAudioSummary(): String {
        val state = if (musicActive) "PLAYING" else "IDLE"
        val muteTag = if (musicMuted) " (MUTE)" else ""
        return "$state · VOL $musicVolumePercent%$muteTag · $primaryOutputLabel"
    }

    fun shortCodecSummary(): String {
        return "${hardwareCodecs}HW/${totalCodecs} · $videoHwFormats"
    }

    fun toSummaryJson(): JSONObject = JSONObject().apply {
        put("musicActive", musicActive)
        put("musicVolumePercent", musicVolumePercent)
        put("primaryOutput", primaryOutputLabel)
        put("displayRefreshHz", displayRefreshHz)
        put("hdrCapabilities", hdrCapabilities)
        put("hardwareCodecs", hardwareCodecs)
        put("totalCodecs", totalCodecs)
        put("videoHwFormats", videoHwFormats)
        put("cameras", cameraSummary)
    }

    fun toJson(): JSONObject = JSONObject().apply {
        put("audio", JSONObject().apply {
            put("musicActive", musicActive)
            put("audioMode", audioMode)
            put("ringerMode", ringerMode)
            put("musicVolumePercent", musicVolumePercent)
            put("musicVolumeSteps", musicVolumeSteps)
            put("musicMuted", musicMuted)
            put("notificationVolumeSteps", notificationVolumeSteps)
            put("alarmVolumeSteps", alarmVolumeSteps)
            put("nativeSampleRateHz", nativeSampleRateHz)
            put("framesPerBuffer", framesPerBuffer)
            put("lowLatencyAudio", lowLatencyAudio)
            put("proAudio", proAudio)
            put("midiSupported", midiSupported)
            put("primaryOutput", primaryOutputLabel)
            put("outputs", JSONArray(outputDevices.map { it.toJson() }))
            put("inputs", JSONArray(inputDevices.map { it.toJson() }))
        })
        put("displayMedia", JSONObject().apply {
            put("refreshRateHz", displayRefreshHz)
            put("hdrCapabilities", hdrCapabilities)
            put("wideColorGamut", wideColorGamut)
        })
        put("cameras", JSONObject().apply {
            put("summary", cameraSummary)
            put("sensors", JSONArray(cameraDetails))
        })
        put("codecs", JSONObject().apply {
            put("total", totalCodecs)
            put("hardwareAccelerated", hardwareCodecs)
            put("softwareOnly", softwareCodecs)
            put("videoHardwareFormats", videoHwFormats)
            put("list", JSONArray(codecs.map { it.toJson() }))
        })
    }
}
