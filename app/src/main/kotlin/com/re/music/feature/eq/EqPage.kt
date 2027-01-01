package com.re.music.feature.eq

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
import androidx.compose.foundation.layout.width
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
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import com.re.music.play.CUSTOM_SOUND_PRESET
import com.re.music.play.EqBand
import com.re.music.play.PresetEq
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
import androidx.compose.ui.semantics.Role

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
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 6.dp),
        cornerRadius = 20.dp,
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
}

internal fun statusText(eq: PresetEq): String {
    if (eq.presetId == CUSTOM_SOUND_PRESET) return "当前：自定义"
    val preset = PresetEq.soundPresets.firstOrNull { it.id == eq.presetId }
    return if (preset == null) "当前：自定义" else "当前：${preset.name} · 点选即生效"
}

/** 音效页统一开关：走 miuix 官方 [Switch]。 */
@Composable
internal fun MiniSwitch(checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Switch(checked = checked, onCheckedChange = onCheckedChange)
}

/** 音效页统一选项按钮：走 miuix 官方 [Button]。 */
@Composable
internal fun ChoiceChip(label: String, selected: Boolean, onClick: () -> Unit) {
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
                .clickable(enabled = enabled, role = Role.Button) { onEdit() },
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
    val field = remember(band.index) { TextFieldState(formatDbForInput(band.db)) }
    val text = field.text.toString()
    val parsed = text.trim().toFloatOrNull()
    val inRange = parsed != null && parsed >= band.minDb && parsed <= band.maxDb
    val showError = text.isNotBlank() && !inRange
    // 弹窗本地 show 驱动，退场动画结束（onDismissFinished）后再通知外部移除节点（无闪烁收起动画）。
    // cancelled 区分「确认保存」与「取消/遮罩/系统返回」，退场期间再点取消或返回都只会触发一次 onDismiss（03）。
    var visible by remember { mutableStateOf(true) }
    var pending by remember { mutableStateOf<Float?>(null) }
    var cancelled by remember { mutableStateOf(false) }

    OverlayDialog(
        show = visible,
        title = "调整 ${band.freqHz}Hz",
        summary = "范围 ${formatDb(band.minDb)} ~ ${formatDb(band.maxDb)} dB",
        onDismissRequest = {
            cancelled = true
            pending = null
            visible = false
        },
        onDismissFinished = {
            val v = pending
            if (!cancelled && v != null) onConfirm(v) else onDismiss()
        },
    ) {
        // 退场动画期 OverlayDialog 自身 BackHandler 随 show=false 失效，这里吞掉返回防穿透下层页面
        val exitBackState = rememberNavigationEventState(currentInfo = NavigationEventInfo.None)
        NavigationBackHandler(
            state = exitBackState,
            isBackEnabled = !visible,
            onBackCancelled = {},
            onBackCompleted = {},
        )
        TextField(
            state = field,
            label = "频段增益 (dB)",
            useLabelAsPlaceholder = false,
            modifier = Modifier.fillMaxWidth(),
            // 只收数字、负号、小数点，最多 6 个字符；不符合就整次撤掉
            inputTransformation = DbValueInputTransformation,
            lineLimits = TextFieldLineLimits.SingleLine,
            // Ascii 键盘才保证有负号键（12：Number 键盘多数机型打不出负数增益）
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii),
        )
        if (showError) {
            Spacer(Modifier.height(4.dp))
            Text(
                text = if (parsed == null) {
                    "请输入有效数字"
                } else {
                    "超出范围（${formatDb(band.minDb)} ~ ${formatDb(band.maxDb)} dB）"
                },
                fontSize = 11.sp,
                color = colors.error,
            )
        }
        Spacer(Modifier.height(if (showError) 10.dp else 14.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            TextButton(
                text = "取消",
                onClick = {
                    if (!visible) return@TextButton
                    cancelled = true
                    pending = null
                    visible = false
                },
                enabled = visible,
                modifier = Modifier.weight(1f),
            )
            TextButton(
                text = "确定",
                onClick = {
                    if (!visible) return@TextButton
                    val v = parsed ?: return@TextButton
                    if (v !in band.minDb..band.maxDb) return@TextButton
                    cancelled = false
                    pending = v
                    visible = false
                },
                enabled = visible && inRange,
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
