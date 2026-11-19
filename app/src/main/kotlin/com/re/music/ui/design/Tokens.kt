package com.re.music.ui.design

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * 节奏常量，照 Flutter 版 tokens.dart 原样搬过来。
 *
 * 时长只有四档、曲线只有三条 —— 动画一多，最先崩掉的就是「每个地方都稍微不一样」。
 */
object Motion {
    const val instant = 120
    const val quick = 200
    const val normal = 320
    const val slow = 480

    /** 标准缓动：起步快、收尾稳。 */
    val standard: Easing = CubicBezierEasing(0.2f, 0.0f, 0.0f, 1.0f)

    /** 强调缓动：长距离位移用，尾巴拖得久一点。 */
    val emphasized: Easing = CubicBezierEasing(0.16f, 1.0f, 0.3f, 1.0f)

    /** 弹性缓动：只给播放键、收藏这种「需要一点撒娇」的地方用。 */
    val spring: Easing = CubicBezierEasing(0.34f, 1.4f, 0.64f, 1.0f)

    /** 减速缓动：元素进入屏幕时用。 */
    val decelerate: Easing = CubicBezierEasing(0.05f, 0.7f, 0.1f, 1.0f)
}

/** 间距，8pt 网格，只有这几档。 */
object Insets {
    val xs: Dp = 4.dp
    val sm: Dp = 8.dp
    val md: Dp = 12.dp
    val lg: Dp = 16.dp
    val xl: Dp = 20.dp
    val xxl: Dp = 28.dp

    /** 页面左右边距。 */
    val page: Dp = 20.dp
}

/** 圆角。 */
object Radii {
    val xs: Dp = 8.dp
    val sm: Dp = 12.dp
    val md: Dp = 16.dp
    val lg: Dp = 22.dp
    val xl: Dp = 28.dp
}

/**
 * 澎湃OS 顶栏数值，照 miuix `TopAppBarDefaults` / `GlassTopAppBarDefaults`：
 * 折叠高 52、标题内边距 26、动作侧 16、羽化带外扩 28、滚动 32dp 内淡入。
 */
object TopBarMetrics {
    val collapsedHeight: Dp = 52.dp
    val titlePadding: Dp = 26.dp
    val actionPadding: Dp = 16.dp

    /** 羽化带向内容方向外扩的高度。 */
    val bandOverhang: Dp = 28.dp

    /** 羽化带淡出段高度：外扩 + 12。 */
    val bandFadeHeight: Dp = 40.dp

    /** 顶部时带子完全透明，滚过这段距离才到满强度。 */
    val rampDistance: Dp = 32.dp

    /** 大标题随折叠 3 倍速淡出，小标题 20dp 位移进场。 */
    const val fadeMultiplier = 3f
    val smallTitleOffset: Dp = 20.dp

    /** 大标题区相对折叠高多出来的展开量，等于大标题所占高度。 */
    val expansion: Dp = 52.dp

    /** 大标题折叠时的模糊半径（照 GlassTopAppBarDefaults LargeTitleBlurRadius）。 */
    val largeTitleBlurRadius: Dp = 12.dp

    /** 大标题折叠行程：轻轻一滑就走完，不等内容滚满一整屏。 */
    val titleTravel: Dp = 28.dp

    /** 顶栏里为大标题 + 副标题预留的高度。 */
    val largeTitleArea: Dp = 64.dp

    /** 顶栏渐进模糊满强度半径（照 GlassTopAppBarDefaults ProgressiveBlurRadius）。 */
    val progressiveBlurRadius = 80f
}

/**
 * 澎湃OS 玻璃底栏数值，照 miuix `GlassNavigationBarDefaults`：
 * 高 54、图标 25、标签 11sp、水平 8、指示块上下缩进 3、外扩 5。
 */
object GlassBarMetrics {
    val height: Dp = 54.dp
    val iconSize: Dp = 25.dp
    const val labelSpSize = 11f
    val contentPaddingHorizontal: Dp = 8.dp
    val contentPaddingVertical: Dp = 6.dp
    val indicatorPaddingVertical: Dp = 3.dp
    val indicatorOverhang: Dp = 5.dp

    /** 按下时整项透明度。 */
    const val pressedAlpha = 0.6f
}
