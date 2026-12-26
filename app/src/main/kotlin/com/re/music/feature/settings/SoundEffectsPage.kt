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
import kotlin.math.log10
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
 * 音效广场（v-1.0.1 重做）。
 *
 * 重做的原因不是「页面不好看」，而是旧版把两条会互相打架的处理链并排摆着，
 * 用户很自然会两个都开 —— 结果就是炸麦。这一版按**信号流向**从上到下排：
 *
 * ```
 * 解码 → [DSP：10 段 EQ + 低音 + 清晰度 + 宽度 + 峰值限制] → 输出
 *                      ↑ 点风格 / 拖精调都在这一段里完成
 * 系统均衡器 = 另一条链，开它就等于接管，DSP 自动退回原声
 * ```
 *
 * 所以页面第一块是「信号链」，用一句话回答「现在到底谁在处理声音」。
 * 后面才是可操作的风格、精调、系统链、设备音效。最底下留了「全部旁路」，
 * 一键把所有处理（含系统 effect 句柄）真释放掉 —— 出问题时先按它。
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

    // 频段不再进入页面就探测（v-1.0.25）。
    //
    // 旧版进页就 refreshBands()，会在 session 0 上 new 一个 Equalizer 去读频段，
    // 在 HyperOS/MIUI 上这个「建句柄」动作会跟正在播放的 ExoPlayer 抢全局混音输出，
    // 是「选音效 / 进音效页弹『音乐无法播放』」的触发点之一。现在系统均衡器的频段
    // 只在用户真正点预设 / 打开开关时才通过 ensureCreated 按需创建与读取。

    var editBand by remember { mutableStateOf<EqBand?>(null) }
    var showBands by remember { mutableStateOf(false) }
    var showAdvanced by remember { mutableStateOf(false) }

    // 精调三联：本地 state 跟手，SoundProfile 才是真值来源。
    // 换风格后要把三条滑杆摆回该风格的值，否则界面显示的还是上一套。
    var bass by remember { mutableStateOf(SoundProfile.bassDb) }
    var clarity by remember { mutableStateOf(SoundProfile.clarityDb) }
    var width by remember { mutableStateOf(SoundProfile.width) }
    var space by remember { mutableStateOf(SoundProfile.space) }
    LaunchedEffect(currentStyleId) {
        bass = SoundProfile.bassDb
        clarity = SoundProfile.clarityDb
        width = SoundProfile.width
        space = SoundProfile.space
    }

    var paramEqConfig by remember { mutableStateOf(SoundProfile.paramEq) }

    val style = SoundStyles.byId(currentStyleId)
    val dspOn = currentStyleId != SoundStyles.OFF_ID
    val sysOn = eq.eqActive && eq.available

    val body: @Composable () -> Unit = {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(top = LocalSubPageTopInset.current, bottom = 36.dp),
    ) {
        // ---- 信号链：先回答「现在谁在处理声音」 ----
        item {
            SignalChainCard(
                dspOn = dspOn,
                styleName = if (currentStyleId == SoundProfile.CUSTOM_ID) "自定义" else style?.name,
                sysOn = sysOn,
                sysAvailable = eq.available,
            )
        }

        // ---- 风格 ----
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
        item {
            Text(
                text = "点一张卡就地生效。风格全部在 App 内算，系统那套效果会被自动关掉——" +
                    "两条链同时染同一段频谱就会削波，这是上一版炸麦的原因。",
                fontSize = 11.5.sp,
                color = tertiary,
                lineHeight = 17.sp,
                modifier = Modifier.padding(horizontal = Insets.page + 4.dp, vertical = 6.dp),
            )
        }

        // ---- 精调 ----
        item { GroupLabel("精调", icon = { GroupIcon(MiuixIcons.Symbol.Filter) }) }
        item {
            SectionCard(
                title = "在风格基础上微调",
                subtitle = if (dspOn) {
                    "改动会标记为「自定义」，冷启动后仍然保留"
                } else {
                    "现在是原声，拖任意一条会自动开启 DSP"
                },
                trailing = if (dspOn) {
                    {
                        Box(
                            Modifier
                                .clip(RoundedCornerShape(50))
                                .background(colors.surfaceVariant)
                                .clickable {
                                    bass = 0f
                                    clarity = 0f
                                    width = 1f
                                    space = 0f
                                    onTune(0f, 0f, 1f, 0f)
                                }
                                .padding(horizontal = 12.dp, vertical = 5.dp),
                        ) {
                            Text("复位", fontSize = 11.5.sp, color = colors.primary)
                        }
                    }
                } else {
                    null
                },
            ) {
                Spacer(Modifier.height(10.dp))
                TuneSlider(
                    label = "低音",
                    value = bass,
                    range = -8f..8f,
                    unit = "dB",
                    hint = "120Hz 以下的搁架。抬太多会吃掉动态余量",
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
                    hint = "2.8kHz 附近，人声与齿音的着力点",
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
                    hint = "只拉中高频的差信号，低频不动，所以人声不会被推薄",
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
                    unit = "",
                    hint = "低频收成单声道 + side 早期反射；耳机上最明显，外放有限",
                    onChange = {
                        space = it
                        onTune(bass, clarity, width, space)
                    },
                )
            }
        }

        // ---- 参数均衡器（第 7.1 口：自研 DSP 内追加 Peak/Low Shelf/High Shelf） ----
        item { GroupLabel("参数均衡器", icon = { GroupIcon(MiuixIcons.Symbol.Filter) }) }
        item {
            ParametricEqSection(
                config = paramEqConfig,
                onChange = { next, smooth ->
                    paramEqConfig = next
                    onParamEqChange(next, smooth)
                },
            )
        }

        // ---- 系统均衡器（另一条链） ----
        item { GroupLabel("系统均衡器", icon = { GroupIcon(MiuixIcons.Symbol.VolumeUp) }) }
        item {
            SectionCard(
                title = "均衡器",
                subtitle = when {
                    // 没探测过 ≠ 被拒绝。v-1.0.25 起不再进页就建句柄，所以冷启动时
                    // available 一定是 false，旧文案会一进页就冤枉本机「拒绝了全局音效」。
                    !eq.probed -> "频段增益 · 点预设或打开开关时才会接管音频"
                    !eq.available -> "本机拒绝了全局音效（Android 9+ 限制），用上面的风格就够"
                    eq.eqActive -> "频段增益 · 正在接管音频，DSP 已退回原声"
                    else -> "频段增益 · 与 DSP 互斥，打开它会顶上"
                },
                trailing = {
                    MiniSwitch(
                        checked = eq.eqActive,
                        onCheckedChange = { on -> onToggleSystemEq(on) },
                    )
                },
            ) {
                // 预设按钮始终显示，点它才会去创建系统均衡器（内部 ensureCreated + refreshBands）。
                // 不再在进入页面时探测——那会在 session 0 上建句柄，跟正在播放的
                // ExoPlayer 抢全局混音，HyperOS 上会弹「音乐无法播放」。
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

        // ---- 设备音效 + 高级系统层 ----
        item { GroupLabel("设备音效", icon = { GroupIcon(MiuixIcons.Symbol.Speaker) }) }
        item {
            val probed = probe
            SectionCard(
                title = "手机自带的音效",
                subtitle = when {
                    probed == null -> "正在探测…"
                    probed.engines.isEmpty() -> "没检测到厂商音效（杜比 / DTS / Dirac）"
                    else -> probed.engines.joinToString("、") { it.name }
                },
            ) {
                Spacer(Modifier.height(8.dp))
                val lines = probed?.engines?.joinToString("\n") { "${it.name} · ${it.evidence}" }
                Text(
                    text = lines?.takeIf { it.isNotBlank() }
                        ?: "App 只能探测到厂商音效的存在，接不进去（AudioEffect 的 Descriptor 构造从 Android 9 起被隐藏 API 拦住）。" +
                        "想用杜比/DTS，去系统设置里开，它会作用到所有 App。",
                    fontSize = 11.5.sp,
                    color = tertiary,
                    lineHeight = 17.sp,
                )
                Spacer(Modifier.height(10.dp))
                Row(
                    Modifier
                        .clip(RoundedCornerShape(50))
                        .background(colors.primary.copy(alpha = 0.10f))
                        .clickable { VendorSound.openSystemSound(context) }
                        .padding(horizontal = 14.dp, vertical = 7.dp),
                ) {
                    Text("打开系统声音设置", fontSize = 12.sp, color = colors.primary)
                }
            }
        }

        item {
            SectionCard(
                title = "高级：系统叠加项",
                subtitle = "会与 DSP 叠加，可能削波；只在原声时用比较稳",
                // 这里原来放的是 MiniSwitch(checked = showAdvanced)。那颗开关只是
                // 展开/收起面板，长得却像「叠加项总开关」，点了没效果就被当成开关坏了。
                // 换成明确的「展开 / 收起」。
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
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("空间与低音", fontSize = 12.5.sp, color = colors.onBackground)
                            Text(
                                text = when {
                                    !eq.spatialEnabled -> "环绕 · 低音 · 混响三项，打开即生效"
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
                        // 5 个 chip 挤一行会在窄屏上被裁掉，按 3 个一行排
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
                                text = "本机没让 App 挂上全局效果，这几项不会有听感变化；" +
                                    "用上面的风格（DSP）更稳。",
                                fontSize = 11.sp,
                                color = tertiary,
                                lineHeight = 16.sp,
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
                    Text(
                        text = "上限 +6dB。LoudnessEnhancer 是动态增益，安静段落会把底噪一起推上来，" +
                            "这就是之前那种嘶嘶的电流声——所以不再给到 +20dB，也默认关闭。",
                        fontSize = 11.sp,
                        color = tertiary,
                        lineHeight = 16.sp,
                    )
                }
            }
        }

        // ---- 播放行为 ----
        item { GroupLabel("播放", icon = { GroupIcon(MiuixIcons.Symbol.Music1) }) }
        item {
            // 高解析直通：跟音效互斥，所以放在音效页而不是「播放」设置里——
            // 用户看到「音效怎么没反应」时，答案就在同一页。
            val prefs = remember { SettingsStore(context) }
            var hires by remember { mutableStateOf(prefs.hiresPassthrough) }
            SectionCard(
                title = "高解析直通",
                subtitle = if (hires) {
                    "24 位音源按原生位深输出 · 音效照常生效"
                } else {
                    "一律 16 位输出 · 更省电，个别机型浮点输出异常时可关"
                },
                trailing = {
                    MiniSwitch(
                        checked = hires,
                        onCheckedChange = { on ->
                            hires = on
                            prefs.hiresPassthrough = on
                            // 不能只说「重启 App」：这个开关是建 ExoPlayer 时定死的，
                            // 而播放器活在常驻 Service 里 —— 后台还在播的时候，
                            // 杀掉界面再打开也不会重建渲染链，开关看着变了其实没生效。
                            Toast.makeText(
                                context,
                                "已保存 · 下次冷启动生效（正在后台播放时需先从最近任务划掉）",
                                Toast.LENGTH_LONG,
                            ).show()
                        },
                    )
                },
            ) {
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "16 位的歌走原有路径；24 位音源按原生位深送到输出，音效在输出层补上，" +
                        "两条路都能用。想知道某首歌是 16 位还是 24 位，看播放页的「曲目信息」。",
                    fontSize = 11.sp,
                    color = tertiary,
                )
            }
        }
        item {
            // 淡入淡出与倍速一样要落盘：以前只改内存，重启后开关自己变回「关闭」。
            val fadePrefs = remember { SettingsStore(context) }
            SectionCard(
                title = "淡入淡出",
                subtitle = if (player.fadeEnabled) "起播淡入、暂停淡出，${player.fadeDurationMs}ms" else "关闭",
                trailing = {
                    MiniSwitch(
                        checked = player.fadeEnabled,
                        onCheckedChange = {
                            player.updateFadeEnabled(it)
                            fadePrefs.fadeEnabled = it
                        },
                    )
                },
            ) {
                if (player.fadeEnabled) {
                    Spacer(Modifier.height(10.dp))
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
            }
        }
        item {
            // 切歌交叉淡入淡出（v1.0.122）：切歌时新曲淡入与旧曲淡出重叠，默认关闭保持原切歌听感
            LaunchedEffect(Unit) { player.syncCrossfadeFromStore() }
            val crossfadeSeconds = player.crossfadeDurationMs / 1000
            SectionCard(
                title = "交叉淡入淡出",
                subtitle = if (player.crossfadeEnabled) "切歌重叠过渡，时长 ${crossfadeSeconds} 秒" else "关闭",
                trailing = {
                    MiniSwitch(
                        checked = player.crossfadeEnabled,
                        onCheckedChange = {
                            player.updateCrossfade(it, player.crossfadeDurationMs)
                        },
                    )
                },
            ) {
                if (player.crossfadeEnabled) {
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(1, 2, 3, 5, 8).forEach { sec ->
                            ChoiceChip(
                                label = "${sec}秒",
                                selected = crossfadeSeconds == sec,
                                onClick = { player.updateCrossfade(true, sec * 1000) },
                            )
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = "歌曲自然播到结尾前双曲重叠过渡，切换期间显示旧曲封面，完成后切到新曲；" +
                            "单曲循环与手动切歌不触发交叉淡化，开关关闭即时恢复原切歌方式。",
                        fontSize = 11.sp,
                        color = tertiary,
                    )
                }
            }
        }
        item {
            SectionCard(
                title = "音调",
                subtitle = "改了会保留倍速；1.00x 是原调",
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

        // ---- 兜底 ----
        item {
            Column(Modifier.padding(horizontal = Insets.page).padding(top = 18.dp)) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(Radii.md))
                        .background(colors.surfaceVariant)
                        .clickable { onBypassAll() }
                        .padding(vertical = 12.dp),
                    horizontalArrangement = Arrangement.Center,
                ) {
                    Text("全部旁路（关掉所有处理）", fontSize = 13.sp, color = colors.primary)
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "有电流声、爆音时先按这个：它会关掉 DSP 并把系统效果句柄真正 release 掉，" +
                        "比单独把某个开关拨到「关」更彻底。",
                    fontSize = 11.sp,
                    color = tertiary,
                    lineHeight = 16.sp,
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
                dspOn && sysOn -> "两条链同时开着——这会削波，请把其中一个关掉"
                dspOn -> "峰值限制已启用：输出不会越过 -1dBFS，正常不会再炸麦"
                sysOn -> "系统均衡器在作用，App 内 DSP 已退回原声"
                else -> "当前不做任何处理，解码器输出什么样就听到什么样"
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
                text = if (unit == "x") "${fmt2(value)}x" else "${fmt1(value)}dB",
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
