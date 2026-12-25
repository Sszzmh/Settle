package com.settle.focus.service

import android.content.Context
import android.graphics.PixelFormat
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.WindowManager
import android.widget.TextView
import com.settle.focus.R
import com.settle.focus.ui.components.formatDurationTimer

/**
 * 全屏无障碍护盾浮层（v2.0 自驱 1Hz 倒计时版）：
 * - 优先使用 TYPE_ACCESSIBILITY_OVERLAY（100% 免疫 Android 14/15 BAL 后台启动限制）；
 * - 仅在浮层实际显示期间启动整秒对齐 1Hz 文本刷新，dismiss() 立刻停止，
 *   完全不依赖外部 750ms Watchdog，且刷屏期间 0 Binder IPC。
 */
class FocusShieldOverlay(
    private val serviceContext: Context,
    private val remainingMsProvider: () -> Long,
    private val onReturnToSettleClick: () -> Unit,
    private val useAccessibilityOverlay: Boolean = true
) {
    private val windowManager =
        serviceContext.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private val mainHandler = Handler(Looper.getMainLooper())

    private var rootView: View? = null
    private var timerTextView: TextView? = null
    private var reasonBadgeView: TextView? = null

    val isShowing: Boolean
        get() = rootView != null

    private val tickRunnable = object : Runnable {
        override fun run() {
            if (rootView == null) return
            val remaining = remainingMsProvider()
            if (remaining <= 0L) {
                dismiss()
                return
            }
            timerTextView?.text = formatDurationTimer(remaining)
            val delayMs = (remaining % 1000L).let { if (it <= 0L) 1000L else it }
            mainHandler.postDelayed(this, delayMs)
        }
    }

    fun showOrUpdate(remainingMs: Long, reasonText: String) {
        if (rootView == null) {
            attachView()
        }
        timerTextView?.text = formatDurationTimer(remainingMs)
        reasonBadgeView?.text = reasonText
        if (rootView != null) {
            mainHandler.removeCallbacks(tickRunnable)
            val delayMs = (remainingMs % 1000L).let { if (it <= 0L) 1000L else it }
            mainHandler.postDelayed(tickRunnable, delayMs)
        }
    }

    fun dismiss() {
        mainHandler.removeCallbacks(tickRunnable)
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

        val preferredTypes = buildList {
            if (useAccessibilityOverlay) {
                add(WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY)
            }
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
