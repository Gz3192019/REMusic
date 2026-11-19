package com.re.music.feature.settings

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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
import com.re.music.play.dsp.SoundProfile
import com.re.music.play.dsp.SoundStyle
import com.re.music.play.dsp.SoundStyles
import com.re.music.play.kEqPresets
import com.re.music.ui.design.Insets
import com.re.music.ui.design.Radii
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.Slider
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.Back
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 音效广场：**一个页面装下全部音效能力**，不再分「音效中心」和「音效广场」两处。
 *
 * 分成三段，顺序就是信号实际经过的顺序：
 *
 * 1. **主音色（二选一）**——DSP 风格 或 系统均衡器。
 *    这两条链染的是同一段频谱，同时开等于同一频段被抬两次，而 DSP 的软限幅跑在
 *    系统 effects 之前、拦不住后者造成的削波，所以这里做成显式切换（[ModeTab]），
 *    而不是让用户在两个页面之间靠猜。
 * 2. **叠加项**——环绕强度、低音增强、响度补偿、混响。这些是量的问题不是音色的问题，
 *    两条主链都吃同一份数值。
 * 3. **播放器与设备**——淡入淡出、音调是播放行为、不属于音效；设备自带音效是厂商
 *    在 HAL 层实现的，普通 App 只能探测 + 引导，做不出真正的开关。
 */
@Composable
fun SoundEffectsPage(
    eq: PresetEq,
    player: PlaybackController,
    currentStyleId: String,
    /** 从播放页的调音图标进来时直接停在「系统均衡器」那一栏。 */
    startInSystemEq: Boolean = false,
    onSelectStyle: (SoundStyle) -> Unit,
    /** 用户动了系统效果链（EQ 开关/曲线/频段/空间/声场）。调用方在这里让 DSP 退出。 */
    onSystemEdited: () -> Unit,
    /** 系统均衡器总开关（对应 SettingsStore.eqEnabled，不是 PresetEq 里那个子开关）。 */
    onToggleSystemEq: (Boolean) -> Unit,
    onBandDb: (Int, Float) -> Unit,
    onLoudness: (Int) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val colors = MiuixTheme.colorScheme
    val tertiary = colors.onBackgroundVariant.copy(alpha = 0.68f)

    var probe by remember { mutableStateOf<VendorSound.Probe?>(null) }
    LaunchedEffect(Unit) {
        probe = withContext(Dispatchers.IO) { VendorSound.probe(context) }
    }

    // 切到「系统均衡器」那一栏时，如果还没读过频段就先读一次。
    // refreshBands 内部会 ensureCreated，只读不启用——不能为了显示把系统均衡器打开。
    LaunchedEffect(eq.bands.isEmpty()) {
        if (!eq.bands.isEmpty()) return@LaunchedEffect
        runCatching { eq.refreshBands() }
    }

    // 主音色分段：DSP 风格在跑就停在 DSP 那一栏，否则看系统均衡器
    var dspMode by remember {
        mutableStateOf(!startInSystemEq && currentStyleId != SoundStyles.OFF_ID)
    }
    var editBand by remember { mutableStateOf<EqBand?>(null) }

    val rows = remember { SoundStyles.all.chunked(2) }
    val styleName = SoundStyles.byId(currentStyleId)?.name

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(colors.background),
        contentPadding = PaddingValues(bottom = 36.dp),
    ) {
        item {
            Row(
                Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .height(52.dp)
                    .padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onBack) {
                    Icon(MiuixIcons.Back, contentDescription = "返回", modifier = Modifier.size(24.dp))
                }
                Column(Modifier.weight(1f)) {
                    Text(
                        text = "音效广场",
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        color = colors.onBackground,
                    )
                    Text(
                        text = "主音色二选一 · 叠加项共用 · 设备音效只做引导",
                        fontSize = 11.5.sp,
                        color = colors.onBackgroundVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }

        // ---- 当前状态：一句话说清现在是什么在染色 ----
        item {
            Column(
                Modifier
                    .padding(horizontal = Insets.page)
                    .padding(top = 4.dp, bottom = 14.dp)
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(Radii.md))
                    .background(colors.surface)
                    .padding(14.dp),
            ) {
                val (title, detail) = when {
                    styleName != null ->
                        "DSP 风格 · $styleName" to "由 App 内 DSP 处理，任何机型听感一致"
                    eq.enabled && eq.available ->
                        "系统均衡器" to "挂在系统混音输出上，会影响整机的声音"
                    eq.enabled ->
                        "系统均衡器（未生效）" to "本机拒绝了全局音效，Android 9+ 的限制"
                    else ->
                        "原声（未处理）" to "解码器输出什么样，听到的就是什么样"
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier
                            .size(6.dp)
                            .clip(RoundedCornerShape(3.dp))
                            .background(
                                if (styleName != null || (eq.enabled && eq.available)) {
                                    colors.primary
                                } else {
                                    colors.onBackgroundVariant.copy(alpha = 0.4f)
                                },
                            ),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = title,
                        fontSize = 14.5.sp,
                        fontWeight = FontWeight.Medium,
                        color = colors.onBackground,
                    )
                }
                Spacer(Modifier.height(4.dp))
                Text(text = detail, fontSize = 11.5.sp, color = colors.onBackgroundVariant)
            }
        }

        // ---- 主音色：显式二选一 ----
        item { GroupLabel("主音色（二选一）") }
        item {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = Insets.page)
                    .padding(bottom = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                ModeTab(
                    label = "DSP 风格",
                    selected = dspMode,
                    onClick = { dspMode = true },
                    modifier = Modifier.weight(1f),
                )
                ModeTab(
                    label = "系统均衡器",
                    selected = !dspMode,
                    onClick = { dspMode = false },
                    modifier = Modifier.weight(1f),
                )
            }
        }

        if (dspMode) {
            items(rows) { row ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = Insets.page)
                        .padding(bottom = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    for (style in row) {
                        StyleCard(
                            style = style,
                            selected = style.id == currentStyleId,
                            onClick = { onSelectStyle(style) },
                            modifier = Modifier.weight(1f),
                        )
                    }
                    // 奇数个时补一个空位，避免最后一张卡被拉伸成整行
                    if (row.size == 1) Spacer(Modifier.weight(1f))
                }
            }
            item {
                Text(
                    text = "每张卡同时写入 10 段均衡、低音、立体声宽度和软限幅。" +
                        "选它会自动关掉系统均衡器——两条链不能同时染同一段频谱。",
                    fontSize = 11.5.sp,
                    color = tertiary,
                    lineHeight = 17.sp,
                    modifier = Modifier.padding(horizontal = Insets.page + 4.dp, vertical = 6.dp),
                )
            }
        } else {
            item {
                SectionCard(
                    title = "均衡器",
                    subtitle = when {
                        !eq.available -> "本机拒绝了全局音效（Android 9+ 限制），请回到上面的 DSP 风格"
                        eq.bands.isEmpty() -> "当前设备不支持（仅 Android）"
                        else -> "频段增益，单位 dB · 打开后会关掉 DSP 风格"
                    },
                    trailing = {
                        MiniSwitch(
                            checked = eq.enabled,
                            onCheckedChange = { on -> onToggleSystemEq(on) },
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
                                            onClick = {
                                                eq.applyEqPreset(preset)
                                                onSystemEdited()
                                            },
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
                                    enabled = eq.enabled,
                                    onGain = { db -> onBandDb(band.index, db) },
                                    onEdit = { editBand = band },
                                )
                            }
                        }
                    }
                }
            }
        }

        // ---- 叠加项：三条主链之外，两条主链共用 ----
        item { GroupLabel("叠加项") }
        item {
            SectionCard(
                title = "空间与低音",
                subtitle = "虚拟环绕 + 环境混响 + 低音增强，挂在系统输出上",
                trailing = {
                    MiniSwitch(
                        checked = eq.spatialEnabled,
                        onCheckedChange = { on -> eq.updateSpatialEnabled(on) },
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
                                    onClick = {
                                        eq.selectSpatialPreset(p)
                                        // 环绕让 DSP 把宽度收回去，其余（EQ / 低音）不动
                                        SoundProfile.setWidth(1f)
                                    },
                                )
                            }
                        }
                    }
                }
                Spacer(Modifier.height(14.dp))
                PercentSlider(
                    label = "环绕强度",
                    value = eq.virtualizerStrength,
                    onValue = {
                        eq.setSpatialStrength(it)
                        SoundProfile.setWidth(1f)
                    },
                )
                Spacer(Modifier.height(4.dp))
                PercentSlider(
                    label = "低音增强",
                    value = eq.bassStrength,
                    onValue = { eq.setSpatialBass(it) },
                )
                Spacer(Modifier.height(10.dp))
                Text(
                    text = "这一组是叠在音色之上的，不会把主音色改掉。打开环绕时 DSP 会把立体声宽度收回去，" +
                        "免得两种算法叠在一起把中置声像推塌；EQ 和低音仍然各算各的。",
                    fontSize = 11.5.sp,
                    color = tertiary,
                    lineHeight = 17.sp,
                )
            }
        }

        item {
            SectionCard(
                title = "响度增强",
                subtitle = "抬升整体响度，小音量下更饱满",
            ) {
                Spacer(Modifier.height(12.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Slider(
                        value = (eq.loudnessMb / 100f).coerceIn(0f, 10f),
                        onValueChange = { v -> onLoudness((v * 100f).toInt()) },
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
        }

        // ---- 播放行为：不属于音效，但一直挂在这页，别让人再跳一次 ----
        item { GroupLabel("播放") }
        item {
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
        }

        item {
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
        }

        // ---- 设备自带音效：厂商实现，只能探测 + 引导 ----
        item { GroupLabel("设备自带音效") }
        item {
            Column(
                Modifier
                    .padding(horizontal = Insets.page)
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(Radii.md))
                    .background(colors.surface)
                    .padding(14.dp),
            ) {
                val p = probe
                if (p == null) {
                    Text("正在探测本机音效…", fontSize = 12.5.sp, color = colors.onBackgroundVariant)
                } else if (p.engines.isEmpty()) {
                    Text(
                        "没探到杜比 / DTS / Dirac 的 effect 或服务。",
                        fontSize = 12.5.sp,
                        color = colors.onBackground,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "说明这台机器要么没带，要么厂商把它做进了闭源通道，第三方 App 看不到。用上面的 DSP 风格就够了。",
                        fontSize = 11.5.sp,
                        color = colors.onBackgroundVariant,
                    )
                } else {
                    p.engines.forEachIndexed { index, engine ->
                        if (index > 0) {
                            Spacer(
                                Modifier
                                    .padding(vertical = 8.dp)
                                    .height(1.dp)
                                    .fillMaxWidth()
                                    .background(colors.dividerLine),
                            )
                        }
                        Text(
                            text = engine.name,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium,
                            color = colors.onBackground,
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = engine.evidence,
                            fontSize = 11.5.sp,
                            color = colors.onBackgroundVariant,
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                Spacer(Modifier.height(12.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Button(onClick = { VendorSound.openSystemSound(context) }) {
                        Text("打开系统音效设置", fontSize = 13.sp)
                    }
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = "开着就一直对本 App 生效",
                        fontSize = 11.sp,
                        color = colors.onBackgroundVariant,
                        maxLines = 2,
                    )
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "厂商音效跑在系统音频 HAL 上，普通 App 拿不到控制句柄（Android 9 起隐藏接口被拦），" +
                        "所以这里只能引导你去开，不能替你在 App 内切换。它和上面的 DSP 不冲突，是串在外面的。",
                    fontSize = 11.sp,
                    color = colors.onBackgroundVariant,
                )
            }
            Spacer(Modifier.height(10.dp))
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

/** 小节标题：与设置页的分组标题同一套字色与缩进。 */
@Composable
private fun GroupLabel(text: String) {
    val colors = MiuixTheme.colorScheme
    Text(
        text = text,
        fontSize = 11.5.sp,
        fontWeight = FontWeight.Medium,
        color = colors.onBackgroundVariant.copy(alpha = 0.68f),
        modifier = Modifier.padding(start = Insets.page + 4.dp, top = 4.dp, bottom = 8.dp),
    )
}

/** 主音色分段按钮：选中态用主色淡底 + 主色文字，与在线列表的选中语言一致。 */
@Composable
private fun ModeTab(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MiuixTheme.colorScheme
    Box(
        modifier
            .clip(RoundedCornerShape(Radii.md))
            .background(if (selected) colors.primary.copy(alpha = 0.14f) else colors.surface)
            .clickable { onClick() }
            .padding(vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            fontSize = 13.5.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            color = if (selected) colors.primary else colors.onBackgroundVariant,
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
            Spacer(Modifier.height(4.dp))
            Text(
                text = style.subtitle,
                fontSize = 11.sp,
                color = colors.onBackgroundVariant,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
