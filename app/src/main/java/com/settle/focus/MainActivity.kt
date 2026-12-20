package com.settle.focus

import android.app.Activity
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.settle.focus.domain.SessionStatus
import com.settle.focus.service.FocusAccessibilityService
import com.settle.focus.ui.SettleViewModel
import com.settle.focus.ui.screens.AppPickerScreen
import com.settle.focus.ui.screens.FocusCompleteScreen
import com.settle.focus.ui.screens.FocusScreen
import com.settle.focus.ui.screens.HistoryScreen
import com.settle.focus.ui.screens.HomeScreen
import com.settle.focus.ui.screens.PermissionWizardScreen
import com.settle.focus.ui.screens.SettingsScreen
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
            val appColorTheme by viewModel.appColorTheme.collectAsStateWithLifecycle()
            SettleTheme(appTheme = appColorTheme) {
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
        FocusAccessibilityService.onSettleMainResumed()
        viewModel.refreshPermissions()
        viewModel.syncBlockedBannerFromService()
    }

    override fun onPause() {
        isInForeground = false
        super.onPause()
        val app = application as? SettleApplication
        if (app?.sessionManager?.isFocusActive() == true) {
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

private object Routes {
    const val HOME = "home"
    const val PICKER = "picker"
    const val PERMISSIONS = "permissions"
    const val HISTORY = "history"
    const val SETTINGS = "settings"
    const val FOCUS = "focus"
    const val COMPLETE = "complete"
}

@Composable
private fun SettleAppRoot(viewModel: SettleViewModel) {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route

    val sessionSnapshot by viewModel.sessionSnapshot.collectAsStateWithLifecycle()
    val selectedMinutes by viewModel.selectedDurationMinutes.collectAsStateWithLifecycle()
    val savedWhitelist by viewModel.savedWhitelist.collectAsStateWithLifecycle()
    val installedApps by viewModel.installedApps.collectAsStateWithLifecycle()
    val appsLoading by viewModel.appsLoading.collectAsStateWithLifecycle()
    val remainingMs by viewModel.remainingMs.collectAsStateWithLifecycle()
    val backdrop by viewModel.selectedBackdrop.collectAsStateWithLifecycle()
    val customBackdropPath by viewModel.customBackdropPath.collectAsStateWithLifecycle()
    val appColorTheme by viewModel.appColorTheme.collectAsStateWithLifecycle()
    val keepScreenOn by viewModel.keepScreenOn.collectAsStateWithLifecycle()
    val vibrateOnComplete by viewModel.vibrateOnComplete.collectAsStateWithLifecycle()
    val remainingEarlyExits by viewModel.remainingEarlyExits.collectAsStateWithLifecycle()
    val permissionHealth by viewModel.permissionHealth.collectAsStateWithLifecycle()
    val focusNoticeMessage by viewModel.focusNoticeMessage.collectAsStateWithLifecycle()
    val recentHistory by viewModel.recentHistory.collectAsStateWithLifecycle()
    val todayFocusedMs by viewModel.todayFocusedMs.collectAsStateWithLifecycle()

    // 根据当前页面的真实背景明暗动态调整状态栏与导航栏图标颜色
    val view = LocalView.current
    val isCurrentSurfaceDark = if (currentRoute == Routes.FOCUS) {
        backdrop.isDark
    } else {
        appColorTheme.isDark
    }
    SideEffect {
        val window = (view.context as? Activity)?.window ?: return@SideEffect
        val controller = WindowCompat.getInsetsController(window, view)
        controller.isAppearanceLightStatusBars = !isCurrentSurfaceDark
        controller.isAppearanceLightNavigationBars = !isCurrentSurfaceDark
    }

    LaunchedEffect(sessionSnapshot.status) {
        val route = navController.currentDestination?.route
        when (sessionSnapshot.status) {
            SessionStatus.RUNNING -> {
                if (route != Routes.FOCUS && route != Routes.PERMISSIONS) {
                    navController.navigate(Routes.FOCUS) {
                        popUpTo(0) { inclusive = true }
                        launchSingleTop = true
                    }
                }
            }
            SessionStatus.COMPLETED -> {
                if (route != Routes.COMPLETE) {
                    navController.navigate(Routes.COMPLETE) {
                        popUpTo(0) { inclusive = true }
                        launchSingleTop = true
                    }
                }
            }
            SessionStatus.IDLE -> {
                if (route == Routes.FOCUS || route == Routes.COMPLETE) {
                    navController.navigate(Routes.HOME) {
                        popUpTo(0) { inclusive = true }
                        launchSingleTop = true
                    }
                }
            }
        }
    }

    NavHost(
        navController = navController,
        startDestination = Routes.HOME
    ) {
        composable(Routes.HOME) {
            HomeScreen(
                selectedMinutes = selectedMinutes,
                savedWhitelist = savedWhitelist,
                installedApps = installedApps,
                permissionHealth = permissionHealth,
                todayFocusedMs = todayFocusedMs,
                onSelectMinutes = { viewModel.selectDurationMinutes(it) },
                onOpenAppPicker = {
                    viewModel.refreshInstalledApps(force = false)
                    navController.navigate(Routes.PICKER)
                },
                onOpenPermissions = { navController.navigate(Routes.PERMISSIONS) },
                onOpenHistory = { navController.navigate(Routes.HISTORY) },
                onOpenSettings = { navController.navigate(Routes.SETTINGS) },
                onStartFocus = { viewModel.startFocus() }
            )
        }

        composable(Routes.PICKER) {
            AppPickerScreen(
                installedApps = installedApps,
                isLoading = appsLoading,
                initialSelected = savedWhitelist,
                onBack = { navController.popBackStack() },
                onSave = { selected ->
                    viewModel.updateWhitelist(selected)
                    navController.popBackStack()
                }
            )
        }

        composable(Routes.SETTINGS) {
            SettingsScreen(
                currentTheme = appColorTheme,
                currentBackdrop = backdrop,
                customBackdropPath = customBackdropPath,
                keepScreenOn = keepScreenOn,
                vibrateOnComplete = vibrateOnComplete,
                remainingEarlyExits = remainingEarlyExits,
                whitelistCount = savedWhitelist.size,
                permissionHealth = permissionHealth,
                onSelectTheme = { viewModel.selectAppColorTheme(it) },
                onSelectBackdrop = { viewModel.selectBackdrop(it) },
                onPickCustomBackdrop = { uri -> viewModel.saveCustomBackdropFromUri(uri) },
                onClearCustomBackdrop = { viewModel.clearCustomBackdrop() },
                onToggleKeepScreenOn = { viewModel.setKeepScreenOn(it) },
                onToggleVibrateOnComplete = { viewModel.setVibrateOnComplete(it) },
                onOpenAppPicker = {
                    viewModel.refreshInstalledApps(force = false)
                    navController.navigate(Routes.PICKER)
                },
                onOpenPermissions = { navController.navigate(Routes.PERMISSIONS) },
                onBack = { navController.popBackStack() }
            )
        }

        composable(Routes.PERMISSIONS) {
            PermissionWizardScreen(
                health = permissionHealth,
                onBack = { navController.popBackStack() },
                onRefreshHealth = { viewModel.refreshPermissions() }
            )
        }

        composable(Routes.HISTORY) {
            HistoryScreen(
                records = recentHistory,
                onBack = { navController.popBackStack() }
            )
        }

        composable(Routes.FOCUS) {
            val sessionApps = remember(installedApps, sessionSnapshot.sessionWhitelist) {
                installedApps.filter { it.packageName in sessionSnapshot.sessionWhitelist }
            }
            FocusScreen(
                remainingMs = remainingMs,
                totalDurationMs = sessionSnapshot.totalDurationMs,
                whitelistedApps = sessionApps,
                backdrop = backdrop,
                customBackdropPath = customBackdropPath,
                keepScreenOn = keepScreenOn,
                remainingEarlyExits = remainingEarlyExits,
                accessibilityHealthy = permissionHealth.accessibilityEnabled,
                noticeMessage = focusNoticeMessage,
                onLaunchApp = { pkg -> viewModel.launchWhitelistedApp(pkg) },
                onSelectBackdrop = { viewModel.selectBackdrop(it) },
                onShowNotice = { msg -> viewModel.showFocusNotice(msg) },
                onRequestEarlyExit = {
                    viewModel.requestEarlyExit { /* status transitions to IDLE automatically */ }
                },
                onOpenPermissions = { navController.navigate(Routes.PERMISSIONS) }
            )
        }

        composable(Routes.COMPLETE) {
            FocusCompleteScreen(
                completedDurationMs = sessionSnapshot.lastCompletedDurationMs,
                onDone = { viewModel.acknowledgeCompletion() }
            )
        }
    }
}
