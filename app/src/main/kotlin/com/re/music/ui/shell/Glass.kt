package com.re.music.ui.shell

import android.os.Build
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import top.yukonga.miuix.kmp.blur.LayerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.material.isRuntimeShaderSupported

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
    if (Build.VERSION.SDK_INT < BLUR_MIN_SDK || !isRuntimeShaderSupported()) return null
    // rc06 起 rememberLayerBackdrop 移除了 onDraw 参数：底色直接通过 backgroundColor 传入，
    // 内容采集交给 Modifier.layerBackdrop 完成（此前是手写 drawRect(baseColor) + drawContent()）。
    return rememberLayerBackdrop(backgroundColor = baseColor)
}

/**
 * 当前设备是否真的能做玻璃。
 *
 * 门槛：Android 13（`BLUR_MIN_SDK`）且运行时支持 `RuntimeShader`（与底栏/顶栏判定同源）。
 *
 * 曾经还有第二道「AGSL 编译器认不认 `float2[N](...)` 数组构造」的探测，用来绕开
 * miuix-glass 0.9.5-rc02 的着色器 bug（`kVogel[25]` 那种常量数组构造在小米 MTK 机型上编译不过，
 * 崩溃发生在 draw 阶段，catch 不住）。现在那个 bug 已经通过 `libs/miuix-glass-0.9.5-rc02-fix.aar`
 * 从二进制层面修掉了（换用上游 ec9c4773 的逐点展开版着色器），所以探测没有意义，删掉。
 * 注释留在 `libs/README.md` 里，免得以后再踩一遍。
 */
fun isGlassSupported(): Boolean = Build.VERSION.SDK_INT >= BLUR_MIN_SDK && isRuntimeShaderSupported()
