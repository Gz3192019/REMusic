package com.re.music.ui.design

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.unit.dp
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * Megurine 设置行左侧彩色徽标配色（AppColors.kt 原值）。
 * 仅作 28dp 徽标底色，图标统一白色，遵循 miuix 图标规则。
 */
object BadgeColors {
    val Blue = Color(0xFF4980F7)
    val Green = Color(0xFF61CB51)
    val Yellow = Color(0xFFF5BF45)
    val Orange = Color(0xFFED722E)
    val Purple = Color(0xFF7468F0)
    val Pink = Color(0xFFED678A)
    val Red = Color(0xFFE74B3C)
    val Gray = Color(0xFF8F9CAD)
    val Cyan = Color(0xFF1AB6A6)
}

/** 带彩色徽标的设置行内边距：16dp 横向、11dp 纵向，行高约 56dp。 */
val SettingsRowPadding = PaddingValues(horizontal = 16.dp, vertical = 11.dp)

/**
 * Megurine `SettingsBadge` 同款彩色圆角方块图标：
 * 28dp 底、7.5dp 圆角、20dp 白色图标，尾部带 8dp 间隔（BasicComponent 自带 8dp，合计 16dp）。
 * 挂在官方 `BasicComponent` / `SwitchPreference` / `ArrowPreference` / `SliderPreference` 的 `startAction`。
 */
@Composable
fun SettingsBadge(
    painter: Painter,
    tint: Color,
    modifier: Modifier = Modifier,
) {
    Row(modifier = modifier, verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier
                .size(28.dp)
                .clip(RoundedCornerShape(7.5.dp))
                .background(tint),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painter = painter,
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(20.dp),
            )
        }
        Spacer(Modifier.width(8.dp))
    }
}

/**
 * Megurine `SettingsSection` 同款分组外壳：
 * - 左右外边距 12dp；
 * - 可选 `SmallTitle`（文字起点对齐卡内文字左侧：12 + 16 = 28dp）；
 * - 官方 `Card(cornerRadius = 20.dp, insideMargin = PaddingValues(0.dp))`，行直接作为子项排列。
 */
@Composable
fun SettingsCardSection(
    modifier: Modifier = Modifier,
    title: String? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = Insets.cardH),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (!title.isNullOrBlank()) {
            SmallTitle(
                text = title,
                insideMargin = PaddingValues(start = 16.dp, end = 16.dp, top = 2.dp, bottom = 0.dp),
            )
        }
        Card(
            modifier = Modifier.fillMaxWidth(),
            cornerRadius = Radii.card,
            insideMargin = PaddingValues(0.dp),
        ) {
            content()
        }
    }
}

/**
 * v1.0.150：受总开关/模式控制的子设置展开容器 —— 开关打开时才从上往下平滑展开，关闭时连同分隔线一起收回。
 * 首次进入页面时若 `visible = false` 不播放动画、直接不占位；分隔线放在块内首行，收起到 0 高后与下一条常驻分割线汇合，不留孤立线。
 */
@Composable
fun SettingsExpand(
    visible: Boolean,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    AnimatedVisibility(
        visible = visible,
        modifier = modifier,
        enter = expandVertically(
            animationSpec = tween(320, easing = FastOutSlowInEasing),
            expandFrom = Alignment.Top,
        ) + fadeIn(animationSpec = tween(220)),
        exit = shrinkVertically(
            animationSpec = tween(280, easing = FastOutSlowInEasing),
            shrinkTowards = Alignment.Top,
        ) + fadeOut(animationSpec = tween(160)),
    ) {
        Column(modifier = Modifier.fillMaxWidth(), content = content)
    }
}

/** 与设置行文字起点对齐的细分隔线（有徽标时缩进 60dp，无徽标缩进 16dp）。 */
@Composable
fun SettingsDivider(hasBadge: Boolean = true) {
    HorizontalDivider(
        modifier = Modifier.padding(start = if (hasBadge) 60.dp else 16.dp, end = 16.dp),
        thickness = 0.5.dp,
        color = MiuixTheme.colorScheme.dividerLine,
    )
}
