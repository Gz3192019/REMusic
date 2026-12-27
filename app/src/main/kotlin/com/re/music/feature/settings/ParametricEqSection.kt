package com.re.music.feature.settings

import android.content.Context
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.re.music.feature.eq.MiniSwitch
import com.re.music.feature.eq.SectionCard
import com.re.music.play.dsp.MAX_PARAM_BANDS
import com.re.music.play.dsp.ParamEqBand
import com.re.music.play.dsp.ParamEqFilterType
import com.re.music.play.dsp.ParametricEqConfig
import com.re.music.play.dsp.ParametricEqJson
import com.re.music.play.dsp.formatParamFreq
import com.re.music.play.dsp.formatSignedDb
import com.re.music.play.dsp.paramFreqToSlider
import com.re.music.play.dsp.paramSliderToFreq
import com.re.music.play.dsp.parametricEqResponseDb
import java.util.Locale
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Slider
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 第 7.1 口「参数均衡器」卡片（挂在音效广场 DSP 精调之后、系统均衡器之前）。
 *
 * - 纯 App 内 DSP 计算，支持 Peak / Low Shelf / High Shelf 与前级，默认关闭；
 * - 滑杆跟手走微调（不清滤波器状态），开关/增删/导入走状态复位 + 3ms 淡入防爆音；
 * - 每个数值支持点击手动输入精确值；预设以 JSON 经 SAF 导入导出（用户自选文件位置）。
 */
@Composable
fun ParametricEqSection(
    config: ParametricEqConfig,
    onChange: (ParametricEqConfig, Boolean) -> Unit,
) {
    val context = LocalContext.current
    val colors = MiuixTheme.colorScheme
    val tertiary = colors.onBackgroundVariant.copy(alpha = 0.68f)
    val scope = rememberCoroutineScope()

    var inputSpec by remember { mutableStateOf<ParamInputSpec?>(null) }

    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        val snapshot = config
        scope.launch {
            val ok = withContext(Dispatchers.IO) {
                runCatching {
                    writeJsonToUri(context, uri, ParametricEqJson.encode(snapshot, presetName = "REmusic 参数 EQ"))
                }.getOrDefault(false)
            }
            Toast.makeText(
                context,
                if (ok) "已导出参数均衡器 JSON（${snapshot.bands.size} 段）" else "导出失败：无法写入所选位置",
                Toast.LENGTH_SHORT,
            ).show()
        }
    }

    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val text = withContext(Dispatchers.IO) {
                runCatching {
                    context.contentResolver.openInputStream(uri)?.use { it.readBytes().toString(Charsets.UTF_8) }
                }.getOrNull()
            }
            val decoded = ParametricEqJson.decode(text)
            if (decoded != null && decoded.bands.isNotEmpty()) {
                inputSpec = null
                onChange(decoded.copy(enabled = true), false)
                Toast.makeText(context, "已导入 ${decoded.bands.size} 个频段并开启", Toast.LENGTH_SHORT).show()
            } else {
                Toast.makeText(
                    context,
                    "导入失败：不是有效的参数均衡器 JSON（需含 bands，1~${MAX_PARAM_BANDS} 个有效频段）",
                    Toast.LENGTH_LONG,
                ).show()
            }
        }
    }

    SectionCard(
        title = "参数均衡器",
        subtitle = if (config.enabled) {
            "已开启 · ${config.bands.count { it.enabled }} 个频段工作（前级 ${formatSignedDb(config.preampDb)}）"
        } else {
            "未开启 · Peak / Low Shelf / High Shelf + 前级 + JSON 预设"
        },
        trailing = {
            MiniSwitch(
                checked = config.enabled,
                onCheckedChange = { on -> onChange(config.copy(enabled = on), false) },
            )
        },
    ) {
        Spacer(Modifier.height(8.dp))
        Text(
            text = "在解码后的自研 DSP 内计算，可与上方风格叠加；开启后自动旁路系统均衡器，避免两条链叠加染色。",
            fontSize = 11.5.sp,
            color = tertiary,
            lineHeight = 17.sp,
        )
        Spacer(Modifier.height(10.dp))

        val curveDb = remember(config) {
            val n = 120
            val logSpan = ln(1_000.0)
            FloatArray(n) { i ->
                val freq = exp(ln(20.0) + logSpan * (i.toDouble() / (n - 1)))
                parametricEqResponseDb(config, freq, 48_000).toFloat()
            }
        }
        ParamEqCurve(
            valuesDb = curveDb,
            enabled = config.enabled,
            modifier = Modifier
                .fillMaxWidth()
                .height(104.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(colors.surfaceVariant),
        )
        Spacer(Modifier.height(4.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("20Hz", fontSize = 10.sp, color = tertiary)
            Text("曲线为总频响预览 · 点数值精确输入", fontSize = 10.sp, color = tertiary)
            Text("20kHz", fontSize = 10.sp, color = tertiary)
        }

        ParamSliderRow(
            label = "前级",
            sliderPos = ((config.preampDb + 12f) / 24f).coerceIn(0f, 1f),
            display = formatSignedDb(config.preampDb),
            onSlider = { p -> onChange(config.copy(preampDb = -12f + p * 24f), true) },
            onValueClick = {
                inputSpec = ParamInputSpec(
                    title = "前级增益",
                    initialText = String.format(Locale.US, "%.1f", config.preampDb),
                    minValue = -12f,
                    maxValue = 12f,
                    hint = "单位 dB，范围 -12.0 ~ 12.0（多段提升前先用前级压低余量）",
                ) { v -> onChange(config.copy(preampDb = v), true) }
            },
        )

        Spacer(Modifier.height(8.dp))
        config.bands.forEachIndexed { index, band ->
            ParamBandEditor(
                index = index,
                band = band,
                canDelete = config.bands.size > 1,
                onUpdate = { next, smooth ->
                    val list = config.bands.toMutableList()
                    if (index in list.indices) {
                        list[index] = next
                        onChange(config.copy(bands = list), smooth)
                    }
                },
                onDelete = {
                    inputSpec = null
                    onChange(config.copy(bands = config.bands.filterIndexed { i, _ -> i != index }), false)
                },
                onRequestInput = { inputSpec = it },
            )
            Spacer(Modifier.height(8.dp))
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            ParamChip(
                label = if (config.bands.size >= MAX_PARAM_BANDS) "已满10段" else "+ 添加",
                selected = false,
                onClick = {
                    if (config.bands.size >= MAX_PARAM_BANDS) {
                        Toast.makeText(context, "参数均衡器最多支持 $MAX_PARAM_BANDS 段", Toast.LENGTH_SHORT).show()
                        return@ParamChip
                    }
                    inputSpec = null
                    val candidates = floatArrayOf(40f, 80f, 160f, 315f, 630f, 1_250f, 2_500f, 5_000f, 8_000f, 16_000f)
                    val f = candidates.firstOrNull { cand -> config.bands.none { abs(it.freqHz - cand) < cand * 0.12f } }
                        ?: (500f + config.bands.size * 1_200f).coerceAtMost(19_000f)
                    onChange(config.copy(bands = config.bands + ParamEqBand(type = ParamEqFilterType.PEAK, freqHz = f, gainDb = 2f)), false)
                },
            )
            ParamChip(
                label = "导入 JSON",
                selected = false,
                onClick = { importLauncher.launch(arrayOf("*/*")) },
            )
            ParamChip(
                label = "导出 JSON",
                selected = false,
                onClick = { exportLauncher.launch("REmusic-Parametric-EQ.json") },
            )
        }
    }

    val spec = inputSpec
    if (spec != null) {
        ParamNumberDialog(
            spec = spec,
            onDismiss = { inputSpec = null },
            onConfirm = { value ->
                spec.apply(value)
                inputSpec = null
            },
        )
    }
}

private data class ParamInputSpec(
    val title: String,
    val initialText: String,
    val minValue: Float,
    val maxValue: Float,
    val hint: String,
    val apply: (Float) -> Unit,
)

private fun writeJsonToUri(context: Context, uri: Uri, json: String): Boolean {
    val bytes = json.toByteArray(Charsets.UTF_8)
    // 优先 "wt"（截断写），防止覆盖已有更长文件时残留旧尾巴导致 JSON 解析失败
    val out = runCatching { context.contentResolver.openOutputStream(uri, "wt") }.getOrNull()
        ?: context.contentResolver.openOutputStream(uri, "w")
    out?.use { stream ->
        stream.write(bytes)
        stream.flush()
    }
    return out != null
}

@Composable
private fun ParamChip(label: String, selected: Boolean, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        cornerRadius = 12.dp,
        minHeight = 30.dp,
        minWidth = 0.dp,
        insideMargin = PaddingValues(horizontal = 9.dp, vertical = 5.dp),
        colors = if (selected) ButtonDefaults.buttonColorsPrimary() else ButtonDefaults.buttonColors(),
    ) {
        Text(
            text = label,
            fontSize = 11.5.sp,
            fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
            maxLines = 1,
        )
    }
}

@Composable
private fun ParamEqCurve(valuesDb: FloatArray, enabled: Boolean, modifier: Modifier = Modifier) {
    val colors = MiuixTheme.colorScheme
    val lineColor = if (enabled) colors.primary else colors.onBackgroundVariant.copy(alpha = 0.5f)
    val axisColor = colors.onBackgroundVariant.copy(alpha = 0.3f)
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val rangeDb = 18f
        val zeroY = h / 2f
        drawLine(color = axisColor, start = Offset(0f, zeroY), end = Offset(w, zeroY), strokeWidth = 1.5f)
        val path = Path()
        for (i in valuesDb.indices) {
            val x = w * i / (valuesDb.size - 1).coerceAtLeast(1)
            val db = if (enabled) valuesDb[i].coerceIn(-rangeDb, rangeDb) else 0f
            val y = zeroY - (db / rangeDb) * (h * 0.45f)
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        drawPath(path = path, color = lineColor, style = Stroke(width = 3.dp.toPx()))
    }
}

@Composable
private fun ParamBandEditor(
    index: Int,
    band: ParamEqBand,
    canDelete: Boolean,
    onUpdate: (ParamEqBand, Boolean) -> Unit,
    onDelete: () -> Unit,
    onRequestInput: (ParamInputSpec) -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    val tertiary = colors.onBackgroundVariant.copy(alpha = 0.68f)
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(colors.surfaceVariant.copy(alpha = 0.55f))
            .padding(horizontal = 10.dp, vertical = 8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "#${index + 1}",
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = if (band.enabled) colors.primary else tertiary,
            )
            Spacer(Modifier.weight(1f))
            MiniSwitch(checked = band.enabled, onCheckedChange = { onUpdate(band.copy(enabled = it), false) })
            if (canDelete) {
                Spacer(Modifier.width(4.dp))
                Text(
                    text = "删",
                    fontSize = 12.sp,
                    color = colors.primary,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(onClick = onDelete)
                        .padding(horizontal = 6.dp, vertical = 4.dp),
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        ParamEqFilterType.entries.chunked(4).forEach { rowTypes ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                rowTypes.forEachIndexed { chipIndex, type ->
                    if (chipIndex > 0) Spacer(Modifier.width(4.dp))
                    ParamChip(type.shortLabel, band.type == type, onClick = { onUpdate(band.copy(type = type), true) })
                }
            }
            Spacer(Modifier.height(4.dp))
        }

        Spacer(Modifier.height(4.dp))
        ParamSliderRow(
            label = "频率",
            sliderPos = paramFreqToSlider(band.freqHz),
            display = formatParamFreq(band.freqHz),
            onSlider = { p -> onUpdate(band.copy(freqHz = paramSliderToFreq(p)), true) },
            onValueClick = {
                onRequestInput(
                    ParamInputSpec(
                        title = "频段 ${index + 1} 中心频率",
                        initialText = band.freqHz.roundToInt().toString(),
                        minValue = 20f,
                        maxValue = 20_000f,
                        hint = "单位 Hz，范围 20 ~ 20000（对数滑杆，数值可精确输入）",
                    ) { v -> onUpdate(band.copy(freqHz = v), true) },
                )
            },
        )
        if (band.type.usesGain) {
            ParamSliderRow(
                label = "增益",
                sliderPos = ((band.gainDb + 12f) / 24f).coerceIn(0f, 1f),
                display = formatSignedDb(band.gainDb),
                onSlider = { p -> onUpdate(band.copy(gainDb = -12f + p * 24f), true) },
                onValueClick = {
                    onRequestInput(
                        ParamInputSpec(
                            title = "频段 ${index + 1} 增益",
                            initialText = String.format(Locale.US, "%.1f", band.gainDb),
                            minValue = -12f,
                            maxValue = 12f,
                            hint = "单位 dB，范围 -12.0 ~ 12.0",
                        ) { v -> onUpdate(band.copy(gainDb = v), true) },
                    )
                },
            )
        } else {
            Text(
                text = when (band.type) {
                    ParamEqFilterType.ALL_PASS -> "全通只改变声音相位（不产生听感音量差，频响曲线保持 0dB 平直）"
                    ParamEqFilterType.NOTCH -> "陷波在中心频率处深挖一个坑，Q 越大坑越窄（常用于消除 50Hz 电流声）"
                    ParamEqFilterType.LOW_PASS -> "低通只保留截止频率以下的声音，截止频率以上衰减（截止点由频率决定）"
                    ParamEqFilterType.HIGH_PASS -> "高通只保留截止频率以上的声音，截止频率以下衰减（常用于切除低频轰鸣）"
                    else -> "带通只保留中心频率附近一段频带，两侧衰减；此类滤波器无需调节增益"
                },
                fontSize = 11.sp,
                color = tertiary,
                modifier = Modifier.padding(vertical = 6.dp),
            )
        }
        ParamSliderRow(
            label = "Q值",
            sliderPos = ((band.q - 0.3f) / 5.7f).coerceIn(0f, 1f),
            display = String.format(Locale.US, "%.2f", band.q),
            onSlider = { p -> onUpdate(band.copy(q = 0.3f + p * 5.7f), true) },
            onValueClick = {
                onRequestInput(
                    ParamInputSpec(
                        title = "频段 ${index + 1} Q 值",
                        initialText = String.format(Locale.US, "%.2f", band.q),
                        minValue = 0.3f,
                        maxValue = 6f,
                        hint = "范围 0.30 ~ 6.00（越大频带越窄；低架/高架建议 0.7 左右）",
                    ) { v -> onUpdate(band.copy(q = v), true) },
                )
            },
        )
        Text(
            text = band.type.label + " · 上限随采样率自动收敛保护",
            fontSize = 10.sp,
            color = tertiary,
            modifier = Modifier.padding(top = 2.dp),
        )
    }
}

@Composable
private fun ParamSliderRow(
    label: String,
    sliderPos: Float,
    display: String,
    onSlider: (Float) -> Unit,
    onValueClick: () -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    Row(Modifier.fillMaxWidth().padding(top = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, fontSize = 12.sp, color = colors.onBackground, modifier = Modifier.width(34.dp))
        Slider(
            value = sliderPos,
            onValueChange = onSlider,
            valueRange = 0f..1f,
            modifier = Modifier.weight(1f),
        )
        Spacer(Modifier.width(6.dp))
        Box(
            modifier = Modifier
                .width(74.dp)
                .clip(RoundedCornerShape(8.dp))
                .clickable(onClick = onValueClick)
                .padding(vertical = 4.dp),
        ) {
            Text(
                text = display,
                fontSize = 12.sp,
                color = colors.primary,
                textAlign = TextAlign.End,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun ParamNumberDialog(spec: ParamInputSpec, onDismiss: () -> Unit, onConfirm: (Float) -> Unit) {
    val colors = MiuixTheme.colorScheme
    val field = remember(spec) { TextFieldState(spec.initialText) }
    val parsed = field.text.toString().trim().toFloatOrNull()
        ?.takeIf { it.isFinite() && it >= spec.minValue && it <= spec.maxValue }

    Dialog(onDismissRequest = onDismiss) {
        Column(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(24.dp))
                .background(colors.surface)
                .padding(20.dp),
        ) {
            Text(spec.title, fontSize = 16.sp, fontWeight = FontWeight.Medium, color = colors.onBackground)
            Spacer(Modifier.height(4.dp))
            Text(spec.hint, fontSize = 11.5.sp, color = colors.onBackgroundVariant)
            Spacer(Modifier.height(14.dp))
            Box(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(colors.background)
                    .padding(horizontal = 14.dp, vertical = 12.dp),
            ) {
                BasicTextField(
                    state = field,
                    lineLimits = TextFieldLineLimits.SingleLine,
                    textStyle = TextStyle(fontSize = 16.sp, color = colors.onBackground),
                    cursorBrush = SolidColor(colors.primary),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                )
            }
            if (parsed == null) {
                Spacer(Modifier.height(6.dp))
                Text("请输入 ${spec.minValue} ~ ${spec.maxValue} 之间的数字", fontSize = 11.sp, color = colors.primary)
            }
            Spacer(Modifier.height(18.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                ParamChip("取消", selected = false, onClick = onDismiss)
                ParamChip("确定", selected = true, onClick = { parsed?.let { onConfirm(it) } })
            }
        }
    }
}
