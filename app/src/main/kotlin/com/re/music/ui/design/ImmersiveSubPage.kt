package com.re.music.ui.design

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.re.music.ui.shell.GlassTopBar
import com.re.music.ui.shell.rememberGlassBackdrop
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.blur.LayerBackdrop
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Back
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 二级页沉浸顶栏：把主页 [GlassTopBar] 那一套（32sp 大标题 → 上滑 28dp 折叠成屏幕居中的
 * 弹簧小标题 + 渐进模糊玻璃带）带到所有二级页，左上角补一颗返回键。
 *
 * 这一层只负责「画顶栏」，不含壳、不铺底、不管滚动。需要整页壳时用 [ImmersiveSubPage]；
 * 页面背景结构特殊、需要自己控制采样层时，自己驱动 collapse / bandAlpha 后直接调它。
 *
 * @param collapse 0=展开（大标题），1=折叠（居中标题）
 * @param bandAlpha 玻璃带强度，0=全透明，1=满强度
 * @param backdrop 采样层；传 null 退回实色羽化带（壁纸模式 / 老设备）。
 *   必须传「本页自己的」采样层：借主页那一层会把主页列表糊到本页顶上，
 *   传一个包含顶栏自身的层则会自采样。所以这里不再默认兜底取全局 holder。
 */
@Composable
fun ImmersiveTopBar(
    title: String,
    onBack: () -> Unit,
    collapse: () -> Float,
    bandAlpha: () -> Float,
    modifier: Modifier = Modifier,
    backdrop: LayerBackdrop? = null,
    /** 平板宽屏：标题/返回键/操作对齐到居中内容列，背景玻璃带仍铺满整屏。 */
    contentSideInset: Dp = 0.dp,
    onBackLabel: String = "返回",
    actions: @Composable RowScope.() -> Unit = {},
) {
    val colors = MiuixTheme.colorScheme
    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()

    Box(modifier.fillMaxWidth()) {
        GlassTopBar(
            title = title,
            collapse = collapse,
            bandAlpha = bandAlpha,
            backdrop = backdrop,
            modifier = Modifier.align(Alignment.TopCenter),
            contentStartInset = contentSideInset,
            contentEndInset = contentSideInset,
            actions = actions,
        )
        IconButton(
            onClick = onBack,
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(top = statusTop + 6.dp, start = 8.dp + contentSideInset),
        ) {
            Icon(
                painter = rememberSymbolPainter(MiuixIcons.Symbol.Back),
                contentDescription = onBackLabel,
                modifier = Modifier.size(24.dp).mirrorIfRtl(),
                tint = colors.onBackground,
            )
        }
    }
}

/**
 * 二级页通用沉浸壳：在 [ImmersiveTopBar] 外面套一层不透明底 + 大标题区留白 + nestedScroll 折叠驱动。
 *
 * 为什么用 nestedScroll 而不是让每页交出 LazyListState：
 *  1. 二级页结构各异——有单 LazyColumn、双并列 LazyColumn、verticalScroll 的 Column、
 *     顶栏塞进 LazyColumn item 里的（解锁 / 音效广场）。要求它们统一交出 listState 改造面太大，
 *     且有的页根本没有单一滚动源；
 *  2. 顶栏折叠只需要「内容向上滚了多少」这一个标量，nestedScroll 在内容外层就能拿到，
 *     对页面内部零侵入。上滑 dy>0 累加、下拉 dy<0 递减，回到顶部自然归 0。
 *
 * 玻璃带 backdrop 用**本页自己的**采样层，不再借主页 pager 的那一层：
 * pager 的层里录的是主页列表，二级页盖上去以后顶栏采样到的仍是主页内容——
 * 玻璃带里会透出不属于本页的卡片和文字（错位鬼影），严重时整条带子花屏。
 * 采样层挂在内容上、顶栏画在它外面，避免顶栏把自己录进去（自采样循环）。
 * 壁纸模式 / 低版本下全局 holder 为 null，这里同样不建层，顶栏退实色羽化带。
 *
 * **内容必须全屏、顶部留白走 [LocalSubPageTopInset]**（和主页 pager 一样）：
 * 若把内容框在顶栏下方（用占位 Spacer 挤下去），列表的滚动范围就被裁在顶栏下面，
 * 采样层里顶栏那块永远是底色——模糊出来只是一条纯色带，和主页「内容从标题后面滚过」
 * 完全不是一个观感。所以这里不给占位，只把留白值通过 CompositionLocal 发给各页，
 * 各页把它加到 LazyColumn 的 contentPadding.top（或 verticalScroll 的首个 Spacer）。
 */
val LocalSubPageTopInset = compositionLocalOf { 0.dp }
/** 当前 push 层是否可见（栈内常驻隐藏页为 false，用于让隐藏页的局部 BackHandler 失效）。 */
val LocalPushLayerActive = compositionLocalOf { true }

/**
 * 本页自己的采样层，供**画在采样层外面**的控件取用（悬浮底栏、顶栏）。
 *
 * 为什么需要这个：二级页的玻璃不能借主页 [GlassBackdropHolder] 那一层——那层录的是主页
 * pager 的内容，二级页盖上去以后模糊出来会透出主页的卡片和文字（错位鬼影）。
 * 本页在 [ImmersiveSubPage] 里自建一层，通过这里发下去，底栏原文具实色就能换成真玻璃。
 *
 * **只能给采样层之外的兄弟节点用**（`bottomBar` / 顶栏这类画在内容之后的控件）。
 * 在 `content` 内部取它做模糊 = 采样层正在录自己 → 自采样循环，画面会糊成一片死色。
 */
val LocalSubPageBackdrop = compositionLocalOf<LayerBackdrop?> { null }

@Composable
fun ImmersiveSubPage(
    title: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    actions: @Composable RowScope.() -> Unit = {},
    /**
     * 悬浮在内容之上的底部控件（悬浮导航 / 操作条）。
     *
     * 单独开一个槽而不是让页面自己再包一层 Box：内容必须全屏、从顶栏后面滚过，
     * 页面若在外面套 Box 就会把整页框住，采样层和 nestedScroll 都跟着失效。
     * 这里把 [bottomBar] 画在内容之后、顶栏之前，页面用 `Modifier.align(BottomCenter)` 定位即可。
     */
    bottomBar: @Composable BoxScope.() -> Unit = {},
    /**
     * 页面级全屏浮层（画在内容、顶栏和 bottomBar 之上，且在采样层外面）。
     *
     * 给需要从锚点膨胀出来的气泡弹窗用（如 miuix-glass `GlassTransformPopup` / `GlassIconDropdownMenu`），
     * 避免放进 `content` 被列表/窄 Box 裁剪或被采样层录进去自采样。锚点与弹层都以窗口坐标换算位置。
     */
    overlay: @Composable BoxScope.() -> Unit = {},
    /** 程序跳回顶部信号：非 null 值变化时清零折叠累计位移（配合外部 scrollToItem 使用），默认 null 不影响普通滚动。 */
    collapseResetSignal: Any? = null,
    content: @Composable () -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    val density = LocalDensity.current
    // 平板宽屏：二级页内容与顶栏都收进居中的 720dp 内容列，避免文字拉成一整行
    val screenWidthDp = rememberAdaptiveWindowSize().widthDp
    val contentSideOffset = AdaptiveLayout.sideOffset(screenWidthDp.dp)
    val travelPx = with(density) { TopBarMetrics.titleTravel.toPx() }
    val rampPx = with(density) { TopBarMetrics.rampDistance.toPx() }
    // 顶栏总高（状态栏 + 折叠高 + 大标题区 + 一点呼吸）：各页用它做顶部留白
    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val topInset = statusTop + TopBarMetrics.collapsedHeight + TopBarMetrics.largeTitleArea + 8.dp

    // 本页采样层：record 里先铺底色再录内容，所以层里自带背景，顶栏 / 底栏采样不会采到透明黑。
    //
    // 不再照抄主页的「壁纸模式关玻璃」策略：
    // 主页关它的原因是采样层会把整张壁纸 Bitmap 圈进同一棵子树，miuix 的 textureBlur 走
    // AGSL RuntimeShader，部分机型在 draw 阶段直接把进程带走。
    // 而二级页这一层里没有任何壁纸——整页先铺一层不透明的 colors.background 盖住下层，
    // 层里只有底色 + 本页卡片，[rememberGlassBackdrop] 也只按 Android 13 判断可用性。
    // 所以壁纸模式下二级页的顶栏 / 底栏照样能模糊，模糊的是本页自己的内容。
    // 两种界面风格的二级页顶栏 / 悬浮底栏都保持液态玻璃，因此仍建本页采样层。
    val rawBackdrop: LayerBackdrop? = rememberGlassBackdrop(colors.background)
    // 全局玻璃模式关闭：本页不挂采样层（backdrop 为 null），顶栏退回实色羽化带、底栏退回实色
    val backdrop: LayerBackdrop? = if (com.re.music.ui.design.GlassPrefs.enabledValue) rawBackdrop else null

    // 折叠进度用累加的真实滚动位移派生，跟主页「firstVisibleItemScrollOffset / travel」等价。
    // 这里必须保留未截断的累计偏移，只做下限 clamp：如果把上限也 clamp 到 rampPx，
    // 页面滚深之后超出 32dp 的距离会被丢掉，回滚时刚往下拉一点标题就误判回到顶部并展开。
    val scrollPx = remember { mutableFloatStateOf(0f) }
    val collapseValue = remember { mutableFloatStateOf(0f) }
    val bandValue = remember { mutableFloatStateOf(0f) }
    LaunchedEffect(collapseResetSignal) {
        if (collapseResetSignal != null) {
            scrollPx.floatValue = 0f
            collapseValue.floatValue = 0f
            bandValue.floatValue = 0f
        }
    }
    val connection = remember(travelPx, rampPx) {
        object : NestedScrollConnection {
            // 只累计子内容真正消费掉的滚动量：页面内容不足一屏、根本滚不动时
            // consumed.y 恒为 0，顶栏就保持大标题展开态，不会出现「页面没动、标题却居中折叠」。
            override fun onPostScroll(
                consumed: Offset,
                available: Offset,
                source: NestedScrollSource,
            ): Offset {
                if (consumed.y != 0f) {
                    val next = accumulateTopBarScroll(scrollPx.value, consumed.y)
                    scrollPx.value = next
                    collapseValue.value = (next / travelPx).coerceIn(0f, 1f)
                    bandValue.value = (next / rampPx).coerceIn(0f, 1f)
                }
                return Offset.Zero
            }
        }
    }

    // 二级页 push 时整屏不透明，盖住下层；大标题区也用这层底色，和主页一致。
    //
    // 末尾的 pointerInput 是「挡点击穿透」用的：二级页和非交互区（大标题、顶部留白、
    // 卡片之间的空隙）本身没有 pointerInput 节点，Compose 命中测试会继续往下找，
    // 一路命中到 push 栈里**下一层页面**的控件上——表现就是点源中心的标题/灰色副标题，
    // 却弹出了设置页的「播放倍速」。这里挂一个只观察 Final pass、从不消费事件的节点：
    // 命中测试把本页认作目标后就不会再去找下层兄弟，而子节点的滚动/点击完全不受影响
    // （Final 是子节点处理完之后才到的，且我们不 consume）。
    Box(
        modifier
            .fillMaxSize()
            .background(colors.background)
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        awaitPointerEvent(PointerEventPass.Final)
                    }
                }
            },
    ) {
        // 采样层发给「画在内容之外」的控件：底栏拿它做真玻璃（和主页 GlassNavBar 同款材质）。
        CompositionLocalProvider(LocalSubPageBackdrop provides backdrop) {
            // 内容全屏（不留占位），顶部留白交给各页的 contentPadding：
            // 这样列表才滚得进顶栏后面，采样层里才有内容可模糊。
            // 外面这层 Column 是给「顶部有固定 header（提示文字 / 筛选条）+ 列表」的页兜底：
            // 它们直接铺多个子项也不会在 Box 里叠成一团，列表仍能 fillMaxSize 吃掉剩余高度。
            Column(
                Modifier
                    .fillMaxSize()
                    // 采样层只圈内容；顶栏 / 底栏在它外面画，才不会把自己录进去。
                    .then(backdrop?.let { Modifier.layerBackdrop(it) } ?: Modifier)
                    .nestedScroll(connection),
            ) {
                CompositionLocalProvider(LocalSubPageTopInset provides topInset) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                        Column(
                            Modifier
                                .fillMaxHeight()
                                .widthIn(max = AdaptiveLayout.ContentMaxWidth)
                                .fillMaxWidth(),
                        ) {
                            content()
                        }
                    }
                }
            }

            ImmersiveTopBar(
                title = title,
                onBack = onBack,
                collapse = { collapseValue.value },
                bandAlpha = { bandValue.value },
                modifier = Modifier.align(Alignment.TopCenter),
                backdrop = backdrop,
                contentSideInset = contentSideOffset,
                actions = actions,
            )

            // 悬浮底栏最后画：盖在内容之上，但不参与 Column 布局，内容仍能滚到屏幕最底
            bottomBar()

            // 全屏气泡弹窗层：覆盖整页（含顶栏/底栏），在采样层之外不会自采样
            overlay()
        }
    }
}

/**
 * 二级页顶栏折叠用的累计滚动偏移：保留真实滚动深度，仅限制不能小于顶部（0）。
 * 不能在上限截断到 rampPx，否则从页面深处回滚时刚下拉一点就会提前展开标题。
 */
internal fun accumulateTopBarScroll(current: Float, consumedY: Float): Float =
    (current - consumedY).coerceAtLeast(0f)
