package com.re.music.feature.settings

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.re.music.ui.design.BadgeColors
import com.re.music.ui.design.SettingsBadge
import com.re.music.ui.design.SettingsCardSection
import com.re.music.ui.design.SettingsDivider
import com.re.music.ui.design.SettingsRowPadding
import com.re.music.ui.design.mirrorIfRtl
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.CircularProgressIndicator
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.ProgressIndicatorDefaults
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.ChevronForward
import top.yukonga.miuix.kmp.icon.symbol.ExpandMore
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** 一组设置：标题 + 若干行。设置主页面与拆分后的二级页共用。 */
internal data class SettingsSectionData(val title: String, val rows: List<SettingsRowData>)

/** 一行设置：彩色徽标、标题、可选当前值（右侧尾缀或短副标题）、点击动作。 */
internal data class SettingsRowData(
    val icon: Painter,
    val title: String,
    val subtitle: String? = null,
    /** 徽标底色（Megurine BadgeColors），默认澎湃蓝。 */
    val badgeColor: Color = BadgeColors.Blue,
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
 * Megurine 风格设置分组：SmallTitle + 20dp 大圆角 Card + 彩色徽标行。
 */
@Composable
internal fun SettingsGroupCard(section: SettingsSectionData) {
    if (section.rows.isEmpty()) return
    SettingsCardSection(title = section.title) {
        section.rows.forEachIndexed { index, entry ->
            if (index > 0) SettingsDivider(hasBadge = true)
            SettingsGroupRow(entry)
        }
    }
}

/** 设置行：官方 BasicComponent / SwitchPreference + 彩色徽标 + 尾缀文字 / 箭头。 */
@Composable
internal fun SettingsGroupRow(entry: SettingsRowData) {
    val colors = MiuixTheme.colorScheme
    val checked = entry.switchState
    if (checked != null) {
        SwitchPreference(
            checked = checked,
            onCheckedChange = { want -> if (want != checked) entry.onClick?.invoke() },
            title = entry.title,
            titleColor = top.yukonga.miuix.kmp.basic.BasicComponentDefaults.titleColor(
                color = if (entry.onClick != null) colors.onBackground else colors.onBackgroundVariant,
            ),
            summary = entry.subtitle?.takeIf { it.isNotBlank() },
            startAction = {
                SettingsBadge(painter = entry.icon, tint = entry.badgeColor)
            },
            insideMargin = SettingsRowPadding,
            enabled = !entry.busy,
        )
        return
    }
    BasicComponent(
        modifier = Modifier.fillMaxWidth(),
        title = entry.title,
        titleColor = top.yukonga.miuix.kmp.basic.BasicComponentDefaults.titleColor(
            color = if (entry.onClick != null) colors.onBackground else colors.onBackgroundVariant,
        ),
        summary = entry.subtitle?.takeIf { it.isNotBlank() },
        insideMargin = SettingsRowPadding,
        enabled = !entry.busy,
        onClick = entry.onClick,
        role = if (entry.onClick != null) {
            if (entry.expandable) Role.DropdownList else Role.Button
        } else {
            null
        },
        startAction = {
            SettingsBadge(painter = entry.icon, tint = entry.badgeColor)
        },
        endActions = {
            if (entry.trailingText != null) {
                Text(
                    text = entry.trailingText,
                    fontSize = 13.sp,
                    color = if (entry.trailingText == "使用中") colors.primary else colors.onBackgroundVariant,
                    maxLines = 1,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                    modifier = Modifier.widthIn(max = 150.dp),
                )
            }
            if (entry.busy) {
                Spacer(Modifier.width(6.dp))
                SettingsRowSpinner(colors.primary)
            } else if (entry.onClick != null && entry.showChevron) {
                Spacer(Modifier.width(4.dp))
                Icon(
                    painter = rememberSymbolPainter(
                        if (entry.expandable) MiuixIcons.Symbol.ExpandMore else MiuixIcons.Symbol.ChevronForward,
                    ),
                    contentDescription = null,
                    modifier = Modifier.size(18.dp).mirrorIfRtl(enabled = !entry.expandable),
                    tint = colors.onBackgroundVariant.copy(alpha = 0.7f),
                )
            }
        },
    )
}

/** 就地执行的忙碌指示：官方 `CircularProgressIndicator`（不定态），与全站 miuix 进度指示一致。 */
@Composable
internal fun SettingsRowSpinner(color: Color) {
    CircularProgressIndicator(
        progress = null,
        modifier = Modifier.size(18.dp),
        colors = ProgressIndicatorDefaults.progressIndicatorColors(
            foregroundColor = color,
            backgroundColor = Color.Transparent,
        ),
        strokeWidth = 2.dp,
        size = 18.dp,
    )
}