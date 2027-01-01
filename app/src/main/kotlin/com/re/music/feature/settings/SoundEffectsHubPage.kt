package com.re.music.feature.settings

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.re.music.play.PlaybackController
import com.re.music.play.PresetEq
import com.re.music.play.dsp.GraphicEqPreset
import com.re.music.play.dsp.SoundProfile
import com.re.music.play.dsp.SoundStyles
import com.re.music.play.dsp.matchGraphicEqPreset
import com.re.music.ui.design.ImmersiveSubPage
import com.re.music.ui.design.LocalSubPageTopInset
import com.re.music.ui.design.mirrorIfRtl
import java.util.Locale
import kotlin.math.abs
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Audio
import top.yukonga.miuix.kmp.icon.symbol.ChevronForward
import top.yukonga.miuix.kmp.icon.symbol.Layers
import top.yukonga.miuix.kmp.icon.symbol.Music
import top.yukonga.miuix.kmp.icon.symbol.Timer
import top.yukonga.miuix.kmp.icon.symbol.Tune
import top.yukonga.miuix.kmp.symbol.VariableSymbol
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import top.yukonga.miuix.kmp.theme.MiuixTheme
import androidx.compose.ui.semantics.Role

/** 5 个音效模块各自的 Symbol 图标（抽屉紧凑列表与设置整页大气宫格共用同一语义映射）。 */
private fun soundModuleIcon(section: String): VariableSymbol = when (section) {
    SoundSections.STYLE -> MiuixIcons.Symbol.Music
    SoundSections.EQ -> MiuixIcons.Symbol.Tune
    SoundSections.SYSTEM_EQ -> MiuixIcons.Symbol.Audio
    SoundSections.SPACE -> MiuixIcons.Symbol.Layers
    else -> MiuixIcons.Symbol.Timer
}

/** 入口层 5 个模块的状态摘要与点亮标记（两处入口共用，保证信息一致）。 */
private class SoundModuleSummaries(
    val style: String,
    val styleActive: Boolean,
    val eq: String,
    val eqActive: Boolean,
    val systemEq: String,
    val systemEqActive: Boolean,
    val space: String,
    val spaceActive: Boolean,
    val playback: String,
    val playbackActive: Boolean,
    val heroTitle: String,
    val heroActive: Boolean,
) {
    fun summaryOf(section: String): String = when (section) {
        SoundSections.STYLE -> style
        SoundSections.EQ -> eq
        SoundSections.SYSTEM_EQ -> systemEq
        SoundSections.SPACE -> space
        else -> playback
    }

    fun activeOf(section: String): Boolean = when (section) {
        SoundSections.STYLE -> styleActive
        SoundSections.EQ -> eqActive
        SoundSections.SYSTEM_EQ -> systemEqActive
        SoundSections.SPACE -> spaceActive
        else -> playbackActive
    }
}

@Composable
private fun rememberSoundModuleSummaries(
    eq: PresetEq,
    player: PlaybackController,
    currentStyleId: String,
): SoundModuleSummaries {
    val dspEnabled = SoundProfile.enabled
    val gains = SoundProfile.gains.toList()
    val dspStyle = SoundStyles.byId(currentStyleId)
    val sysOn = eq.eqActive && eq.available
    val spaceOn = eq.spatialEnabled || eq.loudnessMb > 0

    val styleSummary = when {
        currentStyleId == SoundProfile.CUSTOM_ID && dspEnabled -> "自定义音色"
        dspEnabled && dspStyle != null -> dspStyle.name
        else -> "原声直出"
    }
    val graphicPreset = matchGraphicEqPreset(gains)
    val eqSummary = if (dspEnabled) {
        val presetText = if (graphicPreset == GraphicEqPreset.CUSTOM) "自定义" else graphicPreset.label
        "已开启 · $presetText"
    } else {
        "已关闭"
    }
    val systemEqSummary = when {
        sysOn && eq.bands.isNotEmpty() -> "已开启 · ${eq.bands.size} 段频段"
        sysOn -> "已开启"
        eq.probed && !eq.available -> "本机未开放接口"
        else -> "未开启"
    }
    val spaceSummary = buildList {
        if (eq.spatialEnabled) add("环绕 ${eq.virtualizerStrength / 10}%")
        if (eq.loudnessMb > 0) add("响度 +${String.format(Locale.US, "%.1f", eq.loudnessMb / 100f)}dB")
    }.joinToString(" · ").ifEmpty { "未开启" }
    val playbackSummary = when {
        player.crossfadeEnabled -> "交叉淡入 ${player.crossfadeDurationMs / 1000} 秒"
        player.fadeEnabled -> "淡入淡出 ${String.format(Locale.US, "%.1f", player.fadeDurationMs / 1000f)} 秒"
        abs(player.pitch - 1f) >= 0.005f -> "音调 ${String.format(Locale.US, "%.2fx", player.pitch)}"
        else -> "默认切歌与标准输出"
    }
    val heroTitle = when {
        currentStyleId == SoundProfile.CUSTOM_ID && dspEnabled -> "自定义音色"
        dspEnabled && dspStyle != null -> dspStyle.name
        sysOn -> "系统音效"
        else -> "原声直出"
    }
    return SoundModuleSummaries(
        style = styleSummary,
        styleActive = dspEnabled,
        eq = eqSummary,
        eqActive = dspEnabled,
        systemEq = systemEqSummary,
        systemEqActive = sysOn,
        space = spaceSummary,
        spaceActive = spaceOn,
        playback = playbackSummary,
        playbackActive = player.crossfadeEnabled || player.fadeEnabled || abs(player.pitch - 1f) >= 0.005f,
        heroTitle = heroTitle,
        heroActive = dspEnabled || sysOn || spaceOn,
    )
}

/**
 * 播放页「播放与音效」抽屉内的紧凑模块入口（Melox AudioSettingsSheet 对齐版）。
 *
 * 只保留 5 行高密度模块行 + 链路总览小卡，适合半屏抽屉快速跳转；
 * 设置页整页入口走独立的 [SoundEffectsHubPage] 大气宫格版式，两者刻意区分。
 */
@Composable
fun SoundEffectsHub(
    eq: PresetEq,
    player: PlaybackController,
    currentStyleId: String,
    onOpenModule: (String) -> Unit,
    onBypassAll: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val s = rememberSoundModuleSummaries(eq, player, currentStyleId)
    Column(modifier = modifier.fillMaxWidth()) {
        OverviewCard(
            dspOn = SoundProfile.enabled,
            styleName = s.style,
            sysOn = eq.eqActive && eq.available,
            spaceOn = eq.spatialEnabled || eq.loudnessMb > 0,
            onBypassAll = onBypassAll,
        )
        SoundCardFrame {
            Column(Modifier.fillMaxWidth()) {
                SoundSections.all.forEachIndexed { index, section ->
                    if (index > 0) ModuleDivider()
                    ModuleEntryRow(
                        icon = soundModuleIcon(section),
                        title = SoundSections.titleOf(section),
                        summary = s.summaryOf(section),
                        active = s.activeOf(section),
                        onClick = { onOpenModule(section) },
                    )
                }
            }
        }
    }
}

/**
 * 「设置 → 音效」整页入口（v1.0.135 独立大气版式）。
 *
 * - 顶部：主题色柔和渐变 Hero 卡 —— 当前听感大标题、状态胶囊、「恢复原声」直触按钮与 3 项核心链路状态；
 * - 下方：前 4 个模块采用 2×2 大图标宫格大卡（窄屏/大字体经 [adaptiveGridColumns] 自动降为单列），
 *   第 5 个模块「切歌与输出」采用通栏横幅大卡收尾；点卡进入对应 `SoundDetail` 三级详情页。
 */
@Composable
fun SoundEffectsHubPage(
    eq: PresetEq,
    player: PlaybackController,
    currentStyleId: String,
    onOpenModule: (String) -> Unit,
    onBypassAll: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MiuixTheme.colorScheme
    val navBottomInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val sidePad = soundSidePad()
    val fontScale = LocalConfiguration.current.fontScale
    val s = rememberSoundModuleSummaries(eq, player, currentStyleId)

    ImmersiveSubPage(title = "音效", onBack = onBack, modifier = modifier) {
        // 顶部留白必须在 ImmersiveSubPage 的 content 内读取：外层读到的是默认值 0.dp，会顶进状态栏与顶栏
        val subPageTop = LocalSubPageTopInset.current
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val availableWidthDp = (maxWidth - sidePad * 2).value.coerceAtLeast(0f)
            val columns = adaptiveGridColumns(
                availableWidthDp = availableWidthDp,
                preferredColumns = 2,
                minCellWidthDp = 136f,
                spacingDp = 12f,
                fontScale = fontScale,
            )
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(top = subPageTop, bottom = navBottomInset + 28.dp),
            ) {
                SoundHeroCard(
                    title = s.heroTitle,
                    active = s.heroActive,
                    presetOn = SoundProfile.enabled,
                    systemOn = eq.eqActive && eq.available,
                    spaceOn = eq.spatialEnabled || eq.loudnessMb > 0,
                    onBypassAll = onBypassAll,
                    modifier = Modifier.padding(horizontal = sidePad, vertical = 8.dp),
                )
                Spacer(Modifier.height(16.dp))

                val gridSections = SoundSections.all.take(4)
                gridSections.chunked(columns).forEach { rowSections ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = sidePad),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        rowSections.forEach { section ->
                            ModuleTileCard(
                                section = section,
                                summary = s.summaryOf(section),
                                active = s.activeOf(section),
                                onClick = { onOpenModule(section) },
                                modifier = Modifier.weight(1f),
                            )
                        }
                        // 大字体导致奇数尾行只剩 1 张卡时占位保持左对齐不拉伸失衡（columns>=1 恒有卡片）
                        repeat(columns - rowSections.size) {
                            Spacer(Modifier.weight(1f))
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                }

                val wideSection = SoundSections.PLAYBACK
                ModuleBannerCard(
                    section = wideSection,
                    summary = s.summaryOf(wideSection),
                    active = s.activeOf(wideSection),
                    onClick = { onOpenModule(wideSection) },
                    modifier = Modifier.padding(horizontal = sidePad),
                )
            }
        }
    }
}

/** 整页专用 Hero：柔和主题色渐变光晕 + 大标题 + 一键恢复原声 + 3 列链路状态。 */
@Composable
private fun SoundHeroCard(
    title: String,
    active: Boolean,
    presetOn: Boolean,
    systemOn: Boolean,
    spaceOn: Boolean,
    onBypassAll: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MiuixTheme.colorScheme
    val heroBrush = remember(colors.primary, colors.surface) {
        Brush.linearGradient(
            colors = listOf(
                colors.primary.copy(alpha = 0.16f),
                colors.primary.copy(alpha = 0.06f),
                colors.surface,
            ),
        )
    }
    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(heroBrush),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 22.dp, vertical = 24.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(colors.primary.copy(alpha = 0.12f))
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                ) {
                    Text(
                        text = if (active) "音效链路已开启" else "纯净原声直出",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        color = colors.primary,
                    )
                }
                AnimatedVisibility(
                    visible = active,
                    enter = fadeIn(tween(200)),
                    exit = fadeOut(tween(160)),
                ) {
                    Box(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(colors.primary)
                            .clickable(onClick = onBypassAll, role = Role.Button)
                            .padding(horizontal = 14.dp, vertical = 7.dp),
                    ) {
                        Text(
                            text = "恢复原声",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            color = colors.onPrimary,
                        )
                    }
                }
            }
            Spacer(Modifier.height(22.dp))
            Text(
                text = title,
                fontSize = 24.sp,
                fontWeight = FontWeight.SemiBold,
                color = colors.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = if (active) "各音效模块独立调校，点下方模块进入详情设置" else "所有模块相互独立，按需开启对应模块即可",
                fontSize = 13.sp,
                color = colors.onBackgroundVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(24.dp))
            Row(modifier = Modifier.fillMaxWidth()) {
                HeroStatItem(
                    label = "音效风格",
                    on = presetOn,
                    modifier = Modifier.weight(1f),
                )
                HeroStatItem(
                    label = "系统音效",
                    on = systemOn,
                    modifier = Modifier.weight(1f),
                )
                HeroStatItem(
                    label = "空间增强",
                    on = spaceOn,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun HeroStatItem(label: String, on: Boolean, modifier: Modifier = Modifier) {
    val colors = MiuixTheme.colorScheme
    val valueColor by animateColorAsState(
        targetValue = if (on) colors.primary else colors.onBackgroundVariant,
        animationSpec = tween(220),
        label = "heroStatColor",
    )
    Column(modifier = modifier) {
        Text(
            text = label,
            fontSize = 11.5.sp,
            color = colors.onBackgroundVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(5.dp))
        Text(
            text = if (on) "已开启" else "关闭",
            fontSize = 14.sp,
            fontWeight = FontWeight.Medium,
            color = valueColor,
            maxLines = 1,
        )
    }
}

/** 整页宫格大卡：大图标底座 + 右上箭头 + 模块名 + 2 行实时状态 + 功能说明小字。 */
@Composable
private fun ModuleTileCard(
    section: String,
    summary: String,
    active: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MiuixTheme.colorScheme
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.965f else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow),
        label = "moduleTileScale",
    )
    val summaryColor by animateColorAsState(
        targetValue = if (active) colors.primary else colors.onBackgroundVariant,
        animationSpec = tween(200),
        label = "moduleTileSummaryColor",
    )
    Box(
        modifier = modifier
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .clip(RoundedCornerShape(20.dp))
            .background(colors.surface)
            .clickable(interactionSource = interactionSource, onClick = onClick, role = Role.Button),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 20.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(46.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(colors.primary.copy(alpha = if (active) 0.14f else 0.09f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        painter = rememberSymbolPainter(soundModuleIcon(section)),
                        contentDescription = null,
                        tint = colors.primary,
                        modifier = Modifier.size(25.dp),
                    )
                }
                Icon(
                    painter = rememberSymbolPainter(MiuixIcons.Symbol.ChevronForward),
                    contentDescription = null,
                    tint = colors.onBackgroundVariant.copy(alpha = 0.6f),
                    modifier = Modifier.size(16.dp).mirrorIfRtl(),
                )
            }
            Spacer(Modifier.height(18.dp))
            Text(
                text = SoundSections.titleOf(section),
                fontSize = 16.sp,
                fontWeight = FontWeight.Medium,
                color = colors.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = summary,
                fontSize = 12.sp,
                lineHeight = 16.sp,
                color = summaryColor,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.heightIn(min = 32.dp),
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = soundModuleNote(section),
                fontSize = 11.sp,
                color = colors.onBackgroundVariant.copy(alpha = 0.78f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** 整页底部通栏横幅大卡（第 5 个模块收尾，横向舒展不与上方宫格重复节奏）。 */
@Composable
private fun ModuleBannerCard(
    section: String,
    summary: String,
    active: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MiuixTheme.colorScheme
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.975f else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow),
        label = "moduleBannerScale",
    )
    Row(
        modifier = modifier
            .fillMaxWidth()
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .clip(RoundedCornerShape(20.dp))
            .background(colors.surface)
            .clickable(interactionSource = interactionSource, onClick = onClick, role = Role.Button)
            .padding(horizontal = 18.dp, vertical = 20.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(46.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(colors.primary.copy(alpha = if (active) 0.14f else 0.09f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painter = rememberSymbolPainter(soundModuleIcon(section)),
                contentDescription = null,
                tint = colors.primary,
                modifier = Modifier.size(25.dp),
            )
        }
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = SoundSections.titleOf(section),
                fontSize = 16.sp,
                fontWeight = FontWeight.Medium,
                color = colors.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(5.dp))
            Text(
                text = summary,
                fontSize = 12.5.sp,
                color = if (active) colors.primary else colors.onBackgroundVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(3.dp))
            Text(
                text = soundModuleNote(section),
                fontSize = 11.sp,
                color = colors.onBackgroundVariant.copy(alpha = 0.78f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.width(12.dp))
        Icon(
            painter = rememberSymbolPainter(MiuixIcons.Symbol.ChevronForward),
            contentDescription = null,
            tint = colors.onBackgroundVariant,
            modifier = Modifier.size(18.dp).mirrorIfRtl(),
        )
    }
}

/** 抽屉紧凑列表行（仅供抽屉版 [SoundEffectsHub] 使用）。 */
@Composable
private fun ModuleEntryRow(
    icon: VariableSymbol,
    title: String,
    summary: String,
    active: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MiuixTheme.colorScheme
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.98f else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow),
        label = "moduleRowScale",
    )
    Row(
        modifier = modifier
            .fillMaxWidth()
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .clip(RoundedCornerShape(12.dp))
            .clickable(interactionSource = interactionSource, onClick = onClick, role = Role.Button)
            .padding(horizontal = 4.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(colors.primary.copy(alpha = 0.1f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painter = rememberSymbolPainter(icon),
                contentDescription = null,
                tint = colors.primary,
                modifier = Modifier.size(20.dp),
            )
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = title,
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
                color = colors.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(3.dp))
            Text(
                text = summary,
                fontSize = 12.sp,
                color = if (active) colors.primary else colors.onBackgroundVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.width(8.dp))
        Icon(
            painter = rememberSymbolPainter(MiuixIcons.Symbol.ChevronForward),
            contentDescription = null,
            tint = colors.onBackgroundVariant,
            modifier = Modifier.size(18.dp).mirrorIfRtl(),
        )
    }
}

@Composable
private fun ModuleDivider() {
    val colors = MiuixTheme.colorScheme
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 50.dp, end = 4.dp)
            .height(1.dp)
            .background(colors.dividerLine),
    )
}
