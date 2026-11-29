package com.re.music.ui.design

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.VisibilityThreshold
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.Dp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * 按下去在手指位置亮起一团光斑（纯绘制版）。
 *
 * 数值照 Melox `InteractiveHighlight`（Apache-2.0，源自 Kyant0/AndroidLiquidGlass）：
 * 弹簧 `spring(0.5f, 300f, 0.001f)`、整块撒一层 `White 6%`（`BlendMode.Plus`）、
 * 光斑 `White 12%`、半径取短边 `1.2×`，松手时光斑弹回按下点再熄灭。
 *
 * 与 Melox 唯一的差别：它优先用 AGSL 做 smoothstep 衰减，这里只用 `radialGradient`
 * （0 / 0.5 / 1 三个色标）——这段降级路径本来就在它自己的 `else` 分支里，
 * 观感差别极小，但完全不碰 RuntimeShader，避开这台机器上反复闪的着色器坑。
 */
class MeloxHighlightState internal constructor(
    private val scope: CoroutineScope,
    private val spotRadius: Dp?,
) {
    private val pressSpec: SpringSpec<Float> = spring(0.5f, 300f, 0.001f)
    private val positionSpec: SpringSpec<Offset> = spring(0.5f, 300f, Offset.VisibilityThreshold)
    private val press = Animatable(0f, 0.001f)
    private val spot = Animatable(Offset.Zero, Offset.VectorConverter, Offset.VisibilityThreshold)
    private var downPoint = Offset.Zero
    private var gestureSize = Size.Zero

    /** 画高光：挂在**被按下那块的底层**，先画高光再画内容。 */
    val modifier: Modifier = Modifier.drawWithContent {
        val progress = press.value
        if (progress > 0f) {
            drawRect(Color.White.copy(alpha = 0.06f * progress), blendMode = BlendMode.Plus)
            val viewport = gestureSize.takeUnless { it == Size.Zero } ?: size
            val radius = (spotRadius?.toPx() ?: (viewport.minDimension * 1.2f)).coerceAtLeast(1f)
            val center = Offset(
                x = spot.value.x.coerceIn(0f, size.width),
                y = spot.value.y.coerceIn(0f, size.height),
            )
            val spotColor = Color.White.copy(alpha = 0.12f * progress)
            drawRect(
                brush = Brush.radialGradient(
                    colorStops = arrayOf(
                        0.0f to spotColor,
                        0.5f to spotColor,
                        1.0f to Color.Transparent,
                    ),
                    center = center,
                    radius = radius,
                ),
                blendMode = BlendMode.Plus,
            )
        }
        drawContent()
    }

    /**
     * 追踪手势但不吃事件：走 `PointerEventPass.Initial` 只观察，点击/拖动仍归子节点里的
     * `clickable` 或拖拽逻辑所有，所以不会和长按、滑动打架。
     */
    val gestureModifier: Modifier = Modifier.pointerInput(scope) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            gestureSize = Size(size.width.toFloat(), size.height.toFloat())
            downPoint = down.position
            scope.launch {
                launch { press.animateTo(1f, pressSpec) }
                launch { spot.snapTo(downPoint) }
            }
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                val pointer = event.changes.firstOrNull { it.pressed }
                if (pointer == null) break
                val position = pointer.position
                scope.launch { spot.snapTo(position) }
            }
            release()
        }
    }

    private fun release() {
        scope.launch {
            launch { press.animateTo(0f, pressSpec) }
            launch { spot.animateTo(downPoint, positionSpec) }
        }
    }
}

@Composable
fun rememberMeloxHighlight(spotRadius: Dp? = null): MeloxHighlightState {
    val scope = rememberCoroutineScope()
    return remember(spotRadius) { MeloxHighlightState(scope, spotRadius) }
}
