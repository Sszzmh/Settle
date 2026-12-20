package com.settle.focus.service

import android.content.Context
import android.graphics.PixelFormat
import android.os.Build
import android.provider.Settings
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.WindowManager
import android.widget.TextView
import com.settle.focus.R
import com.settle.focus.ui.components.formatDurationTimer

/**
 * 全屏无障碍护盾浮层（轻量原生 XML View，零 ComposeView 生命周期坑点）：
 * - 优先使用 TYPE_ACCESSIBILITY_OVERLAY（无需额外权限，100% 免疫 Android 14/15 BAL 后台启动限制）
 * - 备选降级 TYPE_APPLICATION_OVERLAY
 * - 当专注期间检测到用户停留在桌面、多任务或非白名单 App，或息屏解锁后系统拦截了自动拉起 Activity 时，
 *   立刻铺满全屏展示实时倒计时与一键返回 Settle 倒计时页（点击按钮由可见前台窗口发起 startActivity，100% 成功）。
 */
class FocusShieldOverlay(
    private val serviceContext: Context,
    private val onReturnToSettleClick: () -> Unit
) {
    private val windowManager =
        serviceContext.getSystemService(Context.WINDOW_SERVICE) as WindowManager

    private var rootView: View? = null
    private var timerTextView: TextView? = null
    private var reasonBadgeView: TextView? = null

    val isShowing: Boolean
        get() = rootView != null

    fun showOrUpdate(remainingMs: Long, reasonText: String) {
        if (rootView == null) {
            attachView()
        }
        timerTextView?.text = formatDurationTimer(remainingMs)
        reasonBadgeView?.text = reasonText
    }

    fun updateTimer(remainingMs: Long) {
        if (rootView != null) {
            timerTextView?.text = formatDurationTimer(remainingMs)
        }
    }

    fun dismiss() {
        val view = rootView ?: return
        runCatching {
            windowManager.removeViewImmediate(view)
        }
        rootView = null
        timerTextView = null
        reasonBadgeView = null
    }

    private fun attachView() {
        val view = LayoutInflater.from(serviceContext)
            .inflate(R.layout.view_focus_shield_overlay, null)

        timerTextView = view.findViewById(R.id.shield_timer_text)
        reasonBadgeView = view.findViewById(R.id.shield_reason_badge)
        view.findViewById<View>(R.id.shield_return_button).setOnClickListener {
            onReturnToSettleClick()
        }

        // 优先 TYPE_ACCESSIBILITY_OVERLAY，若特定 ROM 异常则降级 TYPE_APPLICATION_OVERLAY
        val preferredTypes = buildList {
            add(WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY)
            if (Settings.canDrawOverlays(serviceContext)) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    add(WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY)
                }
            }
        }

        for (windowType in preferredTypes) {
            val params = WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.MATCH_PARENT,
                windowType,
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                    WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
                    WindowManager.LayoutParams.FLAG_FULLSCREEN,
                PixelFormat.TRANSLUCENT
            ).apply {
                gravity = Gravity.TOP or Gravity.START
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    layoutInDisplayCutoutMode =
                        WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
                }
            }

            val added = runCatching {
                windowManager.addView(view, params)
                true
            }.getOrDefault(false)

            if (added) {
                rootView = view
                return
            }
        }
    }
}
