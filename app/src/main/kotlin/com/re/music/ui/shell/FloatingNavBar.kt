package com.re.music.ui.shell

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.re.music.ui.design.GlassMotion
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import top.yukonga.miuix.kmp.theme.MiuixTheme
import kotlin.math.roundToInt

/**
 * 悬浮底栏（二级页用）：浮在内容之上的一条圆角胶囊，图标 + 文字，选中项带液态指示块。
 *
 * 和主页 [GlassNavBar] 的区别：
 * - 主页那条是**布局内**的（pager 内容下面一行，不覆盖内容），靠全屏采样层做真玻璃；
 * - 这条是**悬浮覆盖**的（`align(BottomCenter)`，内容从它后面滚过），不建采样层 ——
 *   二级页里再挂一层 backdrop 会和 [ImmersiveSubPage] 自己的采样层打架，
 *   所以这里用 `surface` + 细描边 + 阴影做出「浮起来」的层次，观感一致但不吃 GPU。
 *
 * 指示块只做横向位移（宽度固定为一格），比主页那条省一层宽度动画；
 * 弹簧仍走 [GlassMotion.navIndicator]，手感和主页切换 tab 一致。
 */
@Composable
fun FloatingNavBar(
    items: List<NavItem>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (items.isEmpty()) return
    val colors = MiuixTheme.colorScheme
    val density = LocalDensity.current
    val index = selectedIndex.coerceIn(0, items.lastIndex)
    val shape = RoundedCornerShape(29.dp)

    BoxWithConstraints(
        modifier
            .fillMaxWidth()
            .height(58.dp)
            .shadow(elevation = 18.dp, shape = shape, clip = false)
            .clip(shape)
            .background(colors.surface)
            .border(0.6.dp, colors.onBackground.copy(alpha = 0.07f), shape),
    ) {
        val slotPx = with(density) { maxWidth.toPx() } / items.size
        val insetPx = with(density) { 6.dp.toPx() }
        val pillWidth = (slotPx - insetPx * 2).coerceAtLeast(0f)
        val slide = remember { Animatable(index * slotPx) }
        LaunchedEffect(index, slotPx) {
            slide.animateTo(index * slotPx, GlassMotion.navIndicator())
        }

        Box(
            Modifier
                .offset { IntOffset((slide.value + insetPx).roundToInt(), 0) }
                .width(with(density) { pillWidth.toDp() })
                .fillMaxHeight()
                .padding(vertical = 7.dp)
                .clip(RoundedCornerShape(22.dp))
                .background(colors.primary.copy(alpha = 0.13f)),
        )

        Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
            items.forEachIndexed { i, item ->
                val active = i == index
                Row(
                    Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clickable { if (!active) onSelect(i) },
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        painter = rememberSymbolPainter(item.icon),
                        contentDescription = item.label,
                        modifier = Modifier.size(19.dp),
                        tint = if (active) colors.primary else colors.onBackgroundVariant,
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = item.label,
                        fontSize = 11.5.sp,
                        fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                        color = if (active) colors.primary else colors.onBackgroundVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}
