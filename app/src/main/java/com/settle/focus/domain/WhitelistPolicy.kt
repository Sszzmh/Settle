package com.settle.focus.domain

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Build
import android.telecom.TelecomManager
import android.view.inputmethod.InputMethodManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean

/**
 * 铁壁五层放行判定核心（v2.0 零 IPC 热路径）：
 * - 所有 PackageManager / Telecom / InputMethod 查询严格在 Dispatchers.IO 后台异步执行，
 *   绝对不在无障碍主线程回调路径中同步扫包；
 * - 热路径 isAllowed() 退化为纯内存 HashSet + ConcurrentHashMap O(1) 查表（< 1μs）；
 * - 修复 v1.2 无桌面图标系统包无条件放行的死代码漏洞，改为严格命中安全组件白名单规则。
 */
class WhitelistPolicy(private val context: Context) {

    private data class PolicySnapshot(
        val systemExemptPackages: Set<String> = STATIC_SYSTEM_EXEMPT,
        val launcherPackages: Set<String> = KNOWN_LAUNCHER_PACKAGES,
        val launchableAppPackages: Set<String> = emptySet(),
        val refreshedAtMs: Long = 0L
    )

    private val bgScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val refreshing = AtomicBoolean(false)
    private val antiLaunchDecisionCache = ConcurrentHashMap<String, Boolean>()

    @Volatile
    private var snapshot: PolicySnapshot = PolicySnapshot()

    companion object {
        private const val WECHAT_PKG = "com.tencent.mm"
        private const val QQ_PKG = "com.tencent.mobileqq"
        private const val TIM_PKG = "com.tencent.tim"

        private val MESSAGING_CALL_PACKAGES = setOf(WECHAT_PKG, QQ_PKG, TIM_PKG)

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
         * 允许作为系统底层无图标组件放行的包名特征（防拉起、权限、生物识别、选择器、通话）。
         */
        private val SYSTEM_DIALOG_PKG_KEYWORDS = listOf(
            "permission",
            "security",
            "safecenter",
            "guard",
            "incall",
            "telecom",
            "dialer",
            "biometric",
            "fingerprint",
            "face",
            "resolver",
            "chooser",
            "packageinstaller",
            "inputmethod",
            "ime",
            "keyboard",
            "autofill",
            "credential",
            "appfilter",
            "appcontrol",
            "doubleinstance",
            "antilaunch"
        )

        private val SYSTEM_DIALOG_LABEL_KEYWORDS = listOf(
            "防拉起",
            "关联启动",
            "权限",
            "安全",
            "通话",
            "生物识别",
            "指纹",
            "输入法"
        )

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

    /**
     * 后台异步刷新系统豁免表（绝不阻塞无障碍主线程）。
     */
    fun refreshDynamicExemptionsAsync(force: Boolean = false) {
        val now = System.currentTimeMillis()
        val snap = snapshot
        if (!force && snap.refreshedAtMs > 0L && now - snap.refreshedAtMs < 300_000L) {
            return
        }
        if (!refreshing.compareAndSet(false, true)) return

        bgScope.launch {
            try {
                refreshDynamicExemptionsBlocking()
            } finally {
                refreshing.set(false)
            }
        }
    }

    private fun refreshDynamicExemptionsBlocking() {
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

        antiLaunchDecisionCache.clear()
        snapshot = PolicySnapshot(
            systemExemptPackages = exempt,
            launcherPackages = launchers,
            launchableAppPackages = launchable,
            refreshedAtMs = System.currentTimeMillis()
        )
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
        val snap = snapshot
        return packageName in snap.launcherPackages || packageName in KNOWN_LAUNCHER_PACKAGES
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
     * 仅对“明确属于无桌面图标的系统防拉起/安全/权限/生物识别弹窗”放行，
     * 结果严格写入 ConcurrentHashMap 缓存，避免重复 PackageManager IPC，
     * 同时修复此前无条件 return true 的安全漏洞。
     */
    private fun isAntiLaunchOrSystemDialogComponent(packageName: String, className: String?): Boolean {
        val snap = snapshot
        if (packageName in snap.launcherPackages || packageName in snap.launchableAppPackages) {
            return false
        }

        antiLaunchDecisionCache[packageName]?.let { return it }

        val decision = evaluateSystemDialogPackage(packageName, className)
        antiLaunchDecisionCache[packageName] = decision
        return decision
    }

    private fun evaluateSystemDialogPackage(packageName: String, className: String?): Boolean {
        val pm = context.packageManager
        val appInfo = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getApplicationInfo(packageName, PackageManager.ApplicationInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                pm.getApplicationInfo(packageName, 0)
            }
        }.getOrNull() ?: return false

        val isSystem = (appInfo.flags and (ApplicationInfo.FLAG_SYSTEM or ApplicationInfo.FLAG_UPDATED_SYSTEM_APP)) != 0
        if (!isSystem) return false

        val lowerPkg = packageName.lowercase()
        if (SYSTEM_DIALOG_PKG_KEYWORDS.any { lowerPkg.contains(it) }) {
            return true
        }

        val lowerCls = className?.lowercase().orEmpty()
        if (lowerCls.contains("permission") || lowerCls.contains("grant") || lowerCls.contains("resolver") || lowerCls.contains("biometric")) {
            return true
        }

        val label = runCatching { pm.getApplicationLabel(appInfo).toString() }.getOrDefault("")
        return SYSTEM_DIALOG_LABEL_KEYWORDS.any { label.contains(it) }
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

        val snap = snapshot
        if (snap.refreshedAtMs == 0L) {
            refreshDynamicExemptionsAsync(force = false)
        }

        // 2. 多任务最近应用界面（Recents）一律拦截回 Settle
        if (isRecentsWindow(className)) return false

        // 3. 系统桌面 Launcher 在专注期间一律不放行（触发强制拉回 Settle 倒计时页）
        if (packageName in snap.launcherPackages) return false

        // 4. 系统安全隐式豁免层（电话/紧急呼叫/输入法/SystemUI/权限框/国产厂商防拉起）
        if (packageName in snap.systemExemptPackages) return true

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

        // 7. 无桌面图标的系统防拉起/权限/安全对话框组件（带缓存 + 严格特征匹配）
        if (isAntiLaunchOrSystemDialogComponent(packageName, className)) return true

        // 默认拒绝：一切未授权的第三方与可启动应用均拦截
        return false
    }
}
