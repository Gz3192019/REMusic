package com.re.music.ui.design

import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput

/**
 * 播放页 chrome（顶栏 / 页指示 / 底栏）的自动淡出。
 *
 * 数值照 Melox `ui/screen/playback/PlayerChromeVisibility.kt`：
 * 淡入 300ms 用 `1 - LinearOutSlowIn(1 - f)`（起手快、收尾慢），淡出 200ms 用标准 LinearOutSlowIn。
 * 那边同样「淡出期间立刻断开输入」，所以这里隐藏态下会把顶栏/底栏的按下事件在 Initial 阶段吃掉，
 * 并顺带把 chrome 唤醒 —— 手指落在隐形的按钮上不会误触，而是先把它叫回来。
 */
private val PlayerChromeFadeInEasing = Easing { fraction ->
    1f - LinearOutSlowInEasing.transform(1f - fraction)
}

@Composable
fun rememberPlayerChromeAlpha(
    visible: Boolean,
    fadeInMillis: Int = 300,
    fadeOutMillis: Int = 200,
): State<Float> = animateFloatAsState(
    targetValue = if (visible) 1f else 0f,
    animationSpec = tween(
        durationMillis = if (visible) fadeInMillis else fadeOutMillis,
        easing = if (visible) PlayerChromeFadeInEasing else LinearOutSlowInEasing,
    ),
    label = "playerChromeAlpha",
)

/**
 * 给一段 chrome 上透明度；`interactive = false` 时吃完按下事件（不触发隐形按钮），
 * 并把第一下按下交给 [onWake] 去重新显示。
 */
fun Modifier.playerChrome(
    alpha: Float,
    interactive: Boolean,
    onWake: () -> Unit,
): Modifier = graphicsLayer { this.alpha = alpha }.then(
    if (interactive) {
        Modifier
    } else {
        Modifier.pointerInput(onWake) {
            awaitPointerEventScope {
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    if (event.type == PointerEventType.Press) onWake()
                    event.changes.forEach { it.consume() }
                }
            }
        }
    },
)
