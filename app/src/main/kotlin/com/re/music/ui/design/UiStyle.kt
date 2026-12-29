package com.re.music.ui.design

/**
 * 统一后的界面风格辅助（v1.0.141 起只有 Miuix 原生语言）。
 *
 * 以前拆过 Miuix 原生 / Melox 玻璃双风格；v1.0.145 已清掉全部 `isMiuix()` 恒真分支，
 * 不再保留恒真/恒假的风格判断函数。主题取色 / 染色 / 壁纸 / 字阴影与玻璃材质都作为可选能力
 * 放在统一 UI 里由用户自己挑；标准控件继续全部走官方 Miuix。
 */
object UiStylePrefs {
    /** 卡片级玻璃渐变是否生效：全局玻璃开关打开，且用户开启了「毛玻璃卡片」。 */
    fun glassActive(): Boolean = GlassPrefs.enabledValue && GlassPrefs.cardGlassValue
}