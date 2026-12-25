package com.re.music.ui.design

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import top.yukonga.miuix.kmp.basic.NumberPicker
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** 距离睡眠定时的剩余分钟数（向上取整）；0 表示已关闭/已到期。 */
internal fun sleepRemainingMinutes(deadlineMs: Long, nowMs: Long = System.currentTimeMillis()): Int =
    if (deadlineMs > nowMs) {
        ((deadlineMs - nowMs + 59_999L) / 60_000L).toInt().coerceAtLeast(1)
    } else {
        0
    }

/**
 * 睡眠定时选择器（v1.0.64 从设置页抽成公共组件）。
 *
 * 设置页与播放页共用同一套「小时轮 + 分钟轮（0..12 / 0..59，00:00 = 关闭）」，
 * 避免之前设置页任意分钟、播放页固定档位两套 UI 并存。
 */
@Composable
fun SleepTimerDialog(
    currentMinutes: Int,
    onConfirm: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    val tertiary = colors.onBackgroundVariant.copy(alpha = 0.68f)
    var hour by remember { mutableIntStateOf((currentMinutes / 60).coerceIn(0, 12)) }
    var minute by remember { mutableIntStateOf((currentMinutes % 60).coerceIn(0, 59)) }
    val total = hour * 60 + minute

    Dialog(onDismissRequest = onDismiss) {
        Column(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(24.dp))
                .background(colors.surface)
                .padding(18.dp),
        ) {
            Text("睡眠定时", fontSize = 16.sp, fontWeight = FontWeight.Medium, color = colors.onBackground)
            Spacer(Modifier.height(4.dp))
            Text(
                text = if (total == 0) "当前：关闭" else "当前：${hour} 小时 ${minute} 分后暂停",
                fontSize = 11.sp,
                color = tertiary,
            )
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("小时", fontSize = 11.sp, color = tertiary)
                    NumberPicker(
                        value = hour,
                        onValueChange = { hour = it },
                        range = 0..12,
                        label = { "$it" },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("分钟", fontSize = 11.sp, color = tertiary)
                    NumberPicker(
                        value = minute,
                        onValueChange = { minute = it },
                        range = 0..59,
                        label = { if (it < 10) "0$it" else "$it" },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(
                    Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(14.dp))
                        .background(colors.surfaceVariant)
                        .clickable { onConfirm(0) }
                        .padding(vertical = 12.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text("关闭定时", fontSize = 14.sp, color = colors.onBackground)
                }
                Box(
                    Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(14.dp))
                        .background(colors.primary)
                        .clickable { onConfirm(total) }
                        .padding(vertical = 12.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text("确定", fontSize = 14.sp, color = colors.onPrimary)
                }
            }
        }
    }
}
