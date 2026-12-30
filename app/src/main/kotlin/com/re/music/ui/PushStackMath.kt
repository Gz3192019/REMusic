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

    /**
     * 播放页壳体展开基础进度（供 playerRevealProgress 与 coverMorphState 共用）：
     * - 只有播放页自身是顶层（[isTop] = true）时，才消费全局预返回手势进度缩回胶囊；
     * - 播放页作为 underRoute 被压在二级页（如音效详情）下面时，手势进度属于上层详情页，
     *   播放页必须保持自身 sheetProgress（全屏为 1），绝不跟着上层返回手势缩回胶囊露出主页。
     */
    fun playerRevealBase(
        isTop: Boolean,
        gestureProgress: Float,
        sheetDragging: Boolean,
        sheetFollow: Float,
        sheetProgress: Float,
    ): Float = when {
        isTop && gestureProgress >= 0f -> 1f - gestureProgress.coerceIn(0f, 1f)
        isTop && sheetDragging -> sheetFollow
        else -> sheetProgress
    }.coerceIn(0f, 1f)

    /** 当前是否处于「从播放页音效抽屉进入的三级详情页」现场（抽屉在底层播放页原位保持开启）。 */
    fun isDrawerDetailActive(
        fromDrawer: Boolean,
        current: PushRoute?,
        sheetOpen: Boolean,
    ): Boolean = fromDrawer && current is PushRoute.SoundDetail && sheetOpen

    internal data class DrawerDetailReturn(
        val target: PushRoute.TrackPage,
        val remainingBackStack: List<PushRoute>,
        val under: PushRoute.TrackPage,
    )

    /**
     * 「抽屉 → 音效详情」返回的栈归约（纯函数）：
     * - 仅当当前顶层是 [PushRoute.SoundDetail] 且返回栈紧邻栈顶的就是来源 [PushRoute.TrackPage] 时生效；
     * - 把来源播放页从 backStack 末尾取出放到 under（退场期间铺在详情页下方），返回落位后直接提升为顶层，
     *   不会在 backStack 里重复残留同一个 TrackPage，也不需要重开播放页或重开抽屉。
     */
    fun resolveDrawerDetailReturn(
        current: PushRoute?,
        backStack: List<PushRoute>,
    ): DrawerDetailReturn? {
        if (current !is PushRoute.SoundDetail) return null
        val target = backStack.lastOrNull() as? PushRoute.TrackPage ?: return null
        return DrawerDetailReturn(
            target = target,
            remainingBackStack = backStack.dropLast(1),
            under = target,
        )
    }
}
