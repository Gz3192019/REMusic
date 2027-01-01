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
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.re.music.ui.ThemePrefs
import com.re.music.ui.design.Accent
import com.re.music.ui.design.AccentPresets
import com.re.music.ui.design.BadgeColors
import com.re.music.ui.design.GlassMath
import com.re.music.ui.design.GlassPrefs
import com.re.music.ui.design.ImmersiveSubPage
import com.re.music.ui.design.Insets
import com.re.music.ui.design.LocalSubPageBackdrop
import com.re.music.ui.design.LocalSubPageTopInset
import com.re.music.ui.design.Radii
import com.re.music.ui.design.SettingsBadge
import com.re.music.ui.design.SettingsCardSection
import com.re.music.ui.design.SettingsDivider
import com.re.music.ui.design.SettingsExpand
import com.re.music.ui.design.SettingsRowPadding
import com.re.music.ui.shell.clearHomeWallpaper
import java.util.Locale
import kotlin.math.roundToInt
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.DropdownItem
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Slider
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.basic.TextFieldDefaults
import top.yukonga.miuix.kmp.glass.GlassPopupItem
import top.yukonga.miuix.kmp.glass.GlassPopupSizing
import top.yukonga.miuix.kmp.glass.GlassTransformPopup
import top.yukonga.miuix.kmp.glass.glassPopupAnchor
import top.yukonga.miuix.kmp.glass.rememberGlassPopupAnchor
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.ColorPicker
import top.yukonga.miuix.kmp.icon.symbol.ExpandMore
import top.yukonga.miuix.kmp.icon.symbol.FontSizeWeight
import top.yukonga.miuix.kmp.icon.symbol.Image
import top.yukonga.miuix.kmp.icon.symbol.Layers
import top.yukonga.miuix.kmp.icon.symbol.LightDarkMode
import top.yukonga.miuix.kmp.icon.symbol.Music
import top.yukonga.miuix.kmp.icon.symbol.Refresh
import top.yukonga.miuix.kmp.icon.symbol.SmartAlbum
import top.yukonga.miuix.kmp.icon.symbol.Tune
import top.yukonga.miuix.kmp.icon.symbol.Widget
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.preference.SliderPreference
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.preference.WindowDropdownPreference
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import top.yukonga.miuix.kmp.theme.MiuixTheme
import androidx.compose.ui.semantics.Role

/**
 * 个性化页（v1.0.149 对标 Megurine 主题设置与 Melox 明暗双预览排版）：
 * - 分组走 Megurine `SettingsSection`：12dp 外边距、SmallTitle、20dp 大圆角官方 Card；
 * - 每行左侧为 Megurine `SettingsBadge` 彩色徽标，控件全部用 miuix 官方 Preference / Slider；
 * - 明暗模式用浅色/深色双预览卡 + 「跟随系统」开关；
 * - 「主题颜色」行右侧色卡即锚点：点击弹出 miuix-glass `GlassTransformPopup` 气泡，内含默认白底主题、
 *   9 色预设色板与可就地展开的 HSV/HEX 自定义调色板，关闭时缩回色卡圆点；
 * - 清理解释性小字，只保留标题、右侧当前值与滑块读数。
 */
@Composable
fun PersonalizePage(
    onBack: () -> Unit,
    onPickImage: () -> Unit,
    onPickWallpaper: () -> Unit,
    onPickHomeWallpaper: () -> Unit,
    onPickSplashPoster: () -> Unit = {},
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
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val scroll = rememberScrollState()

    val seedColor = ThemePrefs.seedColor()
    val modeValue = ThemePrefs.modeValue
    val sourceValue = ThemePrefs.sourceValue
    val systemDark = isSystemInDarkTheme()
    val isDark = modeValue == 2 || (modeValue == 0 && systemDark)

    var themeBubbleOpen by remember { mutableStateOf(false) }
    var customExpanded by remember { mutableStateOf(false) }
    val themeAnchor = rememberGlassPopupAnchor()

    val sourceItems = remember { listOf("默认色板", "跟随封面", "图片取色", "系统壁纸", "自定义颜色") }

    ImmersiveSubPage(
        title = "个性化",
        onBack = onBack,
        modifier = modifier,
        overlay = {
            GlassTransformPopup(
                show = themeBubbleOpen,
                onDismissRequest = { themeBubbleOpen = false },
                anchor = themeAnchor,
                backdrop = LocalSubPageBackdrop.current,
                horizontalAlignment = Alignment.End,
                sizing = GlassPopupSizing(
                    minWidth = 276.dp,
                    maxWidth = 304.dp,
                    maxHeight = 500.dp,
                ),
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                anchorContent = {
                    Box(
                        Modifier
                            .size(28.dp)
                            .clip(CircleShape)
                            .background(seedColor)
                            .border(1.dp, colors.outline, CircleShape),
                    )
                },
            ) {
                // 1) 默认白底主题（一键回到亮色 + 澎湃蓝 + 0% 染色）
                GlassPopupItem(
                    item = DropdownItem(
                        text = "默认主题（白底）",
                        selected = ThemePrefs.isDefaultThemeColor(),
                        icon = { m ->
                            Box(m) {
                                Box(
                                    Modifier
                                        .size(16.dp)
                                        .clip(CircleShape)
                                        .background(Accent.BRAND_SEED)
                                        .border(0.5.dp, colors.outline, CircleShape),
                                )
                            }
                        },
                    ),
                    onClick = {
                        applyDefaultTheme(context)
                        themeBubbleOpen = false
                    },
                )
                // 2) 预设色板：3×3 色点网格（选色即切到「默认色板」来源）
                Spacer(Modifier.height(4.dp))
                Column(Modifier.padding(horizontal = 4.dp, vertical = 2.dp)) {
                    AccentPresets.all.chunked(3).forEach { rowPresets ->
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            rowPresets.forEach { preset ->
                                val selected = sourceValue == 0 && ThemePrefs.presetIdValue == preset.id
                                Row(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(
                                            if (selected) {
                                                colors.primary.copy(alpha = 0.13f)
                                            } else {
                                                Color.Transparent
                                            },
                                        )
                                        .clickable(role = Role.Button) {
                                            haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                                            ThemePrefs.setPreset(preset.id)
                                            ThemePrefs.setSource(0)
                                            themeBubbleOpen = false
                                        }
                                        .padding(horizontal = 4.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.Center,
                                ) {
                                    Box(
                                        Modifier
                                            .size(12.dp)
                                            .clip(CircleShape)
                                            .background(preset.seed)
                                            .border(0.5.dp, colors.outline, CircleShape),
                                    )
                                    Spacer(Modifier.width(4.dp))
                                    Text(
                                        text = preset.label,
                                        fontSize = 11.sp,
                                        fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
                                        color = if (selected) colors.primary else colors.onBackground,
                                        maxLines = 1,
                                    )
                                }
                            }
                        }
                    }
                }
                // 3) 自定义颜色：在气泡内就地展开 HSV / HEX 调色板，拖动即时换肤
                GlassPopupItem(
                    item = DropdownItem(
                        text = if (customExpanded) "收起调色板" else "自定义颜色",
                        selected = sourceValue == 4,
                        icon = { m ->
                            Box(m) {
                                Box(
                                    Modifier
                                        .size(16.dp)
                                        .clip(CircleShape)
                                        .background(seedColor)
                                        .border(0.5.dp, colors.outline, CircleShape),
                                )
                            }
                        },
                    ),
                    onClick = {
                        customExpanded = !customExpanded
                        if (customExpanded && sourceValue != 4) {
                            ThemePrefs.setSource(4)
                        }
                    },
                )
                SettingsExpand(visible = customExpanded) {
                    Spacer(Modifier.height(4.dp))
                    HorizontalDivider(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                        thickness = 0.5.dp,
                        color = colors.dividerLine,
                    )
                    Box(Modifier.padding(horizontal = 10.dp, vertical = 4.dp)) {
                        HsvPickerPanel(
                            seed = seedColor,
                            onPick = { ThemePrefs.setCustomSeed(it) },
                            context = context,
                        )
                    }
                }
            }
        },
    ) {
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(scroll)
                .padding(bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + 16.dp),
        ) {
            Spacer(Modifier.fillMaxWidth().height(LocalSubPageTopInset.current))

            // 1) 外观：浅色/深色双预览卡 + 跟随系统（照 Megurine 主题卡 / Melox ThemeCard 布局）
            SettingsCardSection {
                ThemePreviewCards(
                    modeValue = modeValue,
                    isDark = isDark,
                    accentSeed = seedColor,
                    onSelect = { mode ->
                        ThemePrefs.setMode(mode)
                    },
                )
                SettingsDivider()
                SwitchPreference(
                    title = "跟随系统",
                    checked = modeValue == 0,
                    onCheckedChange = { follow ->
                        ThemePrefs.setMode(if (follow) 0 else (if (systemDark) 2 else 1))
                    },
                    startAction = {
                        SettingsBadge(rememberSymbolPainter(MiuixIcons.Symbol.LightDarkMode), BadgeColors.Blue)
                    },
                    insideMargin = SettingsRowPadding,
                )
            }
            Spacer(Modifier.height(Insets.cardGap))

            // 2) 主题颜色：右侧色卡锚点气泡 + 取色来源 + 染色强度 + 恢复默认白底
            SettingsCardSection(title = "主题颜色") {
                BasicComponent(
                    title = "主题颜色",
                    insideMargin = SettingsRowPadding,
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                        themeBubbleOpen = !themeBubbleOpen
                        if (sourceValue == 4 && themeBubbleOpen) customExpanded = true
                    },
                    startAction = {
                        SettingsBadge(rememberSymbolPainter(MiuixIcons.Symbol.ColorPicker), BadgeColors.Orange)
                    },
                    endActions = {
                        Box(
                            Modifier
                                .size(28.dp)
                                .glassPopupAnchor(themeAnchor, cornerRadius = 14.dp, floating = false)
                                .clip(CircleShape)
                                .background(seedColor)
                                .border(1.dp, colors.outline, CircleShape),
                        )
                        Spacer(Modifier.width(8.dp))
                        Icon(
                            painter = rememberSymbolPainter(MiuixIcons.Symbol.ExpandMore),
                            contentDescription = "选择主题色",
                            modifier = Modifier.size(16.dp),
                            tint = colors.onBackgroundVariant.copy(alpha = 0.7f),
                        )
                    },
                )
                SettingsDivider()
                WindowDropdownPreference(
                    items = sourceItems,
                    selectedIndex = sourceValue.coerceIn(0, sourceItems.lastIndex),
                    title = "取色来源",
                    startAction = {
                        SettingsBadge(rememberSymbolPainter(MiuixIcons.Symbol.Layers), BadgeColors.Purple)
                    },
                    insideMargin = SettingsRowPadding,
                    onSelectedIndexChange = { index ->
                        when (index) {
                            0 -> ThemePrefs.setSource(0)
                            1 -> ThemePrefs.setSource(1)
                            2 -> onPickImage()
                            3 -> onPickWallpaper()
                            else -> {
                                customExpanded = true
                                themeBubbleOpen = true
                            }
                        }
                    },
                )
                SettingsExpand(visible = sourceValue == 2) {
                    SettingsDivider()
                    ArrowPreference(
                        title = "更换取色图片",
                        onClick = onPickImage,
                        startAction = {
                            SettingsBadge(rememberSymbolPainter(MiuixIcons.Symbol.Image), BadgeColors.Cyan)
                        },
                        insideMargin = SettingsRowPadding,
                    )
                }
                SettingsDivider()
                SliderPreference(
                    title = "染色强度",
                    value = ThemePrefs.tintValue,
                    onValueChange = { ThemePrefs.setTint(it) },
                    valueRange = 0f..1f,
                    valueText = "${(ThemePrefs.tintValue * 100).toInt()}%",
                    startAction = {
                        SettingsBadge(rememberSymbolPainter(MiuixIcons.Symbol.ColorPicker), BadgeColors.Pink)
                    },
                    insideMargin = SettingsRowPadding,
                )
                SettingsDivider()
                ArrowPreference(
                    title = "恢复默认主题",
                    onClick = { applyDefaultTheme(context) },
                    startAction = {
                        SettingsBadge(rememberSymbolPainter(MiuixIcons.Symbol.Refresh), BadgeColors.Green)
                    },
                    insideMargin = SettingsRowPadding,
                )
            }
            Spacer(Modifier.height(Insets.cardGap))

            // 3) 材质与底栏
            SettingsCardSection(title = "材质与底栏") {
                SwitchPreference(
                    title = "全局玻璃效果",
                    checked = GlassPrefs.enabledValue,
                    onCheckedChange = { GlassPrefs.setEnabled(it) },
                    startAction = {
                        SettingsBadge(rememberSymbolPainter(MiuixIcons.Symbol.Layers), BadgeColors.Blue)
                    },
                    insideMargin = SettingsRowPadding,
                )
                SettingsExpand(visible = GlassPrefs.enabledValue) {
                    SettingsDivider()
                    SwitchPreference(
                        title = "毛玻璃卡片",
                        checked = GlassPrefs.cardGlassValue,
                        onCheckedChange = { GlassPrefs.setCardGlass(it) },
                        startAction = {
                            SettingsBadge(rememberSymbolPainter(MiuixIcons.Symbol.Widget), BadgeColors.Purple)
                        },
                        insideMargin = SettingsRowPadding,
                    )
                    SettingsDivider()
                    val blur = GlassPrefs.blurValue
                    SliderPreference(
                        title = "玻璃模糊度",
                        value = blur,
                        onValueChange = { GlassPrefs.setBlur(it) },
                        valueRange = 0f..GlassMath.MAX_BLUR,
                        valueText = "${blur.toInt()}dp",
                        startAction = {
                            SettingsBadge(rememberSymbolPainter(MiuixIcons.Symbol.Tune), BadgeColors.Cyan)
                        },
                        insideMargin = SettingsRowPadding,
                    )
                    SettingsDivider()
                    val transparency = GlassMath.transparencyOf(GlassPrefs.opacityValue)
                    SliderPreference(
                        title = "玻璃透明度",
                        value = transparency,
                        onValueChange = { GlassPrefs.setTransparency(it) },
                        valueRange = 0f..1f,
                        valueText = "${(transparency * 100).toInt()}%",
                        startAction = {
                            SettingsBadge(rememberSymbolPainter(MiuixIcons.Symbol.ColorPicker), BadgeColors.Pink)
                        },
                        insideMargin = SettingsRowPadding,
                    )
                }
                SettingsDivider()
                val style = GlassPrefs.navBarStyleValue
                WindowDropdownPreference(
                    items = listOf("液态折射", "磨砂玻璃", "实色"),
                    selectedIndex = style.coerceIn(GlassMath.NAV_LIQUID, GlassMath.NAV_SOLID),
                    title = "底栏效果",
                    startAction = {
                        SettingsBadge(rememberSymbolPainter(MiuixIcons.Symbol.Widget), BadgeColors.Blue)
                    },
                    insideMargin = SettingsRowPadding,
                    onSelectedIndexChange = { GlassPrefs.setNavBarStyle(it) },
                )
                SettingsExpand(visible = style == GlassMath.NAV_LIQUID) {
                        SettingsDivider()
                        val lensHeight = GlassPrefs.navLensHeightValue
                        SliderPreference(
                            title = "折射高度",
                            value = lensHeight,
                            onValueChange = { GlassPrefs.setLensHeight(it) },
                            valueRange = GlassMath.MIN_NAV_LENS_HEIGHT..GlassMath.MAX_NAV_LENS_HEIGHT,
                            valueText = "${lensHeight.toInt()}dp",
                            startAction = { SettingsBadge(rememberSymbolPainter(MiuixIcons.Symbol.Layers), BadgeColors.Blue) },
                            insideMargin = SettingsRowPadding,
                        )
                        SettingsDivider()
                        val lensAmount = GlassPrefs.navLensAmountValue
                        SliderPreference(
                            title = "折射强度",
                            value = lensAmount,
                            onValueChange = { GlassPrefs.setLensAmount(it) },
                            valueRange = GlassMath.MIN_NAV_LENS_AMOUNT..GlassMath.MAX_NAV_LENS_AMOUNT,
                            valueText = "${lensAmount.toInt()}dp",
                            startAction = { SettingsBadge(rememberSymbolPainter(MiuixIcons.Symbol.Tune), BadgeColors.Orange) },
                            insideMargin = SettingsRowPadding,
                        )
                        SettingsDivider()
                        val chroma = GlassPrefs.navLensChromaticValue
                        SliderPreference(
                            title = "色散强度",
                            value = chroma,
                            onValueChange = { GlassPrefs.setLensChromatic(it) },
                            valueRange = 0f..0.6f,
                            valueText = String.format(Locale.US, "%.2f", chroma),
                            startAction = { SettingsBadge(rememberSymbolPainter(MiuixIcons.Symbol.ColorPicker), BadgeColors.Pink) },
                            insideMargin = SettingsRowPadding,
                        )
                }
                SettingsExpand(visible = style == GlassMath.NAV_FROSTED) {
                        SettingsDivider()
                        val frostBlur = GlassPrefs.navFrostBlurValue
                        SliderPreference(
                            title = "雾度",
                            value = frostBlur,
                            onValueChange = { GlassPrefs.setFrostBlur(it) },
                            valueRange = 0f..GlassMath.MAX_BLUR,
                            valueText = "${frostBlur.toInt()}dp",
                            startAction = { SettingsBadge(rememberSymbolPainter(MiuixIcons.Symbol.Layers), BadgeColors.Cyan) },
                            insideMargin = SettingsRowPadding,
                        )
                        SettingsDivider()
                        val frostTransparency = 1f - GlassPrefs.navFrostOpacityValue
                        SliderPreference(
                            title = "透明度",
                            value = frostTransparency,
                            onValueChange = { GlassPrefs.setFrostOpacity(1f - it) },
                            valueRange = 0f..1f,
                            valueText = "${(frostTransparency * 100).toInt()}%",
                            startAction = { SettingsBadge(rememberSymbolPainter(MiuixIcons.Symbol.Tune), BadgeColors.Blue) },
                            insideMargin = SettingsRowPadding,
                        )
                }
                SettingsExpand(visible = style == GlassMath.NAV_SOLID) {
                    SettingsDivider()
                    SwitchPreference(
                        title = "底栏混色",
                        checked = GlassPrefs.navSolidTintValue,
                        onCheckedChange = { GlassPrefs.setNavSolidTint(it) },
                        startAction = { SettingsBadge(rememberSymbolPainter(MiuixIcons.Symbol.ColorPicker), BadgeColors.Pink) },
                        insideMargin = SettingsRowPadding,
                    )
                }
                SettingsDivider()
                ArrowPreference(
                    title = "恢复材质默认参数",
                    onClick = { GlassPrefs.reset() },
                    startAction = {
                        SettingsBadge(rememberSymbolPainter(MiuixIcons.Symbol.Refresh), BadgeColors.Gray)
                    },
                    insideMargin = SettingsRowPadding,
                )
            }
            Spacer(Modifier.height(Insets.cardGap))

            // 4) 壁纸与开屏
            SettingsCardSection(title = "壁纸与开屏") {
                val hasWallpaper = ThemePrefs.wallpaperPathValue.isNotBlank()
                ArrowPreference(
                    title = "主页壁纸",
                    onClick = onPickHomeWallpaper,
                    startAction = {
                        SettingsBadge(rememberSymbolPainter(MiuixIcons.Symbol.Image), BadgeColors.Green)
                    },
                    endActions = { ValueHint(if (hasWallpaper) "已设置" else "未设置") },
                    insideMargin = SettingsRowPadding,
                )
                SettingsExpand(visible = hasWallpaper) {
                    SettingsDivider()
                    val wBlur = ThemePrefs.wallpaperBlurValue
                    SliderPreference(
                        title = "壁纸模糊",
                        value = wBlur,
                        onValueChange = { ThemePrefs.setWallpaperBlur(it) },
                        valueRange = 0f..40f,
                        valueText = "${wBlur.toInt()}dp",
                        startAction = { SettingsBadge(rememberSymbolPainter(MiuixIcons.Symbol.Layers), BadgeColors.Cyan) },
                        insideMargin = SettingsRowPadding,
                    )
                    SettingsDivider()
                    val wScrim = ThemePrefs.wallpaperScrimValue
                    SliderPreference(
                        title = "壁纸遮罩",
                        value = wScrim,
                        onValueChange = { ThemePrefs.setWallpaperScrim(it) },
                        valueRange = 0f..1f,
                        valueText = "${(wScrim * 100).toInt()}%",
                        startAction = { SettingsBadge(rememberSymbolPainter(MiuixIcons.Symbol.Tune), BadgeColors.Orange) },
                        insideMargin = SettingsRowPadding,
                    )
                    SettingsDivider()
                    ArrowPreference(
                        title = "清除壁纸",
                        onClick = { clearHomeWallpaper() },
                        startAction = { SettingsBadge(rememberSymbolPainter(MiuixIcons.Symbol.Refresh), BadgeColors.Gray) },
                        insideMargin = SettingsRowPadding,
                    )
                }
                SettingsDivider()
                val splashOn = ThemePrefs.splashPosterEnabledValue
                SwitchPreference(
                    title = "开屏海报",
                    checked = splashOn,
                    onCheckedChange = { ThemePrefs.setSplashPosterEnabled(it) },
                    startAction = { SettingsBadge(rememberSymbolPainter(MiuixIcons.Symbol.Image), BadgeColors.Pink) },
                    insideMargin = SettingsRowPadding,
                )
                // 总开关未开时不长出来；开启后从下展开开屏图片与时长等子项（v1.0.150 用户点名）
                SettingsExpand(visible = splashOn) {
                    SettingsDivider()
                    val hasPoster = ThemePrefs.splashPosterPathValue.isNotBlank()
                    ArrowPreference(
                        title = "开屏图片",
                        onClick = onPickSplashPoster,
                        startAction = { SettingsBadge(rememberSymbolPainter(MiuixIcons.Symbol.Image), BadgeColors.Purple) },
                        endActions = { ValueHint(if (hasPoster) "自定义" else "默认") },
                        insideMargin = SettingsRowPadding,
                    )
                    SettingsExpand(visible = hasPoster) {
                        SettingsDivider()
                        ArrowPreference(
                            title = "清除开屏图片",
                            onClick = { ThemePrefs.clearSplashPoster() },
                            startAction = { SettingsBadge(rememberSymbolPainter(MiuixIcons.Symbol.Refresh), BadgeColors.Gray) },
                            insideMargin = SettingsRowPadding,
                        )
                    }
                    SettingsDivider()
                    val duration = ThemePrefs.splashDurationMsValue
                    SliderPreference(
                        title = "开屏时长",
                        value = duration.toFloat(),
                        onValueChange = { ThemePrefs.setSplashPosterDuration(it.toInt()) },
                        valueRange = 800f..3000f,
                        steps = 21,
                        valueText = String.format(Locale.US, "%.1fs", duration / 1000f),
                        startAction = { SettingsBadge(rememberSymbolPainter(MiuixIcons.Symbol.Tune), BadgeColors.Yellow) },
                        insideMargin = SettingsRowPadding,
                    )
                }
            }
            Spacer(Modifier.height(Insets.cardGap))

            // 5) 应用图标：常态普通图标，春节窗口自动切换新春图标
            Spacer(Modifier.height(Insets.cardGap))
            SettingsCardSection(title = "应用图标") {
                val iconContext = LocalContext.current
                SwitchPreference(
                    title = "春节限定图标",
                    summary = "除夕至正月十五自动使用新春图标，其余时间为默认图标",
                    checked = ThemePrefs.springIconAutoValue,
                    onCheckedChange = { enabled ->
                        ThemePrefs.setSpringIconAuto(enabled)
                        com.re.music.LauncherIconSwitcher.apply(iconContext)
                    },
                    startAction = { SettingsBadge(rememberSymbolPainter(MiuixIcons.Symbol.Music), BadgeColors.Red) },
                    insideMargin = SettingsRowPadding,
                )
            }

            // 6) 字体
            SettingsCardSection(title = "字体") {
                val shadowOn = ThemePrefs.fontShadowValue
                SwitchPreference(
                    title = "字体阴影",
                    checked = shadowOn,
                    onCheckedChange = { ThemePrefs.setFontShadow(it) },
                    startAction = { SettingsBadge(rememberSymbolPainter(MiuixIcons.Symbol.FontSizeWeight), BadgeColors.Purple) },
                    insideMargin = SettingsRowPadding,
                )
                SettingsExpand(visible = shadowOn) {
                    SettingsDivider()
                    val shadowStrength = ThemePrefs.fontShadowStrengthValue
                    SliderPreference(
                        title = "阴影强度",
                        value = shadowStrength,
                        onValueChange = { ThemePrefs.setFontShadowStrength(it) },
                        valueRange = 0f..1f,
                        valueText = "${(shadowStrength * 100).toInt()}%",
                        startAction = { SettingsBadge(rememberSymbolPainter(MiuixIcons.Symbol.Tune), BadgeColors.Purple) },
                        insideMargin = SettingsRowPadding,
                    )
                }
                SettingsDivider()
                val scale = ThemePrefs.fontScaleValue
                SliderPreference(
                    title = "全站字号",
                    value = scale,
                    onValueChange = { ThemePrefs.setFontScale(it) },
                    valueRange = 0.85f..1.30f,
                    steps = 8,
                    valueText = "${(scale * 100).roundToInt()}%",
                    startAction = { SettingsBadge(rememberSymbolPainter(MiuixIcons.Symbol.FontSizeWeight), BadgeColors.Blue) },
                    insideMargin = SettingsRowPadding,
                )
            }
            Spacer(Modifier.height(Insets.cardGap))

            // 6) 播放页外观
            SettingsCardSection(title = "播放页外观") {
                WindowDropdownPreference(
                    items = listOf("默认比例", "圆角方形", "圆形"),
                    selectedIndex = coverShape.coerceIn(0, 2),
                    title = "封面形状",
                    startAction = { SettingsBadge(rememberSymbolPainter(MiuixIcons.Symbol.SmartAlbum), BadgeColors.Orange) },
                    insideMargin = SettingsRowPadding,
                    onSelectedIndexChange = { onSelectCoverShape(it) },
                )
                SettingsDivider()
                SwitchPreference(
                    title = "3D 封面翻转",
                    checked = coverFlip,
                    onCheckedChange = onToggleCoverFlip,
                    startAction = { SettingsBadge(rememberSymbolPainter(MiuixIcons.Symbol.Refresh), BadgeColors.Green) },
                    insideMargin = SettingsRowPadding,
                )
                SettingsDivider()
                SwitchPreference(
                    title = "沉浸封面",
                    checked = immersiveCover,
                    onCheckedChange = onToggleImmersiveCover,
                    startAction = { SettingsBadge(rememberSymbolPainter(MiuixIcons.Symbol.Image), BadgeColors.Pink) },
                    insideMargin = SettingsRowPadding,
                )
                SettingsDivider()
                SwitchPreference(
                    title = "进度条辉光",
                    checked = progressGlow,
                    onCheckedChange = onToggleProgressGlow,
                    startAction = { SettingsBadge(rememberSymbolPainter(MiuixIcons.Symbol.Widget), BadgeColors.Yellow) },
                    insideMargin = SettingsRowPadding,
                )
                SettingsDivider()
                SwitchPreference(
                    title = "播放栏歌词",
                    checked = miniLyric,
                    onCheckedChange = onToggleMiniLyric,
                    startAction = { SettingsBadge(rememberSymbolPainter(MiuixIcons.Symbol.Music), BadgeColors.Blue) },
                    insideMargin = SettingsRowPadding,
                )
            }
        }
    }
}

/**
 * 一键恢复默认白底主题：亮色 + 默认色板（澎湃蓝）+ 0% 染色。
 * 主页壁纸开着时背景透明会盖住白底，因此同步停用壁纸路径（保留图片文件不删除）。
 */
private fun applyDefaultTheme(context: Context) {
    val hadWallpaper = ThemePrefs.wallpaperPathValue.isNotBlank()
    val already = ThemePrefs.isDefaultThemeColor() && !hadWallpaper
    ThemePrefs.resetToDefaultTheme()
    if (hadWallpaper) ThemePrefs.setWallpaper("")
    Toast.makeText(
        context,
        when {
            already -> "当前已是默认白底主题"
            hadWallpaper -> "已恢复默认白底主题（已停用壁纸，图片未删）"
            else -> "已恢复默认白底主题"
        },
        Toast.LENGTH_SHORT,
    ).show()
}

@Composable
private fun ValueHint(text: String) {
    Text(
        text = text,
        fontSize = 13.sp,
        color = MiuixTheme.colorScheme.onBackgroundVariant,
        modifier = Modifier.padding(end = 8.dp),
    )
}

/** 浅色/深色双预览卡：选中框用主题色描边，点击直接切换亮/暗模式。 */
@Composable
private fun ThemePreviewCards(
    modeValue: Int,
    isDark: Boolean,
    accentSeed: Color,
    onSelect: (Int) -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    val followSystem = modeValue == 0
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        PreviewTile(
            label = "浅色",
            dark = false,
            accentSeed = accentSeed,
            selected = modeValue == 1 || (followSystem && !isDark),
            onClick = { onSelect(1) },
            modifier = Modifier.weight(1f),
        )
        PreviewTile(
            label = "深色",
            dark = true,
            accentSeed = accentSeed,
            selected = modeValue == 2 || (followSystem && isDark),
            onClick = { onSelect(2) },
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun PreviewTile(
    label: String,
    dark: Boolean,
    accentSeed: Color,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val themeColors = MiuixTheme.colorScheme
    val bg = if (dark) Color(0xFF16181D) else Color(0xFFFFFFFF)
    val surface = if (dark) Color(0xFF262A32) else Color(0xFFF1F3F7)
    val line = if (dark) Color(0xFF3B414D) else Color(0xFFD8DDE7)
    val shape = RoundedCornerShape(20.dp)
    Column(modifier = modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .height(96.dp)
                .clip(shape)
                .background(bg)
                .border(
                    width = if (selected) 2.dp else 1.dp,
                    color = if (selected) themeColors.primary else themeColors.outline.copy(alpha = 0.45f),
                    shape = shape,
                )
                .clickable(onClick = onClick, role = Role.Button)
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(10.dp).clip(CircleShape).background(accentSeed))
                Spacer(Modifier.width(6.dp))
                Box(
                    Modifier
                        .fillMaxWidth(0.48f)
                        .height(6.dp)
                        .clip(RoundedCornerShape(3.dp))
                        .background(line),
                )
            }
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(28.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(surface),
                contentAlignment = Alignment.CenterStart,
            ) {
                Box(
                    Modifier
                        .padding(start = 8.dp)
                        .size(width = 34.dp, height = 6.dp)
                        .clip(RoundedCornerShape(3.dp))
                        .background(accentSeed.copy(alpha = 0.85f)),
                )
            }
            Box(
                Modifier
                    .fillMaxWidth(0.72f)
                    .height(6.dp)
                    .clip(RoundedCornerShape(3.dp))
                    .background(line),
            )
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = label,
            fontSize = 12.sp,
            fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
            color = if (selected) themeColors.primary else themeColors.onBackgroundVariant,
        )
    }
}

private val HexColorInputTransformation = InputTransformation {
    val raw = asCharSequence().toString()
    val filtered = raw.filter { it.isDigit() || it in 'a'..'f' || it in 'A'..'F' }.take(6)
    if (filtered != raw) replace(0, length, filtered)
}

/** 气泡内嵌 HSV/HEX 调色板：官方 Slider + 官方 TextField，实时写 [ThemePrefs.setCustomSeed]。 */
@Composable
private fun HsvPickerPanel(
    seed: Color,
    onPick: (Int) -> Unit,
    context: Context,
) {
    val colors = MiuixTheme.colorScheme
    val initial = remember { Accent.colorToHsl(seed) }
    val initialHue = remember {
        if (initial[1] < 0.08f) Accent.colorToHsl(Accent.BRAND_SEED)[0] else initial[0]
    }
    var hue by remember { mutableStateOf(initialHue) }
    var sat by remember { mutableStateOf(initial[1]) }
    var light by remember { mutableStateOf(initial[2]) }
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
        if (hsl[1] > 0.02f && hsl[2] in 0.02f..0.98f) hue = hsl[0]
        sat = hsl[1]
        light = hsl[2]
        onPick(parsed.toArgb())
    }

    LaunchedEffect(hexField) {
        snapshotFlow { hexField.text.toString() }.collect { raw ->
            if (raw.length == 6 && raw != hexOf(Accent.hslToColor(hue, sat, light))) commitHex(raw)
        }
    }

    Column(Modifier.fillMaxWidth()) {
        HueBar(hue = hue, onHue = { commit(it, sat, light) })
        Spacer(Modifier.height(10.dp))
        SVPanel(
            hue = hue,
            saturation = sat,
            lightness = light,
            onPick = { s, l -> commit(hue, s, l) },
        )
        Spacer(Modifier.height(8.dp))
        MiniSliderRow("色相", hue, 0f, 359f, "${hue.toInt()}°") { commit(it, sat, light) }
        MiniSliderRow("饱和", sat, 0f, 1f, "${(sat * 100).toInt()}%") { commit(hue, it, light) }
        MiniSliderRow("明度", light, 0f, 1f, "${(light * 100).toInt()}%") { commit(hue, sat, it) }
        Spacer(Modifier.height(6.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextField(
                state = hexField,
                modifier = Modifier.weight(1f),
                insideMargin = DpSize(10.dp, 7.dp),
                colors = TextFieldDefaults.textFieldColors(backgroundColor = colors.surfaceVariant),
                cornerRadius = 10.dp,
                inputTransformation = HexColorInputTransformation,
                textStyle = TextStyle(color = colors.onBackground, fontSize = 13.sp),
                lineLimits = TextFieldLineLimits.SingleLine,
                cursorBrush = SolidColor(colors.primary),
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = "复制",
                fontSize = 12.sp,
                color = colors.primary,
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .background(colors.surfaceVariant)
                    .clickable(role = Role.Button) {
                        val text = hexOf(Accent.hslToColor(hue, sat, light))
                        val cb = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        cb.setPrimaryClip(ClipData.newPlainText("color", text))
                        Toast.makeText(context, "已复制 $text", Toast.LENGTH_SHORT).show()
                    }
                    .padding(horizontal = 10.dp, vertical = 8.dp),
            )
        }
        Spacer(Modifier.height(4.dp))
    }
}

@Composable
private fun MiniSliderRow(
    label: String,
    value: Float,
    from: Float,
    to: Float,
    readout: String,
    onValue: (Float) -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.height(30.dp)) {
        Text(label, fontSize = 11.sp, color = colors.onBackgroundVariant, modifier = Modifier.width(30.dp))
        Slider(
            value = value.coerceIn(from, to),
            onValueChange = onValue,
            valueRange = from..to,
            modifier = Modifier.weight(1f),
        )
        Spacer(Modifier.width(6.dp))
        Text(readout, fontSize = 11.sp, color = colors.primary, modifier = Modifier.width(36.dp))
    }
}

/** 色相横条：0..359 度彩虹，点击/拖动取 hue。 */
@Composable
private fun HueBar(hue: Float, onHue: (Float) -> Unit) {
    Box(
        Modifier
            .fillMaxWidth()
            .height(30.dp)
            .clip(RoundedCornerShape(10.dp))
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
                radius = 9.dp.toPx(),
                center = Offset(x, size.height / 2),
                style = Stroke(width = 2.5.dp.toPx()),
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
            .height(120.dp)
            .clip(RoundedCornerShape(12.dp))
            .border(1.dp, outline, RoundedCornerShape(12.dp))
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
            drawCircle(color = Color.White, radius = 8.dp.toPx(), center = Offset(px, py), style = Stroke(2.5.dp.toPx()))
            drawCircle(color = Color.Black, radius = 2.dp.toPx(), center = Offset(px, py))
        }
    }
}

private fun hexOf(color: Color): String = String.format(Locale.US, "%06X", color.toArgb() and 0xFFFFFF)

private fun parseHex(text: String): Color? {
    if (text.length != 6) return null
    val v = text.toLongOrNull(16) ?: return null
    return Color(0xFF000000L or v)
}
