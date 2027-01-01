package com.re.music.ui.design

/**
 * 长按拖拽排序的边缘自动滚动速度计算（纯逻辑，单位 px/秒）。
 *
 * 返回值正数表示列表向下滚动（露出后面的项），负数表示向上滚动（露出前面的项），0 表示不滚动。
 * 手指越靠近视口上/下边缘速度越快（线性变速，热区内缘刚好为 0，避免一进热区就猛冲），
 * 手指移出视口边界外时保持最大速度继续滚动。
 *
 * 两热区在矮列表里发生重叠时，按视口中点分上下半区归属，保证任一时刻只朝一个方向滚。
 */
fun computeDragEdgeScrollVelocity(
    pointerYInViewport: Float,
    viewportStartPx: Float,
    viewportEndPx: Float,
    edgeZonePx: Float,
    maxSpeedPxPerSec: Float,
): Float {
    if (edgeZonePx <= 0f || maxSpeedPxPerSec <= 0f || viewportEndPx <= viewportStartPx) return 0f
    if (pointerYInViewport.isNaN() || pointerYInViewport.isInfinite()) return 0f

    val topEnd = viewportStartPx + edgeZonePx
    val bottomStart = viewportEndPx - edgeZonePx

    if (topEnd <= bottomStart) {
        return when {
            pointerYInViewport <= viewportStartPx -> -maxSpeedPxPerSec
            pointerYInViewport >= viewportEndPx -> maxSpeedPxPerSec
            pointerYInViewport < topEnd ->
                -maxSpeedPxPerSec * ((topEnd - pointerYInViewport) / edgeZonePx).coerceIn(0f, 1f)
            pointerYInViewport > bottomStart ->
                maxSpeedPxPerSec * ((pointerYInViewport - bottomStart) / edgeZonePx).coerceIn(0f, 1f)
            else -> 0f
        }
    }

    // 重叠热区兜底：按视口中点划分上下半区
    val mid = (viewportStartPx + viewportEndPx) / 2f
    return when {
        pointerYInViewport < mid && pointerYInViewport < topEnd ->
            -maxSpeedPxPerSec * ((topEnd - pointerYInViewport) / edgeZonePx).coerceIn(0f, 1f)
        pointerYInViewport >= mid && pointerYInViewport > bottomStart ->
            maxSpeedPxPerSec * ((pointerYInViewport - bottomStart) / edgeZonePx).coerceIn(0f, 1f)
        else -> 0f
    }
}

/**
 * 按真实帧间隔把 px/秒 速度换算成本帧位移（px），让 60Hz 与 120Hz 高刷屏在相同时间内滚过的距离一致。
 * 单帧间隔异常（<=0）返回 0；长卡顿帧最多按 64ms 计，防止恢复帧瞬间跳一大段。
 */
fun dragEdgeFrameDelta(velocityPxPerSec: Float, frameIntervalNanos: Long): Float {
    if (velocityPxPerSec == 0f || velocityPxPerSec.isNaN() || velocityPxPerSec.isInfinite()) return 0f
    if (frameIntervalNanos <= 0L) return 0L.toFloat()
    val clampedNs = frameIntervalNanos.coerceAtMost(64_000_000L)
    return (velocityPxPerSec * (clampedNs.toFloat() / 1_000_000_000f))
}
