package com.settle.focus.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.settle.focus.data.FocusHistoryEntity
import com.settle.focus.ui.components.SettleIcons
import com.settle.focus.ui.theme.SettleColors
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun FocusCompleteScreen(
    completedDurationMs: Long,
    onDone: () -> Unit
) {
    val palette = SettleColors.current
    val minutes = (completedDurationMs / 60_000L).coerceAtLeast(1L)
    var exiting by remember { mutableStateOf(false) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.bg)
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 28.dp, vertical = 24.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.padding(bottom = 56.dp)
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(64.dp)
                    .clip(CircleShape)
                    .background(palette.statusReadyBg)
            ) {
                Icon(
                    imageVector = SettleIcons.Check,
                    contentDescription = "专注完成",
                    tint = palette.statusReady,
                    modifier = Modifier.size(32.dp)
                )
            }

            Spacer(modifier = Modifier.height(24.dp))

            Text(
                text = "已完成 $minutes 分钟专注",
                style = MaterialTheme.typography.headlineMedium,
                color = palette.inkPrimary,
                textAlign = TextAlign.Center
            )

            Spacer(modifier = Modifier.height(10.dp))

            Text(
                text = "所有应用已自动恢复正常使用",
                style = MaterialTheme.typography.bodyMedium,
                color = palette.inkSecondary,
                textAlign = TextAlign.Center
            )

            Spacer(modifier = Modifier.height(40.dp))

            // 按钮居中收拢在文案下方，与首页最底部的全宽「开始专注」物理错位 160dp+，防止连点误触
            Button(
                enabled = !exiting,
                onClick = {
                    if (!exiting) {
                        exiting = true
                        onDone()
                    }
                },
                shape = CircleShape,
                colors = ButtonDefaults.buttonColors(
                    containerColor = palette.accent,
                    contentColor = palette.onAccent
                ),
                modifier = Modifier
                    .widthIn(min = 188.dp)
                    .height(50.dp)
            ) {
                Text(text = "返回首页", style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}

@Composable
fun HistoryScreen(
    records: List<FocusHistoryEntity>,
    onBack: () -> Unit
) {
    val palette = SettleColors.current
    val dateFormatter = remember { SimpleDateFormat("MM月dd日 HH:mm", Locale.getDefault()) }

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
                    imageVector = SettleIcons.ArrowBack,
                    contentDescription = "返回",
                    tint = palette.inkPrimary
                )
            }
            Text(
                text = "专注记录",
                style = MaterialTheme.typography.titleMedium,
                color = palette.inkPrimary
            )
        }

        HorizontalDivider(color = palette.hairline, thickness = 0.8.dp)

        if (records.isEmpty()) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "还没有专注记录，开始你的第一次专注吧",
                    style = MaterialTheme.typography.bodyMedium,
                    color = palette.inkSecondary
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(records, key = { it.sessionId }) { item ->
                    val actualMin = (item.actualDurationMs / 60_000L).coerceAtLeast(1L)
                    val plannedMin = (item.plannedDurationMs / 60_000L).coerceAtLeast(1L)
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = palette.surface,
                        border = BorderStroke(1.dp, palette.hairline),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column {
                                Text(
                                    text = "$actualMin 分钟专注",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = palette.inkPrimary
                                )
                                Spacer(modifier = Modifier.height(3.dp))
                                Text(
                                    text = dateFormatter.format(Date(item.endedAtWallMs)),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = palette.inkTertiary
                                )
                            }

                            Surface(
                                shape = CircleShape,
                                color = if (item.completedNormally) palette.statusReadyBg else palette.statusWarnBg
                            ) {
                                Text(
                                    text = if (item.completedNormally) "已完成" else "提前结束 / ${plannedMin}m",
                                    style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                                    color = if (item.completedNormally) palette.statusReady else palette.statusWarn,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
