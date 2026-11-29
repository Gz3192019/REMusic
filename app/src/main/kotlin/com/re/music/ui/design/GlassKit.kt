package com.re.music.ui.design

import androidx.compose.foundation.background
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.re.music.ui.isInDarkTheme
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.blur.BlendColorEntry
import top.yukonga.miuix.kmp.blur.BlurColors
import top.yukonga.miuix.kmp.blur.textureBlur
import top.yukonga.miuix.kmp.material.GlassShape
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 玻璃材质（lab12 建立、lab13 降级回稳定实现）。
 *
 * lab12 直接调了官方 `Modifier.glassPanel`（带折射 shading + GlassShadows 投影），
 * 在小米 MTK / 澎湃OS 上一点就闪退——和 v0.15.81 那次 RC02 着色器崩是同一类问题：
 * 折射与投影都会在 draw 阶段现建 RuntimeShader，应用层 try/catch 包不住。
 *
 * 现在退回已经稳定跑过两轮的 `textureBlur`（只做背景模糊 + 一层薄染色，不建折射/投影），
 * 对外 API 不变，所以卡片/二级页的调用点一个字都不用改；
 * 等哪天拿到可用的崩溃栈、确认是折射还是投影的问题，再把 shading 分支接回来。
 */
object GlassBackdropHolder {
    var current: Backdrop? by mutableStateOf(null)
}

fun glassShapeOf(radius: Dp): GlassShape = GlassShape(
    CornerSize(radius),
    CornerSize(radius),
    CornerSize(radius),
    CornerSize(radius),
)

@Composable
fun Modifier.meloxGlass(
    backdrop: Backdrop? = GlassBackdropHolder.current,
    cornerRadius: Dp = 24.dp,
    fallbackColor: Color? = null,
    /** 保留参数：接回 glassPanel 折射时用，现在是 textureBlur，不生效。 */
    shading: Boolean = true,
    alpha: Float = 1f,
): Modifier {
    val colors = MiuixTheme.colorScheme
    val dark = isInDarkTheme()
    val shape = remember(cornerRadius) { RoundedCornerShape(cornerRadius) }
    val fallback = Modifier
        .clip(shape)
        .background(
            (fallbackColor ?: colors.surface).copy(alpha = (if (dark) 0.72f else 0.86f) * alpha),
        )
    if (backdrop == null) return this.then(fallback)
    return this.then(
        Modifier.textureBlur(
            backdrop = backdrop,
            shape = shape,
            blurRadius = 24f,
            colors = BlurColors(
                blendColors = listOf(
                    BlendColorEntry(
                        color = colors.surface.copy(alpha = if (dark) 0.16f else 0.26f),
                    ),
                ),
                brightness = if (dark) -0.02f else 0.05f,
            ),
        ),
    )
}
