package com.re.music.feature.settings

import android.content.Context
import android.content.Intent
import androidx.core.net.toUri
import android.net.Uri
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import android.widget.Toast
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.re.music.data.SettingsStore
import com.re.music.data.download.DownloadManager
import com.re.music.data.download.DownloadNameModel
import com.re.music.quietly
import kotlin.math.roundToInt
import com.re.music.ui.design.ImmersiveSubPage
import com.re.music.ui.design.Insets
import com.re.music.ui.design.LocalSubPageTopInset
import com.re.music.ui.design.meloxGlass
import com.re.music.ui.isInDarkTheme
import com.re.music.ui.shell.SpeedLevels
import com.re.music.ui.shell.formatSpeedLabel
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.CardDefaults
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Switch
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.icon.symbol.Edit
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.ChevronForward
import top.yukonga.miuix.kmp.icon.symbol.ContactsCircle
import top.yukonga.miuix.kmp.icon.symbol.Download
import top.yukonga.miuix.kmp.icon.symbol.ExpandMore1
import top.yukonga.miuix.kmp.icon.symbol.Filter
import top.yukonga.miuix.kmp.icon.symbol.Folder
import top.yukonga.miuix.kmp.icon.symbol.Glasses
import top.yukonga.miuix.kmp.icon.symbol.Layers
import top.yukonga.miuix.kmp.icon.symbol.Link
import top.yukonga.miuix.kmp.icon.symbol.Music1
import top.yukonga.miuix.kmp.icon.symbol.Play
import top.yukonga.miuix.kmp.icon.symbol.Playlist
import top.yukonga.miuix.kmp.icon.symbol.Refresh
import top.yukonga.miuix.kmp.icon.symbol.SystemPersonalization
import top.yukonga.miuix.kmp.icon.symbol.Theme
import top.yukonga.miuix.kmp.icon.symbol.Timer
import top.yukonga.miuix.kmp.icon.symbol.Audio
import top.yukonga.miuix.kmp.icon.symbol.Tune
import top.yukonga.miuix.kmp.icon.symbol.Widget
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import top.yukonga.miuix.kmp.theme.MiuixTheme
import com.re.music.data.lyrics.LyricWordColoringPrefs

/**
 * 设置页（v0.15.60 重排）。
 *
 * 之前七个分组、二十二行，每行还带两行解释，整页要滑好几屏——像文档不像设置。
 * 这次按澎湃设置页的做法收：**只留有动作的入口**，纯说明项（后台播放/断点续播/歌词）
 * 直接删掉；副标题压到一行短状态；把「从图片取色」「壁纸取色」并回「个性化」页
 * （那页的「取色来源」本来就有这两条）；「所有文件访问权限」的状态挪成
 * 「解锁加密音乐」的尾缀，不再单独占一行。
 *
 * 结果：6 组、12 行，一屏半能看完。封面形状也已并入「个性化」页（同属外观）。
 */

/** 一组设置：标题 + 若干行。 */
private data class Section(val title: String, val rows: List<Entry>)

/** 一行设置：左侧图标、标题、副标题（一行短文案）、右侧尾缀、点击动作。 */
private data class Entry(
    val icon: Painter,
    val title: String,
    val subtitle: String? = null,
    /** 右侧纯文字尾缀（如当前倍速、版本号）。 */
    val trailingText: String? = null,
    /** 点击后是「就地弹出面板」而不是「进二级页」：只有这种行用朝下箭头。 */
    val expandable: Boolean = false,
    /** 可点行显示箭头；只读行不显示。 */
    val onClick: (() -> Unit)? = null,
    /** 点了就地执行、没有二级页的行不画箭头（如「重新扫描曲库」）。 */
    val showChevron: Boolean = true,
    /** 就地动作正在跑：行尾画转圈图标，代替原本就没有的箭头。 */
    val busy: Boolean = false,
    /**
     * 非空时行尾画一个真实的 Miuix [Switch] 开关（v1.0.59），取代文字尾缀；
     * 点开关或整行都会走 [onClick]（状态由调用方翻转）。
     */
    val switchState: Boolean? = null,
)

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
    
    unlockSummary: String = "NCM / KGM / XM / MFLAC 等，本地解密进私有目录后并入曲库",
    
    allFilesLabel: String = "未授予",
    
    soundStyleName: String = "原声",
    
    reportSummary: String = "默认关闭 · 只上报在线曲目",
    
    /** 跳过静音开关（v1.0.57）。 */
    skipSilence: Boolean = false,
    
    /** ReplayGain 响度均衡开关（v1.0.58）。 */
    replayGain: Boolean = false,
    
    /** 玻璃材质：和迷你播放器同一块 backdrop，取不到就退成半透明 surface。 */
    backdrop: Backdrop? = null,
) {
    val colors = MiuixTheme.colorScheme
    val context = LocalContext.current
    val settings = remember(context) { SettingsStore(context) }
    var showUiStyle by remember { mutableStateOf(false) }
    var showDownloadName by remember { mutableStateOf(false) }
    var downloadNameTick by remember { mutableIntStateOf(0) }
    var showSourcePriority by remember { mutableStateOf(false) }
    LyricWordColoringPrefs.init(context)
    val wordColoringOn = LyricWordColoringPrefs.enabled
    val crossWordOn = LyricWordColoringPrefs.crossSourceEnabled
    val preferKugouOn = LyricWordColoringPrefs.preferKugouFirst
    var showBackupRestore by remember { mutableStateOf(false) }
    val settingsStore = SettingsStore(context)
    var superIslandOn by remember { mutableStateOf(settingsStore.superIslandLyricEnabled) }
    var islandShareOn by remember { mutableStateOf(SettingsStore(context).islandShareEnabled) }
    var islandCoverOn by remember { mutableStateOf(settingsStore.superIslandShowCover) }
    var islandThemeOn by remember { mutableStateOf(settingsStore.superIslandThemeColor) }
    var statusBarOn by remember { mutableStateOf(settingsStore.statusBarLyricEnabled) }
    var statusBarAlign by remember { mutableIntStateOf(settingsStore.statusBarLyricAlign) }
    var statusBarColor by remember { mutableIntStateOf(settingsStore.statusBarLyricColorMode) }
    var statusBarNextOn by remember { mutableStateOf(settingsStore.statusBarLyricShowNext) }
    var statusBarHidePausedOn by remember { mutableStateOf(settingsStore.statusBarLyricHidePaused) }
    var showStatusBarTune by remember { mutableStateOf(false) }
    var pendingStatusBarEnable by remember { mutableStateOf(false) }
    var desktopOn by remember { mutableStateOf(settingsStore.desktopLyricEnabled) }
    var desktopLockedOn by remember { mutableStateOf(settingsStore.desktopLyricLocked) }
    var desktopNextOn by remember { mutableStateOf(settingsStore.desktopLyricShowNext) }
    var desktopBackdropOn by remember { mutableStateOf(settingsStore.desktopLyricBackdrop) }
    var desktopHidePausedOn by remember { mutableStateOf(settingsStore.desktopLyricHidePaused) }
    var desktopFontSp by remember { mutableIntStateOf(settingsStore.desktopLyricFontSp) }
    var desktopColorMode by remember { mutableIntStateOf(settingsStore.desktopLyricColorMode) }
    var pendingDesktopEnable by remember { mutableStateOf(false) }
    val statusOverlayLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) {
        if (pendingStatusBarEnable && Settings.canDrawOverlays(context)) {
            pendingStatusBarEnable = false
            statusBarOn = true
            SettingsStore(context).statusBarLyricEnabled = true
            syncSystemLyricService(context)
        } else {
            pendingStatusBarEnable = false
        }
        if (pendingDesktopEnable && Settings.canDrawOverlays(context)) {
            pendingDesktopEnable = false
            desktopOn = true
            SettingsStore(context).desktopLyricEnabled = true
            syncSystemLyricService(context)
        } else {
            pendingDesktopEnable = false
        }
    }
    var dirTick by remember { mutableIntStateOf(0) }
    var dirUri by remember(dirTick) { mutableStateOf(settings.downloadDirUri) }
    var dirLabel by remember(dirTick) {
        mutableStateOf(
            if (settings.downloadDirUri.isNotBlank()) {
                settings.downloadDirLabel.ifBlank { "自定义目录" }
            } else {
                DownloadManager.DEFAULT_DIR_LABEL
            },
        )
    }
    val folderPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree(),
    ) { uri: Uri? ->
        if (uri != null) {
            quietly {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
                )
            }
            val tree = androidx.documentfile.provider.DocumentFile.fromTreeUri(context, uri)
            val derived = tree?.name?.takeIf { it.isNotBlank() }
            val label = when {
                derived == null -> "自定义目录"
                else -> "自定义/$derived"
            }
            settings.downloadDirUri = uri.toString()
            settings.downloadDirLabel = label
            dirTick++
        }
    }
    val listState = rememberLazyListState()
    val wideSettings = com.re.music.ui.design.rememberAdaptiveWindowSize().widthDp >=
        com.re.music.ui.design.AdaptiveLayout.MasterDetailMinWidthDp
    var selectedSection by remember { mutableIntStateOf(0) }

    val sections = listOf(
        Section("音乐库", buildList {
            add(Entry(
                icon = rememberSymbolPainter(MiuixIcons.Symbol.Music1),
                title = "重新扫描曲库",
                subtitle = "$trackCount 首 · $albumCount 张专辑 · $folderCount 个目录",
                onClick = actions.onRescan,
                showChevron = false,
                busy = rescanning,
            ))
            add(Entry(
                icon = rememberSymbolPainter(MiuixIcons.Symbol.Folder),
                title = "解锁加密音乐",
                subtitle = unlockSummary,
                trailingText = allFilesLabel,
                onClick = actions.onOpenUnlock,
            ))
            add(Entry(
                icon = rememberSymbolPainter(MiuixIcons.Symbol.Filter),
                title = "扫描规则",
                subtitle = scanRuleSummary,
                onClick = actions.onOpenScanRules,
            ))
            add(Entry(
                icon = rememberSymbolPainter(MiuixIcons.Symbol.Edit),
                title = "下载命名模板",
                subtitle = run {
                    downloadNameTick // 订阅保存后的刷新计数
                    val tpl = settings.downloadNameTemplate.trim()
                    if (tpl.isEmpty()) "默认：${DownloadNameModel.DEFAULT_TEMPLATE} · 点击自定义"
                    else "当前：$tpl · 点击修改"
                },
                expandable = true,
                onClick = { showDownloadName = true },
            ))
            add(Entry(
                icon = rememberSymbolPainter(MiuixIcons.Symbol.Download),
                title = "下载目录",
                subtitle = if (dirUri.isNotBlank()) "当前：$dirLabel · 点击更改" else "当前：默认 ${DownloadManager.DEFAULT_DIR_LABEL} · 点击更改",
                trailingText = "更改",
                onClick = { folderPicker.launch(null) },
            ))
            if (dirUri.isNotBlank()) {
                add(Entry(
                    icon = rememberSymbolPainter(MiuixIcons.Symbol.Folder),
                    title = "恢复默认下载目录",
                    subtitle = "改回 ${DownloadManager.DEFAULT_DIR_LABEL}",
                    showChevron = false,
                    onClick = {
                        settings.downloadDirUri = ""
                        settings.downloadDirLabel = ""
                        dirTick++
                    },
                ))
            }
            add(Entry(
                icon = rememberSymbolPainter(MiuixIcons.Symbol.Layers),
                title = "备份与恢复",
                subtitle = "导出/导入设置、收藏、封面与元信息修改（不含账号）",
                expandable = true,
                onClick = { showBackupRestore = true },
            ))
        }),
        Section("播放", buildList {
            add(Entry(
                icon = rememberSymbolPainter(MiuixIcons.Symbol.Tune),
                title = "音效广场",
                subtitle = "预设 · 均衡器 · 空间低音",
                trailingText = soundStyleName,
                onClick = actions.onOpenSoundEffects,
            ))
            add(Entry(
                icon = rememberSymbolPainter(MiuixIcons.Symbol.Play),
                title = "跳过静音",
                subtitle = "自动跳过歌曲头尾与间奏的静音段",
                switchState = skipSilence,
                showChevron = false,
                onClick = actions.onToggleSkipSilence,
            ))
            add(Entry(
                icon = rememberSymbolPainter(MiuixIcons.Symbol.Tune),
                title = "ReplayGain 响度均衡",
                subtitle = "按曲目 / 专辑响度标签自动拉平音量",
                switchState = replayGain,
                showChevron = false,
                onClick = actions.onToggleReplayGain,
            ))
            add(Entry(
                icon = rememberSymbolPainter(MiuixIcons.Symbol.Refresh),
                title = "播放记录回传",
                subtitle = "同步到各平台账号 · 可诊断",
                trailingText = if (reportSummary.startsWith("默认关闭")) "关" else "开",
                onClick = actions.onOpenReport,
            ))

            // ---------- 超级岛歌词（v1.0.123，第 9 口） ----------
            add(Entry(
                icon = rememberSymbolPainter(MiuixIcons.Symbol.Audio),
                title = "超级岛歌词",
                subtitle = if (superIslandOn) "播放时同步到灵动岛 / 超级岛，暂停自动收起" else "小米 HyperOS 超级岛显示歌词与进度",
                switchState = superIslandOn,
                showChevron = false,
                onClick = {
                    val next = !superIslandOn
                    superIslandOn = next
                    SettingsStore(context).superIslandLyricEnabled = next
                    syncSystemLyricService(context)
                },
            ))
            add(Entry(
                icon = rememberSymbolPainter(MiuixIcons.Symbol.Music1),
                title = "超级岛长按拖拽分享",
                subtitle = if (islandShareOn) "在超级岛媒体卡片上长按拖拽即可分享歌曲链接" else "开启后超级岛媒体卡片可长按拖拽分享",
                switchState = islandShareOn,
                showChevron = false,
                onClick = {
                    val next = !islandShareOn
                    islandShareOn = next
                    SettingsStore(context).islandShareEnabled = next
                },
            ))
            if (superIslandOn) {
                add(Entry(
                    icon = rememberSymbolPainter(MiuixIcons.Symbol.Music1),
                    title = "超级岛左侧封面",
                    subtitle = "在大岛左栏显示专辑封面小图",
                    switchState = islandCoverOn,
                    showChevron = false,
                    onClick = {
                        val next = !islandCoverOn
                        islandCoverOn = next
                        SettingsStore(context).superIslandShowCover = next
                        syncSystemLyricService(context)
                    },
                ))
                add(Entry(
                    icon = rememberSymbolPainter(MiuixIcons.Symbol.Theme),
                    title = "超级岛主题色高亮",
                    subtitle = "歌词与进度使用封面主色",
                    switchState = islandThemeOn,
                    showChevron = false,
                    onClick = {
                        val next = !islandThemeOn
                        islandThemeOn = next
                        SettingsStore(context).superIslandThemeColor = next
                        syncSystemLyricService(context)
                    },
                ))
                add(Entry(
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

            // ---------- 状态栏歌词（v1.0.123，第 9 口） ----------
            add(Entry(
                icon = rememberSymbolPainter(MiuixIcons.Symbol.Playlist),
                title = "状态栏歌词",
                subtitle = if (statusBarOn) "歌词悬浮在屏幕顶部状态栏，触摸全穿透" else "在状态栏显示歌词（需悬浮窗权限）",
                switchState = statusBarOn,
                showChevron = false,
                onClick = {
                    if (statusBarOn) {
                        statusBarOn = false
                        SettingsStore(context).statusBarLyricEnabled = false
                        syncSystemLyricService(context)
                    } else if (Settings.canDrawOverlays(context)) {
                        statusBarOn = true
                        SettingsStore(context).statusBarLyricEnabled = true
                        syncSystemLyricService(context)
                    } else {
                        pendingStatusBarEnable = true
                        runCatching {
                            statusOverlayLauncher.launch(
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
                },
            ))
            if (statusBarOn) {
                add(Entry(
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
                        SettingsStore(context).statusBarLyricAlign = next
                        syncSystemLyricService(context)
                    },
                ))
                add(Entry(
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
                        SettingsStore(context).statusBarLyricColorMode = next
                        syncSystemLyricService(context)
                    },
                ))
                add(Entry(
                    icon = rememberSymbolPainter(MiuixIcons.Symbol.Layers),
                    title = "状态栏副行",
                    subtitle = "在主行下方小字显示当前行翻译或下一句预览",
                    switchState = statusBarNextOn,
                    showChevron = false,
                    onClick = {
                        val next = !statusBarNextOn
                        statusBarNextOn = next
                        SettingsStore(context).statusBarLyricShowNext = next
                        syncSystemLyricService(context)
                    },
                ))
                add(Entry(
                    icon = rememberSymbolPainter(MiuixIcons.Symbol.Play),
                    title = "暂停时隐藏",
                    subtitle = "暂停播放时收起状态栏歌词，恢复播放自动显示",
                    switchState = statusBarHidePausedOn,
                    showChevron = false,
                    onClick = {
                        val next = !statusBarHidePausedOn
                        statusBarHidePausedOn = next
                        SettingsStore(context).statusBarLyricHidePaused = next
                        syncSystemLyricService(context)
                    },
                ))
                add(Entry(
                    icon = rememberSymbolPainter(MiuixIcons.Symbol.Filter),
                    title = "微调位置与字号",
                    subtitle = "拖动滑杆时状态栏歌词实时移动，避开挖孔和时间图标",
                    trailingText = "${SettingsStore(context).statusBarLyricFontSp}sp",
                    expandable = true,
                    onClick = { showStatusBarTune = true },
                ))
            }

            // ---------- 桌面大字歌词悬浮窗（v1.0.124，第 9 口收官） ----------
            add(Entry(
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
                        SettingsStore(context).desktopLyricEnabled = false
                        syncSystemLyricService(context)
                    } else if (Settings.canDrawOverlays(context)) {
                        desktopOn = true
                        SettingsStore(context).desktopLyricEnabled = true
                        syncSystemLyricService(context)
                    } else {
                        pendingDesktopEnable = true
                        runCatching {
                            statusOverlayLauncher.launch(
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
                },
            ))
            if (desktopOn) {
                add(Entry(
                    icon = rememberSymbolPainter(MiuixIcons.Symbol.Filter),
                    title = "锁定位置（触摸穿透）",
                    subtitle = "锁定后歌词不挡桌面点击；关闭此开关即可恢复拖动",
                    switchState = desktopLockedOn,
                    showChevron = false,
                    onClick = {
                        val next = !desktopLockedOn
                        desktopLockedOn = next
                        SettingsStore(context).desktopLyricLocked = next
                        syncSystemLyricService(context)
                        if (next) {
                            Toast.makeText(context, "已锁定穿透，在「锁定位置」开关关闭即可解锁", Toast.LENGTH_LONG).show()
                        }
                    },
                ))
                add(Entry(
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
                        SettingsStore(context).desktopLyricFontSp = next
                        syncSystemLyricService(context)
                    },
                ))
                add(Entry(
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
                        SettingsStore(context).desktopLyricColorMode = next
                        syncSystemLyricService(context)
                    },
                ))
                add(Entry(
                    icon = rememberSymbolPainter(MiuixIcons.Symbol.Playlist),
                    title = "显示副行",
                    subtitle = "显示当前行翻译或下一句歌词",
                    switchState = desktopNextOn,
                    showChevron = false,
                    onClick = {
                        val next = !desktopNextOn
                        desktopNextOn = next
                        SettingsStore(context).desktopLyricShowNext = next
                        syncSystemLyricService(context)
                    },
                ))
                add(Entry(
                    icon = rememberSymbolPainter(MiuixIcons.Symbol.Layers),
                    title = "半透明底板",
                    subtitle = "歌词背后加一层圆角暗色/浅色底衬，复杂壁纸上更醒目",
                    switchState = desktopBackdropOn,
                    showChevron = false,
                    onClick = {
                        val next = !desktopBackdropOn
                        desktopBackdropOn = next
                        SettingsStore(context).desktopLyricBackdrop = next
                        syncSystemLyricService(context)
                    },
                ))
                add(Entry(
                    icon = rememberSymbolPainter(MiuixIcons.Symbol.Play),
                    title = "暂停时隐藏",
                    subtitle = "暂停播放时暂时收起桌面歌词",
                    switchState = desktopHidePausedOn,
                    showChevron = false,
                    onClick = {
                        val next = !desktopHidePausedOn
                        desktopHidePausedOn = next
                        SettingsStore(context).desktopLyricHidePaused = next
                        syncSystemLyricService(context)
                    },
                ))
                add(Entry(
                    icon = rememberSymbolPainter(MiuixIcons.Symbol.Refresh),
                    title = "重置桌面歌词位置",
                    subtitle = "恢复到屏幕下方默认居中位置（未锁定状态下拖动会自动记忆）",
                    showChevron = false,
                    onClick = {
                        SettingsStore(context).apply {
                            desktopLyricX = -1
                            desktopLyricY = -1
                        }
                        syncSystemLyricService(context)
                        Toast.makeText(context, "已重置桌面歌词位置", Toast.LENGTH_SHORT).show()
                    },
                ))
            }

            add(Entry(
                icon = rememberSymbolPainter(MiuixIcons.Symbol.Music1),
                title = "逐字歌词变色",
                subtitle = "仅对带逐字时间戳的歌词逐字跟唱点亮，普通歌词整行高亮",
                switchState = wordColoringOn,
                showChevron = false,
                onClick = { LyricWordColoringPrefs.set(context, !wordColoringOn) },
            ))
            add(Entry(
                icon = rememberSymbolPainter(MiuixIcons.Symbol.Layers),
                title = "跨源补齐逐字歌词",
                subtitle = "本源或本地仅有普通歌词时，严匹配酷狗/网易云逐字词补齐",
                switchState = crossWordOn,
                showChevron = false,
                onClick = { LyricWordColoringPrefs.setCrossSource(context, !crossWordOn) },
            ))
            add(Entry(
                icon = rememberSymbolPainter(MiuixIcons.Symbol.Playlist),
                title = "逐字词源优先",
                subtitle = "跨源补逐字时先查的平台，点一下切换",
                trailingText = if (preferKugouOn) "酷狗优先" else "网易云优先",
                onClick = { LyricWordColoringPrefs.setPreferKugou(context, !preferKugouOn) },
            ))
            add(Entry(
                icon = rememberSymbolPainter(MiuixIcons.Symbol.Playlist),
                title = "跨源优先级",
                subtitle = "换源优先尝试的平台顺序 · 长按拖动调整",
                expandable = true,
                onClick = { showSourcePriority = true },
            ))
        }),
        Section("外观", listOf(
            Entry(
                icon = rememberSymbolPainter(MiuixIcons.Symbol.Theme),
                title = "界面风格",
                subtitle = "Miuix 原生 / Melox 玻璃 · 切换即时生效",
                trailingText = com.re.music.ui.design.UiStylePrefs.label(),
                expandable = true,
                onClick = { showUiStyle = true },
            ),
            Entry(
                icon = rememberSymbolPainter(MiuixIcons.Symbol.SystemPersonalization),
                title = "个性化",
                subtitle = "颜色 · 字体 · 壁纸 · 封面形状",
                trailingText = personalizeSummary,
                onClick = actions.onOpenPersonalize,
            ),
            Entry(
                icon = rememberSymbolPainter(MiuixIcons.Symbol.Glasses),
                title = "玻璃实验室",
                subtitle = "全局玻璃开关 · 模糊度 / 透明度",
                trailingText = when {
                    !com.re.music.ui.design.UiStylePrefs.isMelox() -> "仅 Melox"
                    com.re.music.ui.design.GlassPrefs.enabledValue -> "开"
                    else -> "关"
                },
                onClick = actions.onOpenGlassLab,
            ),
        )),
        Section("在线音乐", listOf(
            Entry(
                icon = rememberSymbolPainter(MiuixIcons.Symbol.Link),
                title = "源中心",
                subtitle = "洛雪源 · 检测与一键安装",
                onClick = actions.onOpenSources,
            ),
        )),
        Section("扩展", listOf(
            Entry(
                icon = rememberSymbolPainter(MiuixIcons.Symbol.Widget),
                title = "脚本插件",
                subtitle = "LX 式 JS · QuickJS 沙箱",
                onClick = actions.onOpenPlugins,
            ),
            Entry(
                icon = rememberSymbolPainter(MiuixIcons.Symbol.Widget),
                title = "扩展能力",
                subtitle = "Last.fm · MusicFree 插件 · LISTEN.moe · AI 解读 · 网页遥控",
                onClick = actions.onOpenExtensions,
            ),
        )),
        Section("关于", listOf(
            Entry(
                icon = rememberSymbolPainter(MiuixIcons.Symbol.Music1),
                title = "关于 REmusic",
                subtitle = "版本信息 · 开源许可",
                trailingText = versionName,
                onClick = actions.onOpenAbout,
            ),
        )),
    )

    if (showUiStyle) {
        UiStyleDialog(onDismiss = { showUiStyle = false })
    }
    SourcePrioritySheet(show = showSourcePriority, onDismiss = { showSourcePriority = false })
    BackupRestoreSheet(
        show = showBackupRestore,
        onDismiss = { showBackupRestore = false },
        onAfterRestore = actions.onAfterDataRestored,
    )

    if (showStatusBarTune) {
        StatusBarTuneDialog(onDismiss = { showStatusBarTune = false })
    }
    if (showDownloadName) {
        DownloadNameDialog(
            initialTemplate = settings.downloadNameTemplate,
            onSave = { tpl ->
                settings.downloadNameTemplate = tpl
                downloadNameTick++
                showDownloadName = false
                Toast.makeText(context, "下载命名已保存，对之后新下载的歌曲生效", Toast.LENGTH_SHORT).show()
            },
            onDismiss = { showDownloadName = false },
        )
    }
    ImmersiveSubPage(
        title = "设置",
        onBack = actions.onBack,
        modifier = modifier,
    ) {
        if (wideSettings) {
            // 平板双栏：左侧分组列表，右侧只展示当前分组的设置卡片
            Row(
                Modifier
                    .fillMaxSize()
                    .padding(top = LocalSubPageTopInset.current + 4.dp),
            ) {
                LazyColumn(
                    modifier = Modifier
                        .width(196.dp)
                        .fillMaxHeight(),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    sections.forEachIndexed { index, section ->
                        item(key = section.title) {
                            SectionNavItem(
                                title = section.title,
                                selected = selectedSection == index,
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
                        bottom = 32.dp,
                    ),
                ) {
                    item(key = sections[selectedSection.coerceIn(sections.indices)].title) {
                        SectionCard(sections[selectedSection.coerceIn(sections.indices)], backdrop)
                        Spacer(Modifier.height(14.dp))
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
                bottom = 32.dp,
            ),
            modifier = Modifier.fillMaxSize(),
        ) {
            items(sections, key = { it.title }) { section ->
                SectionCard(section, backdrop)
                Spacer(Modifier.height(14.dp))
            }
            item { Spacer(Modifier.height(24.dp)) }
        }
        }
    }
}
/**
 * 设置页回调集合：只封装纯函数回调、不封装易变业务状态。
 *  * 调用方每次组合自然创建新实例（与原先逐个传 lambda 参数语义一致），避免 remember 固定闭包导致的旧闭包（stale closure）。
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
    val onOpenGlassLab: () -> Unit = {},
    val onOpenScanRules: () -> Unit = {},
    val onOpenAllFiles: () -> Unit = {},
    val onOpenSoundEffects: () -> Unit = {},
    val onOpenReport: () -> Unit = {},
    val onToggleSkipSilence: () -> Unit = {},
    val onToggleReplayGain: () -> Unit = {},
    /** 备份恢复写回数据后通知 AppShell 刷新开关与曲库叠加（v1.0.119）。 */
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
            .clickable(onClick = onClick)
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

/** 倍速选择弹窗：一次列全 7 档（与 AppShell / 播放页共用 [SpeedLevels]），点谁是谁。 */
@Composable
private fun SpeedDialog(current: Float, onPick: (Float) -> Unit, onDismiss: () -> Unit) {
    val colors = MiuixTheme.colorScheme
    val tertiary = colors.onBackgroundVariant.copy(alpha = 0.68f)
    Dialog(onDismissRequest = onDismiss) {
        Column(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(24.dp))
                .background(colors.surface)
                .padding(18.dp),
        ) {
            Text("播放倍速", fontSize = 16.sp, fontWeight = FontWeight.Medium, color = colors.onBackground)
            Spacer(Modifier.height(4.dp))
            Text("点一下直接换，长按曲目弹窗里也能改。", fontSize = 11.sp, color = tertiary)
            Spacer(Modifier.height(12.dp))
            SpeedLevels.forEach { value ->
                val selected = kotlin.math.abs(value - current) < 0.001f
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(if (selected) colors.surfaceVariant else androidx.compose.ui.graphics.Color.Transparent)
                        .clickable { onPick(value) }
                        .padding(horizontal = 14.dp, vertical = 13.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = formatSpeedLabel(value),
                        fontSize = 15.sp,
                        color = colors.onBackground,
                        modifier = Modifier.weight(1f),
                    )
                    if (selected) {
                        Text("使用中", fontSize = 11.5.sp, color = colors.primary)
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            Box(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(colors.surfaceVariant)
                    .clickable { onDismiss() }
                    .padding(vertical = 12.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text("取消", fontSize = 14.sp, color = colors.onBackground)
            }
        }
    }
}


/**
 * 小标题 + 玻璃卡（lab11 对标 Melox 的设置材质）。
 *
 * 之前是 16 圆角的纯色 surface，和播放页的玻璃不在一个语言里；
 * 现在圆角抬到 22、叠 `textureBlur`（同一块 backdrop、24 半径、只压一层薄 blend），
 * 再补 1dp 极淡描边——曲库/播放页里的卡片和这里终于是一套材质。
 * blur 不可用（低版本或壁纸模式下 backdrop 为 null）就退成 0.86 半透明 surface，不硬编码实色。
 * 行间分隔线由 `dividerLine` 换成 6% 的 `onBackground`，在玻璃上不会显成一条黑杠。
 */
@Composable
private fun SectionCard(section: Section, backdrop: Backdrop? = null) {
    val colors = MiuixTheme.colorScheme
    // Miuix 原生风格：SmallTitle 小标题 + 官方 Card（squircle 16dp）+ BasicComponent 行，
    // 分隔线用官方 Divider 并在起点留出图标缩进。
    if (com.re.music.ui.design.UiStylePrefs.isMiuix()) {
        Column(Modifier.fillMaxWidth().padding(bottom = 4.dp)) {
            SmallTitle(
                text = section.title,
                modifier = Modifier.padding(start = 12.dp),
                textColor = colors.onBackgroundVariant,
            )
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp),
                cornerRadius = 16.dp,
            ) {
                section.rows.forEachIndexed { index, entry ->
                    if (index > 0) {
                        HorizontalDivider(
                            modifier = Modifier.padding(start = 46.dp),
                            thickness = 0.5.dp,
                            color = colors.dividerLine,
                        )
                    }
                    MiuixSettingRow(entry)
                }
            }
        }
        return
    }
    val tertiary = colors.onBackgroundVariant.copy(alpha = 0.68f)
    val dark = isInDarkTheme()
    val shape = RoundedCornerShape(22.dp)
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
                .meloxGlass(backdrop = backdrop, cornerRadius = 22.dp),
        ) {
            section.rows.forEachIndexed { index, entry ->
                if (index > 0) {
                    Spacer(
                        Modifier
                            .padding(start = 52.dp)
                            .height(1.dp)
                            .fillMaxWidth()
                            .background(colors.onBackground.copy(alpha = 0.06f)),
                    )
                }
                SettingRow(entry)
            }
        }
    }
}

/** Miuix 原生风格的设置行：官方 BasicComponent / SwitchPreference + 18dp 图标 + 尾缀文字 / 箭头。 */
@Composable
private fun MiuixSettingRow(entry: Entry) {
    val colors = MiuixTheme.colorScheme
    val iconTint = colors.onBackgroundVariant
    val checked = entry.switchState
    if (checked != null) {
        // v1.0.140：开关行接入 miuix-preference 官方 SwitchPreference，
        // 自带 Role.Switch 语义与整行/开关两种点按路径，外观仍是同一套 BasicComponent 行。
        SwitchPreference(
            checked = checked,
            onCheckedChange = { want -> if (want != checked) entry.onClick?.invoke() },
            title = entry.title,
            titleColor = top.yukonga.miuix.kmp.basic.BasicComponentDefaults.titleColor(
                color = if (entry.onClick != null) colors.onBackground else colors.onBackgroundVariant,
            ),
            summary = entry.subtitle,
            startAction = {
                Icon(
                    painter = entry.icon,
                    contentDescription = null,
                    modifier = Modifier.size(22.dp),
                    tint = iconTint,
                )
            },
            insideMargin = PaddingValues(horizontal = 16.dp, vertical = 9.dp),
        )
        return
    }
    BasicComponent(
        modifier = Modifier.fillMaxWidth(),
        title = entry.title,
        titleColor = top.yukonga.miuix.kmp.basic.BasicComponentDefaults.titleColor(
            color = if (entry.onClick != null) colors.onBackground else colors.onBackgroundVariant,
        ),
        summary = entry.subtitle,
        insideMargin = PaddingValues(horizontal = 16.dp, vertical = 9.dp),
        onClick = entry.onClick,
        startAction = {
            Icon(
                painter = entry.icon,
                contentDescription = null,
                modifier = Modifier.size(22.dp),
                tint = iconTint,
            )
        },
        endActions = {
            if (entry.trailingText != null) {
                Text(
                    text = entry.trailingText,
                    fontSize = 12.sp,
                    color = if (entry.trailingText == "使用中") colors.primary else colors.onBackgroundVariant,
                    maxLines = 1,
                )
            }
            if (entry.busy) {
                Spacer(Modifier.width(6.dp))
                RowProgressSpinner(colors.primary)
            } else if (entry.onClick != null && entry.showChevron) {
                Spacer(Modifier.width(4.dp))
                Icon(
                    painter = rememberSymbolPainter(
                        if (entry.expandable) MiuixIcons.Symbol.ExpandMore1 else MiuixIcons.Symbol.ChevronForward,
                    ),
                    contentDescription = if (entry.expandable) "展开" else "进入",
                    modifier = Modifier.size(18.dp),
                    tint = colors.onBackgroundVariant.copy(alpha = 0.7f),
                )
            }
        },
    )
}

/** 界面风格切换弹窗：Miuix 原生（官方色板与组件） / Melox 玻璃（原玻璃风格）。 */
@Composable
private fun UiStyleDialog(onDismiss: () -> Unit) {
    val colors = MiuixTheme.colorScheme
    val tertiary = colors.onBackgroundVariant.copy(alpha = 0.68f)
    val current = com.re.music.ui.design.UiStylePrefs.styleValue
    Dialog(onDismissRequest = onDismiss) {
        val body: @Composable () -> Unit = {
            Column(Modifier.fillMaxWidth()) {
                Text(
                    text = "界面风格",
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Medium,
                    color = colors.onBackground,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "切换后全站立即生效；配色、壁纸与自定义取色只在 Melox 玻璃风格下显示。",
                    fontSize = 11.sp,
                    color = tertiary,
                )
                Spacer(Modifier.height(12.dp))
                listOf(
                    com.re.music.ui.design.UiStyle.MIUIX,
                    com.re.music.ui.design.UiStyle.MELOX,
                ).forEach { style ->
                    val selected = current == style
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(if (selected) colors.surfaceVariant else Color.Transparent)
                            .clickable {
                                com.re.music.ui.design.UiStylePrefs.setStyle(style)
                                onDismiss()
                            }
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = com.re.music.ui.design.UiStyle.label(style),
                                fontSize = 15.sp,
                                color = colors.onBackground,
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = com.re.music.ui.design.UiStyle.summary(style),
                                fontSize = 11.5.sp,
                                color = tertiary,
                            )
                        }
                        if (selected) {
                            Text("使用中", fontSize = 11.5.sp, color = colors.primary)
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
                Box(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(colors.surfaceVariant)
                        .clickable { onDismiss() }
                        .padding(vertical = 12.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text("取消", fontSize = 14.sp, color = colors.onBackground)
                }
            }
        }
        if (com.re.music.ui.design.UiStylePrefs.isMiuix()) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                cornerRadius = 24.dp,
                colors = CardDefaults.defaultColors(color = colors.surface),
                insideMargin = PaddingValues(18.dp),
            ) {
                body()
            }
        } else {
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(24.dp))
                    .background(colors.surface)
                    .padding(18.dp),
            ) {
                body()
            }
        }
    }
}

/** 老版 _Row：左 20dp 图标 + 14dp 间距 + 标题/一行副标题 + 右侧文字或箭头。 */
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
            .padding(start = 14.dp, top = 11.dp, end = 12.dp, bottom = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            painter = entry.icon,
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
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (entry.subtitle != null) {
                Spacer(Modifier.height(2.dp))
                Text(
                    text = entry.subtitle,
                    fontSize = 11.5.sp,
                    color = tertiary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (entry.switchState != null) {
            Spacer(Modifier.width(8.dp))
            Switch(
                checked = entry.switchState,
                onCheckedChange = { entry.onClick?.invoke() },
            )
        } else if (entry.trailingText != null) {
            Spacer(Modifier.width(8.dp))
            Text(
                text = entry.trailingText,
                fontSize = 12.sp,
                color = colors.primary,
                maxLines = 1,
            )
        }
        // 行尾图标按「点了会发生什么」区分：
        // 就地执行且正在跑 → 转圈；没有二级页 → 什么都不画；
        // 进二级页 → 朝右的 ›（系统惯例，表示还有一层）；
        // 弹窗选择（倍速 / 睡眠）→ 朝下的 ▾，表示就地展开一个面板。
        if (entry.busy) {
            Spacer(Modifier.width(8.dp))
            RowProgressSpinner(colors.primary)
        } else if (entry.onClick != null && entry.showChevron) {
            Spacer(Modifier.width(8.dp))
            Icon(
                painter = rememberSymbolPainter(if (entry.expandable) MiuixIcons.Symbol.ExpandMore1 else MiuixIcons.Symbol.ChevronForward),
                contentDescription = if (entry.expandable) "展开" else "进入",
                modifier = Modifier.size(18.dp),
                tint = tertiary,
            )
        }
    }
}

/** 就地执行的忙碌指示：18dp 旋转弧线，不引新依赖，也不占二级页箭头的位置。 */
@Composable
private fun RowProgressSpinner(color: Color) {
    val rotation by rememberInfiniteTransition(label = "rowSpinner").animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 900, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "rowSpinnerRotation",
    )
    Canvas(Modifier.size(18.dp)) {
        val stroke = 2.dp.toPx()
        val inset = stroke / 2
        drawArc(
            color = color,
            startAngle = rotation,
            sweepAngle = 270f,
            useCenter = false,
            topLeft = Offset(inset, inset),
            size = Size(size.width - stroke, size.height - stroke),
            style = Stroke(width = stroke, cap = StrokeCap.Round),
        )
    }
}
/** 状态栏歌词位置/字号实时微调弹窗（v1.0.123）：拖动即写入 SettingsStore 并下发同步给 PlaybackService。 */
@Composable
private fun StatusBarTuneDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val colors = MiuixTheme.colorScheme
    val tertiary = colors.onBackgroundVariant.copy(alpha = 0.68f)
    val store = remember { SettingsStore(context) }
    var xOffset by remember { mutableIntStateOf(store.statusBarLyricXOffsetDp) }
    var topOffset by remember { mutableIntStateOf(store.statusBarLyricTopOffsetDp) }
    var fontSp by remember { mutableIntStateOf(store.statusBarLyricFontSp) }

    fun applyTune() {
        store.statusBarLyricXOffsetDp = xOffset
        store.statusBarLyricTopOffsetDp = topOffset
        store.statusBarLyricFontSp = fontSp
        syncSystemLyricService(context)
    }

    Dialog(onDismissRequest = onDismiss) {
        Card(
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(Modifier.fillMaxWidth().padding(18.dp)) {
                Text(
                    text = "微调状态栏歌词",
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Medium,
                    color = colors.onBackground,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "拖动时可直接观察状态栏歌词位置变化；歌词已设为触摸穿透，不会挡住下拉状态栏。",
                    fontSize = 11.sp,
                    color = tertiary,
                )
                Spacer(Modifier.height(14.dp))

                Text("水平偏移：${xOffset} dp（正数向右移）", fontSize = 13.sp, color = colors.onBackground)
                top.yukonga.miuix.kmp.basic.Slider(
                    value = xOffset.toFloat(),
                    onValueChange = { xOffset = it.roundToInt() },
                    valueRange = -180f..180f,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(10.dp))

                Text("顶部偏移：${topOffset} dp（微调上下对齐系统时间）", fontSize = 13.sp, color = colors.onBackground)
                top.yukonga.miuix.kmp.basic.Slider(
                    value = topOffset.toFloat(),
                    onValueChange = { topOffset = it.roundToInt() },
                    valueRange = -4f..36f,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(10.dp))

                Text("主行字号：${fontSp} sp", fontSize = 13.sp, color = colors.onBackground)
                top.yukonga.miuix.kmp.basic.Slider(
                    value = fontSp.toFloat(),
                    onValueChange = { fontSp = it.roundToInt() },
                    valueRange = 10f..20f,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(14.dp))

                top.yukonga.miuix.kmp.basic.Button(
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
                top.yukonga.miuix.kmp.basic.Button(
                    onClick = {
                        applyTune()
                        onDismiss()
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("完成", fontSize = 14.sp)
                }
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
/** 下载文件命名模板弹窗：实时示例预览、点选占位符插入、恢复默认。只改后续新下载文件名，不动已下载文件。 */
@Composable
private fun DownloadNameDialog(
    initialTemplate: String,
    onSave: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    val tertiary = colors.onBackgroundVariant.copy(alpha = 0.68f)
    val fieldState = rememberTextFieldState(initialTemplate)
    val current = fieldState.text.toString()

    Dialog(onDismissRequest = onDismiss) {
        Column(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(24.dp))
                .background(colors.surface)
                .padding(18.dp),
        ) {
            Text("下载命名模板", fontSize = 16.sp, fontWeight = FontWeight.Medium, color = colors.onBackground)
            Spacer(Modifier.height(4.dp))
            Text("只影响之后新下载的文件，已下载的歌不改名；留空保存即恢复默认。", fontSize = 11.sp, color = tertiary)
            Spacer(Modifier.height(12.dp))

            TextField(
                state = fieldState,
                label = "命名模板",
                useLabelAsPlaceholder = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(8.dp))

            // 示例实时预览
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(colors.surfaceVariant.copy(alpha = 0.6f))
                    .padding(horizontal = 12.dp, vertical = 8.dp),
            ) {
                Text("示例预览（晴天 / 周杰伦）", fontSize = 10.5.sp, color = tertiary)
                Text(
                    text = DownloadNameModel.previewFileName(current),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    color = colors.primary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            Spacer(Modifier.height(10.dp))
            Text("点一下把占位符加到末尾：", fontSize = 11.sp, color = tertiary)
            Spacer(Modifier.height(6.dp))
            DownloadNameModel.PLACEHOLDERS.chunked(3).forEach { rowItems ->
                Row(Modifier.fillMaxWidth()) {
                    rowItems.forEachIndexed { idx, (token, label) ->
                        if (idx > 0) Spacer(Modifier.width(6.dp))
                        Box(
                            Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(10.dp))
                                .background(colors.surfaceVariant)
                                .clickable { fieldState.setTextAndPlaceCursorAtEnd(current + token) }
                                .padding(vertical = 7.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text("$label $token", fontSize = 11.sp, color = colors.onBackground)
                        }
                    }
                }
                Spacer(Modifier.height(6.dp))
            }

            Spacer(Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "恢复默认",
                    fontSize = 13.sp,
                    color = colors.primary,
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { fieldState.setTextAndPlaceCursorAtEnd("") }
                        .padding(horizontal = 8.dp, vertical = 8.dp),
                )
                Spacer(Modifier.weight(1f))
                Text(
                    text = "取消",
                    fontSize = 14.sp,
                    color = colors.onBackground,
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .clickable(onClick = onDismiss)
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                )
                Spacer(Modifier.width(4.dp))
                Box(
                    Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .background(colors.primary)
                        .clickable { onSave(current.trim()) }
                        .padding(horizontal = 18.dp, vertical = 8.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text("保存", fontSize = 14.sp, color = colors.onPrimary)
                }
            }
        }
    }
}
