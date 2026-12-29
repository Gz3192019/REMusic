package com.re.music.ui.shell

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

/** 纯 JVM 矩形，避免几何函数在本地单测里加载 Compose/Android 类。 */
internal data class MorphRect(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
) {
    val width: Float get() = right - left
    val height: Float get() = bottom - top
}

private fun Rect.toMorphRect(): MorphRect = MorphRect(left, top, right, bottom)

/**
 * 迷你播放器封面 → 播放页大封面的共享封面 Morph 状态（借鉴 Halcyon PlayerMorph 思路，独立实现）。
 *
 * - 只画共享封面位图本身，不把 mini 胶囊里的标题/按钮截进去；
 * - 进度复用播放页 sheet 展开/跟手/收起的进度（0=迷你封面槽位，1=播放页封面槽位）；
 * - 只在飞行中段接管绘制，两端由原本的 mini 封面 / 播放页共享封面无缝接手。
 */
internal class PlayerCoverMorphState {
    /** 窗口 root 坐标系下的迷你封面外框（50dp 圆封面外接正方形）。 */
    var miniRect by mutableStateOf<Rect?>(null)

    /** 窗口 root 坐标系下的整条迷你胶囊外框，播放页收起/展开时容器从它长出来 / 缩回去。 */
    var miniBarRect by mutableStateOf<Rect?>(null)

    /** 相对播放页根节点的封面槽位静止矩形（页面根与覆盖层在展开完成时同原点、同尺寸）。 */
    var targetRestRect by mutableStateOf<Rect?>(null)

    /** 目标圆角（dp）；圆形封面配合 [targetCircle] 使用。 */
    var targetCornerDp by mutableFloatStateOf(18f)
    var targetCircle by mutableStateOf(false)
    var targetCrop by mutableStateOf(true)
    var art by mutableStateOf<ImageBitmap?>(null)

    /** 读取实时 sheet 进度的 lambda（在绘制/layer 阶段读取，不触发重组）。 */
    var progress: () -> Float = { 1f }

    fun inFlight(): Boolean {
        val mini = miniRect?.toMorphRect()
        val target = targetRestRect?.toMorphRect()
        return shouldDrawPlayerCoverMorph(progress(), mini, target, art != null)
    }
}

internal val LocalPlayerCoverMorph = staticCompositionLocalOf<PlayerCoverMorphState?> { null }

/** 过渡两端留微小交接余量，避免首帧/末帧与静态封面同时出现或同时消失。 */
private const val MORPH_FLIGHT_MIN_P = 0.002f
private const val MORPH_FLIGHT_MAX_P = 0.998f

internal fun shouldDrawPlayerCoverMorph(
    progress: Float,
    mini: MorphRect?,
    target: MorphRect?,
    hasArt: Boolean,
): Boolean {
    if (!hasArt || mini == null || target == null) return false
    if (mini.width <= 0f || mini.height <= 0f || target.width <= 1f || target.height <= 1f) return false
    return progress > MORPH_FLIGHT_MIN_P && progress < MORPH_FLIGHT_MAX_P
}

private fun morphSmooth(t: Float): Float {
    val x = t.coerceIn(0f, 1f)
    return x * x * (3f - 2f * x)
}

private fun morphLerp(a: Float, b: Float, t: Float): Float = a + (b - a) * t

/**
 * 液态封面轨迹：纵向先启动上升（平滑到 tY），横向尺寸与位置稍微滞后追赶（tX 延迟 6% 起步），
 * 形成「卡片先往上提、宽度随后展开贴合」的液态手感，不做过冲弹跳。
 */
internal fun playerCoverMorphFrame(start: MorphRect, end: MorphRect, progress: Float): MorphRect {
    val p = progress.coerceIn(0f, 1f)
    val tY = morphSmooth(p)
    val tX = morphSmooth((p - 0.06f) / 0.94f)
    return MorphRect(
        left = morphLerp(start.left, end.left, tX),
        top = morphLerp(start.top, end.top, tY),
        right = morphLerp(start.right, end.right, tX),
        bottom = morphLerp(start.bottom, end.bottom, tY),
    )
}

/** 圆角从迷你圆封面的 50% 半径平滑收拢到目标圆角。 */
internal fun playerCoverMorphRadius(startHeightPx: Float, endRadiusPx: Float, progress: Float): Float {
    val startR = (startHeightPx / 2f).coerceAtLeast(0f)
    return morphLerp(startR, endRadiusPx.coerceAtLeast(0f), morphSmooth(progress))
}

/**
 * 封面裁剪采样：返回 (源图采样矩形, 实际绘制的目标矩形)。
 * crop=true 时中心裁满目标框；crop=false（ContentScale.Fit）时在框内等比居中留白。
 */
internal fun playerCoverMorphSample(
    bmpW: Int,
    bmpH: Int,
    dst: MorphRect,
    crop: Boolean,
): Pair<MorphRect, MorphRect> {
    if (bmpW <= 0 || bmpH <= 0 || dst.width <= 0f || dst.height <= 0f) {
        return MorphRect(0f, 0f, bmpW.coerceAtLeast(0).toFloat(), bmpH.coerceAtLeast(0).toFloat()) to dst
    }
    if (crop) {
        val scale = maxOf(dst.width / bmpW, dst.height / bmpH)
        val srcW = dst.width / scale
        val srcH = dst.height / scale
        val srcLeft = (bmpW - srcW) / 2f
        val srcTop = (bmpH - srcH) / 2f
        return MorphRect(srcLeft, srcTop, srcLeft + srcW, srcTop + srcH) to dst
    }
    val scale = minOf(dst.width / bmpW, dst.height / bmpH)
    val drawW = bmpW * scale
    val drawH = bmpH * scale
    val drawLeft = dst.left + (dst.width - drawW) / 2f
    val drawTop = dst.top + (dst.height - drawH) / 2f
    return MorphRect(0f, 0f, bmpW.toFloat(), bmpH.toFloat()) to
        MorphRect(drawLeft, drawTop, drawLeft + drawW, drawTop + drawH)
}

/**
 * 共享封面飞行覆盖层：放在 AppShell 根容器 Box 内、`pushLayers` 之后，
 * 与播放页根节点同为 fillMaxSize、同一起点，不继承 sheet 的 translationY，因此封面能脱离上升面板独立飞行。
 */
@Composable
internal fun PlayerCoverMorphOverlay(
    state: PlayerCoverMorphState,
    modifier: Modifier = Modifier,
) {
    var overlayOriginInRoot by remember { mutableStateOf(Offset.Zero) }
    Canvas(
        modifier = modifier
            .fillMaxSize()
            .onGloballyPositioned { overlayOriginInRoot = it.positionInRoot() },
    ) {
        val p = state.progress().coerceIn(0f, 1f)
        val miniCompose = state.miniRect
        val targetCompose = state.targetRestRect
        val art = state.art
        if (miniCompose == null || targetCompose == null || art == null) return@Canvas
        val miniLocal = MorphRect(
            miniCompose.left - overlayOriginInRoot.x,
            miniCompose.top - overlayOriginInRoot.y,
            miniCompose.right - overlayOriginInRoot.x,
            miniCompose.bottom - overlayOriginInRoot.y,
        )
        val target = targetCompose.toMorphRect()
        if (!shouldDrawPlayerCoverMorph(p, miniLocal, target, hasArt = true)) return@Canvas

        val frame = playerCoverMorphFrame(miniLocal, target, p)
        val endRadius = if (state.targetCircle) target.height / 2f else state.targetCornerDp.dp.toPx()
        val radius = playerCoverMorphRadius(miniLocal.height, endRadius, p)
        val clip = Path().apply {
            addRoundRect(RoundRect(Rect(frame.left, frame.top, frame.right, frame.bottom), CornerRadius(radius)))
        }

        val (src, drawDst) = playerCoverMorphSample(art.width, art.height, frame, state.targetCrop)
        clipPath(clip) {
            drawImage(
                image = art,
                srcOffset = IntOffset(src.left.roundToInt(), src.top.roundToInt()),
                srcSize = IntSize(src.width.roundToInt().coerceAtLeast(1), src.height.roundToInt().coerceAtLeast(1)),
                dstOffset = IntOffset(drawDst.left.roundToInt(), drawDst.top.roundToInt()),
                dstSize = IntSize(drawDst.width.roundToInt().coerceAtLeast(1), drawDst.height.roundToInt().coerceAtLeast(1)),
                filterQuality = FilterQuality.Medium,
            )
        }
    }
}
