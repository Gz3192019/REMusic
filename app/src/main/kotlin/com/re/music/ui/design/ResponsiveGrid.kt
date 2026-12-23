package com.re.music.ui.design

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

/**
 * 响应式栅格（lab28），公式照 Melox `component/library/ResponsiveGrid.kt`：
 * `columns = ((可用宽 − 外边距) + 间距) / (最小单元宽 + 间距)`，再夹到 [min, max]，
 * 卡片宽 = (可用宽 − 外边距 − 间距×（列−1）) / 列。
 *
 * Melox 首页用「最小 160dp、最少 2 列、竖屏最多 3 列」，所以 411dp 宽的机器上会排 **2 列大字卡**；
 * 本项目此前是写死 112dp 宽（411dp 上能排 3 张半），两者观感差别明显，这里按 Melox 走。
 */
/**
 * 平板/宽屏适配的统一直觉参数。
 *
 * - ≥600dp 用左侧 NavigationRail 替掉底栏（原有逻辑）；
 * - 内容区最大宽 720dp 居中，顶栏与底部胶囊一起对齐到这条内容列；
 * - ≥840dp 且横向的播放页切左右分栏（封面/控制 | 歌词）；
 * - ≥840dp 的设置页切「分组列表 | 分组详情」双栏。
 */
object AdaptiveLayout {
    val ContentMaxWidth: Dp = 720.dp
    val RailWidth: Dp = 80.dp
    val MasterDetailMinWidthDp: Int = 840
    val PlayerSplitMinWidthDp: Int = 840

    /** 内容列居中后，左右两侧需要留出的空白宽度。 */
    fun sideOffset(availableWidth: Dp): Dp =
        ((availableWidth - ContentMaxWidth) / 2).coerceAtLeast(0.dp)
}

/** 当前窗口宽高（dp），从 LocalWindowInfo 换算，避免直接读 Configuration.screenWidthDp。 */
data class AdaptiveWindowSize(val widthDp: Int, val heightDp: Int)

@Composable
fun rememberAdaptiveWindowSize(): AdaptiveWindowSize {
    val containerSize = LocalWindowInfo.current.containerSize
    val density = LocalDensity.current.density
    return remember(containerSize, density) {
        AdaptiveWindowSize(
            widthDp = (containerSize.width / density).roundToInt(),
            heightDp = (containerSize.height / density).roundToInt(),
        )
    }
}

object ResponsiveGrid {
    val spacing: Dp = 12.dp
    val minCellWidth: Dp = 160.dp
    const val minColumns: Int = 2
    const val maxColumnsPortrait: Int = 3
}

fun responsiveGridColumns(
    availableWidthDp: Int,
    horizontalPadding: Dp,
    minCellWidth: Dp = ResponsiveGrid.minCellWidth,
    minColumns: Int = ResponsiveGrid.minColumns,
    maxColumns: Int = ResponsiveGrid.maxColumnsPortrait,
): Int {
    if (availableWidthDp <= 0) return minColumns
    val content = availableWidthDp.dp - horizontalPadding
    val measured = ((content + ResponsiveGrid.spacing) / (minCellWidth + ResponsiveGrid.spacing)).toInt()
    return measured.coerceIn(minColumns, maxColumns)
}

fun responsiveCellWidth(
    availableWidthDp: Int,
    horizontalPadding: Dp,
    columns: Int,
): Dp {
    if (availableWidthDp <= 0 || columns <= 0) return ResponsiveGrid.minCellWidth
    val content = availableWidthDp.dp - horizontalPadding
    val usable = content - ResponsiveGrid.spacing * (columns - 1)
    return (usable / columns).coerceAtLeast(0.dp)
}

