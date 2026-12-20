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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.settle.focus.data.FocusHistoryEntity
import com.settle.focus.ui.theme.SettleColors
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun FocusCompleteScreen(
    completedDurationMs: Long,
    onDone: () -> Unit
) {
    val minutes = (completedDurationMs / 60_000L).coerceAtLeast(1L)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(SettleColors.PaperBg)
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 28.dp, vertical = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Spacer(modifier = Modifier.height(1.dp))

        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(64.dp)
                    .clip(CircleShape)
                    .background(SettleColors.StatusReadyBg)
            ) {
                Icon(
                    imageVector = Icons.Outlined.Check,
                    contentDescription = "专注完成",
                    tint = SettleColors.StatusReady,
                    modifier = Modifier.size(32.dp)
                )
            }

            Spacer(modifier = Modifier.height(24.dp))

            Text(
                text = "已完成 $minutes 分钟专注",
                style = MaterialTheme.typography.headlineMedium,
                color = SettleColors.InkPrimary,
                textAlign = TextAlign.Center
            )

            Spacer(modifier = Modifier.height(10.dp))

            Text(
                text = "所有应用已自动恢复正常使用",
                style = MaterialTheme.typography.bodyMedium,
                color = SettleColors.InkSecondary,
                textAlign = TextAlign.Center
            )
        }

        Button(
            onClick = onDone,
            shape = RoundedCornerShape(16.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = SettleColors.AccentDark,
                contentColor = SettleColors.AccentOnDark
            ),
            modifier = Modifier
                .fillMaxWidth()
                .height(54.dp)
        ) {
            Text(text = "返回首页", style = MaterialTheme.typography.labelLarge)
        }
    }
}

@Composable
fun HistoryScreen(
    records: List<FocusHistoryEntity>,
    onBack: () -> Unit
) {
    val dateFormatter = remember { SimpleDateFormat("MM月dd日 HH:mm", Locale.getDefault()) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(SettleColors.PaperBg)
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
                    tint = SettleColors.InkPrimary
                )
            }
            Text(
                text = "专注记录",
                style = MaterialTheme.typography.titleMedium,
                color = SettleColors.InkPrimary
            )
        }

        HorizontalDivider(color = SettleColors.Hairline, thickness = 0.8.dp)

        if (records.isEmpty()) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "还没有专注记录，开始你的第一次专注吧",
                    style = MaterialTheme.typography.bodyMedium,
                    color = SettleColors.InkSecondary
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
                        color = SettleColors.SurfacePure,
                        border = BorderStroke(1.dp, SettleColors.Hairline),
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
                                    color = SettleColors.InkPrimary
                                )
                                Spacer(modifier = Modifier.height(3.dp))
                                Text(
                                    text = dateFormatter.format(Date(item.endedAtWallMs)),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = SettleColors.InkTertiary
                                )
                            }

                            Surface(
                                shape = CircleShape,
                                color = if (item.completedNormally) SettleColors.StatusReadyBg else SettleColors.StatusWarnBg
                            ) {
                                Text(
                                    text = if (item.completedNormally) "已完成" else "提前结束 / ${plannedMin}m",
                                    style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                                    color = if (item.completedNormally) SettleColors.StatusReady else SettleColors.StatusWarn,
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
