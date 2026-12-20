package com.settle.focus.domain

import android.graphics.drawable.Drawable

enum class SessionStatus {
    IDLE,
    RUNNING,
    COMPLETED
}

enum class FocusBackdrop(
    val key: String,
    val title: String,
    val subtitle: String,
    val isDark: Boolean
) {
    SLATE("slate", "深岩", "炭黑哑光石纹", true),
    ARCHITECTURE("architecture", "光影", "清水建筑极简", true),
    MIST("mist", "雾岚", "静谧远山微雾", true),
    WARM_STONE("warm_stone", "暖石", "极简柔和留白", false),
    CUSTOM("custom", "相册", "自定义背景图", true);

    companion object {
        fun fromKey(key: String?): FocusBackdrop =
            entries.firstOrNull { it.key == key } ?: SLATE
    }
}

data class ActiveSessionSnapshot(
    val status: SessionStatus = SessionStatus.IDLE,
    val sessionId: String = "",
    val totalDurationMs: Long = 45 * 60_000L,
    val remainingAtAnchorMs: Long = 0L,
    val anchorElapsedMs: Long = 0L,
    val anchorWallClockMs: Long = 0L,
    val bootCount: Int = 0,
    val sessionWhitelist: Set<String> = emptySet(),
    val lastCompletedDurationMs: Long = 0L,
    val lastCompletedWasEarlyExit: Boolean = false
)

data class InstalledAppInfo(
    val packageName: String,
    val label: String,
    val icon: Drawable? = null
)

enum class OemBrand(val displayName: String) {
    XIAOMI("小米 / 红米 (HyperOS / MIUI)"),
    OPPO("OPPO / 一加 / 真我 (ColorOS)"),
    VIVO("vivo / iQOO (OriginOS)"),
    HUAWEI_HONOR("华为 / 荣耀 (HarmonyOS / MagicOS)"),
    OTHER("Android 原生 / 其他机型")
}

data class PermissionHealth(
    val accessibilityEnabled: Boolean = false,
    val overlayGranted: Boolean = false,
    val notificationGranted: Boolean = true,
    val exactAlarmGranted: Boolean = true,
    val ignoringBatteryOptimizations: Boolean = false
) {
    val coreReady: Boolean
        get() = accessibilityEnabled && overlayGranted && notificationGranted
}
