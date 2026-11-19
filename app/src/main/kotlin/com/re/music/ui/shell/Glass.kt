package com.re.music.ui.shell

import android.os.Build
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import top.yukonga.miuix.kmp.blur.LayerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop

/** RuntimeShader 的可用门槛：miuix-blur 从 Android 13 起才能用。 */
const val BLUR_MIN_SDK = 33

/**
 * 采样用的背景层。
 *
 * 低于 [BLUR_MIN_SDK] 时返回 null —— 所有玻璃表面都会自动退回「实色 + 细描边」，
 * 而不是硬跑一个不可用的 shader。这一步必须在调用点判断，
 * 不能进到 blur 模块内部再判断，否则老设备会先因为类解析崩掉。
 */
@Composable
fun rememberGlassBackdrop(baseColor: Color): LayerBackdrop? {
    if (Build.VERSION.SDK_INT < BLUR_MIN_SDK) return null
    return rememberLayerBackdrop {
        drawRect(baseColor)
        drawContent()
    }
}

/** 当前设备是否真的能做玻璃。 */
fun isGlassSupported(): Boolean = Build.VERSION.SDK_INT >= BLUR_MIN_SDK
