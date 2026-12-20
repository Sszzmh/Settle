package com.settle.focus.domain

import android.graphics.drawable.Drawable

enum class SessionStatus {
    IDLE,
    RUNNING,
    COMPLETED
}

enum class AppColorTheme(
    val key: String,
    val title: String,
    val subtitle: String,
    val isDark: Boolean
) {
    WARM_PAPER("warm_paper", "暖纸", "温润米白 · 深炭墨", false),
    PURE_WHITE("pure_white", "极简白", "纯粹白底 · 极黑字", false),
    PURE_BLACK("pure_black", "深邃黑", "极简暗黑 · 柔白字", true),
    COOL_STONE("cool_stone", "冷石", "极淡冷灰 · 铅墨色", false);

    companion object {
        fun fromKey(key: String?): AppColorTheme =
            entries.firstOrNull { it.key == key } ?: WARM_PAPER
    }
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
    CUSTOM("custom", "自定义", "相册精选壁纸", true);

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
