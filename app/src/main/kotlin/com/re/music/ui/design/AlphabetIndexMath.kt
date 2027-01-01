package com.re.music.ui.design

import kotlin.math.floor

/**
 * 字母索引条的纯几何计算（v1.0.173 从 [AlphabetSideBar] 抽出，方便本地 JVM 单测）。
 *
 * 之前的问题：每格高度直接用小数 `cellPitch` 排布，在非整数屏幕密度下（如 density=2.75 时 15dp=41.25px）
 * 每格被布局系统四舍五入成 41px，27 格累计会产生数像素偏差，导致底部字母跳段偏半格到一格。
 * 现在先把单格高度定为**整数像素** [cellPitchPx]，每格与触摸映射共用同一个像素节距，彻底消除累计舍入误差。
 */
object AlphabetIndexMath {

    /**
     * 计算整数像素节距（自适应拉伸 / 压缩 / 封顶）：
     * - 空间比首选格高 [preferredCellPx] 更宽裕时，自动拉伸铺满可用高度（v2.0.0 自适应）；
     * - 超过封顶 [maxCellPx]（默认与首选格高一致，即不拉伸）时封顶居中，避免平板拉散；
     * - 空间不足 [preferredCellPx] 时按「可用高度 ÷ 分组数」等比压缩，向下取整保证总高绝不溢出。
     */
    fun cellPitchPx(
        preferredCellPx: Float,
        availableHeightPx: Float,
        count: Int,
        maxCellPx: Float = preferredCellPx,
    ): Int {
        if (count <= 0 || !availableHeightPx.isFinite() || availableHeightPx <= 0f) return 1
        val fitPx = availableHeightPx / count
        val capPx = if (maxCellPx.isFinite() && maxCellPx > preferredCellPx) maxCellPx else preferredCellPx
        val target = minOf(fitPx, capPx)
        // 向下取整：保证 cellPx * count <= availableHeightPx 恒成立，绝不因向上舍入溢出容器
        return floor(target).toInt().coerceAtLeast(1)
    }

    /**
     * 触摸坐标 [yPx]（相对字母列自身左上角）转分组下标，越界自动钳位到首格/末格。
     */
    fun indexAt(yPx: Float, cellPx: Int, count: Int): Int {
        if (count <= 0 || cellPx <= 0) return 0
        val safeCell = cellPx.coerceAtLeast(1)
        return (yPx / safeCell).toInt().coerceIn(0, count - 1)
    }
}
