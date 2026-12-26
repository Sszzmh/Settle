package com.settle.focus.service

/**
 * 纯逻辑前台应用与退出状态追踪器（无 Android 框架依赖，便于完整单元测试）：
 *
 * 解决 UsageStatsFocusGuard 在白名单应用退出后无法返回 Settle 的核心问题：
 * 1. 同时消费 ACTIVITY_RESUMED、ACTIVITY_PAUSED 与 ACTIVITY_STOPPED（Android O/P 对应 MOVE_TO_FOREGROUND / MOVE_TO_BACKGROUND），
 *    在桌面 Launcher / 多任务 Recents 不上报 ACTIVITY_RESUMED 的国产 ROM 与手势导航场景下，
 *    通过白名单应用的 PAUSED/STOPPED 状态精准识别“已退出白名单应用”；
 * 2. 匹配 className 避免同应用内 ActivityA -> ActivityB 跳转时由延迟到达的 ActivityA.STOPPED 误判退出，
 *    并对 PAUSED/STOPPED 设置合理的过渡宽限期（PAUSED 750ms / STOPPED 180ms），杜绝应用内切页误杀；
 * 3. 正确支持增量重叠窗口（INCREMENTAL_OVERLAP_MS），不再用 `ts < lastCursor` 误丢重叠窗口内晚刷盘事件；
 * 4. 在 Settle 自身回到前台（onSettleResumed）时推进时间下界 floorWallMs，防止旧的白名单 RESUMED 事件被重放覆写；
 * 5. 对系统墙钟回拨（NTP 校时）自动钳位游标，避免查询窗口倒挂导致守护停摆。
 */
internal class ForegroundUsageTracker(
    private val settlePackageName: String,
    private val settleMainClassName: String,
    private val initialLookbackMs: Long = DEFAULT_INITIAL_LOOKBACK_MS,
    private val incrementalOverlapMs: Long = DEFAULT_INCREMENTAL_OVERLAP_MS,
    private val pausedExitGraceMs: Long = DEFAULT_PAUSED_EXIT_GRACE_MS,
    private val stoppedExitGraceMs: Long = DEFAULT_STOPPED_EXIT_GRACE_MS
) {
    companion object {
        const val DEFAULT_INITIAL_LOOKBACK_MS = 10 * 60_000L
        const val DEFAULT_INCREMENTAL_OVERLAP_MS = 1_500L
        const val DEFAULT_PAUSED_EXIT_GRACE_MS = 750L
        const val DEFAULT_STOPPED_EXIT_GRACE_MS = 180L
    }

    enum class EventKind {
        RESUMED,
        PAUSED,
        STOPPED
    }

    data class TrackedEvent(
        val packageName: String,
        val className: String?,
        val kind: EventKind,
        val timeStampWallMs: Long
    )

    private enum class ExitState {
        NONE,
        PAUSED,
        STOPPED
    }

    var currentPackage: String? = null
        private set

    var currentClass: String? = null
        private set

    private var currentResumedWallMs: Long = 0L
    private var floorWallMs: Long = 0L
    private var lastCursorWallMs: Long = 0L

    private var exitState: ExitState = ExitState.NONE
    private var exitEventWallMs: Long = 0L
    private var exitObservedElapsedMs: Long = 0L

    fun reset(nowWallMs: Long, settleInForeground: Boolean) {
        lastCursorWallMs = (nowWallMs - initialLookbackMs).coerceAtLeast(0L)
        floorWallMs = 0L
        currentResumedWallMs = 0L
        clearExitState()
        if (settleInForeground) {
            onSettleResumed(nowWallMs)
        } else {
            currentPackage = null
            currentClass = null
        }
    }

    fun onSettleResumed(nowWallMs: Long) {
        currentPackage = settlePackageName
        currentClass = settleMainClassName
        currentResumedWallMs = nowWallMs
        floorWallMs = (nowWallMs - 100L).coerceAtLeast(0L)
        if (lastCursorWallMs < nowWallMs) {
            lastCursorWallMs = nowWallMs
        }
        clearExitState()
    }

    /**
     * 计算本次 queryEvents 的起始时间；返回 null 表示无需查询。
     */
    fun computeQueryStartWallMs(nowWallMs: Long): Long? {
        if (nowWallMs <= 0L) return null
        // 墙钟回拨自愈：若系统校时导致时间倒退，将游标钳位到当前时间，避免永久跳过查询
        if (lastCursorWallMs > nowWallMs) {
            lastCursorWallMs = nowWallMs
        }
        if (floorWallMs > nowWallMs) {
            floorWallMs = (nowWallMs - 100L).coerceAtLeast(0L)
        }
        if (currentResumedWallMs > nowWallMs) {
            currentResumedWallMs = nowWallMs
        }

        val minLookback = (nowWallMs - initialLookbackMs).coerceAtLeast(0L)
        val rawStart = if (lastCursorWallMs <= 0L) {
            minLookback
        } else {
            (lastCursorWallMs - incrementalOverlapMs).coerceAtLeast(minLookback)
        }
        return if (rawStart < nowWallMs) rawStart else null
    }

    /**
     * 按时间顺序消费一批 UsageEvents。
     */
    fun consumeEvents(events: Iterable<TrackedEvent>, nowWallMs: Long, nowElapsedMs: Long) {
        var maxEventTs = lastCursorWallMs

        for (event in events) {
            val pkg = event.packageName
            if (pkg.isBlank()) continue
            val ts = event.timeStampWallMs
            if (ts < floorWallMs) continue

            if (ts > maxEventTs) {
                maxEventTs = ts
            }

            when (event.kind) {
                EventKind.RESUMED -> {
                    val isNewer = ts > currentResumedWallMs ||
                        (ts == currentResumedWallMs &&
                            (pkg != currentPackage || event.className != currentClass))
                    if (isNewer) {
                        currentPackage = pkg
                        currentClass = event.className
                        currentResumedWallMs = ts
                        clearExitState()
                    }
                }

                EventKind.PAUSED, EventKind.STOPPED -> {
                    if (pkg != currentPackage) continue
                    if (ts < currentResumedWallMs) continue
                    if (!matchesCurrentClass(event.className)) continue

                    val newExitState = if (event.kind == EventKind.STOPPED) {
                        ExitState.STOPPED
                    } else {
                        ExitState.PAUSED
                    }
                    // STOPPED 优先级高于 PAUSED，不从 STOPPED 降级回 PAUSED
                    if (exitState == ExitState.STOPPED && newExitState == ExitState.PAUSED) {
                        continue
                    }
                    // 同一退出事件在重叠窗口重扫时保留最早观测时间，确保宽限计时稳定推进
                    if (exitState == ExitState.NONE) {
                        exitState = newExitState
                        exitEventWallMs = ts
                        exitObservedElapsedMs = nowElapsedMs
                    } else if (exitState == ExitState.PAUSED && newExitState == ExitState.STOPPED) {
                        exitState = ExitState.STOPPED
                        if (ts > exitEventWallMs) {
                            exitEventWallMs = ts
                        }
                    } else if (ts > exitEventWallMs) {
                        exitEventWallMs = ts
                    }
                }
            }
        }

        lastCursorWallMs = maxEventTs.coerceAtMost(nowWallMs)
    }

    /**
     * 当前记录的前台应用是否已退出前台且无新应用接管（如退出白名单或切后台回到桌面/多任务）。
     */
    fun hasCurrentForegroundExited(nowElapsedMs: Long): Boolean {
        if (currentPackage.isNullOrBlank()) return false
        val requiredGraceMs = when (exitState) {
            ExitState.NONE -> return false
            ExitState.PAUSED -> pausedExitGraceMs
            ExitState.STOPPED -> stoppedExitGraceMs
        }
        return (nowElapsedMs - exitObservedElapsedMs) >= requiredGraceMs
    }

    private fun matchesCurrentClass(eventClass: String?): Boolean {
        val activeClass = currentClass
        if (activeClass.isNullOrBlank() || eventClass.isNullOrBlank()) return true
        return activeClass == eventClass
    }

    private fun clearExitState() {
        exitState = ExitState.NONE
        exitEventWallMs = 0L
        exitObservedElapsedMs = 0L
    }
}
