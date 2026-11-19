package com.re.music.feature.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.re.music.ui.design.Insets
import com.re.music.ui.design.Radii
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.ChevronBackward
import top.yukonga.miuix.kmp.icon.extended.Download
import top.yukonga.miuix.kmp.icon.extended.ExpandMore
import top.yukonga.miuix.kmp.icon.extended.Favorites
import top.yukonga.miuix.kmp.icon.extended.FavoritesFill
import top.yukonga.miuix.kmp.icon.extended.Folder
import top.yukonga.miuix.kmp.icon.extended.Info
import top.yukonga.miuix.kmp.icon.extended.Music
import top.yukonga.miuix.kmp.icon.extended.NotesFill
import top.yukonga.miuix.kmp.icon.extended.Play
import top.yukonga.miuix.kmp.icon.extended.Playlist
import top.yukonga.miuix.kmp.icon.extended.Search
import top.yukonga.miuix.kmp.icon.extended.Settings
import top.yukonga.miuix.kmp.icon.extended.Timer
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 设置页：照老版 `settings_page.dart` 的 _Section / _Row 形态重做——
 * 每组一个小标题 + 一张 16 圆角卡，组内行用缩进 52dp 的分割线隔开，
 * 每行左侧 20dp 图标、标题 + 两行副标题、右侧箭头或状态文字。
 * 只摆 Compose 版真实存在的入口，没实现的能力如实标注，不装样子。
 */

/** 一组设置：标题 + 若干行。 */
private data class Section(val title: String, val rows: List<Entry>)

/** 一行设置：左侧图标、标题、副标题、右侧尾缀、点击动作。 */
private data class Entry(
    val icon: ImageVector,
    val title: String,
    val subtitle: String? = null,
    /** 右侧纯文字尾缀（如当前倍速、版本号），与右箭头互斥。 */
    val trailingText: String? = null,
    /** 可点行显示右箭头；只读行不显示。 */
    val onClick: (() -> Unit)? = null,
)

@Composable
fun SettingsPage(
    listState: LazyListState,
    contentPadding: PaddingValues,
    trackCount: Int,
    albumCount: Int,
    folderCount: Int,
    versionName: String,
    eqEnabled: Boolean,
    loudnessMb: Int,
    virtualizerOn: Boolean,
    onRescan: () -> Unit,
    onToggleEq: () -> Unit,
    onCycleLoudness: () -> Unit,
    onToggleVirtualizer: () -> Unit,
    onOpenUnlock: () -> Unit,
    onOpenAccounts: () -> Unit,
    onOpenPlugins: () -> Unit = {},
    onOpenPlaylists: () -> Unit = {},
    onOpenDownloads: () -> Unit = {},
    onOpenCharts: () -> Unit = {},
    onOpenDiscover: () -> Unit = {},
    onOpenSources: () -> Unit = {},
    speedLabel: String = "1.0×",
    onCycleSpeed: () -> Unit = {},
    sleepLabel: String = "关闭",
    onCycleSleep: () -> Unit = {},
    personalizeSummary: String = "跟随系统 · 默认",
    onOpenPersonalize: () -> Unit = {},
    onPickImage: () -> Unit = {},
    onPickWallpaper: () -> Unit = {},
) {
    val colors = MiuixTheme.colorScheme

    val sections = listOf(
        Section("曲库", listOf(
            Entry(
                icon = MiuixIcons.Music,
                title = "重新扫描曲库",
                subtitle = "当前 $trackCount 首 · $albumCount 张专辑 · $folderCount 个目录，增量扫描跳过未变文件",
                onClick = onRescan,
            ),
            Entry(
                icon = MiuixIcons.Folder,
                title = "解锁加密音乐",
                subtitle = "NCM / KGM / XM / MFLAC 等，本地解密进私有目录后并入曲库",
                onClick = onOpenUnlock,
            ),
        )),
        Section("播放", listOf(
            Entry(
                icon = MiuixIcons.Settings,
                title = "音效（全局均衡器）",
                subtitle = if (eqEnabled) "已开启：点此关闭系统均衡器" else "未开启，点此启用系统均衡器",
                trailingText = if (eqEnabled) "开" else "关",
                onClick = onToggleEq,
            ),
            Entry(
                icon = MiuixIcons.NotesFill,
                title = "响度增强",
                subtitle = "点一下切一档：关闭 / +3 / +6 / +9 dB",
                trailingText = if (loudnessMb == 0) "关" else "+${loudnessMb / 100} dB",
                onClick = onCycleLoudness,
            ),
            Entry(
                icon = MiuixIcons.FavoritesFill,
                title = "环绕声",
                subtitle = "Virtualizer 中等强度，部分机型无效",
                trailingText = if (virtualizerOn) "开" else "关",
                onClick = onToggleVirtualizer,
            ),
            Entry(
                icon = MiuixIcons.Play,
                title = "播放倍速",
                subtitle = "点一下切一档：0.75× / 1.0× / 1.25× / 1.5× / 2.0×",
                trailingText = speedLabel,
                onClick = onCycleSpeed,
            ),
            Entry(
                icon = MiuixIcons.Timer,
                title = "睡眠定时",
                subtitle = "点一下切一档：关闭 / 15 / 30 / 60 分钟，到点自动暂停",
                trailingText = sleepLabel,
                onClick = onCycleSleep,
            ),
        )),
        Section("网络音乐", listOf(
            Entry(
                icon = MiuixIcons.Favorites,
                title = "账号登录",
                subtitle = "网易云 / QQ 音乐 / 酷我：登录后付费曲目才拿得到播放地址",
                onClick = onOpenAccounts,
            ),
            Entry(
                icon = MiuixIcons.Playlist,
                title = "网络歌单",
                subtitle = "网易云账号的「我的歌单」，需先在账号登录里登过",
                onClick = onOpenPlaylists,
            ),
            Entry(
                icon = MiuixIcons.Search,
                title = "发现 / 歌单导入",
                subtitle = "每日推荐 + 三平台推荐歌单；粘链接或 ID 导入（酷我需要登录）",
                onClick = onOpenDiscover,
            ),
            Entry(
                icon = MiuixIcons.ExpandMore,
                title = "排行榜",
                subtitle = "网易云公开榜单（飙升 / 新歌 / 热歌 / 原创等），点开即看曲目",
                onClick = onOpenCharts,
            ),
            Entry(
                icon = MiuixIcons.Download,
                title = "下载",
                subtitle = "在线歌曲下载队列，文件存到 Music/Remusic",
                onClick = onOpenDownloads,
            ),
            Entry(
                icon = MiuixIcons.Settings,
                title = "源中心（洛雪源）",
                subtitle = "检测社区分享的洛雪音源、一键安装；五源取不到直链时兜底",
                onClick = onOpenSources,
            ),
        )),
        Section("扩展", listOf(
            Entry(
                icon = MiuixIcons.Settings,
                title = "脚本插件",
                subtitle = "导入 LX 式 JS 脚本，自定义音源；脚本只在 QuickJS 沙箱里跑",
                onClick = onOpenPlugins,
            ),
        )),
        Section("状态", listOf(
            Entry(
                icon = MiuixIcons.Play,
                title = "后台播放",
                subtitle = "已启用：通知栏 / 锁屏控制，耳机键可切歌",
            ),
            Entry(
                icon = MiuixIcons.Timer,
                title = "断点续播",
                subtitle = "已启用：记录上次曲目与进度，下次自动摆回原位",
            ),
            Entry(
                icon = MiuixIcons.NotesFill,
                title = "歌词",
                subtitle = "读取同名 .lrc，有就显示并跟着进度滚",
            ),
        )),
        Section("个性化", listOf(
            Entry(
                icon = MiuixIcons.Settings,
                title = "主题调色台",
                subtitle = "自选任意颜色、拖动染色强度、切换明暗与取色来源，实时预览",
                trailingText = personalizeSummary,
                onClick = onOpenPersonalize,
            ),
            Entry(
                icon = MiuixIcons.Playlist,
                title = "从图片取色",
                subtitle = "选一张图，用主色染主题（自动切到「图片」来源）",
                onClick = onPickImage,
            ),
            Entry(
                icon = MiuixIcons.Play,
                title = "用系统壁纸取色",
                subtitle = "读当前壁纸主色（Android 8.1+，自动切到「壁纸」来源）",
                onClick = onPickWallpaper,
            ),
        )),
        Section("关于", listOf(
            Entry(
                icon = MiuixIcons.Info,
                title = "版本",
                subtitle = "Kotlin + Compose + Miuix 同栈重构版",
                trailingText = versionName,
            ),
            Entry(
                icon = MiuixIcons.Settings,
                title = "扫描规则",
                subtitle = "忽略短音频 / 排除目录 —— 待做",
            ),
        )),
    )

    LazyColumn(
        state = listState,
        contentPadding = contentPadding,
        modifier = Modifier.fillMaxSize(),
    ) {
        items(sections) { section ->
            SectionCard(section)
            Spacer(Modifier.height(14.dp))
        }
        item { Spacer(Modifier.height(24.dp)) }
    }
}

/** 老版 _Section：小标题 + 16 圆角卡，组内行之间缩进 52dp 的 hairline。 */
@Composable
private fun SectionCard(section: Section) {
    val colors = MiuixTheme.colorScheme
    val tertiary = colors.onBackgroundVariant.copy(alpha = 0.68f)
    Column(Modifier.fillMaxWidth()) {
        Text(
            text = section.title,
            fontSize = 11.5.sp,
            fontWeight = FontWeight.Medium,
            color = tertiary,
            modifier = Modifier.padding(start = Insets.page + 4.dp, bottom = 8.dp),
        )
        Column(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = Insets.page)
                .clip(RoundedCornerShape(Radii.md))
                .background(colors.surface),
        ) {
            section.rows.forEachIndexed { index, entry ->
                if (index > 0) {
                    Spacer(
                        Modifier
                            .padding(start = 52.dp)
                            .height(1.dp)
                            .fillMaxWidth()
                            .background(colors.dividerLine),
                    )
                }
                SettingRow(entry)
            }
        }
    }
}

/** 老版 _Row：左 20dp 图标 + 14dp 间距 + 标题/两行副标题 + 右侧文字或箭头。 */
@Composable
private fun SettingRow(entry: Entry) {
    val colors = MiuixTheme.colorScheme
    val tertiary = colors.onBackgroundVariant.copy(alpha = 0.68f)
    Row(
        Modifier
            .fillMaxWidth()
            .then(
                if (entry.onClick != null) Modifier.clickable { entry.onClick() } else Modifier
            )
            .padding(start = 14.dp, top = 12.dp, end = 12.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = entry.icon,
            contentDescription = null,
            modifier = Modifier.size(20.dp),
            tint = colors.onBackgroundVariant,
        )
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = entry.title,
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
                color = if (entry.onClick != null) colors.onBackground else tertiary,
            )
            if (entry.subtitle != null) {
                Spacer(Modifier.height(3.dp))
                Text(
                    text = entry.subtitle,
                    fontSize = 11.5.sp,
                    color = tertiary,
                    maxLines = 2,
                )
            }
        }
        if (entry.trailingText != null) {
            Spacer(Modifier.width(8.dp))
            Text(
                text = entry.trailingText,
                fontSize = 12.sp,
                color = colors.primary,
                maxLines = 1,
            )
        }
        if (entry.onClick != null && entry.trailingText == null) {
            Spacer(Modifier.width(8.dp))
            Icon(
                imageVector = MiuixIcons.ChevronBackward,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
                tint = tertiary,
            )
        }
    }
}
