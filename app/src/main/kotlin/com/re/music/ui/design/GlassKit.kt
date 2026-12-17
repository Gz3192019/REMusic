package com.re.music.ui.design

import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.re.music.ui.isInDarkTheme
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 玻璃材质（lab12 建立，lab13 降级，lab14 改成纯绘制）。
 *
 * 三轮实测下来，卡片级「实时采样 + 模糊」这条路在小米 MTK / 澎湃OS 上反复崩，且崩在
 * draw 阶段现建 RuntimeShader / RenderEffect，应用层 try/catch 包不住：
 *  - lab11：SectionCard 用 `textureBlur`（24 半径 + 薄 blend）→ 闪退起点；
 *  - lab12：换官方 `glassPanel`（折射 shading + GlassShadows 投影）→ 闪退;
 *  - lab13：退回 `textureBlur` → 仍闪退。
 * 结论：卡片里凡是会建着色器/离屏层的特效都不能上。
 *
 * 现在改成纯绘制：半透明色 + 竖向极淡渐变 + 1dp 极细描边，零着色器、零离屏缓冲。
 * 材质观感靠「顶部略亮、底部略暗 + 描边高光」模拟，滚动时只有普通绘制开销。
 * 对外签名保留不变（backdrop / cornerRadius / shading / alpha），以后若要试官方玻璃，
 * 改这一个函数就能整体切换。
 */
object GlassBackdropHolder {
    var current: Backdrop? by mutableStateOf(null)
}

/** 保留：接回官方 GlassShape 时需要，目前纯绘制不用。 */
fun glassShapeOf(radius: Dp): RoundedCornerShape = RoundedCornerShape(radius)

@Suppress("UNUSED_PARAMETER")
@Composable
fun Modifier.meloxGlass(
    backdrop: Backdrop? = GlassBackdropHolder.current,
    cornerRadius: Dp = 24.dp,
    fallbackColor: Color? = null,
    shading: Boolean = true,
    alpha: Float = 1f,
): Modifier {
    val colors = MiuixTheme.colorScheme
    val dark = isInDarkTheme()
    val shape = remember(cornerRadius) { RoundedCornerShape(cornerRadius) }
    val base = fallbackColor ?: colors.surface
    // 全局「玻璃模式」关闭，或当前是 Miuix 原生风格：卡片直接退回实色 surface，
    // 不再叠渐变、描边与浮影（Miuix 原生风格一律平铺官方卡片材质）。
    if (!UiStylePrefs.glassActive()) {
        return this.clip(shape).background(base)
    }
    // 顶部稍亮、底部稍暗：模拟一层玻璃把上方光线带下来的感觉；透明度与全局开关联动
    val topAlpha = GlassPrefs.alpha((if (dark) 0.80f else 0.92f) * alpha)
    val bottomAlpha = GlassPrefs.alpha((if (dark) 0.66f else 0.80f) * alpha)
    return this
        .clip(shape)
        .background(
            Brush.verticalGradient(
                listOf(base.copy(alpha = topAlpha), base.copy(alpha = bottomAlpha)),
            ),
        )
        // lab17：边缘那一圈亮线 + 底部下沉暗晕，取代原来的单色 1dp 描边
        .meloxEdgeStroke(shape, dark)
        .meloxFloatShadow(dark)
}
