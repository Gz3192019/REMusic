package com.re.music.feature.eq

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.re.music.play.CUSTOM_SOUND_PRESET
import com.re.music.play.EqBand
import com.re.music.play.PresetEq
import com.re.music.ui.design.Insets
import com.re.music.ui.design.Radii
import com.re.music.ui.design.UiStylePrefs
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Slider
import top.yukonga.miuix.kmp.basic.Switch
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.overlay.OverlayDialog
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
    if (UiStylePrefs.isMiuix()) {
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 6.dp),
            cornerRadius = 16.dp,
            insideMargin = PaddingValues(16.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(text = title, style = MiuixTheme.textStyles.title4, color = colors.onBackground)
                    Spacer(Modifier.height(2.dp))
                    Text(text = subtitle, style = MiuixTheme.textStyles.body2, color = colors.onBackgroundVariant)
                }
                if (trailing != null) trailing()
            }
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
    if (UiStylePrefs.isMiuix()) {
        // miuix 风格统一走官方原生开关（与设置主页一致，带原生滑动动画），非 miuix 保留兼容实现
        Switch(checked = checked, onCheckedChange = onCheckedChange)
        return
    }
    val colors = MiuixTheme.colorScheme
    Box(
        Modifier
            .size(width = 44.dp, height = 26.dp)
            .clip(RoundedCornerShape(50))
            .background(if (checked) colors.primary else colors.secondary)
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
    // v-1.0.56：改用 TextFieldState（value/onValueChange 重载已弃用）
    val field = remember(band.index) { TextFieldState(formatDbForInput(band.db)) }
    val text = field.text.toString()
    val parsed = text.toFloatOrNull()
    // v-1.0.140：弹窗换成 miuix 官方 OverlayDialog + TextField + TextButton，
    // show 用本地状态驱动，关闭时等退场动画结束（onDismissFinished）再通知调用方移除本节点。
    var visible by remember { mutableStateOf(true) }
    var pending by remember { mutableStateOf<Float?>(null) }

    OverlayDialog(
        show = visible,
        title = "调整 ${band.freqHz}Hz",
        summary = "范围 ${formatDb(band.minDb)} ~ ${formatDb(band.maxDb)} dB",
        onDismissRequest = { visible = false },
        onDismissFinished = {
            val v = pending
            if (v != null) onConfirm(v) else onDismiss()
        },
    ) {
        TextField(
            state = field,
            modifier = Modifier.fillMaxWidth(),
            // 只收数字、负号、小数点，最多 6 个字符；不符合就整次撤掉，和旧 onValueChange 的「忽略本次输入」一致
            inputTransformation = DbValueInputTransformation,
            lineLimits = TextFieldLineLimits.SingleLine,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        )
        Spacer(Modifier.height(14.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            TextButton(
                text = "取消",
                onClick = { visible = false },
                modifier = Modifier.weight(1f),
            )
            TextButton(
                text = "确定",
                onClick = {
                    val v = parsed ?: band.db
                    pending = v.coerceIn(band.minDb, band.maxDb)
                    visible = false
                },
                enabled = parsed != null,
                colors = ButtonDefaults.textButtonColorsPrimary(),
                modifier = Modifier.weight(1f),
            )
        }
    }
}

private val DbValueInputTransformation = InputTransformation {
    val input = asCharSequence().toString()
    if (input.length > 6 || input.any { !(it.isDigit() || it == '-' || it == '.') }) {
        revertAllChanges()
    }
}

private fun formatDbForInput(db: Float): String {
    val rounded = Math.round(db * 10f) / 10f
    return if (rounded == 0f) "0" else rounded.toString()
}
