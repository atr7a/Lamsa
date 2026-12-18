package com.lamsa.agent.ui.chat

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.Manifest
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.wifi.WifiInfo
import android.os.BatteryManager
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.provider.Settings
import android.provider.Settings as AndroidSettings
import androidx.core.content.ContextCompat

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lamsa.agent.ui.theme.LamsaGeometricMark
import com.lamsa.agent.ui.theme.LamsaStitchPalette

enum class StitchDrawerDestination(
    val id: String,
    val labelEn: String,
    val labelAr: String,
) {
    PROJECTS("projects", "Projects", "المشاريع"),
    MCP_HUB("mcp_hub", "MCP Hub", "مركز MCP"),
    SETTINGS("settings", "Settings", "الإعدادات"),
}

enum class StitchIconGlyph {
    PLUS,
    MICROPHONE,
    SEND,
    MENU,
    FOLDER,
    HUB,
    SLIDERS,
}

/**
 * Crisp 24dp minimalist line-art icons rendered directly on Canvas (no bloated icon packs).
 */
@Composable
fun StitchLineIcon(
    glyph: StitchIconGlyph,
    tint: Color,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier.size(24.dp)) {
        val w = size.width
        val h = size.height
        val stroke = Stroke(width = 1.8.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
        when (glyph) {
            StitchIconGlyph.PLUS -> {
                drawLine(tint, Offset(w * 0.5f, h * 0.22f), Offset(w * 0.5f, h * 0.78f), stroke.width, StrokeCap.Round)
                drawLine(tint, Offset(w * 0.22f, h * 0.5f), Offset(w * 0.78f, h * 0.5f), stroke.width, StrokeCap.Round)
            }
            StitchIconGlyph.MICROPHONE -> {
                drawRoundRect(
                    color = tint,
                    topLeft = Offset(w * 0.36f, h * 0.16f),
                    size = Size(w * 0.28f, h * 0.42f),
                    cornerRadius = CornerRadius(w * 0.14f, w * 0.14f),
                    style = stroke,
                )
                val arc = Path().apply {
                    moveTo(w * 0.24f, h * 0.48f)
                    cubicTo(w * 0.24f, h * 0.74f, w * 0.76f, h * 0.74f, w * 0.76f, h * 0.48f)
                }
                drawPath(arc, tint, style = stroke)
                drawLine(tint, Offset(w * 0.5f, h * 0.68f), Offset(w * 0.5f, h * 0.84f), stroke.width, StrokeCap.Round)
            }
            StitchIconGlyph.SEND -> {
                val arrow = Path().apply {
                    moveTo(w * 0.5f, h * 0.78f)
                    lineTo(w * 0.5f, h * 0.24f)
                    moveTo(w * 0.28f, h * 0.44f)
                    lineTo(w * 0.5f, h * 0.22f)
                    lineTo(w * 0.72f, h * 0.44f)
                }
                drawPath(arrow, tint, style = stroke)
            }
            StitchIconGlyph.MENU -> {
                drawLine(tint, Offset(w * 0.2f, h * 0.32f), Offset(w * 0.8f, h * 0.32f), stroke.width, StrokeCap.Round)
                drawLine(tint, Offset(w * 0.2f, h * 0.52f), Offset(w * 0.68f, h * 0.52f), stroke.width, StrokeCap.Round)
                drawLine(tint, Offset(w * 0.2f, h * 0.72f), Offset(w * 0.8f, h * 0.72f), stroke.width, StrokeCap.Round)
            }
            StitchIconGlyph.FOLDER -> {
                val folder = Path().apply {
                    moveTo(w * 0.16f, h * 0.28f)
                    lineTo(w * 0.42f, h * 0.28f)
                    lineTo(w * 0.50f, h * 0.38f)
                    lineTo(w * 0.84f, h * 0.38f)
                    lineTo(w * 0.84f, h * 0.76f)
                    lineTo(w * 0.16f, h * 0.76f)
                    close()
                }
                drawPath(folder, tint, style = stroke)
            }
            StitchIconGlyph.HUB -> {
                drawCircle(tint, w * 0.10f, Offset(w * 0.5f, h * 0.5f), style = stroke)
                drawCircle(tint, w * 0.08f, Offset(w * 0.24f, h * 0.26f), style = stroke)
                drawCircle(tint, w * 0.08f, Offset(w * 0.76f, h * 0.26f), style = stroke)
                drawCircle(tint, w * 0.08f, Offset(w * 0.5f, h * 0.80f), style = stroke)
                drawLine(tint, Offset(w * 0.30f, h * 0.32f), Offset(w * 0.43f, h * 0.43f), stroke.width)
                drawLine(tint, Offset(w * 0.70f, h * 0.32f), Offset(w * 0.57f, h * 0.43f), stroke.width)
                drawLine(tint, Offset(w * 0.5f, h * 0.60f), Offset(w * 0.5f, h * 0.72f), stroke.width)
            }
            StitchIconGlyph.SLIDERS -> {
                drawLine(tint, Offset(w * 0.2f, h * 0.32f), Offset(w * 0.8f, h * 0.32f), stroke.width, StrokeCap.Round)
                drawLine(tint, Offset(w * 0.2f, h * 0.68f), Offset(w * 0.8f, h * 0.68f), stroke.width, StrokeCap.Round)
                drawCircle(tint, w * 0.09f, Offset(w * 0.38f, h * 0.32f), style = stroke)
                drawCircle(tint, w * 0.09f, Offset(w * 0.64f, h * 0.68f), style = stroke)
            }
        }
    }
}

/**
 * Minimalist floating glassmorphism bottom input bar with `+`, `Microphone`, and `Send`.
 */
@Composable
fun StitchFloatingInputBar(
    value: String,
    onValueChange: (String) -> Unit,
    onAttachClick: () -> Unit,
    onVoiceClick: () -> Unit,
    onSendClick: () -> Unit,
    arabic: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val haptic = LocalHapticFeedback.current
    val canSend = value.isNotBlank()
    val sendBg by animateColorAsState(
        targetValue = if (canSend) colors.primary else colors.surfaceVariant,
        animationSpec = tween(durationMillis = LamsaStitchPalette.MOTION_DURATION_MS),
        label = "stitchSendBg",
    )
    val sendTint by animateColorAsState(
        targetValue = if (canSend) colors.onPrimary else colors.onSurfaceVariant,
        animationSpec = tween(durationMillis = LamsaStitchPalette.MOTION_DURATION_MS),
        label = "stitchSendTint",
    )
    val shape = RoundedCornerShape(28.dp)

    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 10.dp)
            .clip(shape)
            .background(colors.surface.copy(alpha = 0.88f))
            .border(1.dp, colors.outline.copy(alpha = 0.75f), shape)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(
            modifier = Modifier
                .size(38.dp)
                .clip(CircleShape)
                .clickable(onClick = onAttachClick),
            contentAlignment = Alignment.Center,
        ) {
            StitchLineIcon(glyph = StitchIconGlyph.PLUS, tint = colors.onSurfaceVariant)
        }

        Box(
            modifier = Modifier.weight(1f),
            contentAlignment = Alignment.CenterStart,
        ) {
            if (value.isEmpty()) {
                Text(
                    text = if (arabic) "اسأل لمسة أو اكتب / للمهارات..." else "Ask Lamsa or type / for skills...",
                    color = colors.onSurfaceVariant,
                    style = MaterialTheme.typography.bodyLarge,
                )
            }
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                textStyle = MaterialTheme.typography.bodyLarge.copy(color = colors.onSurface),
                cursorBrush = SolidColor(colors.primary),
                maxLines = 4,
                modifier = Modifier.fillMaxWidth(),
            )
        }

        Box(
            modifier = Modifier
                .size(38.dp)
                .clip(CircleShape)
                .clickable(onClick = onVoiceClick),
            contentAlignment = Alignment.Center,
        ) {
            StitchLineIcon(glyph = StitchIconGlyph.MICROPHONE, tint = colors.onSurfaceVariant)
        }

        Box(
            modifier = Modifier
                .size(38.dp)
                .clip(CircleShape)
                .background(sendBg)
                .clickable(enabled = canSend) {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onSendClick()
                },
            contentAlignment = Alignment.Center,
        ) {
            StitchLineIcon(glyph = StitchIconGlyph.SEND, tint = sendTint)
        }
    }
}

/**
 * Clean Stitch-inspired navigation side drawer (Projects, MCP Hub, Settings).
 */
private data class LamsaDeviceStatus(
    val model: String,
    val manufacturer: String,
    val batteryPercent: Int?,
    val charging: Boolean,
    val full: Boolean,
    val batteryHealth: String?,
    val powerSave: Boolean,
    val usedBytes: Long,
    val totalBytes: Long,
)

@Composable
private fun StitchDrawerAccordionRow(
    label: String,
    glyph: StitchIconGlyph,
    selected: Boolean,
    expanded: Boolean,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(16.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(48.dp)
            .clip(shape)
            .background(if (selected) colors.primary.copy(alpha = 0.14f) else Color.Transparent)
            .border(
                1.dp,
                if (selected) colors.primary.copy(alpha = 0.28f) else Color.Transparent,
                shape,
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
            StitchLineIcon(
                glyph = glyph,
                tint = if (selected) colors.primary else colors.onSurfaceVariant,
                modifier = Modifier.size(22.dp),
            )
        }
        Text(
            text = label,
            modifier = Modifier.weight(1f),
            color = if (selected) colors.primary else colors.onSurface,
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
        )
        Text(
            text = if (expanded) "⌃" else "⌄",
            color = colors.onSurfaceVariant,
            fontSize = 16.sp,
        )
    }
}

@Composable
private fun rememberLamsaDeviceStatus(context: Context, refreshKey: Int): LamsaDeviceStatus {
    var batteryPercent by remember { mutableStateOf<Int?>(null) }
    var charging by remember { mutableStateOf(false) }
    var full by remember { mutableStateOf(false) }
    var batteryHealth by remember { mutableStateOf<String?>(null) }
    val powerManager = remember(context) {
        context.getSystemService(Context.POWER_SERVICE) as? android.os.PowerManager
    }
    var powerSave by remember { mutableStateOf(powerManager?.isPowerSaveMode == true) }

    DisposableEffect(context, powerManager) {
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_BATTERY_CHANGED)
            addAction(android.os.PowerManager.ACTION_POWER_SAVE_MODE_CHANGED)
        }
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                when (intent?.action) {
                    Intent.ACTION_BATTERY_CHANGED -> {
                        val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
                        val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
                        batteryPercent = if (level >= 0 && scale > 0) (level * 100 / scale).coerceIn(0, 100) else null
                        val status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, BatteryManager.BATTERY_STATUS_UNKNOWN)
                        charging = status == BatteryManager.BATTERY_STATUS_CHARGING
                        full = status == BatteryManager.BATTERY_STATUS_FULL
                        val health = intent.getIntExtra(BatteryManager.EXTRA_HEALTH, BatteryManager.BATTERY_HEALTH_UNKNOWN)
                        batteryHealth = when (health) {
                            BatteryManager.BATTERY_HEALTH_GOOD -> "GOOD"
                            BatteryManager.BATTERY_HEALTH_OVERHEAT -> "OVERHEAT"
                            BatteryManager.BATTERY_HEALTH_COLD -> "COLD"
                            BatteryManager.BATTERY_HEALTH_DEAD -> "DEAD"
                            BatteryManager.BATTERY_HEALTH_OVER_VOLTAGE -> "OVER_VOLTAGE"
                            BatteryManager.BATTERY_HEALTH_UNSPECIFIED_FAILURE -> "FAILURE"
                            else -> null
                        }
                    }
                    android.os.PowerManager.ACTION_POWER_SAVE_MODE_CHANGED -> {
                        powerSave = powerManager?.isPowerSaveMode == true
                    }
                }
            }
        }
        context.registerReceiver(receiver, filter)
        onDispose { context.unregisterReceiver(receiver) }
    }

    val stat = remember(context, refreshKey) {
        val fs = StatFs(Environment.getExternalStorageDirectory().path)
        val total = fs.totalBytes
        val available = fs.availableBytes
        total to (total - available)
    }
    val (totalBytes, usedBytes) = stat
    val model = Settings.Global.getString(context.contentResolver, Settings.Global.DEVICE_NAME)
        ?.takeIf { it.isNotBlank() }
        ?: Build.MODEL
    return LamsaDeviceStatus(
        model = model,
        manufacturer = Build.MANUFACTURER,
        batteryPercent = batteryPercent,
        charging = charging,
        full = full,
        batteryHealth = batteryHealth,
        powerSave = powerSave,
        usedBytes = usedBytes,
        totalBytes = totalBytes,
    )
}

@Composable
fun StitchNavigationDrawerContent(
    activeWorkspaceName: String,
    autonomyModeLabel: String,
    selectedDestination: StitchDrawerDestination?,
    onSelectDestination: (StitchDrawerDestination) -> Unit,
    arabic: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val context = LocalContext.current
    var deviceRefresh by remember { androidx.compose.runtime.mutableIntStateOf(0) }
    val device = rememberLamsaDeviceStatus(context, deviceRefresh)
    var expanded by remember { mutableStateOf<String?>(null) }
    var networkLabel by remember { mutableStateOf(if (arabic) "غير متصل" else "Disconnected") }
    var networkAvailable by remember { mutableStateOf(false) }
    var wifiNameNeedsPermission by remember { mutableStateOf(false) }
    var permissionRefresh by remember { androidx.compose.runtime.mutableIntStateOf(0) }
    val wifiPermissionLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.RequestPermission(),
    ) { granted ->
        wifiNameNeedsPermission = !granted
        permissionRefresh++
    }

    DisposableEffect(context, permissionRefresh) {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        fun update(network: Network?) {
            val caps = cm?.getNetworkCapabilities(network ?: cm.activeNetwork)
            val connected = caps != null
            val wifi = caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
            val validated = caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) == true
            val cellular = caps?.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) == true
            val airplaneMode = Settings.Global.getInt(
                context.contentResolver,
                Settings.Global.AIRPLANE_MODE_ON,
                0,
            ) == 1
            networkAvailable = connected && validated
            networkLabel = when {
                wifi && !validated -> if (arabic) "متصل بدون إنترنت" else "Connected without internet"
                wifi -> {
                    val fineGranted = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) ==
                        PackageManager.PERMISSION_GRANTED
                    wifiNameNeedsPermission = !fineGranted
                    val wifiInfo = caps.transportInfo as? WifiInfo
                    val ssid = wifiInfo?.ssid?.trim('"')
                    if (fineGranted && !ssid.isNullOrBlank() && ssid != "<unknown ssid>") ssid
                    else if (arabic) "Wi-Fi متصل · الاسم غير متاح" else "Wi-Fi connected · name unavailable"
                }
                cellular -> if (arabic) "بيانات الجوال" else "Mobile data"
                connected -> if (arabic) "متصل" else "Connected"
                airplaneMode -> if (arabic) "وضع الطيران مفعّل" else "Airplane mode enabled"
                else -> if (arabic) "غير متصل" else "Disconnected"
            }
        }
        update(null)
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) = update(network)
            override fun onCapabilitiesChanged(network: Network, networkCapabilities: NetworkCapabilities) = update(network)
            override fun onLost(network: Network) = update(null)
        }
        cm?.registerDefaultNetworkCallback(callback)
        onDispose { cm?.unregisterNetworkCallback(callback) }
    }

    val batteryPercent = device.batteryPercent
    val usedGb = device.usedBytes / 1_000_000_000.0
    val totalGb = device.totalBytes / 1_000_000_000.0
    val batteryStatus = if (device.full) {
        if (arabic) "ممتلئة" else "Full"
    } else if (device.charging) {
        if (arabic) "قيد الشحن" else "Charging"
    } else if (batteryPercent != null) {
        if (arabic) "غير مربوط بالشحن" else "Not charging"
    } else {
        if (arabic) "غير متاح" else "Unavailable"
    }

    Column(
        modifier = modifier
            .fillMaxHeight()
            .width(300.dp)
            .background(colors.surface)
            .padding(top = 20.dp, bottom = 12.dp),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            LamsaGeometricMark(size = 28.dp, tint = colors.primary)
            Text(
                text = if (arabic) "لمسة" else "Lamsa",
                color = colors.onSurface,
                fontSize = 20.sp,
                fontWeight = FontWeight.SemiBold,
            )
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(colors.surfaceVariant)
                .padding(horizontal = 12.dp, vertical = 10.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = activeWorkspaceName,
                    color = colors.onSurface,
                    style = MaterialTheme.typography.titleMedium,
                )
                Text(
                    text = autonomyModeLabel,
                    color = colors.primary,
                    style = MaterialTheme.typography.labelMedium,
                )
            }
        }
        LazyColumn(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 12.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            item("chats") {
                    StitchDrawerAccordionRow(
                        label = if (arabic) "الدردشات" else "Chats",
                        glyph = StitchIconGlyph.MENU,
                        selected = true,
                        expanded = false,
                        onClick = { expanded = null },
                    )
            }
            item("device") {
                    StitchDrawerAccordionRow(
                        label = if (arabic) "الجهاز والهواتف" else "Device & phones",
                        glyph = StitchIconGlyph.SLIDERS,
                        selected = false,
                        expanded = expanded == "device",
                        onClick = {
                            if (expanded == "device") {
                                expanded = null
                            } else {
                                deviceRefresh++
                                expanded = "device"
                            }
                        },
                    )
                    if (expanded == "device") {
                        Spacer(Modifier.height(6.dp))
                        Column(
                            Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 4.dp)
                                .clip(RoundedCornerShape(20.dp))
                                .background(colors.surfaceVariant.copy(alpha = 0.72f))
                                .border(1.dp, colors.outline.copy(alpha = 0.55f), RoundedCornerShape(20.dp))
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Text(
                                text = "${device.model} · ${device.manufacturer} · Android ${Build.VERSION.RELEASE}",
                                color = colors.onSurface,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 13.sp,
                            )
                            Text(
                                text = batteryPercent?.let { "$it% · $batteryStatus" }
                                    ?: "$batteryStatus",
                                color = when {
                                    batteryPercent != null && batteryPercent <= 10 && !device.charging -> colors.error
                                    batteryPercent != null && batteryPercent <= 20 && !device.charging -> Color(0xFFF3B94F)
                                    else -> colors.onSurfaceVariant
                                },
                                fontSize = 12.sp,
                            )
                            if (batteryPercent != null) {
                                val batteryColor = when {
                                    batteryPercent <= 10 && !device.charging -> colors.error
                                    batteryPercent <= 20 && !device.charging -> Color(0xFFF3B94F)
                                    else -> Color(0xFF28D99A)
                                }
                                Box(
                                    Modifier.fillMaxWidth().height(6.dp).clip(CircleShape)
                                        .background(colors.onSurface.copy(alpha = 0.10f)),
                                ) {
                                    Box(
                                        Modifier.fillMaxWidth((batteryPercent.coerceIn(0, 100)) / 100f)
                                            .height(6.dp).clip(CircleShape).background(batteryColor),
                                    )
                                }
                            }
                            if (device.batteryHealth != null && device.batteryHealth != "GOOD") {
                                Text(device.batteryHealth, color = Color(0xFFF3B94F), fontSize = 11.sp)
                            }
                            if (device.powerSave) {
                                Text(if (arabic) "موفر الطاقة نشط" else "Power saver active", color = Color(0xFFF3B94F), fontSize = 11.sp)
                            }
                            Text(
                                text = String.format(java.util.Locale.US, "%.1f GB / %.1f GB", usedGb, totalGb),
                                style = androidx.compose.ui.text.TextStyle(fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace),
                                color = colors.onSurfaceVariant,
                                fontSize = 12.sp,
                            )
                            if (device.totalBytes > 0L) {
                                val storageRatio = (device.usedBytes.toDouble() / device.totalBytes.toDouble())
                                    .coerceIn(0.0, 1.0)
                                Box(
                                    Modifier.fillMaxWidth().height(6.dp).clip(CircleShape)
                                        .background(colors.onSurface.copy(alpha = 0.10f)),
                                ) {
                                    Box(
                                        Modifier.fillMaxWidth(storageRatio.toFloat()).height(6.dp)
                                            .clip(CircleShape)
                                            .background(if (storageRatio >= 0.90) Color(0xFFF3B94F) else colors.primary),
                                    )
                                }
                            }
                            val networkColor = when {
                                !networkAvailable && networkLabel.contains("غير متصل") -> colors.error
                                !networkAvailable -> Color(0xFFF3B94F)
                                else -> Color(0xFF28D99A)
                            }
                            Row(
                                Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(networkLabel, color = networkColor, fontSize = 12.sp)
                                    if (wifiNameNeedsPermission) {
                                        Text(
                                            if (arabic) "لقراءة اسم الشبكة يطلب أندرويد صلاحية الموقع ولن تستخدم لغير ذلك."
                                            else "Android requires location permission to read the Wi-Fi name; it will not be used otherwise.",
                                            color = colors.onSurfaceVariant,
                                            fontSize = 10.5.sp,
                                        )
                                    }
                                }
                                Column(horizontalAlignment = Alignment.End) {
                                    if (wifiNameNeedsPermission) {
                                        TextButton(onClick = {
                                            wifiPermissionLauncher.launch(Manifest.permission.ACCESS_FINE_LOCATION)
                                        }) {
                                            Text(if (arabic) "إظهار الاسم" else "Show name", color = colors.primary, fontSize = 11.sp)
                                        }
                                    }
                                    if (!networkAvailable) {
                                        TextButton(onClick = {
                                            val panelIntent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                                                Intent(Settings.Panel.ACTION_INTERNET_CONNECTIVITY)
                                            } else {
                                                Intent(Settings.ACTION_WIFI_SETTINGS)
                                            }
                                            runCatching { context.startActivity(panelIntent) }
                                                .onFailure {
                                                    context.startActivity(Intent(Settings.ACTION_WIRELESS_SETTINGS))
                                                }
                                        }) {
                                            Text(if (arabic) "إعدادات الشبكة" else "Network settings", color = colors.primary, fontSize = 11.sp)
                                        }
                                    }
                                }
                            }
                        }
                    }
            }
            for (dest in StitchDrawerDestination.entries) {
                    item(dest.id) {
                        StitchDrawerAccordionRow(
                            label = if (arabic) dest.labelAr else dest.labelEn,
                            glyph = when (dest) {
                                StitchDrawerDestination.PROJECTS -> StitchIconGlyph.FOLDER
                                StitchDrawerDestination.MCP_HUB -> StitchIconGlyph.HUB
                                StitchDrawerDestination.SETTINGS -> StitchIconGlyph.SLIDERS
                            },
                            selected = dest == selectedDestination,
                            expanded = false,
                            onClick = { onSelectDestination(dest) },
                        )
                    }
            }
        }
        Row(
            modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Spacer(Modifier.weight(1f))
            Text(
                    text = if (arabic) "الإعدادات" else "Settings",
                    color = colors.onSurfaceVariant,
                    style = MaterialTheme.typography.labelMedium,
            )
        }
    }
}
