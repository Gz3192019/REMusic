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
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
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
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.net.toUri
import com.re.music.data.SettingsStore
import com.re.music.data.lyrics.LyricWordColoringPrefs
import com.re.music.play.lyric.SuperIslandBlockReason
import com.re.music.play.lyric.SuperIslandGateDecision
import com.re.music.play.lyric.SuperIslandGateSnapshot
import com.re.music.play.lyric.SuperIslandPrivilegeHelper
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
import top.yukonga.miuix.kmp.preference.WindowDropdownPreference
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import top.yukonga.miuix.kmp.theme.MiuixTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.Alignment
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import com.re.music.play.lyric.SystemLyricOffsetPreview
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.TextButton

/**
 * 歌词与悬浮设置（对标 Megurine 设置页排版）：
 * 五张 20dp 大圆角卡（逐字 / 超级岛 / SuperLyric 推送 / 状态栏 / 桌面），每行带彩色徽标与官方 SwitchPreference / ArrowPreference / SliderPreference / WindowDropdownPreference，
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
    var superLyricGateDialog by remember { mutableStateOf(false) }
    var superLyricGateBusy by remember { mutableStateOf(false) }
    var superLyricGateReason by remember { mutableStateOf<String?>(null) }
    var superLyricGateStatus by remember { mutableStateOf("未检测") }

    var superIslandOn by remember { mutableStateOf(store.superIslandLyricEnabled) }
    var pendingSuperIslandEnable by remember { mutableStateOf(false) }
    var superIslandGateDialog by remember { mutableStateOf(false) }
    var superIslandGateBusy by remember { mutableStateOf(false) }
    var superIslandGateDecision by remember { mutableStateOf<SuperIslandGateDecision?>(null) }
    var superIslandGateSnapshot by remember { mutableStateOf<SuperIslandGateSnapshot?>(null) }
    var superIslandGateHint by remember { mutableStateOf<String?>(null) }
    val superIslandScope = rememberCoroutineScope()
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
            if (pendingStatusBarEnable && !Settings.canDrawOverlays(context)) {
                Toast.makeText(context, "未授予悬浮窗权限，状态栏歌词保持关闭", Toast.LENGTH_SHORT).show()
            }
            pendingStatusBarEnable = false
        }
        if (pendingDesktopEnable && Settings.canDrawOverlays(context)) {
            pendingDesktopEnable = false
            desktopOn = true
            store.desktopLyricEnabled = true
            syncSystemLyricService(context)
        } else {
            if (pendingDesktopEnable && !Settings.canDrawOverlays(context)) {
                Toast.makeText(context, "未授予悬浮窗权限，桌面歌词保持关闭", Toast.LENGTH_SHORT).show()
            }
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

    // ---------------- 超级岛歌词前置门禁（v1.0.173） ----------------
    // 严格按局部声明顺序排列：先状态写入函数 -> 检测协程函数 -> 系统设置返回回调 launcher -> 各跳转辅助函数
    fun applySuperIslandState(enabled: Boolean) {
        superIslandOn = enabled
        store.superIslandLyricEnabled = enabled
        syncSystemLyricService(context)
    }

    fun runSuperIslandEnableCheck(showDialogOnFail: Boolean) {
        if (superIslandGateBusy) return
        superIslandGateBusy = true
        superIslandScope.launch {
            val decision = runCatching {
                SuperIslandPrivilegeHelper.evaluateInteractive(context)
            }.getOrElse {
                SuperIslandGateDecision(allowed = false, backend = null, reasons = emptyList())
            }
            superIslandGateDecision = decision
            superIslandGateSnapshot = SuperIslandPrivilegeHelper.lastSnapshot
            superIslandGateBusy = false
            if (decision.allowed) {
                superIslandGateDialog = false
                pendingSuperIslandEnable = false
                superIslandGateHint = null
                applySuperIslandState(true)
            } else {
                // 未达标：坚决保持关闭并同步持久化，杜绝「开关开了却只显示普通通知」
                applySuperIslandState(false)
                if (showDialogOnFail) {
                    superIslandGateDialog = true
                    superIslandGateHint = "前置条件尚未全部满足，开关保持关闭。"
                }
            }
        }
    }

    val superIslandSettingsLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) {
        // 从系统通知/应用详情设置页返回：只有用户本打算开启开关时才自动复查，达标自动开启
        if (pendingSuperIslandEnable) {
            runSuperIslandEnableCheck(showDialogOnFail = superIslandGateDialog)
        }
    }

    fun launchAppNotificationSettings(fromGate: Boolean) {
        if (fromGate) pendingSuperIslandEnable = true
        val pkg = context.applicationContext.packageName
        val launched = runCatching {
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
                superIslandSettingsLauncher.launch(
                    Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                        .putExtra(Settings.EXTRA_APP_PACKAGE, pkg),
                )
            } else {
                superIslandSettingsLauncher.launch(
                    Intent(
                        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        "package:$pkg".toUri(),
                    ),
                )
            }
            true
        }.getOrDefault(false)
        if (!launched) {
            try {
                superIslandSettingsLauncher.launch(
                    Intent(
                        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        "package:$pkg".toUri(),
                    ),
                )
            } catch (_: Throwable) {}
        }
    }

    fun runShizukuAuthFromDialog() {
        if (superIslandGateBusy) return
        superIslandGateBusy = true
        superIslandGateHint = null
        superIslandScope.launch {
            val granted = runCatching {
                SuperIslandPrivilegeHelper.requestShizukuPermission()
            }.getOrDefault(false)
            superIslandGateBusy = false
            if (granted) {
                runSuperIslandEnableCheck(showDialogOnFail = true)
            } else {
                superIslandGateSnapshot = SuperIslandPrivilegeHelper.lastSnapshot
                superIslandGateDecision = SuperIslandPrivilegeHelper.evaluateNonInteractive(context)
                superIslandGateSnapshot = SuperIslandPrivilegeHelper.lastSnapshot
                superIslandGateHint = "Shizuku 授权未通过。若本机有 Root 权限，可直接点「重新检测权限」。"
            }
        }
    }

    fun launchShizukuManagerApp() {
        val intent = runCatching {
            context.packageManager.getLaunchIntentForPackage("moe.shizuku.privileged.api")
        }.getOrNull()
        if (intent != null) {
            try { context.startActivity(intent) } catch (_: Throwable) {}
            superIslandGateHint = "已打开 Shizuku，启动服务后回来点「重新检测权限」。"
        } else {
            superIslandGateHint = "未找到 Shizuku 应用，可安装 Shizuku 后启动服务，或使用 Root 授权。"
        }
    }

    SourcePrioritySheet(show = showSourcePriority, onDismiss = { showSourcePriority = false })
    if (showStatusBarTune) {
        StatusBarTuneDialog(onDismiss = { showStatusBarTune = false })
    }

    SuperIslandGateDialog(
        visible = superIslandGateDialog,
        busy = superIslandGateBusy,
        decision = superIslandGateDecision,
        snapshot = superIslandGateSnapshot,
        hint = superIslandGateHint,
        onDismiss = {
            superIslandGateDialog = false
            pendingSuperIslandEnable = false
            superIslandGateHint = null
            if (!superIslandOn) applySuperIslandState(false)
        },
        onAuthorizeShizuku = { runShizukuAuthFromDialog() },
        onRetry = { runSuperIslandEnableCheck(showDialogOnFail = true) },
        onOpenNotifications = { fromGate -> launchAppNotificationSettings(fromGate = fromGate) },
        onLaunchShizuku = { launchShizukuManagerApp() },
    )

    fun applySuperLyricState(enabled: Boolean, statusText: String? = null) {
        superLyricOn = enabled
        store.superLyricPushEnabled = enabled
        if (statusText != null) superLyricStatus = statusText
        syncSystemLyricService(context)
    }

    fun runSuperLyricEnableCheck() {
        if (superLyricGateBusy) return
        superLyricGateBusy = true
        superLyricScope.launch {
            val avail = SuperLyricBridge.checkAvailability()
            superLyricGateBusy = false
            superLyricGateStatus = avail.statusText
            superLyricStatus = avail.statusText
            if (avail.ready) {
                superLyricGateDialog = false
                superLyricGateReason = null
                applySuperLyricState(true, avail.statusText)
            } else {
                // 外部歌词模块服务不在线：保持关闭并弹官方说明弹窗（不假开启、不静默降级）
                applySuperLyricState(false, avail.statusText)
                superLyricGateReason = avail.reason
                superLyricGateDialog = true
            }
        }
    }

    SuperLyricGateDialog(
        visible = superLyricGateDialog,
        busy = superLyricGateBusy,
        statusText = superLyricGateStatus,
        reason = superLyricGateReason,
        onDismiss = {
            if (!superLyricGateBusy) {
                superLyricGateDialog = false
                superLyricGateReason = null
            }
        },
        onRetry = { runSuperLyricEnableCheck() },
    )

    LaunchedEffect(Unit) {
        // 自纠历史版本遗留的假开启：若存档里已开启但当前非交互门禁不达标（如非小米或无 Shizuku/Root），自动关闭
        if (store.superIslandLyricEnabled && !SuperIslandPrivilegeHelper.evaluateNonInteractive(context).allowed) {
            applySuperIslandState(false)
        }
        // SuperLyric 推送非交互自纠：外部歌词服务未在线时把存档开关落回关闭（IO 检测带超时，不卡主线程）
        if (store.superLyricPushEnabled) {
            val avail = SuperLyricBridge.checkAvailability()
            if (avail.ready) {
                superLyricStatus = avail.statusText
            } else {
                applySuperLyricState(false, avail.statusText)
            }
        }
    }

    // 系统设置页授予/撤销权限后返回本页（ON_RESUME）：悬浮窗权限被撤销则同步关闭对应开关，杜绝「显示开但悬浮窗不弹」
    val lyricLifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lyricLifecycleOwner) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
                val canOverlay = Settings.canDrawOverlays(context)
                if (!canOverlay) {
                    var dirty = false
                    if (statusBarOn) {
                        statusBarOn = false
                        dirty = true
                    }
                    if (store.statusBarLyricEnabled) {
                        store.statusBarLyricEnabled = false
                        dirty = true
                    }
                    if (desktopOn) {
                        desktopOn = false
                        dirty = true
                    }
                    if (store.desktopLyricEnabled) {
                        store.desktopLyricEnabled = false
                        dirty = true
                    }
                    if (dirty) syncSystemLyricService(context)
                }
            }
        }
        lyricLifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lyricLifecycleOwner.lifecycle.removeObserver(observer) }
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
                bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + 16.dp,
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
                    WindowDropdownPreference(
                        items = listOf("酷狗", "网易云"),
                        selectedIndex = if (preferKugouOn) 0 else 1,
                        title = "逐字词源优先",
                        startAction = { SettingsBadge(rememberSymbolPainter(MiuixIcons.Symbol.Playlist), BadgeColors.Orange) },
                        insideMargin = SettingsRowPadding,
                        onSelectedIndexChange = { index ->
                            LyricWordColoringPrefs.setPreferKugou(context, index == 0)
                        },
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
                            if (next) {
                                runSuperIslandEnableCheck(showDialogOnFail = true)
                            } else {
                                pendingSuperIslandEnable = false
                                superIslandGateDialog = false
                                applySuperIslandState(false)
                            }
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
                    }
                    SettingsDivider()
                    // 焦点通知权限入口常驻可见（不再藏在开关开启后才显示的折叠区里），直达系统应用通知设置
                    ArrowPreference(
                        title = "焦点通知权限",
                        onClick = { launchAppNotificationSettings(fromGate = false) },
                        startAction = { SettingsBadge(rememberSymbolPainter(MiuixIcons.Symbol.Filter), BadgeColors.Gray) },
                        insideMargin = SettingsRowPadding,
                    )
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
                            if (next) {
                                runSuperLyricEnableCheck()
                            } else {
                                applySuperLyricState(false, "未开启")
                            }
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
                        WindowDropdownPreference(
                            items = listOf("靠左", "居中", "靠右"),
                            selectedIndex = statusBarAlign.coerceIn(0, 2),
                            title = "对齐位置",
                            startAction = { SettingsBadge(rememberSymbolPainter(MiuixIcons.Symbol.Filter), BadgeColors.Purple) },
                            insideMargin = SettingsRowPadding,
                            onSelectedIndexChange = { next ->
                                statusBarAlign = next
                                store.statusBarLyricAlign = next
                                syncSystemLyricService(context)
                            },
                        )
                        SettingsDivider()
                        WindowDropdownPreference(
                            items = listOf("白字", "黑字", "主题色"),
                            selectedIndex = statusBarColor.coerceIn(0, 2),
                            title = "文字颜色",
                            startAction = { SettingsBadge(rememberSymbolPainter(MiuixIcons.Symbol.Theme), BadgeColors.Pink) },
                            insideMargin = SettingsRowPadding,
                            onSelectedIndexChange = { next ->
                                statusBarColor = next
                                store.statusBarLyricColorMode = next
                                syncSystemLyricService(context)
                            },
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
                        WindowDropdownPreference(
                            items = listOf("经典白", "主题色", "黑字"),
                            selectedIndex = desktopColorMode.coerceIn(0, 2),
                            title = "文字配色",
                            startAction = { SettingsBadge(rememberSymbolPainter(MiuixIcons.Symbol.Theme), BadgeColors.Pink) },
                            insideMargin = SettingsRowPadding,
                            onSelectedIndexChange = { next ->
                                desktopColorMode = next
                                store.desktopLyricColorMode = next
                                syncSystemLyricService(context)
                            },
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

/**
 * 状态栏歌词位置微调（方案 B：草稿语义）。
 * 拖动滑块或点「恢复默认位置」只更新纯内存预览 [SystemLyricOffsetPreview] 并通知服务刷新，实时预览悬浮窗效果，
 * 全程不写 `SettingsStore` / SharedPreferences；点主按钮「完成」才一次性保存并清预览；
 * 点「取消」、系统返回、点遮罩或弹窗销毁（[DisposableEffect] 兜底）一律清预览并回滚到打开前的已保存位置。
 */
/**
 * 超级岛歌词前置条件说明弹窗（v1.0.173）：全部按钮走 miuix 官方 `Button` / `TextButton` / `OverlayDialog`，
 * 逐项展示系统平台、通知权限、Shizuku 授权与 Root 状态，并提供一键补齐引导；只有复检达标才允许开启。
 */
@Composable
private fun SuperIslandGateDialog(
    visible: Boolean,
    busy: Boolean,
    decision: SuperIslandGateDecision?,
    snapshot: SuperIslandGateSnapshot?,
    hint: String?,
    onDismiss: () -> Unit,
    onAuthorizeShizuku: () -> Unit,
    onRetry: () -> Unit,
    onOpenNotifications: (fromGate: Boolean) -> Unit,
    onLaunchShizuku: () -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    OverlayDialog(
        show = visible,
        title = "超级岛歌词前置条件",
        summary = "满足全部前置条件后才会开启；未达标时保持关闭，不再出现只显示在通知栏的假超级岛。",
        onDismissRequest = { if (!busy) onDismiss() },
        onDismissFinished = {},
    ) {
        Column(Modifier.fillMaxWidth()) {
            // 退场期吞掉系统返回，防一次返回穿透到底层页面（与 StatusBarTuneDialog 同款处理）
            NavigationBackHandler(
                state = rememberNavigationEventState(currentInfo = NavigationEventInfo.None),
                isBackEnabled = !visible,
                onBackCancelled = {},
                onBackCompleted = {},
            )

            // 逐项条件状态清单
            ConditionStatusRow(
                label = "小米 HyperOS / MIUI 系统",
                status = if (snapshot?.isXiaomiRom == true) "已满足" else "不支持",
                ok = snapshot?.isXiaomiRom == true,
            )
            Spacer(Modifier.height(6.dp))
            ConditionStatusRow(
                label = "系统通知权限",
                status = if (snapshot?.notificationsEnabled == true) "已开启" else "未开启",
                ok = snapshot?.notificationsEnabled == true,
            )
            Spacer(Modifier.height(6.dp))
            val shizukuOk = snapshot?.shizukuBinderAlive == true && snapshot.shizukuPermissionGranted
            val shizukuStatus = when {
                shizukuOk -> "已授权"
                snapshot?.shizukuBinderAlive == true -> "待授权"
                else -> "服务未运行"
            }
            ConditionStatusRow(label = "Shizuku 授权", status = shizukuStatus, ok = shizukuOk)
            Spacer(Modifier.height(6.dp))
            ConditionStatusRow(
                label = "Root 权限",
                status = if (snapshot?.rootAvailable == true) "可用" else "未获取",
                ok = snapshot?.rootAvailable == true,
            )

            Spacer(Modifier.height(12.dp))
            val reasons = decision?.reasons.orEmpty()
            val reasonText = when {
                snapshot != null && !snapshot.isXiaomiRom ->
                    "当前设备不是小米 / 红米澎湃 OS（MIUI）系统，系统本身不支持超级岛歌词。"
                SuperIslandBlockReason.NOTIFICATION_OFF in reasons ->
                    "系统通知权限未开启，请先开启通知权限；开启后回来会自动复查。"
                SuperIslandBlockReason.NEED_SHIZUKU_PERMISSION in reasons ->
                    "检测到 Shizuku 服务正在运行，但尚未授权给本应用。点击「授权 Shizuku」允许后即可开启。"
                else ->
                    "澎湃 OS 对焦点通知有应用白名单限制，普通权限发送会被系统降级为通知栏普通卡片。需要 Root 权限或 Shizuku 授权才能绕过白名单上超级岛。"
            }
            Text(
                text = reasonText,
                fontSize = 12.5.sp,
                color = colors.onBackground,
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = "原理说明：开启后仅在你授权的通道下，临时阻断小米推送服务（XMSF）联网约 100ms 让焦点通知通过校验后立即恢复，不影响音乐播放网络。也可在系统设置开启「焦点通知」权限。",
                fontSize = 11.5.sp,
                color = colors.onBackgroundVariant,
            )
            if (hint != null) {
                Spacer(Modifier.height(8.dp))
                Text(
                    text = hint,
                    fontSize = 12.sp,
                    color = colors.primary,
                )
            }

            Spacer(Modifier.height(14.dp))
            if (snapshot != null && !snapshot.isXiaomiRom) {
                Button(
                    onClick = onDismiss,
                    enabled = true,
                    modifier = Modifier.fillMaxWidth(),
                    cornerRadius = 14.dp,
                    colors = ButtonDefaults.buttonColorsPrimary(),
                ) {
                    Text(text = "我知道了", fontSize = 14.sp, fontWeight = FontWeight.Medium)
                }
            } else {
                // 主按钮：优先引导当前最能直接补齐短板的一步
                when {
                    snapshot != null && !snapshot.notificationsEnabled -> {
                        Button(
                            onClick = { onOpenNotifications(true) },
                            enabled = !busy,
                            modifier = Modifier.fillMaxWidth(),
                            cornerRadius = 14.dp,
                            colors = ButtonDefaults.buttonColorsPrimary(),
                        ) {
                            Text(text = "去开启系统通知权限", fontSize = 14.sp, fontWeight = FontWeight.Medium)
                        }
                        TextButton(
                            text = if (busy) "正在检测…" else "重新检测权限",
                            onClick = { if (!busy) onRetry() },
                            enabled = !busy,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    snapshot?.shizukuBinderAlive == true && !snapshot.shizukuPermissionGranted -> {
                        Button(
                            onClick = { if (!busy) onAuthorizeShizuku() },
                            enabled = !busy,
                            modifier = Modifier.fillMaxWidth(),
                            cornerRadius = 14.dp,
                            colors = ButtonDefaults.buttonColorsPrimary(),
                        ) {
                            Text(
                                text = if (busy) "正在处理…" else "授权 Shizuku",
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Medium,
                            )
                        }
                        TextButton(
                            text = if (busy) "正在检测…" else "重新检测权限（含 Root）",
                            onClick = { if (!busy) onRetry() },
                            enabled = !busy,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    else -> {
                        Button(
                            onClick = { if (!busy) onRetry() },
                            enabled = !busy,
                            modifier = Modifier.fillMaxWidth(),
                            cornerRadius = 14.dp,
                            colors = ButtonDefaults.buttonColorsPrimary(),
                        ) {
                            Text(
                                text = if (busy) "正在检测…" else "重新检测权限（Shizuku / Root）",
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Medium,
                            )
                        }
                    }
                }

                if (snapshot != null && !snapshot.shizukuBinderAlive) {
                    TextButton(
                        text = "启动 Shizuku 应用",
                        onClick = onLaunchShizuku,
                        enabled = !busy,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                TextButton(
                    text = "打开应用通知与焦点通知设置",
                    onClick = { onOpenNotifications(false) },
                    enabled = !busy,
                    modifier = Modifier.fillMaxWidth(),
                )
                TextButton(
                    text = "取消",
                    onClick = { if (!busy) onDismiss() },
                    enabled = !busy,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

@Composable
private fun ConditionStatusRow(label: String, status: String, ok: Boolean) {
    val colors = MiuixTheme.colorScheme
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text = label, fontSize = 13.sp, color = colors.onBackground)
        Text(
            text = status,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            color = if (ok) colors.primary else colors.error,
        )
    }
}

@Composable
private fun StatusBarTuneDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val store = remember { SettingsStore(context) }
    val initialX = remember { store.statusBarLyricXOffsetDp }
    val initialTop = remember { store.statusBarLyricTopOffsetDp }
    var xOffset by remember { mutableIntStateOf(initialX) }
    var topOffset by remember { mutableIntStateOf(initialTop) }
    var visible by remember { mutableStateOf(true) }

    fun previewTune(x: Int, top: Int) {
        SystemLyricOffsetPreview.set(x, top)
        syncSystemLyricService(context)
    }

    fun clearPreviewAndRefresh() {
        SystemLyricOffsetPreview.clear()
        syncSystemLyricService(context)
    }

    fun cancelTune() {
        if (!visible) return
        xOffset = initialX
        topOffset = initialTop
        clearPreviewAndRefresh()
        visible = false
    }

    fun confirmTune() {
        if (!visible) return
        // 先写存档再清预览最后广播：悬浮窗重读时直接看到新存档值，位置无跳变
        store.statusBarLyricXOffsetDp = xOffset
        store.statusBarLyricTopOffsetDp = topOffset
        clearPreviewAndRefresh()
        visible = false
    }

    LaunchedEffect(Unit) {
        previewTune(xOffset, topOffset)
    }
    DisposableEffect(Unit) {
        onDispose {
            SystemLyricOffsetPreview.clear()
            syncSystemLyricService(context)
        }
    }

    OverlayDialog(
        show = visible,
        title = "位置微调",
        summary = "拖动实时预览歌词位置，点「完成」才保存；取消、返回或点遮罩会还原。",
        onDismissRequest = { cancelTune() },
        onDismissFinished = onDismiss,
    ) {
        Column(Modifier.fillMaxWidth()) {
            // 退场期吞掉系统返回，防一次返回穿透到底层页面（与 168 DownloadNameDialog 同款处理）
            NavigationBackHandler(
                state = rememberNavigationEventState(currentInfo = NavigationEventInfo.None),
                isBackEnabled = !visible,
                onBackCancelled = {},
                onBackCompleted = {},
            )
            SliderPreference(
                value = xOffset.toFloat(),
                onValueChange = { v ->
                    if (!visible) return@SliderPreference
                    val nextX = v.roundToInt()
                    xOffset = nextX
                    previewTune(nextX, topOffset)
                },
                valueRange = -180f..180f,
                title = "水平偏移（${xOffset} dp）",
                summary = "相对当前对齐位置的左右微调，拖动实时预览",
                enabled = visible,
            )
            Spacer(Modifier.height(4.dp))
            SliderPreference(
                value = topOffset.toFloat(),
                onValueChange = { v ->
                    if (!visible) return@SliderPreference
                    val nextTop = v.roundToInt()
                    topOffset = nextTop
                    previewTune(xOffset, nextTop)
                },
                valueRange = -4f..36f,
                title = "顶部偏移（${topOffset} dp）",
                summary = "默认 14 dp，调大往下移、调小往上移",
                enabled = visible,
            )
            Spacer(Modifier.height(12.dp))
            Button(
                onClick = { confirmTune() },
                enabled = visible,
                modifier = Modifier.fillMaxWidth(),
                minWidth = 0.dp,
                minHeight = 44.dp,
                colors = ButtonDefaults.buttonColorsPrimary(),
                insideMargin = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
            ) {
                Text("完成", fontSize = 14.sp, maxLines = 1)
            }
            Spacer(Modifier.height(4.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(
                    text = "恢复默认位置",
                    onClick = {
                        if (!visible) return@TextButton
                        xOffset = 0
                        topOffset = 14
                        previewTune(0, 14)
                    },
                    enabled = visible,
                    modifier = Modifier.weight(1f),
                    minWidth = 0.dp,
                    minHeight = 44.dp,
                    insideMargin = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                )
                TextButton(
                    text = "取消",
                    onClick = { cancelTune() },
                    enabled = visible,
                    modifier = Modifier.weight(0.8f),
                    minWidth = 0.dp,
                    minHeight = 44.dp,
                    insideMargin = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                )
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
/**
 * 「推送到歌词模块」前置条件门禁弹窗（v2.0.0）：
 * 前置 = Android 8.0+ 且外部 SuperLyric 歌词模块/服务在线并授权本应用；本功能本身不需要 Root/Shizuku。
 * 全部使用官方 OverlayDialog / Button / TextButton，两个按钮均全宽不折行。
 */
@Composable
private fun SuperLyricGateDialog(
    visible: Boolean,
    busy: Boolean,
    statusText: String,
    reason: String?,
    onDismiss: () -> Unit,
    onRetry: () -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    val sdkOk = android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O
    val serviceOk = statusText.startsWith("已连接")
    OverlayDialog(
        show = visible,
        title = "无法开启歌词模块推送",
        summary = "满足全部前置条件后才会开启；未达标时保持关闭。",
        onDismissRequest = { if (!busy) onDismiss() },
        onDismissFinished = {},
    ) {
        Column(Modifier.fillMaxWidth()) {
            NavigationBackHandler(
                state = rememberNavigationEventState(currentInfo = NavigationEventInfo.None),
                isBackEnabled = !visible,
                onBackCancelled = {},
                onBackCompleted = {},
            )

            ConditionStatusRow(
                label = "Android 8.0 及以上",
                status = if (sdkOk) "已满足" else "系统版本过低",
                ok = sdkOk,
            )
            Spacer(Modifier.height(6.dp))
            ConditionStatusRow(
                label = "SuperLyric 歌词服务",
                status = statusText,
                ok = serviceOk,
            )

            Spacer(Modifier.height(12.dp))
            Text(
                text = reason ?: "请确认外部歌词模块服务已启动并允许本应用接入。",
                fontSize = 12.5.sp,
                color = colors.onBackground,
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = "提示：本功能负责把歌词推送给 SuperLyricX 等外部歌词模块去显示，本身不需要 Root 或 Shizuku 权限；如果你只想用本应用自带的状态栏/桌面悬浮歌词，直接开启下方的「状态栏歌词」或「桌面歌词」即可（只需系统悬浮窗权限）。",
                fontSize = 11.5.sp,
                color = colors.onBackgroundVariant,
            )

            Spacer(Modifier.height(14.dp))
            Button(
                onClick = { if (!busy) onRetry() },
                enabled = !busy,
                modifier = Modifier.fillMaxWidth(),
                cornerRadius = 14.dp,
                colors = ButtonDefaults.buttonColorsPrimary(),
            ) {
                Text(
                    text = if (busy) "正在检测…" else "重新检测",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                )
            }
            Spacer(Modifier.height(8.dp))
            TextButton(
                text = "取消",
                onClick = { if (!busy) onDismiss() },
                enabled = !busy,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}
