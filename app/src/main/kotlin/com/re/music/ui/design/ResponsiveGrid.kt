package com.re.music.ui.design

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.isUnspecified

/**
 * 响应式栅格（lab28），公式照 Melox `component/library/ResponsiveGrid.kt`：
 * `columns = ((可用宽 − 外边距) + 间距) / (最小单元宽 + 间距)`，再夹到 [min, max]，
 * 卡片宽 = (可用宽 − 外边距 − 间距×（列−1）) / 列。
 *
 * Melox 首页用「最小 160dp、最少 2 列、竖屏最多 3 列」，所以 411dp 宽的机器上会排 **2 列大字卡**；
 * 本项目此前是写死 112dp 宽（411dp 上能排 3 张半），两者观感差别明显，这里按 Melox 走。
 */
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

