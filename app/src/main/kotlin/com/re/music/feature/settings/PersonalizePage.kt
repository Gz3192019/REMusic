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
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.re.music.ui.ThemePrefs
import com.re.music.ui.design.Accent
import com.re.music.ui.design.AccentPresets
import com.re.music.ui.design.Insets
import com.re.music.ui.design.Radii
import com.re.music.ui.shell.clearHomeWallpaper
import java.io.File
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Slider
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.ChevronBackward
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

    Column(
        modifier
            .fillMaxSize()
            .background(colors.background),
    ) {
        // ---- 顶栏：返回 + 个性化(titleLarge) + 实时生效 ----
        Row(
            Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .height(56.dp)
                .padding(start = 6.dp, end = Insets.page),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .clickable { onBack() },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = MiuixIcons.ChevronBackward,
                    contentDescription = "返回设置",
                    modifier = Modifier.size(24.dp),
                    tint = colors.onBackground,
                )
            }
            Spacer(Modifier.width(8.dp))
            Text("个性化", fontSize = 22.sp, fontWeight = FontWeight.Bold, color = colors.onBackground)
            Spacer(Modifier.weight(1f))
            Text("实时生效", fontSize = 12.sp, color = tertiary)
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(colors.dividerLine))

        Column(
            Modifier
                .weight(1f)
                .verticalScroll(scroll)
                .padding(bottom = 32.dp),
        ) {
            // 1) 实时预览：种子色大色块 + 语义色小样 + 示例按钮
            SectionCard(title = "实时预览", subtitle = "当前主题派生出的实际颜色，改色即刻可见") {
                Spacer(Modifier.height(12.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier
                            .size(64.dp)
                            .clip(RoundedCornerShape(Radii.md))
                            .background(seedColor)
                            .border(1.dp, colors.outline, RoundedCornerShape(Radii.md)),
                    )
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = ThemePrefs.sourceLabel() + " · #" + hexOf(seedColor),
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            color = colors.onBackground,
                        )
                        Spacer(Modifier.height(3.dp))
                        Text(
                            text = "上面是选中的种子色，下面是它派生出的界面色",
                            fontSize = 11.sp,
                            color = tertiary,
                        )
                    }
                }
                Spacer(Modifier.height(12.dp))
                Row {
                    Swatch(accent.primary, "主色", Modifier.weight(1f))
                    Swatch(accent.soft, "浅色", Modifier.weight(1f))
                    Swatch(accent.deep, "深色", Modifier.weight(1f))
                    Swatch(accent.wash, "底色", Modifier.weight(1f))
                }
                Spacer(Modifier.height(12.dp))
                Box(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(Radii.md))
                        .background(accent.primary)
                        .padding(vertical = 12.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text("示例按钮", fontSize = 13.sp, fontWeight = FontWeight.Medium, color = accent.onPrimary)
                }
            }

            // 2) 明暗模式
            SectionCard(title = "明暗模式", subtitle = "只决定中性色深浅，不重置主题色") {
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("跟随系统", "亮色", "暗色").forEachIndexed { index, label ->
                        ChoiceChip(label, ThemePrefs.modeValue == index, { ThemePrefs.setMode(index) })
                    }
                }
            }

            // 3) 取色来源
            SectionCard(title = "取色来源", subtitle = "自选 / 取图 / 壁纸 / 封面，四种方式随时切") {
                Spacer(Modifier.height(12.dp))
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
                Spacer(Modifier.height(10.dp))
                Text("点「图片 / 系统壁纸」会打开取色；封面色随当前播放曲目自动变。", fontSize = 11.sp, color = tertiary)
            }

            // 4) 自选颜色：HSV 面板 + HEX + 预设
            ColorPickerCard(
                seed = seedColor,
                onPick = { argb -> ThemePrefs.setCustomSeed(argb) },
                context = context,
            )

            // 5) 染色强度：连续滑杆，实时看底色变化
            TintCard()

            // 6) 字体：阴影开关 + 字号滑杆
            FontCard()

            // 7) 主页壁纸：曲库 / 文件夹 / 设置三页共用
            WallpaperCard(onPickHomeWallpaper)
        }
    }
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
    var hue by remember { mutableStateOf(initial[0]) }
    var sat by remember { mutableStateOf(initial[1]) }
    var light by remember { mutableStateOf(initial[2]) }
    var hexText by remember { mutableStateOf(TextFieldValue(hexOf(seed))) }

    fun commit(h: Float, s: Float, l: Float) {
        hue = h
        sat = s
        light = l
        val argb = Accent.hslToColor(h, s, l).toArgb()
        hexText = TextFieldValue(hexOf(Color(argb)))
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

    SectionCard(title = "自选颜色", subtitle = "拖色相条或在色板里点，也能直接输 HEX") {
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
                    value = hexText,
                    onValueChange = { v ->
                        val raw = v.text.filter { it.isDigit() || it in 'a'..'f' || it in 'A'..'F' }.take(6)
                        hexText = TextFieldValue(raw)
                        if (raw.length == 6) commitHex(raw)
                    },
                    singleLine = true,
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

    SectionCard(title = "字体", subtitle = "阴影给壁纸底垫一层影子；字号全站按百分比缩放") {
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
                text = "零偏移柔光晕：亮色模式黑字配白光晕、暗色模式白字配黑光晕，" +
                    "不会有重影。太重会把字边糊掉，40%–50% 一般够用。",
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

    SectionCard(title = "主页壁纸", subtitle = "一张图铺在曲库 / 文件夹 / 设置三页后面") {
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ChoiceChip(if (hasWallpaper) "更换图片" else "选择图片", false, onPick)
            if (hasWallpaper) {
                ChoiceChip("清除壁纸", false, { clearHomeWallpaper() })
            }
        }
        Spacer(Modifier.height(10.dp))
        Text(
            text = if (hasWallpaper) "当前：已设置（${File(path).name}）" else "当前：未设置，仍用主题底色",
            fontSize = 11.5.sp,
            color = if (hasWallpaper) colors.primary else tertiary,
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

@Composable
private fun Swatch(color: Color, label: String, modifier: Modifier = Modifier) {
    val tertiary = MiuixTheme.colorScheme.onBackgroundVariant.copy(alpha = 0.68f)
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.fillMaxWidth().height(38.dp).clip(RoundedCornerShape(Radii.sm)).background(color))
        Spacer(Modifier.height(5.dp))
        Text(label, fontSize = 10.sp, color = tertiary, maxLines = 1)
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
