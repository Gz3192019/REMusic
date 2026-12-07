package com.re.music.ui.design

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.re.music.ui.shell.GlassTopBar
import top.yukonga.miuix.kmp.blur.LayerBackdrop
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Back
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 二级页沉浸顶栏：把主页 [GlassTopBar] 那一套（32sp 大标题 → 上滑 28dp 折叠成屏幕居中的
 * 弹簧小标题 + 渐进模糊玻璃带）带到所有二级页，左上角补一颗返回键。
 *
 * 这一层只负责「画顶栏」，不含壳、不铺底、不管滚动。需要整页壳时用 [ImmersiveSubPage]；
 * 页面背景结构特殊（如玻璃实验室要整页采样层）时，自己驱动 collapse / bandAlpha 后直接调它。
 *
 * @param collapse 0=展开（大标题），1=折叠（居中标题）
 * @param bandAlpha 玻璃带强度，0=全透明，1=满强度
 * @param backdrop 采样层；传 null 退回实色羽化带（壁纸模式 / 老设备）
 */
@Composable
fun ImmersiveTopBar(
    title: String,
    subtitle: String?,
    onBack: () -> Unit,
    collapse: () -> Float,
    bandAlpha: () -> Float,
    modifier: Modifier = Modifier,
    backdrop: LayerBackdrop? = GlassBackdropHolder.current as? LayerBackdrop,
    onBackLabel: String = "返回",
    actions: @Composable RowScope.() -> Unit = {},
) {
    val colors = MiuixTheme.colorScheme
    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()

    Box(modifier.fillMaxWidth()) {
        GlassTopBar(
            title = title,
            subtitle = subtitle,
            collapse = collapse,
            bandAlpha = bandAlpha,
            backdrop = backdrop,
            modifier = Modifier.align(Alignment.TopCenter),
            actions = actions,
        )
        IconButton(
            onClick = onBack,
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(top = statusTop + 6.dp, start = 8.dp),
        ) {
            Icon(
                painter = rememberSymbolPainter(MiuixIcons.Symbol.Back),
                contentDescription = onBackLabel,
                modifier = Modifier.size(24.dp),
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
 * 玻璃带 backdrop 取全局 [GlassBackdropHolder]（主页已在 AppShell 算好并写入）：
 * 壁纸模式下那里是 null，顶栏自动退回实色羽化带，和主页行为一致。
 */
@Composable
fun ImmersiveSubPage(
    title: String,
    subtitle: String? = null,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    actions: @Composable RowScope.() -> Unit = {},
    content: @Composable () -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    val density = LocalDensity.current
    val travelPx = with(density) { TopBarMetrics.titleTravel.toPx() }
    val rampPx = with(density) { TopBarMetrics.rampDistance.toPx() }

    // 折叠进度用累加的滚动位移派生，跟主页「firstVisibleItemScrollOffset / travel」等价；
    // 都 clamp 到 rampPx，保证 bandAlpha 能走到满强度。
    val scrollPx = remember { mutableFloatStateOf(0f) }
    val collapseValue = remember { mutableFloatStateOf(0f) }
    val bandValue = remember { mutableFloatStateOf(0f) }
    val connection = remember(travelPx, rampPx) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                val dy = -available.y
                if (dy != 0f) {
                    val next = (scrollPx.value + dy).coerceIn(0f, rampPx)
                    scrollPx.value = next
                    collapseValue.value = (next / travelPx).coerceIn(0f, 1f)
                    bandValue.value = (next / rampPx).coerceIn(0f, 1f)
                }
                return Offset.Zero // 不消费，内容照常滚动
            }
        }
    }

    // 二级页 push 时整屏不透明，盖住下层；大标题区也用这层底色，和主页一致。
    Box(modifier.fillMaxSize().background(colors.background)) {
        Column(Modifier.fillMaxSize()) {
            Spacer(
                Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .height(TopBarMetrics.collapsedHeight + TopBarMetrics.largeTitleArea + 8.dp),
            )
            Box(
                Modifier
                    .fillMaxSize()
                    .weight(1f)
                    .nestedScroll(connection),
            ) {
                content()
            }
        }

        ImmersiveTopBar(
            title = title,
            subtitle = subtitle,
            onBack = onBack,
            collapse = { collapseValue.value },
            bandAlpha = { bandValue.value },
            modifier = Modifier.align(Alignment.TopCenter),
            actions = actions,
        )
    }
}
