package com.lamsa.agent.ui.settings

import com.lamsa.agent.i18n.tr
import android.app.NotificationManager
import android.app.role.RoleManager
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Environment
import android.os.PowerManager
import android.provider.Settings
import android.widget.Toast
import com.lamsa.agent.phone.PhoneUseNotificationListener
import com.lamsa.agent.service.PhoneUseAccessibilityService

enum class PermissionKey { ACCESSIBILITY, ALL_FILES, NOTIFICATIONS, NOTIFICATION_ACCESS, WRITE_SETTINGS, DND_ACCESS, ASSISTANT, BATTERY }

enum class AccessibilityHealthState {
    CONNECTED_LIVE,
    ENABLED_DISCONNECTED,
    RESTRICTED_OR_OFF;

    val selectedInSystemSettings: Boolean
        get() = this != RESTRICTED_OR_OFF

    val needsAttention: Boolean
        get() = this == ENABLED_DISCONNECTED
}

data class PermissionStatus(
    val key: PermissionKey,
    val title: String,
    /** Why the app needs it. */
    val purpose: String,
    val granted: Boolean,
    /** Extra guidance shown while not granted (or always, for the assistant row). */
    val hint: String?,
    /** The system setting is enabled, but the service is not currently connected. */
    val needsAttention: Boolean = false,
)

/** The permission checklist of the settings screen: what is granted, and where to grant it. */
object Permissions {
    fun check(context: Context): List<PermissionStatus> = PermissionKey.entries.map { status(context, it) }

    fun accessibilityHealth(context: Context): AccessibilityHealthState {
        val inst = PhoneUseAccessibilityService.instance
        if (inst != null && PhoneUseAccessibilityService.connected.value && inst.isConnectionLive()) {
            return AccessibilityHealthState.CONNECTED_LIVE
        }
        return if (isAccessibilityEnabledInSettings(context)) {
            AccessibilityHealthState.ENABLED_DISCONNECTED
        } else {
            AccessibilityHealthState.RESTRICTED_OR_OFF
        }
    }

    internal fun isAccessibilityEnabledInSettings(context: Context): Boolean {
        val enabled = runCatching {
            Settings.Secure.getString(context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
        }.getOrNull() ?: return false
        val me = ComponentName(context, PhoneUseAccessibilityService::class.java)
        return enabled.split(':').any { ComponentName.unflattenFromString(it.trim()) == me }
    }

    fun status(context: Context, key: PermissionKey): PermissionStatus = when (key) {
        PermissionKey.ACCESSIBILITY -> {
            val health = accessibilityHealth(context)
            when (health) {
                AccessibilityHealthState.CONNECTED_LIVE -> PermissionStatus(
                    key = key,
                    title = tr("Accessibility service", "خدمة إمكانية الوصول"),
                    purpose = tr("Connected and active", "متصلة وتعمل بشكل طبيعي"),
                    granted = health.selectedInSystemSettings,
                    hint = null,
                )
                AccessibilityHealthState.ENABLED_DISCONNECTED -> PermissionStatus(
                    key = key,
                    title = tr("Accessibility service", "خدمة إمكانية الوصول"),
                    purpose = tr("Enabled in Android settings, but connection was interrupted — toggle off and back on", "مُفعّلة في الإعدادات لكن الاتصال انقطع — أطفئها ثم أعد تشغيلها"),
                    granted = health.selectedInSystemSettings,
                    needsAttention = health.needsAttention,
                    hint = tr(
                        "Android stopped or unbound the accessibility service. Open Accessibility › toggle Lamsa off and back on, and exempt Lamsa from Battery optimization.",
                        "أوقف أندرويد ربط خدمة الوصول مؤقتاً. افتح إمكانية الوصول ثم أطفئ لمسة وأعد تشغيلها (واستثنِ التطبيق من تحسين البطارية).",
                    ),
                )
                AccessibilityHealthState.RESTRICTED_OR_OFF -> PermissionStatus(
                    key = key,
                    title = tr("Accessibility service", "خدمة إمكانية الوصول"),
                    purpose = tr("Reads the screen and taps for you", "تقرأ الشاشة وتضغط نيابةً عنك"),
                    granted = health.selectedInSystemSettings,
                    hint = tr(
                        "Android 13+ blocks sideloaded APKs with 'Restricted setting'. Tap Allow restricted settings › top-right ⋮ › Allow restricted settings, then enable Lamsa in Accessibility.",
                        "أندرويد 13+ يقفل تطبيقات APK خارج المتجر تحت «إعداد مقيد». اضغط «السماح بالإعدادات المقيدة» › القائمة ⋮ أعلى الشاشة › السماح بالإعدادات المقيدة، ثم فعّل لمسة من إمكانية الوصول.",
                    ),
                )
            }
        }
        PermissionKey.ALL_FILES -> PermissionStatus(
            key, tr("All files access", "الوصول إلى جميع الملفات"), tr("Tidies your Downloads and Photos folders", "ترتّب مجلدَي التنزيلات والصور"), Environment.isExternalStorageManager(), null,
        )
        PermissionKey.NOTIFICATIONS -> PermissionStatus(
            key, tr("Notifications", "الإشعارات"), tr("Tells you the result even when the app is closed", "تخبرك بالنتيجة حتى عند إغلاق التطبيق"),
            context.getSystemService(NotificationManager::class.java)?.areNotificationsEnabled() == true, null,
        )
        PermissionKey.NOTIFICATION_ACCESS -> PermissionStatus(
            key, tr("Notification access", "الوصول إلى الإشعارات"), tr("Groups incoming notifications into replies, money and parcels", "تصنّف الإشعارات الواردة إلى ردود ومدفوعات وطرود"), PhoneUseNotificationListener.enabled(context),
            tr("Notification text stays on your phone for 7 days and goes to the model only when you ask for a summary.", "يبقى نص الإشعار على هاتفك 7 أيام، ولا يُرسل إلى النموذج إلا عند طلب تلخيصه."),
        )
        PermissionKey.WRITE_SETTINGS -> PermissionStatus(
            key, tr("Modify system settings", "تعديل إعدادات النظام"), tr("Allows Lamsa to change screen brightness when you request it", "يسمح للمسة بتغيير سطوع الشاشة عند طلبك"), Settings.System.canWrite(context),
            tr("Grant this special access only if you use the brightness control. Lamsa opens the Android special-app-access screen.", "امنح هذا الوصول الخاص فقط إذا كنت تستخدم التحكم في السطوع. ستفتح لمسة صفحة الوصول الخاص في أندرويد."),
        )
        PermissionKey.DND_ACCESS -> PermissionStatus(
            key, tr("Do Not Disturb access", "الوصول إلى عدم الإزعاج"), tr("Allows Lamsa to enable or disable Do Not Disturb when you request it", "يسمح للمسة بتفعيل أو تعطيل عدم الإزعاج عند طلبك"), context.getSystemService(NotificationManager::class.java)?.isNotificationPolicyAccessGranted == true,
            tr("Grant only if you use the DND control. This is separate from notification display permission.", "امنح هذا الإذن فقط إذا كنت تستخدم التحكم في عدم الإزعاج. وهو منفصل عن إذن عرض الإشعارات."),
        )
        PermissionKey.ASSISTANT -> PermissionStatus(
            key, tr("Default digital assistant", "المساعد الرقمي الافتراضي"), tr("Call it with the side button", "استدعِه باستخدام الزر الجانبي"), assistantHeld(context),
            tr("Galaxy: Settings › Advanced features › Side key › Press and hold › choose Wake digital assistant to call it with the side button.", "على أجهزة Galaxy: الإعدادات › الميزات المتقدمة › الزر الجانبي › الضغط المطوّل، ثم اختر تشغيل المساعد الرقمي."),
        )
        PermissionKey.BATTERY -> PermissionStatus(
            key, tr("Battery optimization exemption", "استثناء من تحسين البطارية"), tr("Long tasks won't be cut off midway", "تمنع انقطاع المهام الطويلة في منتصفها"),
            context.getSystemService(PowerManager::class.java)?.isIgnoringBatteryOptimizations(context.packageName) == true,
            null,
        )
    }

    private fun accessibilityOn(context: Context): Boolean =
        accessibilityHealth(context) == AccessibilityHealthState.CONNECTED_LIVE

    private fun assistantHeld(context: Context): Boolean {
        val rm = context.getSystemService(RoleManager::class.java) ?: return false
        return rm.isRoleAvailable(RoleManager.ROLE_ASSISTANT) && rm.isRoleHeld(RoleManager.ROLE_ASSISTANT)
    }

    /** Opens App Info so the user can tap ⋮ › Allow restricted settings on Android 13+. */
    fun openAppInfo(context: Context) {
        val pkg = Uri.parse("package:${context.packageName}")
        val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, pkg)
        if (!launchFirst(context, listOf(intent))) {
            Toast.makeText(context, tr("Couldn't open App Info", "تعذر فتح تفاصيل التطبيق"), Toast.LENGTH_SHORT).show()
        }
    }

    /** Opens the system screen for [key]; the first intent that resolves wins. */
    fun open(context: Context, key: PermissionKey) {
        val pkg = Uri.parse("package:${context.packageName}")
        val candidates = when (key) {
            PermissionKey.ACCESSIBILITY -> listOf(
                Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS),
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, pkg),
            )
            PermissionKey.ALL_FILES -> listOf(
                Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, pkg),
                Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION),
            )
            PermissionKey.NOTIFICATIONS -> listOf(
                Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName),
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, pkg),
            )
            PermissionKey.NOTIFICATION_ACCESS -> listOf(
                Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS).putExtra(
                    Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME,
                    ComponentName(context, PhoneUseNotificationListener::class.java).flattenToString(),
                ),
                Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS),
            )
            PermissionKey.WRITE_SETTINGS -> listOf(Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, pkg))
            PermissionKey.DND_ACCESS -> listOf(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS))
            PermissionKey.ASSISTANT -> listOf(
                Intent(Settings.ACTION_VOICE_INPUT_SETTINGS),
                Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS),
            )
            PermissionKey.BATTERY -> listOf(
                Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, pkg),
                Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS),
            )
        }
        if (!launchFirst(context, candidates)) {
            Toast.makeText(context, tr("Couldn't open the settings screen", "تعذر فتح شاشة الإعدادات"), Toast.LENGTH_SHORT).show()
        }
    }

    private fun launchFirst(context: Context, candidates: List<Intent>): Boolean {
        for (intent in candidates) {
            try {
                if (context !is android.app.Activity) {
                    intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(intent)
                return true
            } catch (_: ActivityNotFoundException) {
                continue
            } catch (_: SecurityException) {
                continue
            } catch (_: RuntimeException) {
                continue
            }
        }
        return false
    }
}
