package com.re.music.ui.design

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp

/**
 * 表面材质：边缘高光 + 底部暗晕（全部纯绘制）。
 *
 * 这两样是 Melox 里「一眼就很润」的关键，但它的实现路数全在着色器上：
 * `MiniPlayerSurface` 走 `drawBackdrop` + `lens()` 折射 + `GlassEdgeStrokes` 描边 +
 * `dropShadow`（离屏层）。这台机器上凡是现建 shader / 离屏层的都崩过，所以这里只取**观感**：
 *
 *  - [meloxEdgeStroke]：一圈 1dp 描边，竖向渐变——上缘最亮、两侧次之、下缘转暗。
 *    这就是玻璃边缘那圈「亮线」，比单色描边更像一块实体。
 *  - [meloxFloatShadow]：表面内部自下而上的极淡暗晕（等效 10dp 投影的下沉感）。
 *    外层阴影在 Compose 里必然要离屏/模糊，这里退一步画在内部，不会被父级裁掉，
 *    也完全不碰 RenderEffect。
 */

/** 玻璃边缘高光：上亮下暗的一圈描边。 */
fun Modifier.meloxEdgeStroke(
    shape: Shape,
    isDark: Boolean,
    alpha: Float = 1f,
    width: Dp = 1.dp,
): Modifier = this.drawBehind {
    val a = alpha.coerceIn(0f, 1f)
    if (a <= 0f) return@drawBehind
    val brush = Brush.verticalGradient(
        0f to Color.White.copy(alpha = (if (isDark) 0.22f else 0.62f) * a),
        0.45f to Color.White.copy(alpha = (if (isDark) 0.12f else 0.30f) * a),
        1f to Color.Black.copy(alpha = (if (isDark) 0.10f else 0.05f) * a),
    )
    drawOutline(
        outline = shape.createOutline(size, LayoutDirection.Ltr, this),
        brush = brush,
        style = Stroke(width.toPx()),
    )
}

/** 浮动表面的下沉感：表面内部自下而上的暗晕。 */
fun Modifier.meloxFloatShadow(
    isDark: Boolean,
    alpha: Float = 1f,
): Modifier = this.drawBehind {
    val a = alpha.coerceIn(0f, 1f)
    if (a <= 0f) return@drawBehind
    val peak = (if (isDark) 0.20f else 0.10f) * a
    drawRect(
        brush = Brush.verticalGradient(
            0f to Color.Transparent,
            0.55f to Color.Transparent,
            1f to Color.Black.copy(alpha = peak),
            startY = 0f,
            endY = size.height,
        ),
    )
}

/** 圆角形状入口（语义上更贴「材质」）。 */
fun meloxShape(radius: Dp) = RoundedCornerShape(radius)
