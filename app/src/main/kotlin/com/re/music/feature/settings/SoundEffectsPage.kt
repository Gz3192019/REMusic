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
import top.yukonga.miuix.kmp.icon.extended.ChevronForward
import top.yukonga.miuix.kmp.icon.extended.ExpandMore
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 音效广场：**一个页面装下全部音效能力**，不再分「音效中心」和「音效广场」两处。
 *
 * 顺序就是信号实际经过的顺序，一屏里全部平铺，不需要先选分栏：
 *
 * 1. **风格**——点一张卡就地生效，系统均衡器自动让位（两条链染同一段频谱会削波）。
 * 2. **系统均衡器**——预设 + 可展开的频段；频段默认收起，避免 10 条滑杆把下面推远。
 * 3. **叠加项**——环绕强度、低音增强、响度补偿，两条主链共用同一份数值。
 * 4. **播放器与设备**——淡入淡出、音调是播放行为；设备自带音效只能探测 + 引导。
 */
@Composable
fun SoundEffectsPage(
    eq: PresetEq,
    player: PlaybackController,
    currentStyleId: String,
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

    var editBand by remember { mutableStateOf<EqBand?>(null) }
    // 频段默认收起：20 条滑杆铺开会把手动调节压到最底下，先给预设 + 一条「展开」入口
    var showBands by remember { mutableStateOf(false) }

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
                        text = "风格 · 均衡器 · 叠加项",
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
                    eq.eqActive && eq.available ->
                        "系统均衡器" to "挂在系统混音输出上，会影响整机的声音"
                    eq.eqActive ->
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
                                if (styleName != null || (eq.eqActive && eq.available)) {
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

        // ---- 风格：不用先选分栏，直接点卡就生效 ----
        item { GroupLabel("风格") }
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
            // 互斥不是靠「藏起来」保证的，是靠代码强制：选风格会关系统 EQ，开 EQ 会把风格退回原声。
            // 两栏并列之后必须把这层关系写成动态文案，不然看起来像能同时开。
            Text(
                text = when {
                    eq.eqActive && eq.available ->
                        "系统均衡器正在接管音频；点任意风格会把它关掉，两条链不会同时染。"
                    styleName != null ->
                        "「$styleName」在生效；打开系统均衡器会把它退回原声，不会叠加。"
                    else ->
                        "点一张卡就生效。风格与系统均衡器互斥：开一个，另一个自动让位。"
                },
                fontSize = 11.5.sp,
                color = tertiary,
                lineHeight = 17.sp,
                modifier = Modifier.padding(horizontal = Insets.page + 4.dp, vertical = 6.dp),
            )
        }

        // ---- 系统均衡器：平铺在风格下面，不藏在分栏里 ----
        item { GroupLabel("系统均衡器") }
        item {
            SectionCard(
                title = "均衡器",
                subtitle = when {
                    !eq.available -> "本机拒绝了全局音效（Android 9+ 限制），用上面的风格就够"
                    eq.bands.isEmpty() -> "当前设备不支持（仅 Android）"
                    eq.eqActive -> "频段增益，单位 dB · 正在接管音频，风格已退回原声"
                    styleName != null -> "频段增益，单位 dB · 打开会退出「$styleName」"
                    else -> "频段增益，单位 dB · 和风格互斥，开它会顶上"
                },
                trailing = {
                    MiniSwitch(
                        checked = eq.eqActive,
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
                    // 频段默认收起：10 段滑杆铺满整屏会把下面的叠加项推到很远
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(Radii.sm))
                            .clickable { showBands = !showBands }
                            .padding(horizontal = 4.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = if (showBands) "收起频段" else "手动调频段（${eq.bands.size} 段）",
                            fontSize = 12.5.sp,
                            color = colors.onBackgroundVariant,
                            modifier = Modifier.weight(1f),
                        )
                        Icon(
                            imageVector = if (showBands) {
                                MiuixIcons.ExpandMore
                            } else {
                                MiuixIcons.ChevronForward
                            },
                            contentDescription = if (showBands) "收起" else "展开",
                            modifier = Modifier.size(18.dp),
                            tint = colors.onBackgroundVariant.copy(alpha = 0.7f),
                        )
                    }
                    if (showBands) {
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            eq.bands.forEach { band ->
                                BandRow(
                                    band = band,
                                    enabled = eq.eqActive,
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
                    text = "叠在音色之上，不改主音色；打开环绕时 DSP 会自动收起立体声宽度。",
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
                    text = "厂商音效跑在系统 HAL 上，App 内拿不到控制句柄，只能引导你去开。" +
                        "它和上面的 DSP 不冲突。",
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
