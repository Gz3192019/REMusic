package com.re.music.ui.shell

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import top.yukonga.miuix.kmp.blur.Backdrop

/**
 * 二级页的悬浮底栏（页内分段的替代品）。
 *
 * 材质、指示块、手势全部直接复用主页的 [GlassNavBar]，这里只做语义化入口，不另画一套：
 * - 同一层采样、同一个 `textureBlur`（25 半径 + surface 44% 染色 + 0.5dp 细描边）；
 * - 同一颗液态指示块（左右两条边各带一个按方向互换快慢的弹簧）；
 * - 同一套手势（按下落在手指那项、按住横拖跟手、抬手才提交）。
 *
 * 唯一区别是**位置**：主页那条在 pager 内容下面占一行，这条浮在内容之上（`align(BottomCenter)`），
 * 内容从它后面滚过 —— 所以必须用真玻璃，否则滚上来的卡片会从实色条的边缘硬切过去。
 *
 * @param backdrop 本页采样层，从 `LocalSubPageBackdrop` 取。
 *   不要传主页的 `GlassBackdropHolder.current`：那层录的是主页内容，模糊出来会是主页的卡片。
 *   传 null 自动退回「半透明白 + 描边」（Android 13 以下），和主页同为降级表现。
 */
@Composable
fun FloatingNavBar(
    items: List<NavItem>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    backdrop: Backdrop?,
    modifier: Modifier = Modifier,
) {
    GlassNavBar(
        items = items,
        selectedIndex = selectedIndex,
        onSelect = onSelect,
        backdrop = backdrop,
        modifier = modifier,
    )
}
