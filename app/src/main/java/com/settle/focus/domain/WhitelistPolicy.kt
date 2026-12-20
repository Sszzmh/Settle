package com.settle.focus.domain

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Build
import android.telecom.TelecomManager
import android.view.inputmethod.InputMethodManager

/**
 * 五层精准放行判定核心：
 * 1. Settle 自身（永远放行）
 * 2. 桌面 Launcher（专注期间拦截并自动拉回 Settle 倒计时页）
 * 3. 系统安全隐式豁免层（电话/紧急呼叫/输入法/SystemUI/权限框/国产 ROM 防拉起与关联启动确认组件）
 * 4. 无桌面图标的底层系统服务组件自动豁免（彻底杜绝 ColorOS「防拉起服务」、HyperOS/OriginOS/MagicOS 系统安全弹窗误拦截）
 * 5. 微信 / QQ 音视频来电与通话窗口精细豁免 + 用户勾选的无上限白名单应用
 *
 * 所有带有桌面入口（CATEGORY_LAUNCHER）的非白名单应用（含抖音、B站、浏览器、应用商店、相册等）依然 100% 严格拦截。
 */
class WhitelistPolicy(private val context: Context) {

    @Volatile
    private var cachedSystemExemptPackages: Set<String> = emptySet()

    @Volatile
    private var cachedLauncherPackages: Set<String> = emptySet()

    @Volatile
    private var cachedLaunchableAppPackages: Set<String> = emptySet()

    @Volatile
    private var lastRefreshTimeMs: Long = 0L

    companion object {
        private const val WECHAT_PKG = "com.tencent.mm"
        private const val QQ_PKG = "com.tencent.mobileqq"
        private const val TIM_PKG = "com.tencent.tim"

        private val MESSAGING_CALL_PACKAGES = setOf(WECHAT_PKG, QQ_PKG, TIM_PKG)

        private val VOIP_CLASS_KEYWORDS = listOf(
            "voip",
            "multitalk",
            "videoactivity",
            "videocall",
            "audiocall",
            "talkroom",
            "avactivity",
            "videoinvite",
            "qav",
            "gaudio",
            "avgame",
            "callactivity"
        )

        /**
         * 系统安全核心包名 + 四大国产厂商通话、权限、防拉起/关联启动确认弹窗兜底。
         */
        private val STATIC_SYSTEM_EXEMPT = setOf(
            // SystemUI、锁屏、通知栏、音量条、分屏框架、系统分享/选择框
            "com.android.systemui",
            "android",
            "com.android.intentresolver",
            // 权限授权框与系统安装/文档选择器
            "com.google.android.permissioncontroller",
            "com.android.permissioncontroller",
            "com.android.packageinstaller",
            "com.google.android.packageinstaller",
            "com.android.documentsui",
            "com.google.android.documentsui",
            // 原生及 Google 通话/紧急呼叫
            "com.android.incallui",
            "com.android.server.telecom",
            "com.android.phone",
            "com.android.dialer",
            "com.google.android.dialer",
            "com.android.emergency",
            "com.android.contacts",
            // 小米 HyperOS / MIUI 通话、权限、安全中心、防拉起
            "com.miui.securitycenter",
            "com.lbe.security.miui",
            "com.miui.incallui",
            "com.xiaomi.misettings",
            "com.miui.securitycore",
            "com.miui.guardprovider",
            // OPPO / 一加 / 真我 ColorOS 通话、安全权限、防拉起服务
            "com.oplus.incallui",
            "com.coloros.incallui",
            "com.oplus.securitypermission",
            "com.coloros.securitypermission",
            "com.oplus.safecenter",
            "com.coloros.safecenter",
            "com.oplus.athena",
            "com.oplus.appmanager",
            "com.oplus.linker",
            "com.oplus.deepthinker",
            "com.oplus.exsystemservice",
            "com.oplus.battery",
            "com.oplus.notificationmanager",
            "com.heytap.speechassist",
            // vivo / iQOO OriginOS 通话、权限、防拉起
            "com.vivo.incallui",
            "com.android.incallui.vivo",
            "com.vivo.permissionmanager",
            "com.iqoo.secure",
            "com.vivo.abe",
            "com.vivo.appfilter",
            "com.vivo.doubleinstance",
            // 华为 / 荣耀 HarmonyOS / MagicOS 通话与权限
            "com.huawei.incallui",
            "com.hihonor.incallui",
            "com.huawei.contacts",
            "com.hihonor.contacts",
            "com.huawei.systemmanager",
            "com.hihonor.systemmanager",
            "com.huawei.android.internal.app",
            "com.hihonor.android.internal.app",
            // 三星 OneUI 通话
            "com.samsung.android.incallui",
            "com.samsung.android.dialer"
        )

        /**
         * 国产 ROM 防拉起服务 / 关联启动弹窗可能使用的系统包名前缀（仅当该包无桌面图标时才豁免）。
         */
        private val SYSTEM_OVERLAY_PREFIXES = listOf(
            "com.android.",
            "com.google.android.permission",
            "com.oplus.",
            "com.coloros.",
            "com.heytap.",
            "com.miui.",
            "com.xiaomi.",
            "com.lbe.security.",
            "com.vivo.",
            "com.iqoo.",
            "com.bbk.",
            "com.huawei.",
            "com.hihonor.",
            "com.samsung.android."
        )
    }

    fun refreshDynamicExemptionsIfNeeded(force: Boolean = false) {
        val now = System.currentTimeMillis()
        if (!force && now - lastRefreshTimeMs < 60_000L && cachedSystemExemptPackages.isNotEmpty()) {
            return
        }
        val exempt = HashSet<String>(STATIC_SYSTEM_EXEMPT)

        // 1. 默认电话拨号器
        runCatching {
            val telecom = context.getSystemService(Context.TELECOM_SERVICE) as? TelecomManager
            telecom?.defaultDialerPackage?.let { exempt.add(it) }
        }

        // 2. 所有响应拨号意图的系统拨号应用
        runCatching {
            exempt.addAll(queryIntentPackages(Intent(Intent.ACTION_DIAL)))
        }

        // 3. 全部已启用的输入法
        runCatching {
            val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
            imm?.enabledInputMethodList?.forEach { info ->
                exempt.add(info.packageName)
            }
        }

        // 4. 动态解析桌面 Launcher 包名
        val launchers = runCatching {
            queryIntentPackages(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME))
        }.getOrDefault(emptySet())

        // 5. 动态缓存所有带桌面图标的可启动应用包名（用于区分“真实用户App”与“无图标底层系统服务如防拉起服务”）
        val launchable = runCatching {
            queryIntentPackages(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER))
        }.getOrDefault(emptySet())

        cachedSystemExemptPackages = exempt
        cachedLauncherPackages = launchers
        cachedLaunchableAppPackages = launchable
        lastRefreshTimeMs = now
    }

    private fun queryIntentPackages(intent: Intent): Set<String> {
        val pm = context.packageManager
        val list = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.queryIntentActivities(intent, PackageManager.ResolveInfoFlags.of(0))
        } else {
            @Suppress("DEPRECATION")
            pm.queryIntentActivities(intent, 0)
        }
        return list.mapNotNull { it.activityInfo?.packageName }.toSet()
    }

    fun isLauncherPackage(packageName: String): Boolean {
        refreshDynamicExemptionsIfNeeded()
        return packageName in cachedLauncherPackages
    }

    /**
     * 判断是否为无桌面图标的底层系统服务组件（例如 ColorOS「防拉起服务」、关联启动确认弹窗、系统分身选择器等）。
     * 注意：任何有桌面入口的应用（哪怕是系统预装的浏览器、相册、应用商店）都不属于此类，仍严格受白名单约束！
     */
    private fun isNonLaunchableSystemComponent(packageName: String): Boolean {
        if (packageName in cachedLaunchableAppPackages) return false
        if (packageName in cachedLauncherPackages) return false

        // 检查是否属于系统应用标志
        val isSystemApp = runCatching {
            val pm = context.packageManager
            val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getApplicationInfo(packageName, PackageManager.ApplicationInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                pm.getApplicationInfo(packageName, 0)
            }
            (info.flags and (ApplicationInfo.FLAG_SYSTEM or ApplicationInfo.FLAG_UPDATED_SYSTEM_APP)) != 0
        }.getOrNull()

        if (isSystemApp == true) return true

        // Android 11+ 包可见性限制下，未在 <queries> 声明的底层 OEM 系统服务 getApplicationInfo 可能抛出 NameNotFoundException，
        // 此时依据已知 OEM 系统前缀 + 非可启动 App 的双重条件放行（如防拉起服务）。
        if (isSystemApp == null) {
            return SYSTEM_OVERLAY_PREFIXES.any { prefix -> packageName.startsWith(prefix) }
        }
        return false
    }

    fun isMessagingVoipWindow(packageName: String, className: String?): Boolean {
        if (packageName !in MESSAGING_CALL_PACKAGES) return false
        val cls = className?.lowercase() ?: return false
        return VOIP_CLASS_KEYWORDS.any { keyword -> cls.contains(keyword) }
    }

    fun isAllowed(
        packageName: String,
        className: String?,
        userWhitelist: Set<String>,
        isActiveVoipGrace: Boolean = false
    ): Boolean {
        if (packageName.isBlank()) return true
        // 1. 本应用自身永远放行
        if (packageName == context.packageName) return true

        refreshDynamicExemptionsIfNeeded()

        // 2. 系统桌面在专注期间不放行（触发自动拉回 Settle 倒计时页）
        if (packageName in cachedLauncherPackages) return false

        // 3. 系统安全隐式豁免层（电话/紧急呼叫/输入法/SystemUI/权限框/国产厂商防拉起）
        if (packageName in cachedSystemExemptPackages) return true

        // 4. 用户勾选的白名单学习应用
        if (packageName in userWhitelist) return true

        // 5. 微信 / QQ 语音视频通话精细豁免
        if (isMessagingVoipWindow(packageName, className)) return true
        if (isActiveVoipGrace && packageName in MESSAGING_CALL_PACKAGES) {
            val cls = className?.lowercase().orEmpty()
            if (cls.contains("dialog") || cls.contains("popup") || cls.contains("float") || cls.contains("widget")) {
                return true
            }
        }

        // 6. 无桌面图标的底层系统服务组件（如 ColorOS 防拉起服务、应用跳转确认框、系统分享层等）自动放行
        if (isNonLaunchableSystemComponent(packageName)) return true

        return false
    }
}
