package com.re.music.ui.design

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.CardDefaults
import top.yukonga.miuix.kmp.basic.TabRow
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 组件层：分段选项卡 / 磁贴卡片。
 *
 * 这几类此前分散在各页手写（`SoftButton` 一行、`SubPageCard` 一行、设置页又各写一遍），
 * 结果是同一个 App 里「卡片圆角 16 和 22 混用、按钮按下去有水波有的没有」。
 * 这里统一成一份，数值与动效全部对齐 Miuix / Melox：
 *
 * - 选项卡指示器：前缘 `navIndicator` 0.7/0.4s、后缘 `navIndicatorTrail` 0.75/0.5s，
 *   所以换 tab 时胶囊会被拉长再收回 —— 照 Melox `GlassTabRow` 的双边弹簧。
 * - 展开 / 收起：`barExpand` 1/0.3s 与 `barCollapse` 1/0.15s（展开慢、收起快）。
 * - 弹窗：`popupEnter` 0.8/0.28s 缩放 + 80ms 线性淡入；退出 0.95/0.2s + 150ms 淡出。
 * - 磁贴 / 卡片：按压走 `glassPress`（无 ripple），卡片带 1dp 极淡描边而不是阴影堆叠。
 */

/** 分段选项卡：胶囊指示器 + 双边弹簧，内容由调用方按 `selectedIndex` 切换。 */
@Composable
fun SegmentedTabs(
    items: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    height: Dp = 36.dp,
) {
    if (items.isEmpty()) return
    val index = selectedIndex.coerceIn(0, items.lastIndex)
    TabRow(
        tabs = items,
        selectedTabIndex = index,
        onTabSelected = onSelect,
        modifier = modifier,
        height = height.coerceAtLeast(40.dp),
    )
}

/** 卡片：20dp 大圆角（Megurine SettingsSection / 曲库卡数值）+ 极淡描边，取代「纯色块 + 阴影」的老写法。 */
@Composable
fun MeloxCard(
    modifier: Modifier = Modifier,
    /** 玻璃材质用的采样层；默认取全站共享的那块，为 null 时退成半透明 surface。 */
    backdrop: top.yukonga.miuix.kmp.blur.Backdrop? = GlassBackdropHolder.current,
    content: @Composable ColumnScope.() -> Unit,
) {
    // 默认走官方 Miuix Card；只有用户在个性化页里主动开启「毛玻璃卡片」才换成玻璃渐变。
    if (!UiStylePrefs.glassActive()) {
        Card(
            modifier = modifier.fillMaxWidth(),
            cornerRadius = Radii.card,
            insideMargin = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
            colors = CardDefaults.defaultColors(),
            content = content,
        )
        return
    }
    Column(
        modifier
            .fillMaxWidth()
            // meloxGlass 里已经带了边缘高光与底部暗晕，这里不再叠单色描边
            .meloxGlass(backdrop = backdrop, cornerRadius = Radii.lg)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        content = content,
    )
}

