package com.re.music.ui.design

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.re.music.data.SettingsStore

/**
 * 全局玻璃与底栏参数（v1.0.50，v1.0.141 起统一进 Miuix 并支持底栏三预设自定义）。
 *
 * - enabled = false：全站 backdrop 直接置空并跳过采样层挂载，所有表面走实色兜底；
 * - blur：以 25dp 为基准的倍率，各表面按自己的基准半径等比缩放；
 * - opacity：底色不透明度，0 = 完全透明（只剩模糊）、1 = 完全实心；
 * - 底栏三预设（[GlassNavBar]）：0 液态折射 / 1 磨砂玻璃 / 2 实色，各预设独立保存自己的参数，
 *   切换预设不丢另一套参数；
 * - cardGlass：卡片是否启用纯绘制玻璃渐变（不用运行时 shader，避免 HyperOS 闪退）。
 */
object GlassMath {
    const val DEFAULT_BLUR = 25f
    const val MAX_BLUR = 40f
    const val MAX_RADIUS = 100f
    const val DEFAULT_OPACITY = 0.44f

    const val NAV_LIQUID = 0
    const val NAV_FROSTED = 1
    const val NAV_SOLID = 2

    const val DEFAULT_NAV_LENS_HEIGHT = 26f
    const val MIN_NAV_LENS_HEIGHT = 8f
    const val MAX_NAV_LENS_HEIGHT = 44f
    const val DEFAULT_NAV_LENS_AMOUNT = 32f
    const val MIN_NAV_LENS_AMOUNT = 10f
    const val MAX_NAV_LENS_AMOUNT = 64f
    const val DEFAULT_NAV_LENS_CHROMATIC = 0.26f
    const val DEFAULT_NAV_FROST_BLUR = 25f
    const val DEFAULT_NAV_FROST_OPACITY = 0.44f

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

    /** 卡片玻璃渐变开关（离开双风格后作为 Miuix 里的可选材质）。 */
    var cardGlassValue by mutableStateOf(false)
        private set

    /** 底栏预设：0 液态折射 / 1 磨砂玻璃 / 2 实色。 */
    var navBarStyleValue by mutableIntStateOf(GlassMath.NAV_LIQUID)
        private set

    /** 液态折射：折射高度 dp。 */
    var navLensHeightValue by mutableFloatStateOf(GlassMath.DEFAULT_NAV_LENS_HEIGHT)
        private set

    /** 液态折射：折射强度 dp。 */
    var navLensAmountValue by mutableFloatStateOf(GlassMath.DEFAULT_NAV_LENS_AMOUNT)
        private set

    /** 液态折射：色散 0..0.6。 */
    var navLensChromaticValue by mutableFloatStateOf(GlassMath.DEFAULT_NAV_LENS_CHROMATIC)
        private set

    /** 磨砂底栏：雾度（模糊半径）dp。 */
    var navFrostBlurValue by mutableFloatStateOf(GlassMath.DEFAULT_NAV_FROST_BLUR)
        private set

    /** 磨砂底栏：底色不透明度 0..1。 */
    var navFrostOpacityValue by mutableFloatStateOf(GlassMath.DEFAULT_NAV_FROST_OPACITY)
        private set

    /** 实色底栏：是否跟随主题色（默认表面色）。 */
    var navSolidTintValue by mutableStateOf(false)
        private set

    /** 兼容旧调用：true = 正在用液态折射预设。 */
    val liquidLensNavValue: Boolean
        get() = navBarStyleValue == GlassMath.NAV_LIQUID

    private var store: SettingsStore? = null

    /** 应用启动时载入一次持久化偏好。 */
    fun load(context: Context) {
        if (store != null) return
        store = SettingsStore(context.applicationContext).also { s ->
            enabledValue = s.glassEnabled
            blurValue = s.glassBlur.coerceIn(0f, GlassMath.MAX_BLUR)
            opacityValue = s.glassOpacity.coerceIn(0f, 1f)

            // 旧双风格迁移：Melox 用户原先一直享受玻璃卡片与液态底栏，升级后保持原观感。
            val legacyMelox = s.legacyMeloxStyle()
            if (legacyMelox) {
                s.uiStyle = 0
                s.glassCardsEnabled = true
            }
            cardGlassValue = s.glassCardsEnabled

            // 旧底栏开关迁移：开启=液态折射；关闭=磨砂玻璃（仅当新预设还未写入时生效）。
            val savedStyle = s.glassNavStyle
            val migratedStyle = if (savedStyle == GlassMath.NAV_LIQUID && !s.liquidLensNavEnabled) {
                GlassMath.NAV_FROSTED
            } else {
                savedStyle
            }
            navBarStyleValue = migratedStyle
            if (migratedStyle != savedStyle) s.glassNavStyle = migratedStyle

            navLensHeightValue = s.glassNavLensHeight
                .coerceIn(GlassMath.MIN_NAV_LENS_HEIGHT, GlassMath.MAX_NAV_LENS_HEIGHT)
            navLensAmountValue = s.glassNavLensAmount
                .coerceIn(GlassMath.MIN_NAV_LENS_AMOUNT, GlassMath.MAX_NAV_LENS_AMOUNT)
            navLensChromaticValue = s.glassNavLensChromatic.coerceIn(0f, 0.6f)
            navFrostBlurValue = s.glassNavFrostBlur.coerceIn(0f, GlassMath.MAX_BLUR)
            navFrostOpacityValue = s.glassNavFrostOpacity.coerceIn(0f, 1f)
            navSolidTintValue = s.glassNavSolidTint
        }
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

    fun setCardGlass(value: Boolean) {
        if (cardGlassValue == value) return
        cardGlassValue = value
        store?.glassCardsEnabled = value
    }

    fun setNavBarStyle(value: Int) {
        val v = value.coerceIn(GlassMath.NAV_LIQUID, GlassMath.NAV_SOLID)
        if (navBarStyleValue == v) return
        navBarStyleValue = v
        store?.glassNavStyle = v
        // 同步旧字段，回退旧版时至少不会把液态/磨砂选反
        store?.liquidLensNavEnabled = v == GlassMath.NAV_LIQUID
    }

    fun setLensHeight(value: Float) {
        val v = value.coerceIn(GlassMath.MIN_NAV_LENS_HEIGHT, GlassMath.MAX_NAV_LENS_HEIGHT)
        navLensHeightValue = v
        store?.glassNavLensHeight = v
    }

    fun setLensAmount(value: Float) {
        val v = value.coerceIn(GlassMath.MIN_NAV_LENS_AMOUNT, GlassMath.MAX_NAV_LENS_AMOUNT)
        navLensAmountValue = v
        store?.glassNavLensAmount = v
    }

    fun setLensChromatic(value: Float) {
        val v = value.coerceIn(0f, 0.6f)
        navLensChromaticValue = v
        store?.glassNavLensChromatic = v
    }

    fun setFrostBlur(value: Float) {
        val v = value.coerceIn(0f, GlassMath.MAX_BLUR)
        navFrostBlurValue = v
        store?.glassNavFrostBlur = v
    }

    fun setFrostOpacity(value: Float) {
        val v = value.coerceIn(0f, 1f)
        navFrostOpacityValue = v
        store?.glassNavFrostOpacity = v
    }

    fun setNavSolidTint(value: Boolean) {
        if (navSolidTintValue == value) return
        navSolidTintValue = value
        store?.glassNavSolidTint = value
    }

    fun reset() {
        setBlur(GlassMath.DEFAULT_BLUR)
        setOpacity(GlassMath.DEFAULT_OPACITY)
    }

    /** 底栏当前预设是否使用全局模糊/透明度（实色不跟全局玻璃走）。 */
    fun radius(base: Float): Float = GlassMath.blurOf(base, blurValue)

    /** 该表面的基准底色 alpha 按当前全局不透明度换算。 */
    fun alpha(base: Float): Float = GlassMath.fillAlpha(base, opacityValue)
}