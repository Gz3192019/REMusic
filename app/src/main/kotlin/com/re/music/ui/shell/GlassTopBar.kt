package com.re.music.ui.shell

import android.graphics.RenderEffect as AndroidRenderEffect
import android.graphics.Shader
import android.os.Build
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.re.music.ui.design.Insets
import com.re.music.ui.design.TopBarMetrics
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.blur.BlendColorEntry
import top.yukonga.miuix.kmp.blur.BlurDefaults
import top.yukonga.miuix.kmp.blur.LayerBackdrop
import top.yukonga.miuix.kmp.blur.ProgressiveBlur
import top.yukonga.miuix.kmp.blur.progressiveTextureBlur
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 顶栏。
 *
 * 结构照参考项目：大标题属于顶栏（和列表分开），滑一下就往中间收。
 * 但折叠行程只走 [TopBarMetrics.titleTravel]（28dp）——
 * 参考的手感是「轻轻一滑标题就到中间」，不是要你把整个大标题滚出屏幕。
 * 列表不接 ScrollBehavior，所以内容照常自由滚动，不出现「标题先翻完、内容才走」。
 *
 * 玻璃带对齐参考 `GlassTopAppBar`：
 * - 有 shader（Android 13+）：`progressiveTextureBlur`，80dp 满强度、沿 Top 梯度
 *   （curve 0.5）衰减到下边缘 0，再叠 surface 30% 透明色；
 * - 无 shader：surface 实色 17 停靠点 smootherstep 羽化带。
 * 带高只到「状态栏 + 折叠高 + 外扩 28」，不铺满整条顶栏（铺满会出硬边色块）。
 */
@Composable
fun GlassTopBar(
    title: String,
    subtitle: String?,
    collapse: () -> Float,
    bandAlpha: () -> Float,
    backdrop: LayerBackdrop?,
    modifier: Modifier = Modifier,
    actions: @Composable RowScope.() -> Unit = {},
) {
    val colors = MiuixTheme.colorScheme
    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val barHeight = statusTop + TopBarMetrics.collapsedHeight

    val bandHeight = barHeight + TopBarMetrics.bandOverhang
    val bandColor = colors.surface
    // 全局玻璃开关 + 模糊度/透明度：关闭时走实色羽化带，开启时按全局参数缩放半径与底色覆盖
    val glassOn = com.re.music.ui.design.GlassPrefs.enabledValue
    val blurRadius = com.re.music.ui.design.GlassPrefs.radius(TopBarMetrics.progressiveBlurRadius)
    val blendAlpha = com.re.music.ui.design.GlassPrefs.alpha(0.3f)

    Box(modifier.fillMaxWidth().height(barHeight + TopBarMetrics.largeTitleArea)) {
        // 玻璃带
        Box(
            Modifier
                .fillMaxWidth()
                .height(bandHeight)
                .graphicsLayer { alpha = bandAlpha() }
                .then(
                    if (glassOn && backdrop != null) {
                        Modifier.progressiveTextureBlur(
                            backdrop = backdrop,
                            shape = RectangleShape,
                            blurRadius = blurRadius,
                            gradient = ProgressiveBlur.Top.copy(curve = 0.5f),
                            colors = BlurDefaults.blurColors(
                                blendColors = listOf(
                                    BlendColorEntry(color = bandColor.copy(alpha = blendAlpha)),
                                ),
                            ),
                        )
                    } else {
                        Modifier.drawBehind {
                            val fadeHeightPx = TopBarMetrics.bandFadeHeight.toPx()
                            val fadeStart = (size.height - fadeHeightPx).coerceAtLeast(0f)
                            val brush = Brush.verticalGradient(
                                colorStops = Array(17) { i ->
                                    val t = i / 16f
                                    val opacity = 1f - smootherstep(t)
                                    t to bandColor.copy(alpha = bandColor.alpha * opacity)
                                },
                                startY = fadeStart,
                                endY = size.height,
                            )
                            drawRect(brush = brush)
                        }
                    },
                ),
        )

        // 大标题：随 collapse 上移 + 虚化 + 淡出，行程 28dp 走完
        Column(
            Modifier
                .fillMaxWidth()
                .padding(top = barHeight)
                .padding(horizontal = Insets.page)
                .graphicsLayer {
                    val p = collapse().coerceIn(0f, 1f)
                    translationY = -TopBarMetrics.titleTravel.toPx() * p
                    alpha = 1f - p
                    val radiusPx = TopBarMetrics.largeTitleBlurRadius.toPx() * p
                    // 每次显式赋值（含 0），否则图层会留着上一次的模糊
                    renderEffect = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && radiusPx > 0.1f) {
                        AndroidRenderEffect.createBlurEffect(
                            radiusPx,
                            radiusPx,
                            Shader.TileMode.DECAL,
                        ).asComposeRenderEffect()
                    } else {
                        null
                    }
                },
        ) {
            Text(
                text = title,
                fontSize = 32.sp,
                fontWeight = FontWeight.Bold,
                color = colors.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (subtitle != null) {
                Spacer(Modifier.height(4.dp))
                Text(
                    text = subtitle,
                    fontSize = 13.sp,
                    color = colors.onBackgroundVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        // 折叠态小标题：collapse 过 85% 才弹簧进场，屏幕正中（不吃 actions 的宽度）
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(barHeight)
                .padding(top = statusTop),
        ) {
            Text(
                text = title,
                fontSize = 20.sp,
                fontWeight = FontWeight.ExtraBold,
                color = colors.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(horizontal = 64.dp)
                    .graphicsLayer {
                        val a = ((collapse() - 0.85f) / 0.15f).coerceIn(0f, 1f)
                        alpha = a
                        translationY = TopBarMetrics.smallTitleOffset.toPx() * (1f - a)
                    },
            )
            // 右侧动作：只留 10dp 内边距，图标尽量贴边
            Row(
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .padding(end = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                content = actions,
            )
        }
    }
}

/** smootherstep：两端一阶、二阶导都为 0，羽化边界看不出折点。 */
private fun smootherstep(t: Float): Float {
    val x = t.coerceIn(0f, 1f)
    return x * x * x * (x * (x * 6f - 15f) + 10f)
}
