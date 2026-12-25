package com.settle.focus.ui

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.settle.focus.SettleApplication
import com.settle.focus.data.FocusHistoryEntity
import com.settle.focus.domain.ActiveSessionSnapshot
import com.settle.focus.domain.AppColorTheme
import com.settle.focus.domain.FocusBackdrop
import com.settle.focus.domain.ImmutableAppList
import com.settle.focus.domain.PermissionHealth
import com.settle.focus.domain.UserSettings
import com.settle.focus.permissions.PermissionAndOemHelper
import com.settle.focus.service.FocusAccessibilityService
import com.settle.focus.service.UsageStatsFocusGuard
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.ZoneId

/**
 * 精简响应式 ViewModel（v2.0）：
 * 1. 彻底移除 500ms 全局永久 Ticker 与 _remainingMs（消除整棵导航树每 500ms 重组）；
 * 2. 将 8 个 Eagerly DataStore 协程收敛为单一 userSettings 流（WhileSubscribed）；
 * 3. permissionHealth 响应式订阅 FocusAccessibilityService.serviceConnectedFlow，
 *    无障碍重连瞬间毫秒级自动刷新，消除冷启动“假未开启”状态；
 * 4. 冷启动仅按需加载白名单应用元信息（3~8 个），全机列表延迟到打开选择器加载；
 * 5. todayFocusedMs 动态追踪自然日零点，跨午夜自动归零。
 */
@OptIn(ExperimentalCoroutinesApi::class)
class SettleViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application as SettleApplication
    private val preferences get() = app.preferences
    private val sessionManager get() = app.sessionManager
    private val appsRepo get() = app.installedAppsRepository
    private val backdropLoader get() = app.backdropImageLoader
    private val historyDao get() = app.database.focusHistoryDao()

    val sessionSnapshot: StateFlow<ActiveSessionSnapshot> = sessionManager.snapshot
    val isStartingSession: StateFlow<Boolean> = sessionManager.isStartingSession

    val userSettings: StateFlow<UserSettings> = preferences.userSettingsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), UserSettings())

    val recentHistory: StateFlow<List<FocusHistoryEntity>> = historyDao.observeRecent()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val currentDayStartMs = MutableStateFlow(computeTodayStartMs())

    val todayFocusedMs: StateFlow<Long> = currentDayStartMs
        .flatMapLatest { sinceMs -> historyDao.observeTotalDurationSince(sinceMs) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0L)

    /**
     * 首页展示的已选白名单应用列表（仅加载勾选的 3~8 个包，毫秒级冷启动）。
     */
    val savedWhitelistApps: StateFlow<ImmutableAppList> = userSettings
        .map { it.savedWhitelist }
        .distinctUntilChanged()
        .map { pkgs -> ImmutableAppList(appsRepo.loadAppsByPackages(pkgs)) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ImmutableAppList())

    /**
     * 专注态启动台白名单应用列表。
     */
    val activeSessionApps: StateFlow<ImmutableAppList> = sessionSnapshot
        .map { it.sessionWhitelist }
        .distinctUntilChanged()
        .map { pkgs -> ImmutableAppList(appsRepo.loadAppsByPackages(pkgs)) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ImmutableAppList())

    /**
     * 应用选择器全量列表（仅在打开 AppPickerScreen 时按需加载，不含 Drawable）。
     */
    private val _allInstalledApps = MutableStateFlow(ImmutableAppList())
    val allInstalledApps: StateFlow<ImmutableAppList> = _allInstalledApps.asStateFlow()

    private val _appsLoading = MutableStateFlow(false)
    val appsLoading: StateFlow<Boolean> = _appsLoading.asStateFlow()

    private val permissionRefreshTick = MutableStateFlow(0L)

    val permissionHealth: StateFlow<PermissionHealth> = combine(
        FocusAccessibilityService.serviceConnectedFlow,
        permissionRefreshTick
    ) { _, _ ->
        PermissionAndOemHelper.checkHealth(app)
    }.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5_000),
        PermissionAndOemHelper.checkHealth(app)
    )

    private val _focusNoticeMessage = MutableStateFlow<String?>(null)
    val focusNoticeMessage: StateFlow<String?> = _focusNoticeMessage.asStateFlow()
    private var noticeDismissJob: Job? = null

    private fun computeTodayStartMs(): Long =
        LocalDate.now().atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()

    fun onForegroundResumed() {
        refreshPermissions()
        refreshTodayBoundaryIfNeeded()
        syncBlockedBannerFromService()
    }

    fun refreshPermissions() {
        permissionRefreshTick.value = System.nanoTime()
    }

    fun refreshTodayBoundaryIfNeeded() {
        val latest = computeTodayStartMs()
        if (currentDayStartMs.value != latest) {
            currentDayStartMs.value = latest
        }
    }

    fun loadAllAppsForPicker(force: Boolean = false) {
        if (!force && _allInstalledApps.value.items.isNotEmpty()) return
        viewModelScope.launch {
            _appsLoading.value = true
            try {
                _allInstalledApps.value = ImmutableAppList(appsRepo.loadLaunchableApps(forceRefresh = force))
            } finally {
                _appsLoading.value = false
            }
        }
    }

    fun selectDurationMinutes(minutes: Int) {
        viewModelScope.launch {
            preferences.setSelectedDurationMinutes(minutes)
        }
    }

    fun updateWhitelist(packages: Set<String>) {
        viewModelScope.launch {
            preferences.setSavedWhitelist(packages)
        }
    }

    fun selectAppColorTheme(theme: AppColorTheme) {
        viewModelScope.launch {
            preferences.setAppColorTheme(theme)
        }
    }

    fun setKeepScreenOn(enabled: Boolean) {
        viewModelScope.launch {
            preferences.setKeepScreenOn(enabled)
        }
    }

    fun setVibrateOnComplete(enabled: Boolean) {
        viewModelScope.launch {
            preferences.setVibrateOnComplete(enabled)
        }
    }

    /**
     * 委托给 Application 级非可取消作用域发起原子专注启动，
     * 杜绝 Activity/ViewModel 退出取消协程导致“点开启却未生效”。
     */
    fun startFocus() {
        val settings = userSettings.value
        sessionManager.startSessionAsync(
            durationMinutes = settings.selectedDurationMinutes,
            whitelist = settings.savedWhitelist
        )
    }

    fun computeRemainingMs(snap: ActiveSessionSnapshot = sessionSnapshot.value): Long {
        return sessionManager.computeRemainingMs(snap)
    }

    fun onCountdownReachedZero() {
        viewModelScope.launch {
            sessionManager.completeIfExpiredOrForce(forceComplete = false)
        }
    }

    fun requestEarlyExit(onResult: (Boolean) -> Unit) {
        viewModelScope.launch {
            val ok = sessionManager.tryEarlyExit()
            onResult(ok)
        }
    }

    fun acknowledgeCompletion() {
        viewModelScope.launch {
            sessionManager.acknowledgeCompletion()
        }
    }

    fun launchWhitelistedApp(packageName: String): Boolean {
        UsageStatsFocusGuard.markLaunchingWhitelistedApp()
        FocusAccessibilityService.markLaunchingWhitelistedApp()
        val ok = appsRepo.launchApp(packageName)
        if (!ok) {
            showFocusNotice("无法打开该应用，可能已被卸载或停用")
        }
        return ok
    }

    fun selectBackdrop(backdrop: FocusBackdrop) {
        viewModelScope.launch {
            preferences.setBackdrop(backdrop)
        }
    }

    fun saveCustomBackdropFromUri(uri: Uri) {
        viewModelScope.launch {
            val destPath = backdropLoader.saveCompressedCustomBackdrop(uri)
            if (!destPath.isNullOrBlank()) {
                preferences.setCustomBackdropPath(destPath)
            }
        }
    }

    fun clearCustomBackdrop() {
        viewModelScope.launch {
            backdropLoader.clearCustomBackdrops()
            preferences.setCustomBackdropPath(null)
        }
    }

    fun showBlockedAppBanner(label: String?) {
        if (label.isNullOrBlank()) return
        UsageStatsFocusGuard.clearBlockedNotice()
        FocusAccessibilityService.clearBlockedNotice()
        showFocusNotice("专注中，暂不开放 $label")
    }

    fun showFocusNotice(message: String) {
        _focusNoticeMessage.value = message
        noticeDismissJob?.cancel()
        noticeDismissJob = viewModelScope.launch {
            delay(3_200L)
            if (_focusNoticeMessage.value == message) {
                _focusNoticeMessage.value = null
            }
        }
    }

    fun syncBlockedBannerFromService() {
        val now = System.currentTimeMillis()
        val usageLabel = UsageStatsFocusGuard.lastBlockedAppLabel
        val usageTs = UsageStatsFocusGuard.lastBlockedTimestampMs
        if (!usageLabel.isNullOrBlank() && now - usageTs < 4_000L) {
            showBlockedAppBanner(usageLabel)
            return
        }
        val label = FocusAccessibilityService.lastBlockedAppLabel
        val ts = FocusAccessibilityService.lastBlockedTimestampMs
        if (!label.isNullOrBlank() && now - ts < 4_000L) {
            showBlockedAppBanner(label)
        }
    }
}
