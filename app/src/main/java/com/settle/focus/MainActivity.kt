package com.settle.focus

import android.app.Activity
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.settle.focus.domain.SessionStatus
import com.settle.focus.service.FocusAccessibilityService
import com.settle.focus.service.UsageStatsFocusGuard
import com.settle.focus.ui.SettleViewModel
import com.settle.focus.ui.screens.AppPickerScreen
import com.settle.focus.ui.screens.FocusCompleteScreen
import com.settle.focus.ui.screens.FocusScreen
import com.settle.focus.ui.screens.HistoryScreen
import com.settle.focus.ui.screens.HomeScreen
import com.settle.focus.ui.screens.PermissionWizardScreen
import com.settle.focus.ui.screens.SettingsScreen
import com.settle.focus.ui.theme.SettleColors
import com.settle.focus.ui.theme.SettleTheme

class MainActivity : ComponentActivity() {

    companion object {
        const val EXTRA_FROM_UNLOCK_OR_GUARD = "extra_from_unlock_or_guard"
        const val EXTRA_BLOCKED_APP_LABEL = "extra_blocked_app_label"

        @Volatile
        var isInForeground: Boolean = false
            private set
    }

    private val viewModel: SettleViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        configureLockScreenBehavior()
        handleIncomingIntent(intent)

        setContent {
            val userSettings by viewModel.userSettings.collectAsStateWithLifecycle()
            SettleTheme(appTheme = userSettings.appColorTheme) {
                SettleAppRoot(viewModel = viewModel)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
    }

    override fun onResume() {
        super.onResume()
        isInForeground = true
        (application as? SettleApplication)?.sessionManager?.ensureForegroundGuardRunningIfActive()
        UsageStatsFocusGuard.onSettleMainResumed()
        FocusAccessibilityService.onSettleMainResumed()
        viewModel.onForegroundResumed()
    }

    override fun onPause() {
        isInForeground = false
        super.onPause()
        val app = application as? SettleApplication
        if (app?.sessionManager?.isFocusActive() == true) {
            UsageStatsFocusGuard.onFocusScreenPaused()
            FocusAccessibilityService.onFocusScreenPaused()
        }
    }

    private fun configureLockScreenBehavior() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
        } else {
            @Suppress("DEPRECATION")
            window.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED)
        }
    }

    private fun handleIncomingIntent(intent: Intent?) {
        val blockedLabel = intent?.getStringExtra(EXTRA_BLOCKED_APP_LABEL)
        if (!blockedLabel.isNullOrBlank()) {
            viewModel.showBlockedAppBanner(blockedLabel)
            intent.removeExtra(EXTRA_BLOCKED_APP_LABEL)
        }
    }
}

private object IdleRoutes {
    const val HOME = "home"
    const val PICKER = "picker"
    const val PERMISSIONS = "permissions"
    const val HISTORY = "history"
    const val SETTINGS = "settings"
}

/**
 * 确定性三态根容器（v2.0）：
 * - 顶层完全不订阅高频倒计时状态，专注期零顶层重组；
 * - RUNNING / COMPLETED / IDLE 通过状态分支直接切换，彻底根除 NavHost.popUpTo(0) 清空返回栈导致的白屏卡顿与竞态。
 */
@Composable
private fun SettleAppRoot(viewModel: SettleViewModel) {
    val sessionSnapshot by viewModel.sessionSnapshot.collectAsStateWithLifecycle()
    val userSettings by viewModel.userSettings.collectAsStateWithLifecycle()
    val permissionHealth by viewModel.permissionHealth.collectAsStateWithLifecycle()
    val isStartingSession by viewModel.isStartingSession.collectAsStateWithLifecycle()

    var showPermissionsDuringFocus by rememberSaveable { mutableStateOf(false) }
    var previousStatus by rememberSaveable { mutableStateOf(sessionSnapshot.status) }
    var homeStartCooldownUntilMs by rememberSaveable { mutableStateOf(0L) }

    LaunchedEffect(sessionSnapshot.status) {
        if (sessionSnapshot.status != SessionStatus.RUNNING) {
            showPermissionsDuringFocus = false
        }
        // 从专注完成页或专注中退出返回首页时，附加 800ms 防误触冷却窗口
        if (sessionSnapshot.status == SessionStatus.IDLE && previousStatus != SessionStatus.IDLE) {
            homeStartCooldownUntilMs = SystemClock.elapsedRealtime() + 800L
        }
        previousStatus = sessionSnapshot.status
    }

    val view = LocalView.current
    val isCurrentSurfaceDark = when {
        sessionSnapshot.status == SessionStatus.RUNNING && !showPermissionsDuringFocus ->
            userSettings.backdrop.isDark
        else -> userSettings.appColorTheme.isDark
    }

    // 仅在明暗切换瞬间执行一次系统栏样式同步，替代原先每 500ms 触发的 SideEffect
    LaunchedEffect(isCurrentSurfaceDark) {
        val window = (view.context as? Activity)?.window ?: return@LaunchedEffect
        val controller = WindowCompat.getInsetsController(window, view)
        controller.isAppearanceLightStatusBars = !isCurrentSurfaceDark
        controller.isAppearanceLightNavigationBars = !isCurrentSurfaceDark
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(SettleColors.current.bg)
    ) {
        when (sessionSnapshot.status) {
            SessionStatus.RUNNING -> {
                if (showPermissionsDuringFocus) {
                    PermissionWizardScreen(
                        health = permissionHealth,
                        onBack = { showPermissionsDuringFocus = false },
                        onRefreshHealth = { viewModel.refreshPermissions() }
                    )
                } else {
                    val activeSessionApps by viewModel.activeSessionApps.collectAsStateWithLifecycle()
                    val focusNoticeMessage by viewModel.focusNoticeMessage.collectAsStateWithLifecycle()
                    FocusScreen(
                        sessionSnapshot = sessionSnapshot,
                        computeRemainingMs = { viewModel.computeRemainingMs(it) },
                        onCountdownExpired = { viewModel.onCountdownReachedZero() },
                        whitelistedApps = activeSessionApps,
                        backdrop = userSettings.backdrop,
                        customBackdropPath = userSettings.customBackdropPath,
                        keepScreenOn = userSettings.keepScreenOn,
                        remainingEarlyExits = userSettings.remainingEarlyExits,
                        accessibilityHealthy = permissionHealth.coreReady,
                        noticeMessage = focusNoticeMessage,
                        onLaunchApp = { pkg -> viewModel.launchWhitelistedApp(pkg) },
                        onSelectBackdrop = { viewModel.selectBackdrop(it) },
                        onShowNotice = { msg -> viewModel.showFocusNotice(msg) },
                        onRequestEarlyExit = {
                            viewModel.requestEarlyExit { /* status transitions to IDLE automatically */ }
                        },
                        onOpenPermissions = { showPermissionsDuringFocus = true }
                    )
                }
            }

            SessionStatus.COMPLETED -> {
                FocusCompleteScreen(
                    completedDurationMs = sessionSnapshot.lastCompletedDurationMs,
                    onDone = { viewModel.acknowledgeCompletion() }
                )
            }

            SessionStatus.IDLE -> {
                IdleNavigationHost(
                    viewModel = viewModel,
                    userSettings = userSettings,
                    permissionHealth = permissionHealth,
                    isStartingSession = isStartingSession,
                    homeStartCooldownUntilMs = homeStartCooldownUntilMs
                )
            }
        }
    }
}

@Composable
private fun IdleNavigationHost(
    viewModel: SettleViewModel,
    userSettings: com.settle.focus.domain.UserSettings,
    permissionHealth: com.settle.focus.domain.PermissionHealth,
    isStartingSession: Boolean,
    homeStartCooldownUntilMs: Long
) {
    val navController = rememberNavController()

    NavHost(
        navController = navController,
        startDestination = IdleRoutes.HOME
    ) {
        composable(IdleRoutes.HOME) {
            val savedWhitelistApps by viewModel.savedWhitelistApps.collectAsStateWithLifecycle()
            val todayFocusedMs by viewModel.todayFocusedMs.collectAsStateWithLifecycle()
            HomeScreen(
                selectedMinutes = userSettings.selectedDurationMinutes,
                savedWhitelistCount = userSettings.savedWhitelist.size,
                whitelistedApps = savedWhitelistApps,
                permissionHealth = permissionHealth,
                todayFocusedMs = todayFocusedMs,
                isStartingFocus = isStartingSession,
                startCooldownUntilElapsedMs = homeStartCooldownUntilMs,
                onSelectMinutes = { viewModel.selectDurationMinutes(it) },
                onOpenAppPicker = {
                    viewModel.loadAllAppsForPicker(force = false)
                    navController.navigate(IdleRoutes.PICKER)
                },
                onOpenPermissions = { navController.navigate(IdleRoutes.PERMISSIONS) },
                onOpenHistory = { navController.navigate(IdleRoutes.HISTORY) },
                onOpenSettings = { navController.navigate(IdleRoutes.SETTINGS) },
                onStartFocus = { viewModel.startFocus() }
            )
        }

        composable(IdleRoutes.PICKER) {
            val installedApps by viewModel.allInstalledApps.collectAsStateWithLifecycle()
            val appsLoading by viewModel.appsLoading.collectAsStateWithLifecycle()
            LaunchedEffect(Unit) {
                viewModel.loadAllAppsForPicker(force = false)
            }
            AppPickerScreen(
                installedApps = installedApps,
                isLoading = appsLoading,
                initialSelected = userSettings.savedWhitelist,
                onBack = { navController.popBackStack() },
                onSave = { selected ->
                    viewModel.updateWhitelist(selected)
                    navController.popBackStack()
                }
            )
        }

        composable(IdleRoutes.SETTINGS) {
            SettingsScreen(
                currentTheme = userSettings.appColorTheme,
                currentBackdrop = userSettings.backdrop,
                customBackdropPath = userSettings.customBackdropPath,
                keepScreenOn = userSettings.keepScreenOn,
                vibrateOnComplete = userSettings.vibrateOnComplete,
                remainingEarlyExits = userSettings.remainingEarlyExits,
                whitelistCount = userSettings.savedWhitelist.size,
                permissionHealth = permissionHealth,
                onSelectTheme = { viewModel.selectAppColorTheme(it) },
                onSelectBackdrop = { viewModel.selectBackdrop(it) },
                onPickCustomBackdrop = { uri -> viewModel.saveCustomBackdropFromUri(uri) },
                onClearCustomBackdrop = { viewModel.clearCustomBackdrop() },
                onToggleKeepScreenOn = { viewModel.setKeepScreenOn(it) },
                onToggleVibrateOnComplete = { viewModel.setVibrateOnComplete(it) },
                onOpenAppPicker = {
                    viewModel.loadAllAppsForPicker(force = false)
                    navController.navigate(IdleRoutes.PICKER)
                },
                onOpenPermissions = { navController.navigate(IdleRoutes.PERMISSIONS) },
                onBack = { navController.popBackStack() }
            )
        }

        composable(IdleRoutes.PERMISSIONS) {
            PermissionWizardScreen(
                health = permissionHealth,
                onBack = { navController.popBackStack() },
                onRefreshHealth = { viewModel.refreshPermissions() }
            )
        }

        composable(IdleRoutes.HISTORY) {
            val recentHistory by viewModel.recentHistory.collectAsStateWithLifecycle()
            HistoryScreen(
                records = recentHistory,
                onBack = { navController.popBackStack() }
            )
        }
    }
}
