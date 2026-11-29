package com.re.music.ui.shell

import android.os.Build
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.re.music.ui.design.Insets
import com.re.music.ui.design.SubPageHeader
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.glass.glassPanel
import top.yukonga.miuix.kmp.material.GlassDefaults
import top.yukonga.miuix.kmp.material.GlassShape
import top.yukonga.miuix.kmp.material.isRuntimeShaderSupported
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 玻璃实验室（实验分支专用，验证 miuix-glass 0.9.5-rc02 的液态玻璃）。
 *
 * 结构照官方示例 GlassPage 的分层来：
 * - **采样层**（彩色动态背景）挂 [Modifier.layerBackdrop]，只负责被录进 GraphicsLayer；
 * - **玻璃层**必须画在采样层之外（同级覆盖），否则采样自己 → 画面循环、直接崩。
 *
 * 之前壁纸模式的闪退就是这么来的：backdrop 和壁纸挂进同一子树。这里严格分开，
 * 并且在不支持 RuntimeShader 的设备上 outright 退回实色卡片（[glassPanel] 的 fallback）。
 */
@Composable
fun GlassLabPage(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MiuixTheme.colorScheme
    val shaderOk = isRuntimeShaderSupported()
    // 低于 Android 13 不建 backdrop：类解析阶段就可能崩，判断必须在调用点
    val backdrop = if (isGlassSupported() && shaderOk) {
        rememberLayerBackdrop { drawContent() }
    } else {
        null
    }

    val fallbackCard = Modifier.background(
        color = colors.surface.copy(alpha = 0.92f),
        shape = GlassShape(RadiiCard),
    )

    Box(modifier.fillMaxSize()) {

        // ---- 采样层：色彩在动，玻璃上才看得出折射 ----
        MovingColors(
            modifier = Modifier
                .fillMaxSize()
                .then(if (backdrop != null) Modifier.layerBackdrop(backdrop) else Modifier),
        )

        // ---- 覆盖层：顶栏 + 玻璃卡片，全部在采样层之外 ----
        Column(Modifier.fillMaxSize()) {

            SubPageHeader(
                title = "玻璃实验室",
                subtitle = "miuix-glass · 0.9.5-rc02",
                onBack = onBack,
            )

            Spacer(Modifier.height(24.dp))

            Column(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = Insets.page),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {

                // 1. 状态卡：先把"能不能跑"摆出来，别拿感觉猜
                Box(
                    Modifier
                        .fillMaxWidth()
                        .glassPanel(
                            backdrop = backdrop,
                            shape = GlassShape(24.dp),
                            style = GlassDefaults.Style,
                            fallback = fallbackCard,
                        )
                        .padding(20.dp),
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            text = if (backdrop != null) "液态玻璃已启用" else "已退回实色（设备不支持）",
                            fontSize = 17.sp,
                            fontWeight = FontWeight.Bold,
                            color = colors.onBackground,
                        )
                        StatusLine("Android", "API ${Build.VERSION.SDK_INT}")
                        StatusLine("RuntimeShader", if (shaderOk) "可用" else "不可用")
                        StatusLine("采样层", if (backdrop != null) "LayerBackdrop 已挂" else "未创建")
                        StatusLine("玻璃风格", "GlassDefaults.Style · 折射开")
                    }
                }

                // 2. 折射观察卡：半透明内容压在动效背景上，看边缘有没有被"掰弯"
                Box(
                    Modifier
                        .fillMaxWidth()
                        .glassPanel(
                            backdrop = backdrop,
                            shape = GlassShape(28.dp),
                            style = GlassDefaults.Style,
                            alpha = 0.9f,
                            fallback = fallbackCard,
                        )
                        .padding(horizontal = 22.dp, vertical = 40.dp),
                ) {
                    Text(
                        text = "把这块玻璃盖在流动的色带上看边缘：真玻璃会把背后的颜色吸过来一圈，\n实色遮罩则是死板的一层灰。滑动页面时折射应跟着内容一起走。",
                        fontSize = 13.sp,
                        lineHeight = 21.sp,
                        color = colors.onBackground,
                    )
                }

                // 3. 圆角版：smoothing 与圆角的观感差异
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Box(
                        Modifier
                            .weight(1f)
                            .height(88.dp)
                            .glassPanel(
                                backdrop = backdrop,
                                shape = GlassShape(44.dp),
                                fallback = fallbackCard,
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text("胶囊", fontSize = 13.sp, color = colors.onBackground)
                    }
                    Box(
                        Modifier
                            .weight(1f)
                            .height(88.dp)
                            .glassPanel(
                                backdrop = backdrop,
                                shape = GlassShape(12.dp),
                                fallback = fallbackCard,
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text("小圆角", fontSize = 13.sp, color = colors.onBackground)
                    }
                }

                Text(
                    text = "这一页不进正式包：确认折射、边缘高光与滑动性能都过关后再谈替换现有自绘玻璃。",
                    fontSize = 12.sp,
                    lineHeight = 19.sp,
                    color = colors.onBackgroundVariant,
                    modifier = Modifier.padding(horizontal = 4.dp),
                )

                Spacer(Modifier.height(48.dp))
            }
        }
    }
}

private val RadiiCard = 24.dp

@Composable
private fun StatusLine(label: String, value: String) {
    val colors = MiuixTheme.colorScheme
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, fontSize = 12.5.sp, color = colors.onBackgroundVariant)
        Text(value, fontSize = 12.5.sp, color = colors.onBackground)
    }
}

/** 会动的彩色背景：三团色斑缓慢漂移，玻璃盖上去才有可看的折射。 */
@Composable
private fun MovingColors(modifier: Modifier = Modifier) {
    val t by rememberInfiniteTransition(label = "glasslab").animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 9000, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "t",
    )
    Canvas(modifier) {
        drawRect(
            Brush.linearGradient(
                colors = listOf(
                    Color(0xFF2B1B4D),
                    Color(0xFF123244),
                    Color(0xFF3A1226),
                ),
                start = Offset(0f, 0f),
                end = Offset(size.width, size.height),
            ),
        )
        val w = size.width
        val h = size.height
        drawCircle(
            color = Color(0xFF7C4DFF).copy(alpha = 0.55f),
            radius = w * 0.42f,
            center = Offset(w * (0.15f + 0.35f * t), h * (0.28f + 0.10f * t)),
        )
        drawCircle(
            color = Color(0xFF00D4C8).copy(alpha = 0.50f),
            radius = w * 0.34f,
            center = Offset(w * (0.85f - 0.30f * t), h * (0.55f - 0.10f * t)),
        )
        drawCircle(
            color = Color(0xFFFF8A3D).copy(alpha = 0.45f),
            radius = w * 0.30f,
            center = Offset(w * (0.55f + 0.20f * t), h * (0.85f - 0.15f * t)),
        )
    }
}
