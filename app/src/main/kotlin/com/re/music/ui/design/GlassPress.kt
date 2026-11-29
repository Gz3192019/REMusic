package com.re.music.ui.design

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.node.LayoutModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.requireDensity
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntOffset
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.min

/**
 * 玻璃表面的按压反馈：按下去整块缩进，松手弹回，不铺 ripple。
 *
 * 逻辑照 Melox 的 `GlassPress.kt`（Apache-2.0），只是把规格换成我们自己的 [GlassMotion]。
 * 缩进量按「短边扣 10dp」算，所以 40dp 的圆钮缩到 0.9，160dp 的胶囊只缩一点点——
 * 视觉上都是"陷下去一点"，而不是大块位移。
 *
 * 和 `clickable` 的配合：`clickable(interactionSource = src, indication = null)` 负责手势与无障碍，
 * 本修饰符只订阅同一个 `interactionSource` 做缩放；两个都挂在同一个 Box 上即可。
 */
@Composable
fun Modifier.glassPress(
    interactionSource: InteractionSource,
    enabled: Boolean = true,
): Modifier = if (!enabled) this else this then GlassPressElement(interactionSource)

private class GlassPressElement(
    val interactionSource: InteractionSource,
) : ModifierNodeElement<GlassPressNode>() {
    override fun create(): GlassPressNode = GlassPressNode(interactionSource)

    override fun update(node: GlassPressNode) {
        node.update(interactionSource)
    }

    override fun InspectorInfo.inspectableProperties() {
        name = "glassPress"
        properties["interactionSource"] = interactionSource
    }

    override fun equals(other: Any?): Boolean =
        other is GlassPressElement && other.interactionSource == interactionSource

    override fun hashCode(): Int = interactionSource.hashCode()
}

private class GlassPressNode(
    private var interactionSource: InteractionSource,
) : Modifier.Node(), LayoutModifierNode {

    private val scaleAnim = Animatable(1f)
    private var shorterSidePx: Float = 0f
    private var isPressed: Boolean = false
    private var collectJob: Job? = null
    private var animJob: Job? = null

    override fun onAttach() {
        startCollecting()
    }

    override fun onDetach() {
        collectJob?.cancel()
        collectJob = null
        animJob?.cancel()
        animJob = null
        isPressed = false
    }

    fun update(newSource: InteractionSource) {
        if (newSource === interactionSource) return
        interactionSource = newSource
        if (!isAttached) return
        if (isPressed) {
            isPressed = false
            animatePress(false)
        }
        startCollecting()
    }

    private fun startCollecting() {
        collectJob?.cancel()
        collectJob = coroutineScope.launch {
            val presses = mutableListOf<PressInteraction.Press>()
            interactionSource.interactions.collect { interaction ->
                when (interaction) {
                    is PressInteraction.Press -> presses.add(interaction)
                    is PressInteraction.Release -> presses.remove(interaction.press)
                    is PressInteraction.Cancel -> presses.remove(interaction.press)
                }
                val pressed = presses.isNotEmpty()
                if (pressed != isPressed) {
                    isPressed = pressed
                    animatePress(pressed)
                }
            }
        }
    }

    private fun animatePress(pressed: Boolean) {
        animJob?.cancel()
        animJob = coroutineScope.launch {
            val target = if (pressed) {
                GlassMotion.pressScale(shorterSidePx, requireDensity().density)
            } else {
                1f
            }
            scaleAnim.animateTo(target, if (pressed) GlassMotion.pressDown() else GlassMotion.pressUp())
        }
    }

    override fun MeasureScope.measure(
        measurable: Measurable,
        constraints: Constraints,
    ): MeasureResult {
        val placeable = measurable.measure(constraints)
        val newShorter = min(placeable.width, placeable.height).toFloat()
        val changed = newShorter != shorterSidePx
        shorterSidePx = newShorter
        if (isAttached && isPressed && changed) animatePress(true)
        return layout(placeable.width, placeable.height) {
            placeable.placeWithLayer(IntOffset.Zero) {
                val s = scaleAnim.value
                scaleX = s
                scaleY = s
            }
        }
    }
}

