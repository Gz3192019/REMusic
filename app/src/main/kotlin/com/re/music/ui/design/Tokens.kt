package com.re.music.ui.design

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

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

    /** 设置/曲库卡片距屏幕左右边距（照 Megurine SettingsPage：12dp）。 */
    val cardH: Dp = 12.dp

    /** 分组卡片之间的间距（照 Megurine SettingsSection：12dp）。 */
    val cardGap: Dp = 12.dp
}

/** 圆角。 */
object Radii {
    val xs: Dp = 8.dp
    val sm: Dp = 12.dp
    val md: Dp = 16.dp

    /** 卡面统一大圆角（照 Megurine 设置卡与曲库卡：20dp）。 */
    val card: Dp = 20.dp
    val lg: Dp = 20.dp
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
