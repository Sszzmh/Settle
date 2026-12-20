package com.settle.focus.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.settle.focus.R
import com.settle.focus.domain.InstalledAppInfo
import com.settle.focus.domain.PermissionHealth
import com.settle.focus.ui.components.AppIconImage
import com.settle.focus.ui.theme.SettleColors

@Composable
fun HomeScreen(
    selectedMinutes: Int,
    savedWhitelist: Set<String>,
    installedApps: List<InstalledAppInfo>,
    permissionHealth: PermissionHealth,
    todayFocusedMs: Long,
    onSelectMinutes: (Int) -> Unit,
    onOpenAppPicker: () -> Unit,
    onOpenPermissions: () -> Unit,
    onOpenHistory: () -> Unit,
    onOpenSettings: () -> Unit,
    onStartFocus: () -> Unit
) {
    val palette = SettleColors.current
    var showCustomDurationDialog by remember { mutableStateOf(false) }

    val whitelistedApps = remember(installedApps, savedWhitelist) {
        installedApps.filter { it.packageName in savedWhitelist }
    }

    // 暗黑主题下将白底黑线 Logo 反色为黑底白线，保持极致和谐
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

    val presetMinutes = listOf(25, 45, 60, 90)
    val todayMinutes = (todayFocusedMs / 60_000L).toInt()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.bg)
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 24.dp, vertical = 16.dp)
    ) {
        // 顶部栏：Settle 品牌标识 + 权限状态 + 历史 + 设置
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Image(
                    painter = painterResource(id = R.drawable.brand_settle_mark),
                    contentDescription = "Settle",
                    contentScale = ContentScale.Crop,
                    colorFilter = if (palette.isDark) invertColorFilter else null,
                    modifier = Modifier
                        .size(34.dp)
                        .clip(RoundedCornerShape(8.dp))
                )
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = "Settle",
                    style = MaterialTheme.typography.headlineMedium.copy(
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = (-0.5).sp
                    ),
                    color = palette.inkPrimary
                )
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                Surface(
                    shape = CircleShape,
                    color = if (permissionHealth.coreReady) palette.statusReadyBg else palette.statusWarnBg,
                    modifier = Modifier.clickable(onClick = onOpenPermissions)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(7.dp)
                                .clip(CircleShape)
                                .background(
                                    if (permissionHealth.coreReady) palette.statusReady
                                    else palette.statusWarn
                                )
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (permissionHealth.coreReady) "就绪" else "权限",
                            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                            color = if (permissionHealth.coreReady) palette.statusReady else palette.statusWarn
                        )
                    }
                }

                IconButton(onClick = onOpenHistory) {
                    Icon(
                        imageVector = Icons.Outlined.History,
                        contentDescription = "专注记录",
                        tint = palette.inkPrimary
                    )
                }

                IconButton(onClick = onOpenSettings) {
                    Icon(
                        imageVector = Icons.Outlined.Settings,
                        contentDescription = "设置",
                        tint = palette.inkPrimary
                    )
                }
            }
        }

        Spacer(modifier = Modifier.weight(0.7f))

        // 中部核心 1：专注时长设定
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(
                verticalAlignment = Alignment.Bottom,
                modifier = Modifier
                    .clip(RoundedCornerShape(16.dp))
                    .clickable { showCustomDurationDialog = true }
                    .padding(horizontal = 16.dp, vertical = 6.dp)
            ) {
                Text(
                    text = selectedMinutes.toString(),
                    style = MaterialTheme.typography.displayLarge.copy(
                        fontSize = 84.sp,
                        fontWeight = FontWeight.Light
                    ),
                    color = palette.inkPrimary
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "分钟",
                    style = MaterialTheme.typography.titleMedium,
                    color = palette.inkSecondary,
                    modifier = Modifier.padding(bottom = 16.dp)
                )
            }

            if (todayMinutes > 0) {
                Text(
                    text = "今日已专注 $todayMinutes 分钟",
                    style = MaterialTheme.typography.bodySmall,
                    color = palette.inkTertiary
                )
            }

            Spacer(modifier = Modifier.height(24.dp))

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                presetMinutes.forEach { mins ->
                    val selected = selectedMinutes == mins
                    Surface(
                        shape = CircleShape,
                        color = if (selected) palette.accent else palette.surface,
                        border = if (selected) null else BorderStroke(1.dp, palette.hairline),
                        modifier = Modifier.clickable { onSelectMinutes(mins) }
                    ) {
                        Text(
                            text = "${mins}m",
                            style = MaterialTheme.typography.bodyMedium.copy(
                                fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal
                            ),
                            color = if (selected) palette.onAccent else palette.inkPrimary,
                            modifier = Modifier.padding(horizontal = 15.dp, vertical = 9.dp)
                        )
                    }
                }

                val isCustom = selectedMinutes !in presetMinutes
                Surface(
                    shape = CircleShape,
                    color = if (isCustom) palette.accent else palette.surface,
                    border = if (isCustom) null else BorderStroke(1.dp, palette.hairline),
                    modifier = Modifier.clickable { showCustomDurationDialog = true }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 13.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Tune,
                            contentDescription = "自定义时长",
                            tint = if (isCustom) palette.onAccent else palette.inkSecondary,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = "自定义",
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (isCustom) palette.onAccent else palette.inkPrimary
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.weight(0.9f))

        // 中下部核心 2：允许使用的应用白名单
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = palette.surface,
            border = BorderStroke(1.dp, palette.hairline),
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onOpenAppPicker)
        ) {
            Column(modifier = Modifier.padding(20.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "允许使用的应用",
                        style = MaterialTheme.typography.titleMedium,
                        color = palette.inkPrimary
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = if (savedWhitelist.isEmpty()) "去选择" else "已选 ${savedWhitelist.size} 个",
                            style = MaterialTheme.typography.bodySmall,
                            color = palette.inkSecondary
                        )
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                            contentDescription = "编辑白名单",
                            tint = palette.inkTertiary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                if (whitelistedApps.isEmpty()) {
                    Text(
                        text = "未勾选学习应用时，专注期间仅保留倒计时界面（纯离线自习）。点击此处可随时添加不限数量的白名单应用。",
                        style = MaterialTheme.typography.bodySmall,
                        color = palette.inkSecondary
                    )
                } else {
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        items(whitelistedApps.take(8), key = { it.packageName }) { appInfo ->
                            AppIconImage(
                                drawable = appInfo.icon,
                                contentDescription = appInfo.label,
                                size = 38.dp,
                                cornerRadius = 10.dp
                            )
                        }
                        if (whitelistedApps.size > 8) {
                            item {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .size(38.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(palette.surfaceMuted)
                                ) {
                                    Text(
                                        text = "+${whitelistedApps.size - 8}",
                                        style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                                        color = palette.inkSecondary
                                    )
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))
                HorizontalDivider(color = palette.hairline, thickness = 0.8.dp)
                Spacer(modifier = Modifier.height(10.dp))

                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Outlined.Shield,
                        contentDescription = null,
                        tint = palette.inkTertiary,
                        modifier = Modifier.size(15.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "系统电话、微信/QQ 音视频来电与输入法始终畅通",
                        style = MaterialTheme.typography.bodySmall,
                        color = palette.inkTertiary
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(20.dp))

        // 底部核心 3：开始专注按钮
        Button(
            onClick = {
                if (permissionHealth.coreReady) {
                    onStartFocus()
                } else {
                    onOpenPermissions()
                }
            },
            shape = RoundedCornerShape(16.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = palette.accent,
                contentColor = palette.onAccent
            ),
            modifier = Modifier
                .fillMaxWidth()
                .height(56.dp)
        ) {
            Text(
                text = if (permissionHealth.coreReady) "开始专注" else "先完成权限配置",
                style = MaterialTheme.typography.labelLarge.copy(fontSize = 16.sp)
            )
        }
    }

    if (showCustomDurationDialog) {
        CustomDurationDialog(
            initialMinutes = selectedMinutes,
            onDismiss = { showCustomDurationDialog = false },
            onConfirm = { mins ->
                onSelectMinutes(mins)
                showCustomDurationDialog = false
            }
        )
    }
}

@Composable
private fun CustomDurationDialog(
    initialMinutes: Int,
    onDismiss: () -> Unit,
    onConfirm: (Int) -> Unit
) {
    val palette = SettleColors.current
    var inputText by remember { mutableStateOf(initialMinutes.toString()) }
    val parsed = inputText.toIntOrNull()
    val valid = parsed != null && parsed in 1..360

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = palette.surface,
        title = {
            Text(
                text = "自定义专注时长",
                style = MaterialTheme.typography.titleMedium,
                color = palette.inkPrimary
            )
        },
        text = {
            OutlinedTextField(
                value = inputText,
                onValueChange = { value ->
                    if (value.all { it.isDigit() } && value.length <= 3) {
                        inputText = value
                    }
                },
                singleLine = true,
                label = { Text("时长（1 - 360 分钟）") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.fillMaxWidth()
            )
        },
        confirmButton = {
            TextButton(
                enabled = valid,
                onClick = { parsed?.let(onConfirm) }
            ) {
                Text("确定", color = if (valid) palette.inkPrimary else palette.inkTertiary)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("取消", color = palette.inkSecondary)
            }
        }
    )
}
