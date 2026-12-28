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
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.re.music.data.SettingsStore
import com.re.music.feature.eq.BandRow
import com.re.music.feature.eq.BandValueDialog
import com.re.music.feature.eq.MiniSwitch
import com.re.music.play.EqBand
import com.re.music.play.PlaybackController
import com.re.music.play.PresetEq
import com.re.music.play.SpatialPresets
import com.re.music.play.VendorSound
import com.re.music.play.dsp.DspAudioProcessor
import com.re.music.play.dsp.SoundProfile
import com.re.music.play.dsp.SoundStyle
import com.re.music.play.dsp.SoundStyles
import com.re.music.play.kEqPresets
import com.re.music.ui.design.ImmersiveSubPage
import com.re.music.ui.design.Insets
import com.re.music.ui.design.LocalSubPageTopInset
import com.re.music.ui.design.UiStylePrefs
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Slider
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

internal val SoundCardCorner = 16.dp
internal val SoundInnerCorner = 12.dp
internal val SoundChipCorner = 10.dp

/** 卡片外边距：与设置页 miuix Card（12dp）/ Melox 卡片（Insets.page = 20dp）完全对齐。 */
internal fun soundSidePad(): Dp = if (UiStylePrefs.isMiuix()) 12.dp else Insets.page

/**
 * 音效广场（v1.0.132 布局与兼容性修订）：
 *
 * - 全页无「展开 / 收起」文字与折叠面板，单页 LazyColumn 连续滚动；
 * - 统一卡片框架（SoundCard / SoundCardFrame）：相同外边距、16dp 圆角、14dp 内边距、固定表头间距；
 * - 分组标题 SmallTitle 显式传 insideMargin，覆盖官方默认 28dp 水平内边距，杜绝标题与卡片左缘错位；
 * - 不嵌套 SectionCard、不写死文字容器高度，配合自适应列数保证窄屏与大字体下不裁字、不挤压；
 * - 不使用 stock miuix 中同为白色的 surfaceVariant 画分割线，分割线统一走 colors.dividerLine；
 * - SoundProfile 为非快照 @Volatile 总线，系统链路让位 DSP 或一键原声后主动同步本地状态镜像。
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
    onGraphicEqChange: (List<Float>, Boolean) -> Unit,
    modifier: Modifier = Modifier,
    embedded: Boolean = false,
) {
    val context = LocalContext.current
    val colors = MiuixTheme.colorScheme
    val prefs = remember(context) { SettingsStore(context) }
    val fontScale = LocalDensity.current.fontScale
    val sidePad = soundSidePad()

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
    var dspEnabled by remember { mutableStateOf(SoundProfile.enabled) }
    var bandGains by remember { mutableStateOf(SoundProfile.gains.toList()) }
    var hires by remember { mutableStateOf(prefs.hiresPassthrough) }

    fun syncProfileState() {
        bass = SoundProfile.bassDb
        clarity = SoundProfile.clarityDb
        width = SoundProfile.width
        space = SoundProfile.space
        dspEnabled = SoundProfile.enabled
        bandGains = SoundProfile.gains.toList()
    }

    LaunchedEffect(currentStyleId) { syncProfileState() }

    // 系统效果操作（开关 / 预设 / 推子 / 空间）会通过 AppShell.closeDspStyle 让位 DSP。
    // 当 currentStyleId 原本就是 OFF 时 LaunchedEffect 不会重跑，必须操作后同步本地镜像。
    val runSystemEdit: (() -> Unit) -> Unit = { action ->
        action()
        syncProfileState()
    }

    val listState = rememberLazyListState()

    val dspStyle = SoundStyles.byId(currentStyleId)
    val dspOn = dspEnabled
    val sysOn = eq.eqActive && eq.available
    val spaceOn = eq.spatialEnabled || eq.loudnessMb > 0

    val navBottomInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val body: @Composable () -> Unit = {
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                top = if (embedded) 2.dp else LocalSubPageTopInset.current,
                bottom = if (embedded) 20.dp else navBottomInset + 28.dp,
            ),
        ) {
            // ① 紧凑链路总览 + 唯一的一键恢复原声入口（放在首屏无需滚到底部）
            item(key = "overview") {
                OverviewCard(
                    dspOn = dspOn,
                    styleName = when {
                        currentStyleId == SoundProfile.CUSTOM_ID -> "自定义音色"
                        dspStyle != null -> dspStyle.name
                        else -> "App DSP"
                    },
                    sysOn = sysOn,
                    spaceOn = spaceOn,
                    onBypassAll = {
                        onBypassAll()
                        systemPresetName = null
                        syncProfileState()
                    },
                )
            }

            // ② 音效风格
            item(key = "label-style") { GroupLabel("音效风格") }
            item(key = "style-grid") {
                val tonalStyles = remember { SoundStyles.all.filter { it.id != SoundStyles.OFF_ID } }
                val offStyle = remember { SoundStyles.byId(SoundStyles.OFF_ID) }
                Column(
                    modifier = Modifier.padding(horizontal = sidePad, vertical = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    offStyle?.let { off ->
                        OffStyleRow(
                            style = off,
                            selected = off.id == currentStyleId,
                            onClick = {
                                systemPresetName = null
                                onSelectStyle(off)
                                syncProfileState()
                            },
                        )
                    }
                    EqualWidthGrid(
                        items = tonalStyles,
                        columns = 2,
                        spacing = 8.dp,
                    ) { s, cellMod ->
                        StyleTile(
                            style = s,
                            selected = s.id == currentStyleId,
                            onClick = {
                                systemPresetName = null
                                onSelectStyle(s)
                                syncProfileState()
                            },
                            modifier = cellMod,
                        )
                    }
                }
            }
            item(key = "tune-card") {
                SoundCard(
                    title = "音色微调",
                    subtitle = if (dspOn) {
                        "低音 ${fmt1(bass)} · 清晰度 ${fmt1(clarity)} · 宽度 ${fmt2(width)}x"
                    } else {
                        "拖动任一滑杆即可进入自定义 DSP 音色"
                    },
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
                    TuneSlider("低音", bass, -8f..8f) { v -> bass = v; onTune(v, clarity, width, space) }
                    TuneSlider("清晰度", clarity, -6f..6f) { v -> clarity = v; onTune(bass, v, width, space) }
                    TuneSlider("声场宽度", width, 0.5f..DspAudioProcessor.MAX_WIDTH) { v -> width = v; onTune(bass, clarity, v, space) }
                    TuneSlider("空间氛围", space, 0f..1f) { v -> space = v; onTune(bass, clarity, width, v) }
                }
            }

            // ③ 均衡与频响
            item(key = "label-eq") { GroupLabel("均衡与频响") }
            item(key = "system-eq") {
                SoundCard(
                    title = "系统均衡器",
                    subtitle = when {
                        sysOn -> "全局频段生效中 · App 音效已让位"
                        eq.probed && !eq.available -> "本机未开放系统均衡接口"
                        else -> "点选预设或拖动推子会自动开启"
                    },
                    trailing = {
                        MiniSwitch(checked = sysOn, onCheckedChange = { on -> runSystemEdit { onToggleSystemEq(on) } })
                    },
                ) {
                    BoxWithConstraints(Modifier.fillMaxWidth()) {
                        val presetCols = adaptiveGridColumns(
                            availableWidthDp = maxWidth.value,
                            preferredColumns = 4,
                            minCellWidthDp = 60f,
                            fontScale = fontScale,
                        )
                        EqualWidthGrid(
                            items = kEqPresets,
                            columns = presetCols,
                        ) { preset, cellMod ->
                            AnimatedChip(
                                label = preset.name,
                                selected = sysOn && systemPresetName == preset.name,
                                onClick = {
                                    systemPresetName = preset.name
                                    runSystemEdit {
                                        eq.applyEqPreset(preset)
                                        onSystemEdited()
                                    }
                                },
                                modifier = cellMod,
                            )
                        }
                    }
                    if (eq.bands.isNotEmpty()) {
                        SoundDivider()
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Text("频段微调", fontSize = 12.sp, color = colors.onBackgroundVariant, modifier = Modifier.weight(1f))
                            Text("点频率精确输入", fontSize = 11.sp, color = colors.onBackgroundVariant.copy(alpha = 0.8f))
                        }
                        Spacer(Modifier.height(6.dp))
                        SystemBandBars(eq.bands, sysOn)
                        Spacer(Modifier.height(4.dp))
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
                                onClick = { runSystemEdit { onToggleSystemEq(true) } },
                            )
                        }
                    }
                }
            }
            item(key = "graphic-eq") {
                GraphicEqSection(
                    enabled = dspEnabled,
                    gains = bandGains,
                    onToggleEnabled = { on ->
                        if (on) {
                            onGraphicEqChange(bandGains, false)
                        } else {
                            // 关闭均衡器即回到原声（同时旁路旧 paramEq 残留与系统 EQ，避免关不掉的声音染色）。
                            onBypassAll()
                        }
                        syncProfileState()
                    },
                    onSelectPreset = { preset ->
                        onGraphicEqChange(preset.presetGains ?: bandGains.map { 0f }, false)
                        syncProfileState()
                    },
                    onGainChange = { index, value, smooth ->
                        val next = bandGains.toMutableList().also { list ->
                            if (index in list.indices) list[index] = value
                        }
                        bandGains = next
                        onGraphicEqChange(next, smooth)
                    },
                    onReset = {
                        val flat = bandGains.map { 0f }
                        onGraphicEqChange(flat, false)
                        syncProfileState()
                    },
                )
            }

            // ④ 空间与设备
            item(key = "label-space") { GroupLabel("空间与设备") }
            item(key = "spatial-card") {
                SoundCard(
                    title = "空间音效",
                    subtitle = when {
                        eq.spatialEnabled -> "环绕 ${eq.virtualizerStrength / 10}% · 低音 ${eq.bassStrength / 10}%"
                        else -> "已关闭 · 点预设或拖滑杆自动开启"
                    },
                    trailing = {
                        MiniSwitch(
                            checked = eq.spatialEnabled,
                            onCheckedChange = { on -> runSystemEdit { eq.updateSpatialEnabled(on); onSystemEdited() } },
                        )
                    },
                ) {
                    BoxWithConstraints(Modifier.fillMaxWidth()) {
                        val spatialCols = adaptiveGridColumns(
                            availableWidthDp = maxWidth.value,
                            preferredColumns = 3,
                            minCellWidthDp = 84f,
                            fontScale = fontScale,
                        )
                        EqualWidthGrid(
                            items = SpatialPresets.all,
                            columns = spatialCols,
                        ) { preset, cellMod ->
                            AnimatedChip(
                                label = preset.label,
                                selected = eq.spatialEnabled && eq.spatialPresetId == preset.id,
                                onClick = {
                                    runSystemEdit {
                                        eq.selectSpatialPreset(preset)
                                        onSystemEdited()
                                    }
                                },
                                modifier = cellMod,
                            )
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    SpatialStrengthSlider("环绕强度", eq.virtualizerStrength) { v ->
                        runSystemEdit { eq.setSpatialStrength(v); onSystemEdited() }
                    }
                    SpatialStrengthSlider("低音增强", eq.bassStrength) { v ->
                        runSystemEdit { eq.setSpatialBass(v); onSystemEdited() }
                    }
                }
            }
            item(key = "loudness-vendor-card") {
                SoundCard(
                    title = "响度与厂商音效",
                    subtitle = if (eq.loudnessMb > 0) "响度增强 +${fmt1(eq.loudnessMb / 100f)}dB" else "响度增强已关闭",
                ) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text("响度增强", fontSize = 13.sp, color = colors.onBackground, modifier = Modifier.weight(1f))
                        Text(
                            text = if (eq.loudnessMb == 0) "关" else "+${fmt1(eq.loudnessMb / 100f)}dB",
                            fontSize = 12.sp,
                            color = if (eq.loudnessMb > 0) colors.primary else colors.onBackgroundVariant,
                        )
                    }
                    Slider(
                        value = (eq.loudnessMb / 100f).coerceIn(0f, 6f),
                        onValueChange = { onLoudness((it * 100f).toInt()) },
                        valueRange = 0f..6f,
                        steps = 5,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    SoundDivider()
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("厂商音效", fontSize = 13.sp, color = colors.onBackground)
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = when {
                                    probe == null -> "正在检测厂商音效…"
                                    probe?.engines.isNullOrEmpty() -> "使用手机系统自带声音设置"
                                    else -> probe?.engines.orEmpty().joinToString("、") { it.name }
                                },
                                fontSize = 11.5.sp,
                                color = colors.onBackgroundVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Spacer(Modifier.width(10.dp))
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
                SoundCard(
                    title = "切歌过渡",
                    subtitle = "衔接时长可随时调整，开关独立控制启用",
                ) {
                    TransitionHeader(
                        title = "淡入淡出",
                        status = if (player.fadeEnabled) "起播淡入、暂停淡出" else "已关闭 · 预设 ${player.fadeDurationMs}ms",
                        checked = player.fadeEnabled,
                        onChecked = { on ->
                            player.updateFadeEnabled(on)
                            prefs.fadeEnabled = on
                        },
                    )
                    Spacer(Modifier.height(6.dp))
                    BoxWithConstraints(Modifier.fillMaxWidth()) {
                        val fadeCols = adaptiveGridColumns(maxWidth.value, 4, 56f, fontScale = fontScale)
                        EqualWidthGrid(
                            items = listOf(100 to "0.1s", 200 to "0.2s", 400 to "0.4s", 800 to "0.8s"),
                            columns = fadeCols,
                        ) { (ms, label), cellMod ->
                            AnimatedChip(
                                label = label,
                                selected = player.fadeDurationMs == ms,
                                onClick = {
                                    player.setFadeDuration(ms)
                                    prefs.fadeDurationMs = ms
                                },
                                modifier = cellMod,
                            )
                        }
                    }
                    SoundDivider()
                    TransitionHeader(
                        title = "交叉淡入淡出",
                        status = if (player.crossfadeEnabled) "曲间重叠衔接 · ${player.crossfadeDurationMs / 1000} 秒" else "已关闭 · 预设 ${player.crossfadeDurationMs / 1000} 秒",
                        checked = player.crossfadeEnabled,
                        onChecked = { player.updateCrossfade(it, player.crossfadeDurationMs) },
                    )
                    Spacer(Modifier.height(6.dp))
                    BoxWithConstraints(Modifier.fillMaxWidth()) {
                        val crossfadeCols = adaptiveGridColumns(maxWidth.value, 5, 44f, fontScale = fontScale)
                        EqualWidthGrid(
                            items = listOf(1, 2, 3, 5, 8),
                            columns = crossfadeCols,
                        ) { sec, cellMod ->
                            AnimatedChip(
                                label = "${sec}秒",
                                selected = player.crossfadeDurationMs == sec * 1000,
                                onClick = { player.updateCrossfade(player.crossfadeEnabled, sec * 1000) },
                                modifier = cellMod,
                            )
                        }
                    }
                }
            }
            item(key = "output-card") {
                SoundCard(
                    title = "播放输出",
                    subtitle = "高解析位深直通与音调微调",
                ) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("高解析直通", fontSize = 13.5.sp, color = colors.onBackground)
                            Spacer(Modifier.height(2.dp))
                            Text("下次冷启动生效，开启后让位 App 音效", fontSize = 11.5.sp, color = colors.onBackgroundVariant)
                        }
                        Spacer(Modifier.width(10.dp))
                        MiniSwitch(
                            checked = hires,
                            onCheckedChange = { on ->
                                hires = on
                                prefs.hiresPassthrough = on
                                Toast.makeText(
                                    context,
                                    "已保存 · 下次冷启动生效（后台播放中需先从最近任务划掉）",
                                    Toast.LENGTH_LONG,
                                ).show()
                            },
                        )
                    }
                    SoundDivider()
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
                                modifier = Modifier.padding(end = 8.dp),
                            )
                        }
                        val pitchTextColor by animateColorAsState(
                            targetValue = if (abs(player.pitch - 1f) < 0.005f) colors.onBackground else colors.primary,
                            animationSpec = tween(220),
                            label = "pitchTextColor",
                        )
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(colors.surfaceVariant)
                                .clickable { showPitchInput = true }
                                .padding(horizontal = 10.dp, vertical = 5.dp),
                        ) {
                            Text(
                                text = String.format(Locale.US, "%.2fx", player.pitch),
                                fontSize = 12.sp,
                                color = pitchTextColor,
                                maxLines = 1,
                            )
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
        CompositionLocalProvider(LocalSubPageTopInset provides 4.dp) {
            Box(modifier.fillMaxSize()) { body() }
        }
    } else {
        ImmersiveSubPage(title = "音效广场", onBack = onBack, modifier = modifier) { body() }
    }
}

@Composable
private fun GroupLabel(text: String) {
    val colors = MiuixTheme.colorScheme
    val sidePad = soundSidePad()
    SmallTitle(
        text = text,
        textColor = colors.onBackgroundVariant,
        // 显式覆盖 SmallTitleDefaults.InsideMargin（默认 28dp 左右），避免叠出 40dp+ 的错位缩进。
        insideMargin = PaddingValues(start = sidePad + 4.dp, end = sidePad, top = 14.dp, bottom = 4.dp),
    )
}

/** 统一卡片容器：miuix 走官方 Card，非 miuix 走圆角 surface，边距/圆角/内边距完全一致。 */
@Composable
internal fun SoundCardFrame(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    val sidePad = soundSidePad()
    if (UiStylePrefs.isMiuix()) {
        Card(
            modifier = modifier
                .fillMaxWidth()
                .padding(horizontal = sidePad, vertical = 5.dp),
            cornerRadius = SoundCardCorner,
            insideMargin = PaddingValues(horizontal = 14.dp, vertical = 14.dp),
            content = content,
        )
    } else {
        Column(
            modifier = modifier
                .fillMaxWidth()
                .padding(horizontal = sidePad, vertical = 5.dp)
                .clip(RoundedCornerShape(SoundCardCorner))
                .background(colors.surface)
                .padding(horizontal = 14.dp, vertical = 14.dp),
            content = content,
        )
    }
}

@Composable
internal fun SoundCard(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    trailing: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    SoundCardFrame(modifier = modifier) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    text = title,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Medium,
                    color = colors.onBackground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (subtitle != null) {
                    Spacer(Modifier.height(3.dp))
                    Text(
                        text = subtitle,
                        fontSize = 11.5.sp,
                        color = colors.onBackgroundVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (trailing != null) {
                Spacer(Modifier.width(10.dp))
                trailing()
            }
        }
        Spacer(Modifier.height(12.dp))
        content()
    }
}

@Composable
internal fun SoundDivider() {
    Box(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 12.dp)
            .height(1.dp)
            .background(MiuixTheme.colorScheme.dividerLine.copy(alpha = 0.65f)),
    )
}

/** 固定等宽列网格：最后一行不足列数时用等重 Spacer 补齐，单格宽度绝不拉伸变形。 */
@Composable
internal fun <T> EqualWidthGrid(
    items: List<T>,
    columns: Int,
    spacing: Dp = 6.dp,
    cellContent: @Composable RowScope.(item: T, modifier: Modifier) -> Unit,
) {
    val cols = columns.coerceAtLeast(1)
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(spacing)) {
        items.chunked(cols).forEach { rowItems ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(spacing)) {
                rowItems.forEach { item -> cellContent(item, Modifier.weight(1f)) }
                repeat(cols - rowItems.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
private fun OverviewCard(
    dspOn: Boolean,
    styleName: String,
    sysOn: Boolean,
    spaceOn: Boolean,
    onBypassAll: () -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    val anyOn = dspOn || sysOn || spaceOn
    val title = when {
        dspOn -> "App DSP · $styleName"
        sysOn -> "系统均衡器生效中"
        spaceOn -> "系统空间 / 响度生效中"
        else -> "原声直出"
    }
    val subtitle = when {
        sysOn && dspOn -> "多条音效链同时生效，建议只保留一条"
        dspOn -> "App DSP 音色处理中 · 峰值保护已开启"
        sysOn -> "系统频段全局生效 · App DSP 已让位"
        spaceOn -> "系统环绕或响度增强正在生效"
        else -> "未挂载额外音效处理，声音自然输出"
    }
    val dotColor by animateColorAsState(
        targetValue = if (anyOn) colors.primary else colors.onBackgroundVariant.copy(alpha = 0.45f),
        animationSpec = tween(260),
        label = "overviewDotColor",
    )
    SoundCardFrame {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(7.dp).clip(CircleShape).background(dotColor))
                    Spacer(Modifier.width(7.dp))
                    Text(
                        text = title,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Medium,
                        color = colors.onBackground,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(Modifier.height(3.dp))
                Text(
                    text = subtitle,
                    fontSize = 11.5.sp,
                    color = colors.onBackgroundVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            AnimatedVisibility(
                visible = anyOn,
                enter = fadeIn(tween(180)) + expandHorizontally(tween(220)),
                exit = fadeOut(tween(150)) + shrinkHorizontally(tween(200)),
            ) {
                Box(Modifier.padding(start = 10.dp)) {
                    AccentPill(label = "恢复原声", selected = false, onClick = onBypassAll)
                }
            }
        }
    }
}

@Composable
private fun OffStyleRow(style: SoundStyle, selected: Boolean, onClick: () -> Unit) {
    val colors = MiuixTheme.colorScheme
    val shape = RoundedCornerShape(SoundCardCorner)
    val borderColor by animateColorAsState(
        targetValue = if (selected) colors.primary.copy(alpha = 0.6f) else colors.outline.copy(alpha = 0.4f),
        animationSpec = tween(240),
        label = "offRowBorder",
    )
    val titleColor by animateColorAsState(
        targetValue = if (selected) colors.primary else colors.onBackground,
        animationSpec = tween(220),
        label = "offRowTitle",
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(colors.surface)
            .border(1.dp, borderColor, shape)
            .clickable(onClick = onClick)
            .heightIn(min = 54.dp)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                text = style.name,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                color = titleColor,
                maxLines = 1,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = "关闭 DSP 与系统音效，听见解码器本来的样子",
                fontSize = 11.5.sp,
                color = colors.onBackgroundVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        SelectionDot(selected = selected)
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
    val shape = RoundedCornerShape(SoundCardCorner)
    val borderColor by animateColorAsState(
        targetValue = if (selected) colors.primary.copy(alpha = 0.6f) else colors.outline.copy(alpha = 0.4f),
        animationSpec = tween(240),
        label = "styleTileBorder",
    )
    val titleColor by animateColorAsState(
        targetValue = if (selected) colors.primary else colors.onBackground,
        animationSpec = tween(220),
        label = "styleTitleColor",
    )
    val curveColor by animateColorAsState(
        targetValue = if (selected) colors.primary else colors.onBackgroundVariant.copy(alpha = 0.65f),
        animationSpec = tween(260),
        label = "styleCurveColor",
    )
    val fillAlpha by animateFloatAsState(
        targetValue = if (selected) 0.16f else 0f,
        animationSpec = tween(260),
        label = "styleCurveFillAlpha",
    )
    val tagline = remember(style.id, style.subtitle) { soundStyleTagline(style.id, style.subtitle) }

    Column(
        modifier = modifier
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .clip(shape)
            .background(colors.surface)
            .border(1.dp, borderColor, shape)
            .clickable(interactionSource = source, indication = null, onClick = onClick)
            .heightIn(min = 108.dp)
            .padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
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
            Spacer(Modifier.width(6.dp))
            SelectionDot(selected = selected)
        }
        Spacer(Modifier.height(6.dp))
        StyleCurve(
            gains = style.gains,
            lineColor = curveColor,
            fillAlpha = fillAlpha,
            modifier = Modifier.fillMaxWidth().height(30.dp),
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = tagline,
            fontSize = 11.sp,
            color = colors.onBackgroundVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun SelectionDot(selected: Boolean) {
    val color by animateColorAsState(
        targetValue = if (selected) MiuixTheme.colorScheme.primary else Color.Transparent,
        animationSpec = tween(220),
        label = "selectionDot",
    )
    Box(
        Modifier
            .size(6.dp)
            .clip(CircleShape)
            .background(color),
    )
}

@Composable
private fun StyleCurve(gains: List<Float>, lineColor: Color, fillAlpha: Float, modifier: Modifier = Modifier) {
    val primary = MiuixTheme.colorScheme.primary
    Canvas(modifier = modifier) {
        if (gains.size < 2) return@Canvas
        val w = size.width
        val h = size.height
        val pts = gains.mapIndexed { i, g ->
            val x = w * i / (gains.size - 1).toFloat()
            val y = h / 2f - (g / 10f).coerceIn(-1f, 1f) * (h * 0.42f)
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
        drawLine(
            color = lineColor.copy(alpha = lineColor.alpha * 0.16f),
            start = Offset(0f, h / 2f),
            end = Offset(w, h / 2f),
            strokeWidth = 1.dp.toPx(),
        )
        if (fillAlpha > 0.005f) {
            val fill = Path().apply {
                addPath(path)
                lineTo(w, h)
                lineTo(0f, h)
                close()
            }
            drawPath(path = fill, color = primary.copy(alpha = fillAlpha))
        }
        drawPath(path = path, color = lineColor, style = Stroke(width = 1.8.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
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
            Text(valueText, fontSize = 11.5.sp, color = colors.primary, maxLines = 1)
        }
        Slider(
            value = value.coerceIn(range.start, range.endInclusive),
            onValueChange = onChange,
            valueRange = range,
            modifier = Modifier.fillMaxWidth(),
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
        targetValue = if (active) colors.primary else colors.onBackgroundVariant.copy(alpha = 0.55f),
        animationSpec = tween(260),
        label = "sysBarPos",
    )
    val negColor = colors.onBackgroundVariant.copy(alpha = 0.38f)
    Canvas(Modifier.fillMaxWidth().height(44.dp)) {
        val w = size.width
        val h = size.height
        val midY = h / 2f
        drawLine(colors.dividerLine, Offset(0f, midY), Offset(w, midY), 1.dp.toPx())
        val slot = w / bands.size.coerceAtLeast(1)
        val barW = (slot * 0.46f).coerceAtLeast(2f)
        animatedDb.forEachIndexed { i, db ->
            val frac = (db / 18f).coerceIn(-1f, 1f)
            val barH = (abs(frac) * (h * 0.42f)).coerceAtLeast(2f)
            drawRoundRect(
                color = if (frac >= 0f) posColor else negColor,
                topLeft = Offset(i * slot + (slot - barW) / 2f, if (frac >= 0f) midY - barH else midY),
                size = Size(barW, barH),
                cornerRadius = CornerRadius(2.dp.toPx(), 2.dp.toPx()),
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
            Text("${value.coerceIn(0, 1000) / 10}%", fontSize = 11.5.sp, color = colors.primary, maxLines = 1)
        }
        Slider(
            value = value.coerceIn(0, 1000).toFloat(),
            onValueChange = { onChange(it.roundToInt()) },
            valueRange = 0f..1000f,
            modifier = Modifier.fillMaxWidth(),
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
            Text(title, fontSize = 13.sp, color = colors.onBackground, maxLines = 1)
            Spacer(Modifier.height(2.dp))
            Crossfade(targetState = status, animationSpec = tween(180), label = "transitionStatus") { text ->
                Text(text, fontSize = 11.sp, color = colors.onBackgroundVariant, maxLines = 1)
            }
        }
        Spacer(Modifier.width(10.dp))
        MiniSwitch(checked = checked, onCheckedChange = onChecked)
    }
}

@Composable
internal fun AnimatedChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    unselectedBg: Color = MiuixTheme.colorScheme.surfaceVariant,
) {
    val colors = MiuixTheme.colorScheme
    val bg by animateColorAsState(
        targetValue = if (selected) colors.primary else unselectedBg,
        animationSpec = tween(220),
        label = "chipBg",
    )
    val fg by animateColorAsState(
        targetValue = if (selected) colors.onPrimary else colors.onBackground,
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
            .clip(RoundedCornerShape(SoundChipCorner))
            .background(bg)
            .clickable(interactionSource = source, indication = null, onClick = onClick)
            .heightIn(min = 34.dp)
            .padding(horizontal = 6.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            fontSize = 12.sp,
            fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
            color = fg,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
internal fun SoundActionButton(
    label: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    onClick: () -> Unit,
    background: Color = MiuixTheme.colorScheme.surfaceVariant,
) {
    val colors = MiuixTheme.colorScheme
    val alpha by animateFloatAsState(
        targetValue = if (enabled) 1f else 0.38f,
        animationSpec = tween(200),
        label = "actionBtnAlpha",
    )
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && enabled) 0.97f else 1f,
        animationSpec = spring(dampingRatio = 0.7f, stiffness = Spring.StiffnessMedium),
        label = "actionBtnScale",
    )
    Box(
        modifier = modifier
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .clip(RoundedCornerShape(SoundChipCorner))
            .background(background)
            .clickable(enabled = enabled, interactionSource = source, indication = null, onClick = onClick)
            .heightIn(min = 36.dp)
            .padding(horizontal = 8.dp, vertical = 9.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            fontSize = 12.sp,
            color = colors.primary.copy(alpha = alpha),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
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
        targetValue = if (selected) colors.primary else colors.primary.copy(alpha = 0.12f),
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
