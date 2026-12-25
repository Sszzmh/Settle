package com.settle.focus.domain

import androidx.compose.runtime.Immutable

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
        private val byKey = entries.associateBy { it.key }
        fun fromKey(key: String?): AppColorTheme = byKey[key] ?: WARM_PAPER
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
        private val byKey = entries.associateBy { it.key }
        fun fromKey(key: String?): FocusBackdrop = byKey[key] ?: SLATE
    }
}

@Immutable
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
) {
    /**
     * 预计算预计结束的墙钟时间戳，避免在 UI 倒计时刷新期间反复推算与分配格式化对象。
     */
    val estimatedEndWallClockMs: Long
        get() = anchorWallClockMs + remainingAtAnchorMs.coerceAtLeast(0L)
}

/**
 * 聚合用户偏好快照：替代原先 8 个独立 SharingStarted.Eagerly DataStore 协程，
 * 消除每次单字段写入触发的全量流广播放大。
 */
@Immutable
data class UserSettings(
    val selectedDurationMinutes: Int = 45,
    val savedWhitelist: Set<String> = emptySet(),
    val backdrop: FocusBackdrop = FocusBackdrop.SLATE,
    val customBackdropPath: String? = null,
    val appColorTheme: AppColorTheme = AppColorTheme.WARM_PAPER,
    val keepScreenOn: Boolean = false,
    val vibrateOnComplete: Boolean = true,
    val remainingEarlyExits: Int = 3,
    val onboardingDone: Boolean = false
)

/**
 * 轻量不可变应用元信息：彻底剥离 android.graphics.drawable.Drawable，
 * 使模型满足 Compose 强稳定跳过（Skipping），图标转由 AppIconCache 异步按需加载。
 */
@Immutable
data class InstalledAppInfo(
    val packageName: String,
    val label: String,
    val searchKey: String = "${label.lowercase()} ${packageName.lowercase()}"
)

/**
 * 不可变列表包装器，保障 Compose 列表参数稳定可跳过重组。
 */
@Immutable
data class ImmutableAppList(
    val items: List<InstalledAppInfo> = emptyList()
)

enum class OemBrand(val displayName: String) {
    XIAOMI("小米 / 红米 (HyperOS / MIUI)"),
    OPPO("OPPO / 一加 / 真我 (ColorOS)"),
    VIVO("vivo / iQOO (OriginOS)"),
    HUAWEI_HONOR("华为 / 荣耀 (HarmonyOS / MagicOS)"),
    OTHER("Android 原生 / 其他机型")
}

@Immutable
data class PermissionHealth(
    val usageStatsGranted: Boolean = false,
    val accessibilityEnabled: Boolean = false,
    val overlayGranted: Boolean = false,
    val notificationGranted: Boolean = true,
    val exactAlarmGranted: Boolean = true,
    val ignoringBatteryOptimizations: Boolean = false
) {
    val coreReady: Boolean
        get() = usageStatsGranted && overlayGranted && notificationGranted
}
