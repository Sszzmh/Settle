package com.settle.focus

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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.settle.focus.domain.SessionStatus
import com.settle.focus.ui.SettleViewModel
import com.settle.focus.ui.screens.AppPickerScreen
import com.settle.focus.ui.screens.FocusCompleteScreen
import com.settle.focus.ui.screens.FocusScreen
import com.settle.focus.ui.screens.HistoryScreen
import com.settle.focus.ui.screens.HomeScreen
import com.settle.focus.ui.screens.PermissionWizardScreen
import com.settle.focus.ui.theme.SettleTheme

class MainActivity : ComponentActivity() {

    companion object {
        const val EXTRA_FROM_UNLOCK_OR_GUARD = "extra_from_unlock_or_guard"
        const val EXTRA_BLOCKED_APP_LABEL = "extra_blocked_app_label"
    }

    private val viewModel: SettleViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        configureLockScreenBehavior()
        handleIncomingIntent(intent)

        setContent {
            SettleTheme {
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
        viewModel.refreshPermissions()
        viewModel.syncBlockedBannerFromService()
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
    const val FOCUS = "focus"
    const val COMPLETE = "complete"
}

@Composable
private fun SettleAppRoot(viewModel: SettleViewModel) {
    val navController = rememberNavController()

    val sessionSnapshot by viewModel.sessionSnapshot.collectAsStateWithLifecycle()
    val selectedMinutes by viewModel.selectedDurationMinutes.collectAsStateWithLifecycle()
    val savedWhitelist by viewModel.savedWhitelist.collectAsStateWithLifecycle()
    val installedApps by viewModel.installedApps.collectAsStateWithLifecycle()
    val appsLoading by viewModel.appsLoading.collectAsStateWithLifecycle()
    val remainingMs by viewModel.remainingMs.collectAsStateWithLifecycle()
    val backdrop by viewModel.selectedBackdrop.collectAsStateWithLifecycle()
    val customBackdropPath by viewModel.customBackdropPath.collectAsStateWithLifecycle()
    val remainingEarlyExits by viewModel.remainingEarlyExits.collectAsStateWithLifecycle()
    val permissionHealth by viewModel.permissionHealth.collectAsStateWithLifecycle()
    val blockedBannerLabel by viewModel.blockedBannerLabel.collectAsStateWithLifecycle()
    val recentHistory by viewModel.recentHistory.collectAsStateWithLifecycle()
    val todayFocusedMs by viewModel.todayFocusedMs.collectAsStateWithLifecycle()

    // 状态驱动自动路由：专注中强制落在倒计时页，自然完成后进入完成页
    LaunchedEffect(sessionSnapshot.status) {
        val currentRoute = navController.currentDestination?.route
        when (sessionSnapshot.status) {
            SessionStatus.RUNNING -> {
                if (currentRoute != Routes.FOCUS && currentRoute != Routes.PERMISSIONS) {
                    navController.navigate(Routes.FOCUS) {
                        popUpTo(0) { inclusive = true }
                        launchSingleTop = true
                    }
                }
            }
            SessionStatus.COMPLETED -> {
                if (currentRoute != Routes.COMPLETE) {
                    navController.navigate(Routes.COMPLETE) {
                        popUpTo(0) { inclusive = true }
                        launchSingleTop = true
                    }
                }
            }
            SessionStatus.IDLE -> {
                if (currentRoute == Routes.FOCUS || currentRoute == Routes.COMPLETE) {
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
                remainingEarlyExits = remainingEarlyExits,
                accessibilityHealthy = permissionHealth.accessibilityEnabled,
                blockedBannerLabel = blockedBannerLabel,
                onLaunchApp = { pkg -> viewModel.launchWhitelistedApp(pkg) },
                onSelectBackdrop = { viewModel.selectBackdrop(it) },
                onPickCustomBackdrop = { uri -> viewModel.saveCustomBackdropFromUri(uri) },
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
