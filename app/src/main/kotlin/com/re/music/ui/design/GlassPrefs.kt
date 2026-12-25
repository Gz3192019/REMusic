package com.re.music.ui.design

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.re.music.data.SettingsStore

/**
 * 全局玻璃参数（v1.0.50）：开关 / 模糊度 / 透明度，一处改动全站生效。
 *
 * 以前「玻璃实验室」里的滑杆只改实验室自己的样张，回到主页还是原来的硬编码数值。
 * 现在统一收口到这里，[AppShell] / [GlassTopBar] / [GlassNavBar] / [MiniPlayer] /
 * [ImmersiveSubPage] / [meloxGlass] 都读同一份状态：
 * - enabled = false：全站 backdrop 直接置空并跳过采样层挂载，所有表面走实色兜底；
 * - blur：以 25dp 为基准的倍率，各表面按自己的基准半径等比缩放（默认 25dp 时与旧版一致）；
 * - opacity：底色不透明度，0 = 完全透明（只剩模糊）、1 = 完全实心；默认 0.44 时与旧版一致。
 *
 * 状态放 Compose mutableState，改动立刻全站重组，同时写回 SharedPreferences 冷启动恢复。
 */
object GlassMath {
    const val DEFAULT_BLUR = 25f
    const val MAX_BLUR = 40f
    const val MAX_RADIUS = 100f
    const val DEFAULT_OPACITY = 0.44f

    /** 模糊倍率：默认 25dp 为 1 倍，0 为 0 倍，上限 40dp。 */
    fun blurScale(blur: Float): Float = blur.coerceIn(0f, MAX_BLUR) / DEFAULT_BLUR

    /** 某个表面的基准模糊半径按全局模糊度缩放，并夹在 miuix-blur 的上限内。 */
    fun blurOf(base: Float, blur: Float): Float = (base * blurScale(blur)).coerceIn(0f, MAX_RADIUS)

    /**
     * 某个表面的基准底色 alpha 按全局不透明度换算。
     *
     * 默认 0.44 时原样返回；往上走逐渐逼近 1（实心），往下走线性变透明。
     * 用分段插值而不是简单乘除，是为了让 100% 实心时真的完全不透明。
     */
    fun fillAlpha(base: Float, opacity: Float): Float {
        val b = base.coerceIn(0f, 1f)
        val o = opacity.coerceIn(0f, 1f)
        val v = if (o >= DEFAULT_OPACITY) {
            b + (1f - b) * ((o - DEFAULT_OPACITY) / (1f - DEFAULT_OPACITY))
        } else {
            b * (o / DEFAULT_OPACITY)
        }
        return v.coerceIn(0f, 1f)
    }

    /** 界面上的「透明度」0..1：0 = 完全实色，1 = 完全通透（与不透明度相反）。 */
    fun transparencyOf(opacity: Float): Float = 1f - opacity.coerceIn(0f, 1f)

    fun opacityOf(transparency: Float): Float = 1f - transparency.coerceIn(0f, 1f)

    /** 滚动折叠进度：滚动偏移 / 头部高度，夹在 0..1。 */
    fun collapseFraction(scrollOffset: Int, headerHeight: Int): Float =
        if (headerHeight <= 0) 0f else (scrollOffset.toFloat() / headerHeight).coerceIn(0f, 1f)
}

object GlassPrefs {
    /** 全局玻璃模式开关。 */
    var enabledValue by mutableStateOf(true)
        private set

    /** 全局模糊度 0..40dp。 */
    var blurValue by mutableStateOf(GlassMath.DEFAULT_BLUR)
        private set

    /** 全局底色不透明度 0..1（界面展示为 1 - opacity 的「透明度」）。 */
    var opacityValue by mutableStateOf(GlassMath.DEFAULT_OPACITY)
        private set

    /** 液态折射底栏开关（第 5.4 口，独立于全局界面风格，默认开启）。 */
    var liquidLensNavValue by mutableStateOf(true)
        private set

    private var store: SettingsStore? = null

    /** 应用启动时载入一次持久化偏好。 */
    fun load(context: Context) {
        if (store != null) return
        store = SettingsStore(context.applicationContext).also {
            enabledValue = it.glassEnabled
            blurValue = it.glassBlur.coerceIn(0f, GlassMath.MAX_BLUR)
            opacityValue = it.glassOpacity.coerceIn(0f, 1f)
            liquidLensNavValue = it.liquidLensNavEnabled
        }
    }

    fun setLiquidLensNav(value: Boolean) {
        if (liquidLensNavValue == value) return
        liquidLensNavValue = value
        store?.liquidLensNavEnabled = value
    }

    fun setEnabled(value: Boolean) {
        enabledValue = value
        store?.glassEnabled = value
    }

    fun setBlur(value: Float) {
        val v = value.coerceIn(0f, GlassMath.MAX_BLUR)
        blurValue = v
        store?.glassBlur = v
    }

    fun setOpacity(value: Float) {
        val v = value.coerceIn(0f, 1f)
        opacityValue = v
        store?.glassOpacity = v
    }

    fun setTransparency(value: Float) {
        setOpacity(GlassMath.opacityOf(value))
    }

    fun reset() {
        setBlur(GlassMath.DEFAULT_BLUR)
        setOpacity(GlassMath.DEFAULT_OPACITY)
    }

    /** 该表面的基准模糊半径按当前全局模糊度缩放。 */
    fun radius(base: Float): Float = GlassMath.blurOf(base, blurValue)

    /** 该表面的基准底色 alpha 按当前全局不透明度换算。 */
    fun alpha(base: Float): Float = GlassMath.fillAlpha(base, opacityValue)
}
