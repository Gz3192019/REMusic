package com.re.music.feature.settings

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.re.music.ui.ThemePrefs
import com.re.music.ui.design.Accent
import com.re.music.ui.design.AccentPresets
import com.re.music.ui.design.GlassPrefs
import com.re.music.ui.design.ImmersiveSubPage
import com.re.music.ui.design.Insets
import com.re.music.ui.design.LocalSubPageTopInset
import com.re.music.ui.design.Radii
import com.re.music.ui.design.SoftButton
import com.re.music.ui.design.UiStylePrefs
import com.re.music.ui.shell.clearHomeWallpaper
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Slider
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 个性化页：把老设置里「点一下切一档」的主题项换成真正可自定义的调色台。
 *
 * 四块能力：
 * 1) 自选颜色 —— HSV 选色（色相横条 + 饱和度/明度矩形面板）+ HEX 输入 + 预设色板，
 *    拖动/点选即时写 [ThemePrefs.setCustomSeed]（来源自动切到「自选颜色」）；
 * 2) 染色强度 —— 连续滑杆 0..100%，实时看底色染色变化；
 * 3) 明暗模式 / 取色来源 —— 分段按钮直接选，不再循环点；
 * 4) 实时预览 —— 用同一套 [Accent.fromSeed] 派生出 primary/soft/deep/wash，所见即所得。
 *
 * 选色只用标准 Compose Canvas + Slider + BasicTextField，不引第三方取色库。
 */
@Composable
fun PersonalizePage(
    onBack: () -> Unit,
    onPickImage: () -> Unit,
    onPickWallpaper: () -> Unit,
    onPickHomeWallpaper: () -> Unit,
    onPickSplashPoster: () -> Unit = {},
    /** 播放页大封面形状：0 默认 / 1 圆角矩形 / 2 圆形（从设置页「外观」并入）。 */
    coverShape: Int = 0,
    onSelectCoverShape: (Int) -> Unit = {},
    progressGlow: Boolean,
    onToggleProgressGlow: (Boolean) -> Unit,
    coverFlip: Boolean,
    onToggleCoverFlip: (Boolean) -> Unit,
    immersiveCover: Boolean,
    onToggleImmersiveCover: (Boolean) -> Unit,
    miniLyric: Boolean,
    onToggleMiniLyric: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MiuixTheme.colorScheme
    val tertiary = colors.onBackgroundVariant.copy(alpha = 0.68f)
    val scroll = rememberScrollState()
    val context = LocalContext.current

    // 直接读 ThemePrefs 的 Compose State 字段：改色后自动重组，刷新下面所有派生色。
    val seedColor = ThemePrefs.seedColor()
    val isDark = ThemePrefs.modeValue == 2 ||
        (ThemePrefs.modeValue == 0 && isSystemInDarkTheme())
    val accent = Accent.fromSeed(seedColor, isDark)

    // 「自定义颜色」默认收起：HSV 面板是最占地方的一块，展开才显示
    var colorOpen by remember { mutableStateOf(false) }

    ImmersiveSubPage(
        title = "个性化",
        onBack = onBack,
        modifier = modifier,
    ) {
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(scroll)
                .padding(bottom = 32.dp),
        ) {
            // 顶部留白跟着顶栏高度走：内容往上滚时才会进到玻璃带后面
            Spacer(Modifier.fillMaxWidth().height(LocalSubPageTopInset.current))

            // 0) 顶部摘要：一行看完当前主题（种子色 + 派生四色）
            ThemeSummaryCard(seed = seedColor, accent = accent)

            GroupLabel("配色")

            // 1) 明暗与取色合并成一张卡：两段式，少一张卡就少一分杂乱
            SectionCard(title = "明暗与取色", subtitle = "明暗只决定深浅，取色只决定色相，互不重置") {
                Spacer(Modifier.height(12.dp))
                Text("明暗", fontSize = 11.5.sp, color = tertiary)
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("跟随系统", "亮色", "暗色").forEachIndexed { index, label ->
                        ChoiceChip(label, ThemePrefs.modeValue == index, { ThemePrefs.setMode(index) })
                    }
                }
                Spacer(Modifier.height(14.dp))
                Text("取色", fontSize = 11.5.sp, color = tertiary)
                Spacer(Modifier.height(8.dp))
                val sources = listOf("自选颜色", "图片", "系统壁纸", "跟随封面")
                val codes = listOf(4, 2, 3, 1)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    sources.forEachIndexed { index, label ->
                        ChoiceChip(label, ThemePrefs.sourceValue == codes[index], {
                            when (codes[index]) {
                                2 -> onPickImage()
                                3 -> onPickWallpaper()
                                else -> ThemePrefs.setSource(codes[index])
                            }
                        })
                    }
                }
                Spacer(Modifier.height(8.dp))
                Text("点「图片 / 系统壁纸」会打开取色；封面色随当前播放曲目自动变。", fontSize = 11.sp, color = tertiary)
            }

            // 2) 自定义颜色：默认收起，点开才铺整块 HSV 面板（它是最占地方的一坨）
            SectionCard(
                title = "自定义颜色",
                subtitle = if (colorOpen) "拖色相条 / 色板取点 / 直接输 HEX" else "手动调色、HEX 与快捷色板，默认收起",
            ) {
                Spacer(Modifier.height(10.dp))
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(Radii.sm))
                        .clickable { colorOpen = !colorOpen }
                        .padding(vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = if (colorOpen) "收起调色板" else "展开调色板",
                        fontSize = 13.sp,
                        color = colors.primary,
                        modifier = Modifier.weight(1f),
                    )
                    Text(text = if (colorOpen) "︿" else "﹀", fontSize = 14.sp, color = colors.primary)
                }
            }
            if (colorOpen) {
                ColorPickerCard(
                    seed = seedColor,
                    onPick = { argb -> ThemePrefs.setCustomSeed(argb) },
                    context = context,
                )
            }

            // 3) 染色强度：连续滑杆，实时看底色变化
            TintCard()

            // 3.5) 材质与底栏：玻璃可选 + 底栏三预设自定义（统一进 Miuix，不再藏在双风格里）
            GroupLabel("材质与底栏")
            GlassMaterialCard()
            NavBarCard()

            // 4) 字体：阴影开关 + 字号滑杆
            GroupLabel("字体")
            FontCard()

            // 5) 主页壁纸：曲库 / 文件夹 / 设置三页共用
            GroupLabel("背景")
            WallpaperCard(onPickHomeWallpaper)
            SplashPosterCard(onPickSplashPoster)

            // 6) 播放页大封面形状：从设置页「播放」组并进来，同属外观个性化
            GroupLabel("封面")
            CoverShapeCard(current = coverShape, onPick = onSelectCoverShape)
            Spacer(Modifier.height(8.dp))
            SectionCard(
                title = "封面翻转",
                subtitle = "切歌和长按更换封面时的封面过渡方式",
            ) {
                Spacer(Modifier.height(8.dp))
                PlaybackSwitchRow(
                    title = "3D 翻转动画",
                    subtitle = "开启后支持快速切歌折返；关闭后改为淡入淡出",
                    checked = coverFlip,
                    onCheckedChange = onToggleCoverFlip,
                )
            }
            Spacer(Modifier.height(8.dp))
            SectionCard(
                title = "沉浸封面",
                subtitle = "封面满屏出血铺底并向边缘羽化，开启时切歌自动用淡入淡出",
            ) {
                Spacer(Modifier.height(8.dp))
                PlaybackSwitchRow(
                    title = "沉浸封面形态",
                    subtitle = "竖屏上下羽化、手机横屏左出血右羽化；小窗与平板分栏自动不叠加",
                    checked = immersiveCover,
                    onCheckedChange = onToggleImmersiveCover,
                )
            }

            // 7) 播放页进度辉光与底部播放栏单行歌词（第 5.1 口，不做歌词翻译）
            GroupLabel("播放栏与进度")
            SectionCard(
                title = "进度辉光与播放栏歌词",
                subtitle = "播放页进度条光晕与胶囊副标题歌词，仅显示原文单行",
            ) {
                Spacer(Modifier.height(12.dp))
                PlaybackSwitchRow(
                    title = "进度条辉光",
                    subtitle = "播放头柔光与已播段外发光，拖动时增强",
                    checked = progressGlow,
                    onCheckedChange = onToggleProgressGlow,
                )
                Spacer(Modifier.height(10.dp))
                PlaybackSwitchRow(
                    title = "播放栏歌词",
                    subtitle = "底部播放条第二行显示正在唱的歌词，无词时显示歌手",
                    checked = miniLyric,
                    onCheckedChange = onToggleMiniLyric,
                )
            }
        }
    }
}

@Composable
private fun PlaybackSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, style = MiuixTheme.textStyles.body1, color = colors.onBackground)
            Spacer(Modifier.height(2.dp))
            Text(text = subtitle, style = MiuixTheme.textStyles.body2, color = colors.onBackgroundVariant)
        }
        Spacer(Modifier.width(12.dp))
        top.yukonga.miuix.kmp.basic.Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
        )
    }
}

/** 玻璃材质：全局玻璃开关 + 毛玻璃卡片开关，统一进 Miuix 后由用户自己选择。 */
@Composable
private fun GlassMaterialCard() {
    val colors = MiuixTheme.colorScheme
    val tertiary = colors.onBackgroundVariant.copy(alpha = 0.68f)
    SectionCard(
        title = "玻璃材质",
        subtitle = "顶栏 / 底栏 / 播放条 / 卡片共用；关闭全局玻璃开关则全部退回实色",
    ) {
        Spacer(Modifier.height(12.dp))
        PlaybackSwitchRow(
            title = "全局玻璃效果",
            subtitle = "关闭后顶栏、底栏、播放条与弹层不再模糊采样，全部退回实色",
            checked = GlassPrefs.enabledValue,
            onCheckedChange = { GlassPrefs.setEnabled(it) },
        )
        Spacer(Modifier.height(10.dp))
        PlaybackSwitchRow(
            title = "毛玻璃卡片",
            subtitle = "卡片与弹层叠加纯绘制玻璃渐变（不使用实时着色器，避免部分机型闪退）",
            checked = GlassPrefs.cardGlassValue,
            onCheckedChange = { GlassPrefs.setCardGlass(it) },
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = "全局模糊度、透明度与材质样张可在 设置 → 玻璃实验室 里继续调整；底栏参数在下面单独设置。",
            fontSize = 11.sp,
            color = tertiary,
            lineHeight = 16.sp,
        )
    }
}

/** 底栏三预设 + 各自参数：液态折射 / 磨砂玻璃 / 实色。 */
@Composable
private fun NavBarCard() {
    val colors = MiuixTheme.colorScheme
    val tertiary = colors.onBackgroundVariant.copy(alpha = 0.68f)
    val style = GlassPrefs.navBarStyleValue
    SectionCard(
        title = "底栏风格",
        subtitle = "三种预设各自保存参数，切换即时生效",
    ) {
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(
                com.re.music.ui.design.GlassMath.NAV_LIQUID to "液态折射",
                com.re.music.ui.design.GlassMath.NAV_FROSTED to "磨砂玻璃",
                com.re.music.ui.design.GlassMath.NAV_SOLID to "实色",
            ).forEach { (value, label) ->
                ChoiceChip(label, style == value, { GlassPrefs.setNavBarStyle(value) })
            }
        }
        Spacer(Modifier.height(12.dp))
        when (style) {
            com.re.music.ui.design.GlassMath.NAV_LIQUID -> {
                ParamSlider(
                    label = "折射高度",
                    value = GlassPrefs.navLensHeightValue,
                    range = com.re.music.ui.design.GlassMath.MIN_NAV_LENS_HEIGHT..
                        com.re.music.ui.design.GlassMath.MAX_NAV_LENS_HEIGHT,
                    valueText = "${GlassPrefs.navLensHeightValue.toInt()}dp",
                    onValueChange = { GlassPrefs.setLensHeight(it) },
                )
                ParamSlider(
                    label = "折射强度",
                    value = GlassPrefs.navLensAmountValue,
                    range = com.re.music.ui.design.GlassMath.MIN_NAV_LENS_AMOUNT..
                        com.re.music.ui.design.GlassMath.MAX_NAV_LENS_AMOUNT,
                    valueText = "${GlassPrefs.navLensAmountValue.toInt()}dp",
                    onValueChange = { GlassPrefs.setLensAmount(it) },
                )
                ParamSlider(
                    label = "色散",
                    value = GlassPrefs.navLensChromaticValue,
                    range = 0f..0.6f,
                    valueText = "%.2f".format(GlassPrefs.navLensChromaticValue),
                    onValueChange = { GlassPrefs.setLensChromatic(it) },
                )
                Text(
                    text = "液态折射：清透水透镜底板 + 拖动时的水滴折射指示；折射高度与强度越大，边缘弯折越明显。",
                    fontSize = 11.sp,
                    color = tertiary,
                    lineHeight = 16.sp,
                )
            }
            com.re.music.ui.design.GlassMath.NAV_FROSTED -> {
                ParamSlider(
                    label = "雾度",
                    value = GlassPrefs.navFrostBlurValue,
                    range = 0f..com.re.music.ui.design.GlassMath.MAX_BLUR,
                    valueText = "${GlassPrefs.navFrostBlurValue.toInt()}dp",
                    onValueChange = { GlassPrefs.setFrostBlur(it) },
                )
                val transparency = 1f - GlassPrefs.navFrostOpacityValue
                ParamSlider(
                    label = "透明度",
                    value = transparency,
                    range = 0f..1f,
                    valueText = "${(transparency * 100).toInt()}%",
                    onValueChange = { GlassPrefs.setFrostOpacity(1f - it) },
                )
                Text(
                    text = "磨砂玻璃：乳白模糊底板 + 纯色指示块；雾度越高背后越糊，透明度越高背后内容透得越清楚。",
                    fontSize = 11.sp,
                    color = tertiary,
                    lineHeight = 16.sp,
                )
            }
            else -> {
                PlaybackSwitchRow(
                    title = "跟随主题色",
                    subtitle = "开启后底栏底色混入一点当前主题色；关闭使用卡片表面色",
                    checked = GlassPrefs.navSolidTintValue,
                    onCheckedChange = { GlassPrefs.setNavSolidTint(it) },
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "实色：不挂模糊与采样，最省电也最稳；颜色会跟随当前亮/暗主题与主题色自动变化。",
                    fontSize = 11.sp,
                    color = tertiary,
                    lineHeight = 16.sp,
                )
            }
        }
    }
}

@Composable
private fun ParamSlider(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    valueText: String,
    onValueChange: (Float) -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            fontSize = 12.sp,
            color = colors.onBackgroundVariant,
            modifier = Modifier.width(64.dp),
        )
        Slider(
            value = value,
            onValueChange = onValueChange,
            valueRange = range,
            modifier = Modifier.weight(1f),
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text = valueText,
            fontSize = 11.5.sp,
            color = colors.primary,
            modifier = Modifier.width(48.dp),
        )
    }
}

/** 封面形状三选一（默认 / 圆角矩形 / 圆形），只影响播放页大封面。 */
@Composable
private fun CoverShapeCard(current: Int, onPick: (Int) -> Unit) {
    SectionCard(title = "播放页封面形状", subtitle = "只影响播放页大封面，切歌立即生效") {
        Spacer(Modifier.height(12.dp))
        val options = listOf(
            0 to ("默认" to "保留专辑图原比例"),
            1 to ("圆角矩形" to "方形裁切，小圆角"),
            2 to ("圆形" to "圆形裁切，唱片样"),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            options.forEach { (value, pair) ->
                ChoiceChip(pair.first, current == value, { onPick(value) })
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = options.firstOrNull { it.first == current }?.second?.second ?: "",
            fontSize = 11.sp,
            color = MiuixTheme.colorScheme.onBackgroundVariant.copy(alpha = 0.68f),
        )
    }
}

/** HEX 输入过滤：只留十六进制字符、最多 6 位（对齐旧 onValueChange 的 filter + take(6)）。 */
private val HexColorInputTransformation = InputTransformation {
    val raw = asCharSequence().toString()
    val filtered = raw.filter { it.isDigit() || it in 'a'..'f' || it in 'A'..'F' }.take(6)
    if (filtered != raw) replace(0, length, filtered)
}

/** 自定义 HSV 选色卡：色相横条 + 饱和度/明度面板 + HEX 输入 + 预设色板。 */
@Composable
private fun ColorPickerCard(
    seed: Color,
    onPick: (Int) -> Unit,
    context: Context,
) {
    val colors = MiuixTheme.colorScheme
    val tertiary = colors.onBackgroundVariant.copy(alpha = 0.68f)

    // 用 HSL 存当前编辑值；进入时用种子色初始化。拖动任意控件即写回种子。
    val initial = remember { Accent.colorToHsl(seed) }
    // 种子是无彩色（白/灰/黑）时 colorToHsl 给出 0°，直接拿来当初始色相，
    // 整个色板会一片红；这种情况退回品牌蓝的色相，至少用户看到的是正常色板。
    val initialHue = remember {
        if (initial[1] < 0.08f) Accent.colorToHsl(Accent.BRAND_SEED)[0] else initial[0]
    }
    var hue by remember { mutableStateOf(initialHue) }
    var sat by remember { mutableStateOf(initial[1]) }
    var light by remember { mutableStateOf(initial[2]) }
    // v-1.0.56：HEX 输入改用 TextFieldState（TextFieldValue 版 BasicTextField 已弃用）
    val hexField = rememberTextFieldState(hexOf(seed))

    fun commit(h: Float, s: Float, l: Float) {
        hue = h
        sat = s
        light = l
        val argb = Accent.hslToColor(h, s, l).toArgb()
        hexField.setTextAndPlaceCursorAtEnd(hexOf(Color(argb)))
        onPick(argb)
    }

    fun commitHex(text: String) {
        val parsed = parseHex(text) ?: return
        val hsl = Accent.colorToHsl(parsed)
        // 灰/白/黑这类无彩色算出 hue=0，别拿它覆盖当前色相：
        // 否则用户拉到白色再动一下面板，整个色板会被 0° 的红色重新染一遍。
        if (hsl[1] > 0.02f && hsl[2] in 0.02f..0.98f) hue = hsl[0]
        sat = hsl[1]
        light = hsl[2]
        onPick(parsed.toArgb())
    }

    // 输入满 6 位且与当前色不同 → 提交；由滑杆/色板写回的 6 位 HEX 与当前色相同，不会重复提交
    LaunchedEffect(hexField) {
        snapshotFlow { hexField.text.toString() }.collect { raw ->
            if (raw.length == 6 && raw != hexOf(Accent.hslToColor(hue, sat, light))) commitHex(raw)
        }
    }

    SectionCard(title = "调色板", subtitle = "拖色相条或在色板里点，也能直接输 HEX") {
        Spacer(Modifier.height(12.dp))

        // 色相横条：0..360 度渐变，点击/拖动取色相
        HueBar(hue = hue, onHue = { commit(it, sat, light) })
        Spacer(Modifier.height(12.dp))

        // 饱和度 × 明度面板：横轴饱和度、纵轴明度（上亮下暗）
        SVPanel(
            hue = hue,
            saturation = sat,
            lightness = light,
            onPick = { s, l -> commit(hue, s, l) },
        )
        Spacer(Modifier.height(12.dp))

        // 三个滑杆：色相 / 饱和度 / 明度
        PickerSlider("色相", hue, 0f, 359f, "${hue.toInt()}°") { commit(it, sat, light) }
        PickerSlider("饱和", sat, 0f, 1f, "${(sat * 100).toInt()}%") { commit(hue, it, light) }
        PickerSlider("明度", light, 0f, 1f, "${(light * 100).toInt()}%") { commit(hue, sat, it) }
        Spacer(Modifier.height(10.dp))

        // HEX 输入 + 复制
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("HEX", fontSize = 12.sp, color = tertiary)
            Spacer(Modifier.width(10.dp))
            Box(
                Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(Radii.sm))
                    .background(colors.surfaceVariant)
                    .padding(horizontal = 12.dp, vertical = 8.dp),
            ) {
                BasicTextField(
                    state = hexField,
                    inputTransformation = HexColorInputTransformation,
                    lineLimits = TextFieldLineLimits.SingleLine,
                    textStyle = TextStyle(color = colors.onBackground, fontSize = 14.sp),
                    cursorBrush = SolidColor(colors.primary),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            Spacer(Modifier.width(8.dp))
            Box(
                Modifier
                    .clip(RoundedCornerShape(Radii.sm))
                    .background(colors.surfaceVariant)
                    .clickable {
                        val text = hexOf(Accent.hslToColor(hue, sat, light))
                        val cb = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        cb.setPrimaryClip(ClipData.newPlainText("color", text))
                        Toast.makeText(context, "已复制 $text", Toast.LENGTH_SHORT).show()
                    }
                    .padding(horizontal = 12.dp, vertical = 9.dp),
            ) {
                Text("复制", fontSize = 12.sp, color = colors.primary)
            }
        }
        Spacer(Modifier.height(12.dp))

        // 预设色板：点一下即套用
        Text("快捷色板", fontSize = 11.5.sp, color = tertiary)
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            AccentPresets.all.forEach { preset ->
                val selected = colorDistance(preset.seed, Accent.hslToColor(hue, sat, light)) < 0.02f
                Box(
                    Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(preset.seed)
                        .then(if (selected) Modifier.border(2.dp, colors.onBackground, CircleShape) else Modifier)
                        .clickable {
                            val hsl = Accent.colorToHsl(preset.seed)
                            commit(hsl[0], hsl[1], hsl[2])
                        },
                )
            }
        }
        Spacer(Modifier.height(10.dp))
        Text(
            text = "提示：品牌蓝是默认色，配合染色强度 0% 会保持澎湃OS 原配色；想整屏带色就把染色强度拉高。",
            fontSize = 11.sp,
            color = tertiary,
            lineHeight = 16.sp,
        )
    }
}

/** 染色强度：连续滑杆 + 实时说明，写 ThemePrefs.setTint。 */@Composable
private fun TintCard() {
    val colors = MiuixTheme.colorScheme
    val tertiary = colors.onBackgroundVariant.copy(alpha = 0.68f)

    SectionCard(title = "染色强度", subtitle = "越大，界面底色越带主题色相") {
        Spacer(Modifier.height(12.dp))
        val tint = ThemePrefs.tintValue
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("0%", fontSize = 11.sp, color = tertiary)
            Spacer(Modifier.width(8.dp))
            Slider(
                value = tint,
                onValueChange = { ThemePrefs.setTint(it) },
                valueRange = 0f..1f,
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(8.dp))
            Text("${(tint * 100).toInt()}%", fontSize = 12.sp, color = colors.primary)
        }
        Spacer(Modifier.height(10.dp))
        Text(
            text = when {
                tint <= 0.001f -> "当前：只有按钮/图标等控件带色，底色保持中性（最清爽）"
                tint < 0.35f -> "当前：轻微染色，底色隐约透出色相"
                tint < 0.7f -> "当前：中度染色，整屏能明显看出主题色"
                else -> "当前：强染色，整屏底色饱和地带上主题色相"
            },
            fontSize = 11.sp,
            color = tertiary,
            lineHeight = 16.sp,
        )
    }
}

/**
 * 字体：阴影开关（壁纸上更好读）+ 全站字号滑杆。
 * 两者都只写 ThemePrefs，RemusicTheme 里统一灌给 Miuix 的 Density / TextStyles，
 * 所以不重启就全站生效。
 */
@Composable
private fun FontCard() {
    val colors = MiuixTheme.colorScheme
    val tertiary = colors.onBackgroundVariant.copy(alpha = 0.68f)
    val shadowOn = ThemePrefs.fontShadowValue

    SectionCard(
        title = "字体",
        subtitle = "阴影给壁纸底垫一层影子；字号全站按百分比缩放",
    ) {
        Spacer(Modifier.height(12.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("字体阴影", fontSize = 13.sp, color = colors.onBackground)
                Spacer(Modifier.height(2.dp))
                Text(
                    text = if (shadowOn) "开启：零偏移柔光晕，按明暗自适应颜色" else "关闭：纯色文字，最干净",
                    fontSize = 11.sp,
                    color = tertiary,
                )
            }
            ChoiceChip("关闭", !shadowOn, { ThemePrefs.setFontShadow(false) })
            Spacer(Modifier.width(8.dp))
            ChoiceChip("开启", shadowOn, { ThemePrefs.setFontShadow(true) })
        }
        if (shadowOn) {
            Spacer(Modifier.height(12.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("强度", fontSize = 11.5.sp, color = colors.onBackgroundVariant, modifier = Modifier.width(34.dp))
                Slider(
                    value = ThemePrefs.fontShadowStrengthValue,
                    onValueChange = { ThemePrefs.setFontShadowStrength(it) },
                    valueRange = 0f..1f,
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = ThemePrefs.fontShadowStrengthLabel(),
                    fontSize = 11.sp,
                    color = colors.primary,
                    modifier = Modifier.width(44.dp),
                )
            }
            Spacer(Modifier.height(4.dp))
            Text(
                text = "文字下方 1.5px 的淡投影，只挂在标题与正文上；小字和灰色副标题不挂，" +
                    "避免发虚。太重会把字边糊掉，40%–50% 一般够用。",
                fontSize = 11.sp,
                color = tertiary,
                lineHeight = 16.sp,
            )
        }
        Spacer(Modifier.height(14.dp))

        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("字号", fontSize = 11.5.sp, color = colors.onBackgroundVariant, modifier = Modifier.width(34.dp))
            Slider(
                value = ThemePrefs.fontScaleValue,
                onValueChange = { ThemePrefs.setFontScale(it) },
                valueRange = 0.85f..1.30f,
                // 8 个中间档 → 0.05 一档，刚好 85 / 90 / … / 130
                steps = 8,
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = ThemePrefs.fontScaleLabel(),
                fontSize = 11.sp,
                color = colors.primary,
                modifier = Modifier.width(44.dp),
            )
        }
        Spacer(Modifier.height(10.dp))
        // 就地预览：这一段跟着字号/阴影一起变，不用跑去别的页面看
        Box(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(Radii.md))
                .background(colors.surfaceVariant)
                .padding(horizontal = 14.dp, vertical = 12.dp),
        ) {
            Text(
                text = "示例：夜里听歌，别把音量开太大",
                fontSize = 15.sp,
                color = colors.onBackground,
            )
        }
        Spacer(Modifier.height(8.dp))
        Text("字号 85%–130%，系统字体缩放会再叠一层。", fontSize = 11.sp, color = tertiary)
    }
}

/** 主页壁纸：曲库 / 文件夹 / 设置三页共用一张图，模糊与遮罩可调。 */
@Composable
private fun WallpaperCard(onPick: () -> Unit) {
    val colors = MiuixTheme.colorScheme
    val tertiary = colors.onBackgroundVariant.copy(alpha = 0.68f)
    val path = ThemePrefs.wallpaperPathValue
    val hasWallpaper = path.isNotBlank()

    SectionCard(title = "主页壁纸", subtitle = "一张图铺在曲库 / 发现 / 我的三页后面") {
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ChoiceChip(if (hasWallpaper) "更换图片" else "选择图片", false, onPick)
            if (hasWallpaper) {
                ChoiceChip("清除壁纸", false, { clearHomeWallpaper() })
            }
        }
        Spacer(Modifier.height(10.dp))
        Text(
            text = if (hasWallpaper) "当前：已设置（${path.substringAfterLast('/')}）" else "当前：未设置，仍用主题底色",
            fontSize = 11.5.sp,
            color = if (hasWallpaper) colors.primary else tertiary,
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = "选图后会先进裁切预览：单指拖动、双指缩放，点「使用这张」才生效。",
            fontSize = 11.sp,
            color = tertiary,
            lineHeight = 16.sp,
        )
        if (hasWallpaper) {
            Spacer(Modifier.height(14.dp))
            PickerSlider(
                label = "模糊",
                value = ThemePrefs.wallpaperBlurValue,
                from = 0f,
                to = 40f,
                readout = "${ThemePrefs.wallpaperBlurValue.toInt()}dp",
            ) { ThemePrefs.setWallpaperBlur(it) }
            PickerSlider(
                label = "遮罩",
                value = ThemePrefs.wallpaperScrimValue * 100f,
                from = 0f,
                to = 100f,
                readout = "${(ThemePrefs.wallpaperScrimValue * 100).toInt()}%",
            ) { ThemePrefs.setWallpaperScrim(it / 100f) }
            Spacer(Modifier.height(4.dp))
            Text(
                text = "模糊 18dp、遮罩 55% 是默认档：能看出图，正文也还清楚。" +
                    "暗色模式压黑、亮色模式压白。Android 12 以下不支持模糊，只有遮罩。",
                fontSize = 11.sp,
                color = tertiary,
                lineHeight = 16.sp,
            )
        }
    }
}

/** 开屏海报：冷启动全屏展示，首次免责声明直接浮在这张海报上。 */
@Composable
private fun SplashPosterCard(onPick: () -> Unit) {
    val colors = MiuixTheme.colorScheme
    val tertiary = colors.onBackgroundVariant.copy(alpha = 0.68f)
    val enabled = ThemePrefs.splashPosterEnabledValue
    val path = ThemePrefs.splashPosterPathValue
    val hasPoster = path.isNotBlank()
    val hasWallpaper = ThemePrefs.wallpaperPathValue.isNotBlank()
    val duration = ThemePrefs.splashDurationMsValue

    SectionCard(title = "开屏海报", subtitle = "冷启动全屏展示；首次免责声明会直接浮在海报上") {
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ChoiceChip("开启", enabled, { ThemePrefs.setSplashPosterEnabled(true) })
            ChoiceChip("关闭", !enabled, { ThemePrefs.setSplashPosterEnabled(false) })
        }
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ChoiceChip(if (hasPoster) "更换图片" else "选择图片", false, onPick)
            if (hasPoster) {
                ChoiceChip("清除图片", false, { ThemePrefs.clearSplashPoster() })
            }
        }
        Spacer(Modifier.height(10.dp))
        Text(
            text = when {
                hasPoster -> "当前：自定义图片（${path.substringAfterLast('/')}）"
                hasWallpaper -> "当前：未设自定义图，沿用主页壁纸"
                else -> "当前：未设置，使用内置鎏光背景"
            },
            fontSize = 11.5.sp,
            color = if (hasPoster) colors.primary else tertiary,
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = "选图后同样先裁切预览；关闭开屏不影响首次说明，说明确认完才进入。",
            fontSize = 11.sp,
            color = tertiary,
            lineHeight = 16.sp,
        )
        if (enabled) {
            Spacer(Modifier.height(14.dp))
            PickerSlider(
                label = "展示时长",
                value = duration.toFloat(),
                from = 800f,
                to = 3000f,
                readout = "${duration / 1000f} s",
            ) { ThemePrefs.setSplashPosterDuration(it.toInt()) }
            Spacer(Modifier.height(4.dp))
            Text(
                text = "800ms–3000ms，默认 1.5 秒；右上角可随时跳过。",
                fontSize = 11.sp,
                color = tertiary,
                lineHeight = 16.sp,
            )
        }
    }
}

/** 色相横条：0..359 度彩虹，点击/拖动取 hue。 */
@Composable
private fun HueBar(hue: Float, onHue: (Float) -> Unit) {
    Box(
        Modifier
            .fillMaxWidth()
            .height(36.dp)
            .clip(RoundedCornerShape(Radii.sm))
            .pointerInput(Unit) {
                detectDragGestures(
                    onDragStart = { offset ->
                        onHue(((offset.x / size.width).coerceIn(0f, 1f)) * 359f)
                    },
                    onDrag = { change, _ ->
                        onHue(((change.position.x / size.width).coerceIn(0f, 1f)) * 359f)
                    },
                )
            },
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val steps = 72
            val w = size.width / steps
            for (i in 0 until steps) {
                val deg = i * 360f / steps
                drawRect(
                    color = Accent.hslToColor(deg, 1f, 0.5f),
                    topLeft = Offset(i * w, 0f),
                    size = Size(w + 1f, size.height),
                )
            }
            val x = (hue / 359f * size.width).coerceIn(0f, size.width)
            drawCircle(
                color = Color.White,
                radius = 10.dp.toPx(),
                center = Offset(x, size.height / 2),
                style = Stroke(width = 3.dp.toPx()),
            )
            drawCircle(color = Color.White, radius = 2.dp.toPx(), center = Offset(x, size.height / 2))
        }
    }
}

/** 饱和度（横）× 明度（纵）面板：上亮下暗、左灰右纯。 */
@Composable
private fun SVPanel(
    hue: Float,
    saturation: Float,
    lightness: Float,
    onPick: (Float, Float) -> Unit,
) {
    val outline = MiuixTheme.colorScheme.outline
    Box(
        Modifier
            .fillMaxWidth()
            .height(150.dp)
            .clip(RoundedCornerShape(Radii.sm))
            .border(1.dp, outline, RoundedCornerShape(Radii.sm))
            .pointerInput(Unit) {
                detectDragGestures(
                    onDragStart = { offset ->
                        onPick(
                            (offset.x / size.width).coerceIn(0f, 1f),
                            (1f - offset.y / size.height).coerceIn(0f, 1f),
                        )
                    },
                    onDrag = { change, _ ->
                        onPick(
                            (change.position.x / size.width).coerceIn(0f, 1f),
                            (1f - change.position.y / size.height).coerceIn(0f, 1f),
                        )
                    },
                )
            },
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val cols = 40
            val rows = 24
            val cw = size.width / cols
            val ch = size.height / rows
            for (x in 0 until cols) {
                val s = x.toFloat() / (cols - 1)
                for (y in 0 until rows) {
                    val l = 1f - y.toFloat() / (rows - 1)
                    drawRect(
                        color = Accent.hslToColor(hue, s, l),
                        topLeft = Offset(x * cw, y * ch),
                        size = Size(cw + 1f, ch + 1f),
                    )
                }
            }
            val px = (saturation * size.width).coerceIn(0f, size.width)
            val py = ((1f - lightness) * size.height).coerceIn(0f, size.height)
            drawCircle(color = Color.White, radius = 9.dp.toPx(), center = Offset(px, py), style = Stroke(3.dp.toPx()))
            drawCircle(color = Color.Black, radius = 2.dp.toPx(), center = Offset(px, py))
        }
    }
}

/** 选色用滑杆：左标签 + 中滑杆 + 右读数。 */
@Composable
private fun PickerSlider(
    label: String,
    value: Float,
    from: Float,
    to: Float,
    readout: String,
    onValue: (Float) -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, fontSize = 11.5.sp, color = colors.onBackgroundVariant, modifier = Modifier.width(34.dp))
        Slider(
            value = value.coerceIn(from, to),
            onValueChange = onValue,
            valueRange = from..to,
            modifier = Modifier.weight(1f),
        )
        Spacer(Modifier.width(8.dp))
        Text(readout, fontSize = 11.sp, color = colors.primary, modifier = Modifier.width(44.dp))
    }
    Spacer(Modifier.height(4.dp))
}

/** 分组小标题：把「配色 / 字体 / 背景」三段隔开，别让卡片糊成一坨。 */
@Composable
private fun GroupLabel(text: String) {
    Text(
        text = text,
        fontSize = 12.sp,
        fontWeight = FontWeight.Medium,
        color = MiuixTheme.colorScheme.onBackgroundVariant.copy(alpha = 0.6f),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = Insets.page)
            .padding(top = 18.dp, bottom = 4.dp),
    )
}

/** 顶部摘要：一行看完当前主题，替代原来那块占半屏的大预览。 */
@Composable
private fun ThemeSummaryCard(seed: Color, accent: Accent) {
    val colors = MiuixTheme.colorScheme
    val tertiary = colors.onBackgroundVariant.copy(alpha = 0.68f)
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = Insets.page)
            .padding(top = 10.dp)
            .clip(RoundedCornerShape(Radii.lg))
            .background(colors.surface)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(34.dp)
                .clip(RoundedCornerShape(Radii.sm))
                .background(seed)
                .border(1.dp, colors.outline, RoundedCornerShape(Radii.sm)),
        )
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = ThemePrefs.sourceLabel() + " · #" + hexOf(seed),
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                color = colors.onBackground,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = ThemePrefs.modeLabel() + " · 染色 " + ThemePrefs.tintLabel(),
                fontSize = 11.sp,
                color = tertiary,
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(accent.primary, accent.soft, accent.deep, accent.wash).forEach { c ->
                Box(Modifier.size(14.dp).clip(CircleShape).background(c))
            }
        }
    }
}

@Composable
private fun SectionCard(
    title: String,
    subtitle: String,
    content: @Composable () -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    val tertiary = colors.onBackgroundVariant.copy(alpha = 0.68f)
    if (UiStylePrefs.isMiuix()) {
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 6.dp),
            cornerRadius = 16.dp,
            insideMargin = PaddingValues(16.dp),
        ) {
            Text(text = title, style = MiuixTheme.textStyles.title4, color = colors.onBackground)
            Spacer(Modifier.height(2.dp))
            Text(text = subtitle, style = MiuixTheme.textStyles.body2, color = colors.onBackgroundVariant)
            content()
        }
        return
    }
    Column(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = Insets.page)
            .padding(top = 10.dp)
            .clip(RoundedCornerShape(Radii.lg))
            .background(colors.surface)
            .padding(start = 16.dp, top = 14.dp, end = 16.dp, bottom = 14.dp),
    ) {
        Text(text = title, fontSize = 16.sp, fontWeight = FontWeight.Medium, color = colors.onBackground)
        Spacer(Modifier.height(2.dp))
        Text(text = subtitle, fontSize = 11.5.sp, color = tertiary)
        content()
    }
}

@Composable
private fun ChoiceChip(label: String, selected: Boolean, onClick: () -> Unit) {
    val colors = MiuixTheme.colorScheme
    if (UiStylePrefs.isMiuix()) {
        Button(
            onClick = onClick,
            cornerRadius = 12.dp,
            minHeight = 32.dp,
            minWidth = 0.dp,
            insideMargin = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
            colors = if (selected) ButtonDefaults.buttonColorsPrimary() else ButtonDefaults.buttonColors(),
        ) {
            Text(
                text = label,
                fontSize = 12.sp,
                fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
                maxLines = 1,
            )
        }
        return
    }
    Box(
        Modifier
            .clip(RoundedCornerShape(50))
            .background(if (selected) colors.primary else colors.surfaceVariant)
            .clickable { onClick() }
            .padding(horizontal = 12.dp, vertical = 6.dp),
    ) {
        Text(
            text = label,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            color = if (selected) colors.onPrimary else colors.onBackgroundVariant,
            maxLines = 1,
        )
    }
}

// ---------- 小工具 ----------

/** #RRGGBB（不含 alpha）。 */
private fun hexOf(color: Color): String = "%06X".format(color.toArgb() and 0xFFFFFF)

/** 解析 RRGGBB → Color（不透明）。 */
private fun parseHex(text: String): Color? {
    if (text.length != 6) return null
    val v = text.toLongOrNull(16) ?: return null
    return Color(0xFF000000L or v)
}

private fun colorDistance(a: Color, b: Color): Float {
    val dr = a.red - b.red
    val dg = a.green - b.green
    val db = a.blue - b.blue
    return kotlin.math.sqrt(dr * dr + dg * dg + db * db)
}
