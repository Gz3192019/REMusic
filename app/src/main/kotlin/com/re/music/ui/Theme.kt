package com.re.music.ui

import android.app.Activity
import android.app.ActivityManager
import android.content.Context
import android.content.ContextWrapper
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.lerp as lerpC
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.core.view.WindowCompat
import com.re.music.data.SettingsStore
import com.re.music.ui.design.Accent
import com.re.music.ui.design.AccentPresets
import top.yukonga.miuix.kmp.theme.Colors
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.darkColorScheme
import top.yukonga.miuix.kmp.theme.defaultTextStyles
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

    /** 字体阴影：开启后给全局文本加一层柔和光晕，壁纸背景上更好读。 */
    var fontShadowValue by mutableStateOf(false)
        private set

    /** 阴影强度 0..1（0 几乎无感，1 最重）。默认偏轻，避免糊字。 */
    var fontShadowStrengthValue by mutableStateOf(0.45f)
        private set

    /** 全局字号倍率 0.85..1.30。 */
    var fontScaleValue by mutableStateOf(1.0f)
        private set

    /** 主页壁纸的本地文件路径；空 = 没设。 */
    var wallpaperPathValue by mutableStateOf("")
        private set

    /** 壁纸模糊半径 0..40dp。 */
    var wallpaperBlurValue by mutableStateOf(18f)
        private set

    /** 壁纸遮罩 0..1（越大文字越清楚）。 */
    var wallpaperScrimValue by mutableStateOf(0.55f)
        private set

    /** 冷启动是否显示开屏海报。 */
    var splashPosterEnabledValue by mutableStateOf(true)
        private set

    /** 自定义开屏图路径；空 = 回落到主页壁纸 / 内置鎏光。 */
    var splashPosterPathValue by mutableStateOf("")
        private set

    /** 开屏展示时长，800..3000ms。 */
    var splashDurationMsValue by mutableIntStateOf(1500)
        private set

    /** 春节限定图标：true = 除夕至正月十五自动换新春图标，其余时间普通图标；false = 常年普通图标。 */
    var springIconAutoValue by mutableStateOf(true)
        private set

    private var store: SettingsStore? = null

    /** 应用启动时载入一次持久化偏好。 */
    fun load(context: Context) {
        if (store != null) return
        store = SettingsStore(context.applicationContext).also { applyStore(it) }
    }

    /** 备份恢复写回偏好存储后立即重新载入主题/壁纸状态，无需重启。 */
    fun reloadFromStore() {
        store?.let { applyStore(it) }
    }

    private fun applyStore(s: SettingsStore) {
        modeValue = s.themeMode
        sourceValue = s.accentMode
        presetIdValue = migratePresetId(s)
        imageSeedValue = s.accentImageSeed
        customSeedValue = s.accentCustomSeed
        tintValue = s.accentTint
        fontShadowValue = s.fontShadow
        fontShadowStrengthValue = s.fontShadowStrength
        fontScaleValue = s.fontScale
        wallpaperPathValue = s.wallpaperPath
        wallpaperBlurValue = s.wallpaperBlur
        wallpaperScrimValue = s.wallpaperScrim
        splashPosterEnabledValue = s.splashPosterEnabled
        splashPosterPathValue = s.splashPosterPath
        splashDurationMsValue = s.splashDurationMs
        springIconAutoValue = s.springIconAuto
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

    /**
     * 一键恢复出厂默认主题配色：亮色 + 固定色板澎湃蓝 + 0% 染色。
     * 只重置配色与明暗，不动字体、底栏、玻璃等其它外观项；主页壁纸由调用方决定是否收起。
     */
    fun resetToDefaultTheme() {
        setMode(1)
        setSource(0)
        setPreset(AccentPresets.DEFAULT_ID)
        setTint(0f)
    }

    /** 当前配色是否已是默认主题（亮色/固定色板澎湃蓝/0% 染色），不含主页壁纸判断。 */
    fun isDefaultThemeColor(): Boolean =
        modeValue == 1 &&
            sourceValue == 0 &&
            presetIdValue == AccentPresets.DEFAULT_ID &&
            tintValue <= 0.001f

    fun setFontShadow(enabled: Boolean) {
        fontShadowValue = enabled
        store?.fontShadow = enabled
    }

    fun setFontShadowStrength(value: Float) {
        val v = value.coerceIn(0f, 1f)
        fontShadowStrengthValue = v
        store?.fontShadowStrength = v
    }

    fun fontShadowStrengthLabel(): String = "${(fontShadowStrengthValue * 100).toInt()}%"

    fun setFontScale(value: Float) {
        val v = value.coerceIn(0.85f, 1.30f)
        fontScaleValue = v
        store?.fontScale = v
    }

    /** 设主页壁纸；传空字符串即清除。 */
    fun setWallpaper(path: String) {
        wallpaperPathValue = path
        store?.wallpaperPath = path
    }

    fun setWallpaperBlur(value: Float) {
        val v = value.coerceIn(0f, 40f)
        wallpaperBlurValue = v
        store?.wallpaperBlur = v
    }

    fun setWallpaperScrim(value: Float) {
        val v = value.coerceIn(0f, 1f)
        wallpaperScrimValue = v
        store?.wallpaperScrim = v
    }

    /** 开屏海报总开关（首次免责声明不受影响）。 */
    fun setSplashPosterEnabled(value: Boolean) {
        splashPosterEnabledValue = value
        store?.splashPosterEnabled = value
    }

    /** 春节限定图标开关。 */
    fun setSpringIconAuto(value: Boolean) {
        springIconAutoValue = value
        store?.springIconAuto = value
    }

    /** 设置自定义开屏图；旧文件会被清掉，传空表示清除。 */
    fun setSplashPosterPath(path: String) {
        val old = splashPosterPathValue
        splashPosterPathValue = path
        store?.splashPosterPath = path
        if (old.isNotBlank() && old != path) {
            try {
                java.io.File(old).delete()
            } catch (_: Exception) {
            }
        }
    }

    /** 清空自定义开屏图，回落到主页壁纸 / 内置鎏光。 */
    fun clearSplashPoster() = setSplashPosterPath("")

    fun setSplashPosterDuration(ms: Int) {
        val v = ms.coerceIn(800, 3000)
        splashDurationMsValue = v
        store?.splashDurationMs = v
    }

    fun fontScaleLabel(): String = "${(fontScaleValue * 100).toInt()}%"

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

    /** 0.15.27 用 accentId(0..5) 存颜色；升级后首次按索引迁到对应 preset id。 */
    private fun migratePresetId(s: SettingsStore): String {
        val saved = s.accentPresetId
        if (saved != AccentPresets.DEFAULT_ID) return saved
        val legacy = s.accentId
        return if (legacy in 1..5) AccentPresets.all.getOrElse(legacy) { AccentPresets.all.first() }.id
        else AccentPresets.DEFAULT_ID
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

    // 统一 Miuix 原生语言的基础色板：
    // 官方 Scaffold 的页面底是 colors.surface（亮 #F7F7F7 / 暗 #000）、卡片是
    // colors.surfaceContainer（亮白 / 暗 #242424），而本 App 页面代码普遍用
    // colors.background 当页面底、colors.surface 当卡片底，所以这里把两者对调映射，
    // 顺便把偏蓝的 onBackgroundVariant 换成官方中性灰 onSurfaceVariantSummary。
    val baseRaw = if (dark) darkColorScheme() else lightColorScheme()
    val official = baseRaw.copy(
        primaryVariant = baseRaw.primary,
        onPrimaryVariant = baseRaw.onPrimary,
        background = baseRaw.surface,
        onBackground = baseRaw.onBackground,
        onBackgroundVariant = baseRaw.onSurfaceVariantSummary,
        surface = baseRaw.surfaceContainer,
        onSurface = baseRaw.onSurfaceContainer,
        surfaceVariant = baseRaw.surfaceContainerHigh,
        surfaceContainer = baseRaw.surfaceContainer,
        onSurfaceContainer = baseRaw.onSurfaceContainer,
        surfaceContainerHigh = baseRaw.surfaceContainerHigh,
        surfaceContainerHighest = baseRaw.surfaceContainerHighest,
        outline = baseRaw.outline,
        dividerLine = baseRaw.dividerLine,
    )

    // 主题取色 / 染色在统一 UI 里始终可用：默认品牌色 + 染色 0 时与官方 Miuix 色板完全一致。
    val targetSeed = ThemePrefs.seedColor()
    val animatedSeed by animateColorAsState(
        targetValue = targetSeed,
        animationSpec = tween(durationMillis = 480),
        label = "accentSeed",
    )
    val tint = ThemePrefs.tintValue
    val isBrand = (animatedSeed.toArgb() and 0xFFFFFF) == (Accent.BRAND_SEED.toArgb() and 0xFFFFFF)

    val styled = if (isBrand && tint <= 0.001f) {
        official
    } else {
        val a = Accent.fromSeed(animatedSeed, dark)
        val amount = tint.coerceIn(0f, 1f)
        val t = 0.35f * amount + 0.27f * amount * amount
        val hsl = Accent.colorToHsl(animatedSeed)
        val stain = if (hsl[1] < 0.08f) {
            Accent.hslToColor(0f, 0f, if (dark) 0.16f else 0.80f)
        } else {
            Accent.hslToColor(
                hsl[0],
                hsl[1].coerceIn(if (dark) 0.40f else 0.45f, 0.85f),
                if (dark) 0.16f else 0.80f,
            )
        }
        val bgTinted = lerpC(official.background, stain, t)
        val ink = if (dark) Color.White else Color.Black
        val card = lerpC(bgTinted, ink, 0.07f)
        val cardMid = lerpC(bgTinted, ink, 0.11f)
        val cardHigh = lerpC(bgTinted, ink, 0.15f)
        official.copy(
            primary = a.primary,
            onPrimary = a.onPrimary,
            primaryVariant = a.deep,
            primaryContainer = a.soft,
            onPrimaryContainer = a.primary,
            // Miuix Switch 的「关」态轨道走 secondary、滑块走 onSecondary；
            // 这里必须保留官方中性灰/白，不能映射成强调色，否则开关左右都同色看不出状态。
            secondary = official.secondary,
            onSecondary = official.onSecondary,
            secondaryContainer = a.soft,
            tertiaryContainer = a.soft,
            background = bgTinted,
            surface = card,
            surfaceVariant = cardMid,
            surfaceContainer = card,
            surfaceContainerHigh = cardHigh,
            surfaceContainerHighest = cardHigh,
            outline = lerpC(official.outline, a.primary, (t * 0.7f).coerceIn(0f, 1f)),
            dividerLine = lerpC(official.dividerLine, a.primary, (t * 0.55f).coerceIn(0f, 1f)),
        )
    }
    val colors: Colors
    // 壁纸当背景时页面底色放透明，让壁纸透上来；遮罩交给壁纸层自己画。
    val wp = ThemePrefs.wallpaperPathValue
    val wallpaperActive = remember(wp) { wp.isNotBlank() && java.io.File(wp).exists() }
    colors = if (wallpaperActive) {
        styled.copy(background = styled.background.copy(alpha = 0f))
    } else {
        styled
    }
    val shadowOn = ThemePrefs.fontShadowValue
    val shadowStrength = ThemePrefs.fontShadowStrengthValue

    val density = LocalDensity.current
    val scale = ThemePrefs.fontScaleValue

    // 统一 Miuix 后只保留一条 MiuixTheme 路径：主题/壁纸/字阴影变化只重组主题参数，
    // 不重建下层 AppShell 子树（否则 PlaybackController、push 栈、滚动位置都会被重建）。
    if (scale != 1f) {
        CompositionLocalProvider(
            LocalDensity provides Density(density.density, density.fontScale * scale),
        ) {
            MiuixSurface(colors, shadowOn, shadowStrength, content)
        }
    } else {
        MiuixSurface(colors, shadowOn, shadowStrength, content)
    }
}

/** 把颜色（和可选的字阴影）灌进 MiuixTheme；调用点固定，主题变化不重建内容子树。 */
@Composable
private fun MiuixSurface(
    colors: Colors,
    shadowOn: Boolean,
    shadowStrength: Float,
    content: @Composable () -> Unit,
) {
    // Miuix 的文本走 TextStyles（LocalTextStyles 是 internal，只能从 MiuixTheme 参数灌）：
    // 拿默认档案复制一份、逐项补 shadow，再交给 MiuixTheme，没显式指定样式的文字都会带影子。
    //
    // 观感按「轻投影」来做，而不是「光晕」：
    // - offset 只往下压 1.5px、blur 很小，读起来是一层薄薄的托底，不会出现双边缘（重影）；
    // - 颜色恒为黑，alpha 收到 0.06~0.36，白底上不会把黑字糊成一团；
    // - 只给「标题 / 正文」这些主色文字挂阴影，footnote / button 这类小字和次要灰字不挂，
    //   否则浅灰字后面垫一层影子会直接看不清。
    val base = defaultTextStyles()
    val styles = if (!shadowOn) {
        base
    } else {
        val s = shadowStrength.coerceIn(0f, 1f)
        val shadow = Shadow(
            color = Color.Black.copy(alpha = 0.06f + 0.30f * s),
            offset = Offset(0f, 1.5f),
            blurRadius = 1.0f + 2.5f * s,
        )
        base.copy(
            main = base.main.copy(shadow = shadow),
            paragraph = base.paragraph.copy(shadow = shadow),
            body1 = base.body1.copy(shadow = shadow),
            headline1 = base.headline1.copy(shadow = shadow),
            headline2 = base.headline2.copy(shadow = shadow),
            subtitle = base.subtitle.copy(shadow = shadow),
            title1 = base.title1.copy(shadow = shadow),
            title2 = base.title2.copy(shadow = shadow),
            title3 = base.title3.copy(shadow = shadow),
            title4 = base.title4.copy(shadow = shadow),
        )
    }
    MiuixTheme(colors = colors, textStyles = styles) {
        SyncSystemBarsWithMiuixTheme()
        content()
    }
}

/**
 * 把 miuix 当前主题背景色同步给系统状态栏/导航栏图标明暗和最近任务卡片底色（09）。
 * 在 SideEffect 中读取 [MiuixTheme] 颜色，跟随 App 内浅色/深色/封面取色即时生效，不依赖 Activity 重建。
 */
@Composable
private fun SyncSystemBarsWithMiuixTheme() {
    val surface = MiuixTheme.colorScheme.surface
    val context = LocalContext.current
    SideEffect {
        val activity = context.findActivity() ?: return@SideEffect
        try {
            val isLight = surface.luminance() >= 0.5f
            val controller = WindowCompat.getInsetsController(activity.window, activity.window.decorView)
            controller.isAppearanceLightStatusBars = isLight
            controller.isAppearanceLightNavigationBars = isLight
            updateTaskDescriptionColor(activity, surface.toArgb())
        } catch (_: Exception) {
            // 个别 ROM 禁止后台设置 TaskDescription 时静默降级，不影响主题本身
        }
    }
}

private fun updateTaskDescriptionColor(activity: Activity, colorInt: Int) {
    when {
        Build.VERSION.SDK_INT >= 33 -> updateTaskDescription33(activity, colorInt)
        Build.VERSION.SDK_INT >= 28 -> updateTaskDescription28(activity, colorInt)
        else -> Unit // API 24–27 不公开 TaskDescription 颜色构造，Recents 沿用主题默认 colorPrimary
    }
}

@RequiresApi(33)
private fun updateTaskDescription33(activity: Activity, colorInt: Int) {
    activity.setTaskDescription(
        ActivityManager.TaskDescription.Builder()
            .setPrimaryColor(colorInt)
            .build(),
    )
}

@RequiresApi(28)
@Suppress("DEPRECATION")
private fun updateTaskDescription28(activity: Activity, colorInt: Int) {
    activity.setTaskDescription(ActivityManager.TaskDescription(null, 0, colorInt))
}

private fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
