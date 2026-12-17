package com.re.music.ui.design

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.CardDefaults
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 统一弹层容器（lab27）。
 *
 * Melox 这边走的是官方 `GlassDialog`（`ui/component/OverlayDialog.kt` → `top.yukonga.miuix.kmp.glass`），
 * 我们这个版本里 `GlassDialog` 会去建折射/投影的着色器，在这台小米 MTK 上必崩（lab11–14 已连崩三轮），
 * 所以这里只照它的**几何与出场动效**：24dp 圆角实心面板、`GlassMotion.popupEnter()`（spring 0.8/0.28）
 * 的 0.92 → 1 缩放 + 140ms 淡入，材质用纯绘制的 [meloxGlass]。
 *
 * 面板自带 20/18 的内边距；调用方只管往 Column 里塞内容。
 */
@Composable
fun MeloxDialog(
    onDismissRequest: () -> Unit,
    cornerRadius: Dp = 24.dp,
    dismissOnClickOutside: Boolean = true,
    content: @Composable ColumnScope.() -> Unit,
) {
    Dialog(
        onDismissRequest = onDismissRequest,
        properties = androidx.compose.ui.window.DialogProperties(
            dismissOnClickOutside = dismissOnClickOutside,
        ),
    ) {
        var shown by remember { mutableStateOf(false) }
        LaunchedEffect(Unit) { shown = true }
        val scale by animateFloatAsState(
            targetValue = if (shown) 1f else 0.92f,
            animationSpec = GlassMotion.popupEnter(),
            label = "popupScale",
        )
        val panelAlpha by animateFloatAsState(
            targetValue = if (shown) 1f else 0f,
            animationSpec = tween(140),
            label = "popupAlpha",
        )
        val panelModifier = Modifier
            .fillMaxWidth()
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                alpha = panelAlpha
            }
        if (UiStylePrefs.isMiuix()) {
            // Miuix 原生风格：官方 Card 材质 + 24dp 圆角，与官方弹窗一致。
            Card(
                modifier = panelModifier,
                cornerRadius = 24.dp,
                colors = CardDefaults.defaultColors(color = MiuixTheme.colorScheme.surface),
                insideMargin = PaddingValues(horizontal = 20.dp, vertical = 18.dp),
            ) {
                Column(
                    Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    content = content,
                )
            }
        } else {
            Column(
                panelModifier
                    .meloxGlass(cornerRadius = cornerRadius, fallbackColor = MiuixTheme.colorScheme.surface)
                    .padding(horizontal = 20.dp, vertical = 18.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                content = content,
            )
        }
    }
}
