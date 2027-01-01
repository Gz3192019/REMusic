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
     * 计算整数像素节距：空间充足时不高于首选格高 [preferredCellPx]，分组过多时在 [availableHeightPx] 内等比压缩。
     */
    fun cellPitchPx(preferredCellPx: Float, availableHeightPx: Float, count: Int): Int {
        if (count <= 0 || availableHeightPx <= 0f) return 1
        val fitPx = availableHeightPx / count
        val target = if (fitPx < preferredCellPx) fitPx else preferredCellPx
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
