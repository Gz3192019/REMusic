package com.re.music.feature.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.re.music.data.MusicFolder
import com.re.music.data.minDurationLabel
import com.re.music.ui.design.ImmersiveSubPage
import com.re.music.ui.design.Insets
import com.re.music.ui.design.LocalSubPageTopInset
import com.re.music.ui.design.Radii
import com.re.music.ui.design.mirrorIfRtl
import kotlinx.coroutines.flow.drop
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.Checkbox
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.ChevronForward
import top.yukonga.miuix.kmp.icon.symbol.ExpandMore
import top.yukonga.miuix.kmp.icon.symbol.Folder
import top.yukonga.miuix.kmp.icon.symbol.Ok
import top.yukonga.miuix.kmp.icon.symbol.Refresh
import top.yukonga.miuix.kmp.icon.symbol.RotateLeft
import top.yukonga.miuix.kmp.icon.symbol.Timer
import top.yukonga.miuix.kmp.overlay.OverlayBottomSheet
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import top.yukonga.miuix.kmp.theme.MiuixTheme
import androidx.compose.ui.semantics.Role
import top.yukonga.miuix.kmp.basic.SmallTitle

/**
 * 扫描规则页（v0.15.51）。
 *
 * 只做两件事，都是「收窄曲库」——不改 MediaStore、不删文件，改完立刻重扫：
 * 1. 忽略短音频：铃声、提示音、语音条这类几十秒的碎片，按阈值过滤；
 * 2. 排除目录：整目录不收（比如微信语音、录音笔、缓存目录）。
 *
 * v0.15.51：短音频本来是「点一下切一档」的循环（0/30/60/90/120），
 * 想填 45 秒或 3 分钟就没办法。改成点开底部菜单选常用档，也可以自己填 1–600 任意秒数。
 *
 * 规则存 SharedPreferences（见 `SettingsStore.minDurationSec / excludedFolders`），
 * 扫描时由 `MediaStoreScanner.Rules` 落实；缓存读回来也会按规则再筛一遍。
 */
@Composable
fun ScanRulesPage(
    minDurationSec: Int,
    excludedFolders: Set<String>,
    folders: List<MusicFolder>,
    totalTracks: Int,
    onBack: () -> Unit,
    onMinDurationChange: (Int) -> Unit,
    onToggleFolder: (String) -> Unit,
    onClearExcluded: () -> Unit = {},
    onRescan: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MiuixTheme.colorScheme
    val tertiary = colors.onBackgroundVariant.copy(alpha = 0.68f)

    // 当前规则下被挡掉的曲目数，直接给个数让用户知道自己排掉了多少。
    // 带 key 缓存：否则每次重组（播放进度回填等触发的父级刷新）都要遍历一遍 folders。
    val excludedTracks = remember(folders, excludedFolders) {
        folders.filter { it.path in excludedFolders }.sumOf { it.trackCount }
    }

    // 排除后重新扫描，被排除的目录会因为「一首都没进来」从 folders 里消失，列表里就再也点不回来。
    // 这里把「只存在于排除集」的路径补进展示列表（trackCount 记 0），排除才始终可逆。
    val visibleFolders = remember(folders, excludedFolders) {
        val known = folders.map { it.path }.toSet()
        folders + excludedFolders.filter { it !in known }.map { MusicFolder(path = it, trackCount = 0) }
    }
    // 排序也提到组合体外、按 (visibleFolders, excludedFolders) 缓存：
    // 原来写在 item 的 Card lambda 里，列表项每次重组都会重新 sortedWith 一遍。
    val sortedFolders = remember(visibleFolders, excludedFolders) {
        visibleFolders.sortedWith(
            compareByDescending<MusicFolder> { it.path in excludedFolders }
                .thenByDescending { it.trackCount },
        )
    }

    var sheetOpen by remember { mutableStateOf(false) }

    ImmersiveSubPage(
        title = "扫描规则",
        onBack = onBack,
        modifier = modifier,
    ) {
        LazyColumn(
                contentPadding = PaddingValues(top = LocalSubPageTopInset.current, bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + 16.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                item(key = "hint") {
                    Text(
                        text = "规则只影响「曲库里显示什么」，不会删手机里的文件；改完自动重扫，随时可以改回来。",
                        fontSize = 12.sp,
                        color = tertiary,
                        modifier = Modifier.padding(horizontal = Insets.page, vertical = 6.dp),
                    )
                }

                item(key = "duration-header") { GroupTitle("短音频") }
                item(key = "duration") {
                    Card {
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clickable(role = Role.Button) { sheetOpen = true }
                                .padding(horizontal = 14.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(rememberSymbolPainter(MiuixIcons.Symbol.Timer),
                                contentDescription = null,
                                modifier = Modifier.size(20.dp),
                                tint = colors.onBackgroundVariant,
                            )
                            Spacer(Modifier.width(14.dp))
                            Column(Modifier.weight(1f)) {
                                Text(
                                    text = "忽略短音频",
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = colors.onBackground,
                                )
                                Text(
                                    text = "点开选档位，也可以自己填秒数",
                                    fontSize = 11.5.sp,
                                    color = colors.onBackgroundVariant,
                                )
                            }
                            Text(
                                text = minDurationLabel(minDurationSec),
                                fontSize = 13.sp,
                                color = if (minDurationSec == 0) tertiary else colors.primary,
                            )
                            Spacer(Modifier.width(4.dp))
                            Icon(rememberSymbolPainter(MiuixIcons.Symbol.ExpandMore),
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                                tint = tertiary,
                            )
                        }
                    }
                }

                item(key = "folder-header") {
                    GroupTitle(
                        title = "排除目录",
                        trailing = if (excludedFolders.isEmpty()) "未排除" else "已排除 ${excludedFolders.size} 个",
                    )
                }

                // 被排除后又重新扫描，那些目录会因为「一首都没进来」而从 folders 里消失，
                // 结果就是列表里找不到、也就没法再点回去——visibleFolders 把只在排除集里的
                // 路径补回来，保证「排除」永远是可逆的。

                if (visibleFolders.isEmpty()) {
                    item(key = "folder-empty") {
                        Text(
                            text = "还没有扫描到目录，先回曲库完成一次扫描。",
                            fontSize = 12.sp,
                            color = tertiary,
                            modifier = Modifier.padding(horizontal = Insets.page, vertical = 10.dp),
                        )
                    }
                } else {
                    item(key = "folder-list") {
                        Card {
                            sortedFolders.forEachIndexed { index, folder ->
                                if (index > 0) {
                                    Spacer(
                                        Modifier
                                            .padding(start = 52.dp)
                                            .height(1.dp)
                                            .fillMaxWidth()
                                            .background(colors.dividerLine),
                                    )
                                }
                                FolderRow(
                                    folder = folder,
                                    checked = folder.path in excludedFolders,
                                    onClick = { onToggleFolder(folder.path) },
                                )
                            }
                        }
                    }
                }

                if (excludedFolders.isNotEmpty()) {
                    item(key = "restore-all") {
                        Card {
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .clickable(role = Role.Button) { onClearExcluded() }
                                    .padding(horizontal = 14.dp, vertical = 13.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(rememberSymbolPainter(MiuixIcons.Symbol.RotateLeft),
                                    contentDescription = null,
                                    modifier = Modifier.size(20.dp),
                                    tint = colors.primary,
                                )
                                Spacer(Modifier.width(14.dp))
                                Text(
                                    text = "恢复全部排除目录",
                                    fontSize = 14.5.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = colors.primary,
                                    modifier = Modifier.weight(1f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = "${excludedFolders.size} 个",
                                    fontSize = 12.sp,
                                    color = colors.onBackgroundVariant,
                                )
                            }
                        }
                    }
                    item(key = "restore-hint") {
                        Text(
                            text = "取消排除只是把目录放回扫描范围，被挡掉的曲目要点「重新扫描」才会重新进库。",
                            fontSize = 11.5.sp,
                            color = tertiary,
                            modifier = Modifier.padding(horizontal = Insets.page, vertical = 8.dp),
                        )
                    }
                }

                item(key = "summary") {
                    Text(
                        text = if (excludedTracks > 0) {
                            "按当前规则，重新扫描后曲库会少 $excludedTracks 首（被排除目录里的）。"
                        } else {
                            "当前规则没有挡掉任何曲目。"
                        },
                        fontSize = 11.5.sp,
                        color = tertiary,
                        modifier = Modifier.padding(horizontal = Insets.page, vertical = 10.dp),
                    )
                }

                item(key = "rescan") {
                    Card {
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clickable(role = Role.Button) { onRescan() }
                                .padding(horizontal = 14.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(rememberSymbolPainter(MiuixIcons.Symbol.Refresh),
                                contentDescription = null,
                                modifier = Modifier.size(20.dp),
                                tint = colors.primary,
                            )
                            Spacer(Modifier.width(14.dp))
                            Column(Modifier.weight(1f)) {
                                Text(
                                    text = "按新规则重新扫描",
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = colors.primary,
                                )
                                Text(
                                    text = "增量扫描，通常一两秒完成",
                                    fontSize = 11.5.sp,
                                    color = colors.onBackgroundVariant,
                                )
                            }
                        }
                    }
                }
        }

        // 内容常驻、只切 show：收起时组合不被销毁，退场动画才能播完（同曲目操作表）
        OverlayBottomSheet(
            show = sheetOpen,
            onDismissRequest = { sheetOpen = false },
        ) {
            MinDurationSheet(
                current = minDurationSec,
                resetKey = sheetOpen,
                onPick = { seconds ->
                    onMinDurationChange(seconds)
                    sheetOpen = false
                },
                onDismiss = { sheetOpen = false },
            )
        }
    }
}

/** 常用档位；0 表示不忽略。用户要的值不在这里就选「自定义」。 */
private val MIN_DURATION_PRESETS = listOf(0, 15, 30, 45, 60, 90, 120, 180, 300)

/**
 * 短音频阈值选择表。
 *
 * 有预设、也有自定义输入：铃声和语音条普遍在 30 秒以内，但「播客切片」「伴奏片段」
 * 这类用户想挡的可能是 3–5 分钟，档位不可能列全，所以留一个自己填的入口。
 *
 * [resetKey] 变化时把面板状态清掉（否则上次停在自定义输入，下次点开还是输入框）。
 */
@Composable
private fun MinDurationSheet(
    current: Int,
    resetKey: Boolean,
    onPick: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    val tertiary = colors.onBackgroundVariant.copy(alpha = 0.68f)

    var customMode by remember(resetKey) { mutableStateOf(false) }
    // v-1.0.56：秒数输入改用 TextFieldState（value 版 Miuix TextField 已弃用）
    val field = remember(resetKey) { TextFieldState(if (current > 0) current.toString() else "") }
    var showHint by remember(resetKey) { mutableStateOf(false) }

    val text = field.text.toString()
    val parsed = text.toIntOrNull()
    val valid = parsed != null && parsed in 1..600
    // 一改输入就收起错误提示（对齐旧 onValueChange 里的 showHint = false）
    LaunchedEffect(field) {
        snapshotFlow { field.text.toString() }.drop(1).collect { showHint = false }
    }

    // ime 与 navigationBars 取较大值：键盘弹出用键盘高度、收起用导航栏高度，绝不双倍叠加（08）
    val bottomBarOrImeInset = maxOf(
        WindowInsets.ime.asPaddingValues().calculateBottomPadding(),
        WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding(),
    )
    Column(
        Modifier
            .fillMaxWidth()
            .padding(bottom = maxOf(8.dp, bottomBarOrImeInset)),
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp)
                .padding(top = 8.dp, bottom = 14.dp),
        ) {
            Text(
                text = "忽略短音频",
                fontSize = 17.sp,
                fontWeight = FontWeight.SemiBold,
                color = colors.onBackground,
            )
            Text(
                text = "短于这个长度的不进曲库，只影响列表显示",
                fontSize = 12.5.sp,
                color = colors.onBackgroundVariant,
            )
        }

        HorizontalDivider()

        if (customMode) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp)
                    .padding(top = 14.dp),
            ) {
                TextField(
                    state = field,
                    // 只收数字、最多三位：秒数上限 600，多打的字符直接丢掉比报错好
                    inputTransformation = SecondsInputTransformation,
                    label = "秒数（1–600）",
                    useLabelAsPlaceholder = true,
                    lineLimits = TextFieldLineLimits.SingleLine,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = when {
                        showHint && !valid -> "请填 1–600 之间的秒数"
                        valid -> "将忽略 ${minDurationLabel(parsed)}的音频"
                        else -> "填秒数，60 就是只看一分钟以上的曲目"
                    },
                    fontSize = 11.5.sp,
                    color = tertiary,
                )
                Spacer(Modifier.height(12.dp))
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Button(
                        onClick = { customMode = false },
                        modifier = Modifier.weight(1f),
                    ) { Text("返回", fontSize = 13.5.sp) }
                    Button(
                        onClick = {
                            val seconds = text.toIntOrNull()
                            if (seconds != null && seconds in 1..600) {
                                onPick(seconds)
                            } else {
                                showHint = true
                            }
                        },
                        modifier = Modifier.weight(1f),
                    ) { Text("确定", fontSize = 13.5.sp) }
                }
                Spacer(Modifier.height(10.dp))
            }
        } else {
            Column(
                Modifier
                    .fillMaxWidth()
                    .heightIn(max = 360.dp)
                    .verticalScroll(rememberScrollState()),
            ) {
                MIN_DURATION_PRESETS.forEach { seconds ->
                    PresetRow(
                        label = if (seconds == 0) "不忽略" else minDurationLabel(seconds),
                        selected = seconds == current,
                        onClick = { onPick(seconds) },
                    )
                }
                PresetRow(
                    label = "自定义…",
                    selected = false,
                    trailing = if (current > 0 && current !in MIN_DURATION_PRESETS) {
                        minDurationLabel(current)
                    } else {
                        null
                    },
                    showChevron = true,
                    onClick = { customMode = true },
                )
            }
        }

        Spacer(Modifier.height(8.dp))
        HorizontalDivider()

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onDismiss, role = Role.Button)
                .padding(horizontal = 24.dp, vertical = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "取消",
                fontSize = 15.5.sp,
                color = colors.onBackgroundVariant,
            )
        }
    }
}

@Composable
private fun PresetRow(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    trailing: String? = null,
    showChevron: Boolean = false,
) {
    val colors = MiuixTheme.colorScheme
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick, role = Role.Button)
            .padding(horizontal = 24.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            fontSize = 15.sp,
            fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
            color = if (selected) colors.primary else colors.onBackground,
            modifier = Modifier.weight(1f),
        )
        if (trailing != null) {
            Text(
                text = trailing,
                fontSize = 12.5.sp,
                color = colors.onBackgroundVariant,
            )
            Spacer(Modifier.width(6.dp))
        }
        if (selected) {
            Icon(rememberSymbolPainter(MiuixIcons.Symbol.Ok),
                contentDescription = "已选",
                modifier = Modifier.size(16.dp),
                tint = colors.primary,
            )
        } else if (showChevron) {
            Icon(rememberSymbolPainter(MiuixIcons.Symbol.ChevronForward),
                contentDescription = null,
                modifier = Modifier.size(16.dp).mirrorIfRtl(),
                tint = colors.onBackgroundVariant.copy(alpha = 0.5f),
            )
        }
    }
}

@Composable
private fun GroupTitle(title: String, trailing: String? = null) {
    val colors = MiuixTheme.colorScheme
    // 卡片外边距 Insets.page + 卡内行左内边距 14.dp，与下方 FolderRow/档位行行首起点精确对齐
    val titlePadding = PaddingValues(start = Insets.page + 14.dp, end = Insets.page + 14.dp, top = 8.dp, bottom = 8.dp)
    if (trailing == null) {
        SmallTitle(text = title, insideMargin = titlePadding)
    } else {
        Row(
            modifier = Modifier.fillMaxWidth().padding(titlePadding),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = title,
                style = MiuixTheme.textStyles.subtitle,
                color = colors.onBackgroundVariant,
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = trailing,
                fontSize = 12.sp,
                color = colors.onBackgroundVariant,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun Card(content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit) {
    top.yukonga.miuix.kmp.basic.Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = Insets.page),
        cornerRadius = Radii.card,
        insideMargin = PaddingValues(0.dp),
        content = content,
    )
}

@Composable
private fun FolderRow(folder: MusicFolder, checked: Boolean, onClick: () -> Unit) {
    val colors = MiuixTheme.colorScheme
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button) { onClick() }
            .padding(start = 14.dp, top = 11.dp, end = 12.dp, bottom = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(rememberSymbolPainter(MiuixIcons.Symbol.Folder),
            contentDescription = null,
            modifier = Modifier.size(20.dp),
            tint = if (checked) colors.primary else colors.onBackgroundVariant,
        )
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = folder.path.substringAfterLast('/').ifBlank { folder.path },
                fontSize = 14.5.sp,
                fontWeight = FontWeight.Medium,
                color = colors.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = folder.path,
                fontSize = 11.sp,
                color = colors.onBackgroundVariant.copy(alpha = 0.68f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.width(8.dp))
        Text(
            // trackCount = 0 的是「只在排除集里、当前扫描没进来」的目录，标出来免得看着像空目录
            text = if (folder.trackCount > 0) "${folder.trackCount} 首" else "已排除",
            fontSize = 11.5.sp,
            color = colors.onBackgroundVariant,
        )
        Spacer(Modifier.width(10.dp))
        // 官方 Checkbox；整行 clickable 已负责切换，这里不再挂第二个点击源，避免嵌套抢手势
        Checkbox(checked = checked, onCheckedChange = null)
    }
}

/** 秒数输入过滤：只留数字、最多 3 位（对齐旧 onValueChange 的 filter + take(3)）。 */
private val SecondsInputTransformation = InputTransformation {
    val raw = asCharSequence().toString()
    val filtered = raw.filter { it.isDigit() }.take(3)
    if (filtered != raw) replace(0, length, filtered)
}
