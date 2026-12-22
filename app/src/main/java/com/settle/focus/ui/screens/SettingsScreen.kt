package com.settle.focus.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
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
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.settle.focus.BuildConfig
import com.settle.focus.R
import com.settle.focus.data.SessionPreferences
import com.settle.focus.domain.AppColorTheme
import com.settle.focus.domain.FocusBackdrop
import com.settle.focus.domain.PermissionHealth
import com.settle.focus.ui.components.AsyncSampledFileImage
import com.settle.focus.ui.components.AsyncSampledResourceImage
import com.settle.focus.ui.components.SettleIcons
import com.settle.focus.ui.theme.SettleColors
import com.settle.focus.ui.theme.paletteFor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

@Composable
fun SettingsScreen(
    currentTheme: AppColorTheme,
    currentBackdrop: FocusBackdrop,
    customBackdropPath: String?,
    keepScreenOn: Boolean,
    vibrateOnComplete: Boolean,
    remainingEarlyExits: Int,
    whitelistCount: Int,
    permissionHealth: PermissionHealth,
    onSelectTheme: (AppColorTheme) -> Unit,
    onSelectBackdrop: (FocusBackdrop) -> Unit,
    onPickCustomBackdrop: (Uri) -> Unit,
    onClearCustomBackdrop: () -> Unit,
    onToggleKeepScreenOn: (Boolean) -> Unit,
    onToggleVibrateOnComplete: (Boolean) -> Unit,
    onOpenAppPicker: () -> Unit,
    onOpenPermissions: () -> Unit,
    onBack: () -> Unit
) {
    val palette = SettleColors.current

    // 异步检测自定义壁纸文件存在性，避免重组主线程 File.exists()
    val hasCustomFile by produceState(initialValue = !customBackdropPath.isNullOrBlank(), key1 = customBackdropPath) {
        value = if (customBackdropPath.isNullOrBlank()) {
            false
        } else {
            withContext(Dispatchers.IO) { File(customBackdropPath).exists() }
        }
    }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            onPickCustomBackdrop(uri)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.bg)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        // 顶栏
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(
                    imageVector = SettleIcons.ArrowBack,
                    contentDescription = "返回",
                    tint = palette.inkPrimary
                )
            }
            Text(
                text = "设置",
                style = MaterialTheme.typography.titleMedium,
                color = palette.inkPrimary
            )
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            // 1. 主界面配色选择
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "主界面配色",
                    style = MaterialTheme.typography.titleMedium,
                    color = palette.inkPrimary
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    AppColorTheme.entries.forEach { themeOption ->
                        val previewPalette = paletteFor(themeOption)
                        val selected = currentTheme == themeOption
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = palette.surface,
                            border = BorderStroke(
                                width = if (selected) 1.8.dp else 1.dp,
                                color = if (selected) palette.accent else palette.hairline
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .clickable { onSelectTheme(themeOption) }
                        ) {
                            Column(
                                modifier = Modifier.padding(vertical = 12.dp, horizontal = 8.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .size(34.dp)
                                        .clip(CircleShape)
                                        .background(previewPalette.bg)
                                        .border(1.dp, previewPalette.hairline, CircleShape)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(14.dp)
                                            .clip(CircleShape)
                                            .background(previewPalette.accent)
                                    )
                                }
                                Spacer(modifier = Modifier.height(8.dp))
                                Text(
                                    text = themeOption.title,
                                    style = MaterialTheme.typography.bodySmall.copy(
                                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
                                    ),
                                    color = palette.inkPrimary,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            }

            // 2. 专注倒计时壁纸（内置 4 套按缩略图采样异步加载 + 自定义相册壁纸）
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "专注倒计时壁纸",
                        style = MaterialTheme.typography.titleMedium,
                        color = palette.inkPrimary
                    )
                    Text(
                        text = "当前：${currentBackdrop.title}",
                        style = MaterialTheme.typography.bodySmall,
                        color = palette.inkSecondary
                    )
                }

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
                        val selected = currentBackdrop == option
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier
                                .weight(1f)
                                .clickable { onSelectBackdrop(option) }
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .aspectRatio(0.68f)
                                    .clip(RoundedCornerShape(12.dp))
                                    .border(
                                        width = if (selected) 2.dp else 1.dp,
                                        color = if (selected) palette.accent else palette.hairline,
                                        shape = RoundedCornerShape(12.dp)
                                    )
                            ) {
                                when (option) {
                                    FocusBackdrop.SLATE -> AsyncSampledResourceImage(
                                        resId = R.drawable.backdrop_slate,
                                        reqWidth = 220,
                                        reqHeight = 320,
                                        contentDescription = option.title,
                                        placeholderColor = Color(0xFF141517),
                                        modifier = Modifier.fillMaxSize()
                                    )
                                    FocusBackdrop.ARCHITECTURE -> AsyncSampledResourceImage(
                                        resId = R.drawable.backdrop_architecture,
                                        reqWidth = 220,
                                        reqHeight = 320,
                                        contentDescription = option.title,
                                        placeholderColor = Color(0xFF1A1B1E),
                                        modifier = Modifier.fillMaxSize()
                                    )
                                    FocusBackdrop.MIST -> AsyncSampledResourceImage(
                                        resId = R.drawable.backdrop_mist,
                                        reqWidth = 220,
                                        reqHeight = 320,
                                        contentDescription = option.title,
                                        placeholderColor = Color(0xFF1E2226),
                                        modifier = Modifier.fillMaxSize()
                                    )
                                    else -> Box(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .background(Color(0xFFECEAE3))
                                    )
                                }

                                if (selected) {
                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier
                                            .align(Alignment.TopEnd)
                                            .padding(6.dp)
                                            .size(20.dp)
                                            .clip(CircleShape)
                                            .background(palette.accent)
                                    ) {
                                        Icon(
                                            imageVector = SettleIcons.Check,
                                            contentDescription = "已选",
                                            tint = palette.onAccent,
                                            modifier = Modifier.size(13.dp)
                                        )
                                    }
                                }
                            }
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = option.title,
                                style = MaterialTheme.typography.bodySmall.copy(
                                    fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal
                                ),
                                color = palette.inkPrimary
                            )
                        }
                    }
                }

                // 自定义相册壁纸入口卡片
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = palette.surface,
                    border = BorderStroke(
                        width = if (currentBackdrop == FocusBackdrop.CUSTOM) 1.6.dp else 1.dp,
                        color = if (currentBackdrop == FocusBackdrop.CUSTOM) palette.accent else palette.hairline
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            photoPickerLauncher.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                        }
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (hasCustomFile && !customBackdropPath.isNullOrBlank()) {
                            AsyncSampledFileImage(
                                path = customBackdropPath,
                                reqWidth = 144,
                                reqHeight = 144,
                                contentDescription = "自定义壁纸预览",
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(RoundedCornerShape(10.dp))
                            )
                        } else {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(palette.surfaceMuted)
                            ) {
                                Icon(
                                    imageVector = SettleIcons.PhotoLibrary,
                                    contentDescription = null,
                                    tint = palette.inkSecondary,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }

                        Spacer(modifier = Modifier.width(12.dp))

                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (hasCustomFile) "更换自定义相册壁纸" else "从手机相册选择自定义壁纸",
                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                                color = palette.inkPrimary
                            )
                            Text(
                                text = "专注开始后不可修改自定义壁纸，建议在此提前设好",
                                style = MaterialTheme.typography.bodySmall,
                                color = palette.inkSecondary
                            )
                        }

                        if (hasCustomFile) {
                            IconButton(onClick = onClearCustomBackdrop) {
                                Icon(
                                    imageVector = SettleIcons.DeleteOutline,
                                    contentDescription = "清除自定义壁纸",
                                    tint = palette.inkTertiary
                                )
                            }
                        }
                    }
                }
            }

            // 3. 专注行为与提醒设置
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "专注体验",
                    style = MaterialTheme.typography.titleMedium,
                    color = palette.inkPrimary
                )
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = palette.surface,
                    border = BorderStroke(1.dp, palette.hairline),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column {
                        SettingsSwitchRow(
                            title = "倒计时页屏幕常亮",
                            subtitle = "适合将手机摆在桌面作为学习倒计时时钟，不自动息屏",
                            checked = keepScreenOn,
                            onCheckedChange = onToggleKeepScreenOn
                        )
                        HorizontalDivider(
                            color = palette.hairline,
                            thickness = 0.8.dp,
                            modifier = Modifier.padding(horizontal = 16.dp)
                        )
                        SettingsSwitchRow(
                            title = "专注完成震动提醒",
                            subtitle = "倒计时自然归零时给予柔和震动提示",
                            checked = vibrateOnComplete,
                            onCheckedChange = onToggleVibrateOnComplete
                        )
                    }
                }
            }

            // 4. 白名单、权限与自律额度
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "守护与规则",
                    style = MaterialTheme.typography.titleMedium,
                    color = palette.inkPrimary
                )
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = palette.surface,
                    border = BorderStroke(1.dp, palette.hairline),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column {
                        SettingsNavRow(
                            title = "默认允许应用白名单",
                            trailingText = "已选 $whitelistCount 个",
                            onClick = onOpenAppPicker
                        )
                        HorizontalDivider(
                            color = palette.hairline,
                            thickness = 0.8.dp,
                            modifier = Modifier.padding(horizontal = 16.dp)
                        )
                        SettingsNavRow(
                            title = "权限与国产机型守护向导",
                            trailingText = if (permissionHealth.coreReady) "已就绪" else "待配置",
                            trailingColor = if (permissionHealth.coreReady) palette.statusReady else palette.statusWarn,
                            onClick = onOpenPermissions
                        )
                        HorizontalDivider(
                            color = palette.hairline,
                            thickness = 0.8.dp,
                            modifier = Modifier.padding(horizontal = 16.dp)
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "本月提前结束剩余次数",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = palette.inkPrimary
                                )
                                Text(
                                    text = "每月 1 日自动重置为 ${SessionPreferences.MAX_MONTHLY_EARLY_EXITS} 次，专注期间不设暂停",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = palette.inkSecondary
                                )
                            }
                            Text(
                                text = "$remainingEarlyExits / ${SessionPreferences.MAX_MONTHLY_EARLY_EXITS}",
                                style = MaterialTheme.typography.titleMedium.copy(
                                    fontFeatureSettings = "tnum"
                                ),
                                color = palette.inkPrimary
                            )
                        }
                    }
                }
            }

            // 5. 关于与隐私承诺
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = palette.surfaceMuted.copy(alpha = 0.7f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        text = "Settle v${BuildConfig.VERSION_NAME}",
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                        color = palette.inkPrimary
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "纯本地运行，无账号、无广告、不联网上传任何应用列表或屏幕内容。系统电话及微信/QQ 音视频来电始终畅通。",
                        style = MaterialTheme.typography.bodySmall.copy(lineHeight = 18.sp),
                        color = palette.inkSecondary
                    )
                }
            }

            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}

@Composable
private fun SettingsSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    val palette = SettleColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                color = palette.inkPrimary
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = palette.inkSecondary
            )
        }
        Spacer(modifier = Modifier.width(12.dp))
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = palette.onAccent,
                checkedTrackColor = palette.accent,
                uncheckedThumbColor = palette.inkTertiary,
                uncheckedTrackColor = palette.surfaceMuted,
                uncheckedBorderColor = palette.hairline
            )
        )
    }
}

@Composable
private fun SettingsNavRow(
    title: String,
    trailingText: String,
    trailingColor: Color? = null,
    onClick: () -> Unit
) {
    val palette = SettleColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 15.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.bodyMedium,
            color = palette.inkPrimary
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = trailingText,
                style = MaterialTheme.typography.bodySmall,
                color = trailingColor ?: palette.inkSecondary
            )
            Spacer(modifier = Modifier.width(4.dp))
            Icon(
                imageVector = SettleIcons.KeyboardArrowRight,
                contentDescription = null,
                tint = palette.inkTertiary,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}
