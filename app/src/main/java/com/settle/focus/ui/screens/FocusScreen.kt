package com.settle.focus.ui.screens

import android.app.Activity
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.settle.focus.R
import com.settle.focus.data.SessionPreferences
import com.settle.focus.domain.ActiveSessionSnapshot
import com.settle.focus.domain.FocusBackdrop
import com.settle.focus.domain.ImmutableAppList
import com.settle.focus.ui.components.AppIconImage
import com.settle.focus.ui.components.AsyncSampledFileImage
import com.settle.focus.ui.components.AsyncSampledResourceImage
import com.settle.focus.ui.components.SettleIcons
import com.settle.focus.ui.components.formatDurationTimer
import com.settle.focus.ui.theme.SettleColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FocusScreen(
    sessionSnapshot: ActiveSessionSnapshot,
    computeRemainingMs: (ActiveSessionSnapshot) -> Long,
    onCountdownExpired: () -> Unit,
    whitelistedApps: ImmutableAppList,
    backdrop: FocusBackdrop,
    customBackdropPath: String?,
    keepScreenOn: Boolean,
    remainingEarlyExits: Int,
    accessibilityHealthy: Boolean,
    noticeMessage: String?,
    onLaunchApp: (String) -> Unit,
    onSelectBackdrop: (FocusBackdrop) -> Unit,
    onShowNotice: (String) -> Unit,
    onRequestEarlyExit: () -> Unit,
    onOpenPermissions: () -> Unit
) {
    val palette = SettleColors.current
    val context = LocalContext.current

    // 专注期间拦截系统返回键
    BackHandler(enabled = true) { /* intentionally consumed during focus */ }

    // 按需保持专注倒计时页屏幕常亮
    DisposableEffect(keepScreenOn) {
        val window = (context as? Activity)?.window
        if (keepScreenOn) {
            window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
        onDispose {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    var showAllAppsSheet by remember { mutableStateOf(false) }
    var showBackdropSheet by remember { mutableStateOf(false) }
    var showEarlyExitDialog by remember { mutableStateOf(false) }
    var showQuotaExhaustedDialog by remember { mutableStateOf(false) }
    var showCustomLockedDialog by remember { mutableStateOf(false) }

    // 异步检测自定义壁纸文件是否存在，避免在主线程重组期执行 File.exists() 磁盘 stat
    val hasCustomBackdrop by produceState(initialValue = !customBackdropPath.isNullOrBlank(), key1 = customBackdropPath) {
        value = if (customBackdropPath.isNullOrBlank()) {
            false
        } else {
            withContext(Dispatchers.IO) { File(customBackdropPath).exists() }
        }
    }

    val isDarkSurface = backdrop.isDark
    val primaryTextColor = if (isDarkSurface) Color(0xFFF7F6F2) else Color(0xFF18181B)
    val secondaryTextColor = if (isDarkSurface) Color(0xFFD0CFC9) else Color(0xFF63625D)
    val subtleSurfaceColor = if (isDarkSurface) Color.Black.copy(alpha = 0.34f) else Color.White.copy(alpha = 0.72f)
    val subtleBorderColor = if (isDarkSurface) Color.White.copy(alpha = 0.14f) else Color(0xFFDCD9D2)

    val appItems = whitelistedApps.items

    Box(modifier = Modifier.fillMaxSize()) {
        FocusBackdropLayer(
            backdrop = backdrop,
            customBackdropPath = customBackdropPath
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 22.dp, vertical = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // 顶栏：品牌名 + 背景切换
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "Settle",
                    style = MaterialTheme.typography.titleMedium.copy(
                        letterSpacing = 0.6.sp,
                        fontWeight = FontWeight.Medium
                    ),
                    color = primaryTextColor.copy(alpha = 0.88f)
                )

                Surface(
                    shape = CircleShape,
                    color = subtleSurfaceColor,
                    border = BorderStroke(0.8.dp, subtleBorderColor),
                    modifier = Modifier.clickable { showBackdropSheet = true }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = SettleIcons.Image,
                            contentDescription = "切换壁纸",
                            tint = primaryTextColor,
                            modifier = Modifier.size(15.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = backdrop.title,
                            style = MaterialTheme.typography.bodySmall,
                            color = primaryTextColor
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            if (!accessibilityHealthy) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = palette.statusWarnBg,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(onClick = onOpenPermissions)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = SettleIcons.WarningAmber,
                            contentDescription = null,
                            tint = palette.statusWarn,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "专注守护权限未就绪，点击一键恢复应用限制",
                            style = MaterialTheme.typography.bodySmall,
                            color = palette.statusWarn
                        )
                    }
                }
            }

            AnimatedVisibility(
                visible = !noticeMessage.isNullOrBlank(),
                enter = fadeIn(),
                exit = fadeOut()
            ) {
                Surface(
                    shape = CircleShape,
                    color = subtleSurfaceColor,
                    border = BorderStroke(0.8.dp, subtleBorderColor),
                    modifier = Modifier.padding(top = 8.dp)
                ) {
                    Text(
                        text = noticeMessage.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        color = primaryTextColor,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.weight(1f))

            // 独立叶子倒计时模块：仅此微小区域 1Hz 整秒对齐重组，整页背景与启动台全程 0 重组
            FocusCountdownCluster(
                sessionSnapshot = sessionSnapshot,
                computeRemainingMs = computeRemainingMs,
                onCountdownExpired = onCountdownExpired,
                primaryTextColor = primaryTextColor,
                secondaryTextColor = secondaryTextColor
            )

            Spacer(modifier = Modifier.weight(1.1f))

            // 专属白名单应用启动台
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = subtleSurfaceColor,
                border = BorderStroke(0.8.dp, subtleBorderColor),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 14.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    if (appItems.isEmpty()) {
                        Text(
                            text = "纯静心模式 · 未开放其他应用",
                            style = MaterialTheme.typography.bodySmall,
                            color = secondaryTextColor
                        )
                    } else {
                        val showOverflowButton = appItems.size > 5
                        val previewApps = if (showOverflowButton) appItems.take(4) else appItems
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            previewApps.forEach { appInfo ->
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(12.dp))
                                        .clickable { onLaunchApp(appInfo.packageName) }
                                        .padding(vertical = 4.dp, horizontal = 2.dp)
                                ) {
                                    AppIconImage(
                                        packageName = appInfo.packageName,
                                        contentDescription = appInfo.label,
                                        size = 44.dp,
                                        cornerRadius = 11.dp
                                    )
                                    Spacer(modifier = Modifier.height(6.dp))
                                    Text(
                                        text = appInfo.label,
                                        style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp),
                                        color = primaryTextColor,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        textAlign = TextAlign.Center
                                    )
                                }
                            }

                            if (showOverflowButton) {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(12.dp))
                                        .clickable { showAllAppsSheet = true }
                                        .padding(vertical = 4.dp, horizontal = 2.dp)
                                ) {
                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier
                                            .size(44.dp)
                                            .clip(RoundedCornerShape(11.dp))
                                            .background(primaryTextColor.copy(alpha = 0.14f))
                                    ) {
                                        Icon(
                                            imageVector = SettleIcons.Apps,
                                            contentDescription = "全部允许应用",
                                            tint = primaryTextColor,
                                            modifier = Modifier.size(22.dp)
                                        )
                                    }
                                    Spacer(modifier = Modifier.height(6.dp))
                                    Text(
                                        text = "全部(${appItems.size})",
                                        style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp),
                                        color = primaryTextColor,
                                        maxLines = 1,
                                        textAlign = TextAlign.Center
                                    )
                                }
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            TextButton(
                onClick = {
                    if (remainingEarlyExits > 0) {
                        showEarlyExitDialog = true
                    } else {
                        showQuotaExhaustedDialog = true
                    }
                }
            ) {
                Text(
                    text = if (remainingEarlyExits > 0) {
                        "提前结束（本月剩 $remainingEarlyExits/${SessionPreferences.MAX_MONTHLY_EARLY_EXITS} 次）"
                    } else {
                        "本月提前结束次数已用完"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = secondaryTextColor.copy(alpha = 0.82f)
                )
            }
        }
    }

    if (showAllAppsSheet) {
        ModalBottomSheet(
            onDismissRequest = { showAllAppsSheet = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = palette.surface
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 8.dp)
            ) {
                Text(
                    text = "允许使用的应用（${appItems.size}）",
                    style = MaterialTheme.typography.titleMedium,
                    color = palette.inkPrimary
                )
                Spacer(modifier = Modifier.height(16.dp))
                LazyVerticalGrid(
                    columns = GridCells.Fixed(4),
                    contentPadding = PaddingValues(bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.heightIn(max = 420.dp)
                ) {
                    items(appItems, key = { it.packageName }) { appInfo ->
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier
                                .clip(RoundedCornerShape(12.dp))
                                .clickable {
                                    showAllAppsSheet = false
                                    onLaunchApp(appInfo.packageName)
                                }
                                .padding(vertical = 6.dp)
                        ) {
                            AppIconImage(
                                packageName = appInfo.packageName,
                                contentDescription = appInfo.label,
                                size = 46.dp,
                                cornerRadius = 12.dp
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = appInfo.label,
                                style = MaterialTheme.typography.bodySmall,
                                color = palette.inkPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    }

    if (showBackdropSheet) {
        ModalBottomSheet(
            onDismissRequest = { showBackdropSheet = false },
            containerColor = palette.surface
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 8.dp)
            ) {
                Text(
                    text = "切换专注壁纸",
                    style = MaterialTheme.typography.titleMedium,
                    color = palette.inkPrimary
                )
                Spacer(modifier = Modifier.height(14.dp))

                val builtins = remember {
                    listOf(
                        FocusBackdrop.SLATE,
                        FocusBackdrop.ARCHITECTURE,
                        FocusBackdrop.MIST,
                        FocusBackdrop.WARM_STONE
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    builtins.forEach { option ->
                        val active = backdrop == option
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = if (active) palette.accent else palette.surfaceMuted,
                            modifier = Modifier
                                .weight(1f)
                                .clickable {
                                    onSelectBackdrop(option)
                                    showBackdropSheet = false
                                }
                        ) {
                            Column(
                                modifier = Modifier.padding(vertical = 14.dp, horizontal = 8.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Text(
                                    text = option.title,
                                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                                    color = if (active) palette.onAccent else palette.inkPrimary
                                )
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = option.subtitle,
                                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 10.sp),
                                    color = if (active) palette.onAccent.copy(alpha = 0.72f) else palette.inkSecondary,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                if (hasCustomBackdrop) {
                    val active = backdrop == FocusBackdrop.CUSTOM
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = if (active) palette.accent else palette.surfaceMuted,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                onSelectBackdrop(FocusBackdrop.CUSTOM)
                                showBackdropSheet = false
                            }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 13.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            Icon(
                                imageVector = SettleIcons.PhotoLibrary,
                                contentDescription = null,
                                tint = if (active) palette.onAccent else palette.inkPrimary,
                                modifier = Modifier.size(17.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "使用已保存的自定义壁纸",
                                style = MaterialTheme.typography.bodyMedium,
                                color = if (active) palette.onAccent else palette.inkPrimary
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                }

                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = palette.surface,
                    border = BorderStroke(1.dp, palette.hairline),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            showBackdropSheet = false
                            showCustomLockedDialog = true
                            onShowNotice("专注状态下不支持修改自定义壁纸")
                        }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 13.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            imageVector = SettleIcons.Lock,
                            contentDescription = null,
                            tint = palette.inkTertiary,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "自定义壁纸（专注状态下不支持修改）",
                            style = MaterialTheme.typography.bodySmall,
                            color = palette.inkSecondary
                        )
                    }
                }

                Spacer(modifier = Modifier.height(20.dp))
            }
        }
    }

    if (showCustomLockedDialog) {
        AlertDialog(
            onDismissRequest = { showCustomLockedDialog = false },
            containerColor = palette.surface,
            title = { Text("专注状态下不支持修改", color = palette.inkPrimary) },
            text = {
                Text(
                    text = "为避免专注期间打开相册造成分心，专注进行中不支持选择或更换自定义壁纸。请在结束专注后，前往首页右上角「设置」中自由更换。",
                    style = MaterialTheme.typography.bodyMedium,
                    color = palette.inkSecondary
                )
            },
            confirmButton = {
                TextButton(onClick = { showCustomLockedDialog = false }) {
                    Text("知道了", color = palette.inkPrimary)
                }
            }
        )
    }

    if (showEarlyExitDialog) {
        AlertDialog(
            onDismissRequest = { showEarlyExitDialog = false },
            containerColor = palette.surface,
            title = { Text("确认提前结束本次专注？", color = palette.inkPrimary) },
            text = {
                Text(
                    text = "每月仅允许提前结束 ${SessionPreferences.MAX_MONTHLY_EARLY_EXITS} 次。确认后将消耗 1 次额度，本月还将剩余 ${(remainingEarlyExits - 1).coerceAtLeast(0)} 次。",
                    style = MaterialTheme.typography.bodyMedium,
                    color = palette.inkSecondary
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showEarlyExitDialog = false
                        onRequestEarlyExit()
                    }
                ) {
                    Text("确认结束", color = palette.statusDanger)
                }
            },
            dismissButton = {
                TextButton(onClick = { showEarlyExitDialog = false }) {
                    Text("继续专注", color = palette.inkPrimary)
                }
            }
        )
    }

    if (showQuotaExhaustedDialog) {
        AlertDialog(
            onDismissRequest = { showQuotaExhaustedDialog = false },
            containerColor = palette.surface,
            title = { Text("本月提前结束次数已用完", color = palette.inkPrimary) },
            text = {
                Text(
                    text = "为了守住学习专注的底线，Settle 每月仅提供 ${SessionPreferences.MAX_MONTHLY_EARLY_EXITS} 次提前结束机会。请安心完成本次倒计时，到点后将自动解除所有限制。",
                    style = MaterialTheme.typography.bodyMedium,
                    color = palette.inkSecondary
                )
            },
            confirmButton = {
                TextButton(onClick = { showQuotaExhaustedDialog = false }) {
                    Text("回到专注", color = palette.inkPrimary)
                }
            }
        )
    }
}

/**
 * 高度隔离的叶子倒计时组件：
 * - 严格按整秒边界 1Hz 刷新，并在 Lifecycle 退至后台时自动暂停；
 * - 预计结束时间仅按锚点计算一次，零 SimpleDateFormat 重复分配。
 */
@Composable
private fun FocusCountdownCluster(
    sessionSnapshot: ActiveSessionSnapshot,
    computeRemainingMs: (ActiveSessionSnapshot) -> Long,
    onCountdownExpired: () -> Unit,
    primaryTextColor: Color,
    secondaryTextColor: Color
) {
    val lifecycleOwner = LocalLifecycleOwner.current
    var remainingMs by remember(sessionSnapshot.sessionId, sessionSnapshot.anchorElapsedMs) {
        mutableLongStateOf(computeRemainingMs(sessionSnapshot))
    }

    LaunchedEffect(sessionSnapshot.sessionId, sessionSnapshot.anchorElapsedMs, lifecycleOwner) {
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (isActive) {
                val left = computeRemainingMs(sessionSnapshot)
                remainingMs = left
                if (left <= 0L) {
                    onCountdownExpired()
                    break
                }
                val delayToNextSecond = (left % 1000L).let { if (it == 0L) 1000L else it }
                delay(delayToNextSecond)
            }
        }
    }

    val estimatedEndTime = remember(sessionSnapshot.sessionId, sessionSnapshot.anchorWallClockMs, sessionSnapshot.remainingAtAnchorMs) {
        val formatter = SimpleDateFormat("HH:mm", Locale.getDefault())
        formatter.format(Date(sessionSnapshot.estimatedEndWallClockMs))
    }

    val totalDurationMs = sessionSnapshot.totalDurationMs
    val progress = if (totalDurationMs <= 0L) 0f
    else (1f - remainingMs.toFloat() / totalDurationMs.toFloat()).coerceIn(0f, 1f)

    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = formatDurationTimer(remainingMs),
            style = MaterialTheme.typography.displayLarge.copy(
                fontSize = 76.sp,
                fontWeight = FontWeight.Light,
                letterSpacing = (-2).sp
            ),
            color = primaryTextColor,
            textAlign = TextAlign.Center
        )

        Spacer(modifier = Modifier.height(18.dp))

        LinearProgressIndicator(
            progress = { progress },
            color = primaryTextColor.copy(alpha = 0.85f),
            trackColor = primaryTextColor.copy(alpha = 0.16f),
            modifier = Modifier
                .width(180.dp)
                .height(2.5.dp)
                .clip(CircleShape)
        )

        Spacer(modifier = Modifier.height(14.dp))

        Text(
            text = "专注中 · 预计 $estimatedEndTime 结束",
            style = MaterialTheme.typography.bodyMedium,
            color = secondaryTextColor
        )
    }
}

@Composable
private fun FocusBackdropLayer(
    backdrop: FocusBackdrop,
    customBackdropPath: String?
) {
    val configuration = LocalConfiguration.current
    val density = LocalDensity.current
    val reqWidth = remember(configuration.screenWidthDp, density) {
        with(density) { configuration.screenWidthDp.dp.roundToPx() }.coerceIn(480, 1440)
    }
    val reqHeight = remember(configuration.screenHeightDp, density) {
        with(density) { configuration.screenHeightDp.dp.roundToPx() }.coerceIn(800, 2600)
    }

    when (backdrop) {
        FocusBackdrop.SLATE -> {
            AsyncSampledResourceImage(
                resId = R.drawable.backdrop_slate,
                reqWidth = reqWidth,
                reqHeight = reqHeight,
                contentDescription = null,
                placeholderColor = Color(0xFF141517),
                modifier = Modifier.fillMaxSize()
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                Color.Black.copy(alpha = 0.28f),
                                Color.Black.copy(alpha = 0.16f),
                                Color.Black.copy(alpha = 0.45f)
                            )
                        )
                    )
            )
        }
        FocusBackdrop.ARCHITECTURE -> {
            AsyncSampledResourceImage(
                resId = R.drawable.backdrop_architecture,
                reqWidth = reqWidth,
                reqHeight = reqHeight,
                contentDescription = null,
                placeholderColor = Color(0xFF1A1B1E),
                modifier = Modifier.fillMaxSize()
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                Color(0xFF141517).copy(alpha = 0.42f),
                                Color(0xFF141517).copy(alpha = 0.34f),
                                Color(0xFF141517).copy(alpha = 0.56f)
                            )
                        )
                    )
            )
        }
        FocusBackdrop.MIST -> {
            AsyncSampledResourceImage(
                resId = R.drawable.backdrop_mist,
                reqWidth = reqWidth,
                reqHeight = reqHeight,
                contentDescription = null,
                placeholderColor = Color(0xFF1E2226),
                modifier = Modifier.fillMaxSize()
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                Color.Black.copy(alpha = 0.22f),
                                Color.Black.copy(alpha = 0.18f),
                                Color.Black.copy(alpha = 0.48f)
                            )
                        )
                    )
            )
        }
        FocusBackdrop.WARM_STONE -> {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                Color(0xFFF4F2ED),
                                Color(0xFFECEAE3),
                                Color(0xFFE4E1D8)
                            )
                        )
                    )
            )
        }
        FocusBackdrop.CUSTOM -> {
            if (!customBackdropPath.isNullOrBlank()) {
                AsyncSampledFileImage(
                    path = customBackdropPath,
                    reqWidth = reqWidth,
                    reqHeight = reqHeight,
                    contentDescription = null,
                    modifier = Modifier.fillMaxSize(),
                    fallback = {
                        AsyncSampledResourceImage(
                            resId = R.drawable.backdrop_slate,
                            reqWidth = reqWidth,
                            reqHeight = reqHeight,
                            contentDescription = null,
                            placeholderColor = Color(0xFF141517),
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(
                                    Color.Black.copy(alpha = 0.40f),
                                    Color.Black.copy(alpha = 0.32f),
                                    Color.Black.copy(alpha = 0.58f)
                                )
                            )
                        )
                )
            } else {
                AsyncSampledResourceImage(
                    resId = R.drawable.backdrop_slate,
                    reqWidth = reqWidth,
                    reqHeight = reqHeight,
                    contentDescription = null,
                    placeholderColor = Color(0xFF141517),
                    modifier = Modifier.fillMaxSize()
                )
            }
        }
    }
}
