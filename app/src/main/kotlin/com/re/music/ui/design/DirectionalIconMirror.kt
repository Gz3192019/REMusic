package com.re.music.ui.design

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection

/**
 * 纯判断：方向类图标是否需要水平镜像（仅 RTL 且开启时返回 true）。
 *
 * 只用于返回/前进箭头等方向 Symbol（`Symbol.Back`、`Symbol.ChevronForward` 等），
 * 下拉箭头 `ExpandMore`、媒体播放键、非方向图标不要开启。做成纯函数方便 JVM 单测覆盖。
 */
fun shouldMirrorDirectionalIcon(isRtl: Boolean, enabled: Boolean = true): Boolean = enabled && isRtl

/**
 * RTL（阿拉伯语等从右向左语言）下把方向图标水平镜像一次；LTR 下原样返回，像素级零变化。
 *
 * 上游 `VariableSymbolPainter` 直接画路径不读 `LocalLayoutDirection`，`Symbol.toImageVector` 固定 `autoMirror = false`，
 * 方向镜像责任在使用方（miuix-skills optional.md #symbols / #back：Mirror horizontally once in RTL）。
 */
@Composable
fun Modifier.mirrorIfRtl(enabled: Boolean = true): Modifier {
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    return if (shouldMirrorDirectionalIcon(isRtl, enabled)) {
        this.graphicsLayer { scaleX = -1f }
    } else {
        this
    }
}
