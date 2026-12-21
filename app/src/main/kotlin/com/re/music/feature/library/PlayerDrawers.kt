package com.re.music.feature.library

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import top.yukonga.miuix.kmp.basic.NumberPicker
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.overlay.OverlayBottomSheet
import top.yukonga.miuix.kmp.theme.MiuixTheme

internal fun speedOptionLabel(v: Float): String {
    val text = if (v % 1f == 0f) v.toInt().toString() else v.toString().trimEnd('0')
    return "${text}x"
}

/**
 * 睡眠定时抽屉（v1.0.74）：播放页不再弹 Dialog，改成跟 Melox `SleepTimerSheet` 一样的
 * 底部抽屉；内容仍与设置页 [com.re.music.ui.design.SleepTimerDialog] 共用同一套
 * 小时/分钟轮与 00:00=关闭语义。
 */
@Composable
internal fun SleepTimerSheet(
    show: Boolean,
    currentMinutes: Int,
    onConfirm: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    val tertiary = colors.onBackgroundVariant.copy(alpha = 0.68f)
    var hour by remember { mutableIntStateOf((currentMinutes / 60).coerceIn(0, 12)) }
    var minute by remember { mutableIntStateOf((currentMinutes % 60).coerceIn(0, 59)) }
    LaunchedEffect(show) {
        if (show) {
            hour = (currentMinutes / 60).coerceIn(0, 12)
            minute = (currentMinutes % 60).coerceIn(0, 59)
        }
    }
    val total = hour * 60 + minute
    val bottomInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    OverlayBottomSheet(
        show = show,
        title = "睡眠定时",
        enableWindowDim = true,
        onDismissRequest = onDismiss,
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(top = 4.dp, bottom = bottomInset + 16.dp),
        ) {
            Text(
                text = if (total == 0) "当前：关闭" else "当前：$hour 小时 $minute 分后暂停",
                fontSize = 11.5.sp,
                color = tertiary,
                modifier = Modifier.padding(bottom = 6.dp),
            )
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

/**
 * 播放与音效抽屉（v1.0.74）：照 Melox `AudioSettingsSheet`，把「播放倍速」和「音效」
 * 合并到一个底部抽屉里，播放页不再跳二级「音效广场」页面。
 *
 * 上半截是倍速胶囊，下半截直接内嵌 [SoundEffectsPage] 的 embedded 正文（风格、精调、
 * 系统均衡器、设备音效、全部旁路都保留）；页面自己的沉浸壳/返回键不再出现。
 */
@Composable
internal fun TrackAudioSheet(
    show: Boolean,
    speedLevels: List<Float>,
    speedValue: Float,
    onSelectSpeed: (Float) -> Unit,
    onDismiss: () -> Unit,
    effectsContent: @Composable (Modifier) -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    val bottomInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    OverlayBottomSheet(
        show = show,
        title = "播放与音效",
        insideMargin = DpSize(0.dp, 0.dp),
        enableWindowDim = true,
        onDismissRequest = onDismiss,
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.88f),
        ) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(top = 2.dp, bottom = 10.dp),
            ) {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "播放倍速",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Medium,
                        color = colors.onBackground,
                    )
                    Text(
                        text = speedOptionLabel(speedValue),
                        fontSize = 13.sp,
                        color = colors.primary,
                    )
                }
                Spacer(Modifier.height(8.dp))
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(end = 4.dp),
                ) {
                    items(speedLevels.distinct().sorted(), key = { it }) { value ->
                        val selected = kotlin.math.abs(value - speedValue) < 0.001f
                        Box(
                            Modifier
                                .clip(CircleShape)
                                .background(if (selected) colors.primary else colors.surfaceVariant)
                                .clickable { onSelectSpeed(value) }
                                .padding(horizontal = 14.dp, vertical = 8.dp),
                        ) {
                            Text(
                                text = speedOptionLabel(value),
                                fontSize = 13.sp,
                                color = if (selected) colors.onPrimary else colors.onBackground,
                            )
                        }
                    }
                }
            }
            Box(
                Modifier
                    .fillMaxWidth()
                    .weight(1f),
            ) {
                effectsContent(Modifier.fillMaxSize())
            }
            Spacer(Modifier.height(bottomInset))
        }
    }
}