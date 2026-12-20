package com.settle.focus.domain

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.telecom.TelecomManager
import android.view.inputmethod.InputMethodManager

/**
 * 四层放行判定核心：
 * 1. Settle 自身（永远放行）
 * 2. 系统安全隐式豁免层（系统电话/紧急呼叫/输入法/SystemUI/权限弹窗/系统文档选择器，适配小米/OPPO/vivo/华为荣耀）
 * 3. 微信 / QQ 音视频来电与通话窗口精细豁免（即使微信/QQ不在白名单内，来电与通话界面必须 100% 放行）
 * 4. 用户勾选的无上限白名单学习应用（保证白名单应用及自身悬浮窗/画中画正常使用）
 *
 * 注意：在专注期间，系统桌面（Launcher）不被放行——回到桌面会自动拉回 Settle 倒计时页，
 * 让用户仅在 Settle 倒计时界面内选择白名单应用打开。
 */
class WhitelistPolicy(private val context: Context) {

    @Volatile
    private var cachedSystemExemptPackages: Set<String> = emptySet()

    @Volatile
    private var cachedLauncherPackages: Set<String> = emptySet()

    @Volatile
    private var lastRefreshTimeMs: Long = 0L

    companion object {
        private const val WECHAT_PKG = "com.tencent.mm"
        private const val QQ_PKG = "com.tencent.mobileqq"
        private const val TIM_PKG = "com.tencent.tim"

        private val MESSAGING_CALL_PACKAGES = setOf(WECHAT_PKG, QQ_PKG, TIM_PKG)

        /**
         * 微信与 QQ 语音/视频来电与通话界面的 Activity / 窗口类名特征。
         * 只放行通话界面与通话小窗，不放行普通聊天、朋友圈、视频号等页面。
         */
        private val VOIP_CLASS_KEYWORDS = listOf(
            // 微信语音/视频来电、通话页、多方通话、通话悬浮窗
            "voip",
            "multitalk",
            "videoactivity",
            "videocall",
            "audiocall",
            "talkroom",
            // QQ / TIM 语音与视频来电、通话页
            "avactivity",
            "videoinvite",
            "qav",
            "gaudio",
            "avgame",
            "callactivity"
        )

        /**
         * 系统安全核心包名 + 四大国产厂商（小米/OPPO/vivo/华为荣耀）通话与核心系统组件兜底。
         */
        private val STATIC_SYSTEM_EXEMPT = setOf(
            // SystemUI、锁屏、通知栏、音量条、分屏框架
            "com.android.systemui",
            "android",
            // 权限授权框与系统文档/图片选择器（白名单应用打开文件/申请权限必需）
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
            // 小米 HyperOS / MIUI 通话、权限、安全核心
            "com.miui.securitycenter",
            "com.lbe.security.miui",
            "com.miui.incallui",
            "com.xiaomi.misettings",
            // OPPO / 一加 ColorOS 通话与权限
            "com.oplus.incallui",
            "com.coloros.incallui",
            "com.oplus.securitypermission",
            "com.coloros.securitypermission",
            "com.oplus.safecenter",
            // vivo / iQOO OriginOS 通话与权限
            "com.vivo.incallui",
            "com.android.incallui.vivo",
            "com.vivo.permissionmanager",
            "com.iqoo.secure",
            // 华为 / 荣耀 HarmonyOS / MagicOS 通话与权限
            "com.huawei.incallui",
            "com.hihonor.incallui",
            "com.huawei.contacts",
            "com.hihonor.contacts",
            "com.huawei.systemmanager",
            "com.hihonor.systemmanager",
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

        // 1. 默认电话拨号器
        runCatching {
            val telecom = context.getSystemService(Context.TELECOM_SERVICE) as? TelecomManager
            telecom?.defaultDialerPackage?.let { exempt.add(it) }
        }

        // 2. 所有响应拨号意图的系统拨号应用
        runCatching {
            val dialIntent = Intent(Intent.ACTION_DIAL)
            val dialers = queryIntentPackages(dialIntent)
            exempt.addAll(dialers)
        }

        // 3. 全部已启用的输入法（保证在白名单学习应用里打字绝不被拦）
        runCatching {
            val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
            imm?.enabledInputMethodList?.forEach { info ->
                exempt.add(info.packageName)
            }
        }

        // 4. 动态解析桌面 Launcher 包名（专注期间识别到回桌面，立即拉回 Settle 倒计时页）
        val launchers = runCatching {
            val homeIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
            queryIntentPackages(homeIntent)
        }.getOrDefault(emptySet())

        cachedSystemExemptPackages = exempt
        cachedLauncherPackages = launchers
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
     * 判断当前微信/QQ 窗口是否属于语音或视频通话界面。
     */
    fun isMessagingVoipWindow(packageName: String, className: String?): Boolean {
        if (packageName !in MESSAGING_CALL_PACKAGES) return false
        val cls = className?.lowercase() ?: return false
        return VOIP_CLASS_KEYWORDS.any { keyword -> cls.contains(keyword) }
    }

    /**
     * 核心放行判定：
     * @param packageName 当前窗口包名
     * @param className 当前窗口类名（用于微信/QQ通话精细放行）
     * @param userWhitelist 本次专注允许的白名单包名集合
     * @param isActiveVoipGrace 是否正处于微信/QQ通话活跃豁免窗口中
     */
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

        // 3. 系统安全隐式豁免层（电话/紧急呼叫/输入法/SystemUI/权限框）
        if (packageName in cachedSystemExemptPackages) return true

        // 4. 用户勾选的白名单学习应用
        if (packageName in userWhitelist) return true

        // 5. 微信 / QQ 语音视频通话精细豁免（即使不在白名单也必须能接听）
        if (isMessagingVoipWindow(packageName, className)) return true
        if (isActiveVoipGrace && packageName in MESSAGING_CALL_PACKAGES) {
            // 通话过程中微信/QQ 弹出的系统对话框或小窗过渡，避免误踢出通话
            val cls = className?.lowercase().orEmpty()
            if (cls.contains("dialog") || cls.contains("popup") || cls.contains("float") || cls.contains("widget")) {
                return true
            }
        }

        return false
    }
}
