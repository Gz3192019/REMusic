package com.re.music.ui.shell

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.unit.dp
import kotlin.math.sqrt

/** 收起/展开壳体时的纯几何面板（屏幕坐标，无 Compose/Android 依赖，可在 JVM 单测里直接验）。 */
internal data class RevealPanel(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
    val corner: Float,
)

/**
 * 迷你播放胶囊的矩形（root 坐标）→ 全屏面板的插值。
 *
 * p=0 时面板恰好落在胶囊位置且四角为胶囊圆角；p=1 时铺满整屏、圆角收平。
 * 中间过程是「上沿向上长、下沿向下长、左右贴边」的容器展开，而不是整页从屏幕外滑上来。
 */
internal fun capsuleRevealPanel(
    anchorLeft: Float,
    anchorTop: Float,
    anchorRight: Float,
    anchorBottom: Float,
    width: Float,
    height: Float,
    progress: Float,
): RevealPanel {
    val p = progress.coerceIn(0f, 1f)
    val aLeft = anchorLeft.coerceIn(0f, width)
    val aRight = anchorRight.coerceIn(0f, width)
    val aTop = anchorTop.coerceIn(0f, height)
    val aBottom = anchorBottom.coerceIn(0f, height)
    val radius = minOf((aBottom - aTop).coerceAtLeast(0f), (aRight - aLeft).coerceAtLeast(0f)) / 2f
    return RevealPanel(
        left = aLeft + (0f - aLeft) * p,
        top = aTop + (0f - aTop) * p,
        right = aRight + (width - aRight) * p,
        bottom = aBottom + (height - aBottom) * p,
        corner = radius * (1f - p),
    )
}

/** 面板底色淡入/收尾淡出：p 接近 0 时让下面的玻璃胶囊自然露出来，不硬切。 */
internal fun capsuleRevealPanelAlpha(progress: Float): Float =
    (progress.coerceIn(0f, 1f) / 0.12f).coerceIn(0f, 1f)

/** 页面内容在面板内显影的节奏：先出底板，再淡入内容，避免圆角/缩放阶段看到变形文字。 */
internal fun capsuleRevealContentAlpha(progress: Float): Float =
    ((progress.coerceIn(0f, 1f) - 0.22f) / 0.50f).coerceIn(0f, 1f)

/** 内容轻微缩放：只在显影阶段存在，p=1 时严格回到 1。 */
internal fun capsuleRevealContentScale(progress: Float): Float {
    val p = progress.coerceIn(0f, 1f)
    return if (p >= 0.999f) 1f else 0.96f + 0.04f * p
}

/**
 * 搜索 / 设置等入口页的「圆形铺开 / 缩回」容器。
 *
 * 外壳从入口中心画一个不断变大的圆，页面内容在同一圆形裁剪内淡入；退出时内容淡出、圆缩回
 * 原入口中心。背景强制不透明，避免壁纸模式下壳子透明看不见。
 */
@Composable
internal fun CircularRevealPage(
    anchor: Rect?,
    progress: () -> Float,
    background: Color,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val bg = background.let { if (it.alpha < 0.99f) it.copy(alpha = 1f) else it }

    Box(
        modifier = modifier
            .fillMaxSize()
            .drawBehind {
                val p = progress().coerceIn(0f, 1f)
                val w = size.width
                val h = size.height
                val a = anchor ?: Rect(
                    left = w * 0.42f,
                    top = h * 0.06f,
                    right = w * 0.58f,
                    bottom = h * 0.06f + 44.dp.toPx(),
                )
                val cx = (a.left + a.right) * 0.5f
                val cy = (a.top + a.bottom) * 0.5f
                val dx = maxOf(cx, w - cx).toDouble()
                val dy = maxOf(cy, h - cy).toDouble()
                val maxR = sqrt(dx * dx + dy * dy).toFloat() + 2.dp.toPx()
                if (p >= 0.999f) {
                    drawRect(color = bg)
                } else {
                    val r = maxR * p
                    if (r > 0.5f) {
                        drawCircle(color = bg, radius = r, center = Offset(cx, cy))
                        drawCircle(
                            color = Color.Black.copy(alpha = 0.10f * (1f - p)),
                            radius = r,
                            center = Offset(cx, cy),
                            style = Stroke(0.5.dp.toPx()),
                        )
                    }
                }
            },
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    alpha = ((progress().coerceIn(0f, 1f) - 0.08f) / 0.42f).coerceIn(0f, 1f)
                }
                .drawWithContent {
                    val p = progress().coerceIn(0f, 1f)
                    if (p >= 0.999f) {
                        this@drawWithContent.drawContent()
                    } else if (p > 0.001f) {
                        val w = size.width
                        val h = size.height
                        val a = anchor ?: Rect(
                            left = w * 0.42f,
                            top = h * 0.06f,
                            right = w * 0.58f,
                            bottom = h * 0.06f + 44.dp.toPx(),
                        )
                        val cx = (a.left + a.right) * 0.5f
                        val cy = (a.top + a.bottom) * 0.5f
                        val dx = maxOf(cx, w - cx).toDouble()
                        val dy = maxOf(cy, h - cy).toDouble()
                        val maxR = sqrt(dx * dx + dy * dy).toFloat() + 2.dp.toPx()
                        val r = maxR * p
                        if (r > 0.5f) {
                            val path = Path().apply {
                                addOval(Rect(cx - r, cy - r, cx + r, cy + r))
                            }
                            clipPath(path) { this@drawWithContent.drawContent() }
                        }
                    }
                },
        ) {
            content()
        }
    }
}

/**
 * 播放胶囊 ↔ 播放页的容器展开/缩回容器。
 *
 * - 面板边界由 [capsuleRevealPanel] 从胶囊矩形长到全屏，四角由胶囊圆角收平；
 * - 面板底色负责开场淡入/收尾淡出，下面的迷你胶囊自然露出；
 * - 页面内容只在面板铺开后淡入，收起时先淡出，避免看到缩放变形的控件；
 * - 收尾/开场都严格回到全屏，不留下圆角或半透明残影。
 */
@Composable
internal fun CapsuleRevealPage(
    anchor: Rect?,
    progress: () -> Float,
    background: Color,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val bg = background.let { if (it.alpha < 0.99f) it.copy(alpha = 1f) else it }
    var originInRoot by remember { mutableStateOf(Offset.Zero) }
    Box(
        modifier = modifier
            .fillMaxSize()
            .onGloballyPositioned { originInRoot = it.positionInRoot() },
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .drawWithContent {
                    val p = progress().coerceIn(0f, 1f)
                    if (p <= 0.001f) return@drawWithContent
                    if (p >= 0.999f) {
                        this@drawWithContent.drawContent()
                        return@drawWithContent
                    }
                    val w = size.width
                    val h = size.height
                    val fallback = Rect(
                        left = 12.dp.toPx(),
                        top = h - 164.dp.toPx(),
                        right = w - 12.dp.toPx(),
                        bottom = h - 96.dp.toPx(),
                    )
                    val a = anchor?.let {
                        Rect(
                            left = it.left - originInRoot.x,
                            top = it.top - originInRoot.y,
                            right = it.right - originInRoot.x,
                            bottom = it.bottom - originInRoot.y,
                        )
                    } ?: fallback
                    val panel = capsuleRevealPanel(
                        anchorLeft = a.left,
                        anchorTop = a.top,
                        anchorRight = a.right,
                        anchorBottom = a.bottom,
                        width = w,
                        height = h,
                        progress = p,
                    )
                    val rect = Rect(panel.left, panel.top, panel.right, panel.bottom)
                    val panelAlpha = capsuleRevealPanelAlpha(p)
                    if (panelAlpha > 0.001f) {
                        drawRoundRect(
                            color = bg,
                            topLeft = Offset(panel.left, panel.top),
                            size = Size(panel.right - panel.left, panel.bottom - panel.top),
                            cornerRadius = CornerRadius(panel.corner),
                            alpha = panelAlpha,
                        )
                    }
                    if (capsuleRevealContentAlpha(p) > 0.001f) {
                        val path = Path().apply {
                            addRoundRect(RoundRect(rect, CornerRadius(panel.corner)))
                        }
                        clipPath(path) { this@drawWithContent.drawContent() }
                    }
                },
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        val p = progress().coerceIn(0f, 1f)
                        if (p >= 0.999f) {
                            alpha = 1f
                            scaleX = 1f
                            scaleY = 1f
                            translationY = 0f
                        } else {
                            alpha = capsuleRevealContentAlpha(p)
                            val s = capsuleRevealContentScale(p)
                            scaleX = s
                            scaleY = s
                            translationY = (1f - p) * size.height * 0.015f
                        }
                    },
            ) {
                content()
            }
        }
    }
}