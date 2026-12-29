package com.re.music.ui.design

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import top.yukonga.miuix.kmp.overlay.OverlayDialog

/**
 * 统一弹层容器。
 *
 * 底层直接用 miuix 官方 [OverlayDialog]：圆角、遮罩、进出场动画都由官方负责，
 * 不再走早期的自绘 Card/Dialog 外壳，也不碰任何折射/投影着色器。
 */
@Composable
fun MeloxDialog(
    onDismissRequest: () -> Unit,
    cornerRadius: Dp = 24.dp,
    dismissOnClickOutside: Boolean = true,
    content: @Composable ColumnScope.() -> Unit,
) {
    OverlayDialog(
        show = true,
        onDismissRequest = if (dismissOnClickOutside) onDismissRequest else null,
        cornerRadius = cornerRadius,
    ) {
        Column(
            Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            content = content,
        )
    }
}