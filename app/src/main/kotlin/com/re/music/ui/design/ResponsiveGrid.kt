package com.re.music.ui.design

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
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
 * - 05 借鉴（AuraPlayer 断点口径）：手机竖屏/横屏网格 2/4 列、平板竖屏/横屏 4/6 列；
 *   列表 1/2/2/3 列；页边距平板 64dp、手机横屏 16dp（手机竖屏列表沿用原 Insets.page 不扰动现有排版）。
 */
object AdaptiveLayout {
    val ContentMaxWidth: Dp = 720.dp
    val RailWidth: Dp = 80.dp
    val MasterDetailMinWidthDp: Int = 840
    val PlayerSplitMinWidthDp: Int = 840

    const val TabletMinWidthDp: Int = 600
    /** 封面网格单元最大宽度（dp），与 Aura `homeTileWidth` 上限一致，避免宽屏拉成巨型卡。 */
    const val CoverCellMaxWidthDp: Float = 156f

    /** 内容列居中后，左右两侧需要留出的空白宽度。 */
    fun sideOffset(availableWidth: Dp): Dp =
        ((availableWidth - ContentMaxWidth) / 2).coerceAtLeast(0.dp)

    /** 平板判定：width≥600 且（height≥600 或 smallestScreenWidthDp≥600）。 */
    fun isTablet(widthDp: Int, heightDp: Int, smallestScreenWidthDp: Int = 0): Boolean =
        widthDp >= TabletMinWidthDp && (heightDp >= TabletMinWidthDp || smallestScreenWidthDp >= TabletMinWidthDp)

    fun isLandscape(widthDp: Int, heightDp: Int): Boolean = widthDp > heightDp

    /** 封面网格列数：手机竖屏 2 / 手机横屏 4 / 平板竖屏 4 / 平板横屏 6。 */
    fun gridColumns(widthDp: Int, heightDp: Int, smallestScreenWidthDp: Int = 0): Int {
        val tablet = isTablet(widthDp, heightDp, smallestScreenWidthDp)
        val landscape = isLandscape(widthDp, heightDp)
        return if (tablet) {
            if (landscape) 6 else 4
        } else {
            if (landscape) 4 else 2
        }
    }

    /** 列表列数：手机竖屏 1 / 手机横屏 2 / 平板竖屏 2 / 平板横屏 3。 */
    fun listColumns(widthDp: Int, heightDp: Int, smallestScreenWidthDp: Int = 0): Int {
        val tablet = isTablet(widthDp, heightDp, smallestScreenWidthDp)
        val landscape = isLandscape(widthDp, heightDp)
        return if (tablet) {
            if (landscape) 3 else 2
        } else {
            if (landscape) 2 else 1
        }
    }

    /** 页边距（纯 Float 便于单测）：平板 64dp，非平板 16dp。 */
    fun pageMarginValue(tablet: Boolean): Float = if (tablet) 64f else 16f

    fun pageMargin(tablet: Boolean): Dp = pageMarginValue(tablet).dp

    /**
     * 宽屏封面网格开启条件：平板或手机横屏；手机竖屏保留原横滑卡片 rail。
     */
    fun wideCoverGrid(tablet: Boolean, landscape: Boolean): Boolean = tablet || landscape

    /**
     * 给定内容容器实际宽（已受 720dp 上限约束）、列数与边距/间距，计算单格允许的最大宽度。
     * 结果不超过均匀列槽宽、也不超过 [CoverCellMaxWidthDp]，保证不溢出且不拉成巨型卡。
     */
    fun gridCellMaxWidthValue(
        containerWidthDp: Float,
        columns: Int,
        pageMarginDp: Float = 0f,
        spacingDp: Float = ResponsiveGrid.spacing.value,
        maxCellWidthDp: Float = CoverCellMaxWidthDp,
    ): Float {
        if (containerWidthDp <= 0f || columns <= 0) return 0f
        val usable = (containerWidthDp - pageMarginDp * 2f - spacingDp * (columns - 1)).coerceAtLeast(0f)
        val slot = usable / columns
        return minOf(slot, maxCellWidthDp)
    }
}

/** 宽屏断点快照：从窗口真实尺寸 + Configuration.smallestScreenWidthDp 派生。 */
data class AdaptiveLayoutInfo(
    val widthDp: Int,
    val heightDp: Int,
    val smallestScreenWidthDp: Int,
) {
    val tablet: Boolean get() = AdaptiveLayout.isTablet(widthDp, heightDp, smallestScreenWidthDp)
    val landscape: Boolean get() = AdaptiveLayout.isLandscape(widthDp, heightDp)
    val gridColumns: Int get() = AdaptiveLayout.gridColumns(widthDp, heightDp, smallestScreenWidthDp)
    val listColumns: Int get() = AdaptiveLayout.listColumns(widthDp, heightDp, smallestScreenWidthDp)
    val pageMargin: Dp get() = AdaptiveLayout.pageMargin(tablet)
    val wideCoverGrid: Boolean get() = AdaptiveLayout.wideCoverGrid(tablet, landscape)
}

@Composable
fun rememberAdaptiveLayoutInfo(): AdaptiveLayoutInfo {
    val window = rememberAdaptiveWindowSize()
    val smallest = LocalConfiguration.current.smallestScreenWidthDp
    return remember(window.widthDp, window.heightDp, smallest) {
        AdaptiveLayoutInfo(window.widthDp, window.heightDp, smallest)
    }
}

/**
 * 非滚动的分块多列布局（放进 LazyColumn 的单个 item 内使用，不嵌套滚动）。
 * - 按 [columns] 切行，末行不足列数用等权 Spacer 占位，避免最后一项被拉伸；
 * - [cellMaxWidthDp] 限制单元内容最大宽度（封面卡传 [AdaptiveLayout.CoverCellMaxWidthDp]，列表可传 null 填满列槽）；
 * - 外圈横向边距统一用 [horizontalPadding]，单元内组件请传 `horizontalPadding = 0.dp` 避免双重内缩。
 */
@Composable
fun <T> AdaptiveMultiColumn(
    items: List<T>,
    columns: Int,
    horizontalPadding: Dp,
    modifier: Modifier = Modifier,
    cellMaxWidthDp: Float? = null,
    spacing: Dp = ResponsiveGrid.spacing,
    verticalSpacing: Dp = 12.dp,
    content: @Composable (item: T) -> Unit,
) {
    val cols = columns.coerceAtLeast(1)
    if (items.isEmpty()) return
    BoxWithConstraints(modifier = modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
        val cellMaxDp = cellMaxWidthDp?.let {
            AdaptiveLayout.gridCellMaxWidthValue(
                containerWidthDp = maxWidth.value,
                columns = cols,
                pageMarginDp = horizontalPadding.value,
                spacingDp = spacing.value,
                maxCellWidthDp = it,
            ).dp
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = horizontalPadding),
            verticalArrangement = Arrangement.spacedBy(verticalSpacing),
        ) {
            items.chunked(cols).forEach { rowItems ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(spacing),
                ) {
                    rowItems.forEach { item ->
                        Box(Modifier.weight(1f), contentAlignment = Alignment.TopCenter) {
                            val cellModifier = if (cellMaxDp != null) {
                                Modifier.widthIn(max = cellMaxDp).fillMaxWidth()
                            } else {
                                Modifier.fillMaxWidth()
                            }
                            Box(modifier = cellModifier) {
                                content(item)
                            }
                        }
                    }
                    repeat(cols - rowItems.size) {
                        Spacer(Modifier.weight(1f))
                    }
                }
            }
        }
    }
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

