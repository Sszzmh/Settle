package com.settle.focus.ui.screens

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Apps
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.WarningAmber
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.settle.focus.R
import com.settle.focus.data.SessionPreferences
import com.settle.focus.domain.FocusBackdrop
import com.settle.focus.domain.InstalledAppInfo
import com.settle.focus.ui.components.AppIconImage
import com.settle.focus.ui.components.formatDurationTimer
import com.settle.focus.ui.theme.SettleColors
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FocusScreen(
    remainingMs: Long,
    totalDurationMs: Long,
    whitelistedApps: List<InstalledAppInfo>,
    backdrop: FocusBackdrop,
    customBackdropPath: String?,
    remainingEarlyExits: Int,
    accessibilityHealthy: Boolean,
    blockedBannerLabel: String?,
    onLaunchApp: (String) -> Unit,
    onSelectBackdrop: (FocusBackdrop) -> Unit,
    onPickCustomBackdrop: (Uri) -> Unit,
    onRequestEarlyExit: () -> Unit,
    onOpenPermissions: () -> Unit
) {
    // 专注期间拦截系统返回键，避免误退出倒计时页
    BackHandler(enabled = true) { /* intentionally consumed during focus */ }

    var showAllAppsSheet by remember { mutableStateOf(false) }
    var showBackdropSheet by remember { mutableStateOf(false) }
    var showEarlyExitDialog by remember { mutableStateOf(false) }
    var showQuotaExhaustedDialog by remember { mutableStateOf(false) }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            onPickCustomBackdrop(uri)
        }
    }

    val isDarkSurface = backdrop.isDark
    val primaryTextColor = if (isDarkSurface) Color(0xFFF7F6F2) else SettleColors.InkPrimary
    val secondaryTextColor = if (isDarkSurface) Color(0xFFD0CFC9) else SettleColors.InkSecondary
    val subtleSurfaceColor = if (isDarkSurface) Color.Black.copy(alpha = 0.34f) else Color.White.copy(alpha = 0.72f)
    val subtleBorderColor = if (isDarkSurface) Color.White.copy(alpha = 0.14f) else SettleColors.Hairline

    val progress = remember(remainingMs, totalDurationMs) {
        if (totalDurationMs <= 0L) 0f
        else (1f - remainingMs.toFloat() / totalDurationMs.toFloat()).coerceIn(0f, 1f)
    }

    val estimatedEndTime = remember(remainingMs / 15_000L) {
        val formatter = SimpleDateFormat("HH:mm", Locale.getDefault())
        formatter.format(Date(System.currentTimeMillis() + remainingMs))
    }

    Box(modifier = Modifier.fillMaxSize()) {
        // 1. 高级感中性背景层
        FocusBackdropLayer(
            backdrop = backdrop,
            customBackdropPath = customBackdropPath
        )

        // 2. 前景极简内容层
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 24.dp, vertical = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // 顶部状态与背景切换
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
                    color = primaryTextColor.copy(alpha = 0.86f)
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
                            imageVector = Icons.Outlined.Image,
                            contentDescription = "切换背景",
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

            // 异常状态告警：若无障碍中途被关闭
            if (!accessibilityHealthy) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = SettleColors.StatusWarnBg,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(onClick = onOpenPermissions)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.WarningAmber,
                            contentDescription = null,
                            tint = SettleColors.StatusWarn,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "无障碍守护已中断，点击一键恢复应用限制",
                            style = MaterialTheme.typography.bodySmall,
                            color = SettleColors.StatusWarn
                        )
                    }
                }
            }

            // 克制的非白名单拦截提示条（仅停留 3 秒）
            AnimatedVisibility(
                visible = !blockedBannerLabel.isNullOrBlank(),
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
                        text = "专注中，暂不开放 ${blockedBannerLabel.orEmpty()}",
                        style = MaterialTheme.typography.bodySmall,
                        color = primaryTextColor,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.weight(1f))

            // 核心视觉：大号等宽倒计时 + 单线进度 + 预计结束时间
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

            Spacer(modifier = Modifier.weight(1.1f))

            // 专属白名单应用启动台（专注期内仅在此打开允许的学习应用）
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = subtleSurfaceColor,
                border = BorderStroke(0.8.dp, subtleBorderColor),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    if (whitelistedApps.isEmpty()) {
                        Text(
                            text = "纯静心模式 · 未开放其他应用",
                            style = MaterialTheme.typography.bodySmall,
                            color = secondaryTextColor
                        )
                    } else {
                        val previewCount = if (whitelistedApps.size <= 5) whitelistedApps.size else 4
                        val previewApps = whitelistedApps.take(previewCount)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceEvenly,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            previewApps.forEach { appInfo ->
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    modifier = Modifier
                                        .width(62.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .clickable { onLaunchApp(appInfo.packageName) }
                                        .padding(vertical = 4.dp)
                                ) {
                                    AppIconImage(
                                        drawable = appInfo.icon,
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
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }

                            if (whitelistedApps.size > 5) {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    modifier = Modifier
                                        .width(62.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .clickable { showAllAppsSheet = true }
                                        .padding(vertical = 4.dp)
                                ) {
                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier
                                            .size(44.dp)
                                            .clip(RoundedCornerShape(11.dp))
                                            .background(primaryTextColor.copy(alpha = 0.14f))
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.Apps,
                                            contentDescription = "全部允许应用",
                                            tint = primaryTextColor,
                                            modifier = Modifier.size(22.dp)
                                        )
                                    }
                                    Spacer(modifier = Modifier.height(6.dp))
                                    Text(
                                        text = "全部 ${whitelistedApps.size}",
                                        style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp),
                                        color = primaryTextColor,
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // 底部克制入口：每月 3 次提前结束（无暂停/继续）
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

    // 全部白名单应用抽屉（不设上限）
    if (showAllAppsSheet) {
        ModalBottomSheet(
            onDismissRequest = { showAllAppsSheet = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = SettleColors.SurfacePure
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 8.dp)
            ) {
                Text(
                    text = "允许使用的应用（${whitelistedApps.size}）",
                    style = MaterialTheme.typography.titleMedium,
                    color = SettleColors.InkPrimary
                )
                Spacer(modifier = Modifier.height(16.dp))
                LazyVerticalGrid(
                    columns = GridCells.Fixed(4),
                    contentPadding = PaddingValues(bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.heightIn(max = 420.dp)
                ) {
                    items(whitelistedApps, key = { it.packageName }) { appInfo ->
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
                                drawable = appInfo.icon,
                                contentDescription = appInfo.label,
                                size = 46.dp,
                                cornerRadius = 12.dp
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = appInfo.label,
                                style = MaterialTheme.typography.bodySmall,
                                color = SettleColors.InkPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    }

    // 背景样式选择器（4 套内置精选 + 相册自选）
    if (showBackdropSheet) {
        ModalBottomSheet(
            onDismissRequest = { showBackdropSheet = false },
            containerColor = SettleColors.SurfacePure
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 8.dp)
            ) {
                Text(
                    text = "倒计时背景",
                    style = MaterialTheme.typography.titleMedium,
                    color = SettleColors.InkPrimary
                )
                Spacer(modifier = Modifier.height(14.dp))

                val builtins = listOf(
                    FocusBackdrop.SLATE,
                    FocusBackdrop.ARCHITECTURE,
                    FocusBackdrop.MIST,
                    FocusBackdrop.WARM_STONE
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    builtins.forEach { option ->
                        val active = backdrop == option
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = if (active) SettleColors.AccentDark else SettleColors.SurfaceMuted,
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
                                    color = if (active) SettleColors.AccentOnDark else SettleColors.InkPrimary
                                )
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = option.subtitle,
                                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 10.sp),
                                    color = if (active) SettleColors.AccentOnDark.copy(alpha = 0.72f) else SettleColors.InkSecondary,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = if (backdrop == FocusBackdrop.CUSTOM) SettleColors.AccentDark else SettleColors.SurfacePure,
                    border = BorderStroke(1.dp, SettleColors.Hairline),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            showBackdropSheet = false
                            photoPickerLauncher.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                        }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.PhotoLibrary,
                            contentDescription = null,
                            tint = if (backdrop == FocusBackdrop.CUSTOM) SettleColors.AccentOnDark else SettleColors.InkPrimary,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "从手机相册选择背景图",
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (backdrop == FocusBackdrop.CUSTOM) SettleColors.AccentOnDark else SettleColors.InkPrimary
                        )
                    }
                }

                Spacer(modifier = Modifier.height(20.dp))
            }
        }
    }

    // 提前结束二次确认
    if (showEarlyExitDialog) {
        AlertDialog(
            onDismissRequest = { showEarlyExitDialog = false },
            containerColor = SettleColors.SurfacePure,
            title = {
                Text("确认提前结束本次专注？", color = SettleColors.InkPrimary)
            },
            text = {
                Text(
                    text = "每月仅允许提前结束 ${SessionPreferences.MAX_MONTHLY_EARLY_EXITS} 次。确认后将消耗 1 次额度，本月还将剩余 ${(remainingEarlyExits - 1).coerceAtLeast(0)} 次。",
                    style = MaterialTheme.typography.bodyMedium,
                    color = SettleColors.InkSecondary
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showEarlyExitDialog = false
                        onRequestEarlyExit()
                    }
                ) {
                    Text("确认结束", color = SettleColors.StatusDanger)
                }
            },
            dismissButton = {
                TextButton(onClick = { showEarlyExitDialog = false }) {
                    Text("继续专注", color = SettleColors.InkPrimary)
                }
            }
        )
    }

    // 月度额度耗尽提示
    if (showQuotaExhaustedDialog) {
        AlertDialog(
            onDismissRequest = { showQuotaExhaustedDialog = false },
            containerColor = SettleColors.SurfacePure,
            title = {
                Text("本月提前结束次数已用完", color = SettleColors.InkPrimary)
            },
            text = {
                Text(
                    text = "为了守住学习专注的底线，Settle 每月仅提供 ${SessionPreferences.MAX_MONTHLY_EARLY_EXITS} 次提前结束机会。请安心完成本次倒计时，到点后将自动解除所有限制。",
                    style = MaterialTheme.typography.bodyMedium,
                    color = SettleColors.InkSecondary
                )
            },
            confirmButton = {
                TextButton(onClick = { showQuotaExhaustedDialog = false }) {
                    Text("回到专注", color = SettleColors.InkPrimary)
                }
            }
        )
    }
}

@Composable
private fun FocusBackdropLayer(
    backdrop: FocusBackdrop,
    customBackdropPath: String?
) {
    when (backdrop) {
        FocusBackdrop.SLATE -> {
            Image(
                painter = painterResource(id = R.drawable.backdrop_slate),
                contentDescription = null,
                contentScale = ContentScale.Crop,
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
            Image(
                painter = painterResource(id = R.drawable.backdrop_architecture),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
            // 清水混凝土微亮，叠加克制的柔和暗调遮罩保证白色倒计时数字极高可读性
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
            Image(
                painter = painterResource(id = R.drawable.backdrop_mist),
                contentDescription = null,
                contentScale = ContentScale.Crop,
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
            val file = customBackdropPath?.let { File(it) }?.takeIf { it.exists() }
            if (file != null) {
                AsyncImage(
                    model = file,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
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
                Image(
                    painter = painterResource(id = R.drawable.backdrop_slate),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }
        }
    }
}
