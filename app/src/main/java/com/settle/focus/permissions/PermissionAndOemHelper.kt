package com.settle.focus.permissions

import android.Manifest
import android.accessibilityservice.AccessibilityServiceInfo
import android.app.AlarmManager
import android.app.AppOpsManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.os.Process
import android.provider.Settings
import android.view.accessibility.AccessibilityManager
import androidx.core.content.ContextCompat
import com.settle.focus.domain.OemBrand
import com.settle.focus.domain.PermissionHealth
import com.settle.focus.service.FocusAccessibilityService

object PermissionAndOemHelper {

    fun detectOemBrand(): OemBrand {
        val manufacturer = Build.MANUFACTURER.orEmpty().lowercase()
        val brand = Build.BRAND.orEmpty().lowercase()
        val combined = "$manufacturer $brand"
        return when {
            combined.contains("xiaomi") || combined.contains("redmi") || combined.contains("poco") -> OemBrand.XIAOMI
            combined.contains("oppo") || combined.contains("oneplus") || combined.contains("realme") -> OemBrand.OPPO
            combined.contains("vivo") || combined.contains("iqoo") -> OemBrand.VIVO
            combined.contains("huawei") || combined.contains("honor") -> OemBrand.HUAWEI_HONOR
            else -> OemBrand.OTHER
        }
    }

    fun checkHealth(context: Context): PermissionHealth {
        return PermissionHealth(
            usageStatsGranted = isUsageStatsGranted(context),
            accessibilityEnabled = isAccessibilityServiceEnabled(context),
            overlayGranted = Settings.canDrawOverlays(context),
            notificationGranted = isNotificationGranted(context),
            exactAlarmGranted = isExactAlarmGranted(context),
            ignoringBatteryOptimizations = isIgnoringBatteryOptimizations(context)
        )
    }

    fun isUsageStatsGranted(context: Context): Boolean {
        val appOps = context.getSystemService(Context.APP_OPS_SERVICE) as? AppOpsManager ?: return false
        val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            appOps.unsafeCheckOpNoThrow(
                AppOpsManager.OPSTR_GET_USAGE_STATS,
                Process.myUid(),
                context.packageName
            )
        } else {
            @Suppress("DEPRECATION")
            appOps.checkOpNoThrow(
                AppOpsManager.OPSTR_GET_USAGE_STATS,
                Process.myUid(),
                context.packageName
            )
        }
        return if (mode == AppOpsManager.MODE_DEFAULT) {
            context.checkCallingOrSelfPermission(Manifest.permission.PACKAGE_USAGE_STATS) ==
                PackageManager.PERMISSION_GRANTED
        } else {
            mode == AppOpsManager.MODE_ALLOWED
        }
    }

    fun isAccessibilityServiceEnabled(context: Context): Boolean {
        // 必须确保无障碍服务真实已连接存活（防止覆盖安装或国产 ROM 杀进程后系统开关呈“僵尸已开”状态）
        if (FocusAccessibilityService.isServiceConnected) return true

        val am = context.getSystemService(Context.ACCESSIBILITY_SERVICE) as? AccessibilityManager ?: return false
        val enabledServices = am.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK)
        val expectedComponent = ComponentName(context, FocusAccessibilityService::class.java)
        val listedInManager = enabledServices.any { info ->
            val svcInfo = info.resolveInfo?.serviceInfo ?: return@any false
            svcInfo.packageName == expectedComponent.packageName &&
                svcInfo.name == expectedComponent.className
        }
        return listedInManager && FocusAccessibilityService.isServiceConnected
    }

    fun isNotificationGranted(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    fun isExactAlarmGranted(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return true
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return true
        return alarmManager.canScheduleExactAlarms()
    }

    fun isIgnoringBatteryOptimizations(context: Context): Boolean {
        val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return false
        return pm.isIgnoringBatteryOptimizations(context.packageName)
    }

    fun openUsageStatsSettings(context: Context) {
        val packageIntent = Intent(
            Settings.ACTION_USAGE_ACCESS_SETTINGS,
            Uri.parse("package:${context.packageName}")
        )
        startSafe(context, packageIntent) {
            startSafe(context, Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)) {
                openAppDetailsSettings(context)
            }
        }
    }

    fun openAccessibilitySettings(context: Context) {
        startSafe(context, Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
    }

    fun openOverlaySettings(context: Context) {
        val intent = Intent(
            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
            Uri.parse("package:${context.packageName}")
        )
        startSafe(context, intent) {
            startSafe(context, Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION))
        }
    }

    fun openAppDetailsSettings(context: Context) {
        val intent = Intent(
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.parse("package:${context.packageName}")
        )
        startSafe(context, intent)
    }

    fun openExactAlarmSettings(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val intent = Intent(
                Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
                Uri.parse("package:${context.packageName}")
            )
            startSafe(context, intent) { openAppDetailsSettings(context) }
        } else {
            openAppDetailsSettings(context)
        }
    }

    fun openBatteryOptimizationSettings(context: Context) {
        startSafe(context, Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) {
            openAppDetailsSettings(context)
        }
    }

    /**
     * 针对小米/OPPO/vivo/华为荣耀跳转到对应的“后台弹出界面 / 锁屏显示 / 自启动”权限设置页。
     */
    fun openOemBackgroundAndPopupSettings(context: Context) {
        val candidates = when (detectOemBrand()) {
            OemBrand.XIAOMI -> listOf(
                Intent("miui.intent.action.APP_PERM_EDITOR").apply {
                    setClassName(
                        "com.miui.securitycenter",
                        "com.miui.permcenter.permissions.PermissionsEditorActivity"
                    )
                    putExtra("extra_pkgname", context.packageName)
                },
                Intent().setComponent(
                    ComponentName(
                        "com.miui.securitycenter",
                        "com.miui.permcenter.autostart.AutoStartManagementActivity"
                    )
                )
            )
            OemBrand.OPPO -> listOf(
                Intent().setComponent(
                    ComponentName(
                        "com.coloros.safecenter",
                        "com.coloros.safecenter.permission.startup.StartupAppListActivity"
                    )
                ),
                Intent().setComponent(
                    ComponentName(
                        "com.oplus.safecenter",
                        "com.oplus.safecenter.permission.startup.StartupAppListActivity"
                    )
                ),
                Intent().setComponent(
                    ComponentName(
                        "com.coloros.safecenter",
                        "com.coloros.safecenter.startupapp.StartupAppListActivity"
                    )
                )
            )
            OemBrand.VIVO -> listOf(
                Intent().setComponent(
                    ComponentName(
                        "com.vivo.permissionmanager",
                        "com.vivo.permissionmanager.activity.BgStartUpManagerActivity"
                    )
                ),
                Intent().setComponent(
                    ComponentName(
                        "com.iqoo.secure",
                        "com.iqoo.secure.ui.phoneoptimize.AddWhiteListActivity"
                    )
                )
            )
            OemBrand.HUAWEI_HONOR -> listOf(
                Intent().setComponent(
                    ComponentName(
                        "com.huawei.systemmanager",
                        "com.huawei.systemmanager.startupmgr.ui.StartupNormalAppListActivity"
                    )
                ),
                Intent().setComponent(
                    ComponentName(
                        "com.hihonor.systemmanager",
                        "com.hihonor.systemmanager.startupmgr.ui.StartupNormalAppListActivity"
                    )
                )
            )
            OemBrand.OTHER -> emptyList()
        }

        for (intent in candidates) {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            val ok = runCatching {
                context.startActivity(intent)
                true
            }.getOrDefault(false)
            if (ok) return
        }
        openAppDetailsSettings(context)
    }

    fun oemGuideHint(): String = when (detectOemBrand()) {
        OemBrand.XIAOMI -> "小米 / 红米：在权限管理中开启「后台弹出界面」「锁屏显示」「自启动」，省电策略选「无限制」。"
        OemBrand.OPPO -> "OPPO / 一加 / 真我：在应用管理中开启「允许自启动」「后台弹出界面」「关联启动」，耗电管理选「允许完全后台行为」。"
        OemBrand.VIVO -> "vivo / iQOO：在权限管理中开启「后台弹出界面」「锁屏显示」「自启动」，电池管理选「允许高耗电」。"
        OemBrand.HUAWEI_HONOR -> "华为 / 荣耀：在应用启动管理中关闭「自动管理」，手动打开「允许自启动」「允许后台活动」与悬浮窗。"
        OemBrand.OTHER -> "请在应用信息中允许后台运行不受电池优化限制，以防专注倒计时被系统中断。"
    }

    private fun startSafe(context: Context, intent: Intent, fallback: (() -> Unit)? = null) {
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val launched = runCatching {
            context.startActivity(intent)
            true
        }.getOrDefault(false)
        if (!launched) {
            fallback?.invoke()
        }
    }
}
