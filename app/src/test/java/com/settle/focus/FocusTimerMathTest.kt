package com.settle.focus

import com.settle.focus.domain.ActiveSessionSnapshot
import com.settle.focus.domain.AppColorTheme
import com.settle.focus.domain.FocusBackdrop
import com.settle.focus.domain.InstalledAppInfo
import com.settle.focus.domain.PermissionHealth
import com.settle.focus.domain.SessionStatus
import com.settle.focus.ui.components.formatDurationTimer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FocusTimerMathTest {

    @Test
    fun formatDurationTimer_formatsMinutesAndSeconds() {
        assertEquals("00:00", formatDurationTimer(0L))
        assertEquals("00:01", formatDurationTimer(1_000L))
        assertEquals("01:00", formatDurationTimer(60_000L))
        assertEquals("45:00", formatDurationTimer(45 * 60_000L))
        assertEquals("1:00:00", formatDurationTimer(60 * 60_000L))
        assertEquals("1:30:05", formatDurationTimer((90 * 60 + 5) * 1_000L))
    }

    @Test
    fun enumLookup_mapsKeysAndFallsBackSafely() {
        assertEquals(AppColorTheme.PURE_BLACK, AppColorTheme.fromKey("pure_black"))
        assertEquals(AppColorTheme.WARM_PAPER, AppColorTheme.fromKey("unknown"))
        assertEquals(FocusBackdrop.ARCHITECTURE, FocusBackdrop.fromKey("architecture"))
        assertEquals(FocusBackdrop.SLATE, FocusBackdrop.fromKey(null))
    }

    @Test
    fun activeSessionSnapshot_computesEstimatedEndWallClock() {
        val snap = ActiveSessionSnapshot(
            status = SessionStatus.RUNNING,
            totalDurationMs = 45 * 60_000L,
            remainingAtAnchorMs = 30 * 60_000L,
            anchorWallClockMs = 1_700_000_000_000L
        )
        assertEquals(1_700_001_800_000L, snap.estimatedEndWallClockMs)
    }

    @Test
    fun installedAppInfo_precomputesLowercaseSearchKey() {
        val info = InstalledAppInfo(packageName = "com.Notability.App", label = "AnkiDroid")
        assertTrue(info.searchKey.contains("ankidroid"))
        assertTrue(info.searchKey.contains("com.notability.app"))
    }

    @Test
    fun permissionHealth_coreReadyUsesUsageStatsWithoutRequiringAccessibility() {
        val readyWithoutAccessibility = PermissionHealth(
            usageStatsGranted = true,
            accessibilityEnabled = false,
            overlayGranted = true,
            notificationGranted = true
        )
        assertTrue(readyWithoutAccessibility.coreReady)

        val missingUsageStats = PermissionHealth(
            usageStatsGranted = false,
            accessibilityEnabled = true,
            overlayGranted = true,
            notificationGranted = true
        )
        assertFalse(missingUsageStats.coreReady)
    }
}
