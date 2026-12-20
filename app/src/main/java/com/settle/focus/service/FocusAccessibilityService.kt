package com.settle.focus.service

import android.accessibilityservice.AccessibilityService
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityWindowInfo
import com.settle.focus.MainActivity
import com.settle.focus.SettleApplication
import com.settle.focus.domain.SessionStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.lang.ref.WeakReference

/**
 * Settle 铁壁无障碍专注守护服务：
 * 三重保障彻底杜绝国产 ROM（ColorOS/HyperOS/OriginOS/MagicOS）与 Android 14/15 的后台拉起限制：
 * 1. 全屏无障碍护盾浮层（TYPE_ACCESSIBILITY_OVERLAY）：100% 免疫 BAL 限制，秒挡桌面与非白名单 App；
 * 2. 息屏/解锁监听（ACTION_SCREEN_OFF / ACTION_USER_PRESENT）：每次息屏再解锁（非通话时）必先进入倒计时；
 * 3. 双事件监听（TYPE_WINDOW_STATE_CHANGED | TYPE_WINDOWS_CHANGED）+ 亮屏专注态 750ms 低功耗前台巡检，
 *    彻底解决全面屏上滑退出倒计时页、退出白名单 App 回桌面、多任务卡片切应用等所有逃逸场景。
 */
class FocusAccessibilityService : AccessibilityService() {

    companion object {
        @Volatile
        var isServiceConnected: Boolean = false
            private set

        @Volatile
        var lastBlockedAppLabel: String? = null
            private set

        @Volatile
        var lastBlockedTimestampMs: Long = 0L
            private set

        @Volatile
        private var lastVoipActiveElapsedMs: Long = 0L

        @Volatile
        private var lastWhitelistLaunchElapsedMs: Long = 0L

        @Volatile
        private var activeInstance: WeakReference<FocusAccessibilityService>? = null

        fun clearBlockedNotice() {
            lastBlockedAppLabel = null
        }

        fun markLaunchingWhitelistedApp() {
            lastWhitelistLaunchElapsedMs = SystemClock.elapsedRealtime()
            activeInstance?.get()?.hideShieldOnMainThread()
        }

        fun onSettleMainResumed() {
            activeInstance?.get()?.let { svc ->
                svc.requireReturnToMainAfterUnlock = false
                svc.hideShieldOnMainThread()
            }
        }

        /**
         * 当用户尝试从倒计时页按 Home / 上滑手势退出时（且并非点击白名单应用跳转），
         * 120ms 后立即校验前台窗口，若是桌面/多任务/非白名单应用则瞬间拉回倒计时页。
         */
        fun onFocusScreenPaused() {
            val instance = activeInstance?.get() ?: return
            instance.schedulePostPauseGuardCheck()
        }

        fun isCurrentlyInVoipCall(): Boolean {
            return (SystemClock.elapsedRealtime() - lastVoipActiveElapsedMs) < VOIP_GRACE_WINDOW_MS
        }

        private const val REDIRECT_DEBOUNCE_MS = 450L
        private const val VOIP_GRACE_WINDOW_MS = 12_000L
        private const val WHITELIST_LAUNCH_GRACE_MS = 2_200L
        private const val WATCHDOG_INTERVAL_MS = 750L
    }

    private val mainHandler = Handler(Looper.getMainLooper())
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private var shieldOverlay: FocusShieldOverlay? = null
    private var lastActivityLaunchElapsedMs: Long = 0L
    private var screenReceiverRegistered = false
    private var pendingReturnAfterUnlock = false
    @Volatile
    private var requireReturnToMainAfterUnlock = false

    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            val app = application as? SettleApplication ?: return
            when (intent.action) {
                Intent.ACTION_SCREEN_OFF -> {
                    if (app.sessionManager.isFocusActive()) {
                        pendingReturnAfterUnlock = true
                    }
                }
                Intent.ACTION_USER_PRESENT -> {
                    if (!app.sessionManager.isFocusActive()) {
                        pendingReturnAfterUnlock = false
                        hideShieldOnMainThread()
                        return
                    }
                    // 通话响铃或通话中绝对不抢占通话界面
                    if (isPhoneOrVoipCallActive()) {
                        pendingReturnAfterUnlock = false
                        hideShieldOnMainThread()
                        return
                    }
                    pendingReturnAfterUnlock = false
                    requireReturnToMainAfterUnlock = true
                    // 息屏解锁后强制直接回到倒计时（即使息屏前在白名单 App，解锁也第一时间进倒计时）
                    enforceReturnToSettle(
                        blockedPackage = null,
                        reasonText = "解锁已回到专注倒计时",
                        sendHomeFirst = !MainActivity.isInForeground,
                        forceShowShield = !MainActivity.isInForeground
                    )
                }
                Intent.ACTION_SCREEN_ON -> {
                    if (app.sessionManager.isFocusActive() && pendingReturnAfterUnlock && !isPhoneOrVoipCallActive()) {
                        // 某些设备无锁屏密码直接亮屏即进入桌面，提前准备好倒计时页
                        mainHandler.postDelayed({
                            if (pendingReturnAfterUnlock && isDeviceInteractive() && app.sessionManager.isFocusActive() && !isPhoneOrVoipCallActive()) {
                                val topPkg = resolveForegroundApplicationPackage()
                                if (topPkg != packageName) {
                                    pendingReturnAfterUnlock = false
                                    enforceReturnToSettle(
                                        blockedPackage = null,
                                        reasonText = "亮屏自动回到专注倒计时",
                                        sendHomeFirst = false,
                                        forceShowShield = true
                                    )
                                }
                            }
                        }, 300L)
                    }
                }
            }
        }
    }

    private val watchdogRunnable = object : Runnable {
        override fun run() {
            try {
                runGuardianCheck()
            } finally {
                if (isServiceConnected) {
                    mainHandler.postDelayed(this, WATCHDOG_INTERVAL_MS)
                }
            }
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        isServiceConnected = true
        activeInstance = WeakReference(this)

        val app = application as? SettleApplication
        app?.whitelistPolicy?.refreshDynamicExemptionsIfNeeded(force = true)

        shieldOverlay = FocusShieldOverlay(this) {
            // 用户主动点击护盾上的按钮 → 由前台可见窗口发起 startActivity，100% 绕过 BAL 限制！
            launchSettleMainActivity(blockedLabel = lastBlockedAppLabel)
        }

        registerScreenReceiver()
        mainHandler.removeCallbacks(watchdogRunnable)
        mainHandler.postDelayed(watchdogRunnable, WATCHDOG_INTERVAL_MS)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        val type = event.eventType
        if (type != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED &&
            type != AccessibilityEvent.TYPE_WINDOWS_CHANGED
        ) {
            return
        }

        val app = application as? SettleApplication ?: return
        val sessionManager = app.sessionManager
        val snap = sessionManager.snapshot.value

        if (!sessionManager.isFocusActive()) {
            hideShieldOnMainThread()
            if (snap.status == SessionStatus.RUNNING) {
                serviceScope.launch { sessionManager.completeIfExpiredOrForce(forceComplete = false) }
            }
            return
        }

        if (type == AccessibilityEvent.TYPE_WINDOWS_CHANGED) {
            // 全面屏上滑退出倒计时或退出白名单回桌面时，往往只发 TYPE_WINDOWS_CHANGED
            evaluateCurrentTopWindow(fromWatchdog = false)
            return
        }

        val pkg = event.packageName?.toString().orEmpty()
        val cls = event.className?.toString()
        if (pkg.isBlank()) return

        // Settle 的 MainActivity 真正回到前台 → 立即隐藏护盾浮层
        if (pkg == packageName) {
            if (MainActivity.isInForeground) {
                hideShieldOnMainThread()
            }
            return
        }

        val policy = app.whitelistPolicy
        val nowElapsed = SystemClock.elapsedRealtime()

        // 微信 / QQ 音视频来电与通话窗口 → 刷新豁免期并隐藏护盾
        if (policy.isMessagingVoipWindow(pkg, cls)) {
            lastVoipActiveElapsedMs = nowElapsed
            hideShieldOnMainThread()
            return
        }
        val inVoipGrace = (nowElapsed - lastVoipActiveElapsedMs) < VOIP_GRACE_WINDOW_MS

        if (isTransientSystemClass(cls)) return

        val whitelist = snap.sessionWhitelist
        val allowed = policy.isAllowed(
            packageName = pkg,
            className = cls,
            userWhitelist = whitelist,
            isActiveVoipGrace = inVoipGrace
        )

        if (!allowed) {
            val inLaunchGrace = (nowElapsed - lastWhitelistLaunchElapsedMs) < WHITELIST_LAUNCH_GRACE_MS
            if (inLaunchGrace && !policy.isLauncherPackage(pkg) && !policy.isRecentsWindow(cls) && isDialogLikeWindow(cls)) {
                return
            }

            val isLauncherOrRecents = policy.isLauncherPackage(pkg) || policy.isRecentsWindow(cls)
            val blockedPkg = if (isLauncherOrRecents) null else pkg
            val reason = if (isLauncherOrRecents) {
                "专注进行中 · 请在 Settle 内打开白名单应用"
            } else {
                val label = app.installedAppsRepository.getAppLabel(pkg)
                "专注中，暂不开放 $label"
            }

            enforceReturnToSettle(
                blockedPackage = blockedPkg,
                reasonText = reason,
                sendHomeFirst = !isLauncherOrRecents,
                forceShowShield = true
            )
            return
        }

        // 若切到了合法白名单应用或电话，收起护盾（但检查分屏/小窗是否有非白名单逃逸）
        if (pkg in whitelist || pkg.contains("incall") || pkg.contains("telecom") || pkg.contains("dialer")) {
            hideShieldOnMainThread()
        }
        checkMultiWindowEscape(whitelist, inVoipGrace)
    }

    /**
     * 亮屏专注态 750ms 低功耗前台巡检：
     * 专门兜底全面屏手势回桌面、从白名单 App 退出回桌面、息屏解锁残留桌面、多任务停留等所有漏事件场景。
     */
    private fun runGuardianCheck() {
        val app = application as? SettleApplication ?: return
        val sessionManager = app.sessionManager
        val snap = sessionManager.snapshot.value

        if (!sessionManager.isFocusActive()) {
            hideShieldOnMainThread()
            if (snap.status == SessionStatus.RUNNING) {
                serviceScope.launch { sessionManager.completeIfExpiredOrForce(forceComplete = false) }
            }
            return
        }

        val remainingMs = sessionManager.computeRemainingMs(snap)
        shieldOverlay?.updateTimer(remainingMs)

        // 息屏状态下不做窗口扫描，零额外耗电
        if (!isDeviceInteractive()) return
        // 通话中绝不干扰
        if (isPhoneOrVoipCallActive()) {
            hideShieldOnMainThread()
            return
        }

        evaluateCurrentTopWindow(fromWatchdog = true)
    }

    private fun schedulePostPauseGuardCheck() {
        mainHandler.postDelayed({
            val app = application as? SettleApplication ?: return@postDelayed
            if (!app.sessionManager.isFocusActive()) return@postDelayed
            if (MainActivity.isInForeground) return@postDelayed
            if (!isDeviceInteractive() || isPhoneOrVoipCallActive()) return@postDelayed

            val nowElapsed = SystemClock.elapsedRealtime()
            val inLaunchGrace = (nowElapsed - lastWhitelistLaunchElapsedMs) < WHITELIST_LAUNCH_GRACE_MS
            if (inLaunchGrace) return@postDelayed

            val topPkg = resolveForegroundApplicationPackage()
            val snap = app.sessionManager.snapshot.value
            val inVoipGrace = (nowElapsed - lastVoipActiveElapsedMs) < VOIP_GRACE_WINDOW_MS
            val allowed = topPkg != null && topPkg != packageName && app.whitelistPolicy.isAllowed(
                packageName = topPkg,
                className = null,
                userWhitelist = snap.sessionWhitelist,
                isActiveVoipGrace = inVoipGrace
            )
            if (!allowed) {
                enforceReturnToSettle(
                    blockedPackage = if (topPkg != null && !app.whitelistPolicy.isLauncherPackage(topPkg) && topPkg != packageName) topPkg else null,
                    reasonText = "专注进行中 · 无法退出倒计时界面",
                    sendHomeFirst = false,
                    forceShowShield = true
                )
            }
        }, 160L)
    }

    private fun evaluateCurrentTopWindow(fromWatchdog: Boolean) {
        val app = application as? SettleApplication ?: return
        val snap = app.sessionManager.snapshot.value
        if (!app.sessionManager.isFocusActive()) return

        if (MainActivity.isInForeground) {
            hideShieldOnMainThread()
            return
        }

        // 息屏解锁强制回倒计时锁未解除前，绝不因底层是白名单应用而撤掉护盾，直到真正进入 Settle 倒计时页
        if (requireReturnToMainAfterUnlock && !MainActivity.isInForeground) {
            enforceReturnToSettle(
                blockedPackage = null,
                reasonText = "解锁已回到专注倒计时",
                sendHomeFirst = false,
                forceShowShield = true,
                allowAutoStartActivity = !fromWatchdog || !(shieldOverlay?.isShowing ?: false)
            )
            return
        }

        val topPkg = resolveForegroundApplicationPackage() ?: return
        if (topPkg == packageName) {
            // 只有在 MainActivity 确实位于前台时才认为在 Settle 界面内；防止护盾浮层自身被误判
            if (MainActivity.isInForeground) {
                hideShieldOnMainThread()
            }
            return
        }

        val policy = app.whitelistPolicy
        val nowElapsed = SystemClock.elapsedRealtime()
        val inVoipGrace = (nowElapsed - lastVoipActiveElapsedMs) < VOIP_GRACE_WINDOW_MS
        val inLaunchGrace = (nowElapsed - lastWhitelistLaunchElapsedMs) < WHITELIST_LAUNCH_GRACE_MS

        val allowed = policy.isAllowed(
            packageName = topPkg,
            className = null,
            userWhitelist = snap.sessionWhitelist,
            isActiveVoipGrace = inVoipGrace
        )

        if (!allowed) {
            if (inLaunchGrace && !policy.isLauncherPackage(topPkg)) return

            val isLauncher = policy.isLauncherPackage(topPkg)
            val reason = if (isLauncher) {
                "专注进行中 · 请在 Settle 内打开白名单应用"
            } else {
                val label = app.installedAppsRepository.getAppLabel(topPkg)
                "专注中，暂不开放 $label"
            }
            enforceReturnToSettle(
                blockedPackage = if (isLauncher) null else topPkg,
                reasonText = reason,
                sendHomeFirst = !isLauncher,
                forceShowShield = true,
                allowAutoStartActivity = !fromWatchdog || !(shieldOverlay?.isShowing ?: false)
            )
        } else {
            // 白名单应用正常运行，确保护盾隐藏，但仍查多窗口逃逸
            if (topPkg in snap.sessionWhitelist) {
                hideShieldOnMainThread()
            }
            checkMultiWindowEscape(snap.sessionWhitelist, inVoipGrace)
        }
    }

    /**
     * 解析当前屏幕最顶层真实活跃的应用包名（排除系统状态栏/输入法/Settle 自身的无障碍浮层）。
     */
    private fun resolveForegroundApplicationPackage(): String? {
        val allWindows = runCatching { windows }.getOrNull()
        if (!allWindows.isNullOrEmpty()) {
            // 优先找当前获得焦点且类型为 TYPE_APPLICATION 的最顶层窗口
            val focusedApp = allWindows
                .filter { it.type == AccessibilityWindowInfo.TYPE_APPLICATION && it.isFocused }
                .maxByOrNull { it.layer }
            val focusedPkg = runCatching { focusedApp?.root?.packageName?.toString() }.getOrNull()
            if (!focusedPkg.isNullOrBlank()) return focusedPkg

            // 退而求其次找 layer 最高的可见 TYPE_APPLICATION 窗口
            val topApp = allWindows
                .filter { it.type == AccessibilityWindowInfo.TYPE_APPLICATION }
                .maxByOrNull { it.layer }
            val topPkg = runCatching { topApp?.root?.packageName?.toString() }.getOrNull()
            if (!topPkg.isNullOrBlank()) return topPkg
        }
        return runCatching { rootInActiveWindow?.packageName?.toString() }.getOrNull()
    }

    private fun checkMultiWindowEscape(
        whitelist: Set<String>,
        inVoipGrace: Boolean
    ) {
        val app = application as? SettleApplication ?: return
        val policy = app.whitelistPolicy
        val currentWindows = runCatching { windows }.getOrNull() ?: return

        for (win in currentWindows) {
            if (win.type != AccessibilityWindowInfo.TYPE_APPLICATION) continue
            val rootPkg = runCatching { win.root?.packageName?.toString() }.getOrNull() ?: continue
            if (rootPkg.isBlank() || rootPkg == packageName) continue
            if (policy.isLauncherPackage(rootPkg)) continue

            val allowed = policy.isAllowed(
                packageName = rootPkg,
                className = null,
                userWhitelist = whitelist,
                isActiveVoipGrace = inVoipGrace
            )
            if (!allowed) {
                val label = app.installedAppsRepository.getAppLabel(rootPkg)
                enforceReturnToSettle(
                    blockedPackage = rootPkg,
                    reasonText = "专注中，暂不开放 $label",
                    sendHomeFirst = true,
                    forceShowShield = true
                )
                return
            }
        }
    }

    /**
     * 核心三连击驱离与拉回：
     * 1. 对非白名单应用先执行 GLOBAL_ACTION_HOME 踢回后台；
     * 2. 立刻在顶层渲染全屏无障碍倒计时护盾（100% 免疫 Android 14/15 BAL 静默丢弃！）；
     * 3. 同步尝试拉起 MainActivity 倒计时页（成功则自动收起护盾，失败则护盾牢牢守住屏幕）。
     */
    private fun enforceReturnToSettle(
        blockedPackage: String?,
        reasonText: String,
        sendHomeFirst: Boolean,
        forceShowShield: Boolean,
        allowAutoStartActivity: Boolean = true
    ) {
        val app = application as? SettleApplication ?: return
        val remainingMs = app.sessionManager.computeRemainingMs()
        if (remainingMs <= 0L) {
            hideShieldOnMainThread()
            return
        }

        if (blockedPackage != null) {
            lastBlockedAppLabel = app.installedAppsRepository.getAppLabel(blockedPackage)
            lastBlockedTimestampMs = System.currentTimeMillis()
        } else {
            lastBlockedAppLabel = null
        }

        if (sendHomeFirst) {
            performGlobalAction(GLOBAL_ACTION_HOME)
        }

        if (forceShowShield) {
            mainHandler.post {
                if (app.sessionManager.isFocusActive()) {
                    shieldOverlay?.showOrUpdate(
                        remainingMs = app.sessionManager.computeRemainingMs(),
                        reasonText = reasonText
                    )
                }
            }
        }

        val nowElapsed = SystemClock.elapsedRealtime()
        if (allowAutoStartActivity && (nowElapsed - lastActivityLaunchElapsedMs) >= REDIRECT_DEBOUNCE_MS) {
            lastActivityLaunchElapsedMs = nowElapsed
            launchSettleMainActivity(blockedLabel = lastBlockedAppLabel)
        }
    }

    private fun launchSettleMainActivity(blockedLabel: String?) {
        val intent = Intent(this, MainActivity::class.java).apply {
            addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_REORDER_TO_FRONT or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP
            )
            putExtra(MainActivity.EXTRA_FROM_UNLOCK_OR_GUARD, true)
            if (!blockedLabel.isNullOrBlank()) {
                putExtra(MainActivity.EXTRA_BLOCKED_APP_LABEL, blockedLabel)
            }
        }
        runCatching {
            startActivity(intent)
        }
    }

    private fun hideShieldOnMainThread() {
        mainHandler.post {
            shieldOverlay?.dismiss()
        }
    }

    private fun isDeviceInteractive(): Boolean {
        val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return true
        return pm.isInteractive
    }

    private fun isPhoneOrVoipCallActive(): Boolean {
        if (isCurrentlyInVoipCall()) return true
        val am = getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return false
        val mode = am.mode
        return mode == AudioManager.MODE_RINGTONE ||
            mode == AudioManager.MODE_IN_CALL ||
            mode == AudioManager.MODE_IN_COMMUNICATION
    }

    private fun registerScreenReceiver() {
        if (screenReceiverRegistered) return
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_USER_PRESENT)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(screenReceiver, filter, Context.RECEIVER_EXPORTED)
        } else {
            @Suppress("UnspecifiedRegisterReceiverFlag")
            registerReceiver(screenReceiver, filter)
        }
        screenReceiverRegistered = true
    }

    private fun isTransientSystemClass(className: String?): Boolean {
        if (className.isNullOrBlank()) return false
        val lower = className.lowercase()
        return lower.contains("toast") ||
            lower.contains("volumedialog") ||
            lower.contains("inputmethod") ||
            lower.contains("resolveractivity") ||
            lower.contains("chooseractivity")
    }

    private fun isDialogLikeWindow(className: String?): Boolean {
        if (className.isNullOrBlank()) return false
        val lower = className.lowercase()
        return lower.contains("dialog") ||
            lower.contains("alert") ||
            lower.contains("bottomsheet") ||
            lower.contains("confirm") ||
            lower.contains("intercept")
    }

    override fun onInterrupt() {
        // No-op
    }

    override fun onUnbind(intent: Intent?): Boolean {
        cleanup()
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        cleanup()
        super.onDestroy()
    }

    private fun cleanup() {
        isServiceConnected = false
        activeInstance = null
        mainHandler.removeCallbacks(watchdogRunnable)
        hideShieldOnMainThread()
        if (screenReceiverRegistered) {
            runCatching { unregisterReceiver(screenReceiver) }
            screenReceiverRegistered = false
        }
        serviceScope.cancel()
    }
}
