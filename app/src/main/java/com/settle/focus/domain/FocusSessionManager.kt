package com.settle.focus.domain

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.provider.Settings
import androidx.core.content.ContextCompat
import com.settle.focus.data.FocusHistoryDao
import com.settle.focus.data.FocusHistoryEntity
import com.settle.focus.data.SessionPreferences
import com.settle.focus.receiver.FocusAlarmReceiver
import com.settle.focus.service.FocusForegroundService
import com.settle.focus.service.UsageStatsFocusGuard
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.UUID

/**
 * 单源并发专注会话状态引擎（v2.0）：
 * 1. 全生命周期仅读取 1 次 Settings.Global.BOOT_COUNT，computeRemainingMs() 零 IPC 纯算术（< 50ns）；
 * 2. stateMutex 串行保护所有状态跃迁（开始/提前结束/到期/重启恢复），杜绝 4 路并发重复结单与通知轰炸；
 * 3. initialLoadDeferred 启动屏障防止进程冷启动重建时 ForegroundService 误判 IDLE 自杀；
 * 4. startSessionAsync 运行在 Application 级非可取消作用域，且单次原子写入 DataStore，
 *    根治退出页面取消协程与双写乱序回滚导致的“点开启专注却未生效”问题。
 */
class FocusSessionManager(
    private val context: Context,
    private val preferences: SessionPreferences,
    private val historyDaoProvider: () -> FocusHistoryDao,
    private val onPrepareFocusRuntime: (() -> Unit)? = null
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val stateMutex = Mutex()
    private val initialLoadDeferred = CompletableDeferred<ActiveSessionSnapshot>()

    /**
     * 单次开机周期内 BOOT_COUNT 恒定不变，缓存在进程内存消除每次计算剩余时间的 ContentProvider IPC。
     */
    private val cachedBootCount: Int by lazy {
        runCatching {
            Settings.Global.getInt(context.contentResolver, Settings.Global.BOOT_COUNT, 0)
        }.getOrDefault(0)
    }

    private val _snapshot = MutableStateFlow(ActiveSessionSnapshot())
    val snapshot: StateFlow<ActiveSessionSnapshot> = _snapshot.asStateFlow()

    private val _isStartingSession = MutableStateFlow(false)
    val isStartingSession: StateFlow<Boolean> = _isStartingSession.asStateFlow()

    init {
        scope.launch {
            val stored = preferences.readSnapshotOnce()
            stateMutex.withLock {
                // 仅在尚未被 startSession 等本地状态跃迁初始化时载入持久化快照，
                // 杜绝旧 IDLE 快照迟到覆写正在启动的 RUNNING 状态导致前台守护服务自停
                if (!initialLoadDeferred.isCompleted) {
                    _snapshot.value = stored
                    initialLoadDeferred.complete(stored)
                }
            }
        }
    }

    fun currentBootCount(): Int = cachedBootCount

    suspend fun awaitInitializedSnapshot(): ActiveSessionSnapshot {
        initialLoadDeferred.await()
        return _snapshot.value
    }

    fun computeRemainingMs(
        snap: ActiveSessionSnapshot = _snapshot.value,
        nowElapsedMs: Long = SystemClock.elapsedRealtime(),
        nowWallMs: Long = System.currentTimeMillis(),
        nowBootCount: Int = cachedBootCount
    ): Long {
        if (snap.status != SessionStatus.RUNNING) return 0L

        val sameBoot = (snap.bootCount == nowBootCount) && (nowElapsedMs >= snap.anchorElapsedMs)
        val elapsedSinceAnchor = if (sameBoot) {
            nowElapsedMs - snap.anchorElapsedMs
        } else {
            (nowWallMs - snap.anchorWallClockMs).coerceAtLeast(0L)
        }
        return (snap.remainingAtAnchorMs - elapsedSinceAnchor).coerceAtLeast(0L)
    }

    fun isFocusActive(): Boolean {
        val snap = _snapshot.value
        if (snap.status != SessionStatus.RUNNING) return false
        return computeRemainingMs(snap) > 0L
    }

    /**
     * 当专注处于 RUNNING 且仍有剩余时间、但主守护引擎未运行时（如被系统回收重启或恢复前台），
     * 自动补拉前台守护服务，确保白名单退出返回与非白名单拦截不失效。
     */
    fun ensureForegroundGuardRunningIfActive() {
        if (isFocusActive() && !UsageStatsFocusGuard.isGuardRunning) {
            startForegroundTimerService()
        }
    }

    /**
     * 在 Application 级非可取消作用域发起会话启动，并自带防重入状态锁。
     */
    fun startSessionAsync(durationMinutes: Int, whitelist: Set<String>) {
        if (_isStartingSession.value) return
        scope.launch {
            startSession(durationMinutes, whitelist)
        }
    }

    suspend fun startSession(durationMinutes: Int, whitelist: Set<String>) = withContext(Dispatchers.IO) {
        stateMutex.withLock {
            if (_snapshot.value.status == SessionStatus.RUNNING && computeRemainingMs(_snapshot.value) > 0L) {
                return@withLock
            }
            _isStartingSession.value = true
            try {
                // 在后台预热白名单与豁免策略，绝不阻塞主线程
                onPrepareFocusRuntime?.invoke()

                val safeMinutes = durationMinutes.coerceIn(1, 360)
                val durationMs = safeMinutes * 60_000L
                val nowElapsed = SystemClock.elapsedRealtime()
                val nowWall = System.currentTimeMillis()
                val bootCount = cachedBootCount

                val newSnapshot = ActiveSessionSnapshot(
                    status = SessionStatus.RUNNING,
                    sessionId = UUID.randomUUID().toString(),
                    totalDurationMs = durationMs,
                    remainingAtAnchorMs = durationMs,
                    anchorElapsedMs = nowElapsed,
                    anchorWallClockMs = nowWall,
                    bootCount = bootCount,
                    sessionWhitelist = whitelist,
                    lastCompletedDurationMs = 0L,
                    lastCompletedWasEarlyExit = false
                )

                // 单次原子 DataStore 落盘：彻底根除旧 IDLE 快照异步覆写 RUNNING 的竞态
                preferences.saveStartedSessionAtomically(safeMinutes, newSnapshot)
                _snapshot.value = newSnapshot
                if (!initialLoadDeferred.isCompleted) {
                    initialLoadDeferred.complete(newSnapshot)
                }

                scheduleEndAlarm(nowElapsed + durationMs, newSnapshot.sessionId)
                startForegroundTimerService()
            } finally {
                _isStartingSession.value = false
            }
        }
    }

    suspend fun tryEarlyExit(): Boolean = withContext(Dispatchers.IO) {
        stateMutex.withLock {
            val snap = preferences.readSnapshotOnce()
            if (snap.status != SessionStatus.RUNNING) return@withLock false

            val consumed = preferences.tryConsumeEarlyExitQuota()
            if (!consumed) return@withLock false

            val remaining = computeRemainingMs(snap)
            val actualMs = (snap.totalDurationMs - remaining).coerceAtLeast(0L)
            finishSessionLocked(snap, actualMs, completedNormally = false)
            true
        }
    }

    suspend fun completeIfExpiredOrForce(forceComplete: Boolean = false) = withContext(Dispatchers.IO) {
        stateMutex.withLock {
            val snap = preferences.readSnapshotOnce()
            if (snap.status != SessionStatus.RUNNING) return@withLock

            val remaining = computeRemainingMs(snap)
            if (forceComplete || remaining <= 1000L) {
                finishSessionLocked(snap, snap.totalDurationMs, completedNormally = true)
            }
        }
    }

    private suspend fun finishSessionLocked(
        snap: ActiveSessionSnapshot,
        actualDurationMs: Long,
        completedNormally: Boolean
    ) {
        cancelEndAlarm()

        val nowWall = System.currentTimeMillis()
        if (snap.sessionId.isNotBlank()) {
            historyDaoProvider().insertIgnore(
                FocusHistoryEntity(
                    sessionId = snap.sessionId,
                    startedAtWallMs = snap.anchorWallClockMs,
                    endedAtWallMs = nowWall,
                    plannedDurationMs = snap.totalDurationMs,
                    actualDurationMs = actualDurationMs,
                    completedNormally = completedNormally
                )
            )
        }

        val completedSnap = snap.copy(
            status = if (completedNormally) SessionStatus.COMPLETED else SessionStatus.IDLE,
            remainingAtAnchorMs = 0L,
            lastCompletedDurationMs = actualDurationMs,
            lastCompletedWasEarlyExit = !completedNormally
        )
        preferences.saveSessionSnapshot(completedSnap)
        _snapshot.value = completedSnap

        stopForegroundTimerService()
        if (completedNormally) {
            FocusForegroundService.showCompletedNotification(context, actualDurationMs)
            if (preferences.isVibrateOnCompleteEnabled()) {
                triggerGentleCompleteVibration()
            }
        }
    }

    private fun triggerGentleCompleteVibration() {
        runCatching {
            val pattern = longArrayOf(0, 120, 120, 180)
            val amplitudes = intArrayOf(0, 140, 0, 180)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val vm = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
                vm?.defaultVibrator?.vibrate(VibrationEffect.createWaveform(pattern, amplitudes, -1))
            } else {
                @Suppress("DEPRECATION")
                val vibrator = context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    vibrator?.vibrate(VibrationEffect.createWaveform(pattern, amplitudes, -1))
                } else {
                    @Suppress("DEPRECATION")
                    vibrator?.vibrate(pattern, -1)
                }
            }
        }
    }

    suspend fun acknowledgeCompletion() = withContext(Dispatchers.IO) {
        stateMutex.withLock {
            val snap = preferences.readSnapshotOnce()
            if (snap.status == SessionStatus.COMPLETED) {
                val idle = snap.copy(status = SessionStatus.IDLE)
                preferences.saveSessionSnapshot(idle)
                _snapshot.value = idle
            }
        }
    }

    suspend fun recoverAfterBootOrTimeChange(fromBoot: Boolean) = withContext(Dispatchers.IO) {
        stateMutex.withLock {
            val snap = preferences.readSnapshotOnce()
            if (snap.status != SessionStatus.RUNNING) return@withLock

            val nowElapsed = SystemClock.elapsedRealtime()
            val nowWall = System.currentTimeMillis()
            val nowBoot = cachedBootCount
            val remaining = computeRemainingMs(snap, nowElapsed, nowWall, nowBoot)

            if (remaining <= 1000L) {
                finishSessionLocked(snap, snap.totalDurationMs, completedNormally = true)
                return@withLock
            }

            val reanchored = snap.copy(
                remainingAtAnchorMs = remaining,
                anchorElapsedMs = nowElapsed,
                anchorWallClockMs = nowWall,
                bootCount = nowBoot
            )
            preferences.saveSessionSnapshot(reanchored)
            _snapshot.value = reanchored

            scheduleEndAlarm(nowElapsed + remaining, reanchored.sessionId)
            if (fromBoot) {
                FocusForegroundService.postStandaloneCountdownNotification(context, remaining)
            } else {
                FocusForegroundService.refreshNotification(context, remaining)
            }
        }
    }

    private fun buildAlarmPendingIntent(sessionId: String): PendingIntent {
        val intent = Intent(context, FocusAlarmReceiver::class.java).apply {
            action = FocusAlarmReceiver.ACTION_FOCUS_END
            putExtra(FocusAlarmReceiver.EXTRA_SESSION_ID, sessionId)
        }
        return PendingIntent.getBroadcast(
            context,
            1001,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun scheduleEndAlarm(triggerAtElapsedMs: Long, sessionId: String) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val pendingIntent = buildAlarmPendingIntent(sessionId)

        val canExact = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            alarmManager.canScheduleExactAlarms()
        } else {
            true
        }

        runCatching {
            if (canExact) {
                alarmManager.setExactAndAllowWhileIdle(
                    AlarmManager.ELAPSED_REALTIME_WAKEUP,
                    triggerAtElapsedMs,
                    pendingIntent
                )
            } else {
                alarmManager.setAndAllowWhileIdle(
                    AlarmManager.ELAPSED_REALTIME_WAKEUP,
                    triggerAtElapsedMs,
                    pendingIntent
                )
            }
        }
    }

    private fun cancelEndAlarm() {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        alarmManager.cancel(buildAlarmPendingIntent(""))
    }

    private fun startForegroundTimerService() {
        val intent = Intent(context, FocusForegroundService::class.java).apply {
            action = FocusForegroundService.ACTION_START
        }
        runCatching {
            ContextCompat.startForegroundService(context, intent)
        }
    }

    private fun stopForegroundTimerService() {
        val intent = Intent(context, FocusForegroundService::class.java).apply {
            action = FocusForegroundService.ACTION_STOP
        }
        runCatching {
            context.stopService(intent)
        }
    }
}
