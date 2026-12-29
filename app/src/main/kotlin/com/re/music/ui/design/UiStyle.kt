package com.re.music.ui.design

/**
 * 界面风格（v1.0.141 统一）。
 *
 * 以前拆过 Miuix 原生 / Melox 玻璃双风格，结果控件已经全部走官方 Miuix，
 * 双风格只剩主题取色、壁纸、玻璃材质被锁在其中一套里，用户反而找不到开关。
 * 现在只保留一套 Miuix 原生语言：主题取色 / 染色 / 壁纸 / 字阴影与玻璃材质都作为可选能力
 * 放在统一 UI 里由用户自己挑；标准控件继续全部走官方 Miuix 分支。
 *
 * [UiStylePrefs] 保留原方法名只为减少各页面引用改动，语义固定为统一后的 Miuix。
 */
object UiStylePrefs {
    /** 统一后的 Miuix 原生界面。 */
    fun isMiuix(): Boolean = true

    /** 不再有独立的 Melox 风格。 */
    fun isMelox(): Boolean = false

    /** 卡片级玻璃渐变是否生效：全局玻璃开关打开，且用户开启了「毛玻璃卡片」。 */
    fun glassActive(): Boolean = GlassPrefs.enabledValue && GlassPrefs.cardGlassValue
}