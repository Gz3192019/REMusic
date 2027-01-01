package com.re.music.feature.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.re.music.ui.design.AdaptiveLayout
import com.re.music.ui.design.BadgeColors
import com.re.music.ui.design.ImmersiveSubPage
import com.re.music.ui.design.Insets
import com.re.music.ui.design.LocalSubPageTopInset
import com.re.music.ui.design.rememberAdaptiveWindowSize
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Audio
import top.yukonga.miuix.kmp.icon.symbol.Filter
import top.yukonga.miuix.kmp.icon.symbol.Folder
import top.yukonga.miuix.kmp.icon.symbol.InfoFill
import top.yukonga.miuix.kmp.icon.symbol.Layers
import top.yukonga.miuix.kmp.icon.symbol.Link
import top.yukonga.miuix.kmp.icon.symbol.Music
import top.yukonga.miuix.kmp.icon.symbol.Play
import top.yukonga.miuix.kmp.icon.symbol.Refresh
import top.yukonga.miuix.kmp.icon.symbol.SystemPersonalization
import top.yukonga.miuix.kmp.icon.symbol.Tune
import top.yukonga.miuix.kmp.icon.symbol.Widget
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import top.yukonga.miuix.kmp.theme.MiuixTheme
import androidx.compose.ui.semantics.Role

/**
 * 设置主页（v1.0.147 重排）。
 *
 * 主页面只保留分组入口与少量高频开关，最多 5 组 14 行：
 * - 音乐库与下载：扫描、扫描规则、解锁加密音乐、下载与备份二级页；
 * - 播放与音效：音效广场、跳过静音、ReplayGain、歌词与悬浮二级页；
 * - 外观与个性化：个性化（已吸收玻璃实验室的模糊度 / 透明度控制）；
 * - 在线与扩展：音源中心、脚本插件、扩展能力、播放记录回传；
 * - 关于。
 *
 * 原先内联在设置页里的超级岛 / 状态栏 / 桌面歌词与逐字歌词全部迁到「歌词与悬浮」，
 * 下载目录 / 命名模板 / 备份恢复迁到「下载与备份」，主页面不再被条件展开项撑成三屏。
 */
@Composable
fun SettingsPage(
    actions: SettingsCallbacks,
    trackCount: Int,
    albumCount: Int,
    folderCount: Int,
    versionName: String,
    modifier: Modifier = Modifier,
    /** 设置页主动触发的曲库扫描正在进行；只在这时用转圈图标。 */
    rescanning: Boolean = false,
    personalizeSummary: String = "跟随系统 · 默认",
    scanRuleSummary: String = "不忽略短音频 · 未排除目录",
    allFilesLabel: String = "未授予",
    soundStyleName: String = "原声",
    reportSummary: String = "默认关闭 · 只上报在线曲目",
    /** 跳过静音开关（v1.0.57）。 */
    skipSilence: Boolean = false,
    /** ReplayGain 响度均衡开关（v1.0.58）。 */
    replayGain: Boolean = false,
) {
    val colors = MiuixTheme.colorScheme
    val listState = rememberLazyListState()
    val wideSettings = rememberAdaptiveWindowSize().widthDp >= AdaptiveLayout.MasterDetailMinWidthDp
    var selectedSection by remember { mutableIntStateOf(0) }

    val sections = listOf(
        SettingsSectionData("音乐库与下载", listOf(
            SettingsRowData(
                icon = rememberSymbolPainter(MiuixIcons.Symbol.Refresh),
                title = "重新扫描曲库",
                trailingText = "$trackCount 首 · $albumCount 专辑",
                badgeColor = BadgeColors.Blue,
                onClick = actions.onRescan,
                showChevron = false,
                busy = rescanning,
            ),
            SettingsRowData(
                icon = rememberSymbolPainter(MiuixIcons.Symbol.Filter),
                title = "扫描规则",
                badgeColor = BadgeColors.Green,
                trailingText = scanRuleSummary.substringBefore(" · "),
                onClick = actions.onOpenScanRules,
            ),
            SettingsRowData(
                icon = rememberSymbolPainter(MiuixIcons.Symbol.Folder),
                title = "解锁加密音乐",
                badgeColor = BadgeColors.Yellow,
                trailingText = allFilesLabel,
                onClick = actions.onOpenUnlock,
            ),
            SettingsRowData(
                icon = rememberSymbolPainter(MiuixIcons.Symbol.Layers),
                title = "下载与备份",
                badgeColor = BadgeColors.Orange,
                onClick = actions.onOpenDownloadBackup,
            ),
        )),
        SettingsSectionData("播放与音效", listOf(
            SettingsRowData(
                icon = rememberSymbolPainter(MiuixIcons.Symbol.Tune),
                title = "音效广场",
                badgeColor = BadgeColors.Red,
                trailingText = soundStyleName,
                onClick = actions.onOpenSoundEffects,
            ),
            SettingsRowData(
                icon = rememberSymbolPainter(MiuixIcons.Symbol.Play),
                title = "跳过静音",
                badgeColor = BadgeColors.Green,
                switchState = skipSilence,
                showChevron = false,
                onClick = actions.onToggleSkipSilence,
            ),
            SettingsRowData(
                icon = rememberSymbolPainter(MiuixIcons.Symbol.Audio),
                title = "ReplayGain 响度均衡",
                badgeColor = BadgeColors.Purple,
                switchState = replayGain,
                showChevron = false,
                onClick = actions.onToggleReplayGain,
            ),
            SettingsRowData(
                icon = rememberSymbolPainter(MiuixIcons.Symbol.Music),
                title = "歌词与悬浮",
                badgeColor = BadgeColors.Cyan,
                onClick = actions.onOpenLyrics,
            ),
        )),
        SettingsSectionData("外观与个性化", listOf(
            SettingsRowData(
                icon = rememberSymbolPainter(MiuixIcons.Symbol.SystemPersonalization),
                title = "个性化",
                badgeColor = BadgeColors.Pink,
                trailingText = personalizeSummary,
                onClick = actions.onOpenPersonalize,
            ),
        )),
        SettingsSectionData("在线与扩展", listOf(
            SettingsRowData(
                icon = rememberSymbolPainter(MiuixIcons.Symbol.Link),
                title = "音源中心",
                badgeColor = BadgeColors.Blue,
                onClick = actions.onOpenSources,
            ),
            SettingsRowData(
                icon = rememberSymbolPainter(MiuixIcons.Symbol.Widget),
                title = "脚本插件",
                badgeColor = BadgeColors.Orange,
                onClick = actions.onOpenPlugins,
            ),
            SettingsRowData(
                icon = rememberSymbolPainter(MiuixIcons.Symbol.SystemPersonalization),
                title = "扩展能力",
                badgeColor = BadgeColors.Purple,
                onClick = actions.onOpenExtensions,
            ),
            SettingsRowData(
                icon = rememberSymbolPainter(MiuixIcons.Symbol.Refresh),
                title = "播放记录回传",
                badgeColor = BadgeColors.Green,
                trailingText = if (reportSummary.startsWith("默认关闭")) "关" else "开",
                onClick = actions.onOpenReport,
            ),
        )),
        SettingsSectionData("关于", listOf(
            SettingsRowData(
                icon = rememberSymbolPainter(MiuixIcons.Symbol.InfoFill),
                title = "关于 REmusic",
                badgeColor = BadgeColors.Gray,
                trailingText = versionName,
                onClick = actions.onOpenAbout,
            ),
        )),
    )

    ImmersiveSubPage(
        title = "设置",
        onBack = actions.onBack,
        modifier = modifier,
    ) {
        if (wideSettings) {
            // 平板双栏：左侧分组列表，右侧只展示当前分组的设置卡片
            val safeSelected = selectedSection.coerceIn(sections.indices)
            Row(
                Modifier
                    .fillMaxSize()
                    .padding(top = LocalSubPageTopInset.current + 4.dp),
            ) {
                LazyColumn(
                    modifier = Modifier
                        .width(196.dp)
                        .fillMaxHeight(),
                    contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 4.dp, bottom = 4.dp + WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    sections.forEachIndexed { index, section ->
                        item(key = section.title) {
                            SectionNavItem(
                                title = section.title,
                                selected = safeSelected == index,
                                onClick = { selectedSection = index },
                            )
                        }
                    }
                }
                Box(
                    Modifier
                        .padding(vertical = 10.dp)
                        .width(1.dp)
                        .fillMaxHeight()
                        .background(colors.onBackground.copy(alpha = 0.06f)),
                )
                LazyColumn(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                    contentPadding = PaddingValues(
                        start = 4.dp,
                        end = 8.dp,
                        top = 4.dp,
                        bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + 16.dp,
                    ),
                ) {
                    item(key = sections[safeSelected].title) {
                        SettingsGroupCard(sections[safeSelected])
                        Spacer(Modifier.height(Insets.cardGap))
                    }
                    item { Spacer(Modifier.height(24.dp)) }
                }
            }
        } else {
            LazyColumn(
                state = listState,
                contentPadding = PaddingValues(
                    start = 0.dp,
                    end = 0.dp,
                    top = LocalSubPageTopInset.current + 4.dp,
                    bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + 16.dp,
                ),
                modifier = Modifier.fillMaxSize(),
            ) {
                items(sections, key = { it.title }) { section ->
                    SettingsGroupCard(section)
                    Spacer(Modifier.height(Insets.cardGap))
                }
                item { Spacer(Modifier.height(24.dp)) }
            }
        }
    }
}

/**
 * 设置页回调集合：只封装纯函数回调、不封装易变业务状态。
 * 调用方每次组合自然创建新实例（与原先逐个传 lambda 参数语义一致），避免 remember 固定闭包导致的旧闭包（stale closure）。
 */
class SettingsCallbacks(
    val onBack: () -> Unit,
    val onRescan: () -> Unit,
    val onOpenUnlock: () -> Unit,
    val onOpenPlugins: () -> Unit = {},
    val onOpenExtensions: () -> Unit = {},
    val onOpenSources: () -> Unit = {},
    val onOpenAbout: () -> Unit = {},
    val onOpenPersonalize: () -> Unit = {},
    val onOpenScanRules: () -> Unit = {},
    val onOpenSoundEffects: () -> Unit = {},
    val onOpenReport: () -> Unit = {},
    val onOpenLyrics: () -> Unit = {},
    val onOpenDownloadBackup: () -> Unit = {},
    val onToggleSkipSilence: () -> Unit = {},
    val onToggleReplayGain: () -> Unit = {},
    /** 备份恢复写回数据后通知 AppShell 刷新开关与曲库叠加（v1.0.119）；保留兼容现有调用方。 */
    val onAfterDataRestored: () -> Unit = {},
)

/** 设置双栏左侧的分组入口。 */
@Composable
private fun SectionNavItem(
    title: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    Box(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(if (selected) colors.primary.copy(alpha = 0.12f) else Color.Transparent)
            .clickable(onClick = onClick, role = Role.Button)
            .padding(horizontal = 14.dp, vertical = 12.dp),
    ) {
        Text(
            text = title,
            fontSize = 14.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            color = if (selected) colors.primary else colors.onBackground,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}