package com.settle.focus.service

import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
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
import com.settle.focus.MainActivity
import com.settle.focus.SettleApplication
import com.settle.focus.permissions.PermissionAndOemHelper
import java.lang.ref.WeakReference

/**
 * Settle v2.1 无状态主守护引擎（UsageStats + 悬浮窗）：
 * 1. 基于无状态 AppOps 权限（PACKAGE_USAGE_STATS）+ SYSTEM_ALERT_WINDOW，
 *    完全摆脱 AccessibilityService 在国产 ROM（如 OriginOS single-cleaner）杀进程后
 *    陷入 mCrashedServices（“此服务出现故障”）且永不自愈的致命问题；
 * 2. 仅在专注进行中由 FocusForegroundService 驱动，非专注态 0 服务、0 轮询、0 唤醒；
 * 3. 亮屏期间每 380ms 轻量增量查询 UsageEvents.ACTIVITY_RESUMED，息屏即刻挂起（0 耗电），
 *    完整复用 WhitelistPolicy 五层策略（白名单、桌面/多任务拦截、系统电话与微信/QQ 音视频通话豁免）。
 */
class UsageStatsFocusGuard(
    private val serviceContext: Context,
    private val app: SettleApplication
) {
    companion object {
        @Volatile
        var isGuardRunning: Boolean = false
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
        private var activeInstance: WeakReference<UsageStatsFocusGuard>? = null

        fun clearBlockedNotice() {
            lastBlockedAppLabel = null
        }

        fun markLaunchingWhitelistedApp() {
            lastWhitelistLaunchElapsedMs = SystemClock.elapsedRealtime()
            activeInstance?.get()?.hideShieldOnMainThread()
        }

        fun onSettleMainResumed() {
            activeInstance?.get()?.let { guard ->
                guard.requireReturnToMainAfterUnlock = false
                guard.pendingReturnAfterUnlock = false
                guard.autoLaunchRetryCount = 0
                guard.lastBlockedTargetKey = null
                guard.usageTracker.onSettleResumed(System.currentTimeMillis())
                guard.hideShieldOnMainThread()
            }
        }

        fun onFocusScreenPaused() {
            activeInstance?.get()?.schedulePostPauseGuardCheck()
        }

        /**
         * 可选无障碍增强在检测到非白名单/桌面/多任务时同步通知主守护，
         * 避免无障碍因主守护存活而跳过护盾时出现漏拦。
         */
        fun onExternalBlockDetected(blockedPackage: String?, reasonText: String) {
            activeInstance?.get()?.let { guard ->
                if (!guard.running) return
                guard.mainHandler.post {
                    if (!guard.running || !guard.app.sessionManager.isFocusActive()) return@post
                    if (MainActivity.isInForeground || guard.isPhoneOrVoipCallActive()) return@post
                    guard.enforceReturnToSettle(
                        blockedPackage = blockedPackage,
                        reasonText = reasonText,
                        forceShowShield = true,
                        allowAutoStartActivity = true
                    )
                }
            }
        }

        fun isCurrentlyInVoipCall(): Boolean {
            return (SystemClock.elapsedRealtime() - lastVoipActiveElapsedMs) < VOIP_GRACE_WINDOW_MS
        }

        private const val POLL_INTERVAL_MS = 350L
        private const val REDIRECT_DEBOUNCE_MS = 450L
        private const val SHIELD_RETRY_LAUNCH_INTERVAL_MS = 900L
        private const val MAX_AUTO_LAUNCH_RETRIES = 3
        private const val VOIP_GRACE_WINDOW_MS = 12_000L
        private const val WHITELIST_LAUNCH_GRACE_MS = 2_200L
    }

    private val mainHandler = Handler(Looper.getMainLooper())
    private val usageStatsManager =
        serviceContext.getSystemService(Context.USAGE_STATS_SERVICE) as? UsageStatsManager
    private val audioManager =
        serviceContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    private val powerManager =
        serviceContext.getSystemService(Context.POWER_SERVICE) as? PowerManager

    private val reusableEvent = UsageEvents.Event()

    private var shieldOverlay: FocusShieldOverlay? = null
    private var screenReceiverRegistered = false
    private var audioModeListener: AudioManager.OnModeChangedListener? = null

    @Volatile
    private var running = false

    @Volatile
    private var isScreenInteractive = true

    @Volatile
    private var cachedAudioInCall = false

    @Volatile
    private var pendingReturnAfterUnlock = false

    @Volatile
    private var requireReturnToMainAfterUnlock = false

    private val usageTracker = ForegroundUsageTracker(
        settlePackageName = serviceContext.packageName,
        settleMainClassName = MainActivity::class.java.name
    )
    private var lastActivityLaunchElapsedMs: Long = 0L
    private var autoLaunchRetryCount: Int = 0
    private var lastBlockedTargetKey: String? = null

    private val pollRunnable = object : Runnable {
        override fun run() {
            if (!running) return
            if (!app.sessionManager.isFocusActive()) {
                stop()
                return
            }
            val interactiveNow = powerManager?.isInteractive ?: isScreenInteractive
            isScreenInteractive = interactiveNow
            if (interactiveNow) {
                try {
                    evaluateForeground(customReasonForUnknown = null)
                } catch (_: Throwable) {
                    // 防止偶发系统异常中断轮询循环
                } finally {
                    if (running && isScreenInteractive) {
                        mainHandler.postDelayed(this, POLL_INTERVAL_MS)
                    }
                }
            }
        }
    }

    private val postPauseGuardRunnable = Runnable {
        if (!running || !app.sessionManager.isFocusActive()) return@Runnable
        if (MainActivity.isInForeground) return@Runnable
        if (!isScreenInteractive || isPhoneOrVoipCallActive()) return@Runnable

        val nowElapsed = SystemClock.elapsedRealtime()
        if ((nowElapsed - lastWhitelistLaunchElapsedMs) < WHITELIST_LAUNCH_GRACE_MS) return@Runnable

        evaluateForeground(customReasonForUnknown = "专注进行中 · 无法退出倒计时界面")
    }

    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (!running) return
            when (intent.action) {
                Intent.ACTION_SCREEN_OFF -> {
                    isScreenInteractive = false
                    mainHandler.removeCallbacks(pollRunnable)
                    mainHandler.removeCallbacks(postPauseGuardRunnable)
                    if (app.sessionManager.isFocusActive()) {
                        pendingReturnAfterUnlock = true
                    }
                }

                Intent.ACTION_USER_PRESENT -> {
                    isScreenInteractive = true
                    if (!app.sessionManager.isFocusActive() || isPhoneOrVoipCallActive()) {
                        pendingReturnAfterUnlock = false
                        hideShieldOnMainThread()
                        return
                    }
                    pendingReturnAfterUnlock = false
                    requireReturnToMainAfterUnlock = true
                    enforceReturnToSettle(
                        blockedPackage = null,
                        reasonText = "解锁已回到专注倒计时",
                        forceShowShield = !MainActivity.isInForeground,
                        allowAutoStartActivity = true
                    )
                    scheduleNextPoll(delayMs = POLL_INTERVAL_MS)
                }

                Intent.ACTION_SCREEN_ON -> {
                    isScreenInteractive = true
                    if (app.sessionManager.isFocusActive() && pendingReturnAfterUnlock && !isPhoneOrVoipCallActive()) {
                        mainHandler.postDelayed({
                            if (running && pendingReturnAfterUnlock && isScreenInteractive &&
                                app.sessionManager.isFocusActive() && !isPhoneOrVoipCallActive()
                            ) {
                                if (!MainActivity.isInForeground) {
                                    pendingReturnAfterUnlock = false
                                    requireReturnToMainAfterUnlock = true
                                    enforceReturnToSettle(
                                        blockedPackage = null,
                                        reasonText = "亮屏自动回到专注倒计时",
                                        forceShowShield = true,
                                        allowAutoStartActivity = true
                                    )
                                }
                            }
                        }, 260L)
                    }
                    scheduleNextPoll(delayMs = POLL_INTERVAL_MS)
                }
            }
        }
    }

    fun start() {
        if (running) return
        running = true
        isGuardRunning = true
        activeInstance = WeakReference(this)

        isScreenInteractive = powerManager?.isInteractive ?: true
        refreshCachedAudioMode()
        registerAudioModeListenerIfSupported()
        registerScreenReceiver()

        app.whitelistPolicy.refreshDynamicExemptionsAsync(force = false)

        shieldOverlay = FocusShieldOverlay(
            serviceContext = serviceContext,
            remainingMsProvider = { app.sessionManager.computeRemainingMs() },
            onReturnToSettleClick = { launchSettleMainActivity(blockedLabel = lastBlockedAppLabel) },
            useAccessibilityOverlay = false
        )

        val nowWall = System.currentTimeMillis()
        autoLaunchRetryCount = 0
        lastBlockedTargetKey = null
        usageTracker.reset(nowWallMs = nowWall, settleInForeground = MainActivity.isInForeground)

        if (isScreenInteractive) {
            scheduleNextPoll(delayMs = 120L)
        }
    }

    fun stop() {
        if (!running && shieldOverlay == null) return
        running = false
        isGuardRunning = false
        requireReturnToMainAfterUnlock = false
        pendingReturnAfterUnlock = false
        if (activeInstance?.get() === this) {
            activeInstance = null
        }

        mainHandler.removeCallbacksAndMessages(null)
        unregisterScreenReceiver()
        unregisterAudioModeListener()

        if (Looper.myLooper() == Looper.getMainLooper()) {
            shieldOverlay?.dismiss()
        } else {
            mainHandler.post { shieldOverlay?.dismiss() }
        }
        shieldOverlay = null
    }

    private fun scheduleNextPoll(delayMs: Long) {
        if (!running) return
        mainHandler.removeCallbacks(pollRunnable)
        mainHandler.postDelayed(pollRunnable, delayMs)
    }

    private fun schedulePostPauseGuardCheck() {
        if (!running) return
        mainHandler.removeCallbacks(postPauseGuardRunnable)
        mainHandler.postDelayed(postPauseGuardRunnable, 150L)
    }

    private fun evaluateForeground(customReasonForUnknown: String?) {
        val snap = app.sessionManager.snapshot.value
        if (!app.sessionManager.isFocusActive()) {
            stop()
            return
        }

        if (isPhoneOrVoipCallActive()) {
            hideShieldOnMainThread()
            return
        }

        if (MainActivity.isInForeground) {
            requireReturnToMainAfterUnlock = false
            pendingReturnAfterUnlock = false
            autoLaunchRetryCount = 0
            lastBlockedTargetKey = null
            usageTracker.onSettleResumed(System.currentTimeMillis())
            hideShieldOnMainThread()
            return
        }

        if (requireReturnToMainAfterUnlock) {
            enforceReturnToSettle(
                blockedPackage = null,
                reasonText = "解锁已回到专注倒计时",
                forceShowShield = true,
                allowAutoStartActivity = shouldAttemptAutoLaunch(targetKey = "unlock")
            )
            return
        }

        // 先消费增量 UsageEvents 刷新最新前台 (packageName, className) 与退出状态
        consumeRecentUsageEvents()

        val pkg = usageTracker.currentPackage
        val cls = usageTracker.currentClass
        if (pkg.isNullOrBlank()) return

        val nowElapsed = SystemClock.elapsedRealtime()
        val inLaunchGrace = (nowElapsed - lastWhitelistLaunchElapsedMs) < WHITELIST_LAUNCH_GRACE_MS

        // 如果系统尚未上报离开 Settle 的事件但 MainActivity 已经不在前台（例如按 Home 回桌面瞬间），
        // 在 onPause 触发、或 Settle 已收到 PAUSED/STOPPED 且不在白名单启动宽限期时兜底拉回
        if (pkg == serviceContext.packageName) {
            if (customReasonForUnknown != null) {
                enforceReturnToSettle(
                    blockedPackage = null,
                    reasonText = customReasonForUnknown,
                    forceShowShield = true,
                    allowAutoStartActivity = shouldAttemptAutoLaunch(targetKey = "settle-paused")
                )
            } else if (!inLaunchGrace && usageTracker.hasCurrentForegroundExited(nowElapsed)) {
                enforceReturnToSettle(
                    blockedPackage = null,
                    reasonText = "专注进行中 · 已自动返回倒计时界面",
                    forceShowShield = true,
                    allowAutoStartActivity = shouldAttemptAutoLaunch(targetKey = "settle-exited")
                )
            }
            return
        }

        // 白名单/其他应用已收到 PAUSED/STOPPED 且超过过渡宽限期，仍无新的合法前台应用接管
        // （常见于退出白名单应用回到桌面/多任务时，国产 ROM/手势导航未上报 Launcher 的 ACTIVITY_RESUMED）
        if (usageTracker.hasCurrentForegroundExited(nowElapsed)) {
            if (!inLaunchGrace) {
                enforceReturnToSettle(
                    blockedPackage = null,
                    reasonText = customReasonForUnknown ?: "专注进行中 · 已自动返回倒计时界面",
                    forceShowShield = true,
                    allowAutoStartActivity = shouldAttemptAutoLaunch(targetKey = "exited:$pkg")
                )
                return
            }
        }

        val policy = app.whitelistPolicy

        // 微信 / QQ 音视频通话界面 → 刷新豁免期并隐藏护盾
        if (policy.isMessagingVoipWindow(pkg, cls)) {
            lastVoipActiveElapsedMs = nowElapsed
            autoLaunchRetryCount = 0
            lastBlockedTargetKey = null
            hideShieldOnMainThread()
            return
        }
        val inVoipGrace = (nowElapsed - lastVoipActiveElapsedMs) < VOIP_GRACE_WINDOW_MS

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
            val reason = when {
                isLauncherOrRecents -> customReasonForUnknown ?: "专注进行中 · 请在 Settle 内打开白名单应用"
                else -> {
                    val label = app.installedAppsRepository.getAppLabel(pkg)
                    "专注中，暂不开放 $label"
                }
            }

            enforceReturnToSettle(
                blockedPackage = blockedPkg,
                reasonText = reason,
                forceShowShield = true,
                allowAutoStartActivity = shouldAttemptAutoLaunch(targetKey = "blocked:$pkg:${cls.orEmpty()}")
            )
        } else {
            if (pkg in whitelist || pkg.contains("incall") || pkg.contains("telecom") || pkg.contains("dialer")) {
                autoLaunchRetryCount = 0
                lastBlockedTargetKey = null
                hideShieldOnMainThread()
            }
        }
    }

    private fun shouldAttemptAutoLaunch(targetKey: String): Boolean {
        val shieldShowing = shieldOverlay?.isShowing ?: false
        if (targetKey != lastBlockedTargetKey) {
            lastBlockedTargetKey = targetKey
            autoLaunchRetryCount = 0
        }
        if (!shieldShowing) {
            return true
        }
        if (autoLaunchRetryCount >= MAX_AUTO_LAUNCH_RETRIES) {
            return false
        }
        val elapsedSinceLastLaunch = SystemClock.elapsedRealtime() - lastActivityLaunchElapsedMs
        return elapsedSinceLastLaunch >= SHIELD_RETRY_LAUNCH_INTERVAL_MS
    }

    private fun consumeRecentUsageEvents() {
        val usm = usageStatsManager ?: return
        if (!PermissionAndOemHelper.isUsageStatsGranted(serviceContext)) return

        val nowWall = System.currentTimeMillis()
        val queryStart = usageTracker.computeQueryStartWallMs(nowWall) ?: return

        val events = runCatching { usm.queryEvents(queryStart, nowWall) }.getOrNull() ?: return
        val batch = ArrayList<ForegroundUsageTracker.TrackedEvent>(16)

        while (events.hasNextEvent()) {
            events.getNextEvent(reusableEvent)
            val kind = mapEventKind(reusableEvent.eventType) ?: continue
            val pkg = reusableEvent.packageName ?: continue
            if (pkg.isBlank()) continue
            batch.add(
                ForegroundUsageTracker.TrackedEvent(
                    packageName = pkg,
                    className = reusableEvent.className,
                    kind = kind,
                    timeStampWallMs = reusableEvent.timeStamp
                )
            )
        }

        if (batch.isNotEmpty()) {
            usageTracker.consumeEvents(
                events = batch,
                nowWallMs = nowWall,
                nowElapsedMs = SystemClock.elapsedRealtime()
            )
        }
    }

    private fun mapEventKind(eventType: Int): ForegroundUsageTracker.EventKind? {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            when (eventType) {
                UsageEvents.Event.ACTIVITY_RESUMED -> ForegroundUsageTracker.EventKind.RESUMED
                UsageEvents.Event.ACTIVITY_PAUSED -> ForegroundUsageTracker.EventKind.PAUSED
                UsageEvents.Event.ACTIVITY_STOPPED -> ForegroundUsageTracker.EventKind.STOPPED
                else -> null
            }
        } else {
            @Suppress("DEPRECATION")
            when (eventType) {
                UsageEvents.Event.MOVE_TO_FOREGROUND -> ForegroundUsageTracker.EventKind.RESUMED
                UsageEvents.Event.MOVE_TO_BACKGROUND -> ForegroundUsageTracker.EventKind.PAUSED
                else -> null
            }
        }
    }

    private fun enforceReturnToSettle(
        blockedPackage: String?,
        reasonText: String,
        forceShowShield: Boolean,
        allowAutoStartActivity: Boolean
    ) {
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

        if (forceShowShield) {
            showShieldOnMainThread(remainingMs, reasonText)
        }

        val nowElapsed = SystemClock.elapsedRealtime()
        if (allowAutoStartActivity && (nowElapsed - lastActivityLaunchElapsedMs) >= REDIRECT_DEBOUNCE_MS) {
            lastActivityLaunchElapsedMs = nowElapsed
            autoLaunchRetryCount += 1
            launchSettleMainActivity(blockedLabel = lastBlockedAppLabel)
        }
    }

    private fun launchSettleMainActivity(blockedLabel: String?) {
        val intent = Intent(serviceContext, MainActivity::class.java).apply {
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
        runCatching { serviceContext.startActivity(intent) }
    }

    private fun showShieldOnMainThread(remainingMs: Long, reasonText: String) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            if (running) {
                shieldOverlay?.showOrUpdate(remainingMs, reasonText)
            }
        } else {
            mainHandler.post {
                if (running) {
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
            runCatching { am.addOnModeChangedListener(serviceContext.mainExecutor, listener) }
        }
    }

    private fun unregisterAudioModeListener() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            audioModeListener?.let { listener ->
                runCatching { audioManager?.removeOnModeChangedListener(listener) }
            }
            audioModeListener = null
        }
    }

    private fun isPhoneOrVoipCallActive(): Boolean {
        if (isCurrentlyInVoipCall() || FocusAccessibilityService.isCurrentlyInVoipCall()) return true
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
            serviceContext.registerReceiver(screenReceiver, filter, Context.RECEIVER_EXPORTED)
        } else {
            @Suppress("UnspecifiedRegisterReceiverFlag")
            serviceContext.registerReceiver(screenReceiver, filter)
        }
        screenReceiverRegistered = true
    }

    private fun unregisterScreenReceiver() {
        if (!screenReceiverRegistered) return
        runCatching { serviceContext.unregisterReceiver(screenReceiver) }
        screenReceiverRegistered = false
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
}
