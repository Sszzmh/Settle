package com.settle.focus.ui.screens

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.settle.focus.R
import com.settle.focus.domain.PermissionHealth
import com.settle.focus.permissions.PermissionAndOemHelper
import com.settle.focus.ui.theme.SettleColors

@Composable
fun PermissionWizardScreen(
    health: PermissionHealth,
    onBack: () -> Unit,
    onRefreshHealth: () -> Unit
) {
    val palette = SettleColors.current
    val context = LocalContext.current
    var showAccessibilityDisclosure by remember { mutableStateOf(false) }

    val invertColorFilter = remember {
        ColorFilter.colorMatrix(
            ColorMatrix(
                floatArrayOf(
                    -1f, 0f, 0f, 0f, 255f,
                    0f, -1f, 0f, 0f, 255f,
                    0f, 0f, -1f, 0f, 255f,
                    0f, 0f, 0f, 1f, 0f
                )
            )
        )
    }

    val notificationLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) {
        onRefreshHealth()
    }

    val oemBrand = remember { PermissionAndOemHelper.detectOemBrand() }
    val oemHint = remember { PermissionAndOemHelper.oemGuideHint() }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.bg)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(
                    imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                    contentDescription = "返回",
                    tint = palette.inkPrimary
                )
            }
            Text(
                text = "权限与守护向导",
                style = MaterialTheme.typography.titleMedium,
                color = palette.inkPrimary
            )
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Image(
                    painter = painterResource(id = R.drawable.brand_settle_hero),
                    contentDescription = "Settle",
                    contentScale = ContentScale.Crop,
                    colorFilter = if (palette.isDark) invertColorFilter else null,
                    modifier = Modifier
                        .size(64.dp)
                        .clip(RoundedCornerShape(14.dp))
                )
                Spacer(modifier = Modifier.width(14.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "一次配置，安心学习",
                        style = MaterialTheme.typography.titleMedium,
                        color = palette.inkPrimary
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "检测到设备：${oemBrand.displayName}。开启下列权限即可实现解锁即见倒计时、白名单畅通与来电不漏接。",
                        style = MaterialTheme.typography.bodySmall,
                        color = palette.inkSecondary
                    )
                }
            }

            PermissionStepItem(
                title = "无障碍专注守护",
                subtitle = "识别非白名单应用与桌面切换，精准放行白名单应用、系统电话及微信/QQ 音视频来电。",
                granted = health.accessibilityEnabled,
                requiredTag = "必需",
                actionLabel = "去开启",
                onClick = { showAccessibilityDisclosure = true }
            )

            PermissionStepItem(
                title = "悬浮窗 / 上层显示",
                subtitle = "保障解锁屏幕与返回桌面时第一时间稳定拉起倒计时页，同时确保白名单应用悬浮窗正常运作。",
                granted = health.overlayGranted,
                requiredTag = "必需",
                actionLabel = "去开启",
                onClick = { PermissionAndOemHelper.openOverlaySettings(context) }
            )

            PermissionStepItem(
                title = "通知栏倒计时",
                subtitle = "在白名单应用内学习时，下拉通知栏即可零耗电查看剩余时间，到点准时提醒。",
                granted = health.notificationGranted,
                requiredTag = "必需",
                actionLabel = "去开启",
                onClick = {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    } else {
                        PermissionAndOemHelper.openAppDetailsSettings(context)
                    }
                }
            )

            PermissionStepItem(
                title = "精准定时结束",
                subtitle = "确保手机深度休眠（息屏）状态下，倒计时归零时准时自动解除应用限制。",
                granted = health.exactAlarmGranted,
                requiredTag = "推荐",
                actionLabel = "去开启",
                onClick = { PermissionAndOemHelper.openExactAlarmSettings(context) }
            )

            Surface(
                shape = RoundedCornerShape(18.dp),
                color = palette.surface,
                border = BorderStroke(1.dp, palette.hairline),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "国产机型保活与锁屏弹出",
                            style = MaterialTheme.typography.titleMedium,
                            color = palette.inkPrimary
                        )
                        Text(
                            text = if (health.ignoringBatteryOptimizations) "电池已优化" else "建议配置",
                            style = MaterialTheme.typography.bodySmall,
                            color = if (health.ignoringBatteryOptimizations) palette.statusReady else palette.inkSecondary
                        )
                    }

                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = oemHint,
                        style = MaterialTheme.typography.bodySmall,
                        color = palette.inkSecondary
                    )

                    Spacer(modifier = Modifier.height(12.dp))
                    HorizontalDivider(color = palette.hairline, thickness = 0.8.dp)
                    Spacer(modifier = Modifier.height(10.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = palette.surfaceMuted,
                            modifier = Modifier
                                .weight(1f)
                                .clickable { PermissionAndOemHelper.openOemBackgroundAndPopupSettings(context) }
                        ) {
                            Row(
                                modifier = Modifier.padding(vertical = 10.dp, horizontal = 10.dp),
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "后台弹出/自启动",
                                    style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                                    color = palette.inkPrimary
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Icon(
                                    imageVector = Icons.AutoMirrored.Outlined.OpenInNew,
                                    contentDescription = null,
                                    tint = palette.inkSecondary,
                                    modifier = Modifier.size(14.dp)
                                )
                            }
                        }

                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = palette.surfaceMuted,
                            modifier = Modifier
                                .weight(1f)
                                .clickable { PermissionAndOemHelper.openBatteryOptimizationSettings(context) }
                        ) {
                            Row(
                                modifier = Modifier.padding(vertical = 10.dp, horizontal = 10.dp),
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "电池无限制",
                                    style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                                    color = palette.inkPrimary
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Icon(
                                    imageVector = Icons.AutoMirrored.Outlined.OpenInNew,
                                    contentDescription = null,
                                    tint = palette.inkSecondary,
                                    modifier = Modifier.size(14.dp)
                                )
                            }
                        }
                    }
                }
            }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !health.accessibilityEnabled) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = palette.surfaceMuted,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Text(
                            text = "Android 13+ 安装 APK 遇到「受限设置」开关灰显？",
                            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                            color = palette.inkPrimary
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "点击下方按钮进入 Settle 应用信息 → 点击右上角三个点 → 允许受限设置 → 返回即可正常打开无障碍开关。",
                            style = MaterialTheme.typography.bodySmall,
                            color = palette.inkSecondary
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        TextButton(
                            onClick = { PermissionAndOemHelper.openAppDetailsSettings(context) }
                        ) {
                            Text("打开 Settle 应用信息", color = palette.inkPrimary)
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))
        }

        Button(
            onClick = onBack,
            shape = RoundedCornerShape(14.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = if (health.coreReady) palette.accent else palette.surfaceMuted,
                contentColor = if (health.coreReady) palette.onAccent else palette.inkPrimary
            ),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 14.dp)
                .height(52.dp)
        ) {
            Text(
                text = if (health.coreReady) "全部核心权限已就绪，返回" else "稍后继续，先返回",
                style = MaterialTheme.typography.labelLarge
            )
        }
    }

    if (showAccessibilityDisclosure) {
        AlertDialog(
            onDismissRequest = { showAccessibilityDisclosure = false },
            containerColor = palette.surface,
            title = {
                Text("无障碍服务使用说明", color = palette.inkPrimary)
            },
            text = {
                Text(
                    text = "Settle 仅在您主动开启专注倒计时期间，在手机本地读取当前前台窗口的应用包名与界面名称，用于：\n\n" +
                        "1. 放行您勾选的白名单学习应用；\n" +
                        "2. 放行系统电话、输入法及微信/QQ 音视频通话界面；\n" +
                        "3. 切到非白名单应用或回到桌面时自动返回 Settle 倒计时页。\n\n" +
                        "Settle 不会读取屏幕上的文字、密码或聊天内容，也不会联网上传任何个人数据。",
                    style = MaterialTheme.typography.bodySmall,
                    color = palette.inkSecondary
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showAccessibilityDisclosure = false
                        PermissionAndOemHelper.openAccessibilitySettings(context)
                    }
                ) {
                    Text("同意并前往开启", color = palette.inkPrimary)
                }
            },
            dismissButton = {
                TextButton(onClick = { showAccessibilityDisclosure = false }) {
                    Text("取消", color = palette.inkSecondary)
                }
            }
        )
    }
}

@Composable
private fun PermissionStepItem(
    title: String,
    subtitle: String,
    granted: Boolean,
    requiredTag: String,
    actionLabel: String,
    onClick: () -> Unit
) {
    val palette = SettleColors.current
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = palette.surface,
        border = BorderStroke(1.dp, palette.hairline),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = !granted, onClick = onClick)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium,
                        color = palette.inkPrimary
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Surface(
                        shape = CircleShape,
                        color = if (granted) palette.statusReadyBg else palette.surfaceMuted
                    ) {
                        Text(
                            text = if (granted) "已开启" else requiredTag,
                            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                            color = if (granted) palette.statusReady else palette.inkSecondary,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                        )
                    }
                }
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = palette.inkSecondary
                )
            }

            Spacer(modifier = Modifier.width(12.dp))

            if (granted) {
                Icon(
                    imageVector = Icons.Outlined.CheckCircle,
                    contentDescription = "已开启",
                    tint = palette.statusReady,
                    modifier = Modifier.size(24.dp)
                )
            } else {
                Surface(
                    shape = CircleShape,
                    color = palette.accent,
                    modifier = Modifier.clickable(onClick = onClick)
                ) {
                    Text(
                        text = actionLabel,
                        style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                        color = palette.onAccent,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                    )
                }
            }
        }
    }
}
