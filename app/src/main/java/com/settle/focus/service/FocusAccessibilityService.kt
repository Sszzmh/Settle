package com.settle.focus.service

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.os.SystemClock
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityWindowInfo
import com.settle.focus.MainActivity
import com.settle.focus.SettleApplication
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Settle 无障碍专注守护服务：
 * - 仅响应 TYPE_WINDOW_STATE_CHANGED（极低耗电，不采集屏幕文字）
 * - 专注期间：
 *   1. 解锁或按 Home 键回到桌面 → 自动拉回 Settle 倒计时页
 *   2. 切入白名单学习应用 → 完全静默放行，不遮挡，保证白名单应用自身悬浮窗/画中画/防拉起弹窗/输入法正常使用
 *   3. 系统来电、微信/QQ 音视频来电与通话界面 → 100% 放行
 *   4. 误点非白名单应用或分屏挂非白名单应用 → 毫秒级拉回 Settle 倒计时页并轻提示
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

        fun clearBlockedNotice() {
            lastBlockedAppLabel = null
        }

        fun markLaunchingWhitelistedApp() {
            lastWhitelistLaunchElapsedMs = SystemClock.elapsedRealtime()
        }

        fun isCurrentlyInVoipCall(): Boolean {
            return (SystemClock.elapsedRealtime() - lastVoipActiveElapsedMs) < VOIP_GRACE_WINDOW_MS
        }

        private const val DEBOUNCE_MS = 450L
        private const val VOIP_GRACE_WINDOW_MS = 12_000L
        private const val WHITELIST_LAUNCH_GRACE_MS = 2_000L
    }

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private var lastRedirectElapsedMs: Long = 0L

    override fun onServiceConnected() {
        super.onServiceConnected()
        isServiceConnected = true
        val app = application as? SettleApplication ?: return
        app.whitelistPolicy.refreshDynamicExemptionsIfNeeded(force = true)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null || event.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return

        val app = application as? SettleApplication ?: return
        val sessionManager = app.sessionManager
        val snap = sessionManager.snapshot.value

        if (!sessionManager.isFocusActive()) {
            if (snap.status == com.settle.focus.domain.SessionStatus.RUNNING) {
                serviceScope.launch { sessionManager.completeIfExpiredOrForce(forceComplete = false) }
            }
            return
        }

        val pkg = event.packageName?.toString().orEmpty()
        val cls = event.className?.toString()
        if (pkg.isBlank()) return

        val policy = app.whitelistPolicy
        val nowElapsed = SystemClock.elapsedRealtime()

        // 识别微信 / QQ 音视频通话窗口，刷新通话豁免宽限期
        if (policy.isMessagingVoipWindow(pkg, cls)) {
            lastVoipActiveElapsedMs = nowElapsed
            return
        }
        val inVoipGrace = (nowElapsed - lastVoipActiveElapsedMs) < VOIP_GRACE_WINDOW_MS

        // 放行纯系统无焦点浮层（如 Toast / 音量条 / 关联启动对话过渡）
        if (isTransientSystemClass(cls)) return

        val whitelist = snap.sessionWhitelist
        val allowed = policy.isAllowed(
            packageName = pkg,
            className = cls,
            userWhitelist = whitelist,
            isActiveVoipGrace = inVoipGrace
        )

        if (!allowed) {
            // 如果刚从 Settle 点击打开白名单应用，且遇到未知系统防拉起对话框（Dialog/Alert），在 2 秒启动过渡期内不误拦截
            val inLaunchGrace = (nowElapsed - lastWhitelistLaunchElapsedMs) < WHITELIST_LAUNCH_GRACE_MS
            if (inLaunchGrace && !policy.isLauncherPackage(pkg) && isDialogLikeWindow(cls)) {
                return
            }

            val isFromLauncher = policy.isLauncherPackage(pkg)
            triggerReturnToSettle(
                blockedPackage = if (isFromLauncher) null else pkg,
                nowElapsed = nowElapsed
            )
            return
        }

        // 扫描分屏 / 小窗是否存在非白名单应用逃逸
        checkMultiWindowEscape(whitelist, inVoipGrace, nowElapsed)
    }

    private fun checkMultiWindowEscape(
        whitelist: Set<String>,
        inVoipGrace: Boolean,
        nowElapsed: Long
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
                triggerReturnToSettle(blockedPackage = rootPkg, nowElapsed = nowElapsed)
                return
            }
        }
    }

    private fun triggerReturnToSettle(blockedPackage: String?, nowElapsed: Long) {
        if (nowElapsed - lastRedirectElapsedMs < DEBOUNCE_MS) return
        lastRedirectElapsedMs = nowElapsed

        val app = application as? SettleApplication
        if (blockedPackage != null && app != null) {
            lastBlockedAppLabel = app.installedAppsRepository.getAppLabel(blockedPackage)
            lastBlockedTimestampMs = System.currentTimeMillis()
        } else {
            lastBlockedAppLabel = null
        }

        val intent = Intent(this, MainActivity::class.java).apply {
            addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_REORDER_TO_FRONT or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP
            )
            putExtra(MainActivity.EXTRA_FROM_UNLOCK_OR_GUARD, true)
            if (lastBlockedAppLabel != null) {
                putExtra(MainActivity.EXTRA_BLOCKED_APP_LABEL, lastBlockedAppLabel)
            }
        }

        val launched = runCatching {
            startActivity(intent)
            true
        }.getOrDefault(false)

        if (!launched) {
            performGlobalAction(GLOBAL_ACTION_HOME)
        }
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
        isServiceConnected = false
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        isServiceConnected = false
        serviceScope.cancel()
        super.onDestroy()
    }
}
