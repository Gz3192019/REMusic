package com.re.music.feature.settings

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.ChevronForward
import top.yukonga.miuix.kmp.icon.symbol.ExpandMore1
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** 一组设置：标题 + 若干行。设置主页面与拆分后的二级页共用。 */
internal data class SettingsSectionData(val title: String, val rows: List<SettingsRowData>)

/** 一行设置：左侧图标、标题、副标题（一行短文案）、右侧尾缀、点击动作。 */
internal data class SettingsRowData(
    val icon: Painter,
    val title: String,
    val subtitle: String? = null,
    /** 右侧纯文字尾缀（如当前倍速、版本号）。 */
    val trailingText: String? = null,
    /** 点击后是「就地弹出面板」而不是「进二级页」：只有这种行用朝下箭头。 */
    val expandable: Boolean = false,
    /** 可点行显示箭头；只读行不显示。 */
    val onClick: (() -> Unit)? = null,
    /** 点了就地执行、没有二级页的行不画箭头（如「重新扫描曲库」）。 */
    val showChevron: Boolean = true,
    /** 就地动作正在跑：行尾画转圈图标，代替原本就没有的箭头。 */
    val busy: Boolean = false,
    /**
     * 非空时该行走 miuix-preference 的 [SwitchPreference] 显示开关，取代文字尾缀；
     * 点开关或整行都会走 [onClick]（状态由调用方翻转）。
     */
    val switchState: Boolean? = null,
)

/**
 * 小标题 + 官方 Miuix Card 设置分组（v1.0.141 起统一为原生语言）。
 *
 * 圆角 16dp，行间分隔线用官方 `dividerLine`；不再保留旧 Melox 玻璃卡分支。
 */
@Composable
internal fun SettingsGroupCard(section: SettingsSectionData) {
    val colors = MiuixTheme.colorScheme
    Column(Modifier.fillMaxWidth().padding(bottom = 4.dp)) {
        SmallTitle(
            text = section.title,
            modifier = Modifier.padding(start = 12.dp),
            textColor = colors.onBackgroundVariant,
        )
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp),
            cornerRadius = 16.dp,
        ) {
            section.rows.forEachIndexed { index, entry ->
                if (index > 0) {
                    HorizontalDivider(
                        modifier = Modifier.padding(start = 46.dp),
                        thickness = 0.5.dp,
                        color = colors.dividerLine,
                    )
                }
                SettingsGroupRow(entry)
            }
        }
    }
}

/** Miuix 原生风格的设置行：官方 BasicComponent / SwitchPreference + 18dp 图标 + 尾缀文字 / 箭头。 */
@Composable
internal fun SettingsGroupRow(entry: SettingsRowData) {
    val colors = MiuixTheme.colorScheme
    val iconTint = colors.onBackgroundVariant
    val checked = entry.switchState
    if (checked != null) {
        // v1.0.140：开关行接入 miuix-preference 官方 SwitchPreference，
        // 自带 Role.Switch 语义与整行/开关两种点按路径，外观仍是同一套 BasicComponent 行。
        SwitchPreference(
            checked = checked,
            onCheckedChange = { want -> if (want != checked) entry.onClick?.invoke() },
            title = entry.title,
            titleColor = top.yukonga.miuix.kmp.basic.BasicComponentDefaults.titleColor(
                color = if (entry.onClick != null) colors.onBackground else colors.onBackgroundVariant,
            ),
            summary = entry.subtitle,
            startAction = {
                Icon(
                    painter = entry.icon,
                    contentDescription = null,
                    modifier = Modifier.size(22.dp),
                    tint = iconTint,
                )
            },
            insideMargin = PaddingValues(horizontal = 16.dp, vertical = 9.dp),
        )
        return
    }
    BasicComponent(
        modifier = Modifier.fillMaxWidth(),
        title = entry.title,
        titleColor = top.yukonga.miuix.kmp.basic.BasicComponentDefaults.titleColor(
            color = if (entry.onClick != null) colors.onBackground else colors.onBackgroundVariant,
        ),
        summary = entry.subtitle,
        insideMargin = PaddingValues(horizontal = 16.dp, vertical = 9.dp),
        onClick = entry.onClick,
        startAction = {
            Icon(
                painter = entry.icon,
                contentDescription = null,
                modifier = Modifier.size(22.dp),
                tint = iconTint,
            )
        },
        endActions = {
            if (entry.trailingText != null) {
                Text(
                    text = entry.trailingText,
                    fontSize = 12.sp,
                    color = if (entry.trailingText == "使用中") colors.primary else colors.onBackgroundVariant,
                    maxLines = 1,
                )
            }
            if (entry.busy) {
                Spacer(Modifier.width(6.dp))
                SettingsRowSpinner(colors.primary)
            } else if (entry.onClick != null && entry.showChevron) {
                Spacer(Modifier.width(4.dp))
                Icon(
                    painter = rememberSymbolPainter(
                        if (entry.expandable) MiuixIcons.Symbol.ExpandMore1 else MiuixIcons.Symbol.ChevronForward,
                    ),
                    contentDescription = if (entry.expandable) "展开" else "进入",
                    modifier = Modifier.size(18.dp),
                    tint = colors.onBackgroundVariant.copy(alpha = 0.7f),
                )
            }
        },
    )
}

/** 就地执行的忙碌指示：18dp 旋转弧线，不引新依赖，也不占二级页箭头的位置。 */
@Composable
internal fun SettingsRowSpinner(color: Color) {
    val rotation by rememberInfiniteTransition(label = "rowSpinner").animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 900, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "rowSpinnerRotation",
    )
    Canvas(Modifier.size(18.dp)) {
        val stroke = 2.dp.toPx()
        val inset = stroke / 2
        drawArc(
            color = color,
            startAngle = rotation,
            sweepAngle = 270f,
            useCenter = false,
            topLeft = Offset(inset, inset),
            size = Size(size.width - stroke, size.height - stroke),
            style = Stroke(width = stroke, cap = StrokeCap.Round),
        )
    }
}