package com.settle.focus

import com.settle.focus.service.ForegroundUsageTracker
import com.settle.focus.service.ForegroundUsageTracker.EventKind
import com.settle.focus.service.ForegroundUsageTracker.TrackedEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ForegroundUsageTrackerTest {

    private val settlePkg = "com.settle.focus"
    private val settleMain = "com.settle.focus.MainActivity"
    private val whitelistPkg = "com.anki.study"
    private val blockedPkg = "com.video.distract"
    private val launcherPkg = "com.bbk.launcher2"

    private fun newTracker(): ForegroundUsageTracker = ForegroundUsageTracker(
        settlePackageName = settlePkg,
        settleMainClassName = settleMain,
        initialLookbackMs = 60_000L,
        incrementalOverlapMs = 1_500L,
        pausedExitGraceMs = 750L,
        stoppedExitGraceMs = 180L
    )

    @Test
    fun enterAndExitWhitelist_withLauncherResumed_switchesToLauncherImmediately() {
        val tracker = newTracker()
        tracker.reset(nowWallMs = 10_000L, settleInForeground = true)

        // 进入白名单应用
        tracker.consumeEvents(
            events = listOf(
                TrackedEvent(settlePkg, settleMain, EventKind.PAUSED, 10_200L),
                TrackedEvent(whitelistPkg, "StudyActivity", EventKind.RESUMED, 10_250L),
                TrackedEvent(settlePkg, settleMain, EventKind.STOPPED, 10_400L)
            ),
            nowWallMs = 10_500L,
            nowElapsedMs = 1_000L
        )
        assertEquals(whitelistPkg, tracker.currentPackage)
        assertFalse(tracker.hasCurrentForegroundExited(nowElapsedMs = 2_000L))

        // 退出白名单应用，系统上报 Launcher RESUMED
        tracker.consumeEvents(
            events = listOf(
                TrackedEvent(whitelistPkg, "StudyActivity", EventKind.PAUSED, 15_000L),
                TrackedEvent(launcherPkg, "Launcher", EventKind.RESUMED, 15_050L),
                TrackedEvent(whitelistPkg, "StudyActivity", EventKind.STOPPED, 15_200L)
            ),
            nowWallMs = 15_300L,
            nowElapsedMs = 6_000L
        )
        assertEquals(launcherPkg, tracker.currentPackage)
        assertFalse(tracker.hasCurrentForegroundExited(nowElapsedMs = 6_500L))
    }

    @Test
    fun enterAndExitWhitelist_withoutLauncherResumed_detectsExitAfterGrace() {
        val tracker = newTracker()
        tracker.reset(nowWallMs = 10_000L, settleInForeground = true)

        // 进入白名单应用
        tracker.consumeEvents(
            events = listOf(
                TrackedEvent(whitelistPkg, "StudyActivity", EventKind.RESUMED, 10_200L)
            ),
            nowWallMs = 10_300L,
            nowElapsedMs = 1_000L
        )
        assertEquals(whitelistPkg, tracker.currentPackage)

        // 退出白名单回到桌面/多任务，国产 ROM 未上报 Launcher 的 ACTIVITY_RESUMED，仅上报白名单 PAUSED + STOPPED
        tracker.consumeEvents(
            events = listOf(
                TrackedEvent(whitelistPkg, "StudyActivity", EventKind.PAUSED, 15_000L),
                TrackedEvent(whitelistPkg, "StudyActivity", EventKind.STOPPED, 15_120L)
            ),
            nowWallMs = 15_200L,
            nowElapsedMs = 6_000L
        )
        // 刚观测到退出，尚未超过 STOPPED 过渡宽限期（180ms）
        assertFalse(tracker.hasCurrentForegroundExited(nowElapsedMs = 6_100L))

        // 下一轮轮询（重叠窗口重扫相同事件）不会重置已观测时间，超过 180ms 即判定退出
        tracker.consumeEvents(
            events = listOf(
                TrackedEvent(whitelistPkg, "StudyActivity", EventKind.PAUSED, 15_000L),
                TrackedEvent(whitelistPkg, "StudyActivity", EventKind.STOPPED, 15_120L)
            ),
            nowWallMs = 15_550L,
            nowElapsedMs = 6_350L
        )
        assertTrue(tracker.hasCurrentForegroundExited(nowElapsedMs = 6_350L))
    }

    @Test
    fun whitelistInternalActivityTransition_doesNotTriggerFalseExit() {
        val tracker = newTracker()
        tracker.reset(nowWallMs = 10_000L, settleInForeground = true)

        tracker.consumeEvents(
            events = listOf(
                TrackedEvent(whitelistPkg, "ListActivity", EventKind.RESUMED, 10_200L)
            ),
            nowWallMs = 10_300L,
            nowElapsedMs = 1_000L
        )

        // 应用内从 ListActivity 跳转到 DetailActivity：先 PAUSED(ListActivity)，200ms 后 RESUMED(DetailActivity)
        tracker.consumeEvents(
            events = listOf(
                TrackedEvent(whitelistPkg, "ListActivity", EventKind.PAUSED, 12_000L)
            ),
            nowWallMs = 12_100L,
            nowElapsedMs = 2_800L
        )
        assertFalse(tracker.hasCurrentForegroundExited(nowElapsedMs = 3_000L))

        // DetailActivity RESUMED，随后旧 ListActivity 延迟到达 STOPPED（className 不同，必须忽略）
        tracker.consumeEvents(
            events = listOf(
                TrackedEvent(whitelistPkg, "DetailActivity", EventKind.RESUMED, 12_200L),
                TrackedEvent(whitelistPkg, "ListActivity", EventKind.STOPPED, 12_550L)
            ),
            nowWallMs = 12_600L,
            nowElapsedMs = 3_300L
        )
        assertEquals(whitelistPkg, tracker.currentPackage)
        assertEquals("DetailActivity", tracker.currentClass)
        assertFalse(tracker.hasCurrentForegroundExited(nowElapsedMs = 5_000L))
    }

    @Test
    fun returnToSettleThenSwitchToBackground_doesNotReplayStaleWhitelistEvent() {
        val tracker = newTracker()
        tracker.reset(nowWallMs = 10_000L, settleInForeground = true)

        // 第 1 次进入白名单
        tracker.consumeEvents(
            events = listOf(
                TrackedEvent(whitelistPkg, "StudyActivity", EventKind.RESUMED, 11_000L)
            ),
            nowWallMs = 11_100L,
            nowElapsedMs = 1_100L
        )
        assertEquals(whitelistPkg, tracker.currentPackage)

        // 自动返回 Settle 前台
        tracker.onSettleResumed(nowWallMs = 15_000L)
        assertEquals(settlePkg, tracker.currentPackage)
        assertFalse(tracker.hasCurrentForegroundExited(nowElapsedMs = 5_000L))

        // 从 Settle 按 Home 切到后台，若重叠查询中再次出现旧白名单事件，不得把当前前台覆写回白名单
        tracker.consumeEvents(
            events = listOf(
                TrackedEvent(whitelistPkg, "StudyActivity", EventKind.RESUMED, 11_000L),
                TrackedEvent(settlePkg, settleMain, EventKind.PAUSED, 16_000L),
                TrackedEvent(settlePkg, settleMain, EventKind.STOPPED, 16_100L)
            ),
            nowWallMs = 16_200L,
            nowElapsedMs = 6_200L
        )
        assertEquals(settlePkg, tracker.currentPackage)
        assertTrue(tracker.hasCurrentForegroundExited(nowElapsedMs = 6_450L))
    }

    @Test
    fun openingNonWhitelistApp_includingLateFlushedOverlapEvent_isDetected() {
        val tracker = newTracker()
        tracker.reset(nowWallMs = 10_000L, settleInForeground = true)

        // 先进入白名单，随后游标因白名单 PAUSED 推进到 15_200
        tracker.consumeEvents(
            events = listOf(
                TrackedEvent(whitelistPkg, "StudyActivity", EventKind.RESUMED, 10_200L),
                TrackedEvent(whitelistPkg, "StudyActivity", EventKind.PAUSED, 15_200L)
            ),
            nowWallMs = 15_300L,
            nowElapsedMs = 5_300L
        )

        // 重叠窗口内晚刷盘的非白名单应用 RESUMED 事件（时间戳 15_150 < 15_200，但 > currentResumedWallMs 10_200）
        tracker.consumeEvents(
            events = listOf(
                TrackedEvent(blockedPkg, "FeedActivity", EventKind.RESUMED, 15_150L)
            ),
            nowWallMs = 15_650L,
            nowElapsedMs = 5_650L
        )
        assertEquals(blockedPkg, tracker.currentPackage)
        assertFalse(tracker.hasCurrentForegroundExited(nowElapsedMs = 5_650L))
    }

    @Test
    fun wallClockBackwardJump_healsCursorWithoutStallingQueries() {
        val tracker = newTracker()
        tracker.reset(nowWallMs = 100_000L, settleInForeground = true)

        // 模拟 NTP 系统时间向后回拨 10 秒
        val queryStart = tracker.computeQueryStartWallMs(nowWallMs = 90_000L)
        assertNotNull(queryStart)
        assertTrue(queryStart!! < 90_000L)

        // 回拨后的新非白名单事件仍能正常捕获
        tracker.consumeEvents(
            events = listOf(
                TrackedEvent(blockedPkg, "FeedActivity", EventKind.RESUMED, 90_050L)
            ),
            nowWallMs = 90_100L,
            nowElapsedMs = 9_000L
        )
        assertEquals(blockedPkg, tracker.currentPackage)
    }

    @Test
    fun endFocusAndRestartNewSession_resetsPreviousForegroundState() {
        val tracker = newTracker()
        tracker.reset(nowWallMs = 10_000L, settleInForeground = true)
        tracker.consumeEvents(
            events = listOf(
                TrackedEvent(whitelistPkg, "StudyActivity", EventKind.RESUMED, 11_000L),
                TrackedEvent(whitelistPkg, "StudyActivity", EventKind.STOPPED, 12_000L)
            ),
            nowWallMs = 12_100L,
            nowElapsedMs = 2_000L
        )
        assertTrue(tracker.hasCurrentForegroundExited(nowElapsedMs = 2_300L))

        // 结束专注并开启新一轮专注
        tracker.reset(nowWallMs = 20_000L, settleInForeground = true)
        assertEquals(settlePkg, tracker.currentPackage)
        assertFalse(tracker.hasCurrentForegroundExited(nowElapsedMs = 10_000L))
    }
}
