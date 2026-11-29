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
import top.yukonga.miuix.kmp.glass.glassPanel
import top.yukonga.miuix.kmp.material.GlassDefaults
import top.yukonga.miuix.kmp.material.GlassShape
import top.yukonga.miuix.kmp.material.GlassShadows
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 玻璃材质（lab12）。
 *
 * 之前各页各写一套：播放胶囊 textureBlur、设置卡 textureBlur、二级页卡纯色。
 * Melox 那边只有一条链路——`Modifier.glassPanel(backdrop, GlassShape, GlassStyle, …)`，
 * 形状/风格/投影全部走 miuix 官方的 GlassShape / GlassDefaults.style(isDark) / GlassShadows。
 * 这里就把这条链路抽出来，全站一个入口：
 * - blur 可用：真折射（shading = true，卡片）/ 只模糊（shading = false，工具栏）；
 * - backdrop 为 null（壁纸模式 / SDK < 33）：退成 0.86 半透明 surface，不写死实色。
 */
fun glassShapeOf(radius: Dp): GlassShape = GlassShape(
    CornerSize(radius),
    CornerSize(radius),
    CornerSize(radius),
    CornerSize(radius),
)

/**
 * 全站共享的采样层。
 *
 * 玻璃要「贴到背后内容」，就必须有 AppShell 那一块 backdrop；但卡片散落在二十多个页面，
 * 逐页加参数会改到导航层。这里用一个小持有者：AppShell 算完 backdrop 就写进来，
 * 需要玻璃的地方默认读它——一处注入，全站生效；壁纸模式写 null，所有表面自动退实色。
 */
object GlassBackdropHolder {
    var current: Backdrop? by mutableStateOf(null)
}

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
    val shape = remember(cornerRadius) { glassShapeOf(cornerRadius) }
    val style = remember(dark) { GlassDefaults.style(dark) }
    val fallback = Modifier
        .clip(RoundedCornerShape(cornerRadius))
        .background(
            (fallbackColor ?: colors.surface).copy(alpha = if (dark) 0.72f else 0.86f),
        )
    return this.glassPanel(
        backdrop = backdrop,
        shape = shape,
        style = style,
        alpha = alpha,
        shadow = GlassShadows.Regular,
        shading = shading,
        fallback = fallback,
    )
}
