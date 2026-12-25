package com.re.music.ui

/**
 * push 导航栈纯状态归约模型（不依赖 Android / Compose，供 JVM 单测直测）。
 * 专门处理「关闭动画还没播完又重新打开页面」这一类打断竞态，保证栈不会重复压入正在滑出的旧页。
 */
internal object PushStackMath {

    internal data class StackSnapshot(
        val current: PushRoute?,
        val backStack: List<PushRoute>,
        val under: PushRoute?,
        val visible: Boolean,
        val snapToTop: Boolean,
    )

    /**
     * 退场途中（`pushVisible == false` 且 `current != null`）调用 openPush：
     * - [current] 是正在滑出、尚未被 `LaunchedEffect` 清空移除的旧顶层；
     * - [under] 是 closePush 已经从栈顶弹出、准备在滑出后提升回顶层的「返回目标页」。
     *
     * 归约规则：
     * 1. 新打开的目标恰好是 [under]（用户原路折返）：直接把 under 恢复为当前顶层，backStack 原样保持，不再压栈。
     * 2. 打开的是别的页面：把 under 放回 backStack 末尾（恢复 closePush 弹出的那一层，作为新页返回时的落点），
     *    旧顶层 [current] 直接丢弃、不压栈，并置 snapToTop=true 立即归位显示新页，避免与滑出动画叠帧。
     */
    fun resolveOpenDuringClose(
        route: PushRoute,
        current: PushRoute,
        backStack: List<PushRoute>,
        under: PushRoute?,
    ): StackSnapshot {
        if (under != null && under == route) {
            return StackSnapshot(
                current = under,
                backStack = backStack,
                under = null,
                visible = true,
                snapToTop = true,
            )
        }
        val nextStack = if (under != null) backStack + under else backStack
        return StackSnapshot(
            current = route,
            backStack = nextStack,
            under = null,
            visible = true,
            snapToTop = true,
        )
    }
}
