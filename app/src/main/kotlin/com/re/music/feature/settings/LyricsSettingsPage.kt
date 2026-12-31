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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.net.toUri
import com.re.music.data.SettingsStore
import com.re.music.data.lyrics.LyricWordColoringPrefs
import com.re.music.play.lyric.SuperLyricBridge
import com.re.music.quietly
import com.re.music.ui.design.BadgeColors
import com.re.music.ui.design.ImmersiveSubPage
import com.re.music.ui.design.Insets
import com.re.music.ui.design.LocalSubPageTopInset
import com.re.music.ui.design.SettingsBadge
import com.re.music.ui.design.SettingsCardSection
import com.re.music.ui.design.SettingsDivider
import com.re.music.ui.design.SettingsExpand
import com.re.music.ui.design.SettingsRowPadding
import kotlin.math.roundToInt
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Audio
import top.yukonga.miuix.kmp.icon.symbol.Filter
import top.yukonga.miuix.kmp.icon.symbol.FontSizeWeight
import top.yukonga.miuix.kmp.icon.symbol.Layers
import top.yukonga.miuix.kmp.icon.symbol.Link
import top.yukonga.miuix.kmp.icon.symbol.Lock
import top.yukonga.miuix.kmp.icon.symbol.Music
import top.yukonga.miuix.kmp.icon.symbol.Play
import top.yukonga.miuix.kmp.icon.symbol.Playlist
import top.yukonga.miuix.kmp.icon.symbol.Refresh
import top.yukonga.miuix.kmp.icon.symbol.Theme
import top.yukonga.miuix.kmp.icon.symbol.Tune
import top.yukonga.miuix.kmp.overlay.OverlayDialog
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.preference.SliderPreference
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 歌词与悬浮设置（对标 Megurine 设置页排版）：
 * 五张 20dp 大圆角卡（逐字 / 超级岛 / SuperLyric 推送 / 状态栏 / 桌面），每行带彩色徽标与官方 SwitchPreference / ArrowPreference / SliderPreference，
 * 不再在选项下方写解释性小字，当前值直接放在行尾或滑块读数上。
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

    var superLyricOn by remember { mutableStateOf(store.superLyricPushEnabled) }
    var superLyricStatus by remember { mutableStateOf("未开启") }
    val superLyricScope = rememberCoroutineScope()

    var superIslandOn by remember { mutableStateOf(store.superIslandLyricEnabled) }
    var islandShareOn by remember { mutableStateOf(store.islandShareEnabled) }
    var islandCoverOn by remember { mutableStateOf(store.superIslandShowCover) }
    var islandThemeOn by remember { mutableStateOf(store.superIslandThemeColor) }

    var statusBarOn by remember { mutableStateOf(store.statusBarLyricEnabled) }
    var statusBarAlign by remember { mutableIntStateOf(store.statusBarLyricAlign) }
    var statusBarColor by remember { mutableIntStateOf(store.statusBarLyricColorMode) }
    var statusBarNextOn by remember { mutableStateOf(store.statusBarLyricShowNext) }
    var statusBarHidePausedOn by remember { mutableStateOf(store.statusBarLyricHidePaused) }
    var statusBarFontSp by remember { mutableIntStateOf(store.statusBarLyricFontSp) }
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

    SourcePrioritySheet(show = showSourcePriority, onDismiss = { showSourcePriority = false })
    if (showStatusBarTune) {
        StatusBarTuneDialog(onDismiss = { showStatusBarTune = false })
    }

    LaunchedEffect(superLyricOn) {
        superLyricStatus = if (superLyricOn) SuperLyricBridge.queryStatusText() else "未开启"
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
            // 1) 逐字歌词
            item(key = "lyric-word") {
                SettingsCardSection(title = "逐字歌词") {
                    SwitchPreference(
                        title = "逐字歌词变色",
                        checked = wordColoringOn,
                        onCheckedChange = { LyricWordColoringPrefs.set(context, it) },
                        startAction = { SettingsBadge(rememberSymbolPainter(MiuixIcons.Symbol.Music), BadgeColors.Blue) },
                        insideMargin = SettingsRowPadding,
                    )
                    SettingsDivider()
                    SwitchPreference(
                        title = "跨源补齐逐字歌词",
                        checked = crossWordOn,
                        onCheckedChange = { LyricWordColoringPrefs.setCrossSource(context, it) },
                        startAction = { SettingsBadge(rememberSymbolPainter(MiuixIcons.Symbol.Layers), BadgeColors.Green) },
                        insideMargin = SettingsRowPadding,
                    )
                    SettingsDivider()
                    ArrowPreference(
                        title = "逐字词源优先",
                        onClick = { LyricWordColoringPrefs.setPreferKugou(context, !preferKugouOn) },
                        startAction = { SettingsBadge(rememberSymbolPainter(MiuixIcons.Symbol.Playlist), BadgeColors.Orange) },
                        endActions = { ValueText(if (preferKugouOn) "酷狗" else "网易云") },
                        insideMargin = SettingsRowPadding,
                    )
                    SettingsDivider()
                    ArrowPreference(
                        title = "跨源优先级",
                        onClick = { showSourcePriority = true },
                        startAction = { SettingsBadge(rememberSymbolPainter(MiuixIcons.Symbol.Filter), BadgeColors.Purple) },
                        insideMargin = SettingsRowPadding,
                    )
                }
                Spacer(Modifier.height(Insets.cardGap))
            }

            // 2) 超级岛歌词
            item(key = "lyric-island") {
                SettingsCardSection(title = "超级岛歌词") {
                    SwitchPreference(
                        title = "超级岛歌词",
                        checked = superIslandOn,
                        onCheckedChange = { next ->
                            superIslandOn = next
                            store.superIslandLyricEnabled = next
                            syncSystemLyricService(context)
                        },
                        startAction = { SettingsBadge(rememberSymbolPainter(MiuixIcons.Symbol.Audio), BadgeColors.Blue) },
                        insideMargin = SettingsRowPadding,
                    )
                    // 未开启超级岛时不展示子设置；开启后才从下展开（含长按拖拽分享等全部子项）
                    SettingsExpand(visible = superIslandOn) {
                        SettingsDivider()
                        SwitchPreference(
                            title = "长按拖拽分享",
                            checked = islandShareOn,
                            onCheckedChange = { next ->
                                islandShareOn = next
                                store.islandShareEnabled = next
                            },
                            startAction = { SettingsBadge(rememberSymbolPainter(MiuixIcons.Symbol.Link), BadgeColors.Green) },
                            insideMargin = SettingsRowPadding,
                        )
                        SettingsDivider()
                        SwitchPreference(
                            title = "左侧封面",
                            checked = islandCoverOn,
                            onCheckedChange = { next ->
                                islandCoverOn = next
                                store.superIslandShowCover = next
                                syncSystemLyricService(context)
                            },
                            startAction = { SettingsBadge(rememberSymbolPainter(MiuixIcons.Symbol.Music), BadgeColors.Orange) },
                            insideMargin = SettingsRowPadding,
                        )
                        SettingsDivider()
                        SwitchPreference(
                            title = "主题色高亮",
                            checked = islandThemeOn,
                            onCheckedChange = { next ->
                                islandThemeOn = next
                                store.superIslandThemeColor = next
                                syncSystemLyricService(context)
                            },
                            startAction = { SettingsBadge(rememberSymbolPainter(MiuixIcons.Symbol.Theme), BadgeColors.Pink) },
                            insideMargin = SettingsRowPadding,
                        )
                        SettingsDivider()
                        ArrowPreference(
                            title = "焦点通知权限",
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
                            startAction = { SettingsBadge(rememberSymbolPainter(MiuixIcons.Symbol.Filter), BadgeColors.Gray) },
                            insideMargin = SettingsRowPadding,
                        )
                    }
                }
                Spacer(Modifier.height(Insets.cardGap))
            }

            // 3) 状态栏歌词
            // SuperLyric 外部歌词推送（默认关闭，开启后把歌词推给 SuperLyric 中枢）
            item(key = "lyric-superlyric") {
                SettingsCardSection(title = "SuperLyric 推送") {
                    SwitchPreference(
                        title = "推送到歌词模块",
                        checked = superLyricOn,
                        onCheckedChange = { next ->
                            superLyricOn = next
                            store.superLyricPushEnabled = next
                            syncSystemLyricService(context)
                            superLyricScope.launch { superLyricStatus = SuperLyricBridge.queryStatusText() }
                        },
                        startAction = {
                            SettingsBadge(rememberSymbolPainter(MiuixIcons.Symbol.Layers), BadgeColors.Purple)
                        },
                        insideMargin = SettingsRowPadding,
                    )
                    SettingsExpand(visible = superLyricOn) {
                        SettingsDivider()
                        ArrowPreference(
                            title = "连接状态",
                            onClick = {
                                syncSystemLyricService(context)
                                superLyricScope.launch { superLyricStatus = SuperLyricBridge.queryStatusText() }
                            },
                            startAction = {
                                SettingsBadge(rememberSymbolPainter(MiuixIcons.Symbol.Refresh), BadgeColors.Blue)
                            },
                            endActions = { ValueText(superLyricStatus) },
                            insideMargin = SettingsRowPadding,
                        )
                    }
                }
                Spacer(Modifier.height(Insets.cardGap))
            }

            item(key = "lyric-statusbar") {
                SettingsCardSection(title = "状态栏歌词") {
                    SwitchPreference(
                        title = "状态栏歌词",
                        checked = statusBarOn,
                        onCheckedChange = { next ->
                            if (next) {
                                if (Settings.canDrawOverlays(context)) {
                                    statusBarOn = true
                                    store.statusBarLyricEnabled = true
                                    syncSystemLyricService(context)
                                } else {
                                    pendingStatusBarEnable = true
                                    requestOverlayPermission()
                                }
                            } else {
                                statusBarOn = false
                                store.statusBarLyricEnabled = false
                                syncSystemLyricService(context)
                            }
                        },
                        startAction = { SettingsBadge(rememberSymbolPainter(MiuixIcons.Symbol.Playlist), BadgeColors.Blue) },
                        insideMargin = SettingsRowPadding,
                    )
                    SettingsExpand(visible = statusBarOn) {
                        SettingsDivider()
                        ArrowPreference(
                            title = "对齐位置",
                            onClick = {
                                val next = (statusBarAlign + 1) % 3
                                statusBarAlign = next
                                store.statusBarLyricAlign = next
                                syncSystemLyricService(context)
                            },
                            startAction = { SettingsBadge(rememberSymbolPainter(MiuixIcons.Symbol.Filter), BadgeColors.Purple) },
                            endActions = {
                                ValueText(
                                    when (statusBarAlign) {
                                        0 -> "靠左"
                                        2 -> "靠右"
                                        else -> "居中"
                                    },
                                )
                            },
                            insideMargin = SettingsRowPadding,
                        )
                        SettingsDivider()
                        ArrowPreference(
                            title = "文字颜色",
                            onClick = {
                                val next = (statusBarColor + 1) % 3
                                statusBarColor = next
                                store.statusBarLyricColorMode = next
                                syncSystemLyricService(context)
                            },
                            startAction = { SettingsBadge(rememberSymbolPainter(MiuixIcons.Symbol.Theme), BadgeColors.Pink) },
                            endActions = {
                                ValueText(
                                    when (statusBarColor) {
                                        1 -> "黑字"
                                        2 -> "主题色"
                                        else -> "白字"
                                    },
                                )
                            },
                            insideMargin = SettingsRowPadding,
                        )
                        SettingsDivider()
                        SwitchPreference(
                            title = "副行歌词",
                            checked = statusBarNextOn,
                            onCheckedChange = { next ->
                                statusBarNextOn = next
                                store.statusBarLyricShowNext = next
                                syncSystemLyricService(context)
                            },
                            startAction = { SettingsBadge(rememberSymbolPainter(MiuixIcons.Symbol.Layers), BadgeColors.Cyan) },
                            insideMargin = SettingsRowPadding,
                        )
                        SettingsDivider()
                        SwitchPreference(
                            title = "暂停时隐藏",
                            checked = statusBarHidePausedOn,
                            onCheckedChange = { next ->
                                statusBarHidePausedOn = next
                                store.statusBarLyricHidePaused = next
                                syncSystemLyricService(context)
                            },
                            startAction = { SettingsBadge(rememberSymbolPainter(MiuixIcons.Symbol.Play), BadgeColors.Green) },
                            insideMargin = SettingsRowPadding,
                        )
                        SettingsDivider()
                        SliderPreference(
                            title = "主行字号",
                            value = statusBarFontSp.toFloat(),
                            onValueChange = { value ->
                                val next = value.roundToInt()
                                statusBarFontSp = next
                                store.statusBarLyricFontSp = next
                                syncSystemLyricService(context)
                            },
                            valueRange = 10f..20f,
                            steps = 9,
                            valueText = "${statusBarFontSp}sp",
                            startAction = { SettingsBadge(rememberSymbolPainter(MiuixIcons.Symbol.FontSizeWeight), BadgeColors.Yellow) },
                            insideMargin = SettingsRowPadding,
                        )
                        SettingsDivider()
                        ArrowPreference(
                            title = "位置微调",
                            onClick = { showStatusBarTune = true },
                            startAction = { SettingsBadge(rememberSymbolPainter(MiuixIcons.Symbol.Tune), BadgeColors.Blue) },
                            insideMargin = SettingsRowPadding,
                        )
                    }
                }
                Spacer(Modifier.height(Insets.cardGap))
            }

            // 4) 桌面歌词
            item(key = "lyric-desktop") {
                SettingsCardSection(title = "桌面歌词") {
                    SwitchPreference(
                        title = "桌面歌词",
                        checked = desktopOn,
                        onCheckedChange = { next ->
                            if (next) {
                                if (Settings.canDrawOverlays(context)) {
                                    desktopOn = true
                                    store.desktopLyricEnabled = true
                                    syncSystemLyricService(context)
                                } else {
                                    pendingDesktopEnable = true
                                    requestOverlayPermission()
                                }
                            } else {
                                desktopOn = false
                                store.desktopLyricEnabled = false
                                syncSystemLyricService(context)
                            }
                        },
                        startAction = { SettingsBadge(rememberSymbolPainter(MiuixIcons.Symbol.Music), BadgeColors.Blue) },
                        insideMargin = SettingsRowPadding,
                    )
                    SettingsExpand(visible = desktopOn) {
                        SettingsDivider()
                        SwitchPreference(
                            title = "锁定位置",
                            checked = desktopLockedOn,
                            onCheckedChange = { next ->
                                desktopLockedOn = next
                                store.desktopLyricLocked = next
                                syncSystemLyricService(context)
                                if (next) {
                                    Toast.makeText(context, "已锁定触摸穿透，关闭开关恢复拖动", Toast.LENGTH_SHORT).show()
                                }
                            },
                            startAction = { SettingsBadge(rememberSymbolPainter(MiuixIcons.Symbol.Lock), BadgeColors.Orange) },
                            insideMargin = SettingsRowPadding,
                        )
                        SettingsDivider()
                        SliderPreference(
                            title = "主行字号",
                            value = desktopFontSp.toFloat(),
                            onValueChange = { value ->
                                val next = value.roundToInt()
                                desktopFontSp = next
                                store.desktopLyricFontSp = next
                                syncSystemLyricService(context)
                            },
                            valueRange = 16f..40f,
                            steps = 23,
                            valueText = "${desktopFontSp}sp",
                            startAction = { SettingsBadge(rememberSymbolPainter(MiuixIcons.Symbol.FontSizeWeight), BadgeColors.Purple) },
                            insideMargin = SettingsRowPadding,
                        )
                        SettingsDivider()
                        ArrowPreference(
                            title = "文字配色",
                            onClick = {
                                val next = (desktopColorMode + 1) % 3
                                desktopColorMode = next
                                store.desktopLyricColorMode = next
                                syncSystemLyricService(context)
                            },
                            startAction = { SettingsBadge(rememberSymbolPainter(MiuixIcons.Symbol.Theme), BadgeColors.Pink) },
                            endActions = {
                                ValueText(
                                    when (desktopColorMode) {
                                        1 -> "主题色"
                                        2 -> "黑字"
                                        else -> "经典白"
                                    },
                                )
                            },
                            insideMargin = SettingsRowPadding,
                        )
                        SettingsDivider()
                        SwitchPreference(
                            title = "显示副行",
                            checked = desktopNextOn,
                            onCheckedChange = { next ->
                                desktopNextOn = next
                                store.desktopLyricShowNext = next
                                syncSystemLyricService(context)
                            },
                            startAction = { SettingsBadge(rememberSymbolPainter(MiuixIcons.Symbol.Playlist), BadgeColors.Cyan) },
                            insideMargin = SettingsRowPadding,
                        )
                        SettingsDivider()
                        SwitchPreference(
                            title = "半透明底板",
                            checked = desktopBackdropOn,
                            onCheckedChange = { next ->
                                desktopBackdropOn = next
                                store.desktopLyricBackdrop = next
                                syncSystemLyricService(context)
                            },
                            startAction = { SettingsBadge(rememberSymbolPainter(MiuixIcons.Symbol.Layers), BadgeColors.Yellow) },
                            insideMargin = SettingsRowPadding,
                        )
                        SettingsDivider()
                        SwitchPreference(
                            title = "暂停时隐藏",
                            checked = desktopHidePausedOn,
                            onCheckedChange = { next ->
                                desktopHidePausedOn = next
                                store.desktopLyricHidePaused = next
                                syncSystemLyricService(context)
                            },
                            startAction = { SettingsBadge(rememberSymbolPainter(MiuixIcons.Symbol.Play), BadgeColors.Green) },
                            insideMargin = SettingsRowPadding,
                        )
                        SettingsDivider()
                        ArrowPreference(
                            title = "重置位置",
                            onClick = {
                                store.apply {
                                    desktopLyricX = -1
                                    desktopLyricY = -1
                                }
                                syncSystemLyricService(context)
                                Toast.makeText(context, "已重置桌面歌词位置", Toast.LENGTH_SHORT).show()
                            },
                            startAction = { SettingsBadge(rememberSymbolPainter(MiuixIcons.Symbol.Refresh), BadgeColors.Gray) },
                            insideMargin = SettingsRowPadding,
                        )
                    }
                }
                Spacer(Modifier.height(32.dp))
            }
        }
    }
}

@Composable
private fun ValueText(text: String) {
    Text(
        text = text,
        fontSize = 13.sp,
        color = MiuixTheme.colorScheme.onBackgroundVariant,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.padding(end = 8.dp),
    )
}

/** 状态栏歌词水平/顶部偏移实时微调弹窗：拖动滑块直接写入并下发给 PlaybackService。 */
@Composable
private fun StatusBarTuneDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val store = remember { SettingsStore(context) }
    var xOffset by remember { mutableIntStateOf(store.statusBarLyricXOffsetDp) }
    var topOffset by remember { mutableIntStateOf(store.statusBarLyricTopOffsetDp) }
    var visible by remember { mutableStateOf(true) }

    fun applyTune() {
        store.statusBarLyricXOffsetDp = xOffset
        store.statusBarLyricTopOffsetDp = topOffset
        syncSystemLyricService(context)
    }

    OverlayDialog(
        show = visible,
        title = "位置微调",
        onDismissRequest = { visible = false },
        onDismissFinished = onDismiss,
    ) {
        Column(Modifier.fillMaxWidth()) {
            SliderPreference(
                title = "水平偏移",
                value = xOffset.toFloat(),
                onValueChange = { value ->
                    xOffset = value.roundToInt()
                    applyTune()
                },
                valueRange = -180f..180f,
                valueText = "${xOffset}dp",
                insideMargin = PaddingValues(horizontal = 0.dp, vertical = 4.dp),
            )
            SliderPreference(
                title = "顶部偏移",
                value = topOffset.toFloat(),
                onValueChange = { value ->
                    topOffset = value.roundToInt()
                    applyTune()
                },
                valueRange = -4f..36f,
                valueText = "${topOffset}dp",
                insideMargin = PaddingValues(horizontal = 0.dp, vertical = 4.dp),
            )
            Spacer(Modifier.height(14.dp))
            Button(
                onClick = {
                    xOffset = 0
                    topOffset = 14
                    applyTune()
                },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("恢复默认位置", fontSize = 13.sp)
            }
            Spacer(Modifier.height(8.dp))
            Button(
                onClick = { visible = false },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("完成", fontSize = 14.sp)
            }
        }
    }
}

private fun syncSystemLyricService(context: Context) {
    // 用本地显式广播通知已在运行的 PlaybackService；绝不 startService 拉起未运行的后台服务
    quietly {
        context.sendBroadcast(
            Intent(com.re.music.play.PlaybackService.ACTION_SYNC_SYSTEM_LYRIC_LOCAL)
                .setPackage(context.packageName),
        )
    }
}
