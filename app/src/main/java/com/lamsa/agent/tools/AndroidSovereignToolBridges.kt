package com.lamsa.agent.tools

import android.Manifest
import android.app.NotificationManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.location.LocationManager
import android.media.AudioManager
import android.net.Uri
import android.net.wifi.WifiManager
import android.os.BatteryManager
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.provider.Settings
import com.lamsa.agent.control.RikkaShizukuExecutor
import com.lamsa.agent.control.ShizukuBackend
import com.lamsa.agent.phone.NotificationStore
import kotlinx.coroutines.runBlocking
import com.lamsa.agent.core.ToolModule
import com.lamsa.agent.files.RestrictedPathAccessResolver
import com.lamsa.agent.policy.CapabilityAccessGate
import com.lamsa.agent.policy.ToolCapability
import okhttp3.OkHttpClient
import java.io.File

/**
 * Real Android system bridges wiring all first-party sovereign tools directly to Android services
 * and [CapabilityAccessGate] (Zero-Placebo + Deny-by-Default).
 */
object AndroidSovereignToolBridges {

    fun buildAllSovereignModules(
        context: Context,
        workspaceDir: File,
        downloadsDir: File,
        http: OkHttpClient,
        capabilityGate: CapabilityAccessGate,
    ): List<ToolModule> = listOf(
        // 1. LAN HTTP / Router
        LanHttpTool(
            baseClient = http,
            enabledProvider = { capabilityGate.isEnabled(ToolCapability.LAN_HTTP) },
        ),
        // 2. Wi-Fi Scanner
        WifiScannerTool(
            source = AndroidWifiScannerSource(context.applicationContext),
            enabledProvider = { capabilityGate.isEnabled(ToolCapability.WIFI_SCANNER) },
        ),
        // 3. File Workbench (ZIP / Regex / SHA-256 duplicates)
        FileWorkbenchToolModule(
            workspaceRoot = workspaceDir,
            gate = capabilityGate,
        ),
        // 4. Notification Brain
        NotificationBrainTool(
            source = AndroidNotificationBrainSource(context.applicationContext),
            enabledProvider = { capabilityGate.isEnabled(ToolCapability.NOTIFICATION_BRAIN) },
        ),
        // 5. Clipboard Memory
        ClipboardMemoryTool(
            port = AndroidClipboardPort(context.applicationContext),
            enabledProvider = { capabilityGate.isEnabled(ToolCapability.CLIPBOARD_MEMORY) },
            historyOptInProvider = { capabilityGate.isEnabled(ToolCapability.CLIPBOARD_MEMORY) },
        ),
        // 6. Direct Intent
        DirectIntentTool(
            launcher = AndroidDirectIntentLauncher(context.applicationContext),
            enabledProvider = { capabilityGate.isEnabled(ToolCapability.DIRECT_INTENT) },
        ),
        // 7. Device & Live Context
        DeviceAndContextTool(
            bridge = AndroidDeviceControlBridge(context.applicationContext),
            enabledProvider = { capabilityGate.isEnabled(ToolCapability.DEVICE_CONTEXT) },
        ),
        // 8. Routine Engine
        RoutineEngineTool(
            enabledProvider = { capabilityGate.isEnabled(ToolCapability.ROUTINE_ENGINE) },
        ),
        // 9. Open-Meteo Weather (no API key, explicit lat/lon)
        OpenMeteoWeatherTool(
            gate = capabilityGate,
        ),
        // 10. Optional Shizuku Power Tool
        ShizukuPowerTool(
            backend = ShizukuBackend(
                executor = RikkaShizukuExecutor(),
                enabledProvider = { capabilityGate.isEnabled(ToolCapability.SHIZUKU_POWER) },
            ),
        ),
        // Extended sovereign modules: Media Download, Universal Documents, Restricted Path Escalation, Videos, Coding Power Tools
        MediaDownloadTool(
            outputDirProvider = { downloadsDir },
            appContext = context.applicationContext,
            gateProvider = { capabilityGate },
            http = http,
        ),
        DocumentFormatTool(
            workspaceRoot = workspaceDir,
            gate = capabilityGate,
        ),
        RestrictedPathAccessResolver(
            gateProvider = { capabilityGate },
        ),
        VideosTool(
            context = context.applicationContext,
            http = http,
        ),
        CodingPowerTools(
            workspaceRoot = workspaceDir,
            http = http,
        ),
    )

    private class AndroidWifiScannerSource(private val context: Context) : WifiScannerSource {
        @Suppress("DEPRECATION")
        override fun currentConnection(): WifiConnectionSnapshot? = runCatching {
            val wm = context.getSystemService(Context.WIFI_SERVICE) as? WifiManager ?: return null
            val info = wm.connectionInfo ?: return null
            val dhcp = wm.dhcpInfo
            val gw = dhcp?.gateway?.takeIf { it != 0 }?.let { ip ->
                "${ip and 0xff}.${ip shr 8 and 0xff}.${ip shr 16 and 0xff}.${ip shr 24 and 0xff}"
            }
            WifiConnectionSnapshot(
                ssid = info.ssid?.trim('"').orEmpty().ifBlank { "<unknown>" },
                gatewayIp = gw,
                rssiDbm = info.rssi,
                linkSpeedMbps = info.linkSpeed,
                frequencyMhz = info.frequency,
            )
        }.getOrNull()

        override fun diagnosticStatus(): String? {
            if (context.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
                return "Android requires Location permission to reveal the connected SSID and Wi-Fi scan results. Grant it in Lamsa > Settings > Phone permissions."
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                val location = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
                if (location?.isLocationEnabled == false) {
                    return "Android may hide SSID and scan results while Location services are turned off."
                }
            }
            return "Using Android's latest cached scan results; the OS may throttle refresh requests."
        }

        @Suppress("DEPRECATION", "MissingPermission")
        override fun scanResults(): List<WifiScanEntry> = runCatching {
            val wm = context.getSystemService(Context.WIFI_SERVICE) as? WifiManager ?: return emptyList()
            wm.scanResults.orEmpty().map { r ->
                WifiScanEntry(
                    ssid = r.SSID.orEmpty().ifBlank { "<hidden>" },
                    bssid = r.BSSID.orEmpty(),
                    frequencyMhz = r.frequency,
                    levelDbm = r.level,
                )
            }
        }.getOrDefault(emptyList())
    }

    private class AndroidClipboardPort(private val context: Context) : ClipboardPort {
        override fun read(): String? = runCatching {
            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return null
            val clip = cm.primaryClip ?: return null
            if (clip.itemCount == 0) return null
            clip.getItemAt(0).coerceToText(context)?.toString()
        }.getOrNull()

        override fun write(text: String) {
            runCatching {
                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
                cm.setPrimaryClip(ClipData.newPlainText("Lamsa", text))
            }
        }
    }

    private class AndroidDirectIntentLauncher(private val context: Context) : DirectIntentLauncher {
        override fun launch(request: DirectIntentRequest): Result<String> = runCatching {
            val intent = if (!request.packageName.isNullOrBlank() && request.action == Intent.ACTION_MAIN) {
                context.packageManager.getLaunchIntentForPackage(request.packageName)
                    ?: throw IllegalStateException("App not installed: ${request.packageName}")
            } else {
                Intent(request.action).apply {
                    request.dataUri?.takeIf { it.isNotBlank() }?.let { data = Uri.parse(it) }
                    request.packageName?.takeIf { it.isNotBlank() }?.let { setPackage(it) }
                    request.extras.forEach { (k, v) -> putExtra(k, v) }
                }
            }
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
            "Launched intent ${request.action}"
        }
    }

    private class AndroidDeviceControlBridge(private val context: Context) : DeviceControlBridge {
        override fun snapshot(): DeviceContextSnapshot {
            val bm = context.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager
            val battery = bm?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)?.coerceIn(0, 100) ?: -1
            val charging = bm?.isCharging == true
            val stat = runCatching { StatFs(Environment.getDataDirectory().path) }.getOrNull()
            val freeMb = stat?.let { (it.availableBytes / (1024L * 1024L)) } ?: -1L
            val totalMb = stat?.let { (it.totalBytes / (1024L * 1024L)) } ?: -1L
            val rawBrightness = runCatching {
                Settings.System.getInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS)
            }.getOrDefault(128)
            val brightnessPct = ((rawBrightness / 255.0) * 100.0).toInt().coerceIn(0, 100)
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            val dnd = nm?.currentInterruptionFilter != NotificationManager.INTERRUPTION_FILTER_ALL
            return DeviceContextSnapshot(
                batteryPercent = battery,
                charging = charging,
                freeStorageMb = freeMb,
                totalStorageMb = totalMb,
                brightnessPercent = brightnessPct,
                dndEnabled = dnd,
            )
        }

        override fun setBrightness(percent: Int): Result<String> = runCatching {
            if (!Settings.System.canWrite(context)) {
                throw SecurityException("WRITE_SETTINGS permission not granted.")
            }
            val v = ((percent.coerceIn(0, 100) / 100.0) * 255.0).toInt().coerceIn(0, 255)
            Settings.System.putInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS, v)
            "Brightness set to ${percent.coerceIn(0, 100)}%"
        }

        override fun setDnd(enabled: Boolean): Result<String> = runCatching {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                ?: throw IllegalStateException("NotificationManager unavailable")
            if (!nm.isNotificationPolicyAccessGranted) {
                throw SecurityException("Do Not Disturb access permission not granted.")
            }
            nm.setInterruptionFilter(
                if (enabled) NotificationManager.INTERRUPTION_FILTER_PRIORITY else NotificationManager.INTERRUPTION_FILTER_ALL,
            )
            if (enabled) "Do Not Disturb enabled" else "Do Not Disturb disabled"
        }

        override fun setFlashlight(on: Boolean): Result<String> = runCatching {
            val cm = context.getSystemService(Context.CAMERA_SERVICE) as? CameraManager
                ?: throw IllegalStateException("CameraManager unavailable")
            val camId = cm.cameraIdList.firstOrNull { id ->
                cm.getCameraCharacteristics(id).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            } ?: throw IllegalStateException("No camera flash unit found")
            cm.setTorchMode(camId, on)
            if (on) "Flashlight turned on" else "Flashlight turned off"
        }

        override fun setVolume(stream: String, percent: Int): Result<String> = runCatching {
            val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
                ?: throw IllegalStateException("AudioManager unavailable")
            val streamType = when (stream.lowercase()) {
                "ring" -> AudioManager.STREAM_RING
                "alarm" -> AudioManager.STREAM_ALARM
                else -> AudioManager.STREAM_MUSIC
            }
            val max = am.getStreamMaxVolume(streamType).coerceAtLeast(1)
            val target = ((percent.coerceIn(0, 100) / 100.0) * max).toInt().coerceIn(0, max)
            am.setStreamVolume(streamType, target, 0)
            "Set $stream volume to ${percent.coerceIn(0, 100)}%"
        }
    }

    private class AndroidNotificationBrainSource(private val context: Context) : NotificationBrainSource {
        override fun listActive(): List<ActiveNotificationItem> = runCatching {
            runBlocking { NotificationStore.get(context).recent(hours = 24) }
                .filter { it.removedAt == null }
                .map { n ->
                    ActiveNotificationItem(
                        key = n.key,
                        packageName = n.packageName,
                        title = n.title.ifBlank { n.appLabel },
                        text = n.text,
                        postedAtMs = n.postedAt,
                        canDirectReply = false,
                    )
                }
        }.getOrDefault(emptyList())

        override fun directReply(notificationKey: String, replyText: String): Result<String> =
            Result.failure(IllegalStateException("Enable Lamsa Notification Listener access to send direct replies."))

        override fun dismiss(notificationKey: String): Boolean = false
    }
}
