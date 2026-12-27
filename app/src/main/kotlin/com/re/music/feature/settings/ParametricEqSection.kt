package com.re.music.feature.settings

import android.content.Context
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.re.music.feature.eq.MiniSwitch
import com.re.music.feature.eq.SectionCard
import com.re.music.play.dsp.MAX_PARAM_BANDS
import com.re.music.play.dsp.ParamEqBand
import com.re.music.play.dsp.ParamEqFilterType
import com.re.music.play.dsp.ParamEqPresets
import com.re.music.play.dsp.ParametricEqConfig
import com.re.music.play.dsp.ParametricEqJson
import com.re.music.play.dsp.formatParamFreq
import com.re.music.play.dsp.formatSignedDb
import com.re.music.play.dsp.paramFreqToSlider
import com.re.music.play.dsp.paramSliderToFreq
import com.re.music.play.dsp.parametricEqResponseDb
import java.util.Locale
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.Slider
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 参数均衡器卡片（v1.0.131 常显编辑台版）：
 *
 * - 彻底移除「展开 / 收起」文字与频段手风琴：曲线、预设、频段矩阵与参数编辑台全部常显；
 * - 频响曲线实时弹性形变（开关开启时渐显主色），曲线上可直接点选频段节点；
 * - 全量频段以 5 列序号矩阵一览（启用状态点 + 频率），单段精调在下方固定编辑台内 Crossfade 切换，
 *   避免十套滑杆同时铺满屏幕造成视觉拥挤；
 * - 选预设、拖参数或拖滑杆即自动启用参数 EQ；8 种滤波类型、精确数值输入与 SAF JSON 导入导出保持不变。
 */
@Composable
fun ParametricEqSection(
    config: ParametricEqConfig,
    onChange: (ParametricEqConfig, Boolean) -> Unit,
) {
    val context = LocalContext.current
    val colors = MiuixTheme.colorScheme
    val tertiary = colors.onBackgroundVariant.copy(alpha = 0.72f)
    val scope = rememberCoroutineScope()

    var inputSpec by remember { mutableStateOf<ParamInputSpec?>(null) }
    var selectedBandIndex by remember { mutableIntStateOf(0) }
    val safeBandIndex = if (config.bands.isEmpty()) 0 else selectedBandIndex.coerceIn(0, config.bands.lastIndex)

    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        val snapshot = config
        scope.launch {
            val ok = withContext(Dispatchers.IO) {
                writeParamJsonToUri(
                    context,
                    uri,
                    ParametricEqJson.encode(snapshot, presetName = "REmusic 参数 EQ"),
                )
            }
            Toast.makeText(context, if (ok) "参数 EQ 预设已导出（${snapshot.bands.size} 段）" else "导出失败", Toast.LENGTH_SHORT).show()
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
            val decoded = text?.let { ParametricEqJson.decode(it) }
            if (decoded != null && decoded.bands.isNotEmpty()) {
                onChange(decoded.copy(enabled = true).sanitized(), false)
                selectedBandIndex = 0
                Toast.makeText(context, "已导入 ${decoded.bands.size} 个频段并开启", Toast.LENGTH_SHORT).show()
            } else {
                Toast.makeText(context, "导入失败：不是有效的参数均衡器 JSON", Toast.LENGTH_LONG).show()
            }
        }
    }

    SectionCard(
        title = "参数均衡器",
        subtitle = if (config.enabled) "App 内 DSP 多段滤波 · 正在处理" else "已旁路 · 选预设或拖参数会自动开启",
        trailing = {
            MiniSwitch(
                checked = config.enabled,
                onCheckedChange = { on -> onChange(config.copy(enabled = on).sanitized(), false) },
            )
        },
    ) {
        Spacer(Modifier.height(10.dp))
        ParamEqCurveCard(
            config = config,
            selectedIndex = safeBandIndex,
            onSelectBand = { index -> selectedBandIndex = index },
        )

        Spacer(Modifier.height(12.dp))
        SectionCaption("音色预设", if (config.enabled) "前级 ${formatSignedDb(config.preampDb)}" else "当前旁路")
        Spacer(Modifier.height(6.dp))
        val activePresetId = remember(config) {
            ParamEqPresets.presets.firstOrNull { p ->
                val applied = p.applyTo(config)
                applied.preampDb == config.preampDb && applied.bands == config.bands
            }?.id
        }
        ParamEqPresets.presets.chunked(4).forEach { rowItems ->
            Row(
                Modifier.fillMaxWidth().padding(bottom = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                rowItems.forEach { preset ->
                    AnimatedChip(
                        label = preset.label,
                        selected = activePresetId == preset.id,
                        onClick = {
                            onChange(preset.applyTo(config), false)
                            selectedBandIndex = 0
                        },
                        modifier = Modifier.weight(1f),
                    )
                }
                repeat(4 - rowItems.size) { Spacer(Modifier.weight(1f)) }
            }
        }

        Spacer(Modifier.height(6.dp))
        ParamSliderRow(
            label = "前级",
            sliderPos = ((config.preampDb - ParametricEqConfig.MIN_PREAMP_DB) /
                (ParametricEqConfig.MAX_PREAMP_DB - ParametricEqConfig.MIN_PREAMP_DB)).coerceIn(0f, 1f),
            display = formatSignedDb(config.preampDb),
            onSlider = { pos ->
                val db = ParametricEqConfig.MIN_PREAMP_DB + pos *
                    (ParametricEqConfig.MAX_PREAMP_DB - ParametricEqConfig.MIN_PREAMP_DB)
                onChange(config.copy(preampDb = db, enabled = true).sanitized(), true)
            },
            onValueClick = {
                inputSpec = ParamInputSpec(
                    title = "前级增益",
                    hint = "范围 ${ParametricEqConfig.MIN_PREAMP_DB} ~ ${ParametricEqConfig.MAX_PREAMP_DB} dB",
                    initialText = String.format(Locale.US, "%.1f", config.preampDb),
                    minValue = ParametricEqConfig.MIN_PREAMP_DB,
                    maxValue = ParametricEqConfig.MAX_PREAMP_DB,
                ) { value -> onChange(config.copy(preampDb = value, enabled = true).sanitized(), true) }
            },
        )

        Spacer(Modifier.height(10.dp))
        SectionCaption("频段矩阵", "${config.bands.size} / $MAX_PARAM_BANDS 段 · 点序号或曲线节点切换")
        Spacer(Modifier.height(6.dp))
        config.bands.chunked(5).forEachIndexed { chunkIndex, rowItems ->
            Row(
                Modifier.fillMaxWidth().padding(bottom = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                rowItems.forEachIndexed { localIndex, band ->
                    val globalIndex = chunkIndex * 5 + localIndex
                    BandMatrixCell(
                        number = globalIndex + 1,
                        band = band,
                        selected = globalIndex == safeBandIndex,
                        onClick = { selectedBandIndex = globalIndex },
                        modifier = Modifier.weight(1f),
                    )
                }
                repeat(5 - rowItems.size) { Spacer(Modifier.weight(1f)) }
            }
        }

        Spacer(Modifier.height(4.dp))
        SectionCard(
            title = "频段参数编辑",
            subtitle = if (safeBandIndex < config.bands.size) {
                "第 ${safeBandIndex + 1} 段 · ${config.bands[safeBandIndex].type.label} · ${formatParamFreq(config.bands[safeBandIndex].freqHz)}"
            } else "暂无频段",
        ) {
            if (config.bands.isEmpty()) {
                Spacer(Modifier.height(8.dp))
                Text("当前没有频段，点击下方「添加频段」开始调音。", fontSize = 12.sp, color = tertiary)
            } else {
                Column(
                    Modifier.animateContentSize(
                        animationSpec = spring(dampingRatio = 0.86f, stiffness = Spring.StiffnessMediumLow),
                    ),
                ) {
                    Crossfade(
                        targetState = safeBandIndex,
                        animationSpec = tween(240),
                        label = "bandEditorFade",
                    ) { index ->
                        val band = config.bands.getOrNull(index)
                        if (band != null) {
                            ParamBandEditor(
                                band = band,
                                index = index,
                                canDelete = config.bands.size > 1,
                                onBandChange = { updated, smooth -> onChange(updateBandAt(config, index, updated), smooth) },
                                onDelete = {
                                    val nextBands = config.bands.filterIndexed { i, _ -> i != index }
                                    onChange(config.copy(bands = nextBands).sanitized(), false)
                                    selectedBandIndex = selectedBandIndex.coerceAtMost((nextBands.size - 1).coerceAtLeast(0))
                                },
                                onValueInput = { spec -> inputSpec = spec },
                            )
                        }
                    }
                }
            }
            Spacer(Modifier.height(6.dp))
            SubtleLine()
            Spacer(Modifier.height(8.dp))
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextAction("＋ 添加频段", enabled = config.bands.size < MAX_PARAM_BANDS) {
                    val added = ParamEqBand(
                        type = ParamEqFilterType.PEAK,
                        freqHz = suggestFreq(config.bands),
                        gainDb = 0f,
                    ).sanitized()
                    val next = (config.bands + added).take(MAX_PARAM_BANDS)
                    onChange(config.copy(bands = next, enabled = true).sanitized(), false)
                    selectedBandIndex = (next.size - 1).coerceAtLeast(0)
                }
                TextAction("导入 JSON", enabled = true) { importLauncher.launch(arrayOf("application/json", "text/*")) }
                TextAction("导出 JSON", enabled = true) {
                    exportLauncher.launch("remusic-param-eq.json")
                }
            }
        }
    }

    inputSpec?.let { spec ->
        ParamNumberDialog(
            spec = spec,
            onDismiss = { inputSpec = null },
            onConfirm = { v ->
                spec.onConfirm(v)
                inputSpec = null
            },
        )
    }
}

private fun updateBandAt(config: ParametricEqConfig, index: Int, updated: ParamEqBand): ParametricEqConfig {
    val nextBands = config.bands.mapIndexed { i, b -> if (i == index) updated else b }
    return config.copy(bands = nextBands, enabled = true).sanitized()
}

private fun suggestFreq(existing: List<ParamEqBand>): Float {
    val defaults = listOf(60f, 150f, 350f, 800f, 1_500f, 3_000f, 6_000f, 12_000f)
    return defaults.firstOrNull { d -> existing.none { kotlin.math.abs(paramFreqToSlider(it.freqHz) - paramFreqToSlider(d)) < 0.08f } } ?: 1_000f
}

private data class ParamInputSpec(
    val title: String,
    val hint: String,
    val initialText: String,
    val minValue: Float,
    val maxValue: Float,
    val onConfirm: (Float) -> Unit,
)

@Composable
private fun SectionCaption(title: String, trailingText: String) {
    val colors = MiuixTheme.colorScheme
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(title, fontSize = 12.sp, fontWeight = FontWeight.Medium, color = colors.onBackground, modifier = Modifier.weight(1f))
        Text(trailingText, fontSize = 11.sp, color = colors.onBackgroundVariant, maxLines = 1)
    }
}

@Composable
private fun SubtleLine() {
    Box(Modifier.fillMaxWidth().height(1.dp).background(MiuixTheme.colorScheme.surfaceVariant))
}

@Composable
private fun ParamEqCurveCard(
    config: ParametricEqConfig,
    selectedIndex: Int,
    onSelectBand: (Int) -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    val sampleCount = 96
    val targetCurve = remember(config) {
        val previewCfg = config.copy(enabled = true)
        FloatArray(sampleCount) { i ->
            val f = 20.0 * exp((i.toDouble() / (sampleCount - 1)) * ln(1_000.0))
            parametricEqResponseDb(previewCfg, f, 48_000).toFloat().coerceIn(-24f, 24f)
        }
    }
    val shownCurve = remember { mutableStateOf(targetCurve) }
    val lastTarget = remember { mutableStateOf(targetCurve) }
    val morph = remember { Animatable(1f) }

    LaunchedEffect(targetCurve) {
        if (lastTarget.value === targetCurve) return@LaunchedEffect
        lastTarget.value = targetCurve
        val from = shownCurve.value
        morph.snapTo(0f)
        morph.animateTo(
            targetValue = 1f,
            animationSpec = spring(dampingRatio = 0.86f, stiffness = Spring.StiffnessMediumLow),
        ) {
            val t = morph.value
            shownCurve.value = FloatArray(targetCurve.size) { i ->
                val startV = from.getOrElse(i) { 0f }
                startV + (targetCurve[i] - startV) * t
            }
        }
    }

    val strokeColor by animateColorAsState(
        targetValue = if (config.enabled) colors.primary else colors.primary.copy(alpha = 0.55f),
        animationSpec = tween(280),
        label = "paramCurveStroke",
    )
    val fillTop by animateColorAsState(
        targetValue = if (config.enabled) colors.primary.copy(alpha = 0.22f) else colors.primary.copy(alpha = 0.07f),
        animationSpec = tween(280),
        label = "paramCurveFill",
    )
    val nodeInactiveColor by animateColorAsState(
        targetValue = colors.surface,
        animationSpec = tween(220),
        label = "paramNodeSurface",
    )
    val padHorizontal = 10.dp

    Box(
        Modifier
            .fillMaxWidth()
            .height(144.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(colors.surfaceVariant.copy(alpha = 0.42f))
            .pointerInput(config.bands.map { it.freqHz }) {
                detectTapGestures { offset ->
                    if (config.bands.isEmpty()) return@detectTapGestures
                    val leftPx = padHorizontal.toPx()
                    val usableW = (size.width - 2 * leftPx).coerceAtLeast(1f)
                    val tapPos = ((offset.x - leftPx) / usableW).coerceIn(0f, 1f)
                    var bestIndex = 0
                    var bestDist = Float.MAX_VALUE
                    config.bands.forEachIndexed { index, band ->
                        val dist = kotlin.math.abs(paramFreqToSlider(band.freqHz) - tapPos)
                        if (dist < bestDist) {
                            bestDist = dist
                            bestIndex = index
                        }
                    }
                    onSelectBand(bestIndex)
                }
            },
    ) {
        Canvas(Modifier.fillMaxWidth().height(120.dp).padding(horizontal = 10.dp)) {
            val w = size.width
            val h = size.height
            val dbToY: (Float) -> Float = { db -> h / 2f - (db / 24f).coerceIn(-1f, 1f) * (h * 0.42f) }
            val gridColor = colors.surfaceVariant
            for (frac in listOf(0.16f, 0.32f, 0.5f, 0.68f, 0.84f)) {
                val x = w * frac
                drawLine(gridColor, Offset(x, 0f), Offset(x, h), 1.dp.toPx())
            }
            drawLine(colors.onBackgroundVariant.copy(alpha = 0.22f), Offset(0f, h / 2f), Offset(w, h / 2f), 1.dp.toPx())

            val points = shownCurve.value
            val path = Path()
            points.forEachIndexed { i, db ->
                val x = w * i / (points.size - 1).toFloat()
                val y = dbToY(db)
                if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            val fill = Path().apply {
                addPath(path)
                lineTo(w, h)
                lineTo(0f, h)
                close()
            }
            drawPath(
                path = fill,
                brush = Brush.verticalGradient(listOf(fillTop, Color.Transparent), startY = 0f, endY = h),
            )
            drawPath(path = path, color = strokeColor, style = Stroke(width = 2.2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))

            val previewCfg = config.copy(enabled = true)
            config.bands.forEachIndexed { index, band ->
                val x = w * paramFreqToSlider(band.freqHz)
                val yDb = parametricEqResponseDb(previewCfg, band.freqHz.toDouble(), 48_000).toFloat()
                val y = dbToY(yDb).coerceIn(8.dp.toPx(), h - 8.dp.toPx())
                val selected = index == selectedIndex
                val radius = if (selected) 5.5.dp.toPx() else 4.2.dp.toPx()
                if (selected) {
                    drawCircle(color = strokeColor.copy(alpha = 0.18f), radius = radius * 2f, center = Offset(x, y))
                }
                drawCircle(
                    color = if (!band.enabled) nodeInactiveColor.copy(alpha = 0.6f) else if (selected) strokeColor else nodeInactiveColor,
                    radius = radius,
                    center = Offset(x, y),
                )
                drawCircle(
                    color = if (selected) strokeColor else strokeColor.copy(alpha = 0.65f),
                    radius = radius,
                    center = Offset(x, y),
                    style = Stroke(width = 1.6.dp.toPx()),
                )
            }
        }
        Row(
            Modifier.fillMaxWidth().align(Alignment.BottomCenter).padding(start = 12.dp, end = 12.dp, bottom = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            val hintColor = colors.onBackgroundVariant.copy(alpha = 0.7f)
            Text("20Hz", fontSize = 10.sp, color = hintColor)
            Text("200Hz", fontSize = 10.sp, color = hintColor)
            Text("2kHz", fontSize = 10.sp, color = hintColor)
            Text("20kHz", fontSize = 10.sp, color = hintColor)
        }
    }
}

@Composable
private fun BandMatrixCell(
    number: Int,
    band: ParamEqBand,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MiuixTheme.colorScheme
    val bg by animateColorAsState(
        targetValue = if (selected) colors.primary else colors.surfaceVariant,
        animationSpec = tween(220),
        label = "bandCellBg",
    )
    val fg by animateColorAsState(
        targetValue = if (selected) colors.onPrimary else colors.onBackground,
        animationSpec = tween(220),
        label = "bandCellFg",
    )
    val subFg by animateColorAsState(
        targetValue = if (selected) colors.onPrimary.copy(alpha = 0.85f) else colors.onBackgroundVariant,
        animationSpec = tween(220),
        label = "bandCellSubFg",
    )
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.95f else 1f,
        animationSpec = spring(dampingRatio = 0.7f, stiffness = Spring.StiffnessMedium),
        label = "bandCellScale",
    )
    Column(
        modifier = modifier
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .height(50.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(bg)
            .clickable(interactionSource = source, indication = null, onClick = onClick)
            .padding(horizontal = 2.dp, vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .size(4.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(if (band.enabled) fg else subFg.copy(alpha = 0.5f)),
            )
            Spacer(Modifier.width(3.dp))
            Text("#$number", fontSize = 11.sp, fontWeight = FontWeight.Medium, color = fg, maxLines = 1)
        }
        Spacer(Modifier.height(2.dp))
        Text(compactFreqLabel(band.freqHz), fontSize = 10.sp, color = subFg, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

private fun compactFreqLabel(hz: Float): String =
    if (hz >= 1_000f) {
        String.format(Locale.US, "%.1fk", hz / 1_000f).replace(".0k", "k")
    } else {
        "${hz.roundToInt()}"
    }

@Composable
private fun ParamBandEditor(
    band: ParamEqBand,
    index: Int,
    canDelete: Boolean,
    onBandChange: (ParamEqBand, Boolean) -> Unit,
    onDelete: () -> Unit,
    onValueInput: (ParamInputSpec) -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    Spacer(Modifier.height(10.dp))
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text("第 ${index + 1} 段", fontSize = 13.sp, fontWeight = FontWeight.Medium, color = colors.onBackground, modifier = Modifier.weight(1f))
        if (canDelete) {
            Text(
                text = "删除",
                fontSize = 12.sp,
                color = colors.onBackgroundVariant,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(onClick = onDelete)
                    .padding(horizontal = 8.dp, vertical = 4.dp),
            )
        }
        Spacer(Modifier.width(6.dp))
        MiniSwitch(checked = band.enabled, onCheckedChange = { on -> onBandChange(band.copy(enabled = on), false) })
    }

    Spacer(Modifier.height(8.dp))
    ParamEqFilterType.entries.chunked(4).forEach { rowTypes ->
        Row(
            Modifier.fillMaxWidth().padding(bottom = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            rowTypes.forEach { type ->
                AnimatedChip(
                    label = type.shortLabel,
                    selected = band.type == type,
                    onClick = { onBandChange(band.copy(type = type).sanitized(), false) },
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }

    Spacer(Modifier.height(2.dp))
    ParamSliderRow(
        label = "频率",
        sliderPos = paramFreqToSlider(band.freqHz),
        display = formatParamFreq(band.freqHz),
        onSlider = { pos -> onBandChange(band.copy(freqHz = paramSliderToFreq(pos), enabled = true), true) },
        onValueClick = {
            onValueInput(
                ParamInputSpec(
                    title = "中心频率（Hz）",
                    hint = "范围 ${ParamEqBand.MIN_FREQ_HZ.roundToInt()} ~ ${ParamEqBand.MAX_FREQ_HZ.roundToInt()} Hz",
                    initialText = band.freqHz.roundToInt().toString(),
                    minValue = ParamEqBand.MIN_FREQ_HZ,
                    maxValue = ParamEqBand.MAX_FREQ_HZ,
                ) { v -> onBandChange(band.copy(freqHz = v, enabled = true), true) },
            )
        },
    )
    Crossfade(targetState = band.type.usesGain, animationSpec = tween(200), label = "gainSlot") { usesGain ->
        if (usesGain) {
            ParamSliderRow(
                label = "增益",
                sliderPos = ((band.gainDb - ParamEqBand.MIN_GAIN_DB) / (ParamEqBand.MAX_GAIN_DB - ParamEqBand.MIN_GAIN_DB)).coerceIn(0f, 1f),
                display = formatSignedDb(band.gainDb),
                onSlider = { pos ->
                    val gain = ParamEqBand.MIN_GAIN_DB + pos * (ParamEqBand.MAX_GAIN_DB - ParamEqBand.MIN_GAIN_DB)
                    onBandChange(band.copy(gainDb = gain, enabled = true), true)
                },
                onValueClick = {
                    onValueInput(
                        ParamInputSpec(
                            title = "增益（dB）",
                            hint = "范围 ${ParamEqBand.MIN_GAIN_DB.roundToInt()} ~ ${ParamEqBand.MAX_GAIN_DB.roundToInt()} dB",
                            initialText = String.format(Locale.US, "%.1f", band.gainDb),
                            minValue = ParamEqBand.MIN_GAIN_DB,
                            maxValue = ParamEqBand.MAX_GAIN_DB,
                        ) { v -> onBandChange(band.copy(gainDb = v, enabled = true), true) },
                    )
                },
            )
        } else {
            Box(Modifier.fillMaxWidth().height(40.dp).padding(start = 38.dp), contentAlignment = Alignment.CenterStart) {
                Text(
                    text = "${band.type.shortLabel}滤波器的衰减形态由频率与 Q 值决定，不使用增益量",
                    fontSize = 11.sp,
                    color = colors.onBackgroundVariant,
                    maxLines = 2,
                )
            }
        }
    }
    ParamSliderRow(
        label = "Q 值",
        sliderPos = ((band.q - ParamEqBand.MIN_Q) / (ParamEqBand.MAX_Q - ParamEqBand.MIN_Q)).coerceIn(0f, 1f),
        display = String.format(Locale.US, "%.2f", band.q),
        onSlider = { pos ->
            val q = ParamEqBand.MIN_Q + pos * (ParamEqBand.MAX_Q - ParamEqBand.MIN_Q)
            onBandChange(band.copy(q = q, enabled = true), true)
        },
        onValueClick = {
            onValueInput(
                ParamInputSpec(
                    title = "Q 值（品质因数）",
                    hint = "范围 ${ParamEqBand.MIN_Q} ~ ${ParamEqBand.MAX_Q}，越大频带越窄",
                    initialText = String.format(Locale.US, "%.2f", band.q),
                    minValue = ParamEqBand.MIN_Q,
                    maxValue = ParamEqBand.MAX_Q,
                ) { v -> onBandChange(band.copy(q = v, enabled = true), true) },
            )
        },
    )
    Spacer(Modifier.height(6.dp))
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
            value = sliderPos.coerceIn(0f, 1f),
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
private fun TextAction(label: String, enabled: Boolean, onClick: () -> Unit) {
    val colors = MiuixTheme.colorScheme
    val alpha by animateFloatAsState(
        targetValue = if (enabled) 1f else 0.4f,
        animationSpec = tween(200),
        label = "textActionAlpha",
    )
    Box(
        Modifier
            .graphicsLayer { this.alpha = alpha }
            .clip(RoundedCornerShape(8.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 6.dp),
    ) {
        Text(label, fontSize = 12.sp, color = colors.primary)
    }
}

private fun writeParamJsonToUri(context: Context, uri: Uri, json: String): Boolean =
    runCatching {
        context.contentResolver.openOutputStream(uri, "wt")?.use { out ->
            out.write(json.toByteArray(Charsets.UTF_8))
        } != null
    }.getOrDefault(false)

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
            Spacer(Modifier.height(8.dp))
            Text(
                text = if (parsed == null) "请输入 ${spec.minValue} ~ ${spec.maxValue} 之间的数字" else " ",
                fontSize = 11.sp,
                color = if (parsed == null) colors.primary else Color.Transparent,
            )
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(
                    Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(12.dp))
                        .background(colors.surfaceVariant)
                        .clickable(onClick = onDismiss)
                        .padding(vertical = 11.dp),
                    contentAlignment = Alignment.Center,
                ) { Text("取消", fontSize = 14.sp, color = colors.onBackground) }
                Box(
                    Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (parsed != null) colors.primary else colors.surfaceVariant)
                        .clickable(enabled = parsed != null) { parsed?.let(onConfirm) }
                        .padding(vertical = 11.dp),
                    contentAlignment = Alignment.Center,
                ) { Text("确定", fontSize = 14.sp, color = if (parsed != null) colors.onPrimary else colors.onBackgroundVariant) }
            }
        }
    }
}
