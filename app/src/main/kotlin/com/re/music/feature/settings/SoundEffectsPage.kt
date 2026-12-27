package com.re.music.feature.settings

import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.re.music.data.SettingsStore
import com.re.music.feature.eq.BandRow
import com.re.music.feature.eq.BandValueDialog
import com.re.music.feature.eq.MiniSwitch
import com.re.music.feature.eq.SectionCard
import com.re.music.play.EqBand
import com.re.music.play.PlaybackController
import com.re.music.play.PresetEq
import com.re.music.play.SpatialPresets
import com.re.music.play.VendorSound
import com.re.music.play.dsp.DspAudioProcessor
import com.re.music.play.dsp.ParametricEqConfig
import com.re.music.play.dsp.SoundProfile
import com.re.music.play.dsp.SoundStyle
import com.re.music.play.dsp.SoundStyles
import com.re.music.play.kEqPresets
import com.re.music.ui.design.ImmersiveSubPage
import com.re.music.ui.design.Insets
import com.re.music.ui.design.LocalSubPageTopInset
import com.re.music.ui.design.Radii
import com.re.music.ui.design.UiStylePrefs
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Slider
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Speaker
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 音效广场（v1.0.131 全平铺与动效重做）：
 *
 * - 全页取消「展开 / 收起」文字入口，滑杆、预设、频段推子全部直接平铺展示；
 * - 信息架构收敛为四个主分区：音效风格、均衡与频响、空间与设备、切歌与输出；
 * - 风格从横向隐藏滚动改为双列常显网格；参数 EQ 采用频响曲线节点 + 频段序号矩阵 + 常显编辑台，
 *   兼顾「全部可见」与「不堆八套滑杆」的整洁度；
 * - 选中态、数值、曲线、开关与条件按钮全部接入颜色 / 弹簧 / Crossfade 过渡动画；
 * - 单页 LazyColumn 连续滚动，无分段 Tab；系统 EQ 句柄只在用户显式开启或点预设时创建。
 */
@Composable
fun SoundEffectsPage(
    eq: PresetEq,
    player: PlaybackController,
    currentStyleId: String,
    onSelectStyle: (SoundStyle) -> Unit,
    onTune: (Float, Float, Float, Float) -> Unit,
    onSystemEdited: () -> Unit,
    onToggleSystemEq: (Boolean) -> Unit,
    onBandDb: (Int, Float) -> Unit,
    onLoudness: (Int) -> Unit,
    onBypassAll: () -> Unit,
    onBack: () -> Unit,
    onParamEqChange: (ParametricEqConfig, Boolean) -> Unit,
    modifier: Modifier = Modifier,
    embedded: Boolean = false,
) {
    val context = LocalContext.current
    val colors = MiuixTheme.colorScheme
    val tertiary = colors.onBackgroundVariant.copy(alpha = 0.72f)

    var probe by remember { mutableStateOf<VendorSound.Probe?>(null) }
    LaunchedEffect(Unit) {
        probe = withContext(Dispatchers.IO) { VendorSound.probe(context) }
        player.syncCrossfadeFromStore()
    }

    var editBand by remember { mutableStateOf<EqBand?>(null) }
    var showPitchInput by remember { mutableStateOf(false) }
    var systemPresetName by remember { mutableStateOf<String?>(null) }

    var bass by remember { mutableFloatStateOf(SoundProfile.bassDb) }
    var clarity by remember { mutableFloatStateOf(SoundProfile.clarityDb) }
    var width by remember { mutableFloatStateOf(SoundProfile.width) }
    var space by remember { mutableFloatStateOf(SoundProfile.space) }
    var paramEqConfig by remember { mutableStateOf(SoundProfile.paramEq) }
    var hires by remember { mutableStateOf(SettingsStore(context).hiresPassthrough) }

    LaunchedEffect(currentStyleId) {
        bass = SoundProfile.bassDb
        clarity = SoundProfile.clarityDb
        width = SoundProfile.width
        space = SoundProfile.space
        paramEqConfig = SoundProfile.paramEq
    }

    val listState = rememberLazyListState()
    val sidePad = if (UiStylePrefs.isMiuix()) 12.dp else Insets.page

    val dspStyle = SoundStyles.byId(currentStyleId)
    val dspOn = currentStyleId != SoundStyles.OFF_ID && !paramEqConfig.enabled
    val sysOn = eq.eqActive && eq.available
    val spaceOn = eq.spatialEnabled || eq.loudnessMb > 0

    val body: @Composable () -> Unit = {
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(top = LocalSubPageTopInset.current, bottom = 32.dp),
        ) {
            // ① 顶部链路总览
            item(key = "signal-chain") {
                SignalChainCard(
                    dspOn = dspOn,
                    paramEqOn = paramEqConfig.enabled,
                    styleName = if (currentStyleId == SoundProfile.CUSTOM_ID) "自定义音色" else dspStyle?.name,
                    sysOn = sysOn,
                    spaceOn = spaceOn,
                    onBypassAll = {
                        onBypassAll()
                        systemPresetName = null
                    },
                )
            }

            // ② 音效风格：风格全量平铺 + 音色精调常显
            item(key = "label-style") { GroupLabel("音效风格") }
            item(key = "style-grid") {
                Column(
                    modifier = Modifier.padding(horizontal = sidePad, vertical = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    SoundStyles.all.chunked(2).forEach { rowStyles ->
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            rowStyles.forEach { s ->
                                StyleTile(
                                    style = s,
                                    selected = s.id == currentStyleId,
                                    onClick = {
                                        systemPresetName = null
                                        onSelectStyle(s)
                                        paramEqConfig = SoundProfile.paramEq
                                    },
                                    modifier = Modifier.weight(1f),
                                )
                            }
                            if (rowStyles.size == 1) Spacer(Modifier.weight(1f))
                        }
                    }
                }
            }
            item(key = "tune-card") {
                SectionCard(
                    title = "音色微调",
                    subtitle = if (dspOn) "低音 ${fmt1(bass)} · 清晰度 ${fmt1(clarity)} · 宽度 ${fmt2(width)}x" else "拖动滑杆即进入自定义 DSP 音色",
                    trailing = {
                        AccentPill(
                            label = "复位",
                            selected = false,
                            onClick = {
                                bass = 0f
                                clarity = 0f
                                width = 1f
                                space = 0f
                                onTune(0f, 0f, 1f, 0f)
                            },
                        )
                    },
                ) {
                    Spacer(Modifier.height(8.dp))
                    TuneSlider("低音", bass, -8f..8f) { v -> bass = v; onTune(v, clarity, width, space) }
                    TuneSlider("清晰度", clarity, -6f..6f) { v -> clarity = v; onTune(bass, v, width, space) }
                    TuneSlider("声场宽度", width, 0.5f..DspAudioProcessor.MAX_WIDTH) { v -> width = v; onTune(bass, clarity, v, space) }
                    TuneSlider("空间氛围", space, 0f..1f) { v -> space = v; onTune(bass, clarity, width, v) }
                }
            }

            // ③ 均衡与频响：系统 EQ 与参数 EQ 相邻，控制全部常显
            item(key = "label-eq") { GroupLabel("均衡与频响") }
            item(key = "system-eq") {
                SectionCard(
                    title = "系统均衡器",
                    subtitle = when {
                        sysOn -> "全局频段生效中 · App 音效已让位"
                        eq.probed && !eq.available -> "本机未开放系统均衡接口"
                        else -> "拖动频段或点选预设即自动开启"
                    },
                    trailing = {
                        MiniSwitch(checked = sysOn, onCheckedChange = onToggleSystemEq)
                    },
                ) {
                    Spacer(Modifier.height(10.dp))
                    kEqPresets.chunked(4).forEach { rowItems ->
                        Row(
                            Modifier.fillMaxWidth().padding(bottom = 6.dp),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            rowItems.forEach { preset ->
                                AnimatedChip(
                                    label = preset.name,
                                    selected = sysOn && systemPresetName == preset.name,
                                    onClick = {
                                        systemPresetName = preset.name
                                        eq.applyEqPreset(preset)
                                        onSystemEdited()
                                    },
                                    modifier = Modifier.weight(1f),
                                )
                            }
                            repeat(4 - rowItems.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                    if (eq.bands.isNotEmpty()) {
                        Spacer(Modifier.height(4.dp))
                        SubtleDivider()
                        Spacer(Modifier.height(6.dp))
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Text("频段微调", fontSize = 12.sp, color = colors.onBackgroundVariant, modifier = Modifier.weight(1f))
                            Text("点左侧频率精确输入", fontSize = 11.sp, color = tertiary)
                        }
                        Spacer(Modifier.height(2.dp))
                        SystemBandBars(eq.bands, sysOn)
                        eq.bands.forEach { band ->
                            BandRow(
                                band = band,
                                enabled = true,
                                onGain = { db ->
                                    systemPresetName = null
                                    onBandDb(band.index, db)
                                },
                                onEdit = { editBand = band },
                            )
                        }
                    } else if (!eq.probed || eq.available) {
                        Spacer(Modifier.height(4.dp))
                        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
                            AccentPill(
                                label = "开启均衡器显示频段推子",
                                selected = false,
                                onClick = { onToggleSystemEq(true) },
                            )
                        }
                    }
                }
            }
            item(key = "param-eq") {
                ParametricEqSection(
                    config = paramEqConfig,
                    onChange = { next, smooth ->
                        paramEqConfig = next
                        if (next.isProcessingActive) systemPresetName = null
                        onParamEqChange(next, smooth)
                    },
                )
            }

            // ④ 空间与设备
            item(key = "label-space") { GroupLabel("空间与设备") }
            item(key = "spatial-card") {
                SectionCard(
                    title = "空间与响度",
                    subtitle = when {
                        eq.spatialEnabled -> "环绕 ${eq.virtualizerStrength / 10}% · 低音 ${eq.bassStrength / 10}%"
                        eq.loudnessMb > 0 -> "响度 +${fmt1(eq.loudnessMb / 100f)}dB"
                        else -> "拖动参数会自动开启空间增强"
                    },
                    trailing = {
                        MiniSwitch(
                            checked = eq.spatialEnabled,
                            onCheckedChange = { on ->
                                eq.updateSpatialEnabled(on)
                                onSystemEdited()
                            },
                        )
                    },
                ) {
                    Spacer(Modifier.height(10.dp))
                    SpatialPresets.all.chunked(3).forEach { rowItems ->
                        Row(
                            Modifier.fillMaxWidth().padding(bottom = 6.dp),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            rowItems.forEach { preset ->
                                AnimatedChip(
                                    label = preset.label,
                                    selected = eq.spatialEnabled && eq.spatialPresetId == preset.id,
                                    onClick = {
                                        eq.selectSpatialPreset(preset)
                                        onSystemEdited()
                                    },
                                    modifier = Modifier.weight(1f),
                                )
                            }
                            repeat(3 - rowItems.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                    Spacer(Modifier.height(2.dp))
                    SpatialStrengthSlider("环绕强度", eq.virtualizerStrength) { v ->
                        eq.setSpatialStrength(v)
                        onSystemEdited()
                    }
                    SpatialStrengthSlider("低音增强", eq.bassStrength) { v ->
                        eq.setSpatialBass(v)
                        onSystemEdited()
                    }
                    Spacer(Modifier.height(8.dp))
                    SubtleDivider()
                    Spacer(Modifier.height(8.dp))
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text("响度增强", fontSize = 13.sp, color = colors.onBackground, modifier = Modifier.weight(1f))
                        Text(
                            text = if (eq.loudnessMb == 0) "关闭" else "+${fmt1(eq.loudnessMb / 100f)}dB",
                            fontSize = 12.sp,
                            color = if (eq.loudnessMb > 0) colors.primary else tertiary,
                        )
                    }
                    Slider(
                        value = (eq.loudnessMb / 100f).coerceIn(0f, 6f),
                        onValueChange = { onLoudness((it * 100f).toInt()) },
                        valueRange = 0f..6f,
                        steps = 5,
                    )
                    Spacer(Modifier.height(8.dp))
                    SubtleDivider()
                    Spacer(Modifier.height(10.dp))
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            painter = rememberSymbolPainter(MiuixIcons.Symbol.Speaker),
                            contentDescription = null,
                            tint = colors.primary,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(8.dp))
                        Column(Modifier.weight(1f)) {
                            Text("厂商音效", fontSize = 13.sp, color = colors.onBackground)
                            Text(
                                text = when {
                                    probe == null -> "正在检测厂商音效…"
                                    probe?.engines.isNullOrEmpty() -> "使用手机系统自带声音设置"
                                    else -> probe?.engines.orEmpty().joinToString("、") { it.name }
                                },
                                fontSize = 11.sp,
                                color = tertiary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        AccentPill(
                            label = "系统设置",
                            selected = false,
                            onClick = {
                                val opened = VendorSound.openSystemSound(context)
                                if (!opened) Toast.makeText(context, "未找到系统音效面板", Toast.LENGTH_SHORT).show()
                            },
                        )
                    }
                }
            }

            // ⑤ 切歌与输出
            item(key = "label-playback") { GroupLabel("切歌与输出") }
            item(key = "transition-card") {
                SectionCard(
                    title = "切歌过渡",
                    subtitle = "衔接时长可随时调整，开关独立控制启用",
                ) {
                    Spacer(Modifier.height(10.dp))
                    TransitionHeader(
                        title = "淡入淡出",
                        status = if (player.fadeEnabled) "起播淡入、暂停淡出 · ${player.fadeDurationMs}ms" else "已关闭 · 当前预设 ${player.fadeDurationMs}ms",
                        checked = player.fadeEnabled,
                        onChecked = { on ->
                            player.updateFadeEnabled(on)
                            SettingsStore(context).fadeEnabled = on
                        },
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(100 to "0.1s", 200 to "0.2s", 400 to "0.4s", 800 to "0.8s").forEach { (ms, label) ->
                            AnimatedChip(
                                label = label,
                                selected = player.fadeDurationMs == ms,
                                onClick = {
                                    player.setFadeDuration(ms)
                                    SettingsStore(context).fadeDurationMs = ms
                                },
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    SubtleDivider()
                    Spacer(Modifier.height(12.dp))
                    TransitionHeader(
                        title = "交叉淡入淡出",
                        status = if (player.crossfadeEnabled) "曲间重叠衔接 · ${player.crossfadeDurationMs / 1000} 秒" else "已关闭 · 当前预设 ${player.crossfadeDurationMs / 1000} 秒",
                        checked = player.crossfadeEnabled,
                        onChecked = { player.updateCrossfade(it, player.crossfadeDurationMs) },
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(1, 2, 3, 5, 8).forEach { sec ->
                            AnimatedChip(
                                label = "${sec}秒",
                                selected = player.crossfadeDurationMs == sec * 1000,
                                onClick = { player.updateCrossfade(player.crossfadeEnabled, sec * 1000) },
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }
            }
            item(key = "output-card") {
                SectionCard(
                    title = "播放输出",
                    subtitle = "高解析位深直通与音调微调",
                ) {
                    Spacer(Modifier.height(10.dp))
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("高解析直通", fontSize = 13.5.sp, color = colors.onBackground)
                            Text("下次冷启动按原生位深输出，开启后让位 App 音效", fontSize = 11.sp, color = tertiary)
                        }
                        MiniSwitch(
                            checked = hires,
                            onCheckedChange = { on ->
                                hires = on
                                SettingsStore(context).hiresPassthrough = on
                                Toast.makeText(
                                    context,
                                    "已保存 · 下次冷启动生效（后台播放中需先从最近任务划掉）",
                                    Toast.LENGTH_LONG,
                                ).show()
                            },
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    SubtleDivider()
                    Spacer(Modifier.height(10.dp))
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text("音调", fontSize = 13.5.sp, color = colors.onBackground, modifier = Modifier.weight(1f))
                        AnimatedVisibility(
                            visible = abs(player.pitch - 1f) >= 0.005f,
                            enter = fadeIn(tween(180)) + expandHorizontally(tween(200)),
                            exit = fadeOut(tween(150)) + shrinkHorizontally(tween(200)),
                        ) {
                            AccentPill(
                                label = "还原",
                                selected = false,
                                onClick = { player.updatePitch(1f) },
                                modifier = Modifier.padding(end = 6.dp),
                            )
                        }
                        val pitchTextColor by animateColorAsState(
                            targetValue = if (abs(player.pitch - 1f) < 0.005f) tertiary else colors.primary,
                            animationSpec = tween(220),
                            label = "pitchTextColor",
                        )
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(colors.surfaceVariant)
                                .clickable { showPitchInput = true }
                                .padding(horizontal = 10.dp, vertical = 4.dp),
                        ) {
                            Text(String.format(Locale.US, "%.2fx", player.pitch), fontSize = 12.sp, color = pitchTextColor)
                        }
                    }
                    Slider(
                        value = player.pitch.coerceIn(0.5f, 2.0f),
                        onValueChange = { player.updatePitch(it) },
                        valueRange = 0.5f..2f,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }

            item(key = "bypass") {
                Column(Modifier.padding(horizontal = sidePad).padding(top = 10.dp)) {
                    BypassBar(onClick = {
                        onBypassAll()
                        systemPresetName = null
                    })
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "一键关闭 App 音效与系统效果，听到异常声音时先用它恢复。",
                        fontSize = 11.sp,
                        color = tertiary,
                    )
                }
            }
        }
    }

    editBand?.let { band ->
        BandValueDialog(
            band = band,
            onDismiss = { editBand = null },
            onConfirm = { db ->
                systemPresetName = null
                onBandDb(band.index, db)
                editBand = null
            },
        )
    }
    if (showPitchInput) {
        PitchInputDialog(
            initialPitch = player.pitch,
            onDismiss = { showPitchInput = false },
            onConfirm = { value ->
                player.updatePitch(value)
                showPitchInput = false
            },
        )
    }

    if (embedded) {
        CompositionLocalProvider(LocalSubPageTopInset provides 10.dp) {
            Box(modifier.fillMaxSize()) { body() }
        }
    } else {
        ImmersiveSubPage(title = "音效广场", onBack = onBack, modifier = modifier) { body() }
    }
}

@Composable
private fun GroupLabel(text: String) {
    val colors = MiuixTheme.colorScheme
    val sidePad = if (UiStylePrefs.isMiuix()) 12.dp else Insets.page
    SmallTitle(
        text = text,
        modifier = Modifier.padding(start = sidePad + 2.dp, end = sidePad, top = 10.dp, bottom = 2.dp),
        textColor = colors.onBackgroundVariant,
    )
}

@Composable
private fun SubtleDivider() {
    Box(
        Modifier
            .fillMaxWidth()
            .height(1.dp)
            .background(MiuixTheme.colorScheme.surfaceVariant.copy(alpha = 0.85f)),
    )
}

@Composable
private fun SignalChainCard(
    dspOn: Boolean,
    paramEqOn: Boolean,
    styleName: String?,
    sysOn: Boolean,
    spaceOn: Boolean,
    onBypassAll: () -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    val tertiary = colors.onBackgroundVariant.copy(alpha = 0.72f)
    val anyOn = dspOn || paramEqOn || sysOn || spaceOn
    val statusText = when {
        sysOn && (dspOn || paramEqOn) -> "多条音效链同时生效，建议只保留一条"
        paramEqOn -> "参数均衡器处理中 · 峰值保护已就绪"
        dspOn -> "App DSP 音色处理中 · 峰值保护已开启"
        sysOn -> "系统均衡器处理中 · App 音效已让位"
        spaceOn -> "系统空间 / 响度增强生效中"
        else -> "原声直出 · 当前未挂载音效处理"
    }
    SectionCard(
        title = "当前音效链路",
        subtitle = statusText,
        trailing = {
            AnimatedVisibility(visible = anyOn, enter = fadeIn(tween(180)), exit = fadeOut(tween(180))) {
                AccentPill(label = "一键原声", selected = false, onClick = onBypassAll)
            }
        },
    ) {
        Spacer(Modifier.height(12.dp))
        Row(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(colors.surfaceVariant.copy(alpha = 0.45f))
                .padding(horizontal = 8.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ChainNode("音源", "PCM 解码", true, Modifier.weight(1f))
            Text("›", fontSize = 16.sp, color = tertiary, modifier = Modifier.padding(horizontal = 4.dp))
            ChainNode(
                title = "处理",
                value = when {
                    paramEqOn -> "参数 EQ"
                    sysOn -> "系统 EQ"
                    dspOn -> styleName ?: "DSP 音色"
                    else -> "直通旁路"
                },
                active = dspOn || paramEqOn || sysOn,
                modifier = Modifier.weight(1.2f),
            )
            Text("›", fontSize = 16.sp, color = tertiary, modifier = Modifier.padding(horizontal = 4.dp))
            ChainNode(
                title = "输出",
                value = if (spaceOn) "声场增强" else "扬声器",
                active = spaceOn || sysOn || dspOn || paramEqOn,
                modifier = Modifier.weight(1.05f),
            )
        }
    }
}

@Composable
private fun ChainNode(title: String, value: String, active: Boolean, modifier: Modifier = Modifier) {
    val colors = MiuixTheme.colorScheme
    val dotColor by animateColorAsState(
        targetValue = if (active) colors.primary else colors.onBackgroundVariant.copy(alpha = 0.32f),
        animationSpec = tween(260),
        label = "chainNodeDot",
    )
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(5.dp).clip(CircleShape).background(dotColor))
            Spacer(Modifier.width(4.dp))
            Text(title, fontSize = 11.sp, color = colors.onBackgroundVariant, maxLines = 1)
        }
        Spacer(Modifier.height(3.dp))
        Text(value, fontSize = 12.sp, fontWeight = FontWeight.Medium, color = colors.onBackground, maxLines = 1)
    }
}

@Composable
private fun StyleTile(style: SoundStyle, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val colors = MiuixTheme.colorScheme
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.975f else 1f,
        animationSpec = spring(dampingRatio = 0.68f, stiffness = Spring.StiffnessMedium),
        label = "styleTileScale",
    )
    val tileBg by animateColorAsState(
        targetValue = if (selected) colors.primary.copy(alpha = 0.12f) else colors.surface,
        animationSpec = tween(260),
        label = "styleTileBg",
    )
    val titleColor by animateColorAsState(
        targetValue = if (selected) colors.primary else colors.onBackground,
        animationSpec = tween(220),
        label = "styleTitleColor",
    )
    val curveColor by animateColorAsState(
        targetValue = if (selected) colors.primary else colors.onBackgroundVariant.copy(alpha = 0.6f),
        animationSpec = tween(260),
        label = "styleCurveColor",
    )
    val fillColor by animateColorAsState(
        targetValue = if (selected) colors.primary.copy(alpha = 0.15f) else Color.Transparent,
        animationSpec = tween(280),
        label = "styleCurveFill",
    )
    val dotColor by animateColorAsState(
        targetValue = if (selected) colors.primary else Color.Transparent,
        animationSpec = tween(220),
        label = "styleDotColor",
    )

    Box(
        modifier = modifier
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .clip(RoundedCornerShape(Radii.lg))
            .background(tileBg)
            .clickable(interactionSource = source, indication = null, onClick = onClick)
            .height(112.dp)
            .padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        Column {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = style.name,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                    color = titleColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Box(Modifier.size(6.dp).clip(CircleShape).background(dotColor))
            }
            Spacer(Modifier.height(6.dp))
            StyleCurve(
                gains = style.gains,
                lineColor = curveColor,
                fillColor = fillColor,
                modifier = Modifier.fillMaxWidth().height(34.dp),
            )
            Spacer(Modifier.height(5.dp))
            Text(
                text = style.subtitle,
                fontSize = 10.5.sp,
                color = colors.onBackgroundVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun StyleCurve(gains: List<Float>, lineColor: Color, fillColor: Color, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        if (gains.size < 2) return@Canvas
        val w = size.width
        val h = size.height
        val pts = gains.mapIndexed { i, g ->
            val x = w * i / (gains.size - 1).toFloat()
            val y = h / 2f - (g / 10f).coerceIn(-1f, 1f) * (h * 0.44f)
            Offset(x, y)
        }
        val path = Path().apply {
            moveTo(pts.first().x, pts.first().y)
            for (i in 0 until pts.size - 1) {
                val a = pts[i]
                val b = pts[i + 1]
                quadraticTo(a.x, a.y, (a.x + b.x) / 2f, (a.y + b.y) / 2f)
            }
            lineTo(pts.last().x, pts.last().y)
        }
        if (fillColor.alpha > 0.01f) {
            val fill = Path().apply {
                addPath(path)
                lineTo(w, h)
                lineTo(0f, h)
                close()
            }
            drawPath(path = fill, color = fillColor)
        }
        drawLine(
            color = lineColor.copy(alpha = lineColor.alpha * 0.18f),
            start = Offset(0f, h / 2f),
            end = Offset(w, h / 2f),
            strokeWidth = 1.dp.toPx(),
        )
        drawPath(path = path, color = lineColor, style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

@Composable
private fun TuneSlider(label: String, value: Float, range: ClosedFloatingPointRange<Float>, onChange: (Float) -> Unit) {
    val colors = MiuixTheme.colorScheme
    val valueText = when {
        range.start < 0f -> String.format(Locale.US, "%+.1f dB", value)
        range.endInclusive <= 1.01f -> "${(value * 100).roundToInt()}%"
        else -> String.format(Locale.US, "%.2fx", value)
    }
    Column(Modifier.padding(vertical = 1.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(label, fontSize = 12.sp, color = colors.onBackground, modifier = Modifier.weight(1f))
            Text(valueText, fontSize = 11.5.sp, color = colors.primary)
        }
        Slider(
            value = value.coerceIn(range.start, range.endInclusive),
            onValueChange = onChange,
            valueRange = range,
        )
    }
}

@Composable
private fun SystemBandBars(bands: List<EqBand>, active: Boolean) {
    val colors = MiuixTheme.colorScheme
    val animatedDb = bands.map { band ->
        animateFloatAsState(targetValue = band.db, animationSpec = tween(220), label = "sysBandDb").value
    }
    val posColor by animateColorAsState(
        targetValue = if (active) colors.primary else colors.onBackgroundVariant.copy(alpha = 0.5f),
        animationSpec = tween(260),
        label = "sysBarPos",
    )
    val negColor = colors.onBackgroundVariant.copy(alpha = 0.4f)
    Canvas(Modifier.fillMaxWidth().height(46.dp).padding(vertical = 2.dp)) {
        val w = size.width
        val h = size.height
        val midY = h / 2f
        drawLine(colors.surfaceVariant, Offset(0f, midY), Offset(w, midY), 1.dp.toPx())
        val slot = w / bands.size.coerceAtLeast(1)
        val barW = (slot * 0.48f).coerceAtLeast(2f)
        animatedDb.forEachIndexed { i, db ->
            val frac = (db / 18f).coerceIn(-1f, 1f)
            val barH = (abs(frac) * (h * 0.44f)).coerceAtLeast(2f)
            drawRoundRect(
                color = if (frac >= 0f) posColor else negColor,
                topLeft = Offset(i * slot + (slot - barW) / 2f, if (frac >= 0f) midY - barH else midY),
                size = androidx.compose.ui.geometry.Size(barW, barH),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(2.dp.toPx(), 2.dp.toPx()),
            )
        }
    }
}

@Composable
private fun SpatialStrengthSlider(label: String, value: Int, onChange: (Int) -> Unit) {
    val colors = MiuixTheme.colorScheme
    Column(Modifier.padding(vertical = 1.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(label, fontSize = 12.sp, color = colors.onBackground, modifier = Modifier.weight(1f))
            Text("${value.coerceIn(0, 1000) / 10}%", fontSize = 11.5.sp, color = colors.primary)
        }
        Slider(
            value = value.coerceIn(0, 1000).toFloat(),
            onValueChange = { onChange(it.roundToInt()) },
            valueRange = 0f..1000f,
        )
    }
}

@Composable
private fun TransitionHeader(
    title: String,
    status: String,
    checked: Boolean,
    onChecked: (Boolean) -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 13.5.sp, color = colors.onBackground)
            Crossfade(targetState = status, animationSpec = tween(180), label = "transitionStatus") { text ->
                Text(text, fontSize = 11.sp, color = colors.onBackgroundVariant)
            }
        }
        MiniSwitch(checked = checked, onCheckedChange = onChecked)
    }
}

@Composable
internal fun AnimatedChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MiuixTheme.colorScheme
    val bg by animateColorAsState(
        targetValue = if (selected) colors.primary else colors.surfaceVariant,
        animationSpec = tween(220),
        label = "chipBg",
    )
    val fg by animateColorAsState(
        targetValue = if (selected) colors.onPrimary else colors.onBackgroundVariant,
        animationSpec = tween(220),
        label = "chipFg",
    )
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.95f else 1f,
        animationSpec = spring(dampingRatio = 0.7f, stiffness = Spring.StiffnessMedium),
        label = "chipScale",
    )
    Box(
        modifier = modifier
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .height(34.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(bg)
            .clickable(interactionSource = source, indication = null, onClick = onClick)
            .padding(horizontal = 4.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, fontSize = 12.sp, color = fg, maxLines = 1)
    }
}

@Composable
private fun AccentPill(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MiuixTheme.colorScheme
    val bg by animateColorAsState(
        targetValue = if (selected) colors.primary else colors.primary.copy(alpha = 0.10f),
        animationSpec = tween(220),
        label = "accentPillBg",
    )
    val fg by animateColorAsState(
        targetValue = if (selected) colors.onPrimary else colors.primary,
        animationSpec = tween(220),
        label = "accentPillFg",
    )
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .background(bg)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, fontSize = 12.sp, color = fg, maxLines = 1)
    }
}

@Composable
private fun BypassBar(onClick: () -> Unit) {
    val colors = MiuixTheme.colorScheme
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.98f else 1f,
        animationSpec = spring(dampingRatio = 0.7f, stiffness = Spring.StiffnessMedium),
        label = "bypassScale",
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .clip(RoundedCornerShape(Radii.md))
            .background(colors.surfaceVariant)
            .clickable(interactionSource = source, indication = null, onClick = onClick)
            .padding(vertical = 13.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("全部旁路（恢复原声）", fontSize = 13.sp, fontWeight = FontWeight.Medium, color = colors.primary)
    }
}

@Composable
private fun PitchInputDialog(
    initialPitch: Float,
    onDismiss: () -> Unit,
    onConfirm: (Float) -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    val field = remember { TextFieldState(String.format(Locale.US, "%.2f", initialPitch)) }
    val parsed = field.text.toString().trim().toFloatOrNull()?.takeIf { it in 0.5f..2f }
    Dialog(onDismissRequest = onDismiss) {
        Column(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(24.dp))
                .background(colors.surface)
                .padding(20.dp),
        ) {
            Text("精确设置音调", fontSize = 16.sp, fontWeight = FontWeight.Medium, color = colors.onBackground)
            Spacer(Modifier.height(4.dp))
            Text("范围 0.50x ~ 2.00x，1.00x 为原调", fontSize = 11.5.sp, color = colors.onBackgroundVariant)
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
            Spacer(Modifier.height(18.dp))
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

private fun fmt1(v: Float): String = String.format(Locale.US, "%.1f", v)

private fun fmt2(v: Float): String = String.format(Locale.US, "%.2f", v)
