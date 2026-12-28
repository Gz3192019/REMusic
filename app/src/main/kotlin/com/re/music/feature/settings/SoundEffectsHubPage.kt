package com.re.music.feature.settings

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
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
import java.util.Locale
import kotlin.math.abs
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Audio
import top.yukonga.miuix.kmp.icon.symbol.ChevronForward
import top.yukonga.miuix.kmp.icon.symbol.Layers
import top.yukonga.miuix.kmp.icon.symbol.Music1
import top.yukonga.miuix.kmp.icon.symbol.Timer
import top.yukonga.miuix.kmp.icon.symbol.Tune
import top.yukonga.miuix.kmp.symbol.VariableSymbol
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * Melox 式音效模块入口层（v1.0.134）：抽屉与「设置 → 音效」整页共用同一份模块列表。
 *
 * 只展示 5 个模块行（图标 + 模块名 + 当前状态摘要 + 右箭头）与顶部链路总览卡，
 * 不在入口层放任何滑杆、网格或开关，点击行进入对应独立详情页，从结构上避免误触。
 */
@Composable
fun SoundEffectsHub(
    eq: PresetEq,
    player: PlaybackController,
    currentStyleId: String,
    onOpenModule: (String) -> Unit,
    onBypassAll: () -> Unit,
    modifier: Modifier = Modifier,
    embedded: Boolean = false,
) {
    val colors = MiuixTheme.colorScheme
    val navBottomInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val subPageTop = LocalSubPageTopInset.current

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

    val contentModifier = if (embedded) {
        modifier.fillMaxWidth()
    } else {
        modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(top = subPageTop, bottom = navBottomInset + 24.dp)
    }

    Column(modifier = contentModifier) {
        OverviewCard(
            dspOn = dspEnabled,
            styleName = when {
                currentStyleId == SoundProfile.CUSTOM_ID -> "自定义音色"
                dspStyle != null -> dspStyle.name
                else -> "App DSP"
            },
            sysOn = sysOn,
            spaceOn = spaceOn,
            onBypassAll = onBypassAll,
        )
        SoundCardFrame {
            Column(Modifier.fillMaxWidth()) {
                ModuleEntryRow(
                    icon = MiuixIcons.Symbol.Music1,
                    title = SoundSections.titleOf(SoundSections.STYLE),
                    summary = styleSummary,
                    active = dspEnabled,
                    onClick = { onOpenModule(SoundSections.STYLE) },
                )
                ModuleDivider()
                ModuleEntryRow(
                    icon = MiuixIcons.Symbol.Tune,
                    title = SoundSections.titleOf(SoundSections.EQ),
                    summary = eqSummary,
                    active = dspEnabled,
                    onClick = { onOpenModule(SoundSections.EQ) },
                )
                ModuleDivider()
                ModuleEntryRow(
                    icon = MiuixIcons.Symbol.Audio,
                    title = SoundSections.titleOf(SoundSections.SYSTEM_EQ),
                    summary = systemEqSummary,
                    active = sysOn,
                    onClick = { onOpenModule(SoundSections.SYSTEM_EQ) },
                )
                ModuleDivider()
                ModuleEntryRow(
                    icon = MiuixIcons.Symbol.Layers,
                    title = SoundSections.titleOf(SoundSections.SPACE),
                    summary = spaceSummary,
                    active = spaceOn,
                    onClick = { onOpenModule(SoundSections.SPACE) },
                )
                ModuleDivider()
                ModuleEntryRow(
                    icon = MiuixIcons.Symbol.Timer,
                    title = SoundSections.titleOf(SoundSections.PLAYBACK),
                    summary = playbackSummary,
                    active = player.crossfadeEnabled || player.fadeEnabled || abs(player.pitch - 1f) >= 0.005f,
                    onClick = { onOpenModule(SoundSections.PLAYBACK) },
                )
            }
        }
    }
}

/** 「设置 → 音效」整页入口：与抽屉共用 [SoundEffectsHub]，点模块压栈进入 [com.re.music.ui.PushRoute.SoundDetail]。 */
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
    ImmersiveSubPage(title = "音效", onBack = onBack, modifier = modifier) {
        Box(Modifier.fillMaxSize()) {
            SoundEffectsHub(
                eq = eq,
                player = player,
                currentStyleId = currentStyleId,
                onOpenModule = onOpenModule,
                onBypassAll = onBypassAll,
                embedded = false,
            )
        }
    }
}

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
            .clickable(interactionSource = interactionSource, onClick = onClick)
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
            modifier = Modifier.size(18.dp),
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

