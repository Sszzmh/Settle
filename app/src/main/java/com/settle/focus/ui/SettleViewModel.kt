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
import com.settle.focus.domain.InstalledAppInfo
import com.settle.focus.domain.PermissionHealth
import com.settle.focus.domain.SessionStatus
import com.settle.focus.permissions.PermissionAndOemHelper
import com.settle.focus.service.FocusAccessibilityService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.time.LocalDate
import java.time.ZoneId

class SettleViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application as SettleApplication
    private val preferences = app.preferences
    private val sessionManager = app.sessionManager
    private val appsRepo = app.installedAppsRepository
    private val historyDao = app.database.focusHistoryDao()

    val sessionSnapshot: StateFlow<ActiveSessionSnapshot> = sessionManager.snapshot

    val selectedDurationMinutes: StateFlow<Int> = preferences.selectedDurationMinutesFlow
        .stateIn(viewModelScope, SharingStarted.Eagerly, 45)

    val savedWhitelist: StateFlow<Set<String>> = preferences.savedWhitelistFlow
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptySet())

    val selectedBackdrop: StateFlow<FocusBackdrop> = preferences.backdropFlow
        .stateIn(viewModelScope, SharingStarted.Eagerly, FocusBackdrop.SLATE)

    val customBackdropPath: StateFlow<String?> = preferences.customBackdropPathFlow
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    val appColorTheme: StateFlow<AppColorTheme> = preferences.appColorThemeFlow
        .stateIn(viewModelScope, SharingStarted.Eagerly, AppColorTheme.WARM_PAPER)

    val keepScreenOn: StateFlow<Boolean> = preferences.keepScreenOnFlow
        .stateIn(viewModelScope, SharingStarted.Eagerly, false)

    val vibrateOnComplete: StateFlow<Boolean> = preferences.vibrateOnCompleteFlow
        .stateIn(viewModelScope, SharingStarted.Eagerly, true)

    val remainingEarlyExits: StateFlow<Int> = preferences.remainingEarlyExitsThisMonthFlow
        .stateIn(viewModelScope, SharingStarted.Eagerly, 3)

    val recentHistory: StateFlow<List<FocusHistoryEntity>> = historyDao.observeRecent()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val todayStartMs: Long
        get() = LocalDate.now().atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()

    val todayFocusedMs: StateFlow<Long> = historyDao.observeTotalDurationSince(todayStartMs)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0L)

    private val _installedApps = MutableStateFlow<List<InstalledAppInfo>>(emptyList())
    val installedApps: StateFlow<List<InstalledAppInfo>> = _installedApps.asStateFlow()

    private val _appsLoading = MutableStateFlow(false)
    val appsLoading: StateFlow<Boolean> = _appsLoading.asStateFlow()

    private val _remainingMs = MutableStateFlow(0L)
    val remainingMs: StateFlow<Long> = _remainingMs.asStateFlow()

    private val _permissionHealth = MutableStateFlow(PermissionAndOemHelper.checkHealth(app))
    val permissionHealth: StateFlow<PermissionHealth> = _permissionHealth.asStateFlow()

    private val _focusNoticeMessage = MutableStateFlow<String?>(null)
    val focusNoticeMessage: StateFlow<String?> = _focusNoticeMessage.asStateFlow()

    init {
        refreshInstalledApps()
        startTickerLoop()
    }

    private fun startTickerLoop() {
        viewModelScope.launch {
            while (isActive) {
                val snap = sessionSnapshot.value
                if (snap.status == SessionStatus.RUNNING) {
                    val left = sessionManager.computeRemainingMs(snap)
                    _remainingMs.value = left
                    if (left <= 0L) {
                        sessionManager.completeIfExpiredOrForce(forceComplete = false)
                    }
                } else {
                    _remainingMs.value = 0L
                }
                delay(500L)
            }
        }
    }

    fun refreshPermissions() {
        _permissionHealth.value = PermissionAndOemHelper.checkHealth(app)
    }

    fun refreshInstalledApps(force: Boolean = false) {
        viewModelScope.launch {
            _appsLoading.value = true
            _installedApps.value = appsRepo.loadLaunchableApps(forceRefresh = force)
            _appsLoading.value = false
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

    fun startFocus() {
        viewModelScope.launch {
            val minutes = selectedDurationMinutes.value
            val whitelist = savedWhitelist.value
            _remainingMs.value = minutes * 60_000L
            sessionManager.startSession(minutes, whitelist)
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
            val destPath = withContext(Dispatchers.IO) {
                runCatching {
                    // 清理旧自定义壁纸，并使用带时间戳的新文件名防止 Coil 缓存旧图
                    app.filesDir.listFiles()?.forEach { file ->
                        if (file.name.startsWith("custom_backdrop_")) {
                            file.delete()
                        }
                    }
                    val outFile = File(app.filesDir, "custom_backdrop_${System.currentTimeMillis()}.jpg")
                    app.contentResolver.openInputStream(uri)?.use { input ->
                        outFile.outputStream().use { output ->
                            input.copyTo(output)
                        }
                    }
                    outFile.absolutePath
                }.getOrNull()
            }
            if (!destPath.isNullOrBlank()) {
                preferences.setCustomBackdropPath(destPath)
            }
        }
    }

    fun clearCustomBackdrop() {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                app.filesDir.listFiles()?.forEach { file ->
                    if (file.name.startsWith("custom_backdrop_")) {
                        file.delete()
                    }
                }
            }
            preferences.setCustomBackdropPath(null)
        }
    }

    fun showBlockedAppBanner(label: String?) {
        if (label.isNullOrBlank()) return
        FocusAccessibilityService.clearBlockedNotice()
        showFocusNotice("专注中，暂不开放 $label")
    }

    fun showFocusNotice(message: String) {
        _focusNoticeMessage.value = message
        viewModelScope.launch {
            delay(3_200L)
            if (_focusNoticeMessage.value == message) {
                _focusNoticeMessage.value = null
            }
        }
    }

    fun syncBlockedBannerFromService() {
        val label = FocusAccessibilityService.lastBlockedAppLabel
        val ts = FocusAccessibilityService.lastBlockedTimestampMs
        if (!label.isNullOrBlank() && System.currentTimeMillis() - ts < 4_000L) {
            showBlockedAppBanner(label)
        }
    }
}
