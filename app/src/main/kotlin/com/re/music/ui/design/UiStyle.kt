package com.re.music.ui.design

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.re.music.data.SettingsStore

/**
 * 界面风格（v1.0.51）。
 *
 * 之前全站只有一套「Melox 玻璃」语言：22dp 大圆角卡片、玻璃渐变、胶囊按钮、自定义染色。
 * 离真正的 Miuix 观感越来越远（更像 Material）。这里把它拆成并列的两套风格：
 *
 * - [MIUIX]（默认）：全 Miuix 原生 —— 官方色板（不再染色）、官方卡片 / 选项卡 / 按钮 / 顶栏 /
 *   底栏 / 设置行，实色表面、无玻璃采样层；自定义取色与壁纸只保存在偏好里不生效。
 * - [MELOX]：原来的玻璃风格 —— 主题染色、壁纸、玻璃材质与自定义组件全部照旧。
 *
 * 两套风格共用同一份业务代码：所有共享组件（[meloxGlass]、[MeloxCard]、[SegmentedTabs]、
 * [SoftButton]、[PopupSurface]、[GlassTopBar]、[GlassNavBar]、[MiniPlayer] 等）在渲染入口
 * 按本对象的状态分支，不在各页面重复判断。
 */
object UiStyle {
    const val MIUIX = 0
    const val MELOX = 1

    /** 玻璃材质只在 Melox 风格下生效。 */
    fun glassActive(glassEnabled: Boolean, style: Int): Boolean =
        glassEnabled && style == MELOX

    fun label(style: Int): String = if (style == MIUIX) "Miuix 原生" else "Melox 玻璃"

    fun summary(style: Int): String = if (style == MIUIX) {
        "Miuix 官方色板与组件 · 实色表面"
    } else {
        "玻璃材质 · 自定义染色与壁纸"
    }
}

object UiStylePrefs {
    /** 当前界面风格，[UiStyle.MIUIX] 或 [UiStyle.MELOX]。 */
    var styleValue by mutableStateOf(UiStyle.MIUIX)
        private set

    private var store: SettingsStore? = null

    /** 应用启动时载入一次持久化偏好。 */
    fun load(context: Context) {
        if (store != null) return
        store = SettingsStore(context.applicationContext).also {
            styleValue = it.uiStyle.coerceIn(UiStyle.MIUIX, UiStyle.MELOX)
        }
    }

    fun setStyle(value: Int) {
        val v = value.coerceIn(UiStyle.MIUIX, UiStyle.MELOX)
        if (v == styleValue) return
        styleValue = v
        store?.uiStyle = v
    }

    /** 当前是否为 Miuix 原生风格。 */
    fun isMiuix(): Boolean = styleValue == UiStyle.MIUIX

    /** 当前是否为 Melox 玻璃风格。 */
    fun isMelox(): Boolean = styleValue == UiStyle.MELOX

    /** 玻璃链路是否真正生效：全局玻璃开关打开且当前是 Melox 风格。 */
    fun glassActive(): Boolean = UiStyle.glassActive(GlassPrefs.enabledValue, styleValue)

    fun label(): String = UiStyle.label(styleValue)
    fun summary(): String = UiStyle.summary(styleValue)
}
