package com.re.music.feature.eq

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.re.music.play.CUSTOM_SOUND_PRESET
import com.re.music.play.EqBand
import com.re.music.play.EqPreset
import com.re.music.play.PlaybackController
import com.re.music.play.PresetEq
import com.re.music.play.SoundPreset
import com.re.music.play.SpatialPreset
import com.re.music.play.SpatialPresets
import com.re.music.play.kEqPresets
import com.re.music.play.kSoundGroups
import com.re.music.ui.design.Insets
import com.re.music.ui.design.PlayerGlyphs
import com.re.music.ui.design.Radii
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Slider
import top.yukonga.miuix.kmp.basic.Switch
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.ChevronBackward
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 音效页，逐项照抄老版 `audio_effects.dart`：顶栏「音效 / 实时生效」+ 1px 分隔，
 * 六栏严格按 音效广场 → 淡入淡出 → 音调 → 响度增强 → 均衡器 → 空间与低音 排列。
 * 载体用整页可滚（push 路由栈不变），卡片/滑杆/开关尺寸对齐老版 _SectionCard 规格。
 */
@Composable
fun EqPage(
    eq: PresetEq,
    player: PlaybackController,
    onBack: () -> Unit,
    onApplyPreset: (SoundPreset) -> Unit,
    onLoudness: (Int) -> Unit,
    onBandDb: (Int, Float) -> Unit,
    onMarkCustom: () -> Unit = {},
    onMore: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val colors = MiuixTheme.colorScheme
    val scroll = rememberScrollState()
    var group by remember { mutableStateOf(kSoundGroups.first()) }
    var editBand by remember { mutableStateOf<EqBand?>(null) }

    // 三级字色：Miuix 无独立三级色，用 variant 降透明度逼近老版 c.textTertiary。
    val tertiary = colors.onBackgroundVariant.copy(alpha = 0.68f)

    Column(
        modifier
            .fillMaxSize()
            .background(colors.background),
    ) {
        // ---- 顶栏：返回 + 音效(titleLarge) + 实时生效(bodySmall 三级色) ----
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
                    contentDescription = "返回播放页",
                    modifier = Modifier.size(24.dp),
                    tint = colors.onBackground,
                )
            }
            Spacer(Modifier.width(8.dp))
            Text(
                text = "音效",
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold,
                color = colors.onBackground,
            )
            Spacer(Modifier.weight(1f))
            Text(
                text = "实时生效",
                fontSize = 12.sp,
                color = tertiary,
            )
        }
        Box(
            Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(colors.dividerLine),
        )

        // ---- 可滚内容：SectionCard 自带水平边距，这里只留底部 ----
        Column(
            Modifier
                .weight(1f)
                .verticalScroll(scroll)
                .padding(bottom = 32.dp),
        ) {
            // 1) 音效广场
            SectionCard(
                title = "音效广场",
                subtitle = statusText(eq),
            ) {
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    kSoundGroups.forEach { name ->
                        ChoiceChip(
                            label = name,
                            selected = group == name,
                            onClick = { group = name },
                        )
                    }
                }
                Spacer(Modifier.height(12.dp))
                val presets = PresetEq.soundPresets.filter { it.group == group }
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    presets.chunked(2).forEach { rowItems ->
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            rowItems.forEach { preset ->
                                PresetCard(
                                    preset = preset,
                                    selected = eq.presetId == preset.id,
                                    onClick = { onApplyPreset(preset) },
                                    modifier = Modifier.weight(1f),
                                )
                            }
                            if (rowItems.size == 1) Spacer(Modifier.weight(1f))
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
                Text(
                    text = "预设会同时切换均衡器、响度、低音增强、虚拟环绕与混响；下面任意手动调整都会切到「自定义」。",
                    fontSize = 11.5.sp,
                    color = tertiary,
                    lineHeight = 17.sp,
                )
            }

            // 2) 淡入淡出
            val fadePresets = listOf(100 to "0.1s", 200 to "0.2s", 400 to "0.4s", 800 to "0.8s")
            SectionCard(
                title = "淡入淡出",
                subtitle = "播放淡入、暂停淡出，切换不生硬",
                trailing = {
                    MiniSwitch(
                        checked = player.fadeEnabled,
                        onCheckedChange = { player.updateFadeEnabled(it) },
                    )
                },
            ) {
                if (player.fadeEnabled) {
                    Spacer(Modifier.height(12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        fadePresets.forEach { (ms, label) ->
                            ChoiceChip(
                                label = label,
                                selected = player.fadeDurationMs == ms,
                                onClick = { player.setFadeDuration(ms) },
                            )
                        }
                    }
                }
            }

            // 3) 音调
            SectionCard(
                title = "音调",
                subtitle = "1.0 原调，可低八度或高八度",
            ) {
                Spacer(Modifier.height(12.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Slider(
                        value = player.pitch.coerceIn(0.5f, 2.0f),
                        onValueChange = { player.updatePitch(it) },
                        valueRange = 0.5f..2.0f,
                        steps = 30,
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = "${String.format("%.2f", player.pitch)}x",
                        fontSize = 12.sp,
                        color = colors.onBackgroundVariant,
                        textAlign = TextAlign.End,
                        modifier = Modifier.width(56.dp),
                    )
                }
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(text = "低", fontSize = 12.sp, color = tertiary)
                    Box(
                        Modifier
                            .clip(RoundedCornerShape(50))
                            .background(colors.surfaceVariant)
                            .clickable { player.updatePitch(1.0f) }
                            .padding(horizontal = 14.dp, vertical = 6.dp),
                    ) {
                        Text(text = "还原", fontSize = 12.sp, color = colors.onBackground)
                    }
                    Text(text = "高", fontSize = 12.sp, color = tertiary)
                }
            }

            // 4) 响度增强
            SectionCard(
                title = "响度增强",
                subtitle = "抬升整体响度，小音量下更饱满",
            ) {
                Spacer(Modifier.height(12.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Slider(
                        value = (eq.loudnessMb / 100f).coerceIn(0f, 10f),
                        onValueChange = { v ->
                            onLoudness((v * 100f).toInt())
                            onMarkCustom()
                        },
                        valueRange = 0f..10f,
                        steps = 20,
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = "+${String.format("%.1f", eq.loudnessMb / 100f)}",
                        fontSize = 12.sp,
                        color = colors.onBackgroundVariant,
                        textAlign = TextAlign.End,
                        modifier = Modifier.width(56.dp),
                    )
                }
            }

            // 5) 均衡器
            SectionCard(
                title = "均衡器",
                subtitle = if (eq.bands.isEmpty()) "当前设备不支持（仅 Android）" else "频段增益，单位 dB",
                trailing = {
                    MiniSwitch(
                        checked = eq.eqEnabled,
                        onCheckedChange = { eq.updateEqEnabled(it) },
                    )
                },
            ) {
                if (eq.bands.isNotEmpty()) {
                    Spacer(Modifier.height(12.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        kEqPresets.chunked(4).forEach { rowItems ->
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                rowItems.forEach { preset ->
                                    ChoiceChip(
                                        label = preset.name,
                                        selected = false,
                                        onClick = { eq.applyEqPreset(preset) },
                                    )
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        eq.bands.forEach { band ->
                            BandRow(
                                band = band,
                                enabled = eq.eqEnabled,
                                onGain = { db -> onBandDb(band.index, db) },
                                onEdit = { editBand = band },
                            )
                        }
                    }
                }
            }

            // 6) 空间与低音
            val spatialSubtitle = "虚拟环绕 + 环境混响 + 低音增强（系统 AudioEffect，实时生效）"
            SectionCard(
                title = "空间与低音",
                subtitle = spatialSubtitle,
                trailing = {
                    MiniSwitch(
                        checked = eq.spatialEnabled,
                        onCheckedChange = { eq.updateSpatialEnabled(it) },
                    )
                },
            ) {
                Text(text = "声场预设", fontSize = 12.sp, color = colors.onBackground)
                Spacer(Modifier.height(8.dp))
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SpatialPresets.all.chunked(3).forEach { rowItems ->
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            rowItems.forEach { p ->
                                ChoiceChip(
                                    label = p.label,
                                    selected = eq.spatialEnabled && eq.spatialPresetId == p.id,
                                    onClick = { eq.selectSpatialPreset(p) },
                                )
                            }
                        }
                    }
                }
                Spacer(Modifier.height(14.dp))
                PercentSliderRow(
                    label = "环绕强度",
                    value = eq.virtualizerStrength,
                    onValue = { eq.setSpatialStrength(it) },
                    colors = colors,
                )
                Spacer(Modifier.height(4.dp))
                PercentSliderRow(
                    label = "低音增强",
                    value = eq.bassStrength,
                    onValue = { eq.setSpatialBass(it) },
                    colors = colors,
                )
                Spacer(Modifier.height(10.dp))
                Text(
                    text = "说明：效果作用于系统全局输出（audioSession 0），戴耳机时最明显；关闭开关即可完全释放。不同 ROM 的实现强度会有差异。",
                    fontSize = 11.5.sp,
                    color = tertiary,
                    lineHeight = 17.sp,
                )
            }
        }
    }

    editBand?.let { band ->
        BandValueDialog(
            band = band,
            onDismiss = { editBand = null },
            onConfirm = { db ->
                onBandDb(band.index, db)
                editBand = null
            },
        )
    }
}

/** 老版 _SectionCard：水平边距 page、top 10、内边距 16/14/16/14、surface + hairline 描边。 */
@Composable
private fun SectionCard(
    title: String,
    subtitle: String,
    trailing: (@Composable () -> Unit)? = null,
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
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(text = title, fontSize = 16.sp, fontWeight = FontWeight.Medium, color = colors.onBackground)
                Spacer(Modifier.height(2.dp))
                Text(text = subtitle, fontSize = 11.5.sp, color = tertiary)
            }
            if (trailing != null) trailing()
        }
        content()
    }
}

private fun statusText(eq: PresetEq): String {
    if (eq.presetId == CUSTOM_SOUND_PRESET) return "当前：自定义"
    val preset = PresetEq.soundPresets.firstOrNull { it.id == eq.presetId }
    return if (preset == null) "当前：自定义" else "当前：${preset.name} · 点选即生效"
}

/** 老版 _MiniSwitch：44×26、内 3 padding、pill 轨道、20dp 白圆 + 阴影。 */
@Composable
private fun MiniSwitch(checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    val colors = MiuixTheme.colorScheme
    Box(
        Modifier
            .size(width = 44.dp, height = 26.dp)
            .clip(RoundedCornerShape(50))
            .background(if (checked) colors.primary else colors.surfaceVariant)
            .clickable { onCheckedChange(!checked) }
            .padding(3.dp),
        contentAlignment = if (checked) Alignment.CenterEnd else Alignment.CenterStart,
    ) {
        Box(
            Modifier
                .size(20.dp)
                .clip(CircleShape)
                .background(androidx.compose.ui.graphics.Color.White),
        )
    }
}

/** 老版 _ChoiceChip：内边距 12/6、pill、选中实心 accent + onAccent 12sp，否则 surfaceHigh + hairline。 */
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

/** 老版 _PresetCard：固定高 74、padding 11/10、左侧 20dp 图标、13sp w600 标题、10.5sp 两行副标题。 */
@Composable
private fun PresetCard(
    preset: SoundPreset,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MiuixTheme.colorScheme
    val tertiary = colors.onBackgroundVariant.copy(alpha = 0.68f)
    Box(
        modifier
            .height(74.dp)
            .clip(RoundedCornerShape(Radii.md))
            .background(if (selected) colors.primary.copy(alpha = 0.12f) else colors.surfaceVariant)
            .clickable { onClick() }
            .padding(horizontal = 11.dp, vertical = 10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                imageVector = PlayerGlyphs.Tune,
                contentDescription = null,
                modifier = Modifier.size(20.dp),
                tint = if (selected) colors.primary else colors.onBackgroundVariant,
            )
            Spacer(Modifier.width(9.dp))
            Column(
                Modifier.weight(1f),
                verticalArrangement = Arrangement.Center,
            ) {
                Text(
                    text = preset.name,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.W600,
                    color = if (selected) colors.primary else colors.onBackground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(3.dp))
                Text(
                    text = preset.subtitle,
                    fontSize = 10.5.sp,
                    color = tertiary,
                    lineHeight = 13.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (selected) {
                Spacer(Modifier.width(4.dp))
                Box(
                    Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(colors.primary),
                )
            }
        }
    }
}

/** 老版 _BandSlider：左 44dp 频率、中间整条 Slider、右 44dp dB 读数；关闭时禁用。 */
@Composable
private fun BandRow(
    band: EqBand,
    enabled: Boolean,
    onGain: (Float) -> Unit,
    onEdit: () -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    val freq = if (band.freqHz >= 1000) {
        "${String.format("%.1f", band.freqHz / 1000f)}kHz"
    } else {
        "${band.freqHz}Hz"
    }
    Row(
        Modifier
            .fillMaxWidth()
            .height(40.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .width(44.dp)
                .clip(RoundedCornerShape(6.dp))
                .clickable(enabled = enabled) { onEdit() },
        ) {
            Text(text = freq, fontSize = 11.sp, color = colors.onBackgroundVariant.copy(alpha = 0.68f))
        }
        Slider(
            value = band.db.coerceIn(band.minDb, band.maxDb),
            onValueChange = onGain,
            valueRange = band.minDb..band.maxDb,
            enabled = enabled,
            modifier = Modifier.weight(1f),
        )
        Spacer(Modifier.width(6.dp))
        Text(
            text = formatDb(band.db),
            fontSize = 11.sp,
            color = colors.onBackgroundVariant,
            textAlign = TextAlign.End,
            modifier = Modifier.width(44.dp),
        )
    }
}

/** 空间/低音的百分比滑杆：0..1000 映射到 0..100%，右显示 `${(v/10).round()}%`。 */
@Composable
private fun PercentSliderRow(
    label: String,
    value: Int,
    onValue: (Int) -> Unit,
    colors: top.yukonga.miuix.kmp.theme.Colors,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(text = label, fontSize = 12.sp, color = colors.onBackground)
        Spacer(Modifier.weight(1f))
        Text(
            text = "${Math.round(value / 10f)}%",
            fontSize = 12.sp,
            color = colors.primary,
        )
    }
    Slider(
        value = value.coerceIn(0, 1000) / 1000f,
        onValueChange = { onValue((it * 1000f).toInt()) },
        valueRange = 0f..1f,
        modifier = Modifier.fillMaxWidth(),
    )
}

private fun formatDb(db: Float): String {
    val rounded = Math.round(db * 10f) / 10f
    return if (rounded >= 0.05f) "+${rounded}" else if (rounded <= -0.05f) "$rounded" else "0"
}

/** 点频率标签弹出精确输入，输完确认即生效。 */
@Composable
private fun BandValueDialog(
    band: EqBand,
    onDismiss: () -> Unit,
    onConfirm: (Float) -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    var text by remember(band.index) { mutableStateOf(formatDbForInput(band.db)) }
    val parsed = text.toFloatOrNull()

    Dialog(onDismissRequest = onDismiss) {
        Column(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(24.dp))
                .background(colors.surface)
                .padding(20.dp),
        ) {
            Text(
                text = "调整 ${band.freqHz}Hz",
                fontSize = 16.sp,
                fontWeight = FontWeight.Medium,
                color = colors.onBackground,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = "范围 ${formatDb(band.minDb)} ~ ${formatDb(band.maxDb)} dB",
                fontSize = 11.sp,
                color = colors.onBackgroundVariant,
            )
            Spacer(Modifier.height(14.dp))
            Box(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(colors.background)
                    .padding(horizontal = 14.dp, vertical = 12.dp),
            ) {
                BasicTextField(
                    value = text,
                    onValueChange = { input ->
                        if (input.length <= 6 && input.all { it.isDigit() || it == '-' || it == '.' }) {
                            text = input
                        }
                    },
                    singleLine = true,
                    textStyle = TextStyle(fontSize = 16.sp, color = colors.onBackground),
                    cursorBrush = SolidColor(colors.primary),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                )
            }
            Spacer(Modifier.height(18.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                DialogButton(label = "取消", filled = false, onClick = onDismiss, modifier = Modifier.weight(1f))
                DialogButton(
                    label = "确定",
                    filled = true,
                    onClick = {
                        val v = parsed ?: band.db
                        onConfirm(v.coerceIn(band.minDb, band.maxDb))
                    },
                    enabled = parsed != null,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

private fun formatDbForInput(db: Float): String {
    val rounded = Math.round(db * 10f) / 10f
    return if (rounded == 0f) "0" else rounded.toString()
}

@Composable
private fun DialogButton(
    label: String,
    filled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val colors = MiuixTheme.colorScheme
    Box(
        modifier
            .clip(RoundedCornerShape(14.dp))
            .background(if (filled) colors.primary.copy(alpha = if (enabled) 1f else 0.4f) else colors.background)
            .clickable(enabled = enabled) { onClick() }
            .padding(vertical = 11.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            fontSize = 14.sp,
            fontWeight = FontWeight.Medium,
            color = if (filled) colors.onPrimary else colors.onBackground,
        )
    }
}
