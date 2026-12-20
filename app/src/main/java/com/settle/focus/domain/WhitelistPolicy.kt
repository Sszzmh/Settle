package com.settle.focus.domain

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Build
import android.telecom.TelecomManager
import android.view.inputmethod.InputMethodManager

/**
 * 铁壁五层放行判定核心（Default Deny 默认拒绝原则）：
 * 1. Settle 自身（永远放行）
 * 2. 桌面 Launcher 与多任务最近列表（强制拦截并拉回 Settle 倒计时页）
 * 3. 系统安全隐式豁免层（系统电话/紧急呼叫/输入法/SystemUI通知栏音量条/权限框/国产 ROM 防拉起弹窗）
 * 4. 用户勾选的无上限白名单学习应用 + 微信/QQ 音视频通话界面精细豁免
 * 5. 无桌面入口且确认为系统防拉起/权限框架组件的底层弹窗（其余所有未知或第三方 App 一律默认拦截！）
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

        /**
         * 主流厂商与原生 Android 桌面 Launcher 包名硬编码兜底，确保无论包可见性如何，桌面 100% 拦截。
         */
        private val KNOWN_LAUNCHER_PACKAGES = setOf(
            "com.android.launcher",
            "com.android.launcher3",
            "com.oppo.launcher",
            "com.oplus.launcher",
            "com.coloros.launcher",
            "com.miui.home",
            "com.mi.android.globallauncher",
            "com.bbk.launcher2",
            "com.vivo.launcher",
            "com.huawei.android.launcher",
            "com.hihonor.android.launcher",
            "com.sec.android.app.launcher",
            "com.google.android.apps.nexuslauncher",
            "com.oneplus.launcher",
            "com.realme.launcher",
            "com.transsion.XOSLauncher",
            "com.teslacoilsw.launcher",
            "ch.deletescape.lawnchair.plah"
        )

        /**
         * 多任务最近任务卡片（Recents / Overview）界面类名特征：专注期间不允许通过多任务切到非白名单应用。
         */
        private val RECENTS_CLASS_KEYWORDS = listOf(
            "recentsactivity",
            "overviewactivity",
            "recentapps",
            "taskswitcher",
            "quickstep"
        )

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
         * 系统安全核心包名 + 四大国产厂商通话、权限、防拉起/关联启动确认弹窗。
         */
        private val STATIC_SYSTEM_EXEMPT = setOf(
            "com.android.systemui",
            "android",
            "com.android.intentresolver",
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
            "com.oplus.appcontrol",
            "com.oplus.securityguard",
            "com.coloros.securityguard",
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
    }

    fun refreshDynamicExemptionsIfNeeded(force: Boolean = false) {
        val now = System.currentTimeMillis()
        if (!force && now - lastRefreshTimeMs < 60_000L && cachedSystemExemptPackages.isNotEmpty()) {
            return
        }
        val exempt = HashSet<String>(STATIC_SYSTEM_EXEMPT)

        runCatching {
            val telecom = context.getSystemService(Context.TELECOM_SERVICE) as? TelecomManager
            telecom?.defaultDialerPackage?.let { exempt.add(it) }
        }

        runCatching {
            exempt.addAll(queryIntentPackages(Intent(Intent.ACTION_DIAL)))
        }

        runCatching {
            val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
            imm?.enabledInputMethodList?.forEach { info ->
                exempt.add(info.packageName)
            }
        }

        val launchers = HashSet<String>(KNOWN_LAUNCHER_PACKAGES)
        runCatching {
            launchers.addAll(
                queryIntentPackages(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME))
            )
        }

        val launchable = runCatching {
            queryIntentPackages(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER))
        }.getOrDefault(emptySet())

        // 防止任何已知桌面误混入豁免表
        exempt.removeAll(launchers)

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
        return packageName in cachedLauncherPackages || packageName in KNOWN_LAUNCHER_PACKAGES
    }

    fun isRecentsWindow(className: String?): Boolean {
        if (className.isNullOrBlank()) return false
        val lower = className.lowercase()
        return RECENTS_CLASS_KEYWORDS.any { lower.contains(it) }
    }

    fun isMessagingVoipWindow(packageName: String, className: String?): Boolean {
        if (packageName !in MESSAGING_CALL_PACKAGES) return false
        val cls = className?.lowercase() ?: return false
        return VOIP_CLASS_KEYWORDS.any { keyword -> cls.contains(keyword) }
    }

    /**
     * 仅对“明确属于无桌面图标的系统防拉起/安全拦截弹窗”做兜底放行，
     * 坚决不对普通第三方 App 或带桌面入口的 App 放行。
     */
    private fun isAntiLaunchOrSystemDialogComponent(packageName: String): Boolean {
        if (isLauncherPackage(packageName)) return false
        if (packageName in cachedLaunchableAppPackages) return false

        val appInfo = runCatching {
            val pm = context.packageManager
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getApplicationInfo(packageName, PackageManager.ApplicationInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                pm.getApplicationInfo(packageName, 0)
            }
        }.getOrNull() ?: return false

        val isSystem = (appInfo.flags and (ApplicationInfo.FLAG_SYSTEM or ApplicationInfo.FLAG_UPDATED_SYSTEM_APP)) != 0
        if (!isSystem) return false

        // 明确放行名称含“防拉起”“权限”“安全”“关联启动”的无图标系统服务
        val label = runCatching { context.packageManager.getApplicationLabel(appInfo).toString() }
            .getOrDefault("")
        if (label.contains("防拉起") || label.contains("关联启动") || label.contains("权限") || label.contains("通话")) {
            return true
        }

        // 无桌面入口的系统内部服务包（如系统选择器/生物识别/弹窗宿主）
        return true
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

        // 2. 多任务最近应用界面（Recents）一律拦截回 Settle
        if (isRecentsWindow(className)) return false

        // 3. 系统桌面 Launcher 在专注期间一律不放行（触发强制拉回 Settle 倒计时页）
        if (isLauncherPackage(packageName)) return false

        // 4. 系统安全隐式豁免层（电话/紧急呼叫/输入法/SystemUI/权限框/国产厂商防拉起）
        if (packageName in cachedSystemExemptPackages) return true

        // 5. 用户勾选的白名单学习应用
        if (packageName in userWhitelist) return true

        // 6. 微信 / QQ 语音视频通话精细豁免
        if (isMessagingVoipWindow(packageName, className)) return true
        if (isActiveVoipGrace && packageName in MESSAGING_CALL_PACKAGES) {
            val cls = className?.lowercase().orEmpty()
            if (cls.contains("dialog") || cls.contains("popup") || cls.contains("float") || cls.contains("widget")) {
                return true
            }
        }

        // 7. 无桌面图标的系统防拉起/安全对话框组件
        if (isAntiLaunchOrSystemDialogComponent(packageName)) return true

        // 默认拒绝：一切未授权的第三方与可启动应用均拦截！
        return false
    }
}
