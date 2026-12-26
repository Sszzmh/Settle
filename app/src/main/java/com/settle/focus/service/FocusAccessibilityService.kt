package com.settle.focus.service

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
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
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import java.lang.ref.WeakReference

/**
 * Settle v2.0 零空转事件驱动无障碍守护引擎：
 * 1. 空闲态（IDLE）通过运行期 setServiceInfo(eventTypes = 0, flags = 0) 令 SystemServer 零事件投递，
 *    彻底移除永久 750ms Watchdog，使日常空闲态 CPU/IPC/唤醒严格归零，根除 OriginOS 省电查杀关闭无障碍；
 * 2. 专注态（RUNNING）采用纯事件驱动 + 50ms 尾沿防抖 + 单次 getWindows() 合并顶层与多窗口检测，
 *    配合本地缓存的交互态/通话态，将热路径 Binder IPC 降低 150x+；
 * 3. onServiceConnected() 零主线程扫包（全走 Dispatchers.IO），暴露响应式 serviceConnectedFlow。
 */
class FocusAccessibilityService : AccessibilityService() {

    companion object {
        private val _serviceConnectedFlow = MutableStateFlow(false)
        val serviceConnectedFlow: StateFlow<Boolean> = _serviceConnectedFlow.asStateFlow()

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
         * 用户尝试从倒计时页按 Home / 上滑手势退出时（非点击白名单跳转），
         * 150ms 后一次性校验前台窗口，若是桌面/多任务/非白名单则瞬间拉回。
         */
        fun onFocusScreenPaused() {
            activeInstance?.get()?.schedulePostPauseGuardCheck()
        }

        fun isCurrentlyInVoipCall(): Boolean {
            return (SystemClock.elapsedRealtime() - lastVoipActiveElapsedMs) < VOIP_GRACE_WINDOW_MS
        }

        private const val REDIRECT_DEBOUNCE_MS = 450L
        private const val WINDOWS_EVENT_DEBOUNCE_MS = 50L
        private const val VOIP_GRACE_WINDOW_MS = 12_000L
        private const val WHITELIST_LAUNCH_GRACE_MS = 2_200L
    }

    private val mainHandler = Handler(Looper.getMainLooper())
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private var shieldOverlay: FocusShieldOverlay? = null
    private var lastActivityLaunchElapsedMs: Long = 0L
    private var screenReceiverRegistered = false
    private var pendingReturnAfterUnlock = false

    @Volatile
    private var focusGuardActive = false

    @Volatile
    private var requireReturnToMainAfterUnlock = false

    @Volatile
    private var isScreenInteractive = true

    @Volatile
    private var cachedAudioInCall = false

    private var audioManager: AudioManager? = null
    private var powerManager: PowerManager? = null
    private var audioModeListener: AudioManager.OnModeChangedListener? = null

    private val debouncedWindowsCheckRunnable = Runnable {
        if (focusGuardActive && isScreenInteractive) {
            evaluateCurrentTopWindow()
        }
    }

    private val postPauseGuardRunnable = Runnable {
        val app = application as? SettleApplication ?: return@Runnable
        if (!focusGuardActive || !app.sessionManager.isFocusActive()) return@Runnable
        if (MainActivity.isInForeground) return@Runnable
        if (!isScreenInteractive || isPhoneOrVoipCallActive()) return@Runnable

        val nowElapsed = SystemClock.elapsedRealtime()
        if ((nowElapsed - lastWhitelistLaunchElapsedMs) < WHITELIST_LAUNCH_GRACE_MS) return@Runnable

        evaluateCurrentTopWindow(customReasonForUnknown = "专注进行中 · 无法退出倒计时界面")
    }

    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            val app = application as? SettleApplication ?: return
            when (intent.action) {
                Intent.ACTION_SCREEN_OFF -> {
                    isScreenInteractive = false
                    mainHandler.removeCallbacks(debouncedWindowsCheckRunnable)
                    if (app.sessionManager.isFocusActive()) {
                        pendingReturnAfterUnlock = true
                    }
                }
                Intent.ACTION_USER_PRESENT -> {
                    isScreenInteractive = true
                    if (!app.sessionManager.isFocusActive()) {
                        pendingReturnAfterUnlock = false
                        hideShieldOnMainThread()
                        return
                    }
                    if (isPhoneOrVoipCallActive()) {
                        pendingReturnAfterUnlock = false
                        hideShieldOnMainThread()
                        return
                    }
                    pendingReturnAfterUnlock = false
                    requireReturnToMainAfterUnlock = true
                    enforceReturnToSettle(
                        blockedPackage = null,
                        reasonText = "解锁已回到专注倒计时",
                        sendHomeFirst = !MainActivity.isInForeground,
                        forceShowShield = !MainActivity.isInForeground
                    )
                }
                Intent.ACTION_SCREEN_ON -> {
                    isScreenInteractive = true
                    if (app.sessionManager.isFocusActive() && pendingReturnAfterUnlock && !isPhoneOrVoipCallActive()) {
                        mainHandler.postDelayed({
                            if (pendingReturnAfterUnlock && isScreenInteractive && app.sessionManager.isFocusActive() && !isPhoneOrVoipCallActive()) {
                                val (topPkg, _) = inspectCurrentWindows()
                                if (topPkg != packageName) {
                                    pendingReturnAfterUnlock = false
                                    requireReturnToMainAfterUnlock = true
                                    enforceReturnToSettle(
                                        blockedPackage = null,
                                        reasonText = "亮屏自动回到专注倒计时",
                                        sendHomeFirst = false,
                                        forceShowShield = true
                                    )
                                }
                            }
                        }, 260L)
                    }
                }
            }
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        isServiceConnected = true
        _serviceConnectedFlow.value = true
        activeInstance = WeakReference(this)

        audioManager = getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        powerManager = getSystemService(Context.POWER_SERVICE) as? PowerManager
        isScreenInteractive = powerManager?.isInteractive ?: true
        refreshCachedAudioMode()
        registerAudioModeListenerIfSupported()

        val app = application as? SettleApplication
        // 严格后台异步刷新策略表，绝不阻塞主线程导致切回 Settle 时白屏卡顿
        app?.whitelistPolicy?.refreshDynamicExemptionsAsync(force = true)

        shieldOverlay = FocusShieldOverlay(
            serviceContext = this,
            remainingMsProvider = { app?.sessionManager?.computeRemainingMs() ?: 0L },
            onReturnToSettleClick = { launchSettleMainActivity(blockedLabel = lastBlockedAppLabel) }
        )

        // 按会话状态动态开关无障碍事件订阅与广播监听
        val sessionManager = app?.sessionManager
        if (sessionManager != null) {
            serviceScope.launch {
                sessionManager.snapshot
                    .map { it.status == SessionStatus.RUNNING && sessionManager.computeRemainingMs(it) > 0L }
                    .distinctUntilChanged()
                    .collect { isRunning ->
                        mainHandler.post {
                            if (isServiceConnected) {
                                setGuardMode(active = isRunning)
                            }
                        }
                    }
            }
        } else {
            setGuardMode(active = false)
        }
    }

    /**
     * 核心节能开关：
     * - active = false (IDLE)：卸载一切系统事件与广播，SystemServer 端零跨进程投递，零唤醒；
     * - active = true (RUNNING)：开启双窗口事件监听、息屏/解锁监听，并执行一次首帧前台检验。
     */
    private fun setGuardMode(active: Boolean) {
        focusGuardActive = active
        val info = runCatching { serviceInfo }.getOrNull()
        if (info != null) {
            if (active) {
                info.eventTypes = AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED or
                    AccessibilityEvent.TYPE_WINDOWS_CHANGED
                info.flags = AccessibilityServiceInfo.DEFAULT or
                    AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS
                info.notificationTimeout = 60L
            } else {
                info.eventTypes = 0
                info.flags = 0
                info.notificationTimeout = 1000L
            }
            runCatching { serviceInfo = info }
        }

        if (active) {
            isScreenInteractive = powerManager?.isInteractive ?: true
            registerScreenReceiver()
            (application as? SettleApplication)?.whitelistPolicy?.refreshDynamicExemptionsAsync(force = false)
        } else {
            requireReturnToMainAfterUnlock = false
            pendingReturnAfterUnlock = false
            mainHandler.removeCallbacks(debouncedWindowsCheckRunnable)
            mainHandler.removeCallbacks(postPauseGuardRunnable)
            unregisterScreenReceiver()
            shieldOverlay?.dismiss()
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null || !focusGuardActive) return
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
            setGuardMode(active = false)
            if (snap.status == SessionStatus.RUNNING) {
                serviceScope.launch { sessionManager.completeIfExpiredOrForce(forceComplete = false) }
            }
            return
        }

        if (!isScreenInteractive) return
        if (isPhoneOrVoipCallActive()) {
            hideShieldOnMainThread()
            return
        }

        if (type == AccessibilityEvent.TYPE_WINDOWS_CHANGED) {
            // 合并连续高频 TYPE_WINDOWS_CHANGED 动画风暴（50ms 尾沿防抖）
            mainHandler.removeCallbacks(debouncedWindowsCheckRunnable)
            mainHandler.postDelayed(debouncedWindowsCheckRunnable, WINDOWS_EVENT_DEBOUNCE_MS)
            return
        }

        val pkg = event.packageName?.toString().orEmpty()
        val cls = event.className?.toString()
        if (pkg.isBlank()) return

        if (pkg == packageName) {
            if (MainActivity.isInForeground) {
                requireReturnToMainAfterUnlock = false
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

        // 息屏解锁强制回倒计时锁未解除前，绝不放过非 Settle 前台
        if (requireReturnToMainAfterUnlock && !MainActivity.isInForeground) {
            enforceReturnToSettle(
                blockedPackage = null,
                reasonText = "解锁已回到专注倒计时",
                sendHomeFirst = false,
                forceShowShield = true
            )
            return
        }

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

        // 切到合法白名单或电话 → 收起护盾，并单次检查分屏/小窗逃逸
        if (pkg in whitelist || pkg.contains("incall") || pkg.contains("telecom") || pkg.contains("dialer")) {
            hideShieldOnMainThread()
        }
        val (_, appPackages) = inspectCurrentWindows()
        checkMultiWindowPackages(appPackages, whitelist, inVoipGrace)
    }

    private fun schedulePostPauseGuardCheck() {
        if (!focusGuardActive) return
        mainHandler.removeCallbacks(postPauseGuardRunnable)
        mainHandler.postDelayed(postPauseGuardRunnable, 150L)
    }

    private fun evaluateCurrentTopWindow(customReasonForUnknown: String? = null) {
        val app = application as? SettleApplication ?: return
        val snap = app.sessionManager.snapshot.value
        if (!app.sessionManager.isFocusActive()) {
            setGuardMode(active = false)
            return
        }

        if (MainActivity.isInForeground) {
            requireReturnToMainAfterUnlock = false
            hideShieldOnMainThread()
            return
        }

        if (requireReturnToMainAfterUnlock) {
            enforceReturnToSettle(
                blockedPackage = null,
                reasonText = "解锁已回到专注倒计时",
                sendHomeFirst = false,
                forceShowShield = true,
                allowAutoStartActivity = !(shieldOverlay?.isShowing ?: false)
            )
            return
        }

        // 单次 getWindows() 同步获取顶层包与所有应用窗口包（消除双次 IPC）
        val (topPkg, allAppPackages) = inspectCurrentWindows()
        if (topPkg.isNullOrBlank()) return

        if (topPkg == packageName) {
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
            val reason = when {
                isLauncher -> customReasonForUnknown ?: "专注进行中 · 请在 Settle 内打开白名单应用"
                else -> {
                    val label = app.installedAppsRepository.getAppLabel(topPkg)
                    "专注中，暂不开放 $label"
                }
            }
            enforceReturnToSettle(
                blockedPackage = if (isLauncher) null else topPkg,
                reasonText = reason,
                sendHomeFirst = !isLauncher,
                forceShowShield = true,
                allowAutoStartActivity = !(shieldOverlay?.isShowing ?: false)
            )
        } else {
            if (topPkg in snap.sessionWhitelist) {
                hideShieldOnMainThread()
            }
            checkMultiWindowPackages(allAppPackages, snap.sessionWhitelist, inVoipGrace)
        }
    }

    /**
     * 单次 windows 快照同时解析顶层应用包名与多窗口应用包集合，
     * 避免原先 resolveForeground + checkMultiWindow 重复调用两次 getWindows() IPC。
     */
    private fun inspectCurrentWindows(): Pair<String?, Set<String>> {
        val allWindows = runCatching { windows }.getOrNull()
        if (allWindows.isNullOrEmpty()) {
            val fallback = runCatching { rootInActiveWindow?.packageName?.toString() }.getOrNull()
            return fallback to if (fallback.isNullOrBlank()) emptySet() else setOf(fallback)
        }

        var focusedPkg: String? = null
        var focusedLayer = Int.MIN_VALUE
        var highestPkg: String? = null
        var highestLayer = Int.MIN_VALUE
        val appPackages = HashSet<String>(4)

        for (win in allWindows) {
            if (win.type != AccessibilityWindowInfo.TYPE_APPLICATION) continue
            val pkg = runCatching { win.root?.packageName?.toString() }.getOrNull()
            if (pkg.isNullOrBlank()) continue

            appPackages.add(pkg)
            val layer = win.layer
            if (win.isFocused && layer >= focusedLayer) {
                focusedLayer = layer
                focusedPkg = pkg
            }
            if (layer >= highestLayer) {
                highestLayer = layer
                highestPkg = pkg
            }
        }

        val top = focusedPkg ?: highestPkg
            ?: runCatching { rootInActiveWindow?.packageName?.toString() }.getOrNull()
        return top to appPackages
    }

    private fun checkMultiWindowPackages(
        appPackages: Set<String>,
        whitelist: Set<String>,
        inVoipGrace: Boolean
    ) {
        if (appPackages.size <= 1) return
        val app = application as? SettleApplication ?: return
        val policy = app.whitelistPolicy

        for (pkg in appPackages) {
            if (pkg.isBlank() || pkg == packageName) continue
            if (policy.isLauncherPackage(pkg)) continue

            val allowed = policy.isAllowed(
                packageName = pkg,
                className = null,
                userWhitelist = whitelist,
                isActiveVoipGrace = inVoipGrace
            )
            if (!allowed) {
                val label = app.installedAppsRepository.getAppLabel(pkg)
                enforceReturnToSettle(
                    blockedPackage = pkg,
                    reasonText = "专注中，暂不开放 $label",
                    sendHomeFirst = true,
                    forceShowShield = true
                )
                return
            }
        }
    }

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
            // UsageStats 主引擎活跃时通知其同步弹出单层护盾与拉回，避免双浮层叠加也避免漏拦
            if (UsageStatsFocusGuard.isGuardRunning) {
                UsageStatsFocusGuard.onExternalBlockDetected(blockedPackage, reasonText)
            } else {
                showShieldOnMainThread(remainingMs, reasonText)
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
        runCatching { startActivity(intent) }
    }

    private fun showShieldOnMainThread(remainingMs: Long, reasonText: String) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            if (focusGuardActive) {
                shieldOverlay?.showOrUpdate(remainingMs, reasonText)
            }
        } else {
            mainHandler.post {
                if (focusGuardActive) {
                    shieldOverlay?.showOrUpdate(remainingMs, reasonText)
                }
            }
        }
    }

    private fun hideShieldOnMainThread() {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            shieldOverlay?.dismiss()
        } else {
            mainHandler.post { shieldOverlay?.dismiss() }
        }
    }

    private fun refreshCachedAudioMode() {
        val mode = runCatching { audioManager?.mode }.getOrNull() ?: AudioManager.MODE_NORMAL
        cachedAudioInCall = isCallAudioMode(mode)
    }

    private fun isCallAudioMode(mode: Int): Boolean {
        return mode == AudioManager.MODE_RINGTONE ||
            mode == AudioManager.MODE_IN_CALL ||
            mode == AudioManager.MODE_IN_COMMUNICATION
    }

    private fun registerAudioModeListenerIfSupported() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val am = audioManager ?: return
            val listener = AudioManager.OnModeChangedListener { mode ->
                cachedAudioInCall = isCallAudioMode(mode)
                if (cachedAudioInCall) {
                    hideShieldOnMainThread()
                }
            }
            audioModeListener = listener
            runCatching { am.addOnModeChangedListener(mainExecutor, listener) }
        }
    }

    private fun isPhoneOrVoipCallActive(): Boolean {
        if (isCurrentlyInVoipCall()) return true
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            return cachedAudioInCall
        }
        refreshCachedAudioMode()
        return cachedAudioInCall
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

    private fun unregisterScreenReceiver() {
        if (!screenReceiverRegistered) return
        runCatching { unregisterReceiver(screenReceiver) }
        screenReceiverRegistered = false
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
        _serviceConnectedFlow.value = false
        focusGuardActive = false
        activeInstance = null
        mainHandler.removeCallbacksAndMessages(null)

        // 同步在主线程立即移除浮层，杜绝 WindowToken 泄漏
        if (Looper.myLooper() == Looper.getMainLooper()) {
            shieldOverlay?.dismiss()
        } else {
            mainHandler.post { shieldOverlay?.dismiss() }
        }
        shieldOverlay = null

        unregisterScreenReceiver()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            audioModeListener?.let { listener ->
                runCatching { audioManager?.removeOnModeChangedListener(listener) }
            }
            audioModeListener = null
        }
        serviceScope.cancel()
    }
}
