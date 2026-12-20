package com.settle.focus.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.media.AudioManager
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.settle.focus.MainActivity
import com.settle.focus.R
import com.settle.focus.SettleApplication
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * specialUse 前台专注服务：
 * 1. 维护零耗电的 SystemUI 原生 Chronometer 倒计时通知。
 * 2. 动态监听 ACTION_USER_PRESENT（解开锁屏广播）：解锁瞬间自动拉起 Settle 倒计时页；
 *    但若当前处于系统来电或微信/QQ 音视频通话中，则绝不强拉遮挡通话。
 * 3. 提供倒计时协程兜底，即使精准闹钟权限未授予也能在到期时准时自动结单。
 */
class FocusForegroundService : Service() {

    companion object {
        const val ACTION_START = "com.settle.focus.action.START_FOCUS"
        const val ACTION_STOP = "com.settle.focus.action.STOP_FOCUS"

        private const val CHANNEL_TIMER_ID = "settle_focus_timer"
        private const val CHANNEL_DONE_ID = "settle_focus_done"
        private const val NOTIFICATION_TIMER_ID = 2001
        private const val NOTIFICATION_DONE_ID = 2002

        fun ensureChannels(context: Context) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return

            val timerChannel = NotificationChannel(
                CHANNEL_TIMER_ID,
                "专注倒计时",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "专注期间在通知栏静默显示剩余时间"
                setShowBadge(false)
            }

            val doneChannel = NotificationChannel(
                CHANNEL_DONE_ID,
                "专注完成提醒",
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = "倒计时结束后提醒您已解除限制"
            }

            nm.createNotificationChannel(timerChannel)
            nm.createNotificationChannel(doneChannel)
        }

        fun buildCountdownNotification(context: Context, remainingMs: Long): Notification {
            ensureChannels(context)
            val openIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            }
            val pendingIntent = PendingIntent.getActivity(
                context,
                2001,
                openIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val endWallClockMs = System.currentTimeMillis() + remainingMs.coerceAtLeast(0L)
            return NotificationCompat.Builder(context, CHANNEL_TIMER_ID)
                .setSmallIcon(R.mipmap.ic_launcher)
                .setContentTitle("Settle 专注中")
                .setContentText("点击返回专注倒计时与白名单应用")
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setSilent(true)
                .setUsesChronometer(true)
                .setChronometerCountDown(true)
                .setWhen(endWallClockMs)
                .setShowWhen(true)
                .setContentIntent(pendingIntent)
                .setCategory(NotificationCompat.CATEGORY_PROGRESS)
                .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                .build()
        }

        fun postStandaloneCountdownNotification(context: Context, remainingMs: Long) {
            runCatching {
                NotificationManagerCompat.from(context).notify(
                    NOTIFICATION_TIMER_ID,
                    buildCountdownNotification(context, remainingMs)
                )
            }
        }

        fun refreshNotification(context: Context, remainingMs: Long) {
            postStandaloneCountdownNotification(context, remainingMs)
        }

        fun showCompletedNotification(context: Context, durationMs: Long) {
            ensureChannels(context)
            val minutes = (durationMs / 60_000L).coerceAtLeast(1L)
            val openIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            val pendingIntent = PendingIntent.getActivity(
                context,
                2002,
                openIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val notification = NotificationCompat.Builder(context, CHANNEL_DONE_ID)
                .setSmallIcon(R.mipmap.ic_launcher)
                .setContentTitle("专注已完成")
                .setContentText("已完成 $minutes 分钟专注，所有应用已恢复正常使用")
                .setAutoCancel(true)
                .setContentIntent(pendingIntent)
                .build()
            runCatching {
                NotificationManagerCompat.from(context).notify(NOTIFICATION_DONE_ID, notification)
            }
        }
    }

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var watchdogJob: Job? = null
    private var unlockReceiverRegistered = false

    private val unlockReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action != Intent.ACTION_USER_PRESENT) return
            val app = application as SettleApplication
            if (!app.sessionManager.isFocusActive()) return
            // 正在响铃、系统通话或微信/QQ 音视频通话时，不抢占通话界面
            if (isPhoneOrVoipCallActive(context)) return
            bringFocusScreenToFront(context)
        }
    }

    private fun isPhoneOrVoipCallActive(context: Context): Boolean {
        if (FocusAccessibilityService.isCurrentlyInVoipCall()) return true
        val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return false
        val mode = audioManager.mode
        return mode == AudioManager.MODE_RINGTONE ||
            mode == AudioManager.MODE_IN_CALL ||
            mode == AudioManager.MODE_IN_COMMUNICATION
    }

    override fun onCreate() {
        super.onCreate()
        ensureChannels(this)
        registerUnlockReceiver()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
                return START_NOT_STICKY
            }
            else -> {
                val app = application as SettleApplication
                val remaining = app.sessionManager.computeRemainingMs()
                if (!app.sessionManager.isFocusActive() || remaining <= 0L) {
                    stopForeground(STOP_FOREGROUND_REMOVE)
                    stopSelf()
                    return START_NOT_STICKY
                }
                val notification = buildCountdownNotification(this, remaining)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                    startForeground(
                        NOTIFICATION_TIMER_ID,
                        notification,
                        ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
                    )
                } else {
                    startForeground(NOTIFICATION_TIMER_ID, notification)
                }
                startCompletionWatchdog()
            }
        }
        return START_STICKY
    }

    private fun startCompletionWatchdog() {
        watchdogJob?.cancel()
        watchdogJob = serviceScope.launch {
            val app = application as SettleApplication
            while (isActive) {
                val remaining = app.sessionManager.computeRemainingMs()
                if (!app.sessionManager.isFocusActive() || remaining <= 1000L) {
                    app.sessionManager.completeIfExpiredOrForce(forceComplete = false)
                    stopForeground(STOP_FOREGROUND_REMOVE)
                    stopSelf()
                    break
                }
                val nextCheckDelay = if (remaining <= 15_000L) 1_000L else 5_000L
                delay(nextCheckDelay)
            }
        }
    }

    private fun registerUnlockReceiver() {
        if (unlockReceiverRegistered) return
        val filter = IntentFilter(Intent.ACTION_USER_PRESENT)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(unlockReceiver, filter, Context.RECEIVER_EXPORTED)
        } else {
            @Suppress("UnspecifiedRegisterReceiverFlag")
            registerReceiver(unlockReceiver, filter)
        }
        unlockReceiverRegistered = true
    }

    private fun bringFocusScreenToFront(context: Context) {
        val intent = Intent(context, MainActivity::class.java).apply {
            addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_REORDER_TO_FRONT or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP
            )
            putExtra(MainActivity.EXTRA_FROM_UNLOCK_OR_GUARD, true)
        }
        runCatching {
            context.startActivity(intent)
        }
    }

    override fun onDestroy() {
        watchdogJob?.cancel()
        serviceScope.cancel()
        if (unlockReceiverRegistered) {
            runCatching { unregisterReceiver(unlockReceiver) }
            unlockReceiverRegistered = false
        }
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
