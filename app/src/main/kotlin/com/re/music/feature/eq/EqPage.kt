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

/*
 * 音效控件的公用组件库。
 *
 * 这个文件原本是独立的「音效页」（照 Flutter 版 audio_effects.dart 一栏一栏搬过来的），
 * v0.15.61 起页面本身合并进了 `feature/settings/SoundEffectsPage.kt` 的音效广场——
 * 主音色二选一、叠加项、播放参数、设备音效都在那一页，不再有第二个入口。
 *
 * 留在这里的是当时抽出来的控件：SectionCard / MiniSwitch / ChoiceChip / BandRow /
 * PercentSliderRow / BandValueDialog，音效广场直接 import 复用，
 * 保证卡片圆角、描边、字号与设置页其余部分仍是同一套。
 */

/** 老版 _SectionCard：水平边距 page、top 10、内边距 16/14/16/14、surface + hairline 描边。 */
@Composable
internal fun SectionCard(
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

internal fun statusText(eq: PresetEq): String {
    if (eq.presetId == CUSTOM_SOUND_PRESET) return "当前：自定义"
    val preset = PresetEq.soundPresets.firstOrNull { it.id == eq.presetId }
    return if (preset == null) "当前：自定义" else "当前：${preset.name} · 点选即生效"
}

/** 老版 _MiniSwitch：44×26、内 3 padding、pill 轨道、20dp 白圆 + 阴影。 */
@Composable
internal fun MiniSwitch(checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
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
internal fun ChoiceChip(label: String, selected: Boolean, onClick: () -> Unit) {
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
internal fun BandRow(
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
internal fun PercentSliderRow(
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
internal fun BandValueDialog(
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
