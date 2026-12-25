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
import com.settle.focus.domain.SessionStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * specialUse 前台专注服务（v2.0 单次精准挂起版）：
 * 1. 先进入 startForeground() 满足 Android 14/15 5s 契约，再等待 DataStore 初始化屏障，
 *    根除进程重建时异步读取未完成导致服务误判 IDLE 自杀的保活断裂 Bug；
 * 2. 彻底取消 5s/1s 轮询，改用单次精准 delay(remainingMs)（45min 从 550 次唤醒降至 1 次）；
 * 3. 解锁拉起逻辑仅在无障碍服务断连时作为降级兜底，避免与 FocusAccessibilityService 双发竞态。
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
    private var completionJob: Job? = null
    private var unlockReceiverRegistered = false
    private var usageStatsGuard: UsageStatsFocusGuard? = null

    private val unlockReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action != Intent.ACTION_USER_PRESENT) return
            // UsageStats 主守护或无障碍服务存活时由其统一原子处理护盾与拉起，避免双发 startActivity 抢跑
            if (UsageStatsFocusGuard.isGuardRunning || FocusAccessibilityService.isServiceConnected) return

            val app = application as SettleApplication
            if (!app.sessionManager.isFocusActive()) return
            if (isPhoneOrVoipCallActive(context)) return
            bringFocusScreenToFront(context)
        }
    }

    private fun isPhoneOrVoipCallActive(context: Context): Boolean {
        if (UsageStatsFocusGuard.isCurrentlyInVoipCall() || FocusAccessibilityService.isCurrentlyInVoipCall()) {
            return true
        }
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
        if (intent?.action == ACTION_STOP) {
            completionJob?.cancel()
            usageStatsGuard?.stop()
            usageStatsGuard = null
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }

        val app = application as SettleApplication
        val immediateRemaining = app.sessionManager.computeRemainingMs()
        // 立刻进入前台满足 Android 14/15 5s 契约，避免等待 DataStore 期间触发 ForegroundServiceDidNotStartInTimeException
        promoteToForeground(immediateRemaining)

        completionJob?.cancel()
        completionJob = serviceScope.launch {
            val snap = app.sessionManager.awaitInitializedSnapshot()
            val remaining = app.sessionManager.computeRemainingMs(snap)
            if (snap.status != SessionStatus.RUNNING || remaining <= 0L) {
                if (snap.status == SessionStatus.RUNNING) {
                    app.sessionManager.completeIfExpiredOrForce(forceComplete = false)
                }
                usageStatsGuard?.stop()
                usageStatsGuard = null
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
                return@launch
            }

            // 以真实持久化快照校正通知栏 Chronometer 终点
            refreshNotification(this@FocusForegroundService, remaining)

            // 启动无状态 UsageStats + 悬浮窗主守护引擎（仅专注期运行）
            if (usageStatsGuard == null) {
                usageStatsGuard = UsageStatsFocusGuard(this@FocusForegroundService, app)
            }
            usageStatsGuard?.start()

            // 单次精准挂起直到到期（零周期轮询）
            delay(remaining)
            usageStatsGuard?.stop()
            usageStatsGuard = null
            app.sessionManager.completeIfExpiredOrForce(forceComplete = false)
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
        }

        return START_STICKY
    }

    private fun promoteToForeground(remainingMs: Long) {
        val notification = buildCountdownNotification(this, remainingMs)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(
                NOTIFICATION_TIMER_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            )
        } else {
            startForeground(NOTIFICATION_TIMER_ID, notification)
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
        runCatching { context.startActivity(intent) }
    }

    override fun onDestroy() {
        completionJob?.cancel()
        usageStatsGuard?.stop()
        usageStatsGuard = null
        serviceScope.cancel()
        if (unlockReceiverRegistered) {
            runCatching { unregisterReceiver(unlockReceiver) }
            unlockReceiverRegistered = false
        }
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
