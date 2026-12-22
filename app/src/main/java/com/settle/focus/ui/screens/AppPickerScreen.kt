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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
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
import com.settle.focus.domain.ImmutableAppList
import com.settle.focus.ui.components.AppIconImage
import com.settle.focus.ui.components.SettleIcons
import com.settle.focus.ui.theme.SettleColors

@Composable
fun AppPickerScreen(
    installedApps: ImmutableAppList,
    isLoading: Boolean,
    initialSelected: Set<String>,
    onBack: () -> Unit,
    onSave: (Set<String>) -> Unit
) {
    val palette = SettleColors.current
    var searchQuery by remember { mutableStateOf("") }
    var draftSelection by remember(initialSelected) { mutableStateOf(initialSelected) }

    // 固定进入页面时的置顶排序锚点：勾选/取消时不再全列表重排或跳行，消除卡顿与视觉抖动
    val baseOrderedApps = remember(installedApps, initialSelected) {
        installedApps.items.sortedByDescending { it.packageName in initialSelected }
    }

    val displayedApps = remember(baseOrderedApps, searchQuery) {
        val query = searchQuery.trim().lowercase()
        if (query.isEmpty()) {
            baseOrderedApps
        } else {
            baseOrderedApps.filter { it.searchKey.contains(query) }
        }
    }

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
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) {
                    Icon(
                        imageVector = SettleIcons.ArrowBack,
                        contentDescription = "返回",
                        tint = palette.inkPrimary
                    )
                }
                Text(
                    text = "允许使用的应用",
                    style = MaterialTheme.typography.titleMedium,
                    color = palette.inkPrimary
                )
            }

            if (draftSelection.isNotEmpty()) {
                TextButton(onClick = { draftSelection = emptySet() }) {
                    Text("一键清空", color = palette.inkSecondary)
                }
            }
        }

        OutlinedTextField(
            value = searchQuery,
            onValueChange = { searchQuery = it },
            placeholder = { Text("搜索学习应用名称", color = palette.inkTertiary) },
            leadingIcon = {
                Icon(
                    imageVector = SettleIcons.Search,
                    contentDescription = null,
                    tint = palette.inkTertiary
                )
            },
            trailingIcon = {
                if (searchQuery.isNotEmpty()) {
                    IconButton(onClick = { searchQuery = "" }) {
                        Icon(
                            imageVector = SettleIcons.Close,
                            contentDescription = "清除搜索",
                            tint = palette.inkSecondary
                        )
                    }
                }
            },
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedContainerColor = palette.surface,
                unfocusedContainerColor = palette.surface,
                focusedBorderColor = palette.inkPrimary,
                unfocusedBorderColor = palette.hairline,
                focusedTextColor = palette.inkPrimary,
                unfocusedTextColor = palette.inkPrimary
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
                color = palette.inkSecondary
            )
            Text(
                text = "共 ${installedApps.items.size} 个应用",
                style = MaterialTheme.typography.bodySmall,
                color = palette.inkTertiary
            )
        }

        Spacer(modifier = Modifier.height(6.dp))
        HorizontalDivider(color = palette.hairline, thickness = 0.8.dp)

        Box(modifier = Modifier.weight(1f)) {
            if (isLoading && installedApps.items.isEmpty()) {
                CircularProgressIndicator(
                    color = palette.inkPrimary,
                    modifier = Modifier.align(Alignment.Center)
                )
            } else if (displayedApps.isEmpty()) {
                Text(
                    text = "未找到匹配的应用",
                    style = MaterialTheme.typography.bodyMedium,
                    color = palette.inkSecondary,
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
                                packageName = appInfo.packageName,
                                contentDescription = appInfo.label,
                                size = 40.dp,
                                cornerRadius = 10.dp
                            )
                            Spacer(modifier = Modifier.width(14.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = appInfo.label,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = palette.inkPrimary,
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
                                    checkedColor = palette.accent,
                                    uncheckedColor = palette.inkTertiary,
                                    checkmarkColor = palette.onAccent
                                )
                            )
                        }
                        HorizontalDivider(
                            color = palette.hairline.copy(alpha = 0.6f),
                            thickness = 0.5.dp,
                            modifier = Modifier.padding(start = 74.dp, end = 20.dp)
                        )
                    }
                }
            }
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(palette.bg)
                .padding(horizontal = 20.dp, vertical = 14.dp)
        ) {
            Button(
                onClick = { onSave(draftSelection) },
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = palette.accent,
                    contentColor = palette.onAccent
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
