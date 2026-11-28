package com.example.data

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.BatteryManager
import android.os.Build
import android.os.SystemClock
import com.example.core.DeviceTelemetry
import java.net.Inet4Address
import java.net.NetworkInterface
import java.util.Locale
import java.util.TimeZone

/**
 * Collects real live Android hardware, battery, network, display, and LAN IP telemetry.
 */
class DeviceTelemetryMonitor(private val context: Context) {

    private val cachedModel: String by lazy {
        val manufacturer = Build.MANUFACTURER.orEmpty().replaceFirstChar { it.uppercase() }
        val modelName = Build.MODEL.orEmpty()
        val combined = if (modelName.startsWith(manufacturer, ignoreCase = true)) {
            modelName
        } else {
            "$manufacturer $modelName".trim()
        }
        combined.ifBlank { "Android" }
    }

    private val cachedOsVersion: String = "Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})"
    private val cachedCpuCores: Int = Runtime.getRuntime().availableProcessors()

    @Volatile
    private var cachedLanIp: String = "127.0.0.1"

    @Volatile
    private var lastIpScanMs: Long = 0L

    @Volatile
    private var lastNetStatus: String = ""

    fun collectSnapshot(forceIpRescan: Boolean = false): DeviceTelemetry {
        val dm = context.resources.displayMetrics
        val dpr = String.format(Locale.US, "%.2f", dm.density)
        val resolution = "${dm.widthPixels}×${dm.heightPixels} · DPR $dpr"

        val batteryIntent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = batteryIntent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = batteryIntent?.getIntExtra(BatteryManager.EXTRA_SCALE, 100)?.coerceAtLeast(1) ?: 100
        val pct = if (level >= 0) (level * 100) / scale else -1
        val status = batteryIntent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val isCharging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
            status == BatteryManager.BATTERY_STATUS_FULL
        val statusLabel = when (status) {
            BatteryManager.BATTERY_STATUS_CHARGING -> "CHARGING"
            BatteryManager.BATTERY_STATUS_FULL -> "FULL"
            BatteryManager.BATTERY_STATUS_DISCHARGING -> "BATTERY"
            else -> "POWER"
        }
        val batteryText = if (pct >= 0) "$pct% · $statusLabel" else "AC / N/A"

        val (netStatus, netOnline) = readNetworkStatus()
        val nowMs = SystemClock.elapsedRealtime()
        val lanIp = if (forceIpRescan || lastIpScanMs == 0L || netStatus != lastNetStatus || (nowMs - lastIpScanMs) >= 60_000L) {
            lastNetStatus = netStatus
            lastIpScanMs = nowMs
            (findLanIpv4Address() ?: "127.0.0.1").also { cachedLanIp = it }
        } else {
            cachedLanIp
        }

        val activityManager = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val memInfo = ActivityManager.MemoryInfo()
        activityManager?.getMemoryInfo(memInfo)
        val availMb = memInfo.availMem / (1024L * 1024L)
        val totalMb = memInfo.totalMem / (1024L * 1024L)
        val memSummary = if (totalMb > 0) "${availMb}MB FREE / ${totalMb}MB" else "--"

        val uptimeSec = nowMs / 1000L
        val hours = uptimeSec / 3600L
        val mins = (uptimeSec % 3600L) / 60L
        val uptimeStr = "${hours}h ${String.format(Locale.US, "%02d", mins)}m"

        return DeviceTelemetry(
            model = cachedModel,
            osVersion = cachedOsVersion,
            resolutionDpr = resolution,
            batteryText = batteryText,
            batteryCharging = isCharging,
            batteryLevel = pct,
            networkStatus = netStatus,
            networkOnline = netOnline,
            lanIp = lanIp,
            cpuCores = cachedCpuCores,
            memorySummary = memSummary,
            uptimeSummary = uptimeStr,
            timezone = TimeZone.getDefault().id
        )
    }

    private fun readNetworkStatus(): Pair<String, Boolean> {
        return try {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
                ?: return "UNKNOWN" to false
            val active = cm.activeNetwork ?: return "OFFLINE" to false
            val caps = cm.getNetworkCapabilities(active) ?: return "OFFLINE" to false
            when {
                caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "ETHERNET · ONLINE" to true
                caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "WIFI · ONLINE" to true
                caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "CELLULAR · ONLINE" to true
                else -> "ONLINE" to true
            }
        } catch (_: Exception) {
            "UNKNOWN" to false
        }
    }

    private fun findLanIpv4Address(): String? {
        return try {
            val interfaces = NetworkInterface.getNetworkInterfaces() ?: return null
            var fallback: String? = null
            while (interfaces.hasMoreElements()) {
                val iface = interfaces.nextElement()
                if (!iface.isUp || iface.isLoopback) continue
                val addrs = iface.inetAddresses
                while (addrs.hasMoreElements()) {
                    val addr = addrs.nextElement()
                    if (addr is Inet4Address && !addr.isLoopbackAddress) {
                        val host = addr.hostAddress ?: continue
                        if (host.startsWith("192.168.") || host.startsWith("10.") || host.startsWith("172.")) {
                            return host
                        }
                        if (fallback == null) fallback = host
                    }
                }
            }
            fallback
        } catch (_: Exception) {
            null
        }
    }
}
