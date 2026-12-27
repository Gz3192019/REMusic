package com.re.music.feature.settings

import android.widget.Toast
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.re.music.data.SettingsStore
import com.re.music.feature.eq.BandRow
import com.re.music.feature.eq.BandValueDialog
import com.re.music.feature.eq.ChoiceChip
import com.re.music.feature.eq.MiniSwitch
import com.re.music.feature.eq.SectionCard
import com.re.music.play.EqBand
import com.re.music.play.PlaybackController
import com.re.music.play.PresetEq
import com.re.music.play.SpatialPresets
import com.re.music.play.VendorSound
import com.re.music.play.dsp.DSP_BANDS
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
import com.re.music.ui.design.SegmentedTabs
import kotlin.math.log10
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Slider
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Filter
import top.yukonga.miuix.kmp.icon.symbol.Music1
import top.yukonga.miuix.kmp.icon.symbol.Speaker
import top.yukonga.miuix.kmp.icon.symbol.Tune
import top.yukonga.miuix.kmp.icon.symbol.VolumeUp
import top.yukonga.miuix.kmp.symbol.VariableSymbol
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 音效广场（v1.0.126 信息架构降噪重构）。
 *
 * 旧版把信号链说明、风格、精调、参数 EQ、系统 EQ、设备音效、系统叠加、高解析直通、
 * 淡入淡出、交叉淡化、音调共十余块内容纵向平铺在一屏里，普通用户一进来就要穿过一整面滑杆墙。
 *
 * 现在按用户意图收拢为三个分页（复用全 App 统一的 [SegmentedTabs]）：
 * - 风格（默认）：谁在发声的状态卡 + 风格横滑 + 可展开精调 + 切歌过渡合并卡；
 * - 均衡器：系统图形均衡器与 App 内参数均衡器集中管理（两者互斥逻辑不变），参数 EQ 关闭即收起；
 * - 设备与高级：厂商音效入口、系统叠加增强、高解析直通、音调与「全部旁路」兜底。
 *
 * 红线保持：系统均衡器绝不在进页时探测建句柄（防 HyperOS 抢混音弹「音乐无法播放」）；
 * DSP 与系统链互斥回调、所有持久化回调签名与参数 EQ smooth 语义全部保持不变。
 */
@Composable
fun SoundEffectsPage(
    eq: PresetEq,
    player: PlaybackController,
    currentStyleId: String,
    onSelectStyle: (SoundStyle) -> Unit,
    /** 精调：低音 dB / 清晰度 dB / 宽度 / 空间强度。调用方负责落 SoundProfile 与持久化。 */
    onTune: (Float, Float, Float, Float) -> Unit,
    /** 用户动了系统效果链（EQ 开关/曲线/频段/空间/声场）。调用方在这里让 DSP 退出。 */
    onSystemEdited: () -> Unit,
    onToggleSystemEq: (Boolean) -> Unit,
    onBandDb: (Int, Float) -> Unit,
    onLoudness: (Int) -> Unit,
    /** 全部旁路：DSP 关掉 + 系统 effect 句柄释放。 */
    onBypassAll: () -> Unit,
    onBack: () -> Unit,
    /** 参数均衡器变更：调用方负责落 SoundProfile、处理与系统链互斥并持久化。第二参为 smooth（滑杆微调=true）。 */
    onParamEqChange: (ParametricEqConfig, Boolean) -> Unit,
    modifier: Modifier = Modifier,
    /** true 时去掉沉浸顶栏/返回键，作为播放页「播放与音效」抽屉的正文（v1.0.74）。 */
    embedded: Boolean = false,
) {
    val context = LocalContext.current
    val colors = MiuixTheme.colorScheme
    val tertiary = colors.onBackgroundVariant.copy(alpha = 0.68f)

    var probe by remember { mutableStateOf<VendorSound.Probe?>(null) }
    LaunchedEffect(Unit) {
        probe = withContext(Dispatchers.IO) { VendorSound.probe(context) }
    }

    // 系统均衡器频段只在用户点预设 / 打开开关时才建句柄读取，绝不进页自动探测。
    var editBand by remember { mutableStateOf<EqBand?>(null) }
    var showBands by remember { mutableStateOf(false) }
    var showAdvanced by remember { mutableStateOf(false) }
    var showTune by remember { mutableStateOf(false) }
    var topTab by remember { mutableStateOf(0) }

    var bass by remember { mutableStateOf(SoundProfile.bassDb) }
    var clarity by remember { mutableStateOf(SoundProfile.clarityDb) }
    var width by remember { mutableStateOf(SoundProfile.width) }
    var space by remember { mutableStateOf(SoundProfile.space) }
    var paramEqConfig by remember { mutableStateOf(SoundProfile.paramEq) }
    LaunchedEffect(currentStyleId) {
        bass = SoundProfile.bassDb
        clarity = SoundProfile.clarityDb
        width = SoundProfile.width
        space = SoundProfile.space
        // 互斥关闭（closeDspStyle / onBypassAll）也会改变 currentStyleId，顺带同步参数 EQ 开关真值
        paramEqConfig = SoundProfile.paramEq
    }

    // 三个分页各自记忆滚动位置，来回切换分页不丢阅读位置
    val styleListState = rememberLazyListState()
    val eqListState = rememberLazyListState()
    val deviceListState = rememberLazyListState()

    val style = SoundStyles.byId(currentStyleId)
    val dspOn = currentStyleId != SoundStyles.OFF_ID
    val sysOn = eq.eqActive && eq.available

    val body: @Composable () -> Unit = {
        Column(Modifier.fillMaxSize()) {
            SegmentedTabs(
                items = listOf("风格", "均衡器", "设备与高级"),
                selectedIndex = topTab,
                onSelect = { topTab = it },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = Insets.page + 4.dp, vertical = 4.dp),
            )
            when (topTab) {
                0 -> LazyColumn(
                    state = styleListState,
                    modifier = Modifier.fillMaxWidth().weight(1f),
                    contentPadding = PaddingValues(
                        top = LocalSubPageTopInset.current + 4.dp,
                        bottom = 36.dp,
                    ),
                ) {
                    item {
                        SignalChainCard(
                            dspOn = dspOn,
                            styleName = if (currentStyleId == SoundProfile.CUSTOM_ID) "自定义" else style?.name,
                            sysOn = sysOn,
                            sysAvailable = eq.available,
                        )
                    }
                    item { GroupLabel("风格", icon = { GroupIcon(MiuixIcons.Symbol.Tune) }) }
                    item {
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = Insets.page),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            items(SoundStyles.all, key = { it.id }) { s ->
                                StyleCard(
                                    style = s,
                                    selected = s.id == currentStyleId,
                                    onClick = { onSelectStyle(s) },
                                    modifier = Modifier.width(150.dp),
                                )
                            }
                        }
                    }

                    // 音色精调默认收起成一张紧凑卡，副标题直接看当前数值；展开后才出 4 条滑杆
                    item {
                        val tuneSummary = "低音 ${fmt1(bass)} · 清晰度 ${fmt1(clarity)} · 空间 ${(space * 100).roundToInt()}%"
                        SectionCard(
                            title = "音色微调",
                            subtitle = if (dspOn) tuneSummary else "微调低音、清晰度、宽度与空间（拖动即开启 DSP）",
                            trailing = {
                                Box(
                                    Modifier
                                        .clip(RoundedCornerShape(50))
                                        .background(
                                            if (showTune) colors.primary.copy(alpha = 0.12f)
                                            else colors.surfaceVariant,
                                        )
                                        .clickable { showTune = !showTune }
                                        .padding(horizontal = 12.dp, vertical = 6.dp),
                                ) {
                                    Text(
                                        text = if (showTune) "收起" else "展开",
                                        fontSize = 12.sp,
                                        color = if (showTune) colors.primary else colors.onBackgroundVariant,
                                    )
                                }
                            },
                        ) {
                            if (showTune) {
                                Spacer(Modifier.height(10.dp))
                                TuneSlider(
                                    label = "低音",
                                    value = bass,
                                    range = -8f..8f,
                                    unit = "dB",
                                    hint = "120Hz 以下低频量感，抬太高容易轰头",
                                    onChange = {
                                        bass = it
                                        onTune(bass, clarity, width, space)
                                    },
                                )
                                Spacer(Modifier.height(10.dp))
                                TuneSlider(
                                    label = "清晰度",
                                    value = clarity,
                                    range = -6f..6f,
                                    unit = "dB",
                                    hint = "2.8kHz 附近，调整人声亮度与齿音",
                                    onChange = {
                                        clarity = it
                                        onTune(bass, clarity, width, space)
                                    },
                                )
                                Spacer(Modifier.height(10.dp))
                                TuneSlider(
                                    label = "宽度",
                                    value = width,
                                    range = 0.5f..DspAudioProcessorMaxWidth,
                                    unit = "x",
                                    hint = "拉宽立体声声场，不影响低频与人声厚度",
                                    onChange = {
                                        width = it
                                        onTune(bass, clarity, width, space)
                                    },
                                )
                                Spacer(Modifier.height(10.dp))
                                TuneSlider(
                                    label = "空间",
                                    value = space,
                                    range = 0f..1f,
                                    unit = "%",
                                    hint = "空间环绕感，佩戴耳机时更明显",
                                    onChange = {
                                        space = it
                                        onTune(bass, clarity, width, space)
                                    },
                                )
                                Spacer(Modifier.height(6.dp))
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.End,
                                ) {
                                    Text(
                                        text = "复位微调",
                                        fontSize = 12.sp,
                                        color = colors.primary,
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(8.dp))
                                            .clickable {
                                                bass = 0f
                                                clarity = 0f
                                                width = 1f
                                                space = 0f
                                                onTune(0f, 0f, 1f, 0f)
                                            }
                                            .padding(horizontal = 8.dp, vertical = 6.dp),
                                    )
                                }
                            }
                        }
                    }

                    // 淡入淡出与交叉淡化合并为一张过渡卡，平时关闭只占两行开关
                    item {
                        LaunchedEffect(Unit) { player.syncCrossfadeFromStore() }
                        val fadePrefs = remember { SettingsStore(context) }
                        val crossfadeSeconds = player.crossfadeDurationMs / 1000
                        SectionCard(
                            title = "切歌过渡",
                            subtitle = "淡入淡出与曲间交叉衔接",
                        ) {
                            Spacer(Modifier.height(10.dp))
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text("淡入淡出", fontSize = 12.5.sp, color = colors.onBackground)
                                    Text(
                                        text = if (player.fadeEnabled) "起播淡入、暂停淡出 · ${player.fadeDurationMs}ms" else "关闭",
                                        fontSize = 11.sp,
                                        color = tertiary,
                                    )
                                }
                                MiniSwitch(
                                    checked = player.fadeEnabled,
                                    onCheckedChange = {
                                        player.updateFadeEnabled(it)
                                        fadePrefs.fadeEnabled = it
                                    },
                                )
                            }
                            if (player.fadeEnabled) {
                                Spacer(Modifier.height(6.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    listOf(100, 200, 400, 800).forEach { ms ->
                                        ChoiceChip(
                                            label = "${ms}ms",
                                            selected = player.fadeDurationMs == ms,
                                            onClick = {
                                                player.setFadeDuration(ms)
                                                fadePrefs.fadeDurationMs = ms
                                            },
                                        )
                                    }
                                }
                            }
                            Spacer(Modifier.height(12.dp))
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text("交叉淡入淡出", fontSize = 12.5.sp, color = colors.onBackground)
                                    Text(
                                        text = if (player.crossfadeEnabled) "切歌重叠过渡 · ${crossfadeSeconds} 秒" else "关闭",
                                        fontSize = 11.sp,
                                        color = tertiary,
                                    )
                                }
                                MiniSwitch(
                                    checked = player.crossfadeEnabled,
                                    onCheckedChange = {
                                        player.updateCrossfade(it, player.crossfadeDurationMs)
                                    },
                                )
                            }
                            if (player.crossfadeEnabled) {
                                Spacer(Modifier.height(6.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    listOf(1, 2, 3, 5, 8).forEach { sec ->
                                        ChoiceChip(
                                            label = "${sec}秒",
                                            selected = crossfadeSeconds == sec,
                                            onClick = { player.updateCrossfade(true, sec * 1000) },
                                        )
                                    }
                                }
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    text = "自然播放至结尾前重叠衔接（单曲循环与手动切歌不触发）",
                                    fontSize = 11.sp,
                                    color = tertiary,
                                )
                            }
                        }
                    }
                }

                1 -> LazyColumn(
                    state = eqListState,
                    modifier = Modifier.fillMaxWidth().weight(1f),
                    contentPadding = PaddingValues(
                        top = LocalSubPageTopInset.current + 4.dp,
                        bottom = 36.dp,
                    ),
                ) {
                    item { GroupLabel("系统均衡器（全局）", icon = { GroupIcon(MiuixIcons.Symbol.VolumeUp) }) }
                    item {
                        SectionCard(
                            title = "均衡器",
                            subtitle = when {
                                !eq.probed -> "与 App 音效互斥 · 点预设或开关时生效"
                                !eq.available -> "系统音效不可用，请使用「风格」页的 DSP 音效"
                                eq.eqActive -> "正在接管系统输出，App 音效已让位"
                                else -> "已关闭 · 打开后将接管系统频段增益"
                            },
                            trailing = {
                                MiniSwitch(
                                    checked = eq.eqActive,
                                    onCheckedChange = { on -> onToggleSystemEq(on) },
                                )
                            },
                        ) {
                            // 预设按钮始终显示，点它才会去创建系统均衡器（内部 ensureCreated + refreshBands）。
                            Spacer(Modifier.height(10.dp))
                            kEqPresets.chunked(4).forEach { rowItems ->
                                Row(
                                    Modifier.fillMaxWidth().padding(bottom = 6.dp),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    rowItems.forEach { preset ->
                                        ChoiceChip(
                                            label = preset.name,
                                            selected = false,
                                            onClick = {
                                                eq.applyEqPreset(preset)
                                                onSystemEdited()
                                            },
                                        )
                                    }
                                }
                            }
                            if (eq.bands.isNotEmpty()) {
                                Spacer(Modifier.height(4.dp))
                                Row(
                                    Modifier.fillMaxWidth().clickable { showBands = !showBands },
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = if (showBands) "收起频段" else "手动调频段（${eq.bands.size} 段）",
                                        fontSize = 12.sp,
                                        color = colors.primary,
                                    )
                                }
                                if (showBands) {
                                    Spacer(Modifier.height(6.dp))
                                    eq.bands.forEach { band ->
                                        BandRow(
                                            band = band,
                                            enabled = eq.eqActive,
                                            onGain = { db ->
                                                onBandDb(band.index, db)
                                            },
                                            onEdit = { editBand = band },
                                        )
                                    }
                                }
                            }
                        }
                    }

                    item { GroupLabel("参数均衡器（App 内 DSP）", icon = { GroupIcon(MiuixIcons.Symbol.Filter) }) }
                    item {
                        ParametricEqSection(
                            config = paramEqConfig,
                            onChange = { next, smooth ->
                                paramEqConfig = next
                                onParamEqChange(next, smooth)
                            },
                        )
                    }
                }

                else -> LazyColumn(
                    state = deviceListState,
                    modifier = Modifier.fillMaxWidth().weight(1f),
                    contentPadding = PaddingValues(
                        top = LocalSubPageTopInset.current + 4.dp,
                        bottom = 36.dp,
                    ),
                ) {
                    item { GroupLabel("设备音效", icon = { GroupIcon(MiuixIcons.Symbol.Speaker) }) }
                    item {
                        val probed = probe
                        SectionCard(
                            title = "手机自带音效",
                            subtitle = when {
                                probed == null -> "正在探测…"
                                probed.engines.isEmpty() -> "未检测到厂商音效（杜比 / DTS / Dirac）"
                                else -> probed.engines.joinToString("、") { it.name }
                            },
                            trailing = {
                                Text(
                                    text = "系统设置",
                                    fontSize = 12.sp,
                                    color = colors.primary,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(50))
                                        .background(colors.primary.copy(alpha = 0.10f))
                                        .clickable { VendorSound.openSystemSound(context) }
                                        .padding(horizontal = 12.dp, vertical = 6.dp),
                                )
                            },
                        ) {
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = "杜比、DTS 等厂商音效由手机系统全局提供，前往系统声音设置开启即可。",
                                fontSize = 12.sp,
                                color = tertiary,
                            )
                        }
                    }
                    item {
                        SectionCard(
                            title = "系统空间与响度",
                            subtitle = when {
                                eq.spatialEnabled || eq.loudnessMb > 0 -> {
                                    buildString {
                                        if (eq.spatialEnabled) {
                                            append("空间 ${eq.virtualizerStrength / 10}% · 低音 ${eq.bassStrength / 10}%")
                                        }
                                        if (eq.loudnessMb > 0) {
                                            if (isNotEmpty()) append(" · ")
                                            append("响度 +${fmt1(eq.loudnessMb / 100f)}dB")
                                        }
                                    }
                                }
                                else -> "系统环绕、低音增强与响度提升"
                            },
                            trailing = {
                                Box(
                                    Modifier
                                        .clip(RoundedCornerShape(50))
                                        .background(
                                            if (showAdvanced) colors.primary.copy(alpha = 0.12f)
                                            else colors.surfaceVariant,
                                        )
                                        .clickable { showAdvanced = !showAdvanced }
                                        .padding(horizontal = 12.dp, vertical = 6.dp),
                                ) {
                                    Text(
                                        text = if (showAdvanced) "收起" else "展开",
                                        fontSize = 12.sp,
                                        color = if (showAdvanced) colors.primary else colors.onBackgroundVariant,
                                    )
                                }
                            },
                        ) {
                            if (showAdvanced) {
                                Spacer(Modifier.height(10.dp))
                                Text(
                                    text = "系统层叠加效果，建议与「风格」页的 DSP 音效分开使用，避免叠加过重。",
                                    fontSize = 11.5.sp,
                                    color = tertiary,
                                )
                                Spacer(Modifier.height(10.dp))
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Column(Modifier.weight(1f)) {
                                        Text("空间与低音", fontSize = 12.5.sp, color = colors.onBackground)
                                        Text(
                                            text = when {
                                                !eq.spatialEnabled -> "环绕 · 低音 · 混响三项"
                                                else -> buildString {
                                                    append("环绕 ${eq.virtualizerStrength / 10}%")
                                                    append(" · 低音 ${eq.bassStrength / 10}%")
                                                    if (eq.reverbPreset > 0) {
                                                        append(" · ${PresetEq.reverbLabels[eq.reverbPreset]}")
                                                    }
                                                }
                                            },
                                            fontSize = 11.sp,
                                            color = tertiary,
                                        )
                                    }
                                    Spacer(Modifier.width(10.dp))
                                    MiniSwitch(
                                        checked = eq.spatialEnabled,
                                        onCheckedChange = { on ->
                                            eq.updateSpatialEnabled(on)
                                            onSystemEdited()
                                        },
                                    )
                                }
                                if (eq.spatialEnabled) {
                                    Spacer(Modifier.height(8.dp))
                                    SpatialPresets.all.chunked(3).forEach { rowItems ->
                                        Row(
                                            Modifier.fillMaxWidth().padding(bottom = 6.dp),
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        ) {
                                            rowItems.forEach { p ->
                                                ChoiceChip(
                                                    label = p.label,
                                                    selected = eq.spatialPresetId == p.id,
                                                    onClick = {
                                                        eq.selectSpatialPreset(p)
                                                        onSystemEdited()
                                                    },
                                                )
                                            }
                                        }
                                    }
                                    Spacer(Modifier.height(4.dp))
                                    PercentSlider("环绕强度", eq.virtualizerStrength) {
                                        eq.setSpatialStrength(it)
                                        onSystemEdited()
                                    }
                                    Spacer(Modifier.height(8.dp))
                                    PercentSlider("低音增强", eq.bassStrength) {
                                        eq.setSpatialBass(it)
                                        onSystemEdited()
                                    }
                                    if (eq.probed && !eq.available) {
                                        Spacer(Modifier.height(6.dp))
                                        Text(
                                            text = "本机未开放全局音效接口，以上调节可能不生效。",
                                            fontSize = 11.sp,
                                            color = tertiary,
                                        )
                                    }
                                }
                                Spacer(Modifier.height(12.dp))
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text("响度增强", fontSize = 12.5.sp, color = colors.onBackground)
                                    Spacer(Modifier.weight(1f))
                                    Text(
                                        text = if (eq.loudnessMb == 0) "关" else "+${fmt1(eq.loudnessMb / 100f)}dB",
                                        fontSize = 12.sp,
                                        color = if (eq.loudnessMb > 0) colors.primary else tertiary,
                                    )
                                }
                                Slider(
                                    value = (eq.loudnessMb / 100f).coerceIn(0f, 6f),
                                    onValueChange = { v -> onLoudness((v * 100f).toInt()) },
                                    valueRange = 0f..6f,
                                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                                )
                            }
                        }
                    }

                    item { GroupLabel("播放与输出", icon = { GroupIcon(MiuixIcons.Symbol.Music1) }) }
                    item {
                        val prefs = remember { SettingsStore(context) }
                        var hires by remember { mutableStateOf(prefs.hiresPassthrough) }
                        SectionCard(
                            title = "高解析直通",
                            subtitle = if (hires) {
                                "24 位音源按原生位深输出 · 下次冷启动生效"
                            } else {
                                "统一 16 位输出 · 更省电"
                            },
                            trailing = {
                                MiniSwitch(
                                    checked = hires,
                                    onCheckedChange = { on ->
                                        hires = on
                                        prefs.hiresPassthrough = on
                                        Toast.makeText(
                                            context,
                                            "已保存 · 下次冷启动生效（正在后台播放时需先从最近任务划掉）",
                                            Toast.LENGTH_LONG,
                                        ).show()
                                    },
                                )
                            },
                        ) {
                        }
                    }
                    item {
                        SectionCard(
                            title = "音调",
                            subtitle = if (player.pitch == 1f) "保持原调" else "变调播放（保留当前倍速）",
                            trailing = {
                                Text(
                                    text = "${fmt2(player.pitch)}x",
                                    fontSize = 12.sp,
                                    color = if (player.pitch == 1f) tertiary else colors.primary,
                                )
                            },
                        ) {
                            Slider(
                                value = player.pitch.coerceIn(0.5f, 2.0f),
                                onValueChange = { player.updatePitch(it) },
                                valueRange = 0.5f..2f,
                                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                            )
                        }
                    }

                    item {
                        Column(Modifier.padding(horizontal = Insets.page).padding(top = 14.dp)) {
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(Radii.md))
                                    .background(colors.surfaceVariant)
                                    .clickable { onBypassAll() }
                                    .padding(vertical = 12.dp),
                                horizontalArrangement = Arrangement.Center,
                            ) {
                                Text("全部旁路（恢复原声）", fontSize = 13.sp, color = colors.primary)
                            }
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
    if (embedded) {
        androidx.compose.runtime.CompositionLocalProvider(LocalSubPageTopInset provides 10.dp) {
            Box(modifier.fillMaxSize()) { body() }
        }
    } else {
        ImmersiveSubPage(
            title = "音效广场",
            onBack = onBack,
            modifier = modifier,
        ) { body() }
    }
}

/** 宽度滑杆上限直接取 DSP 的常量，避免两边写死不一致。 */
private val DspAudioProcessorMaxWidth = DspAudioProcessor.MAX_WIDTH

/**
 * 信号链卡：三段横向排列，说明声音经过谁。
 *
 * 这是重做页面的核心——旧版只写一句「DSP 风格 · 全景声」，用户看不出系统那张
 * Effect 还挂不挂着。把链画出来之后，「谁在生效」和「另一条为什么让位」就不用解释了。
 */
@Composable
private fun SignalChainCard(
    dspOn: Boolean,
    styleName: String?,
    sysOn: Boolean,
    sysAvailable: Boolean,
) {
    val colors = MiuixTheme.colorScheme
    val tertiary = colors.onBackgroundVariant.copy(alpha = 0.68f)

    Column(
        Modifier
            .padding(horizontal = Insets.page)
            .padding(top = 4.dp, bottom = 12.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(Radii.lg))
            .background(colors.surface)
            .padding(14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            ChainNode(
                title = "解码",
                value = "PCM 16bit",
                active = true,
                modifier = Modifier.weight(1f),
            )
            Text("›", fontSize = 18.sp, color = tertiary, modifier = Modifier.padding(horizontal = 4.dp))
            ChainNode(
                title = "App 内 DSP",
                value = when {
                    !dspOn -> "旁路"
                    styleName == "自定义" -> "自定义"
                    else -> styleName ?: "旁路"
                },
                active = dspOn,
                modifier = Modifier.weight(1.1f),
            )
            Text("›", fontSize = 18.sp, color = tertiary, modifier = Modifier.padding(horizontal = 4.dp))
            ChainNode(
                title = "输出",
                value = when {
                    sysOn -> "系统 EQ"
                    sysAvailable -> "干净"
                    else -> "不可用"
                },
                active = sysOn,
                modifier = Modifier.weight(1f),
            )
        }
        Spacer(Modifier.height(10.dp))
        Text(
            text = when {
                dspOn && sysOn -> "两条音效链同时生效，建议只保留其中一条避免声音过重"
                dspOn -> "App 音效处理中 · 已开启峰值保护，防止过载破音"
                sysOn -> "系统均衡器处理中 · App 音效已自动让位"
                else -> "原声直出，当前未开启任何音效处理"
            },
            fontSize = 11.5.sp,
            color = if (dspOn && sysOn) colors.primary else tertiary,
            lineHeight = 17.sp,
        )
    }
}

@Composable
private fun ChainNode(
    title: String,
    value: String,
    active: Boolean,
    modifier: Modifier = Modifier,
) {
    val colors = MiuixTheme.colorScheme
    Column(modifier) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .size(5.dp)
                    .clip(RoundedCornerShape(3.dp))
                    .background(
                        if (active) colors.primary else colors.onBackgroundVariant.copy(alpha = 0.35f),
                    ),
            )
            Spacer(Modifier.width(5.dp))
            Text(
                text = title,
                fontSize = 11.sp,
                color = colors.onBackgroundVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.height(3.dp))
        Text(
            text = value,
            fontSize = 12.5.sp,
            fontWeight = FontWeight.Medium,
            color = if (active) colors.onBackground else colors.onBackgroundVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** 分组锚点图标：18dp 圆角小方块里放一个 13dp 的 symbol，统一视觉锚点。 */
@Composable
private fun GroupIcon(symbol: VariableSymbol) {
    val colors = MiuixTheme.colorScheme
    Icon(
        painter = rememberSymbolPainter(symbol),
        contentDescription = null,
        tint = colors.onBackgroundVariant,
        modifier = Modifier.size(13.dp),
    )
}

/** 小节标题：图标锚点 + 标题，让滚动时能一眼定位分组。 */
@Composable
private fun GroupLabel(
    text: String,
    icon: @Composable () -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .padding(start = Insets.page + 4.dp, end = Insets.page, top = 8.dp, bottom = 8.dp),
    ) {
        Box(
            Modifier
                .size(18.dp)
                .clip(RoundedCornerShape(6.dp))
                .background(colors.surfaceVariant),
            contentAlignment = Alignment.Center,
        ) {
            icon()
        }
        Spacer(Modifier.width(7.dp))
        Text(
            text = text,
            fontSize = 12.5.sp,
            fontWeight = FontWeight.SemiBold,
            color = colors.onBackground,
        )
    }
}

/** 带单位与说明的滑杆，精调区专用。 */
@Composable
private fun TuneSlider(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    unit: String,
    hint: String,
    onChange: (Float) -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    val tertiary = colors.onBackgroundVariant.copy(alpha = 0.68f)
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = label,
                fontSize = 12.5.sp,
                color = colors.onBackground,
                modifier = Modifier.width(48.dp),
            )
            Slider(
                value = value.coerceIn(range.start, range.endInclusive),
                onValueChange = onChange,
                valueRange = range,
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(10.dp))
            Text(
                text = when (unit) {
                    "x" -> "${fmt2(value)}x"
                    "%" -> "${(value * 100).roundToInt()}%"
                    else -> "${fmt1(value)}dB"
                },
                fontSize = 12.sp,
                color = colors.onBackgroundVariant,
                textAlign = TextAlign.End,
                modifier = Modifier.width(52.dp),
            )
        }
        Text(
            text = hint,
            fontSize = 10.5.sp,
            color = tertiary,
            modifier = Modifier.padding(start = 48.dp, top = 2.dp),
        )
    }
}

/** 0..1000 的强度滑杆，右侧显示百分比。 */
@Composable
private fun PercentSlider(
    label: String,
    value: Int,
    onValue: (Int) -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = label,
                fontSize = 12.sp,
                color = colors.onBackgroundVariant,
                modifier = Modifier.width(72.dp),
            )
            Slider(
                value = value.coerceIn(0, 1000).toFloat(),
                onValueChange = { onValue(it.toInt()) },
                valueRange = 0f..1000f,
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(10.dp))
            Text(
                text = "${value.coerceIn(0, 1000) / 10}%",
                fontSize = 12.sp,
                color = colors.onBackgroundVariant,
                textAlign = TextAlign.End,
                modifier = Modifier.width(44.dp),
            )
        }
    }
}

/** 一张风格卡：选中时主色淡底 + 主色文字 + 小圆点，和在线列表的选中样式保持一套语言。 */
@Composable
private fun StyleCard(
    style: SoundStyle,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MiuixTheme.colorScheme
    Box(
        modifier
            .clip(RoundedCornerShape(Radii.md))
            .background(if (selected) colors.primary.copy(alpha = 0.12f) else colors.surface)
            .clickable { onClick() }
            // 固定高度：subtitle 长度不一会让卡片高矮不齐，横向列表里滑动时
            // 其它卡要补高度 → 重排 → 顿挫。这里统一卡高，subtitle 最多两行。
            .height(134.dp)
            .padding(horizontal = 12.dp, vertical = 12.dp),
    ) {
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = style.name,
                    fontSize = 14.5.sp,
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                    color = if (selected) colors.primary else colors.onBackground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (selected) {
                    Spacer(Modifier.width(6.dp))
                    Box(
                        Modifier
                            .size(6.dp)
                            .clip(RoundedCornerShape(3.dp))
                            .background(colors.primary),
                    )
                }
            }
            Spacer(Modifier.height(6.dp))
            // 迷你 EQ 曲线：把 10 段增益画成一条对数频率轴上的平滑曲线，
            // 选中时主色、未选中时灰——用户一眼看出「超重低音」是左边翘、
            // 「清澈人声」是中频凸，不用只靠文字想象。
            StyleCurve(
                gains = style.gains,
                selected = selected,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp),
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = style.subtitle,
                fontSize = 11.sp,
                color = colors.onBackgroundVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/**
 * 风格卡的迷你增益曲线。
 *
 * x 轴按中心频率取 log10（31Hz…16kHz 在听感上等距），y 轴把 dB 映射到卡内高度，
 * 0dB 画一条淡基线。曲线用 Catmull-Rom 平滑成三阶贝塞尔，避免 10 个点连成锯齿。
 */
@Composable
private fun StyleCurve(
    gains: List<Float>,
    selected: Boolean,
    modifier: Modifier = Modifier,
) {
    val colors = MiuixTheme.colorScheme
    val lineColor = if (selected) colors.primary else colors.onBackgroundVariant.copy(alpha = 0.45f)
    val baseColor = colors.onBackgroundVariant.copy(alpha = 0.22f)

    // 频率轴的 log10 归一化值与 gains 都是静态数据，跟画布尺寸无关，
    // 用 remember 缓存，滑动时每帧重绘不再重复算 log10 与 map。
    val normX = remember(gains) {
        if (gains.size < 2) return@remember emptyList<Float>()
        val fMin = log10(DSP_BANDS.first().toDouble())
        val fMax = log10(DSP_BANDS.last().toDouble())
        gains.indices.map { i ->
            val t = (log10(DSP_BANDS[i].toDouble()) - fMin) / (fMax - fMin)
            0.04f + t.toFloat() * 0.92f
        }
    }

    Canvas(modifier) {
        if (normX.size < 2) return@Canvas

        // dB 显示范围：收敛后的增益最大约 +6dB，留一点余量到 ±7dB。
        val maxDb = 7f
        val w = size.width
        val h = size.height
        val midY = h / 2f

        fun yAt(db: Float): Float = midY - (db.coerceIn(-maxDb, maxDb) / maxDb) * (midY - 3.dp.toPx())

        // 0dB 基线
        drawLine(
            color = baseColor,
            start = Offset(0f, midY),
            end = Offset(w, midY),
            strokeWidth = 1.dp.toPx(),
        )

        // Catmull-Rom → 贝塞尔 平滑曲线
        val pts = gains.indices.map { Offset(w * normX[it], yAt(gains[it])) }
        val path = Path()
        path.moveTo(pts[0].x, pts[0].y)
        for (i in 0 until pts.size - 1) {
            val p0 = pts[(i - 1).coerceAtLeast(0)]
            val p1 = pts[i]
            val p2 = pts[i + 1]
            val p3 = pts[(i + 2).coerceAtMost(pts.size - 1)]
            val c1 = Offset(p1.x + (p2.x - p0.x) / 6f, p1.y + (p2.y - p0.y) / 6f)
            val c2 = Offset(p2.x - (p3.x - p1.x) / 6f, p2.y - (p3.y - p1.y) / 6f)
            path.cubicTo(c1.x, c1.y, c2.x, c2.y, p2.x, p2.y)
        }
        drawPath(
            path = path,
            color = lineColor,
            style = Stroke(width = 1.5.dp.toPx(), cap = StrokeCap.Round),
        )
    }
}

private fun fmt1(v: Float): String = String.format("%.1f", v)

private fun fmt2(v: Float): String = String.format("%.2f", v)
