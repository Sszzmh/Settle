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
                guard.lastForegroundPackage = guard.serviceContext.packageName
                guard.lastForegroundClass = MainActivity::class.java.name
                guard.hideShieldOnMainThread()
            }
        }

        fun onFocusScreenPaused() {
            activeInstance?.get()?.schedulePostPauseGuardCheck()
        }

        fun isCurrentlyInVoipCall(): Boolean {
            return (SystemClock.elapsedRealtime() - lastVoipActiveElapsedMs) < VOIP_GRACE_WINDOW_MS
        }

        private const val POLL_INTERVAL_MS = 350L
        private const val INITIAL_LOOKBACK_MS = 10 * 60_000L
        private const val INCREMENTAL_OVERLAP_MS = 1_500L
        private const val REDIRECT_DEBOUNCE_MS = 450L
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

    private var lastEventCursorWallMs: Long = 0L
    private var lastForegroundPackage: String? = null
    private var lastForegroundClass: String? = null
    private var lastActivityLaunchElapsedMs: Long = 0L

    private val pollRunnable = object : Runnable {
        override fun run() {
            if (!running) return
            if (!app.sessionManager.isFocusActive()) {
                stop()
                return
            }
            if (isScreenInteractive) {
                evaluateForeground(customReasonForUnknown = null)
                mainHandler.postDelayed(this, POLL_INTERVAL_MS)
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
        lastEventCursorWallMs = nowWall - INITIAL_LOOKBACK_MS
        if (MainActivity.isInForeground) {
            lastForegroundPackage = serviceContext.packageName
            lastForegroundClass = MainActivity::class.java.name
        }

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
            lastForegroundPackage = serviceContext.packageName
            lastForegroundClass = MainActivity::class.java.name
            hideShieldOnMainThread()
            return
        }

        if (requireReturnToMainAfterUnlock) {
            enforceReturnToSettle(
                blockedPackage = null,
                reasonText = "解锁已回到专注倒计时",
                forceShowShield = true,
                allowAutoStartActivity = !(shieldOverlay?.isShowing ?: false)
            )
            return
        }

        // 先消费增量 UsageEvents 刷新最新前台 (packageName, className)
        consumeRecentUsageEvents()

        val pkg = lastForegroundPackage
        val cls = lastForegroundClass
        if (pkg.isNullOrBlank()) return

        // 如果系统尚未上报离开 Settle 的事件但 MainActivity 已经不在前台（例如按 Home 回桌面瞬间），
        // 仅在 customReasonForUnknown 非空（onPause 触发）时直接兜底拉回
        if (pkg == serviceContext.packageName) {
            if (customReasonForUnknown != null) {
                enforceReturnToSettle(
                    blockedPackage = null,
                    reasonText = customReasonForUnknown,
                    forceShowShield = true,
                    allowAutoStartActivity = true
                )
            }
            return
        }

        val policy = app.whitelistPolicy
        val nowElapsed = SystemClock.elapsedRealtime()

        // 微信 / QQ 音视频通话界面 → 刷新豁免期并隐藏护盾
        if (policy.isMessagingVoipWindow(pkg, cls)) {
            lastVoipActiveElapsedMs = nowElapsed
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
                allowAutoStartActivity = !(shieldOverlay?.isShowing ?: false)
            )
        } else {
            if (pkg in whitelist || pkg.contains("incall") || pkg.contains("telecom") || pkg.contains("dialer")) {
                hideShieldOnMainThread()
            }
        }
    }

    private fun consumeRecentUsageEvents() {
        val usm = usageStatsManager ?: return
        if (!PermissionAndOemHelper.isUsageStatsGranted(serviceContext)) return

        val nowWall = System.currentTimeMillis()
        val queryStart = if (lastEventCursorWallMs <= 0L) {
            nowWall - INITIAL_LOOKBACK_MS
        } else {
            (lastEventCursorWallMs - INCREMENTAL_OVERLAP_MS).coerceAtLeast(nowWall - INITIAL_LOOKBACK_MS)
        }
        if (queryStart >= nowWall) return

        val events = runCatching { usm.queryEvents(queryStart, nowWall) }.getOrNull() ?: return
        var latestTs = lastEventCursorWallMs

        while (events.hasNextEvent()) {
            events.getNextEvent(reusableEvent)
            val ts = reusableEvent.timeStamp
            if (ts < lastEventCursorWallMs) continue

            val eventType = reusableEvent.eventType
            val isResumed = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                eventType == UsageEvents.Event.ACTIVITY_RESUMED
            } else {
                @Suppress("DEPRECATION")
                eventType == UsageEvents.Event.MOVE_TO_FOREGROUND
            }

            if (isResumed) {
                val pkg = reusableEvent.packageName
                if (!pkg.isNullOrBlank()) {
                    lastForegroundPackage = pkg
                    lastForegroundClass = reusableEvent.className
                    if (ts > latestTs) {
                        latestTs = ts
                    }
                }
            }
        }

        lastEventCursorWallMs = if (latestTs > 0L) latestTs else nowWall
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
