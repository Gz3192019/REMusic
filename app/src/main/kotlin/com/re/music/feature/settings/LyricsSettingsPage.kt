package com.re.music.feature.settings

import android.content.Context
import android.content.Intent
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.net.toUri
import com.re.music.data.SettingsStore
import com.re.music.data.lyrics.LyricWordColoringPrefs
import com.re.music.quietly
import com.re.music.ui.design.ImmersiveSubPage
import com.re.music.ui.design.LocalSubPageTopInset
import kotlin.math.roundToInt
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.Slider
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Audio
import top.yukonga.miuix.kmp.icon.symbol.Filter
import top.yukonga.miuix.kmp.icon.symbol.Layers
import top.yukonga.miuix.kmp.icon.symbol.Music1
import top.yukonga.miuix.kmp.icon.symbol.Play
import top.yukonga.miuix.kmp.icon.symbol.Playlist
import top.yukonga.miuix.kmp.icon.symbol.Refresh
import top.yukonga.miuix.kmp.icon.symbol.Theme
import top.yukonga.miuix.kmp.overlay.OverlayDialog
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 歌词与悬浮显示（v1.0.147 从设置主页面拆出）。
 *
 * 原先超级岛歌词 / 状态栏歌词 / 桌面歌词 / 逐字歌词全部内联在「播放」分组里，
 * 开关一多就会膨胀成二十多行。现在独立成一页，按四张卡分区：
 * 逐字歌词、超级岛歌词、状态栏歌词、桌面歌词；每个总开关关闭时依赖项继续隐藏。
 */
@Composable
fun LyricsSettingsPage(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val store = remember(context) { SettingsStore(context) }
    LyricWordColoringPrefs.init(context)

    val wordColoringOn = LyricWordColoringPrefs.enabled
    val crossWordOn = LyricWordColoringPrefs.crossSourceEnabled
    val preferKugouOn = LyricWordColoringPrefs.preferKugouFirst
    var showSourcePriority by remember { mutableStateOf(false) }

    var superIslandOn by remember { mutableStateOf(store.superIslandLyricEnabled) }
    var islandShareOn by remember { mutableStateOf(store.islandShareEnabled) }
    var islandCoverOn by remember { mutableStateOf(store.superIslandShowCover) }
    var islandThemeOn by remember { mutableStateOf(store.superIslandThemeColor) }

    var statusBarOn by remember { mutableStateOf(store.statusBarLyricEnabled) }
    var statusBarAlign by remember { mutableIntStateOf(store.statusBarLyricAlign) }
    var statusBarColor by remember { mutableIntStateOf(store.statusBarLyricColorMode) }
    var statusBarNextOn by remember { mutableStateOf(store.statusBarLyricShowNext) }
    var statusBarHidePausedOn by remember { mutableStateOf(store.statusBarLyricHidePaused) }
    var showStatusBarTune by remember { mutableStateOf(false) }
    var pendingStatusBarEnable by remember { mutableStateOf(false) }

    var desktopOn by remember { mutableStateOf(store.desktopLyricEnabled) }
    var desktopLockedOn by remember { mutableStateOf(store.desktopLyricLocked) }
    var desktopNextOn by remember { mutableStateOf(store.desktopLyricShowNext) }
    var desktopBackdropOn by remember { mutableStateOf(store.desktopLyricBackdrop) }
    var desktopHidePausedOn by remember { mutableStateOf(store.desktopLyricHidePaused) }
    var desktopFontSp by remember { mutableIntStateOf(store.desktopLyricFontSp) }
    var desktopColorMode by remember { mutableIntStateOf(store.desktopLyricColorMode) }
    var pendingDesktopEnable by remember { mutableStateOf(false) }

    val overlayLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) {
        if (pendingStatusBarEnable && Settings.canDrawOverlays(context)) {
            pendingStatusBarEnable = false
            statusBarOn = true
            store.statusBarLyricEnabled = true
            syncSystemLyricService(context)
        } else {
            pendingStatusBarEnable = false
        }
        if (pendingDesktopEnable && Settings.canDrawOverlays(context)) {
            pendingDesktopEnable = false
            desktopOn = true
            store.desktopLyricEnabled = true
            syncSystemLyricService(context)
        } else {
            pendingDesktopEnable = false
        }
    }

    fun requestOverlayPermission() {
        runCatching {
            overlayLauncher.launch(
                Intent(
                    Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    "package:${context.packageName}".toUri(),
                ),
            )
        }.onFailure {
            quietly {
                context.startActivity(
                    Intent(
                        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        "package:${context.packageName}".toUri(),
                    ),
                )
            }
        }
    }

    val sections = listOf(
        SettingsSectionData("逐字歌词", listOf(
            SettingsRowData(
                icon = rememberSymbolPainter(MiuixIcons.Symbol.Music1),
                title = "逐字歌词变色",
                subtitle = "仅对带逐字时间戳的歌词逐字跟唱点亮，普通歌词整行高亮",
                switchState = wordColoringOn,
                showChevron = false,
                onClick = { LyricWordColoringPrefs.set(context, !wordColoringOn) },
            ),
            SettingsRowData(
                icon = rememberSymbolPainter(MiuixIcons.Symbol.Layers),
                title = "跨源补齐逐字歌词",
                subtitle = "本源或本地仅有普通歌词时，严匹配酷狗/网易云逐字词补齐",
                switchState = crossWordOn,
                showChevron = false,
                onClick = { LyricWordColoringPrefs.setCrossSource(context, !crossWordOn) },
            ),
            SettingsRowData(
                icon = rememberSymbolPainter(MiuixIcons.Symbol.Playlist),
                title = "逐字词源优先",
                subtitle = "跨源补逐字时先查的平台，点一下切换",
                trailingText = if (preferKugouOn) "酷狗优先" else "网易云优先",
                showChevron = false,
                onClick = { LyricWordColoringPrefs.setPreferKugou(context, !preferKugouOn) },
            ),
            SettingsRowData(
                icon = rememberSymbolPainter(MiuixIcons.Symbol.Playlist),
                title = "跨源优先级",
                subtitle = "换源优先尝试的平台顺序 · 长按拖动调整",
                expandable = true,
                onClick = { showSourcePriority = true },
            ),
        )),
        SettingsSectionData("超级岛歌词", buildList {
            add(SettingsRowData(
                icon = rememberSymbolPainter(MiuixIcons.Symbol.Audio),
                title = "超级岛歌词",
                subtitle = if (superIslandOn) "播放时同步到灵动岛 / 超级岛，暂停自动收起" else "小米 HyperOS 超级岛显示歌词与进度",
                switchState = superIslandOn,
                showChevron = false,
                onClick = {
                    val next = !superIslandOn
                    superIslandOn = next
                    store.superIslandLyricEnabled = next
                    syncSystemLyricService(context)
                },
            ))
            add(SettingsRowData(
                icon = rememberSymbolPainter(MiuixIcons.Symbol.Music1),
                title = "超级岛长按拖拽分享",
                subtitle = if (islandShareOn) "在超级岛媒体卡片上长按拖拽即可分享歌曲链接" else "开启后超级岛媒体卡片可长按拖拽分享",
                switchState = islandShareOn,
                showChevron = false,
                onClick = {
                    val next = !islandShareOn
                    islandShareOn = next
                    store.islandShareEnabled = next
                },
            ))
            if (superIslandOn) {
                add(SettingsRowData(
                    icon = rememberSymbolPainter(MiuixIcons.Symbol.Music1),
                    title = "超级岛左侧封面",
                    subtitle = "在大岛左栏显示专辑封面小图",
                    switchState = islandCoverOn,
                    showChevron = false,
                    onClick = {
                        val next = !islandCoverOn
                        islandCoverOn = next
                        store.superIslandShowCover = next
                        syncSystemLyricService(context)
                    },
                ))
                add(SettingsRowData(
                    icon = rememberSymbolPainter(MiuixIcons.Symbol.Theme),
                    title = "超级岛主题色高亮",
                    subtitle = "歌词与进度使用封面主色",
                    switchState = islandThemeOn,
                    showChevron = false,
                    onClick = {
                        val next = !islandThemeOn
                        islandThemeOn = next
                        store.superIslandThemeColor = next
                        syncSystemLyricService(context)
                    },
                ))
                add(SettingsRowData(
                    icon = rememberSymbolPainter(MiuixIcons.Symbol.Filter),
                    title = "超级岛未显示？检查系统权限",
                    subtitle = "部分系统版本需在系统设置中允许焦点通知；也可开启下方状态栏歌词兜底",
                    showChevron = false,
                    onClick = {
                        quietly {
                            context.startActivity(
                                Intent(
                                    Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                    "package:${context.packageName}".toUri(),
                                ),
                            )
                        }
                    },
                ))
            }
        }),
        SettingsSectionData("状态栏歌词", buildList {
            add(SettingsRowData(
                icon = rememberSymbolPainter(MiuixIcons.Symbol.Playlist),
                title = "状态栏歌词",
                subtitle = if (statusBarOn) "歌词悬浮在屏幕顶部状态栏，触摸全穿透" else "在状态栏显示歌词（需悬浮窗权限）",
                switchState = statusBarOn,
                showChevron = false,
                onClick = {
                    if (statusBarOn) {
                        statusBarOn = false
                        store.statusBarLyricEnabled = false
                        syncSystemLyricService(context)
                    } else if (Settings.canDrawOverlays(context)) {
                        statusBarOn = true
                        store.statusBarLyricEnabled = true
                        syncSystemLyricService(context)
                    } else {
                        pendingStatusBarEnable = true
                        requestOverlayPermission()
                    }
                },
            ))
            if (statusBarOn) {
                add(SettingsRowData(
                    icon = rememberSymbolPainter(MiuixIcons.Symbol.Playlist),
                    title = "状态栏位置",
                    subtitle = "歌词水平对齐位置，可用下方微调避开时间与挖孔",
                    trailingText = when (statusBarAlign) {
                        0 -> "靠左"
                        2 -> "靠右"
                        else -> "居中"
                    },
                    showChevron = false,
                    onClick = {
                        val next = (statusBarAlign + 1) % 3
                        statusBarAlign = next
                        store.statusBarLyricAlign = next
                        syncSystemLyricService(context)
                    },
                ))
                add(SettingsRowData(
                    icon = rememberSymbolPainter(MiuixIcons.Symbol.Theme),
                    title = "状态栏文字颜色",
                    subtitle = "按状态栏底色选择最易读的颜色",
                    trailingText = when (statusBarColor) {
                        1 -> "黑字"
                        2 -> "主题色"
                        else -> "白字"
                    },
                    showChevron = false,
                    onClick = {
                        val next = (statusBarColor + 1) % 3
                        statusBarColor = next
                        store.statusBarLyricColorMode = next
                        syncSystemLyricService(context)
                    },
                ))
                add(SettingsRowData(
                    icon = rememberSymbolPainter(MiuixIcons.Symbol.Layers),
                    title = "状态栏副行",
                    subtitle = "在主行下方小字显示当前行翻译或下一句预览",
                    switchState = statusBarNextOn,
                    showChevron = false,
                    onClick = {
                        val next = !statusBarNextOn
                        statusBarNextOn = next
                        store.statusBarLyricShowNext = next
                        syncSystemLyricService(context)
                    },
                ))
                add(SettingsRowData(
                    icon = rememberSymbolPainter(MiuixIcons.Symbol.Play),
                    title = "暂停时隐藏",
                    subtitle = "暂停播放时收起状态栏歌词，恢复播放自动显示",
                    switchState = statusBarHidePausedOn,
                    showChevron = false,
                    onClick = {
                        val next = !statusBarHidePausedOn
                        statusBarHidePausedOn = next
                        store.statusBarLyricHidePaused = next
                        syncSystemLyricService(context)
                    },
                ))
                add(SettingsRowData(
                    icon = rememberSymbolPainter(MiuixIcons.Symbol.Filter),
                    title = "微调位置与字号",
                    subtitle = "拖动滑杆时状态栏歌词实时移动，避开挖孔和时间图标",
                    trailingText = "${store.statusBarLyricFontSp}sp",
                    expandable = true,
                    onClick = { showStatusBarTune = true },
                ))
            }
        }),
        SettingsSectionData("桌面歌词", buildList {
            add(SettingsRowData(
                icon = rememberSymbolPainter(MiuixIcons.Symbol.Music1),
                title = "桌面歌词",
                subtitle = if (desktopOn) {
                    if (desktopLockedOn) "已锁定穿透：去此处关闭锁定即可拖动" else "未锁定：拖动歌词移动位置，单击唤出播放控制条"
                } else {
                    "跨应用悬浮大字歌词，支持拖动与跟唱高亮"
                },
                switchState = desktopOn,
                showChevron = false,
                onClick = {
                    if (desktopOn) {
                        desktopOn = false
                        store.desktopLyricEnabled = false
                        syncSystemLyricService(context)
                    } else if (Settings.canDrawOverlays(context)) {
                        desktopOn = true
                        store.desktopLyricEnabled = true
                        syncSystemLyricService(context)
                    } else {
                        pendingDesktopEnable = true
                        requestOverlayPermission()
                    }
                },
            ))
            if (desktopOn) {
                add(SettingsRowData(
                    icon = rememberSymbolPainter(MiuixIcons.Symbol.Filter),
                    title = "锁定位置（触摸穿透）",
                    subtitle = "锁定后歌词不挡桌面点击；关闭此开关即可恢复拖动",
                    switchState = desktopLockedOn,
                    showChevron = false,
                    onClick = {
                        val next = !desktopLockedOn
                        desktopLockedOn = next
                        store.desktopLyricLocked = next
                        syncSystemLyricService(context)
                        if (next) {
                            Toast.makeText(context, "已锁定穿透，在「锁定位置」开关关闭即可解锁", Toast.LENGTH_LONG).show()
                        }
                    },
                ))
                add(SettingsRowData(
                    icon = rememberSymbolPainter(MiuixIcons.Symbol.Theme),
                    title = "主行字号",
                    subtitle = "点击循环切换桌面歌词字号",
                    trailingText = "${desktopFontSp}sp",
                    showChevron = false,
                    onClick = {
                        val next = when {
                            desktopFontSp < 22 -> 24
                            desktopFontSp < 26 -> 28
                            desktopFontSp < 30 -> 32
                            else -> 20
                        }
                        desktopFontSp = next
                        store.desktopLyricFontSp = next
                        syncSystemLyricService(context)
                    },
                ))
                add(SettingsRowData(
                    icon = rememberSymbolPainter(MiuixIcons.Symbol.Theme),
                    title = "桌面歌词配色",
                    subtitle = "按壁纸深浅选择最易读的配色",
                    trailingText = when (desktopColorMode) {
                        1 -> "主题色"
                        2 -> "黑字"
                        else -> "经典白"
                    },
                    showChevron = false,
                    onClick = {
                        val next = (desktopColorMode + 1) % 3
                        desktopColorMode = next
                        store.desktopLyricColorMode = next
                        syncSystemLyricService(context)
                    },
                ))
                add(SettingsRowData(
                    icon = rememberSymbolPainter(MiuixIcons.Symbol.Playlist),
                    title = "显示副行",
                    subtitle = "显示当前行翻译或下一句歌词",
                    switchState = desktopNextOn,
                    showChevron = false,
                    onClick = {
                        val next = !desktopNextOn
                        desktopNextOn = next
                        store.desktopLyricShowNext = next
                        syncSystemLyricService(context)
                    },
                ))
                add(SettingsRowData(
                    icon = rememberSymbolPainter(MiuixIcons.Symbol.Layers),
                    title = "半透明底板",
                    subtitle = "歌词背后加一层圆角暗色/浅色底衬，复杂壁纸上更醒目",
                    switchState = desktopBackdropOn,
                    showChevron = false,
                    onClick = {
                        val next = !desktopBackdropOn
                        desktopBackdropOn = next
                        store.desktopLyricBackdrop = next
                        syncSystemLyricService(context)
                    },
                ))
                add(SettingsRowData(
                    icon = rememberSymbolPainter(MiuixIcons.Symbol.Play),
                    title = "暂停时隐藏",
                    subtitle = "暂停播放时暂时收起桌面歌词",
                    switchState = desktopHidePausedOn,
                    showChevron = false,
                    onClick = {
                        val next = !desktopHidePausedOn
                        desktopHidePausedOn = next
                        store.desktopLyricHidePaused = next
                        syncSystemLyricService(context)
                    },
                ))
                add(SettingsRowData(
                    icon = rememberSymbolPainter(MiuixIcons.Symbol.Refresh),
                    title = "重置桌面歌词位置",
                    subtitle = "恢复到屏幕下方默认居中位置（未锁定状态下拖动会自动记忆）",
                    showChevron = false,
                    onClick = {
                        store.apply {
                            desktopLyricX = -1
                            desktopLyricY = -1
                        }
                        syncSystemLyricService(context)
                        Toast.makeText(context, "已重置桌面歌词位置", Toast.LENGTH_SHORT).show()
                    },
                ))
            }
        }),
    )

    SourcePrioritySheet(show = showSourcePriority, onDismiss = { showSourcePriority = false })
    if (showStatusBarTune) {
        StatusBarTuneDialog(onDismiss = { showStatusBarTune = false })
    }

    ImmersiveSubPage(
        title = "歌词与悬浮",
        onBack = onBack,
        modifier = modifier,
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                top = LocalSubPageTopInset.current + 4.dp,
                bottom = 32.dp,
            ),
        ) {
            items(sections, key = { it.title }) { section ->
                SettingsGroupCard(section)
                Spacer(Modifier.height(10.dp))
            }
            item { Spacer(Modifier.height(20.dp)) }
        }
    }
}

/** 状态栏歌词位置/字号实时微调弹窗：拖动即写入 SettingsStore 并下发同步给 PlaybackService。 */
@Composable
private fun StatusBarTuneDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val colors = MiuixTheme.colorScheme
    val store = remember { SettingsStore(context) }
    var xOffset by remember { mutableIntStateOf(store.statusBarLyricXOffsetDp) }
    var topOffset by remember { mutableIntStateOf(store.statusBarLyricTopOffsetDp) }
    var fontSp by remember { mutableIntStateOf(store.statusBarLyricFontSp) }
    var visible by remember { mutableStateOf(true) }
    var confirmed by remember { mutableStateOf(false) }

    fun applyTune() {
        store.statusBarLyricXOffsetDp = xOffset
        store.statusBarLyricTopOffsetDp = topOffset
        store.statusBarLyricFontSp = fontSp
        syncSystemLyricService(context)
    }

    OverlayDialog(
        show = visible,
        title = "微调状态栏歌词",
        summary = "拖动时可直接观察状态栏歌词位置变化；歌词已设为触摸穿透，不会挡住下拉状态栏。",
        onDismissRequest = { visible = false },
        onDismissFinished = {
            if (confirmed) applyTune()
            onDismiss()
        },
    ) {
        Column(Modifier.fillMaxWidth()) {
            Text("水平偏移：${xOffset} dp（正数向右移）", fontSize = 13.sp, color = colors.onBackground)
            Slider(
                value = xOffset.toFloat(),
                onValueChange = { xOffset = it.roundToInt() },
                valueRange = -180f..180f,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(10.dp))

            Text("顶部偏移：${topOffset} dp（微调上下对齐系统时间）", fontSize = 13.sp, color = colors.onBackground)
            Slider(
                value = topOffset.toFloat(),
                onValueChange = { topOffset = it.roundToInt() },
                valueRange = -4f..36f,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(10.dp))

            Text("主行字号：${fontSp} sp", fontSize = 13.sp, color = colors.onBackground)
            Slider(
                value = fontSp.toFloat(),
                onValueChange = { fontSp = it.roundToInt() },
                valueRange = 10f..20f,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(14.dp))

            Button(
                onClick = {
                    xOffset = 0
                    topOffset = 14
                    fontSp = 13
                    applyTune()
                },
            ) {
                Text("恢复默认位置", fontSize = 13.sp)
            }
            Spacer(Modifier.height(8.dp))
            Button(
                onClick = {
                    confirmed = true
                    visible = false
                },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("完成", fontSize = 14.sp)
            }
        }
    }
}

private fun syncSystemLyricService(context: Context) {
    // 用本地显式广播通知已在运行的 PlaybackService；绝不 startService 拉起未运行的后台服务
    // （避免服务未进前台导致 ForegroundServiceDidNotStartInTimeException）。未运行时 250ms 轮询自会生效。
    quietly {
        context.sendBroadcast(
            Intent(com.re.music.play.PlaybackService.ACTION_SYNC_SYSTEM_LYRIC_LOCAL)
                .setPackage(context.packageName),
        )
    }
}