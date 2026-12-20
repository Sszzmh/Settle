package com.settle.focus.ui.screens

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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.settle.focus.domain.InstalledAppInfo
import com.settle.focus.ui.components.AppIconImage
import com.settle.focus.ui.theme.SettleColors

@Composable
fun AppPickerScreen(
    installedApps: List<InstalledAppInfo>,
    isLoading: Boolean,
    initialSelected: Set<String>,
    onBack: () -> Unit,
    onSave: (Set<String>) -> Unit
) {
    var searchQuery by remember { mutableStateOf("") }
    var draftSelection by remember(initialSelected) { mutableStateOf(initialSelected) }

    val displayedApps = remember(installedApps, searchQuery, draftSelection) {
        val query = searchQuery.trim().lowercase()
        val filtered = if (query.isEmpty()) {
            installedApps
        } else {
            installedApps.filter {
                it.label.lowercase().contains(query) || it.packageName.lowercase().contains(query)
            }
        }
        // 已选应用置顶，其余保持名称排序
        filtered.sortedByDescending { it.packageName in draftSelection }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(SettleColors.PaperBg)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        // 顶栏
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                        contentDescription = "返回",
                        tint = SettleColors.InkPrimary
                    )
                }
                Text(
                    text = "允许使用的应用",
                    style = MaterialTheme.typography.titleMedium,
                    color = SettleColors.InkPrimary
                )
            }

            if (draftSelection.isNotEmpty()) {
                TextButton(onClick = { draftSelection = emptySet() }) {
                    Text("一键清空", color = SettleColors.InkSecondary)
                }
            }
        }

        // 搜索框
        OutlinedTextField(
            value = searchQuery,
            onValueChange = { searchQuery = it },
            placeholder = { Text("搜索学习应用名称", color = SettleColors.InkTertiary) },
            leadingIcon = {
                Icon(
                    imageVector = Icons.Outlined.Search,
                    contentDescription = null,
                    tint = SettleColors.InkTertiary
                )
            },
            trailingIcon = {
                if (searchQuery.isNotEmpty()) {
                    IconButton(onClick = { searchQuery = "" }) {
                        Icon(
                            imageVector = Icons.Outlined.Close,
                            contentDescription = "清除搜索",
                            tint = SettleColors.InkSecondary
                        )
                    }
                }
            },
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedContainerColor = SettleColors.SurfacePure,
                unfocusedContainerColor = SettleColors.SurfacePure,
                focusedBorderColor = SettleColors.InkPrimary,
                unfocusedBorderColor = SettleColors.Hairline
            ),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
        )

        Spacer(modifier = Modifier.height(10.dp))

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 22.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "已选 ${draftSelection.size} 个（不设上限，自动记忆）",
                style = MaterialTheme.typography.bodySmall,
                color = SettleColors.InkSecondary
            )
            Text(
                text = "共 ${installedApps.size} 个应用",
                style = MaterialTheme.typography.bodySmall,
                color = SettleColors.InkTertiary
            )
        }

        Spacer(modifier = Modifier.height(6.dp))
        HorizontalDivider(color = SettleColors.Hairline, thickness = 0.8.dp)

        // 应用列表
        Box(modifier = Modifier.weight(1f)) {
            if (isLoading && installedApps.isEmpty()) {
                CircularProgressIndicator(
                    color = SettleColors.InkPrimary,
                    modifier = Modifier.align(Alignment.Center)
                )
            } else if (displayedApps.isEmpty()) {
                Text(
                    text = "未找到匹配的应用",
                    style = MaterialTheme.typography.bodyMedium,
                    color = SettleColors.InkSecondary,
                    modifier = Modifier.align(Alignment.Center)
                )
            } else {
                LazyColumn(modifier = Modifier.fillMaxSize()) {
                    items(displayedApps, key = { it.packageName }) { appInfo ->
                        val checked = appInfo.packageName in draftSelection
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    draftSelection = if (checked) {
                                        draftSelection - appInfo.packageName
                                    } else {
                                        draftSelection + appInfo.packageName
                                    }
                                }
                                .padding(horizontal = 20.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            AppIconImage(
                                drawable = appInfo.icon,
                                contentDescription = appInfo.label,
                                size = 40.dp,
                                cornerRadius = 10.dp
                            )
                            Spacer(modifier = Modifier.width(14.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = appInfo.label,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = SettleColors.InkPrimary,
                                    maxLines = 1
                                )
                            }
                            Checkbox(
                                checked = checked,
                                onCheckedChange = { isChecked ->
                                    draftSelection = if (isChecked) {
                                        draftSelection + appInfo.packageName
                                    } else {
                                        draftSelection - appInfo.packageName
                                    }
                                },
                                colors = CheckboxDefaults.colors(
                                    checkedColor = SettleColors.AccentDark,
                                    uncheckedColor = SettleColors.InkTertiary,
                                    checkmarkColor = SettleColors.AccentOnDark
                                )
                            )
                        }
                        HorizontalDivider(
                            color = SettleColors.Hairline.copy(alpha = 0.6f),
                            thickness = 0.5.dp,
                            modifier = Modifier.padding(start = 74.dp, end = 20.dp)
                        )
                    }
                }
            }
        }

        // 底部固定完成栏
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(SettleColors.PaperBg)
                .padding(horizontal = 20.dp, vertical = 14.dp)
        ) {
            Button(
                onClick = { onSave(draftSelection) },
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = SettleColors.AccentDark,
                    contentColor = SettleColors.AccentOnDark
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
            ) {
                Text(
                    text = "完成（已选 ${draftSelection.size} 个）",
                    style = MaterialTheme.typography.labelLarge
                )
            }
        }
    }
}
