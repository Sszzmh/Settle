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
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.util.UUID

class FocusSessionManager(
    private val context: Context,
    private val preferences: SessionPreferences,
    private val historyDao: FocusHistoryDao
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _snapshot = MutableStateFlow(ActiveSessionSnapshot())
    val snapshot: StateFlow<ActiveSessionSnapshot> = _snapshot.asStateFlow()

    init {
        scope.launch {
            preferences.sessionSnapshotFlow.collect { stored ->
                _snapshot.value = stored
            }
        }
    }

    fun currentBootCount(): Int =
        runCatching {
            Settings.Global.getInt(context.contentResolver, Settings.Global.BOOT_COUNT, 0)
        }.getOrDefault(0)

    fun computeRemainingMs(
        snap: ActiveSessionSnapshot = _snapshot.value,
        nowElapsedMs: Long = SystemClock.elapsedRealtime(),
        nowWallMs: Long = System.currentTimeMillis(),
        nowBootCount: Int = currentBootCount()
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

    suspend fun startSession(durationMinutes: Int, whitelist: Set<String>) {
        val durationMs = durationMinutes.coerceIn(1, 360) * 60_000L
        val nowElapsed = SystemClock.elapsedRealtime()
        val nowWall = System.currentTimeMillis()
        val bootCount = currentBootCount()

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

        preferences.setSelectedDurationMinutes(durationMinutes)
        preferences.saveSessionSnapshot(newSnapshot)
        _snapshot.value = newSnapshot

        scheduleEndAlarm(nowElapsed + durationMs, newSnapshot.sessionId)
        startForegroundTimerService()
    }

    suspend fun tryEarlyExit(): Boolean {
        val snap = preferences.readSnapshotOnce()
        if (snap.status != SessionStatus.RUNNING) return false

        val consumed = preferences.tryConsumeEarlyExitQuota()
        if (!consumed) return false

        val remaining = computeRemainingMs(snap)
        val actualMs = (snap.totalDurationMs - remaining).coerceAtLeast(0L)
        finishSessionInternal(snap, actualMs, completedNormally = false)
        return true
    }

    suspend fun completeIfExpiredOrForce(forceComplete: Boolean = false) {
        val snap = preferences.readSnapshotOnce()
        if (snap.status != SessionStatus.RUNNING) return

        val remaining = computeRemainingMs(snap)
        if (forceComplete || remaining <= 1000L) {
            finishSessionInternal(snap, snap.totalDurationMs, completedNormally = true)
        }
    }

    private suspend fun finishSessionInternal(
        snap: ActiveSessionSnapshot,
        actualDurationMs: Long,
        completedNormally: Boolean
    ) {
        cancelEndAlarm()

        val nowWall = System.currentTimeMillis()
        if (snap.sessionId.isNotBlank()) {
            historyDao.insertIgnore(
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

    suspend fun acknowledgeCompletion() {
        val snap = preferences.readSnapshotOnce()
        if (snap.status == SessionStatus.COMPLETED) {
            val idle = snap.copy(status = SessionStatus.IDLE)
            preferences.saveSessionSnapshot(idle)
            _snapshot.value = idle
        }
    }

    suspend fun recoverAfterBootOrTimeChange(fromBoot: Boolean) {
        val snap = preferences.readSnapshotOnce()
        if (snap.status != SessionStatus.RUNNING) return

        val nowElapsed = SystemClock.elapsedRealtime()
        val nowWall = System.currentTimeMillis()
        val nowBoot = currentBootCount()
        val remaining = computeRemainingMs(snap, nowElapsed, nowWall, nowBoot)

        if (remaining <= 1000L) {
            finishSessionInternal(snap, snap.totalDurationMs, completedNormally = true)
            return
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
