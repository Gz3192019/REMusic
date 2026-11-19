package com.re.music.ui

import android.content.Context
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp as lerpC
import androidx.compose.ui.graphics.toArgb
import com.re.music.data.SettingsStore
import com.re.music.ui.design.Accent
import com.re.music.ui.design.AccentPresets
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.darkColorScheme
import top.yukonga.miuix.kmp.theme.lightColorScheme

/**
 * 主题偏好：明暗三态 + 强调色，两条链路正交（照搬老版 theme.dart）。
 *
 * 明暗：跟随系统 / 亮 / 暗，只决定中性色深浅。
 * 强调色：四种来源（固定色板 / 跟随封面 / 图片 / 系统壁纸）只决定色相，另有 tint 决定染色强度。
 * 两者互不读写对方的持久化键：换深浅不重置主题色，换主题色不动深浅。
 *
 * 状态放在 Compose 的 mutableState 里，改了立刻全站重组；同时写回 SharedPreferences 冷启动载入。
 * 属性名带 Value 后缀：避免 by mutableStateOf 生成的 setter 与手写函数撞 JVM 签名。
 */
object ThemePrefs {
    /** 0=跟随系统，1=始终亮，2=始终暗。 */
    var modeValue by mutableStateOf(0)
        private set

    /** 取色来源：0=固定色板，1=跟随封面，2=图片，3=系统壁纸，4=自选颜色。 */
    var sourceValue by mutableStateOf(0)
        private set

    /** 固定色板 id（source=0 时用）。兼容旧版 accentId 索引。 */
    var presetIdValue by mutableStateOf(AccentPresets.DEFAULT_ID)
        private set

    /** 图片/壁纸取到的种子 ARGB（source=2/3 时用）；0=还没取到。 */
    var imageSeedValue by mutableStateOf(0)
        private set

    /** 个性化页手挑的种子 ARGB（source=4 时用）；0=还没挑过。 */
    var customSeedValue by mutableStateOf(0)
        private set

    /** 当前封面取到的种子 ARGB（source=1 时用），运行时状态、不持久化。 */
    var coverSeedValue by mutableStateOf(0)
        private set

    /** 染色强度 0..1：0=只有控件带色，1=整屏底色都带色相。 */
    var tintValue by mutableStateOf(0f)
        private set

    private var store: SettingsStore? = null

    /** 应用启动时载入一次持久化偏好。 */
    fun load(context: Context) {
        if (store != null) return
        store = SettingsStore(context.applicationContext).also {
            modeValue = it.themeMode
            sourceValue = it.accentMode
            presetIdValue = migratePresetId(it)
            imageSeedValue = it.accentImageSeed
            customSeedValue = it.accentCustomSeed
            tintValue = it.accentTint
        }
    }

    /** 0.15.27 用 accentId(0..5) 存颜色；升级后首次按索引迁到对应 preset id。 */
    private fun migratePresetId(s: SettingsStore): String {
        val saved = s.accentPresetId
        if (saved != AccentPresets.DEFAULT_ID) return saved
        val legacy = s.accentId
        return if (legacy in 1..5) AccentPresets.all.getOrElse(legacy) { AccentPresets.all.first() }.id
        else AccentPresets.DEFAULT_ID
    }

    fun setMode(value: Int) {
        val v = value.coerceIn(0, 2)
        modeValue = v
        store?.themeMode = v
    }

    fun setSource(value: Int) {
        val v = value.coerceIn(0, 4)
        sourceValue = v
        store?.accentMode = v
    }

    fun setPreset(id: String) {
        presetIdValue = id
        store?.accentPresetId = id
        // 同步旧字段，回退到老版本也不会丢色。
        store?.accentId = AccentPresets.all.indexOfFirst { it.id == id }.coerceAtLeast(0)
    }

    /** 图片/壁纸取色成功后写入，同时把来源切过去。 */
    fun setImageSeed(argb: Int, asWallpaper: Boolean = false) {
        imageSeedValue = argb
        sourceValue = if (asWallpaper) 3 else 2
        store?.accentImageSeed = argb
        store?.accentMode = sourceValue
    }

    /** 个性化页手挑颜色：写种子 + 来源切到「自选颜色」，落盘。 */
    fun setCustomSeed(argb: Int) {
        customSeedValue = argb
        sourceValue = 4
        store?.accentCustomSeed = argb
        store?.accentMode = 4
    }

    /** 封面取色由播放侧异步写入，不落盘——下次进来重新取当前曲目封面。 */
    fun setCoverSeed(argb: Int) {
        coverSeedValue = argb
    }

    fun setTint(value: Float) {
        val v = value.coerceIn(0f, 1f)
        tintValue = v
        store?.accentTint = v
    }

    fun modeLabel(): String = when (modeValue) {
        1 -> "亮色"
        2 -> "暗色"
        else -> "跟随系统"
    }

    fun sourceLabel(): String = when (sourceValue) {
        1 -> "跟随封面"
        2 -> "图片"
        3 -> "系统壁纸"
        4 -> "自选颜色"
        else -> "固定色板"
    }

    fun presetLabel(): String = AccentPresets.byId(presetIdValue).label

    fun tintLabel(): String = when {
        tintValue <= 0.001f -> "关闭"
        else -> "${(tintValue * 100).toInt()}%"
    }

    fun currentMode(): Int = modeValue
    fun currentSource(): Int = sourceValue
    fun currentTint(): Float = tintValue

    /** 当前种子色：五种来源里取一个，任何来源都有颜色，不会灰屏。 */
    fun seedColor(): Color = when (sourceValue) {
        1 -> if (coverSeedValue != 0) Color(coverSeedValue) else Accent.BRAND_SEED
        2, 3 -> if (imageSeedValue != 0) Color(imageSeedValue) else {
            // 取色还没完成：跟随封面兜底，仍然有颜色。
            if (coverSeedValue != 0) Color(coverSeedValue) else Accent.BRAND_SEED
        }
        4 -> if (customSeedValue != 0) Color(customSeedValue) else Accent.BRAND_SEED
        else -> AccentPresets.byId(presetIdValue).seed
    }
}

/** 当前是否暗色：跟随 mode 与系统设置，玻璃组件也要用同一判断。 */
@Composable
fun isInDarkTheme(): Boolean = when (ThemePrefs.modeValue) {
    1 -> false
    2 -> true
    else -> isSystemInDarkTheme()
}

/**
 * 全站主题（照老版 buildTheme）：
 * 明暗决定中性色深浅，强调色决定色相并给中性色染色，两条链路正交。
 * 默认品牌色沿用 Miuix 原配色（保持澎湃OS 观感）；自选色/取色则走 Accent.fromSeed 派生，
 * 把 7 个语义色铺进 ColorScheme 的 primary / secondary / background / surface / outline 全系列。
 * 种子色用动画插值——换歌、换色时整屏颜色「化」过去，而不是瞬间跳。
 */
@Composable
fun RemusicTheme(content: @Composable () -> Unit) {
    val dark = isInDarkTheme()
    val targetSeed = ThemePrefs.seedColor()
    // tween 插值 ≈ 老版 Accent.lerp + AnimatedTheme 的过渡时长
    val animatedSeed by animateColorAsState(
        targetValue = targetSeed,
        animationSpec = tween(durationMillis = 480),
        label = "accentSeed",
    )

    val tint = ThemePrefs.tintValue
    val isBrand = (animatedSeed.toArgb() and 0xFFFFFF) == (Accent.BRAND_SEED.toArgb() and 0xFFFFFF)

    val colors = if (isBrand && tint <= 0.001f) {
        // 品牌默认色 + 不染色：完全沿用 Miuix 原配色。
        if (dark) darkColorScheme() else lightColorScheme()
    } else {
        val a = Accent.fromSeed(animatedSeed, dark)
        val base = if (dark) darkColorScheme() else lightColorScheme()
        // tint 控制中性底色往色相方向偏多少；0 时 base 原样，只有控件带色。
        // 混合曲线：低档克制（0.1→约 3.8%）、满档明显（1→62%），比旧的线性 ×0.16 强得多。
        val amount = tint.coerceIn(0f, 1f)
        val t = 0.35f * amount + 0.27f * amount * amount
        // 染色底：不再用近白/近黑的 wash（饱和低、拉满也淡）。这里保留色相、把饱和拉足，
        // 亮度仍压在浅(0.80)/深(0.16)两端——底色明显带色，但 onBackground 的黑白文字依旧可读。
        val hsl = Accent.colorToHsl(animatedSeed)
        val stain = Accent.hslToColor(
            hsl[0],
            hsl[1].coerceIn(if (dark) 0.40f else 0.45f, 0.85f),
            if (dark) 0.16f else 0.80f,
        )
        base.copy(
            primary = a.primary,
            onPrimary = a.onPrimary,
            primaryVariant = a.deep,
            primaryContainer = a.soft,
            onPrimaryContainer = a.primary,
            secondary = a.primary,
            onSecondary = a.onPrimary,
            secondaryContainer = a.soft,
            tertiaryContainer = a.soft,
            // 中性底按 tint 混向染色底；描边混得浅一档，避免满档时边框过艳。
            background = lerpC(base.background, stain, t),
            surface = lerpC(base.surface, stain, t),
            surfaceContainer = lerpC(base.surfaceContainer, stain, t),
            surfaceContainerHigh = lerpC(base.surfaceContainerHigh, stain, t),
            surfaceContainerHighest = lerpC(base.surfaceContainerHighest, stain, t),
            outline = lerpC(base.outline, a.primary, (t * 0.7f).coerceIn(0f, 1f)),
            // 分隔线（二级页顶栏下 1dp、设置分组间细线）同样跟随染色：
            // 漏掉它会在已染色的背景上留一道明显的中性灰「分界线」。
            dividerLine = lerpC(base.dividerLine, a.primary, (t * 0.55f).coerceIn(0f, 1f)),
        )
    }
    MiuixTheme(colors = colors, content = content)
}
